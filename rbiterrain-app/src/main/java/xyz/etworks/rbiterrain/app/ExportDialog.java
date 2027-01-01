// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.List;
import java.util.Locale;
import javax.swing.JDialog;
import javax.swing.JPanel;
import xyz.etworks.rbiterrain.BlockPlan;
import xyz.etworks.rbiterrain.GamePalette;
import xyz.etworks.rbiterrain.Heightmaps;
import xyz.etworks.rbiterrain.RobloxModel;
import xyz.etworks.rbiterrain.TerrainModel;

/** Chooses what to make from the land, and how big. */
final class ExportDialog {
    enum Kind {
        WORLD("Minecraft world", "Java Edition 1.21 and newer", Icon.BLOCKS), SCHEM("Schematic", "A .schem for WorldEdit and block editors", Icon.BLOCKS),
        UNITY("Unity and VRChat", "For the tool in the Creator Companion", Icon.LOOK), GODOT("Godot project", "Godot 4: open it, press play and fly about", Icon.MODEL), ROBLOX("Roblox", "Smooth terrain, built with one line in Studio", Icon.BLOCKS),
        WEB("Web page", "One file to send to anyone: your land in 3D", Icon.WEB), HEIGHTS("Height maps", "Unity, Unreal and others", Icon.HEIGHT),
        GLB("3D model, glTF", "Blender, Unreal and more, with colours", Icon.MODEL), OBJ("3D model, OBJ", "For everything else", Icon.MODEL),
        STL("3D print", "A solid block with a flat base", Icon.PRINT), PICTURE("Picture", "What you see now, at 4K", Icon.PICTURE);

        final String title, about;
        final Icon icon;

        Kind(String title, String about, Icon icon) { this.title = title; this.about = about; this.icon = icon; }
    }

    static final class Wish {
        Kind kind = Kind.WORLD;
        BlockPlan.Options blocks = new BlockPlan.Options();
        GamePalette game;
        boolean fit = true;

        Wish() { blocks.caves = blocks.ores = true; }
        int points = 1024, size = 1025;
        double studs = 2048, mm = 150, base = 4, tall = 1;
    }

    /** What was chosen last time, so making a second one is quick. */
    private static Wish last = new Wish();
    private static TerrainModel lastFor;

    private final Wish w = last;
    private final JPanel options = Ui.stack(12);
    private final Ui.Words facts = Ui.quiet("");
    private TerrainModel m;
    private Studio studio;
    private Wish answer;
    private double low, high;

    static Wish show(Studio s, TerrainModel m) { return new ExportDialog().open(s, m); }

