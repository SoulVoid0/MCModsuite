package dev.soulvoid.terravasta.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.server.level.ChunkTaskPriorityQueueSorter;
import net.minecraft.server.level.DistanceManager;

/** The queue that lets the chunks round the players start, a few at a time (worldgen.Heading). */
@Mixin(DistanceManager.class)
public interface DistanceManagerAccessor {
    @Accessor("ticketThrottler")
    ChunkTaskPriorityQueueSorter terravasta$throttler();
}
