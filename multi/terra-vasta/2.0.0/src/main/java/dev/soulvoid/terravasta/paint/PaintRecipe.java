package dev.soulvoid.terravasta.paint;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/** Water bucket and dye make a paint bucket. The bucket goes into it: none is handed back, as other recipes would. */
public final class PaintRecipe extends ShapelessRecipe {

    PaintRecipe(final ShapelessRecipe r) {
        super(r.getGroup(), r.category(), r.getResultItem(net.minecraft.core.RegistryAccess.EMPTY), r.getIngredients());
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(final CraftingInput in) {
        return NonNullList.withSize(in.size(), ItemStack.EMPTY);
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return TvContent.PAINT_RECIPE.get();
    }

    public static final class Serializer implements RecipeSerializer<PaintRecipe> {
        private static final MapCodec<PaintRecipe> CODEC = RecipeSerializer.SHAPELESS_RECIPE.codec().xmap(PaintRecipe::new, r -> r);
        private static final StreamCodec<RegistryFriendlyByteBuf, PaintRecipe> STREAM = RecipeSerializer.SHAPELESS_RECIPE.streamCodec().map(PaintRecipe::new, r -> r);

        @Override
        public MapCodec<PaintRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, PaintRecipe> streamCodec() {
            return STREAM;
        }
    }
}
