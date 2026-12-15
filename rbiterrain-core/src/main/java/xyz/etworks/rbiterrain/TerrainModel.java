// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.ArrayList;
import java.util.List;

/**
 * A built area, ready to export: a height grid and a land-cover grid (row 0 is the north edge, like an image), plus
 * buildings and lines (roads, railways, rivers) in metres from the area's centre (x east, y north).
 */
public final class TerrainModel {
    public final String name;
    public final GeoBox box;
    public final double cell;
    public final int width, height;
    public final float[] heights;
    public final byte[] classes;
    public final List<Building> buildings = new ArrayList<>();
    public final List<Way> ways = new ArrayList<>();
    public final List<String> credits = new ArrayList<>();

    public record Building(double[] ring, double heightM, int levels, String type, String name) {}

    public record Way(double[] line, String kind, String type, double widthM, String name, boolean bridge, boolean tunnel) {}

    public TerrainModel(String name, GeoBox box, double cell, int width, int height) {
        this.name = name;
        this.box = box;
        this.cell = cell;
        this.width = width;
        this.height = height;
        this.heights = new float[width * height];
        this.classes = new byte[width * height];
    }

    public float heightAt(int col, int row) { return heights[row * width + col]; }
    public LandClass classAt(int col, int row) { return LandClass.of(classes[row * width + col]); }

    /** Metres east of the centre for a column's middle, and north for a row's middle. */
    public double x(int col) { return -width * cell / 2 + (col + 0.5) * cell; }
    public double y(int row) { return height * cell / 2 - (row + 0.5) * cell; }

    /** Grid coordinates (in cells, fractional) for a point in metres. */
    public double col(double x) { return (x + width * cell / 2) / cell; }
    public double row(double y) { return (height * cell / 2 - y) / cell; }

    public float min() { float m = Float.MAX_VALUE; for (float h : heights) m = Math.min(m, h); return m; }
    public float max() { float m = -Float.MAX_VALUE; for (float h : heights) m = Math.max(m, h); return m; }

    /** Height at a point in metres (bilinear), for placing buildings and roads on the ground. */
    public double groundAt(double x, double y) {
        double c = col(x) - 0.5, r = row(y) - 0.5;
        int c0 = (int) Math.floor(c), r0 = (int) Math.floor(r);
        double tx = c - c0, ty = r - r0;
        return (h(c0, r0) * (1 - tx) + h(c0 + 1, r0) * tx) * (1 - ty) + (h(c0, r0 + 1) * (1 - tx) + h(c0 + 1, r0 + 1) * tx) * ty;
    }

    private float h(int c, int r) {
        c = Math.max(0, Math.min(width - 1, c));
        r = Math.max(0, Math.min(height - 1, r));
        return heights[r * width + c];
    }
}
