package dev.soulvoid.terravasta.gametest;

import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

/** Registered from TerraVastaForge when the autotest property is set (EventBus 7 has no annotation scan here). */
public final class AutoTestForge {
    public static void init() {
        if (!FMLEnvironment.dist.isClient() || !Boolean.getBoolean("terravasta.autotest"))
            return;
        ScreenEvent.Init.Post.BUS.addListener(e -> AutoTestClient.onScreen(e.getScreen()));
        TickEvent.RenderTickEvent.Post.BUS.addListener(e -> AutoTestClient.onFrame());
        TickEvent.ClientTickEvent.Post.BUS.addListener(e -> AutoTestClient.onTick());
    }

    private AutoTestForge() {}
}
