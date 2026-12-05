package es.sund.economy.gui;

import es.sund.economy.economy.EconomyManager;
import es.sund.economy.economy.ReconciliationService;
import es.sund.economy.numismatic.NumismaticBridge;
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

import java.util.List;

/**
 * Cajero (ATM): mueve dinero entre las monedas FISICAS del inventario y el
 * purse (cuenta) via NumismaticBridge, sin cartera intermedia. ChestMenu
 * vanilla de 3 filas (como el resto del mod, server-side puro).
 *
 * - Depositar: retira todas las monedas/money bags del inventario y las
 *   abona al purse.
 * - Retirar: pide una cantidad por el yunque vanilla (TextInputMenu) y la
 *   entrega como monedas fisicas descontandola del purse.
 *
 * Tras cada operacion se sincroniza el scoreboard (syncAfterGameChange),
 * igual que una compra o un /pay, para que el saldo mostrado y la web no
 * se desfasen.
 */
public class AtmMenu extends ChestMenu {

    private static final int ROWS = 3;
    private static final int SIZE = ROWS * 9;
    private static final int INFO_SLOT = 4;
    private static final int DEPOSIT_SLOT = 11;
    private static final int WITHDRAW_SLOT = 15;

    private final ServerPlayer player;
    private final SimpleContainer display;

    public AtmMenu(int syncId, Inventory playerInventory, ServerPlayer player) {
        super(MenuType.GENERIC_9x3, syncId, playerInventory, new SimpleContainer(SIZE), ROWS);
        this.player = player;
        this.display = (SimpleContainer) this.getContainer();
        render();
    }

    private void render() {
        for (int i = 0; i < SIZE; i++) {
            display.setItem(i, filler());
        }
        long purse = NumismaticBridge.purseValue(player);
        long physical = NumismaticBridge.inventoryCoinValue(player);
        display.setItem(INFO_SLOT, button(Items.GOLD_INGOT, "§eCajero", List.of(
                "§7En la cuenta: §f" + EconomyManager.PRINCIPAL.format(purse),
                "§7En monedas (inventario): §f" + EconomyManager.PRINCIPAL.format(physical),
                "§7Total: §f" + EconomyManager.PRINCIPAL.format(purse + physical))));
        display.setItem(DEPOSIT_SLOT, button(Items.HOPPER, "§aDepositar todo",
                List.of("§8Mete todas tus monedas fisicas en la cuenta")));
        display.setItem(WITHDRAW_SLOT, button(Items.DISPENSER, "§bRetirar...",
                List.of("§8Saca monedas fisicas de tu cuenta",
                        "§8(se te pedira la cantidad)")));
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
        if (slotId == DEPOSIT_SLOT) {
            deposit();
        } else if (slotId == WITHDRAW_SLOT) {
            openWithdrawInput();
        }
        // resto de slots (relleno / inventario del jugador) -- ignorar
    }

    private void deposit() {
        long deposited = NumismaticBridge.depositInventory(player);
        if (deposited <= 0) {
            player.sendSystemMessage(Component.literal("§cNo tienes monedas fisicas que depositar."));
            return;
        }
        ReconciliationService.syncAfterGameChange(player);
        TransactionLog.record("atm_deposit", player.getGameProfile().getName(), "cajero", deposited, "");
        player.sendSystemMessage(Component.literal("§aDepositado en tu cuenta: " + EconomyManager.PRINCIPAL.format(deposited) + "."));
        render();
    }

    private void openWithdrawInput() {
        player.openMenu(new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal("Cantidad a retirar");
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                return new TextInputMenu(syncId, inv, player, new TextInputMenu.Callback() {
                    @Override
                    public void onSubmit(ServerPlayer pl, String text) {
                        withdraw(text);
                        reopen(pl);
                    }

                    @Override
                    public void onCancel(ServerPlayer pl) {
                        reopen(pl);
                    }
                });
            }
        });
    }

    private void withdraw(String text) {
        long amount;
        try {
            amount = Long.parseLong(text.trim());
        } catch (NumberFormatException e) {
            player.sendSystemMessage(Component.literal("§cCantidad invalida. Escribe un numero, p.ej. 100."));
            return;
        }
        if (amount <= 0) {
            player.sendSystemMessage(Component.literal("§cLa cantidad tiene que ser mayor que 0."));
            return;
        }
        if (!NumismaticBridge.withdrawFromPurse(player, amount)) {
            player.sendSystemMessage(Component.literal("§cNo tienes esa cantidad en la cuenta (solo lo que tengas en el purse, no las monedas fisicas)."));
            return;
        }
        ReconciliationService.syncAfterGameChange(player);
        TransactionLog.record("atm_withdraw", player.getGameProfile().getName(), "cajero", amount, "");
        player.sendSystemMessage(Component.literal("§aRetirado de tu cuenta: " + EconomyManager.PRINCIPAL.format(amount) + "."));
    }

    private void reopen(ServerPlayer pl) {
        pl.openMenu(new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal("Cajero");
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                return new AtmMenu(syncId, inv, pl);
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
