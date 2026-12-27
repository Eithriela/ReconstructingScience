package com.eithriela.reconstructingscience.block;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.block.control.ControlTerminalMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Menus: GUIs with item slots. */
public class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, ReconstructingScience.MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<ControlTerminalMenu>> CONTROL_TERMINAL =
            MENUS.register("control_terminal", () -> IMenuTypeExtension.create(ControlTerminalMenu::new));

    public static void register(IEventBus eventBus) {
        MENUS.register(eventBus);
    }
}
