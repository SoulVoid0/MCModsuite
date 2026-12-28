package dev.soulvoid.terravasta.paint;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import dev.soulvoid.terravasta.TerraVasta;

/** The blocks, items and the workbench of the mod. */
public final class TvContent {

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(TerraVasta.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(TerraVasta.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, TerraVasta.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, TerraVasta.MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES = DeferredRegister.create(Registries.RECIPE_SERIALIZER, TerraVasta.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, TerraVasta.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, TerraVasta.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PaintData>> PAINT = COMPONENTS.registerComponentType("paint",
        b -> b.persistent(PaintData.CODEC).networkSynchronized(PaintData.STREAM).cacheEncoding());
    /** The designs written down on a sheet of paper. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<List<PaintData>>> DESIGNS = COMPONENTS.registerComponentType("designs",
        b -> b.persistent(PaintData.CODEC.sizeLimitedListOf(PaintersTable.SAVED)).networkSynchronized(PaintData.STREAM.apply(ByteBufCodecs.list(PaintersTable.SAVED))).cacheEncoding());
    /** The paints on the brush (dye ids), in the order they were picked up. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<List<Integer>>> BRUSH = COMPONENTS.registerComponentType("brush",
        b -> b.persistent(Codec.INT.listOf()).networkSynchronized(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list())));

    public static final DeferredBlock<PaintedBlocks.Planks> PLANKS = painted("painted_planks", PaintedBlocks.Planks::new);
    public static final DeferredBlock<PaintedBlocks.Slab> SLAB = painted("painted_slab", PaintedBlocks.Slab::new);
    public static final DeferredBlock<PaintedBlocks.Stairs> STAIRS = painted("painted_stairs", PaintedBlocks.Stairs::new);
    public static final DeferredBlock<PaintedBlocks.VerticalSlab> VERTICAL_SLAB = painted("painted_vertical_slab", PaintedBlocks.VerticalSlab::new);
    public static final DeferredBlock<PaintedBlocks.VerticalStairs> VERTICAL_STAIRS = painted("painted_vertical_stairs", PaintedBlocks.VerticalStairs::new);

    public static final DeferredBlock<PaintersTable> TABLE = BLOCKS.register("painters_table", () -> new PaintersTable(BlockBehaviour.Properties.ofFullCopy(Blocks.LOOM)));
    public static final DeferredItem<BlockItem> TABLE_ITEM = ITEMS.registerSimpleBlockItem(TABLE);

    public static final Map<DyeColor, DeferredItem<PaintBucket>> BUCKETS = new EnumMap<>(DyeColor.class);

    static {
        for (final DyeColor c : DyeColor.values())
            BUCKETS.put(c, ITEMS.register(c.getName() + "_paint_bucket", () -> new PaintBucket(c, new Item.Properties().stacksTo(1))));
    }

    public static final Supplier<BlockEntityType<PaintedBlockEntity>> PAINTED_ENTITY = ENTITIES.register("painted", () -> BlockEntityType.Builder
        .of(PaintedBlockEntity::new, PLANKS.get(), SLAB.get(), STAIRS.get(), VERTICAL_SLAB.get(), VERTICAL_STAIRS.get()).build(null));
    public static final Supplier<BlockEntityType<PaintersTable.Entity>> TABLE_ENTITY = ENTITIES.register("painters_table",
        () -> BlockEntityType.Builder.of(PaintersTable.Entity::new, TABLE.get()).build(null));
    public static final Supplier<MenuType<PaintersMenu>> MENU = MENUS.register("painters_table", () -> IMenuTypeExtension.create((id, inv, buf) -> new PaintersMenu(id, inv)));
    public static final Supplier<RecipeSerializer<PaintRecipe>> PAINT_RECIPE = RECIPES.register("paint_bucket", PaintRecipe.Serializer::new);

    public static final Supplier<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.terravasta"))
        .icon(() -> new ItemStack(TABLE.get())).displayItems((p, out) -> {
            out.accept(TABLE_ITEM.get());
            BUCKETS.values().forEach(b -> out.accept(b.get()));
            for (final Woods.Shape s : Woods.Shape.values())
                out.accept(block(s));
        }).build());

    private static <T extends Block> DeferredBlock<T> painted(final String name, final Function<BlockBehaviour.Properties, T> make) {
        final DeferredBlock<T> b = BLOCKS.registerBlock(name, make, BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).instrument(NoteBlockInstrument.BASS)
            .strength(2f, 3f).sound(SoundType.WOOD).ignitedByLava());
        ITEMS.registerItem(name, p -> new PaintedBlocks.PaintedItem(b.get(), p));
        return b;
    }

    public static Block block(final Woods.Shape s) {
        return switch (s) {
            case PLANKS -> PLANKS.get();
            case SLAB -> SLAB.get();
            case STAIRS -> STAIRS.get();
            case VERTICAL_SLAB -> VERTICAL_SLAB.get();
            case VERTICAL_STAIRS -> VERTICAL_STAIRS.get();
        };
    }

    public static void register(final IEventBus bus) {
        COMPONENTS.register(bus);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        RECIPES.register(bus);
        TABS.register(bus);
    }

    /** A bucket of paint. It never runs out. */
    public static final class PaintBucket extends Item {
        public final DyeColor color;

        PaintBucket(final DyeColor color, final Properties p) {
            super(p);
            this.color = color;
        }

        public int rgb() {
            return color.getTextureDiffuseColor() & 0xffffff;
        }

        @Override
        public void appendHoverText(final ItemStack s, final TooltipContext ctx, final List<Component> out, final net.minecraft.world.item.TooltipFlag flag) {
            out.add(Component.translatable("terravasta.paint_bucket.tip").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    private TvContent() {}
}
