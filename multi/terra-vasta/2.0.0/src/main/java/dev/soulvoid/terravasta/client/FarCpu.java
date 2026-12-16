package dev.soulvoid.terravasta.client;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.core.terrain.FarSample;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * Background computation of far-terrain rings on the CPU (planet worlds). One coordinator thread takes the finest
 * ring that has a request and splits its rows over a small low-priority pool; a ring that moved by whole cells only
 * samples its new strip. The render thread polls finished rings and uploads them.
 */
final class FarCpu {

    record Result(int ring, int stamp, FarSample s) {}

    private record Request(int ring, int ox, int oz, int cell, int tex, int stamp) {}

    private final Request[] pending = new Request[FarTerrain.MAX_RINGS];
    private final Result[] last = new Result[FarTerrain.MAX_RINGS]; // coordinator only
    private final ConcurrentLinkedQueue<Result> done = new ConcurrentLinkedQueue<>();
    private final AtomicInteger stamp = new AtomicInteger();
    private final ForkJoinPool pool;
    private volatile TerrainModel model;
    private volatile boolean stop;
    private Thread coordinator;

    FarCpu() {
        final int threads = Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() / 2));
        pool = new ForkJoinPool(threads, p -> {
            final ForkJoinWorkerThread t = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(p);
            t.setName("Terra Vasta far terrain " + t.getPoolIndex());
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY + 1);
            return t;
        }, null, false);
    }

    int stamp() {
        return stamp.get();
    }

    /** Drops all queued and finished work (new model or texture size). */
    void reset(final TerrainModel m) {
        stamp.incrementAndGet();
        model = m;
        synchronized (pending) {
            java.util.Arrays.fill(pending, null);
        }
        done.clear();
    }

    void request(final int ring, final int ox, final int oz, final int cell, final int tex) {
        if (coordinator == null) {
            coordinator = new Thread(this::run, "Terra Vasta far terrain");
            coordinator.setDaemon(true);
            coordinator.setPriority(Thread.MIN_PRIORITY + 1);
            coordinator.start();
        }
        synchronized (pending) {
            pending[ring] = new Request(ring, ox, oz, cell, tex, stamp.get());
            pending.notifyAll();
        }
    }

    Result poll() {
        return done.poll();
    }

    void shutdown() {
        stop = true;
        synchronized (pending) {
            pending.notifyAll();
        }
        pool.shutdownNow();
    }

    private void run() {
        while (!stop) {
            Request q = null;
            synchronized (pending) {
                for (int L = 0; L < pending.length && q == null; L++)
                    if (pending[L] != null) {
                        q = pending[L];
                        pending[L] = null;
                    }
                if (q == null) {
                    try {
                        pending.wait(500);
                    } catch (final InterruptedException e) {
                        return;
                    }
                    continue;
                }
            }
            final TerrainModel m = model;
            if (m == null || q.stamp != stamp.get())
                continue;
            try {
                final FarSample s = new FarSample(q.ox, q.oz, q.cell, q.tex);
                final Result lr = last[q.ring];
                final FarSample prev = lr != null && lr.stamp == q.stamp && lr.s.tex == q.tex ? lr.s : null;
                final int rows = 8, parts = (q.tex + rows - 1) / rows;
                final Request req = q;
                pool.submit(() -> IntStream.range(0, parts).parallel().forEach(p -> {
                    if (!stop && req.stamp == stamp.get())
                        s.fill(m, prev, p * rows, Math.min(req.tex, (p + 1) * rows));
                })).get();
                if (q.stamp != stamp.get())
                    continue;
                final Result r = new Result(q.ring, q.stamp, s);
                last[q.ring] = r;
                done.add(r);
            } catch (final InterruptedException e) {
                return;
            } catch (final Exception e) {
                if (stop)
                    return;
                TerraVasta.LOGGER.warn("[Terra Vasta] far terrain sampling failed: {}", e.toString());
                try {
                    Thread.sleep(2000);
                } catch (final InterruptedException ie) {
                    return;
                }
            }
        }
    }
}
