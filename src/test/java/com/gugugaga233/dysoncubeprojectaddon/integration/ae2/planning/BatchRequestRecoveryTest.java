package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Request;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.State;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Transfer;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class BatchRequestRecoveryTest {
    private static final ResourceLocation INPUT = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation OUTPUT = ResourceLocation.parse("minecraft:iron_block");

    @Test
    void fullyDebitedReloadContinuesOutputInsteadOfRefundingItsInputs() {
        var journal = new DysonBatchRequestSavedData();
        CraftingQuantity huge = BatchQuantityInput.parse("1E(1E11)");
        Request prepared = journal.prepare(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                OUTPUT, huge, Map.of(INPUT, huge), Map.of(OUTPUT, huge));
        journal.put(prepared.withState(State.EXTRACTING)
                .start(new Transfer(UUID.randomUUID(), "dyson-cell/" + UUID.randomUUID(), INPUT, huge, true))
                .finish(huge));

        var restored = DysonBatchRequestSavedData.load(journal.save(new CompoundTag(), null), null);
        Request recovered = BatchRequestRecovery.afterExtraction(restored.get(prepared.id()));

        assertEquals(State.OUTPUT_PENDING, recovered.state());
        assertEquals(huge, recovered.remaining().get(OUTPUT));
        assertEquals(huge, recovered.escrow().get(INPUT));
    }

    @Test
    void partialExtractionReloadRefundsOnlyTheEscrow() {
        var journal = new DysonBatchRequestSavedData();
        Request prepared = journal.prepare(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                OUTPUT, CraftingQuantity.one(), Map.of(INPUT, CraftingQuantity.of(9)),
                Map.of(OUTPUT, CraftingQuantity.one()));
        journal.put(prepared.withState(State.EXTRACTING)
                .start(new Transfer(UUID.randomUUID(), "dyson-cell/" + UUID.randomUUID(),
                        INPUT, CraftingQuantity.of(9), true)).finish(CraftingQuantity.of(5)));

        var restored = DysonBatchRequestSavedData.load(journal.save(new CompoundTag(), null), null);
        Request recovered = BatchRequestRecovery.afterExtraction(restored.get(prepared.id()));

        assertEquals(State.REFUND_PENDING, recovered.state());
        assertEquals(CraftingQuantity.of(5), recovered.escrow().get(INPUT));
        assertEquals(CraftingQuantity.one(), recovered.remaining().get(OUTPUT));
    }

    @Test
    void cancelsExtractionButDoesNotRefundARequestWhoseOutputMayAlreadyBeDelivered() {
        var journal = new DysonBatchRequestSavedData();
        Request prepared = journal.prepare(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                OUTPUT, CraftingQuantity.one(), Map.of(INPUT, CraftingQuantity.of(9)),
                Map.of(OUTPUT, CraftingQuantity.one()));

        assertEquals(State.REFUND_PENDING, BatchRequestRecovery.cancel(prepared).state());
        Request output = prepared.withState(State.OUTPUT_PENDING);
        assertSame(output, BatchRequestRecovery.cancel(output));
        Request extracting = prepared.withState(State.EXTRACTING).start(new Transfer(UUID.randomUUID(),
                "dyson-cell/" + UUID.randomUUID(), INPUT, CraftingQuantity.of(9), true));
        assertSame(extracting, BatchRequestRecovery.cancel(extracting));
        assertThrows(IllegalStateException.class, () -> BatchRequestRecovery.afterExtraction(extracting));
    }

    @Test
    void repeatedRequestIdentityDoesNotPrepareADifferentBatch() {
        var journal = new DysonBatchRequestSavedData();
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        Request request = journal.prepare(id, owner, terminal, OUTPUT, CraftingQuantity.one(),
                Map.of(INPUT, CraftingQuantity.of(9)), Map.of(OUTPUT, CraftingQuantity.one()));

        assertSame(request, journal.prepare(id, owner, terminal, OUTPUT, CraftingQuantity.one(),
                Map.of(INPUT, CraftingQuantity.of(9)), Map.of(OUTPUT, CraftingQuantity.one())));
        assertThrows(IllegalArgumentException.class, () -> journal.prepare(id, owner, terminal,
                OUTPUT, CraftingQuantity.of(2), Map.of(), Map.of()));
    }
}
