package es.sund.economy;

import es.sund.economy.block.ModRegistry;
import es.sund.economy.command.DineroCommand;
import es.sund.economy.command.NpcShopCommand;
import es.sund.economy.command.PayCommand;
import es.sund.economy.command.SunDEcoSystemCommand;
import es.sund.economy.economy.ReconciliationService;
import es.sund.economy.shop.ShopManager;
import es.sund.economy.transaction.TransactionLog;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SunDEconomySystem implements ModInitializer {

    public static final String MOD_ID = "sundeconomysystem";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** Cada cuantos ticks corre el poll de reconciliacion (200 ticks = 10s, "poll periodico corto"). */
    private static final int RECONCILE_POLL_INTERVAL_TICKS = 200;

    private int tickCounter = 0;

    @Override
    public void onInitialize() {
        ModRegistry.register();

        ServerLifecycleEvents.SERVER_STARTED.register(ShopManager::load);
        ServerLifecycleEvents.SERVER_STARTED.register(TransactionLog::load);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ShopManager.save());
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> TransactionLog.save());

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            PayCommand.register(dispatcher);
            DineroCommand.register(dispatcher);
            SunDEcoSystemCommand.register(dispatcher);
            NpcShopCommand.register(dispatcher);
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                ReconciliationService.reconcile(handler.getPlayer()));

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            tickCounter++;
            if (tickCounter < RECONCILE_POLL_INTERVAL_TICKS) {
                return;
            }
            tickCounter = 0;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                ReconciliationService.reconcile(player);
            }
        });

        LOGGER.info("[SunDEconomySystem] cargado");
    }
}
