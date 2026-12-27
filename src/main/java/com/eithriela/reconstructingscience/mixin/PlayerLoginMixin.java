package com.eithriela.reconstructingscience.mixin;

import com.eithriela.reconstructingscience.space.ShipLogin;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.sublevel.tracking_points.SubLevelTrackingPointSavedData;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/**
 * Puts a player who logged out on a ship back on it, in every dimension.
 *
 * <p>Sable remembers the ship per dimension and looks it up while the player's data loads. At that point vanilla has
 * not yet given the player their dimension, so Sable always looks in the overworld. For a ship in space or on a planet
 * it finds nothing. Vanilla then restores the seat the player sat on, at its position among Sable's stored ship blocks
 * millions of blocks away, and takes the player there, without the ship. Teleporting away from there disconnects them.
 *
 * <p>Sable marks the data of a player saved on a ship with {@code LoginPoint}.
 *
 * @see ShipLogin
 */
@Mixin(Entity.class)
public abstract class PlayerLoginMixin {
    /** Gives the player their dimension before Sable looks for the ship. Vanilla sets the same one a moment later. */
    @Inject(method = "load", at = @At("HEAD"))
    private void reconstructingscience$enterDimension(CompoundTag tag, CallbackInfo ci,
                                                      @Share("vehicle") LocalRef<CompoundTag> vehicle) {
        if (!((Object) this instanceof ServerPlayer player) || player.connection != null) return;
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
        boolean onShip = tag.hasUUID("LoginPoint");
        if (dimension == null || !onShip && !ShipLogin.isAmongStoredShips(player.server.overworld(), tag)) return;
        ServerLevel level = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (level == null) return;

        // Saved after such a login without this fix. Sable still knows the ship, because it never found it.
        if (!onShip) {
            if (SubLevelTrackingPointSavedData.getOrLoad(level).getTrackingPoint(player.getUUID()) == null) return;
            tag.putUUID("LoginPoint", player.getUUID());
        }
        player.setServerLevel(level);

        // Sable removes this if it finds the ship.
        if (tag.contains("RootVehicle", Tag.TAG_COMPOUND)) vehicle.set(tag.getCompound("RootVehicle"));
    }

    /** Has the player sit down again once the ship is loaded. If the ship is gone, forgets the seat. */
    @Inject(method = "load", at = @At("TAIL"))
    private void reconstructingscience$keepSeat(CompoundTag tag, CallbackInfo ci,
                                                @Share("vehicle") LocalRef<CompoundTag> vehicle) {
        if (vehicle.get() == null) return;

        ServerPlayer player = (ServerPlayer) (Object) this;
        if (!ShipLogin.isAmongStoredShips(player.serverLevel(), vehicle.get().getCompound("Entity"))) return;
        tag.remove("RootVehicle");
        UUID ship = ((PlayerFreezeExtension) player).sable$getFrozenToSubLevel();
        if (ship != null) ShipLogin.remember(player, ship, vehicle.get());
    }
}
