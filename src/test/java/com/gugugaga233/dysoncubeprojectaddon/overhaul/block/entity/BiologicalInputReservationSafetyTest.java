package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.packs;
import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.registries;
import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrices;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Exercises the real biological input discovery, reservation and host notification paths")
class BiologicalInputReservationSafetyTest {
    private static final UUID OWNER = UUID.fromString("9c2c12b4-f876-4ba4-9c02-b07a9f382ef0");
    private static final BlockPos CAPTURE_POS = new BlockPos(0, 64, 0);
    private static final BlockPos PROCESSOR_POS = CAPTURE_POS.east();
    private static final ResourceLocation PIG = ResourceLocation.parse("minecraft:pig");
    private Consumer<BiologicalProcessingHubBlockEntity> originalOutput;
    private Predicate<BiologicalProcessingHubBlockEntity> originalConnected;
    @TempDir Path root;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void installFixedMatrixAndIsolateNetworkOutput() throws Exception {
        originalOutput = (Consumer<BiologicalProcessingHubBlockEntity>)
                field(BiologicalProcessingHubBlockEntity.class, "ae2OutputHandler").get(null);
        originalConnected = (Predicate<BiologicalProcessingHubBlockEntity>)
                field(BiologicalProcessingHubBlockEntity.class, "ae2TargetConnected").get(null);
        BiologicalProcessingHubBlockEntity.setAE2OutputHandler(ignored -> { }, ignored -> false);
        write(root, PIG, "{\"drops\":[{\"id\":\"minecraft:bone\",\"count\":2}]}");
        try (var resources = packs(root)) {
            BiologicalLootMatrices.reload(resources, registries());
        }
    }

    @AfterEach
    void restoreGlobalState() {
        BiologicalProcessingHubBlockEntity.setAE2OutputHandler(originalOutput, originalConnected);
        BiologicalLootMatrices.reload(ResourceManager.Empty.INSTANCE, registries());
    }

    @ParameterizedTest
    @CsvSource({"CAPTURE, false", "CAPTURE, true", "LOCAL, false", "LOCAL, true"})
    void reservationNotificationFailurePreservesEggsEnergyAndExistingProducts(SourceKind kind, boolean error)
            throws Exception {
        var fixture = new Fixture(kind, "5");
        Throwable failure = error ? new AssertionError("Input save notification failed")
                : new IllegalStateException("Input save notification failed");
        fixture.level.failAt(fixture.sourcePosition(), failure);

        Throwable thrown = assertThrows(failure.getClass(), fixture::processCycle);

        assertSame(failure, thrown);
        assertAmount("5", fixture.sourceAmount());
        fixture.assertUncommitted();
        fixture.assertReloaded("5", "7", "0");
    }

    @ParameterizedTest
    @CsvSource({"CAPTURE, false", "CAPTURE, true", "LOCAL, false", "LOCAL, true"})
    void rollbackNotificationFailureDoesNotReplaceTheOriginalAndDoesNotUndoTheRestoredInput(
            SourceKind kind, boolean sameFailure) throws Exception {
        var fixture = new Fixture(kind, "5");
        var failure = new IllegalStateException("Input save notification failed");
        RuntimeException rollbackFailure = sameFailure ? failure
                : new IllegalArgumentException("Rollback save notification failed");
        fixture.level.failAt(fixture.sourcePosition(), failure, rollbackFailure);

        Throwable thrown = assertThrows(IllegalStateException.class, fixture::processCycle);

        assertSame(failure, thrown);
        assertEquals(sameFailure ? 0 : 1, thrown.getSuppressed().length);
        if (!sameFailure) assertSame(rollbackFailure, thrown.getSuppressed()[0]);
        assertAmount("5", fixture.sourceAmount());
        fixture.assertUncommitted();
        fixture.assertReloaded("5", "7", "0");
    }

