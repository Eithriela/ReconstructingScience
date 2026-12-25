package com.eithriela.reconstructingscience.compat.electroenergetics;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.collider.ParticleColliderSectionBlock;
import com.eithriela.reconstructingscience.block.field.FieldGeneratorBlock;
import com.eithriela.reconstructingscience.block.stabiliser.MagneticParticleStabiliserBlock;
import com.george_vi.electroenergetics.CEERegistries;
import com.george_vi.electroenergetics.client.ElectricStatsTooltipModifier;
import com.george_vi.electroenergetics.config.CEEConfigs;
import com.george_vi.electroenergetics.content.bulb.BulbDevice;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.simibubi.create.foundation.item.TooltipModifier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything that uses Create: Electro Energetics' classes. Loaded only through {@link ElectroEnergeticsCompat} when
 * the mod is present.
 */
final class ElectroEnergeticsContent {
    private static final DeferredRegister<SimulatedDeviceType<?>> DEVICES =
            DeferredRegister.create(CEERegistries.SIMULATED_DEVICE_TYPE, ReconstructingScience.MODID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ReconstructingScience.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ReconstructingScience.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ReconstructingScience.MODID);

    static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<StabiliserDevice>> STABILISER =
            DEVICES.register("magnetic_particle_stabiliser", () -> new SimulatedDeviceType<>(
                    ResourceLocation.fromNamespaceAndPath(ReconstructingScience.MODID, "magnetic_particle_stabiliser"),
                    (type, level, pos, devices) -> new StabiliserDevice(level, pos, devices, type)));

    static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<FieldGeneratorDevice>> FIELD_GENERATOR =
            DEVICES.register("electromagnetic_field_generator", () -> new SimulatedDeviceType<>(
                    ResourceLocation.fromNamespaceAndPath(ReconstructingScience.MODID, "electromagnetic_field_generator"),
                    (type, level, pos, devices) -> new FieldGeneratorDevice(level, pos, devices, type)));

    static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<ColliderSectionDevice>> COLLIDER_SECTION =
            DEVICES.register("particle_collider_section", () -> new SimulatedDeviceType<>(
                    ResourceLocation.fromNamespaceAndPath(ReconstructingScience.MODID, "particle_collider_section"),
                    (type, level, pos, devices) -> new ColliderSectionDevice(level, pos, devices, type)));

    // The coloured bulbs: copies of Electro Energetics' Bulb, one per dye colour (white_bulb, orange_bulb, ...).
    static final DeferredHolder<SimulatedDeviceType<?>, SimulatedDeviceType<BulbDevice>> COLOURED_BULB_DEVICE =
            DEVICES.register("coloured_bulb", () -> new SimulatedDeviceType<>(
                    ResourceLocation.fromNamespaceAndPath(ReconstructingScience.MODID, "coloured_bulb"),
                    (type, level, pos, devices) -> new ColouredBulbDevice(level, pos, devices, type)));

    static final List<DeferredBlock<ColouredBulbBlock>> COLOURED_BULBS = new ArrayList<>();
    private static final List<DeferredItem<BlockItem>> COLOURED_BULB_ITEMS = new ArrayList<>();

    static {
        for (DyeColor colour : DyeColor.values()) {
            // Electro Energetics' bulb properties: a copy of andesite, with white terracotta's map colour.
            DeferredBlock<ColouredBulbBlock> block = BLOCKS.register(colour.getName() + "_bulb",
                    () -> new ColouredBulbBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.ANDESITE)
                            .mapColor(MapColor.TERRACOTTA_WHITE)));
            COLOURED_BULBS.add(block);
            COLOURED_BULB_ITEMS.add(ITEMS.registerSimpleBlockItem(block));
        }
    }

    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ColouredBulbBlockEntity>> COLOURED_BULB_ENTITY =
            BLOCK_ENTITIES.register("coloured_bulb", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new ColouredBulbBlockEntity(ElectroEnergeticsContent.COLOURED_BULB_ENTITY.get(),
                            pos, state),
                    COLOURED_BULBS.stream().map(DeferredBlock::get).toArray(Block[]::new)).build(null));

    private ElectroEnergeticsContent() {
    }

    static void register(IEventBus modEventBus) {
        DEVICES.register(modEventBus);
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        modEventBus.addListener(ElectroEnergeticsContent::commonSetup);
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        // The resistance and voltage lines Electro Energetics adds to its own Bulb's tooltip.
        event.enqueueWork(() -> {
            for (DeferredItem<BlockItem> holder : COLOURED_BULB_ITEMS) {
                Item item = holder.get();
                ElectricStatsTooltipModifier.ALL_ENTRIES.register(item, new ElectricStatsTooltipModifier.ElectricStatSet()
                        .addResistance(CEEConfigs.server().resistanceValues.bulbResistance::get)
                        .addVoltage(() -> 300));
                TooltipModifier.REGISTRY.register(item, new ElectricStatsTooltipModifier(item));
            }
        });
    }

    static void addCreative(BuildCreativeModeTabContentsEvent event) {
        COLOURED_BULB_ITEMS.forEach(event::accept);
    }

    static MagneticParticleStabiliserBlock createStabiliser(BlockBehaviour.Properties properties) {
        return new ElectricStabiliserBlock(properties);
    }

    static FieldGeneratorBlock createFieldGenerator(BlockBehaviour.Properties properties) {
        return new ElectricFieldGeneratorBlock(properties);
    }

    static ParticleColliderSectionBlock createColliderSection(BlockBehaviour.Properties properties) {
        return new ElectricColliderSectionBlock(properties);
    }
}
