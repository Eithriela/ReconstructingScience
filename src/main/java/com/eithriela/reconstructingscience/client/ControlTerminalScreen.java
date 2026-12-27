package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.control.ControlTerminalBlockEntity;
import com.eithriela.reconstructingscience.block.control.ControlTerminalMenu;
import com.eithriela.reconstructingscience.network.TerminalModePayload;
import com.eithriela.reconstructingscience.network.TerminalTurnSpeedPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen;
import dev.ryanhcode.sable.Sable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The Control Terminal's GUI. On the left: what is bound to the terminal, the anti-gravity and pilot mode switches, and
 * pilot mode's roll behaviour and turn speed. On the right: the frequency slots of the thrust channels, and the
 * player's inventory. It fits the smallest screen Minecraft scales its GUI for, 320x240.
 * <p>
 * The panel has the background and border of the star map ({@link WarpCoreScreen}), and the sprites of the buttons, the
 * slider and the slots have the border's colours.
 */
public class ControlTerminalScreen extends AbstractSimiContainerScreen<ControlTerminalMenu> {
    private static final ResourceLocation BUTTON = sprite("button");
    private static final ResourceLocation BUTTON_HIGHLIGHTED = sprite("button_highlighted");
    private static final ResourceLocation SLIDER = sprite("slider");
    private static final ResourceLocation SLIDER_HIGHLIGHTED = sprite("slider_highlighted");
    private static final ResourceLocation SLIDER_HANDLE = sprite("slider_handle");
    private static final ResourceLocation SLIDER_HANDLE_HIGHLIGHTED = sprite("slider_handle_highlighted");
    private static final ResourceLocation SLOT = sprite("slot");

    /** The panel, border included. */
    private static final int WIDTH = 318;
    private static final int HEIGHT = 196;
    /** How far the border reaches out from the background on each side. One of its pixels is one GUI unit. */
    private static final int BORDER_X = 5;
    private static final int BORDER_Y = 6;
    /** The corners of the border texture, with all of its ornaments. Only the bars between them are stretched. */
    private static final int CORNER_WIDTH = 36;
    private static final int CORNER_HEIGHT = 57;

    private static final int MARGIN = 10;
    private static final int TITLE_Y = 12;
    private static final int STATUS_Y = 27;
    private static final int LINE = 11;
    private static final int BUTTONS_Y = 73;
    private static final int BUTTON_WIDTH = 126;
    private static final int BUTTON_HEIGHT = 20;
    private static final int ROW = BUTTON_HEIGHT + 3;
    /** The right column, from the frame of the first inventory slot to the frame of the last. */
    private static final int RIGHT_X = ControlTerminalMenu.INVENTORY_X - 1;
    private static final int RIGHT_WIDTH = 9 * ControlTerminalMenu.SLOT_SIZE;
    private static final int TOOLTIP_WIDTH = 220;
    private static final int TEXT_COLOUR = 0xC4D8EC;
    /** Laid over the slot under the mouse. */
    private static final int SLOT_HIGHLIGHT = 0x60A5CBE4;
    private static final String[] CHANNELS = {"forward", "backward"};
    /** The turn speed slider snaps to steps of this size. */
    private static final double TURN_SPEED_STEP = 0.05;

    /** Null if the client didn't have the terminal when the GUI opened. */
    @Nullable
    private final BlockPos pos;
    private Button antiGravityButton;
    private Button pilotButton;
    private Button rollButton;

    public ControlTerminalScreen(ControlTerminalMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        pos = menu.contentHolder == null ? null : menu.contentHolder.getBlockPos();
        slotColor = SLOT_HIGHLIGHT;
    }

    private static ResourceLocation sprite(String name) {
        return ReconstructingScience.id("control_terminal/" + name);
    }

    @Nullable
    private ControlTerminalBlockEntity terminal() {
        return pos == null ? null : ClientHooks.controlTerminal(pos);
    }

