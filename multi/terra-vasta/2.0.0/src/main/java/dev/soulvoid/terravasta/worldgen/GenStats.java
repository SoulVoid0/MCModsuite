package dev.soulvoid.terravasta.worldgen;

import java.util.concurrent.atomic.AtomicLong;

import dev.soulvoid.terravasta.TerraVasta;

/** Logs the average terrain fill and feature placement times now and then (debug aid, cheap). */
public final class GenStats {
    private static final AtomicLong N = new AtomicLong(), NANOS = new AtomicLong();
    private static final AtomicLong DN = new AtomicLong(), DNANOS = new AtomicLong();

    public static void fill(final long nanos) {
        final long n = N.incrementAndGet(), t = NANOS.addAndGet(nanos);
        if (n % 500 == 0)
            TerraVasta.LOGGER.info("Terra Vasta: {} chunks filled, average {} ms", n, String.format("%.1f", t / 1e6 / n));
    }

    public static void decorate(final long nanos) {
        final long n = DN.incrementAndGet(), t = DNANOS.addAndGet(nanos);
        if (n % 500 == 0)
            TerraVasta.LOGGER.info("Terra Vasta: {} chunks decorated, average {} ms", n, String.format("%.1f", t / 1e6 / n));
    }

    private static final AtomicLong PN = new AtomicLong();
    private static final AtomicLong[] P = {new AtomicLong(), new AtomicLong(), new AtomicLong(), new AtomicLong(), new AtomicLong(),
        new AtomicLong(), new AtomicLong()};

    /** Fill phases: setup, vanilla noise band, whole sections + cavern carving, deep rock; then section counts. */
    public static void parts(final long setup, final long vanilla, final long carve, final long rock, final int band, final int carved,
        final int own) {
        final long[] v = {setup, vanilla, carve, rock, band, carved, own};
        for (int i = 0; i < v.length; i++)
            P[i].addAndGet(v[i]);
        final long n = PN.incrementAndGet();
        if (n % 500 == 0)
            TerraVasta.LOGGER.info("Terra Vasta: fill parts over {} chunks: setup {} ms, noise band {} ms, caverns {} ms, deep rock {} ms;"
                    + " cavern band {} sections, carved {}, own {}", n, ms(P[0], n), ms(P[1], n), ms(P[2], n), ms(P[3], n),
                P[4].get() / n, P[5].get() / n, P[6].get() / n);
    }

    private static final AtomicLong WN = new AtomicLong(), WNANOS = new AtomicLong();

    /** Part of the deep rock time spent carving worm caves (logged with the next parts line). */
    public static void worms(final long nanos) {
        WN.incrementAndGet();
        WNANOS.addAndGet(nanos);
        if (WN.get() % 500 == 0)
            TerraVasta.LOGGER.info("Terra Vasta: of the deep rock time, worm caves {} ms per chunk", ms(WNANOS, WN.get()));
    }

    private static String ms(final AtomicLong t, final long n) {
        return String.format("%.1f", t.get() / 1e6 / n);
    }

    private GenStats() {}
}
