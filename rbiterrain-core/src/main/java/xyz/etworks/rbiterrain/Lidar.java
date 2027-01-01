// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ground height measured from the air by laser, every half metre or metre, for the parts of Scotland that have been
 * flown over: the Scottish public sector LiDAR surveys. Trees and buildings are already taken off.
 *
 * The surveys overlap and have gaps, so the newest one with something to say at a point is used, and the ordinary
 * heights are kept everywhere else, eased into the surveys where they meet.
 */
final class Lidar {
    static String bucket = "https://srsp-open-data.s3.eu-west-2.amazonaws.com/";
    /** Cells bigger than this gain nothing from it. */
    static final double COARSEST = 10;
    /** The most it will download for one place. */
    static long LIMIT = 600L << 20;
    private static final int HEAD = 65536;
    private static final Pattern KEY = Pattern.compile("<Key>([^<]+)</Key>");

    /** One survey. `digits` is how its files are named: 2 for 10 km squares such as NS38, 4 for 1 km ones such as NS3882. */
    private static final class Survey {
        final String folder, credit;
        final int digits;

        Survey(String folder, int digits, String credit) { this.folder = "lidar/" + folder + "/dtm/27700/gridded/"; this.digits = digits; this.credit = credit; }
    }

    private static final List<Survey> SURVEYS = Arrays.asList(   // newest first
            new Survey("national-lidar-programme", 4, "Crown copyright Scottish Government © Crown copyright and database right (2025)"),
            new Survey("phase-6", 2, "Crown copyright Scottish Government and Fugro (2022)"),
            new Survey("phase-5", 2, "Crown copyright Scottish Government and Fugro (2021)"),
            new Survey("phase-4", 2, "Crown copyright Scottish Government and Fugro (2020)"),
            new Survey("phase-3", 2, "Crown copyright Scottish Government, SEPA and Fugro (2020)"),
            new Survey("phase-2", 2, "Copyright Scottish Government and SEPA (2014)"),
            new Survey("phase-1", 2, "Crown copyright Scottish Government, SEPA and Scottish Water (2012)"));

    private final Http http;
    private final double metres;
    private final Consumer<String> log;
    /** The surveys' files by the start of their name; what's inside each; and the pieces used lately. */
    private final Map<String, List<String>> lists = new HashMap<>();
    private final Map<String, List<Tiff.Level>> files = new HashMap<>();
    private final Map<String, float[]> pieces = new LinkedHashMap<String, float[]>(64, 0.75f, true) {
        private static final long serialVersionUID = 1L;
        @Override protected boolean removeEldestEntry(Map.Entry<String, float[]> e) { return size() > 400; }
    };
    private final Set<String> used = new LinkedHashSet<>();
    private long bytes;
    private int fetched;

    Lidar(Http http, double metres, Consumer<String> log) { this.http = http; this.metres = metres; this.log = log; }

    /** Whether any of an area could be in the surveys. */
    static boolean covers(GeoBox b) { return b.north() > 54.6 && b.south() < 60.9 && b.east() > -8.7 && b.west() < -0.7; }

    /**
     * Puts the surveys' heights into a model that already has ordinary ones. Gives the credit lines for what it used:
     * none if nothing was flown here. The model is only changed if all of it worked.
     */
    static List<String> into(TerrainModel m, LocalProjection p, Http http, Consumer<String> log) throws IOException {
        if (m.cell > COARSEST || !covers(m.box)) return Collections.emptyList();
        Lidar l = new Lidar(http, m.cell, log);
        int w = m.width, h = m.height;
        l.weigh(m, p);
        float[] got = new float[w * h];
        int have = 0;
        for (int r = 0; r < h; r++) {
            if (r % Math.max(1, h / 20) == 0) log.accept("laser heights: " + r * 100 / h + "%");
            for (int c = 0; c < w; c++) {
                double[] g = BritishGrid.of(p.lat(m.y(r)), p.lon(m.x(c)));
                float v = l.at(g[0], g[1]);
                got[r * w + c] = v;
                if (v == v) have++;
            }
        }
        if (have == 0) { log.accept("laser heights: none here yet"); return Collections.emptyList(); }
        check(m.heights, got);
        join(m.heights, got, w, h, Math.max(6, (int) Math.round(150 / m.cell)));
        log.accept(String.format(Locale.ROOT, "laser heights: %d%% of the land, %d pieces", Math.max(1, Math.round(have * 100f / got.length)), l.fetched));
        List<String> credits = new ArrayList<>();
        for (Survey s : SURVEYS) if (l.used.contains(s.folder)) credits.add(Credits.lidar(s.credit));
        return credits;
    }

