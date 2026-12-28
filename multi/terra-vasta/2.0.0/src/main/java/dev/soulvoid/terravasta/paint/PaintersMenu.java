package dev.soulvoid.terravasta.paint;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BannerPattern;

import dev.soulvoid.terravasta.paint.PaintData.Face;
import dev.soulvoid.terravasta.paint.PaintData.Layer;
import dev.soulvoid.terravasta.paint.PaintData.Look;
import dev.soulvoid.terravasta.paint.PaintData.Mode;

/**
 * The painter's table while somebody works at it. The server owns the design; the client asks for changes with button
 * clicks ({@link #op}) and reads the design off a stack in a slot nobody sees.
 */
public final class PaintersMenu extends AbstractContainerMenu {

    /** What a click asks for. */
    public static final int DIP = 0, WASH = 1, CORNER = 2, ALL = 3, SCRAPE = 4, LOOK = 5, PATTERN = 6, UNDO_PATTERN = 7, MODE = 8, UPRIGHT = 9, SAVE = 10, LOAD = 11,
        ERASE = 12, BLEND = 13, RESET = 14;

    /** Slot numbers in this menu. */
    public static final int IN = 0, PAPER = 1, OUT = PaintersTable.SIZE, INVENTORY = OUT + 1;

    private static final int MAX_BRUSH = 8;

    private final Container items;
    // nullable: on the client
    private final PaintersTable.Entity table;
    private final ResultContainer out = new ResultContainer();
    private final Player player;

    public PaintersMenu(final int id, final Inventory inv) {
        this(id, inv, new SimpleContainer(PaintersTable.SIZE), null);
    }

