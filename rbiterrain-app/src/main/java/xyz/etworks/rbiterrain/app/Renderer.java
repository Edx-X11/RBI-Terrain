// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.stream.IntStream;
import xyz.etworks.rbiterrain.BlockPlan;
import xyz.etworks.rbiterrain.LandClass;
import xyz.etworks.rbiterrain.Meshes;
import xyz.etworks.rbiterrain.Noise;

/**
 * Draws the land in 3D with nothing but the processor, so it looks the same on a new Mac, a 32-bit laptop and a
 * virtual machine with no graphics card. Ground far away is drawn with bigger triangles; the picture is filled in
 * strips, one for each processor.
 */
final class Renderer {
    /** A finished picture, and how far away everything in it is. */
    static final class Frame {
        final int w, h;
        final BufferedImage image;
        final int[] pix;
        final float[] near;      // one over the distance; 0 is sky
        double[] eye = new double[3], right = new double[3], up = new double[3], ahead = new double[3];
        double focal;
        int triangles;

        Frame(int w, int h) {
            this.w = w;
            this.h = h;
            image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            pix = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
            near = new float[w * h];
        }

        /** The point in the world drawn at a place in the picture (0 to 1 across and down), or null for sky. */
        double[] world(double fx, double fy) {
            int x = (int) (fx * w), y = (int) (fy * h);
            if (x < 0 || y < 0 || x >= w || y >= h || near[y * w + x] <= 0) return null;
            double d = 1 / near[y * w + x], sx = (x + 0.5 - w / 2.0) / focal * d, sy = (h / 2.0 - y - 0.5) / focal * d;
            double[] p = new double[3];
            for (int k = 0; k < 3; k++) p[k] = eye[k] + right[k] * sx + up[k] * sy + ahead[k] * d;
            return p;
        }

        /** Where a point in the world lands: across and down (0 to 1), and its distance. Null if it's behind you. */
        double[] screen(double x, double y, double z) {
            double dx = x - eye[0], dy = y - eye[1], dz = z - eye[2], d = dx * ahead[0] + dy * ahead[1] + dz * ahead[2];
            if (d <= 0) return null;
            return new double[] { 0.5 + (dx * right[0] + dy * right[1] + dz * right[2]) / d * focal / w, 0.5 - (dx * up[0] + dy * up[1] + dz * up[2]) / d * focal / h, d };
        }
    }

    /** Triangles on the screen: three corners of x, y, 1/distance, u/distance, v/distance. */
    private final class Batch {
        float[] v = new float[15 * 64];
        int[] fill = new int[64];      // a flat colour with the top bit set, or the size of picture to use
        int n;
        float top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE;

        void tri(double[] a, double[] b, double[] c, int f) {
            if (a[2] < nearest && b[2] < nearest && c[2] < nearest) return;
            if (a[2] >= nearest && b[2] >= nearest && c[2] >= nearest) { add(a, b, c, f); return; }
            // Cut off the part behind the eye.
            double[][] in = { a, b, c }, out = new double[4][];
            int k = 0;
            for (int i = 0; i < 3; i++) {
                double[] p = in[i], q = in[(i + 1) % 3];
                if (p[2] >= nearest) out[k++] = p;
                if (p[2] >= nearest != q[2] >= nearest) {
                    double t = (nearest - p[2]) / (q[2] - p[2]);
                    double[] r = new double[5];
                    for (int j = 0; j < 5; j++) r[j] = p[j] + (q[j] - p[j]) * t;
                    out[k++] = r;
                }
            }
            for (int i = 1; i + 1 < k; i++) add(out[0], out[i], out[i + 1], f);
        }

        private void add(double[] a, double[] b, double[] c, int f) {
            double ia = 1 / a[2], ib = 1 / b[2], ic = 1 / c[2];
            double ax = midX + a[0] * focal * ia, ay = midY - a[1] * focal * ia, bx = midX + b[0] * focal * ib, by = midY - b[1] * focal * ib, cx = midX + c[0] * focal * ic, cy = midY - c[1] * focal * ic;
            if (ax < 0 && bx < 0 && cx < 0 || ay < 0 && by < 0 && cy < 0 || ax > width && bx > width && cx > width || ay > height && by > height && cy > height) return;
            if ((bx - ax) * (cy - ay) - (by - ay) * (cx - ax) >= 0) return;   // facing away
            if (n * 15 + 15 > v.length) { v = Arrays.copyOf(v, v.length * 2); fill = Arrays.copyOf(fill, fill.length * 2); }
            int o = n * 15;
            v[o] = (float) ax;
            v[o + 1] = (float) ay;
            v[o + 2] = (float) ia;
            v[o + 3] = (float) (a[3] * ia);
            v[o + 4] = (float) (a[4] * ia);
            v[o + 5] = (float) bx;
            v[o + 6] = (float) by;
            v[o + 7] = (float) ib;
            v[o + 8] = (float) (b[3] * ib);
            v[o + 9] = (float) (b[4] * ib);
            v[o + 10] = (float) cx;
            v[o + 11] = (float) cy;
            v[o + 12] = (float) ic;
            v[o + 13] = (float) (c[3] * ic);
            v[o + 14] = (float) (c[4] * ic);
            fill[n++] = f;
            top = (float) Math.min(top, Math.min(ay, Math.min(by, cy)));
            bottom = (float) Math.max(bottom, Math.max(ay, Math.max(by, cy)));
        }

