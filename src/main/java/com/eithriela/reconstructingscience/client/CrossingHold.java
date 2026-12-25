package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.SubLevelRenderData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

import java.util.List;
import java.util.UUID;

/**
 * Hides the moment the player crosses between a planet's surface and space. The server sends
 * {@link com.eithriela.reconstructingscience.network.SpaceCrossingPayload} right before the move; the client copies
 * the frame it last showed and keeps drawing it over everything until the new level is ready (no loading screen, the
 * ship loaded and every section of it meshed, the player back in their seat), then fades it out.
 *
 * <p>Without this, the new level appears before the ship can be drawn in it: a few frames of empty sky, then the ship
 * pops in. Packets are handled at the start of a frame, before the frame clears the main render target, so the copy
 * is the last frame the player saw.
 */
public final class CrossingHold {
    /** Longest wait for the level change after the payload: a move the server could not make sends none. */
    private static final long CHANGE_LIMIT_NANOS = 300_000_000L;
    /** Longest hold after the level change. */
    private static final long HOLD_LIMIT_NANOS = 2_000_000_000L;
    /** Frames the new level must have been ready for before the hold fades, so it has been drawn complete. */
    private static final int READY_FRAMES = 2;
    private static final long FADE_NANOS = 150_000_000L;

    private enum Stage {
        IDLE,
        /** Frame copied; the level has not changed yet. */
        WAITING,
        /** In the new level, waiting for it to be ready. */
        HOLDING,
        FADING
    }

    private static Stage stage = Stage.IDLE;
    @Nullable
    private static TextureTarget frame;
    private static List<UUID> ship = List.of();
    private static boolean seated;
    @Nullable
    private static ClientLevel fromLevel;
    private static long startedAt;
    private static long changedAt;
    private static long releasedAt;
    private static int readyFrames;

    private CrossingHold() {
    }

    /** The player is about to cross, with the sub-levels {@code crossingShip} (empty for a player on their own). */
    public static void begin(List<UUID> crossingShip) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        RenderTarget main = minecraft.getMainRenderTarget();
        if (frame == null || frame.width != main.width || frame.height != main.height) {
            if (frame != null) {
                frame.destroyBuffers();
            }
            frame = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, frame.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);

        ship = List.copyOf(crossingShip);
        seated = minecraft.player.isPassenger();
        fromLevel = minecraft.level;
        startedAt = System.nanoTime();
        readyFrames = 0;
        stage = Stage.WAITING;
    }

    /** Whether a crossing is being hidden, from the server's announcement until the new level is shown. */
    public static boolean isActive() {
        return stage != Stage.IDLE;
    }

    /** At the end of each frame, before it is shown: draws the copied frame over it while holding. */
    public static void render() {
        if (stage == Stage.IDLE || frame == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        long now = System.nanoTime();
        update(minecraft, now);
        float opacity = stage == Stage.FADING ? 1.0f - (float) (now - releasedAt) / FADE_NANOS : 1.0f;
        RenderTarget main = minecraft.getMainRenderTarget();
        if (stage == Stage.IDLE || opacity <= 0.0f || main.width != frame.width || main.height != frame.height) {
            stage = Stage.IDLE;
            return;
        }
        main.bindWrite(true);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.CONSTANT_ALPHA, GlStateManager.DestFactor.ONE_MINUS_CONSTANT_ALPHA);
        GL14.glBlendColor(0.0f, 0.0f, 0.0f, opacity);
        frame.blitToScreen(main.width, main.height, false);
        GL14.glBlendColor(0.0f, 0.0f, 0.0f, 0.0f);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static void update(Minecraft minecraft, long now) {
        if (stage == Stage.WAITING) {
            if (minecraft.level != null && minecraft.level != fromLevel) {
                stage = Stage.HOLDING;
                changedAt = now;
                fromLevel = null;
            } else if (now - startedAt > CHANGE_LIMIT_NANOS) {
                release(now, "the level did not change");
            }
        }
        if (stage == Stage.HOLDING) {
            String missing = missing(minecraft);
            if (missing != null) {
                readyFrames = 0;
                if (now - changedAt > HOLD_LIMIT_NANOS) {
                    release(now, "timed out waiting for the " + missing);
                }
            } else if (++readyFrames > READY_FRAMES) {
                release(now, "ready");
            }
        }
    }

    /** What the new level still lacks before it can be shown, or {@code null} if it is ready. */
    @Nullable
    private static String missing(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (level == null || player == null) {
            return "level";
        }
        if (minecraft.screen instanceof ReceivingLevelScreen) {
            return "level to load";
        }
        if (seated && !player.isPassenger()) {
            return "seat";
        }
        ClientSubLevelContainer container = SubLevelContainer.getContainer(level);
        for (UUID id : ship) {
            if (container == null || !(container.getSubLevel(id) instanceof ClientSubLevel subLevel) || subLevel.isRemoved()) {
                return "ship";
            }
            if (!subLevel.isFinalized()) {
                return "ship's blocks";
            }
            SubLevelRenderData renderData = subLevel.getRenderData();
            BoundingBox3ic bounds = subLevel.getPlot().getBoundingBox();
            if (renderData == null) {
                return "ship's meshes";
            }
            if (bounds == null) {
                continue;
            }
            for (int x = bounds.minX() >> 4; x <= bounds.maxX() >> 4; x++) {
                for (int y = bounds.minY() >> 4; y <= bounds.maxY() >> 4; y++) {
                    for (int z = bounds.minZ() >> 4; z <= bounds.maxZ() >> 4; z++) {
                        if (!renderData.isSectionCompiled(x, y, z)) {
                            return "ship's meshes";
                        }
                    }
                }
            }
        }
        return null;
    }

    private static void release(long now, String reason) {
        if (stage == Stage.HOLDING) {
            ReconstructingScience.LOGGER.info("Crossing: new level after {} ms, shown after {} ms ({})",
                    (changedAt - startedAt) / 1_000_000, (now - startedAt) / 1_000_000, reason);
        } else {
            ReconstructingScience.LOGGER.info("Crossing: {} within {} ms", reason, (now - startedAt) / 1_000_000);
        }
        stage = Stage.FADING;
        releasedAt = now;
        fromLevel = null;
    }

    public static void reset() {
        stage = Stage.IDLE;
        fromLevel = null;
        ship = List.of();
        if (frame != null) {
            frame.destroyBuffers();
            frame = null;
        }
    }
}
