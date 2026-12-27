package com.eithriela.reconstructingscience;

import com.eithriela.reconstructingscience.block.ModBlocks;
import com.eithriela.reconstructingscience.block.ModMenus;
import com.eithriela.reconstructingscience.block.cable.PowerCableBlockEntity;
import com.eithriela.reconstructingscience.block.field.SpawnSuppression;
import com.eithriela.reconstructingscience.block.stabiliser.MagneticParticleStabiliserBlockEntity;
import com.eithriela.reconstructingscience.compat.electroenergetics.ElectroEnergeticsCompat;
import com.eithriela.reconstructingscience.computer.StarSystemAPI;
import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.block.holo.HoloprojectorBlockEntity;
import com.eithriela.reconstructingscience.item.PhysicsChestplateItem;
import com.eithriela.reconstructingscience.network.ModNetwork;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import com.eithriela.reconstructingscience.item.LinkerItem;
import com.eithriela.reconstructingscience.item.ModDataComponents;
import com.eithriela.reconstructingscience.item.ModItems;
import com.eithriela.reconstructingscience.planet.ModPlanets;
import com.eithriela.reconstructingscience.sound.ModSounds;
import com.eithriela.reconstructingscience.space.ModSpace;
import com.eithriela.reconstructingscience.weapon.PhotonShots;
import com.eithriela.reconstructingscience.weapon.WeaponBlast;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

