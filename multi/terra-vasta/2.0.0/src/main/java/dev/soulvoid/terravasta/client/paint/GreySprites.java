package dev.soulvoid.terravasta.client.paint;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.MapCodec;

import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;

import dev.soulvoid.terravasta.TerraVasta;

/**
 * Every wooden texture there is, of any mod or resource pack, once more in light grey, so that paint on it has its own
 * colour and the grain still shows. Named {@code terravasta:grey/<namespace>/<path>}.
 */
public final class GreySprites implements SpriteSource {

    public static final GreySprites INSTANCE = new GreySprites();
    public static final MapCodec<GreySprites> CODEC = MapCodec.unit(INSTANCE);
    static SpriteSourceType type;

    static ResourceLocation grey(final ResourceLocation sprite) {
        return TerraVasta.id("grey/" + sprite.getNamespace() + "/" + sprite.getPath());
    }

    @Override
    public void run(final ResourceManager rm, final Output out) {
        final FileToIdConverter files = new FileToIdConverter("textures/block", ".png");
        for (final Map.Entry<ResourceLocation, Resource> e : files.listMatchingResources(rm).entrySet()) {
            final String p = e.getKey().getPath();
            if (!p.contains("plank") && !p.contains("_log") && !p.contains("_stem") && !p.contains("_wood") && !p.contains("bamboo_block") && !p.contains("hyphae"))
                continue;
            final ResourceLocation id = grey(TEXTURE_ID_CONVERTER.fileToId(e.getKey()));
            final Resource r = e.getValue();
            out.add(id, loader -> load(id, r));
        }
    }

    // nullable
    private static SpriteContents load(final ResourceLocation id, final Resource r) {
        try (InputStream in = r.open()) {
            final NativeImage src = NativeImage.read(in);
            final int w = src.getWidth(), h = Math.min(src.getHeight(), w); // the first frame of what moves
            final NativeImage img = new NativeImage(w, h, false);
            float sum = 0f;
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                    sum += light(src.getPixelRGBA(x, y));
            final float mean = Math.max(1f, sum / (w * h));
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    // the mean near white, the grain a little softer than in the wood
                    final int c = src.getPixelRGBA(x, y), v = Math.max(0, Math.min(255, Math.round(222f * (1f + 0.75f * (light(c) / mean - 1f)))));
                    img.setPixelRGBA(x, y, c & 0xff000000 | v << 16 | v << 8 | v);
                }
            src.close();
            return new SpriteContents(id, new FrameSize(w, h), img, ResourceMetadata.EMPTY);
        } catch (final IOException | RuntimeException e) {
            TerraVasta.LOGGER.warn("[Terra Vasta] no paintable version of {}: {}", id, e.toString());
            return null;
        }
    }

    private static float light(final int c) {
        return 0.3f * (c & 255) + 0.59f * (c >> 8 & 255) + 0.11f * (c >> 16 & 255);
    }

    @Override
    public SpriteSourceType type() {
        return type;
    }
}
