package dev.soulvoid.terravasta.gametest;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
//#if MC >= 12005
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

@EventBusSubscriber(modid = "terravasta", value = Dist.CLIENT)
//#else
//$$import net.neoforged.fml.common.Mod.EventBusSubscriber;
//$$import net.neoforged.neoforge.event.TickEvent;
//$$
//$$@EventBusSubscriber(modid = "terravasta", value = Dist.CLIENT)
//#endif
public final class AutoTestNeoForge {
    @SubscribeEvent
    public static void screen(final ScreenEvent.Init.Post e) { AutoTestClient.onScreen(e.getScreen()); }

//#if MC >= 12005
    @SubscribeEvent
    public static void frame(final RenderFrameEvent.Post e) { AutoTestClient.onFrame(); }

    @SubscribeEvent
    public static void tick(final ClientTickEvent.Post e) { AutoTestClient.onTick(); }

    // chunk life on both sides, for AutoTestClient.chunkCheck
    @SubscribeEvent
    public static void sent(final net.neoforged.neoforge.event.level.ChunkWatchEvent.Sent e) { AutoTestClient.trace(dev.soulvoid.terravasta.Mc.chunkX(e.getPos()), dev.soulvoid.terravasta.Mc.chunkZ(e.getPos()), "sent"); }

    @SubscribeEvent
    public static void unwatch(final net.neoforged.neoforge.event.level.ChunkWatchEvent.UnWatch e) { AutoTestClient.trace(dev.soulvoid.terravasta.Mc.chunkX(e.getPos()), dev.soulvoid.terravasta.Mc.chunkZ(e.getPos()), "unwatch"); }

    @SubscribeEvent
    public static void load(final net.neoforged.neoforge.event.level.ChunkEvent.Load e) {
        if (e.getLevel().isClientSide()) AutoTestClient.trace(dev.soulvoid.terravasta.Mc.chunkX(e.getChunk().getPos()), dev.soulvoid.terravasta.Mc.chunkZ(e.getChunk().getPos()), "cload");
    }

    @SubscribeEvent
    public static void unload(final net.neoforged.neoforge.event.level.ChunkEvent.Unload e) {
        if (e.getLevel().isClientSide()) AutoTestClient.trace(dev.soulvoid.terravasta.Mc.chunkX(e.getChunk().getPos()), dev.soulvoid.terravasta.Mc.chunkZ(e.getChunk().getPos()), "cunload");
    }
//#else
//$$    @SubscribeEvent
//$$    public static void frame(final TickEvent.RenderTickEvent e) { if (e.phase == TickEvent.Phase.END) AutoTestClient.onFrame(); }
//$$
//$$    @SubscribeEvent
//$$    public static void tick(final TickEvent.ClientTickEvent e) { if (e.phase == TickEvent.Phase.END) AutoTestClient.onTick(); }
//#endif
}
