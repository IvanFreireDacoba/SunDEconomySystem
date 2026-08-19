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
 * normal) + botones para precio y descripcion, que abren TextInputMenu
 * (yunque vanilla, ver esa clase) para escribir texto libre sin ningun
 * mod de cliente. offerIndex = -1 significa "oferta nueva".
 *
 * El estado que se esta editando (item/precio/descripcion) se pasa a
 * mano de una instancia de este menu a la siguiente en cada
 * transicion (abrir el yunque de precio, volver, etc.) -- cada
 * player.openMenu(...) crea una instancia nueva de verdad, no hay forma
 * de "reabrir la misma", asi que el estado en curso viaja por los
 * constructores en vez de vivir solo en campos de instancia.
 */
public class ShopOfferEditorMenu extends ChestMenu {

    private static final int ROWS = 3;
    private static final int SIZE = ROWS * 9;
    private static final int ITEM_SLOT = 4;
    private static final int PRICE_BUTTON = 10;
    private static final int DESCRIPTION_BUTTON = 12;
    private static final int SAVE_BUTTON = 14;
    private static final int DELETE_BUTTON = 16;
    private static final int CANCEL_BUTTON = 22;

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

    /** Reapertura tras un yunque de texto -- con el estado en curso ya capturado. */
    public ShopOfferEditorMenu(int syncId, Inventory playerInventory, ServerPlayer player, Shop shop, int offerIndex,
                                ItemStack stagedItem, long stagedPrice, String stagedDescription) {
        super(MenuType.GENERIC_9x3, syncId, playerInventory, new SimpleContainer(SIZE), ROWS);
        this.player = player;
        this.shop = shop;
        this.offerIndex = offerIndex;
        this.display = (SimpleContainer) this.getContainer();
        this.price = stagedPrice;
        this.description = stagedDescription;
        if (stagedItem != null && !stagedItem.isEmpty()) {
            display.setItem(ITEM_SLOT, stagedItem.copy());
        }
        renderButtons();
    }

    private void renderButtons() {
        for (int i = 0; i < SIZE; i++) {
            if (i != ITEM_SLOT && i != PRICE_BUTTON && i != DESCRIPTION_BUTTON && i != SAVE_BUTTON
                    && i != DELETE_BUTTON && i != CANCEL_BUTTON) {
                display.setItem(i, filler());
            }
        }
        display.setItem(PRICE_BUTTON, button(Items.PAPER, "§ePrecio: §f" + EconomyManager.PRINCIPAL.format(price),
                List.of("§8Click para escribir un precio nuevo")));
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
        if (slotId == PRICE_BUTTON) {
            openPriceInput();
        } else if (slotId == DESCRIPTION_BUTTON) {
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

    private void openPriceInput() {
        ItemStack staged = captureAndClearItemSlot();
        player.openMenu(anvilProvider((pl, text) -> {
            long parsed;
            try {
                parsed = Long.parseLong(text.trim());
                if (parsed < 0) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                pl.sendSystemMessage(Component.literal("§cPrecio invalido -- tiene que ser un numero entero, 0 o mayor."));
                parsed = price;
            }
            reopen(pl, staged, parsed, description);
        }));
    }

    private void openDescriptionInput() {
        ItemStack staged = captureAndClearItemSlot();
        player.openMenu(anvilProvider((pl, text) ->
                reopen(pl, staged, price, text.isBlank() ? null : text)));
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
        display.setItem(ITEM_SLOT, ItemStack.EMPTY);
        openShopEditor();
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
     * nada por si mismo.
     */
    @Override
    public void removed(Player p) {
        super.removed(p);
        ItemStack leftover = display.getItem(ITEM_SLOT);
        if (!leftover.isEmpty()) {
            if (!p.getInventory().add(leftover)) {
                p.drop(leftover, false);
            }
            display.setItem(ITEM_SLOT, ItemStack.EMPTY);
        }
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
