# Space shader for Complementary Unbound + Euphoria Patches

`rs-space.patch` turns a copy of **Complementary Unbound r5.10.1 + Euphoria Patches 1.11.7** into a pack that draws
the space dimensions (star systems such as `reconstructingscience:sol`) properly, and gives the Overworld a Karman line:

- One black night sky all around, with no horizon. Two skybox styles, set by **Atmosphere > Space Skybox Style**
  (`RS_SKYBOX_STYLE`): **Complementary** (default), Unbound's stars and Milky Way (night nebula), or **Solas**, the stars
  and Milky Way band of Solas Shader V3.3.
- Every star and planet from the datapack drawn as a perfect sphere at its position and radius.
- Planets lit by their own nearest star, so planets on opposite sides of a star each face it correctly. Planets eclipse each other.
- Unbound's volumetric clouds wrapped around each planet in a spherical shell, drifting about the planet's y axis.
- An atmosphere glow with haze, and light shafts from the clouds' shadows.
- Shadows and lighting of ships and blocks in space come from the star. The mod's Iris mixin aims the shadow map at it.
- In the Overworld (`world0`), above the Karman line at y 500 the sky fades smoothly to black, reaching it at y 1500
  (y 200 and 700 in the r5.9.3 patch; ships leave for space at y 2000). The night skybox shows through as it fades,
  by day too, below the horizon and through rain, and light shafts fade out with the air. The Overworld's night sky on
  the ground is the selected space skybox style as well: with **Complementary** the night nebula is always on, with
  **Solas** the Solas stars and Milky Way replace Unbound's stars and the nebula.
- r5.9.3 patch only: generated planets with hardly any air (drawn by `world0` too) have that black sky from the ground
  up, and no clouds. The pack knows them by Iris's `cloudHeight`, which is NaN there.

