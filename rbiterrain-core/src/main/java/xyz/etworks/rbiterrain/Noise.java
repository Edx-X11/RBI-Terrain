// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

/** Smooth random landscapes: gradient noise, and the layered kinds built from it. The same seed always gives the same land. */
public final class Noise {
    private final long seed;

    public Noise(long seed) { this.seed = seed; }

    /** A well-mixed number for a grid point, 0 to 2^32. */
    static long hash(long seed, int x, int y) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return (h ^ (h >>> 31)) & 0xFFFFFFFFL;
    }

    /** A steady random number from 0 to 1 for a grid point. */
    public static double random(long seed, int x, int y) { return hash(seed, x, y) / 4294967296.0; }

    private double grad(int ix, int iy, double dx, double dy) {
        double a = hash(seed, ix, iy) * (2 * Math.PI / 4294967296.0);
        return Math.cos(a) * dx + Math.sin(a) * dy;
    }

    /** One layer, from about -1 to 1. */
    public double at(double x, double y, double z) {
        int iz = (int) Math.floor(z);
        double f = z - iz, t = f * f * (3 - 2 * f), a = layer(x, y, iz), b = layer(x, y, iz + 1);
        return a + (b - a) * t;
    }

    /** One flat slice of the noise in three directions. */
    private double layer(double x, double y, int z) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        double fx = x - ix, fy = y - iy, sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
        long s = seed * 31 + z * 7919L;
        double a = random(s, ix, iy), b = random(s, ix + 1, iy), c = random(s, ix, iy + 1), d = random(s, ix + 1, iy + 1);
        return ((a + (b - a) * sx) * (1 - sy) + (c + (d - c) * sx) * sy) * 2 - 1;
    }

    public double at(double x, double y) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        double fx = x - ix, fy = y - iy;
        double u = fx * fx * fx * (fx * (fx * 6 - 15) + 10), v = fy * fy * fy * (fy * (fy * 6 - 15) + 10);
        double a = grad(ix, iy, fx, fy), b = grad(ix + 1, iy, fx - 1, fy), c = grad(ix, iy + 1, fx, fy - 1), d = grad(ix + 1, iy + 1, fx - 1, fy - 1);
        double top = a + (b - a) * u, low = c + (d - c) * u;
        return (top + (low - top) * v) * 1.5;
    }

    /** Layers added together, each twice as fine and half as strong: hills. */
    public double hills(double x, double y, int layers) {
        double sum = 0, amp = 1, total = 0;
        for (int i = 0; i < layers; i++) {
            sum += at(x + i * 17.3, y - i * 9.1) * amp;
            total += amp;
            amp *= 0.5;
            x *= 2.03;
            y *= 2.03;
        }
        return sum / total;
    }

    /** Layers folded into sharp crests, rougher high up and smoother low down: mountains. 0 to 1. */
    public double ridges(double x, double y, int layers) {
        double sum = 0, amp = 0.5, weight = 1, total = 0;
        for (int i = 0; i < layers; i++) {
            double n = 1 - Math.min(1, Math.abs(at(x - i * 31.7, y + i * 11.9)));
            n *= n;
            sum += n * amp * weight;
            total += amp;
            weight = Math.max(0, Math.min(1, n * 1.6));
            amp *= 0.5;
            x *= 2.07;
            y *= 2.07;
        }
        return sum / total;
    }
}
