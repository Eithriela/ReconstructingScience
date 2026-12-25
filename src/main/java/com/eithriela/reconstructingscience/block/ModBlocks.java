package com.eithriela.reconstructingscience.block;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.cable.PowerCableBlock;
import com.eithriela.reconstructingscience.block.collider.ParticleColliderInterfaceBlock;
import com.eithriela.reconstructingscience.block.collider.ParticleColliderSectionBlock;
import com.eithriela.reconstructingscience.block.control.ControlSeatBlock;
import com.eithriela.reconstructingscience.block.control.ControlTerminalBlock;
import com.eithriela.reconstructingscience.block.field.FieldGeneratorBlock;
import com.eithriela.reconstructingscience.block.holo.HoloprojectorBlock;
import com.eithriela.reconstructingscience.block.monitor.FlatscreenMonitorBlock;
import com.eithriela.reconstructingscience.block.solar.SolarPanelBlock;
import com.eithriela.reconstructingscience.block.stabiliser.MagneticParticleStabiliserBlock;
import com.eithriela.reconstructingscience.block.stabiliser.PressureStabilisationChamberBlock;
import com.eithriela.reconstructingscience.compat.electroenergetics.ElectroEnergeticsCompat;
import com.eithriela.reconstructingscience.block.warp.WarpCoreBlock;
import com.eithriela.reconstructingscience.block.weapon.MiningLaserBlock;
import com.eithriela.reconstructingscience.block.weapon.PhotonCannonBlock;
import com.eithriela.reconstructingscience.block.window.SlantedWindowBlock;
import com.eithriela.reconstructingscience.item.ModItems;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;

