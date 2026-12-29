package dev.soulvoid.terravasta.gametest;

import java.util.ArrayList;
import java.util.List;

import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import dev.soulvoid.terravasta.paint.PaintData;
import dev.soulvoid.terravasta.paint.PaintData.Face;
import dev.soulvoid.terravasta.paint.PaintData.Layer;
import dev.soulvoid.terravasta.paint.PaintData.Look;
import dev.soulvoid.terravasta.paint.PaintData.Mode;
import dev.soulvoid.terravasta.paint.PaintedBlockEntity;
import dev.soulvoid.terravasta.paint.PaintersMenu;
import dev.soulvoid.terravasta.paint.PaintersTable;
import dev.soulvoid.terravasta.paint.TvContent;
import dev.soulvoid.terravasta.paint.Woods;

/** TV_PAINT=1: painted blocks in the world and the painter's table at work, with pictures and checks in the log. */
final class PaintCheck {

    private static final Logger LOG = LogUtils.getLogger();
    private static BlockPos at;

    private static void check(final String what, final boolean ok) {
        if (ok)
            LOG.info("[TV auto] paint ok: {}", what);
        else
            LOG.error("[TV auto] paint WRONG: {}", what);
    }

    private static void put(final ServerLevel l, final BlockPos p, final BlockState s, final PaintData d) {
        l.setBlock(p, s, 3);
        ((PaintedBlockEntity) l.getBlockEntity(p)).paint(d);
    }

    private static void click(final int op, final int a, final int b) {
        final Minecraft mc = Minecraft.getInstance();
        mc.gameMode.handleInventoryButtonClick(mc.player.containerMenu.containerId, PaintersMenu.op(op, a, b));
    }

    private static int late;