    private Wish open(Studio s, TerrainModel model) {
        studio = s;
        m = model;
        low = m.min();
        high = m.max();
        if (lastFor != m) {
            lastFor = m;
            w.blocks.seaMetres = BlockPlan.seaFor(m);
            w.size = Heightmaps.sizeFor(m);
            double across = Math.max(m.width, m.height) * m.cell;
            w.blocks.metresPerBlock = across <= 2100 ? 1 : Math.max(1, Math.ceil(across / 2048 * 2) / 2);
            w.points = Math.min(1024, Math.max(m.width, m.height));
        }
        java.util.List<String> problems = new java.util.ArrayList<>();
        List<GamePalette> games = GamePalette.all(Studio.home().resolve("games"), problems);
        if (w.game == null) w.game = games.get(0);
        for (GamePalette g : games) if (g.id.equals(w.game.id) && g.name.equals(w.game.name)) w.game = g;

        JDialog[] d = new JDialog[1];
        JPanel list = Ui.stack(4);
        Ui.Button[] rows = new Ui.Button[Kind.values().length];
        for (Kind k : Kind.values()) {
            rows[k.ordinal()] = new Ui.Button(k.title, k.icon, Ui.Look.ROW, () -> { w.kind = k; for (Kind o : Kind.values()) rows[o.ordinal()].on(o == k); fill(games, problems); }).note(k.about);
            rows[k.ordinal()].on(k == w.kind);
            list.add(rows[k.ordinal()]);
        }
        JPanel left = Ui.pad(Ui.stack(12, Ui.heading("Export"), list), 20, 20, 10, 10);
        JPanel side = new JPanel(new BorderLayout());
        side.setOpaque(false);
        side.add(Ui.scroll(left));
        side.setPreferredSize(new Dimension(Theme.px(370), 0));
        JPanel foot = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, Theme.px(8), 0));
        foot.setOpaque(false);
        foot.add(new Ui.Button("Cancel", null, Ui.Look.QUIET, () -> d[0].dispose()));
        foot.add(new Ui.Button("Export", Icon.EXPORT, Ui.Look.MAIN, () -> { answer = w; d[0].dispose(); }));
        JPanel all = new JPanel(new BorderLayout());
        all.setOpaque(false);
        all.add(side, BorderLayout.WEST);
        all.add(Ui.scroll(Ui.pad(options, 24, 14, 10, 24)));
        all.add(Ui.pad(foot, 10, 10, 16, 16), BorderLayout.SOUTH);
        fill(games, problems);
        d[0] = Ui.dialog(s.frame, "Export", all, 800, 660);
        d[0].setVisible(true);
        settle(w, m);
        studio.view.blockSize(w.blocks.metresPerBlock, w.blocks.metresPerBlockUp, w.blocks.seaMetres, w.game);
        return answer;
    }

    /** Works out the height of a block: the same as its width, or squashed to fit the game if asked. */
    static void settle(Wish w, TerrainModel m) {
        double need = BlockPlan.fit(m, w.blocks.seaMetres, w.game);
        w.blocks.metresPerBlockUp = w.fit && need > w.blocks.metresPerBlock ? need : 0;
    }

    private void fill(List<GamePalette> games, List<String> problems) {
        options.removeAll();
        facts.colour = null;
        double across = Math.max(m.width, m.height) * m.cell;
        switch (w.kind) {
            case WORLD: case SCHEM: {
                if (games.size() > 1) {
                    String[] names = new String[Math.min(4, games.size())];
                    for (int i = 0; i < names.length; i++) names[i] = games.get(i).name;
                    options.add(Ui.stack(5, Ui.words("Blocks"), new Ui.Choice(names, Math.max(0, games.indexOf(w.game)), i -> { w.game = games.get(i); facts(); })));
                }
                options.add(new Ui.Slider("Size of a block", 0.25, 50, w.blocks.metresPerBlock, true, v -> String.format(Locale.ROOT, "%.2f m", v), v -> { w.blocks.metresPerBlock = Math.max(0.25, Math.round(v * 4) / 4.0); facts(); }));
                options.add(new Ui.Slider("Sea level is at", Math.min(-50, Math.floor(low)), Math.max(50, Math.ceil(high)), w.blocks.seaMetres, false, v -> String.format(Locale.ROOT, "%.0f m", v), v -> { w.blocks.seaMetres = Math.round(v); facts(); }));
                options.add(new Ui.Check("Squash the height if it doesn't fit", w.fit, v -> { w.fit = v; facts(); }));
                if (w.kind == Kind.WORLD) {
                    options.add(new Ui.Check("Caves", w.blocks.caves, v -> w.blocks.caves = v));
                    options.add(new Ui.Check("Ores", w.blocks.ores, v -> w.blocks.ores = v));
                }
                options.add(new Ui.Check("Trees and plants", w.blocks.trees, v -> w.blocks.trees = v));
                if (!m.buildings.isEmpty()) options.add(new Ui.Check("Buildings", w.blocks.buildings, v -> w.blocks.buildings = v));
                break;
            }
            case GLB: case OBJ: case GODOT: {
                int most = Math.max(m.width, m.height);
                options.add(new Ui.Slider("Points along the longest side", 64, Math.max(128, Math.min(2048, most)), Math.min(w.points, most), true, v -> String.format(Locale.ROOT, "%.0f", v), v -> { w.points = (int) v; facts(); }));
                break;
            }
            case ROBLOX:
                options.add(new Ui.Slider("Longest side", 256, 8192, w.studs, true, v -> String.format(Locale.ROOT, "%,.0f studs", v), v -> { w.studs = Math.round(v / 64) * 64; facts(); }));
                break;
            case STL:
                options.add(new Ui.Slider("Longest side", 40, 400, w.mm, false, v -> String.format(Locale.ROOT, "%.0f mm", v), v -> { w.mm = Math.round(v); facts(); }));
                options.add(new Ui.Slider("Base under the lowest ground", 1, 15, w.base, false, v -> String.format(Locale.ROOT, "%.1f mm", v), v -> { w.base = Math.round(v * 2) / 2.0; facts(); }));
                options.add(new Ui.Slider("Height", 1, 5, w.tall, false, v -> v < 1.05 ? "True to life" : String.format(Locale.ROOT, "%.1f times taller", v), v -> { w.tall = Math.round(v * 10) / 10.0; facts(); }));
                break;
            case HEIGHTS: {
                String[] names = new String[Heightmaps.SIZES.length];
                int at = 2;
                for (int i = 0; i < names.length; i++) { names[i] = "" + Heightmaps.SIZES[i]; if (Heightmaps.SIZES[i] == w.size) at = i; }
                options.add(Ui.stack(5, Ui.words("Points along each side"), new Ui.Choice(names, at, i -> { w.size = Heightmaps.SIZES[i]; facts(); })));
                break;
            }
            default:
        }
        options.add(facts);
        if (w.kind == Kind.ROBLOX) {
            JPanel row = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0));
            row.setOpaque(false);
            row.add(new Ui.Button("Copy that line", null, Ui.Look.PLAIN, () -> java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(RobloxModel.COMMAND), null)));
            options.add(row);
        }
        if (!problems.isEmpty() && (w.kind == Kind.WORLD || w.kind == Kind.SCHEM)) options.add(Ui.quiet("Some game files couldn't be used.\n" + String.join("\n", problems)));
        facts();
        options.revalidate();
        options.repaint();
    }

    private void facts() {
        double wide = m.width * m.cell, deep = m.height * m.cell;
        String t;
        facts.colour = null;
        switch (w.kind) {
            case WORLD: case SCHEM: {
                settle(w, m);
                double b = w.blocks.metresPerBlock, up = w.blocks.up();
                long bw = Math.round(wide / b), bd = Math.round(deep / b);
                t = String.format(Locale.ROOT, "%,d × %,d blocks. Ground from y %d to y %d.", bw, bd, clamp(w.game.seaY + (low - w.blocks.seaMetres) / up), clamp(w.game.seaY + (high - w.blocks.seaMetres) / up));
                if (w.blocks.metresPerBlockUp > 0) t += String.format(Locale.ROOT, " The land is too tall for the game at this size, so its height is squashed to %.0f%%.", b / up * 100);
                else if (w.game.seaY + (high - w.blocks.seaMetres) / up > w.game.maxY - 1 || w.game.seaY + (low - w.blocks.seaMetres) / up < w.game.minY + 2) { t += " Ground outside the game's height limits will be cut flat."; facts.colour = Theme.warn; }
                if (bw * bd > 100_000_000L) { t = String.format(Locale.ROOT, "%,d × %,d blocks is too many. Make each block bigger.", bw, bd); facts.colour = Theme.warn; }
                else if (bw * bd > 16_000_000L) t += " This will take a few minutes and a lot of space.";
                break;
            }
            case UNITY: t = "Saves a .rbiterrain file. In Unity, choose EDX Assets > Terrain > Import Real Place to turn it into a terrain with water and buildings. Add the tool from the E_DX listing in the VRChat Creator Companion."; break;
            case HEIGHTS: t = "Makes a folder with the heights as a 16-bit PNG and a RAW file, a colour picture, a mask for each kind of ground, and a note of the numbers to type into each engine."; break;
            case GODOT: t = "Makes a folder with a whole Godot 4 project: the land with its colours and buildings, solid ground, a sun, a sky and a camera to fly with W A S D. In Godot choose Import and pick its project.godot."; break;
            case WEB: t = "Saves one web page with the land, its colours" + (m.buildings.isEmpty() ? "" : ", its buildings") + " and its credits inside. It opens in any browser, on a phone too, with no internet. Put it on a website or send it to a friend."; break;
            case ROBLOX: t = RobloxModel.about(m, w.studs) + "\n\nSaves a model. In Roblox Studio, drag it into your place, open the command bar and run:\n\n" + RobloxModel.COMMAND + "\n\nIt's the ground and water only, without buildings."; break;
            case STL: {
                double k = w.mm / Math.max(wide, deep);
                t = String.format(Locale.ROOT, "%.0f × %.0f × %.1f mm.", wide * k, deep * k, w.base + (high - low) * k * w.tall);
                break;
            }
            case PICTURE: t = "Saves the view as a 3840 × 2160 PNG."; break;
            default: {
                int step = Math.max(1, (int) Math.ceil(Math.max(m.width, m.height) / (double) w.points));
                long n = (long) ((m.width - 1) / step) * ((m.height - 1) / step) * 2;
                t = String.format(Locale.ROOT, "About %,d triangles, a unit to a metre, with the ground's colours%s.", n, m.buildings.isEmpty() ? "" : " and its buildings");
            }
        }
        facts.say(t);
        facts.repaint();
    }

    private int clamp(double y) { return (int) Math.max(w.game.minY + 2, Math.min(w.game.maxY - 1, Math.round(y))); }
}
