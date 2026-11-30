package dev.soulvoid.terravasta.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.net.WorldInfo;

public final class TerraVastaFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        TvClient.init();
        KeyBindingHelper.registerKeyBinding(TvClient.SPOOKY_KEY);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> TvClient.tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> TvClient.loggedOut());
//#if MC >= 12005
        ClientPlayNetworking.registerGlobalReceiver(WorldInfo.TYPE, (payload, ctx) -> ctx.client().execute(() -> TvClientState.accept(payload)));
//#else
//$$        ClientPlayNetworking.registerGlobalReceiver(WorldInfo.ID, (client, handler, buf, sender) -> {
//$$            final WorldInfo info = WorldInfo.read(buf);
//$$            client.execute(() -> TvClientState.accept(info));
//$$        });
//#endif
    }
}
