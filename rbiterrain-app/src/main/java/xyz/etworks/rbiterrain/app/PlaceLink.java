// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A link that other apps and pages can open a place with: rbiterrain:56.19,-4.633?km=9&name=Ben%20Lomond. It only
 * fills in the Real place window; nothing is fetched until somebody says so.
 */
final class PlaceLink {
    private static final Pattern FORM = Pattern.compile("^rbiterrain:(?://)?(-?\\d{1,2}(?:\\.\\d{1,8})?),(-?\\d{1,3}(?:\\.\\d{1,8})?)/?(?:\\?(.{0,400}))?$", Pattern.CASE_INSENSITIVE);

    final double lat, lon;
    double km = 6;
    String name = "My place";

    private PlaceLink(double lat, double lon) { this.lat = lat; this.lon = lon; }

    static PlaceLink parse(String text) {
        Matcher m = FORM.matcher(text.trim());
        if (!m.matches()) return null;
        PlaceLink p = new PlaceLink(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)));
        if (Math.abs(p.lat) > 84 || Math.abs(p.lon) > 180) return null;
        if (m.group(3) != null)
            for (String kv : m.group(3).split("&")) {
                int e = kv.indexOf('=');
                if (e < 1) continue;
                try {
                    String v = URLDecoder.decode(kv.substring(e + 1), "UTF-8");
                    if (kv.startsWith("km=")) { double k = Double.parseDouble(v); if (k > 0) p.km = Math.max(0.5, Math.min(40, k)); }
                    if (kv.startsWith("name=")) { String n = v.replaceAll("\\p{Cntrl}", " ").trim(); if (!n.isEmpty()) p.name = n.substring(0, Math.min(60, n.length())); }
                } catch (UnsupportedEncodingException | IllegalArgumentException x) {
                    continue;   // a part that makes no sense is left out
                }
            }
        return p;
    }
}
