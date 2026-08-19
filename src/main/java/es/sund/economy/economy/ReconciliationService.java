package es.sund.economy.economy;

import es.sund.economy.SunDEconomySystem;
import es.sund.economy.numismatic.NumismaticBridge;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;

/**
 * Mantiene sundeco_p:sunbit siempre igual a purse+inventario real del
 * jugador (invariante del diseño), en las dos direcciones:
 *
 * - Cambio originado en el juego (villager trading, loot, drops, o
 *   cualquier otra via de Numismatic Overhaul que SunDEconomySystem no
 *   controla directamente): el scoreboard se queda desfasado respecto al
 *   total real -- se detecta porque el scoreboard sigue igual a lo ultimo
 *   que ESTE mod escribio (shadow == scoreboard), y se corrige
 *   sobreescribiendo el scoreboard con el total real.
 * - Cambio originado fuera del juego (la web escribe sundeco_p:sunbit
 *   directamente en MySQL, ScoreboardSync lo baja al scoreboard del
 *   servidor): se detecta porque el scoreboard YA NO coincide con lo
 *   ultimo que este mod escribio (shadow != scoreboard) -- la diferencia
 *   se aplica al purse/inventario real (bajada = cobro en cascada, subida
 *   = abono directo al purse).
 *
 * Se ejecuta al hacer login (cubre todo lo que paso offline) y en un poll
 * periodico corto mientras el jugador esta online (cubre trading/loot/
 * drops en tiempo real) -- ver SunDEconomySystem para el cableado de
 * ambos disparadores.
 */
public final class ReconciliationService {

    public static void reconcile(ServerPlayer player) {
        Economy economy = EconomyManager.PRINCIPAL;
        ServerScoreboard scoreboard = player.getServer().getScoreboard();
        String name = player.getGameProfile().getName();

        if (!EconomyManager.hasScore(scoreboard, economy, name)) {
            // Jugador nuevo de verdad (o el mod se instalo despues de que ya
            // existiera en el servidor): no hay "ultimo valor conocido" con
            // el que comparar todavia, asi que no tiene sentido pasar por la
            // logica de diff de mas abajo -- se crea el objective/score
            // directamente con el saldo real (purse+inventario, lo que
            // Numismatic Overhaul le haya dado de salida a ese jugador).
            long initial = NumismaticBridge.totalBalance(player);
            EconomyManager.setScore(scoreboard, economy, name, initial);
            EconomyManager.setShadow(scoreboard, economy, name, initial);
            SunDEconomySystem.LOGGER.info("[SunDEconomySystem] {} inicializado para {} ({}).",
                    economy.objectiveName(), name, economy.format(initial));
            return;
        }

        long scoreboardValue = EconomyManager.getScore(scoreboard, economy, name);
        long lastKnown = EconomyManager.getShadow(scoreboard, economy, name);

        if (scoreboardValue == lastKnown) {
            // Sin cambios externos desde la ultima reconciliacion -- recalcular
            // desde la fuente real por si Numismatic Overhaul movio dinero por
            // su cuenta (villagers, loot, drops...) sin pasar por este mod.
            long realTotal = NumismaticBridge.totalBalance(player);
            EconomyManager.setScore(scoreboard, economy, name, realTotal);
            EconomyManager.setShadow(scoreboard, economy, name, realTotal);
            return;
        }

        long diff = scoreboardValue - lastKnown;
        if (diff > 0) {
            // Ingreso desde fuera del juego (recompensa web, reembolso...):
            // se abona al purse, nunca se generan monedas fisicas.
            NumismaticBridge.abonar(player, diff);
            EconomyManager.setShadow(scoreboard, economy, name, scoreboardValue);
            return;
        }

        // diff < 0: compra hecha desde la web con moneda ingame -- cobrar la
        // diferencia con la misma cascada purse -> monedas sueltas -> money
        // bags que usa una tienda normal.
        long toCharge = -diff;
        boolean charged = NumismaticBridge.cobrar(player, toCharge);
        if (charged) {
            EconomyManager.setShadow(scoreboard, economy, name, scoreboardValue);
            return;
        }

        // Deficit real: el jugador no tiene suficiente ni siquiera sumando
        // purse+inventario para cubrir lo que la web ya desconto. No se deja
        // el scoreboard en un numero que el juego no puede respaldar --
        // se revierte al total real disponible y se avisa en el log del
        // servidor para que el admin lo revise (posible desfase real entre
        // web y juego, o el jugador gasto monedas fisicas sin que constara).
        long realTotal = NumismaticBridge.totalBalance(player);
        EconomyManager.setScore(scoreboard, economy, name, realTotal);
        EconomyManager.setShadow(scoreboard, economy, name, realTotal);
        SunDEconomySystem.LOGGER.warn(
                "[SunDEconomySystem] Deficit de reconciliacion para {}: la web esperaba descontar {} {} mas de los que tenia (solo tenia {} {} en total). "
                        + "Saldo revertido al total real disponible ({} {}), revisar manualmente.",
                name, toCharge, economy.currencyName(), realTotal, economy.currencyName(), realTotal, economy.currencyName());
    }

    /**
     * Cambio originado en el juego (pago entre jugadores, compra en
     * tienda...): SunDEconomySystem ya modifico el purse/inventario via
     * NumismaticBridge, esto solo actualiza sundeco_p:sunbit (y su
     * sombra) al nuevo total real en el mismo tick, sin esperar al
     * siguiente poll periodico.
     */
    public static void syncAfterGameChange(ServerPlayer player) {
        Economy economy = EconomyManager.PRINCIPAL;
        ServerScoreboard scoreboard = player.getServer().getScoreboard();
        String name = player.getGameProfile().getName();
        long realTotal = NumismaticBridge.totalBalance(player);
        EconomyManager.setScore(scoreboard, economy, name, realTotal);
        EconomyManager.setShadow(scoreboard, economy, name, realTotal);
    }

    private ReconciliationService() {
    }
}
