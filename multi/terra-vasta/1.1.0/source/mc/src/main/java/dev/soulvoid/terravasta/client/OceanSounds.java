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
import net.minecraft.world.level.biome.Biome;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.TerraVasta;

/**
 * Ocean moods, like the cave noises: now and then, out on or in the ocean, a far sound comes out of the deep (whale
 * calls, groans, cracks). In a frozen ocean the ice sometimes sings: the falling "pew" chirps of real ice sheets.
 * Client only; the sounds come from a direction around the player, some way off.
 */
public final class OceanSounds {

    private static final ResourceLocation OCEAN = TerraVasta.id("ambient.ocean");
    private static final ResourceLocation ICE = TerraVasta.id("ambient.ice_sing");

    /** Chance per tick (about once every 4 minutes at sea, once a minute and a half on a frozen sea). */
    private static final float OCEAN_CHANCE = 1f / 4800f, ICE_CHANCE = 1f / 1800f;
    /** Least ticks between two sounds of a kind. */
    private static final int OCEAN_GAP = 1800, ICE_GAP = 400;

    private static int oceanWait, iceWait;

    public static void tick() {
        final Minecraft mc = Minecraft.getInstance();
        final LocalPlayer p = mc.player;
        if (mc.level == null || p == null || mc.isPaused() || !Config.get(Config.OCEAN_SOUNDS, true))
            return;
        if (oceanWait > 0)
            oceanWait--;
        if (iceWait > 0)
            iceWait--;
        if (mc.level.getGameTime() % 10 != 0) // looked at every half second; chances scaled to match
            return;
        final BlockPos pos = p.blockPosition();
        final Holder<Biome> biome = mc.level.getBiome(pos);
        if (!biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_DEEP_OCEAN))
            return;
        final boolean onIce = mc.level.getBlockState(pos.below()).is(BlockTags.ICE);
        final boolean atSea = p.isInWater() || p.getVehicle() instanceof Boat || onIce;
        if (!atSea)
            return;
        final RandomSource r = p.getRandom();
        final boolean frozen = biome.value().coldEnoughToSnow(pos) || onIce;
        if (frozen && iceWait == 0 && r.nextFloat() < ICE_CHANCE * 10f) {
            play(mc, ICE, 0.75f, 0.85f + r.nextFloat() * 0.3f, 12 + r.nextInt(24), r);
            iceWait = ICE_GAP;
        } else if (oceanWait == 0 && r.nextFloat() < OCEAN_CHANCE * 10f) {
            play(mc, OCEAN, 0.9f, 0.8f + r.nextFloat() * 0.3f, 16 + r.nextInt(32), r);
            oceanWait = OCEAN_GAP;
        }
    }

    /** Plays a sound from a random direction this many blocks away (a little below, out of the water). */
    private static void play(final Minecraft mc, final ResourceLocation id, final float vol, final float pitch, final int dist,
                             final RandomSource r) {
        final double a = r.nextDouble() * Math.PI * 2;
        final LocalPlayer p = mc.player;
        final double x = p.getX() + Math.cos(a) * dist, z = p.getZ() + Math.sin(a) * dist, y = p.getY() - 2 - r.nextInt(6);
        mc.getSoundManager().play(new SimpleSoundInstance(id, SoundSource.AMBIENT, vol, pitch, r, false, 0,
            SoundInstance.Attenuation.NONE, x, y, z, false));
    }

    private OceanSounds() {}
}
