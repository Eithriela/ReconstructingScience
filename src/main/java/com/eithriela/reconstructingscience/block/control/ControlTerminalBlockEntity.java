package com.eithriela.reconstructingscience.block.control;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.block.warp.WarpCoreBlockEntity;
import com.eithriela.reconstructingscience.control.FlightComputer;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import com.eithriela.reconstructingscience.network.PilotStatusPayload;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Control Terminal: the centre of a ship's control network. It holds the thrusters, the Control Seat and the Warp
 * Core bound to it with a Linker, and its two modes, and runs a {@link FlightComputer} over them every server tick.
 * <p>
 * Bound devices are saved as offsets from the terminal, not as positions. Sable moves a ship's blocks when it
 * assembles the ship and when the ship changes dimension, and offsets survive the move. The modes and the pilot's
 * target direction are saved too, so a ship keeps hovering after a relog or when its chunk reloads.
 */
public class ControlTerminalBlockEntity extends BlockEntity {
    private static final String TAG_THRUSTERS = "thrusters";
    private static final String TAG_SEAT = "seat";
    private static final String TAG_WARP_CORE = "warp_core";
    private static final String TAG_ANTI_GRAVITY = "anti_gravity";
    private static final String TAG_PILOT = "pilot";
    private static final String TAG_TARGET = "pilot_target";
    private static final String TAG_TURN_SPEED = "turn_speed";
    private static final String TAG_FREE_ROLL = "free_roll";

    /** Range of the pilot mode turn speed setting, a multiplier on the configured turn rate. */
    public static final double MIN_TURN_SPEED = 0.25;
    public static final double MAX_TURN_SPEED = 3.0;
    public static final double DEFAULT_TURN_SPEED = 1.0;
    private static final String TAG_THRUSTER_COUNT = "thruster_count";
    private static final String TAG_HAS_SEAT = "has_seat";
    private static final String TAG_HAS_WARP_CORE = "has_warp_core";

    /** How often bound positions are checked for blocks that are gone, in ticks. */
    private static final int PRUNE_INTERVAL = 40;
    /** How often the pilot's client is told it is still piloting, in ticks. */
    private static final int STATUS_RESEND_INTERVAL = 40;

    private final List<BlockPos> thrusters = new ArrayList<>();
    @Nullable
    private BlockPos seat;
    @Nullable
    private BlockPos warpCore;
    private boolean antiGravity;
    private boolean pilot;
    private double turnSpeed = DEFAULT_TURN_SPEED;
    private boolean freeRoll;
    /** World direction the pilot wants the seat to face. */
    @Nullable
    private Vector3d pilotTarget;

    private final FlightComputer computer = new FlightComputer();

    @Nullable
    private UUID statusPlayer;
    private boolean statusActive;
    private int statusTimer;

    /** Client side: what the GUI shows. */
    private int clientThrusterCount;
    private boolean clientHasSeat;
    private boolean clientHasWarpCore;

