# CLAUDE.md

Reconstructing Science is a NeoForge mod for Minecraft 1.21.1. It is an addon for Create, Create: Aeronautics and CC: Tweaked.

- Mod ID: `reconstructingscience`
- Base package: `com.eithriela.reconstructingscience`
- Toolchain: Java 21, NeoForge 21.1.268, ModDevGradle (`net.neoforged.moddev`), Parchment mappings, Gradle 9 wrapper
- Project template: the NeoForge MDK. `README.md` is the MDK's own readme, not project documentation.

## Commands

Run everything through the Gradle wrapper (`./gradlew` in Git Bash, `.\gradlew` in PowerShell).

| Task | Command |
| --- | --- |
| Compile only | `./gradlew compileJava` |
| Build the mod jar (`build/libs/reconstructingscience-<version>.jar`) | `./gradlew build` |
| Launch the dev client | `./gradlew runClient` |
| Launch the dev server | `./gradlew runServer` |
| Run data generators (output goes to `src/generated/resources`) | `./gradlew runData` |
| Run game tests | `./gradlew runGameTestServer` |
| Refresh dependencies | `./gradlew --refresh-dependencies` |

After changing `build.gradle` or `gradle.properties`, reload the Gradle project in IntelliJ so it regenerates the run configurations.

There are no unit tests. To check a change, compile it, then launch the client and read `run/logs/latest.log`.

## Layout

