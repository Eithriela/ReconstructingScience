package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.warp.WarpCoreBlockEntity;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import com.eithriela.reconstructingscience.network.WarpCoreOpenPayload;
import com.eithriela.reconstructingscience.network.WarpCoreSelectPayload;
import com.eithriela.reconstructingscience.space.StarMap;
import com.eithriela.reconstructingscience.space.WarpDrive;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.Sable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The Warp Core's GUI: a map of the star systems, placed as {@link StarMap} says. Clicking a star makes its system the
 * destination. Scrolling zooms around the cursor: only the distances between the stars change, not the background or the
 * size of the icons (see {@link StarMapView}). While zoomed in, dragging moves the map. It opens zoomed in on the star
 * system the player is in.
 * <p>
 * The map is a panel in the middle of the screen. Its background and icons are drawn in the background image's own
 * pixels, each a whole number of screen pixels wide where possible, so the pixel art stays sharp at any GUI scale.
 */
public class WarpCoreScreen extends Screen {
    private static final ResourceLocation BACKGROUND =
            ReconstructingScience.id("textures/gui/warp_core_gui_background.png");
    private static final int BACKGROUND_WIDTH = 480;
    private static final int BACKGROUND_HEIGHT = 320;
    private static final ResourceLocation BORDER =
            ReconstructingScience.id("textures/gui/warp_core_gui_border.png");
    private static final int BORDER_TEXTURE_WIDTH = 250;
    private static final int BORDER_TEXTURE_HEIGHT = 172;
    /** The border around the background, drawn with each of its pixels two background pixels wide. */
    private static final int BORDER_WIDTH = 2 * BORDER_TEXTURE_WIDTH;
    private static final int BORDER_HEIGHT = 2 * BORDER_TEXTURE_HEIGHT;
    /** How far the border reaches out from the background on each side, in background pixels. */
    private static final int BORDER_X = (BORDER_WIDTH - BACKGROUND_WIDTH) / 2;
    private static final int BORDER_Y = (BORDER_HEIGHT - BACKGROUND_HEIGHT) / 2;
    /** The largest part of the screen the panel covers, border included, in each direction. */
    private static final double MAX_COVERAGE = 0.85;

    private static final ResourceLocation STAR = ReconstructingScience.id("textures/gui/warp_core/star.png");
    private static final ResourceLocation STAR_SELECTED =
            ReconstructingScience.id("textures/gui/warp_core/star_selected.png");
    private static final ResourceLocation CURRENT_SYSTEM =
            ReconstructingScience.id("textures/gui/warp_core/current_system.png");
    /**
     * Sizes of the icons in background pixels, all odd so they share a centre pixel. Each has a transparent border one
     * pixel wide, and they are not GUI sprites: at fractional sizes, the edge of a sprite can show its neighbour in the
     * atlas.
     */
    private static final int STAR_SIZE = 19;
    private static final int STAR_SELECTED_SIZE = 23;
    private static final int CURRENT_SYSTEM_SIZE = 29;

    /** The smallest clickable area of a star, in GUI units. */
    private static final int MIN_BUTTON_SIZE = 11;
    /** Space between a star's icon and its name, and between a name and the panel's edge, in GUI units. */
    private static final int NAME_GAP = 2;
    private static final double MAX_DISTANCE = 8;
    /** How much one step of the mouse wheel zooms. */
    private static final double ZOOM_STEP = 1.2;
    /** How far the mouse must move with its button down to drag the map instead of clicking a star, in GUI units. */
    private static final double DRAG_THRESHOLD = 3;

    private final BlockPos pos;
    private final List<StarMap.Star> stars;
    @Nullable
    private final ResourceLocation current;
    /** The star of the system the player is in, if it is on the map. */
    @Nullable
    private final StarMap.Star currentStar;
    private final int fuelCapacity;
    private final boolean fromSeat;
    private final List<StarButton> buttons = new ArrayList<>();
    private final StarMapView view = new StarMapView(BACKGROUND_WIDTH, BACKGROUND_HEIGHT);
    /** Whether the map has been laid out before; resizing the window does it again and keeps what the map shows. */
    private boolean opened;
    @Nullable
    private ResourceLocation selected;

