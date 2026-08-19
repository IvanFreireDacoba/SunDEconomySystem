package es.sund.economy.economy;

/**
 * Una economia: objective de scoreboard "sundeco_<tag>:<currencyName>".
 * "p" es la unica economia PRINCIPAL (coinBacked=true, respaldada por
 * purse+inventario via Numismatic Overhaul, reconciliada por
 * ReconciliationService). Cualquier otro tag es una economia secundaria,
 * puramente virtual (puntos de scoreboard libres, sin respaldo en items,
 * fuera del alcance de tiendas/pagos salvo que se pida explicitamente).
 */
public record Economy(String tag, String currencyName, String singular, String plural, boolean coinBacked) {

    public String objectiveName() {
        return "sundeco_" + tag + ":" + currencyName;
    }

    /**
     * Objective "sombra" (nunca se muestra ni se toca a mano) donde
     * SunDEconomySystem guarda el ultimo valor que EL MISMO escribio en
     * objectiveName() -- comparar contra este valor es como se detecta un
     * cambio externo (la web escribiendo directamente en MySQL, bajado
     * despues por ScoreboardSync) frente a un cambio que ya reconciliamos
     * nosotros mismos. Ver ReconciliationService.
     */
    public String shadowObjectiveName() {
        return "sundeco_" + tag + ":" + currencyName + "__lastsync";
    }

    public String format(long value) {
        return value + " " + (value == 1 ? singular : plural);
    }
}
