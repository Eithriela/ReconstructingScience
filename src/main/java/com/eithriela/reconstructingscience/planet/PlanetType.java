package com.eithriela.reconstructingscience.planet;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** What kind of world a planet is. Decides which terrain, biomes, rocks, plants, ores and structures it can get. */
public enum PlanetType implements StringRepresentable {
    /** Frozen through, no life: ice sheets, cryo-deserts, ice spires. */
    ICY("icy", false),
    /** Cold but alive: snowfields, taiga, frozen lakes. */
    SNOWY("snowy", true),
    /** A global ocean, frozen over in large parts. */
    FROZEN_OCEAN("frozen_ocean", true),
    ALPINE("alpine", true),
    TERRESTRIAL("terrestrial", true),
    OCEAN("ocean", true),
    TROPICAL("tropical", true),
    SWAMP("swamp", true),
    SAVANNA("savanna", true),
    ARID("arid", true),
    /** Rust deserts under a thin atmosphere. */
    MARTIAN("martian", false),
    /** Airless or nearly so: regolith, craters, bare rock. */
    ROCKY("rocky", false),
    VOLCANIC("volcanic", false),
    /** Crushing, corrosive atmosphere, like Venus. */
    TOXIC("toxic", false);

    public static final Codec<PlanetType> CODEC = StringRepresentable.fromEnum(PlanetType::values);

    private final String name;
    private final boolean habitable;

    PlanetType(String name, boolean habitable) {
        this.name = name;
        this.habitable = habitable;
    }

    /** Whether plants, animals and people live there. */
    public boolean habitable() {
        return habitable;
    }

    public boolean frozen() {
        return this == ICY || this == SNOWY || this == FROZEN_OCEAN;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
