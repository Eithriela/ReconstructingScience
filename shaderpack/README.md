# Space shader for Complementary Unbound + Euphoria Patches

`rs-space.patch` turns a copy of **Complementary Unbound r5.10.1 + Euphoria Patches 1.11.7** into a pack that draws
the `reconstructingscience:space` dimension properly:

- One black night sky all around, with Unbound's stars and Milky Way (night nebula), and no horizon.
- Every star and planet from the datapack drawn as a perfect sphere at its position and radius.
- Planets lit by their own nearest star, so planets on opposite sides of a star each face it correctly. Planets eclipse each other.
- Unbound's volumetric clouds wrapped around each planet in a spherical shell, drifting about the planet's y axis.
- An atmosphere glow with haze, and light shafts from the clouds' shadows.
- Shadows and lighting of ships and blocks in space come from the star. The mod's Iris mixin aims the shadow map at it.

All other dimensions compile exactly as before: every change is behind `#ifdef RS_SPACE`. The only exception is the
`RS_SDOTU(x)` wrapper, which is just `(x)` outside the space dimension.

The patched pack is already in `run/shaderpacks/ComplementaryUnbound_r5.10.1 + EuphoriaPatches_1.11.7 + RS Space`.
It's a separate copy, so Euphoria Patcher never overwrites it. Select it in Iris.

## Applying the patch to a fresh copy

1. Let Euphoria Patcher create the patched pack as usual, then copy its folder, for example to
   `ComplementaryUnbound_r5.10.1 + EuphoriaPatches_1.11.7 + RS Space`. Copy its `.txt` settings file too.
2. In that copy's root folder (the one containing `shaders/`), run
   `git apply path/to/shaderpack/rs-space.patch`.
3. To ship a zip, zip the copy's root folder so `shaders/` is at the top level of the zip.

The patch only applies to exactly this Complementary/Euphoria version. For another version, redo the edits listed
below by hand. They are small, apart from the new files.

## What the patch changes

New files:

| File | What it is |
| --- | --- |
| `shaders/world_rs_space/*` | Copy of Euphoria's `world_space` folder (airless space) with `#define RS_SPACE` added. `gbuffers_skybasic` and `gbuffers_skytextured` only discard, because the deferred pass draws the whole sky. |
| `shaders/lib/rs/celestialData.glsl` | Reads the bodies from the mod's data texture. Replaces the sun vector with the direction to the nearest star. |
| `shaders/lib/rs/celestialBodies.glsl` | Traces the stars and planets: surfaces, spherical clouds, atmosphere, eclipses. |

Edited files:

| File | Change |
| --- | --- |
| `shaders/dimension.properties` | `dimension.world_rs_space = reconstructingscience:space` |
| `shaders/shaders.properties` | `customTexture.rsCelestialData` and `customTexture.rsPlanetAtlas` (the mod's dynamic textures), and `program.world_rs_space/...enabled=false` next to every `program.world_space/...` toggle |
| `shaders/lib/util/commonFunctions.glsl` | In `RS_SPACE`: includes `celestialData.glsl`, makes `GetSunVector()` point at the star, and defines `RS_SDOTU` |
| `shaders/program/*.glsl`, `photonics/shader_interface.glsl`, `lib/voxelization/lightVoxelization.glsl` | `SdotU = RS_SDOTU(dot(sunVec, upVec))`, so in space it's always noon and the star never dims to a sunset near the horizon |
| `shaders/lib/common.glsl` | In `RS_SPACE`: `timeAngle = 0.25` (noon) |
| `shaders/lib/moddedDimensions.glsl` | In `RS_SPACE`: night nebula (Milky Way) on |
| `shaders/lib/atmospherics/nightNebula.glsl` | In `RS_SPACE`: the nebula covers the whole sphere. The two hemisphere mappings are blended across the horizon. Split into `GetNightNebula` and `GetNightNebulaAt` |
| `shaders/program/deferred1.glsl` | Includes `celestialBodies.glsl` and calls `RS_DrawCelestialBodies` after the sky, before clouds |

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
| `texture` | Equirectangular map (2:1, longitude across, north pole at the top) in a resource pack. Scaled to 1024 x 512 |
| `atmosphere.height` | Thickness of the atmosphere in blocks |
| `atmosphere.density` | 1 is Earth-like |
| `atmosphere.color` | Scattering strength per colour channel |
| `clouds.altitude`, `clouds.thickness` | The shell, in blocks above the surface |
| `clouds.coverage`, `clouds.scale` | Relative to Unbound's own clouds |
| `clouds.speed` | Drift in blocks/s at the cloud base |

## Tuning

The constants at the top of `lib/rs/celestialBodies.glsl` set the overall look:

- `RS_LIGHT_INTENSITY`, `RS_STAR_DISC_INTENSITY`, `RS_STAR_GLOW_INTENSITY` and `RS_ATMOSPHERE_INTENSITY` set brightness.
- `RS_ATMOSPHERE_SAMPLES` and `RS_CLOUD_MAX_STEPS` set quality against cost.

Unbound's own cloud settings still apply: amount, size, speed, transparency and shading.
