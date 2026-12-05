package es.sund.economy.numismatic;

import com.glisco.numismaticoverhaul.ModComponents;
import com.glisco.numismaticoverhaul.currency.Currency;
import com.glisco.numismaticoverhaul.currency.CurrencyComponent;
import com.glisco.numismaticoverhaul.currency.CurrencyHelper;
import com.glisco.numismaticoverhaul.item.CoinItem;
import com.glisco.numismaticoverhaul.item.MoneyBagItem;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Capa de acceso a la API real de Numismatic Overhaul (verificado con
 * javap contra el jar real numismatic-overhaul-0.2.18+1.20.jar, el mismo
 * ya desplegado en SunD Origins -- ver gradle.properties). SunDEconomySystem
 * nunca reimplementa monedas/purse/money bags, solo lee y escribe sobre
 * esta API.
 *
 * Las tres "ubicaciones" del dinero de un jugador (mismo orden que usa
 * cobrar()): purse (CurrencyComponent, un solo long), monedas sueltas en
 * el inventario (bronze/silver/gold_coin) y money bags (money_bag, valor
 * combinado en NBT). El saldo total real es siempre la suma de las tres.
 */
public final class NumismaticBridge {

    /** Indices del array Values de un money bag combinado, mismo orden que el enum Currency. */
    private static final int BRONZE = 0;
    private static final int SILVER = 1;
    private static final int GOLD = 2;

    public static CurrencyComponent purse(Player player) {
        return ModComponents.CURRENCY.get(player);
    }

    /** Saldo total real de un jugador = purse + monedas sueltas + money bags del inventario. */
    public static long totalBalance(Player player) {
        return purse(player).getValue() + CurrencyHelper.getMoneyInInventory(player, false);
    }

    public static boolean tieneSaldo(Player player, long precio) {
        return totalBalance(player) >= precio;
    }

    /** Saldo del purse (cuenta bancaria), sin contar monedas fisicas sueltas ni money bags. */
    public static long purseValue(Player player) {
        return purse(player).getValue();
    }

    /** Valor de las monedas/money bags FISICAS del inventario (sin tocarlas) -- para mostrarlo en el cajero. */
    public static long inventoryCoinValue(Player player) {
        return CurrencyHelper.getMoneyInInventory(player, false);
    }

    /**
     * Cajero -- DEPOSITAR: retira todas las monedas/money bags fisicas del
     * inventario y las abona al purse (cuenta). Reutiliza la propia API de
     * Numismatic Overhaul (getMoneyInInventory con delete=true cuenta y
     * elimina en una pasada), nunca reimplementa el recuento de monedas.
     *
     * @return cuanto se deposito (0 si no habia monedas fisicas).
     */
    public static long depositInventory(Player player) {
        long value = CurrencyHelper.getMoneyInInventory(player, true);
        if (value > 0) {
            purse(player).modify(value);
        }
        return value;
    }

    /**
     * Cajero -- RETIRAR: descuenta del purse (cuenta) y entrega esa
     * cantidad como monedas fisicas al inventario (offerAsCoins, la misma
     * via que usa Numismatic Overhaul, que deja caer al suelo lo que no
     * quepa). Solo toca el purse -- retirar es, por definicion, sacar de la
     * cuenta, no de lo que ya es fisico.
     *
     * @return true si se retiro; false si el purse no llega a cubrir la
     * cantidad.
     */
    public static boolean withdrawFromPurse(Player player, long amount) {
        if (amount <= 0) {
            return false;
        }
        CurrencyComponent purse = purse(player);
        if (purse.getValue() < amount) {
            return false;
        }
        purse.modify(-amount);
        CurrencyHelper.offerAsCoins(player, amount);
        return true;
    }

    /**
     * Abona directamente al purse -- nunca genera monedas fisicas para
     * quien recibe, tal y como pide el diseño (evita inflar el
     * inventario en pagos/recompensas).
     */
    public static void abonar(Player player, long cantidad) {
        purse(player).modify(cantidad);
    }

    /**
     * Cobra el precio en cascada de 3 niveles estrictos -- cada nivel solo
     * se toca si el anterior no alcanzo (pedido explicito: no usar
     * CurrencyHelper.deductFromInventory tal cual, mezcla monedas sueltas
     * y money bags sin respetar este orden):
     * 1. Purse.
     * 2. Monedas sueltas del inventario (sin tocar money bags).
     * 3. Money bags (reescribiendo su Values si sobra remanente en la
     *    ultima que se toca, en vez de destruirla entera).
     *
     * Usa el sistema de transacciones del propio CurrencyComponent
     * (pushTransaction/popTransaction) para poder revertir el purse si
     * los niveles 2/3 no llegan a cubrir el precio -- nunca deja el purse
     * a medio cobrar.
     *
     * @return true si el precio se cubrio por completo (y ya se ha
     * descontado de verdad); false si no habia saldo suficiente, en cuyo
     * caso NO se ha tocado nada (transaccion abortada por completo).
     */
    public static boolean cobrar(Player player, long precio) {
        if (precio <= 0) {
            return true;
        }
        if (!tieneSaldo(player, precio)) {
            return false;
        }

        CurrencyComponent purse = purse(player);
        long remaining = precio;

        purse.pushTransaction(purse.getValue());
        long fromPurse = Math.min(remaining, purse.getValue());
        purse.modify(-fromPurse);
        remaining -= fromPurse;

        if (remaining > 0) {
            remaining = deductLooseCoins(player, remaining);
        }
        if (remaining > 0) {
            remaining = deductMoneyBags(player, remaining);
        }

        if (remaining > 0) {
            // No debería pasar nunca (tieneSaldo ya confirmo el total), pero
            // si un evento concurrente vacio el inventario a mitad, revertir
            // el purse en vez de dejar un cobro parcial silencioso.
            purse.modify(fromPurse);
            purse.popTransaction();
            return false;
        }

        purse.popTransaction();
        return true;
    }

