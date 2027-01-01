// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.Arrays;

/**
 * A landscape turned into columns of blocks. The preview in the app and every voxel export read the same plan, so
 * what you see is what you get.
 */
public final class BlockPlan {
    /** How the land becomes blocks. */
    public static final class Options {
        /** Metres in one block across the ground. */
        public double metresPerBlock = 1;
        /** Metres in one block upwards, or 0 to match the ground. */
        public double metresPerBlockUp = 0;
        /** The height in metres that becomes the game's sea level. */
        public double seaMetres = 0;
        public boolean trees = true, buildings = true;
        /** Caves underground, and ores in the rock. */
        public boolean caves, ores;

        public double up() { return metresPerBlockUp > 0 ? metresPerBlockUp : metresPerBlock; }

        public Options copy() {
            Options o = new Options();
            o.metresPerBlock = metresPerBlock;
            o.metresPerBlockUp = metresPerBlockUp;
            o.seaMetres = seaMetres;
            o.trees = trees;
            o.buildings = buildings;
            o.caves = caves;
            o.ores = ores;
            return o;
        }
    }

    public final TerrainModel model;
    public final Options options;
    public final int width, depth, minY, maxY, seaY;
    /** The y of the top solid block of each column, north row first. */
    public final short[] top;
    /** The y of the top water block, or Short.MIN_VALUE where it's dry. */
    public final short[] water;
    public final byte[] classes;
    /** Which building stands on a column (an index into the model's list), or -1. */
    public final int[] building;
    /** The y a building's walls rise to, and the y its floor is at. */
    public final short[] roofY, floorY;
    /** Columns that had to be cut off at the game's floor or ceiling. */
    public final int clipped;

    public static final short DRY = Short.MIN_VALUE;

    public BlockPlan(TerrainModel m, Options o, int minY, int maxY, int seaY) {
        this.model = m;
        this.options = o;
        this.minY = minY;
        this.maxY = maxY;
        this.seaY = seaY;
        long w = Math.max(1, Math.round(m.width * m.cell / o.metresPerBlock)), d = Math.max(1, Math.round(m.height * m.cell / o.metresPerBlock));
        if (w * d > 100_000_000L) throw new IllegalArgumentException("that's " + w + " x " + d + " blocks, which is too many. Use more metres a block");
        width = (int) w;
        depth = (int) d;
        int n = width * depth;
        top = new short[n];
        water = new short[n];
        classes = new byte[n];
        building = new int[n];
        roofY = new short[m.buildings.size()];
        floorY = new short[m.buildings.size()];
        Arrays.fill(building, -1);
        int[] cut = new int[depth];
        shape(0, 0, width - 1, depth - 1, cut);
        int sum = 0;
        for (int c : cut) sum += c;
        clipped = sum;
        carveWater();
        if (o.buildings) placeBuildings();
    }

    /** Takes the heights and cover of some columns from the land again. */
    private void shape(int x0, int z0, int x1, int z1, int[] cut) {
        TerrainModel m = model;
        double k = options.metresPerBlock / m.cell;
        Parallel.rows(z1 - z0 + 1, row -> {
            int z = z0 + row;
            for (int x = x0; x <= x1; x++) {
                double c = (x + 0.5) * k, r = (z + 0.5) * k;
                int ci = Math.min(m.width - 1, (int) c), ri = Math.min(m.height - 1, (int) r), i = z * width + x;
                LandClass lc = m.classAt(ci, ri);
                // Between cells the ground is smooth, but water keeps its own cell's height so it stays level.
                double h = lc == LandClass.WATER ? m.heightAt(ci, ri) : m.groundAt(m.x(0) + (c - 0.5) * m.cell, m.y(0) - (r - 0.5) * m.cell);
                int y = yOf(h);
                if (y < minY + 2 || y > maxY - 1) { cut[z]++; y = Math.max(minY + 2, Math.min(maxY - 1, y)); }
                top[i] = (short) y;
                classes[i] = (byte) lc.code;
                water[i] = lc == LandClass.WATER ? (short) y : DRY;
            }
        });
    }

    /**
     * Follows a change to the land's cells inside x0, y0, x1, y1 while it's being made. Water depths and buildings
     * there wait for a new plan. Gives the columns it changed the same way.
     */
    public int[] follow(int x0, int y0, int x1, int y1) {
        double k = model.cell / options.metresPerBlock;
        int[] b = { Math.max(0, (int) ((x0 - 1) * k)), Math.max(0, (int) ((y0 - 1) * k)), Math.min(width - 1, (int) ((x1 + 2) * k)), Math.min(depth - 1, (int) ((y1 + 2) * k)) };
        shape(b[0], b[1], b[2], b[3], new int[depth]);
        for (int z = b[1]; z <= b[3]; z++) for (int x = b[0]; x <= b[2]; x++) building[z * width + x] = -1;
        return b;
    }

