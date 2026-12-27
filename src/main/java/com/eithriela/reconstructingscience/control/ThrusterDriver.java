package com.eithriela.reconstructingscience.control;

import dev.propulsionteam.propulsionsimulated.PropulsionConfig;
import dev.propulsionteam.propulsionsimulated.content.thruster.AbstractThrusterBlockEntity;
import dev.propulsionteam.propulsionsimulated.content.thruster.PropulsionCoreBehaviour;
import dev.propulsionteam.propulsionsimulated.content.thruster.rcs_thruster.RcsOrientation;
import dev.propulsionteam.propulsionsimulated.content.thruster.rcs_thruster.RcsThrusterBlock;
import dev.propulsionteam.propulsionsimulated.content.thruster.rcs_thruster.RcsThrusterBlockEntity;
import dev.propulsionteam.propulsionsimulated.content.thruster.vector_thruster.VectorThrusterBlockEntity;
import dev.propulsionteam.propulsionsimulated.content.thruster.vector_thruster.VectorThrusterControlMath;
import dev.propulsionteam.propulsionsimulated.content.thruster.vector_thruster.VectorThrusterPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.List;

/**
 * Drives Create Propulsion: Simulated thrusters on the flight computer's behalf.
 * <p>
 * Two families of block entity exist. {@link AbstractThrusterBlockEntity} covers the liquid, creative, solid fuel, ion
 * and vector thrusters. They take a throttle in peripheral control mode, the same way CC: Tweaked drives them, and
 * apply {@code currentThrust / thrustUnitsPerPn} along their thrust direction. Multiblock thrusters only push from
 * their controller. {@link RcsThrusterBlockEntity} has one to four nozzles, each overridden separately, and each
 * pushing {@code nozzlePower * thrust()}.
 */
public final class ThrusterDriver {
    /**
     * Throttle a controlled thruster never goes below. A thruster whose throttle reaches zero shuts down and then needs
     * half a second to spin back up, which would make it lag behind the controller. This keeps it lit.
     */
    static final float IDLE_THROTTLE = 0.002f;
    /** Throttle above which a thruster's real output is compared with what was asked of it. */
    private static final float LEARN_THROTTLE = 0.05f;
    /** Ticks a thruster must have been throttled up before its output is trusted (startup takes 10). */
    private static final int LEARN_DELAY_TICKS = 12;
    /** Seconds per tick. */
    private static final double TICK = 0.05;

    private ThrusterDriver() {
    }

    public static boolean isThruster(@Nullable BlockEntity be) {
        return be instanceof AbstractThrusterBlockEntity || be instanceof RcsThrusterBlockEntity;
    }

