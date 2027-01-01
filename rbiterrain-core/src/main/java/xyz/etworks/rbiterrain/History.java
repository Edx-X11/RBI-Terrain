// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Undo and redo. Only the squares of ground a change touches are kept, so a long afternoon of sculpting fits in
 * memory. The oldest changes are let go when the limit is reached.
 */
public final class History {
    private static final int TILE = 64;

    private static final class Square {
        final float[] heights;
        final byte[] classes;

        Square(float[] h, byte[] c) { heights = h; classes = c; }
    }

    private static final class Change {
        final String name;
        final Map<Integer, Square> squares = new LinkedHashMap<>();

        Change(String name) { this.name = name; }

        long size() { return squares.size() * (long) TILE * TILE * 5; }
    }

    private final TerrainModel m;
    private final long limit;
    private final Deque<Change> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private Change open;
    private long used;

    public History(TerrainModel m, long limitBytes) { this.m = m; this.limit = limitBytes; }

    /** Starts one change, which can be many touches. */
    public void begin(String name) { open = new Change(name); }

    /** Call before changing these cells (inclusive). Squares already saved in this change are left alone. */
    public void touch(int x0, int y0, int x1, int y1) {
        int across = (m.width + TILE - 1) / TILE;
        for (int ty = y0 / TILE; ty <= y1 / TILE; ty++)
            for (int tx = x0 / TILE; tx <= x1 / TILE; tx++) {
                int k = ty * across + tx;
                if (!open.squares.containsKey(k)) open.squares.put(k, copy(k));
            }
    }

    public void touchAll() { touch(0, 0, m.width - 1, m.height - 1); }

    public void end() {
        if (open == null) return;
        if (!open.squares.isEmpty()) {
            undo.push(open);
            used += open.size();
            for (Change c : redo) used -= c.size();
            redo.clear();
            while (used > limit && undo.size() > 1) used -= undo.removeLast().size();
        }
        open = null;
    }

    public boolean canUndo() { return !undo.isEmpty(); }
    public boolean canRedo() { return !redo.isEmpty(); }
    public String undoName() { return undo.isEmpty() ? "" : undo.peek().name; }
    public String redoName() { return redo.isEmpty() ? "" : redo.peek().name; }

    public boolean undo() { return swap(undo, redo); }
    public boolean redo() { return swap(redo, undo); }

    private boolean swap(Deque<Change> from, Deque<Change> to) {
        if (from.isEmpty()) return false;
        Change c = from.pop(), back = new Change(c.name);
        for (Map.Entry<Integer, Square> e : c.squares.entrySet()) {
            back.squares.put(e.getKey(), copy(e.getKey()));
            put(e.getKey(), e.getValue());
        }
        to.push(back);
        return true;
    }

    private Square copy(int k) {
        float[] h = new float[TILE * TILE];
        byte[] c = new byte[TILE * TILE];
        each(k, (i, q, n) -> { System.arraycopy(m.heights, i, h, q, n); System.arraycopy(m.classes, i, c, q, n); });
        return new Square(h, c);
    }

    private void put(int k, Square s) {
        each(k, (i, q, n) -> { System.arraycopy(s.heights, q, m.heights, i, n); System.arraycopy(s.classes, q, m.classes, i, n); });
    }

    private interface Row { void at(int model, int square, int count); }

    private void each(int k, Row r) {
        int across = (m.width + TILE - 1) / TILE, x = k % across * TILE, y = k / across * TILE, n = Math.min(TILE, m.width - x);
        for (int j = 0; j < TILE && y + j < m.height; j++) r.at((y + j) * m.width + x, j * TILE, n);
    }
}
