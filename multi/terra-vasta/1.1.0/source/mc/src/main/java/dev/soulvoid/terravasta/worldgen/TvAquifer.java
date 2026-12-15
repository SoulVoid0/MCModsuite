package dev.soulvoid.terravasta.worldgen;


import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
//#if MC < 260300
//$$import net.minecraft.world.level.levelgen.DensityFunction;
//#endif

import dev.soulvoid.terravasta.core.noise.Noise;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;

/**
 * Replaces Minecraft's aquifer for Terra Vasta terrain. Vanilla's would fill every air pocket below Y -54 with lava
 * (that is where the 2000-block oceans are) and is far too slow for 4000-tall columns.
 * <ul>
 *   <li>Open water: below sea level and above the terrain is sea water, and so are pockets just under the sea floor.</li>
 *   <li>Caves stay dry, with lava pools only in the last 40 blocks above the bottom.</li>
 *   <li>Solid blocks: deepslate below Y 0 (mixed in up to Y 8, like vanilla) and a bedrock floor. Done here because
 *       running vanilla's surface rule over 4000 blocks per column is very slow.</li>
 * </ul>
 */
public final class TvAquifer implements Aquifer {

    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState LAVA = Blocks.LAVA.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState();
    private static final BlockState BEDROCK = Blocks.BEDROCK.defaultBlockState();

    private final TerrainModel model;
    private final int sea, minY;

    public TvAquifer(final TerrainModel model) {
        this.model = model;
        this.sea = model.settings.seaLevel();
        this.minY = model.settings.minY();
    }

    // nullable
    @Override
//#if MC >= 260300
    public BlockState computeSubstance(final int bx, final int y, final int bz, final double density) {
//#else
//$$    public BlockState computeSubstance(final DensityFunction.FunctionContext ctx, final double density) {
//$$        final int y = ctx.blockY(), bx = ctx.blockX(), bz = ctx.blockZ();
//#endif
        if (density > 0.0) {
            if (y >= 8)
                return null; // default block (stone); ore veins may still apply
            final int x = bx, z = bz;
            if (y < minY + 5) {
                if (y == minY || (Noise.hash3(model.s ^ 0xbed, x, y, z) & 7) < (minY + 5 - y) * 8 / 5)
                    return BEDROCK;
            }
            if (y < 0)
                return DEEPSLATE;
            return (Noise.hash3(model.s ^ 0xdee, x, y, z) & 7) >= y ? DEEPSLATE : null;
        }
        final int x = bx, z = bz;
        if (y >= sea) {
            // lakes and ponds above sea level (shape 2 worlds): still water up to the lake's level, and in any pocket
            // just under its bed so the bed never leaks into a cave
            if (model.settings.continental()) {
                final dev.soulvoid.terravasta.core.terrain.Column c = model.column(x, z);
                if (y <= c.lakeLevel && y > c.height - 12f)
                    return WATER;
            }
            return AIR;
        }
        final float h = model.height(x, z);
        if (y > h || (h < sea + 2 && y > h - 48f))
            return WATER;
        return y < minY + 40 ? LAVA : AIR;
    }

    @Override
    public boolean shouldScheduleFluidUpdate() {
        return false;
    }
}
