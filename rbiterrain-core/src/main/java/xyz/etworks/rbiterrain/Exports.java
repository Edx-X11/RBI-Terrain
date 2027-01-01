// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;

/**
 * Writes a TerrainModel out:
 * <ul>
 * <li>a <b>.rbiterrain</b> package (a zip) that the Unity tool and the Minecraft mod read: terrain.json, heights
 *     (32-bit floats), land cover (bytes), features.json (buildings, roads, rails, rivers), a preview and the credits</li>
 * <li>a <b>preview PNG</b>: land cover coloured, lit with hill shading, roads and buildings drawn</li>
 * <li>a <b>web preview</b> JSON for the website's 3D viewer</li>
 * </ul>
 */
public final class Exports {
    private Exports() {}

    public static final int FORMAT_VERSION = 1;

    // ------------------------------------------------------------ the .rbiterrain package

    public static void writePackage(TerrainModel m, Path file) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        try (OutputStream os = Files.newOutputStream(file); ZipOutputStream zip = new ZipOutputStream(os)) {
            entry(zip, "terrain.json", Json.write(meta(m)).getBytes(StandardCharsets.UTF_8));
            ByteBuffer hb = ByteBuffer.allocate(m.heights.length * 4).order(ByteOrder.LITTLE_ENDIAN);
            for (float h : m.heights) hb.putFloat(h);
            entry(zip, "heights.f32", hb.array());
            entry(zip, "landcover.u8", m.classes);
            entry(zip, "features.json", Json.write(features(m)).getBytes(StandardCharsets.UTF_8));
            entry(zip, "preview.png", previewPng(m, 1024));
            entry(zip, "CREDITS.txt", (String.join("\n", m.credits) + "\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void entry(ZipOutputStream zip, String name, byte[] data) throws IOException {
        ZipEntry e = new ZipEntry(name);
        e.setTime(315532800000L);   // fixed time: the same area always makes the same file
        zip.putNextEntry(e);
        zip.write(data);
        zip.closeEntry();
    }

    public static Map<String, Object> meta(TerrainModel m) {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("format", "rbi-terrain");
        o.put("version", FORMAT_VERSION);
        o.put("name", m.name);
        o.put("box", Arrays.asList(m.box.south(), m.box.west(), m.box.north(), m.box.east()));
        o.put("centre", Arrays.asList(m.box.centreLat(), m.box.centreLon()));
        o.put("cellMetres", m.cell);
        o.put("width", m.width);
        o.put("height", m.height);
        o.put("rows", "north first");
        o.put("minHeight", m.min());
        o.put("maxHeight", m.max());
        Map<String, Object> legend = new LinkedHashMap<>();
        for (LandClass c : LandClass.values()) legend.put(String.valueOf(c.code), c.name().toLowerCase(java.util.Locale.ROOT));
        o.put("landcover", legend);
        Map<String, Object> files = new LinkedHashMap<>();
        files.put("heights", "heights.f32 (little-endian float32 metres, row-major, north row first)");
        files.put("landcover", "landcover.u8 (one byte per cell, codes in 'landcover')");
        files.put("features", "features.json (metres from the centre: x east, y north)");
        o.put("files", files);
        o.put("credits", m.credits);
        return o;
    }

    public static Map<String, Object> features(TerrainModel m) {
        List<Object> buildings = new ArrayList<>();
        for (TerrainModel.Building b : m.buildings) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("ring", b.ring());
            o.put("height", Math.round(b.heightM() * 10) / 10.0);
            if (b.levels() > 0) o.put("levels", b.levels());
            o.put("type", b.type());
            if (!b.name().isEmpty()) o.put("name", b.name());
            o.put("ground", Math.round(groundUnder(m, b.ring()) * 10) / 10.0);
            buildings.add(o);
        }
        List<Object> ways = new ArrayList<>();
        for (TerrainModel.Way w : m.ways) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("line", w.line());
            o.put("kind", w.kind());
            if (w.type() != null) o.put("type", w.type());
            o.put("width", w.widthM());
            if (!w.name().isEmpty()) o.put("name", w.name());
            if (w.bridge()) o.put("bridge", true);
            if (w.tunnel()) o.put("tunnel", true);
            ways.add(o);
        }
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("buildings", buildings);
        o.put("ways", ways);
        return o;
    }

    /** The lowest ground under a footprint, so a building on a slope doesn't float. */
    static double groundUnder(TerrainModel m, double[] ring) {
        double low = Double.MAX_VALUE;
        for (int i = 0; i < ring.length; i += 2) low = Math.min(low, m.groundAt(ring[i], ring[i + 1]));
        return low == Double.MAX_VALUE ? 0 : low;
    }

    // ------------------------------------------------------------ preview image

