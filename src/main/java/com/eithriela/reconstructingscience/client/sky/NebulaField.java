package com.eithriela.reconstructingscience.client.sky;

import com.eithriela.reconstructingscience.space.BodyAppearance;
import net.minecraft.util.Mth;
import org.joml.Vector3d;

import java.util.List;
import java.util.Random;

/**
 * The 3D structure of a nebula, generated from its {@link BodyAppearance.Nebula} settings: how dense the gas is at each
 * point, from 0 (empty) to about 1 (the densest parts). Positions are in the nebula's own axes (y is the axis it turns
 * about) and in units of its radius, with the star at the origin. The same settings and seed always give the same
 * nebula. Immutable, so threads can share it; {@link NebulaVolume} samples it into the texture the shader pack reads.
 */
final class NebulaField {
    /** A planet, for the gaps it clears in an accretion disc. */
    record Planet(Vector3d position, double radius, double hillRadius) {
    }

    /** How far from the plane of an accretion disc a planet still clears a gap, as a share of its distance. */
    private static final double GAP_MAX_ELEVATION = 0.15;

    private final BodyAppearance.Nebula.Style style;
    private final NebulaNoise noise;
    /** Offsets the noise of each use, so they are unrelated. */
    private final float[] offset = new float[24];
    private final float inner;
    private final float haze;
    private final float turbulence;
    /** Noise frequency multiplier: smaller structures for a smaller structure scale. */
    private final float frequency;
    private final int arms;
    /** Accretion disc: distance and half width of each gap. */
    private final float[] gapRadius;
    private final float[] gapWidth;
    /** Veil: the direction its streaks run in, a unit vector. */
    private final float streakX;
    private final float streakY;
    private final float streakZ;

    NebulaField(BodyAppearance.Nebula nebula, long seed, List<Planet> planets) {
        style = nebula.style();
        noise = new NebulaNoise(seed);
        inner = (float) (nebula.resolvedInnerRadius() / nebula.radius());
        haze = (float) nebula.resolvedHaze();
        turbulence = (float) nebula.resolvedTurbulence();
        frequency = (float) (1.0 / nebula.structureScale());
        arms = nebula.arms();
        Random random = new Random(seed ^ 0x5DEECE66DL);
        for (int i = 0; i < offset.length; i++) {
            offset[i] = random.nextFloat() * 200F;
        }
        double azimuth = random.nextDouble() * Math.PI * 2;
        double height = random.nextDouble() - 0.5;
        double flat = Math.sqrt(1 - height * height);
        streakX = (float) (Math.cos(azimuth) * flat);
        streakY = (float) height;
        streakZ = (float) (Math.sin(azimuth) * flat);

        float[] radii = new float[planets.size()];
        float[] widths = new float[planets.size()];
        int count = 0;
        if (style == BodyAppearance.Nebula.Style.ACCRETION_DISC && nebula.planetGaps() > 0) {
            for (Planet planet : planets) {
                double distance = planet.position().length();
                if (distance <= 0 || Math.abs(planet.position().y) > GAP_MAX_ELEVATION * distance) {
                    continue;
                }
                // Wide enough for the planet and its rings, wider for heavy planets, but never most of the disc.
                double width = Math.max(3.0 * planet.radius(), 0.25 * planet.hillRadius());
                width = Math.min(width, 0.12 * distance) * nebula.planetGaps();
                radii[count] = (float) (Math.hypot(planet.position().x, planet.position().z) / nebula.radius());
                widths[count] = (float) (width / nebula.radius());
                count++;
            }
        }
        gapRadius = java.util.Arrays.copyOf(radii, count);
        gapWidth = java.util.Arrays.copyOf(widths, count);
    }

    /** Half the size of the box that holds the nebula, along its x and z axes, in units of its radius. */
    static float extentAcross(BodyAppearance.Nebula.Style style) {
        return style == BodyAppearance.Nebula.Style.BIPOLAR ? 0.66F : 1F;
    }