    static void tick(final int ticks) {
        final Minecraft mc = Minecraft.getInstance();
        // a server busy with new land may open the table late: wait up to a minute for it
        if (ticks - late == 320 && late < 1200 && !(mc.player.containerMenu instanceof PaintersMenu))
            late++;
        final int t = ticks - late;
        final var server = mc.getSingleplayerServer();
        final ServerLevel l = server.overworld();
        if (t == 60)
            server.execute(() -> {
                final ServerPlayer p = server.getPlayerList().getPlayers().get(0);
                at = p.blockPosition().above(60);
                final var patterns = l.registryAccess().registryOrThrow(Registries.BANNER_PATTERN);
                final Face paper = new Face(Look.SMOOTH, List.of(new Layer(patterns.getHolderOrThrow(BannerPatterns.STRIPE_CENTER), 0xb02e26),
                    new Layer(patterns.getHolderOrThrow(BannerPatterns.FLOWER), 0xf9ffff)));
                PaintData corners = PaintData.PLAIN;
                final int[] c = {0xb02e26, 0xf9801d, 0xfed83d, 0x80c71f, 0x3c44aa, 0x8932b8, 0x3ab3da, 0xf9ffff};
                for (int i = 0; i < 8; i++)
                    corners = corners.withCorner(i, c[i]);
                PaintData sides = PaintData.PLAIN.withBase(Blocks.SPRUCE_PLANKS).withAll(0x5e9ac0).withFace(2, paper);
                for (int i = 0; i < 5; i++)
                    if (i != 2)
                        sides = sides.withFace(i, new Face(Look.values()[i], List.of()));
                final PaintData bare = PaintData.PLAIN.withFace(2, new Face(Look.BARK, List.of())).withFace(1, new Face(Look.END, List.of()));
                final PaintData one = PaintData.PLAIN.withBase(Blocks.CHERRY_PLANKS).withCorner(2, 0x3c44aa);
                int z = 0;
                for (final PaintData d : new PaintData[] {corners, sides, bare, one, corners.withMode(Mode.LOCKED)}) {
                    int x = 0;
                    for (final Woods.Shape s : Woods.Shape.values()) {
                        final BlockState b = TvContent.block(s).defaultBlockState();
                        for (final Direction f : new Direction[] {Direction.NORTH, Direction.EAST}) {
                            final BlockState st = b.hasProperty(BlockStateProperties.FACING) ? b.setValue(BlockStateProperties.FACING, f) : b.setValue(BlockStateProperties.HORIZONTAL_FACING, f);
                            put(l, at.offset(x, 0, z), st, d);
                            x += 2;
                        }
                    }
                    z += 3;
                }
                l.setBlock(at.offset(-3, 0, 3), TvContent.TABLE.get().defaultBlockState(), 3);
                p.getAbilities().flying = true;
                p.onUpdateAbilities();
                p.teleportTo(l, at.getX() + 9.5, at.getY() + 5, at.getZ() - 6.5, 0f, 35f);
                // drops keep the paint, a double slab gives two
                final BlockPos q = at.offset(4, 0, 0);
                final List<ItemStack> drops = Block.getDrops(l.getBlockState(q), l, q, l.getBlockEntity(q));
                check("slab drops itself painted " + drops, drops.size() == 1 && corners.equals(drops.get(0).get(TvContent.PAINT.get())));
                final BlockState two = TvContent.VERTICAL_SLAB.get().defaultBlockState().setValue(dev.soulvoid.terravasta.paint.PaintedBlocks.VerticalSlab.DOUBLE, true);
                final List<ItemStack> pair = Block.getDrops(two, l, q, l.getBlockEntity(q));
                check("double vertical slab drops two " + pair, pair.size() == 1 && pair.get(0).getCount() == 2);
                for (final DyeColor col : DyeColor.values()) {
                    final var in = CraftingInput.of(2, 1, List.of(new ItemStack(Items.WATER_BUCKET), new ItemStack(net.minecraft.world.item.DyeItem.byColor(col))));
                    final var r = server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, in, l);
                    if (r.isEmpty() || !r.get().value().assemble(in, l.registryAccess()).is(TvContent.BUCKETS.get(col).get()) || !r.get().value().getRemainingItems(in).get(0).isEmpty())
                        check("recipe for " + col, false);
                }
                int unknown = 0;
                final List<String> odd = new ArrayList<>();
                for (final var i : l.registryAccess().registryOrThrow(Registries.ITEM).getTagOrEmpty(net.minecraft.tags.ItemTags.PLANKS)) {
                    final ItemStack s = new ItemStack(i);
                    if (Woods.shape(s) != Woods.Shape.PLANKS)
                        unknown++;
                    odd.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(Woods.base(s)).getPath() + ">" + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(Woods.of(Woods.base(s), Look.BARK)).getPath());
                }
                check("all planks can be painted " + odd, unknown == 0);
            });
        if (t == 200)
            AutoTestClient.shot("paint_1_front");
        if (t == 210)
            server.execute(() -> server.getPlayerList().getPlayers().get(0).teleportTo(l, at.getX() + 9.5, at.getY() + 6, at.getZ() + 20.5, 180f, 35f));
        if (t == 260)
            AutoTestClient.shot("paint_2_back");
        if (t == 270)
            server.execute(() -> server.getPlayerList().getPlayers().get(0).teleportTo(l, at.getX() - 2.5, at.getY() + 1, at.getZ() + 0.5, 0f, 30f));
        if (t == 300)
            server.execute(() -> {
                final ServerPlayer p = server.getPlayerList().getPlayers().get(0);
                final var e = (PaintersTable.Entity) l.getBlockEntity(at.offset(-3, 0, 3));
                e.items.setItem(PaintersTable.INPUT, new ItemStack(Items.SPRUCE_STAIRS, 16));
                e.items.setItem(PaintersTable.PAPER, new ItemStack(Items.PAPER));
                int i = PaintersTable.FIRST_BUCKET;
                for (final var b : TvContent.BUCKETS.values())
                    e.items.setItem(i++, new ItemStack(b.get()));
                p.getInventory().setItem(0, new ItemStack(TvContent.PLANKS.get(), 3));
                p.openMenu(e);
            });
        if (t == 320) {
            check("menu open", mc.player.containerMenu instanceof PaintersMenu);
            click(PaintersMenu.DIP, DyeColor.BLUE.getId(), 0);
            click(PaintersMenu.DIP, DyeColor.WHITE.getId(), 0);
            click(PaintersMenu.ALL, 0, 0);
            click(PaintersMenu.SAVE, 0, 0);
            click(PaintersMenu.WASH, 0, 0);
            click(PaintersMenu.DIP, DyeColor.ORANGE.getId(), 0);
            for (final int k : new int[] {2, 3, 6})
                click(PaintersMenu.CORNER, k, 0);
            click(PaintersMenu.BLEND, 7, 0);
            click(PaintersMenu.LOOK, 2, Look.SMOOTH.ordinal());
            click(PaintersMenu.LOOK, 5, Look.BARK.ordinal());
            final var reg = mc.level.registryAccess().registryOrThrow(Registries.BANNER_PATTERN);
            click(PaintersMenu.PATTERN, 2, reg.getId(reg.get(BannerPatterns.CREEPER)));
            click(PaintersMenu.SAVE, 0, 0);
        }
        if (t == 340) {
            final var m = (PaintersMenu) mc.player.containerMenu;
            check("two designs saved: " + m.saved().size(), m.saved().size() == 2);
            check("pattern printed: " + m.design().faces().get(2), m.design().faces().get(2).layers().size() == 1);
            final ItemStack out = m.getSlot(PaintersMenu.OUT).getItem();
            check("output " + out, out.is(TvContent.STAIRS.get().asItem()) && out.getCount() == 16);
            AutoTestClient.shot("paint_3_table");
        }
        if (t == 350) {
            click(PaintersMenu.UPRIGHT, 0, 0);
            click(PaintersMenu.MODE, 0, 0);
        }
        if (t == 370) {
            AutoTestClient.shot("paint_4_upright");
            mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, PaintersMenu.OUT, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, mc.player);
        }
        if (t == 390) {
            final var m = (PaintersMenu) mc.player.containerMenu;
            check("input used up", m.getSlot(PaintersMenu.IN).getItem().isEmpty());
            int n = 0;
            for (final ItemStack s : mc.player.getInventory().items)
                if (s.is(TvContent.VERTICAL_STAIRS.get().asItem()))
                    n += s.getCount();
            check("16 vertical stairs taken: " + n, n == 16);
            mc.player.closeContainer();
        }
        if (t == 410)
            server.execute(() -> {
                final var e = (PaintersTable.Entity) l.getBlockEntity(at.offset(-3, 0, 3));
                final var tag = e.saveWithFullMetadata(l.registryAccess());
                final var f = (PaintersTable.Entity) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(e.getBlockPos(), e.getBlockState(), tag, l.registryAccess());
                int n = 0;
                for (int i = 0; i < PaintersTable.SIZE; i++)
                    if (!f.items.getItem(i).isEmpty())
                        n++;
                check("table keeps 16 buckets and the paper after closing: " + n, n == 17);
            });
        if (t == 420) {
            LOG.info("[TV auto] done");
            mc.stop();
        }
    }
}
