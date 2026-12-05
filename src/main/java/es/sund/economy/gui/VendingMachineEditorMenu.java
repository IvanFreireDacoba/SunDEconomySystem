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
 * Editor de una maquina expendedora (dueño u op, con click derecho
 * agachado). Fila superior: activar/desactivar + info + "nueva oferta".
 * Debajo, un item real por oferta (click para editarla en
 * VendingOfferEditorMenu). Misma filosofia que ShopEditorMenu (ChestMenu
 * vanilla, sin mod de cliente) pero sobre las ofertas del block-entity.
 */
public class VendingMachineEditorMenu extends ChestMenu {

    private static final int ROWS = 6;
    private static final int SIZE = ROWS * 9;
    private static final int TOGGLE_SLOT = 0;
    private static final int INFO_SLOT = 4;
    private static final int NEW_OFFER_SLOT = 8;
    private static final int CONTENT_START = 9;

    private final ServerPlayer player;
    private final VendingMachineBlockEntity machine;
    private final SimpleContainer display;

    public VendingMachineEditorMenu(int syncId, Inventory playerInventory, ServerPlayer player, VendingMachineBlockEntity machine) {
        super(MenuType.GENERIC_9x6, syncId, playerInventory, new SimpleContainer(SIZE), ROWS);
        this.player = player;
        this.machine = machine;
        this.display = (SimpleContainer) this.getContainer();
        render();
    }

    private void render() {
        for (int i = 0; i < SIZE; i++) {
            display.setItem(i, filler());
        }
        display.setItem(TOGGLE_SLOT, button(machine.isEnabled() ? Items.LIME_DYE : Items.RED_DYE,
                machine.isEnabled() ? "§aExpendedora activada" : "§cExpendedora desactivada",
                List.of("§8Click para " + (machine.isEnabled() ? "desactivar" : "activar"))));
        display.setItem(INFO_SLOT, button(Items.BOOK, "§eInfo",
                List.of("§7Dueño: §f" + (machine.getOwnerName() != null ? machine.getOwnerName() : "(sin dueño)"),
                        "§7" + machine.getOffers().size() + " oferta(s)")));
        display.setItem(NEW_OFFER_SLOT, button(Items.EMERALD, "§a+ Nueva oferta", List.of("§8Click para añadir una oferta")));

        int slot = CONTENT_START;
        for (ShopOffer offer : machine.getOffers()) {
            if (slot >= SIZE) {
                break;
            }
            display.setItem(slot, offerPreview(offer));
            slot++;
        }
        this.broadcastChanges();
    }

    private static ItemStack offerPreview(ShopOffer offer) {
        ItemStack stack = offer.getItem().copy();
        if (stack.isEmpty()) {
            stack = new ItemStack(Items.BARRIER);
        }
        appendLore(stack, List.of(
                "§ePrecio: §f" + EconomyManager.PRINCIPAL.format(offer.price),
                offer.isInfinite() ? "§7Stock: ilimitado" : "§7Stock: " + offer.stock,
                "§8Click para editar"));
        return stack;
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
        if (slotId >= SIZE || slotId < 0) {
            return;
        }
        if (slotId == TOGGLE_SLOT) {
            machine.setEnabled(!machine.isEnabled());
            render();
            return;
        }
        if (slotId == NEW_OFFER_SLOT) {
            openOfferEditor(-1);
            return;
        }
        if (slotId >= CONTENT_START) {
            int index = slotId - CONTENT_START;
            if (index < machine.getOffers().size()) {
                openOfferEditor(index);
            }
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
                return new VendingOfferEditorMenu(syncId, inv, player, machine, offerIndex);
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