        /** Seen anticlockwise. */
        void quad(double[] a, double[] b, double[] c, double[] d, int f) { tri(a, b, c, f); tri(a, c, d, f); }
    }

    private Scene s;
    private int width, height;
    private double focal, midX, midY, nearest;
    private double[] eye, right, up, ahead;
    private double coarse;
    int skyTop, skyLow;

    private double[] see(double x, double y, double z, double u, double v) {
        x -= eye[0];
        y -= eye[1];
        z -= eye[2];
        return new double[] { x * right[0] + y * right[1] + z * right[2], x * up[0] + y * up[1] + z * up[2], x * ahead[0] + y * ahead[1] + z * ahead[2], u, v };
    }

    /** Draws everything into `f`. `coarse` is about how many pixels wide a triangle may be: 2 is fine, 6 is quick. */
    void draw(Scene scene, Camera cam, Frame f, double coarse, java.util.function.BooleanSupplier stop) {
        s = scene;
        this.coarse = coarse;
        width = f.w;
        height = f.h;
        midX = width / 2.0;
        midY = height / 2.0;
        focal = f.focal = height / 2.0 / Math.tan(Math.toRadians(Camera.FIELD / 2));
        double a = Math.toRadians(cam.yaw), p = Math.toRadians(cam.pitch);
        eye = f.eye = cam.position();
        ahead = f.ahead = new double[] { -Math.sin(a) * Math.cos(p), -Math.sin(p), -Math.cos(a) * Math.cos(p) };
        right = f.right = new double[] { Math.cos(a), 0, -Math.sin(a) };
        up = f.up = new double[] { -Math.sin(a) * Math.sin(p), Math.cos(p), -Math.cos(a) * Math.sin(p) };
        nearest = Math.max(0.05, cam.distance * 0.01);
        Arrays.fill(f.near, 0);
        boolean blocks = s.plan != null;
        int ax = blocks ? (s.plan.width - 1) / Scene.CHUNK + 1 : s.across, dn = blocks ? (s.plan.depth - 1) / Scene.CHUNK + 1 : s.down, n = ax * dn;
        Batch[] batches = new Batch[n + 1];
        IntStream.range(0, n + 1).parallel().forEach(i -> {
            if (stop.getAsBoolean()) return;
            Batch b = new Batch();
            if (i == n) { if (!blocks && s.buildings) houses(b); }
            else if (blocks) cubes(b, i % ax, i / ax, ax);
            else ground(b, i % ax, i / ax);
            if (b.n > 0) batches[i] = b;
        });
        if (stop.getAsBoolean()) return;
        int count = 0;
        for (Batch b : batches) if (b != null) count += b.n;
        f.triangles = count;
        int strips = Math.max(1, Math.min(height, Runtime.getRuntime().availableProcessors() * 4));
        IntStream.range(0, strips).parallel().forEach(k -> {
            int y0 = height * k / strips, y1 = height * (k + 1) / strips;
            for (Batch b : batches) if (b != null && b.top < y1 && b.bottom >= y0) fill(f, b, y0, y1);
            air(f, y0, y1);
        });
    }

    // ------------------------------------------------------------ filling in

