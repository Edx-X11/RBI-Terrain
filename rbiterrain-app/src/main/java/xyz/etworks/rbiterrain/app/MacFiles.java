// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.awt.Desktop;
import java.io.File;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import javax.swing.SwingUtilities;

/**
 * A Mac hands files and links to an app that's already running, in a way only newer Javas can hear. Everywhere else
 * they come on the command line and this does nothing.
 */
final class MacFiles {
    private MacFiles() {}

    static void listen(Studio s) {
        if (!System.getProperty("os.name", "").startsWith("Mac")) return;
        hear("java.awt.desktop.OpenFilesHandler", "setOpenFileHandler", e -> {
            List<?> files = (List<?>) e.getClass().getMethod("getFiles").invoke(e);
            if (!files.isEmpty()) SwingUtilities.invokeLater(() -> s.openFrom(((File) files.get(0)).toPath()));
        });
        hear("java.awt.desktop.OpenURIHandler", "setOpenURIHandler", e -> {
            PlaceLink p = PlaceLink.parse(String.valueOf(e.getClass().getMethod("getURI").invoke(e)));
            if (p != null) SwingUtilities.invokeLater(() -> s.realPlace(p));
        });
    }

    private interface Heard { void on(Object event) throws ReflectiveOperationException; }

    private static void hear(String kind, String setter, Heard what) {
        try {
            Class<?> k = Class.forName(kind);
            InvocationHandler h = (proxy, method, args) -> {
                if (args != null && args.length == 1 && method.getDeclaringClass() == k) { what.on(args[0]); return null; }
                switch (method.getName()) {
                    case "hashCode": return System.identityHashCode(proxy);
                    case "equals": return proxy == args[0];
                    default: return kind;
                }
            };
            Method m = Desktop.class.getMethod(setter, k);
            m.invoke(Desktop.getDesktop(), Proxy.newProxyInstance(MacFiles.class.getClassLoader(), new Class<?>[] { k }, h));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return;   // Java 8: files still open from the Open button
        }
    }
}
