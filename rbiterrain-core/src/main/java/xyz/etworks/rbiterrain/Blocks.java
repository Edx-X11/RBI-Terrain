// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Fills boxes of a {@link BlockPlan} with a game's blocks. Safe to use from several threads at once. */
final class Blocks {
    /** Every block the plan can use; the number 0 is always air. */
    final List<String> names = new ArrayList<>();
    final GamePalette game;
    final BlockPlan plan;

    private final Map<String, Short> ids = new HashMap<>();
    private final short[][] tops = new short[32][], plants = new short[32][];
    private final short[] unders = new short[32];
    private final short water, stone, deep, floor, window, storey;
    private final short[] walls, roofs, trunks, leaves;
    private final int reach;

    Blocks(BlockPlan plan, GamePalette game, String air) {
        this.plan = plan;
        this.game = game;
        id(air);
        for (int i = 0; i < 32; i++) {
            tops[i] = ids(game.ground[i].top);
            unders[i] = id(game.ground[i].under);
            plants[i] = ids(game.ground[i].plants);
        }
        water = id(game.parts.get("water")[0]);
        stone = id(game.parts.get("stone")[0]);
        deep = id(game.parts.get("deep")[0]);
        floor = id(game.parts.get("floor")[0]);
        window = id(game.parts.get("window")[0]);
        storey = id(game.parts.get("storey")[0]);
        walls = ids(game.parts.get("wall"));
        roofs = ids(game.parts.get("roof"));
        trunks = new short[game.trees.size()];
        leaves = new short[game.trees.size()];
        for (int i = 0; i < trunks.length; i++) { trunks[i] = id(game.trees.get(i).trunk); leaves[i] = id(game.trees.get(i).leaves); }
        reach = 3;
    }

    private short id(String name) {
        Short s = ids.get(name);
        if (s == null) { ids.put(name, s = (short) names.size()); names.add(name); }
        return s;
    }

    private short[] ids(String[] ns) {
        short[] o = new short[ns.length];
        for (int i = 0; i < o.length; i++) o[i] = id(ns[i]);
        return o;
    }

    private static int pick(int n, double r) { return Math.min(n - 1, (int) (r * n)); }

    /**
     * Fills `out` (y, then z, then x fastest) for the box starting at x0, y0, z0. Columns outside the land stay air.
     */
    void fill(short[] out, int x0, int y0, int z0, int w, int h, int d) {
        Arrays.fill(out, (short) 0);
        int y1 = y0 + h - 1, layer = w * d;
        for (int z = 0; z < d; z++)
            for (int x = 0; x < w; x++) {
                int px = x0 + x, pz = z0 + z;
                if (px < 0 || pz < 0 || px >= plan.width || pz >= plan.depth) continue;
                int i = pz * plan.width + px, at = z * w + x, top = plan.top[i], c = plan.classes[i];
                int soil = 3 + (int) (Noise.random(11, px, pz) * 2), deepTop = game.seaY - 62 + (int) (Noise.random(12, px, pz) * 4);
                // Bare rock shows where the ground drops away steeply.
                boolean cliff = drop(px, pz, top) > 3 && c != LandClass.WATER.code && c != LandClass.BUILDING.code && c != LandClass.SNOW.code && c != LandClass.SAND.code;
                short under = cliff ? stone : unders[c], surface = cliff ? stone : tops[c][pick(tops[c].length, Noise.random(13, px, pz))];
                for (int y = Math.max(y0, plan.minY); y <= Math.min(y1, top); y++) {
                    short b = y == plan.minY ? floor : y == top ? surface : y > top - soil ? under : y < deepTop ? deep : stone;
                    out[(y - y0) * layer + at] = b;
                }
                if (plan.water[i] != BlockPlan.DRY) {
                    for (int y = Math.max(y0, top + 1); y <= Math.min(y1, plan.water[i]); y++) out[(y - y0) * layer + at] = water;
                } else if (plan.building[i] >= 0) {
                    house(out, i, px, pz, at, y0, y1, layer);
                } else if (!cliff && plants[c].length > 0 && top + 1 >= y0 && top + 1 <= y1 && top < plan.maxY) {
                    double r = Noise.random(14, px, pz);
                    double[] upTo = game.ground[c].plantUpTo;
                    for (int p = 0; p < upTo.length; p++) if (r < upTo[p]) {
                        // Plants only stand on soil, never on the odd stone or gravel in a mix.
                        if (surface == tops[c][0]) out[(top + 1 - y0) * layer + at] = plants[c][p];
                        break;
                    }
                }
            }
        if (trunks.length == 0) return;
        int g = BlockPlan.TREE_GAP;
        for (int sz = Math.floorDiv(z0 - reach, g); sz <= Math.floorDiv(z0 + d + reach, g); sz++)
            for (int sx = Math.floorDiv(x0 - reach, g); sx <= Math.floorDiv(x0 + w + reach, g); sx++) {
                int i = plan.treeIn(sx, sz);
                if (i >= 0) tree(out, i % plan.width, i / plan.width, x0, y0, z0, w, h, d);
            }
    }

