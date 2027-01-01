// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Reads map pictures (GeoTIFF) a piece at a time, so a file of hundreds of megabytes on a server never has to be
 * fetched whole. Knows ordinary and big TIFF, tiles and strips, no packing, deflate and LZW, and whole numbers or
 * decimals.
 */
final class Tiff {
    private Tiff() {}

    /** One size of the picture inside a file, biggest first. Pieces are tiles, or strips as wide as the picture. */
    static final class Level {
        int width, height, tileW, tileH, compression = 1, predictor = 1, bits = 8, format = 1, samples = 1;
        boolean bigEndian;
        long[] offsets, counts;
        /** Where the top left corner is and how big a dot is, in the map's own units. NaN if the file doesn't say. */
        double left = Double.NaN, top = Double.NaN, dotX = Double.NaN, dotY = Double.NaN;
        /** The number that means "nothing here". NaN if there isn't one. */
        double nothing = Double.NaN;

        int across() { return (width + tileW - 1) / tileW; }
        int down() { return (height + tileH - 1) / tileH; }
    }

    interface Source { byte[] read(long from, int n) throws IOException; }

    /** Every size of the picture, biggest first. `head` is the start of the file; `more` fetches anything past it. */
    static List<Level> levels(byte[] head, Source more) throws IOException {
        if (head.length < 16 || !(head[0] == 'I' && head[1] == 'I' || head[0] == 'M' && head[1] == 'M')) throw new IOException("this map file isn't a TIFF");
        ByteOrder order = head[0] == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN;
        ByteBuffer h = ByteBuffer.wrap(head).order(order);
        int kindOfTiff = h.getShort(2);
        if (kindOfTiff != 42 && kindOfTiff != 43) throw new IOException("this map file is a kind of TIFF this version can't read");
        boolean big = kindOfTiff == 43;
        Source src = (from, n) -> {
            if (from < 0 || n < 0) throw odd();
            if (from + n <= head.length) return Arrays.copyOfRange(head, (int) from, (int) from + n);
            byte[] got = more.read(from, n);
            if (got.length < n) throw new IOException("this map file was cut short");
            return got;
        };
        List<Level> out = new ArrayList<>();
        int entry = big ? 20 : 12, link = big ? 8 : 4;
        long at = big ? h.getLong(8) : h.getInt(4) & 0xffffffffL;
        for (int dir = 0; at != 0 && dir < 32; dir++) {
            ByteBuffer first = ByteBuffer.wrap(src.read(at, big ? 8 : 2)).order(order);
            long many = big ? first.getLong() : first.getShort() & 0xffff;
            if (many < 1 || many > 4096) throw odd();
            int n = (int) many;
            Table d = new Table(ByteBuffer.wrap(src.read(at + (big ? 8 : 2), n * entry + link)).order(order), big, src);
            Level l = new Level();
            l.bigEndian = order == ByteOrder.BIG_ENDIAN;
            long kind = 0, rows = Integer.MAX_VALUE;
            boolean strips = false;
            for (int i = 0; i < n; i++) {
                switch (d.tag(i)) {
                    case 254: kind = d.whole(i)[0]; break;
                    case 256: l.width = (int) d.whole(i)[0]; break;
                    case 257: l.height = (int) d.whole(i)[0]; break;
                    case 258: l.bits = (int) d.whole(i)[0]; break;
                    case 259: l.compression = (int) d.whole(i)[0]; break;
                    case 273: l.offsets = d.whole(i); strips = true; break;
                    case 277: l.samples = (int) d.whole(i)[0]; break;
                    case 278: rows = d.whole(i)[0]; break;
                    case 279: l.counts = d.whole(i); break;
                    case 317: l.predictor = (int) d.whole(i)[0]; break;
                    case 322: l.tileW = (int) d.whole(i)[0]; break;
                    case 323: l.tileH = (int) d.whole(i)[0]; break;
                    case 324: l.offsets = d.whole(i); break;
                    case 325: l.counts = d.whole(i); break;
                    case 339: l.format = (int) d.whole(i)[0]; break;
                    case 33550: { double[] v = d.decimals(i); if (v.length >= 2) { l.dotX = v[0]; l.dotY = v[1]; } break; }
                    case 33922: { double[] v = d.decimals(i); if (v.length >= 6 && v[0] == 0 && v[1] == 0) { l.left = v[3]; l.top = v[4]; } break; }
                    case 42113: l.nothing = number(d.text(i)); break;
                    default:
                }
            }
            if (strips) { l.tileW = l.width; l.tileH = (int) Math.min(rows, l.height); }
            if ((kind & 4) == 0) {   // 4 is a mask, not a picture
                if (l.width < 1 || l.height < 1 || l.tileW < 1 || l.tileH < 1 || l.samples != 1 || l.bits < 1 || l.bits > 64 || (long) l.tileW * l.tileH > 1 << 26 || (long) l.tileW * l.tileH * l.bits > 1L << 31 || l.offsets == null || l.counts == null
                        || l.offsets.length != l.counts.length || l.counts.length < (long) l.across() * l.down()) throw odd();
                for (long c : l.counts) if (c < 0) throw odd();
                for (long o : l.offsets) if (o < 0) throw odd();
                out.add(l);
            }
            at = d.next(n);
        }
        if (out.isEmpty()) throw odd();
        out.sort((a, b) -> b.width - a.width);
        // Only the full size says where it is and what means nothing; the smaller copies cover the same ground.
        Level full = out.get(0);
        for (Level l : out) {
            l.left = full.left;
            l.top = full.top;
            l.nothing = full.nothing;
            if (l != full) { l.dotX = full.dotX * full.width / l.width; l.dotY = full.dotY * full.height / l.height; }
        }
        return out;
    }