    public ControlTerminalBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CONTROL_TERMINAL.get(), pos, state);
    }

    // Bindings

    private BlockPos offsetOf(BlockPos pos) {
        return pos.subtract(worldPosition);
    }

    public boolean isThrusterBound(BlockPos pos) {
        return thrusters.contains(offsetOf(pos));
    }

    public void bindThruster(BlockPos pos) {
        BlockPos offset = offsetOf(pos);
        if (!thrusters.contains(offset)) {
            thrusters.add(offset);
            changed();
        }
    }

    public void unbindThruster(BlockPos pos) {
        if (thrusters.remove(offsetOf(pos))) changed();
    }

    public int getThrusterCount() {
        return level != null && level.isClientSide ? clientThrusterCount : thrusters.size();
    }

    @Nullable
    public BlockPos getSeatPos() {
        return seat == null ? null : worldPosition.offset(seat);
    }

    public boolean hasSeat() {
        return level != null && level.isClientSide ? clientHasSeat : seat != null;
    }

    public boolean hasWarpCore() {
        return level != null && level.isClientSide ? clientHasWarpCore : warpCore != null;
    }

    public boolean isDeviceBound(TerminalDeviceBlockEntity device) {
        return device == boundDevice(device);
    }

    /** Binds a Control Seat or a Warp Core, replacing the previous one. */
    public void bindDevice(TerminalDeviceBlockEntity device) {
        TerminalDeviceBlockEntity old = boundDevice(device);
        if (old != null && old != device) old.setTerminalPos(null);
        device.setTerminalPos(worldPosition);
        setDevice(device, offsetOf(device.getBlockPos()));
    }

    public void unbindDevice(TerminalDeviceBlockEntity device) {
        if (!isDeviceBound(device)) return;
        device.setTerminalPos(null);
        setDevice(device, null);
    }

    /** The bound device of the same kind as {@code device}, if any. */
    @Nullable
    private TerminalDeviceBlockEntity boundDevice(TerminalDeviceBlockEntity device) {
        return device instanceof WarpCoreBlockEntity ? getWarpCore() : getSeat();
    }

    private void setDevice(TerminalDeviceBlockEntity device, @Nullable BlockPos offset) {
        if (device instanceof WarpCoreBlockEntity) {
            warpCore = offset;
        } else {
            seat = offset;
        }
        changed();
    }

    // Modes

    public boolean isAntiGravity() {
        return antiGravity;
    }

    public boolean isPilot() {
        return pilot;
    }

    public void setAntiGravity(boolean on) {
        if (antiGravity == on) return;
        antiGravity = on;
        changed();
    }

    public void setPilot(boolean on) {
        if (pilot == on) return;
        pilot = on;
        // Start by holding the heading the ship has now. The pilot's client then sends where the pilot looks.
        pilotTarget = on ? currentSeatForward() : null;
        changed();
    }

    public double getTurnSpeed() {
        return turnSpeed;
    }

    public boolean isFreeRoll() {
        return freeRoll;
    }

    public void setTurnSpeed(double speed) {
        if (!Double.isFinite(speed)) return;
        speed = Math.clamp(speed, MIN_TURN_SPEED, MAX_TURN_SPEED);
        if (speed == turnSpeed) return;
        turnSpeed = speed;
        changed();
    }

    public void setFreeRoll(boolean on) {
        if (freeRoll == on) return;
        freeRoll = on;
        changed();
    }

    /** Client-side optimistic update, so the GUI reacts before the server answers. */
    public void setSettingsClient(boolean antiGravity, boolean pilot, boolean freeRoll, double turnSpeed) {
        this.antiGravity = antiGravity;
        this.pilot = pilot;
        this.freeRoll = freeRoll;
        this.turnSpeed = turnSpeed;
    }

    public void setPilotTarget(Vector3dc direction) {
        if (!pilot || !direction.isFinite() || direction.lengthSquared() < 1e-12) return;
        Vector3d normalised = new Vector3d(direction).normalize();
        if (pilotTarget == null || pilotTarget.distanceSquared(normalised) > 1e-10) {
            pilotTarget = normalised;
            setChanged();
        }
    }

    /** The bound Control Seat, if it still exists and is still bound back to this terminal. */
    @Nullable
    public ControlSeatBlockEntity getSeat() {
        BlockPos pos = getSeatPos();
        if (pos == null || level == null) return null;
        return ThrusterDriver.blockEntityAt(level, pos) instanceof ControlSeatBlockEntity seatBe
                && worldPosition.equals(seatBe.getTerminalPos()) ? seatBe : null;
    }

    /** The bound Warp Core, if it still exists and is still bound back to this terminal. */
    @Nullable
    public WarpCoreBlockEntity getWarpCore() {
        if (warpCore == null || level == null) return null;
        return ThrusterDriver.blockEntityAt(level, worldPosition.offset(warpCore)) instanceof WarpCoreBlockEntity core
                && worldPosition.equals(core.getTerminalPos()) ? core : null;
    }

    /** The seat's forward direction in the ship's frame (the plot's block axes). */
    @Nullable
    private Vector3d seatForwardLocal() {
        ControlSeatBlockEntity seatBe = getSeat();
        if (seatBe == null) return null;
        BlockState state = seatBe.getBlockState();
        if (!state.hasProperty(ControlSeatBlock.FACING)) return null;
        var facing = state.getValue(ControlSeatBlock.FACING);
        return new Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ());
    }

    /** The seat's forward direction in the world, given the ship's orientation now. */
    @Nullable
    private Vector3d currentSeatForward() {
        Vector3d forward = seatForwardLocal();
        if (forward == null || level == null) return null;
        SubLevel ship = Sable.HELPER.getContaining(level, worldPosition);
        return ship == null ? forward : new Quaterniond(ship.logicalPose().orientation()).transform(forward);
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // Ticking

    void serverTick() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (serverLevel.getGameTime() % PRUNE_INTERVAL == 0) pruneMissing();

        Vector3d seatForward = seatForwardLocal();
        updatePilotStatus(seatForward != null ? findPilot() : null);
        if (pilot && pilotTarget == null) pilotTarget = currentSeatForward();

        List<BlockPos> positions = new ArrayList<>(thrusters.size());
        for (BlockPos offset : thrusters) positions.add(worldPosition.offset(offset));
        computer.tick(serverLevel, worldPosition, positions, antiGravity, pilot, pilotTarget, seatForward,
                turnSpeed, freeRoll);
    }

    /** Drops bound devices whose block is gone. Only where the chunk is loaded, so unloaded parts are kept. */
    private void pruneMissing() {
        boolean removed = thrusters.removeIf(offset -> {
            BlockPos pos = worldPosition.offset(offset);
            return ThrusterDriver.isLoaded(level, pos) && !ThrusterDriver.isThruster(ThrusterDriver.blockEntityAt(level, pos));
        });
        BlockPos seatPos = getSeatPos();
        if (seatPos != null && ThrusterDriver.isLoaded(level, seatPos) && getSeat() == null) {
            seat = null;
            removed = true;
        }
        if (warpCore != null && ThrusterDriver.isLoaded(level, worldPosition.offset(warpCore)) && getWarpCore() == null) {
            warpCore = null;
            removed = true;
        }
        if (removed) changed();
    }

    /** The player sitting in the bound Control Seat, if any. */
    @Nullable
    private ServerPlayer findPilot() {
        BlockPos seatPos = getSeatPos();
        if (seatPos == null || level == null) return null;
        for (SeatEntity seatEntity : level.getEntitiesOfClass(SeatEntity.class, new AABB(seatPos))) {
            for (Entity passenger : seatEntity.getPassengers()) {
                if (passenger instanceof ServerPlayer player) return player;
            }
        }
        return null;
    }

    /** Tells the seated player's client whether to show the target circle and lock the view to the target. */
    private void updatePilotStatus(@Nullable ServerPlayer player) {
        boolean active = pilot && player != null;
        UUID id = player == null ? null : player.getUUID();
        BlockPos seatPos = getSeatPos();

        boolean samePlayer = id == null ? statusPlayer == null : id.equals(statusPlayer);
        if (!samePlayer && statusPlayer != null && statusActive && level instanceof ServerLevel serverLevel
                && serverLevel.getPlayerByUUID(statusPlayer) instanceof ServerPlayer previous) {
            PacketDistributor.sendToPlayer(previous, new PilotStatusPayload(false, worldPosition));
        }
        boolean resend = active && ++statusTimer >= STATUS_RESEND_INTERVAL;
        if (player != null && seatPos != null && (!samePlayer || active != statusActive || resend)) {
            PacketDistributor.sendToPlayer(player, new PilotStatusPayload(active, seatPos));
            statusTimer = 0;
        }
        statusPlayer = id;
        statusActive = active;
    }

    /** Called when the terminal block is broken: hands the thrusters back and unlinks the seat and the Warp Core. */
    void onBroken() {
        computer.release();
        ControlSeatBlockEntity seatBe = getSeat();
        if (seatBe != null) seatBe.setTerminalPos(null);
        TerminalDeviceBlockEntity core = getWarpCore();
        if (core != null) core.setTerminalPos(null);
        if (statusActive && statusPlayer != null && level instanceof ServerLevel serverLevel
                && serverLevel.getPlayerByUUID(statusPlayer) instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, new PilotStatusPayload(false, worldPosition));
        }
    }

    // Saving and syncing

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put(TAG_THRUSTERS, new LongArrayTag(thrusters.stream().mapToLong(BlockPos::asLong).toArray()));
        if (seat != null) tag.putLong(TAG_SEAT, seat.asLong());
        if (warpCore != null) tag.putLong(TAG_WARP_CORE, warpCore.asLong());
        tag.putBoolean(TAG_ANTI_GRAVITY, antiGravity);
        tag.putBoolean(TAG_PILOT, pilot);
        tag.putDouble(TAG_TURN_SPEED, turnSpeed);
        tag.putBoolean(TAG_FREE_ROLL, freeRoll);
        if (pilotTarget != null) {
            CompoundTag target = new CompoundTag();
            target.putDouble("x", pilotTarget.x);
            target.putDouble("y", pilotTarget.y);
            target.putDouble("z", pilotTarget.z);
            tag.put(TAG_TARGET, target);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains(TAG_THRUSTER_COUNT)) {
            // Update packet sent to the client.
            clientThrusterCount = tag.getInt(TAG_THRUSTER_COUNT);
            clientHasSeat = tag.getBoolean(TAG_HAS_SEAT);
            clientHasWarpCore = tag.getBoolean(TAG_HAS_WARP_CORE);
        } else {
            thrusters.clear();
            for (long offset : tag.getLongArray(TAG_THRUSTERS)) thrusters.add(BlockPos.of(offset));
            seat = tag.contains(TAG_SEAT) ? BlockPos.of(tag.getLong(TAG_SEAT)) : null;
            warpCore = tag.contains(TAG_WARP_CORE) ? BlockPos.of(tag.getLong(TAG_WARP_CORE)) : null;
            pilotTarget = null;
            if (tag.contains(TAG_TARGET)) {
                CompoundTag target = tag.getCompound(TAG_TARGET);
                pilotTarget = new Vector3d(target.getDouble("x"), target.getDouble("y"), target.getDouble("z"));
            }
        }
        antiGravity = tag.getBoolean(TAG_ANTI_GRAVITY);
        pilot = tag.getBoolean(TAG_PILOT);
        // Terminals saved before the setting existed get the default.
        turnSpeed = tag.contains(TAG_TURN_SPEED)
                ? Math.clamp(tag.getDouble(TAG_TURN_SPEED), MIN_TURN_SPEED, MAX_TURN_SPEED)
                : DEFAULT_TURN_SPEED;
        freeRoll = tag.getBoolean(TAG_FREE_ROLL);
    }

    /** Clients only need the modes, the pilot settings and how many devices are bound. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        tag.putBoolean(TAG_ANTI_GRAVITY, antiGravity);
        tag.putBoolean(TAG_PILOT, pilot);
        tag.putDouble(TAG_TURN_SPEED, turnSpeed);
        tag.putBoolean(TAG_FREE_ROLL, freeRoll);
        tag.putInt(TAG_THRUSTER_COUNT, thrusters.size());
        tag.putBoolean(TAG_HAS_SEAT, seat != null);
        tag.putBoolean(TAG_HAS_WARP_CORE, warpCore != null);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
