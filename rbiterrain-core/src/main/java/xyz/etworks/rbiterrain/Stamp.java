// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

/** Whole landforms, put down in one go. Each one comes out a little different with each seed. */
public enum Stamp {
    PEAK("Peak", "A craggy mountain"), RIDGE("Ridge", "A long spine of rock"), VOLCANO("Volcano", "A cone with a crater in the top"),
    CRATER("Crater", "A bowl with a raised rim"), MESA("Mesa", "A flat top with cliffs"), GLEN("Glen", "A deep valley");

    public final String title, about;

    Stamp(String title, String about) { this.title = title; this.about = about; }

    /** The cells it can change: x0, y0, x1, y1, inclusive and inside the grid. */
    public static int[] bounds(TerrainModel m, double cx, double cy, double radius) {
        return new int[] { clamp(cx - radius, m.width), clamp(cy - radius, m.height), clamp(cx + radius + 1, m.width), clamp(cy + radius + 1, m.height) };
    }

    private static int clamp(double v, int n) { return Math.max(0, Math.min(n - 1, (int) Math.floor(v))); }

    static double step(double a, double b, double x) { double t = Math.max(0, Math.min(1, (x - a) / (b - a))); return t * t * (3 - 2 * t); }

    /**
     * How high it stands at a point, as a part of its full height: x and y are -1 to 1 across it. Always 0 at the edge.
     */
    double shape(double x, double y, Noise n, long seed) {
        double r = Math.sqrt(x * x + y * y);
        if (r >= 1) return 0;
        double ox = (seed & 1023) * 3.1, oy = (seed >> 10 & 1023) * 2.7;
        // A wandering edge, so nothing is a perfect circle.
        double w = n.hills(x * 1.7 + ox, y * 1.7 + oy, 4) * 0.22, edge = 1 - step(0.72, 1, r), t = Math.max(0, r + w * (1 - r));
        double rough = n.ridges(x * 2.6 + ox, y * 2.6 - oy, 6);
        switch (this) {
            case PEAK: return Math.pow(Math.max(0, 1 - t), 1.5) * (0.62 + 0.62 * rough) * edge;
            case RIDGE: {
                double bent = y + Math.sin(x * 3 + ox) * 0.09 + w * 0.5, across = Math.abs(bent) / 0.42;
                return Math.pow(Math.max(0, 1 - across), 1.3) * (1 - step(0.45, 1, Math.abs(x))) * (0.6 + 0.6 * rough) * edge;
            }
            case VOLCANO: {
                double cone = Math.pow(Math.max(0, 1 - t), 1.45), rim = 0.13;
                if (t < rim * 1.35) cone = Math.min(cone, Math.pow(1 - rim, 1.45) - (1 - step(0, rim * 1.35, t)) * 0.22);
                return cone * (0.93 + 0.14 * rough) * edge;
            }
            case CRATER: {
                double lip = 0.62, k = t / lip;
                return (k < 1 ? k * k * 1.35 - 1 : 0.35 * Math.pow(Math.max(0, 1 - (t - lip) / (1 - lip)), 2.2)) * (0.9 + 0.2 * rough) * edge;
            }
            case MESA: return (step(0.66, 0.54, t) * 0.8 + 0.2 * Math.pow(Math.max(0, 1 - t), 1.2)) * (0.97 + 0.05 * rough) * edge;
            default: {
                double bent = y + Math.sin(x * 2.6 + ox) * 0.13 + w * 0.4, across = Math.abs(bent) / 0.5;
                double u = Math.max(0, 1 - across * across);   // ice cuts a U, not a V
                return -u * u * (1 - step(0.55, 1, Math.abs(x))) * (0.85 + 0.2 * rough) * edge;
            }
        }
    }

    /** Puts one down. `turn` is in degrees. Lochs stay level and run into anything dug beside them, and ground raised out of one gets a beach. */
    public void put(TerrainModel m, double cx, double cy, double radius, double metres, double turn, long seed) {
        Noise n = new Noise(seed);
        lay(m, cx, cy, radius, turn, seed, (x, y) -> shape(x, y, n, seed) * metres);
    }

    /** Adds a shape to the land: `up` gives metres at -1 to 1 across it. */
    static void lay(TerrainModel m, double cx, double cy, double radius, double turn, long seed, java.util.function.DoubleBinaryOperator up0) {
        int[] b = bounds(m, cx, cy, radius);
        Noise n = new Noise(seed);
        double c = Math.cos(Math.toRadians(turn)), s = Math.sin(Math.toRadians(turn));
        Parallel.rows(b[3] - b[1] + 1, row -> {
            int y = b[1] + row;
            for (int x = b[0]; x <= b[2]; x++) {
                double u = (x + 0.5 - cx) / radius, v = (y + 0.5 - cy) / radius;
                double up = up0.applyAsDouble(u * c + v * s, v * c - u * s);
                if (up == 0) continue;
                int i = y * m.width + x;
                if (m.classes[i] == LandClass.WATER.code) {
                    if (up < 0.4) continue;
                    m.classes[i] = (byte) (up < 4 ? LandClass.SAND : LandClass.GRASS).code;
                }
                m.heights[i] += (float) up;
            }
        });
        Brush.flow(m, b[0], b[1], b[2], b[3]);
        // Steep new faces are bare rock. Roads and buildings are left alone.
        Parallel.rows(b[3] - b[1] + 1, row -> {
            int y = b[1] + row, w = m.width;
            for (int x = b[0]; x <= b[2]; x++) {
                double u = (x + 0.5 - cx) / radius, v = (y + 0.5 - cy) / radius;
                LandClass l = m.classAt(x, y);
                if (u * u + v * v >= 1 || l != LandClass.GRASS && l != LandClass.WOOD && l != LandClass.HEATH && l != LandClass.PARK && l != LandClass.FARMLAND) continue;
                double gx = (m.heightAt(Math.min(w - 1, x + 1), y) - m.heightAt(Math.max(0, x - 1), y)) / (2 * m.cell), gy = (m.heightAt(x, Math.min(m.height - 1, y + 1)) - m.heightAt(x, Math.max(0, y - 1))) / (2 * m.cell);
                if (Math.sqrt(gx * gx + gy * gy) > 0.95 + n.hills(x * 0.09, y * 0.09, 3) * 0.3) m.classes[y * w + x] = (byte) LandClass.ROCK.code;
            }
        });
    }
}
