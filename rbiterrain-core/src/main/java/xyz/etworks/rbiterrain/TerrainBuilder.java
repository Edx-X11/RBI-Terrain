// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Builds a TerrainModel for an area: heights from the elevation tiles, then OpenStreetMap drawn over them. */
public final class TerrainBuilder {
    private final Http http;
    private double cell;
    private int maxCells = 2048;
    private boolean useOsm = true, useElevation = true, useCover = false, useLidar = true, usedCover;
    private Consumer<String> log = s -> {};

    public TerrainBuilder(Http http) { this.http = http; }

    public TerrainBuilder cell(double metres) { this.cell = metres; return this; }
    public TerrainBuilder maxCells(int n) { this.maxCells = n; return this; }
    public TerrainBuilder osm(boolean on) { this.useOsm = on; return this; }
    public TerrainBuilder elevation(boolean on) { this.useElevation = on; return this; }
    /** Whether to cover what OpenStreetMap doesn't with what satellites see. */
    public TerrainBuilder satellite(boolean on) { this.useCover = on; return this; }
    /** Whether to use heights measured by laser from the air, where there are any. */
    public TerrainBuilder lidar(boolean on) { this.useLidar = on; return this; }
    public TerrainBuilder log(Consumer<String> l) { this.log = l; return this; }

    /** The cell size used for an area: as asked, or the finest that keeps the grid within maxCells a side (1 m at best). */
    public static double autoCell(GeoBox box, int maxCells) {
        double longest = Math.max(box.widthMetres(), box.heightMetres());
        return Math.max(1, Math.ceil(longest / maxCells));
    }

    public TerrainModel build(String name, GeoBox box) throws IOException {
        double c = cell > 0 ? cell : autoCell(box, maxCells);
        if (box.widthMetres() / c * (box.heightMetres() / c) > PackageReader.MOST_CELLS) throw new IllegalArgumentException("that's too much detail for a place this big. Use bigger cells, or a smaller place");
        int w = Math.max(2, (int) Math.round(box.widthMetres() / c)), h = Math.max(2, (int) Math.round(box.heightMetres() / c));
        TerrainModel m = new TerrainModel(name, box, c, w, h);
        LocalProjection p = LocalProjection.centredOn(box);
        log.accept(String.format(Locale.ROOT, "%s: %.1f x %.1f km, %d x %d cells of %.0f m", name, box.widthMetres() / 1000, box.heightMetres() / 1000, w, h, c));

        List<String> laser = new ArrayList<>();
        if (useElevation) {
            // Tiles a little finer than the cells, but no finer than the data really is (about 25-30 m here).
            int zoom = Math.min(14, Tiles.zoomFor(box.centreLat(), c, Elevation.MAX_ZOOM));
            Elevation e = new Elevation(http, zoom);
            for (int r = 0; r < h; r++) {
                if (r % Math.max(1, h / 20) == 0) log.accept("elevation: " + r * 100 / h + "%");
                for (int col = 0; col < w; col++)
                    m.heights[r * w + col] = (float) e.at(p.lat(m.y(r)), p.lon(m.x(col)));
            }
            log.accept("elevation: zoom " + zoom + ", " + e.tilesUsed() + " tiles");
            if (useLidar) {
                try {
                    laser.addAll(Lidar.into(m, p, http, log));
                } catch (IOException x) {
                    log.accept("laser heights: not used, because " + x.getMessage());
                }
            }
        }

        List<Feature> features = java.util.Collections.emptyList();
        if (useOsm) {
            features = Osm.fetch(http, box, log);
            log.accept("OpenStreetMap: " + features.size() + " features");
            draw(m, p, features, x -> seen(x, p));
        } else {
            Arrays.fill(m.classes, UNMAPPED);
            seen(m, p);
            // Nothing but the heights to go by for anything left: at or below the sea is sea.
            for (int i = 0; i < m.classes.length; i++) if (useElevation && m.classes[i] == UNMAPPED && m.heights[i] <= 0) { m.heights[i] = 0; m.classes[i] = (byte) LandClass.WATER.code; }
            wild(m);
        }
        m.credits.addAll(Credits.forSources(useElevation, useOsm));
        m.credits.addAll(useElevation ? 1 : 0, laser);
        if (usedCover) m.credits.add(m.credits.size() - 1, Credits.WORLDCOVER);
        return m;
    }

