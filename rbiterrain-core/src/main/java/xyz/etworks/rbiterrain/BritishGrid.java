// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

/**
 * Latitude and longitude to Ordnance Survey grid metres (EPSG:27700), which British survey files are laid out in.
 * It uses the Ordnance Survey's own seven-number shift, so it's right to a few metres everywhere in Britain.
 */
final class BritishGrid {
    private BritishGrid() {}

    private static final double WGS_A = 6378137, WGS_B = 6356752.314245, AIRY_A = 6377563.396, AIRY_B = 6356256.909;

    /** { east, north } in metres for a WGS84 position. */
    static double[] of(double lat, double lon) {
        double la = Math.toRadians(lat), lo = Math.toRadians(lon);
        double e2 = 1 - WGS_B * WGS_B / (WGS_A * WGS_A), nu = WGS_A / Math.sqrt(1 - e2 * Math.sin(la) * Math.sin(la));
        double x = nu * Math.cos(la) * Math.cos(lo), y = nu * Math.cos(la) * Math.sin(lo), z = (1 - e2) * nu * Math.sin(la);

        double s = 1 + 20.4894e-6, rx = Math.toRadians(-0.1502 / 3600), ry = Math.toRadians(-0.2470 / 3600), rz = Math.toRadians(-0.8421 / 3600);
        double x2 = -446.448 + s * x - rz * y + ry * z, y2 = 125.157 + rz * x + s * y - rx * z, z2 = -542.060 - ry * x + rx * y + s * z;

        double a2 = 1 - AIRY_B * AIRY_B / (AIRY_A * AIRY_A), p = Math.hypot(x2, y2), f = Math.atan2(z2, p * (1 - a2));
        for (int i = 0; i < 6; i++) f = Math.atan2(z2 + a2 * AIRY_A / Math.sqrt(1 - a2 * Math.sin(f) * Math.sin(f)) * Math.sin(f), p);
        return project(f, Math.atan2(y2, x2));
    }

    /** The grid's map projection, from an angle on the older shape of the Earth it was drawn on. */
    static double[] project(double f, double l) {
        double f0 = Math.toRadians(49), l0 = Math.toRadians(-2), k = 0.9996012717;
        double e2 = 1 - AIRY_B * AIRY_B / (AIRY_A * AIRY_A), n = (AIRY_A - AIRY_B) / (AIRY_A + AIRY_B), sin = Math.sin(f), cos = Math.cos(f), t2 = Math.tan(f) * Math.tan(f);
        double nu = AIRY_A * k / Math.sqrt(1 - e2 * sin * sin), rho = AIRY_A * k * (1 - e2) / Math.pow(1 - e2 * sin * sin, 1.5), eta = nu / rho - 1;
        double d = f - f0, a = f + f0, n2 = n * n, n3 = n2 * n;
        double m = AIRY_B * k * ((1 + n + 1.25 * n2 + 1.25 * n3) * d - (3 * n + 3 * n2 + 21 / 8.0 * n3) * Math.sin(d) * Math.cos(a)
                + (15 / 8.0 * n2 + 15 / 8.0 * n3) * Math.sin(2 * d) * Math.cos(2 * a) - 35 / 24.0 * n3 * Math.sin(3 * d) * Math.cos(3 * a));
        double c3 = cos * cos * cos, c5 = c3 * cos * cos, w = l - l0, w2 = w * w;
        double north = m - 100000 + nu / 2 * sin * cos * w2 + nu / 24 * sin * c3 * (5 - t2 + 9 * eta) * w2 * w2 + nu / 720 * sin * c5 * (61 - 58 * t2 + t2 * t2) * w2 * w2 * w2;
        double east = 400000 + nu * cos * w + nu / 6 * c3 * (nu / rho - t2) * w2 * w + nu / 120 * c5 * (5 - 18 * t2 + t2 * t2 + 14 * eta - 58 * t2 * eta) * w2 * w2 * w;
        return new double[] { east, north };
    }

    /** The two letters of a 100 km square, such as NS, or null off the grid. */
    static String letters(double east, double north) {
        int e = (int) Math.floor(east / 100000), n = (int) Math.floor(north / 100000);
        if (e < 0 || e > 6 || n < 0 || n > 12) return null;
        int a = 19 - n - (19 - n) % 5 + (e + 10) / 5, b = (19 - n) * 5 % 25 + e % 5;
        if (a > 7) a++;   // there's no I
        if (b > 7) b++;
        return "" + (char) ('A' + a) + (char) ('A' + b);
    }
}
