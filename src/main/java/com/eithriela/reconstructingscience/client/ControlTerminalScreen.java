package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.block.control.ControlTerminalBlockEntity;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import com.eithriela.reconstructingscience.network.TerminalModePayload;
import com.eithriela.reconstructingscience.network.TerminalTurnSpeedPayload;
import dev.ryanhcode.sable.Sable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * The Control Terminal's GUI: the anti-gravity and pilot mode switches, pilot mode's roll behaviour and turn speed,
 * and what is bound to the terminal.
 */
public class ControlTerminalScreen extends Screen {
    private static final int BUTTON_WIDTH = 180;
    private static final int BUTTON_HEIGHT = 20;
    private static final int ROW = BUTTON_HEIGHT + 4;
    private static final double MAX_DISTANCE = 8;
    /** The turn speed slider snaps to steps of this size. */
    private static final double TURN_SPEED_STEP = 0.05;

    private final BlockPos pos;
    private Button antiGravityButton;
    private Button pilotButton;
    private Button rollButton;

    public ControlTerminalScreen(BlockPos pos) {
        super(Component.translatable("block.reconstructingscience.control_terminal"));
        this.pos = pos;
    }

    @Nullable
    private ControlTerminalBlockEntity terminal() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? null
                : ThrusterDriver.blockEntityAt(mc.level, pos) instanceof ControlTerminalBlockEntity terminal ? terminal : null;
    }

    private int buttonsTop() {
        return height / 2 - 30;
    }

    @Override
    protected void init() {
        int x = (width - BUTTON_WIDTH) / 2;
        int y = buttonsTop();
        antiGravityButton = addRenderableWidget(Button.builder(Component.empty(),
                        b -> toggle(TerminalModePayload.Mode.ANTI_GRAVITY))
                .bounds(x, y, BUTTON_WIDTH, BUTTON_HEIGHT).build());
        pilotButton = addRenderableWidget(Button.builder(Component.empty(), b -> toggle(TerminalModePayload.Mode.PILOT))
                .bounds(x, y + ROW, BUTTON_WIDTH, BUTTON_HEIGHT).build());
        rollButton = addRenderableWidget(Button.builder(Component.empty(), b -> toggle(TerminalModePayload.Mode.FREE_ROLL))
                .bounds(x, y + 2 * ROW, BUTTON_WIDTH, BUTTON_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable("gui.reconstructingscience.control_terminal.roll.tooltip")))
                .build());
        ControlTerminalBlockEntity terminal = terminal();
        double turnSpeed = terminal != null ? terminal.getTurnSpeed() : ControlTerminalBlockEntity.DEFAULT_TURN_SPEED;
        addRenderableWidget(new TurnSpeedSlider(x, y + 3 * ROW, turnSpeed));
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(x, y + 4 * ROW + 12, BUTTON_WIDTH, BUTTON_HEIGHT).build());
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

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        ControlTerminalBlockEntity terminal = terminal();
        if (terminal == null || mc.player == null || Sable.HELPER.distanceSquaredWithSubLevels(mc.level,
                mc.player.getEyePosition(), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)
                > MAX_DISTANCE * MAX_DISTANCE) {
            onClose();
            return;
        }
        updateLabels();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int centre = width / 2;
        int top = buttonsTop() - 72;
        graphics.drawCenteredString(font, title, centre, top, 0xFFFFFF);

        ControlTerminalBlockEntity terminal = terminal();
        if (terminal == null) return;
        Minecraft mc = Minecraft.getInstance();
        boolean onShip = mc.level != null && Sable.HELPER.getContaining(mc.level, pos) != null;
        graphics.drawCenteredString(font, Component.translatable("gui.reconstructingscience.control_terminal.thrusters",
                terminal.getThrusterCount()), centre, top + 16, 0xC0C0C0);
        graphics.drawCenteredString(font, Component.translatable(terminal.hasSeat()
                ? "gui.reconstructingscience.control_terminal.seat_linked"
                : "gui.reconstructingscience.control_terminal.seat_missing"), centre, top + 26, 0xC0C0C0);
        graphics.drawCenteredString(font, Component.translatable(terminal.hasWarpCore()
                ? "gui.reconstructingscience.control_terminal.warp_core_linked"
                : "gui.reconstructingscience.control_terminal.warp_core_missing"), centre, top + 36, 0xC0C0C0);
        graphics.drawCenteredString(font, Component.translatable("gui.reconstructingscience.control_terminal.weapons",
                terminal.getWeaponCount()), centre, top + 46, 0xC0C0C0);
        if (!onShip) {
            graphics.drawCenteredString(font, Component.translatable("gui.reconstructingscience.control_terminal.no_ship")
                    .withStyle(ChatFormatting.GOLD), centre, top + 56, 0xFFFFFF);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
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
