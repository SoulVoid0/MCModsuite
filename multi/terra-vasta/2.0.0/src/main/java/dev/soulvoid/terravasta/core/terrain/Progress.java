package dev.soulvoid.terravasta.core.terrain;

/** What long work on the land is going on right now, for the loading screen. */
public final class Progress {

    public static final int NONE = 0, START = 1, ROADS = 2, RIVERS = 3;

    private static final java.util.concurrent.atomic.AtomicIntegerArray RUNNING = new java.util.concurrent.atomic.AtomicIntegerArray(4);

    public static void begin(final int stage) {
        RUNNING.incrementAndGet(stage);
    }

    public static void end(final int stage) {
        RUNNING.decrementAndGet(stage);
    }

    /** The innermost stage that is running (the rivers are laid out while the roads wait for them). */
    public static int stage() {
        for (int s = RIVERS; s > NONE; s--)
            if (RUNNING.get(s) > 0)
                return s;
        return NONE;
    }

    private Progress() {}
}
