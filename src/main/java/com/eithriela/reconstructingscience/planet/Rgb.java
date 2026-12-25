package com.eithriela.reconstructingscience.planet;

import net.minecraft.util.Mth;

/** A colour, 0 to 1 per channel (sRGB). */
public record Rgb(double r, double g, double b) {
    public static final Rgb WHITE = new Rgb(1.0, 1.0, 1.0);

    public static Rgb of(int packed) {
        return new Rgb((packed >> 16 & 255) / 255.0, (packed >> 8 & 255) / 255.0, (packed & 255) / 255.0);
    }

    /** From hue (0 to 1, wraps), saturation and value. */
    public static Rgb hsv(double hue, double saturation, double value) {
        return of(Mth.hsvToRgb((float) (hue - Math.floor(hue)), (float) Mth.clamp(saturation, 0.0, 1.0),
                (float) Mth.clamp(value, 0.0, 1.0)));
    }

    public int packed() {
        return channel(r) << 16 | channel(g) << 8 | channel(b);
    }

    private static int channel(double value) {
        return (int) Math.round(Mth.clamp(value, 0.0, 1.0) * 255.0);
    }

    public Rgb mix(Rgb other, double amount) {
        return new Rgb(Mth.lerp(amount, r, other.r), Mth.lerp(amount, g, other.g), Mth.lerp(amount, b, other.b));
    }

    public Rgb scale(double factor) {
        return new Rgb(r * factor, g * factor, b * factor);
    }

    public Rgb times(Rgb other) {
        return new Rgb(r * other.r, g * other.g, b * other.b);
    }

    public double value() {
        return Math.max(r, Math.max(g, b));
    }

    public double luma() {
        return 0.299 * r + 0.587 * g + 0.114 * b;
    }

    public double saturation() {
        double max = value();
        return max <= 0.0 ? 0.0 : (max - Math.min(r, Math.min(g, b))) / max;
    }

    /** 0 to 1; red is 0, green a third, blue two thirds. */
    public double hue() {
        double max = value();
        double delta = max - Math.min(r, Math.min(g, b));
        if (delta <= 1.0e-6) return 0.0;
        double hue = max == r ? (g - b) / delta : max == g ? 2.0 + (b - r) / delta : 4.0 + (r - g) / delta;
        hue /= 6.0;
        return hue - Math.floor(hue);
    }

    /** The same hue and saturation at another brightness. */
    public Rgb withValue(double value) {
        return hsv(hue(), saturation(), value);
    }

    /** How different two colours look: distance in the Oklab colour space (black to white is 1). */
    public double distance(Rgb other) {
        double[] a = oklab();
        double[] c = other.oklab();
        double dl = a[0] - c[0];
        // Hue differences stand out more on large surfaces than differences in brightness.
        double da = (a[1] - c[1]) * 2.0;
        double db = (a[2] - c[2]) * 2.0;
        return Math.sqrt(dl * dl + da * da + db * db);
    }

    private double[] oklab() {
        double lr = linear(r);
        double lg = linear(g);
        double lb = linear(b);
        double l = Math.cbrt(0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb);
        double m = Math.cbrt(0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb);
        double s = Math.cbrt(0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb);
        return new double[]{
                0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s};
    }

    private static double linear(double c) {
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
