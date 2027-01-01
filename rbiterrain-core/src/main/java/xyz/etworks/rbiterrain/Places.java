// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.LinkedHashMap;
import java.util.Map;

/** Ready-made areas, so `--place loch-lomond` works without looking up coordinates. */
public final class Places {
    private Places() {}

    public static final class Place {
        private final String id;
        private final String name;
        private final GeoBox box;
        private final String about;

        public Place(String id, String name, GeoBox box, String about) {
            this.id = id;
            this.name = name;
            this.box = box;
            this.about = about;
        }

        public String id() { return id; }
        public String name() { return name; }
        public GeoBox box() { return box; }
        public String about() { return about; }
    }

    private static final Map<String, Place> PLACES = new LinkedHashMap<>();

    static {
        add("loch-lomond", "Loch Lomond", new GeoBox(55.995, -4.760, 56.330, -4.480),
                "The whole loch from Balloch to Ardlui, its islands, Ben Lomond and the hills either side. The public test area.");
        add("alexandria", "Alexandria, G83", GeoBox.around(55.9870, -4.5830, 3000, 3000),
                "Three kilometres of the Vale of Leven around Alexandria, with the River Leven running through.");
        add("balloch", "Balloch", GeoBox.around(56.0040, -4.5830, 2500, 2500),
                "The south end of Loch Lomond: Balloch, the castle grounds and where the River Leven leaves the loch.");
    }

    private static void add(String id, String name, GeoBox box, String about) { PLACES.put(id, new Place(id, name, box, about)); }

    public static Place get(String id) {
        Place p = PLACES.get(id.toLowerCase(java.util.Locale.ROOT));
        if (p == null) throw new IllegalArgumentException("unknown place '" + id + "'; known: " + String.join(", ", PLACES.keySet()));
        return p;
    }

    public static Iterable<Place> all() { return PLACES.values(); }
}
