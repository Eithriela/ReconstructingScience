package com.eithriela.reconstructingscience.planet;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.planet.site.Sites;
import com.eithriela.reconstructingscience.space.CelestialBody;
import com.eithriela.reconstructingscience.space.ModSpace;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * {@code /planet info <planet>}, {@code /planet tp <planet>} and {@code /planet sites}, for operators: what a planet is
 * like, a way there without a ship, and the ruins and settlements around.
 */
public final class PlanetCommand {
    private static final DynamicCommandExceptionType UNKNOWN = new DynamicCommandExceptionType(
            name -> Component.translatable("commands.reconstructingscience.planet.unknown", name));

    private static final TicketType<ChunkPos> TICKET = TicketType.create(ReconstructingScience.MODID + ":planet_teleport",
            Comparator.comparingLong(ChunkPos::toLong), 40);

    /** The players on their way to a planet by command, by UUID. */
    private static final Map<UUID, Teleport> TELEPORTS = new HashMap<>();

    private record Teleport(ResourceKey<Level> dimension, BlockPos site, CommandSourceStack source) {
    }

    private PlanetCommand() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("planet").requires(source -> source.hasPermission(2))
                .then(Commands.literal("info").executes(context -> info(context, here(context))).then(planetArgument()
                        .executes(context -> info(context, planet(context)))))
                .then(Commands.literal("tp").then(planetArgument().executes(PlanetCommand::teleport)))
                .then(Commands.literal("sites").executes(PlanetCommand::sites)));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> planetArgument() {
        return Commands.argument("planet", StringArgumentType.word()).suggests((context, builder) ->
                SharedSuggestionProvider.suggest(planets(context.getSource()).map(entry -> entry.getKey().location().getPath()), builder));
    }

    private static Stream<Map.Entry<ResourceKey<CelestialBody>, CelestialBody>> planets(CommandSourceStack source) {
        Registry<CelestialBody> bodies = source.registryAccess().registryOrThrow(ModSpace.CELESTIAL_BODY);
        return bodies.entrySet().stream().filter(entry -> entry.getValue().surface()
                .filter(surface -> surface.worldgen().isPresent()).isPresent());
    }

    private static ResourceKey<Level> planet(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String name = StringArgumentType.getString(context, "planet");
        return planets(context.getSource()).filter(entry -> entry.getKey().location().getPath().equals(name.toLowerCase(Locale.ROOT)))
                .findFirst().map(entry -> entry.getValue().surface().orElseThrow().dimension())
                .orElseThrow(() -> UNKNOWN.create(name));
    }

    private static ResourceKey<Level> here(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerLevel level = context.getSource().getLevel();
        if (PlanetLevel.profileOf(level) == null) throw UNKNOWN.create(level.dimension().location().toString());
        return level.dimension();
    }

    private static int info(CommandContext<CommandSourceStack> context, ResourceKey<Level> dimension) {
        PlanetProfile profile = PlanetLevels.profile(dimension).join();
        PlanetClimate climate = profile.climate();
        String text = String.format(Locale.ROOT, "%s: %s, %.0f K, starlight %.2f, atmosphere %.2f, %.2f g\nLandforms: %s\nBiomes: %s\nOres: %s\nMissing ores: %s\nSites: %s\nPlants: %s\nFormations: %s\nLanding site: %s",
                profile.body().location().getPath(), climate.type().getSerializedName(), climate.temperature(), climate.starlight(),
                climate.atmosphere(), climate.gravity(), profile.terrain().forms(),
                profile.biomes().land().stream().map(slot -> slot.biome().getRegisteredName()).toList(),
                profile.ores().deposits().stream().map(deposit -> deposit.ore().name() + (deposit.specialty() ? " (rich)" : "")).toList(),
                profile.ores().missing(), profile.sites().cultures(), profile.flora().species(), profile.formations().formations(),
                profile.landingSite().toShortString());
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int teleport(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        ResourceKey<Level> dimension = planet(context);
        ServerLevel level = PlanetLevels.getOrCreate(context.getSource().getServer(), dimension);
        if (level == null) throw UNKNOWN.create(dimension.location().toString());
        BlockPos site = PlanetLevels.profile(dimension).join().landingSite();
        TELEPORTS.put(player.getUUID(), new Teleport(dimension, site, context.getSource()));
        return 1;
    }

    /**
     * Teleports players once the chunk they go to is generated. Asking for it in the command itself would stop the
     * whole server until it is there, which takes seconds on a planet nobody has been to.
     */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (TELEPORTS.isEmpty()) return;
        MinecraftServer server = event.getServer();
        TELEPORTS.entrySet().removeIf(entry -> {
            Teleport teleport = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            ServerLevel level = PlanetLevels.getOrCreate(server, teleport.dimension);
            if (player == null || level == null) return true;
            BlockPos site = teleport.site;
            ChunkPos chunk = new ChunkPos(site);
            level.getChunkSource().addRegionTicket(TICKET, chunk, 3, chunk);
            if (level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null) return false;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, site.getX(), site.getZ());
            player.teleportTo(level, site.getX() + 0.5, y, site.getZ() + 0.5, player.getYRot(), player.getXRot());
            teleport.source.sendSuccess(() -> Component.translatable("commands.reconstructingscience.planet.teleported",
                    teleport.dimension.location().toString()), true);
            return true;
        });
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        TELEPORTS.clear();
    }

    private static int sites(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        PlanetProfile profile = PlanetLevels.profile(here(context)).join();
        List<Sites.Plan> plans = profile.sites().nearest(BlockPos.containing(context.getSource().getPosition()), 3);
        if (plans.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.translatable("commands.reconstructingscience.planet.no_sites"), false);
        }
        for (Sites.Plan plan : plans.subList(0, Math.min(6, plans.size()))) {
            context.getSource().sendSuccess(() -> Component.literal(plan.culture() + " at " + plan.x() + ", " + plan.base() + ", " + plan.z()), false);
        }
        return plans.size();
    }
}
