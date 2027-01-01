// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.IntConsumer;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.plaf.basic.BasicScrollBarUI;

/** The app's own buttons, sliders and so on, drawn the same on every system. All of them work from the keyboard. */
final class Ui {
    private Ui() {}

    static int px(double v) { return Theme.px(v); }

    static Graphics2D smooth(Graphics g) {
        Graphics2D h = (Graphics2D) g.create();
        h.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        h.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        h.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        h.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
        return h;
    }

    private static void focusRing(Graphics2D g, int w, int h) {
        g.setColor(Theme.bright);
        g.setStroke(new java.awt.BasicStroke(px(1.5)));
        g.drawRoundRect(px(1), px(1), w - px(2) - 1, h - px(2) - 1, px(8), px(8));
    }

    private static String fit(FontMetrics f, String t, int room) {
        if (f.stringWidth(t) <= room) return t;
        while (t.length() > 1 && f.stringWidth(t + "…") > room) t = t.substring(0, t.length() - 1);
        return t + "…";
    }

    /** A drawn part of the window that screen readers can name. */
    static class Part extends JPanel {
        Part() { super(null); setOpaque(false); }

        void called(String name) { getAccessibleContext().setAccessibleName(name); }
    }

    // ------------------------------------------------------------ buttons

    enum Look { PLAIN, MAIN, QUIET, TOOL, ROW }

    static class Button extends JButton {
        final Icon icon;
        final Look look;
        String note;
        boolean on;

        Button(String text, Icon icon, Look look, Runnable act) {
            super(text == null ? "" : text);
            this.icon = icon;
            this.look = look;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e -> act.run());
        }

        Button note(String n) { note = n; getAccessibleContext().setAccessibleDescription(n); return this; }
        Button tip(String t) { setToolTipText(t); if (getText().isEmpty()) getAccessibleContext().setAccessibleName(t); return this; }

        void on(boolean v) { on = v; repaint(); }

        @Override public Dimension getPreferredSize() {
            if (look == Look.TOOL) return new Dimension(px(66), px(51));
            FontMetrics f = getFontMetrics(Theme.able(Theme.body, getText()));
            int w = f.stringWidth(getText()) + px(getText().isEmpty() ? 16 : 26) + (icon == null ? 0 : px(getText().isEmpty() ? 20 : 26));
            return look == Look.ROW ? new Dimension(px(240), px(note == null ? 40 : 54)) : new Dimension(w, px(34));
        }

