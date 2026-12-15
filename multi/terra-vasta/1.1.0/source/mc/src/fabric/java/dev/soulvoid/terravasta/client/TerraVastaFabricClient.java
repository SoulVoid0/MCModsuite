package dev.soulvoid.terravasta.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
//#if MC >= 260100
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
//#else
//$$import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
//#endif
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.net.WorldInfo;

public final class TerraVastaFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        TvClient.init();
//#if MC >= 260100
        KeyMappingHelper.registerKeyMapping(TvClient.SPOOKY_KEY);
//#else
//$$        KeyBindingHelper.registerKeyBinding(TvClient.SPOOKY_KEY);
//#endif
        ClientTickEvents.END_CLIENT_TICK.register(mc -> TvClient.tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> TvClient.loggedOut());
//#if MC >= 12005
        ClientPlayNetworking.registerGlobalReceiver(WorldInfo.TYPE, (payload, ctx) -> ctx.client().execute(() -> TvClientState.accept(payload)));
        ClientPlayNetworking.registerGlobalReceiver(dev.soulvoid.terravasta.net.FarBuildsPayload.TYPE,
            (payload, ctx) -> ctx.client().execute(() -> dev.soulvoid.terravasta.net.TvClientBuilds.accept(payload)));
//#else
//$$        ClientPlayNetworking.registerGlobalReceiver(WorldInfo.ID, (client, handler, buf, sender) -> {
//$$            final WorldInfo info = WorldInfo.read(buf);
//$$            client.execute(() -> TvClientState.accept(info));
//$$        });
//#endif
    }
}
