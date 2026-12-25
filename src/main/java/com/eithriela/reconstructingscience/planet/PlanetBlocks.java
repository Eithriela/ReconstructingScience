package com.eithriela.reconstructingscience.planet;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The blocks planets are made of, with their colours, from the datapack files
 * {@code data/reconstructingscience/reconstructingscience/planet_gen/blocks.json} and {@code ores.json}. Blocks of mods
 * that are not installed are skipped. Files from several datapacks are combined, so a datapack can add blocks.
 */
public record PlanetBlocks(Map<String, List<Entry>> byRole, List<Material> materials, List<Ore> ores) {
    /** A block and the average colour of its top (logs: of its side). */
    public record Entry(BlockState state, Rgb color) {
    }

    /** Blocks that go together in a building. */
    public record Material(String name, List<String> themes, Rgb color, List<Block> wall, List<Block> worn, Block trim,
                           Block stairs, Block slab, Block fence, Block pillar) {
        public boolean has(String theme) {
            return themes.contains(theme);
        }
    }

    /**
     * An ore and how it is spread on an average planet.
     *
     * @param veins        veins per chunk
     * @param size         blocks per vein
     * @param heat         above 0: more of it close to a star; below 0: more of it far from one
     * @param precious     rare on most planets
     * @param habitableOnly only on planets with life
     * @param barrenOnly   only on planets without life
     */
    public record Ore(String name, BlockState stone, @Nullable BlockState deepslate, double veins, int size, double heat,
                      int low, int high, boolean precious, boolean habitableOnly, boolean barrenOnly) {
    }

    private static final ResourceLocation BLOCKS = ReconstructingScience.id("reconstructingscience/planet_gen/blocks.json");
    private static final ResourceLocation ORES = ReconstructingScience.id("reconstructingscience/planet_gen/ores.json");

    public List<Entry> role(String role) {
        return byRole.getOrDefault(role, List.of());
    }

    public List<Entry> roles(String... roles) {
        List<Entry> result = new ArrayList<>();
        for (String role : roles) result.addAll(role(role));
        return result;
    }

    public static PlanetBlocks load(ResourceManager resources) {
        Map<String, List<Entry>> byRole = new HashMap<>();
        List<Material> materials = new ArrayList<>();
        List<Ore> ores = new ArrayList<>();
        for (JsonObject file : read(resources, BLOCKS)) {
            for (Map.Entry<String, JsonElement> role : GsonHelper.getAsJsonObject(file, "blocks", new JsonObject()).entrySet()) {
                List<Entry> entries = byRole.computeIfAbsent(role.getKey(), k -> new ArrayList<>());
                for (JsonElement element : role.getValue().getAsJsonArray()) {
                    JsonObject object = element.getAsJsonObject();
                    block(object.get("block")).ifPresent(block ->
                            entries.add(new Entry(block.defaultBlockState(), color(object.getAsJsonArray("color")))));
                }
            }
            for (JsonElement element : GsonHelper.getAsJsonArray(file, "building_materials", new JsonArray())) {
                material(element.getAsJsonObject()).ifPresent(materials::add);
            }
        }
        for (JsonObject file : read(resources, ORES)) {
            for (JsonElement element : GsonHelper.getAsJsonArray(file, "ores", new JsonArray())) {
                JsonObject object = element.getAsJsonObject();
                Optional<Block> stone = block(object.get("stone"));
                if (stone.isEmpty()) continue;
                BlockState deepslate = object.has("deepslate")
                        ? block(object.get("deepslate")).map(Block::defaultBlockState).orElse(null) : null;
                ores.add(new Ore(GsonHelper.getAsString(object, "name"), stone.get().defaultBlockState(), deepslate,
                        GsonHelper.getAsDouble(object, "veins"), GsonHelper.getAsInt(object, "size"),
                        GsonHelper.getAsDouble(object, "heat", 0.0), GsonHelper.getAsInt(object, "low"),
                        GsonHelper.getAsInt(object, "high"), GsonHelper.getAsBoolean(object, "precious", false),
                        GsonHelper.getAsBoolean(object, "habitable_only", false),
                        GsonHelper.getAsBoolean(object, "barren_only", false)));
            }
        }
        return new PlanetBlocks(byRole, materials, ores);
    }

    private static List<JsonObject> read(ResourceManager resources, ResourceLocation file) {
        List<JsonObject> result = new ArrayList<>();
        for (Resource resource : resources.getResourceStack(file)) {
            try (Reader reader = resource.openAsReader()) {
                result.add(JsonParser.parseReader(reader).getAsJsonObject());
            } catch (Exception e) {
                ReconstructingScience.LOGGER.error("Could not read {} from {}", file, resource.sourcePackId(), e);
            }
        }
        return result;
    }

    private static Optional<Material> material(JsonObject object) {
        List<String> themes = new ArrayList<>();
        object.getAsJsonArray("themes").forEach(theme -> themes.add(theme.getAsString()));
        List<Block> wall = blocks(object.getAsJsonArray("wall"));
        // Without its walls the material belongs to a mod that is not installed.
        if (wall.isEmpty()) return Optional.empty();
        List<Block> worn = blocks(object.getAsJsonArray("worn"));
        Block first = wall.getFirst();
        return Optional.of(new Material(GsonHelper.getAsString(object, "name"), themes, color(object.getAsJsonArray("color")),
                wall, worn.isEmpty() ? wall : worn, block(object.get("trim")).orElse(first),
                block(object.get("stairs")).orElse(Blocks.STONE_BRICK_STAIRS),
                block(object.get("slab")).orElse(Blocks.STONE_BRICK_SLAB),
                block(object.get("fence")).orElse(Blocks.IRON_BARS), block(object.get("pillar")).orElse(first)));
    }

    private static List<Block> blocks(JsonArray array) {
        List<Block> result = new ArrayList<>();
        for (JsonElement element : array) block(element).ifPresent(result::add);
        return result;
    }

    private static Optional<Block> block(JsonElement id) {
        return id == null ? Optional.empty() : block(id.getAsString());
    }

    /** The block, or empty if its mod is not installed. */
    public static Optional<Block> block(String id) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id));
    }

    private static Rgb color(JsonArray color) {
        return new Rgb(color.get(0).getAsInt() / 255.0, color.get(1).getAsInt() / 255.0, color.get(2).getAsInt() / 255.0);
    }
}
