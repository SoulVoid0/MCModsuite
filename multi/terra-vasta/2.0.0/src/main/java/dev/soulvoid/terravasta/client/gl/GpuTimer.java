package dev.soulvoid.terravasta.client.gl;

import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

/**
 * Measures how long the graphics card and the render thread spend on one of the mod's passes (diagnostics: only with
 * {@code -Dterravasta.gputime=true}). Results are read a few frames later, so measuring never makes a frame wait.
 */
public final class GpuTimer {

    public static final boolean ON = Boolean.getBoolean("terravasta.gputime");
    private static final int KEEP = 8;

    private final int[] start = new int[KEEP], end = new int[KEEP];
    private int next, waiting;
    private long gpu, cpu, cpuFrom;
    private int frames;

    public void begin() {
        if (!ON)
            return;
        if (start[0] == 0) {
            GL15.glGenQueries(start);
            GL15.glGenQueries(end);
        }
        while (waiting > 0) {
            final int q = Math.floorMod(next - waiting, KEEP);
            if (waiting < KEEP && GL15.glGetQueryObjecti(end[q], GL15.GL_QUERY_RESULT_AVAILABLE) == 0)
                break;
            gpu += GL33.glGetQueryObjecti64(end[q], GL15.GL_QUERY_RESULT) - GL33.glGetQueryObjecti64(start[q], GL15.GL_QUERY_RESULT);
            frames++;
            waiting--;
        }
        GL33.glQueryCounter(start[next], GL33.GL_TIMESTAMP);
        cpuFrom = System.nanoTime();
    }

    public void end() {
        if (!ON)
            return;
        cpu += System.nanoTime() - cpuFrom;
        GL33.glQueryCounter(end[next], GL33.GL_TIMESTAMP);
        next = (next + 1) % KEEP;
        waiting++;
    }

    /** Mean milliseconds per frame since the last call: graphics card, render thread. */
    public String take() {
        final String s = frames == 0 ? "-" : String.format(java.util.Locale.ROOT, "gpu %.2f ms cpu %.2f ms", gpu / 1e6 / frames, cpu / 1e6 / frames);
        gpu = cpu = 0;
        frames = 0;
        return s;
    }
}
