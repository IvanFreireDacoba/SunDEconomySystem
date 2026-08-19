package es.sund.economy.economy;

import net.minecraft.network.chat.Component;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

import java.util.List;

/**
 * Registro de economias + acceso de bajo nivel al scoreboard real. La
 * economia principal es la unica que existe por ahora -- el resto de tags
 * (eventos, temporadas...) se añaden aqui cuando se pidan, el resto del
 * mod (comandos, reconciliacion de la principal, sync a MySQL via
 * SunDScoreSync) ya esta preparado para cualquier Economy generica.
 *
 * Los scores de scoreboard vanilla son int (32 bits), no long -- el saldo
 * real (purse+inventario) es un long, pero en la practica un valor que
 * excede Integer.MAX_VALUE (~2147 millones de raw, ~214748 SunBits de
 * oro) es un caso que no se espera en una economia de servidor real. Se
 * recorta (clamp) al escribir en el scoreboard en vez de lanzar una
 * excepcion, para no tirar el servidor por un caso extremo.
 */
public final class EconomyManager {

    public static final Economy PRINCIPAL = new Economy("p", "sunbit", "SunBit", "SunBits", true);

    public static final List<Economy> ALL = List.of(PRINCIPAL);

    public static Economy byTag(String tag) {
        return ALL.stream().filter(e -> e.tag().equals(tag)).findFirst().orElse(null);
    }

    public static Objective objective(ServerScoreboard scoreboard, Economy economy) {
        return getOrCreate(scoreboard, economy.objectiveName(), Component.literal(economy.plural()));
    }

    private static Objective shadowObjective(ServerScoreboard scoreboard, Economy economy) {
        return getOrCreate(scoreboard, economy.shadowObjectiveName(), Component.literal(economy.shadowObjectiveName()));
    }

    private static Objective getOrCreate(ServerScoreboard scoreboard, String name, Component displayName) {
        Objective existing = scoreboard.getObjective(name);
        if (existing != null) {
            return existing;
        }
        return scoreboard.addObjective(name, ObjectiveCriteria.DUMMY, displayName, ObjectiveCriteria.RenderType.INTEGER);
    }

    /**
     * true si el jugador ya tiene una entrada real en el objective
     * principal de esa economia -- false para un jugador que nunca ha
     * sido visto por este mod (nuevo de verdad, o el mod se instalo
     * despues de que el jugador ya existiera). getOrCreatePlayerScore
     * (usado por getScore/setScore) crea la entrada sola con valor 0 en
     * cuanto se llama, asi que esta comprobacion tiene que hacerse ANTES
     * de leer/escribir nada -- ver ReconciliationService.reconcile().
     */
    public static boolean hasScore(ServerScoreboard scoreboard, Economy economy, String playerName) {
        return scoreboard.hasPlayerScore(playerName, objective(scoreboard, economy));
    }

    public static long getScore(ServerScoreboard scoreboard, Economy economy, String playerName) {
        return scoreboard.getOrCreatePlayerScore(playerName, objective(scoreboard, economy)).getScore();
    }

    public static void setScore(ServerScoreboard scoreboard, Economy economy, String playerName, long value) {
        scoreboard.getOrCreatePlayerScore(playerName, objective(scoreboard, economy)).setScore(clampToInt(value));
    }

    public static long getShadow(ServerScoreboard scoreboard, Economy economy, String playerName) {
        return scoreboard.getOrCreatePlayerScore(playerName, shadowObjective(scoreboard, economy)).getScore();
    }

    public static void setShadow(ServerScoreboard scoreboard, Economy economy, String playerName, long value) {
        scoreboard.getOrCreatePlayerScore(playerName, shadowObjective(scoreboard, economy)).setScore(clampToInt(value));
    }

    private static int clampToInt(long value) {
        if (value > Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        if (value < Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        return (int) value;
    }

    private EconomyManager() {
    }
}
