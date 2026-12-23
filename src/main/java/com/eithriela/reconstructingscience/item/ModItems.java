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
    public static final DeferredItem<Item> TITANIUM_INGOT = ITEMS.register("titanium_ingot",
            () -> new Item(new Item.Properties()));
    // Drilled straight out of space ore veins (with Create: Ore Excavation). It has no raw or ore form.
    public static final DeferredItem<Item> METALLIC_HYDROGEN = ITEMS.register("metallic_hydrogen",
            () -> new Item(new Item.Properties()));
    // Metallic Hydrogen after a Pressure Stabilisation Chamber.
    public static final DeferredItem<Item> STABILISED_METALLIC_HYDROGEN = ITEMS.register("stabilised_metallic_hydrogen",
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

    public static final DeferredItem<LinkerItem> LINKER = ITEMS.register("linker",
            () -> new LinkerItem(new Item.Properties().stacksTo(1)));

    public static void register(IEventBus eventBus) {
        ITEMS.register(eventBus);
    }
}
