// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.function.IntConsumer;
import java.util.stream.IntStream;

/** Runs a loop on every processor there is. One slow old processor is fine too. */
public final class Parallel {
    private Parallel() {}

    public static void rows(int n, IntConsumer row) { IntStream.range(0, n).parallel().forEach(row); }
}