    /** Refuses heights that are nothing like the ordinary ones, which means they were read wrongly or are in the wrong place. */
    static void check(float[] old, float[] got) throws IOException {
        int step = Math.max(1, got.length / 20000), n = 0;
        float[] off = new float[got.length / step + 1];
        for (int i = 0; i < got.length; i += step) if (got[i] == got[i]) off[n++] = Math.abs(got[i] - old[i]);
        if (n == 0) return;
        Arrays.sort(off, 0, n);
        if (off[n / 2] > 40) throw new IOException(String.format(Locale.ROOT, "they're %.0f m out from the ordinary ones", off[n / 2]));
    }

    /** Adds up what there is to fetch before fetching it, going by the newest survey at each point. */
    private void weigh(TerrainModel m, LocalProjection p) throws IOException {
        log.accept("laser heights: looking for surveys");
        Map<String, Long> need = new HashMap<>();
        int step = Math.max(1, (int) (60 / m.cell));
        for (int r = 0; r < m.height; r += step)
            for (int c = 0; c < m.width; c += step) {
                double[] g = BritishGrid.of(p.lat(m.y(r)), p.lon(m.x(c)));
                for (Survey s : SURVEYS) {
                    String f = file(s, g[0], g[1]);
                    if (f == null) continue;
                    Tiff.Level l = level(f);
                    int x = (int) Math.floor((g[0] - l.left) / l.dotX), y = (int) Math.floor((l.top - g[1]) / l.dotY);
                    if (x < 0 || y < 0 || x >= l.width || y >= l.height) continue;
                    int t = y / l.tileH * l.across() + x / l.tileW;
                    if (l.counts[t] > 0) need.put(f + "#" + t, l.counts[t]);
                    break;
                }
            }
        long sum = 0;
        for (long n : need.values()) sum += n;
        if (sum > LIMIT) throw new IOException(String.format(Locale.ROOT, "they'd be %d MB to download. Pick a smaller place, or less detail", sum >> 20));
        if (sum > 0) log.accept(String.format(Locale.ROOT, "laser heights: about %d MB to read", Math.max(1, sum >> 20)));
    }

    /** Height at a grid position, or NaN where nothing was surveyed. */
    private float at(double e, double n) throws IOException {
        for (Survey s : SURVEYS) {
            String f = file(s, e, n);
            if (f == null) continue;
            float v = read(f, level(f), e, n);
            if (v == v) { used.add(s.folder); return v; }
        }
        return Float.NaN;
    }

    private float read(String f, Tiff.Level l, double e, double n) throws IOException {
        double x = (e - l.left) / l.dotX - 0.5, y = (l.top - n) / l.dotY - 0.5;
        if (x < -0.51 || y < -0.51 || x > l.width - 0.49 || y > l.height - 0.49) return Float.NaN;
        // In the last half dot at a file's edge, the slope just inside is carried on. Beside a gap there's no answer.
        int x0 = Math.max(0, Math.min(l.width - 2, (int) Math.floor(x))), y0 = Math.max(0, Math.min(l.height - 2, (int) Math.floor(y)));
        float a = dot(f, l, x0, y0), b = dot(f, l, x0 + 1, y0), c = dot(f, l, x0, y0 + 1), d = dot(f, l, x0 + 1, y0 + 1);
        float tx = (float) (x - x0), ty = (float) (y - y0);
        return (a * (1 - tx) + b * tx) * (1 - ty) + (c * (1 - tx) + d * tx) * ty;
    }

