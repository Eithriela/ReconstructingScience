package com.eithriela.reconstructingscience.control;

import com.eithriela.reconstructingscience.Config;
import com.eithriela.reconstructingscience.space.GravityField;
import com.eithriela.reconstructingscience.space.ModSpace;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Control Terminal's flight control logic. One instance per terminal, server side, not saved: everything it
 * keeps is relearned within a second.
 * <p>
 * Each tick it reads the ship's mass, inertia, velocity and spin from Sable, decides on a force and a torque, and has
 * {@link ThrustAllocator} share them between the bound thrusters.
 * <ul>
 *     <li>Anti-gravity: the force brakes the ship's velocity to zero, {@code F = m (-k v - a_ext)}. {@code a_ext} is
 *     every acceleration the thrusters aren't causing (gravity, lift, drag, other engines), estimated by comparing
 *     the measured acceleration with the thrust the bound thrusters are really giving. No gravity model is needed,
 *     and it works the same in the space dimension. Without pilot mode, the torque also brakes the spin to zero.</li>
 *     <li>Pilot: the torque turns the Control Seat's forward direction toward the pilot's target, with the seat's up
 *     kept as close to world up as it can be (no roll). Without anti-gravity, the force is left free, so the ship
 *     falls, but turning prefers thrust that cancels out.</li>
 * </ul>
 */
public final class FlightComputer {
    /** Time constant of the external acceleration estimate, in seconds. */
    private static final double OBSERVER_TIME = 0.4;
    /** Largest external acceleration believed, in blocks/s^2. Collisions briefly measure far more. */
    private static final double MAX_EXTERNAL_ACCELERATION = 100;
    /** Gaps longer than this (seconds) restart the estimate, for example after the chunk was unloaded. */
    private static final double MAX_TICK_GAP = 0.5;
    /** How much the force matters relative to the torque when only pilot mode is on. */
    private static final double PILOT_ONLY_FORCE_WEIGHT = 0.01;
    private static final double REGULARISATION = 1e-3;
    private static final int SWEEPS = 40;

    /** Thrusters this computer has taken control of, to hand back when unbound or switched off. */
    private final Set<BlockEntity> driven = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<BlockPos, ThrusterDriver.Memory> memories = new HashMap<>();

    private final Vector3d externalAcceleration = new Vector3d();
    private final Vector3d previousVelocity = new Vector3d();
    private long previousTime = Long.MIN_VALUE;

