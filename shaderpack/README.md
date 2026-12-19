# Space shader for Complementary Unbound + Euphoria Patches

`rs-space.patch` turns a copy of **Complementary Unbound r5.10.1 + Euphoria Patches 1.11.7** into a pack that draws
the `reconstructingscience:space` dimension properly, and gives the Overworld a Karman line:

- One black night sky all around, with no horizon. Two skybox styles, set by **Atmosphere > Space Skybox Style**
  (`RS_SKYBOX_STYLE`): **Complementary** (default), Unbound's stars and Milky Way (night nebula), or **Solas**, the stars
  and Milky Way band of Solas Shader V3.3.
- Every star and planet from the datapack drawn as a perfect sphere at its position and radius.
- Planets lit by their own nearest star, so planets on opposite sides of a star each face it correctly. Planets eclipse each other.
- Unbound's volumetric clouds wrapped around each planet in a spherical shell, drifting about the planet's y axis.
- An atmosphere glow with haze, and light shafts from the clouds' shadows.
- Shadows and lighting of ships and blocks in space come from the star. The mod's Iris mixin aims the shadow map at it.
- In the Overworld (`world0`), above the Karman line at y 500 the sky fades smoothly to black, reaching it at y 1500
  (before ships leave for space at y 2000). The night skybox shows through as it fades, by day too, below the horizon
  and through rain, and light shafts fade out with the air. The Overworld's night sky on the ground is the selected
  space skybox style as well: with **Complementary** the night nebula is always on, with **Solas** the Solas stars and
  Milky Way replace Unbound's stars and the nebula.

All other dimensions compile exactly as before: every change is behind `#ifdef RS_SPACE` or `#ifdef RS_OVERWORLD`
(`world0`, defined in `lib/common.glsl`). The only exceptions are the `RS_SDOTU(x)` and `RS_KARMAN_REVEAL(x)`
wrappers, which are just `(x)` elsewhere, and the `RS_SKYBOX_STYLE` option, which nothing else reads. `world0` is also
the fallback for modded dimensions without their own folder in `dimension.properties`, so those get the Karman line too.

The patched pack is already in `run/shaderpacks/ComplementaryUnbound_r5.10.1 + EuphoriaPatches_1.11.7 + RS Space`.
It's a separate copy, so Euphoria Patcher never overwrites it. Select it in Iris.

## Applying the patch to a fresh copy

1. Let Euphoria Patcher create the patched pack as usual, then copy its folder, for example to
   `ComplementaryUnbound_r5.10.1 + EuphoriaPatches_1.11.7 + RS Space`. Copy its `.txt` settings file too.
2. In that copy's root folder (the one containing `shaders/`), run
   `git apply path/to/shaderpack/rs-space.patch`.
3. For the Solas skybox style, copy `shaders/tex/milkyWay.png` and `milkyWay.png.mcmeta` out of the
   `Solas Shader V3.3.zip` shaderpack into the copy's `shaders/lib/rs/`. The patch doesn't contain Solas's texture.
4. To ship a zip, zip the copy's root folder so `shaders/` is at the top level of the zip.

The patch only applies to exactly this Complementary/Euphoria version. For another version, redo the edits listed
below by hand. They are small, apart from the new files.

## What the patch changes

New files:

| File | What it is |
| --- | --- |
| `shaders/world_rs_space/*` | Copy of Euphoria's `world_space` folder (airless space) with `#define RS_SPACE` added. `gbuffers_skybasic` and `gbuffers_skytextured` only discard, because the deferred pass draws the whole sky. |
| `shaders/lib/rs/celestialData.glsl` | Reads the bodies from the mod's data texture. Replaces the sun vector with the direction to the nearest star. |
| `shaders/lib/rs/celestialBodies.glsl` | Traces the stars and planets: surfaces, spherical clouds, atmosphere, eclipses. |
| `shaders/lib/rs/solasSky.glsl` | The Solas skybox style: Solas Shader V3.3's stars and Milky Way band as Solas draws them above its Karman line, without the drift with time and camera position. Samples `lib/rs/milkyWay.png` (not in the patch, see above). `RS_GetOverworldSolasSky` adds the Overworld's visibility (night, horizon, rain, Karman line) |

Edited files:

