package es.sund.economy.gui;

import es.sund.economy.economy.EconomyManager;
import es.sund.economy.shop.Shop;
import es.sund.economy.shop.ShopManager;
import es.sund.economy.shop.ShopOffer;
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

import java.util.List;

/**
 * Alta/edicion de UNA oferta -- item real en un slot interactivo (el
 * admin lo coloca/arrastra desde su inventario, igual que en un crafteo
 * normal), una rejilla de 2x4 botones para ajustar el precio a golpes
 * (fila de arriba suma, fila de abajo resta, columnas 10000/1000/100/1)
 * y un boton de descripcion que abre TextInputMenu (yunque vanilla, ver
 * esa clase) para escribir texto libre sin ningun mod de cliente.
 * offerIndex = -1 significa "oferta nueva".
 *
 * El precio se ajusta en el propio menu (sin transicion a otra pantalla,
 * solo repinta) -- la primera version pedia el precio por texto con el
 * mismo truco de yunque que la descripcion, pero el campo de renombrar
 * del yunque vanilla solo se activa en el cliente si hay un item en su
 * slot de entrada (ver TextInputMenu), y esa version no ponia ninguno,
 * asi que no se podia escribir nada -- pedido explicito del usuario
 * cambiarlo por botones, mas robusto y sin ese problema.
 *
 * El estado que se esta editando (item/descripcion) se pasa a mano de
 * una instancia de este menu a la siguiente en la transicion al yunque
 * de descripcion -- cada player.openMenu(...) crea una instancia nueva
 * de verdad, no hay forma de "reabrir la misma", asi que el estado en
 * curso viaja por los constructores en vez de vivir solo en campos de
 * instancia.
 */
public class ShopOfferEditorMenu extends ChestMenu {

    private static final int ROWS = 6;
    private static final int SIZE = ROWS * 9;
    private static final int ITEM_SLOT = 4;
    private static final int PRICE_INFO_SLOT = 6;
    private static final long[] PRICE_STEPS = {10000, 1000, 100, 1};
    private static final int[] PRICE_ADD_SLOTS = {11, 12, 13, 14};
    private static final int[] PRICE_SUB_SLOTS = {20, 21, 22, 23};
    private static final int DESCRIPTION_BUTTON = 31;
    private static final int SAVE_BUTTON = 38;
    private static final int DELETE_BUTTON = 40;
    private static final int CANCEL_BUTTON = 42;

    private final ServerPlayer player;
    private final Shop shop;
    private final int offerIndex;
    private final SimpleContainer display;

    private long price;
    private String description;

    /** Primera apertura -- carga desde la oferta real (o vacio, si offerIndex es -1). */
    public ShopOfferEditorMenu(int syncId, Inventory playerInventory, ServerPlayer player, Shop shop, int offerIndex) {
        this(syncId, playerInventory, player, shop, offerIndex,
                offerIndex >= 0 ? shop.offers.get(offerIndex).getItem() : ItemStack.EMPTY,
                offerIndex >= 0 ? shop.offers.get(offerIndex).price : 0,
                offerIndex >= 0 ? shop.offers.get(offerIndex).description : null);
    }

    /** Reapertura tras el yunque de descripcion -- con el estado en curso ya capturado. */
    public ShopOfferEditorMenu(int syncId, Inventory playerInventory, ServerPlayer player, Shop shop, int offerIndex,
                                ItemStack stagedItem, long stagedPrice, String stagedDescription) {
        super(MenuType.GENERIC_9x6, syncId, playerInventory, new SimpleContainer(SIZE), ROWS);
        this.player = player;
        this.shop = shop;
        this.offerIndex = offerIndex;
        this.display = (SimpleContainer) this.getContainer();
        this.price = stagedPrice;
        this.description = stagedDescription;
        if (stagedItem != null && !stagedItem.isEmpty()) {
            display.setItem(ITEM_SLOT, stagedItem.copy());
        }
        render();
    }

    private void render() {
        for (int i = 0; i < SIZE; i++) {
            if (i != ITEM_SLOT) {
                display.setItem(i, filler());
            }
        }
        display.setItem(PRICE_INFO_SLOT, button(Items.PAPER, "§ePrecio: §f" + EconomyManager.PRINCIPAL.format(price), List.of()));
        for (int i = 0; i < PRICE_STEPS.length; i++) {
            display.setItem(PRICE_ADD_SLOTS[i], button(Items.LIME_STAINED_GLASS_PANE,
                    "§a+" + PRICE_STEPS[i], List.of("§8Click para sumar " + PRICE_STEPS[i] + " al precio")));
            display.setItem(PRICE_SUB_SLOTS[i], button(Items.RED_STAINED_GLASS_PANE,
                    "§c-" + PRICE_STEPS[i], List.of("§8Click para restar " + PRICE_STEPS[i] + " al precio")));
        }
        display.setItem(DESCRIPTION_BUTTON, button(Items.WRITABLE_BOOK, "§eDescripcion",
                List.of(description != null && !description.isBlank() ? "§f" + description
                                : "§7(vacia -- se usara el lore del propio item, si tiene)",
                        "§8Click para escribir una descripcion")));
        display.setItem(SAVE_BUTTON, button(Items.EMERALD, "§aGuardar", List.of()));
        display.setItem(DELETE_BUTTON, offerIndex >= 0
                ? button(Items.REDSTONE, "§cEliminar oferta", List.of())
                : filler());
        display.setItem(CANCEL_BUTTON, button(Items.BARRIER, "§7Cancelar", List.of()));
        this.broadcastChanges();
    }

