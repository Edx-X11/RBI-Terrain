// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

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

    /** One size of the picture inside a file. */
    static final class Level {
        int width, height, tileW, tileH, compression = 1, predictor = 1;
        long[] offsets, counts;
    }

    private final Http http;
    private final double metres;
    private final Map<String, List<Level>> files = new HashMap<>();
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
        List<Level> levels = files.get(f);
        if (levels == null) files.put(f, levels = open(f));
        if (levels.isEmpty()) return NOTHING;
        int k = 0;
        for (int i = 1; i < levels.size(); i++) if (3 * LocalProjection.METRES_PER_DEGREE / levels.get(i).height <= metres * 1.05) k = i;
        Level l = levels.get(k);
        double south = Math.floor(lat / 3) * 3, west = Math.floor(lon / 3) * 3;
        int x = Math.min(l.width - 1, (int) ((lon - west) / 3 * l.width)), y = Math.min(l.height - 1, Math.max(0, (int) ((south + 3 - lat) / 3 * l.height)));
        int across = (l.width + l.tileW - 1) / l.tileW, t = y / l.tileH * across + x / l.tileW;
        String key = f + "#" + k + "#" + t;
        byte[] b = tiles.get(key);
        if (b == null) tiles.put(key, b = tile(f, l, t));
        return b.length == 0 ? NOTHING : b[y % l.tileH * l.tileW + x % l.tileW] & 255;
    }

    private byte[] tile(String f, Level l, int t) throws IOException {
        if (l.counts[t] == 0) return new byte[0];
        if (l.counts[t] > 16 << 20) throw new IOException("a piece of the cover map is too big to be right");
        fetched++;
        return unpack(http.range("worldcover", FILES + f, l.offsets[t], (int) l.counts[t]), l);
    }

    static byte[] unpack(byte[] raw, Level l) throws IOException {
        int size = l.tileW * l.tileH;
        byte[] out;
        if (l.compression == 1) out = raw;
        else if (l.compression == 8 || l.compression == 32946) {
            out = new byte[size];
            Inflater in = new Inflater();
            try {
                in.setInput(raw);
                int n = 0;
                while (n < size && !in.finished()) { int k = in.inflate(out, n, size - n); if (k == 0 && (in.needsInput() || in.needsDictionary())) break; n += k; }
                if (n < size) throw new IOException("a piece of the cover map was cut short");
            } catch (DataFormatException e) {
                throw new IOException("a piece of the cover map is damaged", e);
            } finally {
                in.end();
            }
        } else if (l.compression == 5) out = lzw(raw, size);
        else throw new IOException("the cover map is packed in a way this version can't read (" + l.compression + ")");
        if (out.length < size) throw new IOException("a piece of the cover map was cut short");
        if (l.predictor == 2) for (int y = 0; y < l.tileH; y++) for (int x = 1; x < l.tileW; x++) out[y * l.tileW + x] += out[y * l.tileW + x - 1];
        return out;
    }

    private static byte[] lzw(byte[] in, int size) throws IOException {
        byte[][] words = new byte[4097][];
        for (int i = 0; i < 256; i++) words[i] = new byte[] { (byte) i };
        ByteArrayOutputStream out = new ByteArrayOutputStream(size);
        int bits = 9, next = 258, at = 0;
        byte[] last = null;
        while (at + bits <= in.length * 8 && out.size() < size) {
            int v = 0;
            for (int i = 0; i < bits; i++, at++) v = v << 1 | in[at >> 3] >> 7 - (at & 7) & 1;
            if (v == 257) break;
            if (v == 256) { bits = 9; next = 258; last = null; continue; }
            byte[] w;
            if (last == null) w = words[v];
            else {
                if (v > next || next > 4096) throw new IOException("a piece of the cover map is damaged");
                byte[] from = v < next ? words[v] : last, made = java.util.Arrays.copyOf(last, last.length + 1);
                made[last.length] = from[0];
                words[next++] = made;
                w = v == next - 1 ? made : words[v];
            }
            if (w == null) throw new IOException("a piece of the cover map is damaged");
            out.write(w);
            last = w;
            if (next + 1 >= 1 << bits && bits < 12) bits++;
        }
        return out.toByteArray();
    }

    private List<Level> open(String f) throws IOException {
        byte[] head;
        try {
            head = http.range("worldcover", FILES + f, 0, HEAD);
        } catch (Http.NotFound e) {
            return new ArrayList<>();   // all sea: there's no file
        }
        return levels(head, (from, n) -> http.range("worldcover", FILES + f, from, n));
    }

    interface Source { byte[] read(long from, int n) throws IOException; }

    /** Reads the table of contents of a tiled TIFF: every size of the picture, biggest first. */
    static List<Level> levels(byte[] head, Source more) throws IOException {
        if (head.length < 8 || !(head[0] == 'I' && head[1] == 'I' || head[0] == 'M' && head[1] == 'M')) throw new IOException("the cover map isn't a TIFF file");
        ByteOrder order = head[0] == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN;
        ByteBuffer h = ByteBuffer.wrap(head).order(order);
        if (h.getShort(2) != 42) throw new IOException("the cover map is a kind of TIFF this version can't read");
        Source src = (from, n) -> {
            if (from + n <= head.length) { byte[] o = new byte[n]; System.arraycopy(head, (int) from, o, 0, n); return o; }
            return more.read(from, n);
        };
        List<Level> out = new ArrayList<>();
        long at = h.getInt(4) & 0xffffffffL;
        for (int dir = 0; at != 0 && dir < 16; dir++) {
            int n = ByteBuffer.wrap(src.read(at, 2)).order(order).getShort() & 0xffff;
            ByteBuffer d = ByteBuffer.wrap(src.read(at + 2, n * 12 + 4)).order(order);
            Level l = new Level();
            int kind = 0;
            for (int i = 0; i < n; i++) {
                int tag = d.getShort(i * 12) & 0xffff, type = d.getShort(i * 12 + 2) & 0xffff;
                long count = d.getInt(i * 12 + 4) & 0xffffffffL;
                switch (tag) {
                    case 254: kind = (int) values(d, i, type, count, src, order)[0]; break;
                    case 256: l.width = (int) values(d, i, type, count, src, order)[0]; break;
                    case 257: l.height = (int) values(d, i, type, count, src, order)[0]; break;
                    case 259: l.compression = (int) values(d, i, type, count, src, order)[0]; break;
                    case 317: l.predictor = (int) values(d, i, type, count, src, order)[0]; break;
                    case 322: l.tileW = (int) values(d, i, type, count, src, order)[0]; break;
                    case 323: l.tileH = (int) values(d, i, type, count, src, order)[0]; break;
                    case 324: l.offsets = values(d, i, type, count, src, order); break;
                    case 325: l.counts = values(d, i, type, count, src, order); break;
                    default:
                }
            }
            boolean mask = (kind & 4) != 0;
            if (!mask) {
                if (l.width < 1 || l.height < 1 || l.tileW < 1 || l.tileH < 1 || l.tileW > 4096 || l.tileH > 4096 || l.offsets == null || l.counts == null
                        || l.offsets.length != l.counts.length || l.counts.length < (long) ((l.width + l.tileW - 1) / l.tileW) * ((l.height + l.tileH - 1) / l.tileH)) throw new IOException("the cover map isn't laid out as expected");
                out.add(l);
            }
            at = d.getInt(n * 12) & 0xffffffffL;
        }
        out.sort((a, b) -> b.width - a.width);
        return out;
    }

    private static long[] values(ByteBuffer d, int i, int type, long count, Source src, ByteOrder order) throws IOException {
        int size = type == 3 ? 2 : type == 4 ? 4 : type == 1 ? 1 : 0;
        if (size == 0 || count < 1 || count > 1_000_000) throw new IOException("the cover map isn't laid out as expected");
        ByteBuffer b;
        if (count * size <= 4) { b = d.duplicate().order(order); ((java.nio.Buffer) b).position(i * 12 + 8); b = b.slice().order(order); }
        else b = ByteBuffer.wrap(src.read(d.getInt(i * 12 + 8) & 0xffffffffL, (int) count * size)).order(order);
        long[] v = new long[(int) count];
        for (int k = 0; k < v.length; k++) v[k] = size == 2 ? b.getShort(k * 2) & 0xffff : size == 4 ? b.getInt(k * 4) & 0xffffffffL : b.get(k) & 255;
        return v;
    }
}
