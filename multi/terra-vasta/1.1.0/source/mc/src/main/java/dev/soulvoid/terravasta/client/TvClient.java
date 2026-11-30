package dev.soulvoid.terravasta.client;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.weather.LocalWeather;

/** Client side shared by all loaders; each loader registers the key and calls these from its events. */
public final class TvClient {

    public static final KeyMapping SPOOKY_KEY = new KeyMapping("key.terravasta.spooky", InputConstants.Type.KEYSYM,
        GLFW.GLFW_KEY_UNKNOWN, "key.categories.terravasta");

    public static void init() {
        LocalWeather.clientRain = ClientWeather::rain;
    }

    public static void tick() {
        ClientWeather.tick();
        while (SPOOKY_KEY.consumeClick()) {
            final boolean on = !Config.SPOOKY.get();
            Config.SPOOKY.set(on);
            Config.saveClient();
            final Minecraft mc = Minecraft.getInstance();
            if (mc.player != null)
                mc.player.displayClientMessage(Component.literal("Spooky mode " + (on ? "on" : "off")), true);
        }
    }

    public static void loggedOut() {
        TvClientState.clear();
        TvRenderer.INSTANCE.reset();
    }

    private TvClient() {}
}
