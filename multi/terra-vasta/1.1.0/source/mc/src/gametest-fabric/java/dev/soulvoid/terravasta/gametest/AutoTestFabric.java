package dev.soulvoid.terravasta.gametest;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;

public final class AutoTestFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> AutoTestClient.onScreen(screen));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> AutoTestClient.onTick());
        WorldRenderEvents.LAST.register(ctx -> AutoTestClient.onFrame());
    }
}