    private void fill(Frame f, Batch b, int y0, int y1) {
        float[] v = b.v, near = f.near;
        int[] pix = f.pix;
        for (int t = 0; t < b.n; t++) {
            int o = t * 15;
            float ax = v[o], ay = v[o + 1], bx = v[o + 5], by = v[o + 6], cx = v[o + 10], cy = v[o + 11];
            int ty = (int) Math.ceil(Math.max(y0, Math.min(ay, Math.min(by, cy)) - 0.5f)), ey = (int) Math.min(y1 - 1, Math.floor(Math.max(ay, Math.max(by, cy)) - 0.5f));
            if (ty > ey) continue;
            int tx = (int) Math.ceil(Math.max(0, Math.min(ax, Math.min(bx, cx)) - 0.5f)), ex = (int) Math.min(width - 1, Math.floor(Math.max(ax, Math.max(bx, cx)) - 0.5f));
            if (tx > ex) continue;
            float area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax), k = 1 / area;
            // How much each corner counts for, and how that changes a pixel to the right.
            float d0 = (by - cy) * k, d1 = (cy - ay) * k, e0 = (cx - bx) * k, e1 = (ax - cx) * k;
            float az = v[o + 2], bz = v[o + 7], cz = v[o + 12], iz = az * d0 + bz * d1 - cz * (d0 + d1);
            int fl = b.fill[t];
            boolean flat = fl < 0;
            float au = v[o + 3], av = v[o + 4], bu = v[o + 8], bv = v[o + 9], cu = v[o + 13], cv = v[o + 14];
            for (int y = ty; y <= ey; y++) {
                float py = y + 0.5f - cy, qx = tx + 0.5f - cx;
                float w0 = d0 * qx + e0 * py, w1 = d1 * qx + e1 * py;
                // Jump straight to the part of this row that's inside.
                int from = tx, to = ex;
                for (int s = 0; s < 3; s++) {
                    float at = s == 0 ? w0 : s == 1 ? w1 : 1 - w0 - w1, by1 = s == 0 ? d0 : s == 1 ? d1 : -d0 - d1;
                    if (by1 > 1e-12f) { float need = -at / by1; if (need > 0) from = Math.max(from, tx + (int) Math.ceil(Math.min(need, 1e7f) - 1e-4f)); }
                    else if (by1 < -1e-12f) { float most = at / -by1; to = most < 0 ? -1 : Math.min(to, tx + (int) Math.min(most + 1e-4f, 1e7f)); }
                    else if (at < 0) to = -1;
                }
                if (from > to) continue;
                float w0s = w0 + d0 * (from - tx), w1s = w1 + d1 * (from - tx);
                float z = az * w0s + bz * w1s + cz * (1 - w0s - w1s);
                int i = y * width + from;
                if (flat) {
                    for (int x = from; x <= to; x++, i++, z += iz) if (z > near[i]) { near[i] = z; pix[i] = fl & 0xffffff; }
                } else {
                    float u = au * w0s + bu * w1s + cu * (1 - w0s - w1s), q = av * w0s + bv * w1s + cv * (1 - w0s - w1s);
                    float du = au * d0 + bu * d1 - cu * (d0 + d1), dq = av * d0 + bv * d1 - cv * (d0 + d1);
                    for (int x = from; x <= to; x++, i++, z += iz, u += du, q += dq) if (z > near[i]) { near[i] = z; pix[i] = paint(u / z, q / z, fl, z); }
                }
            }
        }
    }

    private static final byte[] SPECKLE = new byte[256 * 256];
    static {
        Noise n = new Noise(4);
        for (int y = 0; y < 256; y++) for (int x = 0; x < 256; x++) SPECKLE[y * 256 + x] = (byte) (n.at((x < 128 ? x : 255 - x) * 0.16, (y < 128 ? y : 255 - y) * 0.16) * 12 + (Noise.random(6, x, y) - 0.5) * 14);
    }

    /** The ground's colour at a place in cells, from the copy of the picture that suits the distance. */
    private int paint(float u, float v, int level, float z) {
        int[] c = s.colour[level];
        int w = s.cw[level], h = s.ch[level];
        float k = 1f / (1 << level);
        int fx = (int) ((u * k - 0.5f) * 256), fy = (int) ((v * k - 0.5f) * 256);
        int x = fx >> 8, y = fy >> 8, tx = fx & 255, ty = fy & 255;
        int x1 = x + 1, y1 = y + 1;
        if (x < 0) x = 0; else if (x >= w) x = w - 1;
        if (y < 0) y = 0; else if (y >= h) y = h - 1;
        if (x1 < 0) x1 = 0; else if (x1 >= w) x1 = w - 1;
        if (y1 < 0) y1 = 0; else if (y1 >= h) y1 = h - 1;
        int a = c[y * w + x], b = c[y * w + x1], d = c[y1 * w + x], e = c[y1 * w + x1];
        int rb = mix(mix(a & 0xff00ff, b & 0xff00ff, tx), mix(d & 0xff00ff, e & 0xff00ff, tx), ty), g = mix(a >> 8 & 255, b >> 8 & 255, tx) * (256 - ty) + mix(d >> 8 & 255, e >> 8 & 255, tx) * ty >> 8;
        if (level == 0 && z * focal * s.m.cell > 9) {   // close up, give the ground some grit
            int q = SPECKLE[((int) (v * 20) & 255) * 256 + ((int) (u * 20) & 255)];
            LandClass lc = LandClass.of(s.m.classes[Math.min(s.h - 1, Math.max(0, (int) v)) * s.w + Math.min(s.w - 1, Math.max(0, (int) u))]);
            if (lc == LandClass.WATER) q = 0;
            int r = clamp((rb >> 16) + q), bl = clamp((rb & 255) + q);
            g = clamp(g + q);
            rb = r << 16 | bl;
        }
        if (s.contours) {
            float gh = (float) s.m.groundAt((u - s.w / 2.0) * s.m.cell, (s.h / 2.0 - v) * s.m.cell), every = contourStep;
            float at = gh / every, off = Math.abs(at - Math.round(at)) * every;
            if (off < contourWide / (z * focal)) { rb = rb >> 1 & 0x7f007f; g >>= 1; }
        }
        return rb | g << 8;
    }

    float contourStep = 50, contourWide = 1.2f;

    private static int clamp(int v) { return v < 0 ? 0 : v > 255 ? 255 : v; }
    private static int mix(int a, int b, int t) { return a * (256 - t) + b * t >>> 8 & 0xff00ff; }

    /** Sky behind, and haze with distance. */
    private void air(Frame f, int y0, int y1) {
        double far = s.size() * 1.9;
        int[] haze = new int[256];
        for (int y = y0; y < y1; y++) {
            double t = y / (double) height;
            int sky = blend(skyTop, skyLow, Math.pow(t, 0.8));
            for (int x = 0, i = y * width; x < width; x++, i++) {
                float z = f.near[i];
                if (z <= 0) { f.pix[i] = sky; continue; }
                double d = 1 / (z * far);
                int k = (int) (Math.min(0.8, d * d * 0.55) * 256);
                if (k > 3) f.pix[i] = blend8(f.pix[i], skyLow, k);
            }
        }
    }

    static int blend(int a, int b, double t) { return blend8(a, b, (int) (t * 256)); }

    private static int blend8(int a, int b, int t) {
        int rb = ((a & 0xff00ff) * (256 - t) + (b & 0xff00ff) * t) >>> 8 & 0xff00ff, g = ((a & 0xff00) * (256 - t) + (b & 0xff00) * t) >>> 8 & 0xff00;
        return rb | g;
    }

    // ------------------------------------------------------------ smooth ground

    /** False if a box can't be on the screen. Gives its nearest distance through `dist`. */
    private boolean visible(double x0, double y0, double z0, double x1, double y1, double z1, double[] dist) {
        double cx = (x0 + x1) / 2 - eye[0], cy = (y0 + y1) / 2 - eye[1], cz = (z0 + z1) / 2 - eye[2], r = Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0)) / 2;
        double d = cx * ahead[0] + cy * ahead[1] + cz * ahead[2];
        if (d + r < nearest) return false;
        double sx = Math.abs(cx * right[0] + cz * right[2]), sy = Math.abs(cx * up[0] + cy * up[1] + cz * up[2]);
        double kx = midX / focal, ky = midY / focal;
        if (sx - d * kx > r * Math.sqrt(1 + kx * kx) || sy - d * ky > r * Math.sqrt(1 + ky * ky)) return false;
        double ox = Math.max(0, Math.max(x0 - eye[0], eye[0] - x1)), oy = Math.max(0, Math.max(y0 - eye[1], eye[1] - y1)), oz = Math.max(0, Math.max(z0 - eye[2], eye[2] - z1));
        dist[0] = Math.max(nearest, Math.sqrt(ox * ox + oy * oy + oz * oz));
        return true;
    }

    private void ground(Batch b, int cx, int cy) {
        int C = Scene.CHUNK, x0 = cx * C, y0 = cy * C, x1 = Math.min(s.w - 1, x0 + C), y1 = Math.min(s.h - 1, y0 + C), k = cy * s.across + cx;
        double cell = s.m.cell, st = s.stretch, ox = s.m.x(0), oz = -s.m.y(0);
        double floor = s.base();
        boolean rim = cx == 0 || cy == 0 || x1 == s.w - 1 || y1 == s.h - 1;
        double[] dist = new double[1];
        if (!visible(ox + x0 * cell, rim ? floor : s.low[k] * st, oz + y0 * cell, ox + x1 * cell, s.high[k] * st + 25, oz + y1 * cell, dist)) return;
        double ppc = focal * cell / dist[0];
        int step = 1, level = 0;
        while (step < C && step * 2 * ppc <= coarse) { step *= 2; level++; }
        level = Math.max(0, Math.min(s.colour.length - 1, level - 1));
        int nx = (x1 - x0 + step - 1) / step + 1, ny = (y1 - y0 + step - 1) / step + 1;
        double[][] v = new double[nx * ny][];
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                int x = Math.min(x1, x0 + i * step), y = Math.min(y1, y0 + j * step);
                v[j * nx + i] = see(ox + x * cell, s.m.heights[y * s.w + x] * st, oz + y * cell, x + 0.5, y + 0.5);
            }
        for (int j = 0; j < ny - 1; j++)
            for (int i = 0; i < nx - 1; i++) {
                int q = j * nx + i;
                // Split along the flatter diagonal, which keeps ridges and gullies crisp.
                if (((i ^ j) & 1) == 0) { b.tri(v[q], v[q + nx], v[q + nx + 1], level); b.tri(v[q], v[q + nx + 1], v[q + 1], level); }
                else { b.tri(v[q], v[q + nx], v[q + 1], level); b.tri(v[q + 1], v[q + nx], v[q + nx + 1], level); }
            }
        // Edges hang down a little, to hide gaps beside coarser squares; at the rim of the land they go all the way.
        double hang = step * cell * 1.5 * st;
        for (int side = 0; side < 4; side++) {
            boolean edge = side == 0 ? cy == 0 : side == 1 ? y1 == s.h - 1 : side == 2 ? cx == 0 : x1 == s.w - 1;
            int n = side < 2 ? nx : ny;
            for (int i = 0; i < n - 1; i++) {
                int p = side == 0 ? i + 1 : side == 1 ? (ny - 1) * nx + i : side == 2 ? i * nx : (n - 1 - i) * nx + nx - 1;
                int q = side == 0 ? i : side == 1 ? (ny - 1) * nx + i + 1 : side == 2 ? (i + 1) * nx : (n - 2 - i) * nx + nx - 1;
                if (edge) rim(b, v[p], v[q], side, floor);
                else b.quad(v[p], lower(v[p], hang), lower(v[q], hang), v[q], level);
            }
        }
        if (s.trees) trees(b, x0, y0, x1, y1, dist[0]);
    }

    private double[] lower(double[] p, double by) { return new double[] { p[0] - by * right[1], p[1] - by * up[1], p[2] - by * ahead[1], p[3], p[4] }; }

    /** How high above y = 0 a seen point is, in the world. */
    private double worldY(double[] p) { return eye[1] + p[0] * right[1] + p[1] * up[1] + p[2] * ahead[1]; }

    private static final double[][] OUT = { { 0, 0, -1 }, { 0, 0, 1 }, { -1, 0, 0 }, { 1, 0, 0 } };

    private int lit(int rgb, double nx, double ny, double nz, double shade) {
        double l = Math.max(0, nx * s.sun[0] + ny * s.sun[1] + nz * s.sun[2]) * shade * (0.42 + 0.62 * s.day), a = 0.42 * (0.62 + 0.38 * s.day);
        int r = Scene.byteOf((rgb >> 16 & 255) * (l * (1 + s.warmth * 0.22) + a)), g = Scene.byteOf((rgb >> 8 & 255) * (l * (1 - s.warmth * 0.1) + a)), b = Scene.byteOf((rgb & 255) * (l * (0.93 - s.warmth * 0.42) + a * 1.1));
        return 0x80000000 | r << 16 | g << 8 | b;
    }

    /** The cut side of the land: soil on top, rock below. */
    private void rim(Batch b, double[] p, double[] q, int side, double floor) {
        double py = worldY(p), qy = worldY(q), deep = s.size() * 0.008;
        double[] n = OUT[side];
        double[] p1 = lower(p, Math.min(deep, py - floor)), q1 = lower(q, Math.min(deep, qy - floor)), p2 = lower(p, py - floor), q2 = lower(q, qy - floor);
        b.quad(p, p1, q1, q, lit(0x7a5644, n[0], n[1], n[2], 1));
        b.quad(p1, p2, q2, q1, lit(0x5d4a52, n[0], n[1], n[2], 1));
    }

    private void houses(Batch b) {
        Meshes.Mesh h = s.houses;
        double st = s.stretch;
        double[][] v = new double[h.vn][];
        for (int i = 0; i < h.vn; i++) v[i] = see(h.v[i * 3], h.v[i * 3 + 1] * st, h.v[i * 3 + 2], 0, 0);
        int[] tints = { 0xb08a7c, 0xa3948b, 0xc4b3a2, 0x94706a, 0xbfa79a };
        for (int t = 0; t < h.tn; t++) {
            int i = h.tri[t * 3], j = h.tri[t * 3 + 1], k = h.tri[t * 3 + 2];
            if (v[i][2] > 0 && 14 * focal / v[i][2] < 0.7) continue;   // smaller than a dot
            float ux = h.v[j * 3] - h.v[i * 3], uy = h.v[j * 3 + 1] - h.v[i * 3 + 1], uz = h.v[j * 3 + 2] - h.v[i * 3 + 2], wx = h.v[k * 3] - h.v[i * 3], wy = h.v[k * 3 + 1] - h.v[i * 3 + 1], wz = h.v[k * 3 + 2] - h.v[i * 3 + 2];
            double nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx, l = Math.max(1e-9, Math.sqrt(nx * nx + ny * ny + nz * nz));
            int rgb = ny / l > 0.5 ? 0x6e5a62 : tints[Math.floorMod((int) (h.v[i * 3] * 0.02 + h.v[i * 3 + 2] * 0.03), tints.length)];
            b.tri(v[i], v[j], v[k], lit(rgb, nx / l, ny / l, nz / l, 1));
        }
    }

    private static final double TREE = 12;

    private void trees(Batch b, int x0, int y0, int x1, int y1, double dist) {
        double least = coarse > 4 ? 7 : 3.2, cell = s.m.cell;
        if (14 * s.stretch * focal / dist < least) return;
        double ox = s.m.x(0) + x0 * cell, oz = -s.m.y(0) + y0 * cell, wide = (x1 - x0) * cell, deep = (y1 - y0) * cell;
        int gx0 = (int) Math.ceil(ox / TREE), gx1 = (int) Math.ceil((ox + wide) / TREE), gz0 = (int) Math.ceil(oz / TREE), gz1 = (int) Math.ceil((oz + deep) / TREE);
        if ((long) (gx1 - gx0) * (gz1 - gz0) > 40000) return;
        for (int gz = gz0; gz < gz1; gz++)
            for (int gx = gx0; gx < gx1; gx++) {
                double x = (gx + Noise.random(41, gx, gz) * 0.8) * TREE, z = (gz + Noise.random(42, gx, gz) * 0.8) * TREE;
                int c = (int) Math.floor(s.m.col(x)), r = (int) Math.floor(s.m.row(-z));
                if (c < 0 || r < 0 || c >= s.w || r >= s.h) continue;
                LandClass lc = s.m.classAt(c, r);
                double chance = lc == LandClass.WOOD ? 0.85 : lc == LandClass.PARK || lc == LandClass.CEMETERY ? 0.12 : lc == LandClass.RESIDENTIAL ? 0.05 : lc == LandClass.HEATH ? 0.012 : lc == LandClass.GRASS ? 0.006 : 0;
                if (Noise.random(43, gx, gz) >= chance) continue;
                double gy = s.m.groundAt(x, -z), dx = x - eye[0], dy = gy * s.stretch - eye[1], dz = z - eye[2], d = dx * ahead[0] + dy * ahead[1] + dz * ahead[2];
                double tall = (9 + 9 * Noise.random(44, gx, gz)) * s.stretch, px = d > nearest ? tall * focal / d : 1000;
                if (px < least) continue;
                tall *= Math.min(1, (px - least) / least);
                boolean pine = Noise.random(45, gx, gz) < 0.62;
                double wd = pine ? tall * 0.24 / s.stretch : tall * 0.34 / s.stretch, shade = s.shadow[r * s.w + c] > 6 ? 0.25 : 1;
                int rgb = pine ? 0x34523c : 0x55703f;
                if (Noise.random(46, gx, gz) < 0.5) rgb += 0x0a0a04;
                tree(b, x, gy * s.stretch, z, wd, tall, rgb, pine, shade);
            }
    }

    private void tree(Batch b, double x, double y, double z, double wide, double tall, int rgb, boolean pine, double shade) {
        double[] tip = see(x, y + tall, z, 0, 0);
        double waist = pine ? y + tall * 0.1 : y + tall * 0.45;
        double[][] r = new double[4][];
        for (int i = 0; i < 4; i++) r[i] = see(x + (i == 0 || i == 3 ? -wide : wide), waist, z + (i < 2 ? -wide : wide), 0, 0);
        double[] foot = pine ? null : see(x, y, z, 0, 0);
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            double nx = i == 1 ? 0.85 : i == 3 ? -0.85 : 0, nz = i == 0 ? -0.85 : i == 2 ? 0.85 : 0;
            b.tri(tip, r[j], r[i], lit(rgb, nx, 0.5, nz, shade));
            if (foot != null) b.tri(foot, r[i], r[j], lit(rgb, nx, -0.4, nz, shade * 0.6));
        }
    }

    // ------------------------------------------------------------ blocks

    private double bx0, bz0, mpb;

    private void cubes(Batch b, int cx, int cz, int across) {
        BlockPlan p = s.plan;
        mpb = p.options.metresPerBlock;
        bx0 = -p.width * mpb / 2;
        bz0 = -p.depth * mpb / 2;
        int C = Scene.CHUNK, x0 = cx * C, z0 = cz * C, x1 = Math.min(p.width, x0 + C), z1 = Math.min(p.depth, z0 + C), k = cz * across + cx;
        double st = s.stretch, floor = s.base();
        boolean rim = cx == 0 || cz == 0 || x1 == p.width || z1 == p.depth;
        double[] dist = new double[1];
        if (!visible(bx0 + x0 * mpb, rim ? floor : s.metres((int) s.planLow[k]) * st, bz0 + z0 * mpb, bx0 + x1 * mpb, s.metres((int) s.planHigh[k] + 12) * st, bz0 + z1 * mpb, dist)) return;
        double ppb = focal * mpb / dist[0];
        int step = 1;
        while (step < C && step * 2 * ppb <= coarse * 1.3) step *= 2;
        boolean close = ppb > 9 && step == 1;
        for (int z = z0; z < z1; z += step)
            for (int x = x0; x < x1; x += step) {
                int i = z * p.width + x, top = Scene.surface(p, i), xe = Math.min(x1, x + step), ze = Math.min(z1, z + step);
                boolean water = p.water[i] != BlockPlan.DRY && p.building[i] < 0;
                double y = (s.metres(top) - (water ? p.options.up() * 0.12 : 0)) * st, wx0 = bx0 + x * mpb, wx1 = bx0 + xe * mpb, wz0 = bz0 + z * mpb, wz1 = bz0 + ze * mpb;
                int mc = Math.min(s.w - 1, (int) ((x + 0.5) * mpb / s.m.cell)), mr = Math.min(s.h - 1, (int) ((z + 0.5) * mpb / s.m.cell));
                double shade = Math.max(0.12, 1 - s.shadow[mr * s.w + mc] * st / (mpb * 1.5));
                int rgb = topColour(p, i, x, z);
                if (eye[1] > y) b.quad(see(wx0, y, wz0, 0, 0), see(wx0, y, wz1, 0, 0), see(wx1, y, wz1, 0, 0), see(wx1, y, wz0, 0, 0), lit(rgb, 0, 1, 0, shade));
                if (eye[2] > wz1) face(b, p, i, x, z, top, x, ze, 1, wx0, wx1, wz1, y, shade, step, close, floor);
                if (eye[2] < wz0) face(b, p, i, x, z, top, x, z - step, 0, wx0, wx1, wz0, y, shade, step, close, floor);
                if (eye[0] > wx1) face(b, p, i, x, z, top, xe, z, 3, wz0, wz1, wx1, y, shade, step, close, floor);
                if (eye[0] < wx0) face(b, p, i, x, z, top, x - step, z, 2, wz0, wz1, wx0, y, shade, step, close, floor);
            }
        if (p.options.trees && ppb * 6 > (coarse > 4.4 ? 8 : 2.6)) {
            int g = BlockPlan.TREE_GAP;
            for (int sz = z0 / g; sz <= (z1 - 1) / g; sz++)
                for (int sx = x0 / g; sx <= (x1 - 1) / g; sx++) {
                    int i = p.treeIn(sx, sz);
                    if (i < 0 || i % p.width < x0 || i % p.width >= x1 || i / p.width < z0 || i / p.width >= z1) continue;
                    cubeTree(b, p, i % p.width, i / p.width, ppb > 3);
                }
        }
    }

    private static final int[] WALLS = { 0x96604f, 0x7d7a78, 0xd0b0a0, 0x8a7068, 0xd8cba2 }, ROOFS = { 0x3c3a40, 0x49321d, 0x868a88 };

    private int topColour(BlockPlan p, int i, int x, int z) {
        if (p.building[i] >= 0) return ROOFS[(int) (Noise.random(22, p.building[i], 0) * 3)];
        LandClass c = LandClass.of(p.classes[i]);
        if (p.water[i] != BlockPlan.DRY) return Renderer.blend(0x4a7f9c, 0x2b5674, Math.min(1, (p.water[i] - p.top[i]) * p.options.up() / 12));
        double k = 1 + (Noise.random(13, x, z) - 0.5) * 0.16;
        int rgb = Scene.natural(c);
        return Scene.byteOf((rgb >> 16 & 255) * k) << 16 | Scene.byteOf((rgb >> 8 & 255) * k) << 8 | Scene.byteOf((rgb & 255) * k);
    }

    private static int sideColour(BlockPlan p, int i, int under, int x, int z, int y) {
        LandClass c = LandClass.of(p.classes[i]);
        boolean bare = c == LandClass.ROCK || c == LandClass.SNOW && under > 0;
        int rgb = c == LandClass.SNOW && under == 0 ? 0xe2e8ee : c == LandClass.SAND ? 0xd9c68f : bare || under > 3 ? 0x7f7c7b : 0x86603f;
        double k = 1 + (Noise.random(17, x * 31 + z, y) - 0.5) * 0.2;
        return Scene.byteOf((rgb >> 16 & 255) * k) << 16 | Scene.byteOf((rgb >> 8 & 255) * k) << 8 | Scene.byteOf((rgb & 255) * k);
    }

    /** One side of a column, down to its neighbour's top. */
    private void face(Batch b, BlockPlan p, int i, int x, int z, int top, int nx, int nz, int side, double a0, double a1, double at, double y, double shade, int step, boolean close, double floor) {
        double end;
        int low;
        if (nx < 0 || nz < 0 || nx >= p.width || nz >= p.depth) { low = top - 4; end = floor; }
        else {
            low = Scene.surface(p, nz * p.width + nx);
            if (low >= top && step == 1) return;
            low = Math.min(low, top) - (step > 1 ? step : 0);
            end = s.metres(low) * s.stretch;
            if (p.water[nz * p.width + nx] != BlockPlan.DRY) end -= p.options.up() * 0.12 * s.stretch;
        }
        double[] n = OUT[side];
        int bd = p.building[i];
        double was = y;
        int shown = Math.min(top - low, 40);
        boolean house = bd >= 0;
        if (!close && !house) {
            double soil = Math.max(end, s.metres(top - 4) * s.stretch);
            boolean cut = nx < 0 || nz < 0 || nx >= p.width || nz >= p.depth;
            // From far away a step is too thin to see as soil, so it takes after the top.
            int earth = cut ? 0x7a5644 : blend(sideColour(p, i, 1, x, z, 0), topColour(p, i, x, z), 0.6);
            wall(b, side, a0, a1, at, y, soil, lit(earth, n[0], n[1], n[2], cut ? 1 : shade));
            if (soil > end) wall(b, side, a0, a1, at, soil, end, lit(cut ? 0x5d4a52 : sideColour(p, i, 9, x, z, 0), n[0], n[1], n[2], cut ? 1 : shade));
            return;
        }
        int brick = house ? WALLS[(int) (Noise.random(21, bd, 0) * 5)] : 0;
        for (int q = 0; q < shown; q++) {
            int by = top - q;
            double next = q == shown - 1 ? end : Math.max(end, s.metres(by - 1) * s.stretch);
            int rgb;
            if (house) {
                int upBy = (by - p.floorY[bd] - 1) % 4;
                rgb = q == 0 ? ROOFS[(int) (Noise.random(22, bd, 0) * 3)] : (upBy == 1 || upBy == 2) && Math.floorMod(x + z, 3) != 0 && q > 1 ? 0x8fb4c4 : brick;
            } else rgb = sideColour(p, i, q, x, z, by);
            wall(b, side, a0, a1, at, was, next, lit(rgb, n[0], n[1], n[2], shade));
            was = next;
        }
    }

    private void wall(Batch b, int side, double a0, double a1, double at, double y1, double y0, int fill) {
        double[] p, q, r, t;
        switch (side) {
            case 1: p = see(a0, y1, at, 0, 0); q = see(a0, y0, at, 0, 0); r = see(a1, y0, at, 0, 0); t = see(a1, y1, at, 0, 0); break;
            case 0: p = see(a1, y1, at, 0, 0); q = see(a1, y0, at, 0, 0); r = see(a0, y0, at, 0, 0); t = see(a0, y1, at, 0, 0); break;
            case 3: p = see(at, y1, a1, 0, 0); q = see(at, y0, a1, 0, 0); r = see(at, y0, a0, 0, 0); t = see(at, y1, a0, 0, 0); break;
            default: p = see(at, y1, a0, 0, 0); q = see(at, y0, a0, 0, 0); r = see(at, y0, a1, 0, 0); t = see(at, y1, a1, 0, 0);
        }
        b.quad(p, q, r, t, fill);
    }

    private void box(Batch b, double x0, double x1, double y0, double y1, double z0, double z1, int rgb, double shade) {
        if (eye[1] > y1) b.quad(see(x0, y1, z0, 0, 0), see(x0, y1, z1, 0, 0), see(x1, y1, z1, 0, 0), see(x1, y1, z0, 0, 0), lit(rgb, 0, 1, 0, shade));
        if (eye[2] > z1) wall(b, 1, x0, x1, z1, y1, y0, lit(rgb, 0, 0, 1, shade));
        if (eye[2] < z0) wall(b, 0, x0, x1, z0, y1, y0, lit(rgb, 0, 0, -1, shade));
        if (eye[0] > x1) wall(b, 3, z0, z1, x1, y1, y0, lit(rgb, 1, 0, 0, shade));
        if (eye[0] < x0) wall(b, 2, z0, z1, x0, y1, y0, lit(rgb, -1, 0, 0, shade));
    }

    private void cubeTree(Batch b, BlockPlan p, int x, int z, boolean trunk) {
        double r = Noise.random(31, x, z), st = s.stretch;
        boolean pine = r < 0.55;
        int ground = p.top[z * p.width + x], tall = pine ? 6 + (int) (Noise.random(32, x, z) * 6) : 4 + (int) (Noise.random(32, x, z) * 3), peak = ground + tall;
        int rgb = pine ? 0x3c573c : r < 0.85 ? 0x4f7038 : 0x6d8551;
        double cx = bx0 + (x + 0.5) * mpb, cz = bz0 + (z + 0.5) * mpb;
        if (trunk) box(b, cx - mpb / 2, cx + mpb / 2, s.metres(ground) * st, s.metres(ground + 3) * st, cz - mpb / 2, cz + mpb / 2, 0x5b4128, 0.8);
        int parts = pine ? 4 : 2;
        for (int k = 0; k < parts; k++) {
            double lo = pine ? ground + 1 + (tall - 1.0) * k / 4 : k == 0 ? peak - 3 : peak - 1, hi = pine ? ground + 1 + (tall - 1.0) * (k + 1) / 4 + 0.6 : k == 0 ? peak - 1 : peak + 1;
            double wd = (pine ? 2.5 - k * 0.66 : k == 0 ? 2.5 : 1.5) * mpb;
            box(b, cx - wd, cx + wd, height(lo), height(hi), cz - wd, cz + wd, rgb + k * 0x060803, 0.95);
        }
    }

    private double height(double y) { return ((y + 0.5 - s.plan.seaY) * s.plan.options.up() + s.plan.options.seaMetres) * s.stretch; }
}
