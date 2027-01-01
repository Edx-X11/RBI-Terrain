// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.List;
import java.util.Map;

/**
 * One thing on the map, from OpenStreetMap: a building, a road, a loch, a wood. Geometry is in degrees: each part
 * is a flat array lat0, lon0, lat1, lon1, ... Areas are closed rings (outer and inner, filled even-odd, so islands
 * in a loch stay land); lines are open.
 */
public final class Feature {
    private final long id;
    private final boolean relation;
    private final Kind kind;
    private final Map<String, String> tags;
    private final List<double[]> parts;
    private final boolean area;

    public Feature(long id, boolean relation, Kind kind, Map<String, String> tags, List<double[]> parts, boolean area) {
        this.id = id;
        this.relation = relation;
        this.kind = kind;
        this.tags = tags;
        this.parts = parts;
        this.area = area;
    }

    public long id() { return id; }
    public boolean relation() { return relation; }
    public Kind kind() { return kind; }
    public Map<String, String> tags() { return tags; }
    public List<double[]> parts() { return parts; }
    public boolean area() { return area; }

    public enum Kind { BUILDING, ROAD, RAIL, WATERWAY, WATER, LAND }

    public String tag(String k) { return tags.get(k); }

    public String tag(String k, String fallback) { return tags.getOrDefault(k, fallback); }
}
