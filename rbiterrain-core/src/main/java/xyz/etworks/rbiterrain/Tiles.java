// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

/** Web Mercator tile maths (the z/x/y scheme every web map and elevation tile set uses). */
public final class Tiles {
    private Tiles() {}

    /** Tile column and row as fractions: the whole part is the tile, the rest is the position inside it. */
    public static double x(double lon, int z) { return (lon + 180) / 360 * (1 << z); }

    public static double y(double lat, int z) {
        double r = Math.toRadians(lat);
        return (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * (1 << z);
    }

    public static double lon(double x, int z) { return x / (1 << z) * 360 - 180; }

    public static double lat(double y, int z) {
        double n = Math.PI - 2 * Math.PI * y / (1 << z);
        return Math.toDegrees(Math.atan(Math.sinh(n)));
    }

    /** Ground size of one pixel of a 256-pixel tile at this zoom and latitude, in metres. */
    public static double metresPerPixel(double lat, int z) {
        return 2 * Math.PI * 6_378_137 * Math.cos(Math.toRadians(lat)) / (256.0 * (1 << z));
    }

    /** The lowest zoom whose pixels are at least as fine as `metres` (capped at `max`). */
    public static int zoomFor(double lat, double metres, int max) {
        for (int z = 0; z <= max; z++) if (metresPerPixel(lat, z) <= metres) return z;
        return max;
    }
}
