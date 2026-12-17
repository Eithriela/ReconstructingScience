package com.eithriela.reconstructingscience.item;

import com.eithriela.reconstructingscience.ReconstructingScience;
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
    public static final DeferredItem<LinkerItem> LINKER = ITEMS.register("linker",
            () -> new LinkerItem(new Item.Properties().stacksTo(1)));

    public static void register(IEventBus eventBus) {
        ITEMS.register(eventBus);
    }
}
