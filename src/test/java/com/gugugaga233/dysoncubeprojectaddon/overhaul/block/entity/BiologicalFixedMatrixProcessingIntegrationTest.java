package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.packs;
import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.registries;
import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalCatalog;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrices;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Exercises fixed biological matrix reload and server settlement")
class BiologicalFixedMatrixProcessingIntegrationTest {
    private static final ResourceLocation PIG = ResourceLocation.parse("minecraft:pig");
    @TempDir Path root;

    @AfterEach
    void resetMatrices() {
        BiologicalLootMatrices.configure(null);
        BiologicalLootMatrices.reload(ResourceManager.Empty.INSTANCE, registries());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void selectedIdentitySurvivesEntityAndMatrixReloadWhileTheNewFixedYieldIsApplied(boolean fromConfig) throws Exception {
        load("{\"drops\":[{\"id\":\"minecraft:porkchop\",\"count\":4},{\"id\":\"minecraft:bone\",\"count\":3}]}", fromConfig);
        var original = hub();
        original.selectOutput(PIG, new ItemStack(Items.BONE));
        original.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(100000), false);
        CompoundTag saved = new CompoundTag();
        original.saveAdditional(saved, registries());
        var restored = hub();
        restored.loadAdditional(saved, registries());
        load("{\"drops\":[{\"id\":\"minecraft:bone\",\"count\":7},{\"id\":\"minecraft:porkchop\",\"count\":4}]}", fromConfig);
        var eggs = eggs("2");

        settle(restored, eggs);

        assertEquals("processed", restored.status());
        assertAmount("1", eggs.total());
        assertAmount("1", restored.processed());
        assertAmount("0", restored.getAvailableEnergy());
        assertEquals(1, restored.getOutputInventory().entries().size());
        assertTrue(restored.getOutputInventory().entries().getFirst().stack().is(Items.BONE));
        assertAmount("7", restored.getOutputInventory().total());
    }

    @Test
    void missingEmptyAndInvalidMatricesKeepEggsEnergyAndCachedProductsUntouched() throws Exception {
        for (String json : new String[]{null, "{\"drops\":[]}",
                "{\"drops\":[{\"id\":\"minecraft:bone\",\"count\":0}]}"}) {
            BiologicalLootMatrices.reload(ResourceManager.Empty.INSTANCE, registries());
            if (json != null) load(json);
            var hub = hub();
            hub.selectOutput(PIG, new ItemStack(Items.BONE));
            hub.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(100000), false);
            hub.getOutputInventory().add(new ItemStack(Items.PORKCHOP), BigNumber.valueOf(11));
            var eggs = eggs("2");

            hub.settleInput(BiologicalCatalog.find(PIG).orElseThrow(), BiologicalLootMatrices.predict(PIG),
                    eggs.total(), amount -> fail("Unsupported matrix reserved eggs"),
                    amount -> fail("Unsupported matrix attempted a refund"));

            assertTrue(hub.status().startsWith("prediction_unsupported:fixed_matrix_"));
            assertAmount("2", eggs.total());
            assertAmount("100000", hub.getAvailableEnergy());
            assertAmount("0", hub.processed());
            assertAmount("11", hub.getOutputInventory().total());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void configuredFixedYieldSettlesAHugeCachedBatchInOneReservation(boolean fromConfig) throws Exception {
        load("{\"drops\":[{\"id\":\"minecraft:bone\",\"count\":7}]}", fromConfig);
        var hub = hub();
        hub.selectOutput(PIG, new ItemStack(Items.BONE));
        hub.setUpgradeLevels(BigInteger.valueOf(100), BigInteger.ZERO, BigInteger.ZERO);
        hub.getBigEnergyStorage().receiveEnergy(new BigNumber("1e35"), false);
        var eggs = eggs("1e30");
        AtomicInteger reservations = new AtomicInteger();

        hub.settleInput(BiologicalCatalog.find(PIG).orElseThrow(), BiologicalLootMatrices.predict(PIG),
                eggs.total(), amount -> {
                    reservations.incrementAndGet();
                    return eggs.extractMatching(new ItemStack(Items.PIG_SPAWN_EGG), amount, false);
                }, amount -> eggs.add(new ItemStack(Items.PIG_SPAWN_EGG), amount));

        assertEquals(1, reservations.get());
        assertAmount("0", eggs.total());
        assertAmount("1e30", hub.processed());
        assertAmount("7e30", hub.getOutputInventory().total());
        assertAmount("0", hub.getAvailableEnergy());
    }

    private void load(String json) throws Exception {
        load(json, false);
    }

    private void load(String json, boolean fromConfig) throws Exception {
        write(root, PIG, json);
        if (fromConfig) {
            Path directory = root.resolve("config");
            Files.createDirectories(directory);
            Files.writeString(directory.resolve("dysoncubeproject-biological-loot.json"),
                    "{\"format_version\":1,\"entities\":{\"minecraft:pig\":" + json + "}}");
            BiologicalLootMatrices.configure(directory);
            write(root, PIG, "{\"drops\":[{\"id\":\"minecraft:diamond\",\"count\":99}]}");
        }
        try (var resources = packs(root)) {
            BiologicalLootMatrices.reload(resources, registries());
        }
    }

    private static BiologicalProcessingHubBlockEntity hub() {
        return new BiologicalProcessingHubBlockEntity(BlockEntityType.CHEST,
                BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
    }

    private static BiologicalLootInventory eggs(String amount) {
        var eggs = new BiologicalLootInventory();
        eggs.add(new ItemStack(Items.PIG_SPAWN_EGG), new BigNumber(amount));
        return eggs;
    }

    private static void settle(BiologicalProcessingHubBlockEntity hub, BiologicalLootInventory eggs) {
        hub.settleInput(BiologicalCatalog.find(PIG).orElseThrow(), BiologicalLootMatrices.predict(PIG),
                eggs.total(), amount -> eggs.extractMatching(new ItemStack(Items.PIG_SPAWN_EGG), amount, false),
                amount -> eggs.add(new ItemStack(Items.PIG_SPAWN_EGG), amount));
    }

    private static void assertAmount(String expected, BigNumber actual) {
        assertEquals(0, new BigNumber(expected).compareTo(actual));
    }
}
