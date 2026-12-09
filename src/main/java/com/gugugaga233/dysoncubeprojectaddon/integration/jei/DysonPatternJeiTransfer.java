package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2Integration;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonPatternEncodingMenu;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmeltingRecipe;

final class DysonPatternJeiTransfer<R> implements IRecipeTransferHandler<DysonPatternEncodingMenu, R> {
    private final RecipeType<R> recipeType;
    private final MenuType<DysonPatternEncodingMenu> menuType;
    private final IRecipeTransferHandlerHelper transferHelper;
    private final InputKind inputKind;

    DysonPatternJeiTransfer(RecipeType<R> recipeType,
                            MenuType<DysonPatternEncodingMenu> menuType,
                            IRecipeTransferHandlerHelper transferHelper,
                            InputKind inputKind) {
        this.recipeType = recipeType;
        this.menuType = menuType;
        this.transferHelper = transferHelper;
        this.inputKind = inputKind;
    }

    static void register(IRecipeTransferRegistration registration,
                         RecipeType<RecipeHolder<CompressionRecipe>> compressionType) {
        MenuType<DysonPatternEncodingMenu> menuType = AE2Integration.DYSON_PATTERN_ENCODING_MENU.get();
        IRecipeTransferHandlerHelper helper = registration.getTransferHelper();

        registration.addRecipeTransferHandler(
                new DysonPatternJeiTransfer<>(RecipeTypes.CRAFTING, menuType, helper, InputKind.CRAFTING),
                RecipeTypes.CRAFTING);
        registration.addRecipeTransferHandler(
                new DysonPatternJeiTransfer<>(compressionType, menuType, helper, InputKind.CRAFTING),
                compressionType);
        registration.addRecipeTransferHandler(
                new DysonPatternJeiTransfer<>(RecipeTypes.SMELTING, menuType, helper, InputKind.SMELTING),
                RecipeTypes.SMELTING);
        registration.addRecipeTransferHandler(
                new DysonPatternJeiTransfer<>(RecipeTypes.BLASTING, menuType, helper, InputKind.BLASTING),
                RecipeTypes.BLASTING);
    }

    @Override
    public Class<? extends DysonPatternEncodingMenu> getContainerClass() {
        return DysonPatternEncodingMenu.class;
    }

    @Override
    public Optional<MenuType<DysonPatternEncodingMenu>> getMenuType() {
        return Optional.of(menuType);
    }

    @Override
    public RecipeType<R> getRecipeType() {
        return recipeType;
    }

    @Override
    public IRecipeTransferError transferRecipe(DysonPatternEncodingMenu menu, R recipe,
                                               IRecipeSlotsView recipeSlots, Player player,
                                               boolean maxTransfer, boolean doTransfer) {
        if (!(recipe instanceof RecipeHolder<?> holder)) {
            return error("无法识别此配方，不能填入戴森样板终端。");
        }

        return switch (inputKind) {
            case CRAFTING -> transferCrafting(menu, holder, recipeSlots, doTransfer);
            case SMELTING -> transferCooking(menu, holder, recipeSlots, doTransfer, SmeltingRecipe.class);
            case BLASTING -> transferCooking(menu, holder, recipeSlots, doTransfer, BlastingRecipe.class);
        };
    }

    private IRecipeTransferError transferCrafting(DysonPatternEncodingMenu menu, RecipeHolder<?> holder,
                                                  IRecipeSlotsView recipeSlots, boolean doTransfer) {
        if (!(holder.value() instanceof CraftingRecipe craftingRecipe)) {
            return error("此配方不是可填入的工作台配方。");
        }
        if (!craftingRecipe.canCraftInDimensions(3, 3)) {
            return error("此配方无法放入九格工作台。");
        }

        Map<Integer, Ingredient> ingredientsByGridSlot;
        try {
            ingredientsByGridSlot = transferHelper.getGuiSlotIndexToIngredientMap(
                    new RecipeHolder<>(holder.id(), craftingRecipe));
        } catch (RuntimeException exception) {
            return error("无法读取配方的工作台格位。");
        }
        List<ItemStack> selectedInputs;
        try {
            selectedInputs = craftingInputs(recipeSlots, ingredientsByGridSlot);
        } catch (IllegalArgumentException exception) {
            return error(exception.getMessage());
        }

        if (doTransfer) {
            menu.selectRecipeForEncoding(holder.id(), selectedInputs);
        }
        return null;
    }

