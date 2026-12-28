package dev.soulvoid.terravasta.client.paint;

import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterSpriteSourceTypesEvent;

import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.paint.TvContent;

/** Everything of the painter's table that only a client has. */
public final class PaintClient {

    public static void register(final IEventBus bus) {
        bus.addListener(RegisterMenuScreensEvent.class, e -> e.register(TvContent.MENU.get(), PaintersScreen::new));
        bus.addListener(RegisterSpriteSourceTypesEvent.class, e -> GreySprites.type = e.register(TerraVasta.id("grey"), GreySprites.CODEC));
        bus.addListener(RegisterColorHandlersEvent.Item.class, e -> TvContent.BUCKETS.values()
            .forEach(b -> e.register((s, layer) -> layer == 1 ? 0xff000000 | b.get().rgb() : -1, b.get())));
        bus.addListener(ModelEvent.ModifyBakingResult.class, e -> e.getModels().replaceAll((id, m) -> painted(id) ? new PaintedModel(m) : m));
        bus.addListener(ModelEvent.BakingCompleted.class, e -> PaintedModel.clear());
    }

    private static boolean painted(final ModelResourceLocation id) {
        final ResourceLocation r = id.id();
        return r.getNamespace().equals(TerraVasta.MOD_ID) && r.getPath().startsWith("painted_");
    }

    private PaintClient() {}
}
