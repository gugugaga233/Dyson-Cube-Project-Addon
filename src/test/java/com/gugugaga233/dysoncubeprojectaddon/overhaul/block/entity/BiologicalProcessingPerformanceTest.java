package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.packs;
import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.registries;
import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.jei.VanillaBootstrapExtension;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalCatalog;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrices;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootSimulator;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalTarget;
import java.lang.reflect.Field;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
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
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Measures real biological catalog and settlement paths with restored global caches")
class BiologicalProcessingPerformanceTest {
    private static final int WARMUP_ITERATIONS = 5;
    private static final int MEASURED_ITERATIONS = 20;
    private static final ResourceLocation PIG = ResourceLocation.parse("minecraft:pig");
    private static final UUID OWNER = UUID.fromString("e4da7509-8d8c-447e-bcf5-f2ac259e7b42");
    private static final BlockPos CAPTURE_POS = new BlockPos(0, 64, 0);
    private static final BlockPos PROCESSOR_POS = CAPTURE_POS.east();
    private static final BigInteger PARALLEL_LEVEL = new BigInteger("1000000000000");
    private Object originalMatrices;
    private Object originalCatalog;
    private boolean capturedGlobalState;
    @TempDir Path root;

    @BeforeEach
    void preserveGlobalState() throws ReflectiveOperationException {
        VanillaBootstrapExtension.ensureBootstrapped();
        originalMatrices = field(BiologicalLootMatrices.class, "matrices").get(null);
        originalCatalog = field(BiologicalCatalog.class, "cachedTargets").get(null);
        capturedGlobalState = true;
        BiologicalCatalog.invalidate();
    }

    @AfterEach
    void restoreGlobalState() throws ReflectiveOperationException {
        if (!capturedGlobalState) return;
        try {
            field(BiologicalLootMatrices.class, "matrices").set(null, originalMatrices);
        } finally {
            field(BiologicalCatalog.class, "cachedTargets").set(null, originalCatalog);
        }
    }

    @Test
    void recordsRegisteredCatalogFixedCandidateMatricesAndWholeBigNumberSettlement(TestReporter reporter)
            throws Exception {
        StringBuilder report = new StringBuilder();
        report.append("Offline biological JVM benchmark; in-memory fixtures are not Minecraft TPS/MSPT.\n")
                .append("No elapsed-time pass/fail threshold. Timing excludes fixture construction and assertions.\n")
                .append("warmups=").append(WARMUP_ITERATIONS)
                .append(", measuredIterations=").append(MEASURED_ITERATIONS)
                .append(", java=").append(System.getProperty("java.version")).append('\n')
                .append("Counters observe list reads, reserve/refund callbacks and host save notifications; ")
                .append("they do not count every JVM instruction or BigNumber internal operation.\n")
                .append("Read-only list wrappers instrument production iteration; timings include this instrumentation.\n")
                .append("Catalog coverage is the current offline registry of non-MISC entities with standard ")
                .append("SpawnEggItem mappings; no unregistered entities or full-modpack coverage are fabricated.\n")
                .append("Multi-target filtering resolves explicit ID lists through production find/findByEgg; ")
                .append("GUI search/category filters and simultaneous multi-target machine execution are not covered.\n");

        List<BiologicalTarget> targets = recordCatalog(report);
        loadShippedMatrices();
        int shippedMaximum = recordShippedMatrices(targets, report);
        recordShippedSettlements(targets, shippedMaximum, report);
        recordLargeCandidateSettlements(report);

        report.append("All recorded samples verified actual source debit, selected product identity/yield, ")
                .append("energy debit, processed totals and batch/candidate work counts.\n");
        Path reportFile = Path.of(System.getProperty("java.io.tmpdir"), "dyson-biological-performance.txt");
        Files.writeString(reportFile, report, StandardCharsets.UTF_8);
        reporter.publishEntry("biological-performance", report.toString());
        reporter.publishEntry("biological-performance-report", reportFile.toAbsolutePath().toString());
    }

