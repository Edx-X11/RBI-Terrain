// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import xyz.etworks.rbiterrain.Http;
import xyz.etworks.rbiterrain.Json;

/** Finds places: in the list that comes with the app, in coordinates and map links, or online. */
final class Gazetteer {
    private Gazetteer() {}

    static final class Spot {
        final String name, where;
        final double lat, lon, km;

        Spot(String name, String where, double lat, double lon, double km) {
            this.name = name;
            this.where = where;
            this.lat = lat;
            this.lon = lon;
            this.km = km;
        }
    }

    private static List<Spot> all;

    static synchronized List<Spot> all() {
        if (all != null) return all;
        List<Spot> l = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(Gazetteer.class.getResourceAsStream("/places.txt"), StandardCharsets.UTF_8))) {
            for (String s; (s = r.readLine()) != null; ) {
                if (s.startsWith("#") || s.trim().isEmpty()) continue;
                String[] p = s.split("\\|");
                l.add(new Spot(p[0].trim(), p[1].trim(), Double.parseDouble(p[2].trim()), Double.parseDouble(p[3].trim()), Double.parseDouble(p[4].trim())));
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return all = l;
    }

    static String plain(String s) { return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim(); }

    /** The app's own places that match, the best first. */
    static List<Spot> find(String text) {
        String q = plain(text);
        List<Spot> first = new ArrayList<>(), then = new ArrayList<>();
        for (Spot s : all()) {
            String n = plain(s.name), w = plain(s.name + " " + s.where);
            if (n.startsWith(q)) first.add(s);
            else if ((" " + w).contains(" " + q)) then.add(s);
        }
        first.addAll(then);
        return first;
    }

    private static final String N = "(-?\\d{1,3}(?:\\.\\d+)?)";
    private static final Pattern[] LINKS = {
        Pattern.compile("#map=\\d+(?:\\.\\d+)?/" + N + "/" + N), Pattern.compile("!3d" + N + "!4d" + N), Pattern.compile("@" + N + "," + N), Pattern.compile("mlat=" + N + "&mlon=" + N),
        Pattern.compile("[?&](?:q|ll|query|center|cp)=(?:loc:)?" + N + "(?:,|%2C|~)" + N), Pattern.compile("^\\s*geo:" + N + "," + N), Pattern.compile("^\\s*" + N + "\\s*[, ]\\s*" + N + "\\s*$") };
    private static final Pattern WORDS = Pattern.compile("^\\s*(\\d{1,3}(?:\\.\\d+)?)\\s*°?\\s*([NS])[ ,]+(\\d{1,3}(?:\\.\\d+)?)\\s*°?\\s*([EW])\\s*$", Pattern.CASE_INSENSITIVE);

    /** Coordinates, or a link copied from a map, as latitude and longitude. Null if it's neither. */
    static double[] point(String text) {
        for (Pattern p : LINKS) {
            Matcher m = p.matcher(text);
            if (m.find()) return sound(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)));
        }
        Matcher m = WORDS.matcher(text);
        if (m.find()) return sound(Double.parseDouble(m.group(1)) * (m.group(2).equalsIgnoreCase("S") ? -1 : 1), Double.parseDouble(m.group(3)) * (m.group(4).equalsIgnoreCase("W") ? -1 : 1));
        return null;
    }

    private static double[] sound(double lat, double lon) { return Math.abs(lat) <= 84 && Math.abs(lon) <= 180 ? new double[] { lat, lon } : null; }

    /** Asks OpenStreetMap's own search, once, because somebody pressed the button. */
    static List<Spot> online(Http http, String text) throws IOException {
        String q = text.trim();
        byte[] b = http.get("search", Http.key("nominatim-v1", q.toLowerCase(Locale.ROOT)) + ".json",
                Collections.singletonList("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=12&accept-language=en&q=" + URLEncoder.encode(q, "UTF-8")));
        return answers(new String(b, StandardCharsets.UTF_8));
    }

    static List<Spot> answers(String json) {
        List<Spot> out = new ArrayList<>();
        for (Object o : (List<?>) Json.parse(json)) {
            Map<?, ?> m = (Map<?, ?>) o;
            double lat = Double.parseDouble(String.valueOf(m.get("lat"))), lon = Double.parseDouble(String.valueOf(m.get("lon")));
            if (sound(lat, lon) == null) continue;
            String full = String.valueOf(m.get("display_name")), name = m.get("name") == null || "".equals(m.get("name")) ? full.split(",")[0] : String.valueOf(m.get("name"));
            double km = 5;
            if (m.get("boundingbox") instanceof List) {
                List<?> bb = (List<?>) m.get("boundingbox");
                double tall = Math.abs(Double.parseDouble(String.valueOf(bb.get(1))) - Double.parseDouble(String.valueOf(bb.get(0)))) * 111, wide = Math.abs(Double.parseDouble(String.valueOf(bb.get(3))) - Double.parseDouble(String.valueOf(bb.get(2)))) * 111 * Math.cos(Math.toRadians(lat));
                km = Math.max(2, Math.min(30, Math.max(tall, wide) * 1.1));
            }
            String rest = full.startsWith(name) ? full.substring(name.length()).replaceFirst("^[, ]+", "") : full;
            out.add(new Spot(name, rest, lat, lon, km));
        }
        return out;
    }
}