| File | Change |
| --- | --- |
| `shaders/dimension.properties` | `dimension.world_rs_space = reconstructingscience:space reconstructingscience:proximacentauri`: every star system dimension. A new star system has to be added here too, or Iris draws it with the Overworld (`world0`) shaders |
| `shaders/shaders.properties` | `customTexture.rsCelestialData` and `customTexture.rsPlanetAtlas` (the mod's dynamic textures), `customTexture.rsMilkyWay` (the Solas Milky Way), `RS_SKYBOX_STYLE` in the Atmosphere screen, and `program.world_rs_space/...enabled=false` next to every `program.world_space/...` toggle |
| `shaders/lib/util/commonFunctions.glsl` | In `RS_SPACE`: includes `celestialData.glsl`, makes `GetSunVector()` point at the star, and defines `RS_SDOTU` |
| `shaders/program/*.glsl`, `photonics/shader_interface.glsl`, `lib/voxelization/lightVoxelization.glsl` | `SdotU = RS_SDOTU(dot(sunVec, upVec))`, so in space it's always noon and the star never dims to a sunset near the horizon |
| `shaders/lib/common.glsl` | The `RS_SKYBOX_STYLE` option (1 Complementary, 2 Solas). In `RS_SPACE`: `timeAngle = 0.25` (noon). Defines `RS_OVERWORLD` in `world0`, where it sets `NIGHT_NEBULAE` from the skybox style, and the Karman line: `RS_KARMAN_LINE`, `RS_KARMAN_TOP`, `rsKarmanFactor` (0 below the line, 1 at the top) and `RS_KARMAN_REVEAL(x)` (`mix(x, 1.0, rsKarmanFactor)`) |
| `shaders/lang/en_US.lang` | Name, description and values of `RS_SKYBOX_STYLE` |
| `shaders/lib/atmospherics/sky.glsl` | In `RS_OVERWORLD`: `GetSky` and `GetLowQualitySky` fade by `1 - rsKarmanFactor`, so the sky, border fog and sky reflections go black together |
| `shaders/lib/atmospherics/stars.glsl` | In `RS_OVERWORLD`: `GetStarCoord` uses the both-hemispheres mapping (the same above the horizon), and the day, rain and below-horizon visibility of the stars go through `RS_KARMAN_REVEAL` |
| `shaders/lib/atmospherics/volumetricLight/volumetricLight.glsl` | In `RS_OVERWORLD`, out of water: light shafts fade by `1 - rsKarmanFactor` |
| `shaders/lib/materials/materialMethods/reflectionBackground.glsl` | In `RS_OVERWORLD` with the Solas style: reflected stars are the Solas sky (not in Voxy's programs) |
| `shaders/program/gbuffers_skybasic.glsl` | In `RS_OVERWORLD` with the Solas style: `RS_GetOverworldSolasSky` instead of Unbound's stars |
| `shaders/lib/moddedDimensions.glsl` | In `RS_SPACE`: night nebula (Milky Way) on, or off for the Solas style |
| `shaders/lib/atmospherics/nightNebula.glsl` | In `RS_SPACE`: the nebula covers the whole sphere. The two hemisphere mappings are blended across the horizon. Split into `GetNightNebula` and `GetNightNebulaAt`. In `RS_OVERWORLD`: the same mappings (turning with the stars), blended just below the horizon so the sky above it is unchanged, and the night, rain and horizon factors go through `RS_KARMAN_REVEAL` |
| `shaders/program/deferred1.glsl` | Includes `celestialBodies.glsl` and calls `RS_DrawCelestialBodies` after the sky, before clouds. For the Solas style, `GetSpaceStars` returns `RS_GetSolasSky` instead of Unbound's stars. In `RS_OVERWORLD`: far terrain hidden by border fog gets the stars added like in space, times `rsKarmanFactor`, so it doesn't turn into a starless black patch at altitude |

## How the mod talks to the shader

Iris has no way for a mod to set uniforms. Instead, every frame the mod (`client/sky/CelestialShaderData`) writes a
32 x 9 texture, `reconstructingscience:dynamic/celestial_data`:

- Row 0 is a header: body count, primary star, time and a magic number.
- Rows 1 to 8 hold up to 8 bodies, farthest first, so the shader draws them back to front.
- Each texel is one number in 32-bit fixed point (8 fractional bits).

Positions are absolute. The shader subtracts the camera position itself.

Planet surface textures go into `reconstructingscience:dynamic/planet_atlas` (`client/sky/PlanetTextureAtlas`).

## Datapack: appearance

Every field is optional. A body without an `appearance` gets a plain default for its kind.

```json
"appearance": {
  "color": [0.25, 0.45, 0.3],
  "brightness": 1.0,
  "texture": "reconstructingscience:textures/planet/earth.png",
  "atmosphere": { "height": 150, "density": 1.0, "color": [0.18, 0.42, 1.0] },
  "clouds": { "altitude": 40, "thickness": 32, "coverage": 1.0, "scale": 0.5, "speed": 5 }
}
```

| Field | Meaning |
| --- | --- |
| `color` | Planets: surface colour of the test pattern. Stars: light colour |
| `brightness` | Stars only: light strength |
| `texture` | Surface texture in a resource pack: an equirectangular map (2:1, longitude across, north pole at the top) or a cubemap (4:3 cross or 6:1 strip, see below). Stored as a 1024 x 512 equirectangular map |
| `atmosphere.height` | Thickness of the atmosphere in blocks |
| `atmosphere.density` | 1 is Earth-like |
| `atmosphere.color` | Scattering strength per colour channel |
| `clouds.altitude`, `clouds.thickness` | The shell, in blocks above the surface |
| `clouds.coverage`, `clouds.scale` | Relative to Unbound's own clouds |
| `clouds.speed` | Drift in blocks/s at the cloud base |

### Cubemap textures

A cubemap holds six square faces in one image. The mod tells the layout from the aspect ratio and converts it to an
equirectangular map when it loads (`client/sky/CubemapProjection`), so the shader is unchanged.

```
4:3 cross                     6:1 strip
      +Y
  -X  +Z  +X  -Z              +X  -X  +Y  -Y  +Z  -Z
      -Y
```

Every face is drawn as seen from outside the planet. On the four side faces north (+y) is up, so the middle row of the
cross runs west, south, east, north along the equator. The top face (+Y) is a map view, with north (-z) up and east (+x)
right. The bottom face (-Y) is seen from below, with south (+z) up and east (+x) right. Empty cells of the cross are
ignored.

## Tuning

The Overworld's Karman line is set by `RS_KARMAN_LINE` (500, where the sky starts to darken) and `RS_KARMAN_TOP`
(1500, where it is black) in `lib/common.glsl`.

The constants at the top of `lib/rs/celestialBodies.glsl` set the overall look:

- `RS_LIGHT_INTENSITY`, `RS_STAR_DISC_INTENSITY`, `RS_STAR_GLOW_INTENSITY` and `RS_ATMOSPHERE_INTENSITY` set brightness.
- `RS_ATMOSPHERE_SAMPLES` and `RS_CLOUD_MAX_STEPS` set quality against cost.

Unbound's own cloud settings still apply: amount, size, speed, transparency and shading.

The Solas style has its own constants at the top of `lib/rs/solasSky.glsl`: `RS_SOLAS_SKY_INTENSITY` for overall
brightness, and Solas's own Milky Way brightness, star brightness and star amount.

## Coloured bulbs (`rs-space-r5.9.3.patch` only)

The r5.9.3 patch (Complementary Unbound r5.9.3 + Euphoria Patches 1.10.5) also gives the mod's 16 coloured bulbs
(`reconstructingscience:<colour>_bulb`) coloured light when **Advanced Colored Lighting** is on. Each bulb is added to
Euphoria's "Modded Light Source" ID for its colour in `shaders/block.properties` and in the split file
`shaders/blockProperties/1.13+/block.10944-21044.properties`, which Euphoria Patcher's auto-merge rebuilds it from.
White, light gray, gray and black share the white ID (`block.21000`), as in Euphoria's own convention; brown is
`block.21002`, and red to pink are `block.21004` to `block.21024`. Only `broken=false` states with `light` 1 to 15 are
listed, so the light follows the bulb's own light level and an unlit or broken bulb casts none. Each light level is its
own entry (`...:light=1 ...:light=2` and so on): Iris compares a property's value as one whole string, so a
comma-separated list such as `light=1,2,3` never matches.