    /** Half the size of the box that holds the nebula, along its axis, in units of its radius. */
    static float extentAlong(BodyAppearance.Nebula.Style style) {
        return switch (style) {
            case ACCRETION_DISC -> 0.2F;
            case RING -> 0.55F;
            default -> 1F;
        };
    }

    /** Optical depth of one radius of the densest gas, at density 1. */
    static float opticalDepth(BodyAppearance.Nebula.Style style) {
        return switch (style) {
            case BUBBLE -> 32F;
            case ACCRETION_DISC -> 45F;
            case BIPOLAR -> 34F;
            case REMNANT -> 34F;
            case PILLARS -> 30F;
            case RING -> 14F;
            case VEIL -> 9F;
        };
    }

    /** How dense the gas is at a point. */
    float density(float x, float y, float z) {
        float r = Mth.sqrt(x * x + y * y + z * z);
        if (r >= 1F || r < inner * 0.5F) {
            return 0F;
        }
        float density = switch (style) {
            case BUBBLE -> bubble(x, y, z, r);
            case ACCRETION_DISC -> disc(x, y, z);
            case BIPOLAR -> bipolar(x, y, z);
            case REMNANT -> remnant(x, y, z, r);
            case PILLARS -> pillars(x, y, z, r);
            case RING -> ring(x, y, z);
            case VEIL -> veil(x, y, z, r);
        };
        // Cleared around the star, and nothing left at the edge of the volume.
        density *= smoothstep(inner * 0.5F, inner * 1.3F, r) * smoothstep(1F, 0.86F, r);
        return Mth.clamp(density, 0F, 1F);
    }

    /** A lumpy, broken shell with a sharp inside edge, and loose strands and clumps inside it. */
    private float bubble(float x, float y, float z, float r) {
        float warp = 0.16F * turbulence;
        float wx = x + warp * fbm(0, x, y, z, 2.1F, 3);
        float wy = y + warp * fbm(1, x, y, z, 2.1F, 3);
        float wz = z + warp * fbm(2, x, y, z, 2.1F, 3);

        float shellRadius = 0.7F + 0.13F * fbm(3, x / r, y / r, z / r, 1.3F, 3);
        float depth = r - shellRadius;
        float profile = depth < 0 ? gauss(depth / 0.03F) : (float) Math.exp(-depth / 0.075F);
        float cover = smoothstep(-0.2F, 0.45F, fbm(4, x, y, z, 1.6F, 3));
        float ridge = ridged(5, wx, wy, wz, 3F, 5);
        float shell = profile * cover * (4.5F * pow3(ridge) + 0.12F * ridge);

        // Strands: thin curves where the crests of two unrelated noises cross.
        float strand = strand(6, wx, wy, wz, 2.3F) * smoothstep(-0.1F, 0.45F, fbm(8, x, y, z, 1.7F, 2));
        float clump = smoothstep(0.45F, 0.95F, fbm(9, wx, wy, wz, 2.8F, 4));
        float inside = smoothstep(shellRadius + 0.12F, shellRadius - 0.1F, r);
        float loose = (0.9F * strand + 0.4F * clump) * (0.35F + 0.65F * inside) * smoothstep(0.1F, 0.45F, r);

        return shell + loose + hazeAt(x, y, z, 0.02F) * (0.25F + 0.75F * smoothstep(0.1F, shellRadius, r));
    }

