package es.sund.economy.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * El cajero no necesita guardar estado propio (opera siempre sobre el
 * jugador que interactua: su purse y sus monedas fisicas). El block-entity
 * existe como punto de anclaje -- marca el bloque como "maquina" y deja la
 * puerta abierta a configuracion por-cajero en el futuro (p.ej. limites de
 * retirada o un nombre propio) sin cambiar el tipo de bloque.
 */
public class AtmBlockEntity extends BlockEntity {

    public AtmBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.ATM_BE, pos, state);
    }
}