    private static List<BiologicalTarget> recordCatalog(StringBuilder report) throws ReflectiveOperationException {
        List<ResourceLocation> expected = new ArrayList<>();
        List<ResourceLocation> excluded = new ArrayList<>();
        for (var entry : BuiltInRegistries.ENTITY_TYPE.entrySet()) {
            if (entry.getValue().getCategory() != MobCategory.MISC
                    && SpawnEggItem.byId(entry.getValue()) != null) {
                expected.add(entry.getKey().location());
            } else {
                excluded.add(entry.getKey().location());
            }
        }
        expected.sort(Comparator.naturalOrder());
        excluded.sort(Comparator.naturalOrder());
        assertFalse(expected.isEmpty());
        assertFalse(excluded.isEmpty());
        long[] coldNanos = new long[MEASURED_ITERATIONS];
        for (int iteration = -WARMUP_ITERATIONS; iteration < MEASURED_ITERATIONS; iteration++) {
            BiologicalCatalog.invalidate();
            long started = System.nanoTime();
            List<BiologicalTarget> scanned = BiologicalCatalog.targets();
            recordTime(coldNanos, iteration, started);
            assertEquals(expected, scanned.stream().map(BiologicalTarget::id).toList());
            assertSame(scanned, BiologicalCatalog.targets());
        }
        report.append("registry: entityTypes=").append(BuiltInRegistries.ENTITY_TYPE.size())
                .append(", eligibleStandardEggTargets=").append(expected.size())
                .append(", excludedMiscOrWithoutStandardEgg=").append(excluded.size()).append('\n')
                .append("eligibleTargetIds=").append(expected).append('\n');
        appendTiming(report, "catalog-cold-scan", coldNanos,
                "registryEntriesPerScan=" + BuiltInRegistries.ENTITY_TYPE.size());

        List<BiologicalTarget> targets = List.copyOf(BiologicalCatalog.targets());
        CountingList<BiologicalTarget> countingTargets = new CountingList<>(targets);
        Field catalogField = field(BiologicalCatalog.class, "cachedTargets");
        catalogField.set(null, countingTargets);
        try {
            recordCatalogLookups(targets, countingTargets, false, report);
            recordCatalogLookups(targets, countingTargets, true, report);
            Set<Integer> widths = new LinkedHashSet<>(List.of(1, Math.min(8, targets.size()),
                    Math.min(32, targets.size()), targets.size()));
            for (int width : widths) {
                List<ResourceLocation> requested = new ArrayList<>();
                List<ResourceLocation> accepted = new ArrayList<>();
                long expectedVisits = 0;
                for (int request = 0; request < width; request++) {
                    int targetIndex = (int) ((long) request * targets.size() / width);
                    ResourceLocation id = targets.get(targetIndex).id();
                    requested.add(id);
                    accepted.add(id);
                    expectedVisits += targetIndex + 1L;
                }
                requested.add(excluded.getFirst());
                requested.add(excluded.getLast());
                expectedVisits += 2L * targets.size();
                long[] elapsed = new long[MEASURED_ITERATIONS];
                for (int iteration = -WARMUP_ITERATIONS; iteration < MEASURED_ITERATIONS; iteration++) {
                    countingTargets.reset();
                    List<ResourceLocation> actual = new ArrayList<>();
                    long started = System.nanoTime();
                    for (ResourceLocation id : requested) {
                        BiologicalCatalog.find(id).ifPresent(target -> actual.add(target.id()));
                    }
                    recordTime(elapsed, iteration, started);
                    assertEquals(accepted, actual);
                    assertEquals(expectedVisits, countingTargets.reads);
                }
                appendTiming(report, "multi-target-filter-" + width, elapsed,
                        "requestedIdsPerPass=" + requested.size() + ", acceptedPerPass=" + width
                                + ", catalogCandidateReadsPerPass=" + expectedVisits
                                + ", measuredCandidateReads=" + expectedVisits * MEASURED_ITERATIONS);
            }
        } finally {
            catalogField.set(null, targets);
        }
        return targets;
    }

