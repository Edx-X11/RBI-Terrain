// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;

/**
 * Polite downloads: a clear User-Agent, a pause between requests to the same service, retries with back-off, a
 * list of mirrors, and a disk cache so the same tile or query is only ever fetched once.
 */
public final class Http {
    public static final String USER_AGENT = "RBI-Terrain/" + version() + " (+https://github.com/Edx-X11/RBI-Terrain)";

    private final Path cache;
    private final HttpClient client;
    private final long pauseMs;
    private long last;
    /** When false, only the cache is used (tests, offline builds). */
    private final boolean online;

    public Http(Path cache, boolean online, long pauseMs) {
        this.cache = cache;
        this.online = online;
        this.pauseMs = pauseMs;
        this.client = online ? HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).followRedirects(HttpClient.Redirect.NORMAL).build() : null;
    }

    static String version() {
        String v = Http.class.getPackage().getImplementationVersion();
        return v == null ? "dev" : v;
    }

    public static String key(String... parts) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (String p : parts) { md.update(p.getBytes(StandardCharsets.UTF_8)); md.update((byte) 0); }
            return HexFormat.of().formatHex(md.digest()).substring(0, 32);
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
        if (Files.isRegularFile(file)) return Files.readAllBytes(file);
        if (!online) throw new IOException("not in the cache and downloads are off: " + kind + "/" + key);
        IOException lastError = null;
        // Every mirror, then all of them again after a rest: public Overpass servers are often busy for a few
        // minutes at a time (504 from all of them at once), and a long build shouldn't fail on one bad patch.
        for (int round = 0; round < ROUNDS; round++) {
          if (round > 0) sleep(ROUND_REST_MS << (round - 1));
          for (String url : urls) {
            for (int attempt = 0; attempt < 3; attempt++) {
                try {
                    politePause();
                    HttpRequest.Builder rb = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(180)).header("User-Agent", USER_AGENT);
                    if (form != null) rb.header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(form));
                    HttpResponse<byte[]> r = client.send(rb.build(), HttpResponse.BodyHandlers.ofByteArray());
                    String bad = r.statusCode() == 200 && check != null ? check.apply(r.body()) : null;
                    if (bad != null) {
                        lastError = new IOException(url + ": " + bad);
                        sleep(15000L << attempt);   // usually "too busy": give it time
                        continue;
                    }
                    if (r.statusCode() == 200) {
                        Files.createDirectories(file.getParent());
                        Path tmp = file.resolveSibling(file.getFileName() + ".part");
                        Files.write(tmp, r.body());
                        Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        return r.body();
                    }
                    if (r.statusCode() == 404) throw new NotFound(url);
                    lastError = new IOException(url + " answered " + r.statusCode());
                    if (r.statusCode() == 429 || r.statusCode() >= 500) sleep(5000L << attempt);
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
