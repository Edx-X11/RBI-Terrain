// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.ArrayList;
import java.util.List;

/**
 * A built area, ready to export: a height grid and a land-cover grid (row 0 is the north edge, like an image), plus
 * buildings and lines (roads, railways, rivers) in metres from the area's centre (x east, y north).
 */
public final class TerrainModel {
    public String name;
    public final GeoBox box;
    public final double cell;
    public final int width, height;
    public final float[] heights;
    public final byte[] classes;
    public final List<Building> buildings = new ArrayList<>();
    public final List<Way> ways = new ArrayList<>();
    public final List<String> credits = new ArrayList<>();

    public static final class Building {
        private final double[] ring;
        private final double heightM;
        private final int levels;
        private final String type;
        private final String name;

        public Building(double[] ring, double heightM, int levels, String type, String name) {
            this.ring = ring;
            this.heightM = heightM;
            this.levels = levels;
            this.type = type;
            this.name = name;
        }

        public double[] ring() { return ring; }
        public double heightM() { return heightM; }
        public int levels() { return levels; }
        public String type() { return type; }
        public String name() { return name; }
    }

    public static final class Way {
        private final double[] line;
        private final String kind;
        private final String type;
        private final double widthM;
        private final String name;
        private final boolean bridge;
        private final boolean tunnel;

        public Way(double[] line, String kind, String type, double widthM, String name, boolean bridge, boolean tunnel) {
            this.line = line;
            this.kind = kind;
            this.type = type;
            this.widthM = widthM;
            this.name = name;
            this.bridge = bridge;
            this.tunnel = tunnel;
        }

        public double[] line() { return line; }
        public String kind() { return kind; }
        public String type() { return type; }
        public double widthM() { return widthM; }
        public String name() { return name; }
        public boolean bridge() { return bridge; }
        public boolean tunnel() { return tunnel; }
    }

    public TerrainModel(String name, GeoBox box, double cell, int width, int height) {
        this.name = name;
        this.box = box;
        this.cell = cell;
        this.width = width;
        this.height = height;
        this.heights = new float[width * height];
        this.classes = new byte[width * height];
    }

    /** The same land again, safe to work on while this one changes. */
    public TerrainModel copy() {
        TerrainModel o = new TerrainModel(name, box, cell, width, height);
        System.arraycopy(heights, 0, o.heights, 0, heights.length);
        System.arraycopy(classes, 0, o.classes, 0, classes.length);
        o.buildings.addAll(buildings);
        o.ways.addAll(ways);
        o.credits.addAll(credits);
        return o;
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
