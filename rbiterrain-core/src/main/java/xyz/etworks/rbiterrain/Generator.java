// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.function.BiConsumer;

/** Makes up landscapes to start from, and paints any landscape by its height and slope. */
public final class Generator {
    private Generator() {}

    public enum Style {
        HIGHLANDS("Highlands", "Ridges, glens and lochs"), HILLS("Rolling hills", "Gentle green farmland"), MOUNTAINS("Mountains", "Sharp snowy peaks"),
        ISLANDS("Islands", "A scatter of isles in the sea"), DESERT("Desert", "Dunes and flat-topped rock"), FLAT("Flat", "A blank sheet to shape yourself");

        public final String title, about;

        Style(String title, String about) { this.title = title; this.about = about; }
    }

    /** The made-up land's place on the globe: nowhere in particular, on the equator where a metre is a metre both ways. */
    static GeoBox nowhere(double metresWide, double metresDeep) { return GeoBox.around(0, 0, metresWide, metresDeep); }

    /**
     * @param cells  cells along each side
     * @param metres length of a side
     * @param relief height from the lowest valley to the top, in metres
     * @param rain   how weathered it is, 0 to 1
     */
    public static TerrainModel make(Style style, int cells, double metres, double relief, double rain, long seed,
                                    BiConsumer<String, Double> progress, BooleanSupplier stop) {
        TerrainModel m = new TerrainModel(style.title, nowhere(metres, metres), metres / cells, cells, cells);
        m.credits.add("Made with RBI Terrain by Maddie/Matta (E_DX): https://github.com/Edx-X11/RBI-Terrain");
        if (style == Style.FLAT) {
            Arrays.fill(m.heights, 10);
            return m;
        }
        Noise n = new Noise(seed), warp = new Noise(seed * 31 + 7), lie = new Noise(seed * 17 + 3);
        final int w = cells;
        Parallel.rows(w, y -> {
            for (int x = 0; x < w; x++) {
                double u = (x + 0.5) / w, v = (y + 0.5) / w;
                double bx = warp.hills(u * 3, v * 3, 3) * 0.35, by = warp.hills(u * 3 + 50, v * 3 - 20, 3) * 0.35;
                double h;
                switch (style) {
                    case HIGHLANDS: {
                        // Long ridges lying one way, as ice left them, with glens cut between.
                        double a = (u * 0.8 + v * 0.6), b = (v * 0.8 - u * 0.6);
                        double r = n.ridges(a * 2.1 + bx, b * 3.6 + by, 7), g = lie.hills(u * 1.6 + 9, v * 1.6, 3) * 0.5 + 0.5;
                        h = Math.pow(r, 1.25) * (0.35 + 0.9 * g) - 0.08;
                        break;
                    }
                    case MOUNTAINS:
                        h = Math.pow(n.ridges(u * 2.6 + bx, v * 2.6 + by, 8), 1.4) * (0.6 + 0.6 * (lie.hills(u * 2, v * 2, 2) * 0.5 + 0.5)) + 0.05;
                        break;
                    case ISLANDS: {
                        double s = lie.hills(u * 3.2 + bx, v * 3.2 + by, 4) + 0.12 - Math.pow(Math.max(Math.abs(u - 0.5), Math.abs(v - 0.5)) * 2, 4) * 0.9;
                        h = s > 0 ? Math.pow(Math.min(1, s * 1.5), 1.1) * (0.45 + 0.75 * n.ridges(u * 4 + bx, v * 4 + by, 6)) : s * 0.55;
                        break;
                    }
                    case DESERT: {
                        double mesa = lie.hills(u * 3 + bx, v * 3 + by, 4), cliff = Math.max(0, Math.min(1, (mesa - 0.16) * 14));
                        double dune = Math.abs(n.at(u * 11 + bx * 2, v * 26 + by * 2));
                        h = 0.1 + (1 - cliff) * (1 - dune) * 0.10 + cliff * (0.62 + 0.12 * n.hills(u * 9, v * 9, 3)) + 0.06 * mesa;
                        break;
                    }
                    default:
                        h = (n.hills(u * 2.4 + bx, v * 2.4 + by, 6) * 0.5 + 0.5) * 0.9 + 0.03;
                }
                m.heights[y * w + x] = (float) (h * relief);
            }
        });
        if (rain > 0 && !stop.getAsBoolean()) {
            int drops = (int) Math.min(900_000, w * (double) w * 0.55 * rain * (style == Style.DESERT ? 0.25 : 1));
            Erosion.rain(m.heights, w, w, m.cell, null, drops, 0.6, 0, 0, 0, seed, f -> progress.accept("Raining", f), stop);
            Erosion.scree(m.heights, w, w, m.cell, null, style == Style.DESERT ? 62 : 48, 2, 0, 0, 0);
        }
        if (stop.getAsBoolean()) return m;
        progress.accept("Filling the lochs", 0.9);
        double sea = style == Style.ISLANDS ? 0 : style == Style.HIGHLANDS ? relief * 0.075 : style == Style.HILLS ? relief * 0.22 : -1e9;
        if (sea > -1e8) for (int i = 0; i < m.heights.length; i++) if (m.heights[i] < sea) { m.heights[i] = (float) sea; m.classes[i] = (byte) LandClass.WATER.code; }
        paint(m, style, relief, seed);
        progress.accept("Done", 1.0);
        return m;
    }

