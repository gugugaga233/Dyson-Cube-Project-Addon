package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingSmeltSettings;
import com.gugugaga233.dysoncubeprojectaddon.testsupport.TestRuntimeRegistrationContext;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal.Stage;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Uses real processing quotes, hub configuration, saved data and registered Dyson cells")
class CookingProcessingTerminalSessionTest {
    private static final ResourceLocation ORE = ResourceLocation.parse("minecraft:iron_ore");
    private static final ResourceLocation INGOT = ResourceLocation.parse("minecraft:iron_ingot");
    private static final int PREVIEW_TICK = 10;
    private final CookingProcessingMachineAdapterTest configuration = new CookingProcessingMachineAdapterTest();

    @BeforeAll
    static void bootstrap() {
        CookingProcessingMachineAdapterTest.bootstrap();
        TestRuntimeRegistrationContext.ensureInitializedFor(CookingProcessingTerminalSessionTest.class);
        DysonDedicatedPatternTestSupport.bindDedicatedPatternItem();
        DysonDedicatedPatternTestSupport.bindPersistenceComponents();
    }

    @BeforeEach
    void configure() throws Exception {
        configuration.installMemoryConfiguration();
    }

    @AfterEach
    void restore() {
        configuration.restoreConfiguration();
    }

    @Test
    void realCatalogAndTerminalPreviewDoNotDebitOrChangeSavedState() throws Exception {
        var fixture = new Fixture();
        var receiver = fixture.cell(false);
        fixture.grid.mount(new DriveWatcher(receiver, () -> { }), 0);
        var before = fixture.state();

        var choices = CookingProcessingCatalog.find(fixture.machine.level, fixture.grid.grid,
                fixture.machine.player, AEItemKey.of(Items.IRON_INGOT), CraftingQuantity.of(2));

        assertEquals(1, choices.size());
        assertSame(fixture.machine.machine, choices.getFirst().machine());
        assertSame(fixture.machine.pattern, choices.getFirst().pattern());
        assertTrue(choices.getFirst().quote().isReadyAndCurrent(fixture.machine.machine,
                fixture.machine.player, fixture.machine.pattern));
        assertEquals(CraftingQuantity.of(2), choices.getFirst().quote().inputAmount());
        assertEquals(CraftingQuantity.of(24_000), choices.getFirst().quote().energyRequiredFe());

        var page = fixture.preview("2");

        assertEquals(1, page.total());
        assertEquals(1, page.pages());
        var row = page.rows().getFirst();
        assertEquals("ready", row.status());
        assertEquals(ORE.toString(), row.input());
        assertEquals(fixture.machine.recipe.id().toString(), row.recipe());
        assertEquals("minecraft:overworld@0,64,0", row.machine());
        assertEquals("2", row.operations());
        assertEquals("2", row.outputAmount());
        assertEquals("24000", row.energy());
        assertEquals("3", row.available());
        assertEquals("0", row.missing());
        assertEquals("24000", row.energyAvailable());
        assertEquals("0", row.energyMissing());
        assertEquals(before, fixture.state());
        assertTrue(receiver.getExactAmount(INGOT).isZero());
        assertEquals(0, fixture.grid.mountCalls);
        assertEquals(0, fixture.grid.cacheInvalidations);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ownerless-source", "unregistered-machine", "missing-saved-data"})
    void rejectedCatalogPreviewsDoNotClaimOwnershipOrCreateSavedData(String missing) throws Exception {
        var fixture = new Fixture();
        switch (missing) {
            case "ownerless-source" -> {
                fixture.machine.source.releaseOwnership();
                field(fixture.machine.source.getClass(), "ownerUuid").set(fixture.machine.source, null);
            }
            case "unregistered-machine" -> fixture.machine.machine.releaseOwnership();
            case "missing-saved-data" -> savedData(fixture.machine.level.getDataStorage()).clear();
            default -> throw new AssertionError(missing);
        }
        var before = fixture.state();

        assertTrue(CookingProcessingCatalog.find(fixture.machine.level, fixture.grid.grid,
                fixture.machine.player, AEItemKey.of(Items.IRON_INGOT), CraftingQuantity.one()).isEmpty());
        var page = fixture.preview("1");

        assertEquals(0, page.total());
        assertTrue(page.rows().isEmpty());
        assertEquals(before, fixture.state());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2e0", "+02", "2.0E0", "2e19", "1e(1e11)"})
    void scientificQuantityTextRoundTripsUnchangedAndSubmitsThroughFlux(String amount) throws Exception {
        var fixture = new Fixture();
        CraftingQuantity quantity = BatchQuantityInput.parse(amount);
        fixture.machine.upgrades(12_500_000_000L, 0, 0);
        fixture.machine.stock(quantity.toFluxValue());
        fixture.machine.energy(quantity.multiply(CraftingQuantity.of(12_000)).toFluxValue());
        var receiver = fixture.cell(true);
        fixture.grid.mount(new DriveWatcher(receiver, () -> { }), 0);
        var before = fixture.state();

        var page = fixture.preview(amount);

        assertEquals(amount, page.amount());
        assertEquals("ready", page.rows().getFirst().status());
        assertEquals(BatchPlanPreview.count(quantity), page.rows().getFirst().operations());
        assertEquals(BatchPlanPreview.count(quantity), page.rows().getFirst().outputAmount());
        assertEquals(before, fixture.state());

        var result = fixture.submit(page);

        assertEquals("delivered", result.status());
        assertEquals(quantity, CraftingQuantity.from(receiver.getExactAmount(INGOT)));
        assertTrue(fixture.machine.source.getAbsoluteMiningInventory().getItemAmount(ORE).isZero());
        assertTrue(fixture.machine.source.getLocalUpgradeEnergy().isZero());
        var order = fixture.journal.get(result.id());
        assertEquals(quantity, order.operations());
        assertEquals(quantity, order.outputAmount());
        assertEquals(1L, order.deliveryOperation());
        assertEquals(Stage.DELIVERED, order.stage());
        var committed = fixture.state();

        assertEquals("stale", fixture.submit(page).status());
        assertEquals(committed, fixture.state());
        assertEquals(quantity, CraftingQuantity.from(receiver.getExactAmount(INGOT)));
    }

    @Test
    void submissionDebitsTheRealSourceAndDeliversOnlyToTheCurrentGrid() throws Exception {
        var fixture = new Fixture();
        var current = fixture.cell(false);
        var disconnected = fixture.cell(false);
        var otherGrid = new DysonBatchTestSupport.Grid();
        otherGrid.mount(new DriveWatcher(disconnected, () -> { }), 100);
        fixture.grid.mount(new DriveWatcher(current, () -> { }), -100);
        var page = fixture.preview("2");

        var result = fixture.submit(page);

        assertEquals("delivered", result.status());
        assertEquals(CraftingQuantity.one(), fixture.stock());
        assertEquals(CraftingQuantity.zero(), fixture.energy());
        assertEquals(CraftingQuantity.of(2), CraftingQuantity.from(current.getExactAmount(INGOT)));
        assertTrue(disconnected.getExactAmount(INGOT).isZero());
        assertTrue(fixture.machine.machine.getProductInventory().itemEntries().isEmpty());
        assertEquals(0, otherGrid.mountCalls);
        assertEquals(0, fixture.grid.ordinary.insertCalls);
        var order = fixture.journal.get(result.id());
        assertTrue(order.inputSettled() && order.energySettled() && order.parallelSettled());
    }

    @Test
    void dedicatedSmeltingPatternCanBePreviewedAndSubmittedThroughTheTerminalSession() throws Exception {
        var fixture = new Fixture();
        fixture.useDedicatedPattern();
        var receiver = fixture.cell(false);
        fixture.grid.mount(new DriveWatcher(receiver, () -> { }), 0);

        var page = fixture.preview("2");

        assertEquals(1, page.total());
        assertEquals(fixture.machine.recipe.id().toString(), page.rows().getFirst().recipe());
        assertEquals("ready", page.rows().getFirst().status());
        assertEquals("24000", page.rows().getFirst().energy());
        assertTrue(receiver.getExactAmount(INGOT).isZero());

        var result = fixture.submit(page);

        assertEquals("delivered", result.status());
        assertEquals(CraftingQuantity.one(), fixture.stock());
        assertEquals(CraftingQuantity.zero(), fixture.energy());
        assertEquals(CraftingQuantity.of(2), CraftingQuantity.from(receiver.getExactAmount(INGOT)));
        assertEquals(Stage.DELIVERED, fixture.journal.get(result.id()).stage());
        assertTrue(fixture.journal.get(result.id()).inputSettled()
                && fixture.journal.get(result.id()).energySettled()
                && fixture.journal.get(result.id()).parallelSettled());
        assertTrue(fixture.machine.machine.getProductInventory().itemEntries().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"expired", "clock-rollback", "other-grid", "other-player", "other-terminal"})
    void submitRejectsExpiredOrReboundPreviewsWithoutSideEffects(String mismatch) throws Exception {
        var fixture = new Fixture();
        var page = fixture.preview("2");
        IGrid grid = fixture.grid.grid;
        UUID terminal = fixture.terminal;
        int tick = PREVIEW_TICK;
        switch (mismatch) {
            case "expired" -> tick += CookingProcessingPreviewSession.MAX_AGE_TICKS + 1;
            case "clock-rollback" -> tick--;
            case "other-grid" -> grid = fixture.otherGridWithMachine().grid;
            case "other-player" -> fixture.machine.player.setUUID(UUID.randomUUID());
            case "other-terminal" -> terminal = UUID.randomUUID();
            default -> throw new AssertionError(mismatch);
        }
        var before = fixture.state();

        var result = fixture.session.submit(fixture.machine.level, grid, SOURCE, fixture.journal,
                fixture.machine.player, terminal, submitPayload(page), tick);

        assertEquals("stale", result.status());
        assertNull(result.id());
        assertEquals(before, fixture.state());
    }

    @Test
    void previewRemainsValidAtTheExactAgeLimit() throws Exception {
        var fixture = new Fixture();
        var page = fixture.preview("1");

        var result = fixture.session.submit(fixture.machine.level, fixture.grid.grid, SOURCE,
                fixture.journal, fixture.machine.player, fixture.terminal, submitPayload(page),
                PREVIEW_TICK + CookingProcessingPreviewSession.MAX_AGE_TICKS);

        assertEquals("output_pending", result.status());
        assertEquals(CraftingQuantity.of(2), fixture.stock());
        assertEquals(CraftingQuantity.of(12_000), fixture.energy());
    }

    @ParameterizedTest
    @ValueSource(strings = {"preview-id", "choice", "malformed-choice", "quantity", "equivalent-quantity", "output"})
    void forgedSelectionCannotChangeOrConsumeTheRememberedQuote(String forgery) throws Exception {
        var fixture = new Fixture();
        var page = fixture.preview("2");
        String[] fields = submitPayload(page).split("\\|", -1);
        switch (forgery) {
            case "preview-id" -> fields[0] = UUID.randomUUID().toString();
            case "choice" -> fields[3] = UUID.randomUUID().toString();
            case "malformed-choice" -> fields[3] = "1-1-1-1-1";
            case "quantity" -> fields[2] = "1";
            case "equivalent-quantity" -> fields[2] = "2e0";
            case "output" -> fields[1] = ORE.toString();
            default -> throw new AssertionError(forgery);
        }
        var before = fixture.state();

        assertEquals("stale", fixture.submit(String.join("|", fields)).status());
        assertEquals(before, fixture.state());
        assertEquals("output_pending", fixture.submit(page).status());
        assertEquals(CraftingQuantity.one(), fixture.stock());
        assertEquals(CraftingQuantity.zero(), fixture.energy());
    }

    @Test
    void aNewPreviewInvalidatesAnOlderChoiceEvenForTheSameRecipeAndQuantity() throws Exception {
        var fixture = new Fixture();
        var oldPage = fixture.preview("1");
        var currentPage = fixture.preview("1");
        var before = fixture.state();

        assertNotEquals(oldPage.id(), currentPage.id());
        assertEquals("stale", fixture.submit(oldPage).status());
        assertEquals(before, fixture.state());
        assertEquals("output_pending", fixture.submit(currentPage).status());
    }

    @ParameterizedTest
    @ValueSource(strings = {"inactive", "offline", "foreign-grid", "absent-node", "removed-machine",
            "replaced-machine", "unloaded-machine", "missing-pattern"})
    void catalogOnlyListsCurrentActiveMachinesAndPatternsOnTheRequestingGrid(String unavailable) throws Exception {
        var fixture = new Fixture();
        assertTrue(fixture.machine.quote(1).isReady());
        fixture.changeAvailability(unavailable);
        var before = fixture.state();

        assertTrue(CookingProcessingCatalog.find(fixture.machine.level, fixture.grid.grid,
                fixture.machine.player, AEItemKey.of(Items.IRON_INGOT), CraftingQuantity.one()).isEmpty());
        var page = fixture.preview("1");

        assertEquals(0, page.total());
        assertTrue(page.rows().isEmpty());
        assertEquals("stale", fixture.submit(page.id() + "|" + page.output() + "|"
                + page.amount() + "|" + UUID.randomUUID()).status());
        assertEquals(before, fixture.state());
    }

    @Test
    void catalogDeduplicatesMachineNodesAndIgnoresUnrelatedOwners() throws Exception {
        var fixture = new Fixture();
        fixture.grid.nodes.add(fixture.machineNode);
        fixture.grid.nodes.add(node(fixture.machine.source, fixture.grid.grid, true, true));
        fixture.grid.nodes.add(node(fixture.machine.machine, fixture.grid.grid, false, true));
        fixture.grid.nodes.add(node(fixture.machine.machine, fixture.grid.grid, true, false));
        fixture.grid.nodes.add(node(fixture.machine.machine,
                new DysonBatchTestSupport.Grid().grid, true, true));

        var choices = CookingProcessingCatalog.find(fixture.machine.level, fixture.grid.grid,
                fixture.machine.player, AEItemKey.of(Items.IRON_INGOT), CraftingQuantity.one());

        assertEquals(1, choices.size());
        assertSame(fixture.machine.machine, choices.getFirst().machine());
        assertSame(fixture.machine.pattern, choices.getFirst().pattern());
        assertEquals(1, fixture.preview("1").total());
    }

    @ParameterizedTest
    @ValueSource(strings = {"wrong-input", "inflated-output", "invented-output"})
    void encodedProcessingDeclarationsStillNeedTheActualServerRecipe(String forgery) throws Exception {
        var fixture = new Fixture();
        Item input = forgery.equals("wrong-input") ? Items.DIRT : Items.IRON_ORE;
        Item output = forgery.equals("invented-output") ? Items.DIAMOND : Items.IRON_INGOT;
        int count = forgery.equals("inflated-output") ? 64 : 1;
        var forged = pattern(fixture, input, output, count);
        fixture.grid.patterns.clear();
        fixture.grid.patterns.add(forged);
        var before = fixture.state();

        assertNull(CookingProcessingMachineAdapter.quote(fixture.machine.machine,
                fixture.machine.player, forged, CraftingQuantity.one()));
        assertTrue(CookingProcessingCatalog.find(fixture.machine.level, fixture.grid.grid,
                fixture.machine.player, AEItemKey.of(output), CraftingQuantity.one()).isEmpty());
        var page = fixture.preview(UUID.randomUUID().toString(),
                BatchItemIdentity.token(AEItemKey.of(output)).toString(), "1", 0, PREVIEW_TICK);

        assertEquals("ready", page.status());
        assertTrue(page.rows().isEmpty());
        assertEquals(before, fixture.state());
    }

    @ParameterizedTest
    @ValueSource(strings = {"inputs", "power", "quota", "parallel"})
    void blockedRealQuotesExplainTheirLimitAndCannotBeSubmitted(String limit) throws Exception {
        var fixture = new Fixture();
        switch (limit) {
            case "inputs" -> fixture.machine.source.getAbsoluteMiningInventory()
                    .restoreItemAmount(ORE, BigNumber.valueOf(1));
            case "power" -> fixture.machine.energy(23_999);
            case "quota" -> fixture.machine.machine.configureSmelting(ORE.toString(),
                    OreProcessingSmeltSettings.Mode.LIMITED.ordinal(), "1");
            case "parallel" -> fixture.machine.upgrades(0, 0, 0);
            default -> throw new AssertionError(limit);
        }
        var before = fixture.state();

        var page = fixture.preview("2");

        assertEquals(1, page.total());
        assertEquals(limit, page.rows().getFirst().status());
        assertEquals(before, fixture.state());
        assertEquals("stale", fixture.submit(page).status());
        assertEquals(before, fixture.state());
    }

    @ParameterizedTest
    @ValueSource(strings = {"inactive", "offline", "foreign-grid", "absent-node", "removed-machine",
            "replaced-machine", "unloaded-machine", "missing-pattern", "stock-changed", "energy-changed",
            "quota-changed", "recipe-removed", "disabled"})
    void submitRevalidatesLiveMachineRecipePatternAndBalances(String change) throws Exception {
        var fixture = new Fixture();
        var page = fixture.preview("2");
        switch (change) {
            case "stock-changed" -> fixture.machine.stock(2);
            case "energy-changed" -> fixture.machine.energy(24_001);
            case "quota-changed" -> fixture.machine.machine.configureSmelting(ORE.toString(),
                    OreProcessingSmeltSettings.Mode.OFF.ordinal(), "");
            case "recipe-removed" -> fixture.machine.level.getRecipeManager().replaceRecipes(List.of());
            case "disabled" -> DCPConfig.ORE_PROCESSING_ENABLED.set(false);
            default -> fixture.changeAvailability(change);
        }
        var before = fixture.state();

        assertEquals("stale", fixture.submit(page).status());
        assertEquals(before, fixture.state());
    }

    @Test
    void cachedPagesKeepChoiceIdsAndCanSubmitTheSelectedRealRecipeOnALaterPage() throws Exception {
        var fixture = new Fixture();
        fixture.addRecipeChoices();
        var before = fixture.state();
        var first = fixture.preview("1");
        int scans = fixture.grid.nodeScanCalls;

        var second = fixture.preview(first.id(), first.output(), first.amount(), 1, PREVIEW_TICK + 1);
        var firstAgain = fixture.preview(first.id(), first.output(), first.amount(), 0, PREVIEW_TICK + 2);

        assertEquals(7, first.total());
        assertEquals(2, first.pages());
        assertEquals(CookingProcessingPlanPage.PAGE_SIZE, first.rows().size());
        assertEquals(2, second.rows().size());
        assertEquals(1, second.page());
        assertEquals(first, firstAgain);
        assertEquals(scans, fixture.grid.nodeScanCalls);
        Set<String> choices = new HashSet<>();
        first.rows().forEach(row -> assertTrue(choices.add(row.id())));
        second.rows().forEach(row -> assertTrue(choices.add(row.id())));
        assertEquals(7, choices.size());
        assertEquals(before, fixture.state());
        var selected = second.rows().getFirst();
        assertEquals("ready", selected.status());
        ResourceLocation input = ResourceLocation.parse(selected.input());
        CraftingQuantity stock = CraftingQuantity.from(fixture.machine.source
                .getAbsoluteMiningInventory().getItemAmount(input));

        var result = fixture.submit(second);

        assertEquals("output_pending", result.status());
        assertEquals(input, fixture.journal.get(result.id()).input());
        assertEquals(ResourceLocation.parse(selected.recipe()), fixture.journal.get(result.id()).recipe());
        assertEquals(stock.subtract(CraftingQuantity.one()), CraftingQuantity.from(fixture.machine.source
                .getAbsoluteMiningInventory().getItemAmount(input)));
    }

    @Test
    void requestingALaterPageCannotCreateOrRefreshAnExpiredPreview() throws Exception {
        var fixture = new Fixture();
        fixture.addRecipeChoices();
        var before = fixture.state();
        var absent = fixture.preview(UUID.randomUUID().toString(), INGOT.toString(), "1", 1, PREVIEW_TICK);
        assertEquals("stale", absent.status());
        assertEquals(0, fixture.grid.nodeScanCalls);
        var current = fixture.preview("1");
        int scans = fixture.grid.nodeScanCalls;

        var expired = fixture.preview(current.id(), current.output(), current.amount(), 1,
                PREVIEW_TICK + CookingProcessingPreviewSession.MAX_AGE_TICKS + 1);

        assertEquals("stale", expired.status());
        assertEquals(scans, fixture.grid.nodeScanCalls);
        assertEquals("stale", fixture.submit(current).status());
        assertEquals(before, fixture.state());
    }

    @ParameterizedTest
    @ValueSource(strings = {"preview", "submit", "act"})
    void losingNetworkPowerClearsSelectionsBeforeTheNetworkCanBeReused(String action) throws Exception {
        var fixture = new Fixture();
        var page = fixture.preview("1");
        fixture.grid.active = false;
        var before = fixture.state();

        switch (action) {
            case "preview" -> assertEquals("network", fixture.preview(page.id(), page.output(),
                    page.amount(), 0, PREVIEW_TICK).status());
            case "submit" -> assertEquals("network", fixture.submit(page).status());
            case "act" -> assertEquals("network", fixture.act(UUID.randomUUID() + "|"
                    + UUID.randomUUID() + "|resume", PREVIEW_TICK).status());
            default -> throw new AssertionError(action);
        }
        fixture.grid.active = true;

        assertEquals("stale", fixture.submit(page).status());
        assertEquals(before, fixture.state());
    }

    @Test
    void ordersResumeOnlyTheSelectedObligationAndConsumeTheSnapshot() throws Exception {
        var fixture = new Fixture();
        var first = fixture.submit(fixture.preview("1"));
        var second = fixture.submit(fixture.preview("1"));
        assertEquals("output_pending", first.status());
        assertEquals("output_pending", second.status());
        var untouched = fixture.journal.get(second.id());
        var page = fixture.orders(0, PREVIEW_TICK);
        assertTrue(fixture.session.ordersOpen());
        assertEquals(2, page.total());
        var receiver = fixture.cell(false);
        fixture.grid.mount(new DriveWatcher(receiver, () -> { }), 0);

        var result = fixture.act(page.id() + "|" + first.id() + "|resume", PREVIEW_TICK);

        assertEquals("delivered", result.status());
        assertEquals(first.id(), result.id());
        assertEquals(Stage.DELIVERED, fixture.journal.get(first.id()).stage());
        assertEquals(untouched, fixture.journal.get(second.id()));
        assertEquals(CraftingQuantity.one(), CraftingQuantity.from(receiver.getExactAmount(INGOT)));
        assertEquals(CraftingQuantity.one(), fixture.stock());
        assertEquals(CraftingQuantity.zero(), fixture.energy());
        var after = fixture.state();
        assertEquals("stale", fixture.act(page.id() + "|" + first.id() + "|resume", PREVIEW_TICK).status());
        assertEquals("stale", fixture.act(page.id() + "|" + second.id() + "|resume", PREVIEW_TICK).status());
        assertEquals(after, fixture.state());

        var refreshed = CookingOrderPage.decode(fixture.session.refreshOrders(fixture.journal,
                fixture.machine.player.getUUID(), fixture.terminal, fixture.grid.grid, PREVIEW_TICK + 1));
        assertNotNull(refreshed);
        assertEquals(1, refreshed.total());
        assertEquals(second.id().toString(), refreshed.rows().getFirst().id());
        assertEquals("delivered", fixture.act(refreshed.id() + "|" + second.id() + "|resume",
                PREVIEW_TICK + 1).status());
        assertEquals(CraftingQuantity.of(2), CraftingQuantity.from(receiver.getExactAmount(INGOT)));
        assertEquals(CraftingQuantity.one(), fixture.stock());
    }

    @Test
    void explicitOrderRefreshAcknowledgesUnchangedRowsWithANewSnapshot() throws Exception {
        var fixture = new Fixture();
        var pending = fixture.submit(fixture.preview("1"));
        var initial = fixture.orders(0, PREVIEW_TICK);
        var automatic = CookingOrderPage.decode(fixture.session.refreshOrders(fixture.journal,
                fixture.machine.player.getUUID(), fixture.terminal, fixture.grid.grid, PREVIEW_TICK + 1));
        assertEquals(initial, automatic);

        var refreshed = fixture.orders(0, PREVIEW_TICK + 10);

        assertNotEquals(initial.id(), refreshed.id());
        assertEquals(initial.rows(), refreshed.rows());
        var before = fixture.state();
        assertEquals("stale", fixture.act(initial.id() + "|" + pending.id() + "|resume",
                PREVIEW_TICK + 11).status());
        assertEquals(before, fixture.state());
    }

    @Test
    void previewAgeArithmeticCannotWrapIntoAcceptingAnAncientQuote() throws Exception {
        var fixture = new Fixture();
        var page = fixture.preview(UUID.randomUUID().toString(), INGOT.toString(), "1", 0,
                Integer.MIN_VALUE + 1);
        assertEquals("ready", page.status());
        var before = fixture.state();

        var result = fixture.session.submit(fixture.machine.level, fixture.grid.grid, SOURCE, fixture.journal,
                fixture.machine.player, fixture.terminal, submitPayload(page), Integer.MAX_VALUE);

        assertEquals("stale", result.status());
        assertEquals(before, fixture.state());
    }

    @Test
    void cancellingAnInterruptedOrderLeavesTheOtherOrderUntouched() throws Exception {
        var fixture = new Fixture();
        var first = fixture.interruptBeforeReservation();
        var second = fixture.interruptBeforeReservation();
        assertEquals("pending", first.status());
        assertEquals("pending", second.status());
        assertEquals(Stage.ACQUIRING, fixture.journal.get(first.id()).stage());
        assertEquals(Stage.ACQUIRING, fixture.journal.get(second.id()).stage());
        var untouched = fixture.journal.get(second.id());
        var secondInput = fixture.machine.source.getAbsoluteMiningInventory()
                .processingInputReceipt(untouched.inputTransaction());
        assertNull(secondInput);
        assertEquals(CraftingQuantity.of(3), fixture.stock());
        assertEquals(CraftingQuantity.of(24_000), fixture.energy());
        var page = fixture.orders(0, PREVIEW_TICK);

        var result = fixture.act(page.id() + "|" + first.id() + "|cancel", PREVIEW_TICK);

        assertEquals("refunded", result.status());
        assertEquals(first.id(), result.id());
        assertEquals(Stage.REFUNDED, fixture.journal.get(first.id()).stage());
        assertEquals(untouched, fixture.journal.get(second.id()));
        assertEquals(secondInput, fixture.machine.source.getAbsoluteMiningInventory()
                .processingInputReceipt(untouched.inputTransaction()));
        assertEquals(CraftingQuantity.of(3), fixture.stock());
        assertEquals(CraftingQuantity.of(24_000), fixture.energy());
        var after = fixture.state();
        assertEquals("stale", fixture.act(page.id() + "|" + first.id() + "|cancel", PREVIEW_TICK).status());
        assertEquals(after, fixture.state());

        var refreshed = fixture.orders(0, PREVIEW_TICK + 1);
        assertEquals(1, refreshed.total());
        assertEquals("refunded", fixture.act(refreshed.id() + "|" + second.id() + "|cancel",
                PREVIEW_TICK + 1).status());
        assertEquals(CraftingQuantity.of(3), fixture.stock());
        assertEquals(CraftingQuantity.of(24_000), fixture.energy());
    }

    @Test
    void aCommittedOutputObligationCannotBeCancelledOrRefunded() throws Exception {
        var fixture = new Fixture();
        var submitted = fixture.submit(fixture.preview("1"));
        assertEquals("output_pending", submitted.status());
        var page = fixture.orders(0, PREVIEW_TICK);
        var before = fixture.state();

        assertEquals("committed", fixture.act(page.id() + "|" + submitted.id() + "|cancel",
                PREVIEW_TICK).status());
        assertEquals(before, fixture.state());
        var receiver = fixture.cell(false);
        fixture.grid.mount(new DriveWatcher(receiver, () -> { }), 0);
        assertEquals("delivered", fixture.act(page.id() + "|" + submitted.id() + "|resume",
                PREVIEW_TICK).status());
        assertEquals(CraftingQuantity.one(), CraftingQuantity.from(receiver.getExactAmount(INGOT)));
        assertEquals(CraftingQuantity.of(2), fixture.stock());
        assertEquals(CraftingQuantity.of(12_000), fixture.energy());
    }

    @ParameterizedTest
    @ValueSource(strings = {"expired", "clock-rollback", "other-grid", "other-player", "other-terminal",
            "other-journal", "snapshot-id", "unknown-order", "closed", "cleared"})
    void orderActionsRejectExpiredForgedAndReboundSelectionsWithoutDelivery(String mismatch) throws Exception {
        var fixture = new Fixture();
        var submitted = fixture.submit(fixture.preview("1"));
        assertEquals("output_pending", submitted.status());
        var page = fixture.orders(0, PREVIEW_TICK);
        var receiver = fixture.cell(false);
        fixture.grid.mount(new DriveWatcher(receiver, () -> { }), 0);
        IGrid grid = fixture.grid.grid;
        UUID terminal = fixture.terminal;
        OreProcessingOrderJournal journal = fixture.journal;
        String snapshot = page.id();
        UUID order = submitted.id();
        int tick = PREVIEW_TICK;
        switch (mismatch) {
            case "expired" -> tick += CookingOrderSession.MAX_AGE_TICKS + 1;
            case "clock-rollback" -> tick--;
            case "other-grid" -> grid = fixture.otherGridWithMachine().grid;
            case "other-player" -> fixture.machine.player.setUUID(UUID.randomUUID());
            case "other-terminal" -> terminal = UUID.randomUUID();
            case "other-journal" -> journal = OreProcessingOrderJournal.load(
                    fixture.journal.save(new CompoundTag(), null), null);
            case "snapshot-id" -> snapshot = UUID.randomUUID().toString();
            case "unknown-order" -> order = UUID.randomUUID();
            case "closed" -> fixture.session.closeOrders();
            case "cleared" -> fixture.session.clear();
            default -> throw new AssertionError(mismatch);
        }
        var before = fixture.state();

        var result = fixture.session.act(fixture.machine.level, grid, SOURCE, journal,
                fixture.machine.player, terminal, snapshot + "|" + order + "|resume", tick);

        assertEquals("stale", result.status());
        assertEquals(before, fixture.state());
        assertEquals(Stage.OUTPUT_PENDING, fixture.journal.get(submitted.id()).stage());
        assertTrue(receiver.getExactAmount(INGOT).isZero());
    }

    @Test
    void ordersOnlyAuthorizeVisibleRowsOnTheCurrentPage() throws Exception {
        var fixture = new Fixture();
        fixture.machine.stock(8);
        fixture.machine.energy(96_000);
        List<UUID> ids = new ArrayList<>();
        for (int index = 0; index < CookingOrderPage.PAGE_SIZE + 1; index++) {
            var result = fixture.submit(fixture.preview("1"));
            assertEquals("output_pending", result.status());
            ids.add(result.id());
        }
        var first = fixture.orders(0, PREVIEW_TICK);
        assertEquals(7, first.total());
        assertEquals(2, first.pages());
        assertEquals(CookingOrderPage.PAGE_SIZE, first.rows().size());
        Set<String> visible = new HashSet<>();
        first.rows().forEach(row -> visible.add(row.id()));
        UUID hidden = ids.stream().filter(id -> !visible.contains(id.toString())).findFirst().orElseThrow();
        var before = fixture.state();

        assertEquals("stale", fixture.act(first.id() + "|" + hidden + "|resume", PREVIEW_TICK).status());
        assertEquals(before, fixture.state());
        var second = fixture.orders(1, PREVIEW_TICK);
        assertEquals(hidden.toString(), second.rows().getFirst().id());
        assertEquals("stale", fixture.act(first.id() + "|" + first.rows().getFirst().id()
                + "|resume", PREVIEW_TICK).status());
        var receiver = fixture.cell(false);
        fixture.grid.mount(new DriveWatcher(receiver, () -> { }), 0);

        assertEquals("delivered", fixture.act(second.id() + "|" + hidden + "|resume", PREVIEW_TICK).status());
        assertEquals(CraftingQuantity.one(), CraftingQuantity.from(receiver.getExactAmount(INGOT)));
        assertEquals(CookingOrderPage.PAGE_SIZE,
                fixture.journal.pending(fixture.machine.player.getUUID(), fixture.terminal).size());
        ids.stream().filter(id -> !id.equals(hidden))
                .forEach(id -> assertEquals(Stage.OUTPUT_PENDING, fixture.journal.get(id).stage()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "missing-field", "extra-field", "negative-page", "fractional-count",
            "zero-count", "invalid-uuid", "oversized-count"})
    void malformedPreviewRequestsDoNotCreateQuotesOrOrders(String invalid) throws Exception {
        var fixture = new Fixture();
        String id = UUID.randomUUID().toString();
        String payload = switch (invalid) {
            case "null" -> null;
            case "missing-field" -> id + "|" + INGOT + "|1";
            case "extra-field" -> id + "|" + INGOT + "|1|0|extra";
            case "negative-page" -> id + "|" + INGOT + "|1|-1";
            case "fractional-count" -> id + "|" + INGOT + "|1.5|0";
            case "zero-count" -> id + "|" + INGOT + "|0|0";
            case "invalid-uuid" -> "1-1-1-1-1|" + INGOT + "|1|0";
            case "oversized-count" -> id + "|" + INGOT + "|" + "1".repeat(BatchQuantityInput.MAX_LENGTH + 1) + "|0";
            default -> throw new AssertionError(invalid);
        };
        var before = fixture.state();

        var response = CookingProcessingPlanPage.decode(fixture.session.preview(fixture.machine.level,
                fixture.grid.grid, fixture.machine.player, fixture.terminal, payload, PREVIEW_TICK));

        assertNotNull(response);
        assertEquals("invalid", response.status());
        assertEquals(before, fixture.state());
        assertEquals(0, fixture.grid.nodeScanCalls);
    }

    private static String submitPayload(CookingProcessingPlanPage.Response page) {
        assertFalse(page.rows().isEmpty());
        return page.id() + "|" + page.output() + "|" + page.amount() + "|" + page.rows().getFirst().id();
    }

    private static IPatternDetails pattern(Fixture fixture, Item input, Item output, int count) {
        ItemStack encoded = PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(AEItemKey.of(input), 1)),
                List.of(new GenericStack(AEItemKey.of(output), count)));
        IPatternDetails decoded = PatternDetailsHelper.decodePattern(encoded, fixture.machine.level);
        assertNotNull(decoded);
        return decoded;
    }

    private static IGridNode node(Object owner, IGrid grid, boolean active, boolean online) {
        return DysonBatchTestSupport.proxy(IGridNode.class, (proxy, method, arguments) -> switch (method.getName()) {
            case "getGrid" -> grid;
            case "isActive" -> active;
            case "isOnline" -> online;
            case "getOwner" -> owner;
            case "getService" -> null;
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    private static RegistryAccess registries() {
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, SavedData> savedData(Object storage) throws ReflectiveOperationException {
        return (Map<String, SavedData>) field(storage.getClass(), "values").get(storage);
    }

    private record State(CompoundTag machine, CompoundTag source, CompoundTag journal,
                         Map<String, CompoundTag> savedData, Set<String> dirtyData,
                         boolean journalDirty, int changedNotifications) {
    }

    private static final class Fixture {
        final CookingProcessingMachineAdapterTest.Fixture machine = new CookingProcessingMachineAdapterTest.Fixture();
        final DysonBatchTestSupport.Grid grid = new DysonBatchTestSupport.Grid();
        final CookingProcessingTerminalSession session = new CookingProcessingTerminalSession();
        final OreProcessingOrderJournal journal = new OreProcessingOrderJournal();
        final UUID terminal = UUID.randomUUID();
        final IGridNode machineNode;
        IGrid machineGrid = grid.grid;
        boolean machineActive = true;
        boolean machineOnline = true;

        Fixture() throws Exception {
            machine.upgrades(1, 0, 0);
            grid.patterns.add(machine.pattern);
            machineNode = DysonBatchTestSupport.proxy(IGridNode.class,
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "getGrid" -> machineGrid;
                        case "isActive" -> machineActive && grid.active;
                        case "isOnline" -> machineOnline && grid.active;
                        case "getOwner" -> machine.machine;
                        case "getService" -> null;
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
            grid.nodes.add(machineNode);
        }

        void useDedicatedPattern() {
            var encoded = DysonPatternCodec.encodeCooking(machine.level, machine.recipe,
                    new ItemStack(Items.IRON_ORE), DysonDedicatedPatternTestSupport.dedicatedPatternItem());
            assertFalse(encoded.isEmpty());
            assertNotNull(DysonPatternCodec.binding(encoded));
            var details = DysonPatternCodec.decode(encoded, machine.level);
            assertNotNull(details);
            grid.patterns.remove(machine.pattern);
            machine.pattern = details;
            grid.patterns.add(details);
        }

        CookingProcessingPlanPage.Response preview(String amount) {
            var response = preview(UUID.randomUUID().toString(), INGOT.toString(), amount, 0, PREVIEW_TICK);
            assertEquals("ready", response.status());
            return response;
        }

        CookingProcessingPlanPage.Response preview(String id, String output, String amount, int page, int tick) {
            var response = CookingProcessingPlanPage.decode(session.preview(machine.level, grid.grid,
                    machine.player, terminal, id + "|" + output + "|" + amount + "|" + page, tick));
            assertNotNull(response);
            return response;
        }

        DysonCookingProcessingOrders.Result submit(CookingProcessingPlanPage.Response page) {
            return submit(submitPayload(page));
        }

        DysonCookingProcessingOrders.Result submit(String payload) {
            return session.submit(machine.level, grid.grid, SOURCE, journal,
                    machine.player, terminal, payload, PREVIEW_TICK);
        }

        DysonCookingProcessingOrders.Result interruptBeforeReservation() {
            var page = preview("1");
            int[] failures = {0};
            machine.level.failNotification = position -> {
                if (failures[0] != 0 || !position.equals(machine.source.getBlockPos())
                        || !stock().equals(CraftingQuantity.of(3))) return false;
                failures[0]++;
                return true;
            };
            DysonCookingProcessingOrders.Result result;
            try {
                result = submit(page);
            } finally {
                machine.level.failNotification = null;
            }
            assertEquals(1, failures[0]);
            return result;
        }

        CookingOrderPage.Response orders(int page, int tick) {
            var response = CookingOrderPage.decode(session.orders(journal,
                    machine.player.getUUID(), terminal, grid.grid, page, tick));
            assertNotNull(response);
            assertEquals("ready", response.status());
            return response;
        }

        DysonCookingProcessingOrders.Result act(String payload, int tick) {
            return session.act(machine.level, grid.grid, SOURCE, journal, machine.player, terminal, payload, tick);
        }

        DysonStorageCellInventory cell(boolean bulk) {
            return new DysonStorageCellInventory(new ItemStack(bulk ? AE2Integration.DYSON_STORAGE_CELL.get()
                    : AE2Integration.DYSON_EXACT_STORAGE_CELL.get()), () -> { },
                    DysonStorageCellInventory.Kind.ITEM, bulk);
        }

        CraftingQuantity stock() {
            return CraftingQuantity.from(machine.source.getAbsoluteMiningInventory().getItemAmount(ORE));
        }

        CraftingQuantity energy() {
            return CraftingQuantity.from(machine.source.getLocalUpgradeEnergy());
        }

        State state() throws ReflectiveOperationException {
            Map<String, CompoundTag> saved = new HashMap<>();
            Set<String> dirty = new HashSet<>();
            savedData(machine.level.getDataStorage()).forEach((name, data) -> {
                saved.put(name, data.save(new CompoundTag(), registries()).copy());
                if (data.isDirty()) dirty.add(name);
            });
            return new State(machine.machine.saveWithoutMetadata(registries()).copy(),
                    machine.source.saveWithoutMetadata(registries()).copy(),
                    journal.save(new CompoundTag(), null).copy(), Map.copyOf(saved), Set.copyOf(dirty),
                    journal.isDirty(), field(machine.level.getClass(), "changedNotifications").getInt(machine.level));
        }

        DysonBatchTestSupport.Grid otherGridWithMachine() {
            var other = new DysonBatchTestSupport.Grid();
            other.patterns.add(machine.pattern);
            other.nodes.add(node(machine.machine, other.grid, true, true));
            return other;
        }

        void changeAvailability(String unavailable) {
            switch (unavailable) {
                case "inactive" -> machineActive = false;
                case "offline" -> machineOnline = false;
                case "foreign-grid" -> machineGrid = new DysonBatchTestSupport.Grid().grid;
                case "absent-node" -> grid.nodes.removeIf(node -> node == machineNode);
                case "removed-machine" -> machine.machine.setRemoved();
                case "replaced-machine" -> machine.level.place(new FurnaceBlockEntity(
                        machine.machine.getBlockPos(), Blocks.FURNACE.defaultBlockState()));
                case "unloaded-machine" -> machine.level.unload(machine.machine.getBlockPos());
                case "missing-pattern" -> grid.patterns.clear();
                default -> throw new AssertionError(unavailable);
            }
        }

        void addRecipeChoices() {
            List<Item> inputs = List.of(Items.IRON_ORE, Items.DEEPSLATE_IRON_ORE, Items.RAW_IRON,
                    Items.GOLD_ORE, Items.DEEPSLATE_GOLD_ORE, Items.RAW_GOLD, Items.COPPER_ORE);
            List<RecipeHolder<?>> recipes = new ArrayList<>();
            Map<ResourceLocation, BigNumber> stock = new HashMap<>();
            grid.patterns.clear();
            for (int index = 0; index < inputs.size(); index++) {
                Item input = inputs.get(index);
                ResourceLocation token = BatchItemIdentity.token(AEItemKey.of(input));
                recipes.add(new RecipeHolder<>(ResourceLocation.parse("test:terminal_recipe_" + index),
                        new SmeltingRecipe("", CookingBookCategory.MISC, Ingredient.of(input),
                                new ItemStack(Items.IRON_INGOT), 0.7F, 200)));
                stock.put(token, BigNumber.valueOf(3));
                grid.patterns.add(pattern(this, input, Items.IRON_INGOT, 1));
            }
            machine.level.getRecipeManager().replaceRecipes(recipes);
            OreProcessingHubBlockEntity.invalidateRecipeCaches();
            for (Item input : inputs) {
                machine.machine.configureSmelting(BatchItemIdentity.token(AEItemKey.of(input)).toString(),
                        OreProcessingSmeltSettings.Mode.ALL.ordinal(), "");
            }
            assertTrue(machine.source.getAbsoluteMiningInventory().restoreItems(stock));
        }
    }
}
