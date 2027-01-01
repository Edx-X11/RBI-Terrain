// RBI Terrain tests, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Reads what was written back from scratch, without the writer's own code. */
class GameExportTest {
    @TempDir Path dir;

    private static Object value(DataInputStream in, int type) throws IOException {
        switch (type) {
            case 1: return in.readByte();
            case 2: return in.readShort();
            case 3: return in.readInt();
            case 4: return in.readLong();
            case 5: return in.readFloat();
            case 6: return in.readDouble();
            case 7: { byte[] b = new byte[in.readInt()]; in.readFully(b); return b; }
            case 8: return in.readUTF();
            case 9: { int t = in.readByte(), n = in.readInt(); List<Object> l = new ArrayList<>(); for (int i = 0; i < n; i++) l.add(value(in, t)); return l; }
            case 10: { Map<String, Object> m = new LinkedHashMap<>(); for (int t; (t = in.readByte()) != 0; ) { String k = in.readUTF(); m.put(k, value(in, t)); } return m; }
            case 11: { int[] a = new int[in.readInt()]; for (int i = 0; i < a.length; i++) a[i] = in.readInt(); return a; }
            case 12: { long[] a = new long[in.readInt()]; for (int i = 0; i < a.length; i++) a[i] = in.readLong(); return a; }
            default: throw new IOException("bad tag " + type);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> nbt(java.io.InputStream raw) throws IOException {
        DataInputStream in = new DataInputStream(raw);
        assertEquals(10, (int) in.readByte());
        in.readUTF();
        Map<String, Object> m = (Map<String, Object>) value(in, 10);
        assertEquals(-1, in.read());
        return m;
    }

    private static TerrainModel village() {
        TerrainModel m = SculptTest.made(Generator.Style.HIGHLANDS, 60);   // 600 m across
        m.buildings.add(new TerrainModel.Building(new double[] { 0, 0, 24, 0, 24, 16, 0, 16, 0, 0 }, 9, 3, "house", ""));
        return m;
    }

    /** Every block of a world by its game coordinates. */
    @SuppressWarnings("unchecked")
    private static Map<String, String[]> load(Path world) throws IOException {
        Map<String, String[]> out = new HashMap<>();
        for (Path f : (Iterable<Path>) Files.list(world.resolve("region"))::iterator) {
            byte[] b = Files.readAllBytes(f);
            assertEquals(0, b.length % 4096);
            ByteBuffer head = ByteBuffer.wrap(b);
            boolean[] taken = new boolean[b.length / 4096];
            for (int i = 0; i < 1024; i++) {
                int at = head.getInt(i * 4);
                if (at == 0) continue;
                int from = at >>> 8, n = at & 255;
                for (int s = from; s < from + n; s++) { assertTrue(s >= 2 && !taken[s]); taken[s] = true; }
                int len = head.getInt(from * 4096);
                assertTrue(len + 4 <= n * 4096);
                assertEquals(2, (int) b[from * 4096 + 4]);
                Map<String, Object> c = nbt(new InflaterInputStream(new ByteArrayInputStream(b, from * 4096 + 5, len - 1)));
                int cx = (Integer) c.get("xPos"), cz = (Integer) c.get("zPos");
                assertEquals(i, (cx & 31) + (cz & 31) * 32);
                List<Object> sections = (List<Object>) c.get("sections");
                assertEquals(24, sections.size());
                String[] blocks = new String[16 * 16 * 384];
                for (Object so : sections) {
                    Map<String, Object> s = (Map<String, Object>) so, bs = (Map<String, Object>) s.get("block_states");
                    int y0 = ((Byte) s.get("Y") + 4) * 16;
                    List<Object> pal = (List<Object>) bs.get("palette");
                    long[] data = (long[]) bs.get("data");
                    int bits = pal.size() <= 16 ? 4 : 5;
                    while (pal.size() > 1 << bits) bits++;
                    for (int k = 0; k < 4096; k++) {
                        int v = data == null ? 0 : (int) (data[k / (64 / bits)] >>> (k % (64 / bits) * bits) & ((1 << bits) - 1));
                        blocks[y0 * 256 + k] = (String) ((Map<String, Object>) pal.get(v)).get("Name");
                    }
                }
                out.put(cx + "," + cz, blocks);
            }
        }
        return out;
    }

    private static String at(Map<String, String[]> w, int x, int y, int z) { return w.get((x >> 4) + "," + (z >> 4))[((y + 64) * 16 + (z & 15)) * 16 + (x & 15)]; }

    @Test void aMinecraftWorldReadsBackAsPlanned() throws Exception {
        TerrainModel m = village();
        GamePalette g = GamePalette.minecraft();
        BlockPlan.Options o = new BlockPlan.Options();
        o.metresPerBlock = 2;
        BlockPlan p = new BlockPlan(m, o, g);
        assertEquals(300, p.width);
        assertEquals(0, p.clipped);
        Path world = MinecraftWorld.write(p, g, "My: world?", dir, f -> {}, () -> false);
        assertEquals("My world", world.getFileName().toString());
        Map<String, String[]> w = load(world);
        assertEquals(19 * 19, w.size());
        int water = 0, trees = 0;
        for (int z = 0; z < p.depth; z += 3)
            for (int x = 0; x < p.width; x += 3) {
                int i = z * p.width + x, top = p.top[i];
                assertEquals("minecraft:bedrock", at(w, x, -64, z));
                assertFalse("minecraft:air".equals(at(w, x, top, z)));
                assertEquals("minecraft:air", at(w, x, 319, z));
                if (p.water[i] != BlockPlan.DRY) { water++; for (int y = top + 1; y <= p.water[i]; y++) assertEquals("minecraft:water", at(w, x, y, z)); }
            }
        for (String[] c : w.values()) for (String b : c) if (b.endsWith("_log")) trees++;
        assertTrue(trees > 20 && water > 0);
        // the house: a floor, a wall and a roof at its own height
        int hx = 150 + 6, hz = 150 - 4, b = p.building[hz * p.width + hx];
        assertEquals(0, b);
        assertEquals("minecraft:air", at(w, hx, p.floorY[0] + 2, hz));
        assertFalse("minecraft:air".equals(at(w, hx, p.roofY[0], hz)));
        Map<String, Object> level = nbt(new GZIPInputStream(Files.newInputStream(world.resolve("level.dat"))));
        Map<?, ?> data = (Map<?, ?>) level.get("Data");
        int sx = (Integer) data.get("SpawnX"), sy = (Integer) data.get("SpawnY"), sz = (Integer) data.get("SpawnZ");
        assertEquals(p.top[sz * p.width + sx] + 1, sy);
        // A second world of the same name never lands on top of the first.
        assertEquals("My world 2", MinecraftWorld.write(p, g, "My: world?", dir, f -> {}, () -> false).getFileName().toString());
        // Stopping takes the unfinished folder away again.
        assertNull(MinecraftWorld.write(p, g, "Stopped", dir, f -> {}, () -> true));
        assertFalse(Files.exists(dir.resolve("Stopped")));
    }

    @Test void aSchematicMatchesTheWorld() throws Exception {
        TerrainModel m = village();
        GamePalette g = GamePalette.minecraft();
        BlockPlan.Options o = new BlockPlan.Options();
        o.metresPerBlock = 5;
        BlockPlan p = new BlockPlan(m, o, g);
        MinecraftWorld.schem(p, g, dir.resolve("a.schem"), f -> {}, () -> false);
        Map<String, String[]> w = load(MinecraftWorld.write(p, g, "w", dir, f -> {}, () -> false));
        Map<String, Object> s = nbt(new GZIPInputStream(Files.newInputStream(dir.resolve("a.schem"))));
        int sw = (Short) s.get("Width"), sh = (Short) s.get("Height"), sl = (Short) s.get("Length");
        assertEquals(p.width, sw);
        assertEquals(p.depth, sl);
        String[] names = new String[(Integer) s.get("PaletteMax")];
        for (Map.Entry<?, ?> e : ((Map<?, ?>) s.get("Palette")).entrySet()) names[(Integer) e.getValue()] = ((String) e.getKey()).replaceAll("\\[.*", "");
        byte[] d = (byte[]) s.get("BlockData");
        int low = Integer.MAX_VALUE, n = 0;
        for (short t : p.top) low = Math.min(low, t);
        low -= 3;
        for (int i = 0; i < d.length; n++) {
            int v = 0, shift = 0, b;
            do { b = d[i++]; v |= (b & 127) << shift; shift += 7; } while ((b & 128) != 0);
            int x = n % sw, z = n / sw % sl, y = n / (sw * sl) + low;
            assertEquals(at(w, x, y, z), names[v]);
        }
        assertEquals(sw * sh * sl, n);
    }

    @Test void landTooTallForTheGameIsFittedOrReported() {
        TerrainModel m = SculptTest.made(Generator.Style.FLAT, 50);
        m.heights[1275] = 974;   // Ben Lomond
        GamePalette g = GamePalette.minecraft();
        BlockPlan.Options o = new BlockPlan.Options();
        assertTrue(new BlockPlan(m, o, g).clipped > 0);
        o.metresPerBlockUp = BlockPlan.fit(m, 0, g);
        assertTrue(o.metresPerBlockUp > 3 && o.metresPerBlockUp < 6);
        assertEquals(0, new BlockPlan(m, o, g).clipped);
    }

    @Test void gameFilesAreCheckedAndExplained() throws Exception {
        Files.write(dir.resolve("bad.json"), "{\"id\":\"x\"}".getBytes(StandardCharsets.UTF_8));
        Files.write(dir.resolve("worse.json"), "{".getBytes(StandardCharsets.UTF_8));
        List<String> problems = new ArrayList<>();
        assertEquals(1, GamePalette.all(dir, problems).size());
        assertEquals(2, problems.size());
        assertTrue(problems.toString().contains("is missing"));
    }

    @Test void aPrintIsASolidWithNoHoles() throws Exception {
        TerrainModel m = SculptTest.made(Generator.Style.HIGHLANDS, 41);
        Meshes.stl(m, dir.resolve("a.stl"), 30, 120, 4, 1.5);
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(dir.resolve("a.stl"))).order(ByteOrder.LITTLE_ENDIAN);
        int n = b.getInt(80);
        assertEquals(84 + n * 50, b.capacity());
        Map<String, Integer> edges = new HashMap<>();
        double volume = 0;
        float most = 0;
        for (int t = 0; t < n; t++) {
            String[] v = new String[3];
            double[] q = new double[9];
            for (int k = 0; k < 9; k++) q[k] = b.getFloat(84 + t * 50 + 12 + k * 4);
            for (int k = 0; k < 3; k++) { v[k] = (float) q[k * 3] + "," + (float) q[k * 3 + 1] + "," + (float) q[k * 3 + 2]; most = Math.max(most, (float) q[k * 3]); }
            for (int k = 0; k < 3; k++) edges.merge(v[k] + ">" + v[(k + 1) % 3], 1, Integer::sum);
            volume += (q[0] * (q[4] * q[8] - q[5] * q[7]) - q[1] * (q[3] * q[8] - q[5] * q[6]) + q[2] * (q[3] * q[7] - q[4] * q[6])) / 6;
        }
        // Closed and facing out: every edge is used once each way, and the volume comes out positive.
        for (String e : edges.keySet()) { String[] s = e.split(">"); assertEquals(1, (int) edges.get(e)); assertTrue(edges.containsKey(s[1] + ">" + s[0]), e); }
        assertTrue(volume > 120 * 120 * 4 * 0.9);
        assertEquals(120, most, 0.01);
    }

    @Test void modelsAreWellFormed() throws Exception {
        TerrainModel m = village();
        // an L-shaped building needs its corner cut properly
        m.buildings.add(new TerrainModel.Building(new double[] { -60, 0, -20, 0, -20, 10, -50, 10, -50, 40, -60, 40, -60, 0 }, 6, 2, "barn", ""));
        double[] l = Meshes.tidy(m.buildings.get(1).ring());
        double area = 0;
        for (int[] t : Meshes.triangles(l)) {
            double a = ((l[t[1] * 2] - l[t[0] * 2]) * (l[t[2] * 2 + 1] - l[t[0] * 2 + 1]) - (l[t[1] * 2 + 1] - l[t[0] * 2 + 1]) * (l[t[2] * 2] - l[t[0] * 2])) / 2;
            assertTrue(a > 0);
            area += a;
        }
        assertEquals(700, area, 0.01);
        Meshes.Mesh g = Meshes.ground(m, 1000);
        float[] n = g.normals();
        for (int i = 1; i < n.length; i += 3) assertTrue(n[i] > 0);
        Meshes.glb(m, dir.resolve("a.glb"), 1000);
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(dir.resolve("a.glb"))).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x46546C67, b.getInt(0));
        assertEquals(b.capacity(), b.getInt(8));
        int jl = b.getInt(12);
        Map<?, ?> j = (Map<?, ?>) Json.parse(new String(b.array(), 20, jl, StandardCharsets.UTF_8).trim());
        assertEquals(2, ((List<?>) j.get("meshes")).size());
        Meshes.obj(m, dir.resolve("my land.obj"), 1000);
        assertTrue(Files.exists(dir.resolve("my_land.mtl")) && Files.exists(dir.resolve("my_land-colour.png")));
    }

    @Test void aWebPageHoldsEverythingAndANameCantBreakIt() throws Exception {
        TerrainModel m = village();
        m.name = "Ben </script><b>\u201CLomond\u201D";
        m.credits.add("\u00A9 someone & <i>co</i>");
        WebPage.write(m, dir.resolve("a.html"), 40);
        String s = new String(Files.readAllBytes(dir.resolve("a.html")), StandardCharsets.UTF_8);
        assertFalse(s.contains("@LAND@") || s.contains("src=\"http") || s.contains("Ben </script>"));
        int at = s.indexOf("id=\"land\">") + 10;
        Map<?, ?> o = (Map<?, ?>) Json.parse(s.substring(at, s.indexOf("</script>", at)));
        assertEquals(m.name, o.get("name"));
        assertTrue(((List<?>) o.get("credits")).contains("\u00A9 someone & <i>co</i>"));
        ByteBuffer h = ByteBuffer.wrap(java.util.Base64.getDecoder().decode((String) o.get("heights"))).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(40 * 40 * 2, h.capacity());
        double low = ((Number) o.get("low")).doubleValue(), span = ((Number) o.get("span")).doubleValue();
        assertEquals(m.heightAt(0, 0), low + (h.getShort(0) & 0xffff) / 65535.0 * span, 0.1);
        assertEquals(m.heightAt(m.width - 1, m.height - 1), low + (h.getShort(40 * 40 * 2 - 2) & 0xffff) / 65535.0 * span, 0.1);
        assertNotNull(javax.imageio.ImageIO.read(new ByteArrayInputStream(java.util.Base64.getDecoder().decode((String) o.get("colour")))));
        assertTrue(java.util.Base64.getDecoder().decode((String) o.get("houses")).length % 36 == 0);
    }

    @Test void aRobloxModelKeepsItsHeightsAndGround() throws Exception {
        TerrainModel m = village();
        RobloxModel.write(m, dir.resolve("a.rbxmx"), 4096);
        org.w3c.dom.NodeList l = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(dir.resolve("a.rbxmx").toFile()).getElementsByTagName("Item");
        StringBuilder t = new StringBuilder();
        for (int i = 1; i < l.getLength() - 1; i++) {
            org.w3c.dom.NodeList p = ((org.w3c.dom.Element) l.item(i)).getElementsByTagName("string");
            assertEquals("Land" + i, p.item(0).getTextContent());
            assertTrue(p.item(1).getTextContent().length() < 200_000);
            t.append(p.item(1).getTextContent());
        }
        int n = m.width * m.height;
        assertEquals(n * 4, t.length());
        for (int i = 0; i < n * 2; i++) {
            int a = t.charAt(i * 2), b = t.charAt(i * 2 + 1), v = (a > 92 ? a - 36 : a - 35) * 90 + (b > 92 ? b - 36 : b - 35);
            if (i < n) assertEquals(m.heights[i], m.min() + v / 8099.0 * (m.max() - m.min()), 0.05);
            else assertEquals(m.classAt((i - n) % m.width, (i - n) / m.width).code, v);
        }
    }

    @Test void heightMapsKeepTheirShape() throws Exception {
        TerrainModel m = village();
        Heightmaps.write(m, dir.resolve("h"), "land", 257);
        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(dir.resolve("h/land-height.png").toFile());
        assertEquals(257, img.getWidth());
        assertEquals(16, img.getColorModel().getPixelSize());
        byte[] raw = Files.readAllBytes(dir.resolve("h/land-height-unity.raw"));
        assertEquals(257 * 257 * 2, raw.length);
        int x = 100, y = 40, i = ((256 - y) * 257 + x) * 2;
        assertEquals(img.getRaster().getSample(x, y, 0), (raw[i] & 255) | (raw[i + 1] & 255) << 8);
        assertTrue(new String(Files.readAllBytes(dir.resolve("h/READ ME.txt")), StandardCharsets.UTF_8).contains("Unity"));
    }

    @Test void cavesAreHollowMatchEverywhereAndNeverDrainALoch() throws Exception {
        TerrainModel m = village();
        GamePalette g = GamePalette.minecraft();
        BlockPlan.Options o = new BlockPlan.Options();
        o.metresPerBlock = 3;
        o.caves = o.ores = true;
        BlockPlan p = new BlockPlan(m, o, g);
        Map<String, String[]> w = load(MinecraftWorld.write(p, g, "caves", dir, f -> {}, () -> false));
        int hollow = 0, solid = 0, ores = 0;
        for (int z = 0; z < p.depth; z++)
            for (int x = 0; x < p.width; x++) {
                int i = z * p.width + x, top = p.top[i];
                assertEquals("minecraft:bedrock", at(w, x, -64, z));
                for (int y = -60; y < top; y++) {
                    String b = at(w, x, y, z);
                    if (b.equals("minecraft:air") || b.equals("minecraft:lava")) hollow++; else solid++;
                    if (b.endsWith("_ore")) ores++;
                }
                if (p.water[i] != BlockPlan.DRY) for (int y = top - 4; y <= top; y++) assertFalse("minecraft:air".equals(at(w, x, y, z)));
            }
        double part = hollow / (double) (hollow + solid);
        assertTrue(part > 0.015 && part < 0.2, "hollow: " + part);
        assertTrue(ores / (double) solid > 0.01 && ores / (double) solid < 0.12, "ores: " + ores / (double) solid);
        // The same caves come out of a box cut any other way.
        Blocks b = new Blocks(p, g, "minecraft:air");
        short[] odd = new short[7 * 9 * 5];
        b.fill(odd, 37, 11, 50, 7, 9, 5);
        for (int k = 0; k < odd.length; k++) assertEquals(at(w, 37 + k % 7, 11 + k / 35, 50 + k / 7 % 5), b.names.get(odd[k]).replaceAll("\\[.*", ""));
    }
}