    private static void recordCatalogLookups(List<BiologicalTarget> targets,
                                              CountingList<BiologicalTarget> countingTargets,
                                              boolean byEgg, StringBuilder report) {
        List<ItemStack> eggs = targets.stream().map(target -> new ItemStack(target.spawnEgg())).toList();
        long expectedReads = (long) targets.size() * (targets.size() + 1L) / 2L;
        long[] elapsed = new long[MEASURED_ITERATIONS];
        for (int iteration = -WARMUP_ITERATIONS; iteration < MEASURED_ITERATIONS; iteration++) {
            countingTargets.reset();
            List<ResourceLocation> found = new ArrayList<>();
            long started = System.nanoTime();
            for (int index = 0; index < targets.size(); index++) {
                var result = byEgg ? BiologicalCatalog.findByEgg(eggs.get(index))
                        : BiologicalCatalog.find(targets.get(index).id());
                found.add(result.orElseThrow().id());
            }
            recordTime(elapsed, iteration, started);
            assertEquals(targets.stream().map(BiologicalTarget::id).toList(), found);
            assertEquals(expectedReads, countingTargets.reads);
        }
        appendTiming(report, byEgg ? "catalog-all-standard-eggs" : "catalog-all-target-ids", elapsed,
                "lookupsPerPass=" + targets.size() + ", catalogCandidateReadsPerPass=" + expectedReads
                        + ", measuredCandidateReads=" + expectedReads * MEASURED_ITERATIONS);
    }

    private static void loadShippedMatrices() {
        try (var resources = packs(Path.of("src/main/resources"))) {
            BiologicalLootMatrices.reload(resources, registries());
        }
    }

    private static int recordShippedMatrices(List<BiologicalTarget> targets, StringBuilder report) {
        Map<ResourceLocation, Integer> supported = new LinkedHashMap<>();
        Map<ResourceLocation, String> unsupported = new LinkedHashMap<>();
        for (BiologicalTarget target : targets) {
            var prediction = BiologicalLootMatrices.predict(target.id());
            if (prediction.supported()) supported.put(target.id(), prediction.drops().size());
            else unsupported.put(target.id(), prediction.reason());
        }
        assertFalse(supported.isEmpty());
        int maximum = supported.values().stream().mapToInt(Integer::intValue).max().orElseThrow();
        long candidateCopies = supported.values().stream().mapToLong(Integer::longValue).sum();
        long[] elapsed = new long[MEASURED_ITERATIONS];
        for (int iteration = -WARMUP_ITERATIONS; iteration < MEASURED_ITERATIONS; iteration++) {
            List<BiologicalLootSimulator.Result> predictions = new ArrayList<>();
            long started = System.nanoTime();
            for (BiologicalTarget target : targets) predictions.add(BiologicalLootMatrices.predict(target.id()));
            recordTime(elapsed, iteration, started);
            for (int index = 0; index < targets.size(); index++) {
                ResourceLocation id = targets.get(index).id();
                var prediction = predictions.get(index);
                assertEquals(supported.containsKey(id), prediction.supported());
                if (prediction.supported()) assertEquals(supported.get(id).intValue(), prediction.drops().size());
                else assertEquals(unsupported.get(id), prediction.reason());
            }
        }
        report.append("shippedMatrices: supportedTargets=").append(supported.size())
                .append(", maximumCandidates=").append(maximum)
                .append(", unsupportedTargetsAndReasons=").append(unsupported).append('\n');
        appendTiming(report, "shipped-matrix-all-target-predictions", elapsed,
                "targetLookupsPerPass=" + targets.size() + ", returnedCandidateCopiesPerPass=" + candidateCopies);
        return maximum;
    }

