// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.prefs.Preferences;
import javax.imageio.ImageIO;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;
import xyz.etworks.rbiterrain.BlockPlan;
import xyz.etworks.rbiterrain.Brush;
import xyz.etworks.rbiterrain.Erosion;
import xyz.etworks.rbiterrain.Exports;
import xyz.etworks.rbiterrain.Generator;
import xyz.etworks.rbiterrain.GeoBox;
import xyz.etworks.rbiterrain.GodotProject;
import xyz.etworks.rbiterrain.Heightmaps;
import xyz.etworks.rbiterrain.Http;
import xyz.etworks.rbiterrain.LandClass;
import xyz.etworks.rbiterrain.Meshes;
import xyz.etworks.rbiterrain.Names;
import xyz.etworks.rbiterrain.MinecraftWorld;
import xyz.etworks.rbiterrain.PackageReader;
import xyz.etworks.rbiterrain.PictureStamp;
import xyz.etworks.rbiterrain.Route;
import xyz.etworks.rbiterrain.Stamp;
import xyz.etworks.rbiterrain.TerrainBuilder;
import xyz.etworks.rbiterrain.RobloxModel;
import xyz.etworks.rbiterrain.TerrainModel;
import xyz.etworks.rbiterrain.WebPage;

/** The window: tools down the left, the land in the middle, and what the tool does on the right. */
final class Studio {
    final JFrame frame = new JFrame("RBI Terrain");
    final Viewport view = new Viewport();
    private final Preferences prefs = Preferences.userRoot().node("xyz/etworks/rbiterrain");
    private final JPanel toolOptions = Ui.stack(12);
    private final Status status = new Status();
    private final Ui.Words facts = Ui.quiet("");
    private Ui.Button undo, redo;
    private Title title;
    private Ui.Choice look;
    private Ui.Button[] tools;
    private int chosen;
    private Path file;
    private boolean changed;
    private final Recovery recovery = new Recovery(home().resolve("recovered"));
    private double hour = 9.5, stretch = 1;
    private boolean trees = true, buildings = true, contours;

    static String named(LandClass c) {
        switch (c) {
            case HEATH: return "Heather";
            case FARMLAND: return "Fields";
            case RESIDENTIAL: return "Town";
            case INDUSTRIAL: return "Industry";
            case WOOD: return "Woods";
            case RAIL: return "Railway";
            default: { String n = c.name().toLowerCase(Locale.ROOT); return Character.toUpperCase(n.charAt(0)) + n.substring(1); }
        }
    }

    static Path home() {
        Path p = Paths.get(System.getProperty("user.home"), ".rbi-terrain");
        try { Files.createDirectories(p.resolve("games")); } catch (IOException e) { return p; }
        return p;
    }

    static Path cache() { return Paths.get(System.getProperty("user.home"), ".cache", "rbi-terrain"); }

