package com.eithriela.reconstructingscience.block.entity;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.ModBlocks;
import com.eithriela.reconstructingscience.block.cable.PowerCableBlockEntity;
import com.eithriela.reconstructingscience.block.control.ControlSeatBlockEntity;
import com.eithriela.reconstructingscience.block.control.ControlTerminalBlockEntity;
import com.eithriela.reconstructingscience.block.holo.HoloprojectorBlockEntity;
import com.eithriela.reconstructingscience.block.monitor.FlatscreenMonitorBlockEntity;
import com.eithriela.reconstructingscience.block.solar.SolarPanelBlockEntity;
import com.eithriela.reconstructingscience.block.stabiliser.MagneticParticleStabiliserBlockEntity;
import com.eithriela.reconstructingscience.block.stabiliser.PressureStabilisationChamberBlockEntity;
import com.eithriela.reconstructingscience.block.warp.WarpCoreBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ReconstructingScience.MODID);

    @SuppressWarnings("DataFlowIssue") // The data fixer type is unused and may be null.
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FlatscreenMonitorBlockEntity>> FLATSCREEN_MONITOR =
            BLOCK_ENTITIES.register("flatscreen_monitor", () -> BlockEntityType.Builder
                    .of(FlatscreenMonitorBlockEntity::new, ModBlocks.FLATSCREEN_MONITOR.get())
                    .build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HoloprojectorBlockEntity>> HOLOPROJECTOR =
            BLOCK_ENTITIES.register("holoprojector", () -> BlockEntityType.Builder
                    .of(HoloprojectorBlockEntity::new, ModBlocks.HOLOPROJECTOR.get())
                    .build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ControlTerminalBlockEntity>> CONTROL_TERMINAL =
            BLOCK_ENTITIES.register("control_terminal", () -> BlockEntityType.Builder
                    .of(ControlTerminalBlockEntity::new, ModBlocks.CONTROL_TERMINAL.get())
                    .build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ControlSeatBlockEntity>> CONTROL_SEAT =
            BLOCK_ENTITIES.register("control_seat", () -> BlockEntityType.Builder
                    .of(ControlSeatBlockEntity::new, ModBlocks.CONTROL_SEAT.get())
                    .build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WarpCoreBlockEntity>> WARP_CORE =
            BLOCK_ENTITIES.register("warp_core", () -> BlockEntityType.Builder
                    .of(WarpCoreBlockEntity::new, ModBlocks.WARP_CORE.get())
                    .build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SolarPanelBlockEntity>> SOLAR_PANEL =
            BLOCK_ENTITIES.register("solar_panel", () -> BlockEntityType.Builder
                    .of(SolarPanelBlockEntity::new, ModBlocks.SOLAR_PANEL.get())
                    .build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PowerCableBlockEntity>> POWER_CABLE =
            BLOCK_ENTITIES.register("power_cable", () -> BlockEntityType.Builder
                    .of(PowerCableBlockEntity::new, ModBlocks.POWER_CABLE.get())
                    .build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PressureStabilisationChamberBlockEntity>> PRESSURE_STABILISATION_CHAMBER =
            BLOCK_ENTITIES.register("pressure_stabilisation_chamber", () -> BlockEntityType.Builder
                    .of(PressureStabilisationChamberBlockEntity::new, ModBlocks.PRESSURE_STABILISATION_CHAMBER.get())
                    .build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MagneticParticleStabiliserBlockEntity>> MAGNETIC_PARTICLE_STABILISER =
            BLOCK_ENTITIES.register("magnetic_particle_stabiliser", () -> BlockEntityType.Builder
                    .of(MagneticParticleStabiliserBlockEntity::new, ModBlocks.MAGNETIC_PARTICLE_STABILISER.get())
                    .build(null));

    public static void register(IEventBus eventBus) {
        BLOCK_ENTITIES.register(eventBus);
    }
}