    PaintersMenu(final int id, final Inventory inv, final Container items, final PaintersTable.Entity table) {
        super(TvContent.MENU.get(), id);
        this.items = items;
        this.table = table;
        this.player = inv.player;
        addSlot(new Slot(items, PaintersTable.INPUT, 9, 21) {
            @Override
            public boolean mayPlace(final ItemStack s) {
                return Woods.shape(s) != null;
            }

            @Override
            public void set(final ItemStack s) {
                final boolean fresh = getItem().isEmpty();
                super.set(s);
                // something painted brings its own design along
                if (fresh && table != null && s.has(TvContent.PAINT.get())) {
                    table.design = PaintedBlocks.paint(s);
                    tell();
                }
            }
        });
        addSlot(new Slot(items, PaintersTable.PAPER, 9, 47) {
            @Override
            public boolean mayPlace(final ItemStack s) {
                return s.is(Items.PAPER);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        for (int i = 0; i < PaintersTable.BUCKETS; i++)
            addSlot(new Slot(items, PaintersTable.FIRST_BUCKET + i, 9 + i % 8 * 18, 147 + i / 8 * 18) {
                @Override
                public boolean mayPlace(final ItemStack s) {
                    return s.getItem() instanceof TvContent.PaintBucket;
                }

                /** One of each colour is enough: they never run out. */
                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
        addSlot(new Slot(items, PaintersTable.DESIGN, -9999, -9999) {
            @Override
            public boolean mayPlace(final ItemStack s) {
                return false;
            }

            @Override
            public boolean mayPickup(final Player p) {
                return false;
            }

            @Override
            public boolean isActive() {
                return false;
            }
        });
        addSlot(new Slot(out, 0, 63, 21) {
            @Override
            public boolean mayPlace(final ItemStack s) {
                return false;
            }

            @Override
            public void onTake(final Player p, final ItemStack s) {
                items.removeItem(PaintersTable.INPUT, s.getCount());
                p.level().playSound(null, p.blockPosition(), SoundEvents.SLIME_BLOCK_PLACE, SoundSource.BLOCKS, 0.5f, 1.4f);
                super.onTake(p, s);
                refresh();
            }
        });
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 9; c++)
                addSlot(new Slot(inv, 9 + r * 9 + c, 173 + c * 18, 147 + r * 18));
        for (int c = 0; c < 9; c++)
            addSlot(new Slot(inv, c, 173 + c * 18, 205));
        if (table != null)
            tell();
    }

    // ---- what both sides can read

    private ItemStack card() {
        return items.getItem(PaintersTable.DESIGN);
    }

    public PaintData design() {
        return table != null ? table.design : PaintedBlocks.paint(card());
    }

    /** The paints on the brush (dye ids). */
    public List<Integer> brush() {
        return table != null ? table.brush : card().getOrDefault(TvContent.BRUSH.get(), List.of());
    }

    /** The colour on the brush, {@link PaintData#BARE} if it is clean. */
    public int brushColor() {
        final List<Integer> b = brush();
        return b.isEmpty() ? PaintData.BARE : PaintData.mix(b.stream().mapToInt(i -> net.minecraft.world.item.DyeColor.byId(i).getTextureDiffuseColor() & 0xffffff).toArray());
    }

    /** What comes out: the shape that lies in the table, or planks for the preview while it is empty. */
    public Woods.Shape shape() {
        final Woods.Shape s = Woods.shape(items.getItem(PaintersTable.INPUT));
        if (s == null)
            return Woods.Shape.PLANKS;
        if (!upright())
            return s;
        return s == Woods.Shape.SLAB ? Woods.Shape.VERTICAL_SLAB : s == Woods.Shape.STAIRS ? Woods.Shape.VERTICAL_STAIRS : s == Woods.Shape.VERTICAL_SLAB ? Woods.Shape.SLAB
            : s == Woods.Shape.VERTICAL_STAIRS ? Woods.Shape.STAIRS : s;
    }

    /** Whether slabs and stairs are turned: on end, or flat again if they stood already. */
    public boolean upright() {
        return table != null ? table.upright : card().getCount() > 1;
    }

    public List<PaintData> saved() {
        return items.getItem(PaintersTable.PAPER).getOrDefault(TvContent.DESIGNS.get(), List.of());
    }

    /** The click that asks for {@code op} with two numbers. */
    public static int op(final int op, final int a, final int b) {
        return op | (a & 255) << 4 | (b & 0xffff) << 12;
    }

    // ---- server

    @Override
    public boolean clickMenuButton(final Player p, final int id) {
        if (table == null)
            return false;
        final int a = id >> 4 & 255, b = id >> 12 & 0xffff;
        final PaintData d = table.design;
        final int color = brushColor();
        final boolean side = a < 6;
        PaintData n = d;
        switch (id & 15) {
            case DIP -> {
                if (a >= PaintersTable.BUCKETS || !(items.getItem(PaintersTable.FIRST_BUCKET + a).getItem() instanceof TvContent.PaintBucket pb) || table.brush.size() >= MAX_BRUSH)
                    return false;
                final List<Integer> l = new ArrayList<>(b == 1 ? List.of() : table.brush);
                l.add(pb.color.getId());
                table.brush = List.copyOf(l);
            }
            case WASH -> table.brush = List.of();
            case CORNER -> n = a < 8 && color != PaintData.BARE ? d.withCorner(a, color) : d;
            case BLEND -> n = a < 8 && color != PaintData.BARE ? d.withCorner(a, d.corners().get(a) == PaintData.BARE ? color : PaintData.mix(d.corners().get(a), color)) : d;
            case SCRAPE -> n = a < 8 ? d.withCorner(a, PaintData.BARE) : d.withAll(PaintData.BARE);
            case ALL -> n = color != PaintData.BARE ? d.withAll(color) : d;
            case LOOK -> {
                if (side && b < Look.values().length)
                    n = d.withFace(a, new Face(Look.values()[b], d.faces().get(a).layers()));
            }
            case PATTERN -> {
                final Registry<BannerPattern> reg = p.level().registryAccess().registryOrThrow(Registries.BANNER_PATTERN);
                final var pattern = reg.getHolder(b);
                if (!side || color == PaintData.BARE || pattern.isEmpty() || d.faces().get(a).layers().size() >= PaintData.MAX_LAYERS)
                    return false;
                final List<Layer> l = new ArrayList<>(d.faces().get(a).layers());
                l.add(new Layer(pattern.get(), color));
                n = d.withFace(a, new Face(d.faces().get(a).look(), List.copyOf(l)));
            }
            case UNDO_PATTERN -> {
                if (side && !d.faces().get(a).layers().isEmpty()) {
                    final List<Layer> l = d.faces().get(a).layers();
                    n = d.withFace(a, new Face(d.faces().get(a).look(), List.copyOf(l.subList(0, l.size() - 1))));
                }
            }
            case MODE -> n = d.withMode(Mode.values()[Math.floorMod(a, 3)]);
            case UPRIGHT -> table.upright = !table.upright;
            case SAVE -> {
                final ItemStack paper = items.getItem(PaintersTable.PAPER);
                final List<PaintData> l = new ArrayList<>(saved());
                if (paper.isEmpty() || l.size() >= PaintersTable.SAVED || l.contains(d))
                    return false;
                l.add(d);
                paper.set(TvContent.DESIGNS.get(), List.copyOf(l));
                items.setChanged();
            }
            case LOAD -> n = a < saved().size() ? saved().get(a) : d;
            case ERASE -> {
                final List<PaintData> l = new ArrayList<>(saved());
                if (a >= l.size())
                    return false;
                l.remove(a);
                if (l.isEmpty())
                    items.getItem(PaintersTable.PAPER).remove(TvContent.DESIGNS.get());
                else
                    items.getItem(PaintersTable.PAPER).set(TvContent.DESIGNS.get(), List.copyOf(l));
                items.setChanged();
            }
            case RESET -> n = PaintData.PLAIN;
            default -> {
                return false;
            }
        }
        table.design = n;
        table.setChanged();
        tell();
        return true;
    }

    /** Shows the design to the client and lays out what would come of it. */
    private void tell() {
        final ItemStack card = new ItemStack(TvContent.PLANKS.get(), table.upright ? 2 : 1);
        card.set(TvContent.PAINT.get(), table.design);
        card.set(TvContent.BRUSH.get(), table.brush);
        items.setItem(PaintersTable.DESIGN, card);
        refresh();
    }

    private void refresh() {
        if (table == null)
            return;
        final ItemStack in = items.getItem(PaintersTable.INPUT);
        if (Woods.shape(in) == null) {
            out.setItem(0, ItemStack.EMPTY);
            return;
        }
        final ItemStack made = new ItemStack(TvContent.block(shape()), in.getCount());
        final PaintData old = in.get(TvContent.PAINT.get());
        made.set(TvContent.PAINT.get(), table.design.withBase(old != null ? old.base() : Woods.base(in)));
        out.setItem(0, ItemStack.isSameItemSameComponents(in, made) ? ItemStack.EMPTY : made);
    }

    @Override
    public void broadcastChanges() {
        refresh(); // another player at the same table may have changed what lies in it
        super.broadcastChanges();
    }

    @Override
    public ItemStack quickMoveStack(final Player p, final int index) {
        final Slot slot = slots.get(index);
        if (!slot.hasItem() || index == PaintersTable.DESIGN)
            return ItemStack.EMPTY;
        final ItemStack s = slot.getItem(), was = s.copy();
        if (index == OUT) {
            if (!moveItemStackTo(s, INVENTORY, slots.size(), true))
                return ItemStack.EMPTY;
            final int moved = was.getCount() - s.getCount();
            slot.setByPlayer(s.isEmpty() ? ItemStack.EMPTY : s);
            slot.onTake(p, was.copyWithCount(moved));
            return ItemStack.EMPTY; // all of it moved at once: do not start over with the next thing in the table
        }
        if (index < OUT) {
            if (!moveItemStackTo(s, INVENTORY, slots.size(), true))
                return ItemStack.EMPTY;
        } else if (s.getItem() instanceof TvContent.PaintBucket) {
            if (!moveItemStackTo(s, PaintersTable.FIRST_BUCKET, PaintersTable.FIRST_BUCKET + PaintersTable.BUCKETS, false))
                return ItemStack.EMPTY;
        } else if (s.is(Items.PAPER)) {
            if (!moveItemStackTo(s, PAPER, PAPER + 1, false))
                return ItemStack.EMPTY;
        } else if (Woods.shape(s) == null || !moveItemStackTo(s, IN, IN + 1, false))
            return ItemStack.EMPTY;
        if (s.isEmpty())
            slot.setByPlayer(ItemStack.EMPTY);
        else
            slot.setChanged();
        if (s.getCount() == was.getCount())
            return ItemStack.EMPTY;
        slot.onTake(p, s);
        return was;
    }

    @Override
    public boolean canTakeItemForPickAll(final ItemStack s, final Slot slot) {
        return slot.container != out && slot.index != PaintersTable.DESIGN && super.canTakeItemForPickAll(s, slot);
    }

    @Override
    public boolean stillValid(final Player p) {
        return items.stillValid(p);
    }

    public Player player() {
        return player;
    }
}
