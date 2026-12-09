package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import net.minecraft.core.BlockPos;
import java.util.List;
import org.junit.jupiter.api.Test;

class BiologicalJointStructureTest {
    @Test
    void selectsFirstCandidateThenCyclesDeterministically() {
        BlockPos first = new BlockPos(1, 70, 2);
        BlockPos second = new BlockPos(3, 70, 4);
        List<BlockPos> candidates = List.of(first, second);

        assertEquals(first, BiologicalJointStructure.nextCandidate(candidates, null));
        assertEquals(second, BiologicalJointStructure.nextCandidate(candidates, first));
        assertEquals(first, BiologicalJointStructure.nextCandidate(candidates, second));
        assertEquals(first, BiologicalJointStructure.nextCandidate(candidates, new BlockPos(9, 70, 9)));
    }

    @Test
    void noCandidateReturnsNull() {
        assertNull(BiologicalJointStructure.nextCandidate(List.of(), null));
    }
}
