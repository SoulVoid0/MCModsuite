package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.Holder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

import dev.soulvoid.terravasta.worldgen.SharedSections;

/**
 * Sections made of a single block (all air, all stone, all water) and sections of a single biome share one container
 * per block / biome instead of each holding their own. A tall world has thousands of these per chunk column, so this
 * cuts memory several times over. Block containers are copy-on-write: the first real change gives the section its own.
 * Biome containers are never changed in place by Minecraft (it always builds a new one), so sharing them is safe.
 */
@Mixin(LevelChunkSection.class)
public abstract class SectionSharingMixin implements dev.soulvoid.terravasta.worldgen.SharedSection {

    @Override
    public boolean terravasta$isShared() {
        return terravasta$shared;
    }

    @Shadow private short nonEmptyBlockCount;
    @Shadow private short tickingBlockCount;
    @Shadow private short tickingFluidCount;

    @Override
    public void terravasta$install(final PalettedContainer<BlockState> c, final short nonEmpty, final short tickingBlocks,
        final short tickingFluids) {
        states = c;
        terravasta$shared = false;
        nonEmptyBlockCount = nonEmpty;
        tickingBlockCount = tickingBlocks;
        tickingFluidCount = tickingFluids;
    }

    @Shadow @Final @Mutable private PalettedContainer<BlockState> states;
    @Shadow private PalettedContainerRO<Holder<Biome>> biomes;

    @Unique private boolean terravasta$shared;
    @Unique private boolean terravasta$skipRelease;

    @Unique
    private void terravasta$share() {
        final PalettedContainer<BlockState> s = SharedSections.states(states);
        if (s != null) {
            states = s;
            terravasta$shared = true;
        }
        biomes = SharedSections.biomes(biomes);
    }

    @Unique
    private void terravasta$own() {
        if (terravasta$shared) {
            states = states.recreate(); // single-valued, so this is an exact copy (copy() keeps the old resize callback)
            terravasta$shared = false;
        }
    }

//#if MC >= 12000
    @Inject(method = "<init>(Lnet/minecraft/world/level/chunk/PalettedContainer;Lnet/minecraft/world/level/chunk/PalettedContainerRO;)V", at = @At("TAIL"))
//#else
//$$    @Inject(method = "<init>(ILnet/minecraft/world/level/chunk/PalettedContainer;Lnet/minecraft/world/level/chunk/PalettedContainerRO;)V", at = @At("TAIL"))
//#endif
    private void terravasta$init(final CallbackInfo ci) {
        terravasta$share();
    }

//#if MC >= 12109
    @Inject(method = "<init>(Lnet/minecraft/world/level/chunk/PalettedContainerFactory;)V", at = @At("TAIL"))
//#elseif MC >= 12000
//$$    @Inject(method = "<init>(Lnet/minecraft/core/Registry;)V", at = @At("TAIL"))
//#else
//$$    @Inject(method = "<init>(ILnet/minecraft/core/Registry;)V", at = @At("TAIL"))
//#endif
    private void terravasta$initEmpty(final CallbackInfo ci) {
        terravasta$share();
    }

    @Inject(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;",
        at = @At("HEAD"), cancellable = true)
    private void terravasta$cow(final int x, final int y, final int z, final BlockState state, final boolean locks,
        final CallbackInfoReturnable<BlockState> cir) {
        if (!terravasta$shared)
            return;
        if (states.get(x, y, z) == state) {
            cir.setReturnValue(state);
            return;
        }
        terravasta$own();
    }

    @Inject(method = "acquire", at = @At("HEAD"), cancellable = true)
    private void terravasta$acquire(final CallbackInfo ci) {
        if (terravasta$shared) {
            terravasta$skipRelease = true;
            ci.cancel();
        }
    }

    @Inject(method = "release", at = @At("HEAD"), cancellable = true)
    private void terravasta$release(final CallbackInfo ci) {
        if (terravasta$skipRelease) {
            terravasta$skipRelease = false;
            ci.cancel();
        }
    }

    @Inject(method = "read", at = @At("HEAD"))
    private void terravasta$readHead(final FriendlyByteBuf buf, final CallbackInfo ci) {
        if (terravasta$shared) {
            states = states.recreate();
            terravasta$shared = false;
        }
    }

    @Inject(method = "read", at = @At("TAIL"))
    private void terravasta$readTail(final FriendlyByteBuf buf, final CallbackInfo ci) {
        terravasta$share();
    }

//#if MC >= 11904
    @Inject(method = {"readBiomes", "fillBiomesFromNoise"}, at = @At("TAIL"))
//#else
//$$    @Inject(method = "fillBiomesFromNoise", at = @At("TAIL"))
//#endif
    private void terravasta$biomes(final CallbackInfo ci) {
        biomes = SharedSections.biomes(biomes);
    }
}
