package dev.soulvoid.terravasta.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.core.weather.WeatherField;
import dev.soulvoid.terravasta.weather.LocalWeather;

/** Rain strength the client uses (sky darkening, rain drawn around you, sounds): the local rain where you are. */
public final class ClientWeather {

    private static float prev, cur, prevCloud, curCloud;
    private static boolean active;

    public static void tick() {
        final Minecraft mc = Minecraft.getInstance();
        final ClientLevel level = mc.level;
        final WeatherField f = level == null ? null : LocalWeather.field(level);
        active = f != null;
        LocalWeather.clientOverride = active;
        if (!active)
            return;
        final Vec3 p = mc.gameRenderer.getMainCamera().getPosition();
        final float target = f.rain((int) Math.floor(p.x), (int) Math.floor(p.z), level.getGameTime(), dev.soulvoid.terravasta.weather.LocalWeather.globalRain(level),
            dev.soulvoid.terravasta.weather.LocalWeather.globalThunder(level), Config.showers());
        prev = cur;
        cur += (target - cur) * 0.05f;
        final float cloud = f.cloud((int) Math.floor(p.x), (int) Math.floor(p.z), level.getGameTime(), dev.soulvoid.terravasta.weather.LocalWeather.globalRain(level), dev.soulvoid.terravasta.weather.LocalWeather.globalThunder(level));
        prevCloud = curCloud;
        curCloud += (cloud - curCloud) * 0.03f;
    }

    /** How overcast it is where you are (0..1); greys the sky under thick cloud even where it is dry. */
    public static float overcast(final float pt) {
        return prevCloud + (curCloud - prevCloud) * pt;
    }

    public static float rain(final float pt) {
        return prev + (cur - prev) * pt;
    }

    public static boolean active() {
        return active;
    }

    private ClientWeather() {}
}
