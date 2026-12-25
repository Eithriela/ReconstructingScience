package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.block.control.ControlSeatBlock;
import com.eithriela.reconstructingscience.network.PilotTargetPayload;
import com.eithriela.reconstructingscience.network.PilotTogglePayload;
import com.eithriela.reconstructingscience.network.SeatWarpCorePayload;
import com.eithriela.reconstructingscience.network.WeaponTriggerPayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.mixinhelpers.camera.camera_rotation.EntitySubLevelRotationHelper;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Client side of pilot mode.
 * <p>
 * Sable turns a seated player's view with the ship: the camera looks along {@code shipOrientation * view(yaw, pitch)}.
 * Sending that look direction as the target would make the target turn with the ship, and the ship chase it forever.
 * So while piloting, the target is kept in world space: mouse movement turns the target, and every frame the
 * player's yaw and pitch are set so the camera looks exactly at the target, whatever the ship does. The crosshair
 * therefore marks the target, and the target circle (the ship's nose) drifts onto it as the ship turns.
 */
public final class PilotClient {
    public static final KeyMapping PILOT_KEY = new KeyMapping("key.reconstructingscience.pilot_mode",
            InputConstants.Type.KEYSYM, InputConstants.KEY_R, "key.categories.reconstructingscience");
    /** Opens the star map of the Warp Core linked to the Control Seat's terminal. */
    public static final KeyMapping STAR_MAP_KEY = new KeyMapping("key.reconstructingscience.star_map",
            InputConstants.Type.KEYSYM, InputConstants.KEY_M, "key.categories.reconstructingscience");

    private static final int CIRCLE_RADIUS = 7;
    private static final int CIRCLE_COLOUR = 0xE055FFFF;
    /** Ticks between target updates when the target hasn't moved, in case one was lost. */
    private static final int RESEND_INTERVAL = 20;
    /** Ticks between messages that the left mouse button is still held. */
    private static final int TRIGGER_RESEND_INTERVAL = 10;

    /** Server says the player sits in a Control Seat whose terminal has pilot mode on. */
    private static boolean active;
    /** Server says weapons are linked to that terminal: the left mouse button fires them. */
    private static boolean armed;
    @Nullable
    private static BlockPos seatPos;

    /** World direction the pilot wants to face, or null until the first frame of piloting. */
    @Nullable
    private static Vector3d target;
    /** Ship orientation, yaw and pitch from the last frame, to tell mouse movement apart. */
    private static final Quaterniond lastShip = new Quaterniond();
    private static float lastYaw;
    private static float lastPitch;

    @Nullable
    private static Vector3f lastSent;
    private static int ticksSinceSend;
    private static boolean triggerHeld;
    private static int ticksSinceTrigger;
    /** Vertical field of view of the last rendered frame, in degrees. */
    private static double fov = 70;

    private PilotClient() {
    }

    public static void onStatus(boolean nowActive, BlockPos seat, boolean nowArmed) {
        if (!nowActive || !seat.equals(seatPos)) target = null;
        active = nowActive;
        armed = nowActive && nowArmed;
        seatPos = nowActive ? seat : null;
    }

    public static void reset() {
        active = false;
        armed = false;
        seatPos = null;
        target = null;
        lastSent = null;
        triggerHeld = false;
    }

    private static boolean isPiloting(@Nullable LocalPlayer player) {
        return active && seatPos != null && player != null && player.getVehicle() instanceof SeatEntity;
    }

    private static boolean isInControlSeat(@Nullable LocalPlayer player) {
        return player != null && player.getVehicle() instanceof SeatEntity seat
                && player.level().getBlockState(seat.blockPosition()).getBlock() instanceof ControlSeatBlock;
    }

    // Input and syncing

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        while (PILOT_KEY.consumeClick()) {
            if (isInControlSeat(player)) PacketDistributor.sendToServer(PilotTogglePayload.INSTANCE);
        }
        while (STAR_MAP_KEY.consumeClick()) {
            if (isInControlSeat(player)) PacketDistributor.sendToServer(SeatWarpCorePayload.INSTANCE);
        }
        if (!isPiloting(player)) {
            target = null;
            lastSent = null;
            return;
        }
        if (target == null) return;

        Vector3f direction = new Vector3f((float) target.x, (float) target.y, (float) target.z);
        ticksSinceSend++;
        if (lastSent == null || lastSent.distanceSquared(direction) > 1e-8f || ticksSinceSend >= RESEND_INTERVAL) {
            PacketDistributor.sendToServer(new PilotTargetPayload(direction));
            lastSent = direction;
            ticksSinceSend = 0;
        }
    }

    // Weapons

    /**
     * Reads the left mouse button for the weapons. Runs before Minecraft handles the tick's key presses: that would
     * use them up, and drops some while the player recovers from a missed attack.
     */
    public static void tickTrigger() {
        Minecraft mc = Minecraft.getInstance();
        boolean armedPilot = armed && isPiloting(mc.player);
        if (!armedPilot || target == null) {
            triggerHeld = false;
            return;
        }
        int clicks = 0;
        boolean held = false;
        if (mc.screen == null && mc.getOverlay() == null) {
            while (mc.options.keyAttack.consumeClick()) clicks++;
            held = mc.options.keyAttack.isDown();
        }
        ticksSinceTrigger++;
        if (clicks > 0 || held != triggerHeld || held && ticksSinceTrigger >= TRIGGER_RESEND_INTERVAL) {
            PacketDistributor.sendToServer(new WeaponTriggerPayload(held, clicks,
                    new Vector3f((float) target.x, (float) target.y, (float) target.z)));
            triggerHeld = held;
            ticksSinceTrigger = 0;
        }
    }

    /** While the left mouse button fires weapons, it does not also hit the ship's blocks. */
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() || !armed || !isPiloting(Minecraft.getInstance().player)) return;
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    // View

    /** The ship's forward direction in the world: the seat's facing turned by the ship's orientation. */
    @Nullable
    private static Vector3d shipForward(Minecraft mc) {
        if (mc.level == null || seatPos == null) return null;
        BlockState state = mc.level.getBlockState(seatPos);
        if (!state.hasProperty(ControlSeatBlock.FACING)) return null;
        Direction facing = state.getValue(ControlSeatBlock.FACING);
        Vector3d forward = new Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        ClientSubLevel ship = Sable.HELPER.getContainingClient(seatPos);
        return ship == null ? forward : ship.renderPose().orientation().transform(forward);
    }

    /** Vanilla's look direction for a pitch and yaw, in degrees ({@code Entity#calculateViewVector}). */
    private static Vector3d viewVector(float pitch, float yaw) {
        double f = Math.toRadians(pitch);
        double g = Math.toRadians(-yaw);
        return new Vector3d(Math.sin(g) * Math.cos(f), -Math.sin(f), Math.cos(g) * Math.cos(f));
    }

    /** Points the camera at the target, in place of the ship turning it. */
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!isPiloting(player) || event.getCamera().getEntity() != player) return;

        float partialTick = (float) event.getPartialTick();
        // The same orientation Sable's camera mixin applies this frame (identity in Sable's unlocked view).
        Quaterniond ship = EntitySubLevelRotationHelper.getEntityOrientation(player,
                s -> ((ClientSubLevel) s).renderPose(), partialTick, EntitySubLevelRotationHelper.Type.CAMERA);
        if (ship == null) ship = new Quaterniond();

        if (target == null) {
            // Pilot mode just started: look where the ship points, so nothing moves.
            target = shipForward(mc);
            if (target == null) return;
        } else if (Math.abs(player.getYRot() - lastYaw) > 1e-4f || Math.abs(player.getXRot() - lastPitch) > 1e-4f) {
            // The mouse moved since the last frame. Apply the movement as seen in that frame.
            target = lastShip.transform(viewVector(player.getXRot(), player.getYRot()));
        }

        Vector3d local = ship.transformInverse(new Vector3d(target)).normalize();
        float yaw = (float) Math.toDegrees(Math.atan2(-local.x, local.z));
        float pitch = (float) Math.toDegrees(-Math.asin(Math.clamp(local.y, -1, 1)));
        player.setYRot(yaw);
        player.yRotO = yaw;
        player.setXRot(pitch);
        player.xRotO = pitch;
        player.setYHeadRot(yaw);
        player.yHeadRotO = yaw;
        if (!mc.options.getCameraType().isMirrored()) {
            event.setYaw(yaw);
            event.setPitch(pitch);
        }
        lastYaw = yaw;
        lastPitch = pitch;
        lastShip.set(ship);
    }

    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (event.usedConfiguredFov()) fov = event.getFOV();
    }

    // HUD

    /** Draws the target circle where the ship's nose points. It sits on the crosshair once the ship faces the target. */
    public static void renderHud(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (!isPiloting(mc.player) || mc.options.hideGui || mc.options.getCameraType().isMirrored()) return;
        Vector3d forward = shipForward(mc);
        if (forward == null) return;

        Camera camera = mc.gameRenderer.getMainCamera();
        Vector3f look = camera.getLookVector();
        Vector3f up = camera.getUpVector();
        Vector3f left = camera.getLeftVector();
        double depth = forward.x * look.x + forward.y * look.y + forward.z * look.z;
        if (depth < 0.05) return; // Pointing behind the camera.

        double scale = graphics.guiHeight() / 2.0 / Math.tan(Math.toRadians(fov) / 2);
        double x = graphics.guiWidth() / 2.0
                - (forward.x * left.x + forward.y * left.y + forward.z * left.z) / depth * scale;
        double y = graphics.guiHeight() / 2.0
                - (forward.x * up.x + forward.y * up.y + forward.z * up.z) / depth * scale;
        drawCircle(graphics, (int) Math.round(x), (int) Math.round(y));
    }

    private static void drawCircle(GuiGraphics graphics, int cx, int cy) {
        int steps = 48;
        int lastX = Integer.MIN_VALUE, lastY = Integer.MIN_VALUE;
        for (int i = 0; i < steps; i++) {
            double angle = 2 * Math.PI * i / steps;
            int px = cx + (int) Math.round(Math.cos(angle) * CIRCLE_RADIUS);
            int py = cy + (int) Math.round(Math.sin(angle) * CIRCLE_RADIUS);
            if (px == lastX && py == lastY) continue;
            graphics.fill(px, py, px + 1, py + 1, CIRCLE_COLOUR);
            lastX = px;
            lastY = py;
        }
    }
}
