package com.eithriela.reconstructingscience.client;

import net.minecraft.util.Mth;

/**
 * The part of the star map that {@link WarpCoreScreen} shows. Zoomed out, all of the map fits the panel. Zooming scales
 * the distances between the stars around a point that stays where it is, and dragging moves the map while zoomed in.
 * <p>
 * Panel positions are in background pixels from the panel's top left corner. The map's y axis points up, the panel's down.
 */
class StarMapView {
    static final double MAX_ZOOM = 4;
    /** The zoom when the map opens. */
    private static final double DEFAULT_ZOOM = 2;

    private final double width;
    private final double height;
    /** Background pixels per map unit when zoomed out. */
    private double fit = 1;
    private double zoom = DEFAULT_ZOOM;
    /** The map position in the middle of the panel. */
    private double centreX;
    private double centreY;

    StarMapView(double width, double height) {
        this.width = width;
        this.height = height;
    }

    /**
     * Makes everything within {@code rangeX} and {@code rangeY} of the map's middle fit the panel when zoomed out, with
     * margins, in background pixels, left free at the panel's edges. Keeps the zoom.
     */
    void fit(double rangeX, double rangeY, double marginX, double marginY) {
        fit = Math.min(Math.max(width / 2 - marginX, 1) / rangeX, Math.max(height / 2 - marginY, 1) / rangeY);
        keepInside();
    }

    /** Puts a map position in the middle of the panel, or as near to it as the edge of the map allows. */
    void centreOn(double mapX, double mapY) {
        centreX = mapX;
        centreY = mapY;
        keepInside();
    }

    double panelX(double mapX) {
        return width / 2 + (mapX - centreX) * scale();
    }

    double panelY(double mapY) {
        return height / 2 - (mapY - centreY) * scale();
    }

    /** Multiplies the zoom by {@code factor}, within its limits, around a position on the panel. */
    void zoomAt(double panelX, double panelY, double factor) {
        double x = (panelX - width / 2) / scale();
        double y = (height / 2 - panelY) / scale();
        double before = zoom;
        zoom = Mth.clamp(zoom * factor, 1, MAX_ZOOM);
        // The map position at the given point is centre + (x, y) before, and must be centre + (x, y) / change after.
        double change = zoom / before;
        centreX += x - x / change;
        centreY += y - y / change;
        keepInside();
    }

    /** Whether the map can be moved: zoomed out, all of it is on the panel already. */
    boolean isZoomedIn() {
        return zoom > 1;
    }

    /** Moves the map by a distance on the panel, as far as {@link #keepInside} allows. */
    void move(double panelX, double panelY) {
        centreX -= panelX / scale();
        centreY += panelY / scale();
        keepInside();
    }

    private double scale() {
        return fit * zoom;
    }

    /**
     * Keeps the panel within the area it shows when zoomed out, so the stars cannot get lost. While zooming, this only
     * ever moves the map when zooming out near its edge.
     */
    private void keepInside() {
        double maxX = width / 2 / fit * (1 - 1 / zoom);
        double maxY = height / 2 / fit * (1 - 1 / zoom);
        centreX = Mth.clamp(centreX, -maxX, maxX);
        centreY = Mth.clamp(centreY, -maxY, maxY);
    }
}
