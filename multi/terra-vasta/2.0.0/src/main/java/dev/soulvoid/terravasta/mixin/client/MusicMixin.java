package dev.soulvoid.terravasta.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;

import dev.soulvoid.terravasta.TerraVasta;

/**
 * Underground, the background music turns eerie (Terra Vasta's own quiet tracks, sounds.json music.eerie); on the
 * surface the vanilla choice stands, and every vanilla track is replaced with calm ones (assets/minecraft/sounds.json).
 */
@Mixin(Minecraft.class)
public abstract class MusicMixin {

    private static final Music TERRAVASTA$EERIE = new Music(Holder.direct(SoundEvent.createVariableRangeEvent(
        TerraVasta.id("music.eerie"))), 6000, 18000, false);

    @Inject(method = "getSituationalMusic", at = @At("RETURN"), cancellable = true, require = 0)
    private void terravasta$caveMusic(final CallbackInfoReturnable<Music> cir) {
        final Minecraft mc = (Minecraft) (Object) this;
        if (mc.player == null || mc.level == null || mc.screen instanceof net.minecraft.client.gui.screens.WinScreen)
            return;
        if (!mc.level.dimensionType().hasSkyLight())
            return;
        final BlockPos pos = BlockPos.containing(mc.player.getEyePosition());
        final int surface = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
        if (!mc.level.canSeeSky(pos) && mc.level.getBrightness(LightLayer.SKY, pos) <= 2 && pos.getY() < surface - 12)
            cir.setReturnValue(TERRAVASTA$EERIE);
    }
}
