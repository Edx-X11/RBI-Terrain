// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.util.Arrays;
import xyz.etworks.rbiterrain.BlockPlan;
import xyz.etworks.rbiterrain.LandClass;
import xyz.etworks.rbiterrain.Meshes;
import xyz.etworks.rbiterrain.Noise;
import xyz.etworks.rbiterrain.Parallel;
import xyz.etworks.rbiterrain.TerrainModel;

/**
 * A landscape made ready to draw: its colours with sun and shadow already in them, at several sizes, and the height
 * range of each square of ground. Everything here happens on the drawing thread.
 */
final class Scene {
    static final int CHUNK = 32;

    /** Quieter colours than the flat map's, since sunlight is added on top. */
    static int natural(LandClass c) {
        switch (c) {
            case GRASS: return 0x6d7d52;
            case WATER: return 0x3a6a86;
            case WOOD: return 0x3f5a3b;
            case FARMLAND: return 0xa09a5f;
            case RESIDENTIAL: return 0x8d8875;
            case INDUSTRIAL: return 0x85808a;
            case PARK: return 0x668a4c;
            case SAND: return 0xcbb78a;
            case ROCK: return 0x847d78;
            case WETLAND: return 0x6a7a5c;
            case HEATH: return 0x7c6156;
            case ROAD: return 0x595660;
            case BUILDING: return 0x8a7570;
            case RAIL: return 0x6d625e;
            case PATH: return 0xa08c6b;
            case CEMETERY: return 0x6b7f58;
            case SNOW: return 0xdfe5ec;
            default: return c.rgb;
        }
    }

    final TerrainModel m;
    final int w, h, across, down;
    final float[] low, high;            // each chunk's height range
    final int[][] colour;               // the painted ground, and smaller and smaller copies
    final int[] cw, ch;
    final float[] shadow;               // how far below the edge of the sunlight each cell is, in metres
    final byte[] ambient;
    Meshes.Mesh houses;

    /** Time of day in hours, and how many times taller than life the land is shown. */
    double hour = 9.5, stretch = 1;
    boolean trees = true, buildings = true, contours;
    /** Blocks, or null for smooth ground. */
    BlockPlan plan;
    float[] planLow, planHigh;

    final double[] sun = new double[3];
    double warmth, day;

    Scene(TerrainModel m) {
        this.m = m;
        w = m.width;
        h = m.height;
        across = Math.max(1, (w - 2) / CHUNK + 1);
        down = Math.max(1, (h - 2) / CHUNK + 1);
        low = new float[across * down];
        high = new float[across * down];
        int n = 1;
        while (n < 7 && Math.min(w, h) >> n >= 8) n++;
        colour = new int[n][];
        cw = new int[n];
        ch = new int[n];
        for (int i = 0; i < n; i++) { cw[i] = Math.max(1, w >> i); ch[i] = Math.max(1, h >> i); colour[i] = new int[cw[i] * ch[i]]; }
        shadow = new float[w * h];
        ambient = new byte[w * h];
        houses = Meshes.buildings(m);
        light();
    }

    /** Works out the sun for the hour, then every shadow and colour. */
    void light() {
        double t = Math.max(0, Math.min(1, (hour - 5) / 16)), up = Math.sin(t * Math.PI), azimuth = Math.toRadians(75 + t * 210), alt = Math.toRadians(3 + 52 * up);
        sun[0] = Math.sin(azimuth) * Math.cos(alt);
        sun[1] = Math.sin(alt);
        sun[2] = -Math.cos(azimuth) * Math.cos(alt);
        warmth = Math.pow(1 - up, 2.2);
        day = Math.min(1, 0.35 + up * 1.1);
        shadows();
        refresh(0, 0, w - 1, h - 1);
    }

