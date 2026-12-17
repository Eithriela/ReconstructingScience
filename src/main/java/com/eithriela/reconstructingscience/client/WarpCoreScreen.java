package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.block.warp.WarpCoreBlockEntity;
import com.eithriela.reconstructingscience.control.ThrusterDriver;
import com.eithriela.reconstructingscience.network.WarpCoreSelectPayload;
import com.eithriela.reconstructingscience.space.WarpDrive;
import dev.ryanhcode.sable.Sable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The Warp Core's GUI: the list of star systems. Clicking one makes it the destination. */
public class WarpCoreScreen extends Screen {
    private static final int LIST_WIDTH = 200;
    private static final int ENTRY_HEIGHT = 18;
    private static final int BUTTON_HEIGHT = 20;
    private static final double MAX_DISTANCE = 8;

    private final BlockPos pos;
    private final List<ResourceLocation> systems;
    @Nullable
    private ResourceLocation selected;

    public WarpCoreScreen(BlockPos pos, List<ResourceLocation> systems, @Nullable ResourceLocation selected) {
        super(Component.translatable("block.reconstructingscience.warp_core"));
        this.pos = pos;
        this.systems = List.copyOf(systems);
        this.selected = selected;
    }

    @Override
    protected void init() {
        int top = 48;
        int bottom = height - 56;
        SystemList list = addRenderableWidget(new SystemList(minecraft, width, Math.max(bottom - top, ENTRY_HEIGHT), top));
        for (ResourceLocation system : systems) {
            SystemEntry entry = new SystemEntry(system);
            list.addEntry(entry);
            if (system.equals(selected)) list.setSelected(entry);
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds((width - LIST_WIDTH) / 2, height - 28, LIST_WIDTH, BUTTON_HEIGHT).build());
    }

    private void select(ResourceLocation system) {
        if (system.equals(selected)) return;
        selected = system;
        PacketDistributor.sendToServer(new WarpCoreSelectPayload(pos, system));
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null
                || !(ThrusterDriver.blockEntityAt(mc.level, pos) instanceof WarpCoreBlockEntity)
                || Sable.HELPER.distanceSquaredWithSubLevels(mc.level, mc.player.getEyePosition(),
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > MAX_DISTANCE * MAX_DISTANCE) {
            onClose();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int centre = width / 2;
        graphics.drawCenteredString(font, title, centre, 12, 0xFFFFFF);
        Component destination = selected == null
                ? Component.translatable("gui.reconstructingscience.warp_core.no_destination")
                : Component.translatable("gui.reconstructingscience.warp_core.destination", WarpDrive.systemName(selected));
        graphics.drawCenteredString(font, destination, centre, 28, 0xC0C0C0);
        Component hint = systems.isEmpty()
                ? Component.translatable("gui.reconstructingscience.warp_core.no_systems")
                : Component.translatable("gui.reconstructingscience.warp_core.hint");
        graphics.drawCenteredString(font, hint, centre, height - 46, 0xA0A0A0);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private class SystemList extends ObjectSelectionList<SystemEntry> {
        SystemList(Minecraft minecraft, int width, int height, int y) {
            super(minecraft, width, height, y, ENTRY_HEIGHT);
        }

        @Override
        public int addEntry(SystemEntry entry) {
            return super.addEntry(entry);
        }

        @Override
        public int getRowWidth() {
            return LIST_WIDTH;
        }

        @Override
        public void setSelected(@Nullable SystemEntry entry) {
            super.setSelected(entry);
            if (entry != null) select(entry.system);
        }
    }

    private class SystemEntry extends ObjectSelectionList.Entry<SystemEntry> {
        private final ResourceLocation system;
        private final Component name;

        SystemEntry(ResourceLocation system) {
            this.system = system;
            Minecraft mc = Minecraft.getInstance();
            Component systemName = WarpDrive.systemName(system);
            // Mark the system the player is in, which a warp cannot go to.
            boolean here = mc.level != null && mc.level.dimension().location().equals(system);
            this.name = here ? Component.translatable("gui.reconstructingscience.warp_core.current", systemName) : systemName;
        }

        @Override
        public Component getNarration() {
            return Component.translatable("narrator.select", name);
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX,
                           int mouseY, boolean hovering, float partialTick) {
            graphics.drawCenteredString(font, name, left + width / 2, top + (height - font.lineHeight) / 2 + 1,
                    system.equals(selected) ? 0xFFFF55 : 0xFFFFFF);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            return true;
        }
    }
}
