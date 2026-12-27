package dev.soulvoid.terravasta.client;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import dev.soulvoid.terravasta.TerraVasta;

@Mod(value = TerraVasta.MOD_ID, dist = Dist.CLIENT)

public final class TerraVastaNeoForgeClient {


    public TerraVastaNeoForgeClient(final IEventBus modBus, final ModContainer container) {
        init(modBus);
        // the mod list's "Config" button
        container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
            (net.neoforged.neoforge.client.gui.IConfigScreenFactory) (owner, parent) -> new TvConfigScreen(parent));
    }


    public static void init(final IEventBus modBus) {
        TvClient.init();
        dev.soulvoid.terravasta.client.paint.PaintClient.register(modBus);
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> e.register(TvClient.SPOOKY_KEY));

        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> TvClient.tick());






        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> TvClient.loggedOut());
    }
}
