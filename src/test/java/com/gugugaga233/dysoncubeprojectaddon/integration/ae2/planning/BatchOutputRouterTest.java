package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import java.util.List;

import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;

class BatchOutputRouterTest {
    @Test
    void prefersAvailableOrdinaryNetworkCapacity() {
        var route = BatchOutputRouter.select(CraftingQuantity.of(12), 5, 1, index -> true);

        assertEquals(BatchOutputRouter.Kind.NETWORK, route.kind());
        assertEquals(CraftingQuantity.of(5), route.amount());
        assertEquals(-1, route.exactCellIndex());
    }

    @Test
    void fallsBackToAnExactCellWhenOrdinaryNetworkIsFull() {
        var route = BatchOutputRouter.select(CraftingQuantity.of(12), 0, 2, index -> index == 1);

        assertEquals(BatchOutputRouter.Kind.EXACT_CELL, route.kind());
        assertEquals(CraftingQuantity.of(12), route.amount());
        assertEquals(1, route.exactCellIndex());
    }

    @Test
    void routesOnlyTheRemainderToExactStorageAfterPartialNetworkInsert() {
        CraftingQuantity requested = CraftingQuantity.of(12);
        var first = BatchOutputRouter.select(requested, 5, 1, index -> true);
        CraftingQuantity remainder = requested.subtract(first.amount());
        var second = BatchOutputRouter.select(remainder, 0, 1, index -> true);

        assertEquals(BatchOutputRouter.Kind.NETWORK, first.kind());
        assertEquals(CraftingQuantity.of(5), first.amount());
        assertEquals(BatchOutputRouter.Kind.EXACT_CELL, second.kind());
        assertEquals(CraftingQuantity.of(7), second.amount());
        assertEquals(requested, first.amount().add(second.amount()));
    }

    @Test
    void sendsLayeredAmountsDirectlyToExactStorage() {
        CraftingQuantity huge = CraftingQuantity.scientific(
                "1", AbsoluteInteger.parse("100000000000"));
        var route = BatchOutputRouter.select(huge, Long.MAX_VALUE, 1, index -> true);

        assertEquals(BatchOutputRouter.Kind.EXACT_CELL, route.kind());
        assertEquals(huge, route.amount());
    }

    @Test
    void doesNotSliceAnAboveLongOutputIntoOrdinaryNetworkWindows() {
        CraftingQuantity huge = CraftingQuantity.scientific(
                "1", AbsoluteInteger.parse("20"));

        var route = BatchOutputRouter.select(huge, 64, 1, index -> true);

        assertEquals(BatchOutputRouter.Kind.EXACT_CELL, route.kind());
        assertEquals(huge, route.amount());
        assertEquals(0, route.exactCellIndex());
    }

    @Test
    void preservesPriorityBeforePreferenceAndMountOrderWithinATie() {
        var first = new BatchOutputRouter.Destination<>("first", 10, false);
        var preferred = new BatchOutputRouter.Destination<>("preferred", 10, true);
        var tied = new BatchOutputRouter.Destination<>("tied", 10, false);
        var lower = new BatchOutputRouter.Destination<>("lower", 9, true);

        assertEquals(List.of(preferred, first, tied, lower),
                BatchOutputRouter.ordered(List.of(first, lower, preferred, tied)));
    }

    @Test
    void ordinaryBoundaryIsExactRatherThanSaturated() {
        assertEquals(Long.MAX_VALUE, BatchOutputRouter.ordinaryAmount(CraftingQuantity.of(Long.MAX_VALUE)));
        assertEquals(0L, BatchOutputRouter.ordinaryAmount(
                CraftingQuantity.of(Long.MAX_VALUE).add(CraftingQuantity.one())));
        assertEquals(0L, BatchOutputRouter.ordinaryAmount(CraftingQuantity.scientific(
                "1", AbsoluteInteger.parse("100000000000"))));
    }

    @Test
    void leavesAnUnroutableHugeOutputWhole() {
        CraftingQuantity huge = CraftingQuantity.scientific("1", AbsoluteInteger.parse("20"));
        var route = BatchOutputRouter.select(huge, Long.MAX_VALUE, 0, index -> false);
        assertEquals(BatchOutputRouter.Kind.NONE, route.kind());
    }

    @Test
    void reportsNoRouteWhenEveryStorageIsFull() {
        var route = BatchOutputRouter.select(CraftingQuantity.of(12), 0, 2, index -> false);

        assertEquals(BatchOutputRouter.Kind.NONE, route.kind());
        assertEquals(CraftingQuantity.zero(), route.amount());
    }
}
