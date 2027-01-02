// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Ground height from the open Terrain Tiles on AWS, in their "terrarium" PNG encoding: each pixel's height in
 * metres is R * 256 + G + B / 256 - 32768. Tiles are cached on disk by Http and in memory here; heights between
 * pixels are interpolated bilinearly. A tile the service doesn't have (open ocean) reads as sea level.
 */
public final class Elevation {
    public static final List<String> TEMPLATES = java.util.Arrays.asList(
            "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/%d/%d/%d.png",
            "https://elevation-tiles-prod.s3.amazonaws.com/terrarium/%d/%d/%d.png");
    public static final int MAX_ZOOM = 15;

    private final Http http;
    private final int zoom;
    private final Map<Long, float[]> tiles = new HashMap<>();
    private int fetched;

    public Elevation(Http http, int zoom) {
        this.http = http;
        this.zoom = Math.max(0, Math.min(MAX_ZOOM, zoom));
    }

    public int zoom() { return zoom; }
    public int tilesUsed() { return fetched; }

    /** Height above sea level in metres at a point. */
    public double at(double lat, double lon) throws IOException {
        double fx = Tiles.x(lon, zoom) * 256 - 0.5, fy = Tiles.y(lat, zoom) * 256 - 0.5;
        int x0 = (int) Math.floor(fx), y0 = (int) Math.floor(fy);
        double tx = fx - x0, ty = fy - y0;
        double a = pixel(x0, y0), b = pixel(x0 + 1, y0), c = pixel(x0, y0 + 1), d = pixel(x0 + 1, y0 + 1);
        return (a * (1 - tx) + b * tx) * (1 - ty) + (c * (1 - tx) + d * tx) * ty;
    }

    private double pixel(int px, int py) throws IOException {
        int n = 1 << zoom;
        int tx = Math.floorDiv(px, 256), ty = Math.floorDiv(py, 256);
        tx = Math.floorMod(tx, n);
        ty = Math.max(0, Math.min(n - 1, ty));
        float[] t = tile(tx, ty);
        return t[Math.floorMod(py, 256) * 256 + Math.floorMod(px, 256)];
    }

    private float[] tile(int x, int y) throws IOException {
        long k = ((long) x << 32) | y;
        float[] t = tiles.get(k);
        if (t != null) return t;
        String[] urls = new String[TEMPLATES.size()];
        for (int i = 0; i < urls.length; i++) urls[i] = String.format(TEMPLATES.get(i), zoom, x, y);
        try {
            t = http.sound("terrarium", key(zoom, x, y), () -> http.get("terrarium", key(zoom, x, y), java.util.Arrays.asList(urls)), Elevation::decode);
        } catch (Http.NotFound e) {
            t = new float[256 * 256];   // no land here
        }
        tiles.put(k, t);
        fetched++;
        return t;
    }

    /** One whole tile of heights, tried once, for drawing a map. */
    public static float[] tile(Http http, int z, int x, int y) throws IOException {
        String[] urls = new String[TEMPLATES.size()];
        for (int i = 0; i < urls.length; i++) urls[i] = String.format(TEMPLATES.get(i), z, x, y);
        try {
            return http.sound("terrarium", key(z, x, y), () -> http.getOnce("terrarium", key(z, x, y), java.util.Arrays.asList(urls)), Elevation::decode);
        } catch (Http.NotFound e) {
            return new float[256 * 256];
        }
    }

    public static String key(int z, int x, int y) { return z + "-" + x + "-" + y + ".png"; }

    /** Decodes a terrarium PNG into 256 x 256 heights. */
    public static float[] decode(byte[] png) throws IOException {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        if (img == null) throw new IOException("not an image");
        int w = img.getWidth(), h = img.getHeight();
        float[] out = new float[256 * 256];
        for (int y = 0; y < 256; y++)
            for (int x = 0; x < 256; x++) {
                int rgb = img.getRGB(Math.min(x, w - 1), Math.min(y, h - 1));
                int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                out[y * 256 + x] = (float) (r * 256 + g + b / 256.0 - 32768);
            }
        return out;
    }

    /** Encodes heights as a terrarium colour (for tests and for writing preview tiles). */
    public static int encode(double metres) {
        double v = metres + 32768;
        int r = (int) Math.floor(v / 256);
        int g = (int) Math.floor(v - r * 256);
        int b = (int) Math.round((v - r * 256 - g) * 256);
        if (b > 255) b = 255;
        return (Math.max(0, Math.min(255, r)) << 16) | (Math.max(0, Math.min(255, g)) << 8) | b;
    }
}