    private float dot(String f, Tiff.Level l, int x, int y) throws IOException {
        x = Math.max(0, Math.min(l.width - 1, x));
        y = Math.max(0, Math.min(l.height - 1, y));
        int t = y / l.tileH * l.across() + x / l.tileW;
        String k = f + "#" + t;
        float[] piece = pieces.get(k);
        if (piece == null) pieces.put(k, piece = fetch(f, l, t));
        if (piece.length == 0) return Float.NaN;
        float v = piece[y % l.tileH * l.tileW + x % l.tileW];
        return v > -100 && v < 1500 ? v : Float.NaN;   // Scotland's lowest and highest ground, and plenty to spare
    }

    private float[] fetch(String f, Tiff.Level l, int t) throws IOException {
        if (l.counts[t] == 0) return new float[0];   // left out of the file: nothing there
        bytes += l.counts[t];
        if (l.counts[t] > 64 << 20 || bytes > LIMIT * 2) throw new IOException("there's too much to download. Pick a smaller place, or less detail");
        fetched++;
        return Tiff.numbers(http.range("lidar", url(f), l.offsets[t], (int) l.counts[t]), l, t);
    }

    private static String url(String key) { return bucket + key.replace(" ", "%20"); }

    // ------------------------------------------------------------ which file

    /** The size of picture in a file that suits the cells: the smallest that's still as fine as they are. */
    private Tiff.Level level(String f) throws IOException {
        List<Tiff.Level> ls = files.get(f);
        if (ls == null) {
            byte[] head = http.range("lidar", url(f), 0, HEAD);
            files.put(f, ls = Tiff.levels(head, (from, n) -> http.range("lidar", url(f), from, n)));
            Tiff.Level a = ls.get(0);
            if (!(a.dotX > 0 && a.dotX < 50 && a.dotY > 0 && a.dotY < 50) || a.left != a.left) throw new IOException("a file doesn't say where it belongs");
        }
        Tiff.Level best = ls.get(0);
        for (Tiff.Level l : ls) if (l.dotX <= metres * 1.05) best = l;
        return best;
    }

    /** A survey's file for a grid position, or null. */
    private String file(Survey s, double e, double n) throws IOException {
        String two = BritishGrid.letters(e, n);
        if (two == null) return null;
        int ee = (int) Math.floor(e / 1000) % 100, nn = (int) Math.floor(n / 1000) % 100;
        // The names are looked up rather than guessed, so a new survey square works as soon as it's put online.
        String start = s.folder + two + (s.digits == 4 ? String.format(Locale.ROOT, "%02d", ee) : "" + ee / 10 + nn / 10);
        List<String> keys = lists.get(start);
        if (keys == null) lists.put(start, keys = list(start));
        if (keys.isEmpty()) return null;
        String name = s.digits == 4 ? start + String.format(Locale.ROOT, "%02d", nn) : start;
        String quarter = name + (nn % 10 < 5 ? "S" : "N") + (ee % 10 < 5 ? "W" : "E");
        for (String k : keys) if (k.startsWith(quarter + "_") || k.startsWith(name + "_")) return k;
        return null;
    }

    private List<String> list(String start) throws IOException {
        String url = bucket + "?list-type=2&max-keys=1000&prefix=" + start;
        String xml = new String(http.recent("lidar-lists", Http.key(url) + ".xml", url, 30), StandardCharsets.UTF_8);
        if (!xml.contains("ListBucketResult")) throw new IOException("the list of surveys isn't what it should be");
        List<String> out = new ArrayList<>();
        for (Matcher k = KEY.matcher(xml); k.find(); ) if (k.group(1).endsWith(".tif")) out.add(k.group(1));
        return out;
    }

