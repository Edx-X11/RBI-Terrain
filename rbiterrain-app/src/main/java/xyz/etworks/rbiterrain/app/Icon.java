// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.util.HashMap;
import java.util.Map;

/** Small line drawings on a 24 x 24 grid: M move, L line, C curve, Q curve, Z close. A leading * fills the shape in. */
enum Icon {
    LOOK("M4 12 C7 6 17 6 20 12 C17 18 7 18 4 12 Z M12 9 C16 9 16 15 12 15 C8 15 8 9 12 9 Z"),
    RAISE("M3 19 C8 19 9 11 12 11 C15 11 16 19 21 19 M12 8 L12 2 M9 5 L12 2 L15 5"),
    LOWER("M3 11 C8 11 9 19 12 19 C15 19 16 11 21 11 M12 3 L12 10 M9 7 L12 10 L15 7"),
    SMOOTH("M3 15 C7 9 10 9 13 13 C16 17 18 15 21 11 M3 20 L21 20"),
    FLATTEN("M3 16 L21 16 M6 11 L18 11 M12 3 L12 8 M10 6 L12 8 L14 6"),
    ROUGHEN("M3 17 L6 11 L8 14 L11 7 L14 14 L16 10 L18 15 L21 12"),
    ERODE("M12 3 C15 8 17 10 17 13 C17 20 7 20 7 13 C7 10 9 8 12 3 Z"),
    SCREE("M4 5 L12 13 L20 20 M4 5 L4 20 L20 20 M14 7 L16 7 L16 9 L14 9 Z M18 12 L20 12 L20 14 L18 14 Z"),
    TERRACE("M3 20 L3 16 L9 16 L9 12 L15 12 L15 8 L21 8"),
    PAINT("M14 4 L20 10 L12 15 L9 12 Z M9 12 C6 13 7 17 4 19 C8 21 12 19 12 15"),
    WATER("M3 9 C6 6 9 12 12 9 C15 6 18 12 21 9 M3 15 C6 12 9 18 12 15 C15 12 18 18 21 15"),
    STAMP("M9 11 L9 7 C7 3 17 3 15 7 L15 11 M5 15 L5 11 L19 11 L19 15 Z M5 19 L19 19"),
    ROUTE("M5 21 C5 14 19 15 19 9 C19 5 14 6 12 3 M10 21 C10 17 14 17.5 17 15.5"),
    NEW("M6 3 L14 3 L18 7 L18 21 L6 21 Z M12 9 L12 16 M8.5 12.5 L15.5 12.5"),
    OPEN("M3 19 L3 6 L9 6 L11 8 L19 8 L19 11 M3 19 L6 11 L22 11 L19 19 Z"),
    SAVE("M4 4 L17 4 L20 7 L20 20 L4 20 Z M8 4 L8 9 L15 9 L15 4 M7 20 L7 14 L17 14 L17 20"),
    PLACE("M12 21 C6 14 5 12 5 9 C5 1 19 1 19 9 C19 12 18 14 12 21 Z M12 7 C15 7 15 11 12 11 C9 11 9 7 12 7 Z"),
    EXPORT("M12 15 L12 3 M8 7 L12 3 L16 7 M5 13 L5 20 L19 20 L19 13"),
    UNDO("M8 5 L4 9 L8 13 M4 9 L14 9 C21 9 21 19 14 19 L9 19"),
    REDO("M16 5 L20 9 L16 13 M20 9 L10 9 C3 9 3 19 10 19 L15 19"),
    HOME("M4 12 L12 5 L20 12 M6 11 L6 20 L18 20 L18 11"),
    SUN("M12 8 C17 8 17 16 12 16 C7 16 7 8 12 8 Z M12 2 L12 5 M12 19 L12 22 M2 12 L5 12 M19 12 L22 12 M5 5 L7 7 M17 17 L19 19 M5 19 L7 17 M17 7 L19 5"),
    DICE("M4 4 L20 4 L20 20 L4 20 Z M8 8 L8.1 8 M16 8 L16.1 8 M12 12 L12.1 12 M8 16 L8.1 16 M16 16 L16.1 16"),
    FOLDER("M3 19 L3 6 L9 6 L11 8 L21 8 L21 19 Z"),
    SEARCH("M10 4 C18 4 18 16 10 16 C2 16 2 4 10 4 Z M15 15 L21 21"),
    BLOCKS("M4 8 L12 4 L20 8 L12 12 Z M4 8 L4 16 L12 20 L12 12 M12 20 L20 16 L20 8"),
    MODEL("M3 18 L9 6 L13 13 L15 10 L21 18 Z M9 6 L10 18 M13 13 L10 18 M15 10 L16 18"),
    WEB("M12 3 C24 3 24 21 12 21 C0 21 0 3 12 3 Z M3 12 L21 12 M12 3 C6.5 8 6.5 16 12 21 M12 3 C17.5 8 17.5 16 12 21"),
    PRINT("M5 20 L19 20 M7 20 L7 16 L17 16 L17 20 M12 4 L12 9 M9 4 L15 4 L13 9 L11 9 Z M9 12.5 L15 12.5"),
    HEIGHT("M4 4 L20 4 L20 20 L4 20 Z M4 15 L9 9 L13 14 L16 11 L20 15"),
    PICTURE("M3 5 L21 5 L21 19 L3 19 Z M3 16 L9 10 L14 15 L16 13 L21 17 M16 8 L16.1 8"),
    HELP("M12 3 C24 3 24 21 12 21 C0 21 0 3 12 3 Z M9.5 9.5 C9.5 6.5 14.5 6.5 14.5 9.5 C14.5 11.5 12 11.5 12 14 M12 17 L12.1 17");

    private final String path;
    private Path2D shape;

    Icon(String path) { this.path = path; }

    private static final Map<String, Integer> NEEDS = new HashMap<>();
    static { NEEDS.put("M", 2); NEEDS.put("L", 2); NEEDS.put("Q", 4); NEEDS.put("C", 6); NEEDS.put("Z", 0); }

    private Path2D shape() {
        if (shape != null) return shape;
        Path2D p = new Path2D.Double();
        String[] t = path.replaceAll("([MLQCZ])", " $1 ").trim().split("\\s+");
        for (int i = 0; i < t.length; ) {
            String c = t[i++];
            double[] a = new double[NEEDS.get(c)];
            for (int k = 0; k < a.length; k++) a[k] = Double.parseDouble(t[i++]);
            switch (c) {
                case "M": p.moveTo(a[0], a[1]); break;
                case "L": p.lineTo(a[0], a[1]); break;
                case "Q": p.quadTo(a[0], a[1], a[2], a[3]); break;
                case "C": p.curveTo(a[0], a[1], a[2], a[3], a[4], a[5]); break;
                default: p.closePath();
            }
        }
        return shape = p;
    }

    void draw(Graphics2D g, double x, double y, double size, Color c) {
        AffineTransform was = g.getTransform();
        g.translate(x, y);
        g.scale(size / 24, size / 24);
        g.setColor(c);
        g.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(shape());
        g.setTransform(was);
    }
}
