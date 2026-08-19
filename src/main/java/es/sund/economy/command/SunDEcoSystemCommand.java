package es.sund.economy.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import es.sund.economy.gui.ShopEditorMenu;
import es.sund.economy.gui.ShopMenu;
import es.sund.economy.shop.Shop;
import es.sund.economy.shop.ShopManager;
import es.sund.economy.shop.ShopOffer;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;

import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.word;

/**
 * Todo bajo /SunDEcoSystem, requiere permiso de operador (nivel 2) --
 * unico admin posible es OP global (decision explicita del usuario, sin
 * sistema de dueños por tienda). "open" es el unico subcomando pensado
 * para dispararse desde fuera de una sesion de admin real (tipicamente
 * la accion "run command" de un NPC de CustomNPCs Unofficial, que
 * ejecuta con autoridad de servidor) -- por eso tambien exige nivel 2,
 * ya que ese disparador siempre corre con permiso elevado, nunca como el
 * jugador que interactua con el NPC.
 */
public final class SunDEcoSystemCommand {

    private static final SuggestionProvider<CommandSourceStack> SHOP_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(ShopManager.all().stream().map(s -> s.id), builder);

    private SunDEcoSystemCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("SunDEcoSystem")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("shop")
                        .then(Commands.literal("create")
                                .then(Commands.argument("id", word())
                                        .executes(SunDEcoSystemCommand::createShop)))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("id", word()).suggests(SHOP_SUGGESTIONS)
                                        .executes(SunDEcoSystemCommand::removeShop)))
                        .then(Commands.literal("list")
                                .executes(SunDEcoSystemCommand::listShops))
                        .then(Commands.literal("edit")
                                .then(Commands.argument("id", word()).suggests(SHOP_SUGGESTIONS)
                                        .executes(SunDEcoSystemCommand::editShop)))
                        .then(Commands.argument("id", word()).suggests(SHOP_SUGGESTIONS)
                                .then(Commands.literal("info")
                                        .executes(SunDEcoSystemCommand::shopInfo))
                                .then(Commands.literal("enable")
                                        .executes(ctx -> setEnabled(ctx, true)))
                                .then(Commands.literal("disable")
                                        .executes(ctx -> setEnabled(ctx, false)))
                                .then(Commands.literal("offer")
                                        .then(Commands.literal("add")
                                                .then(Commands.argument("precio", LongArgumentType.longArg(0))
                                                        .executes(ctx -> addOffer(ctx, null))
                                                        .then(Commands.argument("descripcion", StringArgumentType.greedyString())
                                                                .executes(ctx -> addOffer(ctx, getString(ctx, "descripcion"))))))
                                        .then(Commands.literal("remove")
                                                .then(Commands.argument("indice", IntegerArgumentType.integer(0))
                                                        .executes(SunDEcoSystemCommand::removeOffer)))
                                        .then(Commands.literal("stock")
                                                .then(Commands.argument("indice", IntegerArgumentType.integer(0))
                                                        .then(Commands.argument("cantidad", IntegerArgumentType.integer(-1))
                                                                .executes(SunDEcoSystemCommand::setStock)))))))
                .then(Commands.literal("open")
                        .then(Commands.argument("id", word()).suggests(SHOP_SUGGESTIONS)
                                .then(Commands.argument("jugador", EntityArgument.player())
                                        .executes(SunDEcoSystemCommand::open))))
                .then(Commands.literal("help")
                        .executes(ctx -> help(ctx, 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> help(ctx, IntegerArgumentType.getInteger(ctx, "page")))))
        );
    }

    private static int createShop(CommandContext<CommandSourceStack> ctx) {
        String id = getString(ctx, "id");
        if (ShopManager.exists(id)) {
            ctx.getSource().sendFailure(Component.literal("Ya existe una tienda llamada '" + id + "'."));
            return 0;
        }
        ShopManager.add(new Shop(id));
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Tienda '" + id + "' creada, sin ofertas todavia -- usa /SunDEcoSystem " + id + " offer add."), true);
        return 1;
    }

    private static int removeShop(CommandContext<CommandSourceStack> ctx) {
        String id = getString(ctx, "id");
        if (ShopManager.remove(id)) {
            ctx.getSource().sendSuccess(() -> Component.literal("Tienda '" + id + "' eliminada."), true);
            return 1;
        }
        ctx.getSource().sendFailure(Component.literal("No existe una tienda llamada '" + id + "'."));
        return 0;
    }

    private static int listShops(CommandContext<CommandSourceStack> ctx) {
        List<Shop> shops = ShopManager.all();
        if (shops.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("No hay tiendas creadas."), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(shops.size() + " tienda(s): "
                + String.join(", ", shops.stream().map(s -> s.id + (s.enabled ? "" : " (desactivada)")).toList())), false);
        return shops.size();
    }

    private static int shopInfo(CommandContext<CommandSourceStack> ctx) {
        Optional<Shop> maybe = requireShop(ctx);
        if (maybe.isEmpty()) {
            return 0;
        }
        Shop shop = maybe.get();
        StringBuilder sb = new StringBuilder();
        sb.append("Tienda '").append(shop.id).append("' -- ").append(shop.enabled ? "activada" : "desactivada").append("\n");
        if (shop.offers.isEmpty()) {
            sb.append("  (sin ofertas)");
        } else {
            for (int i = 0; i < shop.offers.size(); i++) {
                ShopOffer offer = shop.offers.get(i);
                sb.append("  [").append(i).append("] ").append(offer.getItem().getHoverName().getString())
                        .append(" -- precio ").append(offer.price)
                        .append(", stock ").append(offer.isInfinite() ? "infinito" : offer.stock)
                        .append(offer.description != null && !offer.description.isBlank() ? " -- " + offer.description : "")
                        .append("\n");
            }
        }
        String msg = sb.toString();
        ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    private static int setEnabled(CommandContext<CommandSourceStack> ctx, boolean enabled) {
        Optional<Shop> maybe = requireShop(ctx);
        if (maybe.isEmpty()) {
            return 0;
        }
        maybe.get().enabled = enabled;
        ShopManager.save();
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Tienda '" + maybe.get().id + "' " + (enabled ? "activada" : "desactivada") + "."), true);
        return 1;
    }

    private static int addOffer(CommandContext<CommandSourceStack> ctx, String description) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Optional<Shop> maybe = requireShop(ctx);
        if (maybe.isEmpty()) {
            return 0;
        }
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("Tienes que tener en la mano el item que quieres añadir a la tienda."));
            return 0;
        }
        long price = LongArgumentType.getLong(ctx, "precio");
        // Sin descripcion -- se conserva el lore/descripcion propia del item
        // (si tiene) al mostrarlo en la tienda, ver ShopMenu#displayFor.

        Shop shop = maybe.get();
        shop.offers.add(new ShopOffer(held.copy(), description, price));
        ShopManager.save();
        int index = shop.offers.size() - 1;
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Añadido a '" + shop.id + "' en el indice " + index + ": " + held.getHoverName().getString()
                        + " por " + price + "."), true);
        return 1;
    }

    private static int removeOffer(CommandContext<CommandSourceStack> ctx) {
        Optional<Shop> maybe = requireShop(ctx);
        if (maybe.isEmpty()) {
            return 0;
        }
        Shop shop = maybe.get();
        int index = IntegerArgumentType.getInteger(ctx, "indice");
        if (index < 0 || index >= shop.offers.size()) {
            ctx.getSource().sendFailure(Component.literal("Indice invalido. La tienda '" + shop.id + "' tiene " + shop.offers.size() + " oferta(s)."));
            return 0;
        }
        ShopOffer removed = shop.offers.remove(index);
        ShopManager.save();
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Quitada de '" + shop.id + "': " + removed.getItem().getHoverName().getString() + "."), true);
        return 1;
    }

    private static int setStock(CommandContext<CommandSourceStack> ctx) {
        Optional<Shop> maybe = requireShop(ctx);
        if (maybe.isEmpty()) {
            return 0;
        }
        Shop shop = maybe.get();
        int index = IntegerArgumentType.getInteger(ctx, "indice");
        if (index < 0 || index >= shop.offers.size()) {
            ctx.getSource().sendFailure(Component.literal("Indice invalido. La tienda '" + shop.id + "' tiene " + shop.offers.size() + " oferta(s)."));
            return 0;
        }
        int stock = IntegerArgumentType.getInteger(ctx, "cantidad");
        shop.offers.get(index).stock = stock;
        ShopManager.save();
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Stock de la oferta " + index + " de '" + shop.id + "' puesto a " + (stock < 0 ? "infinito" : stock) + "."), true);
        return 1;
    }

    private static int open(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        String id = getString(ctx, "id");
        Optional<Shop> maybe = ShopManager.get(id);
        if (maybe.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No existe una tienda llamada '" + id + "'."));
            return 0;
        }
        Shop shop = maybe.get();
        ServerPlayer target = EntityArgument.getPlayer(ctx, "jugador");
        MenuProvider provider = new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal("Tienda: " + shop.id);
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                return new ShopMenu(syncId, inv, shop, target);
            }
        };
        target.openMenu(provider);
        return 1;
    }

    private static int editShop(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        String id = getString(ctx, "id");
        Optional<Shop> maybe = ShopManager.get(id);
        if (maybe.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No existe una tienda llamada '" + id + "'."));
            return 0;
        }
        Shop shop = maybe.get();
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        MenuProvider provider = new MenuProvider() {
            @Override
            public @NotNull Component getDisplayName() {
                return Component.literal("Editar tienda: " + shop.id);
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player p) {
                return new ShopEditorMenu(syncId, inv, player, shop);
            }
        };
        player.openMenu(provider);
        return 1;
    }

    private static Optional<Shop> requireShop(CommandContext<CommandSourceStack> ctx) {
        String id = getString(ctx, "id");
        Optional<Shop> maybe = ShopManager.get(id);
        if (maybe.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No existe una tienda llamada '" + id + "'."));
        }
        return maybe;
    }

    private record HelpEntry(String usage, String description) {
    }

    private static final int HELP_PAGE_SIZE = 4;

    private static final List<HelpEntry> HELP_ENTRIES = List.of(
            new HelpEntry("/SunDEcoSystem shop create <id>",
                    "Crea una tienda nueva, vacia (sin ofertas)."),
            new HelpEntry("/SunDEcoSystem shop remove <id>",
                    "Elimina una tienda existente."),
            new HelpEntry("/SunDEcoSystem shop list",
                    "Lista todas las tiendas creadas."),
            new HelpEntry("/SunDEcoSystem shop edit <id>",
                    "Abre un editor con pestañas (Ofertas/Ajustes) para gestionar la tienda comodamente: añadir, editar y quitar ofertas (item real en un slot, precio y descripcion se escriben en una pantalla de yunque vanilla), activar/desactivar la tienda. Alternativa grafica a los subcomandos offer add/remove/stock de abajo."),
            new HelpEntry("/SunDEcoSystem <id> info",
                    "Muestra el estado y las ofertas de una tienda (indice, item, precio, stock, descripcion)."),
            new HelpEntry("/SunDEcoSystem <id> enable|disable",
                    "Activa o desactiva una tienda -- una tienda desactivada no deja comprar nada aunque se abra."),
            new HelpEntry("/SunDEcoSystem <id> offer add <precio> [descripcion...]",
                    "Añade el item que tengas en la mano como oferta nueva, con ese precio (en sunbits). La descripcion es opcional -- si no se pone, se muestra el lore propio del item (si tiene)."),
            new HelpEntry("/SunDEcoSystem <id> offer remove <indice>",
                    "Quita una oferta por su indice (ver /SunDEcoSystem <id> info)."),
            new HelpEntry("/SunDEcoSystem <id> offer stock <indice> <cantidad>",
                    "Cambia el stock de una oferta. -1 = infinito."),
            new HelpEntry("/SunDEcoSystem open <id> <jugador>",
                    "Abre el menu de compra de una tienda para el jugador indicado -- pensado para dispararse desde un NPC de CustomNPCs Unofficial (accion 'run command')."),
            new HelpEntry("/pay <jugador> <cantidad>",
                    "Paga sunbits a otro jugador directamente (comando aparte, sin permiso de operador)."),
            new HelpEntry("/SunDEcoSystem help [pagina]",
                    "Muestra esta ayuda, con botones para cambiar de pagina.")
    );

    private static int help(CommandContext<CommandSourceStack> ctx, int page) {
        int totalPages = (int) Math.ceil(HELP_ENTRIES.size() / (double) HELP_PAGE_SIZE);
        if (page < 1 || page > totalPages) {
            ctx.getSource().sendFailure(Component.literal("Pagina invalida. Hay " + totalPages + " pagina(s)."));
            return 0;
        }
        MutableComponent msg = Component.literal("=== SunDEconomySystem - Ayuda (pagina " + page + "/" + totalPages + ") ===\n")
                .withStyle(ChatFormatting.GOLD);
        int from = (page - 1) * HELP_PAGE_SIZE;
        int to = Math.min(from + HELP_PAGE_SIZE, HELP_ENTRIES.size());
        for (int i = from; i < to; i++) {
            HelpEntry entry = HELP_ENTRIES.get(i);
            msg.append(Component.literal(entry.usage() + "\n").withStyle(ChatFormatting.YELLOW))
                    .append(Component.literal("  " + entry.description() + "\n").withStyle(ChatFormatting.GRAY));
        }
        MutableComponent nav = Component.literal("");
        if (page > 1) {
            int prev = page - 1;
            nav.append(Component.literal("[<< Anterior]").withStyle(style -> style.withColor(ChatFormatting.AQUA)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/SunDEcoSystem help " + prev))));
        }
        if (page > 1 && page < totalPages) {
            nav.append(Component.literal("   "));
        }
        if (page < totalPages) {
            int next = page + 1;
            nav.append(Component.literal("[Siguiente >>]").withStyle(style -> style.withColor(ChatFormatting.AQUA)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/SunDEcoSystem help " + next))));
        }
        msg.append(nav);
        Component out = msg;
        ctx.getSource().sendSuccess(() -> out, false);
        return 1;
    }
}