    /** A flared disc of streaks and arms wound around the star, with the planets' gaps. */
    private float disc(float x, float y, float z) {
        float r = Mth.sqrt(x * x + z * z);
        if (r < 1.0e-4F) {
            return 0F;
        }
        float lnR = (float) Math.log(r);
        float angle = (float) Math.atan2(z, x);
        // Wound up by the inner parts orbiting faster: the angle at which a streak lies grows with ln r.
        float wound = angle + 3.6F * lnR;
        float cos = (float) Math.cos(wound);
        float sin = (float) Math.sin(wound);
        float broad = noise.fbm(cos * 1.1F * frequency + offset[0], sin * 1.1F * frequency + offset[1],
                lnR * 2.6F * frequency + offset[2], 4);
        float streaks = noise.ridged(cos * 1.3F * frequency + offset[3], sin * 1.3F * frequency + offset[4],
                lnR * 9F * frequency + 0.6F * broad + offset[5], 4);
        float arm = 1F;
        if (arms > 0) {
            float crest = 0.5F + 0.5F * (float) Math.cos(arms * (angle + 2.6F * lnR) + 1.6F * broad);
            arm = 0.12F + 1.05F * crest * crest;
        }
        float torn = 0.03F + 4F * pow3(streaks) * (1F + 0.6F * broad);
        float surface = arm * Mth.lerp(turbulence, 0.55F, torn);
        surface *= smoothstep(inner * 0.9F, inner * 1.7F, r) * smoothstep(1F, 0.72F, r) * (1.1F - 0.55F * r);

        float gaps = 1F;
        for (int i = 0; i < gapRadius.length; i++) {
            float distance = Math.abs(r - gapRadius[i]) / gapWidth[i];
            // Nearly empty, with a little gas piled up at each edge.
            gaps *= 0.015F + 0.985F * smoothstep(0.62F, 1.05F, distance) + 0.45F * gauss((distance - 1.25F) / 0.2F);
        }
        float height = (0.012F + 0.05F * (float) Math.pow(r, 1.25)) * (1F + 0.45F * broad);
        float layer = gauss(y / height);
        float puffs = 0.8F + 0.3F * fbm(6, x, y * 2F, z, 7F, 2);
        float halo = haze * 0.018F * gauss(y / (3.2F * height + 0.02F)) * smoothstep(inner, inner * 2F, r)
                * smoothstep(1F, 0.6F, r) * smoothstep(0.195F, 0.09F, Math.abs(y));
        return Math.max(surface, 0F) * gaps * layer * puffs + halo;
    }

    /** Two ribbed lobes along the axis, a dense ring around the waist. */
    private float bipolar(float x, float y, float z) {
        float warp = 0.09F * turbulence;
        float wx = x + warp * fbm(0, x, y, z, 2.6F, 3);
        float wy = y + warp * fbm(1, x, y, z, 2.6F, 3);
        float wz = z + warp * fbm(2, x, y, z, 2.6F, 3);
        float across = Mth.sqrt(wx * wx + wz * wz);
        float along = Math.abs(wy);

        float lobe = 0.05F + 0.62F * (float) Math.pow(along, 0.8) * (1F - 0.75F * smoothstep(0.45F, 1F, along));
        float depth = (across - lobe) / (0.02F + 0.09F * along);
        float profile = depth < 0 ? gauss(depth) : (float) Math.exp(-1.3F * depth);
        float ribs = 0.72F + 0.28F * Mth.sin(38F * along + 3F * fbm(3, x, y, z, 2F, 2));
        float ridge = ridged(4, wx, wy, wz, 3.2F, 5);
        float wall = profile * ribs * (0.05F + 0.25F * ridge + 2.2F * pow3(ridge)) * smoothstep(0.02F, 0.12F, along)
                * smoothstep(1F, 0.55F, along);

        float ringOffset = (across - 0.17F) / 0.055F;
        float waist = gauss(ringOffset) * gauss(wy / 0.045F) * (0.45F + 1.2F * ridge);
        float strand = 0.5F * strand(5, wx, wy, wz, 3F) * smoothstep(lobe * 1.1F, lobe * 0.6F, across);
        float filling = across < lobe * 1.15F ? 1F : (float) Math.exp(-(across - lobe * 1.15F) / 0.06F);
        return wall + waist + strand + hazeAt(x, y, z, 0.025F) * filling;
    }

