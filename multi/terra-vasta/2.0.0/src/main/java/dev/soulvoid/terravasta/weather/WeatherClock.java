package dev.soulvoid.terravasta.weather;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.net.WeatherPayload;

/**
 * The weather of a world as the server keeps it: how far the clouds have come. The clock runs with the time of day, so
 * it stands while {@code doDaylightCycle} is off, and jumps ahead with a night slept through or {@code /time add}. Where
 * every cloud and shower is follows from it and the seed. Saved with the world; clients are told.
 */
public final class WeatherClock extends SavedData {

    private static final String NAME = "terravasta_weather";
    private static final int RESEND = 200;

    private long clock, day;

    /** Null if the level has no weather of its own. */
    // nullable
    public static WeatherClock of(final ServerLevel level) {
        if (LocalWeather.field(level) == null)
            return null;
        return level.getDataStorage().computeIfAbsent(new Factory<>(() -> {
            final WeatherClock c = new WeatherClock();
            c.clock = c.day = level.getDayTime();
            return c;
        }, (tag, regs) -> {
            final WeatherClock c = new WeatherClock();
            c.clock = tag.getLong("clock");
            c.day = tag.getLong("day");
            return c;
        }, null), NAME);
    }

    @Override
    public CompoundTag save(final CompoundTag tag, final HolderLookup.Provider regs) {
        tag.putLong("clock", clock);
        tag.putLong("day", day);
        return tag;
    }

    public long clock() {
        return clock;
    }

    /** How far the clock goes when the time of day goes from one value to another: on to the same hour if that is earlier. */
    public static long passed(final long from, final long to) {
        return to >= from ? to - from : Math.floorMod(to - from, 24000L);
    }

    public static void tick(final ServerLevel level) {
        final WeatherClock c = of(level);
        if (c == null)
            return;
        final long now = level.getDayTime(), dt = passed(c.day, now);
        final boolean jump = dt > 20 || now < c.day;
        if (now != c.day) {
            c.clock += dt;
            c.day = now;
            c.setDirty();
            LocalWeather.expire(level, dt);
        }
        if (jump || level.getGameTime() % RESEND == 0)
            for (final ServerPlayer p : level.players())
                c.send(p);
    }

    public void send(final ServerPlayer p) {
        TerraVasta.platform().sendWeather(p, new WeatherPayload(p.serverLevel().dimension().location(), clock, day));
    }
}
