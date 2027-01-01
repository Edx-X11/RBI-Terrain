// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

/**
 * Polite downloads: a clear User-Agent, a pause between requests to the same service, retries with back-off, a
 * list of mirrors, and a disk cache so the same tile or query is only ever fetched once.
 */
public final class Http {
    public static final String USER_AGENT = "RBI-Terrain/" + version() + " (+https://github.com/Edx-X11/RBI-Terrain)";

    private final Path cache;
    private final long pauseMs;
    private long last;
    /** When false, only the cache is used (tests, offline builds). */
    private final boolean online;

    public Http(Path cache, boolean online, long pauseMs) {
        this.cache = cache;
        this.online = online;
        this.pauseMs = pauseMs;
    }

    static String version() {
        String v = Http.class.getPackage().getImplementationVersion();
        return v == null ? "dev" : v;
    }

    public static String key(String... parts) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (String p : parts) { md.update(p.getBytes(StandardCharsets.UTF_8)); md.update((byte) 0); }
            StringBuilder hex = new StringBuilder();
            for (byte b : md.digest()) hex.append(String.format("%02x", b & 255));
            return hex.substring(0, 32);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** How many times every mirror is tried, and the rest before the second round (doubling after that). */
    static int ROUNDS = 3;
    static long ROUND_REST_MS = 60_000L;

    /** GETs the first mirror that answers; the body is cached under `kind/key`. */
    public byte[] get(String kind, String key, List<String> urls) throws IOException {
        return fetch(kind, key, urls, null, null);
    }

    /** The same, but one quick try at each mirror: for a map on the screen, where waiting is worse than a gap. */
    public byte[] getOnce(String kind, String key, List<String> urls) throws IOException {
        Path file = cache.resolve(kind).resolve(key);
        if (Files.isRegularFile(file)) return Files.readAllBytes(file);
        if (!online) throw new IOException("not in the cache and downloads are off: " + kind + "/" + key);
        IOException last = null;
        for (String url : urls)
            try {
                Answer r = ask(url, null);
                if (r.status == 404) throw new NotFound(url);
                if (r.status == 200) { keep(file, r.body); return r.body; }
                last = new IOException(url + " answered " + r.status);
            } catch (NotFound e) {
                throw e;
            } catch (IOException e) {
                last = e;
            }
        throw last != null ? last : new IOException("no URL to fetch");
    }

    /** For things that change, such as a list of files: fetched again once the kept copy is `days` old. */
    public byte[] recent(String kind, String key, String url, int days) throws IOException {
        Path file = cache.resolve(kind).resolve(key);
        if (!online || !Files.isRegularFile(file) || System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis() < days * 86_400_000L)
            return getOnce(kind, key, java.util.Collections.singletonList(url));
        byte[] kept = Files.readAllBytes(file);
        Files.delete(file);
        try {
            return getOnce(kind, key, java.util.Collections.singletonList(url));
        } catch (IOException e) {
            keep(file, kept);   // better old than nothing
            return kept;
        }
    }