    public BlockPlan(TerrainModel m, Options o, GamePalette g) { this(m, o, g.minY, g.maxY, g.seaY); }

    public int yOf(double metres) { return seaY + (int) Math.floor((metres - options.seaMetres) / options.up() + 0.5); }

    /** Lochs get deeper away from the shore, and rivers stay shallow. */
    private void carveWater() {
        short[] away = new short[width * depth];
        for (int i = 0; i < away.length; i++) away[i] = (short) (water[i] == DRY ? 0 : Short.MAX_VALUE / 2);
        for (int z = 0; z < depth; z++)
            for (int x = 0; x < width; x++) near(away, x, z, -1);
        for (int z = depth - 1; z >= 0; z--)
            for (int x = width - 1; x >= 0; x--) near(away, x, z, 1);
        double most = Math.max(2, 40 / options.up());
        for (int i = 0; i < away.length; i++)
            if (water[i] != DRY) top[i] = (short) Math.max(minY + 1, water[i] - (int) Math.max(1, Math.min(most, Math.round(away[i] * 0.3 * options.metresPerBlock / options.up()))));
    }

    private void near(short[] a, int x, int z, int step) {
        int i = z * width + x;
        if (a[i] == 0) return;
        int px = x + step, pz = z + step;
        if (px >= 0 && px < width) a[i] = (short) Math.min(a[i], a[i + step] + 1);
        if (pz >= 0 && pz < depth) a[i] = (short) Math.min(a[i], a[i + step * width] + 1);
    }

    private void placeBuildings() {
        TerrainModel m = model;
        double mpb = options.metresPerBlock;
        for (int b = 0; b < m.buildings.size(); b++) {
            TerrainModel.Building bd = m.buildings.get(b);
            double[] ring = bd.ring(), cells = new double[ring.length];
            for (int i = 0; i < ring.length; i += 2) {
                cells[i] = m.col(ring[i]) * m.cell / mpb;
                cells[i + 1] = m.row(ring[i + 1]) * m.cell / mpb;
            }
            int floor = Math.max(minY + 2, Math.min(maxY - 4, yOf(Exports.groundUnder(m, ring))));
            floorY[b] = (short) floor;
            roofY[b] = (short) Math.min(maxY, floor + Math.max(3, (int) Math.round(bd.heightM() / options.up())));
            final int id = b;
            Raster.fill(java.util.Collections.singletonList(cells), width, depth, (x, z) -> {
                int i = z * width + x;
                building[i] = id;
                top[i] = (short) floor;
                water[i] = DRY;
                classes[i] = (byte) LandClass.BUILDING.code;
                return 0;
            });
        }
    }

    /** Whether a building's column is part of its outside wall. */
    public boolean wall(int x, int z) {
        int b = building[z * width + x];
        return x == 0 || z == 0 || x == width - 1 || z == depth - 1 || building[z * width + x - 1] != b || building[z * width + x + 1] != b
                || building[(z - 1) * width + x] != b || building[(z + 1) * width + x] != b;
    }

    // ------------------------------------------------------------ trees

    /** Trees stand at most one to a square this many blocks wide. */
    public static final int TREE_GAP = 5;

    /** The column a square's tree stands on, or -1. The same plan always grows the same trees. */
    public int treeIn(int sx, int sz) {
        if (!options.trees) return -1;
        int x = sx * TREE_GAP + 1 + (int) (Noise.random(101, sx, sz) * (TREE_GAP - 2)), z = sz * TREE_GAP + 1 + (int) (Noise.random(202, sx, sz) * (TREE_GAP - 2));
        if (x < 0 || z < 0 || x >= width || z >= depth) return -1;
        int i = z * width + x;
        LandClass c = LandClass.of(classes[i]);
        double chance = c == LandClass.WOOD ? 0.8 : c == LandClass.PARK || c == LandClass.CEMETERY ? 0.06 : c == LandClass.RESIDENTIAL || c == LandClass.HEATH ? 0.012 : 0;
        return Noise.random(303, sx, sz) < chance ? i : -1;
    }

    /** The smallest whole number of metres a block that fits the land's height into a game, with room for trees on top. */
    public static double fit(TerrainModel m, double seaMetres, GamePalette g) {
        double high = Math.max(0, m.max() - seaMetres) / (g.maxY - g.seaY - 20), low = Math.max(0, seaMetres - m.min()) / (g.seaY - g.minY - 8);
        double need = Math.max(high, low);
        return need <= 1 ? 1 : Math.ceil(need * 2) / 2;
    }

    /** A sensible height to put at sea level: 0 if the land comes near it, or its lowest point. */
    public static double seaFor(TerrainModel m) {
        float low = m.min();
        return low <= 0 && low > -60 ? 0 : Math.floor(low);
    }
}
