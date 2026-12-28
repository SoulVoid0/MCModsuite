package dev.soulvoid.terravasta.client.paint;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BannerPattern;

import dev.soulvoid.terravasta.paint.PaintData;
import dev.soulvoid.terravasta.paint.PaintData.Face;
import dev.soulvoid.terravasta.paint.PaintData.Look;
import dev.soulvoid.terravasta.paint.PaintData.Mode;
import dev.soulvoid.terravasta.paint.PaintersMenu;
import dev.soulvoid.terravasta.paint.PaintersTable;
import dev.soulvoid.terravasta.paint.TvContent;
import dev.soulvoid.terravasta.paint.Woods;

/** The painter's table: the block in the middle, to be turned and painted; paints and designs left, sides and patterns right. */
public final class PaintersScreen extends AbstractContainerScreen<PaintersMenu> {

    private static final int PX = 157, PY = 17, PW = 90, PH = 112; // the preview
    private static final int GX = 251, GY = 70, COLS = 5, ROWS = 4, CELL = 16; // the patterns
    private static final int SX = 31, SY = 46, SAVED_COLS = 6; // the designs on the paper
    private static final float SIZE = 46f;

    /** What each side is called: compass names if the block is locked, names from the front if it turns. */
    private static final String[] FIXED = {"down", "up", "north", "south", "west", "east"}, TURNED = {"bottom", "top", "front", "back", "right", "left"};

    private float yaw = 145f, pitch = 28f;
    private int side = Direction.NORTH.get3DDataValue(), scroll;
    private boolean turning, scrolling;
    private final List<Tool> tools = new ArrayList<>();

    public PaintersScreen(final PaintersMenu menu, final Inventory inv, final Component title) {
        super(menu, inv, title);
        imageWidth = 344;
        imageHeight = 229;
        titleLabelX = 9;
        inventoryLabelX = 173;
        inventoryLabelY = 137;
    }

    // ------------------------------------------------------------------ buttons

    /** A small button that may stay pressed, with words or a picture on it. */
    private final class Tool extends AbstractButton {
        private final Runnable act;
        private final BooleanSupplier on;
        // nullable
        private final Picture picture;

        Tool(final int x, final int y, final int w, final int h, final Component label, final Runnable act, final BooleanSupplier on, final Picture picture) {
            super(leftPos + x, topPos + y, w, h, label);
            this.act = act;
            this.on = on;
            this.picture = picture;
        }

        @Override
        public void onPress() {
            act.run();
        }

        @Override
        protected void renderWidget(final GuiGraphics g, final int mx, final int my, final float t) {
            final boolean down = on.getAsBoolean();
            final int x = getX(), y = getY(), x1 = x + width, y1 = y + height;
            g.fill(x, y, x1, y1, isHoveredOrFocused() ? 0xffffffff : 0xff000000);
            g.fill(x + 1, y + 1, x1 - 1, y1 - 1, !active ? 0xff5c5c5c : down ? 0xff4d7a4d : 0xff8b8b8b);
            if (active && !down) {
                g.fill(x + 1, y + 1, x1 - 1, y + 2, 0xffb8b8b8);
                g.fill(x + 1, y1 - 2, x1 - 1, y1 - 1, 0xff636363);
            }
            if (picture != null)
                picture.draw(g, x + 1, y + 1, width - 2, height - 2);
            else
                fit(g, getMessage(), x + width / 2f, y + height / 2f, width - 4, active ? 0xffffff : 0xa0a0a0, true);
        }

        @Override
        protected void updateWidgetNarration(final NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    /** Words around a point, smaller if there is no room for them. */
    private void fit(final GuiGraphics g, final Component t, final float cx, final float cy, final int room, final int color, final boolean shadow) {
        final int w = font.width(t);
        final float s = Math.min(1f, (float) room / w);
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0f);
        g.pose().scale(s, s, 1f);
        g.drawString(font, t, -w / 2, -4, color, shadow);
        g.pose().popPose();
    }

    private interface Picture {
        void draw(GuiGraphics g, int x, int y, int w, int h);
    }

    private static net.minecraft.network.chat.MutableComponent text(final String key, final Object... args) {
        return Component.translatable("terravasta.painters." + key, args);
    }