    @ParameterizedTest
    @EnumSource(SourceKind.class)
    void failedReservationRestoresTheLastEggAndItsInventoryIdentity(SourceKind kind) throws Exception {
        var fixture = new Fixture(kind, "1");
        var failure = new IllegalStateException("Last input save notification failed");
        fixture.level.failAt(fixture.sourcePosition(), failure);

        assertSame(failure, assertThrows(IllegalStateException.class, fixture::processCycle));

        assertAmount("1", fixture.sourceAmount());
        fixture.assertUncommitted();
        fixture.assertReloaded("1", "7", "0");
    }

    @Test
    void failedReservationDoesNotTreatAnAbsorbedBigNumberDecrementAsACommittedBatch() throws Exception {
        var fixture = new Fixture(SourceKind.CAPTURE, "1e(1e11)");
        var failure = new AssertionError("Huge input save notification failed");
        fixture.level.failAt(CAPTURE_POS, failure);

        assertSame(failure, assertThrows(AssertionError.class, fixture::processCycle));

        assertAmount("1e(1e11)", fixture.sourceAmount());
        fixture.assertUncommitted();
        fixture.assertReloaded("1e(1e11)", "7", "0");
    }

    @ParameterizedTest
    @EnumSource(SourceKind.class)
    void ordinaryTickStillConsumesOneEggAndProducesOnlyTheSelectedFixedDrop(SourceKind kind) throws Exception {
        var fixture = new Fixture(kind, "5");

        fixture.processCycle();

        assertEquals("processed", fixture.processor.status());
        assertAmount("4", fixture.sourceAmount());
        assertAmount("1", fixture.processor.processed());
        assertAmount("9", fixture.processor.getOutputInventory().total());
        assertAmount("0", fixture.processor.getAvailableEnergy());
        fixture.assertReloaded("4", "9", "1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1e30", "1e(1e11)"})
    void cachedHugeEggBatchesStayBigNumberAcrossDiscoveryReservationAndBinaryReload(String amount)
            throws Exception {
        var fixture = new Fixture(SourceKind.CAPTURE, amount);
        fixture.processor.setUpgradeLevels(new BigInteger("1000000000000"), BigInteger.ZERO, BigInteger.ZERO);
        fixture.processor.getBigEnergyStorage().receiveEnergy(
                quantity(amount).multiply(BigNumber.valueOf(100000)), false);

        fixture.processCycle();

        assertAmount("0", fixture.sourceAmount());
        assertAmount(amount, fixture.processor.processed());
        BigNumber expected = quantity(amount).multiply(BigNumber.valueOf(2));
        expected.add(BigNumber.valueOf(7));
        assertEquals(0, expected.compareTo(fixture.processor.getOutputInventory().total()));
        fixture.assertReloaded("0", expected, amount);
    }

    @Test
    void simulationAndInactiveSourceNeverMutateOrNotifyTheCaptureInventory() throws Exception {
        var fixture = new Fixture(SourceKind.CAPTURE, "5");
        var failure = new AssertionError("A simulation must not notify a save");
        fixture.level.failAt(CAPTURE_POS, failure);

        assertAmount("2", fixture.capture.extractForProcessing(fixture.processor,
                new ItemStack(Items.PIG_SPAWN_EGG), BigNumber.valueOf(2), true));
        assertAmount("5", fixture.sourceAmount());
        fixture.level.clearFailures();
        fixture.capture.releaseOwnership();
        fixture.level.failAt(CAPTURE_POS, failure);
        assertAmount("0", fixture.capture.extractForProcessing(fixture.processor,
                new ItemStack(Items.PIG_SPAWN_EGG), BigNumber.valueOf(2), false));
        assertAmount("5", fixture.sourceAmount());
        fixture.assertUncommitted();
    }

    private enum SourceKind { CAPTURE, LOCAL }

