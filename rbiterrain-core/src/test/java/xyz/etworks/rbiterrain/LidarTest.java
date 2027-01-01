// RBI Terrain tests, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The surveys are made up, and written by tifffile and libtiff rather than our own code. A small server on this
 * computer answers for them the way the real one does.
 */
class LidarTest {
    private static final String NEW = "lidar/national-lidar-programme/dtm/27700/gridded/NN3602_50cm_DTM_ScotlandNationalLiDAR.tif", OLD = "lidar/phase-1/dtm/27700/gridded/NN30_1M_DTM_PHASE1.tif";

    private static double ground(double e, double n) { return 200 + (e - 236000) * 0.05 + (n - 702000) * 0.1 + 20 * Math.sin((e - 236000) / 90); }

    private static byte[] file(String name) throws IOException {
        try (InputStream in = LidarTest.class.getResourceAsStream("/lidar/" + name)) { return Http.readAll(in); }
    }

    private interface Job { void run(Http http, List<String> said) throws IOException; }

    private static void served(Map<String, byte[]> files, Job job) throws IOException {
        HttpServer s = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        s.createContext("/", x -> {
            String path = x.getRequestURI().getPath().substring(1), q = x.getRequestURI().getQuery();
            byte[] out;
            int status = 200;
            if (path.isEmpty()) {
                StringBuilder b = new StringBuilder("<?xml version=\"1.0\"?><ListBucketResult>");
                for (String k : files.keySet()) if (k.startsWith(q.substring(q.indexOf("prefix=") + 7))) b.append("<Contents><Key>").append(k).append("</Key></Contents>");
                out = b.append("</ListBucketResult>").toString().getBytes(StandardCharsets.UTF_8);
            } else {
                byte[] all = files.get(path);
                String[] r = x.getRequestHeaders().getFirst("Range").substring(6).split("-");
                int from = Integer.parseInt(r[0]);
                out = Arrays.copyOfRange(all, from, Math.min(all.length, Integer.parseInt(r[1]) + 1));
                status = 206;
            }
            x.sendResponseHeaders(status, out.length);
            x.getResponseBody().write(out);
            x.close();
        });
        s.start();
        String was = Lidar.bucket;
        Path dir = Files.createTempDirectory("lidar");
        try {
            Lidar.bucket = "http://127.0.0.1:" + s.getAddress().getPort() + "/";
            job.run(new Http(dir, true, 0), new ArrayList<>());
        } finally {
            Lidar.bucket = was;
            s.stop(0);
            try (java.util.stream.Stream<Path> all = Files.walk(dir)) { all.sorted(Collections.reverseOrder()).forEach(p -> p.toFile().delete()); }
        }
    }

    /** Land near Ben Lomond whose ordinary heights are all 6 m too low. */
    private static TerrainModel land() {
        GeoBox box = new GeoBox(56.1775, -4.6520, 56.1935, -4.6230);
        TerrainModel m = new TerrainModel("Test", box, 10, (int) (box.widthMetres() / 10), (int) (box.heightMetres() / 10));
        LocalProjection p = LocalProjection.centredOn(box);
        for (int r = 0; r < m.height; r++) for (int c = 0; c < m.width; c++) { double[] g = where(m, p, c, r); m.heights[r * m.width + c] = (float) ground(g[0], g[1]) - 6; }
        return m;
    }

    private static double[] where(TerrainModel m, LocalProjection p, int c, int r) { return BritishGrid.of(p.lat(m.y(r)), p.lon(m.x(c))); }

    @Test void theNewestSurveyWinsAndTheEdgesMeet() throws IOException {
        Map<String, byte[]> files = new TreeMap<>();
        files.put(NEW, file("new.tif"));
        files.put(OLD, file("old.tif"));
        served(files, (http, said) -> {
            TerrainModel m = land();
            LocalProjection p = LocalProjection.centredOn(m.box);
            List<String> credits = Lidar.into(m, p, http, said::add);
            int newest = 0, oldest = 0, kept = 0;
            for (int r = 0; r < m.height; r++)
                for (int c = 0; c < m.width; c++) {
                    double[] g = where(m, p, c, r);
                    double off = m.heights[r * m.width + c] - ground(g[0], g[1]);
                    boolean in = g[0] > 236262 && g[0] < 236992 && g[1] > 702008 && g[1] < 702992;
                    boolean old = g[0] > 235825 && g[1] < 703175 && (g[0] < 236240 || g[0] > 237010 || g[1] < 701990 || g[1] > 703010);
                    if (in) { assertEquals(0, off, 0.35, "newest at " + g[0] + " " + g[1]); newest++; }
                    else if (old) { assertEquals(1, off, 0.35, "oldest at " + g[0] + " " + g[1]); oldest++; }
                    else if (g[0] < 235780 || g[1] > 703220) { assertTrue(off > -6.3 && off < 1.4, "joined: " + off); kept++; }
                    if (c > 0) assertTrue(Math.abs(off - (m.heights[r * m.width + c - 1] - ground(where(m, p, c - 1, r)[0], g[1]))) < 1.5, "a step at " + g[0] + " " + g[1]);
                }
            assertTrue(newest > 3000 && oldest > 3000 && kept > 500, newest + " " + oldest + " " + kept);
            assertEquals(2, credits.size());
            assertTrue(credits.get(0).contains("(2025)") && credits.get(1).contains("(2012)") && credits.get(0).contains("Open Government Licence"));
        });
    }