    private Tool tool(final int x, final int y, final int w, final int h, final String key, final Runnable act, final BooleanSupplier on, final Picture p) {
        final Tool t = new Tool(x, y, w, h, text(key), act, on, p);
        t.setTooltip(Tooltip.create(text(key + ".tip")));
        tools.add(t);
        return addRenderableWidget(t);
    }

    private Tool upright, save, all, wash, undo, mode;
    private final Tool[] faces = new Tool[6];

    @Override
    protected void init() {
        super.init();
        tools.clear();
        final BooleanSupplier no = () -> false;
        upright = tool(86, 21, 67, 16, "upright", () -> send(PaintersMenu.UPRIGHT, 0, 0), menu::upright, null);
        save = tool(8, 66, 20, 14, "save", () -> send(PaintersMenu.SAVE, 0, 0), no, null);
        wash = tool(34, 86, 36, 16, "wash", () -> send(PaintersMenu.WASH, 0, 0), no, null);
        all = tool(72, 86, 40, 16, "all", () -> send(PaintersMenu.ALL, 0, 0), no, null);
        tool(114, 86, 39, 16, "reset", () -> send(PaintersMenu.RESET, 0, 0), no, null);
        mode = tool(8, 106, 145, 16, "mode", () -> send(PaintersMenu.MODE, menu.design().mode().ordinal() + 1, 0), no, null);
        final int[] order = {1, 2, 5, 0, 3, 4}; // top front left / bottom back right
        for (int i = 0; i < 6; i++) {
            final int f = order[i];
            faces[f] = new Tool(GX + i % 3 * 28, 17 + i / 3 * 15, 28, 14, name(f), () -> pick(f), () -> side == f, null);
            addRenderableWidget(faces[f]);
        }
        for (final Look l : Look.values())
            tool(GX + l.ordinal() * 17, 49, 16, 16, "look." + l.getSerializedName(), () -> send(PaintersMenu.LOOK, side, l.ordinal()), () -> face().look() == l, (g, x, y, w, h) -> {
                final TextureAtlasSprite s = PaintedModel.sprite(Woods.of(base(), l), l == Look.END ? Direction.UP : Direction.NORTH);
                if (l == Look.SMOOTH) { // one board of it, as it will look
                    g.enableScissor(x, y, x + w, y + h);
                    for (int i = 0; i < 3; i++)
                        g.blit(x, y + i * 5 - 9, 0, w, 14, s);
                    g.disableScissor();
                } else
                    g.blit(x, y, 0, w, h, s);
                if (face().look() == l)
                    g.renderOutline(x, y, w, h, 0xffffffff);
            });
        undo = tool(GX, 135, 84, 11, "undo", () -> send(PaintersMenu.UNDO_PATTERN, side, 0), no, null);
    }

    private void send(final int op, final int a, final int b) {
        if (minecraft != null && minecraft.gameMode != null)
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, PaintersMenu.op(op, a, b));
    }

    private Face face() {
        return menu.design().faces().get(side);
    }

    private net.minecraft.world.level.block.Block base() {
        final ItemStack in = menu.getSlot(PaintersMenu.IN).getItem();
        if (in.isEmpty())
            return menu.design().base();
        final PaintData old = in.get(TvContent.PAINT.get());
        return old != null ? old.base() : Woods.base(in);
    }

    private Component name(final int face) {
        return text("side." + (menu.design().mode() == Mode.LOCKED ? FIXED : TURNED)[face]);
    }

    /** Chooses a side and turns the block until it can be seen. */
    private void pick(final int face) {
        side = face;
        switch (Direction.from3DDataValue(face)) {
            case UP -> pitch = 60f;
            case DOWN -> pitch = -60f;
            case NORTH -> look(155f);
            case SOUTH -> look(-25f);
            case EAST -> look(-115f);
            case WEST -> look(65f);
        }
    }

    private void look(final float at) {
        yaw = at;
        pitch = 25f;
    }