    /** The top left corner of the panel's background and the size of a background pixel, in GUI units. */
    private float left;
    private float top;
    private float pixel;

    /** Whether the left mouse button was pressed on the panel and is still down. */
    private boolean pressed;
    /** Whether the map has been dragged since then. */
    private boolean dragged;
    /** Where the mouse was when the button was pressed or the map last moved. */
    private double dragX;
    private double dragY;

    public WarpCoreScreen(WarpCoreOpenPayload payload) {
        super(Component.translatable("block.reconstructingscience.warp_core"));
        this.pos = payload.pos();
        this.stars = payload.stars();
        this.current = payload.current().orElse(null);
        this.currentStar = stars.stream().filter(star -> star.system().equals(current)).findFirst().orElse(null);
        this.fuelCapacity = payload.fuelCapacity();
        this.fromSeat = payload.fromSeat();
        this.selected = payload.selected().orElse(null);
    }

    @Override
    protected void init() {
        layOutPanel();
        double rangeX = StarMap.RANGE;
        double rangeY = StarMap.RANGE;
        for (StarMap.Star star : stars) {
            rangeX = Math.max(rangeX, Math.abs(star.x()));
            rangeY = Math.max(rangeY, Math.abs(star.y()));
        }
        // Leave room at the panel's edges for the icon of a star there, and below it for its name.
        double margin = CURRENT_SYSTEM_SIZE / 2.0 + NAME_GAP / pixel;
        view.fit(rangeX, rangeY, margin, margin + (NAME_GAP + font.lineHeight) / pixel);
        if (!opened) {
            opened = true;
            if (currentStar != null) view.centreOn(currentStar.x(), currentStar.y());
        }

        buttons.clear();
        for (StarMap.Star star : stars) buttons.add(addRenderableWidget(new StarButton(star)));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0 || !isOverPanel(mouseX, mouseY)) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        // Half a pixel less, because a star is centred on the middle of its pixel.
        view.zoomAt((mouseX - left) / pixel - 0.5, (mouseY - top) / pixel - 0.5, Math.pow(ZOOM_STEP, scrollY));
        for (StarButton button : buttons) button.updatePosition();
        return true;
    }

    /** A press on the panel can become a drag, so a star is only clicked when the button is released. */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || !isOverPanel(mouseX, mouseY)) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        pressed = true;
        dragged = false;
        dragX = mouseX;
        dragY = mouseY;
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double movedX, double movedY) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || !pressed) {
            return super.mouseDragged(mouseX, mouseY, button, movedX, movedY);
        }
        if (!view.isZoomedIn() || !dragged && Math.hypot(mouseX - dragX, mouseY - dragY) < DRAG_THRESHOLD) return true;
        dragged = true;
        view.move((mouseX - dragX) / pixel, (mouseY - dragY) / pixel);
        dragX = mouseX;
        dragY = mouseY;
        for (StarButton star : buttons) star.updatePosition();
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && pressed) {
            pressed = false;
            if (!dragged) super.mouseClicked(mouseX, mouseY, button);
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** The star under the mouse: the one whose centre is nearest, because the icons of close stars overlap. */
    @Nullable
    private StarButton starAt(double mouseX, double mouseY) {
        if (!isOverPanel(mouseX, mouseY)) return null;
        StarButton nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (StarButton button : buttons) {
            double distance = button.distanceSquared(mouseX, mouseY);
            if (button.visible && button.isInBounds(mouseX, mouseY) && distance < nearestDistance) {
                nearest = button;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    private boolean isOverPanel(double mouseX, double mouseY) {
        return mouseX >= left && mouseX < left + BACKGROUND_WIDTH * pixel
                && mouseY >= top && mouseY < top + BACKGROUND_HEIGHT * pixel;
    }

    /** Centres the panel and picks its size, in screen pixels first so that it lines up with them. */
    private void layOutPanel() {
        Window window = Minecraft.getInstance().getWindow();
        double fit = MAX_COVERAGE * Math.min((double) window.getWidth() / BORDER_WIDTH,
                (double) window.getHeight() / BORDER_HEIGHT);
        // Whole screen pixels per background pixel. Small windows get 1.5 when 2 is too large, or whatever fits.
        double size = fit >= 2 ? Math.floor(fit) : fit >= 1.5 ? 1.5 : Math.min(fit, 1);
        double guiScale = window.getGuiScale();
        pixel = (float) (size / guiScale);
        left = (float) (Math.floor((window.getWidth() - BACKGROUND_WIDTH * size) / 2) / guiScale);
        top = (float) (Math.floor((window.getHeight() - BACKGROUND_HEIGHT * size) / 2) / guiScale);
    }

    /** Makes {@code graphics} draw in background pixels, from the panel's top left corner. Pop the pose afterwards. */
    private void pushPanelPose(GuiGraphics graphics) {
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        graphics.pose().scale(pixel, pixel, 1);
    }

    /**
     * Cuts off everything drawn outside the panel's background, until {@link RenderSystem#disableScissor}. In screen
     * pixels, because the panel does not line up with GUI units as {@link GuiGraphics#enableScissor} needs.
     */
    private void enablePanelScissor() {
        Window window = Minecraft.getInstance().getWindow();
        double guiScale = window.getGuiScale();
        int x = (int) Math.round(left * guiScale);
        int y = (int) Math.round(top * guiScale);
        int panelWidth = (int) Math.round(BACKGROUND_WIDTH * pixel * guiScale);
        int panelHeight = (int) Math.round(BACKGROUND_HEIGHT * pixel * guiScale);
        RenderSystem.enableScissor(x, window.getHeight() - y - panelHeight, panelWidth, panelHeight);
    }

    private void select(ResourceLocation system) {
        if (system.equals(selected)) return;
        selected = system;
        PacketDistributor.sendToServer(new WarpCoreSelectPayload(pos, system));
    }

    @Override
    public void tick() {
        if (!canUse()) onClose();
    }

    private boolean canUse() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return false;
        boolean exists = ThrusterDriver.blockEntityAt(mc.level, pos) instanceof WarpCoreBlockEntity;
        if (fromSeat) {
            // The core can be too far from the seat for this client to have it loaded.
            return mc.player.getVehicle() instanceof SeatEntity && (exists || !ThrusterDriver.isLoaded(mc.level, pos));
        }
        return exists && Sable.HELPER.distanceSquaredWithSubLevels(mc.level, mc.player.getEyePosition(),
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= MAX_DISTANCE * MAX_DISTANCE;
    }

    /** The star map key also closes the map. */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (PilotClient.STAR_MAP_KEY.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        pushPanelPose(graphics);
        graphics.blit(BACKGROUND, 0, 0, 0, 0, BACKGROUND_WIDTH, BACKGROUND_HEIGHT, BACKGROUND_WIDTH, BACKGROUND_HEIGHT);
        graphics.blit(BORDER, -BORDER_X, -BORDER_Y, BORDER_WIDTH, BORDER_HEIGHT, 0, 0, BORDER_TEXTURE_WIDTH,
                BORDER_TEXTURE_HEIGHT, BORDER_TEXTURE_WIDTH, BORDER_TEXTURE_HEIGHT);
        graphics.pose().popPose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        // After every icon, so no star covers a name.
        for (StarButton button : buttons) button.renderName(graphics);
        Component hint = Component.translatable(stars.isEmpty()
                ? "gui.reconstructingscience.warp_core.no_systems"
                : "gui.reconstructingscience.warp_core.hint");
        int hintY = Math.round(top + (BACKGROUND_HEIGHT + BORDER_Y) * pixel) + 6;
        graphics.drawCenteredString(font, hint, width / 2, hintY, 0xC0C0C0);
        if (!stars.isEmpty()) {
            graphics.drawCenteredString(font, Component.translatable("gui.reconstructingscience.warp_core.controls"),
                    width / 2, hintY + font.lineHeight + 2, 0x909090);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** A star on the map. */
    private class StarButton extends AbstractButton {
        private final StarMap.Star star;
        private final ResourceLocation system;
        /** The background pixel the star is centred on. Can be outside the panel when the map is zoomed in. */
        private int centreX;
        private int centreY;

        StarButton(StarMap.Star star) {
            super(0, 0, 0, 0, WarpDrive.systemName(star.system()));
            this.star = star;
            this.system = star.system();
            updatePosition();
        }

        /** Moves the star to its place in the {@link #view}. A star outside the panel is hidden and cannot be clicked. */
        void updatePosition() {
            centreX = (int) Math.round(view.panelX(star.x()));
            centreY = (int) Math.round(view.panelY(star.y()));
            visible = centreX >= 0 && centreX < BACKGROUND_WIDTH && centreY >= 0 && centreY < BACKGROUND_HEIGHT;
            int size = Math.max(Math.round(STAR_SELECTED_SIZE * pixel), MIN_BUTTON_SIZE);
            setRectangle(size, size, Math.round(left + (centreX + 0.5F) * pixel - size / 2F),
                    Math.round(top + (centreY + 0.5F) * pixel - size / 2F));
        }

        private boolean isInBounds(double mouseX, double mouseY) {
            return mouseX >= getX() && mouseX < getX() + width && mouseY >= getY() && mouseY < getY() + height;
        }

        private double distanceSquared(double mouseX, double mouseY) {
            double x = left + (centreX + 0.5F) * pixel - mouseX;
            double y = top + (centreY + 0.5F) * pixel - mouseY;
            return x * x + y * y;
        }

        @Override
        protected boolean clicked(double mouseX, double mouseY) {
            return super.clicked(mouseX, mouseY) && starAt(mouseX, mouseY) == this;
        }

        private boolean isSelected() {
            return system.equals(selected);
        }

        @Override
        public void onPress() {
            select(system);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            isHovered = isHovered && starAt(mouseX, mouseY) == this;
            RenderSystem.enableBlend();
            enablePanelScissor();
            pushPanelPose(graphics);
            if (system.equals(current)) drawIcon(graphics, CURRENT_SYSTEM, CURRENT_SYSTEM_SIZE);
            if (isSelected()) {
                drawIcon(graphics, STAR_SELECTED, STAR_SELECTED_SIZE);
            } else {
                drawIcon(graphics, STAR, STAR_SIZE);
            }
            graphics.pose().popPose();
            RenderSystem.disableScissor();
            RenderSystem.disableBlend();
        }

        private void drawIcon(GuiGraphics graphics, ResourceLocation icon, int size) {
            graphics.blit(icon, centreX - size / 2, centreY - size / 2, 0, 0, size, size, size, size);
        }

        /** The fuel a jump there needs, or null without a jump: in the player's own system, or outside all systems. */
        @Nullable
        private Component fuelText() {
            if (currentStar == null || star == currentStar) return null;
            int cost = WarpDrive.fuelCost(currentStar, star);
            return cost > fuelCapacity
                    ? Component.translatable("gui.reconstructingscience.warp_core.out_of_range", cost).withColor(0xFF6060)
                    : Component.translatable("gui.reconstructingscience.warp_core.fuel_cost", cost).withColor(0xC0C0C0);
        }

        /** The name, with the fuel cost below it, shows while the star is selected, under the mouse, or reached with the keyboard. */
        void renderName(GuiGraphics graphics) {
            boolean keyboardFocus = isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard();
            if (!visible || !isSelected() && !isHovered() && !keyboardFocus) return;
            // Keep the name on the panel: moved sideways near its left and right edges, above the star near the bottom.
            Component fuel = fuelText();
            float halfWidth = Math.max(font.width(getMessage()), fuel == null ? 0 : font.width(fuel)) / 2F + NAME_GAP;
            int textHeight = fuel == null ? font.lineHeight : 2 * font.lineHeight + 1;
            float x = left + (centreX + 0.5F) * pixel;
            x = Math.max(Math.min(x, left + BACKGROUND_WIDTH * pixel - halfWidth), left + halfWidth);
            float y = top + (centreY + 0.5F + CURRENT_SYSTEM_SIZE / 2F) * pixel + NAME_GAP;
            if (y + textHeight > top + BACKGROUND_HEIGHT * pixel) {
                y = top + (centreY + 0.5F - CURRENT_SYSTEM_SIZE / 2F) * pixel - NAME_GAP - textHeight;
            }
            graphics.drawCenteredString(font, getMessage(), Math.round(x), Math.round(y), 0xFFFFFF);
            if (fuel != null) {
                graphics.drawCenteredString(font, fuel, Math.round(x), Math.round(y) + font.lineHeight + 1, 0xFFFFFF);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
