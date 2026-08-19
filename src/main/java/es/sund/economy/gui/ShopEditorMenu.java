package es.sund.economy.gui;

import es.sund.economy.shop.Shop;
import es.sund.economy.shop.ShopManager;
import es.sund.economy.shop.ShopOffer;
import es.sund.economy.transaction.TransactionLog;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Editor de tienda con "pestañas" (/SunDEcoSystem shop edit <id>, OP).
 * LightmansCurrency (Forge, dropped por el usuario en datos extra para
 * estudiarlo) hace pestañas de verdad con texturas propias, pero eso
 * exige un mod/resourcepack en el cliente -- incompatible con que este
 * mod sea server-side puro. Mismo concepto (un icono por pestaña que
 * cambia lo que se ve debajo) pero con items vanilla normales en la fila
 * superior en vez de una barra lateral texturizada -- ChestMenu de
 * siempre, ningun mod de cliente.
 *
 * Pestaña OFERTAS: un item real por oferta, click abre
 * ShopOfferEditorMenu para editarla; ultimo slot de la fila = "+ Nueva
 * oferta". Pestaña AJUSTES: activar/desactivar la tienda + contadores
 * (ofertas, ventas totales via TransactionLog).
 */
public class ShopEditorMenu extends ChestMenu {

    private enum Tab {OFFERS, SETTINGS}

    private static final int ROWS = 6;
    private static final int SIZE = ROWS * 9;
    private static final int TAB_OFFERS_SLOT = 0;
    private static final int TAB_SETTINGS_SLOT = 1;
    private static final int NEW_OFFER_SLOT = 8;
    private static final int CONTENT_START = 9;
    private static final int CONTENT_END = 45; // exclusivo, filas 1-4

    private final ServerPlayer player;
    private final Shop shop;
    private final SimpleContainer display;
    private Tab tab = Tab.OFFERS;

    public ShopEditorMenu(int syncId, Inventory playerInventory, ServerPlayer player, Shop shop) {
        super(MenuType.GENERIC_9x6, syncId, playerInventory, new SimpleContainer(SIZE), ROWS);
        this.player = player;
        this.shop = shop;
        this.display = (SimpleContainer) this.getContainer();
        render();
    }

    private void render() {
        for (int i = 0; i < SIZE; i++) {
            display.setItem(i, filler());
        }
        display.setItem(TAB_OFFERS_SLOT, tabIcon(Items.CHEST, "Ofertas", tab == Tab.OFFERS));
        display.setItem(TAB_SETTINGS_SLOT, tabIcon(Items.COMPARATOR, "Ajustes", tab == Tab.SETTINGS));

        if (tab == Tab.OFFERS) {
            renderOffersTab();
        } else {
            renderSettingsTab();
        }
        this.broadcastChanges();
    }

    private void renderOffersTab() {
        display.setItem(NEW_OFFER_SLOT, button(Items.EMERALD, "§a+ Nueva oferta", List.of("§8Click para añadir una oferta")));
        int slot = CONTENT_START;
        for (ShopOffer offer : shop.offers) {
            if (slot >= CONTENT_END) {
                break; // mas ofertas de las que caben en la vista -- limite razonable, sin paginacion por ahora
            }
            display.setItem(slot, offerPreview(offer));
            slot++;
        }
    }

    private ItemStack offerPreview(ShopOffer offer) {
        ItemStack stack = offer.getItem().copy();
        if (stack.isEmpty()) {
            stack = new ItemStack(Items.BARRIER);
        }
        List<String> lore = new ArrayList<>();
        lore.add("§ePrecio: §f" + offer.price);
        lore.add(offer.isInfinite() ? "§7Stock: ilimitado" : "§7Stock: " + offer.stock);
        if (offer.description != null && !offer.description.isBlank()) {
            lore.add("§7" + offer.description);
        }
        lore.add("§8Click para editar");
        appendLore(stack, lore);
        return stack;
    }

    private void renderSettingsTab() {
        display.setItem(CONTENT_START, button(shop.enabled ? Items.LIME_DYE : Items.RED_DYE,
                shop.enabled ? "§aTienda activada" : "§cTienda desactivada",
                List.of("§8Click para " + (shop.enabled ? "desactivar" : "activar"))));
        display.setItem(CONTENT_START + 1, button(Items.BOOK, "§eInfo",
                List.of("§7" + shop.offers.size() + " oferta(s)",
                        "§7" + TransactionLog.forShop(shop.id).size() + " venta(s) registrada(s)")));
    }

    private static ItemStack tabIcon(Item item, String name, boolean active) {
        return button(item, (active ? "§a§l> " : "§7") + name, List.of());
    }

    private static ItemStack filler() {
        ItemStack filler = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
        filler.setHoverName(Component.literal(" "));
        return filler;
    }

    private static ItemStack button(Item item, String name, List<String> lore) {
        ItemStack stack = new ItemStack(item);
        stack.setHoverName(Component.literal(name).withStyle(s -> s.withItalic(false)));
        appendLore(stack, lore);
        return stack;
    }

    private static void appendLore(ItemStack stack, List<String> lore) {
        if (lore.isEmpty()) {
            return;
        }
        ListTag loreTag = new ListTag();
        for (String line : lore) {
            loreTag.add(StringTag.valueOf(Component.Serializer.toJson(Component.literal(line))));
        }
        CompoundTag displayTag = stack.getOrCreateTagElement("display");
        displayTag.put("Lore", loreTag);
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player p) {
        if (slotId >= SIZE) {
            return; // inventario del jugador -- nada que hacer aqui, este menu no acepta items
        }
        if (slotId == TAB_OFFERS_SLOT) {
            tab = Tab.OFFERS;
            render();
            return;
        }
        if (slotId == TAB_SETTINGS_SLOT) {
            tab = Tab.SETTINGS;
            render();
            return;
        }
        if (tab == Tab.OFFERS) {
            clickedOffersTab(slotId);
        } else {
            clickedSettingsTab(slotId);
        }
    }

    private void clickedOffersTab(int slotId) {
        if (slotId == NEW_OFFER_SLOT) {
            openOfferEditor(-1);
            return;
        }
        if (slotId < CONTENT_START || slotId >= CONTENT_END) {
            return;
        }
        int index = slotId - CONTENT_START;
        if (index < shop.offers.size()) {
            openOfferEditor(index);
        }
    }

    private void clickedSettingsTab(int slotId) {
        if (slotId == CONTENT_START) {
            shop.enabled = !shop.enabled;
            ShopManager.save();
            render();
        }
    }

    private void openOfferEditor(int offerIndex) {
        player.openMenu(new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal(offerIndex >= 0 ? "Editar oferta" : "Nueva oferta");
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                return new ShopOfferEditorMenu(syncId, inv, player, shop, offerIndex);
            }
        });
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player p) {
        return true;
    }
}
