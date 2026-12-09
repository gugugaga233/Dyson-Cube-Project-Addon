package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchBatchPlan;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchMaterialPlan;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;

class BatchPlanPreviewTest {
    private static final ResourceLocation IRON_NUGGET = ResourceLocation.withDefaultNamespace("iron_nugget");
    private static final ResourceLocation IRON_INGOT = ResourceLocation.withDefaultNamespace("iron_ingot");

    @ParameterizedTest
    @ValueSource(strings = {"2", "1e30", "1e(1e11)"})
    void directWorkbenchRequestsDebitLeafInputsWithoutPlanningPower(String amountText) throws Exception {
        var fixture = createFixture();
        fixture.cpu.network.powerLimit = 0;
        var requested = com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput.parse(amountText);
        var required = requested.multiply(CraftingQuantity.of(81));
        var inventory = DysonBatchTestSupport.cell();
        var output = AEItemKey.of(Items.IRON_BLOCK);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(IRON_NUGGET, required.toFluxValue())));
        var watcher = new DriveWatcher(inventory, () -> {});
        fixture.cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(watcher, 0));

        var preview = DysonWorkbenchBatchExecutor.preview(fixture.level, fixture.cpu.network.grid,
                DysonBatchTestSupport.SOURCE, output, requested);
        assertEquals("ready", preview.status());
        assertEquals(required, DysonBatchTestSupport.amount(inventory, IRON_NUGGET));
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(inventory, output.getId()));
        String previewId = UUID.randomUUID().toString();
        var session = new BatchPreviewSession();
        session.remember(previewId, output.getId().toString(), amountText, fixture.cpu.network.grid, 100, preview);
        var journal = new com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData();
        UUID request = UUID.randomUUID();
        var result = DysonAETerminalMenu.submitPreviewedBatch(fixture.level, fixture.cpu.network.grid,
                DysonBatchTestSupport.SOURCE, journal, UUID.randomUUID(), UUID.randomUUID(),
                request + "|" + output.getId() + "|" + amountText + "|" + previewId, session, 101);

        assertEquals("committed", result.status());
        assertEquals(Map.of(IRON_NUGGET, required), journal.get(request).inputs());
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(inventory, IRON_NUGGET));
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(inventory, IRON_INGOT));
        assertEquals(requested, DysonBatchTestSupport.amount(inventory, output.getId()));
        assertEquals(0, fixture.cpu.network.simulatedPowerCalls);
        assertEquals(0, fixture.cpu.network.modulatedPowerCalls);
        assertTrue(fixture.provider.dispatched.isEmpty());
        assertFalse(fixture.cpu.logic.hasJob());
        assertEquals(0, fixture.cpu.network.linkAttachments);
        long withdrawn = amountText.equals("2") ? 2 : 1;
        assertEquals(withdrawn, watcher.extract(output, withdrawn, appeng.api.config.Actionable.MODULATE,
                DysonBatchTestSupport.SOURCE));
        assertEquals(requested.subtract(CraftingQuantity.of(withdrawn)),
                DysonBatchTestSupport.amount(inventory, output.getId()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2", "1e30", "1e(1e11)"})
    void connectedDysonUnitsQualifyWithoutAnyNativeCpuEntry(String amountText) throws Exception {
        var fixture = createFixture();
        fixture.cpu.network.cpus().clear();
        fixture.cpu.network.powerLimit = 0;
        assertTrue(fixture.cpu.network.cpus().isEmpty());
        for (var node : fixture.cpu.batchNodes()) {
            assertTrue(fixture.cpu.network.nodes.contains(node));
            assertTrue(node.isActive());
            assertEquals(fixture.cpu.network.grid, node.getGrid());
            assertEquals(node, ((appeng.blockentity.crafting.CraftingBlockEntity) node.getOwner()).getActionableNode());
        }
        var requested = com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput.parse(amountText);
        var required = requested.multiply(CraftingQuantity.of(81));
        var inventory = DysonBatchTestSupport.cell();
        var output = AEItemKey.of(Items.IRON_BLOCK);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(IRON_NUGGET, required.toFluxValue())));
        var watcher = new DriveWatcher(inventory, () -> {});
        fixture.cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(watcher, 0));

        var preview = DysonWorkbenchBatchExecutor.preview(fixture.level, fixture.cpu.network.grid,
                DysonBatchTestSupport.SOURCE, output, requested);
        assertEquals("ready", preview.status());
        assertEquals(required, DysonBatchTestSupport.amount(inventory, IRON_NUGGET));
        String previewId = UUID.randomUUID().toString();
        var session = new BatchPreviewSession();
        session.remember(previewId, output.getId().toString(), amountText, fixture.cpu.network.grid, 100, preview);
        var journal = new com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData();
        UUID request = UUID.randomUUID();
        var result = DysonAETerminalMenu.submitPreviewedBatch(fixture.level, fixture.cpu.network.grid,
                DysonBatchTestSupport.SOURCE, journal, UUID.randomUUID(), UUID.randomUUID(),
                request + "|" + output.getId() + "|" + amountText + "|" + previewId, session, 101);

        assertEquals("committed", result.status());
        assertEquals(Map.of(IRON_NUGGET, required), journal.get(request).inputs());
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(inventory, IRON_NUGGET));
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(inventory, IRON_INGOT));
        assertEquals(requested, DysonBatchTestSupport.amount(inventory, output.getId()));
        assertEquals(0, fixture.cpu.network.simulatedPowerCalls);
        assertEquals(0, fixture.cpu.network.modulatedPowerCalls);
        assertTrue(fixture.provider.dispatched.isEmpty());
        assertFalse(fixture.cpu.logic.hasJob());
        assertEquals(0, fixture.cpu.network.linkAttachments);
        assertEquals(1, watcher.extract(output, 1, appeng.api.config.Actionable.MODULATE,
                DysonBatchTestSupport.SOURCE));
        assertEquals(requested.subtract(CraftingQuantity.of(1)),
                DysonBatchTestSupport.amount(inventory, output.getId()));
    }

    @ParameterizedTest
    @CsvSource({"2,-7", "2,7", "1e30,-7", "1e30,7", "1e(1e11),-7", "1e(1e11),7"})
    void readableCellMountFeedsIndependentBatchDespiteAnotherDeniedMount(String amountText,
                                                                         int deniedPriority) throws Exception {
        var fixture = createFixture();
        fixture.cpu.network.cpus().clear();
        fixture.cpu.network.powerLimit = 0;
        var requested = com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput.parse(amountText);
        var required = requested.multiply(CraftingQuantity.of(81));
        ItemStack backing = new ItemStack(Items.STONE);
        var inventory = DysonBatchTestSupport.cell(backing);
        var output = AEItemKey.of(Items.IRON_BLOCK);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(IRON_NUGGET, required.toFluxValue())));
        var denied = new DriveWatcher(inventory, () -> {});
        denied.setAllowExtraction(false);
        denied.setExtractFiltering(true, true);
        var allowed = new DriveWatcher(inventory, () -> {});
        assertEquals(0L, denied.extract(AEItemKey.of(Items.IRON_NUGGET), 1L,
                appeng.api.config.Actionable.SIMULATE, DysonBatchTestSupport.SOURCE));
        fixture.cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(denied, deniedPriority));
        fixture.cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(allowed, 0));
        var before = backing.get(DysonBatchTestSupport.CONTENTS).copy();

        var preview = DysonWorkbenchBatchExecutor.preview(fixture.level, fixture.cpu.network.grid,
                DysonBatchTestSupport.SOURCE, output, requested);

        assertEquals("ready", preview.status());
        assertEquals(before, backing.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(required, DysonBatchTestSupport.amount(inventory, IRON_NUGGET));
        String previewId = UUID.randomUUID().toString();
        var session = new BatchPreviewSession();
        session.remember(previewId, output.getId().toString(), amountText, fixture.cpu.network.grid, 100, preview);
        var journal = new com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData();
        UUID request = UUID.randomUUID();
        var result = DysonAETerminalMenu.submitPreviewedBatch(fixture.level, fixture.cpu.network.grid,
                DysonBatchTestSupport.SOURCE, journal, UUID.randomUUID(), UUID.randomUUID(),
                request + "|" + output.getId() + "|" + amountText + "|" + previewId, session, 101);

        assertEquals("committed", result.status());
        assertEquals(Map.of(IRON_NUGGET, required), journal.get(request).inputs());
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(inventory, IRON_NUGGET));
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(inventory, IRON_INGOT));
        assertEquals(requested, DysonBatchTestSupport.amount(inventory, output.getId()));
        assertEquals(0, fixture.cpu.network.simulatedPowerCalls);
        assertEquals(0, fixture.cpu.network.modulatedPowerCalls);
        assertTrue(fixture.provider.dispatched.isEmpty());
        assertFalse(fixture.cpu.logic.hasJob());
        assertEquals(0, fixture.cpu.network.linkAttachments);
        assertEquals(1, allowed.extract(output, 1, appeng.api.config.Actionable.MODULATE,
                DysonBatchTestSupport.SOURCE));
        assertEquals(requested.subtract(CraftingQuantity.one()),
                DysonBatchTestSupport.amount(inventory, output.getId()));
    }

    @Test
    void readyPreviewUsesServerStorageWithoutChangingCellJournalOrCreatingCraftingWork() throws Exception {
        var fixture = createFixture();
        ItemStack backing = new ItemStack(Items.STONE);
        AtomicInteger saves = new AtomicInteger();
        var inventory = new DysonStorageCellInventory(backing, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        AEItemKey nuggets = AEItemKey.of(Items.IRON_NUGGET);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                Map.of(IRON_NUGGET, CraftingQuantity.of(162).toFluxValue())));
        fixture.cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(inventory, () -> { }), 0));
        var before = backing.get(DysonBatchTestSupport.CONTENTS).copy();
        int savesBefore = saves.get();

        var preview = DysonWorkbenchBatchExecutor.preview(fixture.level, fixture.cpu.network.grid,
                DysonBatchTestSupport.SOURCE, AEItemKey.of(Items.IRON_BLOCK), CraftingQuantity.of(2));
        var json = preview.page(UUID.randomUUID().toString(), "minecraft:iron_block", "2", 0);
        var response = BatchPlanPreview.decode(json);

        assertEquals("ready", preview.status());
        assertEquals(3, response.rows().size());
        assertEquals("2", row(response, "minecraft:iron_block").needed());
        assertEquals("18", row(response, "minecraft:iron_ingot").needed());
        assertEquals("162", row(response, "minecraft:iron_nugget").needed());
        assertEquals("162", row(response, "minecraft:iron_nugget").available());
        assertEquals("0", row(response, "minecraft:iron_nugget").missing());
        assertEquals(before, backing.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(savesBefore, saves.get());
        assertEquals(CraftingQuantity.of(162), CraftingQuantity.from(inventory.getExactAmount(IRON_NUGGET)));
        assertTrue(backing.get(DysonBatchTestSupport.CONTENTS).getList("transactions", 8).isEmpty());
        assertEquals(0, fixture.cpu.network.cacheInvalidations);
        assertTrue(fixture.provider.dispatched.isEmpty());
        assertFalse(fixture.cpu.logic.hasJob());
        assertEquals(0, fixture.cpu.network.linkAttachments);
        assertEquals(0, fixture.cpu.network.modulatedPowerCalls);
    }

    @Test
    void missingMaterialPreviewReportsDeficitWithoutMutatingMountedCell() throws Exception {
        var fixture = createFixture();
        ItemStack backing = new ItemStack(Items.STONE);
        var inventory = DysonBatchTestSupport.cell(backing);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                Map.of(IRON_NUGGET, CraftingQuantity.of(80).toFluxValue())));
        fixture.cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(inventory, () -> { }), 0));
        var before = backing.get(DysonBatchTestSupport.CONTENTS).copy();

        var preview = DysonWorkbenchBatchExecutor.preview(fixture.level, fixture.cpu.network.grid,
                DysonBatchTestSupport.SOURCE, AEItemKey.of(Items.IRON_BLOCK), CraftingQuantity.of(2));
        var response = BatchPlanPreview.decode(preview.page(UUID.randomUUID().toString(),
                "minecraft:iron_block", "2", 0));

        assertEquals("inputs", preview.status());
        assertEquals("82", row(response, "minecraft:iron_nugget").missing());
        assertEquals(before, backing.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(CraftingQuantity.of(80), CraftingQuantity.from(inventory.getExactAmount(IRON_NUGGET)));
        assertTrue(backing.get(DysonBatchTestSupport.CONTENTS).getList("transactions", 8).isEmpty());
        assertEquals(0, fixture.cpu.network.cacheInvalidations);
        assertTrue(fixture.provider.dispatched.isEmpty());
        assertFalse(fixture.cpu.logic.hasJob());
        assertEquals(0, fixture.cpu.network.linkAttachments);
        assertEquals(0, fixture.cpu.network.modulatedPowerCalls);
    }

    @Test
    void unreadableCellFailureDoesNotRestoreClearOrSaveItsContents() throws Exception {
        var fixture = createFixture();
        ItemStack backing = new ItemStack(Items.STONE);
        AtomicInteger saves = new AtomicInteger();
        var inventory = new DysonStorageCellInventory(backing, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                Map.of(IRON_NUGGET, CraftingQuantity.of(162).toFluxValue())));
        fixture.cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(inventory, 0));
        backing.remove(DysonBatchTestSupport.CONTENTS);
        var components = backing.getComponentsPatch();
        int savesBefore = saves.get();

        var preview = DysonWorkbenchBatchExecutor.preview(fixture.level, fixture.cpu.network.grid,
                DysonBatchTestSupport.SOURCE, AEItemKey.of(Items.IRON_BLOCK), CraftingQuantity.of(2));

        assertTrue(List.of("network", "inputs").contains(preview.status()));
        assertEquals(components, backing.getComponentsPatch());
        assertFalse(backing.has(DysonBatchTestSupport.CONTENTS));
        assertEquals(savesBefore, saves.get());
        assertEquals(0, fixture.cpu.network.cacheInvalidations);
        assertEquals(0, fixture.cpu.network.modulatedPowerCalls);
        assertFalse(fixture.cpu.logic.hasJob());
        assertEquals(0, fixture.cpu.network.linkAttachments);
    }

    @Test
    void extractionDeniedByMountedCellIsNotReportedAsAvailableOrMutated() throws Exception {
        var fixture = createFixture();
        ItemStack backing = new ItemStack(Items.STONE);
        AtomicInteger saves = new AtomicInteger();
        var inventory = new DysonStorageCellInventory(backing, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                Map.of(IRON_NUGGET, CraftingQuantity.of(162).toFluxValue())));
        var watcher = new DriveWatcher(inventory, () -> { });
        watcher.setAllowExtraction(false);
        watcher.setExtractFiltering(true, true);
        fixture.cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(watcher, 0));
        var before = backing.get(DysonBatchTestSupport.CONTENTS).copy();
        int savesBefore = saves.get();

        var preview = DysonWorkbenchBatchExecutor.preview(fixture.level, fixture.cpu.network.grid,
                DysonBatchTestSupport.SOURCE, AEItemKey.of(Items.IRON_BLOCK), CraftingQuantity.of(2));
        var response = BatchPlanPreview.decode(preview.page(UUID.randomUUID().toString(),
                "minecraft:iron_block", "2", 0));
        assertEquals("inputs", preview.status());
        assertEquals("0", row(response, "minecraft:iron_nugget").available());
        assertEquals("162", row(response, "minecraft:iron_nugget").missing());
        assertEquals(before, backing.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(savesBefore, saves.get());
        assertEquals(0, fixture.cpu.network.cacheInvalidations);
        assertEquals(0, fixture.cpu.network.modulatedPowerCalls);
        assertTrue(fixture.provider.dispatched.isEmpty());
        assertFalse(fixture.cpu.logic.hasJob());
        assertEquals(0, fixture.cpu.network.linkAttachments);
    }

    @Test
    void submitRechecksIngredientsAfterAReadyPreview() throws Exception {
        var fixture = createFixture();
        fixture.cpu.network.inventory.contents.add(AEItemKey.of(Items.IRON_NUGGET), 162);
        fixture.cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(fixture.cpu.network.inventory, 0));
        assertEquals("ready", DysonWorkbenchBatchExecutor.preview(fixture.level, fixture.cpu.network.grid,
                DysonBatchTestSupport.SOURCE, AEItemKey.of(Items.IRON_BLOCK), CraftingQuantity.of(2)).status());
        fixture.cpu.network.inventory.contents.remove(AEItemKey.of(Items.IRON_NUGGET), 1);
        var journal = new com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData();
        UUID request = UUID.randomUUID();

        var result = DysonAETerminalMenu.submitBatch(fixture.level, fixture.cpu.network.grid,
                DysonBatchTestSupport.SOURCE, journal, UUID.randomUUID(), UUID.randomUUID(),
                request + "|minecraft:iron_block|2");

        assertEquals("inputs", result.status());
        assertNull(journal.get(request));
        assertEquals(161, fixture.cpu.network.inventory.contents.get(AEItemKey.of(Items.IRON_NUGGET)));
        assertEquals(0, fixture.cpu.network.modulatedPowerCalls);
        assertFalse(fixture.cpu.logic.hasJob());
    }

    @Test
    void pagesBoundSynchronizationWithoutDroppingMaterialsOrDigits() {
        List<BatchPlanPreview.Material> rows = new ArrayList<>();
        for (int index = 0; index < 60; index++) {
            rows.add(new BatchPlanPreview.Material("minecraft:stone", Integer.toString(index), "0", "0", "0"));
        }
        var plan = new BatchPlanPreview.Plan("ready", rows);
        int received = 0;
        for (int page = 0; page < 3; page++) {
            String json = plan.page("id", "minecraft:stone", "1", page);
            var decoded = BatchPlanPreview.decode(json);
            assertEquals(60, decoded.total());
            assertEquals(3, decoded.pages());
            received += decoded.rows().size();
            assertTrue(json.length() <= BatchPlanPreview.MAX_JSON_LENGTH);
        }
        assertEquals(60, received);
    }

    @Test
    void previewRateLimitIsPerPlayerAndRejectsRapidRepeats() {
        var requests = new ConcurrentHashMap<UUID, Integer>();
        UUID player = UUID.randomUUID();
        assertTrue(DysonAETerminalMenu.allow(requests, player, 100));
        assertFalse(DysonAETerminalMenu.allow(requests, player, 100));
        assertFalse(DysonAETerminalMenu.allow(requests, player, 109));
        assertTrue(DysonAETerminalMenu.allow(requests, UUID.randomUUID(), 101));
        assertTrue(DysonAETerminalMenu.allow(requests, player, 110));
    }

    @Test
    void countDisplayKeepsFullScientificCountsWithoutEnergyUnits() {
        assertEquals("0", BatchPlanPreview.count(CraftingQuantity.zero()));
        assertEquals("162", BatchPlanPreview.count(CraftingQuantity.of(162)));
        String huge = BatchPlanPreview.count(
                com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput.parse("1e10000"));
        assertTrue(huge.contains("10000"));
        assertFalse(huge.contains("FE"));
        assertFalse(huge.contains("..."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2e30", "2e(1e11)", "1e(1e1000)"})
    void actualMaterialPagesUseCompactCountsWithoutRewritingTheOrderQuantity(String input) {
        var quantity = com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput.parse(input);
        var key = AEItemKey.of(Items.IRON_INGOT);
        var order = new WorkbenchBatchPlan<>(key, quantity, quantity, Map.of(), Map.of(), Map.of(), Map.of(), 1);
        var material = new WorkbenchMaterialPlan.Material<>(key, quantity, quantity, CraftingQuantity.zero(), quantity);
        var preview = BatchPlanPreview.from(new WorkbenchMaterialPlan<>(order, List.of(material)));
        var response = BatchPlanPreview.decode(preview.page("preview", "minecraft:iron_ingot", input, 0));
        String compact = com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils.getCompactBigNumber(quantity.toFluxValue());

        assertEquals("ready", response.status());
        assertEquals(compact, response.rows().getFirst().needed());
        assertEquals(compact, response.rows().getFirst().available());
        assertEquals(compact, response.rows().getFirst().craftable());
        assertEquals("0", response.rows().getFirst().missing());
        assertEquals(input, response.amount());
        assertEquals(quantity, order.requestedAmount());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1e10000", "1e(1e11)", "1.47995394014050789169880312980678e10000"})
    void materialCountsUseTheCompactEnergyDisplayInsteadOfInternalCalculations(String input) {
        var quantity = com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput.parse(input);

        String display = BatchPlanPreview.compactCount(quantity);

        assertEquals(com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils.getCompactBigNumber(
                quantity.toFluxValue()), display);
        assertTrue(display.length() < 64);
        assertTrue(display.contains("E"));
        assertFalse(display.contains(" x "));
        assertFalse(display.contains("array"));
        assertFalse(display.contains("FE"));
    }

    @Test
    void layeredMaterialCountsDoNotExposeFluxArrayDigits() {
        var quantity = CraftingQuantity.from(sonar.fluxnetworks.api.energy.BigNumber.fromExponentDigit(
                "5.8012448129723429130797169411635944748933049897405429",
                0, 526, 2_488_126_415_135_961L));

        String display = BatchPlanPreview.compactCount(quantity);

        assertEquals(com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils.getCompactBigNumber(
                quantity.toFluxValue()), display);
        assertTrue(display.length() < 64);
        assertTrue(display.contains("E("));
        assertFalse(display.contains("array"));
        assertFalse(display.contains("2^"));
    }

    @Test
    void previewSessionRejectsChangedRequestNetworkAndExpiredResults() {
        BatchPreviewSession session = new BatchPreviewSession();
        Object network = new Object();
        session.remember("id", "minecraft:iron_block", "2", network, 100,
                new BatchPlanPreview.Plan("ready", List.of()));

        assertTrue(session.ready("id", "minecraft:iron_block", "2", network, 199));
        assertFalse(session.ready("id", "minecraft:iron_block", "3", network, 101));
        assertFalse(session.ready("id", "minecraft:iron_block", "2", new Object(), 101));
        assertFalse(session.ready("id", "minecraft:iron_block", "2", network, 201));
        session.clear();
        assertFalse(session.ready("id", "minecraft:iron_block", "2", network, 101));
    }

    @Test
    void previewPayloadRejectsOversizedAndMalformedPages() {
        assertNull(BatchPlanPreview.decode("{"));
        assertNull(BatchPlanPreview.decode("x".repeat(BatchPlanPreview.MAX_JSON_LENGTH + 1)));
        assertNull(BatchPlanPreview.decode("{\"id\":\"x\",\"rows\":[],\"page\":2,\"pages\":1}"));
    }

    private static BatchPlanPreview.Material row(BatchPlanPreview.Response response, String item) {
        return response.rows().stream().filter(row -> row.item().equals(item)).findFirst().orElseThrow();
    }

    private static RecipeHolder<CraftingRecipe> recipe(String id, net.minecraft.world.item.Item output,
                                                         Ingredient ingredient, int inputAmount) {
        NonNullList<Ingredient> input = NonNullList.create();
        for (int index = 0; index < inputAmount; index++) input.add(ingredient);
        return new RecipeHolder<>(ResourceLocation.fromNamespaceAndPath("dyson_preview_test", id),
                new ShapelessRecipe("", CraftingBookCategory.MISC, new ItemStack(output), input));
    }

    private static Fixture createFixture() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var cpu = DysonCpuSessionTestSupport.fixture();
        var nuggetToIngot = recipe("nugget_to_ingot", Items.IRON_INGOT,
                Ingredient.of(Items.IRON_NUGGET), 9);
        var ingotToBlock = recipe("ingot_to_block", Items.IRON_BLOCK,
                Ingredient.of(Items.IRON_INGOT), 9);
        List<IPatternDetails> patterns = List.of(
                DysonWorkbenchPatternTestSupport.encode(level, nuggetToIngot, false,
                        DysonWorkbenchPatternTestSupport.grid(repeated(Items.IRON_NUGGET, 9))),
                DysonWorkbenchPatternTestSupport.encode(level, ingotToBlock, false,
                        DysonWorkbenchPatternTestSupport.grid(repeated(Items.IRON_INGOT, 9))));
        var provider = new DysonCpuSessionTestSupport.Provider(patterns.toArray(IPatternDetails[]::new));
        cpu.network.service.addGlobalCraftingProvider(provider);
        return new Fixture(level, cpu, provider);
    }

    private static ItemStack[] repeated(net.minecraft.world.item.Item item, int count) {
        ItemStack[] result = new ItemStack[count];
        for (int index = 0; index < count; index++) result[index] = new ItemStack(item);
        return result;
    }

    private record Fixture(DysonWorkbenchPatternTestSupport.RecipeLevel level,
                           DysonCpuSessionTestSupport.Fixture cpu,
                           DysonCpuSessionTestSupport.Provider provider) {
    }
}
