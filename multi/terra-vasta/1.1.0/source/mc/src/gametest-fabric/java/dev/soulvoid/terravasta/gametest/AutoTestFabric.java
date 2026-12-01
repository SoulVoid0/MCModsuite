package dev.soulvoid.terravasta.gametest;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
//#if MC >= 260100
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
//#elseif MC >= 12109
//$$import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
//#else
//$$import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
//#endif
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;

public final class AutoTestFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> AutoTestClient.onScreen(screen));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> AutoTestClient.onTick());
//#if MC >= 260100
        LevelRenderEvents.END_MAIN.register(ctx -> AutoTestClient.onFrame());
//#elseif MC >= 12109
//$$        WorldRenderEvents.END_MAIN.register(ctx -> AutoTestClient.onFrame());
//#else
//$$        WorldRenderEvents.LAST.register(ctx -> AutoTestClient.onFrame());
//#endif
    }
}
