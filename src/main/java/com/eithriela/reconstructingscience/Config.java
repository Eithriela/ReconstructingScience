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

    public static final ModConfigSpec.IntValue KEEP_LOADED_RADIUS = BUILDER
            .comment("Space: chunks within this many blocks (horizontally) of a planet's arrival point stay loaded and",
                    "ticking, so arriving ships never wait for chunks. A space chunk is 254 sections tall, so each one",
                    "costs far more memory than an overworld chunk. 0 turns this off.")
            .defineInRange("space.keepLoadedRadius", 64, 0, 1024);

    public static final ModConfigSpec.DoubleValue CONTROL_LINEAR_DAMPING = BUILDER
            .comment("Control Terminal, anti-gravity mode: how fast the ship's velocity is braked to zero, per second.",
                    "Higher stops sooner but needs more thrust and can overshoot with slow-responding thrusters.")
            .defineInRange("controlTerminal.linearDamping", 1.5, 0.1, 20.0);

    public static final ModConfigSpec.DoubleValue CONTROL_ANGULAR_DAMPING = BUILDER
            .comment("Control Terminal: how fast the ship's spin is braked toward the wanted spin, per second.")
            .defineInRange("controlTerminal.angularDamping", 4.0, 0.1, 40.0);

    public static final ModConfigSpec.DoubleValue CONTROL_PILOT_TURN_RATE = BUILDER
            .comment("Control Terminal, pilot mode: wanted turn speed per radian of heading error, per second.",
                    "Keep it at most a quarter of angularDamping, or the ship overshoots the target.")
            .defineInRange("controlTerminal.pilotTurnRate", 1.0, 0.05, 10.0);

    public static final ModConfigSpec.DoubleValue CONTROL_PILOT_MAX_TURN_SPEED = BUILDER
            .comment("Control Terminal, pilot mode: fastest the ship is asked to turn, in degrees per second.")
            .defineInRange("controlTerminal.pilotMaxTurnSpeed", 45.0, 1.0, 360.0);

    public static final ModConfigSpec.DoubleValue SOLAR_PANEL_OVERWORLD_POWER = BUILDER
            .comment("Solar Panel: FE per tick on the overworld, in daytime. Everywhere else it scales with the",
                    "starlight there: each star's luminosity over the distance squared, summed over the system's stars.",
                    "A panel works this out when placed, so changing it only affects panels placed afterwards.")
            .defineInRange("solarPanel.overworldPower", 40.0, 0.0, 1_000_000.0);

    static final ModConfigSpec SPEC = BUILDER.build();

    private static boolean validateItemName(final Object obj) {
        return obj instanceof String itemName && BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(itemName));
    }
}
