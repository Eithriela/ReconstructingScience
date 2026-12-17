package com.eithriela.reconstructingscience.computer;

import com.eithriela.reconstructingscience.space.CelestialBody;
import com.eithriela.reconstructingscience.space.ModSpace;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import dan200.computercraft.api.ComputerCraftAPI;
import dan200.computercraft.api.lua.IComputerSystem;
import dan200.computercraft.api.lua.ILuaAPI;
import dan200.computercraft.api.lua.LuaFunction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The {@code starsystem} Lua API, available on every computer, turtle and pocket computer.
 *
 * <p>{@code starsystem.getBodies()} returns an array of every celestial body in the computer's star system. Each entry
 * is the body's JSON file converted to a Lua table, plus an {@code id} key holding the body's registry id. The star
 * system is the computer's dimension if that is a space dimension, otherwise the space dimension of the body whose
 * surface the computer is on. Anywhere else (the Nether, for example) it returns an empty array.
 */
public final class StarSystemAPI implements ILuaAPI {
    private static final FileToIdConverter BODY_FILES =
            FileToIdConverter.json(Registries.elementsDirPath(ModSpace.CELESTIAL_BODY));

    private final IComputerSystem computer;

    private StarSystemAPI(IComputerSystem computer) {
        this.computer = computer;
    }

    public static void register() {
        ComputerCraftAPI.registerAPIFactory(StarSystemAPI::new);
    }

    @Override
    public String[] getNames() {
        return new String[]{"starsystem"};
    }

    /**
     * Lists the celestial bodies of the star system this computer is in.
     *
     * @return an array of tables, one per body, with the keys of the body's JSON file plus {@code id}
     */
    @LuaFunction(mainThread = true)
    public final List<Map<String, Object>> getBodies() {
        List<Map<String, Object>> result = new ArrayList<>();
        ServerLevel level = computer.getLevel();
        if (level == null) return result;

        Registry<CelestialBody> bodies = level.registryAccess().registryOrThrow(ModSpace.CELESTIAL_BODY);
        Optional<ResourceKey<Level>> system = starSystemOf(level, bodies);
        if (system.isEmpty()) return result;

        for (var entry : bodies.entrySet()) {
            CelestialBody body = entry.getValue();
            if (!body.dimension().equals(system.get())) continue;

            ResourceLocation id = entry.getKey().location();
            JsonObject json = readJson(level, id, body);
            Map<String, Object> table = new LinkedHashMap<>();
            table.put("id", id.toString());
            for (var field : json.entrySet()) table.put(field.getKey(), toLua(field.getValue()));
            result.add(table);
        }
        return result;
    }

    private static Optional<ResourceKey<Level>> starSystemOf(ServerLevel level, Registry<CelestialBody> bodies) {
        if (ModSpace.isSpace(level)) return Optional.of(level.dimension());
        return bodies.stream()
                .filter(body -> body.surface().map(s -> s.dimension().equals(level.dimension())).orElse(false))
                .map(CelestialBody::dimension)
                .findFirst();
    }

    /**
     * The body's JSON file as loaded from the server's datapacks. Falls back to re-encoding the registry entry if the
     * file can't be read (for example a datapack removed since the registry was loaded at server start).
     */
    private static JsonObject readJson(ServerLevel level, ResourceLocation id, CelestialBody body) {
        var resource = level.getServer().getResourceManager().getResource(BODY_FILES.idToFile(id));
        if (resource.isPresent()) {
            try (Reader reader = resource.get().openAsReader()) {
                JsonElement element = JsonParser.parseReader(reader);
                if (element.isJsonObject()) return element.getAsJsonObject();
            } catch (Exception ignored) {
                // fall through to the encoded registry entry
            }
        }
        return CelestialBody.CODEC.encodeStart(JsonOps.INSTANCE, body).result()
                .filter(JsonElement::isJsonObject)
                .map(JsonElement::getAsJsonObject)
                .orElseGet(JsonObject::new);
    }

    /** JSON objects become string-keyed tables, arrays become 1-based arrays, and primitives become Lua values. */
    private static Object toLua(JsonElement element) {
        if (element.isJsonObject()) {
            Map<String, Object> map = new LinkedHashMap<>();
            for (var field : element.getAsJsonObject().entrySet()) map.put(field.getKey(), toLua(field.getValue()));
            return map;
        }
        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            List<Object> list = new ArrayList<>(array.size());
            for (JsonElement item : array) list.add(toLua(item));
            return list;
        }
        if (element.isJsonPrimitive()) {
            JsonPrimitive primitive = element.getAsJsonPrimitive();
            if (primitive.isBoolean()) return primitive.getAsBoolean();
            if (primitive.isNumber()) return primitive.getAsDouble();
            return primitive.getAsString();
        }
        return null; // JSON null: the key reads as nil in Lua
    }
}
