package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.block.holo.HoloGeometry;
import com.eithriela.reconstructingscience.block.holo.HoloVolume;
import com.eithriela.reconstructingscience.block.holo.HoloprojectorBlockEntity;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dan200.computercraft.client.render.text.FixedWidthFontRenderer;
import dan200.computercraft.core.terminal.Palette;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Draws a holo-projector's hologram. Each layer of the volume is a flat sheet through the middle of its cells, drawn
 * like a CC: Tweaked monitor: the same font texture, glyph layout and palette colours, at full brightness. Cells with a
 * black background draw no background, so the space around the text stays see-through.
 * <p>
 * All backgrounds are drawn first, then all glyphs, each in its own render type. The glyph type has a polygon offset,
 * so glyphs stay in front of the background of their own cell from whichever side the hologram is seen.
 */
public class HoloprojectorRenderer implements BlockEntityRenderer<HoloprojectorBlockEntity> {
    private static final int FONT_WIDTH = FixedWidthFontRenderer.FONT_WIDTH;
    private static final int FONT_HEIGHT = FixedWidthFontRenderer.FONT_HEIGHT;
    /** The terminal font texture's layout, as in FixedWidthFontRenderer. */
    private static final float TEXTURE_SIZE = 256f;
    private static final float BACKGROUND_START = 0.9765625f;
    private static final float BACKGROUND_END = 0.984375f;
    private static final int CURSOR_CHAR = '_';
    private static final int BLINK_TICKS = 8;

    private static final RenderType BACKGROUND = hologramType("hologram_background", false);
    private static final RenderType GLYPHS = hologramType("hologram_glyphs", true);

    public HoloprojectorRenderer(BlockEntityRendererProvider.Context context) {
    }

    private static RenderType hologramType(String name, boolean offset) {
        RenderType.CompositeState.CompositeStateBuilder state = RenderType.CompositeState.builder()
                .setShaderState(RenderStateShard.RENDERTYPE_TEXT_SHADER)
                .setTextureState(new RenderStateShard.TextureStateShard(FixedWidthFontRenderer.FONT, false, false))
                .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                .setLightmapState(RenderStateShard.LIGHTMAP)
                .setCullState(RenderStateShard.NO_CULL);
        if (offset) state.setLayeringState(RenderStateShard.POLYGON_OFFSET_LAYERING);
        return RenderType.create("reconstructingscience_" + name, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP,
                VertexFormat.Mode.QUADS, 262144, false, false,
                state.createCompositeState(false));
    }

