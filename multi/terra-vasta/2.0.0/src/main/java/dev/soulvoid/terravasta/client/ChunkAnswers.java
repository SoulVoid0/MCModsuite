package dev.soulvoid.terravasta.client;

import java.util.ArrayDeque;

/** Answers to batches of chunks that wait for the next frame (see mixin.client.ChunkBatchAnswerMixin). Render thread only. */
public final class ChunkAnswers {

    /** Worlds of more sections than this have their chunks sent at the pace they are unpacked (vanilla's have 24). */
    public static final int TALL = 64;

    private static final ArrayDeque<Runnable> WAITING = new ArrayDeque<>();

    public static void later(final Runnable answer) {
        WAITING.add(answer);
    }

    /** A new frame begins. */
    public static void frame() {
        for (Runnable r; (r = WAITING.poll()) != null; )
            r.run();
    }

    private ChunkAnswers() {}
}
