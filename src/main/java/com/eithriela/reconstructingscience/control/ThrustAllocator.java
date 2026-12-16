package com.eithriela.reconstructingscience.control;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.List;

/**
 * Splits a wanted force and torque between thrusters.
 * <p>
 * Each {@link Actuator} is a thruster, or one nozzle of an RCS block. A fixed actuator pushes along one direction with
 * a force between 0 and its maximum. A vectored actuator can also turn its thrust within a limited range of
 * directions. The allocator minimises
 * <pre>
 *   forceWeight * |achieved force - wanted force|^2 + torqueWeight * |achieved torque - wanted torque|^2
 *       + regularisation * sum(|actuator force|^2)
 * </pre>
 * by block coordinate descent: it solves for one actuator at a time, with the others fixed, and clamps the result to
 * what the actuator can do. The objective is a strictly convex quadratic, so the sweeps converge. The regularisation
 * term picks the least wasteful solution when there are several, so opposing thrusters don't fight each other.
 * <p>
 * All vectors are in the ship's local frame. Torques are about the centre of mass, so each actuator's lever is its
 * application point minus the centre of mass.
 */
public final class ThrustAllocator {
    private ThrustAllocator() {
    }

    /** Gives the thrust direction a vectored actuator can reach that is closest to a wanted one. */
    @FunctionalInterface
    public interface DirectionLimiter {
        /** @param desired a non-zero wanted thrust direction, not necessarily normalised */
        void nearest(Vector3dc desired, Vector3d dest);
    }

    public static final class Actuator {
        /** Application point minus the centre of mass. */
        final Vector3d lever = new Vector3d();
        /** Fixed actuators: unit thrust direction. */
        final Vector3d direction = new Vector3d();
        final double maxForce;
        @Nullable
        final DirectionLimiter limiter;

        /** Fixed actuators: {@code lever x direction}, the torque per unit force. */
        private final Vector3d arm = new Vector3d();

        /** Result: the force this actuator should produce, and its magnitude. */
        final Vector3d force = new Vector3d();
        double magnitude;

        Actuator(Vector3dc lever, Vector3dc direction, double maxForce, @Nullable DirectionLimiter limiter) {
            this.lever.set(lever);
            this.direction.set(direction).normalize();
            this.maxForce = Math.max(0, maxForce);
            this.limiter = limiter;
        }

        static Actuator fixed(Vector3dc lever, Vector3dc direction, double maxForce) {
            return new Actuator(lever, direction, maxForce, null);
        }

        /** @param nominalDirection the direction it points now, used when it is asked for no thrust */
        static Actuator vectored(Vector3dc lever, Vector3dc nominalDirection, double maxForce, DirectionLimiter limiter) {
            return new Actuator(lever, nominalDirection, maxForce, limiter);
        }
    }

    public static void solve(List<Actuator> actuators, Vector3dc wantedForce, Vector3dc wantedTorque,
                             double forceWeight, double torqueWeight, double regularisation, int sweeps) {
        // Residuals: achieved minus wanted. Every actuator starts at zero.
        Vector3d residualForce = new Vector3d(wantedForce).negate();
        Vector3d residualTorque = new Vector3d(wantedTorque).negate();
        for (Actuator a : actuators) {
            a.force.zero();
            a.magnitude = 0;
            a.lever.cross(a.direction, a.arm);
        }

        Vector3d gradient = new Vector3d();
        Vector3d step = new Vector3d();
        Vector3d next = new Vector3d();
        Vector3d nextDirection = new Vector3d();
        Vector3d delta = new Vector3d();
        Vector3d tmp = new Vector3d();

        for (int sweep = 0; sweep < sweeps; sweep++) {
            for (Actuator a : actuators) {
                if (a.maxForce <= 0) continue;

                if (a.limiter == null) {
                    // One unknown: minimise a 1D quadratic, then clamp to [0, max].
                    double curvature = forceWeight + torqueWeight * a.arm.lengthSquared() + regularisation;
                    double slope = forceWeight * a.direction.dot(residualForce)
                            + torqueWeight * a.arm.dot(residualTorque)
                            + regularisation * a.magnitude;
                    double value = Math.clamp(a.magnitude - slope / curvature, 0, a.maxForce);
                    double change = value - a.magnitude;
                    if (change != 0) {
                        residualForce.fma(change, a.direction);
                        residualTorque.fma(change, a.arm);
                        a.magnitude = value;
                    }
                    continue;
                }

                // Three unknowns (the force vector). With B = [I; skew(lever)], the gradient is
                // forceWeight * rF + torqueWeight * (rT x lever) + reg * f, and the Hessian is
                // H = a I - b lever lever^T, with a = forceWeight + reg + torqueWeight |lever|^2 and b = torqueWeight.
                // Sherman-Morrison: H^-1 g = (g + b lever (lever.g) / (forceWeight + reg)) / a.
                residualTorque.cross(a.lever, gradient).mul(torqueWeight)
                        .fma(forceWeight, residualForce)
                        .fma(regularisation, a.force);
                double diagonal = forceWeight + regularisation + torqueWeight * a.lever.lengthSquared();
                step.set(a.lever).mul(torqueWeight * a.lever.dot(gradient) / (forceWeight + regularisation))
                        .add(gradient).div(diagonal);
                tmp.set(a.force).sub(step);

                // Project onto what the thruster can do: its nearest reachable direction, forward thrust only.
                if (tmp.lengthSquared() < 1e-18) {
                    next.zero();
                } else {
                    a.limiter.nearest(tmp, nextDirection);
                    double magnitude = Math.clamp(tmp.dot(nextDirection), 0, a.maxForce);
                    next.set(nextDirection).mul(magnitude);
                }
                next.sub(a.force, delta);
                if (delta.lengthSquared() > 0) {
                    residualForce.add(delta);
                    residualTorque.add(a.lever.cross(delta, tmp));
                    a.force.set(next);
                    a.magnitude = next.length();
                }
            }
        }

        for (Actuator a : actuators) {
            if (a.limiter == null) a.direction.mul(a.magnitude, a.force);
        }
    }
}
