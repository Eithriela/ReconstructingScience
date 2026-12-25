package com.eithriela.reconstructingscience.planet.site;

/** The footprint of a building. */
enum Shape {
    ROUND, SQUARE, OCTAGON, HEXAGON, DIAMOND, CROSS, STAR, TRIANGLE;

    /** The size the shape needs to just contain the point: a point is inside a footprint of radius r if this is at most r. */
    double reach(double u, double v) {
        double au = Math.abs(u);
        double av = Math.abs(v);
        return switch (this) {
            case ROUND -> Math.sqrt(u * u + v * v);
            case SQUARE -> Math.max(au, av);
            case OCTAGON -> Math.max(Math.max(au, av), (au + av) * 0.7071);
            case HEXAGON -> Math.max(av, au * 0.866 + av * 0.5);
            case DIAMOND -> (au + av) * 0.78;
            case CROSS -> Math.min(Math.max(au, av * 2.1), Math.max(au * 2.1, av));
            case STAR -> Math.sqrt(u * u + v * v) * (1.18 - 0.24 * Math.cos(5.0 * Math.atan2(v, u)));
            case TRIANGLE -> Math.max(-v * 1.5, au * 1.15 + v * 0.66);
        };
    }

    /** The distance along the outside, for spacing windows. */
    double along(double u, double v, double radius) {
        if (this == SQUARE || this == CROSS) return Math.abs(u) > Math.abs(v) ? v : u;
        return Math.atan2(v, u) * radius;
    }
}