    /** Covers the ground to suit its height and slope. Water, roads and buildings stay as they are. */
    public static void paint(TerrainModel m, Style style, double relief, long seed) {
        Noise n = new Noise(seed * 13 + 5);
        int w = m.width, d = m.height;
        float low = m.min();
        Parallel.rows(d, y -> {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                LandClass was = LandClass.of(m.classes[i]);
                if (was == LandClass.WATER || was == LandClass.ROAD || was == LandClass.RAIL || was == LandClass.BUILDING || was == LandClass.PATH) continue;
                double sx = (m.heightAt(Math.min(w - 1, x + 1), y) - m.heightAt(Math.max(0, x - 1), y)) / (2 * m.cell);
                double sy = (m.heightAt(x, Math.min(d - 1, y + 1)) - m.heightAt(x, Math.max(0, y - 1))) / (2 * m.cell);
                double slope = Math.sqrt(sx * sx + sy * sy), up = (m.heights[i] - low) / Math.max(1, relief);
                double k = n.hills(x * 14.0 / w, y * 14.0 / w, 4), fine = n.at(x * 0.35, y * 0.35) * 0.05;
                boolean shore = false;
                for (int q = -2; q <= 2 && !shore; q++)
                    for (int p = -2; p <= 2 && !shore; p++) {
                        int xx = x + p, yy = y + q;
                        if (xx >= 0 && yy >= 0 && xx < w && yy < d && m.classes[yy * w + xx] == LandClass.WATER.code) shore = true;
                    }
                LandClass c;
                if (style == Style.DESERT) c = slope > 0.75 || up > 0.5 && k > 0.1 ? LandClass.ROCK : LandClass.SAND;
                else if (slope > 1.05 + k * 0.3) c = LandClass.ROCK;
                else if (style == Style.MOUNTAINS && up + k * 0.12 + fine > 0.5) c = slope > 0.85 ? LandClass.ROCK : LandClass.SNOW;
                else if (style == Style.HIGHLANDS && up + k * 0.1 + fine > 0.72) c = LandClass.ROCK;
                else if (shore && slope < 0.25) c = style == Style.ISLANDS || k > 0.1 ? LandClass.SAND : LandClass.GRASS;
                else if (up + k * 0.15 + fine > (style == Style.MOUNTAINS ? 0.38 : style == Style.HIGHLANDS ? 0.34 : 9)) c = LandClass.HEATH;
                else if (k + fine > (style == Style.HILLS ? 0.16 : 0.03) && slope < 0.85) c = LandClass.WOOD;
                else if (style == Style.HILLS && slope < 0.12 && k < -0.12) c = LandClass.FARMLAND;
                else if (slope < 0.05 && k < -0.2) c = LandClass.WETLAND;
                else c = LandClass.GRASS;
                m.classes[i] = (byte) c.code;
            }
        });
    }
}
