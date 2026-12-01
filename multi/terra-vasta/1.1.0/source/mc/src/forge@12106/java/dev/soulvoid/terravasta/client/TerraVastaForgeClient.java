package dev.soulvoid.terravasta.client;

import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;

public final class TerraVastaForgeClient {

    public static void init(final net.minecraftforge.eventbus.api.bus.BusGroup modBus) {
        TvClient.init();
//#if MC >= 260100
        RegisterKeyMappingsEvent.BUS.addListener(e -> e.register(TvClient.SPOOKY_KEY));
//#else
//$$        RegisterKeyMappingsEvent.getBus(modBus).addListener(e -> e.register(TvClient.SPOOKY_KEY));
//#endif
        TickEvent.ClientTickEvent.Post.BUS.addListener(e -> TvClient.tick());
        ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(e -> TvClient.loggedOut());
    }

    private TerraVastaForgeClient() {}
}