    // ------------------------------------------------------------ joining

    /**
     * Uses `got` wherever it has a height. Around it, the old heights are moved by however much the two disagree at
     * the edge, easing off to nothing `reach` cells away, so there's no step.
     */
    static void join(float[] old, float[] got, int w, int h, int reach) {
        int n = w * h;
        float[] off = new float[n];
        boolean[] known = new boolean[n];
        boolean all = true;
        for (int i = 0; i < n; i++) { known[i] = got[i] == got[i]; if (known[i]) off[i] = got[i] - old[i]; else all = false; }
        if (!all) fill(off, known, w, h);
        int[] far = distance(known, w, h);
        for (int i = 0; i < n; i++) {
            if (known[i]) { old[i] = got[i]; continue; }
            double t = 1 - far[i] / (10.0 * reach);
            if (t > 0) old[i] += (float) (off[i] * t * t * (3 - 2 * t));
        }
    }

    /** Fills the unknown cells smoothly from the known ones, by way of smaller and smaller copies. */
    private static void fill(float[] v, boolean[] known, int w, int h) {
        if (w == 1 && h == 1) return;
        int w2 = (w + 1) / 2, h2 = (h + 1) / 2;
        float[] v2 = new float[w2 * h2];
        boolean[] k2 = new boolean[w2 * h2];
        for (int y = 0; y < h2; y++)
            for (int x = 0; x < w2; x++) {
                float sum = 0;
                int c = 0;
                for (int yy = y * 2; yy < Math.min(h, y * 2 + 2); yy++) for (int xx = x * 2; xx < Math.min(w, x * 2 + 2); xx++) if (known[yy * w + xx]) { sum += v[yy * w + xx]; c++; }
                if (c > 0) { v2[y * w2 + x] = sum / c; k2[y * w2 + x] = true; }
            }
        fill(v2, k2, w2, h2);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                if (known[y * w + x]) continue;
                double fx = Math.max(0, Math.min(w2 - 1, (x - 0.5) / 2)), fy = Math.max(0, Math.min(h2 - 1, (y - 0.5) / 2));
                int x0 = (int) fx, y0 = (int) fy, x1 = Math.min(w2 - 1, x0 + 1), y1 = Math.min(h2 - 1, y0 + 1);
                double tx = fx - x0, ty = fy - y0;
                v[y * w + x] = (float) ((v2[y0 * w2 + x0] * (1 - tx) + v2[y0 * w2 + x1] * tx) * (1 - ty) + (v2[y1 * w2 + x0] * (1 - tx) + v2[y1 * w2 + x1] * tx) * ty);
            }
    }

    /** How far each cell is from a known one, in tenths of a cell. */
    private static int[] distance(boolean[] known, int w, int h) {
        int[] d = new int[w * h];
        for (int i = 0; i < d.length; i++) d[i] = known[i] ? 0 : 1 << 28;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) near(d, w, h, x, y, -1);
        for (int y = h - 1; y >= 0; y--) for (int x = w - 1; x >= 0; x--) near(d, w, h, x, y, 1);
        return d;
    }

    private static void near(int[] d, int w, int h, int x, int y, int way) {
        int i = y * w + x, best = d[i], x2 = x + way, y2 = y + way;
        boolean in = x2 >= 0 && x2 < w;
        if (in) best = Math.min(best, d[i + way] + 10);
        if (y2 >= 0 && y2 < h) {
            best = Math.min(best, d[y2 * w + x] + 10);
            if (in) best = Math.min(best, d[y2 * w + x2] + 14);
            if (x - way >= 0 && x - way < w) best = Math.min(best, d[y2 * w + x - way] + 14);
        }
        d[i] = best;
    }
}