    @Override
    protected void containerTick() {
        final PaintData d = menu.design();
        final boolean brush = menu.brushColor() != PaintData.BARE;
        final Woods.Shape s = menu.shape();
        upright.active = s != Woods.Shape.PLANKS;
        save.active = !menu.getSlot(PaintersMenu.PAPER).getItem().isEmpty() && menu.saved().size() < PaintersTable.SAVED && !menu.saved().contains(d);
        wash.active = brush;
        all.active = brush;
        undo.active = !face().layers().isEmpty();
        mode.setMessage(Component.translatable("terravasta.paint.mode." + d.mode().getSerializedName()));
        mode.setTooltip(Tooltip.create(Component.translatable("terravasta.paint.mode." + d.mode().getSerializedName() + ".tip").append("\n").append(text("mode.tip"))));
        for (int i = 0; i < 6; i++)
            faces[i].setMessage(name(i));
    }

    // ------------------------------------------------------------------ the block in the middle

    private Quaternionf turn() {
        return new Quaternionf().rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw));
    }

    /** Where a point of the block is on the screen; z is larger the nearer it is. */
    private Vector3f at(final Quaternionf q, final float x, final float y, final float z) {
        final Vector3f v = q.transform(new Vector3f(x - 0.5f, y - 0.5f, z - 0.5f)).mul(SIZE);
        v.x += leftPos + PX + PW / 2f;
        v.y = topPos + PY + PH / 2f - v.y;
        return v;
    }

    private Vector3f corner(final Quaternionf q, final int i) {
        return at(q, i & 1, i >> 1 & 1, i >> 2);
    }

    private static boolean near(final Quaternionf q, final Direction d) {
        return q.transform(new Vector3f(d.getStepX(), d.getStepY(), d.getStepZ())).z > 0.12f;
    }

    /** The corner under the mouse (the nearest to the eye), or -1. */
    private int cornerAt(final double mx, final double my) {
        final Quaternionf q = turn();
        int best = -1;
        for (int i = 0; i < 8; i++) {
            final Vector3f v = corner(q, i);
            if (Math.abs(v.x - mx) <= 5 && Math.abs(v.y - my) <= 5 && (best < 0 || v.z > corner(q, best).z))
                best = i;
        }
        return best;
    }

    private static final int[][] RING = {{0, 1, 5, 4}, {2, 3, 7, 6}, {0, 1, 3, 2}, {4, 5, 7, 6}, {0, 2, 6, 4}, {1, 3, 7, 5}};

    /** The side under the mouse, or -1. */
    private int sideAt(final double mx, final double my) {
        final Quaternionf q = turn();
        for (int f = 0; f < 6; f++) {
            if (!near(q, Direction.from3DDataValue(f)))
                continue;
            int left = 0, right = 0;
            for (int i = 0; i < 4; i++) {
                final Vector3f a = corner(q, RING[f][i]), b = corner(q, RING[f][i + 1 & 3]);
                if ((b.x - a.x) * (my - a.y) - (b.y - a.y) * (mx - a.x) > 0)
                    left++;
                else
                    right++;
            }
            if (left == 0 || right == 0)
                return f;
        }
        return -1;
    }

    private void block(final GuiGraphics g, final float cx, final float cy, final float size, final Quaternionf q, final Woods.Shape shape, final PaintData d) {
        final PoseStack pose = g.pose();
        g.flush();
        pose.pushPose();
        pose.translate(cx, cy, 120f);
        pose.scale(size, -size, size);
        pose.mulPose(q);
        pose.translate(-0.5f, -0.5f, -0.5f);
        Lighting.setupFor3DItems();
        final VertexConsumer vc = g.bufferSource().getBuffer(Sheets.translucentCullBlockSheet());
        for (final BakedQuad b : PaintedModel.all(PaintedModel.itemState(TvContent.block(shape)), d))
            vc.putBulkData(pose.last(), b, 1f, 1f, 1f, 1f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, true);
        g.flush();
        pose.popPose();
    }

    private void preview(final GuiGraphics g, final int mx, final int my) {
        final int x = leftPos + PX, y = topPos + PY;
        g.fill(x, y, x + PW, y + PH, 0xff373737);
        g.fill(x + 1, y + 1, x + PW - 1, y + PH - 1, 0xff22262c);
        final PaintData d = menu.design().withBase(base());
        final Quaternionf q = turn();
        g.enableScissor(x + 1, y + 1, x + PW - 1, y + PH - 1);
        block(g, x + PW / 2f, y + PH / 2f, SIZE, q, menu.shape(), d);
        g.pose().pushPose();
        g.pose().translate(0f, 0f, 220f);
        final int hot = turning ? -1 : cornerAt(mx, my);
        for (int i = 0; i < 8; i++) {
            final Vector3f v = corner(q, i);
            final int c = d.corners().get(i), px = Math.round(v.x), py = Math.round(v.y), r = i == hot ? 4 : 3;
            final boolean front = v.z > -SIZE * 0.45f;
            if (!front && i != hot)
                continue;
            g.fill(px - r, py - r, px + r, py + r, i == hot ? 0xffffffff : 0xff000000);
            g.fill(px - r + 1, py - r + 1, px + r - 1, py + r - 1, c == PaintData.BARE ? 0xffb0a080 : 0xff000000 | c);
        }
        // the name of every side that can be seen, on the side
        for (int f = 0; f < 6; f++) {
            final Direction n = Direction.from3DDataValue(f);
            if (!near(q, n))
                continue;
            // at the lower edge of the sides, where it hides little of what is printed on them
            final Vector3f v = at(q, 0.5f + 0.5f * n.getStepX(), n.getStepY() == 0 ? 0.08f : 0.5f + 0.5f * n.getStepY(), 0.5f + 0.5f * n.getStepZ());
            final Component t = name(f);
            final int w = Math.round(font.width(t) * 0.75f), tx = Math.round(v.x - w / 2f), ty = Math.round(v.y - 4);
            g.fill(tx - 1, ty, tx + w + 1, ty + 8, f == side ? 0xd0305030 : 0x90000000);
            fit(g, t, tx + w / 2f, ty + 4, w, f == side ? 0xffffff80 : 0xffffffff, false);
        }
        g.pose().popPose();
        g.disableScissor();
    }

    // ------------------------------------------------------------------ the rest

    private List<Holder.Reference<BannerPattern>> patterns() {
        return registry().holders().toList();
    }

    private Registry<BannerPattern> registry() {
        return menu.player().level().registryAccess().registryOrThrow(Registries.BANNER_PATTERN);
    }

    private int rows() {
        return (patterns().size() + COLS - 1) / COLS;
    }

    private int patternAt(final double mx, final double my) {
        final int c = (int) Math.floor((mx - leftPos - GX) / CELL), r = (int) Math.floor((my - topPos - GY) / CELL), i = (r + scroll) * COLS + c;
        return c < 0 || c >= COLS || r < 0 || r >= ROWS || i >= patterns().size() ? -1 : i;
    }

    private int savedAt(final double mx, final double my) {
        final int c = (int) Math.floor((mx - leftPos - SX) / 20), r = (int) Math.floor((my - topPos - SY) / 18), i = r * SAVED_COLS + c;
        return c < 0 || c >= SAVED_COLS || r < 0 || r >= 2 ? -1 : i;
    }

    private void well(final GuiGraphics g, final int x, final int y, final int w, final int h) {
        g.fill(x, y, x + w, y + h, 0xffffffff);
        g.fill(x, y, x + w - 1, y + h - 1, 0xff373737);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xff8b8b8b);
    }

    @Override
    protected void renderBg(final GuiGraphics g, final float t, final int mx, final int my) {
        final int x = leftPos, y = topPos;
        g.fill(x + 1, y, x + imageWidth - 1, y + imageHeight, 0xff000000);
        g.fill(x, y + 1, x + imageWidth, y + imageHeight - 1, 0xff000000);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xffc6c6c6);
        g.fill(x + 1, y + 1, x + imageWidth - 2, y + 2, 0xffffffff);
        g.fill(x + 1, y + 1, x + 2, y + imageHeight - 2, 0xffffffff);
        g.fill(x + 2, y + imageHeight - 2, x + imageWidth - 1, y + imageHeight - 1, 0xff555555);
        g.fill(x + imageWidth - 2, y + 2, x + imageWidth - 1, y + imageHeight - 1, 0xff555555);
        for (final Slot s : menu.slots)
            if (s.isActive())
                well(g, x + s.x - 1, y + s.y - 1, 18, 18);
        // input > output
        g.fill(x + 33, y + 27, x + 49, y + 31, 0xff8b8b8b);
        for (int i = 0; i < 6; i++)
            g.fill(x + 49 + i, y + 23 + i, x + 50 + i, y + 35 - i, 0xff8b8b8b);
        // the brush
        well(g, x + 8, y + 86, 22, 16);
        final int c = menu.brushColor();
        if (c != PaintData.BARE)
            g.fill(x + 9, y + 87, x + 29, y + 101, 0xff000000 | c);
        // what is written on the paper
        for (int i = 0; i < PaintersTable.SAVED; i++)
            well(g, x + SX + i % SAVED_COLS * 20, y + SY + i / SAVED_COLS * 18, 19, 17);
        final Quaternionf q = new Quaternionf().rotateX((float) Math.toRadians(30f)).rotateY((float) Math.toRadians(145f));
        final List<PaintData> saved = menu.saved();
        for (int i = 0; i < saved.size() && i < PaintersTable.SAVED; i++)
            block(g, x + SX + i % SAVED_COLS * 20 + 9.5f, y + SY + i / SAVED_COLS * 18 + 8.5f, 9.5f, q, Woods.Shape.PLANKS, saved.get(i));
        // the patterns
        well(g, x + GX - 1, y + GY - 1, COLS * CELL + 5, ROWS * CELL + 1);
        final List<Holder.Reference<BannerPattern>> l = patterns();
        final int over = patternAt(mx, my), ink = c == PaintData.BARE ? 0xe0e0e0 : c;
        for (int i = scroll * COLS; i < Math.min(l.size(), (scroll + ROWS) * COLS); i++) {
            final int px = x + GX + i % COLS * CELL, py = y + GY + (i / COLS - scroll) * CELL;
            g.fill(px, py, px + CELL - 1, py + CELL - 1, i == over ? 0xffd0d0ff : 0xff4a4a4a);
            final TextureAtlasSprite s = PaintedModel.atlas(l.get(i).value().assetId().withPrefix("entity/banner/"));
            if (s != null) {
                g.setColor((ink >> 16 & 255) / 255f, (ink >> 8 & 255) / 255f, (ink & 255) / 255f, 1f);
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                final int aw = Math.round(s.contents().width() / (s.getU1() - s.getU0())), ah = Math.round(s.contents().height() / (s.getV1() - s.getV0()));
                g.blit(s.atlasLocation(), px + 1, py + 1, CELL - 3, CELL - 3, s.getX() + 1f, s.getY() + 1f, 20, 40, aw, ah);
                g.setColor(1f, 1f, 1f, 1f);
            }
        }
        final int hidden = rows() - ROWS;
        if (hidden > 0) {
            final int h = Math.max(8, ROWS * CELL * ROWS / rows()), sy = y + GY + (ROWS * CELL - 1 - h) * scroll / hidden;
            g.fill(x + GX + COLS * CELL, sy, x + GX + COLS * CELL + 3, sy + h, 0xffe0e0e0);
        }
        preview(g, mx, my);
    }

    @Override
    protected void renderLabels(final GuiGraphics g, final int mx, final int my) {
        g.drawString(font, title, titleLabelX, titleLabelY, 0x404040, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0x404040, false);
        g.drawString(font, text("paints"), 9, inventoryLabelY, 0x404040, false);
        // which way the chosen side will look
        final Mode m = menu.design().mode();
        final Component t = text("looks." + (m == Mode.LOCKED ? "locked" : side == 2 ? m == Mode.TURNS ? "front" : "front_all" : "turned"), name(side));
        final float s = Math.min(1f, (float) PW / font.width(t));
        g.pose().pushPose();
        g.pose().translate(PX, PY + PH + 2, 0f);
        g.pose().scale(s, s, 1f);
        g.drawString(font, t, 0, 0, 0x404040, false);
        g.pose().popPose();
    }

    @Override
    public void render(final GuiGraphics g, final int mx, final int my, final float t) {
        super.render(g, mx, my, t);
        renderTooltip(g, mx, my);
        if (!menu.getCarried().isEmpty() || turning)
            return;
        final int p = patternAt(mx, my), s = savedAt(mx, my), c = inPreview(mx, my) ? cornerAt(mx, my) : -1;
        final List<Component> tip = new ArrayList<>();
        if (p >= 0) {
            final BannerPattern b = patterns().get(p).value();
            tip.add(Component.translatable(b.translationKey() + ".white").copy());
            tip.add(text(menu.brushColor() == PaintData.BARE ? "need_paint" : "pattern.tip", name(side)).withStyle(net.minecraft.ChatFormatting.GRAY));
        } else if (s >= 0)
            tip.add(text(menu.getSlot(PaintersMenu.PAPER).getItem().isEmpty() ? "no_paper" : s < menu.saved().size() ? "saved.tip" : "saved.empty"));
        else if (c >= 0)
            tip.addAll(List.of(text("corner", name(c >> 1 & 1), name(2 + (c >> 2)), name(4 + (c & 1))),
                text(menu.brushColor() == PaintData.BARE ? "need_paint" : "corner.tip").withStyle(net.minecraft.ChatFormatting.GRAY)));
        else if (mx >= leftPos + 8 && mx < leftPos + 30 && my >= topPos + 86 && my < topPos + 102) {
            tip.add(text("brush"));
            for (final int i : menu.brush())
                tip.add(Component.literal("+ ").append(Component.translatable("color.minecraft." + DyeColor.byId(i).getName())).withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        if (!tip.isEmpty())
            g.renderComponentTooltip(font, tip, mx, my);
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(final ItemStack s) {
        final List<Component> l = new ArrayList<>(super.getTooltipFromContainerItem(s));
        if (hoveredSlot != null && bucket(hoveredSlot))
            l.add(text("bucket.tip").withStyle(net.minecraft.ChatFormatting.BLUE));
        return l;
    }

    // ------------------------------------------------------------------ the mouse

    private static boolean bucket(final Slot s) {
        return s.index >= PaintersTable.FIRST_BUCKET && s.index < PaintersTable.FIRST_BUCKET + PaintersTable.BUCKETS && s.hasItem();
    }

    /** A click on paint in the table dips the brush in; with shift or the right button the bucket is taken out. */
    @Override
    protected void slotClicked(final Slot slot, final int id, final int button, final ClickType type) {
        if (slot != null && bucket(slot) && type == ClickType.PICKUP && button == 0 && menu.getCarried().isEmpty())
            send(PaintersMenu.DIP, slot.index - PaintersTable.FIRST_BUCKET, 0);
        else
            super.slotClicked(slot, id, button, type);
    }

    private boolean inPreview(final double mx, final double my) {
        return mx >= leftPos + PX && mx < leftPos + PX + PW && my >= topPos + PY && my < topPos + PY + PH;
    }

    @Override
    public boolean mouseClicked(final double mx, final double my, final int button) {
        if (inPreview(mx, my) && button <= 1) {
            final int c = cornerAt(mx, my);
            if (c >= 0)
                send(button == 1 ? PaintersMenu.SCRAPE : hasShiftDown() ? PaintersMenu.BLEND : PaintersMenu.CORNER, c, 0);
            else {
                turning = true;
                final int f = sideAt(mx, my);
                if (f >= 0)
                    side = f;
            }
            return true;
        }
        final int p = patternAt(mx, my);
        if (p >= 0 && button == 0) {
            send(PaintersMenu.PATTERN, side, registry().getId(patterns().get(p).value()));
            return true;
        }
        if (mx >= leftPos + GX + COLS * CELL && mx < leftPos + GX + COLS * CELL + 5 && my >= topPos + GY && my < topPos + GY + ROWS * CELL) {
            scrolling = true;
            return true;
        }
        final int s = savedAt(mx, my);
        if (s >= 0 && s < menu.saved().size() && button <= 1) {
            send(button == 1 ? PaintersMenu.ERASE : PaintersMenu.LOAD, s, 0);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(final double mx, final double my, final int button, final double dx, final double dy) {
        if (turning) {
            yaw += (float) dx * 1.4f;
            pitch = Math.max(-89f, Math.min(89f, pitch + (float) dy * 1.4f));
            return true;
        }
        if (scrolling) {
            scroll(Math.round((float) ((my - topPos - GY) / (ROWS * CELL)) * (rows() - ROWS)));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(final double mx, final double my, final int button) {
        if (turning || scrolling) {
            turning = scrolling = false;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(final double mx, final double my, final double sx, final double sy) {
        if (mx >= leftPos + GX - 1 && mx < leftPos + imageWidth && my >= topPos + GY && my < topPos + GY + ROWS * CELL) {
            scroll(scroll - (int) Math.signum(sy));
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    private void scroll(final int to) {
        scroll = Math.max(0, Math.min(Math.max(0, rows() - ROWS), to));
    }
}
