package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchSourceAllocator;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class BatchSourceAllocatorTest {
    @Test
    void allocatesOneRequestAcrossSeveralSourcesWithoutPerItemLoop() {
        var first = new BatchSourceAllocator.Source<>("ore", "target", CraftingQuantity.of(4));
        var second = new BatchSourceAllocator.Source<>("ore", "drive", CraftingQuantity.of(6));

        var allocation = BatchSourceAllocator.allocate(
                Map.of("ore", CraftingQuantity.of(9)),
                Map.of("ore", List.of(first, second))).orElseThrow();

        assertEquals(2, allocation.claims().size());
        assertEquals(CraftingQuantity.of(4), allocation.claims().get(0).amount());
        assertEquals(CraftingQuantity.of(5), allocation.claims().get(1).amount());
    }

    @Test
    void refusesPartialAllocation() {
        var source = new BatchSourceAllocator.Source<>("ore", "network", CraftingQuantity.of(8));
        assertTrue(BatchSourceAllocator.allocate(
                Map.of("ore", CraftingQuantity.of(9)),
                Map.of("ore", List.of(source))).isEmpty());
    }

    @Test
    void keepsFluxScaleForHugeRequests() {
        var source = new BatchSourceAllocator.Source<>("ore", "dyson",
                CraftingQuantity.scientific("7", sonar.fluxnetworks.api.energy.AbsoluteInteger.parse("100000000000")));
        var request = CraftingQuantity.scientific("6", sonar.fluxnetworks.api.energy.AbsoluteInteger.parse("100000000000"));
        var allocation = BatchSourceAllocator.allocate(Map.of("ore", request), Map.of("ore", List.of(source)))
                .orElseThrow();
        assertEquals(request, allocation.claims().getFirst().amount());
    }
}
