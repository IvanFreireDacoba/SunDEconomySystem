package es.sund.economy.gui;

import es.sund.economy.block.VendingMachineBlockEntity;
import es.sund.economy.economy.EconomyManager;
import es.sund.economy.economy.ReconciliationService;
import es.sund.economy.numismatic.NumismaticBridge;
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
 * Vista de compra de una maquina expendedora -- misma idea que ShopMenu
 * (ChestMenu vanilla de 6 filas, un item real por oferta) pero sobre las
 * ofertas del block-entity y con la diferencia clave de la expendedora:
 * el importe se ABONA AL DUEÑO (ReconciliationService.creditPlayer, online
 * u offline) y el stock es finito y propio de cada maquina. El cobro al
 * comprador es el mismo debito directo de SunD Economy (NumismaticBridge),
 * sin cartera ni insercion de monedas.
 */
public class VendingMachineMenu extends ChestMenu {

    private static final int ROWS = 6;
    private static final int SIZE = ROWS * 9;

    private final VendingMachineBlockEntity machine;
    private final ServerPlayer buyer;
    private final Container display;

    public VendingMachineMenu(int syncId, Inventory playerInventory, VendingMachineBlockEntity machine, ServerPlayer buyer) {
        super(MenuType.GENERIC_9x6, syncId, playerInventory, buildContainer(machine), ROWS);
        this.machine = machine;
        this.buyer = buyer;
        this.display = this.getContainer();
    }

    private static Container buildContainer(VendingMachineBlockEntity machine) {
        SimpleContainer container = new SimpleContainer(SIZE);
        List<ShopOffer> offers = machine.getOffers();
        for (int i = 0; i < SIZE; i++) {
            container.setItem(i, i < offers.size() ? displayFor(offers.get(i)) : filler());
        }
        return container;
    }

    private static ItemStack filler() {
        ItemStack filler = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
        filler.setHoverName(Component.literal(" "));
        return filler;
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
        List<ShopOffer> offers = machine.getOffers();
        if (slotId < 0 || slotId >= offers.size()) {
            return;
        }
        if (!machine.isEnabled()) {
            buyer.sendSystemMessage(Component.literal("§cEsta expendedora esta desactivada."));
            return;
        }
        if (machine.getOwnerId() != null && machine.getOwnerId().equals(buyer.getUUID())) {
            buyer.sendSystemMessage(Component.literal("§cNo puedes comprar en tu propia expendedora."));
            return;
        }
        ShopOffer offer = offers.get(slotId);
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
        ReconciliationService.syncAfterGameChange(buyer);
        // Abono al dueño (online u offline, sin generar monedas fisicas).
        ReconciliationService.creditPlayer(buyer.server, machine.getOwnerId(), machine.getOwnerName(), offer.price);
        machine.markDirty();
        TransactionLog.record("vending", buyer.getGameProfile().getName(),
                machine.getOwnerName() != null ? machine.getOwnerName() : "?", offer.price,
                toGive.getHoverName().getString());

        buyer.sendSystemMessage(Component.literal("§aComprado: " + toGive.getHoverName().getString()
                + " por " + EconomyManager.PRINCIPAL.format(offer.price) + "."));
        refresh();
    }

    private void refresh() {
        List<ShopOffer> offers = machine.getOffers();
        for (int i = 0; i < SIZE; i++) {
            display.setItem(i, i < offers.size() ? displayFor(offers.get(i)) : filler());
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
