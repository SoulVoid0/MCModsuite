package dev.soulvoid.terravasta.gametest;

import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

/** Registered from TerraVastaForge when the autotest property is set (EventBus 7 has no annotation scan here). */
public final class AutoTestForge {
    public static void init() {
        if (!FMLEnvironment.dist.isClient() || !Boolean.getBoolean("terravasta.autotest"))
            return;
//#if MC >= 12106
        ScreenEvent.Init.Post.BUS.addListener(e -> AutoTestClient.onScreen(e.getScreen()));
        TickEvent.RenderTickEvent.Post.BUS.addListener(e -> AutoTestClient.onFrame());
        TickEvent.ClientTickEvent.Post.BUS.addListener(e -> AutoTestClient.onTick());
//#else
//$$        // Forge 55 opens the first screen before the game bus starts, so the tick also offers the open screen
//$$        final net.minecraftforge.eventbus.api.IEventBus bus = net.minecraftforge.common.MinecraftForge.EVENT_BUS;
//$$        final net.minecraftforge.eventbus.api.EventPriority p = net.minecraftforge.eventbus.api.EventPriority.NORMAL;
//$$        bus.addListener(p, false, ScreenEvent.Init.Post.class, e -> AutoTestClient.onScreen(e.getScreen()));
//#if MC >= 12003
//$$        bus.addListener(p, false, TickEvent.RenderTickEvent.Post.class, e -> AutoTestClient.onFrame());
//$$        bus.addListener(p, false, TickEvent.ClientTickEvent.Post.class, e -> {
//#else
//$$        bus.addListener(p, false, TickEvent.RenderTickEvent.class, e -> { if (e.phase == TickEvent.Phase.END) AutoTestClient.onFrame(); });
//$$        bus.addListener(p, false, TickEvent.ClientTickEvent.class, e -> {
//$$            if (e.phase != TickEvent.Phase.END)
//$$                return;
//#endif
//$$            final net.minecraft.client.gui.screens.Screen screen = net.minecraft.client.Minecraft.getInstance().screen;
//$$            if (screen != null)
//$$                AutoTestClient.onScreen(screen);
//$$            AutoTestClient.onTick();
//$$        });
//#endif
    }

    private AutoTestForge() {}
}
