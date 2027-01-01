// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.Arrays;

/** Lays a road, a path or a river along a line, shaping the ground to take it. */
public enum Route {
    ROAD("Road", "Cut and banked, never too steep"), PATH("Path", "Follows the ground closely"), RIVER("River", "Always runs downhill");

    public final String title, about;

    Route(String title, String about) { this.title = title; this.about = about; }

    /** A smooth line through points (x, y, x, y…, in cells), with a point about every half cell. */
    public static double[] curve(double[] p) {
        int n = p.length / 2;
        if (n < 2) return p.clone();
        double[] out = new double[256];
        int k = 0;
        for (int i = 0; i < n - 1; i++) {
            double x0 = p[Math.max(0, i - 1) * 2], y0 = p[Math.max(0, i - 1) * 2 + 1], x1 = p[i * 2], y1 = p[i * 2 + 1], x2 = p[i * 2 + 2], y2 = p[i * 2 + 3];
            int j = Math.min(n - 1, i + 2);
            double x3 = p[j * 2], y3 = p[j * 2 + 1];
            int steps = Math.max(1, (int) Math.ceil(Math.hypot(x2 - x1, y2 - y1) * 2));
            for (int s = 0; s < steps + (i == n - 2 ? 1 : 0); s++) {
                double t = s / (double) steps, t2 = t * t, t3 = t2 * t;
                if (k + 2 > out.length) out = Arrays.copyOf(out, out.length * 2);
                out[k++] = 0.5 * (2 * x1 + (x2 - x0) * t + (2 * x0 - 5 * x1 + 4 * x2 - x3) * t2 + (3 * x1 - x0 - 3 * x2 + x3) * t3);
                out[k++] = 0.5 * (2 * y1 + (y2 - y0) * t + (2 * y0 - 5 * y1 + 4 * y2 - y3) * t2 + (3 * y1 - y0 - 3 * y2 + y3) * t3);
            }
        }
        return Arrays.copyOf(out, k);
    }

    /** How far past its own edge a route reshapes the ground, in cells. */
    private double verge(double half) { return this == PATH ? half + 2 : half * 2 + 5; }

    /** The cells laying it can change: x0, y0, x1, y1, inclusive and inside the grid. */
    public int[] bounds(TerrainModel m, double[] points, double metresWide) {
        double[] c = curve(points);
        double r = Math.max(0.5, metresWide / 2 / m.cell), far = r + verge(r) + 1, x0 = 1e9, y0 = 1e9, x1 = -1e9, y1 = -1e9;
        for (int i = 0; i < c.length; i += 2) { x0 = Math.min(x0, c[i]); x1 = Math.max(x1, c[i]); y0 = Math.min(y0, c[i + 1]); y1 = Math.max(y1, c[i + 1]); }
        return new int[] { in(x0 - far, m.width), in(y0 - far, m.height), in(x1 + far, m.width), in(y1 + far, m.height) };
    }

    private static int in(double v, int n) { return Math.max(0, Math.min(n - 1, (int) Math.floor(v))); }

    /** The height it runs at, at each point of its line. */
    double[] profile(TerrainModel m, double[] c) {
        int n = c.length / 2;
        double[] h = new double[n];
        for (int i = 0; i < n; i++) h[i] = m.groundAt(m.x(0) + (c[i * 2] - 0.5) * m.cell, m.y(0) - (c[i * 2 + 1] - 0.5) * m.cell);
        if (this == RIVER) {
            boolean turned = h[0] < h[n - 1];   // whichever end is higher is the source
            if (turned) flip(h);
            for (int i = 1; i < n; i++) h[i] = Math.min(h[i], h[i - 1]);
            double bed = Math.min(1.2, m.cell * 0.35);
            for (int i = 0; i < n; i++) h[i] -= bed;
            if (turned) flip(h);
            return h;
        }
        int reach = this == ROAD ? 24 : 5;
        for (int pass = 0; pass < 3; pass++) h = average(h, reach);
        if (this == ROAD) {
            // No steeper than one in eight, cutting through the tops and filling the dips.
            double most = m.cell * 0.5 / 8;
            double[] low = h.clone(), high = h.clone();
            for (int i = 1; i < n; i++) { low[i] = Math.min(low[i], low[i - 1] + most); high[i] = Math.max(high[i], high[i - 1] - most); }
            for (int i = n - 2; i >= 0; i--) { low[i] = Math.min(low[i], low[i + 1] + most); high[i] = Math.max(high[i], high[i + 1] - most); }
            for (int i = 0; i < n; i++) h[i] = (low[i] + high[i]) / 2;
        }
        return h;
    }

    private static void flip(double[] a) { for (int i = 0, j = a.length - 1; i < j; i++, j--) { double t = a[i]; a[i] = a[j]; a[j] = t; } }

    private static double[] average(double[] h, int reach) {
        double[] sum = new double[h.length + 1], o = new double[h.length];
        for (int i = 0; i < h.length; i++) sum[i + 1] = sum[i] + h[i];
        for (int i = 0; i < h.length; i++) {
            int r = Math.min(reach, Math.min(i, h.length - 1 - i));   // the ends stay where they were put
            o[i] = (sum[i + r + 1] - sum[i - r]) / (2 * r + 1);
        }
        return o;
    }

    public void lay(TerrainModel m, double[] points, double metresWide) {
        double[] c = curve(points);
        if (c.length < 4) return;
        double[] h = profile(m, c);
        int[] b = bounds(m, points, metresWide);
        int w = b[2] - b[0] + 1, d = b[3] - b[1] + 1;
        double half = Math.max(0.5, metresWide / 2 / m.cell), far = half + verge(half);
        float[] near = new float[w * d];
        int[] which = new int[w * d];
        Arrays.fill(near, Float.MAX_VALUE);
        int reach = (int) Math.ceil(far);
        for (int i = 0; i < h.length; i++) {
            int px = (int) Math.floor(c[i * 2]), py = (int) Math.floor(c[i * 2 + 1]);
            for (int y = Math.max(b[1], py - reach); y <= Math.min(b[3], py + reach); y++)
                for (int x = Math.max(b[0], px - reach); x <= Math.min(b[2], px + reach); x++) {
                    float q = (float) Math.hypot(x + 0.5 - c[i * 2], y + 0.5 - c[i * 2 + 1]);
                    int k = (y - b[1]) * w + x - b[0];
                    if (q < near[k]) { near[k] = q; which[k] = i; }
                }
        }
        LandClass cover = this == ROAD ? LandClass.ROAD : this == PATH ? LandClass.PATH : LandClass.WATER;
        for (int y = b[1]; y <= b[3]; y++)
            for (int x = b[0]; x <= b[2]; x++) {
                int k = (y - b[1]) * w + x - b[0], i = y * m.width + x;
                if (near[k] >= far) continue;
                boolean wet = m.classes[i] == LandClass.WATER.code;
                double to = h[which[k]];
                if (near[k] <= half) {
                    if (wet && this == RIVER) continue;   // it has reached a loch: the loch keeps its level
                    // A road across a loch becomes a causeway.
                    m.heights[i] = (float) (wet ? Math.max(to, m.heights[i] + 0.6) : to);
                    m.classes[i] = (byte) cover.code;
                } else if (!wet) {
                    double t = (near[k] - half) / (far - half), s = t * t * (3 - 2 * t);
                    // A river only ever cuts down into its banks.
                    double was = m.heights[i], now = to + (was - to) * s + (this == RIVER ? 0.3 * (1 - s) : 0);
                    m.heights[i] = (float) (this == RIVER ? Math.max(to + 0.1, Math.min(was, now)) : now);
                }
            }
    }
}