    private int drop(int x, int z, int top) {
        int low = top;
        if (x > 0) low = Math.min(low, plan.top[z * plan.width + x - 1]);
        if (z > 0) low = Math.min(low, plan.top[(z - 1) * plan.width + x]);
        if (x < plan.width - 1) low = Math.min(low, plan.top[z * plan.width + x + 1]);
        if (z < plan.depth - 1) low = Math.min(low, plan.top[(z + 1) * plan.width + x]);
        return top - low;
    }

    private void house(short[] out, int i, int px, int pz, int at, int y0, int y1, int layer) {
        int b = plan.building[i], floorY = plan.floorY[b], roof = plan.roofY[b];
        boolean wall = plan.wall(px, pz);
        short brick = walls[pick(walls.length, Noise.random(21, b, 0))], tile = roofs[pick(roofs.length, Noise.random(22, b, 0))];
        for (int y = Math.max(y0, floorY + 1); y <= Math.min(y1, roof); y++) {
            int up = (y - floorY - 1) % 4;
            short s = 0;
            if (y == roof) s = tile;
            else if (wall) s = (up == 1 || up == 2) && Math.floorMod(px + pz, 3) != 0 && roof - y > 1 ? window : brick;
            else if (up == 3 && roof - y > 2) s = storey;
            out[(y - y0) * layer + at] = s;
        }
    }

    private void tree(short[] out, int tx, int tz, int x0, int y0, int z0, int w, int h, int d) {
        double r = Noise.random(31, tx, tz);
        int k = 0;
        while (k < trunks.length - 1 && r > game.trees.get(k).upTo) k++;
        GamePalette.Tree t = game.trees.get(k);
        int ground = plan.top[tz * plan.width + tx], tall = t.low + (int) (Noise.random(32, tx, tz) * (t.high - t.low + 1)), peak = ground + tall;
        if (peak + 2 > plan.maxY || drop(tx, tz, ground) > 3) return;
        for (int y = t.pine ? ground + 2 : peak - 2; y <= peak + 1; y++) {
            int fromTop = peak + 1 - y;
            double rad = t.pine ? (fromTop == 0 ? 0.5 : Math.min(2.6, 0.9 + fromTop * 0.28 + (fromTop % 2 == 0 ? 0 : 0.7) - 0.4)) : fromTop <= 1 ? 1.45 : 2.4;
            int q = (int) Math.ceil(rad);
            for (int dz = -q; dz <= q; dz++)
                for (int dx = -q; dx <= q; dx++)
                    if (dx * dx + dz * dz <= rad * rad) put(out, leaves[k], tx + dx, y, tz + dz, x0, y0, z0, w, h, d, false);
        }
        for (int y = ground + 1; y <= peak; y++) put(out, trunks[k], tx, y, tz, x0, y0, z0, w, h, d, true);
    }

    private void put(short[] out, short b, int x, int y, int z, int x0, int y0, int z0, int w, int h, int d, boolean over) {
        x -= x0;
        y -= y0;
        z -= z0;
        if (x < 0 || y < 0 || z < 0 || x >= w || y >= h || z >= d || x + x0 < 0 || z + z0 < 0 || x + x0 >= plan.width || z + z0 >= plan.depth) return;
        int i = (y * d + z) * w + x;
        if (over || out[i] == 0) out[i] = b;
    }

    String biome(int x, int z) {
        x = Math.max(0, Math.min(plan.width - 1, x));
        z = Math.max(0, Math.min(plan.depth - 1, z));
        int i = z * plan.width + x;
        return plan.water[i] != BlockPlan.DRY ? "minecraft:river" : game.ground[plan.classes[i]].biome;
    }

    /** "minecraft:oak_log[axis=y]" into its name and its properties. */
    static Map<String, Object> state(String text) {
        Map<String, Object> o = new java.util.LinkedHashMap<>();
        int b = text.indexOf('[');
        o.put("Name", b < 0 ? text : text.substring(0, b));
        if (b > 0) {
            Map<String, Object> p = new java.util.LinkedHashMap<>();
            for (String kv : text.substring(b + 1, text.length() - 1).split(",")) {
                int e = kv.indexOf('=');
                p.put(kv.substring(0, e).trim(), kv.substring(e + 1).trim());
            }
            o.put("Properties", p);
        }
        return o;
    }
}
