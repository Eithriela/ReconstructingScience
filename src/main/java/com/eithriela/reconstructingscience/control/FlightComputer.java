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
import java.util.Arrays;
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
 *     <li>Anti-gravity: the force brings the ship to the wanted velocity, {@code F = m (k (v_wanted - v) - a_ext)}.
 *     {@code v_wanted} is zero, or along the Control Seat while a thrust channel has a signal. {@code a_ext} is
 *     every acceleration the thrusters aren't causing (gravity, lift, drag, other engines), estimated by comparing
 *     the measured acceleration with the thrust the bound thrusters are really giving. A gravity model only says which
 *     way is up, and it works the same in the space dimension. Without pilot mode, the torque also brakes the spin to
 *     zero.
 *     When the thrusters can't do all of it, staying up and level comes first, then stopping a drift, then the speed
 *     along the seat (see {@link ThrustAllocator#solveInOrder}). From the start of a signal until the ship has stopped
 *     again it also holds its course and attitude, unless pilot mode steers: at 150 blocks/s, a nose two degrees low
 *     would lose five blocks of height every second.</li>
 *     <li>Pilot: the torque turns the Control Seat's forward direction toward the pilot's target, with the seat's up
 *     kept as close to world up as it can be (no roll). Without anti-gravity, the force is left free, so the ship
 *     falls, but turning prefers thrust that cancels out.</li>
 *     <li>A thrust channel without anti-gravity: a burn. The thrusters that push along the seat run at the signal's
 *     share of their full thrust, with nothing calculated and every other thruster left alone. Pilot mode still steers:
 *     it deviates from the burn only as far as turning needs.</li>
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
    /** How much worse accelerating may make staying up and level, in blocks/s^2. */
    private static final double HOLD_TOLERANCE = 0.1;
    /** A ship on a course has stopped when it is slower than this along it, in blocks/s. */
    private static final double STOPPED_SPEED = 0.5;
    /** A course closer than this to level is flown level (sine of the angle, 5 degrees). */
    private static final double LEVEL_COURSE = 0.087;
    /** The strongest redstone signal. */
    private static final double FULL_SIGNAL = 15;
    private static final int SWEEPS = 40;

    /**
     * Thrusters this computer has taken control of, to hand back when unbound or no longer needed, each with a bit for
     * every nozzle it commands.
     */
    private final Map<BlockEntity, Integer> driven = new IdentityHashMap<>();
    private final Map<BlockPos, ThrusterDriver.Memory> memories = new HashMap<>();

    /** Whether the ship holds a course, which it does while a thrust channel moves it. */
    private boolean onCourse;
    /** World direction of the course. */
    private final Vector3d course = new Vector3d();
    /** The ship's orientation when the course began. */
    private final Quaterniond courseOrientation = new Quaterniond();

    private final Vector3d externalAcceleration = new Vector3d();
    private final Vector3d previousVelocity = new Vector3d();
    private long previousTime = Long.MIN_VALUE;

    /**
     * @param thrusterPositions     bound thruster positions (absolute)
     * @param pilotTarget           world direction the pilot wants to face, or null for none
     * @param seatForward           Control Seat's forward direction in the ship's frame, or null without a seat
     * @param turnSpeed             pilot mode: multiplies the configured turn rate and top turn speed
     * @param freeRoll              pilot mode: leave the roll alone instead of keeping the seat's up near world up
     * @param thrustSignal          redstone signal of the thrust channels, -15 (full backward) to 15 (full forward);
     *                              ignored without a seat
     */
    public void tick(ServerLevel level, BlockPos terminalPos, List<BlockPos> thrusterPositions,
                     boolean antiGravity, boolean pilot,
                     @Nullable Vector3dc pilotTarget, @Nullable Vector3dc seatForward,
                     double turnSpeed, boolean freeRoll, int thrustSignal) {
        boolean steering = pilot && pilotTarget != null && seatForward != null;
        boolean burning = !antiGravity && thrustSignal != 0 && seatForward != null;
        if (!antiGravity && !steering && !burning) {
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
        Set<BlockPos> controllers = new HashSet<>();
        for (BlockEntity be : ordered) controllers.add(be.getBlockPos());
        memories.keySet().retainAll(controllers);

        Vector3dc centreOfMass = mass.getCenterOfMass();
        List<ThrustAllocator.Actuator> actuators = new ArrayList<>();
        List<BlockEntity> owners = new ArrayList<>();
        List<Integer> nozzles = new ArrayList<>();
        for (BlockEntity be : ordered) {
            ThrusterDriver.addActuators(be, centreOfMass, memory(be), actuators, owners, nozzles);
        }
        boolean[] commanded = new boolean[actuators.size()];
        Vector3d burn = new Vector3d();
        if (burning) {
            Vector3d direction = seatForward.mul(Integer.signum(thrustSignal), new Vector3d());
            for (int i = 0; i < commanded.length; i++) {
                commanded[i] = actuators.get(i).burn(direction, Math.abs(thrustSignal) / FULL_SIGNAL);
                if (commanded[i]) burn.add(actuators.get(i).force);
            }
        }
        if (antiGravity || steering) {
            Arrays.fill(commanded, true);
            stabilise(level, ship, handle, mass, ordered, actuators, antiGravity, steering, pilotTarget, seatForward,
                    turnSpeed, freeRoll, thrustSignal, burn);
        }
        command(actuators, owners, nozzles, commanded);
    }

    /** Works out the force and torque the modes want, and shares them between the actuators. */
    private void stabilise(ServerLevel level, ServerSubLevel ship, RigidBodyHandle handle, MassData mass,
                           List<BlockEntity> thrusters, List<ThrustAllocator.Actuator> actuators,
                           boolean antiGravity, boolean steering,
                           @Nullable Vector3dc pilotTarget, @Nullable Vector3dc seatForward,
                           double turnSpeed, boolean freeRoll, int thrustSignal, Vector3dc burn) {
        double m = mass.getMass();
        Vector3dc centreOfMass = mass.getCenterOfMass();
        Matrix3dc inertia = mass.getInertiaTensor();
        Quaterniondc orientation = ship.logicalPose().orientation();
        Vector3d velocity = handle.getLinearVelocity(new Vector3d());
        Vector3d spin = orientation.transformInverse(handle.getAngularVelocity(new Vector3d()), new Vector3d());

        // What the bound thrusters are pushing with right now.
        Vector3d thrust = new Vector3d();
        for (BlockEntity be : thrusters) ThrusterDriver.measure(be, memory(be), thrust);
        orientation.transform(thrust);
        updateExternalAcceleration(level, ship, centreOfMass, velocity, thrust.div(m));

        updateCourse(level, orientation, velocity, antiGravity && !steering ? seatForward : null, thrustSignal);

        // Wanted angular acceleration (local frame), then torque = I alpha + w x I w.
        double damping = Config.CONTROL_ANGULAR_DAMPING.get();
        Vector3d angularAcceleration = new Vector3d();
        if (steering || onCourse) {
            double turnRate = steering ? Config.CONTROL_PILOT_TURN_RATE.get() * turnSpeed : damping / 4;
            Vector3d wantedSpin = (steering ? attitudeError(orientation, seatForward, pilotTarget, freeRoll)
                    : rotationVector(orientation.conjugate(new Quaterniond()).mul(courseOrientation))).mul(turnRate);
            double maxSpin = Math.toRadians(Config.CONTROL_PILOT_MAX_TURN_SPEED.get()) * (steering ? turnSpeed : 1);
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

        double forceWeight = 1 / (m * m);
        double regularisation = REGULARISATION / (m * m);
        if (!antiGravity) {
            ThrustAllocator.solve(actuators, burn, torque, PILOT_ONLY_FORCE_WEIGHT * forceWeight, torqueWeight,
                    regularisation, SWEEPS);
            return;
        }

        // Wanted force (local frame): against every other acceleration and against the ship's velocity. What of it lies
        // along the seat or the course goes into drive, with the wanted speed, and what holds the ship up into hold.
        double linearDamping = Config.CONTROL_LINEAR_DAMPING.get();
        Vector3d steady = externalAcceleration.fma(linearDamping, velocity, new Vector3d()).mul(-m);
        orientation.transformInverse(steady);
        Vector3d hold = new Vector3d();
        Vector3d drive = new Vector3d();
        Vector3d up = orientation.transformInverse(gravity(level, ship, centreOfMass)).negate();
        if (seatForward != null) {
            Vector3d ahead = onCourse ? orientation.transformInverse(course, new Vector3d())
                    : new Vector3d(seatForward);
            double along = steady.dot(ahead);
            steady.fma(-along, ahead);
            drive.fma(along + linearDamping * m * thrustSignal * Config.CONTROL_SPEED_PER_SIGNAL.get(), ahead);
            up.fma(-up.dot(ahead), ahead);
        }
        // Only the direction comes from the gravity model. The external acceleration also has the air's drag in it,
        // which on a ship drifting fast is as strong as gravity: holding against all of it would push the ship up while
        // it brakes the drift.
        if (up.lengthSquared() > 1e-6) {
            up.normalize();
            hold.fma(-m * orientation.transformInverse(externalAcceleration, new Vector3d()).dot(up), up);
            steady.sub(hold);
        }
        ThrustAllocator.solveInOrder(actuators, hold, steady, drive, torque, forceWeight, torqueWeight, regularisation,
                HOLD_TOLERANCE, SWEEPS);
    }

    /**
     * Starts a course along the seat when a thrust channel gets a signal, and ends it once the ship has stopped without
     * one.
     *
     * @param seatForward Control Seat's forward direction in the ship's frame, or null if the ship can't hold a course
     */
    private void updateCourse(ServerLevel level, Quaterniondc orientation, Vector3dc velocity,
                              @Nullable Vector3dc seatForward, int thrustSignal) {
        if (seatForward == null) {
            onCourse = false;
        } else if (onCourse) {
            onCourse = thrustSignal != 0 || Math.abs(velocity.dot(course)) > STOPPED_SPEED;
        } else if (thrustSignal != 0) {
            onCourse = true;
            courseOrientation.set(orientation);
            orientation.transform(seatForward, course);
            // There is no level in space.
            if (Math.abs(course.y) < LEVEL_COURSE && !ModSpace.isSpace(level)) course.setComponent(1, 0).normalize();
        }
    }

    /** Sends each commanded actuator's share to its thruster, and hands back the thrusters no longer commanded. */
    private void command(List<ThrustAllocator.Actuator> actuators, List<BlockEntity> owners, List<Integer> nozzles,
                         boolean[] commanded) {
        Map<BlockEntity, Integer> commands = new IdentityHashMap<>();
        for (int i = 0; i < commanded.length; i++) {
            // Thrusters that aren't RCS blocks have the nozzle number -1.
            if (commanded[i]) commands.merge(owners.get(i), 1 << Math.max(0, nozzles.get(i)), (a, b) -> a | b);
        }
        // An RCS block can only hand back all of its nozzles at once, so it also goes back when others take over.
        driven.forEach((be, before) -> {
            if (!before.equals(commands.get(be))) ThrusterDriver.release(be);
        });
        driven.clear();
        driven.putAll(commands);
        for (int i = 0; i < commanded.length; i++) {
            if (!commanded[i]) continue;
            BlockEntity owner = owners.get(i);
            ThrusterDriver.apply(owner, nozzles.get(i), actuators.get(i), memory(owner));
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
            externalAcceleration.set(gravity(level, ship, centreOfMass));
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

    /** The acceleration by gravity where the ship is, in world directions. */
    private static Vector3d gravity(ServerLevel level, ServerSubLevel ship, Vector3dc centreOfMass) {
        Vector3d gravity = new Vector3d();
        DimensionPhysicsData.getGravity(level, centreOfMass, gravity);
        if (ModSpace.isSpace(level)) {
            Vector3d world = ship.logicalPose().transformPosition(centreOfMass, new Vector3d());
            Vector3d pull = new Vector3d();
            GravityField.acceleration(GravityField.fieldIn(level), world.x, world.y, world.z, pull);
            gravity.add(pull);
        }
        return gravity;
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
        return rotationVector(new Quaterniond().setFromNormalized(error).normalize());
    }

    /** A rotation as its axis times its angle (radians), the short way round. Changes {@code q}. */
    private static Vector3d rotationVector(Quaterniond q) {
        if (q.w < 0) q.set(-q.x, -q.y, -q.z, -q.w);
        double sinHalf = Math.sqrt(q.x * q.x + q.y * q.y + q.z * q.z);
        if (sinHalf < 1e-9) return new Vector3d(q.x, q.y, q.z).mul(2);
        double angle = 2 * Math.atan2(sinHalf, q.w);
        return new Vector3d(q.x, q.y, q.z).mul(angle / sinHalf);
    }

    /** Hands every thruster back to redstone control. */
    public void release() {
        for (BlockEntity be : driven.keySet()) ThrusterDriver.release(be);
        driven.clear();
        onCourse = false;
        previousTime = Long.MIN_VALUE;
    }
}
