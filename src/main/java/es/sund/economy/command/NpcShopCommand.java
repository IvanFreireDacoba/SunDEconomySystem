package es.sund.economy.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import es.sund.economy.gui.ShopEditorMenu;
import es.sund.economy.gui.ShopMenu;
import es.sund.economy.shop.Shop;
import es.sund.economy.shop.ShopManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;

import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.word;

/**
 * /npcshop -- fachada de comandos para usar las tiendas GUI de SunD Economy
 * (shop/ + gui/ShopMenu, que ya existian) desde NPCs de CustomNPCs. La
 * tienda se abre con la accion "ejecutar comando" de un NPC: parece que el
 * NPC te atiende, pero por debajo es la misma ShopMenu de siempre.
 *
 * La integracion con CustomNPCs es SOLO por interfaz de comandos -- este
 * mod no referencia ninguna clase de CustomNPCs. "assign <shopId> <npcId>"
 * guarda un simple identificador de texto junto a la tienda (Shop.npcId),
 * sin crear ningun enlace real: es un metadato pensado para que, si algun
 * dia hacemos un fork propio "SunD CNPCs", ya exista la relacion logica
 * id->npc sin tener que acoplar nada ahora.
 *
 * Permisos:
 * - open SIN jugador: nivel 0 (lo abre el propio ejecutor -- el jugador que
 *   interactua con el NPC, o el NPC ejecutando "como el jugador").
 * - open CON jugador y el resto de gestion (create/delete/edit/assign/list):
 *   nivel 2 (admin / consola / NPC con autoridad de servidor).
 *
 * La capa de datos (ShopManager, ShopMenu, ShopEditorMenu) es la misma que
 * usa /SunDEcoSystem -- aqui no se reimplementa nada de la tienda.
 */
public final class NpcShopCommand {

    private static final SuggestionProvider<CommandSourceStack> SHOP_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(ShopManager.all().stream().map(s -> s.id), builder);

    private NpcShopCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("npcshop")
                .then(Commands.literal("open")
                        .then(Commands.argument("shopId", word()).suggests(SHOP_SUGGESTIONS)
                                // Sin jugador: lo abre el propio ejecutor -> nivel 0.
                                .executes(NpcShopCommand::openSelf)
                                // Con jugador objetivo -> solo admin/servidor.
                                .then(Commands.argument("jugador", EntityArgument.player())
                                        .requires(src -> src.hasPermission(2))
                                        .executes(NpcShopCommand::openTarget))))
                .then(Commands.literal("create")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.argument("shopId", word())
                                .executes(NpcShopCommand::create)))
                .then(Commands.literal("delete")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.argument("shopId", word()).suggests(SHOP_SUGGESTIONS)
                                .executes(NpcShopCommand::delete)))
                .then(Commands.literal("edit")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.argument("shopId", word()).suggests(SHOP_SUGGESTIONS)
                                .executes(NpcShopCommand::edit)))
                .then(Commands.literal("list")
                        .requires(src -> src.hasPermission(2))
                        .executes(NpcShopCommand::list))
                .then(Commands.literal("assign")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.argument("shopId", word()).suggests(SHOP_SUGGESTIONS)
                                .then(Commands.argument("npcId", word())
                                        .executes(NpcShopCommand::assign))))
        );
    }

    private static int openSelf(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer target = ctx.getSource().getPlayerOrException();
        return openFor(ctx, target);
    }

    private static int openTarget(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(ctx, "jugador");
        return openFor(ctx, target);
    }

    private static int openFor(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        String id = getString(ctx, "shopId");
        Optional<Shop> maybe = ShopManager.get(id);
        if (maybe.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No existe una tienda llamada '" + id + "'."));
            return 0;
        }
        Shop shop = maybe.get();
        target.openMenu(new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal("Tienda: " + shop.id);
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                return new ShopMenu(syncId, inv, shop, target);
            }
        });
        return 1;
    }

    private static int create(CommandContext<CommandSourceStack> ctx) {
        String id = getString(ctx, "shopId");
        if (ShopManager.exists(id)) {
            ctx.getSource().sendFailure(Component.literal("Ya existe una tienda llamada '" + id + "'."));
            return 0;
        }
        ShopManager.add(new Shop(id));
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Tienda '" + id + "' creada. Usa /npcshop edit " + id + " para añadir ofertas."), true);
        return 1;
    }

    private static int delete(CommandContext<CommandSourceStack> ctx) {
        String id = getString(ctx, "shopId");
        if (ShopManager.remove(id)) {
            ctx.getSource().sendSuccess(() -> Component.literal("Tienda '" + id + "' eliminada."), true);
            return 1;
        }
        ctx.getSource().sendFailure(Component.literal("No existe una tienda llamada '" + id + "'."));
        return 0;
    }

    private static int edit(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        String id = getString(ctx, "shopId");
        Optional<Shop> maybe = ShopManager.get(id);
        if (maybe.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No existe una tienda llamada '" + id + "'."));
            return 0;
        }
        Shop shop = maybe.get();
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        player.openMenu(new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal("Editar tienda: " + shop.id);
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                return new ShopEditorMenu(syncId, inv, player, shop);
            }
        });
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        List<Shop> shops = ShopManager.all();
        if (shops.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("No hay tiendas creadas."), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(shops.size() + " tienda(s): "
                + String.join(", ", shops.stream()
                .map(s -> s.id
                        + (s.enabled ? "" : " (desactivada)")
                        + (s.npcId != null && !s.npcId.isBlank() ? " [npc:" + s.npcId + "]" : ""))
                .toList())), false);
        return shops.size();
    }

    private static int assign(CommandContext<CommandSourceStack> ctx) {
        String id = getString(ctx, "shopId");
        String npcId = getString(ctx, "npcId");
        Optional<Shop> maybe = ShopManager.get(id);
        if (maybe.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No existe una tienda llamada '" + id + "'."));
            return 0;
        }
        Shop shop = maybe.get();
        shop.npcId = npcId;
        ShopManager.save();
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Tienda '" + shop.id + "' asignada al NPC '" + npcId + "'. "
                        + "Pon en ese NPC la accion 'ejecutar comando': /npcshop open " + shop.id), true);
        return 1;
    }
}
