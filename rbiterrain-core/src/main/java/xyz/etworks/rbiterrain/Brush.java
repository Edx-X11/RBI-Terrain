// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

/** One touch of a sculpting tool. Coordinates are in cells, and sizes too. */
public final class Brush {
    private Brush() {}

    public enum Tool {
        RAISE("Raise", "Pull the ground up"), LOWER("Lower", "Push the ground down"), SMOOTH("Smooth", "Soften bumps and edges"),
        FLATTEN("Flatten", "Level to the height where you start"), ROUGHEN("Roughen", "Add natural bumps"), ERODE("Rain", "Wash gullies into slopes"),
        SCREE("Scree", "Let steep slopes slide"), TERRACE("Terrace", "Cut steps into a slope"), PAINT("Paint", "Change what covers the ground");

        public final String title, about;

        Tool(String title, String about) { this.title = title; this.about = about; }
    }

    public static final class Stroke {
        public Tool tool = Tool.RAISE;
        /** Radius in cells. */
        public double radius = 12;
        /** 0 to 1. */
        public double strength = 0.5;
        /** 0 is a hard edge, 1 falls off all the way from the middle. */
        public double softness = 0.8;
        public LandClass paint = LandClass.GRASS;
        /** The height Flatten works towards. */
        public double level;
        /** The height of a Terrace's steps, in metres. */
        public double step = 5;
        public long seed = 1;
    }

    /** How strongly the brush acts at a distance from its middle (0 to 1 across the radius). */
    static double falloff(double t, double softness) {
        if (t >= 1) return 0;
        double edge = 1 - softness;
        if (t <= edge) return 1;
        double k = (t - edge) / Math.max(1e-6, softness);
        return 1 - k * k * (3 - 2 * k);
    }

    /** The cells a touch can change: x0, y0, x1, y1, inclusive and inside the grid. Rain runs on past the edge of the brush. */
    public static int[] bounds(TerrainModel m, Stroke s, double cx, double cy) {
        double r = s.radius + (s.tool == Tool.ERODE ? 54 : 1);
        return new int[] { clamp((int) Math.floor(cx - r), m.width), clamp((int) Math.floor(cy - r), m.height), clamp((int) Math.ceil(cx + r), m.width), clamp((int) Math.ceil(cy + r), m.height) };
    }

    private static int clamp(int v, int n) { return Math.max(0, Math.min(n - 1, v)); }

    public static void touch(TerrainModel m, Stroke s, double cx, double cy) {
        int[] b = bounds(m, s, cx, cy);
        int w = m.width, d = m.height;
        float[] h = m.heights;
        // A touch moves the ground in proportion to the brush, so a big brush makes hills and a small one makes mounds.
        float push = (float) (s.strength * s.radius * m.cell * 0.05);
        switch (s.tool) {
            case ERODE:
                Erosion.rain(h, w, d, m.cell, m.classes, (int) Math.min(6000, 60 + s.radius * s.radius * 0.35 * s.strength), 0.5, cx, cy, s.radius, s.seed, null, null);
                return;
            case SCREE:
                Erosion.scree(h, w, d, m.cell, m.classes, 46 - 18 * s.strength, 3, cx, cy, s.radius);
                return;
            default:
        }
        float[] before = null;
        int bw = b[2] - b[0] + 1;
        if (s.tool == Tool.SMOOTH) {   // read from a copy, so the result doesn't depend on the order
            before = new float[bw * (b[3] - b[1] + 1)];
            for (int y = b[1]; y <= b[3]; y++) System.arraycopy(h, y * w + b[0], before, (y - b[1]) * bw, bw);
        }
        Noise n = new Noise(77);
        for (int y = b[1]; y <= b[3]; y++)
            for (int x = b[0]; x <= b[2]; x++) {
                double dist = Math.sqrt((x + 0.5 - cx) * (x + 0.5 - cx) + (y + 0.5 - cy) * (y + 0.5 - cy)) / Math.max(0.5, s.radius);
                if (dist >= 1) continue;
                float k = (float) falloff(dist, s.softness);
                int i = y * w + x;
                // Water stays level. Raising the bed of a loch brings up a beach.
                if (s.tool != Tool.PAINT && m.classes[i] == LandClass.WATER.code) {
                    if (s.tool != Tool.RAISE) continue;
                    m.classes[i] = (byte) LandClass.SAND.code;
                }
                switch (s.tool) {
                    case RAISE: h[i] += push * k; break;
                    case LOWER: h[i] -= push * k; break;
                    case FLATTEN: h[i] += (float) (s.level - h[i]) * k * (float) (0.04 + 0.3 * s.strength); break;
                    case ROUGHEN: h[i] += (float) (n.hills(x * 0.09, y * 0.09, 5) * push * k * 1.4); break;
                    case TERRACE: {
                        double at = h[i] / s.step, base = Math.floor(at), f = at - base;
                        double stepped = (base + Math.pow(f, 6) * (f > 0.5 ? 1 : 0)) * s.step;
                        h[i] += (float) ((stepped - h[i]) * k * (0.05 + 0.3 * s.strength));
                        break;
                    }
                    case SMOOTH: {
                        float sum = 0;
                        int c = 0;
                        for (int q = Math.max(b[1], y - 2); q <= Math.min(b[3], y + 2); q++)
                            for (int p = Math.max(b[0], x - 2); p <= Math.min(b[2], x + 2); p++) { sum += before[(q - b[1]) * bw + p - b[0]]; c++; }
                        h[i] += (sum / c - h[i]) * k * (float) (0.15 + 0.85 * s.strength);
                        break;
                    }
                    case PAINT: if (dist < 1 - s.softness * 0.35 * Noise.random(5, x, y)) m.classes[i] = (byte) s.paint.code; break;
                    default:
                }
            }
        if (s.tool == Tool.LOWER || s.tool == Tool.FLATTEN) flow(m, b[0], b[1], b[2], b[3]);
    }