    private static final class Fixture {
        private final SourceKind kind;
        private final MemoryLevel level;
        private final BiologicalCatchHubBlockEntity capture;
        private final BiologicalProcessingHubBlockEntity processor;

        private Fixture(SourceKind kind, String amount) throws ReflectiveOperationException {
            this.kind = kind;
            level = allocate(MemoryLevel.class);
            level.entities = new HashMap<>();
            level.failures = new ArrayDeque<>();
            level.storage = new MemoryDataStorage();
            MemoryServer server = allocate(MemoryServer.class);
            server.level = level;
            level.server = server;
            capture = new BiologicalCatchHubBlockEntity(BlockEntityType.CHEST, CAPTURE_POS,
                    Blocks.CHEST.defaultBlockState());
            processor = new BiologicalProcessingHubBlockEntity(BlockEntityType.CHEST, PROCESSOR_POS,
                    Blocks.CHEST.defaultBlockState());
            level.place(capture);
            level.place(processor);
            capture.setOwner(OWNER);
            processor.setOwner(OWNER);
            assertTrue(capture.canSupply(processor));
            if (kind == SourceKind.CAPTURE) {
                capture.getOutputInventory().add(new ItemStack(Items.PIG_SPAWN_EGG), quantity(amount));
            } else {
                processor.input().setStackInSlot(0, new ItemStack(Items.PIG_SPAWN_EGG, Integer.parseInt(amount)));
                capture.getOutputInventory().add(new ItemStack(Items.PIG_SPAWN_EGG), BigNumber.valueOf(11));
            }
            processor.selectOutput(PIG, new ItemStack(Items.BONE));
            processor.getOutputInventory().add(new ItemStack(Items.PORKCHOP), BigNumber.valueOf(7));
            processor.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(100000), false);
        }

        private BlockPos sourcePosition() {
            return kind == SourceKind.CAPTURE ? CAPTURE_POS : PROCESSOR_POS;
        }

        private BigNumber sourceAmount() {
            return kind == SourceKind.CAPTURE ? capture.getOutputInventory().total()
                    : BigNumber.valueOf(processor.input().getStackInSlot(0).getCount());
        }

        private void processCycle() {
            for (int tick = 0; tick < 5; tick++) processor.tick();
        }

        private void assertUncommitted() {
            assertAmount("0", processor.processed());
            assertAmount("100000", processor.getAvailableEnergy());
            assertAmount("7", processor.getOutputInventory().total());
            assertEquals(1, processor.getOutputInventory().entries().size());
            assertTrue(processor.getOutputInventory().entries().getFirst().stack().is(Items.PORKCHOP));
            if (kind == SourceKind.LOCAL) assertAmount("11", capture.getOutputInventory().total());
        }

        private void assertReloaded(String source, String output, String processed) throws IOException {
            assertReloaded(source, quantity(output), processed);
        }

