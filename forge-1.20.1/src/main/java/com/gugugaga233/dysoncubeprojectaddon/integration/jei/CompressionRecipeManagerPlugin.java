package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import java.util.List;
import java.util.function.Supplier;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.advanced.IRecipeManagerPlugin;
import mezz.jei.api.recipe.category.IRecipeCategory;

final class CompressionRecipeManagerPlugin implements IRecipeManagerPlugin {
    private final Supplier<List<CompressionRecipe>> recipes;

    CompressionRecipeManagerPlugin(Supplier<List<CompressionRecipe>> recipes) {
        this.recipes = recipes;
    }

    @Override
    public <V> List<RecipeType<?>> getRecipeTypes(IFocus<V> focus) {
        return matching(focus).isEmpty() ? List.of() : List.of(DCPJeiPlugin.COMPRESSION);
    }

    @Override
    public <T, V> List<T> getRecipes(IRecipeCategory<T> category, IFocus<V> focus) {
        if (!category.getRecipeType().equals(DCPJeiPlugin.COMPRESSION)) return List.of();
        return matching(focus).stream().<T>map(category.getRecipeType().getRecipeClass()::cast).toList();
    }

    @Override
    public <T> List<T> getRecipes(IRecipeCategory<T> category) {
        if (!category.getRecipeType().equals(DCPJeiPlugin.COMPRESSION)) return List.of();
        return recipes.get().stream().<T>map(category.getRecipeType().getRecipeClass()::cast).toList();
    }

    private List<CompressionRecipe> matching(IFocus<?> focus) {
        return focus.getTypedValue().getItemStack().map(stack -> recipes.get().stream()
                .filter(recipe -> CompressionRecipeFocus.matches(recipe, stack, focus.getRole()))
                .toList()).orElseGet(List::of);
    }
}
