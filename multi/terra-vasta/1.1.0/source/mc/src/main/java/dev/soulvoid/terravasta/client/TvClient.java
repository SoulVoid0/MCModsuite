package dev.soulvoid.terravasta.client;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.weather.LocalWeather;

/** Client side shared by all loaders; each loader registers the key and calls these from its events. */
public final class TvClient {

//#if MC >= 260300
    public static final KeyMapping SPOOKY_KEY = new KeyMapping("key.terravasta.spooky", InputConstants.Type.KEYBOARD,
        InputConstants.UNKNOWN.getValue(), KeyMapping.Category.register(dev.soulvoid.terravasta.TerraVasta.id("terravasta")));
//#elseif MC >= 12109
//$$    public static final KeyMapping SPOOKY_KEY = new KeyMapping("key.terravasta.spooky", InputConstants.Type.KEYSYM,
//$$        InputConstants.UNKNOWN.getValue(), KeyMapping.Category.register(dev.soulvoid.terravasta.TerraVasta.id("terravasta")));
//#else
//$$    public static final KeyMapping SPOOKY_KEY = new KeyMapping("key.terravasta.spooky", InputConstants.Type.KEYSYM,
//$$        InputConstants.UNKNOWN.getValue(), "key.categories.terravasta");
//#endif

    public static void init() {
        LocalWeather.clientRain = ClientWeather::rain;
    }

    public static void tick() {
        ClientWeather.tick();
        DynamicLights.tick();
        OceanSounds.tick();
        while (SPOOKY_KEY.consumeClick()) {
            final boolean on = !Config.SPOOKY.get();
            Config.SPOOKY.set(on);
            Config.saveClient();
            ClientMc.actionBar(Component.literal("Spooky mode " + (on ? "on" : "off")));
        }
    }

    public static void loggedOut() {
        TvClientState.clear();
        dev.soulvoid.terravasta.net.TvClientBuilds.clear();
        TvRenderer.INSTANCE.reset();
    }

    private TvClient() {}
}
