// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What covers the ground anywhere in the world, from ESA WorldCover 2021: every 10 metres, seen by satellite. Its
 * files cover three degrees each and are far too big to fetch whole, so this asks for just the pieces it needs, at
 * the coarsest copy that's still fine enough.
 */
public final class CoverMap {
    static final String FILES = "https://esa-worldcover.s3.eu-central-1.amazonaws.com/v200/2021/map/";
    private static final int HEAD = 65536;

    /** Its own numbers for each kind of ground. */
    public static final int NOTHING = 0, TREES = 10, SHRUBS = 20, GRASS = 30, CROPS = 40, BUILT = 50, BARE = 60, SNOW = 70, WATER = 80, WETLAND = 90, MANGROVES = 95, MOSS = 100;

    private final Http http;
    private final double metres;
    private final Map<String, List<Tiff.Level>> files = new HashMap<>();
    private final Map<String, byte[]> tiles = new HashMap<>();
    private int fetched;

    public CoverMap(Http http, double metres) { this.http = http; this.metres = metres; }

    public int piecesUsed() { return fetched; }

    /** The file a point is in, named by its south-west corner. */
    static String file(double lat, double lon) {
        int la = (int) Math.floor(lat / 3) * 3, lo = (int) Math.floor(lon / 3) * 3;
        return String.format(Locale.ROOT, "ESA_WorldCover_10m_2021_v200_%s%02d%s%03d_Map.tif", la < 0 ? "S" : "N", Math.abs(la), lo < 0 ? "W" : "E", Math.abs(lo));
    }

    /** What's at a point, or NOTHING over open sea. */
    public int at(double lat, double lon) throws IOException {
        String f = file(lat, lon);
        List<Tiff.Level> levels = files.get(f);
        if (levels == null) files.put(f, levels = open(f));
        if (levels.isEmpty()) return NOTHING;
        int k = 0;
        for (int i = 1; i < levels.size(); i++) if (3 * LocalProjection.METRES_PER_DEGREE / levels.get(i).height <= metres * 1.05) k = i;
        Tiff.Level l = levels.get(k);
        double south = Math.floor(lat / 3) * 3, west = Math.floor(lon / 3) * 3;
        int x = Math.min(l.width - 1, (int) ((lon - west) / 3 * l.width)), y = Math.min(l.height - 1, Math.max(0, (int) ((south + 3 - lat) / 3 * l.height)));
        int across = (l.width + l.tileW - 1) / l.tileW, t = y / l.tileH * across + x / l.tileW;
        String key = f + "#" + k + "#" + t;
        byte[] b = tiles.get(key);
        if (b == null) tiles.put(key, b = tile(f, l, t));
        return b.length == 0 ? NOTHING : b[y % l.tileH * l.tileW + x % l.tileW] & 255;
    }

    private byte[] tile(String f, Tiff.Level l, int t) throws IOException {
        if (l.counts[t] == 0) return new byte[0];
        if (l.counts[t] > 16 << 20) throw new IOException("a piece of the cover map is too big to be right");
        fetched++;
        return Tiff.unpack(http.range("worldcover", FILES + f, l.offsets[t], (int) l.counts[t]), l);
    }

    private List<Tiff.Level> open(String f) throws IOException {
        byte[] head;
        try {
            head = http.range("worldcover", FILES + f, 0, HEAD);
        } catch (Http.NotFound e) {
            return new ArrayList<>();   // all sea: there's no file
        }
        return Tiff.levels(head, (from, n) -> http.range("worldcover", FILES + f, from, n));
    }
}
