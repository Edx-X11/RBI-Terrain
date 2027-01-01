// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which blocks a voxel game uses for what: one JSON file a game, so a new game or a new look needs no code. The
 * built-in one is in resources/games; anybody can add more to a folder of their own.
 */
public final class GamePalette {
    public final String id, name, biome;
    public final int minY, maxY, seaY;
    final Ground[] ground = new Ground[32];
    final Map<String, String[]> parts = new LinkedHashMap<>();
    final List<Tree> trees = new ArrayList<>();
    final List<Ore> ores = new ArrayList<>();

    static final class Ground {
        String[] top;
        String under, biome;
        String[] plants = new String[0];
        double[] plantUpTo = new double[0];   // running totals, to pick with one random number
    }

    static final class Ore {
        String block, deep;
        int low, high;
        double share;
    }

    static final class Tree {
        String trunk, leaves;
        boolean pine;
        int low, high;
        double upTo;
    }

    private GamePalette(Map<?, ?> o) {
        id = text(o, "id");
        name = text(o, "name");
        biome = text(o, "biome");
        minY = whole(o, "minY");
        maxY = whole(o, "maxY");
        seaY = whole(o, "seaY");
        if (Math.floorMod(minY, 16) != 0 || Math.floorMod(maxY + 1, 16) != 0 || maxY <= minY || maxY - minY >= 4096 || seaY <= minY + 4 || seaY >= maxY)
            throw new IllegalArgumentException("minY must be a multiple of 16, maxY one less than a multiple of 16, and seaY between them");
        Map<?, ?> g = (Map<?, ?>) need(o, "ground");
        for (LandClass c : LandClass.values()) {
            Map<?, ?> e = (Map<?, ?>) g.get(c.name().toLowerCase(java.util.Locale.ROOT));
            if (e == null) continue;
            Ground r = new Ground();
            r.top = texts(need(e, "top"));
            r.under = text(e, "under");
            r.biome = e.get("biome") == null ? biome : text(e, "biome");
            if (e.get("plants") instanceof Map) {
                Map<?, ?> p = (Map<?, ?>) e.get("plants");
                r.plants = new String[p.size()];
                r.plantUpTo = new double[p.size()];
                double sum = 0;
                int i = 0;
                for (Map.Entry<?, ?> x : p.entrySet()) {
                    r.plants[i] = String.valueOf(x.getKey());
                    r.plantUpTo[i++] = sum += ((Number) x.getValue()).doubleValue();
                }
            }
            ground[c.code] = r;
        }
        if (ground[LandClass.GRASS.code] == null) throw new IllegalArgumentException("ground needs at least \"grass\"");
        for (int i = 0; i < ground.length; i++) if (ground[i] == null) ground[i] = ground[LandClass.GRASS.code];
        for (Map.Entry<?, ?> e : ((Map<?, ?>) need(o, "parts")).entrySet()) parts.put(String.valueOf(e.getKey()), texts(e.getValue()));
        for (String p : new String[] { "water", "stone", "deep", "floor", "wall", "window", "roof", "storey" })
            if (!parts.containsKey(p)) throw new IllegalArgumentException("parts needs \"" + p + "\"");
        if (o.get("ores") instanceof List)
            for (Object t : (List<?>) o.get("ores")) {
                Map<?, ?> e = (Map<?, ?>) t;
                Ore r = new Ore();
                r.block = text(e, "block");
                r.deep = e.get("deep") == null ? r.block : text(e, "deep");
                r.low = whole(e, "low");
                r.high = whole(e, "high");
                r.share = ((Number) need(e, "share")).doubleValue();
                ores.add(r);
            }
        if (o.get("trees") instanceof List) {
            double sum = 0;
            for (Object t : (List<?>) o.get("trees")) {
                Map<?, ?> e = (Map<?, ?>) t;
                Tree r = new Tree();
                r.trunk = text(e, "trunk");
                r.leaves = text(e, "leaves");
                r.pine = "pine".equals(e.get("shape"));
                r.low = Math.max(2, whole(e, "low"));
                r.high = Math.max(r.low, Math.min(24, whole(e, "high")));
                r.upTo = sum += ((Number) need(e, "share")).doubleValue();
                trees.add(r);
            }
            for (Tree t : trees) t.upTo /= sum;
        }
    }

    private static Object need(Map<?, ?> o, String k) {
        Object v = o.get(k);
        if (v == null) throw new IllegalArgumentException("\"" + k + "\" is missing");
        return v;
    }

    private static String text(Map<?, ?> o, String k) { return String.valueOf(need(o, k)); }
    private static int whole(Map<?, ?> o, String k) { return ((Number) need(o, k)).intValue(); }

    private static String[] texts(Object v) {
        if (!(v instanceof List)) return new String[] { String.valueOf(v) };
        List<?> l = (List<?>) v;
        if (l.isEmpty()) throw new IllegalArgumentException("a list of blocks is empty");
        String[] s = new String[l.size()];
        for (int i = 0; i < s.length; i++) s[i] = String.valueOf(l.get(i));
        return s;
    }

    public static GamePalette parse(String json) {
        try {
            return new GamePalette((Map<?, ?>) Json.parse(json));
        } catch (ClassCastException e) {
            throw new IllegalArgumentException("something in it is the wrong kind of value");
        }
    }

    public static GamePalette minecraft() {
        try (InputStream in = GamePalette.class.getResourceAsStream("/games/minecraft.json")) {
            return parse(new String(Http.readAll(in), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The built-in games, then any .json files in `folder`. A file that can't be used is described in `problems`. */
    public static List<GamePalette> all(Path folder, List<String> problems) {
        List<GamePalette> out = new ArrayList<>(Collections.singletonList(minecraft()));
        if (folder != null && Files.isDirectory(folder))
            try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.json")) {
                for (Path f : files)
                    try {
                        out.add(parse(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)));
                    } catch (IOException | RuntimeException e) {
                        problems.add(f.getFileName() + ": " + e.getMessage());
                    }
            } catch (IOException e) {
                problems.add(folder + ": " + e.getMessage());
            }
        return out;
    }

    @Override public String toString() { return name; }
}