    /** Draws OpenStreetMap features into the model (public so tests and other front ends can feed their own). */
    public static void draw(TerrainModel m, LocalProjection p, List<Feature> features) { draw(m, p, features, x -> { }); }

    private static void draw(TerrainModel m, LocalProjection p, List<Feature> features, Consumer<TerrainModel> unmapped) {
        sea(m, p, features);
        for (int i = 0; i < m.classes.length; i++) if (m.classes[i] == LandClass.GRASS.code) m.classes[i] = UNMAPPED;
        // Land cover areas, lowest layer first.
        List<Feature> areas = new ArrayList<>();
        for (Feature f : features) if (f.area() && (f.kind() == Feature.Kind.LAND || f.kind() == Feature.Kind.WATER)) areas.add(f);
        areas.sort(Comparator.comparingInt(f -> landOf(f).layer()));
        for (Feature f : areas) {
            LandClass lc = landOf(f);
            if (lc == null) continue;
            byte code = (byte) lc.code;
            Raster.fill(toCells(m, p, f.parts()), m.width, m.height, (x, y) -> { m.classes[y * m.width + x] = code; return 0; });
        }
        // Lochs and ponds lie flat at their shore height.
        for (Feature f : areas) if (landOf(f) == LandClass.WATER) flatten(m, p, f);

        // Rivers and burns, rails, then roads on top.
        List<Feature> lines = new ArrayList<>();
        for (Feature f : features) if (!f.area() && f.kind() != Feature.Kind.BUILDING && f.kind() != Feature.Kind.LAND && f.kind() != Feature.Kind.WATER) lines.add(f);
        lines.sort(Comparator.comparingInt(f -> f.kind() == Feature.Kind.WATERWAY ? 0 : f.kind() == Feature.Kind.RAIL ? 1 : 2));
        for (Feature f : lines) {
            double width = widthOf(f);
            boolean tunnel = f.tags().containsKey("tunnel") && !"no".equals(f.tag("tunnel"));
            boolean bridge = f.tags().containsKey("bridge") && !"no".equals(f.tag("bridge"));
            String type = f.kind() == Feature.Kind.ROAD ? f.tag("highway") : f.kind() == Feature.Kind.RAIL ? f.tag("railway") : f.tag("waterway");
            for (double[] part : f.parts()) {
                m.ways.add(new TerrainModel.Way(toMetres(p, part), f.kind().name().toLowerCase(Locale.ROOT), type, width, f.tag("name", ""), bridge, tunnel));
                if (tunnel) continue;   // under the ground: not painted on it
                LandClass lc = f.kind() == Feature.Kind.WATERWAY ? LandClass.WATER : f.kind() == Feature.Kind.RAIL ? LandClass.RAIL
                        : (isPath(type) ? LandClass.PATH : LandClass.ROAD);
                byte code = (byte) lc.code;
                double[] cells = toCells(m, p, java.util.Collections.singletonList(part)).get(0);
                Raster.line(cells, Math.max(0.5, width / 2 / m.cell), m.width, m.height, (x, y) -> {
                    int i = y * m.width + x;
                    if (!(lc == LandClass.PATH && m.classes[i] == LandClass.ROAD.code)) m.classes[i] = code;
                    return 0;
                });
            }
        }

        unmapped.accept(m);
        wild(m);

        // Buildings: footprints into the grid, and kept as shapes with a height.
        for (Feature f : features) {
            if (f.kind() != Feature.Kind.BUILDING || !f.area()) continue;
            for (double[] ring : f.parts()) {
                double[] metres = toMetres(p, ring);
                m.buildings.add(new TerrainModel.Building(metres, buildingHeight(f), levels(f), f.tag("building", "yes"), f.tag("name", "")));
            }
            byte code = (byte) LandClass.BUILDING.code;
            Raster.fill(toCells(m, p, f.parts()), m.width, m.height, (x, y) -> { m.classes[y * m.width + x] = code; return 0; });
        }
    }

    /** Ground nobody has drawn on the map yet, while it's being worked out. */
    private static final byte UNMAPPED = -1;