    static List<ItemStack> craftingInputs(IRecipeSlotsView recipeSlots,
                                          Map<Integer, Ingredient> ingredientsByGridSlot) {
        List<IRecipeSlotView> inputSlots = new ArrayList<>(recipeSlots.getSlotViews(RecipeIngredientRole.INPUT));
        if (inputSlots.size() != 9 || ingredientsByGridSlot.isEmpty()) {
            throw new IllegalArgumentException("此工作台配方没有完整的九格选料布局。");
        }
        if (inputSlots.stream().allMatch(IRecipeSlotDrawable.class::isInstance)) {
            inputSlots.sort(Comparator
                    .comparingInt((IRecipeSlotView slot) -> ((IRecipeSlotDrawable) slot).getRect().getY())
                    .thenComparingInt(slot -> ((IRecipeSlotDrawable) slot).getRect().getX()));
            for (int gridSlot = 0; gridSlot < inputSlots.size(); gridSlot++) {
                var area = ((IRecipeSlotDrawable) inputSlots.get(gridSlot)).getRect();
                var column = ((IRecipeSlotDrawable) inputSlots.get(gridSlot % 3)).getRect();
                var row = ((IRecipeSlotDrawable) inputSlots.get(gridSlot / 3 * 3)).getRect();
                if (area.getX() != column.getX() || area.getY() != row.getY()
                        || gridSlot % 3 > 0 && area.getX() <= ((IRecipeSlotDrawable)
                                inputSlots.get(gridSlot - 1)).getRect().getX()
                        || gridSlot >= 3 && area.getY() <= ((IRecipeSlotDrawable)
                                inputSlots.get(gridSlot - 3)).getRect().getY()) {
                    throw new IllegalArgumentException("此配方的显示布局不是三行三列，无法安全填入样板。");
                }
            }
        }
        for (Map.Entry<Integer, Ingredient> entry : ingredientsByGridSlot.entrySet()) {
            int gridSlot = entry.getKey();
            if (gridSlot < 0 || gridSlot >= inputSlots.size()) {
                throw new IllegalArgumentException("此配方的工作台格位超出九格范围。");
            }
        }

        List<ItemStack> selectedInputs = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
        for (int gridSlot = 0; gridSlot < inputSlots.size(); gridSlot++) {
            ItemStack selected = inputSlots.get(gridSlot).getDisplayedItemStack().orElse(ItemStack.EMPTY);
            Ingredient ingredient = ingredientsByGridSlot.get(gridSlot);
            if (ingredient == null || ingredient.isEmpty()) {
                if (!selected.isEmpty()) {
                    throw new IllegalArgumentException("显示的选料与配方格位不一致，请重新打开配方。");
                }
                continue;
            }
            if (selected.isEmpty() || !ingredient.test(selected)) {
                throw new IllegalArgumentException("请先为工作台每个必需格位选择有效材料。");
            }
            selectedInputs.set(gridSlot, selected.copyWithCount(1));
        }
        return selectedInputs;
    }

    private <T> IRecipeTransferError transferCooking(DysonPatternEncodingMenu menu, RecipeHolder<?> holder,
                                                      IRecipeSlotsView recipeSlots, boolean doTransfer,
                                                      Class<T> recipeClass) {
        if (!recipeClass.isInstance(holder.value()) || holder.value().getIngredients().size() != 1) {
            return error("此配方不是单材料的烧炼或高炉配方。");
        }

        List<ItemStack> selectedInputs;
        try {
            selectedInputs = cookingInputs(recipeSlots, holder.value().getIngredients().getFirst());
        } catch (IllegalArgumentException exception) {
            return error(exception.getMessage());
        }
        if (doTransfer) {
            menu.selectRecipeForEncoding(holder.id(), selectedInputs);
        }
        return null;
    }

    static List<ItemStack> cookingInputs(IRecipeSlotsView recipeSlots, Ingredient ingredient) {
        List<IRecipeSlotView> inputSlots = recipeSlots.getSlotViews(RecipeIngredientRole.INPUT);
        if (inputSlots.size() != 1) {
            throw new IllegalArgumentException("此配方没有唯一的材料格位。");
        }

        ItemStack selected = inputSlots.getFirst().getDisplayedItemStack().orElse(ItemStack.EMPTY);
        if (selected.isEmpty() || !ingredient.test(selected)) {
            throw new IllegalArgumentException("请为材料格位选择有效物品。");
        }
        return List.of(selected.copyWithCount(1));
    }

    private IRecipeTransferError error(String message) {
        return transferHelper.createUserErrorWithTooltip(Component.literal(message));
    }

    enum InputKind {
        CRAFTING,
        SMELTING,
        BLASTING
    }
}
