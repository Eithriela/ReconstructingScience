package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.block.monitor.FlatscreenGeometry;
import com.eithriela.reconstructingscience.block.monitor.FlatscreenMonitorBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dan200.computercraft.client.render.text.FixedWidthFontRenderer;
import dan200.computercraft.core.terminal.Terminal;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Draws the flatscreen monitor: its block model rotated by the block's yaw and pitch, then the terminal on the
 * display, using CC: Tweaked's terminal font renderer.
 */
public class FlatscreenMonitorRenderer implements BlockEntityRenderer<FlatscreenMonitorBlockEntity> {
    private static final RenderType TERMINAL = RenderType.text(FixedWidthFontRenderer.FONT);
    /** Distance of the terminal in front of the display face, to avoid z-fighting. */
    private static final float TERMINAL_OFFSET = 0.002f;
    private static final float DISPLAY_SIZE = FlatscreenGeometry.DISPLAY_SIZE / 16f;

    private final BlockRenderDispatcher blockRenderer;

    public FlatscreenMonitorRenderer(BlockEntityRendererProvider.Context context) {
        this.blockRenderer = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(FlatscreenMonitorBlockEntity monitor, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        BlockState state = monitor.getBlockState();

        poseStack.pushPose();
        poseStack.translate(0.5f, 0.5f, 0.5f);
        poseStack.mulPose(FlatscreenGeometry.rotation(state));
        poseStack.translate(-0.5f, -0.5f, -0.5f);

        // Body
        BakedModel model = blockRenderer.getBlockModel(state);
        RenderType bodyType = Sheets.solidBlockSheet();
        blockRenderer.getModelRenderer().renderModel(poseStack.last(), buffers.getBuffer(bodyType), state, model,
                1f, 1f, 1f, packedLight, packedOverlay, ModelData.EMPTY, bodyType);

        // Terminal. Move to the top left corner of the display as the viewer sees it, then turn so that +X runs to
        // the viewer's right and +Z towards the viewer, as CC: Tweaked's font renderer expects.
        Terminal terminal = monitor.getClientTerminal();
        if (terminal != null) {
            poseStack.translate(FlatscreenGeometry.DISPLAY_MAX / 16f, FlatscreenGeometry.DISPLAY_MAX / 16f,
                    FlatscreenGeometry.FRONT_Z / 16f - TERMINAL_OFFSET);
            poseStack.mulPose(Axis.YP.rotationDegrees(180f));
            // Stretch the terminal's font pixels to fill the display exactly.
            float xScale = DISPLAY_SIZE / (terminal.getWidth() * FixedWidthFontRenderer.FONT_WIDTH);
            float yScale = DISPLAY_SIZE / (terminal.getHeight() * FixedWidthFontRenderer.FONT_HEIGHT);
            poseStack.scale(xScale, -yScale, 1f);

            FixedWidthFontRenderer.drawTerminal(
                    FixedWidthFontRenderer.toVertexConsumer(poseStack, buffers.getBuffer(TERMINAL)),
                    0f, 0f, terminal, 0f, 0f, 0f, 0f);
        }

        poseStack.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(FlatscreenMonitorBlockEntity monitor) {
        // A rotated screen sticks out of its block by up to 0.22 blocks.
        return new AABB(monitor.getBlockPos()).inflate(0.25);
    }
}
