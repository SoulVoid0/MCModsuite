package dev.soulvoid.terravasta.gametest;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid = "terravasta", value = Dist.CLIENT)
public final class AutoTestNeoForge {
    @SubscribeEvent
    public static void screen(final ScreenEvent.Init.Post e) { AutoTestClient.onScreen(e.getScreen()); }

    @SubscribeEvent
    public static void frame(final RenderFrameEvent.Post e) { AutoTestClient.onFrame(); }

    @SubscribeEvent
    public static void tick(final ClientTickEvent.Post e) { AutoTestClient.onTick(); }
}
