package dev.soulvoid.terravasta.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import dev.soulvoid.terravasta.core.weather.WeatherField;
import dev.soulvoid.terravasta.weather.LocalWeather;

/** Rain strength the client uses (sky darkening, rain drawn around you, sounds): the local rain where you are. */
public final class ClientWeather {

    private static float prev, cur, prevCloud, curCloud, prevStorm, curStorm;
    private static double prevClock, curClock;
    private static boolean active;

    public static void tick() {
        final Minecraft mc = Minecraft.getInstance();
        final ClientLevel level = mc.level;
        final WeatherField f = level == null ? null : LocalWeather.field(level);
        active = f != null;
        LocalWeather.clientOverride = active;
        if (level == null)
            return;
        // clouds of other worlds go by the time of day as well: they stand when it does
        final double clock = active ? LocalWeather.clock(level) : level.getDayTime();
        prevClock = Math.abs(clock - curClock) > 5.0 ? clock : curClock;
        curClock = clock;
        if (!active)
            return;
        final Vec3 p = ClientMc.cameraPos();
        final int x = Mth.floor(p.x), z = Mth.floor(p.z);
        prev = cur;
        cur += (LocalWeather.rainAt(level, f, x, z) - cur) * 0.05f;
        prevStorm = curStorm;
        curStorm += (LocalWeather.stormAt(level, f, x, z) - curStorm) * 0.05f;
        prevCloud = curCloud;
        curCloud += (LocalWeather.cloudAt(level, f, x, z) - curCloud) * 0.03f;
    }

    /** The weather clock between two ticks, for drawing. */
    public static double clock(final float pt) {
        return prevClock + (curClock - prevClock) * pt;
    }

    /** How overcast it is where you are (0..1); greys the sky under thick cloud even where it is dry. */
    public static float overcast(final float pt) {
        return prevCloud + (curCloud - prevCloud) * pt;
    }

    public static float rain(final float pt) {
        return prev + (cur - prev) * pt;
    }

    /** As Level#getThunderLevel: the thunder as a share of the rain, before that is multiplied in. */
    public static float thunder(final float pt) {
        return (prevStorm + (curStorm - prevStorm) * pt) * rain(pt);
    }

    public static boolean active() {
        return active;
    }

    private ClientWeather() {}
}