    private static IOException odd() { return new IOException("this map file isn't laid out as expected"); }

    private static double number(String s) {
        try { return Double.parseDouble(s.trim()); } catch (NumberFormatException e) { return Double.NaN; }
    }

    /** A TIFF's list of facts about one picture. */
    private static final class Table {
        final ByteBuffer d;
        final boolean big;
        final Source src;
        final int entry;

        Table(ByteBuffer d, boolean big, Source src) { this.d = d; this.big = big; this.src = src; this.entry = big ? 20 : 12; }

        int tag(int i) { return d.getShort(i * entry) & 0xffff; }
        int type(int i) { return d.getShort(i * entry + 2) & 0xffff; }
        long next(int n) { return big ? d.getLong(n * entry) : d.getInt(n * entry) & 0xffffffffL; }

        private ByteBuffer bytes(int i, int size) throws IOException {
            long count = big ? d.getLong(i * entry + 4) : d.getInt(i * entry + 4) & 0xffffffffL;
            if (size == 0 || count < 1 || count > 1_000_000) throw odd();
            int at = i * entry + (big ? 12 : 8), n = (int) count * size;
            byte[] b = new byte[n];
            if (n <= (big ? 8 : 4)) for (int k = 0; k < n; k++) b[k] = d.get(at + k);
            else b = src.read(big ? d.getLong(at) : d.getInt(at) & 0xffffffffL, n);
            return ByteBuffer.wrap(b).order(d.order());
        }

        long[] whole(int i) throws IOException {
            int t = type(i), size = t == 1 ? 1 : t == 3 ? 2 : t == 4 ? 4 : t == 16 ? 8 : 0;
            ByteBuffer b = bytes(i, size);
            long[] v = new long[b.limit() / size];
            for (int k = 0; k < v.length; k++) v[k] = size == 1 ? b.get(k) & 255 : size == 2 ? b.getShort(k * 2) & 0xffff : size == 4 ? b.getInt(k * 4) & 0xffffffffL : b.getLong(k * 8);
            return v;
        }

        double[] decimals(int i) throws IOException {
            ByteBuffer b = bytes(i, type(i) == 12 ? 8 : 0);
            double[] v = new double[b.limit() / 8];
            for (int k = 0; k < v.length; k++) v[k] = b.getDouble(k * 8);
            return v;
        }

        String text(int i) throws IOException {
            return new String(bytes(i, type(i) == 2 ? 1 : 0).array(), StandardCharsets.US_ASCII).replace("\0", "");
        }
    }

    // ------------------------------------------------------------ one piece

    /** How many rows piece `t` holds: the last strip is usually short. */
    private static int rows(Level l, int t) { return l.tileW == l.width ? Math.min(l.tileH, l.height - t / l.across() * l.tileH) : l.tileH; }

    /** A piece's dots as bytes, for pictures with a byte a dot. */
    static byte[] unpack(byte[] raw, Level l) throws IOException {
        if (l.bits != 8) throw odd();
        return open(raw, l, l.tileH);
    }

