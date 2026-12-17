package com.eithriela.reconstructingscience;

import com.eithriela.reconstructingscience.block.ModBlocks;
import com.eithriela.reconstructingscience.computer.StarSystemAPI;
import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.block.holo.HoloprojectorBlockEntity;
import com.eithriela.reconstructingscience.network.ModNetwork;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import com.eithriela.reconstructingscience.item.LinkerItem;
import com.eithriela.reconstructingscience.item.ModItems;
import com.eithriela.reconstructingscience.space.ModSpace;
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
        ModItems.register(modEventBus);
        ModBlocks.register(modEventBus);
        ModBlockEntities.register(modEventBus);
        ModSpace.register(modEventBus);
        StarSystemAPI.register();
        modEventBus.addListener(this::registerCapabilities);
        modEventBus.addListener(ModNetwork::register);
        NeoForge.EVENT_BUS.addListener(HoloprojectorBlockEntity::onChunkSent);
        NeoForge.EVENT_BUS.addListener(LinkerItem::onRightClickBlock);
        // Register the item to a creative tab
        modEventBus.addListener(this::addCreative);

        // Register our mod's ModConfigSpec so that FML can create and load the config file for us
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
    }

    // Expose the flatscreen monitor and the holo-projector to CC: Tweaked computers as peripherals, on every side.
    private void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(PeripheralCapability.get(), ModBlockEntities.FLATSCREEN_MONITOR.get(),
                (monitor, side) -> monitor.getPeripheral());
        event.registerBlockEntity(PeripheralCapability.get(), ModBlockEntities.HOLOPROJECTOR.get(),
                (holo, side) -> holo.getPeripheral());
        // The Solar Panel gives out FE on every side.
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.SOLAR_PANEL.get(),
                (panel, side) -> panel.getEnergyStorage());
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
            event.accept(ModBlocks.SOLAR_PANEL);
            event.accept(ModItems.LINKER);
            event.accept(ModBlocks.TITANIUM_ORE);
            event.accept(ModItems.RAW_TITANIUM);
            event.accept(ModItems.TITANIUM_INGOT);
            event.accept(ModItems.METALLIC_HYDROGEN);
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