    private void recordShippedSettlements(List<BiologicalTarget> targets, int maximum, StringBuilder report)
            throws ReflectiveOperationException {
        BiologicalTarget target = targets.stream().filter(candidate -> {
            var prediction = BiologicalLootMatrices.predict(candidate.id());
            return prediction.supported() && prediction.drops().size() == maximum;
        }).findFirst().orElseThrow();
        recordSettlementMatrix("shipped-maximum:" + target.id(), target, report);
    }

    private void recordLargeCandidateSettlements(StringBuilder report) throws Exception {
        List<Item> candidates = BuiltInRegistries.ITEM.entrySet().stream()
                .filter(entry -> entry.getValue() != Items.AIR)
                .sorted(Comparator.comparing(entry -> entry.getKey().location()))
                .map(Map.Entry::getValue).toList();
        assertTrue(candidates.size() >= 128, "The vanilla bootstrap must supply actual registered item identities");
        Set<Integer> sizes = new LinkedHashSet<>(List.of(1, 32, 128, Math.min(512, candidates.size())));
        report.append("Large-candidate matrices are explicit test datapack overrides for the registered pig, ")
                .append("using distinct real registered items; they are not shipped loot or new entity registrations.\n")
                .append("registeredNonAirItems=").append(candidates.size()).append(", candidateSizes=")
                .append(sizes).append('\n');
        BiologicalTarget target = BiologicalCatalog.find(PIG).orElseThrow();
        for (int size : sizes) {
            StringBuilder json = new StringBuilder("{\"drops\":[");
            for (int index = 0; index < size; index++) {
                if (index > 0) json.append(',');
                json.append("{\"id\":\"").append(BuiltInRegistries.ITEM.getKey(candidates.get(index)))
                        .append("\",\"count\":").append(1 + index % 7).append('}');
            }
            json.append("]}");
            write(root, PIG, json.toString());
            try (var resources = packs(root)) {
                BiologicalLootMatrices.reload(resources, registries());
            }
            var configured = BiologicalLootMatrices.predict(PIG);
            assertTrue(configured.supported());
            assertEquals(size, configured.drops().size());
            for (int index = 0; index < size; index++) {
                assertTrue(configured.drops().get(index).stack().is(candidates.get(index)));
                assertAmount(BigNumber.valueOf(1 + index % 7), configured.drops().get(index).amountPerInput());
            }
            recordSettlementMatrix("registered-item-fixture-" + size, target, report);
        }
    }

    private void recordSettlementMatrix(String label, BiologicalTarget target, StringBuilder report)
            throws ReflectiveOperationException {
        var sourcePrediction = BiologicalLootMatrices.predict(target.id());
        assertTrue(sourcePrediction.supported());
        int candidateCount = sourcePrediction.drops().size();
        long[] copyNanos = new long[MEASURED_ITERATIONS];
        for (int iteration = -WARMUP_ITERATIONS; iteration < MEASURED_ITERATIONS; iteration++) {
            long started = System.nanoTime();
            var prediction = BiologicalLootMatrices.predict(target.id());
            recordTime(copyNanos, iteration, started);
            assertTrue(prediction.supported());
            assertEquals(candidateCount, prediction.drops().size());
        }
        appendTiming(report, label + ":fixed-matrix-predict", copyNanos, "candidates=" + candidateCount);
        Set<Integer> selections = new LinkedHashSet<>(List.of(0, candidateCount - 1));
        List<Quantity> quantities = List.of(new Quantity("1", () -> BigNumber.valueOf(1)),
                new Quantity("64", () -> BigNumber.valueOf(64)),
                new Quantity("1e30", () -> new BigNumber("1e30")),
                new Quantity("BigNumber.scientific(1,100000000000)",
                        () -> BigNumber.scientific("1", "100000000000")));
        for (int selection : selections) {
            Work expectedWork = null;
            for (Quantity quantity : quantities) {
                long[] elapsed = new long[MEASURED_ITERATIONS];
                Work measuredWork = null;
                for (int iteration = -WARMUP_ITERATIONS; iteration < MEASURED_ITERATIONS; iteration++) {
                    var fixture = new SettlementFixture(target, sourcePrediction, selection, quantity.amount().get());
                    long started = System.nanoTime();
                    fixture.settle();
                    recordTime(elapsed, iteration, started);
                    Work actualWork = fixture.verify();
                    if (expectedWork == null) expectedWork = actualWork;
                    assertEquals(expectedWork, actualWork, "Work must depend on candidates/batches, not egg count");
                    if (iteration >= 0) measuredWork = measuredWork == null
                            ? actualWork : measuredWork.add(actualWork);
                }
                assertEquals(expectedWork.multiply(MEASURED_ITERATIONS), measuredWork);
                appendTiming(report, label + ":settleInput", elapsed,
                        "amount=" + quantity.label() + ", candidates=" + candidateCount + ", selectedIndex="
                                + selection + ", perBatch=" + expectedWork + ", measuredTotal=" + measuredWork);
            }
        }
    }