    /**
     * @param thrusterPositions     bound thruster positions (absolute)
     * @param pilotTarget           world direction the pilot wants to face, or null for none
     * @param seatForward           Control Seat's forward direction in the ship's frame, or null without a seat
     * @param turnSpeed             pilot mode: multiplies the configured turn rate and top turn speed
     * @param freeRoll              pilot mode: leave the roll alone instead of keeping the seat's up near world up
     */
    public void tick(ServerLevel level, BlockPos terminalPos, List<BlockPos> thrusterPositions,
                     boolean antiGravity, boolean pilot,
                     @Nullable Vector3dc pilotTarget, @Nullable Vector3dc seatForward,
                     double turnSpeed, boolean freeRoll) {
        boolean steering = pilot && pilotTarget != null && seatForward != null;
        if (!antiGravity && !steering) {
            release();
            return;
        }
        if (!(Sable.HELPER.getContaining(level, terminalPos) instanceof ServerSubLevel ship) || ship.isRemoved()) {
            release();
            return;
        }
        RigidBodyHandle handle = RigidBodyHandle.of(ship);
        MassData mass = ship.getMassTracker();
        if (handle == null || !handle.isValid() || mass.isInvalid()) return;

        // Distinct thruster block entities: several bound blocks can share one multiblock controller.
        Set<BlockEntity> thrusters = Collections.newSetFromMap(new IdentityHashMap<>());
        List<BlockEntity> ordered = new ArrayList<>();
        for (BlockPos pos : thrusterPositions) {
            BlockEntity be = ThrusterDriver.resolve(level, pos);
            if (be != null && !be.isRemoved() && thrusters.add(be)) ordered.add(be);
        }
        for (BlockEntity be : new ArrayList<>(driven)) {
            if (!thrusters.contains(be)) {
                ThrusterDriver.release(be);
                driven.remove(be);
            }
        }
        Set<BlockPos> controllers = new HashSet<>();
        for (BlockEntity be : ordered) controllers.add(be.getBlockPos());
        memories.keySet().retainAll(controllers);
        if (ordered.isEmpty()) return;

        double m = mass.getMass();
        Vector3dc centreOfMass = mass.getCenterOfMass();
        Matrix3dc inertia = mass.getInertiaTensor();
        Quaterniondc orientation = ship.logicalPose().orientation();
        Vector3d velocity = handle.getLinearVelocity(new Vector3d());
        Vector3d spin = orientation.transformInverse(handle.getAngularVelocity(new Vector3d()), new Vector3d());

        // What the bound thrusters are pushing with right now.
        Vector3d thrust = new Vector3d();
        for (BlockEntity be : ordered) ThrusterDriver.measure(be, memory(be), thrust);
        orientation.transform(thrust);
        updateExternalAcceleration(level, ship, centreOfMass, velocity, thrust.div(m));

        // Wanted force (local frame).
        Vector3d force = new Vector3d();
        double forceWeight = 1 / (m * m);
        if (antiGravity) {
            velocity.mul(-Config.CONTROL_LINEAR_DAMPING.get(), force).sub(externalAcceleration).mul(m);
            orientation.transformInverse(force);
        } else {
            forceWeight *= PILOT_ONLY_FORCE_WEIGHT;
        }

        // Wanted angular acceleration (local frame), then torque = I alpha + w x I w.
        double damping = Config.CONTROL_ANGULAR_DAMPING.get();
        Vector3d angularAcceleration = new Vector3d();
        if (steering) {
            double turnRate = Config.CONTROL_PILOT_TURN_RATE.get() * turnSpeed;
            Vector3d wantedSpin = attitudeError(orientation, seatForward, pilotTarget, freeRoll).mul(turnRate);
            double maxSpin = Math.toRadians(Config.CONTROL_PILOT_MAX_TURN_SPEED.get()) * turnSpeed;
            if (wantedSpin.length() > maxSpin) wantedSpin.normalize(maxSpin);
            // Damping at least four times the turn rate keeps the turn critically damped: no overshoot when the
            // turn speed setting is high.
            wantedSpin.sub(spin, angularAcceleration).mul(Math.max(damping, 4 * turnRate));
        } else {
            spin.mul(-damping, angularAcceleration);
        }
        Vector3d torque = inertia.transform(angularAcceleration, new Vector3d())
                .add(spin.cross(inertia.transform(spin, new Vector3d()), new Vector3d()));

        // Weigh torque errors by the ship's radius of gyration, so both terms are accelerations of similar size.
        double gyrationSquared = Math.max(0.25, (inertia.m00() + inertia.m11() + inertia.m22()) / (2 * m));
        double torqueWeight = 1 / (m * m * gyrationSquared);

        List<ThrustAllocator.Actuator> actuators = new ArrayList<>();
        List<BlockEntity> owners = new ArrayList<>();
        List<Integer> nozzles = new ArrayList<>();
        for (BlockEntity be : ordered) {
            ThrusterDriver.addActuators(be, centreOfMass, memory(be), actuators, owners, nozzles);
        }
        ThrustAllocator.solve(actuators, force, torque, forceWeight, torqueWeight,
                REGULARISATION / (m * m), SWEEPS);

        for (int i = 0; i < actuators.size(); i++) {
            BlockEntity be = owners.get(i);
            ThrusterDriver.apply(be, nozzles.get(i), actuators.get(i), memory(be));
            driven.add(be);
        }
    }

    private ThrusterDriver.Memory memory(BlockEntity be) {
        return memories.computeIfAbsent(be.getBlockPos(), pos -> new ThrusterDriver.Memory());
    }

