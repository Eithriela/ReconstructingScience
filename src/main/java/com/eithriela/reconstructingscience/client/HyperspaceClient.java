package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.client.sky.CelestialShaderData;
import com.eithriela.reconstructingscience.network.HyperspacePayload;
import com.eithriela.reconstructingscience.space.WarpDrive;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * The hyperspace jump of the warping ship the player is aboard, as the player sees it. The shader pack draws it
 * ({@code shaders/lib/rs/hyperspace.glsl}) from the values {@link #frame} gives, which
 * {@link com.eithriela.reconstructingscience.client.sky.CelestialShaderData} writes into its data texture each frame.
 * Without the shader pack nothing is drawn.
 *
 * <p>Three stages, driven by {@link HyperspacePayload}s from {@link WarpDrive}:
 * <ol>
 *     <li>entering ({@link WarpDrive#ENTER_TICKS}): the sky stretches from the centre of the screen outwards until
 *         the stars are streaks, then a flash;</li>
 *     <li>hyperspace: a swirling tunnel, until the ship has arrived in the destination and is loaded there, since it
 *         stays in front of hyperspace;</li>
 *     <li>exiting ({@link #EXIT_TICKS}): a flash, then the first stage in reverse, revealing the new star system.</li>
 * </ol>
 * Everything but the player's own ship is hidden behind it: the shader keeps only what is inside {@link #shipBoxes}.
 * Timing follows client ticks, like the server's, so it stops while the game is paused.
 */
public final class HyperspaceClient {
    /** How long leaving hyperspace takes, in ticks. */
    private static final int EXIT_TICKS = 10;
    /** After the ship has arrived and loaded, how long to wait for its chunks to be drawn before leaving hyperspace. */
    private static final int SETTLE_TICKS = 5;
    /**
     * And how many frames must have been drawn meanwhile. After a hitch, such as the change of dimension, the game runs
     * the ticks it missed in a burst before the next frame, which would otherwise use up the wait and part of the exit.
     */
    private static final int SETTLE_FRAMES = 3;
    /** Leave hyperspace anyway if the ship hasn't loaded this long after it arrived. */
    private static final int ARRIVAL_TIMEOUT_TICKS = 100;
    /** Leave hyperspace anyway if the server hasn't said the ship arrived this long after it should have. */
    private static final int HYPERSPACE_TIMEOUT_TICKS = WarpDrive.HYPERSPACE_TICKS + 400;
    /**
     * How bright the light at the end of the tunnel gets as the ship arrives (1 = the full flash), and how long before
     * the arrival it starts to grow. A change of dimension can stall the game for a moment (a shader pack may rebuild
     * its shaders for a dimension it hasn't drawn yet): the last frame then shows this glow rather than a frozen tunnel.
     */
    private static final float ARRIVAL_GLOW = 0.85f;
    private static final float ARRIVAL_GLOW_SECONDS = 0.6f;
    /** Part of the exit spent fading the tunnel into the flash. */
    private static final float EXIT_FLASH_IN = 0.08f;
    /** The most ship boxes the shader takes; more sub-levels are merged into the last box. */
    public static final int MAX_SHIP_BOXES = 4;
    /** Extra room around each ship box, in blocks, so the ship never clips into hyperspace at its edges. */
    private static final double BOX_MARGIN = 1.0;

    private enum Stage {NONE, ENTER, HYPERSPACE, EXIT}

    private static Stage stage = Stage.NONE;
    /** Client ticks in the current stage. */
    private static int stageTicks;
    /** Client ticks since the warp began: the clock of the tunnel's motion. */
    private static int clockTicks;
    private static List<UUID> ship = List.of();
    /** The direction the jump heads in the world, fixed when the warp began. */
    private static final Vector3f axis = new Vector3f(1, 0, 0);
    private static boolean arrived;
    private static int arrivedTicks;
    private static int readyTicks;
    private static int readyFrames;
    /** Where the exit starts from: an aborted jump may not have reached full stretch or full cover. */
    private static boolean exitFromTunnel;
    private static float exitStretch;
    private static float exitFlash;
    private static float exitCover;

    private HyperspaceClient() {
    }

    /**
     * What the shader draws this frame. {@code cover}: how much of hyperspace is drawn over everything but the ship
     * (0 = none). {@code stretch}: how far the stars are stretched into streaks (0 to 1). {@code tunnel}: how much of
     * the hyperspace tunnel shows instead of the streaks. {@code flash}: the white flash between them. {@code clock}:
     * seconds since the warp began, for the tunnel's motion.
     */
    public record Frame(float cover, float stretch, float tunnel, float flash, float clock) {
        public static final Frame NONE = new Frame(0, 0, 0, 0, 0);
    }

    public static void handle(HyperspacePayload payload) {
        switch (payload.stage()) {
            case START -> {
                start(payload.elapsedTicks(), payload.ship(), payload.axis());
                payload.destination().ifPresent(CelestialShaderData::prepareNebula);
            }
            case ARRIVED -> arrived(payload.ship());
            case ABORT -> abort();
        }
    }

    /** The direction the jump heads in the world, a unit vector: the animation is centred on it. */
    public static Vector3fc axis() {
        return axis;
    }

    /** Whether the player is in hyperspace or on the way in or out. */
    public static boolean isActive() {
        return stage != Stage.NONE;
    }

    /** Whether the player is on the way into or inside hyperspace (the ship hasn't come out of it yet). */
    public static boolean isTravelling() {
        return stage == Stage.ENTER || stage == Stage.HYPERSPACE;
    }

    private static void start(int elapsedTicks, List<UUID> shipIds, Vector3fc heading) {
        ship = List.copyOf(shipIds);
        if (heading.lengthSquared() > 1.0e-6f) axis.set(heading).normalize();
        arrived = false;
        clockTicks = elapsedTicks;
        if (elapsedTicks < WarpDrive.ENTER_TICKS) {
            stage = Stage.ENTER;
            stageTicks = elapsedTicks;
        } else {
            stage = Stage.HYPERSPACE;
            stageTicks = elapsedTicks - WarpDrive.ENTER_TICKS;
        }
    }

    private static void arrived(List<UUID> shipIds) {
        if (!isTravelling()) return;
        if (!shipIds.isEmpty()) ship = List.copyOf(shipIds);
        if (stage == Stage.ENTER) {
            // Only if the jump began late here: the flash hides the switch.
            stage = Stage.HYPERSPACE;
            stageTicks = 0;
        }
        arrived = true;
        arrivedTicks = 0;
        readyTicks = 0;
        readyFrames = 0;
    }

    private static void abort() {
        if (isTravelling()) beginExit(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
    }

    public static void reset() {
        stage = Stage.NONE;
        ship = List.of();
        arrived = false;
    }

    /** Advances the jump by one client tick. */
    public static void tick() {
        if (stage == Stage.NONE) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            reset();
            return;
        }
        if (minecraft.isPaused()) return;
        stageTicks++;
        clockTicks++;
        switch (stage) {
            case ENTER -> {
                if (stageTicks >= WarpDrive.ENTER_TICKS) {
                    stage = Stage.HYPERSPACE;
                    stageTicks = 0;
                }
            }
            case HYPERSPACE -> {
                if (arrived) {
                    arrivedTicks++;
                    readyTicks = shipLoaded(minecraft) ? readyTicks + 1 : 0;
                    if (readyTicks == 0) readyFrames = 0;
                    if (readyTicks >= SETTLE_TICKS && readyFrames >= SETTLE_FRAMES
                            || arrivedTicks >= ARRIVAL_TIMEOUT_TICKS) {
                        beginExit(0);
                    }
                } else if (stageTicks >= HYPERSPACE_TIMEOUT_TICKS) {
                    beginExit(0);
                }
            }
            case EXIT -> {
                if (stageTicks >= EXIT_TICKS) reset();
            }
            default -> {
            }
        }
    }

    /** Called once per frame, before it is drawn. */
    public static void renderFrame() {
        if (stage == Stage.HYPERSPACE && arrived && readyTicks > 0) readyFrames++;
    }

    private static void beginExit(float partialTick) {
        Frame now = frame(partialTick);
        exitFromTunnel = stage == Stage.HYPERSPACE;
        exitStretch = exitFromTunnel ? 1 : now.stretch();
        exitFlash = now.flash();
        exitCover = exitFromTunnel ? 1 : now.cover();
        stage = Stage.EXIT;
        stageTicks = 0;
    }

    /** Whether the ship is in the player's level now, and the loading screen of a dimension change is gone. */
    private static boolean shipLoaded(Minecraft minecraft) {
        if (minecraft.screen instanceof ReceivingLevelScreen || minecraft.level == null) return false;
        ClientSubLevelContainer container = SubLevelContainer.getContainer(minecraft.level);
        if (container == null) return false;
        for (UUID id : ship) {
            if (container.getSubLevel(id) instanceof ClientSubLevel subLevel && !subLevel.isRemoved()) return true;
        }
        return ship.isEmpty();
    }

    /** The values the shader draws the jump with this frame; see {@link Frame}. */
    public static Frame frame(float partialTick) {
        if (stage == Stage.NONE) return Frame.NONE;
        float partial = Minecraft.getInstance().isPaused() ? 0 : partialTick;
        float clock = (clockTicks + partial) / 20f;
        switch (stage) {
            case ENTER -> {
                float u = Mth.clamp((stageTicks + partial) / WarpDrive.ENTER_TICKS, 0, 1);
                // Slowly at first, then faster and faster; the flash builds up at the very end.
                float stretch = (float) Math.pow(u, 2.2);
                float flash = square(smoothstep(0.85f, 1f, u));
                float cover = smoothstep(0f, 0.12f, u);
                return new Frame(cover, stretch, 0, flash, clock);
            }
            case HYPERSPACE -> {
                float seconds = (stageTicks + partial) / 20f;
                float untilArrival = WarpDrive.HYPERSPACE_TICKS / 20f - seconds;
                float glow = ARRIVAL_GLOW * smoothstep(ARRIVAL_GLOW_SECONDS, 0f, untilArrival);
                return new Frame(1, 1, 1, Math.max(1 - smoothstep(0f, 0.8f, seconds), glow), clock);
            }
            case EXIT -> {
                float e = Mth.clamp((stageTicks + partial) / EXIT_TICKS, 0, 1);
                if (exitFromTunnel) {
                    // The tunnel fades into a flash, then the stretch of entering plays backwards, quickly.
                    if (e < EXIT_FLASH_IN) {
                        float flash = Math.max(exitFlash, smoothstep(0f, EXIT_FLASH_IN, e));
                        return new Frame(1, 1, 1, flash, clock);
                    }
                    float back = (e - EXIT_FLASH_IN) / (1 - EXIT_FLASH_IN);
                    float stretch = (float) Math.pow(1 - back, 2.2);
                    float flash = 1 - smoothstep(0f, 0.35f, back);
                    float cover = 1 - smoothstep(0.8f, 1f, back);
                    return new Frame(cover, stretch, 0, flash, clock);
                }
                // Called off before hyperspace: back from wherever the stretch had got to.
                float stretch = exitStretch * (float) Math.pow(1 - e, 2.2);
                float flash = exitFlash * (1 - smoothstep(0f, 0.35f, e));
                float cover = exitCover * (1 - smoothstep(0.8f, 1f, e));
                return new Frame(cover, stretch, 0, flash, clock);
            }
            default -> {
                return Frame.NONE;
            }
        }
    }

    /**
     * World-space boxes around the sub-levels of the player's ship, where they are drawn this frame, a little larger
     * than the ship. Up to {@link #MAX_SHIP_BOXES}: the biggest each get their own, the rest share the last one.
     */
    public static List<BoundingBox3d> shipBoxes(ClientLevel level, float partialTick) {
        ClientSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || ship.isEmpty()) return List.of();
        List<BoundingBox3d> boxes = new ArrayList<>();
        for (UUID id : ship) {
            if (!(container.getSubLevel(id) instanceof ClientSubLevel subLevel) || subLevel.isRemoved()) continue;
            BoundingBox3ic plot = subLevel.getPlot().getBoundingBox();
            if (plot == null) continue;
            BoundingBox3d local = new BoundingBox3d(plot.minX(), plot.minY(), plot.minZ(),
                    plot.maxX() + 1.0, plot.maxY() + 1.0, plot.maxZ() + 1.0);
            boxes.add(local.transform(subLevel.renderPose(partialTick), new BoundingBox3d()).expand(BOX_MARGIN));
        }
        if (boxes.size() <= MAX_SHIP_BOXES) return boxes;
        boxes.sort(Comparator.comparingDouble(HyperspaceClient::volume).reversed());
        BoundingBox3d rest = new BoundingBox3d(boxes.get(MAX_SHIP_BOXES - 1));
        for (int i = MAX_SHIP_BOXES; i < boxes.size(); i++) rest.expandTo(boxes.get(i));
        List<BoundingBox3d> merged = new ArrayList<>(boxes.subList(0, MAX_SHIP_BOXES - 1));
        merged.add(rest);
        return merged;
    }

    private static double volume(BoundingBox3d box) {
        return (box.maxX - box.minX) * (box.maxY - box.minY) * (box.maxZ - box.minZ);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static float square(float x) {
        return x * x;
    }
}
