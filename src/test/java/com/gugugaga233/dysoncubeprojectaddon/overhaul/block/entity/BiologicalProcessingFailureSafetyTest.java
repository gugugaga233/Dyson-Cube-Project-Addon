package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalCatalog;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootSimulator;
import java.lang.reflect.Field;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class BiologicalProcessingFailureSafetyTest {
    private static final ResourceLocation PIG = ResourceLocation.parse("minecraft:pig");

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void energySaveNotificationFailureRefundsEggsAndPreservesExistingOutputs(boolean error) {
        var processor = processor();
        var eggs = eggs();
        Throwable failure = error ? new AssertionError("Energy save notification failed")
                : new IllegalStateException("Energy save notification failed");
        failNotification(processor, 1, failure);

        Throwable thrown = assertThrows(failure.getClass(), () -> settle(processor, eggs,
                amount -> eggs.add(new ItemStack(Items.PIG_SPAWN_EGG), amount)));

        assertSame(failure, thrown);
        assertAmount("5", eggs.total());
        assertUncommitted(processor);
        assertAmount("0", processor.getAvailableEnergy());
        assertReloaded(eggs, processor, "5", "7", "0");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void refundFailureRetainsTheOriginalEnergyFailureIncludingIdenticalThrowable(boolean sameFailure) {
        var processor = processor();
        var eggs = eggs();
        var failure = new IllegalStateException("Energy save notification failed");
        RuntimeException refundFailure = sameFailure ? failure
                : new IllegalArgumentException("Refund save notification failed");
        failNotification(processor, 1, failure);

        Throwable thrown = assertThrows(IllegalStateException.class, () -> settle(processor, eggs, amount -> {
            eggs.add(new ItemStack(Items.PIG_SPAWN_EGG), amount);
            throw refundFailure;
        }));

        assertSame(failure, thrown);
        assertEquals(sameFailure ? 0 : 1, thrown.getSuppressed().length);
        if (!sameFailure) assertSame(refundFailure, thrown.getSuppressed()[0]);
        assertAmount("5", eggs.total());
        assertUncommitted(processor);
        assertReloaded(eggs, processor, "5", "7", "0");
    }

    @Test
    void saveNotificationAfterOutputCommitDoesNotRefundAnAlreadyProcessedEgg() {
        var processor = processor();
        var eggs = eggs();
        var failure = new IllegalStateException("Final save notification failed");
        failNotification(processor, 2, failure);

        Throwable thrown = assertThrows(IllegalStateException.class, () -> settle(processor, eggs,
                amount -> eggs.add(new ItemStack(Items.PIG_SPAWN_EGG), amount)));

        assertSame(failure, thrown);
        assertAmount("4", eggs.total());
        assertAmount("1", processor.processed());
        assertAmount("9", processor.getOutputInventory().total());
        assertReloaded(eggs, processor, "4", "9", "1");
    }

    private static void settle(BiologicalProcessingHubBlockEntity processor,
                               BiologicalLootInventory eggs, Consumer<BigNumber> refund) {
        var target = BiologicalCatalog.find(PIG).orElseThrow();
        var prediction = BiologicalLootSimulator.Result.success(List.of(
                new BiologicalLootSimulator.PredictedDrop(new ItemStack(Items.BONE), BigNumber.valueOf(2))));
        processor.settleInput(target, prediction, eggs.total(), amount -> eggs.extractMatching(
                new ItemStack(Items.PIG_SPAWN_EGG), amount, false), refund);
    }

    private static BiologicalProcessingHubBlockEntity processor() {
        var processor = new BiologicalProcessingHubBlockEntity(BlockEntityType.CHEST,
                BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
        prepare(processor);
        return processor;
    }

    private static void prepare(BiologicalProcessingHubBlockEntity processor) {
        processor.selectOutput(PIG, new ItemStack(Items.BONE));
        processor.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(100000), false);
        processor.getOutputInventory().add(new ItemStack(Items.PORKCHOP), BigNumber.valueOf(7));
    }

    private static BiologicalLootInventory eggs() {
        var eggs = new BiologicalLootInventory();
        eggs.add(new ItemStack(Items.PIG_SPAWN_EGG), BigNumber.valueOf(5));
        return eggs;
    }

    private static void assertUncommitted(BiologicalProcessingHubBlockEntity processor) {
        assertAmount("0", processor.processed());
        assertAmount("7", processor.getOutputInventory().total());
        assertEquals(1, processor.getOutputInventory().entries().size());
        assertTrue(processor.getOutputInventory().entries().getFirst().stack().is(Items.PORKCHOP));
    }

    private static void assertReloaded(BiologicalLootInventory eggs,
                                       BiologicalProcessingHubBlockEntity processor,
                                       String eggAmount, String outputAmount, String processedAmount) {
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var restoredEggs = new BiologicalLootInventory();
        restoredEggs.load(registries, eggs.save(registries));
        var savedProcessor = new CompoundTag();
        processor.saveAdditional(savedProcessor, registries);
        var restoredProcessor = new BiologicalProcessingHubBlockEntity(BlockEntityType.CHEST,
                BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
        restoredProcessor.loadAdditional(savedProcessor, registries);
        assertAmount(eggAmount, restoredEggs.total());
        assertAmount(outputAmount, restoredProcessor.getOutputInventory().total());
        assertAmount(processedAmount, restoredProcessor.processed());
    }

    private static void assertAmount(String expected, BigNumber actual) {
        assertEquals(0, new BigNumber(expected).compareTo(actual));
    }

    private static void failNotification(BiologicalProcessingHubBlockEntity processor,
                                         int notification, Throwable failure) {
        try {
            Class<?> unsafe = Class.forName("sun.misc.Unsafe");
            Field singleton = unsafe.getDeclaredField("theUnsafe");
            singleton.setAccessible(true);
            var level = (NotificationFailureLevel) unsafe.getMethod("allocateInstance", Class.class)
                    .invoke(singleton.get(null), NotificationFailureLevel.class);
            level.notificationsUntilFailure = notification;
            level.failure = failure;
            processor.setLevel(level);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Could not create the in-memory notification host", exception);
        }
    }

    private static final class NotificationFailureLevel extends ServerLevel {
        private int notificationsUntilFailure;
        private Throwable failure;

        private NotificationFailureLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("The notification fixture must not start a world");
        }

        @Override public boolean hasChunkAt(BlockPos position) { return false; }
        @Override public MinecraftServer getServer() { return null; }
        @Override public void updateNeighbourForOutputSignal(BlockPos position, Block block) { }

        @Override
        public void blockEntityChanged(BlockPos position) {
            if (failure != null && --notificationsUntilFailure == 0) {
                if (failure instanceof RuntimeException runtimeFailure) throw runtimeFailure;
                throw (Error) failure;
            }
        }
    }
}
