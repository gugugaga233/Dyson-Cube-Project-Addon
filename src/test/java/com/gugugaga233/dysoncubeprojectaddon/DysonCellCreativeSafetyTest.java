package com.gugugaga233.dysoncubeprojectaddon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class DysonCellCreativeSafetyTest {
    private static final DataComponentType<CompoundTag> CONTENTS = DataComponentType.<CompoundTag>builder()
            .persistent(CompoundTag.CODEC).build();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void clientSummaryCannotReplaceOrCreateAuthoritativeContents() {
        ItemStack original = cell(false);
        CompoundTag before = original.get(CONTENTS).copy();
        CompoundTag summary = new CompoundTag();
        summary.putBoolean("networkSummary", true);
        summary.putInt("typeCount", 1);
        summary.putString("totalDisplay", "1E542");
        ItemStack incoming = new ItemStack(Items.STONE);
        incoming.set(CONTENTS, summary);

        assertTrue(DysonCellCreativeSafety.blocksUpdate(original, incoming, CONTENTS));
        assertTrue(DysonCellCreativeSafety.blocksUpdate(ItemStack.EMPTY, incoming, CONTENTS));
        assertTrue(DysonCellCreativeSafety.blocksUpdate(new ItemStack(Items.DIRT), incoming, CONTENTS));
        assertEquals(before, original.get(CONTENTS));
        assertEquals(summary, incoming.get(CONTENTS));
    }

    @Test
    void removingOrReplacingAnOversizedSourceIsBlockedBeforeAnEmptySlotPacketCanEraseIt() {
        ItemStack original = cell(true);
        CompoundTag before = original.get(CONTENTS).copy();
        assertTrue(DysonCellCreativeSafety.blocksUpdate(original, ItemStack.EMPTY, CONTENTS));
        assertTrue(DysonCellCreativeSafety.blocksUpdate(original, new ItemStack(Items.DIRT), CONTENTS));
        assertTrue(DysonCellCreativeSafety.blocksUpdate(original, cell(false), CONTENTS));
        assertEquals(before, original.get(CONTENTS));
    }

    @Test
    void boundedFullCellsAndOrdinaryCreativeChangesRemainAllowed() {
        ItemStack original = cell(false);
        assertFalse(DysonCellCreativeSafety.blocksUpdate(original, ItemStack.EMPTY, CONTENTS));
        assertFalse(DysonCellCreativeSafety.blocksUpdate(ItemStack.EMPTY, original.copy(), CONTENTS));
        assertFalse(DysonCellCreativeSafety.blocksUpdate(original, original.copy(), CONTENTS));
        assertFalse(DysonCellCreativeSafety.blocksUpdate(new ItemStack(Items.STONE),
                new ItemStack(Items.DIRT), CONTENTS));
    }

    private static ItemStack cell(boolean oversized) {
        CompoundTag contents = new CompoundTag();
        CompoundTag entry = new CompoundTag();
        entry.putString("id", "minecraft:iron_ingot");
        entry.putString("amount", "1E542");
        ListTag entries = new ListTag();
        entries.add(entry);
        contents.put("entries", entries);
        contents.putInt("typeCount", 1);
        if (oversized) contents.putByteArray("opaqueMetadata", new byte[40_000]);
        ItemStack stack = new ItemStack(Items.STONE);
        stack.set(CONTENTS, contents);
        return stack;
    }
}
