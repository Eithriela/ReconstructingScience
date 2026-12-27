package com.eithriela.reconstructingscience.control;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a wanted force and torque between thrusters.
 * <p>
 * Each {@link Actuator} is a thruster, or one nozzle of an RCS block. A fixed actuator pushes along one direction with
 * a force between 0 and its maximum. A vectored actuator can also turn its thrust within a limited range of
 * directions, and only so far at a time. The allocator minimises
 * <pre>
 *   forceWeight * |achieved force - wanted force|^2 + torqueWeight * |achieved torque - wanted torque|^2
 *       + regularisation * sum(|actuator force - preferred force|^2)
 * </pre>
 * The objective is a strictly convex quadratic. Each round first solves for one actuator at a time, with the others
 * fixed, and clamps the result to what the actuator can do. Then it solves for all actuators that weren't clamped at
 * once. The second step matters on ships with many thrusters that can replace each other: one at a time, thrusters that
 * work against each other only let go of each other over thousands of rounds. That isn't only a waste: RCS nozzles fire
 * at once, other thrusters take half a second to start, and until then nothing cancels what the nozzles push.
 * <p>
 * The regularisation term picks the least wasteful solution when there are several, so opposing thrusters don't fight
 * each other. The preferred force is zero, except during a burn (see {@link Actuator#burn}).
 * <p>
 * All vectors are in the ship's local frame. Torques are about the centre of mass, so each actuator's lever is its
 * application point minus the centre of mass.
 */
public final class ThrustAllocator {
    /** A thruster takes part in a burn if it can push this close to the wanted direction (cosine of the angle). */
    private static final double BURN_ALIGNMENT = 0.999;
    /** How many limits {@link #solveInOrder} tries for a part that doesn't fit. */
    private static final int LIMIT_STEPS = 10;
    /** The share of its limit such a part leaves unused. */
    private static final double RESERVE = 0.1;
    /**
     * How much force a part may give the wrong way along the axis of the part after it, as a share of its own.
     */
    private static final double SIDE_EFFECT = 0.25;
    /** The rounds stop early once one changes no actuator by more than this, as an acceleration in blocks/s^2. */
    private static final double CONVERGED = 1e-6;
    /** How many actuators may run into a limit while solving for all of them, before the next round. */
    private static final int LIMITS_PER_ROUND = 12;
    /** Steps that narrow down where a vectored actuator runs into its limits. */
    private static final int REACH_STEPS = 12;
    /** Rows of the wanted values: three of the force, three of the torque. */
    private static final int ROWS = 6;

    private static final Matrix3dc IDENTITY = new Matrix3d();
    private static final Vector3dc X = new Vector3d(1, 0, 0);
    private static final Vector3dc Y = new Vector3d(0, 1, 0);
    private static final Vector3dc Z = new Vector3d(0, 0, 1);

    private final List<Actuator> actuators;
    private final double forceWeight;
    private final double torqueWeight;
    private final double regularisation;
    private final int rounds;

    /** Perpendicular axes, as columns, along which the wanted force is told apart. */
    private Matrix3dc axes = IDENTITY;
    /** Only the force along the first this many axes matters. */
    private int counted = 3;
    private final Vector3d wantedForce = new Vector3d();
    private final Vector3d wantedTorque = new Vector3d();
    /** The torque of the parts so far. Anything between it and the wanted one is as good for them, or better. */
    private final Vector3d reachedTorque = new Vector3d();
    /** Achieved minus wanted. The force has no component along the axes that don't count. */
    private final Vector3d residualForce = new Vector3d();
    private final Vector3d residualTorque = new Vector3d();

    private ThrustAllocator(List<Actuator> actuators, double forceWeight, double torqueWeight, double regularisation,
                            int rounds) {
        this.actuators = actuators;
        this.forceWeight = forceWeight;
        this.torqueWeight = torqueWeight;
        this.regularisation = regularisation;
        this.rounds = rounds;
    }

    /** Gives the thrust direction a vectored actuator can reach that is closest to a wanted one. */
    @FunctionalInterface
    public interface DirectionLimiter {
        /** @param desired a non-zero wanted thrust direction, not necessarily normalised */
        void nearest(Vector3dc desired, Vector3d dest);

        /**
         * All directions within an angle of an axis.
         *
         * @param axis  unit direction
         * @param angle in radians, at most a right angle
         */
        static DirectionLimiter cone(Vector3dc axis, double angle) {
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            return (desired, dest) -> {
                double along = desired.dot(axis);
                double length = desired.length();
                if (along >= cos * length) {
                    desired.div(length, dest);
                    return;
                }
                // On the edge, in the plane of the axis and the wanted direction.
                desired.fma(-along, axis, dest);
                double sideways = dest.length();
                if (sideways < 1e-9 * length) dest.set(axis);
                else dest.mul(sin / sideways).fma(cos, axis);
            };
        }
    }

    public static final class Actuator {
        /** Application point minus the centre of mass. */
        final Vector3d lever = new Vector3d();
        /** Unit thrust direction. Vectored actuators: the one it has now. */
        final Vector3d direction = new Vector3d();
        final double maxForce;
        @Nullable
        final DirectionLimiter limiter;
        /** Vectored actuators: how far the thrust can turn from {@link #direction} by the next solution, in radians. */
        final double maxTurn;
        private final double cosMaxTurn;
        private final double sinMaxTurn;

        /** Fixed actuators: {@code lever x direction}, the torque per unit force. */
        private final Vector3d arm = new Vector3d();
        /** The force it gives as long as the wanted force and torque don't need another. */
        private final Vector3d preferred = new Vector3d();
        /** {@link #solveInOrder}: the best solution so far. */
        private final Vector3d kept = new Vector3d();
        /** Whether the last sweep left its force unclamped, so that it can still change either way. */
        private boolean free;
        /** How its force has to change to reach the optimum of all free actuators. */
        private final Vector3d step = new Vector3d();

        /** Result: the force this actuator should produce, and its magnitude. */
        final Vector3d force = new Vector3d();
        double magnitude;

        private Actuator(Vector3dc lever, Vector3dc direction, double maxForce, @Nullable DirectionLimiter limiter,
                         double maxTurn) {
            this.lever.set(lever);
            this.direction.set(direction).normalize();
            this.maxForce = Math.max(0, maxForce);
            this.limiter = limiter;
            this.maxTurn = maxTurn;
            this.cosMaxTurn = Math.cos(maxTurn);
            this.sinMaxTurn = Math.sin(maxTurn);
            this.lever.cross(this.direction, arm);
        }

        static Actuator fixed(Vector3dc lever, Vector3dc direction, double maxForce) {
            return new Actuator(lever, direction, maxForce, null, 0);
        }

        /**
         * @param currentDirection the direction it points now
         * @param maxTurn          how far it can turn from there until the next solution, in radians. A solution that
         *                         counts on directions the thruster is only on its way to tips the ship over.
         */
        static Actuator vectored(Vector3dc lever, Vector3dc currentDirection, double maxForce, DirectionLimiter limiter,
                                 double maxTurn) {
            return new Actuator(lever, currentDirection, maxForce, limiter, maxTurn);
        }

        /** The same actuator with the time to turn its thrust anywhere it can point. */
        Actuator settled() {
            return new Actuator(lever, direction, maxForce, limiter, Math.PI);
        }

        /**
         * Asks it to push along a direction with a share of its maximum force. Without a {@link #solve}, that is the
         * result. A solve deviates from it only as far as the wanted force and torque need.
         *
         * @param wanted   unit direction
         * @param throttle 0 to 1
         * @return whether it can push that way; if not, nothing changes
         */
        boolean burn(Vector3dc wanted, double throttle) {
            Vector3d reachable = new Vector3d(direction);
            if (limiter != null) limiter.nearest(wanted, reachable);
            if (reachable.dot(wanted) < BURN_ALIGNMENT) return false;
            reachable.mul(throttle * maxForce, preferred);
            set(preferred);
            return true;
        }

        private void set(Vector3dc newForce) {
            force.set(newForce);
            magnitude = newForce.length();
        }

        /** The force closest to a wanted one that the actuator can give by the next solution. */
        private Vector3d clamp(Vector3dc wanted, Vector3d dest) {
            if (limiter == null) {
                direction.mul(Math.clamp(wanted.dot(direction), 0, maxForce), dest);
            } else if (wanted.lengthSquared() < 1e-18) {
                dest.zero();
            } else {
                Vector3d reachable = new Vector3d();
                nearestInTime(wanted, reachable);
                reachable.mul(Math.clamp(wanted.dot(reachable), 0, maxForce), dest);
            }
            return dest;
        }

        /** The share of its {@link #step}, up to {@code most}, that it can take before it reaches a limit. */
        private double reach(double most) {
            if (limiter == null) {
                double change = step.dot(direction);
                if (magnitude + most * change < 0) return magnitude / -change;
                if (magnitude + most * change > maxForce) return Math.max(0, maxForce - magnitude) / change;
                return most;
            }
            if (canGive(most)) return most;
            double low = 0;
            double high = most;
            for (int i = 0; i < REACH_STEPS; i++) {
                double middle = (low + high) / 2;
                if (canGive(middle)) low = middle;
                else high = middle;
            }
            return low;
        }

        /** Whether it can give its force plus a share of its step. */
        private boolean canGive(double share) {
            Vector3d wanted = force.fma(share, step, new Vector3d());
            return clamp(wanted, new Vector3d()).distanceSquared(wanted) <= 1e-12 * maxForce * maxForce;
        }

        /** Vectored actuators: the direction closest to a wanted one that the thrust can have by the next solution. */
        private void nearestInTime(Vector3dc desired, Vector3d dest) {
            limiter.nearest(desired, dest);
            if (direction.dot(dest) >= cosMaxTurn) return;
            // Perpendicular to the current direction, toward the wanted one.
            dest.fma(-direction.dot(dest), direction);
            if (dest.lengthSquared() < 1e-12) {
                dest.set(direction);
                return;
            }
            dest.normalize(sinMaxTurn).fma(cosMaxTurn, direction);
        }
    }

    public static void solve(List<Actuator> actuators, Vector3dc wantedForce, Vector3dc wantedTorque,
                             double forceWeight, double torqueWeight, double regularisation, int rounds) {
        ThrustAllocator allocator = new ThrustAllocator(actuators, forceWeight, torqueWeight, regularisation, rounds);
        allocator.reset();
        allocator.wantedTorque.set(wantedTorque);
        allocator.solveFor(wantedForce);
    }

    /**
     * Whether the actuators can give a torque.
     *
     * @param hold  the force they have to give with it
     * @param exact whether they may give no other force. If not, only the force along {@code hold} counts.
     */
    public static boolean canTurn(List<Actuator> actuators, Vector3dc hold, boolean exact, Vector3dc torque,
                                  double forceWeight, double torqueWeight, double regularisation, double tolerance,
                                  int rounds) {
        ThrustAllocator allocator = new ThrustAllocator(actuators, forceWeight, torqueWeight, regularisation, rounds);
        allocator.axes = axes(hold, hold, new Vector3d());
        allocator.counted = exact ? 3 : hold.lengthSquared() > 0 ? 1 : 0;
        allocator.reset();
        return allocator.torqueFits(hold, torque, 1, tolerance);
    }

    /**
     * Solves for a force in three parts, most important first: {@code hold}, together with the torque, then
     * {@code steady}, then {@code drive}. Each part gets only the thrust that the ones before it leave.
     * <p>
     * A torque beyond what the thrusters can do is made smaller, not turned: the closest torque they can give usually
     * has another axis, so a ship that turns too hard to the side would start to roll.
     * <p>
     * A plain {@link #solve} weighs every error the same. A drive far beyond what the thrusters can do, such as the one
     * from standstill to 150 blocks/s, would then drown the few blocks/s^2 that keep the ship up and level. So steady
     * and drive are cut to the largest force that doesn't change what the parts before them achieve. As long as the
     * thrusters can do it all, the result is the plain solve's.
     *
     * @param hold      perpendicular to {@code drive}
     * @param steady    perpendicular to {@code drive}
     * @param drive     zero if nothing comes after steady
     * @param tolerance how much worse a part may make the ones before it, as an acceleration
     */
    public static void solveInOrder(List<Actuator> actuators, Vector3dc hold, Vector3dc steady, Vector3dc drive,
                                    Vector3dc wantedTorque, double forceWeight, double torqueWeight,
                                    double regularisation, double tolerance, int rounds) {
        ThrustAllocator allocator = new ThrustAllocator(actuators, forceWeight, torqueWeight, regularisation, rounds);
        allocator.axes = axes(hold, steady, drive);
        allocator.wantedTorque.set(wantedTorque);
        allocator.reachedTorque.set(wantedTorque);

        Vector3d first = hold.add(steady, new Vector3d());
        allocator.reset();
        allocator.solveFor(first.add(drive, new Vector3d()));
        if (allocator.error(2, first, first) <= tolerance) return;

        // Whatever the thrusters can't achieve for a part becomes the target of the next ones, so that they can't trade
        // that error for another.
        allocator.reset();
        allocator.counted = 1;
        if (allocator.solveTorque(hold, wantedTorque, tolerance) < 0) {
            // They can't even hold the ship up without turning it. Then get as close to both as possible.
            allocator.reset();
            allocator.wantedTorque.set(wantedTorque);
            allocator.reachedTorque.set(wantedTorque);
            allocator.solveFor(hold);
        }
        Vector3d target = new Vector3d(hold);
        boolean driven = drive.lengthSquared() > 0;
        allocator.addPart(1, driven ? 2 : 3, target, steady, drive, tolerance);
        if (driven) allocator.addPart(2, 3, target, drive, new Vector3d(), tolerance);
    }

    /**
     * Solves for a force with as much of a torque as fits, starting from the forces the actuators have now.
     *
     * @return the largest share of the torque that fits, or -1 if the force alone doesn't. The solution has a little
     * less than a share below 1.
     */
    private double solveTorque(Vector3dc force, Vector3dc torque, double tolerance) {
        for (Actuator a : actuators) a.kept.set(a.force);
        if (torqueFits(force, torque, 1, tolerance)) return 1;
        if (!torqueFits(force, torque, 0, tolerance)) return -1;
        double low = 0;
        double high = 1;
        for (int i = 0; i < LIMIT_STEPS; i++) {
            double share = (low + high) / 2;
            if (torqueFits(force, torque, share, tolerance)) low = share;
            else high = share;
        }
        torqueFits(force, torque, (1 - RESERVE) * low, tolerance);
        return low;
    }

    /** Tries a force with a share of a torque. Keeps the solution if it fits, otherwise goes back to the last one. */
    private boolean torqueFits(Vector3dc force, Vector3dc torque, double share, double tolerance) {
        torque.mul(share, wantedTorque);
        reachedTorque.set(wantedTorque);
        solveFor(force);
        boolean fits = error(counted, force, force) <= tolerance;
        keepIf(fits);
        return fits;
    }

    /** Keeps the solution, or goes back to the last one kept. */
    private void keepIf(boolean good) {
        for (Actuator a : actuators) {
            if (good) a.kept.set(a.force);
            else a.set(a.kept);
        }
    }

    /**
     * Adds as much of a part to the solution as fits, and to {@code target}.
     *
     * @param done  axes that belong to the parts before this one, which it must not disturb
     * @param count axes that belong to this part or the ones before it. The force along the last axis is free if it
     *              isn't one of them, but only between nothing and what the next part wants, give or take
     *              {@link #SIDE_EFFECT}. Otherwise a weak thruster that brakes a slow drift, balanced by a strong engine,
     *              makes the ship faster and faster.
     * @param next  the part after this one
     */
    private void addPart(int done, int count, Vector3d target, Vector3dc part, Vector3dc next, double tolerance) {
        // Start from what the solution so far gives. Along the axes that were free until now that can be any force, for
        // example from thrusters that still point the other way.
        Vector3d achieved = new Vector3d();
        Vector3d achievedTorque = new Vector3d();
        total(achieved, achievedTorque);
        axes.transformTranspose(achieved);
        Vector3d start = axes.transformTranspose(target, new Vector3d());
        Vector3d change = start.add(axes.transformTranspose(part, new Vector3d()), new Vector3d());
        for (int axis = 0; axis < 3; axis++) {
            if (axis >= done || Math.sqrt(forceWeight) * Math.abs(achieved.get(axis) - start.get(axis)) > tolerance) {
                start.setComponent(axis, achieved.get(axis));
            }
        }
        change.sub(start);
        // A ship that can't be held up without turning may need less lift for this part, because it is climbing. Then the
        // torque has to follow. Kept as it is, it would spin the ship faster and faster.
        reachedTorque.set(Math.sqrt(torqueWeight) * achievedTorque.distance(wantedTorque) > tolerance ? achievedTorque
                : wantedTorque);
        axes.transform(start, target);

        counted = count;
        double nextForce = axes.transformTranspose(next, new Vector3d()).z;
        double least = Math.min(achieved.z, Math.min(0, nextForce));
        double most = Math.max(achieved.z, Math.max(0, nextForce));
        double full = 0;
        for (int axis = 0; axis < count; axis++) full = Math.max(full, Math.abs(change.get(axis)));
        double totalForce = 0;
        for (Actuator a : actuators) {
            totalForce += a.maxForce;
            a.kept.set(a.force);
        }

        // Halve the range that holds the largest limit. The first try is the whole part. Each try starts from the best
        // solution so far, which is close.
        double low = 0;
        double high = 2 * full;
        Vector3d wanted = new Vector3d();
        for (int i = 0; i < LIMIT_STEPS && low < full; i++) {
            double limit = (low + high) / 2;
            if (fits(start, change, limit, 0, done, target, wanted, least, most, tolerance)) {
                low = limit;
            } else {
                high = Math.min(limit, 2 * totalForce);
            }
        }
        // At the very limit nothing is left for the next part, or for keeping the ship level in the next tick.
        if (low < full) fits(start, change, low, RESERVE, done, target, wanted, least, most, tolerance);
        total(achieved, achievedTorque);
        axes.transformTranspose(achieved);
        axes.transformTranspose(target);
        for (int axis = 0; axis < count; axis++) target.setComponent(axis, achieved.get(axis));
        axes.transform(target);
    }

    /**
     * Tries a part with its components cut to a limit. Keeps the solution if it leaves the parts before it as they are,
     * and otherwise goes back to the last one kept.
     *
     * @param least smallest force along the last axis, if it is free
     * @param most  largest force along the last axis, if it is free
     */
    private boolean fits(Vector3dc start, Vector3dc change, double limit, double reserve, int done, Vector3dc target,
                         Vector3d wanted, double least, double most, double tolerance) {
        double given = 0;
        for (int axis = 0; axis < 3; axis++) {
            double from = start.get(axis);
            double to = from + Math.clamp(change.get(axis), -limit, limit);
            if (Math.abs(change.get(axis)) > limit) {
                to = Math.clamp((1 - reserve) * to, Math.min(from, to), Math.max(from, to));
            }
            wanted.setComponent(axis, to);
            if (axis < counted) given = Math.max(given, Math.abs(to - from));
        }
        solveFor(axes.transform(wanted, new Vector3d()));
        boolean fits = true;
        if (counted < 3) {
            double from = least - SIDE_EFFECT * given;
            double to = most + SIDE_EFFECT * given;
            double free = lastAxisForce();
            if (free < from || free > to) {
                int before = counted;
                counted = 3;
                wanted.z = Math.clamp(free, from, to);
                solveFor(axes.transform(wanted, new Vector3d()));
                fits = Math.sqrt(forceWeight) * Math.abs(lastAxisForce() - wanted.z) <= tolerance;
                counted = before;
            }
        }
        axes.transform(wanted);
        fits &= error(done, target, wanted) <= tolerance;
        keepIf(fits);
        return fits;
    }

    /**
     * Perpendicular axes, as columns: the last one along the drive, the first as close to the hold as it can be, which
     * is up in a dimension with gravity.
     * <p>
     * The parts have to be told apart along these axes, not along the ship's. On a ship tilted by 5 degrees, a drive of
     * 130 blocks/s^2 is 11 blocks/s^2 up or down along the ship's own up axis, which is all of its weight.
     */
    private static Matrix3d axes(Vector3dc hold, Vector3dc steady, Vector3dc drive) {
        List<Vector3d> found = new ArrayList<>(3);
        for (Vector3dc candidate : List.of(drive, hold, steady, X, Y, Z)) {
            if (found.size() == 3) break;
            Vector3d axis = new Vector3d(candidate);
            for (Vector3d other : found) axis.fma(-axis.dot(other), other);
            if (axis.lengthSquared() > 1e-6 * candidate.lengthSquared()) found.add(axis.normalize());
        }
        if (drive.lengthSquared() > 0) found.add(found.removeFirst());
        return new Matrix3d(found.get(0), found.get(1), found.get(2));
    }

    private void reset() {
        for (Actuator a : actuators) a.set(a.preferred);
    }

    /** Solves for a force, starting from the forces the actuators have now. */
    private void solveFor(Vector3dc force) {
        wantedForce.set(force);
        updateResiduals();
        double converged = CONVERGED * CONVERGED / forceWeight;
        for (int round = 0; round < rounds; round++) {
            if (sweep() < converged) break;
            solveUnclamped();
        }
    }

    /** Solves for each actuator on its own. Returns the square of the largest change of a force. */
    private double sweep() {
        double largestChange = 0;
        Vector3d gradient = new Vector3d();
        Vector3d wanted = new Vector3d();
        Vector3d next = new Vector3d();
        Vector3d tmp = new Vector3d();
        for (Actuator a : actuators) {
            a.free = false;
            if (a.maxForce <= 0) continue;

            if (a.limiter == null) {
                // One unknown: minimise a 1D quadratic, then clamp to [0, max].
                double curvature = forceWeight + torqueWeight * a.arm.lengthSquared() + regularisation;
                double slope = forceWeight * a.direction.dot(residualForce)
                        + torqueWeight * a.arm.dot(residualTorque)
                        + regularisation * (a.magnitude - a.preferred.dot(a.direction));
                double value = a.magnitude - slope / curvature;
                a.free = value > 0 && value < a.maxForce;
                a.direction.mul(Math.clamp(value, 0, a.maxForce), next);
            } else {
                // Three unknowns (the force vector). With B = [I; skew(lever)], the gradient is
                // forceWeight * rF + torqueWeight * (rT x lever) + reg * (f - preferred), and the Hessian is
                // H = a I - b lever lever^T, with a = forceWeight + reg + torqueWeight |lever|^2 and b = torqueWeight.
                // Sherman-Morrison: H^-1 g = (g + b lever (lever.g) / (forceWeight + reg)) / a.
                residualTorque.cross(a.lever, gradient).mul(torqueWeight)
                        .fma(forceWeight, residualForce)
                        .fma(regularisation, a.force)
                        .fma(-regularisation, a.preferred);
                double diagonal = forceWeight + regularisation + torqueWeight * a.lever.lengthSquared();
                wanted.set(a.lever).mul(torqueWeight * a.lever.dot(gradient) / (forceWeight + regularisation))
                        .add(gradient).div(-diagonal).add(a.force);
                a.clamp(wanted, next);
                a.free = next.distanceSquared(wanted) <= 1e-12 * wanted.lengthSquared();
            }

            next.sub(a.force, gradient);
            double change = gradient.lengthSquared();
            if (change == 0) continue;
            residualForce.add(gradient);
            ignoreFreeAxes(residualForce);
            residualTorque.add(a.lever.cross(gradient, tmp));
            a.set(next);
            largestChange = Math.max(largestChange, change);
        }
        return largestChange;
    }

    /**
     * Solves for all actuators at once that the last sweep left unclamped. When the way there leads one of them to its
     * limit, it stays at the limit and the others are solved for again.
     */
    private void solveUnclamped() {
        for (int i = 0; i < LIMITS_PER_ROUND; i++) {
            stepToOptimum();
            double length = 1;
            for (Actuator a : actuators) {
                if (a.free) length = Math.min(length, a.reach(length));
            }
            Vector3d next = new Vector3d();
            for (Actuator a : actuators) {
                if (!a.free) continue;
                boolean atLimit = length < 1 && a.reach(1) <= length;
                a.clamp(a.force.fma(length, a.step, next), next);
                a.set(next);
                if (atLimit) a.free = false;
            }
            updateResiduals();
            if (length == 1) return;
        }
    }

    /**
     * Works out how the free actuators have to change to reach the optimum, if they had no limits. With their weighted
     * effects on the wanted values as the columns of A, the residuals r and the differences d from the preferred
     * forces, the step is {@code -d - A^T y / reg}, where {@code (I + A A^T / reg) y = r - A d}: six equations for any
     * number of actuators.
     */
    private void stepToOptimum() {
        double[][] matrix = new double[ROWS][ROWS];
        double[] y = new double[ROWS];
        double[] column = new double[ROWS];
        Vector3d unit = new Vector3d();
        for (int row = 0; row < ROWS; row++) matrix[row][row] = 1;
        Vector3d components = axes.transformTranspose(residualForce, new Vector3d());
        for (int i = 0; i < 3; i++) {
            y[i] = Math.sqrt(forceWeight) * components.get(i);
            y[i + 3] = Math.sqrt(torqueWeight) * residualTorque.get(i);
        }
        for (Actuator a : actuators) {
            if (!a.free) continue;
            for (int unknown = 0; unknown < (a.limiter == null ? 1 : 3); unknown++) {
                effect(a, unknown, unit, column);
                double difference = a.force.dot(unit) - a.preferred.dot(unit);
                for (int row = 0; row < ROWS; row++) {
                    y[row] -= column[row] * difference;
                    for (int other = 0; other < ROWS; other++) {
                        matrix[row][other] += column[row] * column[other] / regularisation;
                    }
                }
            }
        }
        solveSymmetric(matrix, y);

        for (Actuator a : actuators) {
            if (!a.free) continue;
            a.step.zero();
            for (int unknown = 0; unknown < (a.limiter == null ? 1 : 3); unknown++) {
                effect(a, unknown, unit, column);
                double step = a.preferred.dot(unit) - a.force.dot(unit);
                for (int row = 0; row < ROWS; row++) step -= column[row] * y[row] / regularisation;
                a.step.fma(step, unit);
            }
        }
    }

    /**
     * What one unit of an actuator's force does to the wanted values, weighted.
     *
     * @param unknown fixed actuators have one, along their direction; vectored ones have three, x, y and z
     * @param unit    set to the unknown's direction
     */
    private void effect(Actuator a, int unknown, Vector3d unit, double[] column) {
        if (a.limiter == null) {
            unit.set(a.direction);
        } else {
            unit.zero().setComponent(unknown, 1);
        }
        Vector3d along = axes.transformTranspose(unit, new Vector3d());
        Vector3d torque = a.lever.cross(unit, new Vector3d());
        for (int i = 0; i < 3; i++) {
            column[i] = i < counted ? Math.sqrt(forceWeight) * along.get(i) : 0;
            column[i + 3] = Math.sqrt(torqueWeight) * torque.get(i);
        }
    }

    /** Solves {@code matrix x = y} for a symmetric positive definite matrix (Cholesky), and puts x into {@code y}. */
    private static void solveSymmetric(double[][] matrix, double[] y) {
        for (int i = 0; i < ROWS; i++) {
            for (int j = 0; j <= i; j++) {
                double sum = matrix[i][j];
                for (int k = 0; k < j; k++) sum -= matrix[i][k] * matrix[j][k];
                matrix[i][j] = i == j ? Math.sqrt(sum) : sum / matrix[j][j];
            }
        }
        for (int i = 0; i < ROWS; i++) {
            for (int k = 0; k < i; k++) y[i] -= matrix[i][k] * y[k];
            y[i] /= matrix[i][i];
        }
        for (int i = ROWS - 1; i >= 0; i--) {
            for (int k = i + 1; k < ROWS; k++) y[i] -= matrix[k][i] * y[k];
            y[i] /= matrix[i][i];
        }
    }

    private void updateResiduals() {
        total(residualForce, residualTorque);
        residualForce.sub(wantedForce);
        ignoreFreeAxes(residualForce);
        residualTorque.sub(wantedTorque);
    }

    /** Removes the components along the axes that don't count, so that no actuator works against them. */
    private void ignoreFreeAxes(Vector3d force) {
        if (counted == 3) return;
        axes.transformTranspose(force);
        for (int axis = counted; axis < 3; axis++) force.setComponent(axis, 0);
        axes.transform(force);
    }

    private double lastAxisForce() {
        Vector3d force = new Vector3d();
        total(force, new Vector3d());
        return axes.transformTranspose(force).z;
    }

    private void total(Vector3d force, Vector3d torque) {
        Vector3d tmp = new Vector3d();
        force.zero();
        torque.zero();
        for (Actuator a : actuators) {
            force.add(a.force);
            torque.add(a.lever.cross(a.force, tmp));
        }
    }

    /**
     * How far the solution is from its targets, as an acceleration: about each axis the distance of the torque from the
     * range between the reached and the wanted one, and along each of the first {@code done} axes the distance of the
     * force from the range between {@code from} and {@code to}.
     */
    private double error(int done, Vector3dc from, Vector3dc to) {
        Vector3d force = new Vector3d();
        Vector3d torque = new Vector3d();
        total(force, torque);
        axes.transformTranspose(force);
        Vector3d a = axes.transformTranspose(from, new Vector3d());
        Vector3d b = axes.transformTranspose(to, new Vector3d());
        double squared = 0;
        for (int axis = 0; axis < done; axis++) {
            double outside = outside(force.get(axis), a.get(axis), b.get(axis));
            squared += outside * outside;
        }
        double torqueSquared = 0;
        for (int axis = 0; axis < 3; axis++) {
            double outside = outside(torque.get(axis), reachedTorque.get(axis), wantedTorque.get(axis));
            torqueSquared += outside * outside;
        }
        return Math.sqrt(forceWeight * squared + torqueWeight * torqueSquared);
    }

    /** How far a value is outside the range between two others. */
    private static double outside(double value, double from, double to) {
        return value - Math.clamp(value, Math.min(from, to), Math.max(from, to));
    }
}
