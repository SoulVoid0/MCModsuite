package dev.soulvoid.terravasta.client.gl;

import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;


/** A raw GL program built from the mod's shader files (supports {@code #include name} of other files in the folder). */
public final class Program {

    private static final String ROOT = "/assets/terravasta/tvshaders/";

    public final String name;
    private final int id;
    private final String define;
    private final Map<String, Integer> locations = new HashMap<>();

    public Program(final String name, final String vsh, final String fsh) {
        this(name, vsh, fsh, "");
    }

    /** @param define a name the shaders can test with {@code #ifdef}, or empty */
    public Program(final String name, final String vsh, final String fsh, final String define) {
        this.name = name;
        this.define = define;
        final int vs = compile(GL20.GL_VERTEX_SHADER, vsh);
        final int fs = compile(GL20.GL_FRAGMENT_SHADER, fsh);
        id = GL20.glCreateProgram();
        GL20.glAttachShader(id, vs);
        GL20.glAttachShader(id, fs);
        GL30.glBindFragDataLocation(id, 0, "oColor");
        GL20.glLinkProgram(id);
        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(id, GL20.GL_LINK_STATUS) == 0)
            throw new IllegalStateException("Terra Vasta shader " + name + " failed to link: " + GL20.glGetProgramInfoLog(id));
    }

    private int compile(final int type, final String file) {
        String src = load(file, 0);
        if (!define.isEmpty()) { // right after #version, which has to come first
            final int line = src.indexOf('\n', src.indexOf("#version")) + 1;
            src = src.substring(0, line) + "#define " + define + "\n" + src.substring(line);
        }
        final int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == 0)
            throw new IllegalStateException("Terra Vasta shader " + file + " failed to compile: " + GL20.glGetShaderInfoLog(s));
        return s;
    }

    static String load(final String file, final int depth) {
        if (depth > 4)
            throw new IllegalStateException("include depth");
        try (InputStream in = Program.class.getResourceAsStream(ROOT + file)) {
            if (in == null)
                throw new IllegalStateException("missing shader " + file);
            final String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            final StringBuilder out = new StringBuilder();
            for (final String line : text.split("\n")) {
                final String t = line.trim();
                if (t.startsWith("#include "))
                    out.append(load(t.substring(9).trim(), depth + 1)).append('\n');
                else
                    out.append(line).append('\n');
            }
            return out.toString();
        } catch (final IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public void use() {
        GlState.useProgram(id);
    }

    public int loc(final String uniform) {
        final Integer known = locations.get(uniform);
        if (known != null)
            return known;
        final int at = GL20.glGetUniformLocation(id, uniform);
        locations.put(uniform, at);
        return at;
    }

    public Program i(final String u, final int v) { GL20.glUniform1i(loc(u), v); return this; }
    public Program ui(final String u, final int v) { org.lwjgl.opengl.GL30.glUniform1ui(loc(u), v); return this; }
    public Program i2(final String u, final int a, final int b) { GL20.glUniform2i(loc(u), a, b); return this; }
    public Program i3(final String u, final int a, final int b, final int c) { GL20.glUniform3i(loc(u), a, b, c); return this; }
    public Program i4(final String u, final int a, final int b, final int c, final int d) { GL20.glUniform4i(loc(u), a, b, c, d); return this; }
    public Program f(final String u, final float v) { GL20.glUniform1f(loc(u), v); return this; }
    public Program f2(final String u, final float a, final float b) { GL20.glUniform2f(loc(u), a, b); return this; }
    public Program f3(final String u, final float a, final float b, final float c) { GL20.glUniform3f(loc(u), a, b, c); return this; }
    public Program f4(final String u, final float a, final float b, final float c, final float d) { GL20.glUniform4f(loc(u), a, b, c, d); return this; }

    /** An array of floats, or (2) of pairs of floats. */
    public Program fa(final String u, final float[] v) { GL20.glUniform1fv(loc(u), v); return this; }
    public Program fa2(final String u, final float[] v) { GL20.glUniform2fv(loc(u), v); return this; }

    public Program m4(final String u, final Matrix4f m) {
        try (MemoryStack st = MemoryStack.stackPush()) {
            final FloatBuffer fb = st.mallocFloat(16);
            m.get(fb);
            GL20.glUniformMatrix4fv(loc(u), false, fb);
        }
        return this;
    }

    public void delete() {
        GL20.glDeleteProgram(id);
    }
}
