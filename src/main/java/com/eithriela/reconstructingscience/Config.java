package com.eithriela.reconstructingscience;

import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

// An example config class. This is not required, but it's a good idea to have one to keep your config organized.
// Demonstrates how to use Neo's config APIs
public class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue LOG_DIRT_BLOCK = BUILDER
            .comment("Whether to log the dirt block on common setup")
            .define("logDirtBlock", true);

    public static final ModConfigSpec.IntValue MAGIC_NUMBER = BUILDER
            .comment("A magic number")
            .defineInRange("magicNumber", 42, 0, Integer.MAX_VALUE);

    public static final ModConfigSpec.ConfigValue<String> MAGIC_NUMBER_INTRODUCTION = BUILDER
            .comment("What you want the introduction message to be for the magic number")
            .define("magicNumberIntroduction", "The magic number is... ");

    // a list of strings that are treated as resource locations for items
    public static final ModConfigSpec.ConfigValue<List<? extends String>> ITEM_STRINGS = BUILDER
            .comment("A list of items to log on common setup.")
            .defineListAllowEmpty("items", List.of("minecraft:iron_ingot"), () -> "", Config::validateItemName);

    public static final ModConfigSpec.BooleanValue PREGENERATE_PLANET_CHUNKS = BUILDER
            .comment("Space: generate every chunk around each planet that ships can land on, once, in the background.",
                    "Progress is saved, so it carries on after a restart.")
            .define("space.pregeneratePlanetChunks", true);

    public static final ModConfigSpec.IntValue PREGENERATE_MARGIN = BUILDER
            .comment("Space: how far past the arrival height (planet radius + space_margin) to pregenerate, in blocks.")
            .defineInRange("space.pregenerateMargin", 64, 0, 4096);

    public static final ModConfigSpec.IntValue KEEP_LOADED_RADIUS = BUILDER
            .comment("Space: chunks within this many blocks (horizontally) of a planet's arrival point stay loaded and",
                    "ticking, so arriving ships never wait for chunks. A space chunk is 254 sections tall, so each one",
                    "costs far more memory than an overworld chunk. 0 turns this off.")
            .defineInRange("space.keepLoadedRadius", 64, 0, 1024);

    static final ModConfigSpec SPEC = BUILDER.build();

    private static boolean validateItemName(final Object obj) {
        return obj instanceof String itemName && BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(itemName));
    }
}
