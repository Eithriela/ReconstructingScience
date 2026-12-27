package com.eithriela.reconstructingscience.block.control;

import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.block.warp.WarpCoreBlockEntity;
import com.eithriela.reconstructingscience.block.weapon.PhotonCannonBlockEntity;
import com.eithriela.reconstructingscience.block.weapon.WeaponBlockEntity;
import com.eithriela.reconstructingscience.control.FlightComputer;
import com.eithriela.reconstructingscience.control.LinkReceiver;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import com.eithriela.reconstructingscience.network.PilotStatusPayload;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Control Terminal: the centre of a ship's control network. It holds the thrusters, the Control Seat, the Warp Core
 * and the weapons bound to it with a Linker, and its two modes, and runs a {@link FlightComputer} over the thrusters
 * every server tick. In pilot mode it passes the pilot's left mouse button on to the weapons.
 * <p>
 * It also has two thrust channels, forward and backward along the Control Seat. Each is a frequency of Create's
 * Redstone Links, and its signal is the speed, or without anti-gravity the throttle.
 * <p>
 * Bound devices are saved as offsets from the terminal, not as positions. Sable moves a ship's blocks when it
 * assembles the ship and when the ship changes dimension, and offsets survive the move. The modes and the pilot's
 * target direction are saved too, so a ship keeps hovering after a relog or when its chunk reloads.
 */
public class ControlTerminalBlockEntity extends BlockEntity implements MenuProvider {
    private static final String TAG_THRUSTERS = "thrusters";
    private static final String TAG_SEAT = "seat";
    private static final String TAG_WARP_CORE = "warp_core";
    private static final String TAG_WEAPONS = "weapons";
    private static final String TAG_ANTI_GRAVITY = "anti_gravity";
    private static final String TAG_PILOT = "pilot";
    private static final String TAG_TARGET = "pilot_target";
    private static final String TAG_TURN_SPEED = "turn_speed";
    private static final String TAG_FREE_ROLL = "free_roll";
    private static final String TAG_CHANNELS = "thrust_channels";

    /** Range of the pilot mode turn speed setting, a multiplier on the configured turn rate. */
    public static final double MIN_TURN_SPEED = 0.25;
    public static final double MAX_TURN_SPEED = 3.0;
    public static final double DEFAULT_TURN_SPEED = 1.0;
    private static final String TAG_THRUSTER_COUNT = "thruster_count";
    private static final String TAG_HAS_SEAT = "has_seat";
    private static final String TAG_HAS_WARP_CORE = "has_warp_core";
    private static final String TAG_WEAPON_COUNT = "weapon_count";

    /** Frequency slots: two of the forward channel, then two of the backward channel. */
    public static final int CHANNEL_SLOTS = 4;
    /** How far from the terminal its GUI works, in blocks. */
    private static final double MAX_GUI_DISTANCE = 10;

    /** How often bound positions are checked for blocks that are gone, in ticks. */
    private static final int PRUNE_INTERVAL = 40;
    /** How often the pilot's client is told it is still piloting, in ticks. */
    private static final int STATUS_RESEND_INTERVAL = 40;
    /**
     * The pilot's client repeats that the mouse button is held. Without a word for this many ticks, the weapons stop.
     */
    private static final int TRIGGER_TIMEOUT = 40;

    private final List<BlockPos> thrusters = new ArrayList<>();
    @Nullable
    private BlockPos seat;
    @Nullable
    private BlockPos warpCore;
    private final List<BlockPos> weapons = new ArrayList<>();
    private boolean antiGravity;
    private boolean pilot;
    private double turnSpeed = DEFAULT_TURN_SPEED;
    private boolean freeRoll;
    /** World direction the pilot wants the seat to face. */
    @Nullable
    private Vector3d pilotTarget;
    /** The items of the thrust channels' frequencies. Copies, so they don't drop when the terminal breaks. */
    private final ItemStackHandler channelItems = new ItemStackHandler(CHANNEL_SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };

    private final FlightComputer computer = new FlightComputer();

    @Nullable
    private UUID statusPlayer;
    private boolean statusActive;
    private boolean statusArmed;
    private int statusTimer;