    /** Roughly where trees stop and where snow lies all year, in metres, by latitude. */
    private static final double[][] LINES = { { 0, 3900, 5000 }, { 30, 3700, 5200 }, { 46, 2050, 3000 }, { 56, 520, 1700 }, { 65, 350, 1200 }, { 75, 50, 500 }, { 90, 0, 0 } };

    private static double line(double lat, int which) {
        lat = Math.abs(lat);
        for (int i = 1; i < LINES.length; i++)
            if (lat <= LINES[i][0]) {
                double t = (lat - LINES[i - 1][0]) / (LINES[i][0] - LINES[i - 1][0]);
                return LINES[i - 1][which] * (1 - t) + LINES[i][which] * t;
            }
        return 0;
    }

    /** Covers unmapped ground with what satellites see there. Without an answer it's left for {@link #wild}. */
    private void seen(TerrainModel m, LocalProjection p) {
        if (!useCover) return;
        int left = 0;
        for (byte b : m.classes) if (b == UNMAPPED) left++;
        if (left == 0) return;
        log.accept("ground cover: looking");
        CoverMap map = new CoverMap(http, m.cell);
        byte[] found = new byte[m.classes.length];
        try {
            for (int r = 0; r < m.height; r++)
                for (int c = 0; c < m.width; c++) {
                    int i = r * m.width + c;
                    if (m.classes[i] == UNMAPPED) found[i] = (byte) map.at(p.lat(m.y(r)), p.lon(m.x(c)));
                }
        } catch (IOException e) {
            log.accept("ground cover: no answer (" + e.getMessage() + "), so going by height and slope");
            return;
        }
        double warm = Math.abs(m.box.centreLat());
        boolean[] wet = new boolean[found.length];
        for (int i = 0; i < found.length; i++) {
            if (m.classes[i] != UNMAPPED) continue;
            LandClass c = null;
            switch (found[i] & 255) {
                case CoverMap.TREES: case CoverMap.MANGROVES: c = LandClass.WOOD; break;
                case CoverMap.SHRUBS: c = LandClass.HEATH; break;
                case CoverMap.CROPS: c = LandClass.FARMLAND; break;
                case CoverMap.BUILT: c = LandClass.RESIDENTIAL; break;
                case CoverMap.SNOW: c = LandClass.SNOW; break;
                case CoverMap.WETLAND: c = LandClass.WETLAND; break;
                case CoverMap.BARE: {
                    int x = i % m.width, y = i / m.width;
                    double gx = (m.heightAt(Math.min(m.width - 1, x + 1), y) - m.heightAt(Math.max(0, x - 1), y)) / (2 * m.cell), gy = (m.heightAt(x, Math.min(m.height - 1, y + 1)) - m.heightAt(x, Math.max(0, y - 1))) / (2 * m.cell);
                    // Bare ground is sand in the dry middle of the world and along shores, and rock nearly everywhere else.
                    c = Math.hypot(gx, gy) < 0.45 && (warm < 38 || m.heights[i] < 4) ? LandClass.SAND : LandClass.ROCK;
                    break;
                }
                // OpenStreetMap knows its lochs better than this, so it's only asked when there's no map at all.
                case CoverMap.WATER: if (!useOsm) { c = LandClass.WATER; wet[i] = true; } break;
                default:   // grass and moss: the height says whether that's a field or a moor
            }
            if (c != null) m.classes[i] = (byte) c.code;
        }
        level(m, wet);
        usedCover = true;
        log.accept("ground cover: " + map.piecesUsed() + " pieces from ESA WorldCover");
    }

    /** Lays each separate piece of water flat, low against its shore. */
    private static void level(TerrainModel m, boolean[] wet) {
        int[] queue = new int[wet.length];
        for (int s = 0; s < wet.length; s++) {
            if (!wet[s]) continue;
            int head = 0, tail = 0;
            queue[tail++] = s;
            wet[s] = false;
            while (head < tail) {
                int i = queue[head++], x = i % m.width, y = i / m.width;
                if (x > 0 && wet[i - 1]) { wet[i - 1] = false; queue[tail++] = i - 1; }
                if (x < m.width - 1 && wet[i + 1]) { wet[i + 1] = false; queue[tail++] = i + 1; }
                if (y > 0 && wet[i - m.width]) { wet[i - m.width] = false; queue[tail++] = i - m.width; }
                if (y < m.height - 1 && wet[i + m.width]) { wet[i + m.width] = false; queue[tail++] = i + m.width; }
            }
            float[] h = new float[tail];
            for (int k = 0; k < tail; k++) h[k] = m.heights[queue[k]];
            Arrays.sort(h);
            for (int k = 0; k < tail; k++) m.heights[queue[k]] = h[tail / 10];
        }
    }