    /**
     * Lets lochs run into ground that's been dug out beside them, inside x0, y0, x1, y1, so water never stands up
     * like a wall. They keep their level: there's always more where that came from.
     */
    static void flow(TerrainModel m, int x0, int y0, int x1, int y1) {
        int w = m.width, bw = x1 - x0 + 1;
        int[] queue = new int[bw * (y1 - y0 + 1)];
        int head = 0, tail = 0;
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) if (m.classes[y * w + x] == LandClass.WATER.code) queue[tail++] = y * w + x;
        while (head < tail) {
            int i = queue[head++], x = i % w, y = i / w;
            for (int k = 0; k < 4; k++) {
                int nx = x + (k == 0 ? 1 : k == 1 ? -1 : 0), ny = y + (k == 2 ? 1 : k == 3 ? -1 : 0), j = ny * w + nx;
                if (nx < x0 || ny < y0 || nx > x1 || ny > y1 || m.classes[j] == LandClass.WATER.code || m.heights[j] >= m.heights[i] - 0.05f) continue;
                m.heights[j] = m.heights[i];
                m.classes[j] = (byte) LandClass.WATER.code;
                queue[tail++] = j;
            }
        }
    }

    /**
     * Fills a hollow with water up to `level`, spreading from a point to everything joined to it that's lower. Gives
     * the number of cells filled, or 0 if the point is already higher than the level.
     */
    public static int flood(TerrainModel m, int x, int y, double level) {
        int w = m.width, d = m.height;
        if (x < 0 || y < 0 || x >= w || y >= d || m.heights[y * w + x] > level) return 0;
        boolean[] seen = new boolean[w * d];
        int[] queue = new int[w * d];
        int head = 0, tail = 0;
        queue[tail++] = y * w + x;
        seen[y * w + x] = true;
        while (head < tail) {
            int i = queue[head++], ix = i % w, iy = i / w;
            for (int k = 0; k < 4; k++) {
                int jx = ix + (k == 0 ? 1 : k == 1 ? -1 : 0), jy = iy + (k == 2 ? 1 : k == 3 ? -1 : 0);
                if (jx < 0 || jy < 0 || jx >= w || jy >= d) continue;
                int j = jy * w + jx;
                if (!seen[j] && m.heights[j] <= level) { seen[j] = true; queue[tail++] = j; }
            }
        }
        for (int q = 0; q < tail; q++) { m.heights[queue[q]] = (float) level; m.classes[queue[q]] = (byte) LandClass.WATER.code; }
        return tail;
    }
}