    /** Whether the pilot holds the left mouse button, and the game time when the client last said so. */
    private boolean triggerHeld;
    private long triggerTime;

    /** Client side: what the GUI shows. */
    private int clientThrusterCount;
    private boolean clientHasSeat;
    private boolean clientHasWarpCore;
    private int clientWeaponCount;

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

    public int getWeaponCount() {
        return level != null && level.isClientSide ? clientWeaponCount : weapons.size();
    }

    public boolean isDeviceBound(TerminalDeviceBlockEntity device) {
        if (device instanceof WeaponBlockEntity) {
            return weapons.contains(offsetOf(device.getBlockPos())) && worldPosition.equals(device.getTerminalPos());
        }
        return device == boundDevice(device);
    }

    /** Binds a weapon, or a Control Seat or Warp Core, which replaces the previous one. */
    public void bindDevice(TerminalDeviceBlockEntity device) {
        if (device instanceof WeaponBlockEntity) {
            BlockPos offset = offsetOf(device.getBlockPos());
            device.setTerminalPos(worldPosition);
            if (!weapons.contains(offset)) weapons.add(offset);
            changed();
            return;
        }
        TerminalDeviceBlockEntity old = boundDevice(device);
        if (old != null && old != device) old.setTerminalPos(null);
        device.setTerminalPos(worldPosition);
        setDevice(device, offsetOf(device.getBlockPos()));
    }

    public void unbindDevice(TerminalDeviceBlockEntity device) {
        if (!isDeviceBound(device)) return;
        device.setTerminalPos(null);
        if (device instanceof WeaponBlockEntity) {
            weapons.remove(offsetOf(device.getBlockPos()));
            changed();
            return;
        }
        setDevice(device, null);
    }

    /** The bound seat or Warp Core, whichever {@code device} is, if any. */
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

    public ItemStackHandler getChannelItems() {
        return channelItems;
    }

    /** The signal of the thrust channels, forward minus backward: -15 to 15. */
    private int thrustSignal(ServerLevel level) {
        return LinkReceiver.read(level, worldPosition, channelItems.getStackInSlot(0), channelItems.getStackInSlot(1))
                - LinkReceiver.read(level, worldPosition, channelItems.getStackInSlot(2),
                        channelItems.getStackInSlot(3));
    }

    // GUI

