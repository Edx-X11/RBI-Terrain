// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Writes a Minecraft: Java Edition world you can drop in the saves folder, and .schem files for WorldEdit. The
 * world is written as 1.21 (data version 3953); newer versions bring it up to date when they open it.
 */
public final class MinecraftWorld {
    private MinecraftWorld() {}

    public static final int DATA_VERSION = 3953;

    /** Makes a folder called `name` in `saves` and gives it back. It never writes into a folder that's already there. */
    public static Path write(BlockPlan plan, GamePalette g, String name, Path saves, DoubleConsumer progress, BooleanSupplier stop) throws IOException {
        String base = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}\\s]+", " ").trim().replaceAll("[. ]+$", "");
        if (base.isEmpty()) base = "RBI Terrain";
        Path dir = saves.resolve(base);
        for (int i = 2; Files.exists(dir); i++) dir = saves.resolve(base + " " + i);
        Files.createDirectories(dir.resolve("region"));
        Blocks blocks = new Blocks(plan, g, "minecraft:air");
        int cx = (plan.width + 15) / 16, cz = (plan.depth + 15) / 16, rx = (cx + 31) / 32, rz = (cz + 31) / 32;
        AtomicInteger done = new AtomicInteger();
        for (int z = 0; z < rz; z++)
            for (int x = 0; x < rx; x++) {
                region(blocks, dir.resolve("region").resolve("r." + x + "." + z + ".mca"), x, z, cx, cz, done, progress, stop);
                if (stop.getAsBoolean()) { remove(dir); return null; }
            }
        level(plan, base, dir);
        if (!plan.model.credits.isEmpty()) Files.write(dir.resolve("CREDITS.txt"), (String.join("\n", plan.model.credits) + "\n").getBytes(StandardCharsets.UTF_8));
        progress.accept(1);
        return dir;
    }

    /** Takes away a world that was stopped halfway: only ever the folder write() just made. */
    private static void remove(Path dir) throws IOException {
        List<Path> all = new ArrayList<>();
        try (java.util.stream.Stream<Path> s = Files.walk(dir)) { s.forEach(all::add); }
        Collections.reverse(all);
        for (Path p : all) Files.delete(p);
    }

    private static void region(Blocks b, Path file, int rx, int rz, int cx, int cz, AtomicInteger done, DoubleConsumer progress, BooleanSupplier stop) throws IOException {
        byte[][] chunks = new byte[1024][];
        try {
            Parallel.rows(1024, i -> {
                int x = rx * 32 + i % 32, z = rz * 32 + i / 32;
                if (x >= cx || z >= cz || stop.getAsBoolean()) return;
                try {
                    chunks[i] = chunk(b, x, z);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                int n = done.incrementAndGet();
                if (n % 32 == 0) progress.accept(n / (double) (cx * cz));
            });
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        if (stop.getAsBoolean()) return;
        int[] where = new int[1024];
        int at = 2;
        try (RandomAccessFile out = new RandomAccessFile(file.toFile(), "rw")) {
            out.setLength(8192);
            for (int i = 0; i < 1024; i++) {
                byte[] c = chunks[i];
                if (c == null) continue;
                int sectors = (c.length + 5 + 4095) / 4096;
                if (sectors > 255) throw new IOException("a chunk came out too big to save");
                byte[] block = new byte[sectors * 4096];
                int len = c.length + 1;
                block[0] = (byte) (len >> 24);
                block[1] = (byte) (len >> 16);
                block[2] = (byte) (len >> 8);
                block[3] = (byte) len;
                block[4] = 2;   // zlib
                System.arraycopy(c, 0, block, 5, c.length);
                out.seek(at * 4096L);
                out.write(block);
                where[i] = at << 8 | sectors;
                at += sectors;
            }
            java.nio.ByteBuffer head = java.nio.ByteBuffer.allocate(8192);
            for (int w : where) head.putInt(w);
            for (int w : where) head.putInt(w == 0 ? 0 : 1767225600);
            out.seek(0);
            out.write(head.array());
        }
    }

    private static byte[] chunk(Blocks b, int cx, int cz) throws IOException {
        BlockPlan p = b.plan;
        int tall = p.maxY - p.minY + 1;
        short[] all = new short[16 * 16 * tall];
        b.fill(all, cx * 16, p.minY, cz * 16, 16, tall, 16);
        Map<String, Object> biomes = new LinkedHashMap<>();
        biomes(b, cx, cz, biomes);
        List<Object> sections = new ArrayList<>();
        int[] seen = new int[b.names.size()];
        for (int s = 0; s < tall / 16; s++) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("Y", (byte) (p.minY / 16 + s));
            o.put("block_states", section(b, all, s * 4096, seen));
            o.put("biomes", biomes);
            sections.add(o);
        }
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("DataVersion", DATA_VERSION);
        c.put("xPos", cx);
        c.put("yPos", p.minY / 16);
        c.put("zPos", cz);
        c.put("Status", "minecraft:full");
        c.put("LastUpdate", 0L);
        c.put("InhabitedTime", 0L);
        c.put("isLightOn", (byte) 0);   // the game works the light out when it loads
        c.put("sections", sections);
        c.put("block_entities", Collections.emptyList());
        c.put("Heightmaps", Collections.emptyMap());
        c.put("block_ticks", Collections.emptyList());
        c.put("fluid_ticks", Collections.emptyList());
        Map<String, Object> st = new LinkedHashMap<>();
        st.put("starts", Collections.emptyMap());
        st.put("References", Collections.emptyMap());
        c.put("structures", st);
        ByteArrayOutputStream raw = new ByteArrayOutputStream(16384);
        Deflater df = new Deflater(Deflater.BEST_SPEED);
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(raw, df), 8192))) {
            Nbt.write(out, "", c);
        } finally {
            df.end();
        }
        return raw.toByteArray();
    }

    /** One 16 x 16 x 16 section: the kinds of block in it, then which is where, packed tight. */
    private static Map<String, Object> section(Blocks b, short[] all, int from, int[] seen) {
        Arrays.fill(seen, -1);
        List<Object> palette = new ArrayList<>();
        int[] local = new int[4096];
        for (int i = 0; i < 4096; i++) {
            int id = all[from + i];
            if (seen[id] < 0) { seen[id] = palette.size(); palette.add(Blocks.state(b.names.get(id))); }
            local[i] = seen[id];
        }
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("palette", palette);
        if (palette.size() > 1) o.put("data", pack(local, Math.max(4, 32 - Integer.numberOfLeadingZeros(palette.size() - 1))));
        return o;
    }

    /** Numbers packed into longs, as many as fit in each without splitting one across two. */
    static long[] pack(int[] v, int bits) {
        int each = 64 / bits;
        long[] out = new long[(v.length + each - 1) / each];
        for (int i = 0; i < v.length; i++) out[i / each] |= (long) v[i] << (i % each * bits);
        return out;
    }

    private static void biomes(Blocks b, int cx, int cz, Map<String, Object> o) {
        List<Object> palette = new ArrayList<>();
        int[] v = new int[64];
        for (int z = 0; z < 4; z++)
            for (int x = 0; x < 4; x++) {
                String n = b.biome(cx * 16 + x * 4 + 2, cz * 16 + z * 4 + 2);
                int i = palette.indexOf(n);
                if (i < 0) { i = palette.size(); palette.add(n); }
                for (int y = 0; y < 4; y++) v[y * 16 + z * 4 + x] = i;
            }
        o.put("palette", palette);
        if (palette.size() > 1) o.put("data", pack(v, 32 - Integer.numberOfLeadingZeros(palette.size() - 1)));
    }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static void level(BlockPlan p, String name, Path dir) throws IOException {
        // Start on dry land, as near the middle as there is any.
        int sx = p.width / 2, sz = p.depth / 2;
        double best = Double.MAX_VALUE;
        for (int z = 0; z < p.depth; z += 3)
            for (int x = 0; x < p.width; x += 3) {
                int i = z * p.width + x;
                double d = Math.hypot(x - p.width / 2.0, z - p.depth / 2.0);
                if (d < best && p.water[i] == BlockPlan.DRY && p.building[i] < 0 && p.classes[i] != LandClass.WOOD.code) { best = d; sx = x; sz = z; }
            }
        int y = Math.min(p.maxY, p.top[sz * p.width + sx] + 1);
        Map<String, Object> flat = map("type", "minecraft:flat", "settings", map("biome", "minecraft:the_void", "features", (byte) 0, "lakes", (byte) 0,
                "layers", Collections.emptyList(), "structure_overrides", Collections.emptyList()));
        Map<String, Object> dims = map(
                "minecraft:overworld", map("type", "minecraft:overworld", "generator", flat),
                "minecraft:the_nether", map("type", "minecraft:the_nether", "generator", map("type", "minecraft:noise", "settings", "minecraft:nether",
                        "biome_source", map("type", "minecraft:multi_noise", "preset", "minecraft:nether"))),
                "minecraft:the_end", map("type", "minecraft:the_end", "generator", map("type", "minecraft:noise", "settings", "minecraft:end",
                        "biome_source", map("type", "minecraft:the_end"))));
        Map<String, Object> data = map("DataVersion", DATA_VERSION, "version", 19133, "Version", map("Id", DATA_VERSION, "Name", "1.21", "Series", "main", "Snapshot", (byte) 0),
                "LevelName", name, "initialized", (byte) 1, "allowCommands", (byte) 1, "GameType", 1, "Difficulty", (byte) 2, "DifficultyLocked", (byte) 0, "hardcore", (byte) 0,
                "Time", 0L, "DayTime", 2000L, "LastPlayed", System.currentTimeMillis(), "SpawnX", sx, "SpawnY", y, "SpawnZ", sz, "SpawnAngle", 0f,
                "clearWeatherTime", 0, "rainTime", 120000, "raining", (byte) 0, "thunderTime", 120000, "thundering", (byte) 0, "WasModded", (byte) 0,
                "GameRules", map("doMobSpawning", "false", "doWeatherCycle", "false", "spawnRadius", "0"),
                "WorldGenSettings", map("seed", 0L, "generate_features", (byte) 0, "bonus_chest", (byte) 0, "dimensions", dims),
                "DataPacks", map("Enabled", new ArrayList<Object>(Collections.singletonList("vanilla")), "Disabled", Collections.emptyList()));
        try (OutputStream f = Files.newOutputStream(dir.resolve("level.dat")); DataOutputStream out = new DataOutputStream(new GZIPOutputStream(f))) {
            Nbt.write(out, "", map("Data", data));
        }
    }

    /** The land as one .schem (Sponge version 2), for WorldEdit and editors that read it. Only as deep as the lowest ground. */
    public static void schem(BlockPlan p, GamePalette g, Path file, DoubleConsumer progress, BooleanSupplier stop) throws IOException {
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int i = 0; i < p.top.length; i++) { low = Math.min(low, p.top[i]); high = Math.max(high, Math.max(p.top[i], p.water[i])); }
        for (short r : p.roofY) high = Math.max(high, r);
        low = Math.max(p.minY, low - 3);
        high = Math.min(p.maxY, high + 26);
        int h = high - low + 1;
        long n = (long) p.width * p.depth * h;
        if (p.width > 65535 || p.depth > 65535 || n > 150_000_000L)
            throw new IOException("that's too much land for one schematic (" + p.width + " x " + h + " x " + p.depth + " blocks). Export a world instead, or use more metres a block");
        Blocks b = new Blocks(p, g, "minecraft:air");
        ByteArrayOutputStream data = new ByteArrayOutputStream((int) Math.min(Integer.MAX_VALUE - 16, n + 1024));
        short[] layer = new short[p.width * p.depth];
        for (int y = 0; y < h; y++) {
            if (stop.getAsBoolean()) return;
            b.fill(layer, 0, low + y, 0, p.width, 1, p.depth);
            for (short s : layer) {
                int v = s;
                while (v > 127) { data.write(v & 127 | 128); v >>>= 7; }
                data.write(v);
            }
            progress.accept(y / (double) h);
        }
        Map<String, Object> palette = new LinkedHashMap<>();
        for (int i = 0; i < b.names.size(); i++) palette.put(b.names.get(i), i);
        Map<String, Object> root = map("Version", 2, "DataVersion", DATA_VERSION, "Width", (short) p.width, "Height", (short) h, "Length", (short) p.depth,
                "PaletteMax", palette.size(), "Palette", palette, "BlockData", data.toByteArray(), "BlockEntities", Collections.emptyList(),
                "Metadata", map("Name", p.model.name, "Author", "RBI Terrain"));
        try (OutputStream f = Files.newOutputStream(file); DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(f)))) {
            Nbt.write(out, "Schematic", root);
        }
        progress.accept(1);
    }
}
