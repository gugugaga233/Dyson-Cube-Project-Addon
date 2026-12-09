package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import static org.junit.jupiter.api.Assertions.*;

import com.gugugaga233.dysoncubeprojectaddon.ForgeVanillaBootstrapExtension;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(ForgeVanillaBootstrapExtension.class)
class BiologicalLootTest {
    private static final ResourceLocation ZOMBIE = new ResourceLocation("minecraft", "zombie");

    @Test
    void authorOverridesDoNotLeakMutableStacksAndBrokenReloadKeepsTheLastSnapshot(@TempDir Path config)
            throws Exception {
        Path file = config.resolve(BiologicalLootConfig.FILE_NAME);
        BiologicalLootMatrices.configure(config);
        try {
            Files.writeString(file, """
                    {"format_version":1,"entities":{"minecraft:zombie":{"drops":[
                    {"id":"minecraft:iron_ingot","count":7,"nbt":"{quality:2}"}
                    ]}}}
                    """);
            BiologicalLootMatrices.reload(ResourceManager.Empty.INSTANCE);
            var first = BiologicalLootMatrices.predict(ZOMBIE);
            assertTrue(first.supported());
            assertEquals(1, first.drops().size());
            assertEquals(7, first.drops().get(0).amountPerInput().quoteChunk(10));
            ItemStack stack = first.drops().get(0).stack();
            assertTrue(stack.is(Items.IRON_INGOT));
            assertEquals(2, stack.getOrCreateTag().getInt("quality"));
            stack.getOrCreateTag().putInt("quality", 9);

            Files.writeString(file, "{}");
            BiologicalLootMatrices.reload(ResourceManager.Empty.INSTANCE);
            assertEquals(2, BiologicalLootMatrices.predict(ZOMBIE).drops().get(0)
                    .stack().getOrCreateTag().getInt("quality"));

            Files.writeString(file, """
                    {"format_version":1,"entities":{"minecraft:zombie":{"drops":[]}}}
                    """);
            BiologicalLootMatrices.reload(ResourceManager.Empty.INSTANCE);
            assertEquals("fixed_matrix_empty", BiologicalLootMatrices.predict(ZOMBIE).reason());
        } finally {
            BiologicalLootMatrices.configure(null);
            BiologicalLootMatrices.reload(ResourceManager.Empty.INSTANCE);
        }
    }

    @Test
    void partialMeReceiptPreservesTheRejectedBalanceAndNbtIdentityAcrossReload() {
        var store = new BiologicalLootInventory();
        ItemStack first = new ItemStack(Items.TIPPED_ARROW);
        first.getOrCreateTag().putString("Potion", "minecraft:slowness");
        ItemStack second = new ItemStack(Items.TIPPED_ARROW);
        second.getOrCreateTag().putString("Potion", "minecraft:poison");
        store.add(first, BigNumber.valueOf(40));
        store.add(second, BigNumber.valueOf(11));
        AtomicInteger writes = new AtomicInteger();
        var accepted = store.transferMatching(first, BigNumber.valueOf(20), (amount, simulate) -> {
            assertEquals(20, amount.quoteChunk(40));
            if (simulate) return amount;
            assertEquals(20, store.getStackInSlot(0).getCount());
            return BigNumber.valueOf(7);
        }, ignored -> writes.incrementAndGet());
        assertEquals(7, accepted.quoteChunk(40));
        assertEquals(1, writes.get());
        var restored = new BiologicalLootInventory();
        restored.load(store.save());
        assertEquals(33, restored.extractMatching(first, BigNumber.valueOf(100), true).quoteChunk(100));
        assertEquals(11, restored.extractMatching(second, BigNumber.valueOf(100), true).quoteChunk(100));
    }

    @Test
    void exactExportMovesTheWholeHugeBalanceAndDoesNotPretendToSubtractOne() {
        var store = new BiologicalLootInventory();
        ItemStack stack = new ItemStack(Items.BONE);
        BigNumber large = BigNumber.scientific("1", 1000);
        store.add(stack, large);
        var refused = store.transferMatching(stack, BigNumber.valueOf(1), (amount, simulate) -> {
            assertTrue(simulate);
            return amount;
        }, ignored -> fail("no debit for loss of precision"));
        assertTrue(refused.isZero());
        var accepted = store.transferMatching(stack, large, (amount, simulate) -> amount,
                ignored -> {});
        assertEquals(0, large.compareTo(accepted));
        assertTrue(store.entries().isEmpty());
    }
}