        private void assertReloaded(String source, BigNumber output, String processed) throws IOException {
            var captureTag = new CompoundTag();
            capture.saveAdditional(captureTag, registries());
            var processorTag = new CompoundTag();
            processor.saveAdditional(processorTag, registries());
            var restoredCapture = new BiologicalCatchHubBlockEntity(BlockEntityType.CHEST,
                    CAPTURE_POS, Blocks.CHEST.defaultBlockState());
            restoredCapture.loadAdditional(binaryRoundTrip(captureTag), registries());
            var restoredProcessor = new BiologicalProcessingHubBlockEntity(BlockEntityType.CHEST,
                    PROCESSOR_POS, Blocks.CHEST.defaultBlockState());
            restoredProcessor.loadAdditional(binaryRoundTrip(processorTag), registries());
            assertAmount(source, kind == SourceKind.CAPTURE ? restoredCapture.getOutputInventory().total()
                    : BigNumber.valueOf(restoredProcessor.input().getStackInSlot(0).getCount()));
            if (quantity(source).signum() > 0) {
                ItemStack sourceStack = kind == SourceKind.CAPTURE
                        ? restoredCapture.getOutputInventory().entries().getFirst().stack()
                        : restoredProcessor.input().getStackInSlot(0);
                assertTrue(sourceStack.is(Items.PIG_SPAWN_EGG));
            }
            assertEquals(0, output.compareTo(restoredProcessor.getOutputInventory().total()));
            assertAmount(processed, restoredProcessor.processed());
            assertEquals(capture.machineIdentity(), restoredCapture.machineIdentity());
            assertEquals(processor.machineIdentity(), restoredProcessor.machineIdentity());
            if (kind == SourceKind.LOCAL) assertAmount("11", restoredCapture.getOutputInventory().total());
        }
    }

    private static final class MemoryServer extends DedicatedServer {
        private MemoryLevel level;

        private MemoryServer() {
            super(null, null, null, null, null, null, null, null);
            throw new AssertionError("The reservation fixture must not start a server");
        }

        @Override public ServerLevel getLevel(ResourceKey<Level> dimension) {
            return Level.OVERWORLD.equals(dimension) ? level : null;
        }
    }

    private static final class MemoryDataStorage extends DimensionDataStorage {
        private final Map<String, SavedData> values = new HashMap<>();

        private MemoryDataStorage() { super(null, null, registries()); }

        @Override
        @SuppressWarnings("unchecked")
        public <Value extends SavedData> Value get(SavedData.Factory<Value> factory, String name) {
            return (Value) values.get(name);
        }

        @Override public void set(String name, SavedData value) { values.put(name, value); }
        @Override public void save() { throw new AssertionError("The reservation fixture must not save a world"); }
    }

    private static final class MemoryLevel extends ServerLevel {
        private Map<BlockPos, BlockEntity> entities;
        private MemoryServer server;
        private MemoryDataStorage storage;
        private BlockPos failurePosition;
        private Deque<Throwable> failures;

        private MemoryLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("The reservation fixture must not start a world");
        }

        private void place(BlockEntity entity) {
            entities.put(entity.getBlockPos(), entity);
            entity.setLevel(this);
        }

        private void failAt(BlockPos position, Throwable... notifications) {
            failurePosition = position;
            failures.clear();
            failures.addAll(List.of(notifications));
        }

        private void clearFailures() { failures.clear(); }
        @Override public MinecraftServer getServer() { return server; }
        @Override public DimensionDataStorage getDataStorage() { return storage; }
        @Override public RegistryAccess registryAccess() {
            return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        }
        @Override public ResourceKey<Level> dimension() { return Level.OVERWORLD; }
        @Override public boolean hasChunkAt(BlockPos position) { return true; }
        @Override public BlockEntity getBlockEntity(BlockPos position) { return entities.get(position); }
        @Override public BlockState getBlockState(BlockPos position) {
            BlockEntity entity = entities.get(position);
            return entity == null ? Blocks.AIR.defaultBlockState() : entity.getBlockState();
        }
        @Override public void updateNeighbourForOutputSignal(BlockPos position, Block block) { }

        @Override
        public void blockEntityChanged(BlockPos position) {
            if (!position.equals(failurePosition) || failures.isEmpty()) return;
            Throwable failure = failures.removeFirst();
            if (failure instanceof RuntimeException runtimeFailure) throw runtimeFailure;
            throw (Error) failure;
        }
    }

    private static CompoundTag binaryRoundTrip(CompoundTag tag) throws IOException {
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <Value> Value allocate(Class<Value> type) throws ReflectiveOperationException {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        return type.cast(unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field(unsafe, "theUnsafe").get(null), type));
    }

    private static void assertAmount(String expected, BigNumber actual) {
        assertEquals(0, quantity(expected).compareTo(actual));
    }

    private static BigNumber quantity(String amount) {
        return amount.equals("1e(1e11)") ? BigNumber.scientific("1", "100000000000") : new BigNumber(amount);
    }
}