    /** After the ground changed shape or cover inside these cells: fixes ranges and colours there. */
    void refresh(int x0, int y0, int x1, int y1) {
        for (int cy = Math.max(0, (y0 - 1) / CHUNK); cy <= Math.min(down - 1, y1 / CHUNK); cy++)
            for (int cx = Math.max(0, (x0 - 1) / CHUNK); cx <= Math.min(across - 1, x1 / CHUNK); cx++) {
                float a = Float.MAX_VALUE, b = -Float.MAX_VALUE;
                for (int y = cy * CHUNK; y <= Math.min(h - 1, cy * CHUNK + CHUNK); y++)
                    for (int x = cx * CHUNK; x <= Math.min(w - 1, cx * CHUNK + CHUNK); x++) { float v = m.heights[y * w + x]; if (v < a) a = v; if (v > b) b = v; }
                low[cy * across + cx] = a;
                high[cy * across + cx] = b;
            }
        int px0 = Math.max(0, x0 - 5), py0 = Math.max(0, y0 - 5), px1 = Math.min(w - 1, x1 + 5), py1 = Math.min(h - 1, y1 + 5);
        Parallel.rows(py1 - py0 + 1, r -> paint(py0 + r, px0, px1));
        for (int i = 1; i < colour.length; i++) {
            int lx0 = px0 >> i, lx1 = Math.min(cw[i] - 1, px1 >> i), ly0 = py0 >> i, ly1 = Math.min(ch[i] - 1, py1 >> i), k = i;
            for (int y = ly0; y <= ly1; y++)
                for (int x = lx0; x <= lx1; x++) {
                    int[] s = colour[k - 1];
                    int sw = cw[k - 1], sx = Math.min(sw - 1, x * 2), sy = Math.min(ch[k - 1] - 1, y * 2), ex = Math.min(sw - 1, sx + 1), ey = Math.min(ch[k - 1] - 1, sy + 1);
                    int a = s[sy * sw + sx], b = s[sy * sw + ex], c = s[ey * sw + sx], d = s[ey * sw + ex];
                    int rb = ((a & 0xff00ff) + (b & 0xff00ff) + (c & 0xff00ff) + (d & 0xff00ff)) >> 2 & 0xff00ff, g = ((a & 0xff00) + (b & 0xff00) + (c & 0xff00) + (d & 0xff00)) >> 2 & 0xff00;
                    colour[k][y * cw[k] + x] = rb | g;
                }
        }
    }

    private float at(int x, int y) { return m.heights[Math.max(0, Math.min(h - 1, y)) * w + Math.max(0, Math.min(w - 1, x))]; }

    private static final Noise GRAIN = new Noise(9);

    private void paint(int y, int x0, int x1) {
        double k = stretch / m.cell;
        for (int x = x0; x <= x1; x++) {
            int i = y * w + x;
            LandClass c = LandClass.of(m.classes[i]);
            double v = m.heights[i], gx = (at(x + 1, y) - at(x - 1, y)) * 0.5 * k, gz = (at(x, y + 1) - at(x, y - 1)) * 0.5 * k;
            double lit = (-gx * sun[0] + sun[1] - gz * sun[2]) / Math.sqrt(1 + gx * gx + gz * gz);
            // Gullies hold shade and ridges catch the light.
            double bend = (v * 4 - at(x - 4, y) - at(x + 4, y) - at(x, y - 4) - at(x, y + 4)) * k * 0.05;
            double soft = Math.max(0, Math.min(1, 1 - shadow[i] * stretch / (m.cell * 0.9)));
            double grain, r, g, b;
            int rgb = natural(c);
            r = rgb >> 16 & 255;
            g = rgb >> 8 & 255;
            b = rgb & 255;
            if (c == LandClass.WATER) { grain = 1; lit = sun[1]; bend = 0; }
            else {
                grain = 1 + GRAIN.hills(x * 0.11, y * 0.11, 3) * 0.17 + (Noise.random(3, x, y) - 0.5) * 0.07;
                if (c == LandClass.GRASS || c == LandClass.HEATH) { double p = GRAIN.at(x * 0.021 + 40, y * 0.021); r *= 1 + p * 0.07; b *= 1 - p * 0.05; }
            }
            double direct = Math.max(0, lit) * soft * (0.42 + 0.66 * day), around = (0.40 + 0.15 * Math.max(-1, Math.min(1, bend * 3))) * (0.62 + 0.38 * day);
            double red = grain * (direct * (1 + warmth * 0.22) + around * (0.92 + warmth * 0.05)), green = grain * (direct * (1 - warmth * 0.10) + around * 0.97), blue = grain * (direct * (0.93 - warmth * 0.42) + around * 1.14);
            colour[0][i] = byteOf(r * red) << 16 | byteOf(g * green) << 8 | byteOf(b * blue);
        }
    }

