package dev.soulvoid.terravasta;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.soulvoid.terravasta.platform.Platform;
import dev.soulvoid.terravasta.weather.LocalWeather;

/** Shared entry point; each loader calls {@link #init} from its own mod class. */
public final class TerraVasta {

    public static final String MOD_ID = "terravasta";
    public static final Logger LOGGER = LoggerFactory.getLogger("Terra Vasta");

    private static Platform platform;

    public static void init(final Platform p) {
        platform = p;
        Config.load(p.configDir());
        LocalWeather.init();
    }

    public static net.minecraft.resources.ResourceLocation id(final String path) {
        return id(MOD_ID, path);
    }

    public static net.minecraft.resources.ResourceLocation id(final String ns, final String path) {
//#if MC >= 12100
        return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ns, path);
//#else
        return new net.minecraft.resources.ResourceLocation(ns, path);
//#endif
    }

    public static Platform platform() {
        return platform;
    }

    private TerraVasta() {}
}
