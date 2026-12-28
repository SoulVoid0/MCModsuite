package dev.soulvoid.terravasta.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import dev.soulvoid.terravasta.core.terrain.Column;
import dev.soulvoid.terravasta.core.terrain.Geo;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.worldgen.Sky;
import net.minecraft.world.level.levelgen.Heightmap;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.TerraVasta;

/**
 * Terra Vasta's ambience (1.7.1), recorded CC0 sounds in place of vanilla's cave noises (credits: SOUND_SOURCES.md).
 * Two layers: quiet looping beds that fade in and out with where the player is (cave air, shore waves, water passing a
 * boat, wind on exposed ridges, a day or night bed picked by biome), and rare random one-shots on top (cave drips,
 * distant cave echoes, far whale calls, low ice creaks with the odd sharper crack, owls). Under water the vanilla
 * underwater loop plays Terra Vasta's recordings instead (assets/minecraft/sounds.json). Everything sits on the
 * Ambient/Environment slider and well below gameplay sounds. Client only.
 */
public final class Ambience {

    /** A looping background layer. Its volume eases toward a target each tick; at zero it stops. */
    private enum Bed {
        CAVE("ambient.bed.cave", 0.35f),
        SHORE("ambient.bed.shore", 0.35f),
        BOAT("ambient.bed.boat", 0.3f),
        ICE("ambient.bed.ice", 0.3f),
        WIND("ambient.bed.wind", 0.4f),
        FOREST("ambient.bed.forest", 0.3f),
        MEADOW("ambient.bed.meadow", 0.28f),
        MARSH("ambient.bed.marsh", 0.28f),
        ALPINE("ambient.bed.alpine", 0.3f),
        CRICKETS("ambient.bed.crickets", 0.28f),
        FROGS("ambient.bed.frogs", 0.28f),
        NIGHT_QUIET("ambient.bed.night_quiet", 0.3f);

        final ResourceLocation id;
        final float max;
        float target;
        Loop sound;
        long started;

        Bed(final String event, final float max) {
            this.id = TerraVasta.id(event);
            this.max = max;
        }
    }

    /** One kind of one-shot: its event, mean ticks between plays, least ticks between two, distance, pitch. */
    private enum Shot {
        DRIP("ambient.cave.drip", 300, 60, 3, 12, 0.9f, 1.15f),
        ECHO("ambient.cave.echo", 1800, 700, 20, 40, 0.8f, 1.0f),
        WHALE("ambient.ocean.whale", 9000, 3600, 40, 80, 0.8f, 1.0f),
        CREAK("ambient.ice.creak", 500, 160, 8, 24, 0.75f, 0.95f),
        CRACK("ambient.ice.crack", 2400, 600, 10, 30, 0.95f, 1.1f),
        OWL("ambient.night.owl", 1600, 600, 16, 40, 0.95f, 1.05f);

        final ResourceLocation id;
        final float chance, lo, hi;
        final int gap, near, far;
        int wait;

        Shot(final String event, final int meanTicks, final int gap, final int near, final int far, final float lo,
            final float hi) {
            this.id = TerraVasta.id(event);
            this.chance = 10f / meanTicks;
            this.gap = gap;
            this.near = near;
            this.far = far;
            this.lo = lo;
            this.hi = hi;
        }
    }

    /** The playing sound of one bed: follows its bed's volume, never moves (it is heard everywhere around the player). */
    private static final class Loop extends AbstractTickableSoundInstance {
        private final Bed bed;
        private float level;

