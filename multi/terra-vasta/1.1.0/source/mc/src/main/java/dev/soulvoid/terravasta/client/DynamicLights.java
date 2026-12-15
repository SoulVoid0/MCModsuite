package dev.soulvoid.terravasta.client;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.GlowSquid;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.TorchBlock;

import dev.soulvoid.terravasta.Config;

/**
 * Client-side moving light: glowing items held by any mob or player (torches, lanterns, glowstone, a lava bucket...),
 * glowing items lying on the ground, burning mobs, blazes, and a faint glow around glow squids. Each tick the sources
 * near the camera are collected; chunk sections around any source that moved or changed are redrawn. The light is
 * added where Minecraft reads a block's light for drawing (mixin.client.DynamicLightMixin), so it never touches the
 * world's real light and costs the server nothing. Torches, campfires and lava go out under water.
 */
public final class DynamicLights {

    /** Sources farther than this from the camera are ignored. */
    private static final double RANGE = 96.0;
    private static final int MAX_SOURCES = 64;

    /** x, y, z, level per source; replaced whole each tick, read by chunk-building threads. */
    private static volatile float[] sources = new float[0];
    /** Entity id -> block position (long) and level, of last tick. */
    private static Map<Integer, long[]> last = new HashMap<>();

    public static void tick() {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !Config.get(Config.DYNAMIC_LIGHTS, true)) {
            if (!last.isEmpty()) {
                for (final long[] v : last.values())
                    dirty(mc, v[0], (int) v[1]);
                last = new HashMap<>();
            }
            sources = new float[0];
            return;
        }
        final net.minecraft.world.phys.Vec3 cam = ClientMc.cameraPos();
        final float[] out = new float[MAX_SOURCES * 4];
        int n = 0;
        final Map<Integer, long[]> now = new HashMap<>();
        for (final Entity e : mc.level.entitiesForRendering()) {
            if (n >= MAX_SOURCES)
                break;
            if (e.distanceToSqr(cam) > RANGE * RANGE)
                continue;
            final int lum = luminance(e);
            if (lum <= 0)
                continue;
            final double x = e.getX(), y = e.getY() + e.getBbHeight() * 0.6, z = e.getZ();
            out[n * 4] = (float) x;
            out[n * 4 + 1] = (float) y;
            out[n * 4 + 2] = (float) z;
            out[n * 4 + 3] = lum;
            n++;
            now.put(e.getId(), new long[] {BlockPos.asLong(Mth.floor(x), Mth.floor(y), Mth.floor(z)), lum});
        }
        sources = java.util.Arrays.copyOf(out, n * 4);
        // redraw around every source that appeared, moved, changed or went away
        for (final Map.Entry<Integer, long[]> en : now.entrySet()) {
            final long[] was = last.get(en.getKey()), is = en.getValue();
            if (was != null && was[0] == is[0] && was[1] == is[1])
                continue;
            if (was != null)
                dirty(mc, was[0], (int) was[1]);
            dirty(mc, is[0], (int) is[1]);
        }
        for (final Map.Entry<Integer, long[]> en : last.entrySet())
            if (!now.containsKey(en.getKey()))
                dirty(mc, en.getValue()[0], (int) en.getValue()[1]);
        last = now;
    }

    private static void dirty(final Minecraft mc, final long pos, final int lum) {
        if (mc.levelRenderer == null)
            return;
        final int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
        final int r = lum + 1;
        for (int sx = SectionPos.blockToSectionCoord(x - r); sx <= SectionPos.blockToSectionCoord(x + r); sx++)
            for (int sy = SectionPos.blockToSectionCoord(y - r); sy <= SectionPos.blockToSectionCoord(y + r); sy++)
                for (int sz = SectionPos.blockToSectionCoord(z - r); sz <= SectionPos.blockToSectionCoord(z + r); sz++)
                    mc.levelRenderer.setSectionDirty(sx, sy, sz);
    }

    /** Dynamic block light at a block (0 to 15). Any thread. */
    public static int levelAt(final int x, final int y, final int z) {
        final float[] s = sources;
        if (s.length == 0)
            return 0;
        final float cx = x + 0.5f, cy = y + 0.5f, cz = z + 0.5f;
        float best = 0f;
        for (int i = 0; i < s.length; i += 4) {
            final float lum = s[i + 3];
            if (lum <= best)
                continue;
            final float dx = s[i] - cx, dy = s[i + 1] - cy, dz = s[i + 2] - cz;
            final float d2 = dx * dx + dy * dy + dz * dz;
            if (d2 >= lum * lum)
                continue;
            best = Math.max(best, lum - (float) Math.sqrt(d2));
        }
        return Math.min(15, (int) best);
    }

    public static int levelAt(final BlockPos p) {
        return levelAt(p.getX(), p.getY(), p.getZ());
    }

    /** A packed light value (block light << 4 | sky light << 20) with the dynamic light at pos added. */
    public static int addTo(final int packed, final BlockPos pos) {
        if (sources.length == 0)
            return packed;
        final int dyn = levelAt(pos);
        final int block = (packed >> 4) & 0xF;
        if (dyn <= block)
            return packed;
        return (packed & ~0xF0) | (dyn << 4);
    }

    private static int luminance(final Entity e) {
        if (e.isSpectator() || e.isInvisible() && !(e instanceof ItemEntity))
            return 0;
        int lum = 0;
        if (e.isOnFire() && !e.fireImmune())
            lum = 14;
        final boolean wet = e.isUnderWater() || e.isInWater() && e instanceof ItemEntity;
        if (e instanceof GlowSquid g)
            lum = Math.max(lum, g.getDarkTicksRemaining() > 0 ? 0 : 6);
        else if (e instanceof Blaze)
            lum = Math.max(lum, 10);
        if (e instanceof ItemEntity it)
            lum = Math.max(lum, item(it.getItem(), wet));
        else if (e instanceof LivingEntity le)
            lum = Math.max(lum, Math.max(item(le.getMainHandItem(), wet), item(le.getOffhandItem(), wet)));
        return lum;
    }

    /** Light of an item (as a block, or a few special items); flame-lit ones give none under water. */
    private static int item(final ItemStack st, final boolean wet) {
        if (st.isEmpty())
            return 0;
        if (st.is(Items.LAVA_BUCKET))
            return wet ? 0 : 15;
        if (st.is(Items.GLOW_BERRIES))
            return 10;
        if (st.is(Items.GLOW_INK_SAC) || st.is(Items.GLOWSTONE_DUST))
            return 6;
        if (st.is(Items.BLAZE_ROD) || st.is(Items.BLAZE_POWDER))
            return 8;
        if (st.is(Items.NETHER_STAR))
            return 12;
        if (st.getItem() instanceof BlockItem bi) {
            final Block b = bi.getBlock();
            if (wet && (b instanceof TorchBlock || b instanceof CampfireBlock))
                return 0;
            try {
                return b.defaultBlockState().getLightEmission();
            } catch (final RuntimeException ex) {
                return 0;
            }
        }
        return 0;
    }

    private DynamicLights() {}
}
