package es.sund.economy.shop;

import java.util.ArrayList;
import java.util.List;

/**
 * Una tienda: solo datos, sin bloque ni entidad en el mundo (pedido
 * explicito del usuario -- se abre por comando, tipicamente disparado
 * desde un NPC de CustomNPCs Unofficial via su accion "run command":
 * /SunDEcoSystem open <id> <jugador>). El unico admin es OP global (sin
 * sistema de dueños por tienda), asi que la edicion de ofertas vive
 * enteramente en subcomandos de /SunDEcoSystem shop, no en una pestaña
 * del menu -- ShopMenu solo es la vista de compra.
 */
public class Shop {

    public String id;
    public boolean enabled = true;
    public List<ShopOffer> offers = new ArrayList<>();

    public Shop() {
    }

    public Shop(String id) {
        this.id = id;
    }
}
