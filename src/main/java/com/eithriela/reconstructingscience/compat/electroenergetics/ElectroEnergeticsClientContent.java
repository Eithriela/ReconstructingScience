package com.eithriela.reconstructingscience.compat.electroenergetics;

import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Client-side registration for the Electro Energetics content. Call only when the mod is loaded, on the client. */
public final class ElectroEnergeticsClientContent {
    private ElectroEnergeticsClientContent() {
    }

    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ElectroEnergeticsContent.COLOURED_BULB_ENTITY.get(), ColouredBulbRenderer::new);
    }
}