import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ReconstructingScience.MODID);
    public static final DeferredBlock<Block> SLAG_BRICKS = registerBlock("slag_bricks",
            () -> new Block(BlockBehaviour.Properties.of()
                    .strength(4f).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE_BRICKS)));

    public static final DeferredBlock<Block> SLAG_SMALL_BRICKS = registerBlock("slag_small_bricks",
            () -> new Block(BlockBehaviour.Properties.of()
                    .strength(4f).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE_BRICKS)));
    public static final DeferredBlock<Block> MAGNESIUM_BRICKS = registerBlock("magnesium_bricks",
            () -> new Block(BlockBehaviour.Properties.of()
                    .strength(4f).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE_BRICKS)));

    public static final DeferredBlock<Block> MAGNESIUM_SMALL_BRICKS = registerBlock("magnesium_small_bricks",
            () -> new Block(BlockBehaviour.Properties.of()
                    .strength(4f).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE_BRICKS)));

    // Generates only in blackstone asteroids (space/asteroid). Titanium also comes from space ore veins (with Create:
    // Ore Excavation).
    public static final DeferredBlock<Block> TITANIUM_ORE = registerBlock("titanium_ore",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE).instrument(NoteBlockInstrument.BASEDRUM)
                    .strength(3f).requiresCorrectToolForDrops().sound(SoundType.STONE)));

    public static final DeferredBlock<Block> TITANIUM_BLOCK = registerBlock("titanium_block",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).instrument(NoteBlockInstrument.IRON_XYLOPHONE)
                    .strength(5f, 6f).requiresCorrectToolForDrops().sound(SoundType.METAL)));

    public static final DeferredBlock<Block> RAW_TITANIUM_BLOCK = registerBlock("raw_titanium_block",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.ICE).instrument(NoteBlockInstrument.BASEDRUM)
                    .strength(5f, 6f).requiresCorrectToolForDrops().sound(SoundType.STONE)));

    // Storage blocks. Iridium has no ore block: it does not generate anywhere (see ModItems.RAW_IRIDIUM).
    public static final DeferredBlock<Block> IRIDIUM_BLOCK = registerBlock("iridium_block",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).instrument(NoteBlockInstrument.IRON_XYLOPHONE)
                    .strength(5f, 6f).requiresCorrectToolForDrops().sound(SoundType.METAL)));

    public static final DeferredBlock<Block> RAW_IRIDIUM_BLOCK = registerBlock("raw_iridium_block",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).instrument(NoteBlockInstrument.BASEDRUM)
                    .strength(5f, 6f).requiresCorrectToolForDrops().sound(SoundType.STONE)));

    // Nine Stabilised Metallic Hydrogen, pressed in a Basin.
    public static final DeferredBlock<Block> COMPRESSED_STABILISED_METALLIC_HYDROGEN =
            registerBlock("compressed_stabilised_metallic_hydrogen", () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.DIAMOND).instrument(NoteBlockInstrument.IRON_XYLOPHONE)
                    .strength(5f, 6f).requiresCorrectToolForDrops().sound(SoundType.METAL)));

    // The middle of the Fuel Tank Upgrade's recipe.
    public static final DeferredBlock<Block> UPGRADE_CASING = registerBlock("upgrade_casing",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).instrument(NoteBlockInstrument.IRON_XYLOPHONE)
                    .strength(5f, 6f).requiresCorrectToolForDrops().sound(SoundType.METAL)));

    public static final DeferredBlock<FlatscreenMonitorBlock> FLATSCREEN_MONITOR = registerBlock("flatscreen_monitor",
            () -> new FlatscreenMonitorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY).strength(2f).sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<HoloprojectorBlock> HOLOPROJECTOR = registerBlock("holoprojector",
            () -> new HoloprojectorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(2f).sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<ControlTerminalBlock> CONTROL_TERMINAL = registerBlock("control_terminal",
            () -> new ControlTerminalBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(2f).sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<ControlSeatBlock> CONTROL_SEAT = registerBlock("control_seat",
            () -> new ControlSeatBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY).strength(1.5f).sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<WarpCoreBlock> WARP_CORE = registerBlock("warp_core",
            () -> new WarpCoreBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(3f).sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<SolarPanelBlock> SOLAR_PANEL = registerBlock("solar_panel",
            () -> new SolarPanelBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLUE).strength(2f).sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<PowerCableBlock> POWER_CABLE = registerBlock("power_cable",
            () -> new PowerCableBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY).strength(0.5f).sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<PressureStabilisationChamberBlock> PRESSURE_STABILISATION_CHAMBER =
            registerBlock("pressure_stabilisation_chamber", () -> new PressureStabilisationChamberBlock(
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3f)
                            .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()));

    // Wired with Create: Electro Energetics, FE-powered without it (see ElectroEnergeticsCompat).
    public static final DeferredBlock<MagneticParticleStabiliserBlock> MAGNETIC_PARTICLE_STABILISER =
            registerBlock("magnetic_particle_stabiliser", () -> ElectroEnergeticsCompat.createStabiliser(
                    BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE).strength(3f)
                            .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()));

    // Takes FE, and with Create: Electro Energetics also voltage (see ElectroEnergeticsCompat).
    public static final DeferredBlock<FieldGeneratorBlock> ELECTROMAGNETIC_FIELD_GENERATOR =
            registerBlock("electromagnetic_field_generator", () -> ElectroEnergeticsCompat.createFieldGenerator(
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3f)
                            .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<ParticleColliderInterfaceBlock> PARTICLE_COLLIDER_INTERFACE =
            registerBlock("particle_collider_interface", () -> new ParticleColliderInterfaceBlock(
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3f)
                            .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()));

    // Takes FE, and with Create: Electro Energetics also voltage (see ElectroEnergeticsCompat).
    public static final DeferredBlock<ParticleColliderSectionBlock> PARTICLE_COLLIDER_SECTION =
            registerBlock("particle_collider_section", () -> ElectroEnergeticsCompat.createColliderSection(
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3f)
                            .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()));

    // The weapons have a high blast resistance, so that they survive their own explosions.
    public static final DeferredBlock<MiningLaserBlock> MINING_LASER = registerBlock("mining_laser",
            () -> new MiningLaserBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(5f, 1200f).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL).noOcclusion()
                    .lightLevel(state -> state.getValue(MiningLaserBlock.ACTIVE) ? 7 : 0)));

    public static final DeferredBlock<PhotonCannonBlock> PHOTON_CANNON = registerBlock("photon_cannon",
            () -> new PhotonCannonBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(5f, 1200f).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<SlantedWindowBlock> SLANTED_WINDOW = registerBlock("slanted_window",
            () -> new SlantedWindowBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(2f).sound(SoundType.GLASS).noOcclusion()
                    .isValidSpawn((state, level, pos, type) -> false)
                    .isRedstoneConductor((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)
                    .isViewBlocking((state, level, pos) -> false)));

    // Same block as the Slanted Window; only its model is two blocks wide (it reaches into the cell on the
    // placer's right). The hitbox stays inside the block's own cell.
    public static final DeferredBlock<SlantedWindowBlock> WIDE_SLANTED_WINDOW = registerBlock("wide_slanted_window",
            () -> new SlantedWindowBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(2f).sound(SoundType.GLASS).noOcclusion()
                    .isValidSpawn((state, level, pos, type) -> false)
                    .isRedstoneConductor((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)
                    .isViewBlocking((state, level, pos) -> false)));

    // A frameless variant of the Wide Slanted Window (model: wide-slanted-frameless-window.json). Same block class.
    public static final DeferredBlock<SlantedWindowBlock> WIDE_SLANTED_FRAMELESS_WINDOW =
            registerBlock("wide_slanted_frameless_window",
            () -> new SlantedWindowBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(2f).sound(SoundType.GLASS).noOcclusion()
                    .isValidSpawn((state, level, pos, type) -> false)
                    .isRedstoneConductor((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)
                    .isViewBlocking((state, level, pos) -> false)));

    private static <T extends Block> DeferredBlock<T> registerBlock(String name, Supplier<T> block) {
        DeferredBlock<T> toReturn = BLOCKS.register(name, block);
        registerBlockItem(name, toReturn);
        return toReturn;
    }
    private static <T extends Block> void registerBlockItem(String name, DeferredBlock<T> block) {
        ModItems.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }
    public static void register(IEventBus eventBus) {
        BLOCKS.register(eventBus);
    }
}
