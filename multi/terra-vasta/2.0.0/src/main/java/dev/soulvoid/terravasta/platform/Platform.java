package dev.soulvoid.terravasta.platform;

import java.nio.file.Path;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;

import dev.soulvoid.terravasta.net.WorldInfo;

/** What differs between Fabric, Forge and NeoForge. */
public interface Platform {

    String loader();

    boolean isModLoaded(String modId);

    Path configDir();

    /** Sends the world info to a player who has the mod (does nothing for vanilla clients). */
    void sendWorldInfo(ServerPlayer player, WorldInfo info);

    /** Sends the weather clock to a player who has the mod. */
    void sendWeather(ServerPlayer player, dev.soulvoid.terravasta.net.WeatherPayload weather);

    /** Sends what players have built to a player who has the mod (loaders without it: nothing). */
    default void sendFarBuilds(final ServerPlayer player, final dev.soulvoid.terravasta.net.FarBuildsPayload builds) {}

    /** A chunk was restored from a delta save: load loader-specific chunk data (attachments) and fire chunk-load events. */
    void deltaChunkLoaded(ServerLevel level, LevelChunk chunk, CompoundTag tag);
}