- `src/main/java/.../ReconstructingScience.java`: common entry point (`@Mod`). Registers the item and block registers, the creative tab contents and the common config.
- `src/main/java/.../ReconstructingScienceClient.java`: client-only entry point (`dist = Dist.CLIENT`). Code that touches client classes goes here.
- `block/ModBlocks.java`: `DeferredRegister.Blocks`. `registerBlock` also registers a matching `BlockItem`.
- `item/ModItems.java`: `DeferredRegister.Items`. Several items are commented out while they are being designed. Their models and textures already exist.
- `block/holo/`: the holo-projector, a 3D advanced monitor drawn in the 3x3x3 blocks above it (180x120x180 cells at text scale 0.5). `HoloVolume` is the 3D terminal (layers allocated only when non-blank; black backgrounds are transparent), `HoloprojectorPeripheral` copies `TermMethods` with an extra z coordinate, `HoloGeometry` maps cells to the world. Contents sync through `network/HoloSyncPayload` (run-length encoded layers, full state on `ChunkWatchEvent.Sent`), not the block entity update tag. Touches are raycast on the client (`client/HoloTouchHandler`) and sent as `HoloTouchPayload`. `client/HoloprojectorRenderer` reuses CC: Tweaked's terminal font texture and glyph layout.
- `block/control/` and `control/`: the Control Terminal (a ship's flight computer), the Control Seat and the Linker (`item/LinkerItem`). The Linker selects Create Propulsion thrusters and a seat, then binds them to a terminal (handled in `PlayerInteractEvent.RightClickBlock`, before the blocks' own clicks). Bindings are stored as offsets from the terminal, because Sable moves blocks on assembly and dimension change. Each tick `control/FlightComputer` reads mass, inertia and velocity from Sable and computes a wanted force (anti-gravity: brake velocity, with a disturbance observer instead of a gravity model) and torque (brake spin, or turn the seat toward the pilot's target). `ThrustAllocator` splits them across the thrusters, and `ThrusterDriver` commands them (peripheral throttle, vector gimbal, RCS nozzle overrides). `ControlSeatBlock` extends Create's `SeatBlock`, because Create's `SeatEntity` discards itself on any other block. `client/PilotClient` keeps the pilot's target fixed in world space: Sable turns a seated player's camera with the ship, so it rewrites the player's yaw and pitch each frame (`ViewportEvent.ComputeCameraAngles`). Gains are in `Config` (`controlTerminal.*`). Each terminal also saves two pilot settings from its GUI: a turn speed multiplier on those gains, and level or free roll.
- `block/warp/` and `space/WarpDrive`: the Warp Core. It moves the ship it is on to another star system, meaning any dimension whose type is tagged `#reconstructingscience:space`. Right-clicking it makes the server send the system list (`network/WarpCoreOpenPayload`, opening `client/WarpCoreScreen`). Picking one sends `WarpCoreSelectPayload`, and the block entity saves it. A rising redstone edge queues a warp. The queue runs in `ServerTickEvent.Post` through `SubLevelTransfer`, and the ship arrives `WarpDrive.ARRIVAL_DISTANCE` (2000) blocks above the surface of the target's most massive star, on the star's +x side. Star system names come from the lang keys `dimension.<ns>.<path>`.
- `Config.java`: the mod's `ModConfigSpec`. Still has the MDK's example entries.
- `space/`: the space dimension (`reconstructingscience:space`). `ModSpace` registers it. Celestial bodies are a synced datapack registry, one file per body in `data/<ns>/reconstructingscience/celestial_body/`. `GravityField` computes Newtonian gravity from them. Inside a body's Hill sphere it measures gravity in that body's free-falling frame, because fixed bodies never fall toward their star. `SubLevelGravity` applies it to Sable ships in the pre-physics substep, and `EntityGravity` applies it to entities. `SpaceTransfers` and `SubLevelTransfer` move ships between a planet's surface dimension and space, by reusing Sable's sub-level NBT save/load. `SpaceChunkGenerator` generates empty void: bodies have no blocks, the shader pack draws them. `SpaceChunkLoader` keeps the chunks around each landable planet's arrival point force-loaded (`space.keepLoadedRadius` in `Config`). Space chunk columns are 254 sections tall, so each loaded chunk costs far more memory than an overworld one.
- `mixin/`: mixins (`reconstructingscience.mixins.json`). In space dimensions (dimension types tagged `#reconstructingscience:space`) they turn off vanilla entity gravity, air drag and air steering, the void kill, and Sable's deletion of sub-levels below y -10000 or above y 100000 (`ServerSubLevelMixin`).
- `computer/StarSystemAPI`: the `starsystem` Lua API on every computer (`ComputerCraftAPI.registerAPIFactory`). `starsystem.getBodies()` returns every celestial body in the computer's star system: the computer's dimension if it is space, otherwise the space dimension of the body whose `surface` it is on (empty elsewhere). Each entry is the body's JSON file, read from the server's resource manager, as a Lua table, plus an `id` key.
- `block/solar/` and `space/SolarFlux`: the Solar Panel. It faces any of six directions (the clicked face, visual only) and exposes an extract-only FE buffer on every side, pushing into neighbours each tick. Output = `solarPanel.overworldPower` (40 FE/t) × starlight relative to the overworld planet, where starlight sums each star's `luminosity / distance²` (the `luminosity` field of a star's body file, Sun = 1.0). In space the distance is from the panel (its world position on a Sable ship); in a planet's surface dimension it is from the planet's centre. It is computed once, on the first tick after placement, saved in the block entity, and recomputed only when the panel is in a different dimension. Lit always in space, elsewhere only while the sun is above the horizon. Right-clicking it with an empty hand recalculates the output for its current position (on a Sable ship in space, from the ship's pose). It implements Create's `IHaveGoggleInformation`: with goggles on, it shows its current and peak FE/t; the output is synced to clients in the block entity update tag.
- `block/cable/`: the Power Cable (4 px thick, multipart model). Connects to other cables and to any block with an FE capability on the touching face (`PowerCableBlock.connectsTo`); each side is a block state property. Connected cables form a `CableNetwork` with no buffer and no rate limit: FE pushed into a cable goes straight to the other endpoints, and FE pulled from a cable comes straight from them (the block doing it is skipped). Networks are flood-filled lazily and invalidated when a cable is placed, broken, loaded, unloaded or changes connections. Solar Panels push into it. Create: Electro Energetics' Converter never accepts pushed FE (its `receiveEnergy` returns 0); in source mode it pulls with `extractEnergy` from the block behind it, which the cable allows.
- `block/stabiliser/` and `compat/electroenergetics/`: the Pressure Stabilisation Chamber and the Magnetic Particle Stabiliser. The chamber turns `metallic_hydrogen` into `stabilised_metallic_hydrogen`, one per 160 ticks, while at least four stabilisers with `powered=true` stand two blocks away on different sides (`countPoweredStabilisers`, block states only). Its item capability only inserts Metallic Hydrogen into the input and only extracts the output. The stabiliser faces like the Solar Panel; its back (model base, copper pins) is opposite its facing. Without Create: Electro Energetics it takes 20,000 FE/t on its back. With it, `ModBlocks` registers `ElectricStabiliserBlock` instead (chosen in `ElectroEnergeticsCompat.createStabiliser`): an EE `ElectricalDeviceBlock` whose `StabiliserDevice` is a 250 Ω resistor between two pins on the back, powered from 5 kV, exploding above 6 kV. Only `ElectroEnergeticsContent` and the classes it loads reference EE classes; `ElectroEnergeticsCompat` must stay free of them so the mod loads without EE.
- Crafting recipes for the blocks and the Linker are in `data/reconstructingscience/recipe/crafting/`. The Magnetic Particle Stabiliser and the Flatscreen Monitor each have an Electro Energetics version and a `_without_electroenergetics` one, like the sequenced assemblies. Platinum Casing is Create Propulsion's. `titanium_block` is a plain storage block (`c:storage_blocks/titanium`).
- Crafting intermediates (no function yet): `titanium_sheet` (Create pressing, tagged `c:plates/titanium`), `solar_sail_frame`, `photovoltaic_cell`, `electromagnetic_core` (shaped crafting), and `flight_data_processing_unit` and `solar_sail` (Create sequenced assembly, through `unfinished_*` `SequencedAssemblyItem`s). Each sequenced assembly has two recipe files: one with Electro Energetics' wire (`neoforge:mod_loaded`) and a `_without_electroenergetics` one with a copper sheet (`neoforge:not`).
- Titanium (`titanium_ore`, `raw_titanium`, `titanium_ingot`) and `metallic_hydrogen`: no world generation. They come from Create: Ore Excavation veins in space (see below).
- `compat/oreexcavation/` and `data/reconstructingscience/recipe/{ore_vein_type,drilling}/`: optional Create: Ore Excavation support. The `space_gold`, `space_platinum`, `space_titanium` and `space_metallic_hydrogen` veins (placement and amounts copied from Ore Excavation's gold vein) carry a `neoforge:mod_loaded` condition and whitelist the biome tag `#reconstructingscience:space_ore_veins`. `VeinRecipeMixin` (`@Pseudo`, its own non-required mixin config `reconstructingscience.oreexcavation.mixins.json`) blocks every other vein in space dimensions: a vein generates there only if its whitelist is exactly that tag. Ore Excavation is not on the compile classpath; for dev testing its jar sits in `run/mods`.
- `data/reconstructingscience/dimension_physics/space.json`: Sable's per-dimension physics. It sets zero gravity, drag and air pressure in space.
- `client/sky/`: hands the space dimension's bodies to the shader pack. `CelestialShaderData` writes them each frame into the dynamic texture `reconstructingscience:dynamic/celestial_data`, and `PlanetTextureAtlas` packs planet surface textures into `reconstructingscience:dynamic/planet_atlas`. How bodies look comes from the optional `appearance` block of a body file (`space/BodyAppearance`). `compat/iris/IrisShadowMatricesMixin` (its own non-required mixin config, `reconstructingscience.iris.mixins.json`) aims Iris's shadow map at the nearest star. The shader side is `shaderpack/rs-space.patch` (see `shaderpack/README.md`): it applies to Complementary Unbound r5.10.1 + Euphoria Patches 1.11.7. The texture layout must match `shaders/lib/rs/celestialData.glsl` in that patch.
- `client/SeamlessTransitionScreen`: replaces the "Loading terrain" screen for travel into and out of `reconstructingscience:space` with an invisible one (registered through `RegisterDimensionTransitionScreenEvent`).
- `src/main/resources/assets/reconstructingscience/`: blockstates, models, textures and `lang/en_us.json`.
- `src/main/templates/META-INF/neoforge.mods.toml`: mod metadata. The `generateModMetadata` task fills in the `${...}` placeholders from `gradle.properties`. Edit this template, never the generated copy in `build/`.

## Conventions

- Register everything through `DeferredRegister` and pass the mod event bus to it in the main class's constructor.
- A new block needs a blockstate, a block model, an item model, a texture and a translation key in `en_us.json`.
- Keep dependency versions in `gradle.properties` and reference them from `build.gradle`.

## Dependencies

Declared in `build.gradle` with their versions in `gradle.properties`. Each one is also a required dependency in `neoforge.mods.toml`.

| Mod (mod ID) | Artifact | Repository |
| --- | --- | --- |
| Create (`create`) | `com.simibubi.create:create-1.21.1:<ver>:slim` | maven.createmod.net |
| Ponder (`ponder`), required by Create | `net.createmod.ponder:ponder-neoforge` | maven.createmod.net |
| Flywheel (`flywheel`), required by Create | `dev.engine-room.flywheel:flywheel-neoforge(-api)-1.21.1` | maven.createmod.net |
| Registrate, required by Create | `com.tterrag.registrate:Registrate` | mvn.devos.one/snapshots |
| Create: Aeronautics (`aeronautics`, plus bundled `simulated` and `offroad`) | `maven.modrinth:create-aeronautics` | Modrinth Maven |
| Sable (`sable`), required by Aeronautics; bundles Veil | `maven.modrinth:sable` | Modrinth Maven |
| CC: Tweaked (`computercraft`) | `cc.tweaked:cc-tweaked-1.21.1-{common-api,forge-api,forge}` | maven.squiddev.cc |
| Create Propulsion: Simulated (`createpropulsion`) | `maven.modrinth:create-propulsion-simulated` | Modrinth Maven |

Optional: Create: Ore Excavation (`createoreexcavation`, `[1.6.8,)`) and Create: Electro Energetics (`electroenergetics`, `[1.21.1-1.1.4,)`). They are declared only in `neoforge.mods.toml`, not in `build.gradle`. Electro Energetics is also `compileOnly` in `build.gradle` (Modrinth Maven, `electro_energetics_version`), for `compat/electroenergetics/`, which reuses its internal device classes (`SimpleElectricalDevice`, `ElectricalDeviceBlock`, `InfrastructureSavedData`, `CEERegistries.SIMULATED_DEVICE_TYPE`); after bumping it, recompile and test a wired stabiliser. At runtime it comes from `run/mods`.

Notes:
- Create uses the `slim` jar with `transitive = false`, because its POM also pulls in its optional compat mods. Ponder, Flywheel and Registrate are therefore declared by hand. Keep their versions at or above what Create's `META-INF/jarjar/metadata.json` asks for.
- CC: Tweaked's full mod jar is `implementation`, not just its API jars. The flatscreen monitor (`block/monitor/`) reuses internal classes: `TermMethods`, `Terminal`, `NetworkedTerminal` and `FixedWidthFontRenderer`. After bumping CC: Tweaked, recompile and check that those still match.
- Aeronautics and Sable keep their code in jar-in-jar files. Those load at runtime but are not on the compile classpath. To call their APIs from code, add the inner artifacts as separate `compileOnly` dependencies. Sable's own classes are in its outer jar. Its companion library (`Pose3d`, `BoundingBox3d`, `SableCompanion`) is jar-in-jar, so the `extractSableCompanion` task copies it out of the Sable jar to `build/sable-jarjar/sable-companion.jar`, which is `compileOnly`.
- The space code uses Sable internals: `SubLevelSerializer`, `ServerSubLevelContainer` plot occupancy, and the plot NBT layout. After bumping Sable, recompile and test a ship launch and landing.
- The Control Terminal drives Create Propulsion's internal block entity classes (`AbstractThrusterBlockEntity`, `VectorThrusterBlockEntity`, `RcsThrusterBlockEntity`, `PropulsionConfig`). After bumping it, recompile and test hovering with each thruster family.
- Bumping Aeronautics or Sable means checking the version ranges between them. Aeronautics 1.3.3 needs Create `[6.0.10,)` and Sable `[2.0.0,3.0.0)`.

## Dev environment: `run/` and extra mods

`run/` is the dev game directory. It is ignored by git. Extra mods for playtesting go in `run/mods`. Known pitfalls:

- **No duplicate mods.** Anything declared in `build.gradle` is already loaded, so a second copy in `run/mods` causes a duplicate-mod error. The pack's copies of Create, Aeronautics, Sable, CC: Tweaked and Create Propulsion were moved to `run/mods-disabled`.
- **Sinytra Connector does not work in dev.** It fails with "Could not determine clean minecraft artifact path" because ModDevGradle has no vanilla Minecraft jar. That puts mod loading into a broken state. Don't put Connector, Forgified Fabric API or Fabric-only mods in `run/mods`. Test with those in a normal launcher instance instead, using the jar from `./gradlew build`.
- **Moonlight in dev.** Moonlight exports config lang keys when it detects a dev environment. That code isn't thread-safe and crashes mod construction with a `ConcurrentModificationException`. `build.gradle` sets `-Dmoonlight.langExport=false` on every run to prevent it.
- **Reading crashes.** When one mod fails to load, other mods often crash right after it, for example "Sodium cannot continue", "Cowardly refusing to send event ... to a broken mod state", or NPEs in mixins. The crash report usually blames one of those. Look for the *first* `ERROR`/`FATAL` in `run/logs/latest.log` (for example "Failed to create mod instance" or "Error during pre-loading phase") to find the real cause.
- **Iris Flywheel Compat (`irisflw`) bug.** Its `irisflw:iris_instancing` backend draws Create's Flywheel-rendered parts (shafts, gearboxes, cogs, levers) nearly transparent and glowing white under any shader pack, more so on Sable ships (upstream issues leon-o/iris-flw-compat#246, #234, #244; still open in 2.4.0). This is not caused by this mod. Removing `irisflw` fixes it: Flywheel then turns instancing off while a shader pack is active, and Create renders those parts the vanilla way.
- Harmless log noise: mixin "Error loading class" warnings for optional compat targets, Euphoria Patcher's missing-shader messages, and `irisflw`'s missing access transformer.
