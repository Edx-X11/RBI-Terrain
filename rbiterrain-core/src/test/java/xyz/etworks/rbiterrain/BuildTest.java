// RBI Terrain tests, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Builds a little made-up place offline: a hillside sloping up to the east, a loch with an island, a river, a road
 * with a bridge, a footpath and two houses. Checks what lands where, then the package and the web preview.
 */
class BuildTest {
    static final double LAT = 56.05, LON = -4.60;

    static String osm() {
        double[] loch = Fixtures.square(LAT, LON - 0.002, 0.002);
        double[] island = Fixtures.square(LAT, LON - 0.002, 0.0004);
        // The loch's outer ring arrives as two separate ways, as multipolygons do.
        double[] outerA = { loch[0], loch[1], loch[2], loch[3], loch[4], loch[5] };
        double[] outerB = { loch[4], loch[5], loch[6], loch[7], loch[8], loch[9] };
        double[] house = Fixtures.square(LAT + 0.003, LON + 0.003, 0.00006);
        double[] tall = Fixtures.square(LAT - 0.003, LON + 0.003, 0.00006);
        return "{\"elements\":["
                + "{\"type\":\"relation\",\"id\":1,\"tags\":{\"type\":\"multipolygon\",\"natural\":\"water\",\"name\":\"Loch Test\"},\"members\":["
                + "{\"type\":\"way\",\"role\":\"outer\",\"geometry\":" + Fixtures.geom(outerA) + "},"
                + "{\"type\":\"way\",\"role\":\"outer\",\"geometry\":" + Fixtures.geom(outerB) + "},"
                + "{\"type\":\"way\",\"role\":\"inner\",\"geometry\":" + Fixtures.geom(island) + "}]},"
                + "{\"type\":\"way\",\"id\":2,\"tags\":{\"building\":\"house\"},\"geometry\":" + Fixtures.geom(house) + "},"
                + "{\"type\":\"way\",\"id\":3,\"tags\":{\"building\":\"yes\",\"building:levels\":\"4\",\"name\":\"Tower\"},\"geometry\":" + Fixtures.geom(tall) + "},"
                + "{\"type\":\"way\",\"id\":4,\"tags\":{\"highway\":\"primary\",\"name\":\"Loch Road\"},\"geometry\":" + Fixtures.geom(LAT + 0.004, LON - 0.0045, LAT + 0.004, LON + 0.0045) + "},"
                + "{\"type\":\"way\",\"id\":5,\"tags\":{\"highway\":\"footway\"},\"geometry\":" + Fixtures.geom(LAT - 0.004, LON + 0.001, LAT + 0.004, LON + 0.001) + "},"
                + "{\"type\":\"way\",\"id\":6,\"tags\":{\"waterway\":\"river\"},\"geometry\":" + Fixtures.geom(LAT - 0.0045, LON + 0.004, LAT + 0.0045, LON + 0.004) + "},"
                + "{\"type\":\"way\",\"id\":7,\"tags\":{\"highway\":\"service\",\"tunnel\":\"yes\"},\"geometry\":" + Fixtures.geom(LAT - 0.001, LON + 0.0035, LAT - 0.001, LON + 0.0045) + "},"
                + "{\"type\":\"way\",\"id\":8,\"tags\":{\"amenity\":\"bench\"},\"geometry\":" + Fixtures.geom(LAT, LON, LAT, LON + 0.0001) + "},"
                + "{\"type\":\"node\",\"id\":9,\"lat\":56.05,\"lon\":-4.6,\"tags\":{\"natural\":\"tree\"}}"
                + "]}";
    }

    static TerrainModel build(Path cache) throws Exception {
        GeoBox box = GeoBox.around(LAT, LON, 1000, 1000);
        Fixtures.tiles(cache, box, Math.min(14, Tiles.zoomFor(LAT, 10, 15)), (lat, lon) -> 50 + (lon - LON) * 40000);   // rises to the east
        Fixtures.overpass(cache, box, osm());
        return new TerrainBuilder(new Http(cache, false, 0)).cell(10).build("Test place", box);
    }

