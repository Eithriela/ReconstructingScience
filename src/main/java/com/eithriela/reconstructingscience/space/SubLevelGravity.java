package com.eithriela.reconstructingscience.space;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import org.joml.Vector3d;
import org.joml.Vector3dc;


/**
 * Pulls Sable sub-levels (ships) toward the celestial bodies of their space dimension.
 *
 * <p>The space dimension's Sable physics (data/reconstructingscience/dimension_physics/space.json) has no base gravity,
 * no drag and no air pressure, so this is the only force on a ship besides its own thrusters and collisions. Every
 * physics substep, each ship's velocity changes by {@code a * dt}, with {@code a} measured at its centre of mass. The
 * Rapier solver then moves it with that velocity, which makes the integration semi-implicit Euler: it keeps an orbit's
 * energy bounded instead of spiralling in or out.
 */
public final class SubLevelGravity {
    private static final Vector3dc NO_SPIN = new Vector3d();
    private static final Vector3d centreOfMass = new Vector3d();
    private static final Vector3d deltaVelocity = new Vector3d();

    private SubLevelGravity() {
    }

    @SubscribeEvent
    public static void onPrePhysicsTick(ForgeSablePrePhysicsTickEvent event) {
        SubLevelPhysicsSystem physics = event.getPhysicsSystem();
        ServerLevel level = physics.getLevel();
        if (!ModSpace.isSpace(level)) {
            return;
        }
        GravityField.Bodies bodies = GravityField.fieldIn(level);
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (bodies.isEmpty() || container == null) {
            return;
        }

        double timeStep = event.getTimeStep();
        for (ServerSubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel.isRemoved()) {
                continue;
            }
            MassData mass = subLevel.getSelfMassTracker();
            if (mass.isInvalid()) {
                continue;
            }
            RigidBodyHandle handle = physics.getPhysicsHandle(subLevel);
            if (handle == null || !handle.isValid()) {
                continue;
            }
            subLevel.logicalPose().transformPosition(mass.getCenterOfMass(), centreOfMass);
            GravityField.acceleration(bodies, centreOfMass.x, centreOfMass.y, centreOfMass.z, deltaVelocity);
            // Gravity is the same acceleration for every part of the ship, so it changes velocity and never spin.
            handle.addLinearAndAngularVelocity(deltaVelocity.mul(timeStep), NO_SPIN);
        }
    }
}
