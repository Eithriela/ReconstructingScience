package com.eithriela.reconstructingscience.item;

import com.eithriela.reconstructingscience.ReconstructingScience;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.Map;

/**
 * The Physics Chestplate: as protective as a netherite one, and its wearer can fly as in creative mode, through
 * NeoForge's creative flight attribute. It has no durability, so it cannot break in mid-air.
 */
public class PhysicsChestplateItem extends ArmorItem {
    private static final DeferredRegister<ArmorMaterial> MATERIALS =
            DeferredRegister.create(Registries.ARMOR_MATERIAL, ReconstructingScience.MODID);

    /** Netherite's values. The worn texture is {@code textures/models/armor/physics_layer_1.png}. */
    private static final DeferredHolder<ArmorMaterial, ArmorMaterial> MATERIAL = MATERIALS.register("physics",
            () -> new ArmorMaterial(Map.of(Type.CHESTPLATE, 8), 15, SoundEvents.ARMOR_EQUIP_NETHERITE,
                    () -> Ingredient.of(ModItems.PHYSICS_CRYSTAL.get()),
                    List.of(new ArmorMaterial.Layer(ReconstructingScience.id("physics"))), 3.0f, 0.1f));

    private static final AttributeModifier FLIGHT = new AttributeModifier(
            ReconstructingScience.id("physics_chestplate_flight"), 1, AttributeModifier.Operation.ADD_VALUE);

    public PhysicsChestplateItem(Properties properties) {
        super(MATERIAL, Type.CHESTPLATE, properties);
    }

    @Override
    public ItemAttributeModifiers getDefaultAttributeModifiers() {
        return super.getDefaultAttributeModifiers()
                .withModifierAdded(NeoForgeMod.CREATIVE_FLIGHT, FLIGHT, EquipmentSlotGroup.CHEST);
    }

    /** Vanilla lets only items with durability into the enchanting table. */
    @Override
    public boolean isEnchantable(ItemStack stack) {
        return stack.getMaxStackSize() == 1;
    }

    public static void registerMaterial(IEventBus eventBus) {
        MATERIALS.register(eventBus);
    }
}
