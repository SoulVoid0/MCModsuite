package dev.soulvoid.terravasta.mixin;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mojang.datafixers.util.Either;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.ChunkTaskPriorityQueue;

import dev.soulvoid.terravasta.worldgen.Heading;

/** While a player moves fast, the chunks ahead leave the queue first (worldgen.Heading); otherwise nothing changes. */
@Mixin(ChunkTaskPriorityQueue.class)
public abstract class ChunkTaskQueueMixin<T> implements Heading.Queue {

    @Shadow @Final private List<Long2ObjectLinkedOpenHashMap<List<Optional<T>>>> taskQueue;
    @Shadow private volatile int firstQueue;
    @Shadow @Final private LongSet acquired;
    @Shadow @Final private int maxTasks;
    @Unique private volatile Heading terravasta$heading;

    @Shadow
    public abstract boolean hasWork();

    @Shadow
    private Runnable acquire(final long chunkPos) {
        throw new AssertionError();
    }

    @Override
    public void terravasta$heading(final Heading heading) {
        terravasta$heading = heading;
    }

    @Inject(method = "pop", at = @At("HEAD"), cancellable = true, require = 0)
    private void terravasta$aheadFirst(final CallbackInfoReturnable<Stream<Either<T, Runnable>>> cir) {
        final Heading heading = terravasta$heading;
        if (heading == null || !heading.moving() || acquired.size() >= maxTasks || !hasWork())
            return;
        int level = -1;
        long chunk = 0;
        double best = Double.MAX_VALUE;
        for (int i = firstQueue; i < taskQueue.size(); i++)
            for (final LongIterator it = taskQueue.get(i).keySet().iterator(); it.hasNext(); ) {
                final long c = it.nextLong();
                final double cost = heading.cost(c);
                if (cost < best) {
                    best = cost;
                    level = i;
                    chunk = c;
                }
            }
        if (level < 0)
            return;
        final List<Optional<T>> tasks = taskQueue.get(level).remove(chunk);
        while (hasWork() && taskQueue.get(firstQueue).isEmpty())
            firstQueue++;
        final long key = chunk;
        cir.setReturnValue(tasks.stream().map(t -> t.<Either<T, Runnable>>map(Either::left).orElseGet(() -> Either.right(acquire(key)))));
    }
}
