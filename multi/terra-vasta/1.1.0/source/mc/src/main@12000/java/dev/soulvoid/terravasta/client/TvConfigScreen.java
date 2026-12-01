package dev.soulvoid.terravasta.client;

import java.util.List;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import dev.soulvoid.terravasta.Config;

/** In-game settings (mod menu "Config" button): every Terra Vasta option, a page at a time. Saved on Done. */
public final class TvConfigScreen extends Screen {

    private static final int ROWS = 8;
    private final Screen parent;
    private final List<Config.Value<?>> values = Config.all();
    private int page;

    public TvConfigScreen(final Screen parent) {
        super(Component.literal("Terra Vasta settings"));
        this.parent = parent;
    }

    private int pages() {
        return (values.size() + ROWS - 1) / ROWS;
    }

    @Override
    protected void init() {
        final int top = 40, rowH = 24;
        final int labelX = width / 2 - 200, widgetX = width / 2 + 40, widgetW = 160;
        for (int r = 0; r < ROWS; r++) {
            final int i = page * ROWS + r;
            if (i >= values.size())
                break;
            final Config.Value<?> v = values.get(i);
            final int y = top + r * rowH;
            addRenderableWidget(new StringWidget(labelX, y, widgetX - labelX - 8, 20, Component.literal(v.key()), font));
            final Tooltip tip = Tooltip.create(Component.literal(v.comment() + (v.client() ? "" : " (world / server option)")));
            if (v instanceof Config.Bool b) {
                final CycleButton<Boolean> btn = CycleButton.onOffBuilder(b.get())
                    .displayOnlyValue()
                    .create(widgetX, y, widgetW, 20, Component.literal(v.key()), (button, on) -> b.set(on));
                btn.setTooltip(tip);
                addRenderableWidget(btn);
            } else {
                final EditBox box = new EditBox(font, widgetX, y, widgetW, 20, Component.literal(v.key()));
                box.setMaxLength(24);
                box.setValue(String.valueOf(v.get()));
                box.setResponder(s -> box.setTextColor(v.setText(s) ? 0xE0E0E0 : 0xFF6060));
                box.setTooltip(tip);
                addRenderableWidget(box);
            }
        }
        addRenderableWidget(new StringWidget(0, 12, width, 12,
            Component.literal(title.getString() + "  (" + (page + 1) + "/" + pages() + ")"), font));
        final int by = height - 28;
        addRenderableWidget(Button.builder(Component.literal("<"), b -> { page = (page + pages() - 1) % pages(); rebuild(); })
            .bounds(width / 2 - 154, by, 40, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(width / 2 - 100, by, 200, 20).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> { page = (page + 1) % pages(); rebuild(); })
            .bounds(width / 2 + 114, by, 40, 20).build());
    }

    private void rebuild() {
        clearWidgets();
        init();
    }

//#if MC < 12002
//$$    @Override
//$$    public void render(final net.minecraft.client.gui.GuiGraphics g, final int mouseX, final int mouseY, final float partial) {
//$$        renderBackground(g);
//$$        super.render(g, mouseX, mouseY, partial);
//$$    }
//#endif

    @Override
    public void onClose() {
        Config.saveAll();
//#if MC >= 260300
        net.minecraft.client.Minecraft.getInstance().setScreenAndShow(parent);
//#else
//$$        net.minecraft.client.Minecraft.getInstance().setScreen(parent);
//#endif
    }
}
