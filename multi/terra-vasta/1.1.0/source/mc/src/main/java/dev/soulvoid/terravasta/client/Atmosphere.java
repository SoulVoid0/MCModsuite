package dev.soulvoid.terravasta.client;

import org.joml.Vector3f;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;

/** Sun, light and fog colours for a frame (Java side of sky.glsl). */
public final class Atmosphere {

    public final Vector3f sun = new Vector3f();
    public final Vector3f moon = new Vector3f();
    /** Direction of the main light (sun by day, moon by night). */
    public final Vector3f light = new Vector3f();
    public final Vector3f sunColor = new Vector3f();
    public final Vector3f ambient = new Vector3f();
    public final Vector3f fog = new Vector3f();
    public float day, rain, stars, moonPhase, haze;

    public void update(final ClientLevel level, final float pt, final float spooky, final float localRain) {
        final float a = ClientMc.sunAngle(level, pt);
        sun.set(-Mth.sin(a), Mth.cos(a), 0.0f).normalize();
        // tilt the sun path a little so shadows are not exactly east-west
        sun.set(sun.x, sun.y, sun.y * 0.18f).normalize();
        moon.set(sun).negate();
        rain = localRain;
        day = smooth(-0.12f, 0.22f, sun.y);
        stars = (1f - smooth(-0.25f, 0.05f, sun.y));
        moonPhase = ClientMc.moonPhase(level, pt) / 8f;
        if (sun.y > 0.0f) {
            light.set(sun);
        } else {
            light.set(moon);
        }
        final float low = smooth(0.0f, 0.35f, sun.y);
        final float sunI = day * (1f - rain * 0.75f);
        sunColor.set(lerp(1.0f, 1.0f, low), lerp(0.45f, 0.95f, low), lerp(0.22f, 0.86f, low)).mul(1.25f * sunI);
        if (sun.y <= 0.0f)
            sunColor.set(0.10f, 0.12f, 0.18f).mul(1f - rain * 0.8f);
        ambient.set(lerp(0.06f, 0.52f, day), lerp(0.07f, 0.58f, day), lerp(0.11f, 0.68f, day)).mul(1f - rain * 0.35f);
        horizon(fog);
        haze = (1f / 42000f) * (1f + rain * 4f) * (1f + spooky * 7f);
        if (spooky > 0f) {
            final float l = fog.x * 0.3f + fog.y * 0.59f + fog.z * 0.11f;
            fog.set(lerp(fog.x, l * 0.8f, spooky * 0.6f), lerp(fog.y, l * 0.92f, spooky * 0.6f), lerp(fog.z, l * 0.9f, spooky * 0.6f))
                .mul(1f - spooky * 0.6f);
            sunColor.mul(1f - spooky * 0.5f);
            ambient.mul(1f - spooky * 0.45f);
        }
    }

    /** Horizon colour (same model as sky.glsl, looking at the horizon away from the sun glow). */
    private void horizon(final Vector3f out) {
        final float s = sun.y;
        final float d = smooth(-0.18f, 0.25f, s);
        final float sunset = (1f - smooth(0.02f, 0.38f, Math.abs(s - 0.03f))) * smooth(-0.25f, -0.02f, s);
        out.set(lerp(0.035f, 0.68f, d), lerp(0.045f, 0.80f, d), lerp(0.09f, 0.95f, d));
        out.set(lerp(out.x, 1.0f, sunset * 0.5f), lerp(out.y, 0.52f, sunset * 0.5f), lerp(out.z, 0.24f, sunset * 0.5f));
        final float g = 0.15f + 0.85f * d;
        out.set(lerp(out.x, 0.42f * g, rain * 0.75f), lerp(out.y, 0.44f * g, rain * 0.75f), lerp(out.z, 0.47f * g, rain * 0.75f));
    }

    static float smooth(final float e0, final float e1, final float x) {
        float t = (x - e0) / (e1 - e0);
        t = t < 0 ? 0 : (t > 1 ? 1 : t);
        return t * t * (3 - 2 * t);
    }

    static float lerp(final float a, final float b, final float t) {
        return a + (b - a) * t;
    }
}