    /** Land cover coloured, shaded by the slope as if lit from the north-west, roads and buildings on top. */
    public static BufferedImage preview(TerrainModel m, int maxSide) {
        double scale = Math.min(1.0, maxSide / (double) Math.max(m.width, m.height));
        int w = Math.max(1, (int) Math.round(m.width * scale)), h = Math.max(1, (int) Math.round(m.height * scale));
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        double z = 1.6;   // a touch of vertical exaggeration so gentle slopes read
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int c = Math.min(m.width - 1, (int) (x / scale)), r = Math.min(m.height - 1, (int) (y / scale));
                int step = Math.max(1, (int) Math.round(1 / scale));
                double dzdx = (m.heightAt(Math.min(m.width - 1, c + step), r) - m.heightAt(Math.max(0, c - step), r)) / (2 * step * m.cell) * z;
                double dzdy = (m.heightAt(c, Math.min(m.height - 1, r + step)) - m.heightAt(c, Math.max(0, r - step))) / (2 * step * m.cell) * z;
                double shade = hillshade(dzdx, dzdy);
                LandClass lc = m.classAt(c, r);
                double k = lc == LandClass.WATER ? 0.85 + 0.15 * shade : 0.45 + 0.75 * shade;
                img.setRGB(x, y, tint(lc.rgb, k));
            }
        return img;
    }

    /** Light from the north-west, 45 degrees up. dzdy is the change going south (down the grid). */
    static double hillshade(double dzdx, double dzdy) {
        double nx = -dzdx, ny = dzdy, nz = 1;   // y flipped: the grid runs south, the light comes from the north
        double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
        double lx = -0.5, ly = 0.5, lz = Math.sqrt(0.5);
        return Math.max(0, (nx * lx + ny * ly + nz * lz) / len);
    }

    static int tint(int rgb, double k) {
        int r = (int) Math.min(255, ((rgb >> 16) & 255) * k), g = (int) Math.min(255, ((rgb >> 8) & 255) * k), b = (int) Math.min(255, (rgb & 255) * k);
        return (r << 16) | (g << 8) | b;
    }

    public static byte[] previewPng(TerrainModel m, int maxSide) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(preview(m, maxSide), "png", out);
        return out.toByteArray();
    }

    // ------------------------------------------------------------ web preview

    /**
     * Data for the website's 3D viewer: heights resampled to at most `side` x `side`, in decimetres as little-endian
     * int16 (base64), land cover the same way as bytes, and the major roads and rail as simplified lines.
     */
    public static Map<String, Object> web(TerrainModel m, int side) {
        double scale = Math.min(1.0, side / (double) Math.max(m.width, m.height));
        int w = Math.max(2, (int) Math.round(m.width * scale)), h = Math.max(2, (int) Math.round(m.height * scale));
        ByteBuffer hb = ByteBuffer.allocate(w * h * 2).order(ByteOrder.LITTLE_ENDIAN);
        byte[] lc = new byte[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int c = Math.min(m.width - 1, (int) ((x + 0.5) / scale)), r = Math.min(m.height - 1, (int) ((y + 0.5) / scale));
                hb.putShort((short) Math.max(-32768, Math.min(32767, Math.round(m.heightAt(c, r) * 10))));
                lc[y * w + x] = m.classes[r * m.width + c];
            }
        List<Object> lines = new ArrayList<>();
        for (TerrainModel.Way wy : m.ways) {
            boolean major = "rail".equals(wy.kind()) || ("road".equals(wy.kind()) && wy.type() != null
                    && wy.type().matches("motorway|trunk|primary|secondary|tertiary|unclassified"));
            if (!major || wy.tunnel()) continue;
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("k", wy.kind());
            line.put("p", simplify(wy.line(), m.cell * 2));
            lines.add(line);
        }
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("name", m.name);
        o.put("width", w);
        o.put("height", h);
        o.put("cellMetres", m.width * m.cell / w);
        o.put("min", m.min());
        o.put("max", m.max());
        o.put("heights", Base64.getEncoder().encodeToString(hb.array()));
        o.put("landcover", Base64.getEncoder().encodeToString(lc));
        Map<String, Object> colours = new LinkedHashMap<>();
        for (LandClass c : LandClass.values()) colours.put(String.valueOf(c.code), String.format("#%06x", c.rgb));
        o.put("colours", colours);
        o.put("lines", lines);
        o.put("buildings", m.buildings.size());
        o.put("credits", m.credits);
        return o;
    }

    /** Drops points closer than `tol` metres to the line (Douglas-Peucker), rounded to 0.1 m. */
    static double[] simplify(double[] pts, double tol) {
        int n = pts.length / 2;
        if (n < 3) return pts;
        boolean[] keep = new boolean[n];
        keep[0] = keep[n - 1] = true;
        dp(pts, 0, n - 1, tol * tol, keep);
        int k = 0;
        for (boolean b : keep) if (b) k++;
        double[] o = new double[k * 2];
        int j = 0;
        for (int i = 0; i < n; i++) if (keep[i]) { o[j++] = Math.round(pts[2 * i] * 10) / 10.0; o[j++] = Math.round(pts[2 * i + 1] * 10) / 10.0; }
        return o;
    }

    private static void dp(double[] p, int a, int b, double tol2, boolean[] keep) {
        if (b <= a + 1) return;
        double ax = p[2 * a], ay = p[2 * a + 1], bx = p[2 * b], by = p[2 * b + 1];
        double dx = bx - ax, dy = by - ay, len2 = dx * dx + dy * dy;
        int best = -1;
        double worst = -1;
        for (int i = a + 1; i < b; i++) {
            double px = p[2 * i] - ax, py = p[2 * i + 1] - ay;
            double t = len2 > 0 ? Math.max(0, Math.min(1, (px * dx + py * dy) / len2)) : 0;
            double ex = px - t * dx, ey = py - t * dy, d = ex * ex + ey * ey;
            if (d > worst) { worst = d; best = i; }
        }
        if (worst > tol2) {
            keep[best] = true;
            dp(p, a, best, tol2, keep);
            dp(p, best, b, tol2, keep);
        }
    }
}
