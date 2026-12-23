package com.eithriela.reconstructingscience.space;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;

import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The star map the Warp Core shows: where each star system is on a flat map. It is the datapack file
 * {@code data/reconstructingscience/reconstructingscience/star_map.json}:
 * <pre>{@code
 * {
 *   "systems": {
 *     "reconstructingscience:sol": { "x": 2, "y": -3 }
 *   }
 * }
 * }</pre>
 * Each key is the space dimension of a star system. The map's centre is 0, 0, x grows to the right and y upward, and
 * the GUI shows at least {@link #RANGE} units each way. Its panel is 1.5 times as wide as it is tall, so x can reach
 * about 1.65 times as far as y before the map gets smaller. If several datapacks have the file, their systems are combined,
 * and a system in more than one takes its position from the pack loaded last. {@code /reload} picks up changes.
 *
 * <p>The distance between two systems here decides the fuel a jump between them needs ({@link WarpDrive#fuelCost}).
 */
public final class StarMap {
    /** Zoomed out, the GUI shows the map from -RANGE to RANGE on both axes, or more on an axis with a star farther out. */
    public static final double RANGE = 100;

    private static final double MAX_COORDINATE = 1_000_000;
    private static final ResourceLocation FILE = ReconstructingScience.id("reconstructingscience/star_map.json");
    private static final Codec<Map<ResourceLocation, Position>> CODEC =
            Codec.unboundedMap(ResourceLocation.CODEC, Position.CODEC).fieldOf("systems").codec();

    private StarMap() {
    }

    /** The star systems on the map that exist on this server, which are the ones a Warp Core can be set to. */
    public static List<Star> stars(MinecraftServer server) {
        Map<ResourceLocation, Position> positions = new LinkedHashMap<>();
        for (Resource resource : server.getResourceManager().getResourceStack(FILE)) {
            try (Reader reader = resource.openAsReader()) {
                positions.putAll(CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow());
            } catch (Exception e) {
                ReconstructingScience.LOGGER.error("Could not read the star map {} from {}", FILE,
                        resource.sourcePackId(), e);
            }
        }

        List<Star> stars = new ArrayList<>();
        for (ResourceLocation system : WarpDrive.starSystems(server)) {
            Position position = positions.remove(system);
            if (position != null) {
                stars.add(new Star(system, position.x(), position.y()));
            } else {
                ReconstructingScience.LOGGER.warn("Star system {} has no position in {}, so Warp Cores do not show it",
                        system, FILE);
            }
        }
        if (!positions.isEmpty()) {
            ReconstructingScience.LOGGER.warn("{} lists star systems that do not exist: {}", FILE, positions.keySet());
        }
        return stars;
    }

    private record Position(double x, double y) {
        private static final Codec<Double> COORDINATE = Codec.doubleRange(-MAX_COORDINATE, MAX_COORDINATE);
        private static final Codec<Position> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                COORDINATE.fieldOf("x").forGetter(Position::x),
                COORDINATE.fieldOf("y").forGetter(Position::y)
        ).apply(instance, Position::new));
    }

    /** A star system and its place on the map. */
    public record Star(ResourceLocation system, double x, double y) {
        public static final StreamCodec<ByteBuf, Star> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Star::system,
                ByteBufCodecs.DOUBLE, Star::x,
                ByteBufCodecs.DOUBLE, Star::y,
                Star::new);
    }
}
