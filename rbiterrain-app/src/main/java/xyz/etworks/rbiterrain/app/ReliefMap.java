// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import xyz.etworks.rbiterrain.Elevation;
import xyz.etworks.rbiterrain.Http;
import xyz.etworks.rbiterrain.Tiles;

/**
 * A map of the world's hills and seas, shaded from the same height data the land is built from. The square in the
 * middle is the area you'll get: drag the map under it.
 */
final class ReliefMap extends JComponent {
    private static final int SIDE = 256;

    double lat = 56.1, lon = -4.62, km = 10, zoom = 8;
    Runnable moved = () -> {};

    private final Map<String, BufferedImage> tiles = Collections.synchronizedMap(new LinkedHashMap<String, BufferedImage>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> e) { return size() > 220; }
    });
    private final Set<String> asked = Collections.synchronizedSet(new HashSet<>());
    private final ExecutorService workers = Executors.newFixedThreadPool(3, r -> { Thread t = new Thread(r, "map"); t.setDaemon(true); return t; });
    private final java.nio.file.Path cache;
    private volatile String trouble;
    private volatile long wanted;

    ReliefMap(java.nio.file.Path cache) {
        this.cache = cache;
        setFocusable(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
        MouseAdapter m = new MouseAdapter() {
            int px, py;
            @Override public void mousePressed(MouseEvent e) { px = e.getX(); py = e.getY(); requestFocusInWindow(); if (e.getClickCount() == 2) { shift(e.getX() - getWidth() / 2.0, e.getY() - getHeight() / 2.0); closer(1); } }
            @Override public void mouseDragged(MouseEvent e) { shift(px - e.getX(), py - e.getY()); px = e.getX(); py = e.getY(); }
            @Override public void mouseWheelMoved(MouseWheelEvent e) { closer(-e.getPreciseWheelRotation() * 0.25); }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
        addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                int k = e.getKeyCode(), by = Theme.px(30);
                if (k == KeyEvent.VK_LEFT) shift(-by, 0);
                if (k == KeyEvent.VK_RIGHT) shift(by, 0);
                if (k == KeyEvent.VK_UP) shift(0, -by);
                if (k == KeyEvent.VK_DOWN) shift(0, by);
                if (e.getKeyChar() == '+' || e.getKeyChar() == '=') closer(0.5);
                if (e.getKeyChar() == '-') closer(-0.5);
            }
        });
    }

    void close() { workers.shutdownNow(); }

    private double scale() { return SIDE * Math.pow(2, zoom) * Theme.SCALE; }

    private void shift(double dx, double dy) {
        double n = scale(), x = Tiles.x(lon, 0) + dx / n, y = Tiles.y(lat, 0) + dy / n;
        lon = Tiles.lon(x - Math.floor(x), 0);
        lat = Math.max(-84, Math.min(84, Tiles.lat(Math.max(0.0001, Math.min(0.9999, y)), 0)));
        moved.run();
        repaint();
    }

    void closer(double by) { zoom = Math.max(1.5, Math.min(14, zoom + by)); repaint(); }

    /** Looks at a place with its square filling a good part of the map. */
    void look(double lat, double lon, double km) {
        this.lat = lat;
        this.lon = lon;
        this.km = km;
        frame();
        moved.run();
    }

    void frame() {
        double across = Math.max(200, Math.min(getWidth(), getHeight())) * 0.42;
        zoom = Math.max(1.5, Math.min(14, Math.log(across / Theme.SCALE / (km * 1000) * 40_075_016.7 * Math.cos(Math.toRadians(lat)) / SIDE) / Math.log(2)));
        repaint();
    }

    /** One square of heights as a shaded picture. */
    static BufferedImage shade(float[] h, int z, double lat) {
        BufferedImage o = new BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_RGB);
        double metres = 40_075_016.7 * Math.cos(Math.toRadians(lat)) / (SIDE * Math.pow(2, z)), tall = Math.max(1, 3.4 - z * 0.2) / metres;
        for (int y = 0; y < SIDE; y++)
            for (int x = 0; x < SIDE; x++) {
                float v = h[y * SIDE + x];
                double dx = (h[y * SIDE + Math.min(SIDE - 1, x + 1)] - h[y * SIDE + Math.max(0, x - 1)]) * 0.5 * tall, dy = (h[Math.min(SIDE - 1, y + 1) * SIDE + x] - h[Math.max(0, y - 1) * SIDE + x]) * 0.5 * tall;
                double lit = (dx * 0.52 + 0.70 + dy * 0.48) / Math.sqrt(1 + dx * dx + dy * dy) / 0.70;
                int rgb;
                if (v <= 0) { rgb = Renderer.blend(0x6c9db3, 0x2f5876, Math.min(1, -v / 3000.0)); lit = 1 + (lit - 1) * 0.3; }
                else if (v < 400) rgb = Renderer.blend(0x8aa373, 0xb5ad7e, v / 400);
                else if (v < 1400) rgb = Renderer.blend(0xb5ad7e, 0x9a7766, (v - 400) / 1000);
                else rgb = Renderer.blend(0x9a7766, 0xf3eff2, Math.min(1, (v - 1400) / 2200));
                lit = Math.max(0.35, Math.min(1.3, lit));
                o.setRGB(x, y, Scene.byteOf((rgb >> 16 & 255) * lit) << 16 | Scene.byteOf((rgb >> 8 & 255) * lit) << 8 | Scene.byteOf((rgb & 255) * lit));
            }
        return o;
    }

    private void fetch(int z, int x, int y) {
        String k = Elevation.key(z, x, y);
        if (!asked.add(k)) return;
        long now = ++wanted;
        workers.execute(() -> {
            if (wanted - now > 60) { asked.remove(k); return; }   // the map has moved on
            try {
                tiles.put(k, shade(Elevation.tile(new Http(cache, true, 0), z, x, y), z, Tiles.lat(y + 0.5, z)));
                trouble = null;
            } catch (java.io.IOException | RuntimeException e) {
                trouble = "The map can't be downloaded just now. You can still choose a place by name or coordinates.";
            }
            SwingUtilities.invokeLater(this::repaint);
        });
    }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.smooth(g0);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        int w = getWidth(), h = getHeight();
        g.setColor(new Color(0x47718a));
        g.fillRect(0, 0, w, h);
        int z = Math.max(1, Math.min(13, (int) Math.round(zoom + Math.log(Theme.SCALE) / Math.log(2))));
        double n = 1 << z, size = scale() / n, cx = Tiles.x(lon, z), cy = Tiles.y(lat, z);
        int x0 = (int) Math.floor(cx - w / 2.0 / size), x1 = (int) Math.floor(cx + w / 2.0 / size), y0 = (int) Math.max(0, Math.floor(cy - h / 2.0 / size)), y1 = (int) Math.min(n - 1, Math.floor(cy + h / 2.0 / size));
        for (int y = y0; y <= y1; y++)
            for (int x = x0; x <= x1; x++) {
                int tx = Math.floorMod(x, (int) n), sx = (int) Math.floor(w / 2.0 + (x - cx) * size), sy = (int) Math.floor(h / 2.0 + (y - cy) * size), ex = (int) Math.floor(w / 2.0 + (x + 1 - cx) * size), ey = (int) Math.floor(h / 2.0 + (y + 1 - cy) * size);
                BufferedImage t = tiles.get(Elevation.key(z, tx, y));
                if (t != null) { g.drawImage(t, sx, sy, ex - sx, ey - sy, null); continue; }
                fetch(z, tx, y);
                // Until it comes, show a piece of a bigger square if there's one.
                for (int up = 1; up <= 6 && z - up >= 1; up++) {
                    BufferedImage b = tiles.get(Elevation.key(z - up, tx >> up, y >> up));
                    if (b == null) continue;
                    int part = SIDE >> up, bx = (tx & (1 << up) - 1) * part, by = (y & (1 << up) - 1) * part;
                    g.drawImage(b, sx, sy, ex, ey, bx, by, bx + part, by + part, null);
                    break;
                }
            }
        names(g, w, h);
        double side = km * 1000 / (40_075_016.7 * Math.cos(Math.toRadians(lat))) * scale();
        int s = (int) Math.max(4, side), sx = (w - s) / 2, sy = (h - s) / 2;
        g.setColor(new Color(22, 12, 18, 95));
        java.awt.geom.Area dark = new java.awt.geom.Area(new java.awt.Rectangle(0, 0, w, h));
        dark.subtract(new java.awt.geom.Area(new java.awt.Rectangle(sx, sy, s, s)));
        g.fill(dark);
        g.setColor(new Color(0xfff4f6));
        g.setStroke(new BasicStroke(Theme.px(2)));
        g.drawRect(sx, sy, s, s);
        if (trouble != null) {
            g.setFont(Theme.body);
            FontMetrics f = g.getFontMetrics();
            g.setColor(Theme.clear(Theme.page, 220));
            g.fillRoundRect(Theme.px(10), h - Theme.px(42), Math.min(w - Theme.px(20), f.stringWidth(trouble) + Theme.px(24)), Theme.px(32), Theme.px(9), Theme.px(9));
            g.setColor(Theme.ink);
            g.drawString(trouble, Theme.px(22), h - Theme.px(21));
        }
        if (isFocusOwner()) { g.setColor(Theme.go); g.drawRect(1, 1, w - 3, h - 3); }
        g.dispose();
    }

    private void names(Graphics2D g, int w, int h) {
        if (zoom < 5) return;
        g.setFont(Theme.bold.deriveFont((float) Theme.px(13)));
        FontMetrics f = g.getFontMetrics();
        double n = scale(), cx = Tiles.x(lon, 0), cy = Tiles.y(lat, 0);
        java.util.List<java.awt.Rectangle> taken = new java.util.ArrayList<>();
        for (Gazetteer.Spot s : Gazetteer.all()) {
            int x = (int) (w / 2.0 + (Tiles.x(s.lon, 0) - cx) * n), y = (int) (h / 2.0 + (Tiles.y(s.lat, 0) - cy) * n);
            if (x < 0 || y < 0 || x > w || y > h) continue;
            java.awt.Rectangle r = new java.awt.Rectangle(x - Theme.px(5), y - Theme.px(11), f.stringWidth(s.name) + Theme.px(18), Theme.px(20));
            boolean clash = false;
            for (java.awt.Rectangle t : taken) clash |= t.intersects(r);
            if (clash) continue;
            taken.add(r);
            g.setColor(new Color(22, 12, 18, 200));
            g.fillOval(x - Theme.px(4), y - Theme.px(4), Theme.px(8), Theme.px(8));
            for (int d = 0; d < 4; d++) g.drawString(s.name, x + Theme.px(8) + (d == 0 ? 1 : d == 1 ? -1 : 0), y + Theme.px(5) + (d == 2 ? 1 : d == 3 ? -1 : 0));
            g.setColor(new Color(0xfff4f6));
            g.fillOval(x - Theme.px(3), y - Theme.px(3), Theme.px(6), Theme.px(6));
            g.drawString(s.name, x + Theme.px(8), y + Theme.px(5));
        }
    }
}