    static int byteOf(double v) { return v <= 0 ? 0 : v >= 255 ? 255 : (int) v; }

    /** Carries the edge of each shadow across the land, a row at a time away from the sun. */
    void shadows() {
        double sx = -sun[0], sz = -sun[2], flat = Math.hypot(sx, sz);
        boolean byColumn = Math.abs(sx) >= Math.abs(sz);
        double along = byColumn ? sx : sz, side = (byColumn ? sz : sx) / Math.abs(along);
        int n = byColumn ? w : h, t = byColumn ? h : w, dir = along > 0 ? 1 : -1;
        float drop = (float) (sun[1] / flat * m.cell * flat / Math.abs(along) / stretch);
        float[] edge = new float[t], next = new float[t];
        Arrays.fill(edge, -1e9f);
        for (int s = 0; s < n; s++) {
            int a = dir > 0 ? s : n - 1 - s;
            for (int q = 0; q < t; q++) {
                double from = q - side;
                int f = (int) Math.floor(from);
                float u = (float) (from - f), e0 = f >= 0 && f < t ? edge[f] : -1e9f, e1 = f + 1 >= 0 && f + 1 < t ? edge[f + 1] : -1e9f;
                float e = (e0 < -1e8f || e1 < -1e8f ? Math.max(e0, e1) : e0 + (e1 - e0) * u) - drop;
                int i = byColumn ? q * w + a : a * w + q;
                float v = m.heights[i];
                shadow[i] = Math.max(0, e - v);
                next[q] = Math.max(v, e);
            }
            float[] o = edge;
            edge = next;
            next = o;
        }
    }

    void blocks(BlockPlan p) {
        plan = p;
        if (p == null) return;
        planLow = new float[((p.width - 1) / CHUNK + 1) * ((p.depth - 1) / CHUNK + 1)];
        planHigh = new float[planLow.length];
        ranges(0, 0, p.width - 1, p.depth - 1);
    }

    /** The height range of each square of blocks that holds any of these columns. */
    void ranges(int x0, int z0, int x1, int z1) {
        BlockPlan p = plan;
        int a = (p.width - 1) / CHUNK + 1;
        for (int cz = z0 / CHUNK; cz <= z1 / CHUNK; cz++)
            for (int cx = x0 / CHUNK; cx <= x1 / CHUNK; cx++) {
                float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
                for (int z = cz * CHUNK; z < Math.min(p.depth, cz * CHUNK + CHUNK); z++)
                    for (int x = cx * CHUNK; x < Math.min(p.width, cx * CHUNK + CHUNK); x++) {
                        int t = surface(p, z * p.width + x);
                        lo = Math.min(lo, t);
                        hi = Math.max(hi, t);
                    }
                planLow[cz * a + cx] = lo;
                planHigh[cz * a + cx] = hi;
            }
    }

    /** The y of what you'd stand on in a column: ground, water or a roof. */
    static int surface(BlockPlan p, int i) { return p.building[i] >= 0 ? p.roofY[p.building[i]] : p.water[i] != BlockPlan.DRY ? p.water[i] : p.top[i]; }

    /** Metres (before stretching) at the top of a block's y. */
    double metres(int y) { return (y + 0.5 - plan.seaY) * plan.options.up() + plan.options.seaMetres; }

    /** The y the cut sides go down to. */
    double base() {
        float a = Float.MAX_VALUE;
        for (float v : low) a = Math.min(a, v);
        return a * stretch - size() * 0.035;
    }

    /** The size of the whole thing across, in metres. */
    double size() { return Math.max(w, h) * m.cell; }
}
