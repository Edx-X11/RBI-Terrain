// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import xyz.etworks.rbiterrain.Cli;

/** Where it starts: the app, or the command line if it's given a command. */
public final class App {
    private App() {}

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].startsWith("file:")) args[0] = Paths.get(java.net.URI.create(args[0])).toString();   // how some file managers say it
        PlaceLink link = args.length > 0 ? PlaceLink.parse(args[0]) : null;
        if (args.length > 0 && link == null && !Files.exists(Paths.get(args[0]))) { Cli.main(args); return; }
        // Bare desktops don't tell Java to smooth its letters.
        if (System.getProperty("awt.useSystemAAFontSettings") == null && System.getenv("XDG_CURRENT_DESKTOP") == null && java.io.File.separatorChar == '/') System.setProperty("awt.useSystemAAFontSettings", "on");
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            System.err.println("RBI Terrain needs a screen for its window. Its commands work without one:");
            Cli.main(new String[] { "--help" });
            System.exit(1);
        }
        System.setProperty("apple.laf.useScreenMenuBar", "true");
        System.setProperty("apple.awt.application.name", "RBI Terrain");
        Path open = args.length > 0 && link == null ? Paths.get(args[0]).toAbsolutePath() : null;
        SwingUtilities.invokeLater(() -> {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception e) { /* Java's own look will do for the file windows */ }
            Theme.load();
            Studio s = new Studio();
            s.frame.setVisible(true);
            MacFiles.listen(s);
            if (open != null) { s.open(open); return; }
            if (s.recover()) return;
            if (link != null) { s.realPlace(link); return; }
            NewDialog.Wish w = new NewDialog.Wish();
            w.cells = 768;
            s.make(w);
        });
    }
}
