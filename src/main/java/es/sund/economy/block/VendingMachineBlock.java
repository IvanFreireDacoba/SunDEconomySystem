package es.sund.economy.block;

import es.sund.economy.gui.VendingMachineEditorMenu;
import es.sund.economy.gui.VendingMachineMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Maquina expendedora de autoservicio. El dueño la coloca (queda
 * registrado como propietario) y, agachado + click derecho, abre el editor
 * para definir ofertas (item, precio, stock finito). Cualquier otro
 * jugador, con click derecho normal, abre el menu de compra: paga con
 * debito directo de su saldo (NumismaticBridge.cobrar), recibe el item, el
 * importe se abona al dueño y el stock baja. Sin cartera, sin insertar
 * monedas.
 *
 * Todas las GUIs son contenedores vanilla abiertos desde el servidor
 * (ver VendingMachineMenu / VendingMachineEditorMenu), igual que el resto
 * del mod.
 */
public class VendingMachineBlock extends BaseEntityBlock {

    public VendingMachineBlock(Properties properties) {
        super(properties);
    }

    @Override
    public @NotNull RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new VendingMachineBlockEntity(pos, state);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer instanceof ServerPlayer owner
                && level.getBlockEntity(pos) instanceof VendingMachineBlockEntity vm) {
            vm.setOwner(owner);
        }
    }

    @Override
    public @NotNull InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(pos) instanceof VendingMachineBlockEntity vm) || !(player instanceof ServerPlayer sp)) {
            return InteractionResult.PASS;
        }

        boolean manager = vm.isOwner(sp) || sp.hasPermissions(2);
        if (player.isShiftKeyDown() && manager) {
            openEditor(sp, vm);
            return InteractionResult.CONSUME;
        }
        if (vm.getOwnerId() == null && manager) {
            // Recien colocada sin dueño valido (p.ej. dada por comando a la
            // consola): el primer admin/op que la toca agachado la configura.
            sp.sendSystemMessage(Component.literal("§eEsta expendedora no tiene ofertas. Agachate y haz click para configurarla."));
        }
        openShop(sp, vm);
        return InteractionResult.CONSUME;
    }

    private static void openEditor(ServerPlayer player, VendingMachineBlockEntity vm) {
        player.openMenu(new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal("Expendedora (editar)");
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                return new VendingMachineEditorMenu(syncId, inv, player, vm);
            }
        });
    }

    private static void openShop(ServerPlayer player, VendingMachineBlockEntity vm) {
        player.openMenu(new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal(vm.getOwnerName() != null
                        ? "Expendedora de " + vm.getOwnerName()
                        : "Expendedora");
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                return new VendingMachineMenu(syncId, inv, vm, player);
            }
        });
    }
}
