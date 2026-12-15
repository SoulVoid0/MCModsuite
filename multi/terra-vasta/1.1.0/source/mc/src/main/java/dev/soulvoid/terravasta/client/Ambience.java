package dev.soulvoid.terravasta.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.TerraVasta;

/**
 * Terra Vasta's ambience (1.7.0), in place of vanilla's cave noises: dripping water and distant echoes in caves, far
 * whale song in, on and around oceans, cracking, creaking and singing ice on frozen oceans, wind whistling on mountain
 * tops, owls and crickets on land at night, birds and leaves on land by day. Each kind has its own rare, random timing;
 * the sound comes from a direction around the player. Client only, every world.
 */
public final class Ambience {

    /** One kind of ambient sound: its event, chance per check (every 10 ticks), least ticks between two, distance. */
    private enum Kind {
        DRIP("ambient.cave.drip", 400, 100, 3, 10),
        ECHO("ambient.cave.echo", 1800, 900, 20, 40),
        WHALE("ambient.ocean.whale", 3000, 1200, 30, 60),
        ICE("ambient.ice", 800, 300, 10, 30),
        WIND("ambient.wind", 500, 240, 6, 14),
        NIGHT("ambient.night", 600, 200, 10, 28),
        DAY("ambient.day", 500, 160, 8, 24);

        final ResourceLocation id;
        final float chance;
        final int gap, near, far;
        int wait;

        Kind(final String event, final int meanTicks, final int gap, final int near, final int far) {
            this.id = TerraVasta.id(event);
            this.chance = 10f / meanTicks;
            this.gap = gap;
            this.near = near;
            this.far = far;
        }
    }

    public static void tick() {
        final Minecraft mc = Minecraft.getInstance();
        final LocalPlayer p = mc.player;
        if (mc.level == null || p == null || mc.isPaused() || !Config.get(Config.AMBIENCE, true))
            return;
        for (final Kind k : Kind.values())
            if (k.wait > 0)
                k.wait--;
        if (mc.level.getGameTime() % 10 != 0)
            return;
        final BlockPos pos = BlockPos.containing(p.getEyePosition());
        final int surface = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
        final boolean sky = mc.level.canSeeSky(pos);
        final boolean underground = !sky && mc.level.getBrightness(LightLayer.SKY, pos) <= 2 && pos.getY() < surface - 6;
        final RandomSource r = p.getRandom();
        if (underground) {
            roll(mc, Kind.DRIP, r, 2, 6);
            roll(mc, Kind.ECHO, r, -6, 6);
            return;
        }
        final Holder<Biome> biome = mc.level.getBiome(pos);
        final boolean ocean = biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_BEACH);
        final boolean onIce = mc.level.getBlockState(p.blockPosition().below()).is(BlockTags.ICE);
        if (ocean) {
            roll(mc, Kind.WHALE, r, -10, -3);
            if ((biome.value().coldEnoughToSnow(pos) || onIce) && (p.isInWater() || onIce || p.getVehicle() instanceof Boat))
                roll(mc, Kind.ICE, r, -2, 1);
            return;
        }
        if (sky && pos.getY() >= mc.level.getSeaLevel() + 140)
            roll(mc, Kind.WIND, r, 0, 4);
        if (mc.level.isRaining() || p.isUnderWater())
            return;
        final long time = mc.level.getDayTime() % 24000L;
        if (time >= 13000L && time < 23000L)
            roll(mc, Kind.NIGHT, r, 0, 6);
        else
            roll(mc, Kind.DAY, r, 1, 8);
    }

    private static void roll(final Minecraft mc, final Kind k, final RandomSource r, final int dyMin, final int dyMax) {
        if (k.wait > 0 || r.nextFloat() >= k.chance)
            return;
        k.wait = k.gap;
        final LocalPlayer p = mc.player;
        final double a = r.nextDouble() * Math.PI * 2;
        final double d = k.near + r.nextDouble() * (k.far - k.near);
        final double x = p.getX() + Math.cos(a) * d, z = p.getZ() + Math.sin(a) * d;
        final double y = p.getEyeY() + dyMin + r.nextDouble() * (dyMax - dyMin);
        mc.getSoundManager().play(new SimpleSoundInstance(k.id, SoundSource.AMBIENT, 1f, 0.9f + r.nextFloat() * 0.2f, r,
            false, 0, SoundInstance.Attenuation.NONE, x, y, z, false));
    }

    private Ambience() {}
}
