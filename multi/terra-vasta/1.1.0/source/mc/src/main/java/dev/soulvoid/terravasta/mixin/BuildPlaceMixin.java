package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;

import dev.soulvoid.terravasta.builds.Builds;

/** Records blocks players place, for the far terrain (builds.Builds). */
@Mixin(BlockItem.class)
public abstract class BuildPlaceMixin {

    @Inject(method = "placeBlock", at = @At("RETURN"))
    private void terravasta$recordBuild(final BlockPlaceContext ctx, final BlockState state, final CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() || ctx.getPlayer() == null || !(ctx.getLevel() instanceof ServerLevel level))
            return;
        final Builds b = Builds.of(level);
        if (b == null)
            return;
        final BlockPos pos = ctx.getClickedPos();
        b.placed(pos, level.getBlockState(pos));
        // the other half of doors, beds and tall blocks
        for (final BlockPos o : new BlockPos[] {pos.above(), pos.below(), pos.north(), pos.south(), pos.east(), pos.west()}) {
            final BlockState s = level.getBlockState(o);
            if (s.getBlock() == state.getBlock() && s != state && s.getBlock() != net.minecraft.world.level.block.Blocks.AIR
                && (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)
                    || s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.BED_PART)))
                b.placed(o, s);
        }
    }
}
