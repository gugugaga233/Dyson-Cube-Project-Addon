package com.gugugaga233.dysoncubeprojectaddon.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class DysonCraftingTransactionSavedDataTest {
    @Test
    void persistsNetworkBatchEscrowAndInFlightTransfer() {
        DysonBatchRequestSavedData data = DysonBatchRequestSavedData.load(new CompoundTag(), null);
        UUID requestId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        ResourceLocation input = ResourceLocation.parse("minecraft:iron_ingot");
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        CraftingQuantity amount = CraftingQuantity.of(8);
        data.prepare(requestId, owner, terminal, output, amount,
                Map.of(input, amount), Map.of(output, CraftingQuantity.one()));
        DysonBatchRequestSavedData.Request request = data.get(requestId);
        UUID transferId = UUID.randomUUID();
        request = new DysonBatchRequestSavedData.Request(request.id(), request.owner(),
                request.terminal(), request.output(), request.requested(),
                DysonBatchRequestSavedData.State.EXTRACTING, request.inputs(),
                request.remaining(), Map.of(input, amount), request.operation(),
                new DysonBatchRequestSavedData.Transfer(transferId, "minecraft:overworld/42/0",
                        input, amount, true));
        data.put(request);

        DysonBatchRequestSavedData restored = DysonBatchRequestSavedData.load(
                data.save(new CompoundTag(), null), null);
        assertEquals(DysonBatchRequestSavedData.State.EXTRACTING,
                restored.get(requestId).state());
        assertEquals(amount, restored.get(requestId).escrow().get(input));
        assertEquals(transferId, restored.get(requestId).inFlight().id());
        assertEquals(Set.of(transferId), restored.inFlightExactTransferIds("minecraft:overworld/42/0"));
    }

    @Test
    void ordinaryMeUncertaintyRequiresManualReconciliationAndCanBeClosed() {
        DysonBatchRequestSavedData data = DysonBatchRequestSavedData.load(new CompoundTag(), null);
        UUID requestId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        ResourceLocation input = ResourceLocation.parse("minecraft:iron_ingot");
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        CraftingQuantity amount = CraftingQuantity.of(8);
        data.prepare(requestId, owner, terminal, output, amount,
                Map.of(input, amount), Map.of(output, amount));
        var request = data.get(requestId).withState(DysonBatchRequestSavedData.State.OUTPUT_PENDING)
                .start(new DysonBatchRequestSavedData.Transfer(UUID.randomUUID(), "", output, amount, false));
        data.put(request);

        DysonBatchRequestSavedData restored = DysonBatchRequestSavedData.load(
                data.save(new CompoundTag(), null), null);

        assertEquals(DysonBatchRequestSavedData.State.NEEDS_REVIEW, restored.get(requestId).state());
        assertEquals(1, restored.pending(owner, terminal).size());
        assertEquals(1, restored.acknowledgeNeedsReview(owner, terminal));
        assertEquals(DysonBatchRequestSavedData.State.MANUALLY_RESOLVED,
                restored.get(requestId).state());
        assertTrue(restored.get(requestId).inFlight() == null);
        assertTrue(restored.pending(owner, terminal).isEmpty());
        assertTrue(restored.inFlightExactTransferIds("minecraft:overworld/42/0").isEmpty());
        assertEquals(0, restored.acknowledgeNeedsReview(owner, terminal));

        DysonBatchRequestSavedData reopened = DysonBatchRequestSavedData.load(
                restored.save(new CompoundTag(), null), null);
        assertEquals(DysonBatchRequestSavedData.State.MANUALLY_RESOLVED,
                reopened.get(requestId).state());
        assertTrue(reopened.pending(owner, terminal).isEmpty());
    }

    @Test
    void journalsHugePreparedTransactionAcrossSaveLoad() {
        DysonCraftingTransactionSavedData data =
                DysonCraftingTransactionSavedData.load(new CompoundTag(), null);
        CraftingQuantity huge = CraftingQuantity.scientific(
                "1", sonar.fluxnetworks.api.energy.AbsoluteInteger.parse("100000000000"));
        ResourceLocation ore = ResourceLocation.parse("minecraft:iron_ingot");
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        UUID id = data.prepare("minecraft:overworld", 42L, 2, output, huge,
                Map.of(ore, huge), Map.of(output, huge));

        CompoundTag saved = data.save(new CompoundTag(), null);
        DysonCraftingTransactionSavedData restored =
                DysonCraftingTransactionSavedData.load(saved, null);

        assertEquals(DysonCraftingTransactionSavedData.State.PREPARED,
                restored.get(id).state());
        assertEquals(huge, restored.get(id).inputDebits().get(ore));
        assertTrue(restored.pending().stream().anyMatch(transaction -> transaction.id().equals(id)));

        restored.markExternalDebited(id);
        assertEquals(DysonCraftingTransactionSavedData.State.EXTERNAL_DEBITED,
                restored.get(id).state());
        restored.markTargetApplied(id);
        assertEquals(DysonCraftingTransactionSavedData.State.TARGET_APPLIED,
                restored.get(id).state());
        restored.resolve(id, DysonCraftingTransactionSavedData.State.COMMITTED);
        assertEquals(DysonCraftingTransactionSavedData.State.COMMITTED,
                restored.get(id).state());
    }

    @Test
    void pendingJournalKeepsExternalDebitStateAcrossSaveLoad() {
        DysonCraftingTransactionSavedData data =
                DysonCraftingTransactionSavedData.load(new CompoundTag(), null);
        CraftingQuantity amount = CraftingQuantity.of(8);
        UUID id = data.prepare("minecraft:overworld", 7L, 1,
                ResourceLocation.parse("minecraft:iron_block"), amount,
                Map.of(ResourceLocation.parse("minecraft:iron_ingot"), amount),
                Map.of(ResourceLocation.parse("minecraft:iron_block"), amount));
        data.markExternalDebited(id);

        DysonCraftingTransactionSavedData restored =
                DysonCraftingTransactionSavedData.load(data.save(new CompoundTag(), null), null);
        assertEquals(DysonCraftingTransactionSavedData.State.EXTERNAL_DEBITED,
                restored.get(id).state());
        assertTrue(restored.get(id).state().pending());
    }
}