    private static ItemStack filler() {
        ItemStack filler = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
        filler.setHoverName(Component.literal(" "));
        return filler;
    }

    private static ItemStack button(Item item, String name, List<String> lore) {
        ItemStack stack = new ItemStack(item);
        stack.setHoverName(Component.literal(name).withStyle(s -> s.withItalic(false)));
        if (!lore.isEmpty()) {
            ListTag loreTag = new ListTag();
            for (String line : lore) {
                loreTag.add(StringTag.valueOf(Component.Serializer.toJson(Component.literal(line))));
            }
            CompoundTag displayTag = stack.getOrCreateTagElement("display");
            displayTag.put("Lore", loreTag);
        }
        return stack;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player p) {
        if (slotId == ITEM_SLOT || slotId >= SIZE) {
            super.clicked(slotId, button, clickType, p);
            return;
        }
        for (int i = 0; i < PRICE_STEPS.length; i++) {
            if (slotId == PRICE_ADD_SLOTS[i]) {
                price += PRICE_STEPS[i];
                render();
                return;
            }
            if (slotId == PRICE_SUB_SLOTS[i]) {
                price = Math.max(0, price - PRICE_STEPS[i]);
                render();
                return;
            }
        }
        if (slotId == DESCRIPTION_BUTTON) {
            openDescriptionInput();
        } else if (slotId == SAVE_BUTTON) {
            save();
        } else if (slotId == DELETE_BUTTON && offerIndex >= 0) {
            delete();
        } else if (slotId == CANCEL_BUTTON) {
            cancel();
        }
        // resto de slots (relleno) -- ignorar
    }

    private ItemStack captureAndClearItemSlot() {
        ItemStack current = display.getItem(ITEM_SLOT).copy();
        display.setItem(ITEM_SLOT, ItemStack.EMPTY);
        return current;
    }

    private void openDescriptionInput() {
        ItemStack staged = captureAndClearItemSlot();
        player.openMenu(anvilProvider(new TextInputMenu.Callback() {
            @Override
            public void onSubmit(ServerPlayer pl, String text) {
                reopen(pl, staged, price, text.isBlank() ? null : text);
            }

            @Override
            public void onCancel(ServerPlayer pl) {
                reopen(pl, staged, price, description);
            }
        }));
    }

    private MenuProvider anvilProvider(TextInputMenu.Callback callback) {
        return new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal("Escribe y pulsa Enter");
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                return new TextInputMenu(syncId, inv, player, callback);
            }
        };
    }

    private void reopen(ServerPlayer p, ItemStack staged, long newPrice, String newDescription) {
        p.openMenu(new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal(offerIndex >= 0 ? "Editar oferta" : "Nueva oferta");
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player pl) {
                return new ShopOfferEditorMenu(syncId, inv, p, shop, offerIndex, staged, newPrice, newDescription);
            }
        });
    }

    private void save() {
        ItemStack item = display.getItem(ITEM_SLOT);
        if (item.isEmpty()) {
            player.sendSystemMessage(Component.literal("§cPon el item que quieres vender en el slot central antes de guardar."));
            return;
        }
        if (offerIndex >= 0) {
            ShopOffer offer = shop.offers.get(offerIndex);
            offer.setItem(item.copy());
            offer.price = price;
            offer.description = description;
        } else {
            shop.offers.add(new ShopOffer(item.copy(), description, price));
        }
        ShopManager.save();
        display.setItem(ITEM_SLOT, ItemStack.EMPTY);
        player.sendSystemMessage(Component.literal("§aOferta guardada."));
        openShopEditor();
    }

    private void delete() {
        shop.offers.remove(offerIndex);
        ShopManager.save();
        display.setItem(ITEM_SLOT, ItemStack.EMPTY);
        player.sendSystemMessage(Component.literal("§aOferta eliminada."));
        openShopEditor();
    }

    private void cancel() {
        returnItemToPlayer();
        openShopEditor();
    }

    /**
     * Solo devuelve el item al jugador si venia de su propio inventario
     * (oferta nueva, offerIndex == -1) -- si se esta editando una oferta
     * ya existente, lo que hay en el slot es una copia de trabajo del
     * item ya en venta, no algo que el jugador haya puesto ahi; devolverlo
     * duplicaria el item de la tienda.
     */
    private void returnItemToPlayer() {
        if (offerIndex >= 0) {
            display.setItem(ITEM_SLOT, ItemStack.EMPTY);
            return;
        }
        ItemStack item = display.getItem(ITEM_SLOT);
        if (!item.isEmpty()) {
            if (!player.getInventory().add(item)) {
                player.drop(item, false);
            }
            display.setItem(ITEM_SLOT, ItemStack.EMPTY);
        }
    }

    private void openShopEditor() {
        player.openMenu(new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal("Editar tienda: " + shop.id);
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                return new ShopEditorMenu(syncId, inv, player, shop);
            }
        });
    }

    /**
     * Devuelve el item pendiente al inventario del jugador si el menu se
     * cierra sin pasar por guardar/cancelar/eliminar (p.ej. tecla Escape)
     * -- nunca se pierde, este contenedor es de usar y tirar, no persiste
     * nada por si mismo. Mismo criterio que returnItemToPlayer(): solo si
     * era una oferta nueva, para no duplicar el item de una oferta ya
     * existente que se estaba editando.
     */
    @Override
    public void removed(Player p) {
        super.removed(p);
        returnItemToPlayer();
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        return super.quickMoveStack(p, index);
    }

    @Override
    public boolean stillValid(Player p) {
        return true;
    }
}
