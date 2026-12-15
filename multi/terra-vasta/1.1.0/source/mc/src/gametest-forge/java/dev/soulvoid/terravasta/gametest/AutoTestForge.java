package dev.soulvoid.terravasta.gametest;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "terravasta", value = Dist.CLIENT)
public final class AutoTestForge {
    @SubscribeEvent
    public static void screen(final ScreenEvent.Init.Post e) {
        org.slf4j.LoggerFactory.getLogger("AutoTestForge").info("[TV auto] screen {}", e.getScreen().getClass().getName());
        AutoTestClient.onScreen(e.getScreen());
    }

    @SubscribeEvent
    public static void frame(final TickEvent.RenderTickEvent e) { if (e.phase == TickEvent.Phase.END) AutoTestClient.onFrame(); }

    @SubscribeEvent
    public static void tick(final TickEvent.ClientTickEvent e) { if (e.phase == TickEvent.Phase.END) AutoTestClient.onTick(); }
}
