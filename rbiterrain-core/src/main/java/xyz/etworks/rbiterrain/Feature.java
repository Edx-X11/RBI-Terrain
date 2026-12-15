// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.List;
import java.util.Map;

/**
 * One thing on the map, from OpenStreetMap: a building, a road, a loch, a wood. Geometry is in degrees: each part
 * is a flat array lat0, lon0, lat1, lon1, ... Areas are closed rings (outer and inner, filled even-odd, so islands
 * in a loch stay land); lines are open.
 */
public record Feature(long id, boolean relation, Kind kind, Map<String, String> tags, List<double[]> parts, boolean area) {

    public enum Kind { BUILDING, ROAD, RAIL, WATERWAY, WATER, LAND }

    public String tag(String k) { return tags.get(k); }

    public String tag(String k, String fallback) { return tags.getOrDefault(k, fallback); }
}