    private static void appendTiming(StringBuilder report, String label, long[] elapsed, String details) {
        Arrays.sort(elapsed);
        report.append(String.format(Locale.ROOT, "%s: %s, p50=%.3fms, p95=%.3fms%n", label, details,
                percentile(elapsed, 0.50), percentile(elapsed, 0.95)));
    }

    private static double percentile(long[] sorted, double fraction) {
        return sorted[(int) Math.ceil(sorted.length * fraction) - 1] / 1_000_000.0;
    }

    private static void recordTime(long[] elapsed, int iteration, long started) {
        long duration = System.nanoTime() - started;
        if (iteration >= 0) elapsed[iteration] = duration;
    }

    private record Quantity(String label, Supplier<BigNumber> amount) {
    }

    private record Work(long candidateReads, long reservations, long refunds,
                        long sourceNotifications, long processorNotifications) {
        private Work add(Work other) {
            return new Work(candidateReads + other.candidateReads, reservations + other.reservations,
                    refunds + other.refunds, sourceNotifications + other.sourceNotifications,
                    processorNotifications + other.processorNotifications);
        }

        private Work multiply(int iterations) {
            return new Work(candidateReads * iterations, reservations * iterations, refunds * iterations,
                    sourceNotifications * iterations, processorNotifications * iterations);
        }
    }

    private static final class CountingList<Value> extends AbstractList<Value> {
        private final List<Value> delegate;
        private long reads;

        private CountingList(List<Value> delegate) { this.delegate = delegate; }
        private void reset() { reads = 0; }
        @Override public int size() { return delegate.size(); }
        @Override public Value get(int index) { reads++; return delegate.get(index); }
    }

    private static final class SettlementFixture {
        private final MemoryLevel level;
        private final BiologicalCatchHubBlockEntity capture;
        private final BiologicalProcessingHubBlockEntity processor;
        private final BiologicalTarget target;
        private final ItemStack egg;
        private final ItemStack sentinelEgg;
        private final BigNumber amount;
        private final BiologicalLootSimulator.PredictedDrop selected;
        private final CountingList<BiologicalLootSimulator.PredictedDrop> drops;
        private final BiologicalLootSimulator.Result prediction;
        private final BigNumber available;
        private final int selection;
        private BigNumber reservedAmount;
        private long reservations;
        private long refunds;