    @Test
    void parsesOverpass() {
        List<Feature> f = Osm.parse(osm());
        assertEquals(7, f.size(), "the bench (not drawn) and the bare node are skipped");
        Feature loch = f.get(0);
        assertEquals(Feature.Kind.WATER, loch.kind());
        assertTrue(loch.area());
        assertEquals(2, loch.parts().size(), "outer ring joined from two ways, plus the island");
        assertEquals(Feature.Kind.BUILDING, f.get(1).kind());
        assertEquals(Feature.Kind.ROAD, f.get(3).kind());
        assertFalse(f.get(3).area());
        assertEquals(Feature.Kind.WATERWAY, f.get(5).kind());
    }

    @Test
    void buildsThePlace(@TempDir Path cache) throws Exception {
        TerrainModel m = build(cache);
        assertEquals(100, m.width);
        assertEquals(100, m.height);
        LocalProjection p = LocalProjection.centredOn(m.box);

        // The hillside: higher in the east.
        int midRow = 50;
        assertTrue(m.heightAt(99, midRow) > m.heightAt(70, midRow) + 10);

        // The loch is water and lies flat; the island in it is not water.
        int lc = (int) m.col(p.x(LON - 0.0035)), lr = (int) m.row(p.y(LAT + 0.0015));
        assertEquals(LandClass.WATER, m.classAt(lc, lr));
        int ic = (int) m.col(p.x(LON - 0.002)), ir = (int) m.row(p.y(LAT));
        assertNotEquals(LandClass.WATER, m.classAt(ic, ir), "the island stays land");
        int lc2 = (int) m.col(p.x(LON - 0.0005)), lr2 = (int) m.row(p.y(LAT - 0.0015));
        assertEquals(m.heightAt(lc, lr), m.heightAt(lc2, lr2), 1e-6, "the loch is level from end to end");
        assertNotEquals(m.heightAt(ic, ir), m.heightAt(lc, lr), "the island isn't flattened with the water");

        // Roads, the path, the river, buildings.
        assertEquals(LandClass.ROAD, m.classAt(50, (int) m.row(p.y(LAT + 0.004))));
        assertEquals(LandClass.PATH, m.classAt((int) m.col(p.x(LON + 0.001)), 70));
        assertEquals(LandClass.WATER, m.classAt((int) m.col(p.x(LON + 0.004)), 30));
        assertEquals(LandClass.BUILDING, m.classAt((int) m.col(p.x(LON + 0.003)), (int) m.row(p.y(LAT + 0.003))));
        assertEquals(2, m.buildings.size());
        TerrainModel.Building tower = m.buildings.stream().filter(b -> b.name().equals("Tower")).findFirst().get();
        assertEquals(13.5, tower.heightM(), 1e-9, "4 levels");
        assertEquals(7, m.buildings.stream().filter(b -> b.type().equals("house")).findFirst().get().heightM(), 1e-9);
        assertEquals(4, m.ways.size());
        assertTrue(m.ways.stream().anyMatch(w -> w.tunnel()), "the tunnel is kept as a way");
        assertTrue(m.credits.stream().anyMatch(c -> c.contains("OpenStreetMap contributors")));
        assertTrue(m.credits.stream().anyMatch(c -> c.contains("Terrain Tiles")));
    }

