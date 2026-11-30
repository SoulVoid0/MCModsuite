package dev.soulvoid.terravasta;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.MapCodec;
import org.slf4j.Logger;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.registries.DeferredRegister;

import dev.soulvoid.terravasta.net.TvNetwork;
import dev.soulvoid.terravasta.weather.LocalWeather;
import dev.soulvoid.terravasta.worldgen.TerrainDensity;

@Mod(TerraVasta.MOD_ID)
public final class TerraVasta {

    public static final String MOD_ID = "terravasta";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static final DeferredRegister<MapCodec<? extends DensityFunction>> DENSITY_TYPES =
        DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, MOD_ID);

    static {
        DENSITY_TYPES.register("terrain", () -> TerrainDensity.MAP_CODEC);
    }

    public TerraVasta(final IEventBus modBus, final ModContainer container) {
        DENSITY_TYPES.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, Config.COMMON_SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, Config.CLIENT_SPEC);
        modBus.addListener(TvNetwork::register);
        TvNetwork.init();
        LocalWeather.init();
    }
}
