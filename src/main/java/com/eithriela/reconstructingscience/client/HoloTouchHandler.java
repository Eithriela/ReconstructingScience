package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.block.holo.HoloGeometry;
import com.eithriela.reconstructingscience.block.holo.HoloprojectorBlockEntity;
import com.eithriela.reconstructingscience.network.HoloTouchPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Touching holograms. The hologram is drawn in the air, where vanilla's crosshair ray finds no block, so a use-key
 * press is checked against the holograms near the player first. If it hits a visible cell before any block or entity,
 * the press becomes a touch: the server is told the cell, and the usual use action is cancelled.
 */
public final class HoloTouchHandler {
    private HoloTouchHandler() {
    }

    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        // Like monitors, sneaking doesn't touch.
        if (player == null || level == null || player.isShiftKeyDown() || player.isSpectator()) return;

        Vec3 eye = player.getEyePosition(1f);
        Vec3 look = player.getViewVector(1f);
        double maxDistance = player.blockInteractionRange();
        HitResult target = minecraft.hitResult;
        if (target != null && target.getType() != HitResult.Type.MISS) {
            maxDistance = Math.min(maxDistance, target.getLocation().distanceTo(eye));
        }

        HoloprojectorBlockEntity touched = null;
        HoloGeometry.Hit hit = null;
        int chunkX = SectionPos.blockToSectionCoord(eye.x), chunkZ = SectionPos.blockToSectionCoord(eye.z);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(chunkX + dx, chunkZ + dz, false);
                if (chunk == null) continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (!(blockEntity instanceof HoloprojectorBlockEntity holo)) continue;
                    HoloGeometry.Hit candidate = holo.raycast(eye, look, maxDistance);
                    if (candidate != null && (hit == null || candidate.distance() < hit.distance())) {
                        hit = candidate;
                        touched = holo;
                    }
                }
            }
        }
        if (touched == null) return;

        BlockPos pos = touched.getBlockPos();
        PacketDistributor.sendToServer(new HoloTouchPayload(pos, hit.x() + 1, hit.y() + 1, hit.z() + 1));
        event.setSwingHand(true);
        event.setCanceled(true);
    }
}
