package dev.soulvoid.terravasta.client;

import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;

public final class TerraVastaForgeClient {

//#if MC >= 12106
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
//#else
//$$    public static void init(final net.minecraftforge.eventbus.api.IEventBus modBus) {
//$$        TvClient.init();
//$$        final net.minecraftforge.eventbus.api.EventPriority p = net.minecraftforge.eventbus.api.EventPriority.NORMAL;
//$$        modBus.addListener(p, false, RegisterKeyMappingsEvent.class, e -> e.register(TvClient.SPOOKY_KEY));
//#if MC >= 12003
//$$        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(p, false, TickEvent.ClientTickEvent.Post.class, e -> TvClient.tick());
//#else
//$$        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(p, false, TickEvent.ClientTickEvent.class, e -> { if (e.phase == TickEvent.Phase.END) TvClient.tick(); });
//#endif
//$$        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(p, false, ClientPlayerNetworkEvent.LoggingOut.class, e -> TvClient.loggedOut());
//$$    }
//#endif

    private TerraVastaForgeClient() {}
}
