package dev.soulvoid.terravasta.paint;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.paint.PaintData.Look;

/** What can be painted (any mod's planks, slabs and stairs), and the logs that belong to a kind of planks. */
public final class Woods {

    public static final TagKey<Item> PLANKS = TagKey.create(Registries.ITEM, TerraVasta.id("paintable/planks")),
        SLABS = TagKey.create(Registries.ITEM, TerraVasta.id("paintable/slabs")), STAIRS = TagKey.create(Registries.ITEM, TerraVasta.id("paintable/stairs")),
        VERTICAL_SLABS = TagKey.create(Registries.ITEM, TerraVasta.id("paintable/vertical_slabs")),
        VERTICAL_STAIRS = TagKey.create(Registries.ITEM, TerraVasta.id("paintable/vertical_stairs"));

    public enum Shape { PLANKS, SLAB, STAIRS, VERTICAL_SLAB, VERTICAL_STAIRS }

    private static final Map<Block, Block[]> LOGS = new ConcurrentHashMap<>();

    /** The shape of something the painter's table takes; null for anything else. */
    // nullable
    public static Shape shape(final ItemStack s) {
        if (s.isEmpty() || !(s.getItem() instanceof BlockItem bi))
            return null;
        if (bi.getBlock() instanceof PaintedBlocks.Painted p)
            return p.shape();
        if (s.is(VERTICAL_STAIRS))
            return Shape.VERTICAL_STAIRS;
        if (s.is(VERTICAL_SLABS))
            return Shape.VERTICAL_SLAB;
        // mods that add upright slabs and stairs have no common tag for them: go by the name and the wood it is made of
        final String path = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        if (path.contains("vertical") && (s.is(ItemTags.WOODEN_SLABS) || s.is(ItemTags.WOODEN_STAIRS) || planks(bi.getBlock()) != null)) {
            if (path.contains("stair"))
                return Shape.VERTICAL_STAIRS;
            if (path.contains("slab"))
                return Shape.VERTICAL_SLAB;
        }
        return s.is(ItemTags.WOODEN_STAIRS) || s.is(STAIRS) ? Shape.STAIRS : s.is(ItemTags.WOODEN_SLABS) || s.is(SLABS) ? Shape.SLAB
            : s.is(ItemTags.PLANKS) || s.is(PLANKS) ? Shape.PLANKS : null;
    }

    /** The block whose wood shows where there is no paint: the planks a slab or stair is made of, or itself. */
    public static Block base(final ItemStack s) {
        if (!(s.getItem() instanceof BlockItem bi))
            return Blocks.OAK_PLANKS;
        final Block p = planks(bi.getBlock());
        return p != null ? p : bi.getBlock();
    }

    // nullable
    private static Block planks(final Block b) {
        final ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
        return id.getPath().endsWith("_planks") ? b : find(id.getNamespace(), wood(id.getPath()) + "_planks");
    }

    private static String wood(final String path) {
        String p = path.replace("vertical_", "").replace("_vertical", "");
        for (final String end : new String[] {"_planks", "_slab", "_stairs", "_stair"})
            if (p.endsWith(end))
                p = p.substring(0, p.length() - end.length());
        return p;
    }

    // nullable
    private static Block find(final String ns, final String path) {
        for (final String n : new String[] {ns, "minecraft"}) {
            final ResourceLocation id = ResourceLocation.tryBuild(n, path);
            if (id != null && BuiltInRegistries.BLOCK.containsKey(id))
                return BuiltInRegistries.BLOCK.get(id);
        }
        return null;
    }

    /** The block a side with this look is taken from. */
    public static Block of(final Block base, final Look look) {
        if (look == Look.PLANKS || look == Look.SMOOTH)
            return base;
        return LOGS.computeIfAbsent(base, b -> {
            final ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
            final String w = wood(id.getPath());
            Block log = null, bare = null;
            for (final String end : new String[] {"_log", "_stem", "_block", "_wood"}) {
                if (log == null)
                    log = find(id.getNamespace(), w + end);
                if (bare == null)
                    bare = find(id.getNamespace(), "stripped_" + w + end);
            }
            return new Block[] {log == null ? Blocks.OAK_LOG : log, bare == null ? Blocks.STRIPPED_OAK_LOG : bare};
        })[look == Look.STRIPPED ? 1 : 0];
    }

    private Woods() {}
}