    Studio() {
        Theme.use(prefs.getBoolean("light", false));
        view.brush.radius = 22;
        build();
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() { @Override public void windowClosing(WindowEvent e) { if (mayLose("close")) { recovery.done(); System.exit(0); } } });
        try { frame.setIconImage(ImageIO.read(Studio.class.getResource("/img/icon.png"))); } catch (IOException | IllegalArgumentException e) { /* the window does without */ }
        Dimension s = Toolkit.getDefaultToolkit().getScreenSize();
        frame.setSize(Math.min(s.width - 40, Theme.px(1360)), Math.min(s.height - 70, Theme.px(860)));
        frame.setMinimumSize(new Dimension(Math.min(s.width, Theme.px(820)), Math.min(s.height, Theme.px(520))));
        frame.setLocationRelativeTo(null);
        new java.awt.dnd.DropTarget(frame, new java.awt.dnd.DropTargetAdapter() {
            @Override public void drop(java.awt.dnd.DropTargetDropEvent e) {
                try {
                    e.acceptDrop(java.awt.dnd.DnDConstants.ACTION_COPY);
                    List<?> l = (List<?>) e.getTransferable().getTransferData(java.awt.datatransfer.DataFlavor.javaFileListFlavor);
                    if (!l.isEmpty() && mayLose("open that")) open(((File) l.get(0)).toPath());
                } catch (java.awt.datatransfer.UnsupportedFlavorException | IOException x) { status.say("That can't be opened here"); }
            }
        });
        keys();
        javax.swing.Timer t = new javax.swing.Timer(60_000, e -> { if (changed && view.busy == null) view.still(m -> { if (!view.stroking()) recovery.keep(m); }); });
        t.start();
    }

    /** Offers back land from a time the app, or the computer, stopped without warning. True if it was taken. */
    boolean recover() {
        Path p = recovery.left();
        if (p == null) return false;
        int a = Ui.ask(frame, "Bring back your last land?", "RBI Terrain stopped before its changes were saved. It kept a copy from up to a minute before.", "Delete it", "Bring it back");
        if (a < 0) return false;   // asks again next time
        try {
            if (a == 1) { start(PackageReader.read(p), null, true); status.say("Brought back. Save it to keep it"); }
            recovery.forget(p);
            return a == 1;
        } catch (IOException e) {
            Ui.tell(frame, "It couldn't be brought back", e.getMessage() + ". The copy is still in " + p + ".");
            return false;
        }
    }

    // ------------------------------------------------------------ putting the window together

    private void build() {
        JPanel all = new JPanel(new BorderLayout());
        all.setBackground(Theme.panel);

        title = new Title();
        undo = new Ui.Button("", Icon.UNDO, Ui.Look.QUIET, view::undo).tip("Undo");
        redo = new Ui.Button("", Icon.REDO, Ui.Look.QUIET, view::redo).tip("Redo");
        look = new Ui.Choice(new String[] { "Smooth", "Blocks" }, view.blocks ? 1 : 0, i -> { view.showBlocks(i == 1); status.say(i == 1 && view.coarserBlocks() ? "Blocks are shown bigger than they'll be exported, to keep the view quick" : ""); });
                JPanel left = Ui.row(6, new Ui.Button("New", Icon.NEW, Ui.Look.QUIET, this::newLand), new Ui.Button("Real place", Icon.PLACE, Ui.Look.QUIET, this::realPlace), new Ui.Button("Open", Icon.OPEN, Ui.Look.QUIET, this::openFile), new Ui.Button("Save", Icon.SAVE, Ui.Look.QUIET, () -> save(false)), undo, redo);
        JPanel right = Ui.row(10, look, new Ui.Button("Export", Icon.EXPORT, Ui.Look.MAIN, this::export));
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.add(left, BorderLayout.WEST);
        bar.add(title);
        bar.add(right, BorderLayout.EAST);
        JPanel top = Ui.pad(bar, 9, 10, 9, 14);
        top.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.line), top.getBorder()));
        all.add(top, BorderLayout.NORTH);

        String[] names = { "Look", "Raise", "Lower", "Smooth", "Flatten", "Roughen", "Rain", "Scree", "Terrace", "Paint", "Water", "Stamp", "Route" };
        Icon[] icons = { Icon.LOOK, Icon.RAISE, Icon.LOWER, Icon.SMOOTH, Icon.FLATTEN, Icon.ROUGHEN, Icon.ERODE, Icon.SCREE, Icon.TERRACE, Icon.PAINT, Icon.WATER, Icon.STAMP, Icon.ROUTE };
        tools = new Ui.Button[names.length];
        JPanel rail = Ui.stack(3);
        for (int i = 0; i < names.length; i++) {
            int k = i;
            tools[i] = new Ui.Button(names[i], icons[i], Ui.Look.TOOL, () -> use(k));
            tools[i].tip(i == 0 ? "Look around (Esc)" : about(i) + " (" + (i == 11 ? "T" : i == 12 ? "P" : "" + i % 10) + ")");
            rail.add(tools[i]);
        }
        JPanel railPad = Ui.pad(rail, 8, 7, 8, 7);
        JPanel railBox = new JPanel(new BorderLayout());
        railBox.setOpaque(false);
        railBox.add(Ui.scroll(railPad));
        railBox.setPreferredSize(new Dimension(Theme.px(84), 0));
        all.add(railBox, BorderLayout.WEST);

        Ui.Slider time = new Ui.Slider("Time of day", 5, 21, hour, false, v -> String.format(Locale.ROOT, "%d:%02d", (int) v, (int) (v * 60) % 60 / 5 * 5), v -> { hour = v; view.set(s -> s.hour = v, true); });
        Ui.Slider tall = new Ui.Slider("Show height", 1, 4, stretch, false, v -> v < 1.05 ? "True to life" : String.format(Locale.ROOT, "%.1f times", v), v -> { stretch = v < 1.05 ? 1 : v; view.set(s -> s.stretch = stretch, true); });
        JPanel looks = Ui.stack(8, Ui.heading("View"), time, tall, new Ui.Check("Trees", trees, v -> { trees = v; view.set(s -> s.trees = v, false); view.showBlocks(view.blocks); }),
                new Ui.Check("Buildings", buildings, v -> { buildings = v; view.set(s -> s.buildings = v, false); view.showBlocks(view.blocks); }), new Ui.Check("Contour lines", contours, v -> { contours = v; view.set(s -> s.contours = v, false); }),
                Ui.row(6, new Ui.Button("See it all", Icon.HOME, Ui.Look.PLAIN, view::home), new Ui.Button(Theme.light ? "Dark" : "Light", Icon.SUN, Ui.Look.PLAIN, this::flip), new Ui.Button("", Icon.HELP, Ui.Look.PLAIN, this::help).tip("Help")));
        JPanel whole = Ui.stack(8, Ui.heading("The whole land"), facts,
                new Ui.Button("Let it rain", Icon.ERODE, Ui.Look.ROW, () -> view.change("Rain", m -> Erosion.rain(m.heights, m.width, m.height, m.cell, m.classes, (int) Math.min(900_000, m.width * (double) m.height * 0.2), 0.6, 0, 0, 0, System.nanoTime(), p -> busy("Raining", p), () -> false))).note("Wash gullies into every slope"),
                new Ui.Button("Recolour the ground", Icon.PAINT, Ui.Look.ROW, () -> view.change("Recolour", m -> Generator.paint(m, style(m), m.max() - m.min(), 7))).note("By its height and slope"));
        JPanel side = Ui.stack(26, toolOptions, looks, whole);
        JPanel sideBox = new JPanel(new BorderLayout());
        sideBox.setOpaque(false);
        sideBox.add(Ui.scroll(Ui.pad(side, 18, 18, 20, 18)));
        sideBox.setPreferredSize(new Dimension(Theme.px(296), 0));
        all.add(sideBox, BorderLayout.EAST);

        all.add(view);
        all.add(status, BorderLayout.SOUTH);
        frame.setContentPane(all);
        view.status = status::hover;
        view.changed = () -> { changed = view.canUndo() || changed; refresh(); };
        view.brushSized = r -> fillTool();
        use(chosen);
        refresh();
        frame.revalidate();
        frame.repaint();
        SwingUtilities.invokeLater(view::requestFocusInWindow);
    }

    private static Generator.Style style(TerrainModel m) {
        for (Generator.Style s : Generator.Style.values()) if (s.title.equals(m.name)) return s;
        double tall = m.max() - m.min();
        return tall < 250 ? Generator.Style.HILLS : m.max() > 2200 ? Generator.Style.MOUNTAINS : Generator.Style.HIGHLANDS;
    }

    private String about(int k) { return k == 12 ? "Lay a road, a path or a river" : k == 11 ? "Put down a whole mountain, crater or glen" : k == 10 ? "Fill a hollow with water" : Brush.Tool.values()[k - 1].about; }

    private void use(int k) {
        chosen = k;
        for (int i = 0; i < tools.length; i++) tools[i].on(i == k);
        view.tool = k >= 1 && k <= 9 ? Brush.Tool.values()[k - 1] : null;
        view.waterTool = k == 10;
        view.stampTool = k == 11;
        view.routeTool = k == 12;
        view.routePoints.clear();
        view.copying = null;
        fillTool();
        view.repaint();
    }

    private static String metres(double v) { return String.format(Locale.ROOT, v < 10 ? "%.1f m" : v < 1000 ? "%.0f m" : "%.1f km", v < 1000 ? v : v / 1000); }

    private void fillTool() {
        toolOptions.removeAll();
        TerrainModel m = view.model;
        double cell = m == null ? 4 : m.cell;
        Brush.Stroke b = view.brush;
        if (chosen == 0) {
            toolOptions.add(Ui.heading("Look around"));
            toolOptions.add(Ui.quiet("Drag to turn. Scroll to come closer. Hold Shift and drag to slide, or use W A S D.\n\nWith a tool in hand, the right mouse button turns the view."));
        } else if (chosen == 12) {
            toolOptions.add(Ui.heading("Route"));
            toolOptions.add(Ui.quiet("Click along the way it should go, then press Enter or double-click to lay it. Backspace takes back the last point."));
            JPanel kinds = Ui.stack(3);
            Ui.Button[] rows = new Ui.Button[Route.values().length];
            for (Route k : Route.values()) {
                rows[k.ordinal()] = new Ui.Button(k.title, null, Ui.Look.ROW, () -> { view.route = k; view.routeMetres = k == Route.ROAD ? 12 : k == Route.PATH ? 4 : 18; fillTool(); view.repaint(); }).note(k.about);
                rows[k.ordinal()].on(k == view.route);
                kinds.add(rows[k.ordinal()]);
            }
            toolOptions.add(kinds);
            toolOptions.add(new Ui.Slider("Width", 1, 120, view.routeMetres, true, Studio::metres, v -> { view.routeMetres = v; view.repaint(); }));
            toolOptions.add(Ui.row(8, new Ui.Button("Lay it", null, Ui.Look.MAIN, view::finishRoute), new Ui.Button("Start again", null, Ui.Look.PLAIN, () -> { view.routePoints.clear(); view.repaint(); })));
        } else if (chosen == 11) {
            toolOptions.add(Ui.heading("Stamp"));
            toolOptions.add(Ui.quiet("Click to put down a whole landform. Every one comes out a little different."));
            JPanel kinds = Ui.stack(3);
            if (pictures == null) pictures = PictureStamp.all(stamps());
            for (Stamp k : Stamp.values()) {
                Ui.Button b1 = new Ui.Button(k.title, null, Ui.Look.ROW, () -> { view.stamp = k; view.picture = null; fillTool(); }).tip(k.about);
                b1.on(view.picture == null && k == view.stamp);
                kinds.add(b1);
            }
            for (PictureStamp p : pictures) {
                Ui.Button b1 = new Ui.Button(p.name, Icon.PICTURE, Ui.Look.ROW, () -> { view.picture = p; fillTool(); });
                b1.on(view.picture == p);
                kinds.add(b1);
            }
            toolOptions.add(kinds);
            double most = m == null ? 400 : Math.max(20, Math.max(m.width, m.height) * 0.6);
            toolOptions.add(new Ui.Slider("Size", 5, most, Math.min(most, view.stampRadius), true, v -> metres(v * 2 * cell) + " across", v -> { view.stampRadius = v; view.repaint(); }));
            toolOptions.add(new Ui.Slider("Height", 2, 2000, view.stampHeight, true, Studio::metres, v -> view.stampHeight = v));
            toolOptions.add(new Ui.Slider("Turn", 0, 180, view.stampTurn, false, v -> String.format(Locale.ROOT, "%.0f°", v), v -> view.stampTurn = v));
            toolOptions.add(new Ui.Button("Copy one from the land", null, Ui.Look.PLAIN, () -> {
                status.say("Put the circle round a hill and click to copy it");
                view.copying = this::copyStamp;
            }).tip("Makes a stamp of your own, to use here or share"));
        } else if (chosen == 10) {
            toolOptions.add(Ui.heading("Water"));
            toolOptions.add(Ui.quiet("Click in a hollow to fill it. The water rises above where you click by this much."));
            toolOptions.add(new Ui.Slider("Water depth", 0.2, 150, view.waterRise, true, Studio::metres, v -> view.waterRise = v));
        } else {
            Brush.Tool t = Brush.Tool.values()[chosen - 1];
            toolOptions.add(Ui.heading(t.title));
            toolOptions.add(Ui.quiet(t.about + "."));
            toolOptions.add(new Ui.Slider("Size", 1.5, 200, b.radius, true, v -> metres(v * 2 * cell) + " across", v -> { b.radius = v; view.repaint(); }));
            if (t != Brush.Tool.PAINT) toolOptions.add(new Ui.Slider("Strength", 0.02, 1, b.strength, false, v -> Math.round(v * 100) + "%", v -> b.strength = v));
            if (t != Brush.Tool.ERODE && t != Brush.Tool.SCREE) toolOptions.add(new Ui.Slider("Soft edge", 0, 1, b.softness, false, v -> Math.round(v * 100) + "%", v -> { b.softness = v; view.repaint(); }));
            if (t == Brush.Tool.TERRACE) toolOptions.add(new Ui.Slider("Height of a step", 0.5, 60, b.step, true, Studio::metres, v -> b.step = v));
            if (t == Brush.Tool.PAINT) toolOptions.add(new Swatches());
        }
        toolOptions.revalidate();
        toolOptions.repaint();
    }

    private final class Swatches extends Ui.Part {
        private final LandClass[] kinds = { LandClass.GRASS, LandClass.WOOD, LandClass.HEATH, LandClass.ROCK, LandClass.SAND, LandClass.SNOW, LandClass.WETLAND, LandClass.FARMLAND, LandClass.PARK, LandClass.RESIDENTIAL, LandClass.ROAD, LandClass.PATH };

        Swatches() {
            called("What to paint");
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            setFocusable(true);
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mousePressed(java.awt.event.MouseEvent e) {
                    requestFocusInWindow();
                    int i = e.getY() / Theme.px(36) * 2 + (e.getX() > getWidth() / 2 ? 1 : 0);
                    if (i < kinds.length) { view.brush.paint = kinds[i]; repaint(); }
                }
            });
            addKeyListener(new java.awt.event.KeyAdapter() {
                @Override public void keyPressed(KeyEvent e) {
                    int i = java.util.Arrays.asList(kinds).indexOf(view.brush.paint), k = e.getKeyCode();
                    i += k == KeyEvent.VK_LEFT ? -1 : k == KeyEvent.VK_RIGHT ? 1 : k == KeyEvent.VK_UP ? -2 : k == KeyEvent.VK_DOWN ? 2 : 0;
                    if (i >= 0 && i < kinds.length) { view.brush.paint = kinds[i]; repaint(); }
                }
            });
        }

        @Override public Dimension getPreferredSize() { return new Dimension(Theme.px(240), Theme.px(36) * ((kinds.length + 1) / 2)); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.smooth(g0);
            g.setFont(Theme.body);
            FontMetrics f = g.getFontMetrics();
            for (int i = 0; i < kinds.length; i++) {
                int x = i % 2 * getWidth() / 2, y = i / 2 * Theme.px(36), w = getWidth() / 2 - Theme.px(5), h = Theme.px(32);
                boolean on = view.brush.paint == kinds[i];
                if (on) { g.setColor(Theme.raise); g.fillRoundRect(x, y, w, h, Theme.px(9), Theme.px(9)); g.setColor(Theme.go); g.setStroke(new java.awt.BasicStroke(Theme.px(1.5))); g.drawRoundRect(x, y, w, h, Theme.px(9), Theme.px(9)); }
                g.setColor(new java.awt.Color(kinds[i].natural()));
                g.fillRoundRect(x + Theme.px(7), y + Theme.px(7), Theme.px(18), Theme.px(18), Theme.px(6), Theme.px(6));
                g.setColor(on ? Theme.bright : Theme.ink);
                g.drawString(named(kinds[i]), x + Theme.px(33), y + (h + f.getAscent() - f.getDescent()) / 2);
            }
            g.dispose();
        }
    }

    /** The land's name in the middle of the top bar. Click to change it. */
    private final class Title extends Ui.Part {
        Title() {
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.TEXT_CURSOR));
            setToolTipText("Click to rename");
            addMouseListener(new java.awt.event.MouseAdapter() { @Override public void mouseClicked(java.awt.event.MouseEvent e) { rename(); } });
        }

        @Override protected void paintComponent(Graphics g0) {
            TerrainModel m = view.model;
            if (m == null) return;
            Graphics2D g = Ui.smooth(g0);
            String t = m.name + (changed ? " *" : "");
            g.setFont(Theme.able(Theme.title.deriveFont((float) Theme.px(17)), t));
            FontMetrics f = g.getFontMetrics();
            while (t.length() > 2 && f.stringWidth(t) > getWidth() - Theme.px(20)) t = t.substring(0, t.length() - 2) + "…";
            g.setColor(Theme.bright);
            g.drawString(t, (getWidth() - f.stringWidth(t)) / 2, (getHeight() + f.getAscent() - f.getDescent()) / 2);
            g.dispose();
        }
    }

    private void rename() {
        TerrainModel m = view.model;
        if (m == null) return;
        String n = name("Name this land", m.name, "Rename");
        if (n != null) { m.name = n; changed = true; refresh(); }
    }

    /** Asks for a name. Null if nothing was given. */
    private String name(String title, String now, String yes) {
        Ui.Field f = new Ui.Field(now, "Name");
        f.selectAll();
        String[] said = { null };
        javax.swing.JDialog[] d = new javax.swing.JDialog[1];
        Runnable ok = () -> { if (!f.getText().trim().isEmpty()) said[0] = f.getText().trim(); d[0].dispose(); };
        f.addActionListener(e -> ok.run());
        JPanel b = new JPanel(new BorderLayout());
        b.setOpaque(false);
        b.add(Ui.pad(Ui.stack(12, Ui.heading(title), f), 20, 22, 8, 22));
        JPanel row = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 0, 0));
        row.setOpaque(false);
        row.add(new Ui.Button(yes, null, Ui.Look.MAIN, ok));
        b.add(Ui.pad(row, 4, 0, 16, 22), BorderLayout.SOUTH);
        d[0] = Ui.dialog(frame, title, b, 400, 170);
        d[0].setVisible(true);
        return said[0];
    }

    private static final class Status extends Ui.Part {
        private String hover = "", told = "";

        void hover(String t) { hover = t; repaint(); }
        void say(String t) { told = t; called(t); repaint(); }

        @Override public Dimension getPreferredSize() { return new Dimension(100, Theme.px(28)); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.smooth(g0);
            g.setColor(Theme.line);
            g.fillRect(0, 0, getWidth(), 1);
            g.setFont(Theme.able(Theme.body.deriveFont((float) Theme.px(13.5)), told));
            FontMetrics f = g.getFontMetrics();
            int y = (getHeight() + f.getAscent() - f.getDescent()) / 2;
            g.setColor(Theme.dim);
            g.drawString(hover, getWidth() - f.stringWidth(hover) - Theme.px(14), y);
            g.setClip(0, 0, getWidth() - f.stringWidth(hover) - Theme.px(36), getHeight());
            g.setColor(Theme.ink);
            g.drawString(told, Theme.px(14), y);
            g.dispose();
        }
    }

    private void refresh() {
        TerrainModel m = view.model;
        undo.setEnabled(view.canUndo());
        redo.setEnabled(view.canRedo());
        if (m == null) return;
        double w = m.width * m.cell, h = m.height * m.cell;
        facts.say(String.format(Locale.ROOT, "%s × %s, a height every %s.\n%s at its lowest, %s at its highest.%s", metres(w), metres(h), metres(m.cell), metres(m.min()), metres(m.max()), m.buildings.isEmpty() ? "" : String.format(Locale.ROOT, "\n%,d buildings.", m.buildings.size())));
        frame.setTitle(m.name + " - RBI Terrain");
        title.repaint();
    }

    private void flip() {
        prefs.putBoolean("light", !Theme.light);
        Theme.use(!Theme.light);
        build();
        view.redraw();
    }

    // ------------------------------------------------------------ keys

    private void keys() {
        int menu = Toolkit.getDefaultToolkit().getMenuShortcutKeyMask();
        JComponent r = frame.getRootPane();
        bind(r, KeyEvent.VK_N, menu, this::newLand);
        bind(r, KeyEvent.VK_L, menu, this::realPlace);
        bind(r, KeyEvent.VK_O, menu, this::openFile);
        bind(r, KeyEvent.VK_S, menu, () -> save(false));
        bind(r, KeyEvent.VK_S, menu | InputEvent.SHIFT_DOWN_MASK, () -> save(true));
        bind(r, KeyEvent.VK_E, menu, this::export);
        bind(r, KeyEvent.VK_Z, menu, view::undo);
        bind(r, KeyEvent.VK_Z, menu | InputEvent.SHIFT_DOWN_MASK, view::redo);
        bind(r, KeyEvent.VK_Y, menu, view::redo);
        bind(r, KeyEvent.VK_F1, 0, this::help);
        bind(r, KeyEvent.VK_ESCAPE, 0, () -> { if (view.routeTool && !view.routePoints.isEmpty()) { view.routePoints.clear(); view.repaint(); } else use(0); });
        bind(r, KeyEvent.VK_HOME, 0, view::home);
        // Plain letters and numbers, unless somebody's typing in a box.
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (e.getID() != KeyEvent.KEY_PRESSED || e.isControlDown() || e.isMetaDown() || e.isAltDown() || view.busy != null) return false;
            if (!frame.isFocused() || e.getComponent() instanceof javax.swing.text.JTextComponent) return false;
            switch (e.getKeyCode()) {
                case KeyEvent.VK_W: view.fly(0, 0.05, 0, 1); return true;
                case KeyEvent.VK_S: view.fly(0, -0.05, 0, 1); return true;
                case KeyEvent.VK_A: view.fly(-0.05, 0, 0, 1); return true;
                case KeyEvent.VK_D: view.fly(0.05, 0, 0, 1); return true;
                case KeyEvent.VK_Q: view.fly(0, 0, -4, 1); return true;
                case KeyEvent.VK_E: view.fly(0, 0, 4, 1); return true;
                case KeyEvent.VK_R: view.fly(0, 0, 0, 0.9); return true;
                case KeyEvent.VK_F: view.fly(0, 0, 0, 1.11); return true;
                case KeyEvent.VK_T: use(11); return true;
                case KeyEvent.VK_P: use(12); return true;
                case KeyEvent.VK_ENTER:
                    if (!view.routeTool || view.routePoints.isEmpty()) return false;
                    view.finishRoute();
                    return true;
                case KeyEvent.VK_BACK_SPACE:
                    if (!view.routeTool || view.routePoints.isEmpty()) return false;
                    view.routePoints.remove(view.routePoints.size() - 1);
                    view.repaint();
                    return true;
                case KeyEvent.VK_B: look.pick(1 - look.chosen); return true;
                case KeyEvent.VK_OPEN_BRACKET: size(1 / 1.15); return true;
                case KeyEvent.VK_CLOSE_BRACKET: size(1.15); return true;
                default:
            }
            char c = e.getKeyChar();
            if (c >= '0' && c <= '9') { use(c == '0' ? 10 : c - '0'); return true; }
            return false;
        });
    }

    private void size(double k) { if (view.stampTool) view.stampRadius = Math.max(5, view.stampRadius * k); view.brush.radius = Math.max(1.5, Math.min(200, view.brush.radius * k)); fillTool(); view.repaint(); }

    private static void bind(JComponent c, int key, int mods, Runnable r) {
        KeyStroke k = KeyStroke.getKeyStroke(key, mods);
        c.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(k, k.toString());
        c.getActionMap().put(k.toString(), new AbstractAction() { @Override public void actionPerformed(ActionEvent e) { r.run(); } });
    }

    private void help() {
        String k = System.getProperty("os.name", "").startsWith("Mac") ? "Cmd" : "Ctrl";
        Ui.tell(frame, "Keys and mouse", String.join("\n", "Right drag: turn the view. Middle drag, or Shift and right drag: slide.", "Scroll: closer or further. Shift and scroll: brush size.", "W A S D: move. Q E: turn. R F: closer or further. Home: see it all.",
                "1 to 9: the tools in order. 0: water. T: stamp. P: route. Esc: put the tool down.", "[ and ]: brush size. B: smooth or blocks.", k + "+Z: undo. " + k + "+Shift+Z: redo.", k + "+N new, " + k + "+L real place, " + k + "+O open, " + k + "+S save, " + k + "+E export.",
                "", "Your own block looks go in " + home().resolve("games") + "."));
    }

    // ------------------------------------------------------------ long jobs

    private interface Job { void run(AtomicBoolean stop) throws Exception; }

    private void busy(String what, double part) { SwingUtilities.invokeLater(() -> view.work(part >= 1 ? null : what, part)); }

    /** Runs something slow away from the window, with a box saying how it's getting on. */
    private void work(String what, boolean canStop, Job job) {
        if (view.busy != null) return;
        AtomicBoolean stop = new AtomicBoolean();
        Thread t = new Thread(() -> {
            String why = null;
            try { job.run(stop); }
            catch (OutOfMemoryError e) { why = "There isn't enough memory for that. Try a smaller area, or less detail."; }
            catch (Exception e) { if (!stop.get()) { e.printStackTrace(); why = sentence(e); } }
            String w = why;
            SwingUtilities.invokeLater(() -> {
                if (stop.get()) return;   // the box has already gone
                view.cancel = null;
                view.work(null, 0);
                if (w != null) Ui.tell(frame, "That didn't work", w + (w.endsWith(".") ? "" : "."));
            });
        }, "work");
        t.setDaemon(true);
        view.cancel = canStop ? () -> { stop.set(true); t.interrupt(); view.cancel = null; view.work(null, 0); status.say("Stopped"); } : null;
        view.work(what, -1);
        t.start();
    }

    private static String sentence(Exception e) {
        String m = e.getMessage();
        if (m == null || m.trim().isEmpty()) return e.toString();
        if (e instanceof java.nio.file.AccessDeniedException) return "This computer doesn't let RBI Terrain use " + m;
        if (e instanceof java.nio.file.NoSuchFileException) return "There's nothing at " + m;
        return Character.toUpperCase(m.charAt(0)) + m.substring(1);
    }

    private boolean mayLose(String what) {
        if (!changed) return true;
        int a = Ui.ask(frame, "Save your changes first?", "“" + view.model.name + "” has changes that aren't saved.", "Cancel", "Don't save", "Save");
        if (a == 1) return true;
        return a == 2 && save(false);
    }

    void start(TerrainModel m, Path from, boolean isChanged) {
        SwingUtilities.invokeLater(() -> { file = from; changed = isChanged; fillTool(); });
        view.open(m);
        SwingUtilities.invokeLater(() -> view.later(() -> SwingUtilities.invokeLater(() -> { changed = isChanged; refresh(); fillTool(); })));
    }

    void newLand() {
        if (view.busy != null || !mayLose("make a new one")) return;
        NewDialog.Wish w = NewDialog.show(this);
        if (w != null) make(w);
    }

    void make(NewDialog.Wish w) {
        work("Making the land", true, stop -> {
            TerrainModel m = w.make(w.cells, (what, part) -> { if (!stop.get()) SwingUtilities.invokeLater(() -> { if (view.busy != null) view.work(what, part); }); }, stop::get);
            if (!stop.get()) start(m, null, false);
        });
    }

    void openFrom(Path p) { if (view.busy == null && mayLose("open that")) open(p); }

    void realPlace() { realPlace(null); }

    void realPlace(PlaceLink at) {
        if (view.busy != null || !mayLose("get another place")) return;
        PlaceDialog.Wish w = at == null ? PlaceDialog.show(this) : PlaceDialog.show(this, at);
        if (w == null) return;
        work("Getting " + w.name, true, stop -> {
            TerrainModel m = new TerrainBuilder(new Http(cache(), true, 1100)).maxCells(w.cells).osm(w.streets).satellite(true).log(t -> {
                if (stop.get()) throw new IllegalStateException("stopped");
                SwingUtilities.invokeLater(() -> { if (view.busy != null) view.work(tidy(t), -1); });
            }).build(w.name, w.box);
            if (stop.get()) return;
            start(m, null, true);
        });
    }

    private static String tidy(String t) { return t.startsWith("elevation") ? "Heights" + t.substring(9) : t.startsWith("ground cover") ? "Ground cover" : t.startsWith("laser") ? "Laser" + t.substring(5) : t; }

    // ------------------------------------------------------------ files

    private List<PictureStamp> pictures;

    private static Path stamps() { return home().resolve("stamps"); }

    private void copyStamp(double[] at) {
        String n = name("Name this stamp", "My hill", "Keep it");
        if (n == null) { status.say(""); return; }
        Path p = stamps().resolve(safe(n) + ".png");
        for (int i = 2; Files.exists(p); i++) p = stamps().resolve(safe(n) + " " + i + ".png");
        Path to = p;
        double r = view.stampRadius;
        view.still(m -> {
            String said;
            double tall = 0;
            try { tall = PictureStamp.copy(m, at[0], at[1], r, to); said = "Kept. Click to stamp it, or share " + to; }
            catch (IOException e) { said = sentence(e); }
            double t = tall;
            String s = said;
            SwingUtilities.invokeLater(() -> {
                pictures = PictureStamp.all(stamps());
                for (PictureStamp q : pictures) if (t > 0 && to.getFileName().toString().equals(q.name + ".png")) { view.picture = q; view.stampHeight = t; }
                if (view.stampTool) fillTool();
                status.say(s);
            });
        });
    }

    /** The system's own file window. Null if nothing was chosen. */
    private Path choose(boolean saving, String title, String name, String about, String... kinds) {
        JFileChooser c = new JFileChooser(prefs.get("folder", System.getProperty("user.home")));
        c.setDialogTitle(title);
        c.setFileFilter(new FileNameExtensionFilter(about, kinds));
        if (name != null) c.setSelectedFile(new File(c.getCurrentDirectory(), name));
        while (true) {
            if ((saving ? c.showSaveDialog(frame) : c.showOpenDialog(frame)) != JFileChooser.APPROVE_OPTION) return null;
            File f = c.getSelectedFile();
            if (saving && !f.getName().toLowerCase(Locale.ROOT).endsWith("." + kinds[0])) f = new File(f.getParentFile(), f.getName() + "." + kinds[0]);
            if (saving && f.exists() && Ui.ask(frame, "Replace that file?", "“" + f.getName() + "” is already there.", "Cancel", "Replace") != 1) continue;
            prefs.put("folder", f.getParent());
            return f.toPath();
        }
    }

    private Path chooseFolder(String title, String start) {
        JFileChooser c = new JFileChooser(start);
        c.setDialogTitle(title);
        c.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        c.setApproveButtonText("Put it here");
        return c.showDialog(frame, "Put it here") == JFileChooser.APPROVE_OPTION ? c.getSelectedFile().toPath() : null;
    }

    private static String safe(String n) { return Names.file(n, "My land"); }

    void openFile() {
        if (view.busy != null || !mayLose("open another")) return;
        Path p = choose(false, "Open", null, "RBI Terrain files and height pictures", "rbiterrain", "png");
        if (p != null) open(p);
    }

    void open(Path p) {
        if (p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")) { heights(p); return; }
        work("Opening " + p.getFileName(), false, stop -> { TerrainModel m = PackageReader.read(p); start(m, p, false); status.say("Opened " + p.getFileName()); });
    }

    /** A grey picture where white is high, from anywhere. */
    private void heights(Path p) {
        double[] v = { 4, 0, 500 };
        javax.swing.JDialog[] d = new javax.swing.JDialog[1];
        boolean[] yes = { false };
        JPanel b = new JPanel(new BorderLayout());
        b.setOpaque(false);
        b.add(Ui.pad(Ui.stack(12, Ui.heading("Open a height picture"), Ui.quiet("White is the highest ground and black is the lowest. How big is it really?"),
                new Ui.Slider("Size", 0.25, 60, v[0], true, x -> String.format(Locale.ROOT, "%.2f km across", x), x -> v[0] = x),
                new Ui.Slider("Black is at", -500, 3000, v[1], false, x -> String.format(Locale.ROOT, "%.0f m", x), x -> v[1] = Math.round(x)),
                new Ui.Slider("White is higher by", 5, 9000, v[2], true, x -> String.format(Locale.ROOT, "%.0f m", x), x -> v[2] = Math.round(x))), 20, 24, 8, 24));
        JPanel row = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, Theme.px(8), 0));
        row.setOpaque(false);
        row.add(new Ui.Button("Cancel", null, Ui.Look.QUIET, () -> d[0].dispose()));
        row.add(new Ui.Button("Open it", null, Ui.Look.MAIN, () -> { yes[0] = true; d[0].dispose(); }));
        b.add(Ui.pad(row, 4, 0, 16, 16), BorderLayout.SOUTH);
        d[0] = Ui.dialog(frame, "Open a height picture", b, 470, 350);
        d[0].setVisible(true);
        if (yes[0]) work("Opening " + p.getFileName(), false, stop -> start(picture(p, v[0] * 1000, v[1], v[2]), null, true));
    }

    static TerrainModel picture(Path p, double metres, double low, double span) throws IOException {
        BufferedImage img = ImageIO.read(p.toFile());
        if (img == null) throw new IOException("that picture can't be read");
        int step = (int) Math.ceil(Math.max(img.getWidth(), img.getHeight()) / 4096.0), w = img.getWidth() / step, h = img.getHeight() / step;
        if (w < 16 || h < 16) throw new IOException("that picture is too small to be a height map");
        Raster r = img.getRaster();
        boolean grey = r.getNumBands() <= 2 && !(img.getColorModel() instanceof java.awt.image.IndexColorModel);
        double most = grey ? (1L << r.getSampleModel().getSampleSize(0)) - 1 : 255, cell = metres / Math.max(w, h);
        String name = p.getFileName().toString().replaceFirst("\\.[^.]*$", "");
        TerrainModel m = new TerrainModel(name, GeoBox.around(0, 0, w * cell, h * cell), cell, w, h);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                double v;
                if (grey) v = r.getSample(x * step, y * step, 0);
                else { int c = img.getRGB(x * step, y * step); v = ((c >> 16 & 255) + (c >> 8 & 255) + (c & 255)) / 3.0; }
                m.heights[y * w + x] = (float) (low + v / most * span);
            }
        Generator.paint(m, style(m), m.max() - m.min(), 7);
        return m;
    }

    private static void writeSafely(TerrainModel m, Path p) throws IOException {
        if (Files.exists(p)) p = p.toRealPath();   // a link stays a link
        // Not createTempFile: its files can only be read by whoever made them, and the finished one would be too.
        Path tmp = p.toAbsolutePath().resolveSibling("." + Long.toString(System.nanoTime(), 36) + ".part");
        try {
            Exports.writePackage(m, tmp);
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Saves and waits, so a window about to close doesn't go before the file is there. */
    private boolean save(boolean as) {
        TerrainModel m = view.model;
        if (m == null || view.busy != null) return false;
        Path p = file;
        if (p == null || as) p = choose(true, "Save", safe(m.name) + ".rbiterrain", "RBI Terrain files", "rbiterrain");
        if (p == null) return false;
        Path to = p;
        Throwable[] bad = { null };
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        TerrainModel[] copy = { null };
        view.still(x -> { copy[0] = x.copy(); done.countDown(); });
        frame.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR));
        try { done.await(); writeSafely(copy[0], to); }
        catch (InterruptedException e) { return false; }
        catch (IOException | RuntimeException | OutOfMemoryError e) { bad[0] = e; }
        finally { frame.setCursor(null); }
        if (bad[0] != null) { Ui.tell(frame, "It couldn't be saved", bad[0] + ". Your work is still open: try saving somewhere else."); return false; }
        file = to;
        changed = false;
        recovery.clear();
        refresh();
        status.say("Saved " + to.getFileName());
        return true;
    }

    private String minecraft() {
        String h = System.getProperty("user.home"), os = System.getProperty("os.name", ""), app = System.getenv("APPDATA");
        Path p = os.startsWith("Windows") ? Paths.get(app == null ? h : app, ".minecraft", "saves") : os.startsWith("Mac") ? Paths.get(h, "Library", "Application Support", "minecraft", "saves") : Paths.get(h, ".minecraft", "saves");
        String last = prefs.get("saves", "");
        return !last.isEmpty() && Files.isDirectory(Paths.get(last)) ? last : Files.isDirectory(p) ? p.toString() : h;
    }

    void export() {
        TerrainModel now = view.model;
        if (now == null || view.busy != null) return;
        ExportDialog.Wish w = ExportDialog.show(this, now);
        if (w == null) return;
        String n = safe(now.name);
        Path to;
        switch (w.kind) {
            case WORLD: to = chooseFolder("Choose your saves folder", minecraft()); if (to != null) prefs.put("saves", to.toString()); break;
            case GODOT: to = chooseFolder("Choose where to put the project", prefs.get("folder", System.getProperty("user.home"))); break;
            case HEIGHTS: to = chooseFolder("Choose where to put the height maps", prefs.get("folder", System.getProperty("user.home"))); break;
            case SCHEM: to = choose(true, "Export", n.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "-") + ".schem", "Schematics", "schem"); break;
            case UNITY: to = choose(true, "Export", n + ".rbiterrain", "RBI Terrain files", "rbiterrain"); break;
            case GLB: to = choose(true, "Export", n + ".glb", "glTF models", "glb"); break;
            case OBJ: to = choose(true, "Export", n + ".obj", "OBJ models", "obj"); break;
            case WEB: to = choose(true, "Export", n + ".html", "Web pages", "html"); break;
            case ROBLOX: to = choose(true, "Export", n + ".rbxmx", "Roblox models", "rbxmx"); break;
            case STL: to = choose(true, "Export", n + ".stl", "Models for 3D printing", "stl"); break;
            default: to = choose(true, "Export", n + ".png", "Pictures", "png");
        }
        if (to == null) return;
        view.cancel = null;
        work("Exporting", w.kind == ExportDialog.Kind.WORLD || w.kind == ExportDialog.Kind.SCHEM, stop -> {
            String where = export(now.copy(), w, to, stop);
            if (where != null) { status.say(where.replaceAll("\\s*\\n\\s*", " ")); SwingUtilities.invokeLater(() -> Ui.tell(frame, "Done", where)); }
        });
    }

    private String export(TerrainModel m, ExportDialog.Wish w, Path to, AtomicBoolean stop) throws IOException {
        java.util.function.DoubleConsumer p = v -> { if (!stop.get()) SwingUtilities.invokeLater(() -> { if (view.busy != null && !stop.get()) view.work("Building the blocks", v); }); };
        switch (w.kind) {
            case WORLD: {
                ExportDialog.settle(w, m);
                Path d = MinecraftWorld.write(new BlockPlan(m, w.blocks.copy(), w.game), w.game, m.name, to, p, stop::get);
                return d == null ? null : "The world “" + d.getFileName() + "” is ready. Open Minecraft and it's in your list of worlds, if that was your saves folder.";
            }
            case SCHEM:
                ExportDialog.settle(w, m);
                MinecraftWorld.schem(new BlockPlan(m, w.blocks.copy(), w.game), w.game, to, p, stop::get);
                if (stop.get()) return null;
                break;
            case UNITY: writeSafely(m, to); break;
            case GODOT: {
                Path d = to.resolve(safe(m.name) + " Godot");
                for (int i = 2; Files.exists(d); i++) d = to.resolve(safe(m.name) + " Godot " + i);
                GodotProject.write(m, d, w.points);
                return "The project is in the folder “" + d.getFileName() + "”. In Godot choose Import, pick its project.godot, then press play.";
            }
            case HEIGHTS: {
                Path d = to.resolve(safe(m.name) + " height maps");
                for (int i = 2; Files.exists(d); i++) d = to.resolve(safe(m.name) + " height maps " + i);
                Heightmaps.write(m, d, safe(m.name).replace(' ', '-'), w.size);
                return "Saved in the folder “" + d.getFileName() + "”. READ ME.txt has the numbers for each engine.";
            }
            case GLB: Meshes.glb(m, to, w.points); break;
            case OBJ: Meshes.obj(m, to, w.points); break;
            case WEB: WebPage.write(m, to, 768); break;
            case ROBLOX:
                RobloxModel.write(m, to, w.studs);
                return "Saved " + to.getFileName() + ". Drag it into Roblox Studio, then run this in the command bar:\n\n" + RobloxModel.COMMAND;
            case STL: Meshes.stl(m, to, 1200, w.mm, w.base, w.tall); break;
            default: ImageIO.write(view.photo(3840, 2160), "png", to.toFile());
        }
        return "Saved " + to.getFileName() + ".";
    }
}
