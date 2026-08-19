package es.sund.economy.shop;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Tiendas en memoria + persistencia en JSON dentro de la carpeta del
 * mundo -- mismo patron que RegionManager de SunDProtect.
 */
public final class ShopManager {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<Shop> SHOPS = new ArrayList<>();
    private static Path savePath;

    public static void load(MinecraftServer server) {
        savePath = server.getWorldPath(LevelResource.ROOT).resolve("sundeconomysystem_shops.json");
        SHOPS.clear();
        if (Files.exists(savePath)) {
            try (Reader reader = Files.newBufferedReader(savePath, StandardCharsets.UTF_8)) {
                Type listType = new TypeToken<List<Shop>>() {
                }.getType();
                List<Shop> loaded = GSON.fromJson(reader, listType);
                if (loaded != null) {
                    SHOPS.addAll(loaded);
                }
            } catch (IOException e) {
                throw new RuntimeException("No se pudo leer sundeconomysystem_shops.json", e);
            }
        }
    }

    public static void save() {
        if (savePath == null) {
            return;
        }
        try (Writer writer = Files.newBufferedWriter(savePath, StandardCharsets.UTF_8)) {
            GSON.toJson(SHOPS, writer);
        } catch (IOException e) {
            throw new RuntimeException("No se pudo guardar sundeconomysystem_shops.json", e);
        }
    }

    public static List<Shop> all() {
        return SHOPS;
    }

    public static Optional<Shop> get(String id) {
        return SHOPS.stream().filter(s -> s.id.equalsIgnoreCase(id)).findFirst();
    }

    public static boolean exists(String id) {
        return get(id).isPresent();
    }

    public static void add(Shop shop) {
        SHOPS.add(shop);
        save();
    }

    public static boolean remove(String id) {
        boolean removed = SHOPS.removeIf(s -> s.id.equalsIgnoreCase(id));
        if (removed) {
            save();
        }
        return removed;
    }

    private ShopManager() {
    }
}
