package com.gugugaga233.dysoncubeprojectaddon.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingOrderJournalTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final String HUB_ACCOUNT = "hubAccount";

    @Test
    void preparesAndResumesAnIdenticalRequestButRejectsPayloadConflicts() {
        OreProcessingOrderJournal journal = new OreProcessingOrderJournal();
        var request = order();

        assertEquals(request, journal.prepare(request));
        journal.transition(request.id(), OreProcessingOrderJournal.Stage.ACQUIRING);
        assertEquals(OreProcessingOrderJournal.Stage.ACQUIRING, journal.prepare(request).stage());
        assertThrows(IllegalArgumentException.class, () -> journal.prepare(withOutput(request,
                ResourceLocation.parse("minecraft:gold_ingot"))));
        assertNull(journal.get(UUID.randomUUID()));
        assertTrue(journal.pending(request.owner(), request.terminal()).contains(journal.get(request.id())));
    }

    @Test
    void confirmsSourceSettlementsAcrossReloadAndAllowsZeroEnergyCost() {
        OreProcessingOrderJournal journal = new OreProcessingOrderJournal();
        var request = order();
        assertEquals(CraftingQuantity.zero(), journal.prepare(request).energyAmount());
        journal.transition(request.id(), OreProcessingOrderJournal.Stage.ACQUIRING);
        journal.transition(request.id(), OreProcessingOrderJournal.Stage.COMMITTING);
        journal.confirmSettlement(request.id(), "input");
        journal.setDirty(false);
        journal.confirmSettlement(request.id(), "input");
        assertTrue(journal.isDirty());
        journal.confirmSettlement(request.id(), "energy");

        var reloaded = reload(journal);
        var partial = reloaded.get(request.id());
        assertTrue(partial.inputSettled());
        assertTrue(partial.energySettled());
        assertFalse(partial.parallelSettled());
        assertThrows(IllegalStateException.class, () -> reloaded.transition(request.id(),
                OreProcessingOrderJournal.Stage.OUTPUT_PENDING));
        assertThrows(IllegalArgumentException.class, () -> reloaded.confirmSettlement(request.id(), "hub"));

        reloaded.confirmSettlement(request.id(), "parallel");
        reloaded.transition(request.id(), OreProcessingOrderJournal.Stage.OUTPUT_PENDING);
        assertTrue(reloaded.get(request.id()).parallelSettled());
        assertThrows(IllegalStateException.class, () -> reloaded.confirmSettlement(request.id(), "energy"));
    }

    @Test
    void retainedSourceReceiptsSurviveReloadUntilTheirSettlementIsConfirmed() {
        var journal = new OreProcessingOrderJournal();
        var request = order();
        journal.prepare(request);
        journal.transition(request.id(), OreProcessingOrderJournal.Stage.ACQUIRING);
        journal.protectSources(request.id());

        var restored = reload(journal);
        var protection = restored.protection(request.id());
        assertNotNull(protection);
        assertTrue(protection.input() && protection.energy() && protection.parallel());
        assertThrows(IllegalStateException.class, () -> restored.releaseProtection(request.id(), "input"));

        restored.transition(request.id(), OreProcessingOrderJournal.Stage.COMMITTING);
        restored.confirmSettlement(request.id(), "input");
        restored.releaseProtection(request.id(), "input");
        assertFalse(restored.protection(request.id()).input());
        assertTrue(restored.protection(request.id()).energy());
    }

    @Test
    void manualResolutionCannotDiscardProtectedSourceOrOutputReceipts() {
        var sources = new OreProcessingOrderJournal();
        var sourceOrder = order();
        sources.prepare(sourceOrder);
        sources.transition(sourceOrder.id(), OreProcessingOrderJournal.Stage.ACQUIRING);
        sources.protectSources(sourceOrder.id());
        sources.markNeedsReview(sourceOrder.id());

        var output = readyForOutput();
        var outputOrder = onlyOrder(output);
        output.startOutput(outputOrder.id(), "dyson-cell/" + UUID.randomUUID(), IRON,
                outputOrder.outputAmount(), true);
        output.markNeedsReview(outputOrder.id());

        for (var journal : List.of(sources, output)) {
            var request = onlyOrder(journal);
            CompoundTag before = journal.save(new CompoundTag(), null).copy();
            assertThrows(IllegalStateException.class, () -> journal.resolveReview(request.id()));
            assertThrows(IllegalStateException.class, () -> journal.transition(request.id(),
                    OreProcessingOrderJournal.Stage.MANUALLY_RESOLVED));
            assertEquals(before, journal.save(new CompoundTag(), null));
            var restored = reload(journal);
            assertTrue(restored.isWritable());
            assertEquals(request, restored.get(request.id()));
            assertEquals(journal.protection(request.id()), restored.protection(request.id()));
        }
    }

    @Test
    void acknowledgedExactOutputProtectionSurvivesFinishedReceiptPruningAndReload() {
        var journal = readyForOutput();
        var request = onlyOrder(journal);
        journal.startOutput(request.id(), "dyson-cell/" + UUID.randomUUID(), IRON,
                request.outputAmount(), true);
        var transfer = journal.get(request.id()).inFlight();
        journal.settleOutput(request.id(), request.outputAmount());
        journal.acknowledgeOutput(request.id(), transfer.id());

        for (int index = 0; index < OreProcessingOrderJournal.MAX_FINISHED + 1; index++) {
            finishAsRefund(journal, order());
        }

        var restored = reload(journal);
        var protectedOrder = restored.get(request.id());
        assertNotNull(protectedOrder);
        assertEquals(OreProcessingOrderJournal.Stage.DELIVERED, protectedOrder.stage());
        assertNotNull(restored.protection(request.id()).output());
        assertEquals(1_025, restored.save(new CompoundTag(), null)
                .getList("orders", Tag.TAG_COMPOUND).size());

        restored.releaseProtection(request.id(), "output");
        assertNull(restored.protection(request.id()));
        assertEquals(OreProcessingOrderJournal.MAX_FINISHED,
                restored.save(new CompoundTag(), null).getList("orders", Tag.TAG_COMPOUND).size());
        assertNotNull(restored.get(request.id()));
    }

    @Test
    void regularPartialOutputPersistsAcceptedAmountUntilAcknowledgement() {
        OreProcessingOrderJournal journal = readyForOutput();
        var request = onlyOrder(journal);
        journal.setDirty(false);
        var started = journal.startOutput(request.id(), "", IRON, quantity(10), false);
        UUID transferId = started.inFlight().id();
        assertEquals(UUID.nameUUIDFromBytes((request.id() + "/0").getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                transferId);
        journal.settleOutput(request.id(), quantity(4));
        assertEquals(quantity(10), journal.get(request.id()).remainingOutput());
        assertTrue(journal.get(request.id()).inFlight().settled());
        assertEquals(quantity(4), journal.get(request.id()).inFlight().accepted());
        journal.setDirty(false);
        journal.settleOutput(request.id(), quantity(4));
        assertTrue(journal.isDirty());
        assertThrows(IllegalArgumentException.class, () -> journal.settleOutput(request.id(), quantity(5)));

        var reloaded = reload(journal);
        assertEquals(quantity(4), reloaded.get(request.id()).inFlight().accepted());
        assertEquals(quantity(6), reloaded.acknowledgeOutput(request.id(), transferId).remainingOutput());
        var second = reloaded.startOutput(request.id(), "", IRON, quantity(6), false);
        assertNotEqualsTransfer(transferId, second.inFlight().id());
        reloaded.settleOutput(request.id(), quantity(6));
        assertThrows(IllegalArgumentException.class,
                () -> reloaded.acknowledgeOutput(request.id(), transferId));
        var delivered = reloaded.acknowledgeOutput(request.id(), second.inFlight().id());
        assertEquals(OreProcessingOrderJournal.Stage.DELIVERED, delivered.stage());
        assertEquals(delivered, reload(reloaded).get(request.id()));
        assertEquals(CraftingQuantity.zero(), delivered.remainingOutput());
        assertNull(delivered.inFlight());
        assertTrue(reloaded.pending(delivered.owner(), delivered.terminal()).isEmpty());
    }

    @Test
    void exactOutputRejectsPartialReceiptAndResumesTheSameTransferAfterReload() {
        OreProcessingOrderJournal journal = readyForOutput();
        var request = onlyOrder(journal);
        String locator = "dyson-cell/" + UUID.randomUUID();
        var started = journal.startOutput(request.id(), locator, IRON, quantity(10), true);

        var reloaded = reload(journal);
        assertEquals(started.inFlight().id(), reloaded.get(request.id()).inFlight().id());
        assertThrows(IllegalArgumentException.class, () -> reloaded.settleOutput(request.id(), quantity(5)));
        reloaded.settleOutput(request.id(), CraftingQuantity.zero());
        reloaded.acknowledgeOutput(request.id());
        assertEquals(quantity(10), reloaded.get(request.id()).remainingOutput());
        assertThrows(IllegalStateException.class, () -> reloaded.startOutput(request.id(), locator, IRON, quantity(3), true));
        reloaded.releaseProtection(request.id(), "output");

        var firstBatch = reloaded.startOutput(request.id(), locator, IRON, quantity(3), true);
        reloaded.settleOutput(request.id(), quantity(3));
        assertEquals(quantity(7), reloaded.acknowledgeOutput(request.id(), firstBatch.inFlight().id())
                .remainingOutput());
        reloaded.releaseProtection(request.id(), "output");
        var next = reloaded.startOutput(request.id(), locator, IRON, quantity(7), true);
        reloaded.settleOutput(request.id(), quantity(7));
        assertEquals(OreProcessingOrderJournal.Stage.DELIVERED,
                reloaded.acknowledgeOutput(request.id(), next.inFlight().id()).stage());
    }

    @Test
    void reloadingUnsettledRegularOutputRequiresReviewButExactOutputCanResume() {
        OreProcessingOrderJournal regular = readyForOutput();
        var regularOrder = onlyOrder(regular);
        regular.startOutput(regularOrder.id(), "", IRON, quantity(3), false);
        var reviewed = reload(regular).get(regularOrder.id());
        assertEquals(OreProcessingOrderJournal.Stage.NEEDS_REVIEW, reviewed.stage());
        assertNotNull(reviewed.inFlight());
        assertThrows(IllegalStateException.class, () -> reload(regular).startOutput(
                regularOrder.id(), "", IRON, quantity(3), false));

        OreProcessingOrderJournal exact = readyForOutput();
        var exactOrder = onlyOrder(exact);
        exact.startOutput(exactOrder.id(), "dyson-cell/" + UUID.randomUUID(), IRON, quantity(3), true);
        assertEquals(OreProcessingOrderJournal.Stage.OUTPUT_PENDING,
                reload(exact).get(exactOrder.id()).stage());
        var reviewJournal = reload(regular);
        reviewJournal.markNeedsReview(regularOrder.id());
        var resolved = reviewJournal.resolveReview(regularOrder.id());
        assertNull(resolved.inFlight());
        assertEquals(resolved, reload(reviewJournal).get(resolved.id()));
    }

    @Test
    void fluxAbsorptionCannotSettleAnAmountThatDoesNotReduceRemainingOutput() {
        CraftingQuantity huge = CraftingQuantity.from(BigNumber.scientific("1", "100000000000"));
        OreProcessingOrderJournal journal = readyForOutput(withOutputQuantity(order(), huge));
        var request = onlyOrder(journal);
        journal.startOutput(request.id(), "", IRON, CraftingQuantity.one(), false);
        assertThrows(IllegalArgumentException.class,
                () -> journal.settleOutput(request.id(), CraftingQuantity.one()));
        assertFalse(journal.get(request.id()).inFlight().settled());
        assertEquals(huge, journal.get(request.id()).remainingOutput());
        journal.settleOutput(request.id(), CraftingQuantity.zero());
        assertEquals(huge, journal.acknowledgeOutput(request.id()).remainingOutput());
        assertEquals(1L, journal.get(request.id()).deliveryOperation());

        var exact = journal.startOutput(request.id(), "dyson-cell/" + UUID.randomUUID(),
                IRON, CraftingQuantity.one(), true);
        journal.settleOutput(request.id(), CraftingQuantity.one());
        var restored = reload(journal);
        assertEquals(huge, restored.acknowledgeOutput(request.id(), exact.inFlight().id()).remainingOutput());
        restored.releaseProtection(request.id(), "output");
        restored.startOutput(request.id(), "dyson-cell/" + UUID.randomUUID(), IRON, huge, true);
        restored.settleOutput(request.id(), huge);
        assertEquals(OreProcessingOrderJournal.Stage.DELIVERED, restored.acknowledgeOutput(request.id()).stage());
    }

    @Test
    void refundRequiresPersistentIntentAndAllThreeSourceConfirmations() {
        OreProcessingOrderJournal journal = new OreProcessingOrderJournal();
        var request = order();
        journal.prepare(request);
        assertThrows(IllegalStateException.class,
                () -> journal.transition(request.id(), OreProcessingOrderJournal.Stage.REFUNDED));
        journal.transition(request.id(), OreProcessingOrderJournal.Stage.REFUNDING);
        journal.confirmSettlement(request.id(), "input");
        var reloaded = reload(journal);
        assertTrue(reloaded.get(request.id()).inputSettled());
        assertFalse(reloaded.get(request.id()).energySettled());
        assertThrows(IllegalStateException.class,
                () -> reloaded.transition(request.id(), OreProcessingOrderJournal.Stage.REFUNDED));
        reloaded.confirmSettlement(request.id(), "energy");
        reloaded.confirmSettlement(request.id(), "parallel");
        assertEquals(OreProcessingOrderJournal.Stage.REFUNDED,
                reloaded.transition(request.id(), OreProcessingOrderJournal.Stage.REFUNDED).stage());
    }

    @Test
    void refundCannotStartAfterCommitBeginsAndUnknownReplayDoesNotCreateAnOrder() {
        OreProcessingOrderJournal journal = new OreProcessingOrderJournal();
        var request = order();
        journal.prepare(request);
        journal.transition(request.id(), OreProcessingOrderJournal.Stage.ACQUIRING);
        journal.transition(request.id(), OreProcessingOrderJournal.Stage.COMMITTING);
        assertThrows(IllegalStateException.class,
                () -> journal.transition(request.id(), OreProcessingOrderJournal.Stage.REFUNDING));
        assertThrows(IllegalArgumentException.class, () -> journal.transition(UUID.randomUUID(),
                OreProcessingOrderJournal.Stage.ACQUIRING));
        assertNull(journal.get(UUID.randomUUID()));
        assertEquals(1, journal.pending(request.owner(), request.terminal()).size());
    }

    @Test
    void stateRetriesAreIdempotentButFinishedOrdersCannotBeReplayed() {
        OreProcessingOrderJournal journal = new OreProcessingOrderJournal();
        var request = order();
        journal.prepare(request);
        assertEquals(request.id(), journal.transition(request.id(),
                OreProcessingOrderJournal.Stage.ACQUIRING).id());
        assertEquals(OreProcessingOrderJournal.Stage.ACQUIRING,
                journal.transition(request.id(), OreProcessingOrderJournal.Stage.ACQUIRING).stage());
        assertThrows(IllegalStateException.class,
                () -> journal.transition(request.id(), OreProcessingOrderJournal.Stage.PREPARED));

        journal.markNeedsReview(request.id());
        assertEquals(OreProcessingOrderJournal.Stage.MANUALLY_RESOLVED,
                journal.resolveReview(request.id()).stage());
        assertThrows(IllegalStateException.class,
                () -> journal.transition(request.id(), OreProcessingOrderJournal.Stage.MANUALLY_RESOLVED));
        assertThrows(IllegalStateException.class,
                () -> journal.transition(request.id(), OreProcessingOrderJournal.Stage.ACQUIRING));
        assertThrows(IllegalArgumentException.class, () -> journal.prepare(request));
    }

    @Test
    void limitsPendingOrdersAndTrimsFinishedOrdersInSettlementOrder() {
        OreProcessingOrderJournal pendingJournal = new OreProcessingOrderJournal();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        for (int index = 0; index < OreProcessingOrderJournal.MAX_PENDING; index++) {
            pendingJournal.prepare(order(UUID.randomUUID(), owner, terminal, CraftingQuantity.zero()));
        }
        assertThrows(IllegalStateException.class,
                () -> pendingJournal.prepare(order(UUID.randomUUID(), owner, terminal, CraftingQuantity.zero())));
        assertEquals(OreProcessingOrderJournal.MAX_PENDING, pendingJournal.pending(owner, terminal).size());
        assertEquals(OreProcessingOrderJournal.MAX_PENDING, reload(pendingJournal).pending(owner, terminal).size());

        OreProcessingOrderJournal finishedJournal = new OreProcessingOrderJournal();
        var longPending = order();
        var neverFinished = order();
        finishedJournal.prepare(longPending);
        finishedJournal.prepare(neverFinished);
        UUID first = null;
        UUID second = null;
        for (int index = 0; index < OreProcessingOrderJournal.MAX_FINISHED; index++) {
            var request = order();
            if (index == 0) first = request.id();
            if (index == 1) second = request.id();
            finishAsRefund(finishedJournal, request);
        }
        finishedJournal = reload(finishedJournal);
        finishAsRefund(finishedJournal, longPending);
        assertNull(finishedJournal.get(first));
        assertEquals(OreProcessingOrderJournal.Stage.REFUNDED, finishedJournal.get(second).stage());
        assertEquals(OreProcessingOrderJournal.Stage.REFUNDED, finishedJournal.get(longPending.id()).stage());
        assertEquals(OreProcessingOrderJournal.Stage.PREPARED, finishedJournal.get(neverFinished.id()).stage());
        assertEquals(OreProcessingOrderJournal.MAX_FINISHED + 1,
                finishedJournal.save(new CompoundTag(), null).getList("orders", Tag.TAG_COMPOUND).size());
    }

    @Test
    void strictMalformedNbtIsPreservedAndDisablesMutation() {
        OreProcessingOrderJournal source = new OreProcessingOrderJournal();
        source.prepare(order());
        CompoundTag raw = source.save(new CompoundTag(), null);
        raw.getList("orders", Tag.TAG_COMPOUND).getCompound(0).putString("futureField", "keep");

        OreProcessingOrderJournal damaged = OreProcessingOrderJournal.load(raw, null);
        assertFalse(damaged.isWritable());
        assertEquals(raw, damaged.save(new CompoundTag(), null));
        CompoundTag prefilled = new CompoundTag();
        prefilled.putString("unrelated", "must not replace retained raw");
        prefilled.putInt("schema", -1);
        assertEquals(raw, damaged.save(prefilled, null));
        raw.putString("afterLoad", "caller mutation");
        assertFalse(damaged.save(new CompoundTag(), null).contains("afterLoad"));
        assertThrows(IllegalStateException.class,
                () -> damaged.transition(UUID.randomUUID(), OreProcessingOrderJournal.Stage.ACQUIRING));
        assertThrows(IllegalStateException.class, () -> damaged.prepare(order()));
        assertTrue(damaged.pending(owner(), terminal()).isEmpty());
    }

    @Test
    void duplicateIdsAndNonCanonicalDimensionsAreRejectedWithoutLosingRawData() {
        OreProcessingOrderJournal source = new OreProcessingOrderJournal();
        source.prepare(order());
        CompoundTag duplicate = source.save(new CompoundTag(), null);
        ListTag duplicateOrders = duplicate.getList("orders", Tag.TAG_COMPOUND);
        duplicateOrders.add(duplicateOrders.getCompound(0).copy());
        assertUnwritableAndPreserved(duplicate);

        CompoundTag nonCanonical = source.save(new CompoundTag(), null);
        nonCanonical.getList("orders", Tag.TAG_COMPOUND).getCompound(0)
                .putString("machineDimension", "Minecraft:overworld");
        assertUnwritableAndPreserved(nonCanonical);
    }

    @Test
    void emptyLegacyDataLoadsAsWritableEmptyJournal() {
        OreProcessingOrderJournal restored = OreProcessingOrderJournal.load(new CompoundTag(), null);
        assertTrue(restored.isWritable());
        assertTrue(restored.pending(owner(), terminal()).isEmpty());
        assertEquals(1, restored.save(new CompoundTag(), null).getInt("schema"));
    }

    @Test
    void rejectsFractionalPositiveQuantitiesButAcceptsZeroEnergy() {
        assertEquals(CraftingQuantity.zero(), order().energyAmount());
        assertThrows(IllegalArgumentException.class, () -> withEnergy(order(), quantity("1.5")));
        assertThrows(IllegalArgumentException.class, () -> withOperations(order(), CraftingQuantity.zero()));
    }

    @Test
    void verifiesTransferIdentityLocatorAndOutputBeforeCreatingAnIntent() {
        var journal = readyForOutput();
        var request = onlyOrder(journal);
        assertThrows(IllegalArgumentException.class,
                () -> journal.startOutput(request.id(), "", IRON, quantity(11), false));
        assertThrows(IllegalArgumentException.class,
                () -> journal.startOutput(request.id(), "", IRON, CraftingQuantity.zero(), false));
        assertThrows(IllegalArgumentException.class,
                () -> journal.startOutput(request.id(), "", IRON, quantity("0.5"), false));
        assertThrows(IllegalArgumentException.class,
                () -> journal.startOutput(request.id(), "", IRON, quantity(1), true));
        assertThrows(IllegalArgumentException.class,
                () -> journal.startOutput(request.id(), "dyson-cell/broken", IRON, quantity(1), true));
        assertThrows(IllegalArgumentException.class,
                () -> journal.startOutput(request.id(), "dyson-cell/" + UUID.randomUUID(),
                        IRON, quantity(1), false));
        assertThrows(IllegalArgumentException.class,
                () -> journal.startOutput(request.id(), "", ResourceLocation.parse("minecraft:gold_ingot"),
                        quantity(1), false));
        journal.startOutput(request.id(), "", IRON, quantity(1), false);
        assertThrows(IllegalStateException.class, () -> journal.acknowledgeOutput(request.id()));
        assertThrows(IllegalStateException.class,
                () -> journal.startOutput(request.id(), "", IRON, quantity(1), false));
        assertThrows(IllegalArgumentException.class, () -> journal.settleOutput(request.id(), quantity(2)));
    }

    @Test
    void badTypesEnumsCountsQuantitiesAndMissingHubIdentityRetainTheWholeJournal() {
        var journal = new OreProcessingOrderJournal();
        journal.prepare(order());
        List<Consumer<CompoundTag>> corruptions = List.of(
                tag -> tag.remove(HUB_ACCOUNT),
                tag -> tag.putString(HUB_ACCOUNT, UUID.randomUUID().toString()),
                tag -> tag.putIntArray("id", new int[]{1, 2}),
                tag -> tag.putString("stage", "UNKNOWN_STAGE"),
                tag -> tag.putInt("machinePosition", 1),
                tag -> tag.putString("hubDimension", "overworld"),
                tag -> tag.putString("output", "Bad Namespace:broken"),
                tag -> tag.putByte("inputSettled", (byte) 2),
                tag -> tag.putInt("parallelSettled", 0),
                tag -> tag.putLong("deliveryOperation", -1),
                tag -> tag.putString("inputAmount", "1"),
                tag -> tag.put("operations", CraftingQuantity.zero().toTag()),
                tag -> tag.put("inputAmount", quantity("0.5").toTag()),
                tag -> tag.put("remainingOutput", quantity(11).toTag()),
                tag -> tag.put("remainingOutput", CraftingQuantity.zero().toTag()),
                tag -> tag.getCompound("energyAmount").putString("coefficient", "-1"),
                tag -> tag.getCompound("inputAmount").putString("coefficient", "NaN"),
                tag -> tag.getCompound("outputAmount").putString("m", "broken"),
                tag -> tag.getCompound("inputAmount").putInt("mCount", 9),
                tag -> tag.getCompound("operations").putString("unknown", "keep"));
        for (var corrupt : corruptions) {
            CompoundTag raw = journal.save(new CompoundTag(), null);
            corrupt.accept(raw.getList("orders", Tag.TAG_COMPOUND).getCompound(0));
            assertUnwritableAndPreserved(raw);
        }
        CompoundTag invalidRoot = journal.save(new CompoundTag(), null);
        invalidRoot.putString("schema", "1");
        assertUnwritableAndPreserved(invalidRoot);
        CompoundTag unknownRoot = journal.save(new CompoundTag(), null);
        unknownRoot.putInt("future", 1);
        assertUnwritableAndPreserved(unknownRoot);
        CompoundTag missingOrders = new CompoundTag();
        missingOrders.putInt("schema", 1);
        assertUnwritableAndPreserved(missingOrders);
        CompoundTag wrongList = new CompoundTag();
        wrongList.putInt("schema", 1);
        ListTag strings = new ListTag();
        strings.add(StringTag.valueOf("not an order"));
        wrongList.put("orders", strings);
        assertUnwritableAndPreserved(wrongList);
    }

    @Test
    void invalidSettledIntentsDoNotBecomeEmptyOrAutomaticallyReplayable() {
        var journal = readyForOutput();
        var request = onlyOrder(journal);
        journal.startOutput(request.id(), "", IRON, quantity(5), false);
        journal.settleOutput(request.id(), quantity(3));
        List<Consumer<CompoundTag>> corruptions = List.of(
                tag -> tag.putUUID("id", UUID.randomUUID()),
                tag -> tag.putBoolean("settled", false),
                tag -> tag.putBoolean("exact", true),
                tag -> tag.put("accepted", quantity(6).toTag()),
                tag -> tag.putByte("settled", (byte) 2),
                tag -> tag.putString("unknown", "keep"),
                tag -> tag.remove("accepted"));
        for (var corrupt : corruptions) {
            CompoundTag raw = journal.save(new CompoundTag(), null);
            corrupt.accept(raw.getList("orders", Tag.TAG_COMPOUND).getCompound(0).getCompound("inFlight"));
            assertUnwritableAndPreserved(raw);
        }
    }

    @Test
    void supportsOpaqueBatchIdentityTokensAndStableHubAccountAcrossBinaryReload() throws Exception {
        var journal = new OreProcessingOrderJournal();
        var request = order();
        journal.prepare(request);
        CompoundTag raw = journal.save(new CompoundTag(), null);
        ResourceLocation token = ResourceLocation.parse("dysoncubeproject_addon:batch_item/7b7d");
        CompoundTag entry = raw.getList("orders", Tag.TAG_COMPOUND).getCompound(0);
        entry.putString("recipe", token.toString());
        entry.putString("output", token.toString());
        var restored = OreProcessingOrderJournal.load(binaryRoundTrip(raw), null);
        assertTrue(restored.isWritable());
        assertEquals(token, restored.get(request.id()).recipe());
        assertEquals(token, restored.get(request.id()).output());
        assertEquals(request.hubAccount(), restored.get(request.id()).hubAccount());
        assertEquals(request.machineDimension(), restored.get(request.id()).machineDimension());
        assertEquals(request.inputIdentity(), restored.get(request.id()).inputIdentity());
    }

    @Test
    void stageClassificationIncludesRefundIntentAndReviewAsPending() {
        for (var stage : OreProcessingOrderJournal.Stage.values()) {
            boolean finished = stage == OreProcessingOrderJournal.Stage.DELIVERED
                    || stage == OreProcessingOrderJournal.Stage.REFUNDED
                    || stage == OreProcessingOrderJournal.Stage.MANUALLY_RESOLVED;
            assertEquals(finished, stage.finished());
            assertEquals(!finished, stage.pending());
        }
    }

    @Test
    void prepareChecksAllImmutablePayloadFieldsIncludingStableHubIdentity() {
        var journal = new OreProcessingOrderJournal();
        var request = order();
        journal.prepare(request);
        List<Consumer<CompoundTag>> changes = List.of(
                tag -> tag.putUUID("owner", UUID.randomUUID()),
                tag -> tag.putUUID("terminal", UUID.randomUUID()),
                tag -> tag.putString("machineDimension", "minecraft:the_nether"),
                tag -> tag.putLong("machinePosition", 9L),
                tag -> tag.putUUID("parallelAccount", UUID.randomUUID()),
                tag -> tag.putString("hubDimension", "minecraft:the_end"),
                tag -> tag.putLong("hubPosition", 9L),
                tag -> tag.putUUID("inputIdentity", UUID.randomUUID()),
                tag -> tag.putUUID(HUB_ACCOUNT, UUID.randomUUID()),
                tag -> tag.putString("recipe", "minecraft:gold_ingot"),
                tag -> tag.putString("input", "minecraft:gold_ingot"),
                tag -> tag.putString("output", "minecraft:gold_ingot"),
                tag -> tag.put("operations", quantity(2).toTag()),
                tag -> tag.put("inputAmount", quantity(6).toTag()),
                tag -> tag.put("energyAmount", quantity(1).toTag()),
                tag -> { tag.put("outputAmount", quantity(11).toTag());
                    tag.put("remainingOutput", quantity(11).toTag()); },
                tag -> tag.putUUID("inputTransaction", UUID.randomUUID()),
                tag -> tag.putUUID("energyReservation", UUID.randomUUID()),
                tag -> tag.putUUID("parallelReservation", UUID.randomUUID()));
        for (var change : changes) {
            CompoundTag raw = journal.save(new CompoundTag(), null);
            change.accept(raw.getList("orders", Tag.TAG_COMPOUND).getCompound(0));
            var alternative = OreProcessingOrderJournal.load(raw, null);
            assertTrue(alternative.isWritable());
            assertThrows(IllegalArgumentException.class, () -> journal.prepare(alternative.get(request.id())));
        }
    }

    @Test
    void oversizedPendingAndFinishedListsAreQuarantinedInsteadOfTruncated() {
        for (boolean finished : new boolean[]{false, true}) {
            var journal = new OreProcessingOrderJournal();
            var request = order();
            if (finished) finishAsRefund(journal, request);
            else journal.prepare(request);
            CompoundTag raw = journal.save(new CompoundTag(), null);
            ListTag entries = raw.getList("orders", Tag.TAG_COMPOUND);
            CompoundTag template = entries.getCompound(0).copy();
            for (int index = 0; index < OreProcessingOrderJournal.MAX_PENDING; index++) {
                CompoundTag extra = template.copy();
                extra.putUUID("id", UUID.randomUUID());
                entries.add(extra);
            }
            assertUnwritableAndPreserved(raw);
        }
    }

    @Test
    void strictBigNumberReaderAcceptsSupportedLegacyCountsAndIntegerWidths() {
        var journal = new OreProcessingOrderJournal();
        var request = order();
        journal.prepare(request);
        CompoundTag raw = journal.save(new CompoundTag(), null);
        CompoundTag entry = raw.getList("orders", Tag.TAG_COMPOUND).getCompound(0);
        for (String key : List.of("operations", "inputAmount", "energyAmount", "outputAmount", "remainingOutput")) {
            CompoundTag amount = entry.getCompound(key);
            for (String count : List.of("mCount", "kCount", "digitsCount", "maxCounterCount",
                    "maxPlus1Count", "maxPlus2Count")) amount.remove(count);
        }
        var legacy = OreProcessingOrderJournal.load(raw, null);
        assertTrue(legacy.isWritable());
        assertEquals(request, legacy.get(request.id()));
        CompoundTag quantity = new CompoundTag();
        quantity.putString("coefficient", "1");
        CompoundTag digits = new CompoundTag();
        digits.putInt("0", 3);
        quantity.put("m", digits);
        quantity.putLong("mCount", 1L);
        quantity.put("K", new CompoundTag());
        entry.put("operations", quantity);
        assertTrue(OreProcessingOrderJournal.load(raw, null).isWritable());
    }

    private static OreProcessingOrderJournal readyForOutput() {
        return readyForOutput(order());
    }

    private static OreProcessingOrderJournal readyForOutput(OreProcessingOrderJournal.Order request) {
        OreProcessingOrderJournal journal = new OreProcessingOrderJournal();
        journal.prepare(request);
        journal.transition(request.id(), OreProcessingOrderJournal.Stage.ACQUIRING);
        journal.transition(request.id(), OreProcessingOrderJournal.Stage.COMMITTING);
        journal.confirmSettlement(request.id(), "input");
        journal.confirmSettlement(request.id(), "energy");
        journal.confirmSettlement(request.id(), "parallel");
        journal.transition(request.id(), OreProcessingOrderJournal.Stage.OUTPUT_PENDING);
        return journal;
    }

    private static OreProcessingOrderJournal.Order onlyOrder(OreProcessingOrderJournal journal) {
        CompoundTag first = journal.save(new CompoundTag(), null).getList("orders", Tag.TAG_COMPOUND)
                .getCompound(0);
        return journal.pending(first.getUUID("owner"), first.getUUID("terminal")).getFirst();
    }

    private static void finishAsRefund(OreProcessingOrderJournal journal,
                                       OreProcessingOrderJournal.Order request) {
        journal.prepare(request);
        journal.transition(request.id(), OreProcessingOrderJournal.Stage.REFUNDING);
        journal.confirmSettlement(request.id(), "input");
        journal.confirmSettlement(request.id(), "energy");
        journal.confirmSettlement(request.id(), "parallel");
        journal.transition(request.id(), OreProcessingOrderJournal.Stage.REFUNDED);
    }

    private static OreProcessingOrderJournal reload(OreProcessingOrderJournal journal) {
        try {
            return OreProcessingOrderJournal.load(binaryRoundTrip(journal.save(new CompoundTag(), null)), null);
        } catch (Exception failure) {
            throw new AssertionError("binary NBT round trip failed", failure);
        }
    }

    private static CompoundTag binaryRoundTrip(CompoundTag tag) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private static void assertUnwritableAndPreserved(CompoundTag raw) {
        var restored = OreProcessingOrderJournal.load(raw, null);
        assertFalse(restored.isWritable());
        assertEquals(raw, restored.save(new CompoundTag(), null));
    }

    private static OreProcessingOrderJournal.Order order() {
        return order(UUID.randomUUID(), owner(), terminal(), CraftingQuantity.zero());
    }

    private static OreProcessingOrderJournal.Order order(UUID id, UUID owner, UUID terminal,
                                                         CraftingQuantity energy) {
        return new OreProcessingOrderJournal.Order(id, owner, terminal,
                ResourceLocation.parse("minecraft:overworld"), 1L, UUID.randomUUID(),
                ResourceLocation.parse("minecraft:overworld"), 2L, UUID.randomUUID(),
                ResourceLocation.parse("minecraft:iron_ingot"), IRON,
                IRON, quantity(1), quantity(5), energy,
                quantity(10), quantity(10), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                OreProcessingOrderJournal.Stage.PREPARED, 0L, null, false, false, false, UUID.randomUUID());
    }

    private static OreProcessingOrderJournal.Order withOutput(OreProcessingOrderJournal.Order order,
                                                              ResourceLocation output) {
        return new OreProcessingOrderJournal.Order(order.id(), order.owner(), order.terminal(),
                order.machineDimension(), order.machinePosition(), order.parallelAccount(), order.hubDimension(),
                order.hubPosition(), order.inputIdentity(), order.recipe(), order.input(), output,
                order.operations(), order.inputAmount(), order.energyAmount(), order.outputAmount(),
                order.remainingOutput(), order.inputTransaction(), order.energyReservation(),
                order.parallelReservation(), order.stage(), order.deliveryOperation(), order.inFlight(),
                order.inputSettled(), order.energySettled(), order.parallelSettled(), order.hubAccount());
    }

    private static OreProcessingOrderJournal.Order withEnergy(OreProcessingOrderJournal.Order order,
                                                               CraftingQuantity energy) {
        return new OreProcessingOrderJournal.Order(order.id(), order.owner(), order.terminal(),
                order.machineDimension(), order.machinePosition(), order.parallelAccount(), order.hubDimension(),
                order.hubPosition(), order.inputIdentity(), order.recipe(), order.input(), order.output(),
                order.operations(), order.inputAmount(), energy, order.outputAmount(), order.remainingOutput(),
                order.inputTransaction(), order.energyReservation(), order.parallelReservation(),
                order.stage(), order.deliveryOperation(), order.inFlight(), order.inputSettled(),
                order.energySettled(), order.parallelSettled(), order.hubAccount());
    }

    private static OreProcessingOrderJournal.Order withOutputQuantity(
            OreProcessingOrderJournal.Order order, CraftingQuantity output) {
        return new OreProcessingOrderJournal.Order(order.id(), order.owner(), order.terminal(),
                order.machineDimension(), order.machinePosition(), order.parallelAccount(), order.hubDimension(),
                order.hubPosition(), order.inputIdentity(), order.recipe(), order.input(), order.output(),
                order.operations(), order.inputAmount(), order.energyAmount(), output, output,
                order.inputTransaction(), order.energyReservation(), order.parallelReservation(),
                order.stage(), order.deliveryOperation(), order.inFlight(), order.inputSettled(),
                order.energySettled(), order.parallelSettled(), order.hubAccount());
    }

    private static OreProcessingOrderJournal.Order withOperations(OreProcessingOrderJournal.Order order,
                                                                  CraftingQuantity operations) {
        return new OreProcessingOrderJournal.Order(order.id(), order.owner(), order.terminal(),
                order.machineDimension(), order.machinePosition(), order.parallelAccount(), order.hubDimension(),
                order.hubPosition(), order.inputIdentity(), order.recipe(), order.input(), order.output(),
                operations, order.inputAmount(), order.energyAmount(), order.outputAmount(), order.remainingOutput(),
                order.inputTransaction(), order.energyReservation(), order.parallelReservation(),
                order.stage(), order.deliveryOperation(), order.inFlight(), order.inputSettled(),
                order.energySettled(), order.parallelSettled(), order.hubAccount());
    }

    private static CraftingQuantity quantity(long amount) {
        return CraftingQuantity.of(amount);
    }

    private static CraftingQuantity quantity(String amount) {
        return CraftingQuantity.from(new BigNumber(Double.parseDouble(amount)));
    }

    private static UUID owner() {
        return UUID.randomUUID();
    }

    private static UUID terminal() {
        return UUID.randomUUID();
    }

    private static void assertNotEqualsTransfer(UUID first, UUID second) {
        assertFalse(first.equals(second));
    }
}
