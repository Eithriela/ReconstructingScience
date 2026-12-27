package com.eithriela.reconstructingscience.item;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.simibubi.create.content.processing.sequenced.SequencedAssemblyItem;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ReconstructingScience.MODID);
//    public static final DeferredItem<Item> ELECTROMAGNETIC_TURBINE = ITEMS.register("electromagnetic_turbine",
//            () -> new Item(new Item.Properties()));
//    public static final DeferredItem<Item> ELECTROMAGNETIC_CRYSTAL = ITEMS.register("electromagnetic_crystal",
//            () -> new Item(new Item.Properties()));
//    public static final DeferredItem<Item> MAGNESIUM_OXIDE = ITEMS.register("magnesium_oxide",
//            () -> new Item(new Item.Properties()));
//    public static final DeferredItem<Item> TURBINE_ROTOR = ITEMS.register("turbine_rotor",
//            () -> new Item(new Item.Properties()));
//    public static final DeferredItem<Item> MATTER_PARTICLE_CONTAINER = ITEMS.register("matter_particle_container",
//            () -> new Item(new Item.Properties()));
//    public static final DeferredItem<Item> ANTIMATTER_PARTICLE_CONTAINER = ITEMS.register("antimatter_particle_container",
//            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> RAW_TITANIUM = ITEMS.register("raw_titanium",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> TITANIUM_NUGGET = ITEMS.register("titanium_nugget",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> TITANIUM_INGOT = ITEMS.register("titanium_ingot",
            () -> new Item(new Item.Properties()));
    // Drilled straight out of space ore veins (with Create: Ore Excavation). It has no raw or ore form.
    public static final DeferredItem<Item> METALLIC_HYDROGEN = ITEMS.register("metallic_hydrogen",
            () -> new Item(new Item.Properties()));
    // Metallic Hydrogen after a Pressure Stabilisation Chamber.
    public static final DeferredItem<Item> STABILISED_METALLIC_HYDROGEN = ITEMS.register("stabilised_metallic_hydrogen",
            () -> new Item(new Item.Properties()));

    // Iridium does not generate anywhere: raw iridium is the byproduct of processing Create Propulsion's crushed raw
    // platinum in a Pressure Stabilisation Chamber.
    public static final DeferredItem<Item> RAW_IRIDIUM = ITEMS.register("raw_iridium",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> CRUSHED_IRIDIUM = ITEMS.register("crushed_iridium",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> IRIDIUM_NUGGET = ITEMS.register("iridium_nugget",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> IRIDIUM_INGOT = ITEMS.register("iridium_ingot",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> IRIDIUM_SHEET = ITEMS.register("iridium_sheet",
            () -> new Item(new Item.Properties()));

    // Crafting intermediates, with no use of their own yet. Recipes are in data/reconstructingscience/recipe.
    public static final DeferredItem<Item> TITANIUM_SHEET = ITEMS.register("titanium_sheet",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> SOLAR_SAIL_FRAME = ITEMS.register("solar_sail_frame",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> PHOTOVOLTAIC_CELL = ITEMS.register("photovoltaic_cell",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> ELECTROMAGNETIC_CORE = ITEMS.register("electromagnetic_core",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> FLIGHT_DATA_PROCESSING_UNIT = ITEMS.register("flight_data_processing_unit",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> SOLAR_SAIL = ITEMS.register("solar_sail",
            () -> new Item(new Item.Properties()));
    // Ilirium alloy: platinum, titanium and iridium.
    public static final DeferredItem<Item> ILIRIUM_ALLOY_INGOT = ITEMS.register("ilirium_alloy_ingot",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> ILIRIUM_ALLOY_NUGGET = ITEMS.register("ilirium_alloy_nugget",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> ILIRIUM_ALLOY_SHEET = ITEMS.register("ilirium_alloy_sheet",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> ILIRIUM_ALLOY_ROD = ITEMS.register("ilirium_alloy_rod",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> AEROSPACE_GRADE_PLATING = ITEMS.register("aerospace_grade_plating",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> THERMIONIC_VALVE = ITEMS.register("thermionic_valve",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> SUPERCONDUCTOR_CHIP = ITEMS.register("superconductor_chip",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> PHOSPHOPHYLLITE_CRYSTAL = ITEMS.register("phosphophyllite_crystal",
            () -> new Item(new Item.Properties()));
    // A Pressure Stabilisation Chamber turns the precursor into the substrate.
    public static final DeferredItem<Item> SUBSTRATE_PRECURSOR = ITEMS.register("substrate_precursor",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> SUBSTRATE = ITEMS.register("substrate",
            () -> new Item(new Item.Properties()));
    // Made in the Particle Collider (ParticleColliderInterfaceBlockEntity).
    public static final DeferredItem<Item> HELIUM_3 = ITEMS.register("helium_3",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> COMPOSITE_CRYSTAL_LATTICE = ITEMS.register("composite_crystal_lattice",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> ANTIMATTER = ITEMS.register("antimatter",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> HIGGS_BOSON = ITEMS.register("higgs_boson",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> QUANTUM_CHIP = ITEMS.register("quantum_chip",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> PHYSICS_CRYSTAL = ITEMS.register("physics_crystal",
            () -> new Item(new Item.Properties()));
    // Lets its wearer fly as in creative mode.
    public static final DeferredItem<PhysicsChestplateItem> PHYSICS_CHESTPLATE = ITEMS.register("physics_chestplate",
            () -> new PhysicsChestplateItem(new Item.Properties().stacksTo(1).fireResistant()));
    // Right-clicking a Warp Core with it raises the core's fuel capacity by one.
    public static final DeferredItem<FuelTankUpgradeItem> FUEL_TANK_UPGRADE = ITEMS.register("fuel_tank_upgrade",
            () -> new FuelTankUpgradeItem(new Item.Properties()));
    // The transitional items of the Create sequenced assemblies above (shown with an assembly progress bar).
    public static final DeferredItem<SequencedAssemblyItem> UNFINISHED_FLIGHT_DATA_PROCESSING_UNIT =
            ITEMS.register("unfinished_flight_data_processing_unit",
                    () -> new SequencedAssemblyItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<SequencedAssemblyItem> UNFINISHED_SOLAR_SAIL = ITEMS.register("unfinished_solar_sail",
            () -> new SequencedAssemblyItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<SequencedAssemblyItem> UNFINISHED_UPGRADE_CASING = ITEMS.register("unfinished_upgrade_casing",
            () -> new SequencedAssemblyItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<SequencedAssemblyItem> UNFINISHED_THERMIONIC_VALVE =
            ITEMS.register("unfinished_thermionic_valve",
                    () -> new SequencedAssemblyItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<SequencedAssemblyItem> UNFINISHED_SUPERCONDUCTOR_CHIP =
            ITEMS.register("unfinished_superconductor_chip",
                    () -> new SequencedAssemblyItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<SequencedAssemblyItem> UNFINISHED_QUANTUM_CHIP =
            ITEMS.register("unfinished_quantum_chip",
                    () -> new SequencedAssemblyItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<LinkerItem> LINKER = ITEMS.register("linker",
            () -> new LinkerItem(new Item.Properties().stacksTo(1)));

    public static void register(IEventBus eventBus) {
        ITEMS.register(eventBus);
    }
}
