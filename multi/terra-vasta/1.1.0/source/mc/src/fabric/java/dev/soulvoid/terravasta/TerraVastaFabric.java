package dev.soulvoid.terravasta;

import java.lang.reflect.Method;
import java.nio.file.Path;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;

import dev.soulvoid.terravasta.net.TvNetwork;
import dev.soulvoid.terravasta.net.WorldInfo;
import dev.soulvoid.terravasta.platform.Platform;
import dev.soulvoid.terravasta.worldgen.TerrainDensity;

public final class TerraVastaFabric implements ModInitializer, Platform {

    @Override
    public void onInitialize() {
        TerraVasta.init(this);
        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, ResourceLocation.fromNamespaceAndPath(TerraVasta.MOD_ID, "terrain"),
            TerrainDensity.MAP_CODEC);
        PayloadTypeRegistry.playS2C().register(WorldInfo.TYPE, WorldInfo.CODEC);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> TvNetwork.send(handler.player));
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> TvNetwork.send(player));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> TvNetwork.send(newPlayer));
    }

    @Override
    public String loader() {
        return "fabric";
    }

    @Override
    public boolean isModLoaded(final String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public void sendWorldInfo(final ServerPlayer player, final WorldInfo info) {
        if (ServerPlayNetworking.canSend(player, WorldInfo.TYPE))
            ServerPlayNetworking.send(player, info);
    }

    private static Method readAttachments;
    private static boolean attachmentsLooked;

    @Override
    public void deltaChunkLoaded(final ServerLevel level, final LevelChunk chunk, final CompoundTag tag) {
        // Fabric API data attachments are read by its own ChunkSerializer hook, which a regenerated chunk skips
        if (!attachmentsLooked) {
            attachmentsLooked = true;
            try {
                final Class<?> c = Class.forName("net.fabricmc.fabric.impl.attachment.AttachmentTargetImpl");
                for (final Method m : c.getMethods())
                    if (m.getName().equals("fabric_readAttachmentsFromNbt") && m.getParameterCount() == 2)
                        readAttachments = m;
            } catch (final ClassNotFoundException ignored) {
            }
        }
        if (readAttachments != null && readAttachments.getDeclaringClass().isInstance(chunk)) {
            try {
                readAttachments.invoke(chunk, tag, level.registryAccess());
            } catch (final ReflectiveOperationException | RuntimeException e) {
                TerraVasta.LOGGER.warn("[Terra Vasta] could not restore Fabric attachments of {}: {}", chunk.getPos(), e.toString());
            }
        }
    }
}