    /** Nivel 2: solo bronze_coin/silver_coin/gold_coin, nunca money_bag. */
    private static long deductLooseCoins(Player player, long remaining) {
        NonNullList<ItemStack> inventory = player.getInventory().items;

        // De mayor a menor denominacion (GOLD, SILVER, BRONZE) para dejar
        // el remanente mas fino posible a las monedas de bronce (y, si aun
        // asi no alcanza, a los money bags del nivel 3).
        for (Currency currency : new Currency[]{Currency.GOLD, Currency.SILVER, Currency.BRONZE}) {
            if (remaining <= 0) {
                break;
            }
            long unitValue = currency.getRawValue(1);
            for (int slot = 0; slot < inventory.size() && remaining > 0; slot++) {
                ItemStack stack = inventory.get(slot);
                if (!(stack.getItem() instanceof CoinItem coin) || coin.currency != currency) {
                    continue;
                }
                long affordable = Math.min(stack.getCount(), remaining / unitValue);
                if (affordable <= 0) {
                    continue;
                }
                stack.shrink((int) affordable);
                remaining -= affordable * unitValue;
            }
        }
        return remaining;
    }

    /**
     * Nivel 3: money bags. Estrategia en dos pasos, pensada para funcionar
     * tanto con bolsas "combinadas" (Values[] por denominacion) como con
     * bolsas de un solo Value (creadas via MoneyBagItem.create, sin
     * desglose) -- getValue(stack) da el total real en ambos casos, es la
     * misma API que ya usa CurrencyHelper internamente, asi que es fiable
     * pase lo que pase con la representacion NBT exacta de cada bolsa:
     *
     * 1. Si una UNICA bolsa combinada alcanza para cubrir el resto,
     *    intentar reescribir su Values restando el desglose exacto (da
     *    cambio en la propia bolsa, no la destruye). Si esa bolsa no es
     *    combinada, o no existe una combinacion exacta con sus
     *    denominaciones disponibles (p.ej. una bolsa de un solo billete de
     *    oro y hace falta un resto menor), cae al paso 2.
     * 2. Vaciar bolsas enteras (por valor total) hasta cubrir el resto; si
     *    la ultima bolsa consumida se pasa, devolver el sobrante como
     *    monedas sueltas (CurrencyHelper.offerAsCoins) -- exactamente el
     *    fallback que contempla el diseño.
     */
    private static long deductMoneyBags(Player player, long remaining) {
        NonNullList<ItemStack> inventory = player.getInventory().items;

        for (int slot = 0; slot < inventory.size() && remaining > 0; slot++) {
            ItemStack stack = inventory.get(slot);
            if (!(stack.getItem() instanceof MoneyBagItem bag) || stack.isEmpty()) {
                continue;
            }
            if (bag.getValue(stack) < remaining) {
                continue;
            }
            long[] values = bag.getCombinedValue(stack);
            if (values == null || values.length < 3) {
                continue;
            }
            long[] used = decompose(remaining, values);
            if (used == null) {
                continue;
            }
            values[BRONZE] -= used[BRONZE];
            values[SILVER] -= used[SILVER];
            values[GOLD] -= used[GOLD];
            if (values[BRONZE] == 0 && values[SILVER] == 0 && values[GOLD] == 0) {
                stack.setCount(0);
            } else {
                bag.setCombinedValue(stack, values);
            }
            return 0;
        }

        long consumed = 0;
        for (int slot = 0; slot < inventory.size() && remaining > consumed; slot++) {
            ItemStack stack = inventory.get(slot);
            if (!(stack.getItem() instanceof MoneyBagItem bag) || stack.isEmpty()) {
                continue;
            }
            consumed += bag.getValue(stack);
            stack.setCount(0);
        }
        if (consumed > remaining) {
            CurrencyHelper.offerAsCoins(player, consumed - remaining);
        }
        return Math.max(0, remaining - consumed);
    }

    /**
     * Busca cuantas monedas de cada denominacion usar (de las disponibles
     * en available[BRONZE/SILVER/GOLD]) para sumar exactamente target.
     * Prueba oro/plata de mayor a menor cantidad, comprobando si el bronce
     * necesario para completar cabe en lo disponible -- con solo 3
     * denominaciones y cantidades acotadas (lo que quepa en una money bag)
     * esto es barato y encuentra una combinacion exacta si existe alguna.
     */
    private static long[] decompose(long target, long[] available) {
        long maxGold = Math.min(available[GOLD], target / 10000);
        for (long gold = maxGold; gold >= 0; gold--) {
            long afterGold = target - gold * 10000;
            long maxSilver = Math.min(available[SILVER], afterGold / 100);
            for (long silver = maxSilver; silver >= 0; silver--) {
                long bronzeNeeded = afterGold - silver * 100;
                if (bronzeNeeded >= 0 && bronzeNeeded <= available[BRONZE]) {
                    return new long[]{bronzeNeeded, silver, gold};
                }
            }
        }
        return null;
    }

    private NumismaticBridge() {
    }
}