    /** A crumpled shell of crossing filaments, with fingers reaching inwards. */
    private float remnant(float x, float y, float z, float r) {
        float nx = x / r;
        float ny = y / r;
        float nz = z / r;
        float crumple = 0.1F * fbm(0, nx, ny, nz, 2.2F, 3) + 0.09F * (ridged(1, nx, ny, nz, 4F, 3) - 0.4F);
        float rc = r + crumple * (0.6F + 0.8F * turbulence);
        float warp = 0.1F * turbulence;
        float wx = x + warp * fbm(2, x, y, z, 3.5F, 3);
        float wy = y + warp * fbm(3, x, y, z, 3.5F, 3);
        float wz = z + warp * fbm(4, x, y, z, 3.5F, 3);

        float zone = smoothstep(0.42F, 0.72F, rc) * smoothstep(0.95F, 0.86F, rc);
        float web = strand(5, wx, wy, wz, 3F) + 0.7F * strand(7, wx, wy, wz, 5.2F);
        float skin = gauss((rc - 0.84F) / 0.022F) * (0.03F + 1.7F * pow3(ridged(9, wx, wy, wz, 3.8F, 4)));
        // Fingers: patches of the sky where the debris reaches further in.
        float finger = smoothstep(0.25F, 0.7F, fbm(10, nx, ny, nz, 5F, 3)) * smoothstep(0.35F, 0.6F, r)
                * smoothstep(0.86F, 0.7F, r) * pow3(ridged(11, wx, wy, wz, 5F, 3));
        float cover = 0.2F + 0.8F * smoothstep(-0.4F, 0.4F, fbm(12, x, y, z, 1.6F, 2));
        return (1.6F * web * zone + skin + finger) * cover
                + hazeAt(x, y, z, 0.015F) * smoothstep(0.96F, 0.8F, rc);
    }

    /** Thick walls around the system, with pillars left standing where the gas was dense, pointing at the star. */
    private float pillars(float x, float y, float z, float r) {
        float nx = x / r;
        float ny = y / r;
        float nz = z / r;
        float warp = 0.07F * turbulence;
        float wx = x + warp * fbm(0, x, y, z, 4F, 3);
        float wy = y + warp * fbm(1, x, y, z, 4F, 3);
        float wz = z + warp * fbm(2, x, y, z, 4F, 3);

        // How far in the wall stands in each direction; it changes slowly with distance, so the pillars bend a little.
        float broad = fbm(3, nx + 0.25F * x, ny + 0.25F * y, nz + 0.25F * z, 1.5F, 2);
        float fine = fbm(4, nx + 0.2F * wx, ny + 0.2F * wy, nz + 0.2F * wz, 4.2F, 4);
        float peak = Mth.clamp(fine + 0.35F * broad, 0F, 1F);
        float wall = 0.86F - 0.12F * broad - 0.62F * (float) Math.pow(peak, 1.3);
        float depth = r - Math.max(wall, inner * 1.05F);
        float body = smoothstep(-0.005F, 0.05F, depth);
        float texture = ridged(5, wx, wy, wz, 3.4F, 5);
        float billow = 0.5F + 0.5F * fbm(6, wx, wy, wz, 3F, 4);
        float dense = body * (0.1F + 0.7F * billow * billow + 1.1F * texture * texture);
        // Gas streaming off the walls towards the middle.
        float evaporating = 0.1F * gauss(Math.min(depth, 0F) / 0.05F) * (0.4F + texture);
        return dense + evaporating + hazeAt(x, y, z, 0.013F);
    }