All other dimensions compile exactly as before: every change is behind `#ifdef RS_SPACE` or `#ifdef RS_OVERWORLD`
(`world0`, defined in `lib/common.glsl`). The only exceptions are the `RS_SDOTU(x)` and `RS_KARMAN_REVEAL(x)`
wrappers, which are just `(x)` elsewhere, and the `RS_SKYBOX_STYLE` option (in the r5.9.3 patch also `RS_NEBULAE`),
which nothing else reads. `world0` is also the fallback for modded dimensions without their own folder in
`dimension.properties`, so those get the Karman line too.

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
| `shaders/dimension.properties` | `dimension.world_rs_space = ...`: every star system dimension. The r5.9.3 patch lists all 100 systems in `star_map.json`. The r5.10.1 patch still lists only `space` and `proximacentauri`, which no longer exist, so it draws no current system. A new star system has to be added here too, or Iris draws it with the Overworld (`world0`) shaders |
| `shaders/shaders.properties` | `customTexture.rsCelestialData` and `customTexture.rsPlanetAtlas` (the mod's dynamic textures), `customTexture.rsMilkyWay` (the Solas Milky Way), `RS_SKYBOX_STYLE` in the Atmosphere screen, and `program.world_rs_space/...enabled=false` next to every `program.world_space/...` toggle |
| `shaders/lib/util/commonFunctions.glsl` | In `RS_SPACE`: includes `celestialData.glsl`, makes `GetSunVector()` point at the star, and defines `RS_SDOTU` |
| `shaders/program/*.glsl`, `photonics/shader_interface.glsl`, `lib/voxelization/lightVoxelization.glsl` | `SdotU = RS_SDOTU(dot(sunVec, upVec))`, so in space it's always noon and the star never dims to a sunset near the horizon |
| `shaders/lib/common.glsl` | The `RS_SKYBOX_STYLE` option (1 Complementary, 2 Solas). In `RS_SPACE`: `timeAngle = 0.25` (noon). Defines `RS_OVERWORLD` in `world0`, where it sets `NIGHT_NEBULAE` from the skybox style, and the Karman line: `RS_KARMAN_LINE`, `RS_KARMAN_TOP`, `rsKarmanFactor` (0 below the line, 1 at the top; in the r5.9.3 patch also 1 where `cloudHeight` is NaN) and `RS_KARMAN_REVEAL(x)` (`mix(x, 1.0, rsKarmanFactor)`) |
| `shaders/lang/en_US.lang` | Name, description and values of `RS_SKYBOX_STYLE` |
| `shaders/lib/atmospherics/sky.glsl` | In `RS_OVERWORLD`: `GetSky` and `GetLowQualitySky` fade by `1 - rsKarmanFactor`, so the sky, border fog and sky reflections go black together |
| `shaders/lib/atmospherics/clouds/mainClouds.glsl` | r5.9.3 patch only. In `RS_OVERWORLD`: `GetClouds` returns no clouds where `cloudHeight` is NaN |
| `shaders/lib/atmospherics/stars.glsl` | In `RS_OVERWORLD`: `GetStarCoord` uses the both-hemispheres mapping (the same above the horizon), and the day, rain and below-horizon visibility of the stars go through `RS_KARMAN_REVEAL` |
| `shaders/lib/atmospherics/volumetricLight/volumetricLight.glsl` | In `RS_OVERWORLD`, out of water: light shafts fade by `1 - rsKarmanFactor` |
| `shaders/lib/materials/materialMethods/reflectionBackground.glsl` | In `RS_OVERWORLD` with the Solas style: reflected stars are the Solas sky (not in Voxy's programs) |
| `shaders/program/gbuffers_skybasic.glsl` | In `RS_OVERWORLD` with the Solas style: `RS_GetOverworldSolasSky` instead of Unbound's stars |
| `shaders/lib/moddedDimensions.glsl` | In `RS_SPACE`: night nebula (Milky Way) on, or off for the Solas style |
| `shaders/lib/atmospherics/nightNebula.glsl` | In `RS_SPACE`: the nebula covers the whole sphere. The two hemisphere mappings are blended across the horizon. Split into `GetNightNebula` and `GetNightNebulaAt`. In `RS_OVERWORLD`: the same mappings (turning with the stars), blended just below the horizon so the sky above it is unchanged, and the night, rain and horizon factors go through `RS_KARMAN_REVEAL` |
| `shaders/program/deferred1.glsl` | Includes `celestialBodies.glsl` and calls `RS_DrawCelestialBodies` after the sky, before clouds. For the Solas style, `GetSpaceStars` returns `RS_GetSolasSky` instead of Unbound's stars. In `RS_OVERWORLD`: far terrain hidden by border fog gets the stars added like in space, times `rsKarmanFactor`, so it doesn't turn into a starless black patch at altitude |

## How the mod talks to the shader

Iris has no way for a mod to set uniforms. Instead, every frame the mod (`client/sky/CelestialShaderData`) writes a
32 x 12 texture, `reconstructingscience:dynamic/celestial_data`:

- Row 0 is a header: body count, primary star, time and a magic number.
- Rows 1 to 8 hold up to 8 bodies, farthest first, so the shader draws them back to front.
- Row 9 holds the jump to hyperspace (see below). Only the r5.9.3 patch reads it.
- Rows 10 and 11 hold the nebula of the star system (see below). Only the r5.9.3 patch reads them.
- Each texel is one number in 32-bit fixed point (8 fractional bits).

Positions are absolute. The shader subtracts the camera position itself.

Planet surface textures go into `reconstructingscience:dynamic/planet_atlas` (`client/sky/PlanetTextureAtlas`), and
the look of ring systems into `reconstructingscience:dynamic/ring_profiles` (`client/sky/RingProfiles`, see Rings
below), and the shape of the star system's nebula into `reconstructingscience:dynamic/nebula_volume`
(`client/sky/NebulaTexture`, see Nebulae below).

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
| `rings` | Planets only: a ring system. Drawn only by the r5.9.3 patch, see Rings below |
| `nebula` | Stars only: a nebula around the star. Drawn only by the r5.9.3 patch, see Nebulae below |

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
(1500, where it is black) in `lib/common.glsl`. The r5.9.3 patch uses 200 and 700.

The constants at the top of `lib/rs/celestialBodies.glsl` set the overall look:

- `RS_LIGHT_INTENSITY`, `RS_STAR_DISC_INTENSITY`, `RS_STAR_GLOW_INTENSITY` and `RS_ATMOSPHERE_INTENSITY` set brightness.
- `RS_ATMOSPHERE_SAMPLES` and `RS_CLOUD_MAX_STEPS` set quality against cost.

Unbound's own cloud settings still apply: amount, size, speed, transparency and shading.

The Solas style has its own constants at the top of `lib/rs/solasSky.glsl`: `RS_SOLAS_SKY_INTENSITY` for overall
brightness, and Solas's own Milky Way brightness, star brightness and star amount.

## Hyperspace (`rs-space-r5.9.3.patch` only)

The r5.9.3 patch also draws the jump to hyperspace of a ship that a Warp Core sends to another star system
(`space/WarpDrive` on the server, `client/HyperspaceClient` on the client):

1. **Entering**, 3 s: the whole sky stretches outward from the point the ship heads for until the stars are long
   streaks, then a flash.
2. **Hyperspace**, 10 s: a swirling blue tunnel along the way the ship heads. Meanwhile the server loads the chunks where the ship will arrive, and
   at the end moves it there. In the last 0.6 s a light grows at the end of the tunnel. The tunnel lasts until the
   ship is loaded at the destination.
3. **Exiting**, 0.5 s: a flash, then stage 1 backwards, revealing the new star system.

The way the ship heads, the axis, is the forward direction of its Control Seat when the warp began (the seat bound
to a Control Terminal if there are several, then the one nearest the Warp Core; without one, the way the player aboard
nearest the core looks). It is the same for everyone aboard and stays fixed in space, so players can look around: to
the side the streaks run across the screen, and behind the player they run away towards the opposite point and the
tunnel fades into the dark.

Hyperspace covers everything but the player's own ship and hand: stars, planets, other ships and blocks. The ship,
its glass included, stays in front of it. The mod gives the shader up to 4 world-space boxes around the sub-levels of
the ship, and the shader keeps whatever geometry is inside them. The jump is only drawn in star systems
(`world_rs_space`). Started from a planet's surface, it shows only its exit. Without this pack nothing is drawn, and
the warp still takes 13 s.

With Euphoria Patcher installed, the game stalls for about a second when the ship arrives: on a change of dimension
Euphoria Patcher rebuilds the pack for the new dimension ("Lean dimension swap unavailable - falling back to full Iris
reload" in its debug log). The light at the end of the tunnel is there so that the stalled frame is a bright glow,
which the exit's flash then continues. (`compat/iris/IrisCurrentDimensionMixin` already stops Iris's own pipeline
reload between star systems.)

New files:

| File | What it is |
| --- | --- |
| `shaders/lib/rs/hyperspace.glsl` | Reads the jump from row 9 of the data texture. The ship boxes, the streak filter, the tunnel, and `RS_DrawHyperspace`, which puts them over the scene |
| `shaders/program/rs_hyperspaceStreaks.glsl` | `prepare2` and `prepare3`: the first two steps of the streak filter |
| `shaders/world_rs_space/prepare1.*` | `deferred1.glsl` with `RS_HYPERSPACE_SKY`: draws the whole sky (stars, nebula, bodies) into `colortex15`, also where the scene will hide it |
| `shaders/world_rs_space/prepare2.*`, `prepare3.*` | `rs_hyperspaceStreaks.glsl` with `RS_STREAK_PASS` 0 and 1 |

Edited files:

| File | Change |
| --- | --- |
| `shaders/program/deferred1.glsl` | Includes `hyperspace.glsl`. A sky-only `main` for `RS_HYPERSPACE_SKY` (`prepare1`), whose vertex shader draws nothing while the streaks don't show. `RS_DrawHyperspace` before the output, and no `RS_DrawCelestialBodies` while hyperspace covers everything |
| `shaders/program/gbuffers_water.glsl` | In `RS_SPACE`: translucent geometry outside the player's ship is discarded while hyperspace covers it |

The streaks: every point of the sky is drawn out into a streak away from the axis, towards the opposite point, fading
along its length. `prepare2`, `prepare3` and `deferred1` each take the brightest of 16 taps on the great circle from
the pixel's direction to the axis, at steps of 1/16³, 1/16² and 1/16 of the streak length, measured in log tan(angle
from the axis / 2). Scaling that tangent keeps the axis and the opposite point fixed, and near the axis it is the same
as zooming the screen; on screen the streaks are straight lines through the point the axis is at. Together that is
the brightest of 4096 taps, so even a one-pixel star makes an unbroken streak. The filter can only stretch what
`colortex15` holds, so while the axis is off screen `prepare1` draws the sky wider than the screen, up to
`RS_STREAK_MARGIN` (2) times, as the streaks grow (`RS_StreakScale`). That sky is coarser, so the streaks are a little
softer then, and streaks from stars beyond that margin are missing. When no jump is under way, the vertex shaders of
`prepare1` to `prepare3` put their triangle off screen, so they cost nothing.

Row 9 of the data texture: cover (0 to 1, how much of hyperspace is drawn over everything but the ship), stretch,
tunnel, flash, clock (seconds since the warp began), the number of ship boxes, then 6 columns per box (min x, y, z,
max x, y, z in world coordinates), then in columns 30 and 31 the axis as azimuth (from +x towards +z) and elevation in
degrees.

The tuning constants are at the top of `lib/rs/hyperspace.glsl`: `RS_STREAK_LENGTH` (at full stretch a streak reaches
e³ = 20 times as far from the axis as its star, near the axis), `RS_STREAK_FADE`, `RS_STREAK_GAIN`,
`RS_STREAK_MARGIN`, the streak tint and flash colours, and the tunnel's `RS_TUNNEL_SPEED`, `RS_TUNNEL_TWIST` and
`RS_TUNNEL_SPIN`. The timing is the mod's: `WarpDrive.ENTER_TICKS` and `HYPERSPACE_TICKS`, and the curves in
`HyperspaceClient`.

## Rings (`rs-space-r5.9.3.patch` only)

A planet can have a ring system, set in the `appearance` of its body file:

```json
"rings": {
  "inner_radius": 3300,
  "outer_radius": 6100,
  "inclination": 18,
  "tilt_direction": 35,
  "style": "banded",
  "color": [0.66, 0.6, 0.53],
  "outer_color": [0.84, 0.79, 0.7],
  "color_variation": 0.35,
  "opacity": 0.9,
  "bands": 48,
  "divisions": 2,
  "gaps": [{ "radius": 5650, "width": 40 }]
}
```

| Field | Meaning | Default |
| --- | --- | --- |
| `inner_radius`, `outer_radius` | Where the rings begin and end, in blocks from the planet's centre | required |
| `inclination` | Tilt of the ring plane from the planet's equator (the xz plane), in degrees | 0 |
| `tilt_direction` | The direction in which the rings rise highest above the equator, in degrees from +x towards +z | 0 |
| `style` | `banded`, `ringlets`, `diffuse` or `uniform`, see below | `banded` |
| `color` | Colour of the ring material; at the inner edge if `outer_color` is given | `[0.82, 0.76, 0.66]` |
| `outer_color` | Colour at the outer edge. The colour blends across the width | `color` |
| `color_variation` | How much colour and brightness change from band to band, 0 to 1 | 0.3 |
| `opacity` | How much light the densest part blocks, seen face-on, 0 to 1 | per style |
| `bands` | How many bands, or separate ringlets, across the width | per style |
| `divisions` | How many dark gaps split the rings, at places picked by the seed | per style |
| `gaps` | Gaps at given places, in addition to the divisions: `radius` and `width` in blocks | none |
| `dust` | How much of the material is fine dust, 0 to 1. Dust scatters light forward, so dusty rings are faint until seen against their star. Icy rings are brightest with the star behind the viewer | per style |
| `seed` | Picks the random parts of the pattern | from the body's id |

| Style | Look | `opacity` | `bands` | `divisions` | `dust` |
| --- | --- | --- | --- | --- | --- |
| `banded` | Broad, dense rings of many fine bands, in zones of different density split by the divisions, the innermost zone faint (Saturn) | 0.85 | 40 | 2 | 0.05 |
| `ringlets` | A few narrow, sharp, separate ringlets with nearly empty space between them, the outermost the broadest (Uranus) | 0.9 | 9 | 0 | 0.1 |
| `diffuse` | A faint, smooth sheet of dust: a brighter main ring, a halo inside it and a long fading outer part (Jupiter) | 0.2 | 5 | 0 | 0.85 |
| `uniform` | One even sheet with soft edges and only faint streaks | 0.7 | 12 | 0 | 0.2 |

The default seed comes from the body's id, so a planet keeps its pattern while its other settings are tuned.

How it works:

- The mod generates each ring system's pattern once (`client/sky/RingPattern`): its colour and face-on opacity at
  1024 radii across its width. `client/sky/RingProfiles` writes it into a row of the 2048 x 8 texture
  `reconstructingscience:dynamic/ring_profiles`, followed by 7 ever more blurred copies: level k is 1024 / 2^k texels
  wide and starts at x = 2048 - 2048 / 2^k. Alpha holds the square root of the opacity, which keeps faint dust rings
  precise. Columns 21 to 26 of the planet's row in the data texture hold the radii, inclination, tilt direction, the
  row and the dust.
- The shader (`lib/rs/rings.glsl`, used by `lib/rs/celestialBodies.glsl`) draws the rings as a flat plane through the
  planet's centre, so a pixel costs one plane intersection and two texture reads. It reads the blurred level that
  matches the size of a pixel on the rings, so fine bands don't shimmer in the distance.
- The rings are a layer of particles that scatters starlight once. From the lit side they reflect it. From the other
  side light diffuses through them, so thin parts glow and dense parts are dark. At a slant they hide more of what lies
  behind them, and edge-on they shrink to a line. Rings are brightest when their star stands well above their plane: a
  star only a few degrees above it lights them weakly, as on Saturn near its equinox, so set `inclination` and
  `tilt_direction` with the star's direction in mind.
- The planet's shadow falls on the rings behind it. Its edge is soft over the star's apparent size, and reddened where
  the starlight passes through the atmosphere.
- The rings' shadow falls on the surface, the clouds and the air, with light shafts through the gaps. It is as sharp
  as the star's apparent size allows: the shader reads the blurred level that matches the penumbra. The lower the star
  over the rings, the darker and wider the shadow.
- Clouds and atmosphere are drawn in two parts, behind the rings and in front of them, so rings inside a planet's air
  are hazed only by the air in front of them. Other planets eclipse the rings too.
- The hyperspace jump streaks the rings like the rest of the sky: `prepare1` draws the bodies with the same function.

New file: `shaders/lib/rs/rings.glsl`. Edited: `shaders.properties` (`customTexture.rsRingProfiles`),
`lib/rs/celestialData.glsl` (the ring columns) and `lib/rs/celestialBodies.glsl`. `RS_RING_INTENSITY`, at the top of
`lib/rs/celestialBodies.glsl`, sets how bright the rings are.

## Nebulae (`rs-space-r5.9.3.patch` only)

A star can have a nebula: a cloud of gas and dust around it that fills its star system. It is set in the `appearance`
of the star's body file. Star systems whose stars have no `nebula` block have none.

```json
"nebula": {
  "style": "bubble",
  "radius": 60000,
  "density": 1.0,
  "haze": 0.2,
  "turbulence": 0.7,
  "structure_scale": 1.0,
  "colors": [[0.35, 0.65, 1.0], [0.95, 0.4, 0.7], [1.0, 0.3, 0.2]],
  "seed": 5
}
```

Only `radius` is required.

| Field | Meaning | Default |
| --- | --- | --- |
| `style` | The kind of structure, see below | `bubble` |
| `radius` | How far the nebula reaches from the star's centre, in blocks (100 to 1,000,000) | required |
| `inner_radius` | The star has cleared the gas out to about this distance from its centre, in blocks | per style |
| `density` | How thick the gas is, 0 to 20. 1 suits the style: dense parts nearly opaque, thin ones translucent | 1 |
| `haze` | How much thin gas fills the space between the structures, 0 to 1. It shows the light shafts and the shadows of planets | per style |
| `turbulence` | How torn the structures are, from 0 (smooth) to 1 (ragged and wispy) | per style |
| `structure_scale` | Size of the clumps and strands, 0.1 to 10 | 1 |
| `colors` | The palette: 1 to 4 colours, from the inside of the nebula to its outer edge | per style |
| `glow` | How much light the gas gives off by itself where starlight reaches it, 0 to 10. 0 only scatters starlight | per style |
| `shadow_strength` | How strongly the gas blocks the star's light from what lies behind it, 0 to 10. 0 is no shadows, 1 is as strong as the gas looks from the side | per style |
| `inclination` | Tilt of the nebula's axis from the y axis, in degrees | 0 |
| `tilt_direction` | The direction in which its equator rises highest, in degrees from +x towards +z | 0 |
| `rotation_speed` | How fast it turns about its axis, in degrees per minute | per style |
| `arms` | `accretion_disc` only: number of spiral arms, 0 to 12 | 2 |
| `planet_gaps` | `accretion_disc` only: width of the gaps the planets have cleared. 1 is the usual width, 0 is none | 1 |
| `seed` | Picks the random parts of the structure | from the star's id |

| Style | Structure | `inner_radius` | `haze` | `turbulence` | `glow` | `shadow_strength` | `rotation_speed` |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `bubble` | A primordial cloud whose inside has collapsed into the star: a broken outer shell, with loose clumps and strands around the system | 0.12 | 0.2 | 0.7 | 0.25 | 0.5 | 0 |
| `accretion_disc` | A flat disc swirling around the star in spiral arms, with gaps where the planets have cleared their orbits | 0.1 | 0.25 | 0.5 | 0.2 | 0.12 | 1.5 |
| `bipolar` | An hourglass: two lobes blown out along the axis from a dense, dark ring around the star's equator | 0.06 | 0.25 | 0.45 | 0.5 | 0.5 | 0 |
| `remnant` | The debris of an explosion: a crumpled shell woven from thin, glowing filaments | 0.1 | 0.2 | 0.8 | 0.9 | 0.5 | 0 |
| `pillars` | A star-forming cloud: thick walls all around, eroded by the star into pillars that point at it | 0.3 | 0.3 | 0.55 | 0.35 | 0.6 | 0 |
| `ring` | A thick, soft ring of gas around the star's equator, with a faint filling (the Ring Nebula) | 0.05 | 0.3 | 0.4 | 0.7 | 0.5 | 0 |
| `veil` | Thin, translucent sheets and streaks of dust drifting past the star (the Pleiades) | 0.05 | 0.4 | 0.35 | 0.05 | 0.6 | 0 |

`inner_radius` is given here as a share of `radius`. A star system draws one nebula: if several of its stars have one,
the largest. The planets' gaps in an `accretion_disc` follow the planets' distances from the star, their radii and
their Hill spheres, so they move with the body files.

**Atmosphere > Star System Nebulae** (`RS_NEBULAE`) sets the quality: OFF, Low, Medium (default) or High. OFF removes
the pass and all of the nebula code when the shaders compile, so every program is the same as in the pack without
nebulae, and the mod neither generates nor uploads anything. The game then runs as it did before nebulae were added.

How it works:

- The mod generates the nebula once from its settings and seed, in the background, in about a second
  (`client/sky/NebulaField` is the density of the gas for each style, `client/sky/NebulaVolume` samples it into about
  144³ voxels). For each voxel it also works out how much of the star's light gets through the gas in between: that is
  what gives the gas its shadows and light shafts. `client/sky/NebulaTexture` uploads the result as slices side by
  side in one 2D texture, about 1750 x 2280, a part per frame, and then fades the nebula in. A Warp Core's jump
  prepares the nebula of the system it goes to. The mod does all this only while a shader reads the texture.
- The pass `deferred` (`program/rs_nebula.glsl`) marches rays through the volume at half resolution: once up to where
  the ray passes the star, and once from there on. The two pictures go side by side into the lower half of
  `colortex14`, which the space programs don't otherwise use. (This version of Iris has only 16 colour textures, so
  there is no `colortex16` to give them.) Without a nebula in the star system the vertex shader puts the triangle off
  screen.
