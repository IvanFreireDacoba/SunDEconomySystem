package es.sund.economy.gui;

import es.sund.economy.economy.EconomyManager;
import es.sund.economy.economy.ReconciliationService;
import es.sund.economy.numismatic.NumismaticBridge;
import es.sund.economy.shop.Shop;
import es.sund.economy.shop.ShopManager;
import es.sund.economy.shop.ShopOffer;
import es.sund.economy.transaction.TransactionLog;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * Vista de compra de una tienda -- ChestMenu vanilla de 6 filas (54
 * huecos, sin resourcepack ni mod de cliente), un item real por oferta
 * (el propio item que se vende, con su NBT real -- no un marcador de
 * color). No hay pestaña de admin: la edicion de ofertas vive entera en
 * /SunDEcoSystem shop (unico admin es OP global), este menu es solo para
 * comprar. Se abre siempre con /SunDEcoSystem open <tienda> <jugador>
 * (tipicamente disparado desde un NPC de CustomNPCs Unofficial), nunca
 * por interaccion con un bloque o entidad.
 */
public class ShopMenu extends ChestMenu {

    private static final int ROWS = 6;
    private static final int SIZE = ROWS * 9;

    private final Shop shop;
    private final ServerPlayer buyer;
    private final Container display;

    public ShopMenu(int syncId, Inventory playerInventory, Shop shop, ServerPlayer buyer) {
        super(MenuType.GENERIC_9x6, syncId, playerInventory, buildContainer(shop), ROWS);
        this.shop = shop;
        this.buyer = buyer;
        this.display = this.getContainer();
    }

    private static Container buildContainer(Shop shop) {
        SimpleContainer container = new SimpleContainer(SIZE);
        for (int i = 0; i < SIZE; i++) {
            container.setItem(i, i < shop.offers.size() ? displayFor(shop.offers.get(i)) : filler());
        }
        return container;
    }

    private static ItemStack filler() {
        ItemStack filler = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
        filler.setHoverName(Component.literal(" "));
        return filler;
    }

    /** Lore que el propio item ya trae en su NBT (p.ej. un libro escrito o algo con lore custom), si tiene. */
    private static List<Component> readOriginalLore(ItemStack stack) {
        CompoundTag display = stack.getTagElement("display");
        if (display == null || !display.contains("Lore")) {
            return List.of();
        }
        ListTag loreTag = display.getList("Lore", 8); // 8 = NBT string tag id
        List<Component> lines = new ArrayList<>();
        for (int i = 0; i < loreTag.size(); i++) {
            Component parsed = Component.Serializer.fromJson(loreTag.getString(i));
            lines.add(parsed != null ? parsed : Component.literal(loreTag.getString(i)));
        }
        return lines;
    }

    private static ItemStack displayFor(ShopOffer offer) {
        ItemStack display = offer.getItem().copy();
        if (display.isEmpty()) {
            display = new ItemStack(Items.BARRIER);
            display.setHoverName(Component.literal("§cOferta invalida"));
            return display;
        }

        List<Component> lore = new ArrayList<>();
        if (offer.description != null && !offer.description.isBlank()) {
            lore.add(Component.literal("§7" + offer.description));
            lore.add(Component.literal(""));
        } else {
            // Sin descripcion propia de la oferta: se conserva el lore real
            // del item (si tiene, p.ej. un libro escrito o algo encantado
            // con lore propio) en vez de perderlo al reescribir el tag.
            List<Component> originalLore = readOriginalLore(display);
            if (!originalLore.isEmpty()) {
                lore.addAll(originalLore);
                lore.add(Component.literal(""));
            }
        }
        lore.add(Component.literal("§ePrecio: §f" + EconomyManager.PRINCIPAL.format(offer.price)));
        lore.add(Component.literal(offer.isInfinite() ? "§7Stock: ilimitado" : "§7Stock: " + offer.stock));
        if (!offer.isInfinite() && offer.stock <= 0) {
            lore.add(Component.literal("§cAgotado"));
        } else {
            lore.add(Component.literal("§8Click para comprar"));
        }

        ListTag loreTag = new ListTag();
        for (Component line : lore) {
            loreTag.add(StringTag.valueOf(Component.Serializer.toJson(line)));
        }
        CompoundTag displayTag = display.getOrCreateTagElement("display");
        displayTag.put("Lore", loreTag);
        return display;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId < 0 || slotId >= shop.offers.size()) {
            return;
        }
        ShopOffer offer = shop.offers.get(slotId);
        if (!shop.enabled) {
            buyer.sendSystemMessage(Component.literal("§cEsta tienda esta cerrada."));
            return;
        }
        if (!offer.isInfinite() && offer.stock <= 0) {
            buyer.sendSystemMessage(Component.literal("§cEsa oferta esta agotada."));
            return;
        }
        if (!NumismaticBridge.tieneSaldo(buyer, offer.price)) {
            buyer.sendSystemMessage(Component.literal("§cNo tienes suficiente saldo para comprar esto."));
            return;
        }
        if (!NumismaticBridge.cobrar(buyer, offer.price)) {
            buyer.sendSystemMessage(Component.literal("§cNo se ha podido completar el cobro."));
            return;
        }

        ItemStack toGive = offer.getItem().copy();
        if (!buyer.getInventory().add(toGive)) {
            buyer.drop(toGive, false);
        }
        if (!offer.isInfinite()) {
            offer.stock--;
        }
        ShopManager.save();
        ReconciliationService.syncAfterGameChange(buyer);
        TransactionLog.record("shop", buyer.getGameProfile().getName(), shop.id, offer.price,
                toGive.getHoverName().getString());

        buyer.sendSystemMessage(Component.literal("§aComprado: " + toGive.getHoverName().getString()
                + " por " + EconomyManager.PRINCIPAL.format(offer.price) + "."));
        refresh();
    }

    private void refresh() {
        for (int i = 0; i < SIZE; i++) {
            display.setItem(i, i < shop.offers.size() ? displayFor(shop.offers.get(i)) : filler());
        }
        this.broadcastChanges();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }
}
