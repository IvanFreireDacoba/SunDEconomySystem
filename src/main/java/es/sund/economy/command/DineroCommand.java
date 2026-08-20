package es.sund.economy.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import es.sund.economy.economy.EconomyManager;
import es.sund.economy.numismatic.NumismaticBridge;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** /dinero -- el jugador consulta su propio saldo real (purse + monedas sueltas + money bags). */
public final class DineroCommand {

    private DineroCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("dinero").executes(DineroCommand::dinero));
    }

    private static int dinero(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        long balance = NumismaticBridge.totalBalance(player);
        player.sendSystemMessage(Component.literal("§eTienes §f" + EconomyManager.PRINCIPAL.format(balance) + "§e."));
        return 1;
    }
}
