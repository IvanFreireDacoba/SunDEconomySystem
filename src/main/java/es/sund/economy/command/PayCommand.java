package es.sund.economy.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.context.CommandContext;
import es.sund.economy.economy.EconomyManager;
import es.sund.economy.economy.ReconciliationService;
import es.sund.economy.numismatic.NumismaticBridge;
import es.sund.economy.transaction.TransactionLog;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** /pay | /pagar <jugador> <cantidad> -- pago directo entre jugadores, ver diseño (SunDEconomySystem.md). */
public final class PayCommand {

    private PayCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(build("pay"));
        dispatcher.register(build("pagar"));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> build(String literal) {
        return Commands.literal(literal)
                .then(Commands.argument("jugador", EntityArgument.player())
                        .then(Commands.argument("cantidad", LongArgumentType.longArg(1))
                                .executes(PayCommand::pay)));
    }

    private static int pay(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer sender = ctx.getSource().getPlayerOrException();
        ServerPlayer target = EntityArgument.getPlayer(ctx, "jugador");
        long amount = LongArgumentType.getLong(ctx, "cantidad");

        if (sender == target) {
            ctx.getSource().sendFailure(Component.literal("No puedes pagarte a ti mismo."));
            return 0;
        }
        if (!NumismaticBridge.tieneSaldo(sender, amount)) {
            ctx.getSource().sendFailure(Component.literal("No tienes suficiente saldo."));
            return 0;
        }
        if (!NumismaticBridge.cobrar(sender, amount)) {
            ctx.getSource().sendFailure(Component.literal("No se ha podido completar el cobro."));
            return 0;
        }
        NumismaticBridge.abonar(target, amount);
        ReconciliationService.syncAfterGameChange(sender);
        ReconciliationService.syncAfterGameChange(target);
        TransactionLog.record("pay", sender.getGameProfile().getName(), target.getGameProfile().getName(), amount, "");

        String formatted = EconomyManager.PRINCIPAL.format(amount);
        sender.sendSystemMessage(Component.literal("§aHas pagado " + formatted + " a " + target.getGameProfile().getName() + "."));
        target.sendSystemMessage(Component.literal("§aHas recibido " + formatted + " de " + sender.getGameProfile().getName() + "."));
        return 1;
    }
}
