package com.eithriela.reconstructingscience.compat.electroenergetics;

import com.george_vi.electroenergetics.CEEPartialModels;
import com.george_vi.electroenergetics.content.bulb.BulbBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.renderer.SmartBlockEntityRenderer;
import com.simibubi.create.foundation.render.RenderTypes;
import dev.engine_room.flywheel.lib.transform.TransformStack;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Electro Energetics' {@code BulbBlockEntityRenderer}, which draws the glass and filament, for coloured bulbs. The only
 * change: it tells a broken bulb by its {@link ColouredBulbBlock#BROKEN} state, not by its block.
 */
public class ColouredBulbRenderer extends SmartBlockEntityRenderer<ColouredBulbBlockEntity> {
    public ColouredBulbRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(ColouredBulbBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
                              int light, int overlay) {
        BlockState state = be.getBlockState();
        Direction facing = state.getValue(BulbBlock.FACING);
        TransformStack.of(ms)
                .center()
                .rotateYDegrees(facing.getAxis().isHorizontal() ? (int) facing.toYRot() : 0)
                .rotateXDegrees(facing == Direction.DOWN ? 180 : facing.getAxis().isHorizontal() ? 270 : 0)
                .rotateZDegrees(facing.getAxis() == Direction.Axis.Z ? 180 : 0)
                .rotateYDegrees(state.getValue(BulbBlock.ROLL) ? 90 : 0)
                .uncenter();

        RenderType cutout = RenderType.cutout();
        if (state.getValue(ColouredBulbBlock.BROKEN)) {
            CachedBuffers.partial(CEEPartialModels.BULB_BROKEN_FILAMENT, state)
                    .light(light)
                    .color(22, 22, 22, 255)
                    .renderInto(ms, buffer.getBuffer(cutout));
            CachedBuffers.partial(CEEPartialModels.BULB_GLASS, state)
                    .light(light)
                    .renderInto(ms, buffer.getBuffer(cutout));
            return;
        }

        float value = be.displayedLight.getValue(partialTicks);
        if (value > 0.5) {
            float glow = value - 0.3f;
            int colour = (int) (255 * glow) << 16 | (int) (200 * glow) << 8 | (int) (140 * glow);
            if (value < 0.65) {
                CachedBuffers.partial(CEEPartialModels.BULB_GLASS, state)
                        .light(light)
                        .renderInto(ms, buffer.getBuffer(cutout));
            }
            CachedBuffers.partial(CEEPartialModels.BULB_FILAMENT_BRIGHT, state)
                    .color(colour)
                    .disableDiffuse()
                    .renderInto(ms, buffer.getBuffer(RenderTypes.additive()));
            renderGlow(state, colour, 3.5f, ms, buffer);
            renderGlow(state, colour, 3.0625f, ms, buffer);
        } else {
            int shade = value > 0.7 ? 255 : (int) (value * 330) + 22;
            CachedBuffers.partial(CEEPartialModels.BULB_FILAMENT, state)
                    .light(value > 0.05 ? LightTexture.FULL_BRIGHT : light)
                    .color(shade, shade, shade, 255)
                    .renderInto(ms, buffer.getBuffer(cutout));
            CachedBuffers.partial(CEEPartialModels.BULB_GLASS, state)
                    .light(light)
                    .renderInto(ms, buffer.getBuffer(cutout));
        }
    }

    private static void renderGlow(BlockState state, int colour, float scale, PoseStack ms, MultiBufferSource buffer) {
        CachedBuffers.partial(CEEPartialModels.INDICATOR_BULB_GLOW, state)
                .light(LightTexture.FULL_BRIGHT)
                .color(colour)
                .disableDiffuse()
                .translate(0.5f, 0.4375f, 0.5f)
                .scale(scale, scale, scale)
                .translate(-0.25f, -0.3125f, -0.5f)
                .renderInto(ms, buffer.getBuffer(RenderTypes.additive()));
    }
}