    /**
     * Estimates the acceleration not caused by the bound thrusters: measured acceleration minus thrust / mass,
     * smoothed. A fresh estimate starts from the dimension's gravity, so a ship switched on in flight doesn't drop.
     */
    private void updateExternalAcceleration(ServerLevel level, ServerSubLevel ship, Vector3dc centreOfMass,
                                            Vector3dc velocity, Vector3dc thrustAcceleration) {
        long time = level.getGameTime();
        double dt = (time - previousTime) / 20.0;
        if (previousTime == Long.MIN_VALUE || dt <= 0 || dt > MAX_TICK_GAP) {
            DimensionPhysicsData.getGravity(level, centreOfMass, externalAcceleration);
            if (ModSpace.isSpace(level)) {
                Vector3d world = ship.logicalPose().transformPosition(centreOfMass, new Vector3d());
                Vector3d pull = new Vector3d();
                GravityField.acceleration(GravityField.fieldIn(level), world.x, world.y, world.z, pull);
                externalAcceleration.add(pull);
            }
        } else {
            Vector3d measured = new Vector3d(velocity).sub(previousVelocity).div(dt).sub(thrustAcceleration);
            externalAcceleration.lerp(measured, Math.min(1, dt / OBSERVER_TIME));
            if (externalAcceleration.length() > MAX_EXTERNAL_ACCELERATION) {
                externalAcceleration.normalize(MAX_EXTERNAL_ACCELERATION);
            }
        }
        previousVelocity.set(velocity);
        previousTime = time;
    }

    /**
     * The rotation, in the ship's frame, that would turn the seat to face {@code target}. Returned as axis times angle
     * (radians).
     * <p>
     * Level: the seat's up also ends up as close to world up as possible. Free roll: the shortest turn from the nose
     * to the target, whose axis is always perpendicular to the nose, so it never rolls the ship on purpose.
     */
    private static Vector3d attitudeError(Quaterniondc orientation, Vector3dc seatForward, Vector3dc target,
                                          boolean freeRoll) {
        Vector3d forward = new Vector3d(seatForward).normalize();
        Vector3d up = new Vector3d(0, 1, 0);
        Vector3d right = forward.cross(up, new Vector3d()).normalize();

        if (freeRoll) {
            Vector3d localTarget = orientation.transformInverse(new Vector3d(target)).normalize();
            Vector3d axis = forward.cross(localTarget, new Vector3d());
            double sin = axis.length();
            double cos = forward.dot(localTarget);
            // Exactly behind: any perpendicular axis works. Pitch over, the way a pilot would.
            if (sin < 1e-9) return cos > 0 ? new Vector3d() : right.mul(Math.PI);
            return axis.mul(Math.atan2(sin, cos) / sin);
        }

        Matrix3d local = new Matrix3d(right, up, forward);
        Vector3d targetForward = new Vector3d(target).normalize();
        // World up normally. Looking almost straight up or down, where world up can't define the roll: the seat's
        // current up. If the target lies along that too, the turn is a 90 degree pitch, after which the seat's up is
        // where its back points now (pitching up) or where its front points now (pitching down).
        Vector3d upReference = new Vector3d(0, 1, 0);
        if (Math.abs(targetForward.dot(upReference)) > 0.98) {
            orientation.transform(upReference);
            double along = targetForward.dot(upReference);
            if (Math.abs(along) > 0.98) {
                orientation.transform(new Vector3d(seatForward), upReference).normalize().mul(-Math.signum(along));
            }
        }
        Vector3d targetRight = targetForward.cross(upReference, new Vector3d()).normalize();
        Vector3d targetUp = targetRight.cross(targetForward, new Vector3d()).normalize();
        Matrix3d wanted = new Matrix3d(targetRight, targetUp, targetForward);

        // Wanted world rotation Q = wanted * local^T. In the ship's frame: R^T Q.
        Matrix3d rotation = new Matrix3d().rotation(orientation);
        Matrix3d error = rotation.transpose().mul(wanted.mul(local.transpose()));
        Quaterniond q = new Quaterniond().setFromNormalized(error).normalize();
        if (q.w < 0) q.set(-q.x, -q.y, -q.z, -q.w);
        double sinHalf = Math.sqrt(q.x * q.x + q.y * q.y + q.z * q.z);
        if (sinHalf < 1e-9) return new Vector3d(q.x, q.y, q.z).mul(2);
        double angle = 2 * Math.atan2(sinHalf, q.w);
        return new Vector3d(q.x, q.y, q.z).mul(angle / sinHalf);
    }

    /** Hands every thruster back to redstone control. */
    public void release() {
        for (BlockEntity be : driven) ThrusterDriver.release(be);
        driven.clear();
        previousTime = Long.MIN_VALUE;
    }
}