        @Override public Dimension getMaximumSize() { return look == Look.ROW ? new Dimension(Integer.MAX_VALUE, getPreferredSize().height) : getPreferredSize(); }
        @Override public Dimension getMinimumSize() { return getPreferredSize(); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            int w = getWidth(), h = getHeight();
            boolean over = getModel().isRollover() && isEnabled(), down = getModel().isPressed();
            Color back = null, fore = Theme.ink;
            if (look == Look.MAIN) { back = Theme.go; fore = Theme.onGo; }
            else if (look == Look.PLAIN) back = Theme.raise;
            if (on) { back = look == Look.ROW ? Theme.raise : Theme.go; fore = look == Look.ROW ? Theme.bright : Theme.onGo; }
            else if (over) back = back == null ? Theme.raise : Theme.mix(back, Theme.bright, 0.14);
            if (down && back != null) back = Theme.mix(back, Theme.page, 0.2);
            if (!isEnabled()) { fore = Theme.mix(Theme.dim, Theme.panel, 0.45); if (look == Look.MAIN) back = Theme.raise; }
            if (back != null) { g.setColor(back); g.fillRoundRect(0, 0, w, h, px(9), px(9)); }
            if (look == Look.ROW && on) { g.setColor(Theme.go); g.fillRoundRect(0, px(8), px(3), h - px(16), px(3), px(3)); }
            if (look == Look.TOOL) {
                icon.draw(g, (w - px(22)) / 2.0, px(6), px(22), fore);
                g.setFont(Theme.body.deriveFont((float) px(12)));
                FontMetrics f = g.getFontMetrics();
                g.setColor(fore);
                g.drawString(getText(), (w - f.stringWidth(getText())) / 2, h - px(7));
            } else {
                g.setFont(Theme.able(look == Look.MAIN || look == Look.ROW ? Theme.bold : Theme.body, getText()));
                FontMetrics f = g.getFontMetrics();
                boolean bare = getText().isEmpty();
                int x = look == Look.ROW ? px(14) : bare ? (w - px(20)) / 2 : (w - f.stringWidth(getText()) - (icon == null ? 0 : px(24))) / 2;
                if (icon != null) { icon.draw(g, x, (h - px(20)) / 2.0, px(20), fore); x += px(look == Look.ROW ? 32 : 25); }
                g.setColor(fore);
                int y = (h + f.getAscent() - f.getDescent()) / 2;
                if (note != null) {
                    g.drawString(fit(f, getText(), w - x - px(8)), x, px(22));
                    g.setFont(Theme.body.deriveFont((float) (Theme.body.getSize2D() * 0.93)));
                    g.setColor(Theme.dim);
                    g.drawString(fit(g.getFontMetrics(), note, w - x - px(8)), x, px(41));
                } else if (!bare) g.drawString(fit(f, getText(), w - x - px(4)), x, y);
            }
            if (isFocusOwner()) focusRing(g, w, h);
            g.dispose();
        }
    }

    // ------------------------------------------------------------ sliders

    /** A named number. Drag, scroll, or use the arrow keys; double-click puts it back. */
    static final class Slider extends Part {
        final String name;
        final double low, high, start;
        final boolean curved;
        double value;
        final DoubleFunction<String> say;
        final DoubleConsumer changed;
        Runnable settled = () -> {};

        /** `curved` gives small values more room, for sizes. */
        Slider(String name, double low, double high, double value, boolean curved, DoubleFunction<String> say, DoubleConsumer changed) {
            this.name = name;
            this.low = low;
            this.high = high;
            this.start = this.value = value;
            this.curved = curved;
            this.say = say;
            this.changed = changed;
            called(name);
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { requestFocusInWindow(); if (e.getClickCount() == 2) set(start); else at(e.getX()); }
                @Override public void mouseDragged(MouseEvent e) { at(e.getX()); }
                @Override public void mouseReleased(MouseEvent e) { settled.run(); }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
            addFocusListener(new FocusListener() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
            addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent e) {
                    int k = e.getKeyCode();
                    double by = k == KeyEvent.VK_LEFT || k == KeyEvent.VK_DOWN ? -0.02 : k == KeyEvent.VK_RIGHT || k == KeyEvent.VK_UP ? 0.02 : 0;
                    if (by == 0 || !isEnabled()) return;
                    place(where() + by);
                    settled.run();
                    e.consume();
                }
            });
        }

        private double where() { double t = (value - low) / (high - low); return curved ? Math.sqrt(Math.max(0, t)) : t; }

        private void place(double t) {
            t = Math.max(0, Math.min(1, t));
            set(low + (high - low) * (curved ? t * t : t));
        }

        private void at(int x) { if (isEnabled()) place((x - px(7)) / (double) (getWidth() - px(14))); }

        void set(double v) {
            v = Math.max(low, Math.min(high, v));
            if (v == value) return;
            value = v;
            changed.accept(v);
            repaint();
        }

        /** Moves the handle without telling anybody. */
        void show(double v) { value = Math.max(low, Math.min(high, v)); repaint(); }

        @Override public Dimension getPreferredSize() { return new Dimension(px(220), px(46)); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, px(46)); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            int w = getWidth(), y = px(32), x = px(7) + (int) ((w - px(14)) * where());
            g.setFont(Theme.body);
            g.setColor(isEnabled() ? Theme.ink : Theme.dim);
            g.drawString(name, 0, px(16));
            String v = say.apply(value);
            g.setColor(Theme.dim);
            g.drawString(v, w - g.getFontMetrics().stringWidth(v), px(16));
            g.setColor(Theme.line);
            g.fillRoundRect(0, y - px(2), w, px(4), px(4), px(4));
            g.setColor(isEnabled() ? Theme.go : Theme.dim);
            g.fillRoundRect(0, y - px(2), x, px(4), px(4), px(4));
            g.fillOval(x - px(7), y - px(7), px(14), px(14));
            if (isFocusOwner()) { g.setColor(Theme.bright); g.setStroke(new java.awt.BasicStroke(px(1.5))); g.drawOval(x - px(9), y - px(9), px(18), px(18)); }
            g.dispose();
        }
    }

    // ------------------------------------------------------------ one of several, and on or off

    static final class Choice extends Part {
        final String[] names;
        int chosen;
        final IntConsumer changed;

        Choice(String[] names, int chosen, IntConsumer changed) {
            this.names = names;
            this.chosen = chosen;
            this.changed = changed;
            called(String.join(" or ", names));
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { requestFocusInWindow(); pick(Math.max(0, Math.min(names.length - 1, e.getX() * names.length / Math.max(1, getWidth())))); }
            });
            addFocusListener(new FocusListener() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
            addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.VK_LEFT && chosen > 0) pick(chosen - 1);
                    if (e.getKeyCode() == KeyEvent.VK_RIGHT && chosen < names.length - 1) pick(chosen + 1);
                }
            });
        }

        void pick(int i) { if (i == chosen || !isEnabled()) return; chosen = i; repaint(); changed.accept(i); }

        @Override public Dimension getPreferredSize() {
            FontMetrics f = getFontMetrics(Theme.body);
            int w = 0;
            for (String n : names) w = Math.max(w, f.stringWidth(n));
            return new Dimension((w + px(24)) * names.length, px(34));
        }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, px(34)); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            int w = getWidth(), h = getHeight();
            g.setColor(Theme.raise);
            g.fillRoundRect(0, 0, w, h, px(9), px(9));
            g.setFont(Theme.body);
            FontMetrics f = g.getFontMetrics();
            for (int i = 0; i < names.length; i++) {
                int x0 = w * i / names.length, x1 = w * (i + 1) / names.length;
                if (i == chosen) { g.setColor(Theme.go); g.fillRoundRect(x0, 0, x1 - x0, h, px(9), px(9)); }
                g.setColor(i == chosen ? Theme.onGo : Theme.ink);
                String t = fit(f, names[i], x1 - x0 - px(4));
                g.drawString(t, x0 + (x1 - x0 - f.stringWidth(t)) / 2, (h + f.getAscent() - f.getDescent()) / 2);
            }
            if (isFocusOwner()) focusRing(g, w, h);
            g.dispose();
        }
    }

    static final class Check extends JButton {
        boolean on;

        Check(String text, boolean on, Consumer<Boolean> changed) {
            super(text);
            this.on = on;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e -> { this.on = !this.on; repaint(); changed.accept(this.on); });
        }

        @Override public Dimension getPreferredSize() { return new Dimension(getFontMetrics(Theme.body).stringWidth(getText()) + px(52), px(32)); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, px(32)); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            int w = getWidth(), h = getHeight(), sw = px(34), sh = px(19), x = w - sw, y = (h - sh) / 2;
            g.setFont(Theme.body);
            g.setColor(isEnabled() ? Theme.ink : Theme.dim);
            g.drawString(getText(), 0, (h + g.getFontMetrics().getAscent() - g.getFontMetrics().getDescent()) / 2);
            g.setColor(on ? Theme.go : Theme.line);
            g.fillRoundRect(x, y, sw, sh, sh, sh);
            g.setColor(on ? Theme.onGo : Theme.dim);
            g.fillOval(on ? x + sw - sh + px(3) : x + px(3), y + px(3), sh - px(6), sh - px(6));
            if (isFocusOwner()) focusRing(g, w, h);
            g.dispose();
        }
    }

    // ------------------------------------------------------------ words

    /** Words that wrap to the width they're given. */
    static final class Words extends Part {
        private String text;
        final boolean heading, quiet;
        Color colour;
        int wide = 240;

        Words(String text, boolean heading, boolean quiet) {
            this.text = text;
            this.heading = heading;
            this.quiet = quiet;
            called(text);
        }

        void say(String t) { if (t.equals(text)) return; text = t; called(t); revalidate(); repaint(); }

        private java.awt.Font font() { return Theme.able(heading ? Theme.title : Theme.body, text); }

        private List<String> lines(int w) {
            FontMetrics f = getFontMetrics(font());
            List<String> out = new java.util.ArrayList<>();
            for (String para : text.split("\n", -1)) {
                StringBuilder b = new StringBuilder();
                for (String word : para.split(" ")) {
                    if (b.length() > 0 && f.stringWidth(b + " " + word) > w) { out.add(b.toString()); b.setLength(0); }
                    if (b.length() > 0) b.append(' ');
                    b.append(word);
                }
                out.add(b.toString());
            }
            return out;
        }

        @Override public Dimension getPreferredSize() {
            int w = getWidth() > 0 ? getWidth() : px(wide);
            FontMetrics f = getFontMetrics(font());
            return new Dimension(px(wide), text.isEmpty() ? 0 : lines(w).size() * (int) (f.getHeight() * 1.05) + px(4));
        }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        @Override public Dimension getMinimumSize() { return new Dimension(0, getPreferredSize().height); }

        @Override public void setBounds(int x, int y, int w, int h) { boolean c = w != getWidth(); super.setBounds(x, y, w, h); if (c) revalidate(); }

        @Override protected void paintComponent(Graphics g0) {
            if (text.isEmpty()) return;
            Graphics2D g = smooth(g0);
            g.setFont(font());
            FontMetrics f = g.getFontMetrics();
            g.setColor(colour != null ? colour : heading ? Theme.bright : quiet ? Theme.dim : Theme.ink);
            int y = f.getAscent();
            for (String l : lines(getWidth())) { g.drawString(l, 0, y); y += (int) (f.getHeight() * 1.05); }
            g.dispose();
        }
    }

    static Words heading(String t) { return new Words(t, true, false); }
    static Words words(String t) { return new Words(t, false, false); }
    static Words quiet(String t) { return new Words(t, false, true); }

    static final class Field extends JTextField {
        String hint = "";

        Field(String text, String hint) {
            super(text);
            this.hint = hint;
            setFont(Theme.body);
            setForeground(Theme.bright);
            setBackground(Theme.page);
            setCaretColor(Theme.go);
            setSelectionColor(Theme.go);
            setSelectedTextColor(Theme.onGo);
            setOpaque(true);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.line, px(1)), BorderFactory.createEmptyBorder(px(6), px(9), px(6), px(9))));
            getAccessibleContext().setAccessibleName(hint);
        }

        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (!getText().isEmpty() || isFocusOwner()) return;
            Graphics2D h = smooth(g);
            h.setFont(getFont());
            h.setColor(Theme.dim);
            Insets i = getInsets();
            h.drawString(hint, i.left, i.top + h.getFontMetrics().getAscent());
            h.dispose();
        }
    }

    // ------------------------------------------------------------ boxes

    /** Puts things under one another, as wide as the box. */
    static final class Stack implements LayoutManager {
        final int gap;

        Stack(int gap) { this.gap = gap; }

        @Override public void addLayoutComponent(String n, Component c) { }
        @Override public void removeLayoutComponent(Component c) { }

        @Override public Dimension preferredLayoutSize(Container p) {
            Insets in = p.getInsets();
            int h = in.top + in.bottom, w = 0, n = 0;
            for (Component c : p.getComponents()) {
                if (!c.isVisible()) continue;
                Dimension d = c.getPreferredSize();
                if (d.height > 0) { h += d.height; if (n++ > 0) h += px(gap); }
                w = Math.max(w, d.width);
            }
            return new Dimension(w + in.left + in.right, h);
        }

        @Override public Dimension minimumLayoutSize(Container p) { return preferredLayoutSize(p); }

        @Override public void layoutContainer(Container p) {
            Insets in = p.getInsets();
            int y = in.top, w = p.getWidth() - in.left - in.right;
            for (Component c : p.getComponents()) {
                if (!c.isVisible()) continue;
                if (c.getWidth() != w) c.setSize(w, c.getHeight());   // wrapped words need their width first
                int h = c.getPreferredSize().height;
                c.setBounds(in.left, y, w, h);
                if (h > 0) y += h + px(gap);
            }
        }
    }

    static JPanel stack(int gap, JComponent... parts) {
        JPanel p = new Tall(new Stack(gap));
        p.setOpaque(false);
        for (JComponent c : parts) p.add(c);
        return p;
    }

    /** A panel that's always as wide as the scrolling window it's in. */
    static final class Tall extends JPanel implements Scrollable {
        Tall(LayoutManager l) { super(l); }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return px(24); }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height - px(40); }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    static JPanel row(int gap, JComponent... parts) {
        JPanel p = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0));
        p.setOpaque(false);
        boolean first = true;
        for (JComponent c : parts) { if (!first) p.add(space(gap, 1)); p.add(c); first = false; }
        return p;
    }

    static JComponent space(int w, int h) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setPreferredSize(new Dimension(px(w), px(h)));
        return p;
    }

    static JPanel pad(JComponent c, int top, int left, int bottom, int right) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(px(top), px(left), px(bottom), px(right)));
        p.add(c);
        return p;
    }

    static JScrollPane scroll(JComponent c) {
        JScrollPane s = new JScrollPane(c, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        s.setBorder(null);
        s.setOpaque(false);
        s.getViewport().setOpaque(false);
        JScrollBar b = s.getVerticalScrollBar();
        b.setUnitIncrement(px(24));
        b.setOpaque(false);
        b.setPreferredSize(new Dimension(px(9), 0));
        b.setUI(new BasicScrollBarUI() {
            @Override protected void paintThumb(Graphics g, JComponent x, Rectangle r) { Graphics2D h = smooth(g); h.setColor(Theme.line); h.fillRoundRect(r.x + px(2), r.y, r.width - px(3), r.height, px(5), px(5)); h.dispose(); }
            @Override protected void paintTrack(Graphics g, JComponent x, Rectangle r) { }
            @Override protected JButton createDecreaseButton(int o) { return none(); }
            @Override protected JButton createIncreaseButton(int o) { return none(); }
            private JButton none() { JButton z = new JButton(); z.setPreferredSize(new Dimension(0, 0)); return z; }
        });
        return s;
    }

    /** A window in front of the app. Escape closes it. */
    static JDialog dialog(java.awt.Window owner, String title, JComponent body, int w, int h) {
        JDialog d = new JDialog(owner, title, java.awt.Dialog.ModalityType.APPLICATION_MODAL);
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.panel);
        p.add(body);
        d.setContentPane(p);
        d.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        p.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        p.getActionMap().put("close", new AbstractAction() { @Override public void actionPerformed(ActionEvent e) { d.dispose(); } });
        p.setPreferredSize(new Dimension(px(w), px(h)));
        d.pack();
        Rectangle screen = d.getGraphicsConfiguration().getBounds();
        d.setSize(Math.min(d.getWidth(), screen.width - 20), Math.min(d.getHeight(), screen.height - 60));
        d.setLocationRelativeTo(owner);
        return d;
    }

    /** A question with its answers as buttons. Gives the answer's number, or -1 if it was closed. */
    static int ask(java.awt.Window owner, String title, String text, String... answers) {
        int[] said = { -1 };
        JDialog[] d = new JDialog[1];
        JPanel buttons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, px(8), 0));
        buttons.setOpaque(false);
        Button last = null;
        for (int i = 0; i < answers.length; i++) {
            int k = i;
            last = new Button(answers[i], null, i == answers.length - 1 ? Look.MAIN : Look.PLAIN, () -> { said[0] = k; d[0].dispose(); });
            buttons.add(last);
        }
        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        Words w = words(text);
        w.wide = 400;
        body.add(pad(stack(8, heading(title), w), 20, 24, 10, 24));
        body.add(pad(buttons, 6, 12, 18, 16), BorderLayout.SOUTH);
        int lines = text.split("\n", -1).length + text.length() / 62;
        d[0] = dialog(owner, title, body, 460, 138 + 21 * lines);
        d[0].getRootPane().setDefaultButton(last);
        Button focus = last;
        d[0].addWindowListener(new java.awt.event.WindowAdapter() { @Override public void windowOpened(java.awt.event.WindowEvent e) { focus.requestFocusInWindow(); } });
        d[0].setVisible(true);
        return said[0];
    }

    static void tell(java.awt.Window owner, String title, String text) { ask(owner, title, text, "OK"); }

    static final int LEFT = SwingConstants.LEFT;
}
