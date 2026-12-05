package es.sund.economy.gui;

import es.sund.economy.block.VendingMachineBlockEntity;
import es.sund.economy.economy.EconomyManager;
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
 * Alta/edicion de UNA oferta de una maquina expendedora. Mismo patron que
 * ShopOfferEditorMenu (item real en un slot, precio a golpes de boton,
 * descripcion via yunque vanilla -- ver TextInputMenu), mas una rejilla de
 * STOCK: a diferencia de las tiendas (donde el stock se ajusta por
 * comando), aqui la expendedora es de autoservicio con stock finito y se
 * edita en la propia GUI. offerIndex = -1 significa "oferta nueva".
 *
 * El estado en curso (item/precio/stock/descripcion) viaja por los
 * constructores entre instancias, igual que en ShopOfferEditorMenu, porque
 * cada openMenu crea una instancia nueva (no se puede "reabrir la misma").
 * La persistencia es el NBT del block-entity (machine.markDirty()), no el
 * JSON de ShopManager.
 */
public class VendingOfferEditorMenu extends ChestMenu {

    private static final int ROWS = 6;
    private static final int SIZE = ROWS * 9;
    private static final int ITEM_SLOT = 4;
    private static final int PRICE_INFO_SLOT = 6;
    private static final long[] PRICE_STEPS = {10000, 1000, 100, 1};
    private static final int[] PRICE_ADD_SLOTS = {11, 12, 13, 14};
    private static final int[] PRICE_SUB_SLOTS = {20, 21, 22, 23};
    private static final int STOCK_INFO_SLOT = 29;
    private static final int STOCK_ADD_1 = 30;
    private static final int STOCK_ADD_16 = 31;
    private static final int STOCK_SUB_1 = 32;
    private static final int STOCK_SUB_16 = 33;
    private static final int STOCK_INFINITE = 34;
    private static final int DESCRIPTION_BUTTON = 40;
    private static final int SAVE_BUTTON = 47;
    private static final int DELETE_BUTTON = 49;
    private static final int CANCEL_BUTTON = 51;

    private final ServerPlayer player;
    private final VendingMachineBlockEntity machine;
    private final int offerIndex;
    private final SimpleContainer display;

    private long price;
    private int stock;
    private String description;

    /** Primera apertura -- carga desde la oferta real (o vacio, si offerIndex es -1). */
    public VendingOfferEditorMenu(int syncId, Inventory playerInventory, ServerPlayer player, VendingMachineBlockEntity machine, int offerIndex) {
        this(syncId, playerInventory, player, machine, offerIndex,
                offerIndex >= 0 ? machine.getOffers().get(offerIndex).getItem() : ItemStack.EMPTY,
                offerIndex >= 0 ? machine.getOffers().get(offerIndex).price : 0,
                offerIndex >= 0 ? machine.getOffers().get(offerIndex).stock : 0,
                offerIndex >= 0 ? machine.getOffers().get(offerIndex).description : null);
    }

    /** Reapertura tras el yunque de descripcion -- con el estado en curso ya capturado. */
    public VendingOfferEditorMenu(int syncId, Inventory playerInventory, ServerPlayer player, VendingMachineBlockEntity machine, int offerIndex,
                                  ItemStack stagedItem, long stagedPrice, int stagedStock, String stagedDescription) {
        super(MenuType.GENERIC_9x6, syncId, playerInventory, new SimpleContainer(SIZE), ROWS);
        this.player = player;
        this.machine = machine;
        this.offerIndex = offerIndex;
        this.display = (SimpleContainer) this.getContainer();
        this.price = stagedPrice;
        this.stock = stagedStock;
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
        display.setItem(STOCK_INFO_SLOT, button(Items.CHEST,
                "§bStock: §f" + (stock < 0 ? "ilimitado" : stock), List.of()));
        display.setItem(STOCK_ADD_1, button(Items.LIME_STAINED_GLASS_PANE, "§a+1", List.of()));
        display.setItem(STOCK_ADD_16, button(Items.LIME_STAINED_GLASS_PANE, "§a+16", List.of()));
        display.setItem(STOCK_SUB_1, button(Items.RED_STAINED_GLASS_PANE, "§c-1", List.of()));
        display.setItem(STOCK_SUB_16, button(Items.RED_STAINED_GLASS_PANE, "§c-16", List.of()));
        display.setItem(STOCK_INFINITE, button(Items.ENDER_PEARL, "§dStock ilimitado",
                List.of("§8Click para alternar stock ilimitado / finito")));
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
        switch (slotId) {
            case STOCK_ADD_1 -> changeStock(1);
            case STOCK_ADD_16 -> changeStock(16);
            case STOCK_SUB_1 -> changeStock(-1);
            case STOCK_SUB_16 -> changeStock(-16);
            case STOCK_INFINITE -> {
                stock = stock < 0 ? 0 : -1;
                render();
            }
            case DESCRIPTION_BUTTON -> openDescriptionInput();
            case SAVE_BUTTON -> save();
            case DELETE_BUTTON -> {
                if (offerIndex >= 0) {
                    delete();
                }
            }
            case CANCEL_BUTTON -> cancel();
            default -> {
                // relleno -- ignorar
            }
        }
    }

    private void changeStock(int delta) {
        if (stock < 0) {
            // estaba ilimitado -- pasar a finito empezando en 0 antes de sumar/restar
            stock = 0;
        }
        stock = Math.max(0, stock + delta);
        render();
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
                reopen(pl, staged, price, stock, text.isBlank() ? null : text);
            }

            @Override
            public void onCancel(ServerPlayer pl) {
                reopen(pl, staged, price, stock, description);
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

    private void reopen(ServerPlayer p, ItemStack staged, long newPrice, int newStock, String newDescription) {
        p.openMenu(new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal(offerIndex >= 0 ? "Editar oferta" : "Nueva oferta");
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player pl) {
                return new VendingOfferEditorMenu(syncId, inv, p, machine, offerIndex, staged, newPrice, newStock, newDescription);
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
            ShopOffer offer = machine.getOffers().get(offerIndex);
            offer.setItem(item.copy());
            offer.price = price;
            offer.stock = stock;
            offer.description = description;
        } else {
            ShopOffer offer = new ShopOffer(item.copy(), description, price);
            offer.stock = stock;
            machine.getOffers().add(offer);
        }
        machine.markDirty();
        display.setItem(ITEM_SLOT, ItemStack.EMPTY);
        player.sendSystemMessage(Component.literal("§aOferta guardada."));
        openMachineEditor();
    }

    private void delete() {
        machine.getOffers().remove(offerIndex);
        machine.markDirty();
        display.setItem(ITEM_SLOT, ItemStack.EMPTY);
        player.sendSystemMessage(Component.literal("§aOferta eliminada."));
        openMachineEditor();
    }

    private void cancel() {
        returnItemToPlayer();
        openMachineEditor();
    }

    /**
     * Solo devuelve el item al jugador si venia de su propio inventario
     * (oferta nueva, offerIndex == -1) -- al editar una oferta existente lo
     * que hay en el slot es una copia de trabajo, devolverla duplicaria el
     * item. Mismo criterio que ShopOfferEditorMenu.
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

    private void openMachineEditor() {
        player.openMenu(new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal("Expendedora (editar)");
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                return new VendingMachineEditorMenu(syncId, inv, player, machine);
            }
        });
    }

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