    /** A thick ring around the equator, soft outside, with knots at its inner edge and faint gas across it. */
    private float ring(float x, float y, float z) {
        float warp = 0.14F * turbulence;
        float wx = x + warp * fbm(0, x, y, z, 2.3F, 3);
        float wy = y + warp * fbm(1, x, y, z, 2.3F, 3);
        float wz = z + warp * fbm(2, x, y, z, 2.3F, 3);
        float across = Mth.sqrt(wx * wx + wz * wz);
        float depth = across - 0.6F;
        float profile = depth < 0 ? gauss(depth / 0.09F) : gauss(depth / 0.2F);
        profile *= gauss(wy / (0.09F + 0.12F * across));
        float ridge = ridged(3, wx, wy, wz, 2.8F, 5);
        // Streaks radiating from the star.
        float length = Math.max(Mth.sqrt(x * x + y * y + z * z), 1.0e-4F);
        float rays = 0.7F + 0.45F * fbm(4, x / length, y / length, z / length, 5F, 3);
        float body = profile * rays * (0.12F + 0.4F * ridge + 1.7F * pow3(ridge));
        float knots = gauss((depth + 0.1F) / 0.06F) * gauss(wy / 0.12F)
                * smoothstep(0.35F, 0.75F, fbm(5, x, y, z, 6.5F, 3));
        float filling = hazeAt(x, y, z, 0.025F) * gauss(y / 0.25F) * smoothstep(0.05F, 0.5F, across) * smoothstep(0.98F, 0.6F, across);
        return body + 0.8F * knots + filling;
    }

    /** Sheets and streaks drawn out along one direction. */
    private float veil(float x, float y, float z, float r) {
        // Squashing the noise along the streaks stretches them.
        float along = x * streakX + y * streakY + z * streakZ;
        float sx = x - 0.85F * along * streakX;
        float sy = y - 0.85F * along * streakY;
        float sz = z - 0.85F * along * streakZ;
        float warp = 0.16F * turbulence;
        float wx = sx + warp * fbm(0, sx, sy, sz, 1.6F, 3);
        float wy = sy + warp * fbm(1, sx, sy, sz, 1.6F, 3);
        float wz = sz + warp * fbm(2, sx, sy, sz, 1.6F, 3);
        float sheets = pow3(ridged(3, wx, wy, wz, 2.6F, 4));
        float streaks = pow3(ridged(4, wx, wy, wz, 7F, 3));
        float cover = smoothstep(-0.25F, 0.5F, fbm(5, x, y, z, 1.5F, 3));
        float body = cover * (3.2F * sheets * (0.15F + 1.2F * streaks) + 1.3F * streaks * streaks);
        return body * smoothstep(1F, 0.5F, r) + hazeAt(x, y, z, 0.025F);
    }

    /** Thin gas everywhere, a little uneven. {@code amount} is its density at a haze of 1. */
    private float hazeAt(float x, float y, float z, float amount) {
        return haze * amount * Math.max(0F, 1F + 0.8F * fbm(20, x, y, z, 1.8F, 3));
    }

    /** Thin curves: high where the crests of two unrelated noises cross. Uses offsets {@code use} and use + 1. */
    private float strand(int use, float x, float y, float z, float scale) {
        float a = 1F - Math.min(1F, Math.abs(noise.noise(x * scale * frequency + offset[use],
                y * scale * frequency + offset[use + 1], z * scale * frequency + offset[use + 2])) * 2F);
        float b = 1F - Math.min(1F, Math.abs(noise.noise(x * scale * 1.13F * frequency + offset[use + 3],
                y * scale * 1.13F * frequency + offset[use + 4], z * scale * 1.13F * frequency + offset[use + 5])) * 2F);
        float crossing = a * b;
        crossing *= crossing;
        crossing *= crossing;
        return crossing * (0.45F + 0.8F * ridged(use, x, y, z, scale * 3F, 2));
    }

    private float fbm(int use, float x, float y, float z, float scale, int octaves) {
        float f = scale * frequency;
        return noise.fbm(x * f + offset[use], y * f + offset[use + 1], z * f + offset[use + 2], octaves);
    }

    private float ridged(int use, float x, float y, float z, float scale, int octaves) {
        float f = scale * frequency;
        return noise.ridged(x * f + offset[use], y * f + offset[use + 1], z * f + offset[use + 2], octaves);
    }

    private static float gauss(float x) {
        return x * x > 20F ? 0F : (float) Math.exp(-x * x);
    }

    private static float pow3(float x) {
        return x * x * x;
    }

    /** 0 at edge0, 1 at edge1, smooth between; edge0 may be above edge1 for a falling edge. */
    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0F, 1F);
        return t * t * (3F - 2F * t);
    }
}