    @Test
    void writesThePackage(@TempDir Path dir) throws Exception {
        TerrainModel m = build(dir.resolve("cache"));
        Path file = dir.resolve("test.rbiterrain");
        Exports.writePackage(m, file);
        byte[] bytes = Files.readAllBytes(file);
        Set<String> names = new HashSet<>();
        byte[] heights = null, cover = null;
        String meta = null, features = null;
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                names.add(e.getName());
                byte[] data = Http.readAll(z);
                switch (e.getName()) {
                    case "heights.f32": heights = data; break;
                    case "landcover.u8": cover = data; break;
                    case "terrain.json": meta = new String(data, StandardCharsets.UTF_8); break;
                    case "features.json": features = new String(data, StandardCharsets.UTF_8); break;
                    default: break;
                }
            }
        }
        assertEquals(new HashSet<>(java.util.Arrays.asList("terrain.json", "heights.f32", "landcover.u8", "features.json", "preview.png", "CREDITS.txt")), names);
        assertEquals(m.width * m.height * 4, heights.length);
        assertEquals(m.heights[1234], ByteBuffer.wrap(heights).order(ByteOrder.LITTLE_ENDIAN).getFloat(1234 * 4));
        assertArrayEquals(m.classes, cover);
        @SuppressWarnings("unchecked") Map<String, Object> mj = (Map<String, Object>) Json.parse(meta);
        assertEquals("rbi-terrain", mj.get("format"));
        assertEquals(100.0, mj.get("width"));
        @SuppressWarnings("unchecked") Map<String, Object> fj = (Map<String, Object>) Json.parse(features);
        assertEquals(2, ((List<?>) fj.get("buildings")).size());
        assertArrayEquals(bytes, rewrite(m, dir), "the same place always makes the same file");
    }

    private static byte[] rewrite(TerrainModel m, Path dir) throws Exception {
        Path again = dir.resolve("again.rbiterrain");
        Exports.writePackage(m, again);
        return Files.readAllBytes(again);
    }

    @Test
    void webPreview(@TempDir Path dir) throws Exception {
        TerrainModel m = build(dir);
        Map<String, Object> w = Exports.web(m, 50);
        assertEquals(50, w.get("width"));
        byte[] h = Base64.getDecoder().decode((String) w.get("heights"));
        assertEquals(50 * 50 * 2, h.length);
        short first = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN).getShort(0);
        assertEquals(m.heightAt(1, 1) * 10, first, 50);
        assertEquals(50 * 50, Base64.getDecoder().decode((String) w.get("landcover")).length);
        assertFalse(((List<?>) w.get("lines")).isEmpty(), "the primary road is drawn");
        assertTrue(Exports.previewPng(m, 64).length > 100);
    }

    @Test
    void badAnswersAreRefused() {
        byte[] html = "<?xml version=\"1.0\"?><html>Too many requests</html>".getBytes(StandardCharsets.UTF_8);
        assertNotNull(Osm.problem(html));
        assertNotNull(Osm.problem("{\"remark\": \"runtime error: Query timed out\", \"elements\": []}".getBytes(StandardCharsets.UTF_8)));
        assertNull(Osm.problem(" {\"elements\": []}".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void bigAreasComeInPiecesAndJoin(@TempDir Path cache) throws Exception {
        GeoBox box = GeoBox.around(LAT, LON, 10000, 4000);   // 2 x 1 pieces
        int nx = (int) Math.ceil(box.widthMetres() / Osm.PIECE_METRES);
        assertEquals(2, nx);
        GeoBox left = new GeoBox(box.south(), box.west(), box.north(), box.west() + (box.east() - box.west()) / 2);
        GeoBox right = new GeoBox(box.south(), box.west() + (box.east() - box.west()) / 2, box.north(), box.east());
        String road = "{\"type\":\"way\",\"id\":42,\"tags\":{\"highway\":\"primary\"},\"geometry\":" + Fixtures.geom(LAT, LON - 0.05, LAT, LON + 0.05) + "}";
        Fixtures.overpass(cache, left, "{\"elements\":[" + road + "]}");
        Fixtures.overpass(cache, right, "{\"elements\":[" + road + ",{\"type\":\"way\",\"id\":43,\"tags\":{\"building\":\"yes\"},\"geometry\":" + Fixtures.geom(Fixtures.square(LAT, LON + 0.03, 0.0001)) + "}]}");
        List<Feature> f = Osm.fetch(new Http(cache, false, 0), box);
        assertEquals(2, f.size(), "the road crossing both pieces is kept once");
    }

    @Test
    void offlineMissIsClear(@TempDir Path cache) {
        Http http = new Http(cache, false, 0);
        Exception e = assertThrows(java.io.IOException.class, () -> http.get("x", "y", java.util.Arrays.asList("https://example.invalid/")));
        assertTrue(e.getMessage().contains("downloads are off"));
    }
}
