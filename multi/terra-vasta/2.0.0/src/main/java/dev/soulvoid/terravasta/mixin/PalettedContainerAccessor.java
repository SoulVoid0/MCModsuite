package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.util.ThreadingDetector;
import net.minecraft.world.level.chunk.PalettedContainer;

@Mixin(PalettedContainer.class)
public interface PalettedContainerAccessor {
    @Mutable
    @Accessor("threadingDetector")
    void terravasta$setThreadingDetector(ThreadingDetector detector);





    @Accessor("registry")
    net.minecraft.core.IdMap<Object> terravasta$registry();

    @Accessor("strategy")
    PalettedContainer.Strategy terravasta$strategy();

}
