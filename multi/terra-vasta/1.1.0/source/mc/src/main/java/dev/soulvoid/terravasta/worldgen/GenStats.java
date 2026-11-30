package dev.soulvoid.terravasta.worldgen;

import java.util.concurrent.atomic.AtomicLong;

import dev.soulvoid.terravasta.TerraVasta;

/** Logs the average terrain fill time now and then (debug aid, cheap). */
public final class GenStats {
    private static final AtomicLong N = new AtomicLong(), NANOS = new AtomicLong();

    public static void fill(final long nanos) {
        final long n = N.incrementAndGet(), t = NANOS.addAndGet(nanos);
        if (n % 500 == 0)
            TerraVasta.LOGGER.info("Terra Vasta: {} chunks filled, average {} ms", n, String.format("%.1f", t / 1e6 / n));
    }

    private GenStats() {}
}
