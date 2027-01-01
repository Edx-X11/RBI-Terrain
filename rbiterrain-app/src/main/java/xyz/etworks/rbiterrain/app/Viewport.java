// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Path2D;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import xyz.etworks.rbiterrain.BlockPlan;
import xyz.etworks.rbiterrain.Brush;
import xyz.etworks.rbiterrain.GamePalette;
import xyz.etworks.rbiterrain.History;
import xyz.etworks.rbiterrain.LandClass;
import xyz.etworks.rbiterrain.Meshes;
import xyz.etworks.rbiterrain.PictureStamp;
import xyz.etworks.rbiterrain.Route;
import xyz.etworks.rbiterrain.Stamp;
import xyz.etworks.rbiterrain.TerrainModel;

/**
 * The 3D view. One thread of its own owns the land: it does every change and every picture, so the window never
 * waits and nothing is drawn half-changed. While you move it draws quickly, then again properly once you stop.
 */
final class Viewport extends JComponent {
    /** The tool in hand: a brush, or null for just looking around. */
    Brush.Tool tool;
    boolean waterTool;
    final Brush.Stroke brush = new Brush.Stroke();
    double waterRise = 2;
    boolean stampTool;
    /** A stamp from a picture, or null to use the built-in one. */
    PictureStamp picture;
    /** Set while the next click copies land instead of stamping it. Given the middle, in cells. */
    Consumer<double[]> copying;
    boolean routeTool;
    Route route = Route.ROAD;
    double routeMetres = 12;
    final java.util.List<double[]> routePoints = new java.util.ArrayList<>();
    Stamp stamp = Stamp.PEAK;
    double stampRadius = 110, stampHeight = 250, stampTurn = 30;

    volatile TerrainModel model;
    private volatile Scene scene;
    private volatile History history;
    final Camera cam = new Camera();
    Consumer<String> status = s -> {};
    Runnable changed = () -> {};
    Consumer<Double> brushSized = d -> {};

    private final Renderer renderer = new Renderer();
    private final Deque<Runnable> jobs = new ArrayDeque<>();
    private final Object lock = new Object();
    private boolean dirty;
    private volatile Renderer.Frame shown;
    private final Renderer.Frame[] pool = new Renderer.Frame[6];
    private int next;
    private double quick = 0.75;
    private long movedAt;

    private volatile boolean pressing;
    private volatile double[] brushAt;      // where the brush is, in cells
    private double[] lastTouch;
    private int mouseX = -1, mouseY = -1;
    private double deviceScale = 1;

    volatile String busy;
    volatile double busyPart = -1;
    Runnable cancel;

    boolean blocks;
    private double blockMetres = 1, blockUp, sea;
    private GamePalette game = GamePalette.minecraft();

