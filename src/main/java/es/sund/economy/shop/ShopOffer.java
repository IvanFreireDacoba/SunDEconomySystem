package es.sund.economy.shop;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;

/**
 * Una oferta de tienda: item completo (con NBT -- encantamientos, nombre
 * custom, etc., guardado como SNBT de texto para persistir en JSON sin
 * depender de ningun (de)serializador propio), descripcion libre, precio
 * en unidades raw de sundeco_p:sunbit, y stock (-1 = infinito).
 */
public class ShopOffer {

    public String itemSnbt;
    public String description;
    public long price;
    public int stock = -1;

    public ShopOffer() {
    }

    public ShopOffer(ItemStack item, String description, long price) {
        setItem(item);
        this.description = description;
        this.price = price;
    }

    public ItemStack getItem() {
        if (itemSnbt == null || itemSnbt.isBlank()) {
            return ItemStack.EMPTY;
        }
        try {
            CompoundTag tag = TagParser.parseTag(itemSnbt);
            return ItemStack.of(tag);
        } catch (Exception e) {
            return ItemStack.EMPTY;
        }
    }

    public void setItem(ItemStack item) {
        this.itemSnbt = item.save(new CompoundTag()).toString();
    }

    public boolean isInfinite() {
        return stock < 0;
    }

    /**
     * Serializacion a NBT -- usada por las maquinas expendedoras, que
     * guardan sus ofertas en el block-entity (NBT del mundo) en vez de en
     * el JSON de ShopManager. Mismo contenido que el modelo JSON (item como
     * SNBT de texto, descripcion, precio, stock), para que una oferta sea
     * intercambiable entre una tienda por comando y una expendedora.
     */
    public CompoundTag toNbt() {
        CompoundTag tag = new CompoundTag();
        if (itemSnbt != null) {
            tag.putString("item", itemSnbt);
        }
        if (description != null) {
            tag.putString("desc", description);
        }
        tag.putLong("price", price);
        tag.putInt("stock", stock);
        return tag;
    }

    public static ShopOffer fromNbt(CompoundTag tag) {
        ShopOffer offer = new ShopOffer();
        offer.itemSnbt = tag.contains("item") ? tag.getString("item") : null;
        offer.description = tag.contains("desc") ? tag.getString("desc") : null;
        offer.price = tag.getLong("price");
        offer.stock = tag.contains("stock") ? tag.getInt("stock") : -1;
        return offer;
    }
}
