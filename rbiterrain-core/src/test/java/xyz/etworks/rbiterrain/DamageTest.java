// RBI Terrain tests, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Things that arrive broken: half a download, a damaged file, a name no system allows. */
class DamageTest {
    private static final String[] ODD = { "1e300", "-1e300", "1e999", "-5", "0", "null", "\"x\"", "1e9", "0.0000001", "[]", "{}", "true", "2147483648" };
    private static final Pattern NUMBER = Pattern.compile("(?<=[:,\\[])-?[0-9][0-9.eE+-]*");

    private static void pack(Path p, String meta, byte[] heights, byte[] cover, String features) throws IOException {
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(p))) {
            String[] names = { "terrain.json", "heights.f32", "landcover.u8", "features.json" };
            byte[][] parts = { meta.getBytes(StandardCharsets.UTF_8), heights, cover, features.getBytes(StandardCharsets.UTF_8) };
            for (int i = 0; i < 4; i++) { z.putNextEntry(new ZipEntry(names[i])); z.write(parts[i]); z.closeEntry(); }
        }
    }

    private static String number(String s, Random r) {
        List<int[]> at = new ArrayList<>();
        for (Matcher m = NUMBER.matcher(s); m.find(); ) at.add(new int[] { m.start(), m.end() });
        int[] p = at.get(r.nextInt(at.size()));
        return s.substring(0, p[0]) + ODD[r.nextInt(ODD.length)] + s.substring(p[1]);
    }

    private static String cut(String s, Random r) {
        int a = r.nextInt(s.length()), b = Math.min(s.length(), a + r.nextInt(12));
        String in = r.nextInt(3) > 0 ? "" : String.join("", Collections.nCopies(r.nextBoolean() ? 3 : 40000, "["));
        return s.substring(0, a) + in + s.substring(b);
    }

    /** A damaged file is either refused with a message or opens, and whatever opens can be exported and saved again. */
    @Test void damagedFilesAreRefusedOrWork(@TempDir Path dir) throws Exception {
        TerrainModel m = Generator.make(Generator.Style.ISLANDS, 48, 500, 120, 0.1, 7, (x, p) -> {}, () -> false);
        m.buildings.add(new TerrainModel.Building(new double[] { -20, -20, 20, -20, 20, 20, 0, 5, -20, 20, -20, -20 }, 9, 3, "house", "Home"));
        m.ways.add(new TerrainModel.Way(new double[] { -200, 0, 0, 10, 200, 50 }, "road", "primary", 8, "A82", true, false));
        m.ways.add(new TerrainModel.Way(new double[] { -200, 90, 200, 50 }, "river", "river", 12, "Leven", false, false));
        ByteBuffer heights = ByteBuffer.allocate(m.heights.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float h : m.heights) heights.putFloat(h);
        String meta = Json.write(Exports.meta(m)), features = Json.write(Exports.features(m));
        Path p = dir.resolve("x.rbiterrain"), again = dir.resolve("again.rbiterrain");
        int opened = 0;
        for (int seed = 0; seed < 600; seed++) {
            Random r = new Random(seed);
            String t = meta, f = features;
            byte[] hs = heights.array().clone(), lc = m.classes.clone();
            for (int k = r.nextInt(3) + 1; k > 0; k--)
                switch (r.nextInt(7)) {
                    case 0: t = number(t, r); break;
                    case 1: case 2: f = number(f, r); break;
                    case 3: f = cut(f, r); break;
                    case 4: t = cut(t, r); break;
                    case 5: for (int i = 0; i < 20; i++) hs[r.nextInt(hs.length)] = (byte) r.nextInt(); break;
                    default: for (int i = 0; i < 20; i++) lc[r.nextInt(lc.length)] = (byte) r.nextInt();
                }
            pack(p, t, hs, lc, f);
            TerrainModel o;
            try { o = PackageReader.read(p); } catch (IOException e) { assertNotNull(e.getMessage()); continue; }
            opened++;
            Exports.writePackage(o, again);
            PackageReader.read(again);
            Meshes.glb(o, dir.resolve("a.glb"), 32);
            WebPage.write(o, dir.resolve("a.html"), 32);
        }
        assertTrue(opened > 100, "only " + opened + " opened, so this hardly tested anything");
    }

    @Test void aTinyFileCantFillTheMemory(@TempDir Path dir) throws Exception {
        Path p = dir.resolve("bomb.rbiterrain");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(p))) {
            z.putNextEntry(new ZipEntry("landcover.u8"));
            byte[] none = new byte[1 << 20];
            for (int i = 0; i < 65; i++) z.write(none);
            z.closeEntry();
        }
        assertTrue(assertThrows(IOException.class, () -> PackageReader.read(p)).getMessage().contains("too big"));
    }

    /** A connection that drops halfway isn't a finished download, and half a file is never kept. */
    @Test void halfADownloadIsTriedAgain(@TempDir Path cache) throws Exception {
        AtomicInteger asked = new AtomicInteger();
        try (ServerSocket s = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))) {
            Thread t = new Thread(() -> {
                while (!s.isClosed())
                    try (Socket c = s.accept()) {
                        byte[] b = new byte[4096];
                        int n = c.getInputStream().read(b);
                        boolean part = n > 0 && new String(b, 0, n, StandardCharsets.US_ASCII).contains("Range:");
                        OutputStream o = c.getOutputStream();
                        o.write(("HTTP/1.1 " + (part ? "206 Partial Content" : "200 OK") + "\r\nContent-Length: 1000\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                        o.write(new byte[asked.getAndIncrement() % 2 == 0 ? 300 : 1000]);
                    } catch (IOException e) {
                        // the test is over, or the other side hung up
                    }
            });
            t.setDaemon(true);
            t.start();
            String url = "http://127.0.0.1:" + s.getLocalPort() + "/x";
            Http h = new Http(cache, true, 0);
            assertThrows(IOException.class, () -> h.getOnce("k", "a", Collections.singletonList(url)));
            assertEquals(1000, h.getOnce("k", "a", Collections.singletonList(url)).length);
            assertEquals(1000, h.range("k", url, 0, 1000).length);
            assertEquals(4, asked.get());
            // Half files that older versions kept are fetched again.
            Files.write(cache.resolve("k").resolve(Http.key(url, "0+1000")), new byte[300]);
            asked.set(1);
            assertEquals(1000, h.range("k", url, 0, 1000).length);
        }
    }

    @Test void aDamagedCopyOnDiskIsReplaced(@TempDir Path cache) throws Exception {
        Path f = cache.resolve("k").resolve("a");
        Files.createDirectories(f.getParent());
        Files.write(f, "bad".getBytes(StandardCharsets.UTF_8));
        Http h = new Http(cache, true, 0);
        String got = h.sound("k", "a", () -> Files.exists(f) ? Files.readAllBytes(f) : "good".getBytes(StandardCharsets.UTF_8), b -> {
            if (b.length != 4) throw new IOException("damaged");
            return new String(b, StandardCharsets.UTF_8);
        });
        assertEquals("good", got);
    }

    @Test void namesAreAllowedEverywhere() {
        assertEquals("Ben Lomond", Names.file("Ben Lomond", "x"));
        String two = Names.file("Москва / 東京", "x");   // "x" where the system is set to plain English letters
        assertTrue(two.equals("Москва 東京") || two.equals("x"), two);
        assertEquals("etc", Names.file("../..//etc", "x"));
        assertEquals("x", Names.file(" ... ", "x"));
        assertEquals("My con", Names.file("con", "x"));
        assertEquals("My NUL.old", Names.file("NUL.old", "x"));
        assertEquals("Console", Names.file("Console", "x"));
        String faces = Names.file(String.join("", Collections.nCopies(200, "😀")), "x");
        assertTrue(faces.equals("x") || faces.codePointCount(0, faces.length()) == 60, faces);
    }
}
