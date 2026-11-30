package dev.soulvoid.terravasta.client;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.weather.LocalWeather;

@Mod(value = TerraVasta.MOD_ID, dist = Dist.CLIENT)
public final class TerraVastaClient {

    public static final KeyMapping SPOOKY_KEY = new KeyMapping("key.terravasta.spooky", InputConstants.Type.KEYSYM,
        GLFW.GLFW_KEY_UNKNOWN, "key.categories.terravasta");

    public TerraVastaClient(final IEventBus modBus, final ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> e.register(SPOOKY_KEY));
        LocalWeather.clientRain = ClientWeather::rain;
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, TvRenderer.INSTANCE::onStage);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> tick());
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> {
            TvClientState.clear();
            TvRenderer.INSTANCE.reset();
        });
        NeoForge.EVENT_BUS.addListener(ViewportEvent.RenderFog.class, TerraVastaClient::fog);
        NeoForge.EVENT_BUS.addListener(ViewportEvent.ComputeFogColor.class, TerraVastaClient::fogColor);
    }

    private static void tick() {
        ClientWeather.tick();
        while (SPOOKY_KEY.consumeClick()) {
            final boolean on = !Config.SPOOKY.get();
            Config.SPOOKY.set(on);
            Config.CLIENT_SPEC.save();
            final Minecraft mc = Minecraft.getInstance();
            if (mc.player != null)
                mc.player.displayClientMessage(Component.literal("Spooky mode " + (on ? "on" : "off")), true);
        }
    }

    /** Vanilla's distance fog would cut the world off at the render distance: move it out to the far terrain. */
    private static void fog(final ViewportEvent.RenderFog e) {
        if (!TvRenderer.INSTANCE.lodActive() || !Config.get(Config.PUSH_VANILLA_FOG, true))
            return;
        if (e.getType() != FogType.NONE)
            return;
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && (mc.player.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
            || mc.player.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS)))
            return;
        if (e.getMode() == net.minecraft.client.renderer.FogRenderer.FogMode.FOG_SKY)
            return;
        e.setNearPlaneDistance(Config.get(Config.LOD_DISTANCE, 32768) * 0.9f);
        e.setFarPlaneDistance(Config.get(Config.LOD_DISTANCE, 32768) * 1.6f);
        e.setCanceled(true);
    }

    private static void fogColor(final ViewportEvent.ComputeFogColor e) {
        // keep vanilla's fog colour: it is also the colour under water/lava and in blindness
    }
}
