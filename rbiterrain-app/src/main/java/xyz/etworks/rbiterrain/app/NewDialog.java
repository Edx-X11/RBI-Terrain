// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import xyz.etworks.rbiterrain.Generator;
import xyz.etworks.rbiterrain.TerrainModel;

/** Makes up a landscape, with a little 3D picture of what you'll get. */
final class NewDialog {
    static final class Wish {
        Generator.Style style = Generator.Style.HIGHLANDS;
        double km = 4, relief = 500, rain = 0.5;
        int cells = 1024;
        long seed = new Random().nextInt(1_000_000);

        TerrainModel make(int c, java.util.function.BiConsumer<String, Double> p, java.util.function.BooleanSupplier stop) { return Generator.make(style, c, km * 1000, relief, rain, seed, p, stop); }
    }

    private final Wish w = new Wish();
    private final Picture picture = new Picture();
    private Wish answer;
    private final AtomicInteger turn = new AtomicInteger();

    static Wish show(Studio s) { return new NewDialog().open(s); }

    private Wish open(Studio s) {
        JDialog[] d = new JDialog[1];
        Ui.Button[] styles = new Ui.Button[Generator.Style.values().length];
        JPanel list = Ui.stack(4);
        boolean[] own = { false };   // whether somebody has set the height themselves
        Ui.Slider relief = new Ui.Slider("Height, lowest to highest", 20, 3000, w.relief, true, v -> String.format(Locale.ROOT, "%.0f m", v), v -> { w.relief = v; own[0] = true; draw(); });
        for (int i = 0; i < styles.length; i++) {
            Generator.Style st = Generator.Style.values()[i];
            styles[i] = new Ui.Button(st.title, null, Ui.Look.ROW, () -> {
                w.style = st;
                for (Ui.Button b : styles) b.on(b.getText().equals(st.title));
                own[0] = false;
                relief.show(w.relief = natural());
                draw();
            }).note(st.about);
            styles[i].on(st == w.style);
            list.add(styles[i]);
        }
        Ui.Field seed = new Ui.Field("" + w.seed, "Any number or word");
        seed.addActionListener(e -> { w.seed = seed(seed.getText()); draw(); });
        seed.addFocusListener(new java.awt.event.FocusAdapter() { @Override public void focusLost(java.awt.event.FocusEvent e) { w.seed = seed(seed.getText()); draw(); } });
        Ui.Button dice = new Ui.Button("", Icon.DICE, Ui.Look.PLAIN, () -> { w.seed = new Random().nextInt(1_000_000); seed.setText("" + w.seed); draw(); }).tip("Another one");
        JPanel seedRow = new JPanel(new BorderLayout(Theme.px(8), 0));
        seedRow.setOpaque(false);
        seedRow.add(seed);
        seedRow.add(dice, BorderLayout.EAST);
        int[] sizes = { 512, 1024, 2048 };
        JPanel right = Ui.stack(12, picture,
                new Ui.Slider("Size", 0.25, 40, w.km, true, v -> String.format(Locale.ROOT, v < 10 ? "%.2f km across" : "%.0f km across", v), v -> { w.km = v; if (!own[0]) relief.show(w.relief = natural()); draw(); }), relief,
                new Ui.Slider("Weathering", 0, 1, w.rain, false, v -> v < 0.03 ? "None" : Math.round(v * 100) + "%", v -> { w.rain = v; draw(); }),
                Ui.stack(5, Ui.words("Detail"), new Ui.Choice(new String[] { "Quick", "Good", "Finest" }, 1, i -> w.cells = sizes[i])),
                Ui.stack(5, Ui.words("Seed"), seedRow));
        Ui.Button make = new Ui.Button("Make this land", null, Ui.Look.MAIN, () -> { w.seed = seed(seed.getText()); answer = w; d[0].dispose(); });
        JPanel foot = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, Theme.px(8), 0));
        foot.setOpaque(false);
        foot.add(new Ui.Button("Cancel", null, Ui.Look.QUIET, () -> d[0].dispose()));
        foot.add(make);
        JPanel all = new JPanel(new BorderLayout());
        all.setOpaque(false);
        JPanel left = Ui.pad(Ui.stack(12, Ui.heading("New land"), list), 20, 20, 10, 10);
        left.setPreferredSize(new Dimension(Theme.px(310), 0));
        all.add(left, BorderLayout.WEST);
        all.add(Ui.scroll(Ui.pad(right, 22, 14, 10, 24)));
        JPanel bottom = Ui.pad(foot, 10, 10, 16, 16);
        all.add(bottom, BorderLayout.SOUTH);
        d[0] = Ui.dialog(s.frame, "New land", all, 860, 660);
        d[0].getRootPane().setDefaultButton(null);
        draw();
        d[0].setVisible(true);
        turn.incrementAndGet();
        return answer;
    }

    /** A height that looks right for the size. */
    private double natural() {
        double k = w.style == Generator.Style.HILLS ? 38 : w.style == Generator.Style.MOUNTAINS ? 175 : w.style == Generator.Style.DESERT ? 50 : w.style == Generator.Style.ISLANDS ? 105 : 120;
        return Math.max(20, Math.min(3000, Math.round(w.km * k / 10) * 10));
    }

    private static long seed(String t) {
        try { return Long.parseLong(t.trim()); } catch (NumberFormatException e) { return t.trim().hashCode(); }
    }

    private void draw() {
        int mine = turn.incrementAndGet();
        Thread t = new Thread(() -> {
            try { Thread.sleep(90); } catch (InterruptedException e) { return; }
            if (turn.get() != mine) return;
            TerrainModel m = w.make(256, (a, b) -> {}, () -> turn.get() != mine);
            if (turn.get() != mine) return;
            Scene s = new Scene(m);
            s.trees = false;
            Camera c = new Camera();
            c.distance = s.size() * 1.25;
            c.pitch = 36;
            c.y = m.min() + (m.max() - m.min()) * 0.25;
            Renderer r = new Renderer();
            r.skyTop = Theme.skyTop;
            r.skyLow = Theme.skyLow;
            Renderer.Frame f = new Renderer.Frame(980, 480);
            r.draw(s, c, f, 3, () -> turn.get() != mine);
            if (turn.get() == mine) SwingUtilities.invokeLater(() -> { picture.image = f.image; picture.repaint(); });
        }, "little picture");
        t.setDaemon(true);
        t.start();
    }

    private static final class Picture extends JComponent {
        java.awt.image.BufferedImage image;

        Picture() { setBorder(BorderFactory.createEmptyBorder()); }

        @Override public Dimension getPreferredSize() { return new Dimension(Theme.px(490), Theme.px(240)); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.smooth(g0);
            g.setClip(new java.awt.geom.RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), Theme.px(12), Theme.px(12)));
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setColor(new java.awt.Color(Theme.skyTop));
            g.fillRect(0, 0, getWidth(), getHeight());
            if (image != null) {
                double k = Math.max(getWidth() / (double) image.getWidth(), getHeight() / (double) image.getHeight());
                int iw = (int) (image.getWidth() * k), ih = (int) (image.getHeight() * k);
                g.drawImage(image, (getWidth() - iw) / 2, (getHeight() - ih) / 2, iw, ih, null);
            }
            g.dispose();
        }
    }
}