- `lib/rs/celestialBodies.glsl` puts the two pictures over the sky, behind and in front of the star. For each planet
  it works out how much of the nebula is in front of it, so planets sink into the gas with distance. Blocks and ships
  get the haze up to their own distance.
- Starlight on planets, their clouds, atmospheres and rings is dimmed and reddened by the gas between them and the
  star, and so is the light on blocks and ships at the camera (`lib/lighting/mainLighting.glsl`).
- Planets and their rings cast shadows into the gas, seen as dark shafts pointing away from the star.
- The hyperspace jump streaks the nebula like the rest of the sky: `prepare1` marches it by itself, in fewer steps.

Row 10 of the data texture holds the star, the light, the size, the rotation and the layout of the volume, and row 11
the palette and the gas at the camera (the `NB_*` columns in `lib/rs/celestialData.glsl`).

New files: `shaders/lib/rs/nebula.glsl`, `shaders/program/rs_nebula.glsl` and `shaders/world_rs_space/deferred.*`.
Edited: `shaders.properties` (`customTexture.rsNebulaVolume`, the option, and the pass's
`program.world_rs_space/deferred.enabled`), `lang/en_US.lang`, `lib/common.glsl` (`RS_NEBULAE`),
`lib/lighting/mainLighting.glsl`, `lib/rs/celestialData.glsl` and `lib/rs/celestialBodies.glsl`. The tuning constants
are at the top of `lib/rs/nebula.glsl`: steps per quality, how bright the scattered light and the glow are, and the
light left in the darkest gas.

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