        private SettlementFixture(BiologicalTarget target, BiologicalLootSimulator.Result sourcePrediction,
                                  int selection, BigNumber amount) throws ReflectiveOperationException {
            this.target = target;
            this.selection = selection;
            this.amount = amount.deepCopy();
            selected = sourcePrediction.drops().get(selection);
            drops = new CountingList<>(sourcePrediction.drops());
            prediction = new BiologicalLootSimulator.Result(true, drops, "");
            egg = new ItemStack(target.spawnEgg());
            sentinelEgg = new ItemStack(egg.is(Items.COW_SPAWN_EGG) ? Items.PIG_SPAWN_EGG : Items.COW_SPAWN_EGG);
            level = allocate(MemoryLevel.class);
            level.entities = new HashMap<>();
            level.notifications = new HashMap<>();
            level.storage = new MemoryDataStorage();
            level.server = allocate(MemoryServer.class);
            level.server.level = level;
            capture = new BiologicalCatchHubBlockEntity(BlockEntityType.CHEST,
                    CAPTURE_POS, Blocks.CHEST.defaultBlockState());
            processor = new BiologicalProcessingHubBlockEntity(BlockEntityType.CHEST,
                    PROCESSOR_POS, Blocks.CHEST.defaultBlockState());
            level.place(capture);
            level.place(processor);
            capture.setOwner(OWNER);
            processor.setOwner(OWNER);
            assertTrue(capture.canSupply(processor));
            capture.getOutputInventory().add(sentinelEgg, BigNumber.valueOf(11));
            capture.getOutputInventory().add(egg, amount);
            processor.selectOutput(target.id(), selected.stack());
            processor.setUpgradeLevels(PARALLEL_LEVEL, BigInteger.ZERO, BigInteger.ZERO);
            processor.getBigEnergyStorage().receiveEnergy(amount.deepCopy().multiplySmallInteger(100000), false);
            available = capture.extractForProcessing(processor, egg, amount.deepCopy(), true);
            assertAmount(amount, available);
            level.notifications.clear();
        }

        private void settle() {
            processor.settleInput(target, prediction, available, reserved -> {
                reservations++;
                reservedAmount = reserved.deepCopy();
                return capture.extractForProcessing(processor, egg, reserved, false);
            }, returned -> {
                refunds++;
                capture.getOutputInventory().add(egg, returned);
                capture.setChanged();
            });
        }

        private Work verify() {
            assertEquals("processed", processor.status());
            assertAmount(amount, reservedAmount);
            assertAmount(amount, processor.processed());
            assertAmount(amount, BiologicalProgressSavedData.get(level).processed(OWNER));
            assertAmount(BigNumber.ZERO, processor.getAvailableEnergy());
            var remaining = capture.getOutputInventory().entries();
            assertEquals(1, remaining.size());
            assertTrue(ItemStack.isSameItemSameComponents(sentinelEgg, remaining.getFirst().stack()));
            assertAmount(BigNumber.valueOf(11), remaining.getFirst().amount());
            var outputs = processor.getOutputInventory().entries();
            assertEquals(1, outputs.size());
            assertTrue(ItemStack.isSameItemSameComponents(selected.stack(), outputs.getFirst().stack()));
            assertAmount(amount.deepCopy().multiply(selected.amountPerInput()), outputs.getFirst().amount());
            for (int slot = 0; slot < processor.input().getSlots(); slot++) {
                assertTrue(processor.input().getStackInSlot(slot).isEmpty());
            }
            Work actual = new Work(drops.reads, reservations, refunds,
                    level.notifications.getOrDefault(CAPTURE_POS, 0L),
                    level.notifications.getOrDefault(PROCESSOR_POS, 0L));
            assertEquals(new Work(selection + 1L, 1, 0, 1, 2), actual);
            return actual;
        }
    }

    private static final class MemoryServer extends DedicatedServer {
        private MemoryLevel level;

        private MemoryServer() {
            super(null, null, null, null, null, null, null, null);
            throw new AssertionError("The performance fixture must not start a server");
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
        @Override public void save() { throw new AssertionError("The performance fixture must not save a world"); }
    }

    private static final class MemoryLevel extends ServerLevel {
        private Map<BlockPos, BlockEntity> entities;
        private Map<BlockPos, Long> notifications;
        private MemoryServer server;
        private MemoryDataStorage storage;

        private MemoryLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("The performance fixture must not start a world");
        }

        private void place(BlockEntity entity) {
            entities.put(entity.getBlockPos(), entity);
            entity.setLevel(this);
        }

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
        @Override public void blockEntityChanged(BlockPos position) { notifications.merge(position, 1L, Long::sum); }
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

    private static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual));
    }
}