// The value here should match an entry in the META-INF/neoforge.mods.toml file
@Mod(ReconstructingScience.MODID)
public class ReconstructingScience {
    public static final String MODID = "reconstructingscience";
    public static final Logger LOGGER = LogUtils.getLogger();

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    public ReconstructingScience(IEventBus modEventBus, ModContainer modContainer) {
        // Register the commonSetup method for modloading
        modEventBus.addListener(this::commonSetup);

        // Register ourselves for server and other game events we are interested in.
        // Note that this is necessary if and only if we want *this* class (ExampleMod) to respond directly to events.
        // Do not add this line if there are no @SubscribeEvent-annotated functions in this class, like onServerStarting() below.
        NeoForge.EVENT_BUS.register(this);
        ModDataComponents.register(modEventBus);
        PhysicsChestplateItem.registerMaterial(modEventBus);
        ModItems.register(modEventBus);
        ModBlocks.register(modEventBus);
        ModBlockEntities.register(modEventBus);
        ModMenus.register(modEventBus);
        ModSounds.register(modEventBus);
        ElectroEnergeticsCompat.register(modEventBus);
        ModSpace.register(modEventBus);
        ModPlanets.register(modEventBus);
        StarSystemAPI.register();
        modEventBus.addListener(this::registerCapabilities);
        modEventBus.addListener(ModNetwork::register);
        NeoForge.EVENT_BUS.addListener(HoloprojectorBlockEntity::onChunkSent);
        NeoForge.EVENT_BUS.addListener(LinkerItem::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(PhotonShots::onLevelTick);
        NeoForge.EVENT_BUS.addListener(PhotonShots::onServerStopped);
        NeoForge.EVENT_BUS.addListener(WeaponBlast::onEntityJoin);
        NeoForge.EVENT_BUS.addListener(SpawnSuppression::onPositionCheck);
        NeoForge.EVENT_BUS.addListener(SpawnSuppression::onFinalizeSpawn);
        NeoForge.EVENT_BUS.addListener(SpawnSuppression::onServerStopped);
        // Register the item to a creative tab
        modEventBus.addListener(this::addCreative);

        // Register our mod's ModConfigSpec so that FML can create and load the config file for us
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
    }

    // Expose the flatscreen monitor, the holo-projector and the Warp Core to CC: Tweaked computers as peripherals, on every side.
    private void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(PeripheralCapability.get(), ModBlockEntities.FLATSCREEN_MONITOR.get(),
                (monitor, side) -> monitor.getPeripheral());
        event.registerBlockEntity(PeripheralCapability.get(), ModBlockEntities.HOLOPROJECTOR.get(),
                (holo, side) -> holo.getPeripheral());
        event.registerBlockEntity(PeripheralCapability.get(), ModBlockEntities.WARP_CORE.get(),
                (core, side) -> core.getPeripheral());
        // The Warp Core takes Stabilised Metallic Hydrogen, also compressed, as fuel on every side.
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.WARP_CORE.get(),
                (core, side) -> core.getItemHandler());
        // The Solar Panel gives out FE on every side.
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.SOLAR_PANEL.get(),
                (panel, side) -> panel.getEnergyStorage());
        // The Power Cable passes FE through its network on every side.
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.POWER_CABLE.get(),
                PowerCableBlockEntity::getEnergyStorage);
        // The Magnetic Particle Stabiliser takes FE on its back (only without Create: Electro Energetics).
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.MAGNETIC_PARTICLE_STABILISER.get(),
                MagneticParticleStabiliserBlockEntity::getEnergyStorage);
        // The Electromagnetic Field Generator takes FE on every side, also with Create: Electro Energetics.
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.ELECTROMAGNETIC_FIELD_GENERATOR.get(),
                (generator, side) -> generator.getEnergyStorage());
        // The Particle Collider: the sections take FE, the interface materials in and results out, on every side.
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.PARTICLE_COLLIDER_SECTION.get(),
                (section, side) -> section.getEnergyStorage());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.PARTICLE_COLLIDER_INTERFACE.get(),
                (collider, side) -> collider.getItemHandler());
        // The Pressure Stabilisation Chamber: the materials of its processes in, products out, on every side.
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.PRESSURE_STABILISATION_CHAMBER.get(),
                (chamber, side) -> chamber.getItemHandler());
        // The weapons take FE and give out the blocks they broke, on every side.
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.MINING_LASER.get(),
                (laser, side) -> laser.getEnergyStorage());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.MINING_LASER.get(),
                (laser, side) -> laser.getItemHandler());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.PHOTON_CANNON.get(),
                (cannon, side) -> cannon.getEnergyStorage());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.PHOTON_CANNON.get(),
                (cannon, side) -> cannon.getItemHandler());
    }

    // Add the example block item to the building blocks tab
    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if(event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) {
            event.accept(ModBlocks.SLAG_BRICKS);
            event.accept(ModBlocks.SLAG_SMALL_BRICKS);
            event.accept(ModBlocks.MAGNESIUM_BRICKS);
            event.accept(ModBlocks.MAGNESIUM_SMALL_BRICKS);
            event.accept(ModBlocks.FLATSCREEN_MONITOR);
            event.accept(ModBlocks.HOLOPROJECTOR);
            event.accept(ModBlocks.CONTROL_TERMINAL);
            event.accept(ModBlocks.CONTROL_SEAT);
            event.accept(ModBlocks.WARP_CORE);
            event.accept(ModBlocks.MINING_LASER);
            event.accept(ModBlocks.PHOTON_CANNON);
            event.accept(ModBlocks.SOLAR_PANEL);
            event.accept(ModBlocks.POWER_CABLE);
            event.accept(ModBlocks.PRESSURE_STABILISATION_CHAMBER);
            event.accept(ModBlocks.MAGNETIC_PARTICLE_STABILISER);
            event.accept(ModBlocks.ELECTROMAGNETIC_FIELD_GENERATOR);
            event.accept(ModBlocks.PARTICLE_COLLIDER_INTERFACE);
            event.accept(ModBlocks.PARTICLE_COLLIDER_SECTION);
            ElectroEnergeticsCompat.addCreative(event);
            event.accept(ModBlocks.SLANTED_WINDOW);
            event.accept(ModBlocks.WIDE_SLANTED_WINDOW);
            event.accept(ModBlocks.WIDE_SLANTED_FRAMELESS_WINDOW);
            event.accept(ModItems.LINKER);
            event.accept(ModBlocks.TITANIUM_ORE);
            event.accept(ModBlocks.RAW_TITANIUM_BLOCK);
            event.accept(ModBlocks.TITANIUM_BLOCK);
            event.accept(ModBlocks.RAW_IRIDIUM_BLOCK);
            event.accept(ModBlocks.IRIDIUM_BLOCK);
            event.accept(ModBlocks.COMPRESSED_STABILISED_METALLIC_HYDROGEN);
            event.accept(ModBlocks.UPGRADE_CASING);
            event.accept(ModItems.RAW_TITANIUM);
            event.accept(ModItems.TITANIUM_NUGGET);
            event.accept(ModItems.TITANIUM_INGOT);
            event.accept(ModItems.RAW_IRIDIUM);
            event.accept(ModItems.CRUSHED_IRIDIUM);
            event.accept(ModItems.IRIDIUM_NUGGET);
            event.accept(ModItems.IRIDIUM_INGOT);
            event.accept(ModItems.METALLIC_HYDROGEN);
            event.accept(ModItems.STABILISED_METALLIC_HYDROGEN);
            event.accept(ModItems.TITANIUM_SHEET);
            event.accept(ModItems.IRIDIUM_SHEET);
            event.accept(ModItems.SOLAR_SAIL_FRAME);
            event.accept(ModItems.PHOTOVOLTAIC_CELL);
            event.accept(ModItems.ELECTROMAGNETIC_CORE);
            event.accept(ModItems.FLIGHT_DATA_PROCESSING_UNIT);
            event.accept(ModItems.SOLAR_SAIL);
            event.accept(ModItems.ILIRIUM_ALLOY_INGOT);
            event.accept(ModItems.ILIRIUM_ALLOY_NUGGET);
            event.accept(ModItems.ILIRIUM_ALLOY_SHEET);
            event.accept(ModItems.ILIRIUM_ALLOY_ROD);
            event.accept(ModItems.AEROSPACE_GRADE_PLATING);
            event.accept(ModItems.THERMIONIC_VALVE);
            event.accept(ModItems.SUPERCONDUCTOR_CHIP);
            event.accept(ModItems.PHOSPHOPHYLLITE_CRYSTAL);
            event.accept(ModItems.SUBSTRATE_PRECURSOR);
            event.accept(ModItems.SUBSTRATE);
            event.accept(ModItems.HELIUM_3);
            event.accept(ModItems.COMPOSITE_CRYSTAL_LATTICE);
            event.accept(ModItems.ANTIMATTER);
            event.accept(ModItems.HIGGS_BOSON);
            event.accept(ModItems.QUANTUM_CHIP);
            event.accept(ModItems.PHYSICS_CRYSTAL);
            event.accept(ModItems.PHYSICS_CHESTPLATE);
            event.accept(ModItems.FUEL_TANK_UPGRADE);
//            event.accept(ModItems.ELECTROMAGNETIC_TURBINE);
//            event.accept(ModItems.ELECTROMAGNETIC_CRYSTAL);
//            event.accept(ModItems.MAGNESIUM_OXIDE);
//            event.accept(ModItems.TURBINE_ROTOR);
//            event.accept(ModItems.MATTER_PARTICLE_CONTAINER);
//            event.accept(ModItems.ANTIMATTER_PARTICLE_CONTAINER);
        }
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        LOGGER.info("HELLO from server starting");
    }
}
