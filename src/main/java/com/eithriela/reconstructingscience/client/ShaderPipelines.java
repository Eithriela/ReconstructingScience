package com.eithriela.reconstructingscience.client;

import com.eithriela.reconstructingscience.ReconstructingScience;
import com.eithriela.reconstructingscience.space.CelestialBody;
import com.eithriela.reconstructingscience.space.ModSpace;
import com.mojang.blaze3d.shaders.Program;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Keeps Iris's shader pipelines when the player crosses between the Overworld and space, so no shaders are compiled
 * at the crossing.
 *
 * <p>Iris keeps one pipeline per dimension, but destroys them all whenever the client changes level and then compiles
 * the new dimension's (a stall of a third of a second or more). Euphoria Patcher also rebuilds the shader pack with a
 * define naming the new dimension, and the pipeline again. Here, for a change between two <em>shared</em> dimensions
 * (the Overworld, the space dimensions and the generated planets, which are drawn as the Overworld is):
 * <ul>
 *     <li>Iris keeps its pipelines ({@code compat/iris/IrisPipelineManagerMixin}) and switches to the one it has for
 *     the new dimension;</li>
 *     <li>Euphoria's rebuild is skipped ({@code compat/iris/EuphoriaDimensionRefreshMixin}). The RS Space pack reads
 *     that define only for the End and the Aether, so the pack built for either dimension draws both the same;</li>
 *     <li>while the player is in one of them, the pipeline of the dimension across the crossing is created in
 *     advance ({@link #prewarm}), once after each shader (re)load, joining the stall of that load;</li>
 *     <li>a pipeline built while another exists is built with vanilla's shader stage cache hidden
 *     ({@link #hideShaderStages}), or it would reuse the other pipeline's compiled programs.</li>
 * </ul>
 * A pipeline that is not drawing costs video memory (its render targets), not frame time. Crossings to and from any
 * other dimension behave as before.
 *
 * <p>Iris is optional and not on the compile classpath, so it is reached through reflection. If that fails, it logs
 * once and Iris behaves as it does without this.
 */
public final class ShaderPipelines {
    /**
     * Client ticks a level must have been current, after a level change or a shader reload, before prewarming.
     * Euphoria Patcher finishes a dimension swap it could not do during the change on the first tick after it; after
     * that, a join is usually still behind its loading screen, which hides the prewarm's stall.
     */
    private static final int SETTLE_TICKS = 2;
    private static final boolean IRIS_LOADED = ModList.get().isLoaded("iris");

    /** Set while the client changes level between two shared dimensions: Iris must not destroy its pipelines. */
    private static boolean keepPipelines;
    /** The level the latest change between two shared dimensions went to, while it is current. */
    @Nullable
    private static ClientLevel sharedLevel;
    private static int settledTicks;
    /** Pipelines created in advance since Iris last destroyed its pipelines, so a failed one is not tried again. */
    private static final Set<Object> prewarmed = new HashSet<>();
    /** The Iris dimension id handed out for each shader folder that draws space dimensions. */
    private static final Map<String, Object> idByFolder = new HashMap<>();
    /** The Iris dimension id every generated planet gets. */
    @Nullable
    private static Object overworldId;

    private static boolean failed;
    private static Method getPipelineManager;
    private static Method getCurrentPack;
    private static Method getCurrentDimension;
    private static Method preparePipeline;
    private static Method getDimensionMap;
    private static Field pipelinesPerDimension;
    private static Constructor<?> newDimensionId;

    private ShaderPipelines() {
    }

    /** Whether crossings between {@code level} and other shared dimensions keep the shader pipelines. */
    public static boolean isShared(Level level) {
        return level.dimension().equals(Level.OVERWORLD) || ModSpace.isSpace(level) || PlanetSky.isPlanet(level);
    }

    /** Called at the start of {@code Minecraft.setLevel}. */
    public static void beforeLevelChange(@Nullable ClientLevel from, @Nullable ClientLevel to) {
        keepPipelines = IRIS_LOADED && !failed && from != null && to != null && isShared(from) && isShared(to);
        sharedLevel = keepPipelines ? to : null;
        settledTicks = 0;
    }

    /** Called when {@code Minecraft.setLevel} returns. */
    public static void afterLevelChange() {
        keepPipelines = false;
    }

    /** Whether Iris should keep its pipelines instead of destroying them now. */
    public static boolean keepPipelines() {
        if (keepPipelines) {
            ReconstructingScience.LOGGER.info("Keeping the shader pipelines for the change to {}", sharedLevel == null
                    ? "?" : sharedLevel.dimension().location());
        }
        return keepPipelines;
    }

    /** Iris destroyed every pipeline (a level change it handles itself, or a shader reload). */
    public static void onPipelinesDestroyed() {
        prewarmed.clear();
        settledTicks = 0;
    }

    /**
     * Called by {@code IrisPipelineManagerMixin} just before Iris builds a pipeline. If Iris already has another one,
     * hides vanilla's cache of compiled shader stages until {@link #restoreShaderStages} and returns what it held.
     *
     * <p>Vanilla compiles each stage of a {@code ShaderInstance} once per name ({@code Program.Type.getPrograms()})
     * and links every later shader of that name to it. Iris names its shaders after their role ({@code sky_basic},
     * {@code terrain_solid}, ...), the same in every pipeline: a pipeline built while another exists would link the
     * other's compiled {@code gbuffers} programs, and draw the Overworld's sun and lighting in space (or space's in the
     * Overworld). Iris itself never builds one while another exists, because it destroys them all first, and closing a
     * shader takes its stages out of the cache.
     */
    @Nullable
    public static Map<Program.Type, Map<String, Program>> hideShaderStages(Object manager) {
        if (failed) {
            return null;
        }
        try {
            if (getPipelineManager == null) {
                findIris();
            }
            if (((Map<?, ?>) pipelinesPerDimension.get(manager)).isEmpty()) {
                return null;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
            return null;
        }
        Map<Program.Type, Map<String, Program>> hidden = new HashMap<>();
        for (Program.Type type : Program.Type.values()) {
            Map<String, Program> stages = type.getPrograms();
            if (!stages.isEmpty()) {
                hidden.put(type, new HashMap<>(stages));
                stages.clear();
            }
        }
        return hidden;
    }

    /**
     * Puts back the stages {@link #hideShaderStages} hid. For a name both pipelines use, the older stage stays in the
     * cache: closing either shader only removes the name, and the next pipeline is again built with the cache hidden.
     */
    public static void restoreShaderStages(@Nullable Map<Program.Type, Map<String, Program>> hidden) {
        if (hidden != null) {
            hidden.forEach((type, stages) -> type.getPrograms().putAll(stages));
        }
    }

    /** Whether Euphoria Patcher should skip rebuilding the shader pack for the current level. */
    public static boolean skipShaderPackSwap() {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && level == sharedLevel;
    }

    public static void tick() {
        if (Minecraft.getInstance().level != null && settledTicks < SETTLE_TICKS) {
            settledTicks++;
        }
    }

    public static void reset() {
        keepPipelines = false;
        sharedLevel = null;
        settledTicks = 0;
    }

    /**
     * For the Iris id of a space dimension: the id of the first space dimension drawn from the same shader folder.
     * Iris compares dimension ids by reference to decide whether the client changed dimension, and keys its pipelines
     * by them, so every space dimension drawn from one folder shares one pipeline.
     */
    public static Object oneIdPerSpaceFolder(Object id, Object pack) {
        if (failed) {
            return id;
        }
        try {
            if (getDimensionMap == null) {
                getDimensionMap = pack.getClass().getMethod("getDimensionMap");
            }
            Object folder = ((Map<?, ?>) getDimensionMap.invoke(pack)).get(id);
            // The pack is reloaded with a new dimension map when it changes; the folder names stay meaningful.
            return folder == null ? id : idByFolder.computeIfAbsent(folder.toString(), f -> id);
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
            return id;
        }
    }

    /**
     * The Overworld's Iris id, for a generated planet. The shader pack does not list planets, and it finds the End and
     * the Nether by parts of names, which some planets' names contain. {@code null} if Iris cannot be reached.
     */
    @Nullable
    public static Object overworldId() {
        if (overworldId == null && !failed) {
            try {
                if (getPipelineManager == null) {
                    findIris();
                }
                overworldId = newDimensionId.newInstance(Level.OVERWORLD.location().getNamespace(), Level.OVERWORLD.location().getPath());
            } catch (ReflectiveOperationException | RuntimeException e) {
                fail(e);
            }
        }
        return overworldId;
    }

    /**
     * Each frame, before rendering: if the player is in a shared dimension and the pipeline of the dimension across
     * the crossing does not exist yet, creates it, then switches back to the current one.
     */
    public static void prewarm() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (!IRIS_LOADED || failed || settledTicks < SETTLE_TICKS || level == null || !isShared(level)) {
            return;
        }
        try {
            if (getPipelineManager == null) {
                findIris();
            }
            Object pack = ((Optional<?>) getCurrentPack.invoke(null)).orElse(null);
            if (pack == null) {
                return;
            }
            Object manager = getPipelineManager.invoke(null);
            Map<?, ?> pipelines = (Map<?, ?>) pipelinesPerDimension.get(manager);
            Object current = getCurrentDimension.invoke(null);
            if (manager == null || current == null || !pipelines.containsKey(current)) {
                return;
            }
            for (ResourceKey<Level> other : acrossCrossings(level)) {
                Object id = newDimensionId.newInstance(other.location().getNamespace(), other.location().getPath());
                if (!other.equals(Level.OVERWORLD)) {
                    id = oneIdPerSpaceFolder(id, pack);
                }
                if (id.equals(current) || pipelines.containsKey(id) || !prewarmed.add(id)) {
                    continue;
                }
                long start = System.nanoTime();
                preparePipeline.invoke(manager, id);
                preparePipeline.invoke(manager, current);
                ReconstructingScience.LOGGER.info("Created the shader pipeline for {} in advance, in {} ms",
                        other.location(), (System.nanoTime() - start) / 1_000_000);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
        }
    }

    /**
     * The shared dimensions a ship can cross to from {@code level}: from the Overworld, the space dimensions of the
     * bodies it is the surface of; from space, the Overworld if it is the surface of a body there
     * or if there are generated planets, which use its pipeline.
     */
    private static Set<ResourceKey<Level>> acrossCrossings(ClientLevel level) {
        Set<ResourceKey<Level>> result = new LinkedHashSet<>();
        Registry<CelestialBody> bodies = level.registryAccess().registry(ModSpace.CELESTIAL_BODY).orElse(null);
        if (bodies == null) {
            return result;
        }
        boolean inSpace = ModSpace.isSpace(level);
        for (CelestialBody body : bodies) {
            if (body.surface().isEmpty()) {
                continue;
            }
            CelestialBody.Surface surface = body.surface().get();
            boolean overworld = surface.dimension().equals(Level.OVERWORLD);
            if (inSpace && body.dimension().equals(level.dimension()) && (overworld || surface.worldgen().isPresent())) {
                // Generated planets are drawn with the Overworld's pipeline.
                result.add(Level.OVERWORLD);
            } else if (!inSpace && level.dimension().equals(surface.dimension())) {
                result.add(body.dimension());
            }
        }
        return result;
    }

    private static void findIris() throws ReflectiveOperationException {
        Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
        Class<?> manager = Class.forName("net.irisshaders.iris.pipeline.PipelineManager");
        Class<?> dimensionId = Class.forName("net.irisshaders.iris.shaderpack.materialmap.NamespacedId");
        getCurrentPack = iris.getMethod("getCurrentPack");
        getCurrentDimension = iris.getMethod("getCurrentDimension");
        preparePipeline = manager.getMethod("preparePipeline", dimensionId);
        pipelinesPerDimension = manager.getDeclaredField("pipelinesPerDimension");
        pipelinesPerDimension.setAccessible(true);
        newDimensionId = dimensionId.getConstructor(String.class, String.class);
        getPipelineManager = iris.getMethod("getPipelineManager");
    }

    private static void fail(Exception e) {
        failed = true;
        keepPipelines = false;
        sharedLevel = null;
        ReconstructingScience.LOGGER.warn("Could not reach Iris's shader pipelines; crossing between the Overworld and "
                + "space will recompile shaders", e);
    }
}
