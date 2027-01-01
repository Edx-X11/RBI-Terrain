// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;

/**
 * Weathering. Rain: drops run downhill, pick up soil where they're fast and drop it where they slow, which cuts
 * gullies and fills valley floors. Scree: slopes too steep to stand slide down.
 */
public final class Erosion {
    private Erosion() {}

    private static boolean still(byte[] cover, int i) { return cover != null && cover[i] == LandClass.WATER.code; }

    private static final int LIFE = 48, REACH = 3;

    /**
     * Lets `drops` raindrops fall within `radius` cells of a point (or anywhere, if radius is 0 or less). `cover` is
     * what's on the ground (water stays as it is), or null.
     */
    public static void rain(float[] h, int w, int d, double cell, byte[] cover, int drops, double strength, double cx, double cy, double radius,
                            long seed, DoubleConsumer progress, BooleanSupplier stop) {
        SplittableRandom rnd = new SplittableRandom(seed);
        // How much each cell around a drop gives when it digs: more in the middle.
        int side = REACH * 2 + 1;
        float[] brush = new float[side * side];
        float total = 0;
        for (int y = -REACH; y <= REACH; y++)
            for (int x = -REACH; x <= REACH; x++) total += brush[(y + REACH) * side + x + REACH] = (float) Math.max(0, REACH - Math.sqrt(x * x + y * y));
        for (int i = 0; i < brush.length; i++) brush[i] /= total;

        for (int n = 0; n < drops; n++) {
            if ((n & 4095) == 0) {
                if (stop != null && stop.getAsBoolean()) return;
                if (progress != null) progress.accept(n / (double) drops);
            }
            double px, py;
            if (radius > 0) {
                double a = rnd.nextDouble() * 2 * Math.PI, r = Math.sqrt(rnd.nextDouble()) * radius;
                px = cx + Math.cos(a) * r;
                py = cy + Math.sin(a) * r;
            } else {
                px = rnd.nextDouble() * (w - 1);
                py = rnd.nextDouble() * (d - 1);
            }
            double dx = 0, dy = 0, speed = 1, water = 1, soil = 0;
            for (int life = 0; life < LIFE; life++) {
                int ix = (int) px, iy = (int) py;
                if (px < 0 || py < 0 || ix >= w - 1 || iy >= d - 1) break;
                int i = iy * w + ix;
                double fx = px - ix, fy = py - iy;
                float a = h[i], b = h[i + 1], c = h[i + w], e = h[i + w + 1];
                double gx = ((b - a) * (1 - fy) + (e - c) * fy) / cell, gy = ((c - a) * (1 - fx) + (e - b) * fx) / cell;
                double here = a * (1 - fx) * (1 - fy) + b * fx * (1 - fy) + c * (1 - fx) * fy + e * fx * fy;
                dx = dx * 0.08 - gx * 0.92;
                dy = dy * 0.08 - gy * 0.92;
                double len = Math.sqrt(dx * dx + dy * dy);
                if (len < 1e-6) break;
                dx /= len;
                dy /= len;
                px += dx;
                py += dy;
                int jx = (int) px, jy = (int) py;
                if (px < 0 || py < 0 || jx >= w - 1 || jy >= d - 1) break;
                int j = jy * w + jx;
                double qx = px - jx, qy = py - jy;
                double there = h[j] * (1 - qx) * (1 - qy) + h[j + 1] * qx * (1 - qy) + h[j + w] * (1 - qx) * qy + h[j + w + 1] * qx * qy;
                double fall = (there - here) / cell;   // below zero going down
                double carry = Math.max(-fall, 0.01) * speed * water * 4;
                if (soil > carry || fall > 0) {
                    double drop = fall > 0 ? Math.min(fall, soil) : (soil - carry) * 0.3;
                    soil -= drop;
                    if (!still(cover, i)) {
                        float m = (float) (drop * cell * strength);
                        h[i] += (float) (m * (1 - fx) * (1 - fy));
                        h[i + 1] += (float) (m * fx * (1 - fy));
                        h[i + w] += (float) (m * (1 - fx) * fy);
                        h[i + w + 1] += (float) (m * fx * fy);
                    }
                } else {
                    double dig = Math.min((carry - soil) * 0.3, -fall);
                    soil += dig;
                    float m = (float) (dig * cell * strength);
                    for (int y = -REACH; y <= REACH; y++) {
                        int ty = iy + y;
                        if (ty < 0 || ty >= d) continue;
                        for (int x = -REACH; x <= REACH; x++) {
                            int tx = ix + x;
                            if (tx < 0 || tx >= w) continue;
                            int t = ty * w + tx;
                            if (!still(cover, t)) h[t] -= m * brush[(y + REACH) * side + x + REACH];
                        }
                    }
                }
                speed = Math.sqrt(Math.max(0, speed * speed - fall * 4));
                water *= 0.985;
            }
        }
        if (progress != null) progress.accept(1);
    }

    /** Slopes steeper than `degrees` slump until they can stand, over `rounds` passes: everywhere, or starting from the
     *  cells inside a circle if `radius` is more than 0. Ground can slide one cell past the circle. */
    public static void scree(float[] h, int w, int d, double cell, byte[] cover, double degrees, int rounds, double cx, double cy, double radius) {
        int x0 = 1, y0 = 1, x1 = w - 2, y1 = d - 2;
        if (radius > 0) {
            x0 = Math.max(x0, (int) Math.floor(cx - radius));
            y0 = Math.max(y0, (int) Math.floor(cy - radius));
            x1 = Math.min(x1, (int) Math.ceil(cx + radius));
            y1 = Math.min(y1, (int) Math.ceil(cy + radius));
        }
        float stand = (float) (Math.tan(Math.toRadians(degrees)) * cell);
        int[] ox = { 1, -1, 0, 0 }, oy = { 0, 0, 1, -1 };
        for (int r = 0; r < rounds; r++)
            for (int y = y0; y <= y1; y++)
                for (int x = x0; x <= x1; x++) {
                    int i = y * w + x;
                    if (still(cover, i)) continue;
                    if (radius > 0 && Math.hypot(x + 0.5 - cx, y + 0.5 - cy) >= radius) continue;
                    int to = -1;
                    float worst = stand;
                    for (int k = 0; k < 4; k++) {
                        int j = i + ox[k] + oy[k] * w;
                        float diff = h[i] - h[j];
                        if (diff > worst && !still(cover, j)) { worst = diff; to = j; }
                    }
                    if (to >= 0) {
                        float move = (worst - stand) * 0.5f;
                        h[i] -= move;
                        h[to] += move;
                    }
                }
    }
}
