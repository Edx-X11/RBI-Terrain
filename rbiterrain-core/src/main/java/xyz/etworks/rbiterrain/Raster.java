// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.Arrays;
import java.util.List;

/** Draws shapes into a grid: polygons filled even-odd (so holes stay holes) and thick lines. */
public final class Raster {
    private Raster() {}

    /** Calls `cell` for every cell whose centre is inside the rings. Coordinates are in cells (x right, y down). */
    public static void fill(List<double[]> rings, int width, int height, java.util.function.IntBinaryOperator cell) {
        double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (double[] r : rings) for (int i = 1; i < r.length; i += 2) { minY = Math.min(minY, r[i]); maxY = Math.max(maxY, r[i]); }
        int y0 = Math.max(0, (int) Math.floor(minY)), y1 = Math.min(height - 1, (int) Math.ceil(maxY));
        double[] xs = new double[64];
        for (int y = y0; y <= y1; y++) {
            double cy = y + 0.5;
            int n = 0;
            for (double[] r : rings) {
                for (int i = 0; i + 3 < r.length; i += 2) {
                    double ax = r[i], ay = r[i + 1], bx = r[i + 2], by = r[i + 3];
                    if ((ay <= cy) == (by <= cy)) continue;
                    if (n == xs.length) xs = Arrays.copyOf(xs, n * 2);
                    xs[n++] = ax + (cy - ay) / (by - ay) * (bx - ax);
                }
            }
            Arrays.sort(xs, 0, n);
            for (int k = 0; k + 1 < n; k += 2) {
                int xa = Math.max(0, (int) Math.ceil(xs[k] - 0.5)), xb = Math.min(width - 1, (int) Math.floor(xs[k + 1] - 0.5));
                for (int x = xa; x <= xb; x++) cell.applyAsInt(x, y);
            }
        }
    }

    /** Calls `cell` for every cell within `radius` cells of the polyline. */
    public static void line(double[] pts, double radius, int width, int height, java.util.function.IntBinaryOperator cell) {
        double r2 = radius * radius;
        for (int i = 0; i + 3 < pts.length; i += 2) {
            double ax = pts[i], ay = pts[i + 1], bx = pts[i + 2], by = pts[i + 3];
            int x0 = Math.max(0, (int) Math.floor(Math.min(ax, bx) - radius)), x1 = Math.min(width - 1, (int) Math.ceil(Math.max(ax, bx) + radius));
            int y0 = Math.max(0, (int) Math.floor(Math.min(ay, by) - radius)), y1 = Math.min(height - 1, (int) Math.ceil(Math.max(ay, by) + radius));
            double dx = bx - ax, dy = by - ay, len2 = dx * dx + dy * dy;
            for (int y = y0; y <= y1; y++)
                for (int x = x0; x <= x1; x++) {
                    double px = x + 0.5 - ax, py = y + 0.5 - ay;
                    double t = len2 > 0 ? Math.max(0, Math.min(1, (px * dx + py * dy) / len2)) : 0;
                    double ex = px - t * dx, ey = py - t * dy;
                    if (ex * ex + ey * ey <= r2) cell.applyAsInt(x, y);
                }
        }
    }
}
