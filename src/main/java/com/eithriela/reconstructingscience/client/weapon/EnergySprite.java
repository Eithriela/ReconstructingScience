package com.eithriela.reconstructingscience.client.weapon;

/** The shapes in {@code textures/effect/energy.png}: white, with their brightness in the alpha channel. */
enum EnergySprite {
    /** An ornate seal: rings, a hexagram, a scale and six nodes. */
    SIGIL_A(0, 0, 256, 256),
    /** Its counterpart: a broken ring, an eight-pointed star and four arrows. */
    SIGIL_B(256, 0, 256, 256),
    /** A shock wave: a thin front with filaments behind it. */
    SHOCK(512, 0, 256, 256),
    /** A star of light, as a bright source makes in a lens. */
    FLARE(768, 0, 256, 256),
    GLOW(0, 256, 128, 128),
    CORE(128, 256, 128, 128),
    RING(256, 256, 128, 128),
    /** A ring of six arcs around a thin one. */
    SEGMENTS(384, 256, 128, 128),
    HEXAGON(512, 256, 128, 128),
    /** A flying spark, its head at v = 1. */
    SPARK(640, 256, 128, 128),
    /** A drop with a long tail, its head at v = 1. */
    BOLT(768, 256, 128, 256),
    /** A horizontal streak of light. */
    STREAK(896, 256, 128, 128),
    PUFF_1(0, 384, 128, 128),
    PUFF_2(128, 384, 128, 128),
    PUFF_3(256, 384, 128, 128),
    PUFF_4(384, 384, 128, 128),
    // Cross-sections: the same along v.
    THREAD(512, 384, 128, 128),
    HAZE(640, 384, 128, 128),
    BEAM(896, 384, 128, 128),
    // Strips that repeat along v.
    /** Ragged streams of plasma. */
    PLASMA(0, 512, 128, 512),
    /** Long thin threads. */
    THREADS(128, 512, 128, 512),
    /** Three strands woven around each other. */
    BRAID(256, 512, 128, 512),
    /** Two bright packets, running toward v = 1. */
    PULSES(384, 512, 128, 512);

    private static final float ATLAS = 1024;
    static final EnergySprite[] PUFFS = {PUFF_1, PUFF_2, PUFF_3, PUFF_4};

    final float u0;
    final float v0;
    final float u1;
    final float v1;

    /** Half a pixel is left out on each side, so that filtering does not reach into the next shape. */
    EnergySprite(int x, int y, int width, int height) {
        u0 = (x + 0.5f) / ATLAS;
        v0 = (y + 0.5f) / ATLAS;
        u1 = (x + width - 0.5f) / ATLAS;
        v1 = (y + height - 0.5f) / ATLAS;
    }

    float v(float t) {
        return v0 + (v1 - v0) * t;
    }
}