    /**
     * Whether a player is close enough to use the GUI. The terminal may be on a ship, whose blocks are stored far from
     * where the ship really is.
     */
    public boolean isInReach(Player player) {
        return Sable.HELPER.distanceSquaredWithSubLevels(player.level(), player.getEyePosition(),
                worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5)
                <= MAX_GUI_DISTANCE * MAX_GUI_DISTANCE;
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new ControlTerminalMenu(id, inventory, this);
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

    /** The weapon bound at an offset from the terminal, if it still exists and is still bound back to it. */
    @Nullable
    private WeaponBlockEntity getWeapon(BlockPos offset) {
        if (level == null) return null;
        return ThrusterDriver.blockEntityAt(level, worldPosition.offset(offset)) instanceof WeaponBlockEntity weapon
                && worldPosition.equals(weapon.getTerminalPos()) ? weapon : null;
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

    // Weapons

    /**
     * The pilot's client says what the left mouse button does. Each press fires every Photon Cannon once, at once, in
     * the direction the pilot looks. Mining Lasers ask for {@link #isTriggerHeld} every tick.
     */
    public void onTrigger(ServerPlayer player, boolean held, int clicks, Vec3 direction) {
        if (!pilot || level == null) return;
        triggerHeld = held;
        triggerTime = level.getGameTime();
        for (int i = 0; i < clicks; i++) {
            for (BlockPos offset : List.copyOf(weapons)) {
                if (getWeapon(offset) instanceof PhotonCannonBlockEntity cannon) cannon.shoot(direction, player);
            }
        }
    }

    /** Whether a pilot sits in the seat, with pilot mode on, and holds the left mouse button. */
    public boolean isTriggerHeld() {
        return triggerHeld && statusActive && level != null && level.getGameTime() - triggerTime < TRIGGER_TIMEOUT;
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
                turnSpeed, freeRoll, seatForward == null ? 0 : thrustSignal(serverLevel));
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
        removed |= weapons.removeIf(offset ->
                ThrusterDriver.isLoaded(level, worldPosition.offset(offset)) && getWeapon(offset) == null);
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

    /**
     * Tells the seated player's client whether to show the target circle and lock the view to the target, and whether
     * the left mouse button fires weapons.
     */
    private void updatePilotStatus(@Nullable ServerPlayer player) {
        boolean active = pilot && player != null;
        boolean armed = !weapons.isEmpty();
        if (!active) triggerHeld = false;
        UUID id = player == null ? null : player.getUUID();
        BlockPos seatPos = getSeatPos();

        boolean samePlayer = id == null ? statusPlayer == null : id.equals(statusPlayer);
        if (!samePlayer && statusPlayer != null && statusActive && level instanceof ServerLevel serverLevel
                && serverLevel.getPlayerByUUID(statusPlayer) instanceof ServerPlayer previous) {
            PacketDistributor.sendToPlayer(previous, new PilotStatusPayload(false, worldPosition, false));
        }
        boolean resend = active && ++statusTimer >= STATUS_RESEND_INTERVAL;
        if (player != null && seatPos != null
                && (!samePlayer || active != statusActive || armed != statusArmed || resend)) {
            PacketDistributor.sendToPlayer(player, new PilotStatusPayload(active, seatPos, armed));
            statusTimer = 0;
        }
        statusPlayer = id;
        statusActive = active;
        statusArmed = armed;
    }

    /** Called when the terminal block is broken: hands the thrusters back and unlinks everything else. */
    void onBroken() {
        computer.release();
        ControlSeatBlockEntity seatBe = getSeat();
        if (seatBe != null) seatBe.setTerminalPos(null);
        TerminalDeviceBlockEntity core = getWarpCore();
        if (core != null) core.setTerminalPos(null);
        for (BlockPos offset : weapons) {
            TerminalDeviceBlockEntity weapon = getWeapon(offset);
            if (weapon != null) weapon.setTerminalPos(null);
        }
        if (statusActive && statusPlayer != null && level instanceof ServerLevel serverLevel
                && serverLevel.getPlayerByUUID(statusPlayer) instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, new PilotStatusPayload(false, worldPosition, false));
        }
    }

    // Saving and syncing

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put(TAG_THRUSTERS, new LongArrayTag(thrusters.stream().mapToLong(BlockPos::asLong).toArray()));
        if (seat != null) tag.putLong(TAG_SEAT, seat.asLong());
        if (warpCore != null) tag.putLong(TAG_WARP_CORE, warpCore.asLong());
        tag.put(TAG_WEAPONS, new LongArrayTag(weapons.stream().mapToLong(BlockPos::asLong).toArray()));
        tag.putBoolean(TAG_ANTI_GRAVITY, antiGravity);
        tag.putBoolean(TAG_PILOT, pilot);
        tag.putDouble(TAG_TURN_SPEED, turnSpeed);
        tag.putBoolean(TAG_FREE_ROLL, freeRoll);
        tag.put(TAG_CHANNELS, channelItems.serializeNBT(registries));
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
            clientWeaponCount = tag.getInt(TAG_WEAPON_COUNT);
        } else {
            thrusters.clear();
            for (long offset : tag.getLongArray(TAG_THRUSTERS)) thrusters.add(BlockPos.of(offset));
            seat = tag.contains(TAG_SEAT) ? BlockPos.of(tag.getLong(TAG_SEAT)) : null;
            warpCore = tag.contains(TAG_WARP_CORE) ? BlockPos.of(tag.getLong(TAG_WARP_CORE)) : null;
            weapons.clear();
            for (long offset : tag.getLongArray(TAG_WEAPONS)) weapons.add(BlockPos.of(offset));
            channelItems.setSize(CHANNEL_SLOTS);
            if (tag.contains(TAG_CHANNELS)) channelItems.deserializeNBT(registries, tag.getCompound(TAG_CHANNELS));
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
        tag.putInt(TAG_WEAPON_COUNT, weapons.size());
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
