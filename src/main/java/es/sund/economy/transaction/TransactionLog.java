package es.sund.economy.transaction;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Historial de transacciones (compras en tienda, /pay) -- base para la
 * futura casa de subastas y para depurar desfases entre el juego y la
 * web, tal y como pide el diseño. Solo una lista persistida en JSON, sin
 * sistema de consultas propio -- si en el futuro hace falta indexar o
 * paginar esto de verdad, se aborda entonces.
 */
public final class TransactionLog {

    public record Entry(long timestamp, String type, String player, String counterparty, long amount, String detail) {
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<Entry> ENTRIES = new ArrayList<>();
    private static Path savePath;

    public static void load(MinecraftServer server) {
        savePath = server.getWorldPath(LevelResource.ROOT).resolve("sundeconomysystem_transactions.json");
        ENTRIES.clear();
        if (Files.exists(savePath)) {
            try (Reader reader = Files.newBufferedReader(savePath, StandardCharsets.UTF_8)) {
                Type listType = new TypeToken<List<Entry>>() {
                }.getType();
                List<Entry> loaded = GSON.fromJson(reader, listType);
                if (loaded != null) {
                    ENTRIES.addAll(loaded);
                }
            } catch (IOException e) {
                throw new RuntimeException("No se pudo leer sundeconomysystem_transactions.json", e);
            }
        }
    }

    public static void save() {
        if (savePath == null) {
            return;
        }
        try (Writer writer = Files.newBufferedWriter(savePath, StandardCharsets.UTF_8)) {
            GSON.toJson(ENTRIES, writer);
        } catch (IOException e) {
            throw new RuntimeException("No se pudo guardar sundeconomysystem_transactions.json", e);
        }
    }

    public static void record(String type, String player, String counterparty, long amount, String detail) {
        ENTRIES.add(new Entry(Instant.now().getEpochSecond(), type, player, counterparty, amount, detail));
        save();
    }

    public static List<Entry> forShop(String shopId) {
        return ENTRIES.stream().filter(e -> "shop".equals(e.type()) && shopId.equalsIgnoreCase(e.counterparty())).toList();
    }

    private TransactionLog() {
    }
}
