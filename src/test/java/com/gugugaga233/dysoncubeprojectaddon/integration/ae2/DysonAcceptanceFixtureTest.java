package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.Objects;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonAcceptanceFixtureTest {
    @Test
    void documentedGiveCommandsCarryWholeLargeItemAndFluidAmounts() throws Exception {
        String guide;
        try (var resource = Objects.requireNonNull(getClass().getResourceAsStream("/fixtures/dyson-storage-give.md"))) {
            guide = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
        }
        BigNumber expected = BigNumber.scientific("1", "30");
        var fixtures = EnumSet.noneOf(DysonStorageCellInventory.Kind.class);
        for (String line : guide.lines().toList()) {
            if (!line.startsWith("/give @s dysoncubeproject_addon:dyson_")) continue;
            assertTrue(line.length() <= 256, "The fixture must fit in the in-game chat input");
            String contents = line.substring(line.indexOf('=') + 1, line.lastIndexOf(']'));
            var root = TagParser.parseTag(contents);
            DysonStorageCellInventory.Kind kind = root.getString("kind").equals("fluid")
                    ? DysonStorageCellInventory.Kind.FLUID : DysonStorageCellInventory.Kind.ITEM;
            assertTrue(fixtures.add(kind), "Each example must cover a different cell kind");
            ItemStack sourceStack = new ItemStack(Items.STONE);
            sourceStack.set(DysonBatchTestSupport.CONTENTS, root);
            var source = new DysonStorageCellInventory(sourceStack, null, kind, true,
                    DysonBatchTestSupport.CONTENTS);
            var destination = new DysonStorageCellInventory(new ItemStack(Items.CHEST), null, kind,
                    true, DysonBatchTestSupport.CONTENTS);
            ResourceLocation id = ResourceLocation.parse(kind == DysonStorageCellInventory.Kind.FLUID
                    ? "minecraft:water" : "minecraft:iron_ingot");

            assertEquals(1, source.exactEntries().size(),
                    () -> "Expected amount encoding: " + expected.toTag());
            assertEquals(id, source.exactEntries().getFirst().id());
            assertEquals(0, expected.compareTo(source.exactEntries().getFirst().amount()));
            assertTrue(expected.compareTo(BigNumber.valueOf(Long.MAX_VALUE)) > 0);
            assertEquals(0, expected.compareTo(DysonExactNetworkTransfer.transferExact(
                    source, destination, id, expected)));
            assertTrue(source.exactEntries().isEmpty());
            assertEquals(0, expected.compareTo(destination.exactEntries().getFirst().amount()));
        }
        assertEquals(EnumSet.of(DysonStorageCellInventory.Kind.ITEM, DysonStorageCellInventory.Kind.FLUID), fixtures);
    }
}