    /**
     * The block entity at a position, read straight from its chunk. Sub-level plots can sit outside the world's
     * build height, where {@link Level#getBlockEntity} returns nothing.
     */
    @Nullable
    public static BlockEntity blockEntityAt(Level level, BlockPos pos) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockEntity(pos);
    }

    /** Whether the chunk holding a position is loaded, so a missing block entity there really is missing. */
    public static boolean isLoaded(Level level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    /** The block entity that drives the thruster at a position: the controller of a multiblock thruster. */
    @Nullable
    public static BlockEntity resolve(Level level, BlockPos pos) {
        BlockEntity be = blockEntityAt(level, pos);
        if (be instanceof AbstractThrusterBlockEntity thruster) return thruster.getControllerBE();
        if (be instanceof RcsThrusterBlockEntity) return be;
        return null;
    }

    private static double unitsPerPn() {
        return PropulsionConfig.getThrustUnitsPerPnOrDefault();
    }

    /** Full-throttle force of a thruster as built, in physics units. Fuel, air and obstruction can lower it. */
    private static double nominalForce(AbstractThrusterBlockEntity thruster) {
        return thruster.getMaxThrustPn() / unitsPerPn();
    }

    private static Vector3d step(Direction direction) {
        return new Vector3d(direction.getStepX(), direction.getStepY(), direction.getStepZ());
    }

    /** What the flight computer remembers about one thruster between ticks. */
    static final class Memory {
        /** Real output over nominal output, learned while the thruster runs. Low when it lacks fuel. */
        double gain = 1;
        float lastThrottle;
        int throttledTicks;
    }

    /**
     * Adds the actuators of a thruster.
     *
     * @param centreOfMass ship's centre of mass, local frame
     * @param memory       per-thruster memory, for the thruster's learned gain
     */
    static void addActuators(BlockEntity be, Vector3dc centreOfMass, Memory memory,
                             List<ThrustAllocator.Actuator> out, List<BlockEntity> owners, List<Integer> nozzles) {
        // A propulsion core makes a thruster push through the centre of mass.
        boolean throughCentre = PropulsionCoreBehaviour.isActiveCached(be);

        if (be instanceof VectorThrusterBlockEntity vector) {
            Vector3d current = vector.getThrustDirectionLocal().normalize();
            Vector3d lever = throughCentre ? new Vector3d()
                    : VectorThrusterPhysics.applicationPoint(vector.getBlockPos(), vector.getFacing(), current).sub(centreOfMass);
            double max = nominalForce(vector) * memory.gain;
            // The same directions as the thruster's own coordinatesForThrustDirection allows, but the solver asks for
            // them thousands of times per tick, and the thruster works everything out again each time.
            ThrustAllocator.DirectionLimiter gimbal = ThrustAllocator.DirectionLimiter.cone(
                    vector.thrustDirectionForCoordinates(0, 0).normalize(), Math.toRadians(vector.getMaxVectorAngle()));
            out.add(ThrustAllocator.Actuator.vectored(lever, current, max, gimbal,
                    Math.toRadians(PropulsionConfig.VECTOR_THRUSTER_MAX_ANGULAR_VELOCITY.get()) * TICK));
            owners.add(be);
            nozzles.add(-1);
        } else if (be instanceof AbstractThrusterBlockEntity thruster) {
            Vector3d direction = thruster.getThrustDirectionLocal().normalize();
            Vector3d lever = new Vector3d();
            if (!throughCentre) {
                BlockPos pos = thruster.getBlockPos();
                double half = Math.max(1, thruster.width) / 2.0;
                lever.set(pos.getX() + half, pos.getY() + half, pos.getZ() + half)
                        .fma(PropulsionConfig.NOZZLE_OFFSET_FROM_CENTER.get(), direction)
                        .sub(centreOfMass);
            }
            out.add(ThrustAllocator.Actuator.fixed(lever, direction, nominalForce(thruster) * memory.gain));
            owners.add(be);
            nozzles.add(-1);
        } else if (be instanceof RcsThrusterBlockEntity rcs) {
            boolean single = rcs.isSingle();
            Direction normal = RcsThrusterBlock.normal(rcs.getBlockState());
            BlockPos pos = rcs.getBlockPos();
            for (int i = 0; i < rcs.links.length; i++) {
                Vector3d direction = step(RcsOrientation.direction(RcsOrientation.exhaust(single, i), normal)).negate();
                Vector3d lever = throughCentre ? new Vector3d()
                        : RcsOrientation.point(RcsOrientation.nozzle(single, i), normal)
                        .add(pos.getX(), pos.getY(), pos.getZ()).sub(centreOfMass);
                out.add(ThrustAllocator.Actuator.fixed(lever, direction, rcs.thrust()));
                owners.add(be);
                nozzles.add(i);
            }
        }
    }

    /** Commands one actuator's share of the solution to its thruster. */
    static void apply(BlockEntity be, int nozzle, ThrustAllocator.Actuator actuator, Memory memory) {
        if (be instanceof RcsThrusterBlockEntity rcs) {
            double thrust = rcs.thrust();
            rcs.setNozzleOverride(nozzle, thrust > 0 ? (float) (actuator.magnitude / thrust) : 0f);
            return;
        }
        if (!(be instanceof AbstractThrusterBlockEntity thruster)) return;

        double max = actuator.maxForce;
        float throttle = max > 0 ? (float) Math.clamp(actuator.magnitude / max, IDLE_THROTTLE, 1) : IDLE_THROTTLE;
        thruster.setControlMode(AbstractThrusterBlockEntity.ControlMode.PERIPHERAL);
        thruster.setDigitalInput(throttle);
        memory.lastThrottle = throttle;

        if (thruster instanceof VectorThrusterBlockEntity vector && actuator.magnitude > 1e-6) {
            VectorThrusterControlMath.Coordinates c = vector.coordinatesForThrustDirection(actuator.force);
            vector.setVectorCoordinates(c.x(), c.y());
        }
    }

    /**
     * Adds the force a thruster is producing right now (local frame, physics units) to {@code dest}, and updates
     * its learned gain from it.
     */
    static void measure(BlockEntity be, Memory memory, Vector3d dest) {
        if (be instanceof RcsThrusterBlockEntity rcs) {
            boolean single = rcs.isSingle();
            Direction normal = RcsThrusterBlock.normal(rcs.getBlockState());
            for (int i = 0; i < rcs.links.length; i++) {
                double force = rcs.nozzleThrust(i);
                if (force > 0) {
                    dest.fma(-force, step(RcsOrientation.direction(RcsOrientation.exhaust(single, i), normal)));
                }
            }
            return;
        }
        if (!(be instanceof AbstractThrusterBlockEntity thruster)) return;

        double force = Math.max(0, thruster.getCurrentThrust()) / unitsPerPn();
        if (force > 0) dest.fma(force, thruster.getThrustDirectionLocal().normalize());

        // Learn how much of its nominal force the thruster really gives (fuel, atmosphere, obstruction).
        if (memory.lastThrottle >= LEARN_THROTTLE) {
            memory.throttledTicks++;
        } else {
            memory.throttledTicks = 0;
        }
        double nominal = nominalForce(thruster);
        if (memory.throttledTicks >= LEARN_DELAY_TICKS && nominal > 0) {
            double sample = Math.clamp(force / (nominal * memory.lastThrottle), 0, 3);
            memory.gain += (sample - memory.gain) * 0.1;
            // Never write a thruster off: it keeps being throttled, so it is relearned once it is refuelled.
            memory.gain = Math.max(memory.gain, 0.05);
        }
    }

    /** Hands a thruster back to redstone control, as CC: Tweaked does when its computer detaches. */
    static void release(BlockEntity be) {
        if (be.isRemoved()) return;
        if (be instanceof RcsThrusterBlockEntity rcs) {
            rcs.clearOverrides();
        } else if (be instanceof AbstractThrusterBlockEntity thruster) {
            thruster.setDigitalInput(0);
            if (thruster instanceof VectorThrusterBlockEntity vector) vector.setVectorCoordinates(0, 0);
            Level level = thruster.getLevel();
            if (level != null) thruster.setRedstonePower(level.getBestNeighborSignal(thruster.getBlockPos()));
            thruster.setControlMode(AbstractThrusterBlockEntity.ControlMode.NORMAL);
        }
    }
}
