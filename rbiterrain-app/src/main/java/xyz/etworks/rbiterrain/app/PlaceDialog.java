// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.List;
import java.util.Locale;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import xyz.etworks.rbiterrain.GeoBox;
import xyz.etworks.rbiterrain.Http;

/** Chooses a real place: by name, by coordinates or a map link, or by dragging the map. */
final class PlaceDialog {
    static final class Wish {
        String name;
        GeoBox box;
        int cells = 1024;
        boolean streets = true;
    }

    private final Wish w = new Wish();
    private final JPanel list = Ui.stack(2);
    private final Ui.Field search = new Ui.Field("", "Name, coordinates or a map link");
    private final Ui.Field name = new Ui.Field("Ben Lomond", "What to call it");
    private final Ui.Words facts = Ui.quiet("");
    private ReliefMap map;
    private Ui.Slider size;
    private Wish answer;
    private Studio studio;

    static Wish show(Studio s) { return new PlaceDialog().open(s); }

    /** Starts at a place somebody chose elsewhere. They still have to press the button. */
    static Wish show(Studio s, PlaceLink at) { PlaceDialog d = new PlaceDialog(); d.at = at; return d.open(s); }

    private PlaceLink at;

    private Wish open(Studio s) {
        studio = s;
        map = new ReliefMap(Studio.cache());
        JDialog[] d = new JDialog[1];
        size = new Ui.Slider("Size", 0.5, 40, 9, true, v -> String.format(Locale.ROOT, "%.1f km across", v), v -> { map.km = v; facts(); map.repaint(); });
        size.settled = () -> map.frame();
        map.moved = this::facts;
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { look(); }
            @Override public void removeUpdate(DocumentEvent e) { look(); }
            @Override public void changedUpdate(DocumentEvent e) { look(); }
        });
        search.addActionListener(e -> { if (Gazetteer.point(search.getText()) == null) online(); });
        int[] sizes = { 512, 1024, 2048 };
        Ui.Check streets = new Ui.Check("Roads, buildings and mapped lochs", true, v -> w.streets = v);
        JPanel under = Ui.stack(10, Ui.stack(5, Ui.words("Name"), name), size, Ui.stack(5, Ui.words("Detail"), new Ui.Choice(new String[] { "Quick", "Good", "Finest" }, 1, i -> { w.cells = sizes[i]; facts(); })), streets, facts);
        JPanel left = new JPanel(new BorderLayout(0, Theme.px(10)));
        left.setOpaque(false);
        left.add(Ui.stack(12, Ui.heading("Get a real place"), search), BorderLayout.NORTH);
        left.add(Ui.scroll(list));
        left.add(under, BorderLayout.SOUTH);
        JPanel side = Ui.pad(left, 20, 20, 12, 18);
        side.setPreferredSize(new Dimension(Theme.px(340), 0));
        JPanel foot = new JPanel(new BorderLayout());
        foot.setOpaque(false);
        Ui.Words credit = Ui.quiet("Heights: Terrain Tiles. Map: © OpenStreetMap contributors. Ground: ESA WorldCover.");
        foot.add(Ui.pad(credit, 7, 8, 0, 8));
        JPanel go = Ui.row(8, new Ui.Button("Cancel", null, Ui.Look.QUIET, () -> d[0].dispose()), new Ui.Button("Get this place", null, Ui.Look.MAIN, () -> {
            w.name = name.getText().trim().isEmpty() ? "My place" : name.getText().trim();
            try { w.box = GeoBox.around(map.lat, map.lon, map.km * 1000, map.km * 1000); }
            catch (IllegalArgumentException e) { facts.say("That reaches over the edge of the map. Move it a little, or make it smaller."); return; }
            answer = w;
            d[0].dispose();
        }));
        foot.add(go, BorderLayout.EAST);
        JPanel all = new JPanel(new BorderLayout());
        all.setOpaque(false);
        all.add(side, BorderLayout.WEST);
        all.add(map);
        all.add(Ui.pad(foot, 12, 14, 14, 16), BorderLayout.SOUTH);
        d[0] = Ui.dialog(s.frame, "Get a real place", all, 1060, 700);
        rows(Gazetteer.all());
        d[0].addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowOpened(java.awt.event.WindowEvent e) { if (at == null) map.look(56.190, -4.633, 9); else { name.setText(at.name); size.show(at.km); map.look(at.lat, at.lon, at.km); facts(); } search.requestFocusInWindow(); }
        });
        facts();
        d[0].setVisible(true);
        map.close();
        return answer;
    }

    private void facts() {
        double cell = Math.max(1, Math.ceil(map.km * 1000 / w.cells));
        facts.say(String.format(Locale.ROOT, "%.4f, %.4f. A height every %.0f m.%s", map.lat, map.lon, cell, map.km > 12 && w.streets ? " Big areas can take several minutes: the map servers hand them out in pieces." : ""));
    }

    private void look() {
        String t = search.getText();
        double[] p = Gazetteer.point(t);
        if (p != null) {
            map.look(p[0], p[1], map.km);
            name.setText("My place");
            list.removeAll();
            list.add(Ui.quiet("Found those coordinates on the map."));
            list.revalidate();
            list.repaint();
            return;
        }
        rows(t.trim().isEmpty() ? Gazetteer.all() : Gazetteer.find(t));
    }

    private void rows(List<Gazetteer.Spot> spots) {
        list.removeAll();
        int n = 0;
        for (Gazetteer.Spot s : spots) {
            if (n++ >= 60) break;
            list.add(new Ui.Button(s.name, null, Ui.Look.ROW, () -> { name.setText(s.name); size.show(s.km); map.look(s.lat, s.lon, s.km); facts(); }).note(s.where));
        }
        if (!search.getText().trim().isEmpty()) list.add(new Ui.Button("Search the whole world online", Icon.SEARCH, Ui.Look.ROW, this::online));
        list.revalidate();
        list.repaint();
    }

    private void online() {
        String t = search.getText().trim();
        if (t.isEmpty()) return;
        list.removeAll();
        list.add(Ui.quiet("Looking for “" + t + "”…"));
        list.revalidate();
        list.repaint();
        Thread w = new Thread(() -> {
            List<Gazetteer.Spot> found = null;
            String why = null;
            try { found = Gazetteer.online(new Http(Studio.cache(), true, 1000), t); }
            catch (java.io.IOException | RuntimeException e) { why = e.getMessage() == null ? e.toString() : e.getMessage(); }
            List<Gazetteer.Spot> f = found;
            String y = why;
            SwingUtilities.invokeLater(() -> {
                if (!search.getText().trim().equals(t)) return;
                if (f != null && !f.isEmpty()) { rows(f); return; }
                list.removeAll();
                list.add(Ui.quiet(f != null ? "Nowhere called “" + t + "” turned up. Try another spelling, or paste a link from any map." : "The online search didn't answer (" + y + "). Coordinates or a link copied from any map work too."));
                list.revalidate();
                list.repaint();
            });
        }, "search");
        w.setDaemon(true);
        w.start();
    }
}