    /** Part of a big file, kept like everything else. Tried a few times, then given up on. */
    public byte[] range(String kind, String url, long from, int n) throws IOException {
        Path file = cache.resolve(kind).resolve(key(url, from + "+" + n));
        // A short one was cut off on its way here by an older version, which kept it.
        if (Files.isRegularFile(file) && (!online || Files.size(file) >= n)) return Files.readAllBytes(file);
        if (!online) throw new IOException("not in the cache and downloads are off: " + url);
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++)
            try {
                if (attempt > 0) Thread.sleep(1500L << attempt);
                Answer r = ask(url, null, "bytes=" + from + "-" + (from + n - 1));
                if (r.status == 404 || r.status == 403) throw new NotFound(url);   // S3 says 403 for files that aren't there
                if (r.status == 206) { keep(file, r.body); return r.body; }
                last = new IOException(url + " answered " + r.status);
            } catch (NotFound e) {
                throw e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted", e);
            } catch (IOException e) {
                last = e;
            }
        throw last;
    }

    interface Getter { byte[] get() throws IOException; }
    interface Reading<T> { T read(byte[] b) throws IOException; }

    /** Gets a file and reads it. If it turns out damaged, the kept copy is thrown away and it's fetched once more. */
    <T> T sound(String kind, String key, Getter get, Reading<T> how) throws IOException {
        byte[] b = get.get();
        try {
            return how.read(b);
        } catch (IOException | RuntimeException e) {
            if (!online) throw new IOException("the kept copy of " + kind + "/" + key + " is damaged", e);
        }
        Files.deleteIfExists(cache.resolve(kind).resolve(key));
        b = get.get();
        try {
            return how.read(b);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(cache.resolve(kind).resolve(key));
            throw new IOException("a piece of the map arrived damaged twice: " + kind + "/" + key, e);
        }
    }

    private static void keep(Path file, byte[] body) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = Files.createTempFile(file.getParent(), "get", ".part");
        Files.write(tmp, body);
        Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /**
     * POSTs a form body (Overpass queries) to the first mirror that gives a good answer; cached the same way. `check`
     * returns why an answer is no good (a busy server's error page arrives as 200 too), or null if it's fine; bad
     * answers are never cached.
     */
    public byte[] post(String kind, String key, List<String> urls, String form, java.util.function.Function<byte[], String> check) throws IOException {
        return fetch(kind, key, urls, form, check);
    }

    private byte[] fetch(String kind, String key, List<String> urls, String form, java.util.function.Function<byte[], String> check) throws IOException {
        Path file = cache.resolve(kind).resolve(key);
        if (Files.isRegularFile(file)) {
            byte[] kept = Files.readAllBytes(file);
            if (!online || check == null || check.apply(kept) == null) return kept;
        }
        if (!online) throw new IOException("not in the cache and downloads are off: " + kind + "/" + key);
        IOException lastError = null;
        // Every mirror, then all of them again after a rest: public Overpass servers are often busy for a few
        // minutes at a time (504 from all of them at once), and a long build shouldn't fail on one bad patch.
        for (int round = 0; round < ROUNDS; round++) {
          // No server's name can be found: there's no internet, and waiting won't help.
          if (round > 0 && lastError instanceof java.net.UnknownHostException) throw new IOException("there's no internet connection", lastError);
          if (round > 0) sleep(ROUND_REST_MS << (round - 1));
          for (String url : urls) {
            for (int attempt = 0; attempt < 3; attempt++) {
                try {
                    politePause();
                    Answer r = ask(url, form);
                    String bad = r.status == 200 && check != null ? check.apply(r.body) : null;
                    if (bad != null) {
                        lastError = new IOException(url + ": " + bad);
                        sleep(15000L << attempt);   // usually "too busy": give it time
                        continue;
                    }
                    if (r.status == 200) {
                        keep(file, r.body);
                        return r.body;
                    }
                    if (r.status == 404) throw new NotFound(url);
                    lastError = new IOException(url + " answered " + r.status);
                    if (r.status == 429 || r.status >= 500) sleep(5000L << attempt);
                    else break;
                } catch (NotFound e) {
                    throw e;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("interrupted", e);
                } catch (IOException e) {
                    lastError = e;
                    sleep(2000L << attempt);
                }
            }
          }
        }
        throw lastError != null ? lastError : new IOException("no URL to fetch");
    }

    private static final class Answer {
        final int status;
        final byte[] body;

        Answer(int status, byte[] body) { this.status = status; this.body = body; }
    }

    /** One request with the class every Java since 1.1 has, so old systems can download too. */
    private static Answer ask(String url, String form) throws IOException { return ask(url, form, null); }

    private static Answer ask(String url, String form, String range) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(20_000);
            c.setReadTimeout(180_000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", USER_AGENT);
            if (range != null) c.setRequestProperty("Range", range);
            if (form != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                try (OutputStream o = c.getOutputStream()) { o.write(form.getBytes(StandardCharsets.UTF_8)); }
            }
            int status = c.getResponseCode();
            String to = c.getHeaderField("Location");
            if (status >= 301 && status <= 308 && status != 304 && to != null) {
                String next = new URL(new URL(url), to).toString();
                if (url.startsWith("https:") && !next.startsWith("https:")) throw new IOException(url + " sent us somewhere that isn't secure");
                url = next;
                c.disconnect();
                continue;
            }
            // A server that ignores the range would send the whole file, which can be gigabytes.
            if (range != null && status == 200) { c.disconnect(); return new Answer(status, new byte[0]); }
            try (InputStream in = status < 400 ? c.getInputStream() : c.getErrorStream()) {
                byte[] body = in == null ? new byte[0] : readAll(in);
                // Java doesn't mind when a connection drops halfway; it just ends early.
                long whole = c.getContentLengthLong();
                if (status < 400 && whole >= 0 && body.length < whole) throw new IOException(url + " was cut off after " + body.length + " of " + whole + " bytes");
                return new Answer(status, body);
            }
        }
        throw new IOException(url + " sent us round in circles");
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        return out.toByteArray();
    }

    private void politePause() throws InterruptedException {
        long wait = last + pauseMs - System.currentTimeMillis();
        if (wait > 0) Thread.sleep(wait);
        last = System.currentTimeMillis();
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    /** The server has no such file (a tile over open sea, for example). */
    public static final class NotFound extends IOException {
        private static final long serialVersionUID = 1L;

        public NotFound(String url) { super("not found: " + url); }
    }
}
