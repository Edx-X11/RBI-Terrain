// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * A stamp from a picture: black is the ground it's put on, and white is its full height. Any height picture works,
 * and land can be copied out as one.
 */
public final class PictureStamp {
    public final String name;
    private final int w, h;
    private final float[] v;

    PictureStamp(String name, int w, int h, float[] v) {
        this.name = name;
        this.w = w;
        this.h = h;
        this.v = v;
    }

    public static PictureStamp read(Path p) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(p.toFile())) {
            java.util.Iterator<ImageReader> who = ImageIO.getImageReaders(in);
            if (!who.hasNext()) throw new IOException("that picture can't be read");
            ImageReader by = who.next();
            try {
                by.setInput(in, true, true);
                if ((long) by.getWidth(0) * by.getHeight(0) > 8192L * 8192) throw new IOException("that picture is too big. 8192 x 8192 is the most");
            } finally {
                by.dispose();
            }
        }
        BufferedImage img = ImageIO.read(p.toFile());
        if (img == null) throw new IOException("that picture can't be read");
        int step = (int) Math.ceil(Math.max(img.getWidth(), img.getHeight()) / 1024.0), w = img.getWidth() / step, h = img.getHeight() / step;
        if (w < 4 || h < 4) throw new IOException("that picture is too small");
        float[] v = new float[w * h];
        Raster r = img.getRaster();
        boolean grey = r.getNumBands() <= 2 && !(img.getColorModel() instanceof java.awt.image.IndexColorModel);
        float most = grey ? (1L << r.getSampleModel().getSampleSize(0)) - 1 : 765;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int c = grey ? 0 : img.getRGB(x * step, y * step);
                v[y * w + x] = (grey ? r.getSample(x * step, y * step, 0) : (c >> 16 & 255) + (c >> 8 & 255) + (c & 255)) / most;
            }
        return new PictureStamp(p.getFileName().toString().replaceFirst("\\.[^.]*$", ""), w, h, v);
    }

    /** Every .png in a folder, by name. Ones that can't be used are left out. */
    public static List<PictureStamp> all(Path dir) {
        List<PictureStamp> out = new ArrayList<>();
        if (Files.isDirectory(dir))
            try (DirectoryStream<Path> s = Files.newDirectoryStream(dir)) {
                for (Path p : s)
                    if (p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png"))
                        try { out.add(read(p)); } catch (IOException | RuntimeException e) { System.err.println(p + ": " + e.getMessage()); }
            } catch (IOException e) {
                System.err.println(dir + ": " + e.getMessage());
            }
        out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    /**
     * Copies a circle of land to a picture, standing on the height of its edge. Gives how tall it is in metres, which
     * is the height to stamp it at for the same again.
     */
    public static double copy(TerrainModel m, double cx, double cy, double radius, Path to) throws IOException {
        int n = (int) Math.max(32, Math.min(1024, Math.ceil(radius * 2)));
        double edge = 0;
        for (int a = 0; a < 72; a++) edge += height(m, cx + Math.cos(a * Math.PI / 36) * radius * 0.95, cy + Math.sin(a * Math.PI / 36) * radius * 0.95) / 72;
        double most = 0;
        double[] up = new double[n * n];
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                double u = (x + 0.5) / n * 2 - 1, v = (y + 0.5) / n * 2 - 1, r = Math.sqrt(u * u + v * v);
                up[y * n + x] = Math.max(0, height(m, cx + u * radius, cy + v * radius) - edge) * (1 - Stamp.step(0.8, 1, r));
                most = Math.max(most, up[y * n + x]);
            }
        if (most < 0.5) throw new IOException("there's nothing standing up from the ground there to copy");
        BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_USHORT_GRAY);
        for (int i = 0; i < up.length; i++) img.getRaster().setSample(i % n, i / n, 0, (int) Math.round(up[i] / most * 65535));
        Files.createDirectories(to.toAbsolutePath().getParent());
        ImageIO.write(img, "png", to.toFile());
        return most;
    }

    private static double height(TerrainModel m, double c, double r) { return m.groundAt(m.x(0) + (c - 0.5) * m.cell, m.y(0) - (r - 0.5) * m.cell); }

    /** 0 to 1 at a place on the picture, -1 to 1 across it. */
    double at(double u, double v) {
        double k = Math.max(w, h), px = u * k / 2 + w / 2.0 - 0.5, py = v * k / 2 + h / 2.0 - 0.5;
        int x = (int) Math.floor(px), y = (int) Math.floor(py);
        double tx = px - x, ty = py - y;
        return (dot(x, y) * (1 - tx) + dot(x + 1, y) * tx) * (1 - ty) + (dot(x, y + 1) * (1 - tx) + dot(x + 1, y + 1) * tx) * ty;
    }

    private double dot(int x, int y) { return x < 0 || y < 0 || x >= w || y >= h ? 0 : v[y * w + x]; }

    public void put(TerrainModel m, double cx, double cy, double radius, double metres, double turn) {
        Stamp.lay(m, cx, cy, radius, turn, 1, (u, v) -> {
            double r = Math.sqrt(u * u + v * v);
            return r >= 1 ? 0 : at(u, v) * metres * (1 - Stamp.step(0.9, 1, r));
        });
    }
}
