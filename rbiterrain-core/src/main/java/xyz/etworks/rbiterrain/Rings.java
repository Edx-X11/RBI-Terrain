// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.ArrayList;
import java.util.List;

/** Joins the separate ways of a multipolygon back into closed rings, end to end, either way round. */
public final class Rings {
    private Rings() {}

    public static List<double[]> join(List<double[]> pieces) {
        List<double[]> open = new ArrayList<>(pieces);
        List<double[]> rings = new ArrayList<>();
        while (!open.isEmpty()) {
            double[] cur = open.remove(open.size() - 1);
            boolean grew = true;
            while (!closed(cur) && grew) {
                grew = false;
                for (int i = 0; i < open.size(); i++) {
                    double[] p = open.get(i);
                    double[] joined = attach(cur, p);
                    if (joined != null) { cur = joined; open.remove(i); grew = true; break; }
                }
            }
            if (closed(cur) && cur.length >= 8) rings.add(cur);
            // A piece that never closes (cut off by the box edge) is closed straight across: good enough for filling.
            else if (cur.length >= 6) rings.add(close(cur));
        }
        return rings;
    }

    static boolean closed(double[] c) { return c.length >= 4 && c[0] == c[c.length - 2] && c[1] == c[c.length - 1]; }

    private static double[] close(double[] c) {
        double[] o = java.util.Arrays.copyOf(c, c.length + 2);
        o[c.length] = c[0];
        o[c.length + 1] = c[1];
        return o;
    }

    private static double[] attach(double[] a, double[] b) {
        int an = a.length, bn = b.length;
        if (same(a, an - 2, b, 0)) return concat(a, b, false);
        if (same(a, an - 2, b, bn - 2)) return concat(a, b, true);
        if (same(a, 0, b, bn - 2)) return concat(b, a, false);
        if (same(a, 0, b, 0)) return concat(reverse(b), a, false);
        return null;
    }

    private static boolean same(double[] a, int ai, double[] b, int bi) { return a[ai] == b[bi] && a[ai + 1] == b[bi + 1]; }

    /** a then b (b reversed if asked), dropping b's first point, which is a's last. */
    private static double[] concat(double[] a, double[] b, boolean reverseB) {
        double[] bb = reverseB ? reverse(b) : b;
        double[] o = new double[a.length + bb.length - 2];
        System.arraycopy(a, 0, o, 0, a.length);
        System.arraycopy(bb, 2, o, a.length, bb.length - 2);
        return o;
    }

    static double[] reverse(double[] c) {
        double[] o = new double[c.length];
        for (int i = 0; i < c.length; i += 2) { o[c.length - 2 - i] = c[i]; o[c.length - 1 - i] = c[i + 1]; }
        return o;
    }
}
