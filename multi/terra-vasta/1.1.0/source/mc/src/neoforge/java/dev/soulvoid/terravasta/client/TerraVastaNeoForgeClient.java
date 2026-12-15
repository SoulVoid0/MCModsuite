package dev.soulvoid.terravasta.client;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
//#if MC >= 12005
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import dev.soulvoid.terravasta.TerraVasta;

@Mod(value = TerraVasta.MOD_ID, dist = Dist.CLIENT)
//#endif
public final class TerraVastaNeoForgeClient {

//#if MC >= 12005
    public TerraVastaNeoForgeClient(final IEventBus modBus, final ModContainer container) {
        init(modBus);
        // the mod list's "Config" button
        container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
            (net.neoforged.neoforge.client.gui.IConfigScreenFactory) (owner, parent) -> new TvConfigScreen(parent));
    }

//#endif
    public static void init(final IEventBus modBus) {
        TvClient.init();
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> e.register(TvClient.SPOOKY_KEY));
//#if MC >= 12005
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> TvClient.tick());
//#else
//$$        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.TickEvent.ClientTickEvent.class, e -> {
//$$            if (e.phase == net.neoforged.neoforge.event.TickEvent.Phase.END)
//$$                TvClient.tick();
//$$        });
//#endif
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> TvClient.loggedOut());
    }
}
