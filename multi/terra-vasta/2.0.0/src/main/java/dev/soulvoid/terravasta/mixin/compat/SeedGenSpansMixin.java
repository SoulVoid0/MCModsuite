package dev.soulvoid.terravasta.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

import dev.soulvoid.terravasta.client.SeedGenHelp;

/** A column of land as Voxy SeedGen hands it to its writers, for {@link SeedGenHelp#build}. */
@Pseudo
@Mixin(targets = "mobius.voxyseedgen.terrain.ColumnSpans", remap = false)
public abstract class SeedGenSpansMixin implements SeedGenHelp.Spans {

    @Shadow(remap = false) public abstract int count();
    @Shadow(remap = false) public abstract int bottom(int i);
    @Shadow(remap = false) public abstract int top(int i);
    @Shadow(remap = false) public abstract BlockState state(int i);
    @Shadow(remap = false) public abstract Holder<Biome> biome(int i);
    @Shadow(remap = false) public abstract int light(int i);
    @Shadow(remap = false) public abstract void clear();
    @Shadow(remap = false) public abstract void add(int bottom, int top, BlockState state, Holder<Biome> biome, int blockLight, int skyLight);

    @Override public int terravasta$count() { return count(); }
    @Override public int terravasta$bottom(final int i) { return bottom(i); }
    @Override public int terravasta$top(final int i) { return top(i); }
    @Override public BlockState terravasta$state(final int i) { return state(i); }
    @Override public Holder<Biome> terravasta$biome(final int i) { return biome(i); }
    @Override public int terravasta$light(final int i) { return light(i); }
    @Override public void terravasta$clear() { clear(); }

    @Override
    public void terravasta$add(final int bottom, final int top, final BlockState state, final Holder<Biome> biome, final int light) {
        add(bottom, top, state, biome, light >> 4 & 15, light & 15);
    }
}