    @Override
    protected void init() {
        setWindowSize(WIDTH, HEIGHT);
        super.init();
        int x = leftPos + MARGIN;
        int y = topPos + BUTTONS_Y;
        antiGravityButton = addRenderableWidget(Button.builder(Component.empty(),
                        b -> toggle(TerminalModePayload.Mode.ANTI_GRAVITY))
                .bounds(x, y, BUTTON_WIDTH, BUTTON_HEIGHT).build(PanelButton::new));
        pilotButton = addRenderableWidget(Button.builder(Component.empty(), b -> toggle(TerminalModePayload.Mode.PILOT))
                .bounds(x, y + ROW, BUTTON_WIDTH, BUTTON_HEIGHT).build(PanelButton::new));
        rollButton = addRenderableWidget(Button.builder(Component.empty(), b -> toggle(TerminalModePayload.Mode.FREE_ROLL))
                .bounds(x, y + 2 * ROW, BUTTON_WIDTH, BUTTON_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable("gui.reconstructingscience.control_terminal.roll.tooltip")))
                .build(PanelButton::new));
        ControlTerminalBlockEntity terminal = terminal();
        double turnSpeed = terminal != null ? terminal.getTurnSpeed() : ControlTerminalBlockEntity.DEFAULT_TURN_SPEED;
        addRenderableWidget(new TurnSpeedSlider(x, y + 3 * ROW, turnSpeed));
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(x, y + 4 * ROW, BUTTON_WIDTH, BUTTON_HEIGHT).build(PanelButton::new));
        updateLabels();
    }

    private void toggle(TerminalModePayload.Mode mode) {
        ControlTerminalBlockEntity terminal = terminal();
        if (terminal == null) return;
        boolean antiGravity = terminal.isAntiGravity();
        boolean pilot = terminal.isPilot();
        boolean freeRoll = terminal.isFreeRoll();
        boolean enabled = switch (mode) {
            case ANTI_GRAVITY -> antiGravity = !antiGravity;
            case PILOT -> pilot = !pilot;
            case FREE_ROLL -> freeRoll = !freeRoll;
        };
        PacketDistributor.sendToServer(new TerminalModePayload(pos, mode, enabled));
        // Show the change at once; the server's block update confirms it.
        terminal.setSettingsClient(antiGravity, pilot, freeRoll, terminal.getTurnSpeed());
        updateLabels();
    }

    private void updateLabels() {
        ControlTerminalBlockEntity terminal = terminal();
        boolean antiGravity = terminal != null && terminal.isAntiGravity();
        boolean pilot = terminal != null && terminal.isPilot();
        boolean freeRoll = terminal != null && terminal.isFreeRoll();
        antiGravityButton.setMessage(CommonComponents.optionNameValue(
                Component.translatable("gui.reconstructingscience.control_terminal.anti_gravity"),
                CommonComponents.optionStatus(antiGravity)));
        pilotButton.setMessage(CommonComponents.optionNameValue(
                Component.translatable("gui.reconstructingscience.control_terminal.pilot"),
                CommonComponents.optionStatus(pilot)));
        rollButton.setMessage(CommonComponents.optionNameValue(
                Component.translatable("gui.reconstructingscience.control_terminal.roll"),
                Component.translatable(freeRoll
                        ? "gui.reconstructingscience.control_terminal.roll.free"
                        : "gui.reconstructingscience.control_terminal.roll.level")));
    }

    /** The server closes the GUI when the player is too far away or the terminal is gone. */
    @Override
    protected void containerTick() {
        super.containerTick();
        if (terminal() == null) {
            onClose();
            return;
        }
        updateLabels();
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        renderPanel(graphics);
        for (Slot slot : menu.slots) {
            graphics.blitSprite(SLOT, leftPos + slot.x - 1, topPos + slot.y - 1,
                    ControlTerminalMenu.SLOT_SIZE, ControlTerminalMenu.SLOT_SIZE);
        }

        graphics.drawCenteredString(font, title, leftPos + WIDTH / 2, topPos + TITLE_Y, 0xFFFFFF);
        int right = leftPos + RIGHT_X;
        for (int channel = 0; channel < CHANNELS.length; channel++) {
            graphics.drawString(font, Component.translatable(channelKey(channel)), right, channelLabelY(channel),
                    TEXT_COLOUR);
        }
        graphics.drawString(font, playerInventoryTitle, right, topPos + ControlTerminalMenu.INVENTORY_Y - 12,
                TEXT_COLOUR);

        ControlTerminalBlockEntity terminal = terminal();
        if (terminal == null) return;
        // In line with the buttons' bevel: their outline is as dark as the background.
        int left = leftPos + MARGIN + 1;
        int y = topPos + STATUS_Y;
        graphics.drawString(font, Component.translatable("gui.reconstructingscience.control_terminal.thrusters",
                terminal.getThrusterCount()), left, y, TEXT_COLOUR);
        graphics.drawString(font, Component.translatable(terminal.hasSeat()
                ? "gui.reconstructingscience.control_terminal.seat_linked"
                : "gui.reconstructingscience.control_terminal.seat_missing"), left, y + LINE, TEXT_COLOUR);
        graphics.drawString(font, Component.translatable(terminal.hasWarpCore()
                ? "gui.reconstructingscience.control_terminal.warp_core_linked"
                : "gui.reconstructingscience.control_terminal.warp_core_missing"), left, y + 2 * LINE, TEXT_COLOUR);
        graphics.drawString(font, Component.translatable("gui.reconstructingscience.control_terminal.weapons",
                terminal.getWeaponCount()), left, y + 3 * LINE, TEXT_COLOUR);
        if (Sable.HELPER.getContaining(terminal.getLevel(), pos) == null) {
            graphics.drawWordWrap(font, Component.translatable("gui.reconstructingscience.control_terminal.no_ship")
                    .withStyle(ChatFormatting.GOLD), right, topPos + BUTTONS_Y, RIGHT_WIDTH, 0xFFFFFF);
        }
    }

    /** The star map's background and border, for a panel of another shape. */
    private void renderPanel(GuiGraphics graphics) {
        // The middle of the background, each of its pixels a whole number of screen pixels wide, so that it stays
        // sharp. What sticks out on the right and at the bottom is less than such a pixel, and the border covers it.
        double guiScale = Minecraft.getInstance().getWindow().getGuiScale();
        double screenWidth = (WIDTH - 2 * BORDER_X) * guiScale;
        double screenHeight = (HEIGHT - 2 * BORDER_Y) * guiScale;
        double size = Math.ceil(Math.max(screenWidth / WarpCoreScreen.BACKGROUND_WIDTH,
                screenHeight / WarpCoreScreen.BACKGROUND_HEIGHT));
        int columns = (int) Math.ceil(screenWidth / size);
        int rows = (int) Math.ceil(screenHeight / size);
        graphics.pose().pushPose();
        graphics.pose().translate(leftPos + BORDER_X, topPos + BORDER_Y, 0);
        graphics.pose().scale((float) (size / guiScale), (float) (size / guiScale), 1);
        graphics.blit(WarpCoreScreen.BACKGROUND, 0, 0, (WarpCoreScreen.BACKGROUND_WIDTH - columns) / 2,
                (WarpCoreScreen.BACKGROUND_HEIGHT - rows) / 2, columns, rows,
                WarpCoreScreen.BACKGROUND_WIDTH, WarpCoreScreen.BACKGROUND_HEIGHT);
        graphics.pose().popPose();

        RenderSystem.enableBlend();
        int[] x = {0, CORNER_WIDTH, WIDTH - CORNER_WIDTH, WIDTH};
        int[] y = {0, CORNER_HEIGHT, HEIGHT - CORNER_HEIGHT, HEIGHT};
        int[] u = {0, CORNER_WIDTH, WarpCoreScreen.BORDER_TEXTURE_WIDTH - CORNER_WIDTH,
                WarpCoreScreen.BORDER_TEXTURE_WIDTH};
        int[] v = {0, CORNER_HEIGHT, WarpCoreScreen.BORDER_TEXTURE_HEIGHT - CORNER_HEIGHT,
                WarpCoreScreen.BORDER_TEXTURE_HEIGHT};
        for (int column = 0; column < 3; column++) {
            for (int row = 0; row < 3; row++) {
                if (column == 1 && row == 1) continue;
                graphics.blit(WarpCoreScreen.BORDER, leftPos + x[column], topPos + y[row],
                        x[column + 1] - x[column], y[row + 1] - y[row], u[column], v[row],
                        u[column + 1] - u[column], v[row + 1] - v[row],
                        WarpCoreScreen.BORDER_TEXTURE_WIDTH, WarpCoreScreen.BORDER_TEXTURE_HEIGHT);
            }
        }
        RenderSystem.disableBlend();
    }

    private static String channelKey(int channel) {
        return "gui.reconstructingscience.control_terminal.channel." + CHANNELS[channel];
    }

    private int channelLabelY(int channel) {
        return topPos + ControlTerminalMenu.CHANNELS_Y + channel * ControlTerminalMenu.CHANNEL_ROW + 4;
    }

    /** Explains a channel at its name, and says which frequency each of its slots is. */
    @Override
    protected void renderTooltip(GuiGraphics graphics, int x, int y) {
        for (int channel = 0; channel < CHANNELS.length; channel++) {
            if (x >= leftPos + RIGHT_X && x < leftPos + ControlTerminalMenu.CHANNELS_X - 1
                    && y >= channelLabelY(channel) - 4 && y < channelLabelY(channel) + 14) {
                graphics.renderTooltip(font, font.split(Component.translatable(channelKey(channel) + ".tooltip"),
                        TOOLTIP_WIDTH), x, y);
                return;
            }
        }
        int slot = hoveredSlot == null ? -1 : hoveredSlot.index - ControlTerminalMenu.PLAYER_SLOTS;
        if (slot < 0 || !menu.getCarried().isEmpty()) {
            super.renderTooltip(graphics, x, y);
            return;
        }
        List<Component> lines = new ArrayList<>();
        if (hoveredSlot.hasItem()) lines.addAll(getTooltipFromContainerItem(hoveredSlot.getItem()));
        // Create's own names for the two slots of a Redstone Link.
        lines.add(Component.translatable(slot % 2 == 0 ? "create.logistics.firstFrequency"
                : "create.logistics.secondFrequency").withStyle(ChatFormatting.GOLD));
        graphics.renderComponentTooltip(font, lines, x, y);
    }

    /** Container screens use drags for their slots and don't pass them on, but the slider needs them. */
    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (isDragging() && getFocused() instanceof TurnSpeedSlider slider) {
            return slider.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    /** A button in the panel's colours. */
    private static class PanelButton extends Button {
        PanelButton(Builder builder) {
            super(builder);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean highlighted = isHoveredOrFocused();
            RenderSystem.enableBlend();
            graphics.blitSprite(highlighted ? BUTTON_HIGHLIGHTED : BUTTON, getX(), getY(), getWidth(), getHeight());
            renderString(graphics, Minecraft.getInstance().font, 0xFF000000 | (highlighted ? 0xFFFFFF : TEXT_COLOUR));
        }
    }

    /**
     * Pilot mode turn speed, a multiplier on the configured turn rate, in steps of 5%. It sends each new step to the
     * server, so the ship responds while the slider is dragged.
     */
    private class TurnSpeedSlider extends AbstractSliderButton {
        private double sent;

        TurnSpeedSlider(int x, int y, double turnSpeed) {
            super(x, y, BUTTON_WIDTH, BUTTON_HEIGHT, Component.empty(), toSliderValue(turnSpeed));
            sent = turnSpeed;
            setTooltip(Tooltip.create(Component.translatable("gui.reconstructingscience.control_terminal.turn_speed.tooltip")));
            updateMessage();
        }

        /** Clicking the slider focuses it too, but only the keyboard needs to see where the focus is. */
        @Override
        protected ResourceLocation getSprite() {
            boolean keyboardFocus = isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard();
            return keyboardFocus ? SLIDER_HIGHLIGHTED : SLIDER;
        }

        @Override
        protected ResourceLocation getHandleSprite() {
            return isHoveredOrFocused() ? SLIDER_HANDLE_HIGHLIGHTED : SLIDER_HANDLE;
        }

        private static double toSliderValue(double turnSpeed) {
            return (turnSpeed - ControlTerminalBlockEntity.MIN_TURN_SPEED)
                    / (ControlTerminalBlockEntity.MAX_TURN_SPEED - ControlTerminalBlockEntity.MIN_TURN_SPEED);
        }

        private double turnSpeed() {
            double speed = ControlTerminalBlockEntity.MIN_TURN_SPEED
                    + value * (ControlTerminalBlockEntity.MAX_TURN_SPEED - ControlTerminalBlockEntity.MIN_TURN_SPEED);
            speed = Math.round(speed / TURN_SPEED_STEP) * TURN_SPEED_STEP;
            return Math.clamp(speed, ControlTerminalBlockEntity.MIN_TURN_SPEED, ControlTerminalBlockEntity.MAX_TURN_SPEED);
        }

        @Override
        protected void updateMessage() {
            setMessage(CommonComponents.optionNameValue(
                    Component.translatable("gui.reconstructingscience.control_terminal.turn_speed"),
                    Component.literal(Math.round(turnSpeed() * 100) + "%")));
        }

        @Override
        protected void applyValue() {
            double speed = turnSpeed();
            if (Math.abs(speed - sent) < TURN_SPEED_STEP / 2) return;
            sent = speed;
            PacketDistributor.sendToServer(new TerminalTurnSpeedPayload(pos, (float) speed));
            ControlTerminalBlockEntity terminal = terminal();
            if (terminal != null) {
                terminal.setSettingsClient(terminal.isAntiGravity(), terminal.isPilot(), terminal.isFreeRoll(), speed);
            }
        }
    }
}