    /** A piece's dots as decimals, with NaN wherever the file has nothing. */
    static float[] numbers(byte[] raw, Level l, int t) throws IOException {
        int size = l.bits / 8, rows = rows(l, t), n = l.tileW * rows;
        boolean decimals = l.format == 3 && (size == 4 || size == 8);
        if (!decimals && !((l.format == 1 || l.format == 2) && (size == 2 || size == 4))) throw new IOException("this map file keeps its numbers in a way this version can't read");
        ByteBuffer b = ByteBuffer.wrap(open(raw, l, rows)).order(l.bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
        float[] out = new float[l.tileW * l.tileH];
        Arrays.fill(out, n, out.length, Float.NaN);
        for (int i = 0; i < n; i++) {
            double v = decimals ? size == 4 ? b.getFloat(i * 4) : b.getDouble(i * 8)
                    : size == 2 ? l.format == 2 ? b.getShort(i * 2) : b.getShort(i * 2) & 0xffff
                    : l.format == 2 ? b.getInt(i * 4) : b.getInt(i * 4) & 0xffffffffL;
            out[i] = (float) v == (float) l.nothing ? Float.NaN : (float) v;
        }
        return out;
    }

    private static byte[] open(byte[] raw, Level l, int rows) throws IOException {
        int size = l.bits / 8, line = l.tileW * size, n = line * rows;
        byte[] out;
        switch (l.compression) {
            case 1: out = raw.clone(); break;
            case 5: out = lzw(raw, n); break;
            case 8: case 32946: out = inflate(raw, n); break;
            default: throw new IOException("this map file is packed in a way this version can't read (" + l.compression + ")");
        }
        if (out.length < n) throw new IOException("a piece of the map was cut short");
        if (l.predictor == 2) for (int y = 0; y < rows; y++) differences(out, y * line, l.tileW, size, l.bigEndian);
        else if (l.predictor == 3) for (int y = 0; y < rows; y++) decimalDifferences(out, y * line, l.tileW, size, l.bigEndian);
        else if (l.predictor != 1) throw odd();
        return out;
    }

    /** Each dot was written as the difference from the one before it. */
    private static void differences(byte[] b, int at, int width, int size, boolean big) {
        for (int i = at + size; i < at + width * size; i += size) {
            int carry = 0;
            for (int k = 0; k < size; k++) {
                int j = big ? i + size - 1 - k : i + k;
                int sum = (b[j] & 255) + (b[j - size] & 255) + carry;
                b[j] = (byte) sum;
                carry = sum >> 8;
            }
        }
    }

    /** The same for decimals, which also have all their first bytes together, then all their second bytes, and so on. */
    private static void decimalDifferences(byte[] b, int at, int width, int size, boolean big) {
        int n = width * size;
        for (int i = at + 1; i < at + n; i++) b[i] += b[i - 1];
        byte[] line = Arrays.copyOfRange(b, at, at + n);
        for (int x = 0; x < width; x++) for (int k = 0; k < size; k++) b[at + x * size + (big ? k : size - 1 - k)] = line[k * width + x];
    }

    private static byte[] inflate(byte[] raw, int n) throws IOException {
        byte[] out = new byte[n];
        Inflater in = new Inflater();
        try {
            in.setInput(raw);
            int got = 0;
            while (got < n && !in.finished()) { int k = in.inflate(out, got, n - got); if (k == 0 && (in.needsInput() || in.needsDictionary())) break; got += k; }
            if (got < n) throw new IOException("a piece of the map was cut short");
            return out;
        } catch (DataFormatException e) {
            throw new IOException("a piece of the map is damaged", e);
        } finally {
            in.end();
        }
    }

    /** Each word is an earlier word and one more byte, so a word is kept as where it ended up in the output. */
    private static byte[] lzw(byte[] in, int size) throws IOException {
        byte[] out = new byte[size];
        int[] from = new int[4097], length = new int[4097];
        int bits = 9, next = 258, at = 0, n = 0, lastAt = -1, lastN = 0;
        while (at + bits <= in.length * 8 && n < size) {
            int v = 0;
            for (int left = bits; left > 0; ) {
                int have = 8 - (at & 7), take = Math.min(have, left);
                v = v << take | (in[at >> 3] & 255) >> have - take & (1 << take) - 1;
                at += take;
                left -= take;
            }
            if (v == 257) break;
            if (v == 256) { bits = 9; next = 258; lastAt = -1; continue; }
            if (lastAt >= 0) {
                if (next > 4096) throw new IOException("a piece of the map is damaged");
                from[next] = lastAt;   // the last word and the byte after it, which is this word's first
                length[next++] = lastN + 1;
            }
            int start = n;
            if (v < 256) out[n++] = (byte) v;
            else {
                if (v >= next) throw new IOException("a piece of the map is damaged");
                for (int k = 0; k < length[v] && n < size; k++) out[n++] = out[from[v] + k];
            }
            lastAt = start;
            lastN = v < 256 ? 1 : length[v];
            if (next + 1 >= 1 << bits && bits < 12) bits++;
        }
        return n == size ? out : Arrays.copyOf(out, n);
    }
}
