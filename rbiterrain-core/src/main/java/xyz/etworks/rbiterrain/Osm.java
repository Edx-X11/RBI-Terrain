// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Buildings, roads, railways, rivers, lochs, woods and land use from OpenStreetMap, through the Overpass API
 * (several public servers, tried in turn; answers cached). Multipolygons are joined back into closed rings, so a
 * loch with islands keeps its islands.
 */
public final class Osm {
    public static final List<String> SERVERS = java.util.Arrays.asList(
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
            "https://maps.mail.ru/osm/tools/overpass/api/interpreter");

    private Osm() {}

    /** The Overpass query for everything RBI Terrain draws in a box. */
    public static String query(GeoBox box) {
        String b = "(" + box.overpass() + ")";
        return "[out:json][timeout:300][maxsize:536870912];\n(\n"
                + "  way[\"building\"]" + b + ";\n"
                + "  relation[\"building\"][\"type\"=\"multipolygon\"]" + b + ";\n"
                + "  way[\"highway\"]" + b + ";\n"
                + "  way[\"railway\"~\"^(rail|light_rail|narrow_gauge|tram|disused|abandoned)$\"]" + b + ";\n"
                + "  way[\"waterway\"]" + b + ";\n"
                + "  way[\"natural\"]" + b + ";\n"
                + "  relation[\"natural\"][\"type\"=\"multipolygon\"]" + b + ";\n"
                + "  way[\"landuse\"]" + b + ";\n"
                + "  relation[\"landuse\"][\"type\"=\"multipolygon\"]" + b + ";\n"
                + "  way[\"leisure\"~\"^(park|golf_course|pitch|garden|playground|nature_reserve)$\"]" + b + ";\n"
                + "  way[\"water\"]" + b + ";\n"
                + "  relation[\"water\"][\"type\"=\"multipolygon\"]" + b + ";\n"
                + ");\nout geom;\n";
    }

    /** Pieces of an area no bigger than this a side, so each query is light on the servers. */
    public static final double PIECE_METRES = 6000;

    /**
     * Everything in the box. Big areas are asked for in pieces (each cached on its own) and joined back up; a
     * feature that crosses pieces comes back whole in each and is kept once.
     */
    public static List<Feature> fetch(Http http, GeoBox box) throws IOException { return fetch(http, box, t -> {}); }

