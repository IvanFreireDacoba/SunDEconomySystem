package es.sund.economy.block;

import es.sund.economy.SunDEconomySystem;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * Registro de los bloques nuevos (expendedora + cajero), sus BlockItem y
 * sus BlockEntityType, al estilo Fabric 1.20.1 (mappings oficiales de
 * Mojang). Es la unica parte del mod que registra contenido comun
 * (bloque/item/BE), que OBLIGA a que el mod este tambien en el cliente
 * (de ahi environment "*" en fabric.mod.json): los bloques tienen que
 * estar en el registro de ambos lados para que el cliente sepa dibujarlos.
 *
 * Las GUIs en cambio siguen siendo contenedores vanilla (ChestMenu /
 * AnvilMenu) abiertos desde el servidor -- igual que el resto del mod --
 * asi que NO hace falta registrar un MenuType propio, ni una Screen de
 * cliente, ni networking a mano: el protocolo de contenedores vanilla ya
 * lleva los clicks C2S y el refresco de slots S2C.
 */
public final class ModRegistry {

    public static final Block VENDING_MACHINE = new VendingMachineBlock(
            BlockBehaviour.Properties.of().strength(3.5f).requiresCorrectToolForDrops());
    public static final Block ATM = new AtmBlock(
            BlockBehaviour.Properties.of().strength(3.5f).requiresCorrectToolForDrops());

    public static final BlockItem VENDING_MACHINE_ITEM = new BlockItem(VENDING_MACHINE, new Item.Properties());
    public static final BlockItem ATM_ITEM = new BlockItem(ATM, new Item.Properties());

    public static BlockEntityType<VendingMachineBlockEntity> VENDING_MACHINE_BE;
    public static BlockEntityType<AtmBlockEntity> ATM_BE;

    private ModRegistry() {
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(SunDEconomySystem.MOD_ID, path);
    }

    public static void register() {
        Registry.register(BuiltInRegistries.BLOCK, id("vending_machine"), VENDING_MACHINE);
        Registry.register(BuiltInRegistries.BLOCK, id("atm"), ATM);
        Registry.register(BuiltInRegistries.ITEM, id("vending_machine"), VENDING_MACHINE_ITEM);
        Registry.register(BuiltInRegistries.ITEM, id("atm"), ATM_ITEM);

        VENDING_MACHINE_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("vending_machine"),
                FabricBlockEntityTypeBuilder.create(VendingMachineBlockEntity::new, VENDING_MACHINE).build());
        ATM_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("atm"),
                FabricBlockEntityTypeBuilder.create(AtmBlockEntity::new, ATM).build());

        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(entries -> {
            entries.accept(VENDING_MACHINE_ITEM);
            entries.accept(ATM_ITEM);
        });
    }
}