    Viewport() {
        setOpaque(true);
        setFocusable(true);
        setPreferredSize(new Dimension(Theme.px(900), Theme.px(640)));
        Mouse m = new Mouse();
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
        addComponentListener(new ComponentAdapter() { @Override public void componentResized(ComponentEvent e) { redraw(); } });
        Thread t = new Thread(this::loop, "land");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------ the land's own thread

    /** Runs something on the land's thread, then draws again. */
    void later(Runnable r) { synchronized (lock) { jobs.add(r); dirty = true; lock.notifyAll(); } }

    void redraw() { synchronized (lock) { dirty = true; movedAt = System.currentTimeMillis(); lock.notifyAll(); } }

    private void loop() {
        boolean fine = false;
        long touched = 0;
        while (true) {
            Runnable job;
            boolean draw;
            synchronized (lock) {
                while (jobs.isEmpty() && !dirty && !pressing) {
                    long rest = movedAt + 140 - System.currentTimeMillis();
                    try {
                        if (!fine && shown != null && rest <= 0) break;
                        if (!fine && shown != null) lock.wait(Math.max(1, rest)); else lock.wait();
                    } catch (InterruptedException e) { return; }
                }
                job = jobs.poll();
                draw = job == null && (dirty || pressing);
                if (draw) dirty = false;
            }
            try {
                if (job != null) { job.run(); continue; }
                if (scene == null) { fine = true; continue; }
                if (pressing) {
                    long now = System.currentTimeMillis();
                    if (now - touched < 28) { Thread.sleep(28 - (now - touched)); }
                    touched = System.currentTimeMillis();
                    press();
                }
                if (draw) { picture(false); fine = false; if (pressing) synchronized (lock) { movedAt = System.currentTimeMillis(); } }
                else { fine = picture(true); }
            } catch (InterruptedException e) {
                return;
            } catch (RuntimeException | OutOfMemoryError e) {
                e.printStackTrace();
                fine = true;
                String why = e instanceof OutOfMemoryError ? "There isn't enough memory for that. Try a smaller or coarser area." : "Something went wrong: " + e;
                SwingUtilities.invokeLater(() -> status.accept(why));
            }
        }
    }

    /** Draws and shows a picture. Gives false if something newer came up before a fine one was finished. */
    private boolean picture(boolean fine) {
        double scale = fine ? deviceScale : Math.min(deviceScale, 1) * quick;
        int w = Math.max(1, (int) (getWidth() * scale)), h = Math.max(1, (int) (getHeight() * scale));
        if (getWidth() < 2) return true;
        // Small views have the time to be drawn at twice the size, which smooths every edge.
        int over = fine && (long) w * h < 1_500_000 ? 2 : 1;
        int k = (fine ? 3 : 0) + next++ % 3;
        Renderer.Frame f = pool[k];
        if (f == null || f.w != w * over || f.h != h * over) f = pool[k] = new Renderer.Frame(w * over, h * over);
        Camera c;
        synchronized (cam) { c = cam.copy(); }
        renderer.skyTop = Theme.skyTop;
        renderer.skyLow = Theme.skyLow;
        long t = System.nanoTime();
        boolean[] stopped = { false };
        renderer.draw(scene, c, f, fine ? 2.2 * over : 5, () -> {
            if (!fine) return false;
            synchronized (lock) { stopped[0] |= dirty || pressing || !jobs.isEmpty(); }
            return stopped[0];
        });
        if (stopped[0]) return false;
        double ms = (System.nanoTime() - t) / 1e6;
        // Keep moving smoothly on slow machines by drawing fewer dots, and use the speed of fast ones.
        if (!fine) quick = Math.max(0.3, Math.min(1, quick * (ms > 55 ? 0.9 : ms < 24 ? 1.06 : 1)));
        shown = f;
        repaint();
        return true;
    }

    /** One press of the brush, or several if the mouse has gone a long way since the last. */
    private void press() {
        double[] to = brushAt;
        TerrainModel m = model;
        Scene s = scene;
        History h = history;
        if (to == null || m == null || tool == null || h == null) return;
        double[] from = lastTouch == null ? to : lastTouch;
        double gap = Math.max(1, brush.radius * 0.3), way = Math.hypot(to[0] - from[0], to[1] - from[1]);
        int n = lastTouch == null ? 1 : Math.max(1, Math.min(24, (int) (way / gap)));
        int[] all = null;
        for (int i = 1; i <= n; i++) {
            double x = from[0] + (to[0] - from[0]) * i / n, y = from[1] + (to[1] - from[1]) * i / n;
            brush.seed++;
            int[] b = Brush.bounds(m, brush, x, y);
            h.touch(b[0], b[1], b[2], b[3]);
            Brush.touch(m, brush, x, y);
            if (all == null) all = b;
            else { all[0] = Math.min(all[0], b[0]); all[1] = Math.min(all[1], b[1]); all[2] = Math.max(all[2], b[2]); all[3] = Math.max(all[3], b[3]); }
        }
        lastTouch = to;
        s.refresh(all[0], all[1], all[2], all[3]);
        if (s.plan != null) { int[] c = s.plan.follow(all[0], all[1], all[2], all[3]); s.ranges(c[0], c[1], c[2], c[3]); }
    }

    private void settle() {
        Scene s = scene;
        if (!model.buildings.isEmpty()) s.houses = Meshes.buildings(model);
        s.light();
        plan(s);
    }

    /** After a change: tells the window. */
    private void told() { SwingUtilities.invokeLater(changed); }

    // ------------------------------------------------------------ what the window asks for

    void open(TerrainModel m) {
        later(() -> {
            Scene s = new Scene(m), old = scene;
            if (old != null) { s.hour = old.hour; s.stretch = old.stretch; s.trees = old.trees; s.buildings = old.buildings; s.contours = old.contours; s.light(); }
            double tall = Math.max(1, m.max() - m.min());
            for (double step : new double[] { 1, 2, 5, 10, 20, 50, 100, 200, 500 }) { renderer.contourStep = (float) step; if (tall / step <= 24) break; }
            SwingUtilities.invokeLater(routePoints::clear);
            history = new History(m, Math.max(64L << 20, Runtime.getRuntime().maxMemory() / 5));
            model = m;
            scene = s;
            plan(s);
            SwingUtilities.invokeLater(() -> { home(); changed.run(); });
        });
    }

    void home() {
        TerrainModel m = model;
        if (m == null) return;
        synchronized (cam) {
            cam.x = cam.z = 0;
            cam.yaw = 24;
            cam.pitch = 33;
            cam.distance = Math.max(m.width, m.height) * m.cell * 1.28;
            cam.y = m.groundAt(0, 0) * scene.stretch * 0.6 + m.min() * scene.stretch * 0.4;
        }
        redraw();
    }

    void set(Consumer<Scene> change, boolean relight) {
        later(() -> { if (scene != null) { change.accept(scene); if (relight) scene.light(); } });
    }

    void showBlocks(boolean on) { blocks = on; later(() -> plan(scene)); }

    /** How the land will be exported, so the blocks on the screen are the same ones. */
    void blockSize(double metres, double up, double seaMetres, GamePalette g) {
        blockMetres = metres;
        blockUp = up;
        sea = seaMetres;
        game = g;
        later(() -> plan(scene));
    }

    private void plan(Scene s) {
        if (s == null) return;
        if (!blocks) { s.blocks(null); return; }
        BlockPlan.Options o = new BlockPlan.Options();
        o.metresPerBlock = Math.max(blockMetres, Math.sqrt(s.m.width * s.m.cell * s.m.height * s.m.cell / 1_600_000));
        double up = blockUp > 0 ? blockUp : blockMetres;
        o.metresPerBlockUp = up * o.metresPerBlock / blockMetres;
        o.seaMetres = sea;
        o.trees = s.trees;
        o.buildings = s.buildings;
        // Bigger blocks in the preview mean fewer of them, so leave room for any height.
        s.blocks(new BlockPlan(s.m, o, -2048, 2047, 0));
    }

    /** True if the blocks on the screen are bigger than the ones that will be exported. */
    boolean coarserBlocks() { TerrainModel m = model; return m != null && Math.sqrt(m.width * m.cell * m.height * m.cell / 1_600_000) > blockMetres * 1.01; }

    GamePalette game() { return game; }

    boolean stroking() { return pressing; }

    void undo() { later(() -> { if (history != null && !pressing && history.undo()) { settle(); told(); } }); }
    void redo() { later(() -> { if (history != null && !pressing && history.redo()) { settle(); told(); } }); }
    boolean canUndo() { History h = history; return h != null && h.canUndo(); }
    boolean canRedo() { History h = history; return h != null && h.canRedo(); }

    /** A change to the whole land, as one thing to undo. */
    void change(String name, Consumer<TerrainModel> what) {
        later(() -> {
            if (model == null) return;
            history.begin(name);
            history.touchAll();
            what.accept(model);
            history.end();
            settle();
            told();
        });
    }

    /** Something for the land's thread to do while nobody is changing it, such as saving. */
    void still(Consumer<TerrainModel> what) { later(() -> { if (model != null) what.accept(model); }); }

    void work(String what, double part) { busy = what; busyPart = part; repaint(); }

    /** The latest proper picture, for saving. */
    java.awt.image.BufferedImage photo(int w, int h) {
        Renderer r = new Renderer();
        r.skyTop = Theme.skyTop;
        r.skyLow = Theme.skyLow;
        r.contourStep = renderer.contourStep;
        r.contourWide = 1.2f * h / Math.max(300, getHeight()) * 2;
        Renderer.Frame f = new Renderer.Frame(w * 2, h * 2);
        Camera c;
        synchronized (cam) { c = cam.copy(); }
        r.draw(scene, c, f, 3, () -> false);
        java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(f.image, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    Scene scene() { return scene; }

    // ------------------------------------------------------------ mouse

    private final class Mouse extends MouseAdapter {
        private int px, py;
        private boolean orbiting, sliding, sculpting;

        @Override public void mousePressed(MouseEvent e) {
            requestFocusInWindow();
            px = e.getX();
            py = e.getY();
            if (busy != null) {
                if (cancel != null && stopBox != null && stopBox.contains(e.getPoint())) cancel.run();
                return;
            }
            if (compass().contains(px, py)) { synchronized (cam) { cam.yaw = 0; } redraw(); return; }
            boolean left = SwingUtilities.isLeftMouseButton(e) && !e.isControlDown() && !e.isAltDown();
            sliding = SwingUtilities.isMiddleMouseButton(e) || !left && e.isShiftDown() || left && e.isShiftDown() && tool == null;
            if (left && waterTool) { fillAt(e); return; }
            if (left && stampTool) { stampAt(e); return; }
            if (left && routeTool) {
                aim(e);
                if (brushAt == null) return;
                if (e.getClickCount() > 1) finishRoute(); else { routePoints.add(brushAt.clone()); repaint(); }
                return;
            }
            sculpting = left && tool != null && model != null;
            orbiting = !sliding && !sculpting;
            if (sculpting) {
                aim(e);
                if (brushAt == null) { sculpting = false; orbiting = true; return; }
                double[] at = brushAt;
                TerrainModel m = model;
                later(() -> {
                    brush.tool = tool;
                    brush.level = m.heightAt(Math.max(0, Math.min(m.width - 1, (int) at[0])), Math.max(0, Math.min(m.height - 1, (int) at[1])));
                    lastTouch = null;
                    history.begin(tool.title);
                    pressing = true;
                });
            } else setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
        }

        @Override public void mouseDragged(MouseEvent e) {
            int dx = e.getX() - px, dy = e.getY() - py;
            px = e.getX();
            py = e.getY();
            if (sculpting) { aim(e); return; }
            if (model == null || !orbiting && !sliding) return;
            synchronized (cam) {
                if (sliding) cam.slide(-dx * 0.77 / getHeight(), dy * 0.77 / getHeight() / Math.max(0.35, Math.sin(Math.toRadians(cam.pitch))));
                else cam.orbit(-dx * 0.32, dy * 0.28);
                settleCamera();
            }
            redraw();
        }

        @Override public void mouseReleased(MouseEvent e) {
            if (sculpting) {
                sculpting = false;
                later(() -> { pressing = false; if (history != null) history.end(); settle(); told(); });
            }
            orbiting = sliding = false;
            setCursor(Cursor.getDefaultCursor());
        }

        @Override public void mouseMoved(MouseEvent e) { aim(e); }
        @Override public void mouseExited(MouseEvent e) { if (!sculpting) { brushAt = null; mouseX = -1; repaint(); } }

        @Override public void mouseWheelMoved(MouseWheelEvent e) {
            TerrainModel m = model;
            if (m == null) return;
            double r = e.getPreciseWheelRotation();
            if (e.isShiftDown() && tool != null) { brush.radius = Math.max(1.5, Math.min(200, brush.radius * Math.pow(1.12, -r))); brushSized.accept(brush.radius); repaint(); return; }
            double[] at = under(e.getX(), e.getY());
            synchronized (cam) {
                double k = Math.pow(1.11, Math.max(-6, Math.min(6, r))), was = cam.distance;
                cam.zoom(k, m.cell * 4, Math.max(m.width, m.height) * m.cell * 3);
                if (at != null && k < 1) {   // go towards what the mouse is on
                    double t = 1 - cam.distance / was;
                    cam.x += (at[0] - cam.x) * t;
                    cam.z += (at[2] - cam.z) * t;
                }
                settleCamera();
            }
            redraw();
        }

        private void aim(MouseEvent e) {
            mouseX = e.getX();
            mouseY = e.getY();
            double[] p = under(mouseX, mouseY);
            TerrainModel m = model;
            if (p == null || m == null) { if (!sculpting) brushAt = null; status.accept(""); repaint(); return; }
            double c = m.col(p[0]), r = m.row(-p[2]);
            brushAt = new double[] { c, r };
            int ci = (int) c, ri = (int) r;
            if (ci >= 0 && ri >= 0 && ci < m.width && ri < m.height) {
                double gx = (m.groundAt(p[0] + m.cell, -p[2]) - m.groundAt(p[0] - m.cell, -p[2])) / (2 * m.cell), gy = (m.groundAt(p[0], -p[2] + m.cell) - m.groundAt(p[0], -p[2] - m.cell)) / (2 * m.cell);
                LandClass lc = m.classAt(ci, ri);
                status.accept(String.format(java.util.Locale.ROOT, "%.1f m high    %.0f° slope    %s    %.0f m %s, %.0f m %s of the middle", m.heightAt(ci, ri), Math.toDegrees(Math.atan(Math.hypot(gx, gy))), Studio.named(lc),
                        Math.abs(p[0]), p[0] < 0 ? "west" : "east", Math.abs(p[2]), p[2] > 0 ? "south" : "north"));
            }
            repaint();
        }

        private void stampAt(MouseEvent e) {
            aim(e);
            double[] at = brushAt;
            if (at == null || model == null) return;
            if (copying != null) { Consumer<double[]> c = copying; copying = null; c.accept(at); return; }
            Stamp s = stamp;
            PictureStamp p = picture;
            double r = stampRadius, h = stampHeight, t = stampTurn;
            later(() -> {
                int[] b = Stamp.bounds(model, at[0], at[1], r);
                history.begin(p == null ? s.title : p.name);
                history.touch(b[0], b[1], b[2], b[3]);
                if (p != null) p.put(model, at[0], at[1], r, h, t); else s.put(model, at[0], at[1], r, h, t, System.nanoTime() & 0xfffff);
                history.end();
                settle();
                told();
            });
        }

        private void fillAt(MouseEvent e) {
            double[] p = under(e.getX(), e.getY());
            TerrainModel m = model;
            if (p == null) return;
            int c = (int) m.col(p[0]), r = (int) m.row(-p[2]);
            if (c < 0 || r < 0 || c >= m.width || r >= m.height) return;
            double level = m.heightAt(c, r) + waterRise;
            change("Water", x -> {
                int n = Brush.flood(x, c, r, level);
                SwingUtilities.invokeLater(() -> status.accept(n == 0 ? "Nothing to fill there" : String.format(java.util.Locale.ROOT, "Filled %.1f hectares with water, %.1f m above sea level", n * x.cell * x.cell / 10000, level)));
            });
        }
    }

    /** Keeps the point you turn around on the land. */
    private void settleCamera() {
        TerrainModel m = model;
        double hw = m.width * m.cell / 2, hh = m.height * m.cell / 2;
        cam.x = Math.max(-hw, Math.min(hw, cam.x));
        cam.z = Math.max(-hh, Math.min(hh, cam.z));
        double want = m.groundAt(cam.x, -cam.z) * scene.stretch;
        cam.y += (want - cam.y) * 0.25;
        // Never under the ground.
        for (int i = 0; i < 40; i++) {
            double[] p = cam.position();
            if (Math.abs(p[0]) > hw || Math.abs(p[2]) > hh || p[1] > m.groundAt(p[0], -p[2]) * scene.stretch + Math.max(2, cam.distance * 0.03)) break;
            cam.pitch = Math.min(89.5, cam.pitch + 1);
        }
    }

    /** Keyboard flying: parts of the distance sideways and ahead, and a turn in degrees. */
    void fly(double right, double ahead, double turn, double zoom) {
        if (model == null) return;
        synchronized (cam) {
            cam.slide(right, ahead);
            cam.orbit(turn, 0);
            if (zoom != 1) cam.zoom(zoom, model.cell * 4, scene.size() * 3);
            settleCamera();
        }
        redraw();
    }

    private double[] under(int x, int y) { Renderer.Frame f = shown; return f == null ? null : f.world(x / (double) getWidth(), y / (double) getHeight()); }

    // ------------------------------------------------------------ drawing over the picture

    private java.awt.Rectangle stopBox;

    private java.awt.Rectangle compass() { int s = Theme.px(46); return new java.awt.Rectangle(getWidth() - s - Theme.px(14), Theme.px(14), s, s); }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.smooth(g0);
        double scale = Math.max(1, Math.min(3, g.getTransform().getScaleX()));
        if (scale != deviceScale) { deviceScale = scale; redraw(); }
        Renderer.Frame f = shown;
        if (f == null) { g.setColor(new Color(Theme.skyTop)); g.fillRect(0, 0, getWidth(), getHeight()); }
        else {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(f.image, 0, 0, getWidth(), getHeight(), null);
            drawRoute(g, f);
            ring(g, f);
            drawCompass(g);
        }
        if (busy != null) drawBusy(g);
        g.dispose();
    }

    private void ring(Graphics2D g, Renderer.Frame f) {
        double[] at = brushAt;
        TerrainModel m = model;
        if (at == null || m == null || tool == null && !waterTool && !stampTool && !routeTool || busy != null) return;
        double st = scene.stretch;
        int rings = waterTool || stampTool || routeTool ? 1 : 2;
        for (int k = 0; k < rings; k++) {
            double r = (waterTool ? Math.max(1, m.width * 0.006) : stampTool ? stampRadius : routeTool ? Math.max(0.5, routeMetres / 2 / m.cell) : brush.radius * (k == 0 ? 1 : 1 - brush.softness * 0.7)) * m.cell, cx = m.x(0) + (at[0] - 0.5) * m.cell, cz = -(m.y(0) - (at[1] - 0.5) * m.cell);
            if (k == 1 && brush.softness < 0.08) break;
            Path2D p = new Path2D.Double();
            boolean pen = false;
            for (int i = 0; i <= 72; i++) {
                double a = i * Math.PI / 36, x = cx + Math.cos(a) * r, z = cz + Math.sin(a) * r;
                double[] s = f.screen(x, m.groundAt(x, -z) * st + m.cell * 0.05, z);
                if (s == null) { pen = false; continue; }
                if (pen) p.lineTo(s[0] * getWidth(), s[1] * getHeight()); else p.moveTo(s[0] * getWidth(), s[1] * getHeight());
                pen = true;
            }
            g.setStroke(new BasicStroke(Theme.px(k == 0 ? 3.4 : 2.4), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(20, 8, 14, k == 0 ? 120 : 60));
            g.draw(p);
            g.setStroke(new BasicStroke(Theme.px(k == 0 ? 1.8 : 1), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(255, 240, 243, k == 0 ? 245 : 130));
            g.draw(p);
        }
    }

    /** The route so far, and on to the mouse. */
    private void drawRoute(Graphics2D g, Renderer.Frame f) {
        TerrainModel m = model;
        if (!routeTool || routePoints.isEmpty() || m == null) return;
        int n = routePoints.size() + (brushAt == null ? 0 : 1);
        double[] p = new double[n * 2];
        for (int i = 0; i < n; i++) { double[] q = i < routePoints.size() ? routePoints.get(i) : brushAt; p[i * 2] = q[0]; p[i * 2 + 1] = q[1]; }
        double[] c = Route.curve(p);
        Path2D line = new Path2D.Double();
        boolean pen = false;
        for (int i = 0; i < c.length; i += 2) {
            double[] s = onScreen(f, m, c[i], c[i + 1]);
            if (s == null) { pen = false; continue; }
            if (pen) line.lineTo(s[0], s[1]); else line.moveTo(s[0], s[1]);
            pen = true;
        }
        g.setStroke(new BasicStroke(Theme.px(5), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(20, 8, 14, 130));
        g.draw(line);
        g.setStroke(new BasicStroke(Theme.px(2.6), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(route == Route.RIVER ? new Color(0x9fd4ee) : new Color(0xfff0f3));
        g.draw(line);
        for (double[] q : routePoints) {
            double[] s = onScreen(f, m, q[0], q[1]);
            if (s == null) continue;
            int r = Theme.px(5);
            g.setColor(new Color(20, 8, 14, 160));
            g.fillOval((int) s[0] - r - 1, (int) s[1] - r - 1, r * 2 + 2, r * 2 + 2);
            g.setColor(Theme.go);
            g.fillOval((int) s[0] - r + 1, (int) s[1] - r + 1, r * 2 - 2, r * 2 - 2);
        }
    }

    private double[] onScreen(Renderer.Frame f, TerrainModel m, double c, double r) {
        double x = m.x(0) + (c - 0.5) * m.cell, y = m.y(0) - (r - 0.5) * m.cell;
        double[] s = f.screen(x, m.groundAt(x, y) * scene.stretch + m.cell * 0.1, -y);
        return s == null ? null : new double[] { s[0] * getWidth(), s[1] * getHeight() };
    }

    /** Lays what's been drawn. */
    void finishRoute() {
        if (routePoints.size() < 2) { status.accept("Click at least two places first"); return; }
        double[] p = new double[routePoints.size() * 2];
        for (int i = 0; i < routePoints.size(); i++) { p[i * 2] = routePoints.get(i)[0]; p[i * 2 + 1] = routePoints.get(i)[1]; }
        routePoints.clear();
        Route r = route;
        double wide = routeMetres;
        later(() -> {
            int[] b = r.bounds(model, p, wide);
            history.begin(r.title);
            history.touch(b[0], b[1], b[2], b[3]);
            r.lay(model, p, wide);
            history.end();
            settle();
            told();
        });
    }

    private void drawCompass(Graphics2D g) {
        java.awt.Rectangle r = compass();
        double a = Math.toRadians(cam.yaw), cx = r.getCenterX(), cy = r.getCenterY(), n = r.width * 0.30;
        g.setColor(Theme.clear(Theme.page, 165));
        g.fillOval(r.x, r.y, r.width, r.height);
        double sx = Math.sin(a), sy = -Math.cos(a);
        for (int k = 0; k < 2; k++) {
            double d = k == 0 ? 1 : -1;
            Path2D p = new Path2D.Double();
            p.moveTo(cx + sx * n * d, cy + sy * n * d);
            p.lineTo(cx - sy * n * 0.34, cy + sx * n * 0.34);
            p.lineTo(cx + sy * n * 0.34, cy - sx * n * 0.34);
            p.closePath();
            g.setColor(k == 0 ? Theme.go : Theme.dim);
            g.fill(p);
        }
        g.setFont(Theme.bold.deriveFont((float) Theme.px(11)));
        FontMetrics f = g.getFontMetrics();
        g.setColor(Theme.bright);
        double out = r.width * 0.405;
        g.drawString("N", (float) (cx + sx * out - f.stringWidth("N") / 2.0), (float) (cy + sy * out + f.getAscent() * 0.38));
    }

    private void drawBusy(Graphics2D g) {
        int w = Theme.px(380), h = Theme.px(cancel == null ? 84 : 126), x = (getWidth() - w) / 2, y = (getHeight() - h) / 2;
        g.setColor(Theme.clear(Theme.page, 130));
        g.fillRect(0, 0, getWidth(), getHeight());
        g.setColor(Theme.panel);
        g.fillRoundRect(x, y, w, h, Theme.px(14), Theme.px(14));
        g.setFont(Theme.able(Theme.bold, busy));
        g.setColor(Theme.bright);
        g.setClip(x, y, w - Theme.px(18), h);
        g.drawString(busy, x + Theme.px(22), y + Theme.px(34));
        g.setClip(null);
        int bw = w - Theme.px(44);
        g.setColor(Theme.line);
        g.fillRoundRect(x + Theme.px(22), y + Theme.px(52), bw, Theme.px(6), Theme.px(6), Theme.px(6));
        g.setColor(Theme.go);
        if (busyPart >= 0) g.fillRoundRect(x + Theme.px(22), y + Theme.px(52), (int) (bw * Math.min(1, busyPart)), Theme.px(6), Theme.px(6), Theme.px(6));
        else {
            double t = (System.currentTimeMillis() % 1600) / 1600.0;
            g.fillRoundRect(x + Theme.px(22) + (int) (bw * 0.75 * (0.5 - 0.5 * Math.cos(t * 2 * Math.PI))), y + Theme.px(52), bw / 4, Theme.px(6), Theme.px(6), Theme.px(6));
            repaint(50);
        }
        if (cancel != null) {
            stopBox = new java.awt.Rectangle(x + w - Theme.px(22) - Theme.px(84), y + Theme.px(76), Theme.px(84), Theme.px(34));
            g.setColor(Theme.raise);
            g.fillRoundRect(stopBox.x, stopBox.y, stopBox.width, stopBox.height, Theme.px(9), Theme.px(9));
            g.setFont(Theme.body);
            g.setColor(Theme.ink);
            g.drawString("Cancel", stopBox.x + (stopBox.width - g.getFontMetrics().stringWidth("Cancel")) / 2, stopBox.y + Theme.px(22));
        } else stopBox = null;
    }
}
