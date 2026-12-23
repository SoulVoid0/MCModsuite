package dev.soulvoid.terravasta.mixin;

import java.util.Map;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.server.level.ChunkTaskPriorityQueueSorter;

/** For worldgen.Heading. */
@Mixin(ChunkTaskPriorityQueueSorter.class)
public interface ChunkTaskSorterAccessor {
    @Accessor("queues")
    Map<?, ?> terravasta$queues();
}
