package dev.soulvoid.terravasta.client;

import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;

public final class TerraVastaForgeClient {

    public static void init(final IEventBus modBus) {
        TvClient.init();
        modBus.addListener((RegisterKeyMappingsEvent e) -> e.register(TvClient.SPOOKY_KEY));
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase == TickEvent.Phase.END)
                TvClient.tick();
        });
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> TvClient.loggedOut());
    }

    private TerraVastaForgeClient() {}
}
