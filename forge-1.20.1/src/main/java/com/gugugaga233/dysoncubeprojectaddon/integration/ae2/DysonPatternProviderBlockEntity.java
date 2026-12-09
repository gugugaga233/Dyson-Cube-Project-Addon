package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.inventories.InternalInventory;
import appeng.api.networking.IGrid;
import appeng.blockentity.crafting.PatternProviderBlockEntity;
import appeng.helpers.patternprovider.PatternProviderLogic;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.filter.IAEItemFilter;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

public final class DysonPatternProviderBlockEntity extends PatternProviderBlockEntity {
    static final int PATTERN_SLOTS = 32_768;

    public DysonPatternProviderBlockEntity(BlockPos pos, BlockState state) {
        super(AE2Integration.DYSON_PATTERN_PROVIDER_BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    protected PatternProviderLogic createLogic() {
        var logic = new WorkbenchProviderLogic();
        if (logic.getPatternInv() instanceof AppEngInternalInventory inventory) {
            inventory.setFilter(new IAEItemFilter() {
                @Override
                public boolean allowInsert(InternalInventory owner, int slot, ItemStack stack) {
                    return stack.getItem() instanceof DysonPatternItem;
                }
            });
        }
        return logic;
    }

    DysonWorkbenchPatternIndex patternIndex() {
        return ((WorkbenchProviderLogic) getLogic()).index;
    }

    boolean isOnlineOn(IGrid grid) {
        return !isRemoved() && getMainNode().isActive() && getMainNode().getGrid() == grid;
    }

    @Override
    public boolean isVisibleInTerminal() {
        return false;
    }

    Container menuInventory() {
        InternalInventory inventory = getLogic().getPatternInv();
        return new Container() {
            @Override
            public int getContainerSize() {
                return inventory.size();
            }

            @Override
            public boolean isEmpty() {
                for (ItemStack stack : inventory) if (!stack.isEmpty()) return false;
                return true;
            }

            @Override
            public ItemStack getItem(int slot) {
                return inventory.getStackInSlot(slot);
            }

            @Override
            public ItemStack removeItem(int slot, int count) {
                return inventory.extractItem(slot, count, false);
            }

            @Override
            public ItemStack removeItemNoUpdate(int slot) {
                return inventory.extractItem(slot, getItem(slot).getCount(), false);
            }

            @Override
            public void setItem(int slot, ItemStack stack) {
                if (stack.isEmpty() || canPlaceItem(slot, stack)) inventory.setItemDirect(slot, stack);
            }

            @Override
            public boolean canPlaceItem(int slot, ItemStack stack) {
                return stack.getItem() instanceof DysonPatternItem;
            }

            @Override
            public void setChanged() {
                DysonPatternProviderBlockEntity.this.setChanged();
            }

            @Override
            public boolean stillValid(Player player) {
                return Container.stillValidBlockEntity(DysonPatternProviderBlockEntity.this, player);
            }

            @Override
            public void clearContent() {
                for (int slot = 0; slot < getContainerSize(); slot++) inventory.setItemDirect(slot, ItemStack.EMPTY);
            }
        };
    }

    private final class WorkbenchProviderLogic extends PatternProviderLogic {
        private final DysonWorkbenchPatternIndex index = new DysonWorkbenchPatternIndex();

        private WorkbenchProviderLogic() {
            super(DysonPatternProviderBlockEntity.this.getMainNode(), DysonPatternProviderBlockEntity.this, PATTERN_SLOTS);
        }

        @Override
        public void updatePatterns() {
        }

        @Override
        public void readFromNBT(CompoundTag tag) {
            super.readFromNBT(tag);
            rebuildIndex();
        }

        @Override
        public void onChangeInventory(InternalInventory inventory, int slot) {
            if (slot >= 0 && slot < inventory.size()) {
                index.set(slot, patternTag(inventory.getStackInSlot(slot)));
            } else {
                rebuildIndex();
            }
            saveChanges();
        }

        @Override
        public void clearContent() {
            super.clearContent();
            index.clear();
        }

        private void rebuildIndex() {
            index.clear();
            var inventory = getPatternInv();
            for (int slot = 0; slot < inventory.size(); slot++) {
                var tag = patternTag(inventory.getStackInSlot(slot));
                if (tag != null) index.set(slot, tag);
            }
        }

        private CompoundTag patternTag(ItemStack stack) {
            return stack.getItem() instanceof DysonPatternItem ? stack.getTag() : null;
        }
    }
}