    @Override
    public void render(HoloprojectorBlockEntity holo, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        HoloVolume volume = holo.getVolume();
        HoloVolume.LayerMesh[] meshes = holo.getMeshes();
        int width = volume.getWidth(), height = volume.getHeight(), depth = volume.getDepth();

        int cursorX = volume.getCursorX(), cursorY = volume.getCursorY(), cursorZ = volume.getCursorZ();
        boolean cursorShown = volume.getCursorBlink()
                && cursorX >= 0 && cursorX < width && cursorY >= 0 && cursorY < height
                && cursorZ >= 0 && cursorZ < depth
                && holo.getLevel() != null && (holo.getLevel().getGameTime() / BLINK_TICKS) % 2 == 0;

        boolean anything = cursorShown;
        for (int z = 0; z < meshes.length && !anything; z++) anything = meshes[z] != null;
        if (!anything) return;

        // Move to the volume's top left front corner, and turn so that x runs along the columns, y down the rows and
        // z back through the layers. Then scale so that one unit is a font pixel across and a layer deep.
        BlockPos pos = holo.getBlockPos();
        Direction facing = holo.getFacing();
        Vec3 corner = HoloGeometry.corner(pos, facing);
        Vec3 column = HoloGeometry.columnAxis(facing), row = HoloGeometry.rowAxis(), back = HoloGeometry.depthAxis(facing);

        poseStack.pushPose();
        poseStack.translate(corner.x - pos.getX(), corner.y - pos.getY(), corner.z - pos.getZ());
        poseStack.last().pose().mul(new Matrix4f(
                (float) column.x, (float) column.y, (float) column.z, 0f,
                (float) row.x, (float) row.y, (float) row.z, 0f,
                (float) back.x, (float) back.y, (float) back.z, 0f,
                0f, 0f, 0f, 1f));
        poseStack.scale((float) HoloGeometry.SIZE / (width * FONT_WIDTH),
                (float) HoloGeometry.SIZE / (height * FONT_HEIGHT),
                (float) HoloGeometry.SIZE / depth);
        Matrix4f pose = poseStack.last().pose();
        Palette palette = volume.getPalette();

        VertexConsumer backgrounds = buffers.getBuffer(BACKGROUND);
        for (int z = 0; z < meshes.length; z++) {
            HoloVolume.LayerMesh mesh = meshes[z];
            if (mesh == null) continue;
            float layer = z + 0.5f;
            for (int run : mesh.backgrounds()) {
                int x = run & 0xFF, length = (run >>> 8) & 0xFF, y = (run >>> 16) & 0xFF, colour = (run >>> 24) & 0xF;
                quad(backgrounds, pose, x * FONT_WIDTH, y * FONT_HEIGHT, layer, length * FONT_WIDTH, FONT_HEIGHT,
                        palette.getRenderColours(15 - colour),
                        BACKGROUND_START, BACKGROUND_START, BACKGROUND_END, BACKGROUND_END);
            }
        }

        // Getting the glyph buffer finishes the background batch, so the background consumer is not used past here.
        VertexConsumer glyphs = buffers.getBuffer(GLYPHS);
        for (int z = 0; z < meshes.length; z++) {
            HoloVolume.LayerMesh mesh = meshes[z];
            if (mesh == null) continue;
            float layer = z + 0.5f;
            for (int glyph : mesh.glyphs()) {
                int x = glyph & 0xFF, y = (glyph >>> 8) & 0xFF, character = (glyph >>> 16) & 0xFF;
                int colour = (glyph >>> 24) & 0xF;
                glyph(glyphs, pose, x, y, layer, character, palette.getRenderColours(15 - colour));
            }
        }
        if (cursorShown) {
            glyph(glyphs, pose, cursorX, cursorY, cursorZ + 0.5f, CURSOR_CHAR,
                    palette.getRenderColours(15 - volume.getTextColour()));
        }

        poseStack.popPose();
    }

    /** Draws a character in a cell, using the glyph layout of CC: Tweaked's FixedWidthFontRenderer. */
    private static void glyph(VertexConsumer consumer, Matrix4f pose, int x, int y, float layer, int character,
                              int colour) {
        int column = character % 16, row = character / 16;
        int xStart = 1 + column * (FONT_WIDTH + 2);
        int yStart = 1 + row * (FONT_HEIGHT + 2);
        quad(consumer, pose, x * FONT_WIDTH, y * FONT_HEIGHT, layer, FONT_WIDTH, FONT_HEIGHT, colour,
                xStart / TEXTURE_SIZE, yStart / TEXTURE_SIZE,
                (xStart + FONT_WIDTH) / TEXTURE_SIZE, (yStart + FONT_HEIGHT) / TEXTURE_SIZE);
    }

    private static void quad(VertexConsumer consumer, Matrix4f pose, float x, float y, float z, float width,
                             float height, int colour, float u1, float v1, float u2, float v2) {
        int r = (colour >> 16) & 0xFF, g = (colour >> 8) & 0xFF, b = colour & 0xFF, a = (colour >>> 24) & 0xFF;
        int light = LightTexture.FULL_BRIGHT;
        consumer.addVertex(pose, x, y, z).setColor(r, g, b, a).setUv(u1, v1).setLight(light);
        consumer.addVertex(pose, x, y + height, z).setColor(r, g, b, a).setUv(u1, v2).setLight(light);
        consumer.addVertex(pose, x + width, y + height, z).setColor(r, g, b, a).setUv(u2, v2).setLight(light);
        consumer.addVertex(pose, x + width, y, z).setColor(r, g, b, a).setUv(u2, v1).setLight(light);
    }

    @Override
    public AABB getRenderBoundingBox(HoloprojectorBlockEntity holo) {
        return HoloGeometry.bounds(holo.getBlockPos());
    }
}
