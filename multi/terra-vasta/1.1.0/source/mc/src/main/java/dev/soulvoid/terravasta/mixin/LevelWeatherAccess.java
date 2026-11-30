package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.level.Level;

/** The raw global rain/thunder levels (getRainLevel is replaced by the local rain on the client). */
@Mixin(Level.class)
public interface LevelWeatherAccess {
    @Accessor("rainLevel")
    float terravasta$rainLevel();

    @Accessor("thunderLevel")
    float terravasta$thunderLevel();
}