    @Test void placesWithoutASurveyStayAsTheyWere() throws IOException {
        served(new TreeMap<>(), (http, said) -> {
            TerrainModel m = land();
            float[] before = m.heights.clone();
            assertTrue(Lidar.into(m, LocalProjection.centredOn(m.box), http, said::add).isEmpty());
            assertTrue(Arrays.equals(before, m.heights));
        });
    }

    @Test void brokenOrOversizedSurveysChangeNothing() throws IOException {
        Map<String, byte[]> files = new TreeMap<>();
        byte[] bad = file("old.tif");
        bad[2] = 9;
        files.put(OLD, bad);
        served(files, (http, said) -> {
            TerrainModel m = land();
            float[] before = m.heights.clone();
            assertThrows(IOException.class, () -> Lidar.into(m, LocalProjection.centredOn(m.box), http, said::add));
            assertTrue(Arrays.equals(before, m.heights));
        });
        files.put(OLD, file("old.tif"));
        long was = Lidar.LIMIT;
        Lidar.LIMIT = 1000;
        try {
            served(files, (http, said) -> assertThrows(IOException.class, () -> Lidar.into(land(), LocalProjection.centredOn(land().box), http, said::add)));
        } finally {
            Lidar.LIMIT = was;
        }
        served(files, (http, said) -> {   // heights from somewhere else entirely
            TerrainModel m = land();
            for (int i = 0; i < m.heights.length; i++) m.heights[i] += 300;
            assertThrows(IOException.class, () -> Lidar.into(m, LocalProjection.centredOn(m.box), http, said::add));
        });
    }

    @Test void decimalsAreReadHoweverTheyArePacked() throws IOException {
        for (String f : new String[] { "old2.tif", "old3.tif" }) {
            byte[] all = file(f);
            Tiff.Level l = Tiff.levels(all, (a, n) -> Arrays.copyOfRange(all, (int) a, (int) a + n)).get(0);
            assertEquals(140, l.width);
            assertEquals(-9999, l.nothing, 0);
            float[] v = Tiff.numbers(Arrays.copyOfRange(all, (int) l.offsets[0], (int) (l.offsets[0] + l.counts[0])), l, 0);
            for (int y = 0; y < 60; y++) for (int x = 0; x < 140; x++) assertEquals(ground(235000 + (x + 160.5) * 10, 704000 - (y + 200.5) * 10) + 1, v[y * 140 + x], 0.001, f);
        }
    }

    @Test void theGridMatchesTheOrdnanceSurvey() {
        // The worked example in the Ordnance Survey's guide to coordinate systems.
        double[] g = BritishGrid.project(Math.toRadians(52 + 39 / 60.0 + 27.2531 / 3600), Math.toRadians(1 + 43 / 60.0 + 4.5177 / 3600));
        assertEquals(651409.903, g[0], 0.01);
        assertEquals(313177.270, g[1], 0.01);
        // The same water tower as a phone gives it. The quick shift is good to a few metres.
        g = BritishGrid.of(52 + 39 / 60.0 + 28.8282 / 3600, 1 + 42 / 60.0 + 57.8663 / 3600);
        assertEquals(651409.8, g[0], 5);
        assertEquals(313177.4, g[1], 5);
        assertEquals("NS", BritishGrid.letters(238000, 682000));
        assertEquals("NN", BritishGrid.letters(236707, 702863));
        assertEquals("TQ", BritishGrid.letters(530000, 180000));
        assertEquals("SV", BritishGrid.letters(90000, 10000));
        assertEquals("HU", BritishGrid.letters(440000, 1140000));
        assertNull(BritishGrid.letters(-5, 0));
    }
}
