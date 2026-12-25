package com.eithriela.reconstructingscience.block.entity;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.ModBlocks;
import com.eithriela.reconstructingscience.block.cable.PowerCableBlockEntity;
import com.eithriela.reconstructingscience.block.collider.ParticleColliderInterfaceBlockEntity;
import com.eithriela.reconstructingscience.block.collider.ParticleColliderSectionBlockEntity;
import com.eithriela.reconstructingscience.block.control.ControlSeatBlockEntity;
import com.eithriela.reconstructingscience.block.control.ControlTerminalBlockEntity;
import com.eithriela.reconstructingscience.block.field.FieldGeneratorBlockEntity;
import com.eithriela.reconstructingscience.block.holo.HoloprojectorBlockEntity;
import com.eithriela.reconstructingscience.block.monitor.FlatscreenMonitorBlockEntity;
import com.eithriela.reconstructingscience.block.solar.SolarPanelBlockEntity;
import com.eithriela.reconstructingscience.block.stabiliser.MagneticParticleStabiliserBlockEntity;
import com.eithriela.reconstructingscience.block.stabiliser.PressureStabilisationChamberBlockEntity;
import com.eithriela.reconstructingscience.block.warp.WarpCoreBlockEntity;
import com.eithriela.reconstructingscience.block.weapon.MiningLaserBlockEntity;
import com.eithriela.reconstructingscience.block.weapon.PhotonCannonBlockEntity;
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

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FieldGeneratorBlockEntity>> ELECTROMAGNETIC_FIELD_GENERATOR =
            BLOCK_ENTITIES.register("electromagnetic_field_generator", () -> BlockEntityType.Builder
                    .of(FieldGeneratorBlockEntity::new, ModBlocks.ELECTROMAGNETIC_FIELD_GENERATOR.get())
                    .build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ParticleColliderInterfaceBlockEntity>> PARTICLE_COLLIDER_INTERFACE =
            BLOCK_ENTITIES.register("particle_collider_interface", () -> BlockEntityType.Builder
                    .of(ParticleColliderInterfaceBlockEntity::new, ModBlocks.PARTICLE_COLLIDER_INTERFACE.get())
                    .build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ParticleColliderSectionBlockEntity>> PARTICLE_COLLIDER_SECTION =
            BLOCK_ENTITIES.register("particle_collider_section", () -> BlockEntityType.Builder
                    .of(ParticleColliderSectionBlockEntity::new, ModBlocks.PARTICLE_COLLIDER_SECTION.get())
                    .build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MiningLaserBlockEntity>> MINING_LASER =
            BLOCK_ENTITIES.register("mining_laser", () -> BlockEntityType.Builder
                    .of(MiningLaserBlockEntity::new, ModBlocks.MINING_LASER.get())
                    .build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PhotonCannonBlockEntity>> PHOTON_CANNON =
            BLOCK_ENTITIES.register("photon_cannon", () -> BlockEntityType.Builder
                    .of(PhotonCannonBlockEntity::new, ModBlocks.PHOTON_CANNON.get())
                    .build(null));

    public static void register(IEventBus eventBus) {
        BLOCK_ENTITIES.register(eventBus);
    }
}