    /** Covers unmapped ground by its height and slope: grass low down, heather and bare rock up high, snow above that. */
    private static void wild(TerrainModel m) {
        Noise n = new Noise(21);
        int w = m.width, h = m.height;
        double trees = line(m.box.centreLat(), 1), snow = line(m.box.centreLat(), 2);
        Parallel.rows(h, y -> {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (m.classes[i] != UNMAPPED) continue;
                double gx = (m.heightAt(Math.min(w - 1, x + 1), y) - m.heightAt(Math.max(0, x - 1), y)) / (2 * m.cell), gy = (m.heightAt(x, Math.min(h - 1, y + 1)) - m.heightAt(x, Math.max(0, y - 1))) / (2 * m.cell);
                double slope = Math.sqrt(gx * gx + gy * gy), patch = n.hills(x * m.cell / 400, y * m.cell / 400, 4), up = m.heights[i] * (1 + patch * 0.35);
                LandClass c = slope > 1.0 + patch * 0.25 ? LandClass.ROCK : up > snow ? LandClass.SNOW : up > trees * 1.5 && slope > 0.55 ? LandClass.ROCK : up > trees * 0.6 ? LandClass.HEATH : LandClass.GRASS;
                m.classes[i] = (byte) c.code;
            }
        });
    }

    /**
     * Fills in the sea. OpenStreetMap draws only its edge, with the water always on the right of the line, so this
     * starts just to the right of every piece of coast and spreads until it meets a coast or rising ground.
     */
    private static void sea(TerrainModel m, LocalProjection p, List<Feature> features) {
        int w = m.width, h = m.height;
        boolean[] wall = new boolean[w * h], wet = new boolean[w * h];
        List<double[]> coasts = new ArrayList<>();
        for (Feature f : features) if ("coastline".equals(f.tag("natural"))) coasts.addAll(toCells(m, p, f.parts()));
        if (coasts.isEmpty()) return;
        for (double[] c : coasts) Raster.line(c, 0.75, w, h, (x, y) -> { wall[y * w + x] = true; return 0; });
        int[] queue = new int[w * h];
        int head = 0, tail = 0;
        for (double[] c : coasts)
            for (int i = 0; i + 3 < c.length; i += 2) {
                double dx = c[i + 2] - c[i], dy = c[i + 3] - c[i + 1], len = Math.hypot(dx, dy);
                for (double t = 0.5; t < len; t++) {
                    // Rows count downwards, so right of the way we're going is (-dy, dx).
                    int x = (int) Math.floor(c[i] + dx / len * t - dy / len * 2.2), y = (int) Math.floor(c[i + 1] + dy / len * t + dx / len * 2.2);
                    if (x < 0 || y < 0 || x >= w || y >= h) continue;
                    int k = y * w + x;
                    if (!wall[k] && !wet[k] && m.heights[k] < 6) { wet[k] = true; queue[tail++] = k; }
                }
            }
        while (head < tail) {
            int k = queue[head++], x = k % w, y = k / w;
            for (int q = 0; q < 4; q++) {
                int nx = x + (q == 0 ? 1 : q == 1 ? -1 : 0), ny = y + (q == 2 ? 1 : q == 3 ? -1 : 0);
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                int j = ny * w + nx;
                if (!wall[j] && !wet[j] && m.heights[j] < 6) { wet[j] = true; queue[tail++] = j; }
            }
        }
        for (int i = 0; i < tail; i++) { m.heights[queue[i]] = 0; m.classes[queue[i]] = (byte) LandClass.WATER.code; }
        // The seabed's own heights dip under the coast: keep the shore just above the water.
        for (int i = 0; i < wall.length; i++) if (wall[i] && m.heights[i] < 0.5f) m.heights[i] = 0.5f;
    }

    private static LandClass landOf(Feature f) {
        if (f.kind() == Feature.Kind.WATER) return LandClass.WATER;
        LandClass lc = LandClass.forTags(f.tags());
        return lc == null ? LandClass.GRASS : lc;
    }

    /** Sets every cell of a water area to a low percentile of its heights: a level surface at the shore. */
    private static void flatten(TerrainModel m, LocalProjection p, Feature f) {
        List<Integer> cells = new ArrayList<>();
        Raster.fill(toCells(m, p, f.parts()), m.width, m.height, (x, y) -> { cells.add(y * m.width + x); return 0; });
        if (cells.isEmpty()) return;
        float[] hs = new float[cells.size()];
        for (int i = 0; i < hs.length; i++) hs[i] = m.heights[cells.get(i)];
        Arrays.sort(hs);
        float level = hs[(int) (hs.length * 0.1)];
        for (int i : cells) m.heights[i] = level;
    }

    private static List<double[]> toCells(TerrainModel m, LocalProjection p, List<double[]> parts) {
        List<double[]> out = new ArrayList<>(parts.size());
        for (double[] part : parts) {
            double[] c = new double[part.length];
            for (int i = 0; i < part.length; i += 2) {
                c[i] = m.col(p.x(part[i + 1]));
                c[i + 1] = m.row(p.y(part[i]));
            }
            out.add(c);
        }
        return out;
    }

    private static double[] toMetres(LocalProjection p, double[] part) {
        double[] c = new double[part.length];
        for (int i = 0; i < part.length; i += 2) {
            c[i] = Math.round(p.x(part[i + 1]) * 100) / 100.0;
            c[i + 1] = Math.round(p.y(part[i]) * 100) / 100.0;
        }
        return c;
    }

    static boolean isPath(String highway) {
        if (highway == null) return false;
        switch (highway) {
            case "footway": case "path": case "cycleway": case "bridleway": case "steps": case "pedestrian": case "track": return true;
            default: return false;
        }
    }

    /** Road, rail and river widths in metres: OSM's width tag when there is one, else a typical width for the type. */
    static double widthOf(Feature f) {
        Double tagged = number(f.tag("width"));
        if (tagged != null && tagged > 0 && tagged < 200) return tagged;
        if (f.kind() == Feature.Kind.RAIL) return 3.5;
        if (f.kind() == Feature.Kind.WATERWAY) {
            switch (f.tag("waterway", "")) {
                case "river": return 18;
                case "canal": return 12;
                case "stream": return 2.5;
                default: return 1.5;
            }
        }
        switch (f.tag("highway", "")) {
            case "motorway": return 14;
            case "trunk": return 10;
            case "primary": return 8;
            case "secondary": return 7;
            case "tertiary": return 6;
            case "unclassified": case "residential": case "living_street": return 5;
            case "service": return 3.5;
            case "track": return 3;
            case "motorway_link": case "trunk_link": case "primary_link": case "secondary_link": return 5;
            default: return isPath(f.tag("highway")) ? 1.8 : 4;
        }
    }

    static int levels(Feature f) {
        Double l = number(f.tag("building:levels"));
        return l == null ? 0 : (int) Math.round(l);
    }

    /** A building's height: OSM's height tag, else its levels at 3 m, else a typical height for the kind of building. */
    static double buildingHeight(Feature f) {
        Double h = number(f.tag("height"));
        if (h != null && h > 0 && h < 1000) return h;
        int lv = levels(f);
        if (lv > 0) return lv * 3.0 + 1.5;
        switch (f.tag("building", "yes")) {
            case "garage": case "garages": case "shed": case "hut": case "carport": case "kiosk": return 3;
            case "house": case "detached": case "semidetached_house": case "terrace": case "bungalow": return 7;
            case "apartments": case "flats": return 12;
            case "church": case "cathedral": return 16;
            case "industrial": case "warehouse": case "retail": case "supermarket": return 8;
            default: return 6;
        }
    }

    static Double number(String s) {
        if (s == null) return null;
        java.util.regex.Matcher mt = java.util.regex.Pattern.compile("-?\\d+(?:[.,]\\d+)?").matcher(s);
        return mt.find() ? Double.valueOf(mt.group().replace(',', '.')) : null;
    }
}
