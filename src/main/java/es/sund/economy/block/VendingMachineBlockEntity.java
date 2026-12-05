package es.sund.economy.block;

import es.sund.economy.shop.ShopOffer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Estado de una maquina expendedora: su dueño (UUID + nombre, para poder
 * abonarle las ventas aunque este offline, ver ReconciliationService.
 * creditPlayer) y la lista de ofertas (item/precio/stock, reutilizando
 * ShopOffer tal cual). Todo se persiste en el NBT del bloque -- las
 * ofertas de una expendedora viven con el bloque, no en el JSON de
 * ShopManager (que es para las tiendas por comando).
 */
public class VendingMachineBlockEntity extends BlockEntity {

    private UUID ownerId;
    private String ownerName;
    private boolean enabled = true;
    private final List<ShopOffer> offers = new ArrayList<>();

    public VendingMachineBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.VENDING_MACHINE_BE, pos, state);
    }

    public void setOwner(ServerPlayer player) {
        this.ownerId = player.getUUID();
        this.ownerName = player.getGameProfile().getName();
        setChanged();
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public boolean isOwner(ServerPlayer player) {
        return ownerId != null && ownerId.equals(player.getUUID());
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        setChanged();
    }

    public List<ShopOffer> getOffers() {
        return offers;
    }

    /** Persiste las ofertas (y lo demas) tras un cambio hecho desde el editor o una compra. */
    public void markDirty() {
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (ownerId != null) {
            tag.putUUID("OwnerId", ownerId);
        }
        if (ownerName != null) {
            tag.putString("OwnerName", ownerName);
        }
        tag.putBoolean("Enabled", enabled);
        ListTag list = new ListTag();
        for (ShopOffer offer : offers) {
            list.add(offer.toNbt());
        }
        tag.put("Offers", list);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        ownerId = tag.hasUUID("OwnerId") ? tag.getUUID("OwnerId") : null;
        ownerName = tag.contains("OwnerName") ? tag.getString("OwnerName") : null;
        enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        offers.clear();
        ListTag list = tag.getList("Offers", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            offers.add(ShopOffer.fromNbt(list.getCompound(i)));
        }
    }
}
