package com.eithriela.reconstructingscience.client.weapon;

import com.eithriela.reconstructingscience.block.weapon.WeaponBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Where a weapon's barrel ends and points, in the world. */
record Muzzle(Vec3 position, Vec3 direction) {
    /**
     * The muzzle of a weapon as it is drawn in this frame. The server's own values are behind: a moving ship is drawn
     * somewhere else by the time they arrive.
     *
     * @return null if the client does not have the weapon's block
     */
    @Nullable
    static Muzzle of(ClientLevel level, BlockPos pos, float partialTick) {
        if (!(level.getBlockEntity(pos) instanceof WeaponBlockEntity weapon)) return null;
        Vec3 direction = Vec3.atLowerCornerOf(weapon.getFacing().getNormal());
        Vec3 position = pos.getCenter().add(direction.scale(weapon.getMuzzleDistance()));
        ClientSubLevel ship = Sable.HELPER.getContainingClient(pos);
        if (ship == null) return new Muzzle(position, direction);
        Pose3dc pose = ship.renderPose(partialTick);
        return new Muzzle(pose.transformPosition(position), pose.transformNormal(direction).normalize());
    }
}
