package es.sund.economy.gui;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Truco clasico (el mismo que usan librerias tipo "AnvilGUI" en Bukkit/
 * Spigot desde hace años) para pedir texto libre al jugador SIN ningun
 * mod ni resourcepack de cliente: el yunque es una pantalla 100% vanilla
 * que ya trae un campo de texto real (el cuadro de renombrar). Se abre
 * un AnvilMenu de verdad pero se intercepta setItemName -- el metodo que
 * el cliente dispara al escribir en ese cuadro -- para capturar el texto
 * y usarlo como dato propio (descripcion de una oferta) en vez de
 * renombrar nada de verdad. createResult() queda vacio a proposito: nunca
 * hay ninguna combinacion de yunque que completar ni coste de experiencia
 * que pagar.
 *
 * Importante: el cliente vanilla solo activa/muestra el cuadro de texto
 * de AnvilScreen si el slot de entrada del yunque tiene ALGUN item -- con
 * el slot vacio (como en la primera version de este menu) el jugador no
 * podia escribir nada de nada. Se pone un item de relleno (papel, sin
 * significado propio) en ese slot solo para activar el cuadro; nunca se
 * usa su valor para nada.
 */
public class TextInputMenu extends AnvilMenu {

    public interface Callback {
        void onSubmit(ServerPlayer player, String text);

        /** Se cerro sin pulsar Enter (Escape, tecla de inventario...) -- nunca perder lo que se estaba editando. */
        default void onCancel(ServerPlayer player) {}
    }

    private final ServerPlayer player;
    private final Callback callback;
    private boolean submitted = false;

    public TextInputMenu(int syncId, Inventory playerInventory, ServerPlayer player, Callback callback) {
        super(syncId, playerInventory);
        this.player = player;
        this.callback = callback;
        this.getSlot(AnvilMenu.INPUT_SLOT).set(new ItemStack(Items.PAPER));
    }

    @Override
    public boolean setItemName(String name) {
        if (!submitted) {
            submitted = true;
            callback.onSubmit(player, name == null ? "" : name);
        }
        return true;
    }

    @Override
    public void createResult() {
        // No-op: nunca hay nada real que combinar/tomar en este "yunque".
    }

    @Override
    public void removed(Player p) {
        super.removed(p);
        if (!submitted) {
            submitted = true;
            callback.onCancel(player);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }
}
