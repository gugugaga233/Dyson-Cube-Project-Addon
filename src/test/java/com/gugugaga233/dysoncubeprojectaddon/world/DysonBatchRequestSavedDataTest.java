package com.gugugaga233.dysoncubeprojectaddon.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchRequestRecovery;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class DysonBatchRequestSavedDataTest {
    @Test
    void partialDebitReceiptEscrowsOnlyAmountActuallyExtracted() {
        DysonBatchRequestSavedData data = new DysonBatchRequestSavedData();
        UUID requestId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        ResourceLocation input = ResourceLocation.parse("minecraft:iron_ingot");
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        data.prepare(requestId, owner, terminal, output, CraftingQuantity.of(9),
                Map.of(input, CraftingQuantity.of(9)), Map.of(output, CraftingQuantity.one()));

        var request = data.get(requestId).withState(DysonBatchRequestSavedData.State.EXTRACTING)
                .start(new DysonBatchRequestSavedData.Transfer(UUID.randomUUID(), "", input,
                        CraftingQuantity.of(9), true));
        data.put(request.finish(CraftingQuantity.of(5)));

        var settled = data.get(requestId);
        assertEquals(CraftingQuantity.of(5), settled.escrow().get(input));
        assertEquals(CraftingQuantity.one(), settled.remaining().get(output));
        assertEquals(1, settled.operation());
        assertNull(settled.inFlight());
    }

    @Test
    void partialOutputReceiptReducesOnlyAmountActuallyInserted() {
        DysonBatchRequestSavedData data = new DysonBatchRequestSavedData();
        UUID requestId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        ResourceLocation input = ResourceLocation.parse("minecraft:iron_ingot");
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        data.prepare(requestId, owner, terminal, output, CraftingQuantity.of(9),
                Map.of(input, CraftingQuantity.of(9)), Map.of(output, CraftingQuantity.of(9)));

        var request = data.get(requestId).withState(DysonBatchRequestSavedData.State.OUTPUT_PENDING)
                .start(new DysonBatchRequestSavedData.Transfer(UUID.randomUUID(), "", output,
                        CraftingQuantity.of(9), false));
        data.put(request.finish(CraftingQuantity.of(5)));

        var settled = data.get(requestId);
        assertEquals(CraftingQuantity.of(4), settled.remaining().get(output));
        assertTrue(settled.escrow().isEmpty());
        assertEquals(1, settled.operation());
        assertNull(settled.inFlight());
    }

    @Test
    void partialRefundReceiptKeepsUnreturnedEscrowPending() {
        DysonBatchRequestSavedData data = new DysonBatchRequestSavedData();
        UUID requestId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        ResourceLocation input = ResourceLocation.parse("minecraft:iron_ingot");
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        data.prepare(requestId, owner, terminal, output, CraftingQuantity.of(9),
                Map.of(input, CraftingQuantity.of(9)), Map.of(output, CraftingQuantity.one()));
        var prepared = data.get(requestId);
        var refund = new DysonBatchRequestSavedData.Request(prepared.id(), prepared.owner(),
                prepared.terminal(), prepared.output(), prepared.requested(),
                DysonBatchRequestSavedData.State.REFUND_PENDING, prepared.inputs(),
                prepared.remaining(), Map.of(input, CraftingQuantity.of(9)), prepared.operation(), null)
                .start(new DysonBatchRequestSavedData.Transfer(UUID.randomUUID(), "", input,
                        CraftingQuantity.of(9), false));

        data.put(refund.finish(CraftingQuantity.of(5)));

        var settled = data.get(requestId);
        assertEquals(DysonBatchRequestSavedData.State.REFUND_PENDING, settled.state());
        assertEquals(CraftingQuantity.of(4), settled.escrow().get(input));
        assertEquals(CraftingQuantity.one(), settled.remaining().get(output));
        assertEquals(1, settled.operation());
        assertNull(settled.inFlight());
    }

    @Test
    void protectsOnlyTheExactCellTransactionStillReferencedByPendingRequest() {
        DysonBatchRequestSavedData savedData = new DysonBatchRequestSavedData();
        UUID requestId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        ResourceLocation input = ResourceLocation.parse("minecraft:iron_ingot");
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        savedData.prepare(requestId, owner, terminal, output, CraftingQuantity.one(),
                Map.of(input, CraftingQuantity.of(9)), Map.of(output, CraftingQuantity.one()));

        UUID transferId = UUID.randomUUID();
        DysonBatchRequestSavedData.Transfer transfer = new DysonBatchRequestSavedData.Transfer(
                transferId, "overworld:1,2,3", input, CraftingQuantity.of(9), true);
        savedData.put(savedData.get(requestId).start(transfer));

        assertEquals(Set.of(transferId), savedData.inFlightExactTransferIds("overworld:1,2,3"));
        assertTrue(savedData.inFlightExactTransferIds("overworld:4,5,6").isEmpty());

        savedData.put(savedData.get(requestId).finish(CraftingQuantity.of(9)));
        assertTrue(savedData.inFlightExactTransferIds("overworld:1,2,3").isEmpty());
    }

    @Test
    void concurrentRequestsKeepEscrowAndTransferReceiptsIsolatedAcrossReload() {
        DysonBatchRequestSavedData savedData = new DysonBatchRequestSavedData();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        ResourceLocation input = ResourceLocation.parse("minecraft:iron_ingot");
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        savedData.prepare(firstId, owner, terminal, output, CraftingQuantity.of(9),
                Map.of(input, CraftingQuantity.of(9)), Map.of(output, CraftingQuantity.one()));
        savedData.prepare(secondId, owner, terminal, output, CraftingQuantity.of(18),
                Map.of(input, CraftingQuantity.of(18)), Map.of(output, CraftingQuantity.of(2)));

        UUID firstTransferId = UUID.randomUUID();
        UUID secondTransferId = UUID.randomUUID();
        assertNotEquals(firstTransferId, secondTransferId);
        savedData.put(savedData.get(firstId).withState(DysonBatchRequestSavedData.State.EXTRACTING)
                .start(new DysonBatchRequestSavedData.Transfer(firstTransferId, "cell-a", input,
                        CraftingQuantity.of(9), true)));
        savedData.put(savedData.get(secondId).withState(DysonBatchRequestSavedData.State.EXTRACTING)
                .start(new DysonBatchRequestSavedData.Transfer(secondTransferId, "cell-a", input,
                        CraftingQuantity.of(18), true)));
        savedData.put(savedData.get(firstId).finish(CraftingQuantity.of(5)));
        savedData.put(savedData.get(secondId).finish(CraftingQuantity.of(11)));

        assertEquals(2, savedData.pending(owner, terminal).size());
        assertEquals(CraftingQuantity.of(5), savedData.get(firstId).escrow().get(input));
        assertEquals(CraftingQuantity.of(11), savedData.get(secondId).escrow().get(input));
        assertTrue(savedData.get(firstId).remaining().containsKey(output));
        assertTrue(savedData.get(secondId).remaining().containsKey(output));
        assertTrue(savedData.inFlightExactTransferIds("cell-a").isEmpty());

        DysonBatchRequestSavedData reloaded = DysonBatchRequestSavedData.load(
                savedData.save(new CompoundTag(), null), null);
        assertEquals(2, reloaded.pending(owner, terminal).size());
        assertEquals(CraftingQuantity.of(5), reloaded.get(firstId).escrow().get(input));
        assertEquals(CraftingQuantity.of(11), reloaded.get(secondId).escrow().get(input));
    }

    @Test
    void cancellingOneRequestDoesNotChangeAnotherRequestsReservedInputs() {
        DysonBatchRequestSavedData savedData = new DysonBatchRequestSavedData();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        ResourceLocation output = ResourceLocation.parse("minecraft:iron_block");
        ResourceLocation input = ResourceLocation.parse("minecraft:iron_ingot");
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        savedData.prepare(firstId, owner, terminal, output, CraftingQuantity.of(9),
                Map.of(input, CraftingQuantity.of(9)), Map.of(output, CraftingQuantity.one()));
        savedData.prepare(secondId, owner, terminal, output, CraftingQuantity.of(9),
                Map.of(input, CraftingQuantity.of(9)), Map.of(output, CraftingQuantity.one()));
        var first = new DysonBatchRequestSavedData.Request(firstId, owner, terminal, output,
                CraftingQuantity.of(9), DysonBatchRequestSavedData.State.EXTRACTING,
                Map.of(input, CraftingQuantity.of(9)), Map.of(output, CraftingQuantity.one()),
                Map.of(input, CraftingQuantity.of(4)), 0, null);
        var second = new DysonBatchRequestSavedData.Request(secondId, owner, terminal, output,
                CraftingQuantity.of(9), DysonBatchRequestSavedData.State.REFUND_PENDING,
                Map.of(input, CraftingQuantity.of(9)), Map.of(output, CraftingQuantity.one()),
                Map.of(input, CraftingQuantity.of(7)), 0, null);
        savedData.put(first);
        savedData.put(second);

        savedData.put(BatchRequestRecovery.cancel(savedData.get(firstId)));

        assertEquals(CraftingQuantity.of(4), savedData.get(firstId).escrow().get(input));
        assertEquals(CraftingQuantity.of(7), savedData.get(secondId).escrow().get(input));
        assertEquals(2, savedData.pending(owner, terminal).size());
    }
}
