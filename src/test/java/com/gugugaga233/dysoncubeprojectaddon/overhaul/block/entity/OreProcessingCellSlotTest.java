package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;

class OreProcessingCellSlotTest {
    @Test
    void insertionAndRemovalMoveOneRealStackAndRejectRepeatedActions() {
        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(7, diskStack(2));
        OreProcessingCellSlot slot = new OreProcessingCellSlot();

        assertTrue(slot.insertFrom(inventory, 7, stack -> stack.is(Items.STONE)));
        assertEquals(1, inventory.getItem(7).getCount());
        assertEquals(1, slot.stack().getCount());
        assertFalse(slot.insertFrom(inventory, 7, stack -> true));
        ItemStack installed = slot.stack();
        assertSame(installed, slot.remove());
        assertTrue(slot.remove().isEmpty());
        assertTrue(slot.stack().isEmpty());
        assertEquals("1e(1e11)", installed.get(DataComponents.CUSTOM_DATA).copyTag().getString("quantity"));
    }

    @Test
    void invalidAndNonPlayerInventorySlotsCannotRemoveItems() {
        SimpleContainer inventory = new SimpleContainer(41);
        inventory.setItem(0, diskStack(1));
        inventory.setItem(36, diskStack(1));
        OreProcessingCellSlot slot = new OreProcessingCellSlot();

        assertFalse(slot.insertFrom(inventory, -1, stack -> true));
        assertFalse(slot.insertFrom(inventory, 36, stack -> true));
        assertFalse(slot.insertFrom(inventory, 41, stack -> true));
        assertFalse(slot.insertFrom(inventory, 0, stack -> false));
        assertFalse(slot.insertFrom(inventory, 1, stack -> true));
        assertEquals(1, inventory.getItem(0).getCount());
        assertEquals(1, inventory.getItem(36).getCount());
        assertTrue(slot.stack().isEmpty());
    }

    @Test
    void savedSlotKeepsComponentsAndAnEmptySaveCannotResurrectARemovedDisk() {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(2, diskStack(1));
        OreProcessingCellSlot original = new OreProcessingCellSlot();
        assertTrue(original.insertFrom(inventory, 2, stack -> true));
        CompoundTag saved = new CompoundTag();
        original.save(saved, provider);
        OreProcessingCellSlot restored = new OreProcessingCellSlot();
        restored.load(saved, provider);

        assertTrue(ItemStack.isSameItemSameComponents(original.stack(), restored.stack()));
        assertEquals(1, restored.stack().getCount());
        assertFalse(restored.remove().isEmpty());
        restored.save(saved, provider);
        assertFalse(saved.contains("processingCell"));
        restored.load(saved, provider);
        assertTrue(restored.stack().isEmpty());
    }

    @Test
    void hubPersistenceIncludesTheOwnedDiskAndDeniedActionsCannotRemoveIt() {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        CompoundTag saved = new CompoundTag();
        saved.put("processingCell", diskStack(1).save(provider));
        OreProcessingHubBlockEntity hub = new OreProcessingHubBlockEntity(BlockEntityType.FURNACE,
                BlockPos.ZERO, Blocks.FURNACE.defaultBlockState());
        hub.loadAdditional(saved, provider);

        assertEquals("minecraft:stone", hub.processingCellItemId());
        assertFalse(hub.insertProcessingCell(null, 0));
        assertFalse(hub.takeProcessingCell(null));
        hub.dropProcessingCell();
        CompoundTag serialized = new CompoundTag();
        hub.saveAdditional(serialized, provider);
        assertEquals(saved.getCompound("processingCell"), serialized.getCompound("processingCell"));
    }

    @Test
    void diskInputFilterAcceptsOreAndRawMetalButRejectsOtherCookingIngredients() {
        assertTrue(OreProcessingHubBlockEntity.isEligibleOreInput(Items.RAW_IRON));
        assertTrue(OreProcessingHubBlockEntity.isEligibleOreInput(Items.RAW_COPPER));
        assertTrue(OreProcessingHubBlockEntity.isEligibleOreInput(Items.DEEPSLATE_GOLD_ORE));
        assertTrue(OreProcessingHubBlockEntity.isEligibleOreInput(Items.ANCIENT_DEBRIS));
        assertFalse(OreProcessingHubBlockEntity.isEligibleOreInput(Items.BEEF));
        assertFalse(OreProcessingHubBlockEntity.isEligibleOreInput(Items.POTATO));
        assertFalse(OreProcessingHubBlockEntity.isEligibleOreInput(Items.SAND));
        assertFalse(OreProcessingHubBlockEntity.isEligibleOreInput(Items.OAK_LOG));
        assertFalse(OreProcessingHubBlockEntity.isEligibleOreInput(Items.IRON_INGOT));
    }

    private static ItemStack diskStack(int count) {
        ItemStack stack = new ItemStack(Items.STONE, count);
        CompoundTag contents = new CompoundTag();
        contents.putString("quantity", "1e(1e11)");
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(contents));
        return stack;
    }
}
