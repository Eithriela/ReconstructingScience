package com.eithriela.reconstructingscience.planet.site;

import com.eithriela.reconstructingscience.planet.PlanetType;

/** The kinds of places people, or whoever lived there, have left on planets. */
public enum SiteKind {
    CITY(80, 150, 12.0, "ruin", "scifi", "alien", "medieval"),
    VILLAGE(42, 72, 14.0, "hut", "alien"),
    CASTLE(38, 58, 16.0, "medieval", "temple"),
    OUTPOST(34, 52, 9.0, "scifi"),
    WRECK(34, 56, 18.0, "scifi"),
    TEMPLE(26, 54, 12.0, "temple", "ruin", "alien"),
    MONOLITHS(16, 40, 9.0, "alien", "temple"),
    DOMES(40, 70, 9.0, "scifi"),
    SPIRE(18, 28, 14.0, "alien", "medieval", "temple"),
    PROBE(9, 12, 6.0, "scifi");

    final int minRadius;
    final int maxRadius;
    /** How uneven the ground may be, as the largest difference in height across the site, times two. */
    final double slope;
    final String[] themes;

    SiteKind(int minRadius, int maxRadius, double slope, String... themes) {
        this.minRadius = minRadius;
        this.maxRadius = maxRadius;
        this.slope = slope;
        this.themes = themes;
    }

    /** How likely a planet of this type is to have such places. */
    double weight(PlanetType type) {
        if (type.habitable()) {
            return switch (this) {
                case CITY -> 2.2;
                case VILLAGE -> 3.0;
                case CASTLE -> 1.8;
                case TEMPLE -> 1.8;
                case SPIRE -> 1.0;
                case MONOLITHS -> 0.9;
                case DOMES, OUTPOST -> 0.7;
                case WRECK -> 0.6;
                case PROBE -> 0.2;
            };
        }
        return switch (this) {
            case OUTPOST -> 3.0;
            case PROBE -> 1.8;
            case WRECK -> 1.8;
            case DOMES -> type == PlanetType.MARTIAN || type == PlanetType.ICY || type == PlanetType.ROCKY ? 1.5 : 0.2;
            case MONOLITHS -> 1.2;
            case TEMPLE -> 0.6;
            case SPIRE -> 0.5;
            // Mars-like planets may have had oceans, and someone to build at them.
            case CITY -> type == PlanetType.MARTIAN ? 0.8 : 0.15;
            case CASTLE -> type == PlanetType.VOLCANIC ? 0.35 : 0.0;
            case VILLAGE -> 0.0;
        };
    }
}
