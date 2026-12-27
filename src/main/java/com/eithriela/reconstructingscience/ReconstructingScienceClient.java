package com.eithriela.reconstructingscience;

import com.eithriela.reconstructingscience.block.ModMenus;
import com.eithriela.reconstructingscience.block.entity.ModBlockEntities;
import com.eithriela.reconstructingscience.client.ControlTerminalScreen;
import com.eithriela.reconstructingscience.client.FlatscreenMonitorRenderer;
import com.eithriela.reconstructingscience.client.HoloTouchHandler;
import com.eithriela.reconstructingscience.client.HoloprojectorRenderer;
import com.eithriela.reconstructingscience.compat.electroenergetics.ElectroEnergeticsClientContent;
import com.eithriela.reconstructingscience.compat.electroenergetics.ElectroEnergeticsCompat;
import net.neoforged.neoforge.client.event.InputEvent;
import com.eithriela.reconstructingscience.client.PilotClient;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import com.eithriela.reconstructingscience.client.CrossingHold;
import com.eithriela.reconstructingscience.client.PlanetSky;
import com.eithriela.reconstructingscience.client.HyperspaceClient;
import com.eithriela.reconstructingscience.client.SeamlessTransitionScreen;
import com.eithriela.reconstructingscience.client.ShaderPipelines;
import com.eithriela.reconstructingscience.mixin.ReceivingLevelScreenAccessor;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import com.eithriela.reconstructingscience.client.SpaceDimensionEffects;
import com.eithriela.reconstructingscience.client.weapon.WeaponEffects;
import com.eithriela.reconstructingscience.client.sky.CelestialShaderData;
import com.eithriela.reconstructingscience.client.sky.PlanetTextureAtlas;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import com.eithriela.reconstructingscience.space.ModSpace;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionTransitionScreenEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

// This class will not load on dedicated servers. Accessing client side code from here is safe.
@Mod(value = ReconstructingScience.MODID, dist = Dist.CLIENT)
// You can use EventBusSubscriber to automatically register all static methods in the class annotated with @SubscribeEvent
@EventBusSubscriber(modid = ReconstructingScience.MODID, value = Dist.CLIENT)
public class ReconstructingScienceClient {
    public ReconstructingScienceClient(ModContainer container) {
        // Allows NeoForge to create a config screen for this mod's configs.
        // The config screen is accessed by going to the Mods screen > clicking on your mod > clicking on config.
        // Do not forget to add translations for your config options to the en_us.json file.
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    @SubscribeEvent
    static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.FLATSCREEN_MONITOR.get(), FlatscreenMonitorRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.HOLOPROJECTOR.get(), HoloprojectorRenderer::new);
        if (ElectroEnergeticsCompat.isLoaded()) ElectroEnergeticsClientContent.registerRenderers(event);
    }

    @SubscribeEvent
    static void registerMenuScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.CONTROL_TERMINAL.get(), ControlTerminalScreen::new);
    }

    /** Right-clicking a hologram touches it. Left-clicking as the pilot of an armed ship fires its weapons. */
    @SubscribeEvent
    static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        PilotClient.onInteraction(event);
        HoloTouchHandler.onInteraction(event);
    }

    @SubscribeEvent
    static void registerKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(PilotClient.PILOT_KEY);
        event.register(PilotClient.STAR_MAP_KEY);
    }

    /** The pilot mode target circle, drawn over the crosshair. */
    @SubscribeEvent
    static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, ReconstructingScience.id("pilot_target"), PilotClient::renderHud);
    }

    @SubscribeEvent
    static void onClientTickStart(ClientTickEvent.Pre event) {
        PilotClient.tickTrigger();
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        PilotClient.tick();
        HyperspaceClient.tick();
        ShaderPipelines.tick();
        WeaponEffects.tick();
    }

    @SubscribeEvent
    static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        PilotClient.onCameraAngles(event);
    }

    /** Runs last, to see the field of view after every other mod changed it. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onComputeFov(ViewportEvent.ComputeFov event) {
        PilotClient.onComputeFov(event);
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        PilotClient.reset();
        HyperspaceClient.reset();
        ShaderPipelines.reset();
        CrossingHold.reset();
        PlanetSky.reset();
        WeaponEffects.reset();
    }

    @SubscribeEvent
    static void registerDimensionEffects(RegisterDimensionSpecialEffectsEvent event) {
        event.register(ReconstructingScience.id("space"), new SpaceDimensionEffects());
        event.register(ReconstructingScience.id("planet_barren"), new PlanetSky.BarrenEffects());
    }

    @SubscribeEvent
    static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ClientLevel level) {
            PlanetSky.onLevelLoad(level);
        }
    }

    /**
     * Fills the texture the shader pack reads the celestial bodies from, before anything of the frame renders, then
     * creates the shader pipeline across the next crossing if it is missing (it uses that texture).
     */
    @SubscribeEvent
    static void onRenderFrame(RenderFrameEvent.Pre event) {
        HyperspaceClient.renderFrame();
        CelestialShaderData.update(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        ShaderPipelines.prewarm();
    }

    /** Over the finished frame: the last frame before a crossing, while the new level gets ready. */
    @SubscribeEvent
    static void onRenderFrameEnd(RenderFrameEvent.Post event) {
        CrossingHold.render();
    }

    @SubscribeEvent
    static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resourceManager -> PlanetTextureAtlas.clear());
    }

    @SubscribeEvent
    static void registerTransitionScreens(RegisterDimensionTransitionScreenEvent event) {
        event.registerIncomingEffect(ModSpace.SPACE, SeamlessTransitionScreen::new);
        event.registerOutgoingEffect(ModSpace.SPACE, SeamlessTransitionScreen::new);
    }

    /**
     * A warp between star systems has no loading screen either: the player stays in hyperspace until the ship is there.
     * Nor has a crossing between a planet and space.
     * Star systems and planets are datapack dimensions, unknown when transition screens are registered, so the screen is swapped
     * as it opens.
     */
    @SubscribeEvent
    static void onScreenOpening(ScreenEvent.Opening event) {
        if ((HyperspaceClient.isTravelling() || CrossingHold.isActive()) && event.getNewScreen() instanceof ReceivingLevelScreen screen
                && !(screen instanceof SeamlessTransitionScreen)) {
            ReceivingLevelScreenAccessor loading = (ReceivingLevelScreenAccessor) screen;
            event.setNewScreen(new SeamlessTransitionScreen(loading.reconstructingscience$levelReceived(),
                    loading.reconstructingscience$reason()));
        }
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        // Some client setup code
        ReconstructingScience.LOGGER.info("HELLO FROM CLIENT SETUP");
        ReconstructingScience.LOGGER.info("MINECRAFT NAME >> {}", Minecraft.getInstance().getUser().getName());
    }
}