        Loop(final Bed bed) {
            super(SoundEvent.createVariableRangeEvent(bed.id), SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
            this.bed = bed;
            this.looping = true;
            this.delay = 0;
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.volume = 0.001f;
        }

        @Override
        public void tick() {
            final float goal = this.bed.target * this.bed.max;
            // About two seconds to fade fully in, three to fade out.
            this.level = goal > this.level ? Math.min(goal, this.level + this.bed.max / 40f)
                : Math.max(goal, this.level - this.bed.max / 60f);
            this.volume = Math.max(0.001f, this.level);
            if (this.level <= 0f && goal <= 0f)
                this.stop();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }

    public static void tick() {
        final Minecraft mc = Minecraft.getInstance();
        final LocalPlayer p = mc.player;
        if (mc.level == null || p == null || !Config.get(Config.AMBIENCE, true)) {
            stopAll(mc);
            return;
        }
        if (mc.isPaused())
            return;
        for (final Shot s : Shot.values())
            if (s.wait > 0)
                s.wait--;
        if (mc.level.getGameTime() % 10 == 0)
            decide(mc, p);
        for (final Bed b : Bed.values())
            if (b.target > 0f && (b.sound == null || b.sound.isStopped()
                || !mc.getSoundManager().isActive(b.sound) && mc.level.getGameTime() - b.started > 100)) {
                b.started = mc.level.getGameTime();
                b.sound = new Loop(b);
                mc.getSoundManager().play(b.sound);
            }
    }

    /** Works out, twice a second, which beds should be heard and rolls the one-shots. */
    private static void decide(final Minecraft mc, final LocalPlayer p) {
        for (final Bed b : Bed.values())
            b.target = 0f;
        final Level level = mc.level;
        if (!level.dimensionType().hasSkyLight())
            return;
        final RandomSource r = p.getRandom();
        final BlockPos pos = BlockPos.containing(p.getEyePosition());
        final int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
        final boolean sky = level.canSeeSky(pos);
        final int skyLight = level.getBrightness(LightLayer.SKY, pos);
        final boolean underwater = p.isEyeInFluid(FluidTags.WATER);

        // Caves: a faint bed of cave air, intermittent drips, distant echoes on their own clock.
        if (!sky && skyLight <= 2 && pos.getY() < surface - 6) {
            Bed.CAVE.target = 1f;
            if (!underwater) {
                roll(mc, Shot.DRIP, r, 1f, 2, 6);
                roll(mc, Shot.ECHO, r, 1f, -6, 6);
            }
            return;
        }

        final Holder<Biome> biome = level.getBiome(pos);
        final Geo geo = Sky.geo(level); // planet worlds have no biomes: the land and the climate say what is here
        final boolean ocean = geo != null ? sea(level, pos.getX(), pos.getZ()) : biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN);
        final boolean beach = biome.is(BiomeTags.IS_BEACH);
        final boolean freezing = !Sky.warm(level, biome.value(), pos);
        final boolean frozen = ocean && freezing;
        final boolean onIce = level.getBlockState(p.blockPosition().below()).is(BlockTags.ICE);
        final boolean boat = p.getVehicle() instanceof Boat;
        // Open water: the sea reaches out 12 blocks every way; otherwise near the sea is the shore.
        final boolean open = ocean && (boat || p.isInWater()) && waterAround(level, pos, 12);
        final boolean nearSea = ocean || beach || seaWithin(level, pos, 20);

        // Whales: very rare, barely audible, and fainter still above the water.
        if (ocean && pos.getY() < surface + 24)
            roll(mc, Shot.WHALE, r, underwater ? 0.5f : 0.25f, -12, -4);
        if (underwater)
            return; // the vanilla underwater loop carries the rest (it plays Terra Vasta's recordings)

        // Frozen oceans: a quiet bed under the ice, low creaks, now and then a sharper crack.
        if (frozen || onIce && nearSea) {
            Bed.ICE.target = 1f;
            roll(mc, Shot.CREAK, r, 1f, -3, 0);
            roll(mc, Shot.CRACK, r, 1f, -3, 0);
        } else if (open)
            Bed.BOAT.target = 1f;
        else if (nearSea && sky)
            Bed.SHORE.target = ocean || beach ? 1f : 0.6f;

        // Wind on exposed ridges: rises with height and openness, gone under cover.
        if (sky) {
            final float height = Mth.clamp((pos.getY() - (level.getSeaLevel() + 70)) / 70f, 0f, 1f);
            Bed.WIND.target = height * openness(level, pos);
        }

        if (ocean || !sky && skyLight < 10)
            return;
        // Land by day or night, picked by the biome. Rain hushes the animals.
        final float animals = level.isRaining() ? 0.35f : 1f;
        final long time = level.getDayTime() % 24000L;
        final boolean night = time >= 13000L && time < 23000L;
        final boolean cold = freezing;
        final boolean dry = geo != null ? geo.at(pos.getX(), pos.getZ()).rain < 330f && !cold : biome.is(BiomeTags.IS_BADLANDS) || biome.is(Biomes.DESERT);
        final boolean wet = biome.is(BiomeTags.IS_RIVER) || biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP) || waterAround(level, pos, 0) && !dry;
        final boolean forest = geo != null ? woods(level, pos) : biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA) || biome.is(BiomeTags.IS_JUNGLE);
        final boolean high = geo != null ? geo.metres(pos.getY()) > 1500f : biome.is(BiomeTags.IS_MOUNTAIN) || pos.getY() > level.getSeaLevel() + 90;
        if (night) {
            if (cold || high)
                Bed.NIGHT_QUIET.target = animals;
            else if (wet)
                Bed.FROGS.target = animals;
            else if (!dry || r.nextInt(3) == 0)
                Bed.CRICKETS.target = dry ? 0.5f * animals : animals;
            if (!dry && !level.isRaining() && forest)
                roll(mc, Shot.OWL, r, 1f, 2, 10);
        } else if (!dry) {
            if (wet)
                Bed.MARSH.target = animals;
            else if (cold || high)
                Bed.ALPINE.target = animals;
            else if (forest)
                Bed.FOREST.target = animals;
            else
                Bed.MEADOW.target = animals;
        }
    }

    /** True when the block at the surface is water at all four points this far away (0: just here, within 6). */
    private static boolean waterAround(final Level level, final BlockPos pos, final int d) {
        final int[][] at = d == 0 ? new int[][] { { 6, 0 }, { -6, 0 }, { 0, 6 }, { 0, -6 } }
            : new int[][] { { d, 0 }, { -d, 0 }, { 0, d }, { 0, -d } };
        int hits = 0;
        for (final int[] o : at) {
            final int x = pos.getX() + o[0], z = pos.getZ() + o[1];
            final BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
            if (level.getFluidState(top).is(FluidTags.WATER))
                hits++;
        }
        return d == 0 ? hits >= 1 : hits == 4;
    }

    /** Whether the sea is here (planet worlds). */
    private static boolean sea(final Level level, final int x, final int z) {
        final TerrainModel m = TvClientState.model(level.dimension().location());
        final Column c = m == null ? null : m.farColumn(x, z, 1024); // the bare land: cheap anywhere
        return c != null && c.continent < 0f && c.height < m.settings.seaLevel();
    }

    /** Whether trees stand on several sides. */
    private static boolean woods(final Level level, final BlockPos pos) {
        int trees = 0;
        for (int i = 0; i < 12; i++) {
            final double a = i * Math.PI / 6;
            final int d = i % 2 == 0 ? 7 : 15, x = pos.getX() + (int) (Math.cos(a) * d), z = pos.getZ() + (int) (Math.sin(a) * d);
            if (level.getBlockState(new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z)).is(BlockTags.LEAVES))
                trees++;
        }
        return trees >= 4;
    }

    /** True when an ocean or beach biome lies within this many blocks along the four directions. */
    private static boolean seaWithin(final Level level, final BlockPos pos, final int d) {
        final boolean planet = Sky.geo(level) != null;
        for (final int[] o : new int[][] { { d, 0 }, { -d, 0 }, { 0, d }, { 0, -d } }) {
            if (planet) {
                if (sea(level, pos.getX() + o[0], pos.getZ() + o[1]))
                    return true;
                continue;
            }
            final Holder<Biome> b = level.getBiome(pos.offset(o[0], 0, o[1]));
            if (b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_BEACH))
                return true;
        }
        return false;
    }

    /** 0 to 1: how much the player stands above the ground around them (a ridge or peak is 1, a hollow is 0). */
    private static float openness(final Level level, final BlockPos pos) {
        int above = 0;
        for (final int[] o : new int[][] { { 8, 0 }, { -8, 0 }, { 0, 8 }, { 0, -8 }, { 6, 6 }, { -6, -6 }, { 6, -6 }, { -6, 6 } }) {
            final int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX() + o[0], pos.getZ() + o[1]);
            if (h <= pos.getY())
                above++;
        }
        return Mth.clamp((above - 2) / 6f, 0f, 1f);
    }

    private static void roll(final Minecraft mc, final Shot s, final RandomSource r, final float volume, final int dyMin,
        final int dyMax) {
        if (s.wait > 0 || r.nextFloat() >= s.chance)
            return;
        s.wait = s.gap;
        final LocalPlayer p = mc.player;
        final double a = r.nextDouble() * Math.PI * 2;
        final double d = s.near + r.nextDouble() * (s.far - s.near);
        final double x = p.getX() + Math.cos(a) * d, z = p.getZ() + Math.sin(a) * d;
        final double y = p.getEyeY() + dyMin + r.nextDouble() * (dyMax - dyMin);
        mc.getSoundManager().play(new SimpleSoundInstance(s.id, SoundSource.AMBIENT, volume,
            s.lo + r.nextFloat() * (s.hi - s.lo), r, false, 0, SoundInstance.Attenuation.NONE, x, y, z, false));
    }

    private static void stopAll(final Minecraft mc) {
        for (final Bed b : Bed.values()) {
            b.target = 0f;
            if (b.sound != null) {
                mc.getSoundManager().stop(b.sound);
                b.sound = null;
            }
        }
    }

    private Ambience() {}
}
