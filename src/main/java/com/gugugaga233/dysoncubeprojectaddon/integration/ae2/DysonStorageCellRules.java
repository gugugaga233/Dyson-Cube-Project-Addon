package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import net.minecraft.world.item.ItemStack;

/** Central classification for the two storage modes. */
public final class DysonStorageCellRules {
    private DysonStorageCellRules() {
    }

    public static boolean hasCustomComponents(AEKey key) {
        if (key instanceof AEFluidKey fluid) return !fluid.toStack(1).getComponentsPatch().isEmpty();
        if (key instanceof AEItemKey item) return !item.getReadOnlyStack().getComponentsPatch().isEmpty();
        return key.hasComponents();
    }

    public static boolean isDysonCell(ItemStack stack) {
        return isExactCell(stack) || isBulkCell(stack);
    }

    public static boolean isExactCell(ItemStack stack) {
        return stack.is(AE2Integration.DYSON_EXACT_STORAGE_CELL.get())
                || stack.is(AE2Integration.DYSON_EXACT_FLUID_STORAGE_CELL.get());
    }

    public static boolean isBulkCell(ItemStack stack) {
        return stack.is(AE2Integration.DYSON_STORAGE_CELL.get())
                || stack.is(AE2Integration.DYSON_FLUID_STORAGE_CELL.get());
    }

    public static boolean samePortCellType(ItemStack first, ItemStack second) {
        return isExactCell(first) == isExactCell(second)
                && isFluidCell(first) == isFluidCell(second);
    }

    private static boolean isFluidCell(ItemStack stack) {
        return stack.is(AE2Integration.DYSON_EXACT_FLUID_STORAGE_CELL.get())
                || stack.is(AE2Integration.DYSON_FLUID_STORAGE_CELL.get());
    }

    public static DysonCellStorage createDysonPortStorage(ItemStack stack) {
        if (stack.is(AE2Integration.DYSON_EXACT_STORAGE_CELL.get())) {
            return new DysonStorageCellInventory(stack, null, DysonStorageCellInventory.Kind.ITEM);
        }
        if (stack.is(AE2Integration.DYSON_EXACT_FLUID_STORAGE_CELL.get())) {
            return new DysonStorageCellInventory(stack, null, DysonStorageCellInventory.Kind.FLUID);
        }
        if (stack.is(AE2Integration.DYSON_STORAGE_CELL.get())) {
            return new DysonBulkStorageCellInventory(stack, DysonStorageCellInventory.Kind.ITEM);
        }
        if (stack.is(AE2Integration.DYSON_FLUID_STORAGE_CELL.get())) {
            return new DysonBulkStorageCellInventory(stack, DysonStorageCellInventory.Kind.FLUID);
        }
        return null;
    }
}
