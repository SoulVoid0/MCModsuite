package dev.soulvoid.terravasta.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

import dev.soulvoid.terravasta.TerraVasta;

@Mod(value = TerraVasta.MOD_ID, dist = Dist.CLIENT)
public final class TerraVastaNeoForgeClient {

    public TerraVastaNeoForgeClient(final IEventBus modBus, final ModContainer container) {
        TvClient.init();
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> e.register(TvClient.SPOOKY_KEY));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> TvClient.tick());
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> TvClient.loggedOut());
    }
}