    public static List<Feature> fetch(Http http, GeoBox box, java.util.function.Consumer<String> log) throws IOException {
        int nx = Math.max(1, (int) Math.ceil(box.widthMetres() / PIECE_METRES));
        int ny = Math.max(1, (int) Math.ceil(box.heightMetres() / PIECE_METRES));
        java.util.Map<String, Feature> seen = new LinkedHashMap<>();
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                if (nx * ny > 1) log.accept("OpenStreetMap: piece " + (j * nx + i + 1) + " of " + nx * ny);
                GeoBox piece = new GeoBox(box.south() + (box.north() - box.south()) * j / ny, box.west() + (box.east() - box.west()) * i / nx,
                        box.south() + (box.north() - box.south()) * (j + 1) / ny, box.west() + (box.east() - box.west()) * (i + 1) / nx);
                for (Feature f : fetchOne(http, piece)) seen.putIfAbsent((f.relation() ? "r" : "w") + f.id(), f);
            }
        return new ArrayList<>(seen.values());
    }

    static List<Feature> fetchOne(Http http, GeoBox box) throws IOException {
        String q = query(box);
        byte[] body = http.post("overpass", Http.key("overpass-v1", q) + ".json", SERVERS,
                "data=" + URLEncoder.encode(q, "UTF-8"), Osm::problem);
        return parse(new String(body, StandardCharsets.UTF_8));
    }

    /** Why an Overpass answer can't be used (an HTML error page, or a query that ran out of time), or null. */
    static String problem(byte[] body) {
        int i = 0;
        while (i < body.length && Character.isWhitespace(body[i])) i++;
        if (i >= body.length || body[i] != '{') return "the server sent an error page instead of data";
        String head = new String(body, 0, Math.min(body.length, 4096), StandardCharsets.UTF_8);
        int end = body.length;
        while (end > 0 && Character.isWhitespace(body[end - 1])) end--;
        if (body[end - 1] != '}') return "the answer was cut off";
        String tail = new String(body, Math.max(0, body.length - 4096), Math.min(body.length, 4096), StandardCharsets.UTF_8);
        if (head.contains("\"remark\"") && head.contains("runtime error") || tail.contains("runtime error")) return "the query ran out of time or memory";
        return null;
    }

    /** Reads an Overpass "out geom" JSON answer into features. */
    @SuppressWarnings("unchecked")
    public static List<Feature> parse(String json) {
        Map<String, Object> root = (Map<String, Object>) Json.parse(json);
        List<Object> elements = (List<Object>) root.getOrDefault("elements", new ArrayList<Object>());
        List<Feature> out = new ArrayList<>();
        for (Object o : elements) {
            Map<String, Object> e = (Map<String, Object>) o;
            Map<String, String> tags = new LinkedHashMap<>();
            Object t = e.get("tags");
            if (t instanceof Map) for (Map.Entry<?, ?> te : ((Map<?, ?>) t).entrySet()) tags.put(String.valueOf(te.getKey()), String.valueOf(te.getValue()));
            if (tags.isEmpty()) continue;
            long id = ((Number) e.getOrDefault("id", 0.0)).longValue();
            String type = String.valueOf(e.get("type"));
            Feature.Kind kind = kindOf(tags);
            if (kind == null) continue;
            if ("way".equals(type)) {
                double[] line = coords((List<Object>) e.get("geometry"));
                if (line.length < 4) continue;
                boolean closed = line.length >= 8 && line[0] == line[line.length - 2] && line[1] == line[line.length - 1];
                boolean area = closed && isArea(kind, tags);
                out.add(new Feature(id, false, kind, tags, java.util.Collections.singletonList(line), area));
            } else if ("relation".equals(type)) {
                List<double[]> pieces = new ArrayList<>();
                Object members = e.get("members");
                if (members instanceof List)
                    for (Object mo : (List<?>) members) {
                        Map<String, Object> m = (Map<String, Object>) mo;
                        if (!"way".equals(m.get("type"))) continue;
                        double[] c = coords((List<Object>) m.get("geometry"));
                        if (c.length >= 4) pieces.add(c);
                    }
                List<double[]> rings = Rings.join(pieces);
                if (!rings.isEmpty()) out.add(new Feature(id, true, kind, tags, rings, true));
            }
        }
        return out;
    }

    private static double[] coords(List<Object> geometry) {
        if (geometry == null) return new double[0];
        double[] c = new double[geometry.size() * 2];
        int n = 0;
        for (Object g : geometry) {
            if (!(g instanceof Map) || ((Map<?, ?>) g).get("lat") == null) continue;   // nodes outside the box can be null
            Map<?, ?> p = (Map<?, ?>) g;
            c[n++] = ((Number) p.get("lat")).doubleValue();
            c[n++] = ((Number) p.get("lon")).doubleValue();
        }
        return n == c.length ? c : java.util.Arrays.copyOf(c, n);
    }

    static Feature.Kind kindOf(Map<String, String> t) {
        if (t.containsKey("building") && !"no".equals(t.get("building"))) return Feature.Kind.BUILDING;
        if (t.containsKey("highway")) return Feature.Kind.ROAD;
        if (t.containsKey("railway")) return Feature.Kind.RAIL;
        String nat = t.get("natural");
        if ("water".equals(nat) || "bay".equals(nat) || "reservoir".equals(t.get("landuse")) || "basin".equals(t.get("landuse")) || t.containsKey("water"))
            return Feature.Kind.WATER;
        if (t.containsKey("waterway")) {
            String w = t.get("waterway");
            return "riverbank".equals(w) || "dock".equals(w) ? Feature.Kind.WATER : Feature.Kind.WATERWAY;
        }
        if (nat != null || t.containsKey("landuse") || t.containsKey("leisure")) return Feature.Kind.LAND;
        return null;
    }

    private static boolean isArea(Feature.Kind kind, Map<String, String> t) {
        switch (kind) {
            case BUILDING: case WATER: case LAND: return !"coastline".equals(t.get("natural")) && !"tree_row".equals(t.get("natural"));
            case ROAD: return "yes".equals(t.get("area"));
            default: return false;
        }
    }
}
