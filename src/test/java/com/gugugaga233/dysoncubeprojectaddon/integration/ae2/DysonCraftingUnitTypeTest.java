package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.Method;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.junit.jupiter.api.Test;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.CraftingCPUClusterMixin;

class DysonCraftingUnitTypeTest {
    @Test
    void craftingUnitReportsAeLongCapacityMaximum() {
        DysonCraftingUnitType unit = new DysonCraftingUnitType(
                () -> Items.AIR, DysonCraftingUnitType.Capability.CRAFTING);

        assertEquals(Long.MAX_VALUE, unit.getStorageBytes());
        assertEquals(0, unit.getAcceleratorThreads());
    }

    @Test
    void parallelUnitReportsTheAe2AcceptedPerUnitMaximum() {
        DysonCraftingUnitType unit = new DysonCraftingUnitType(
                () -> Items.AIR, DysonCraftingUnitType.Capability.PARALLEL);

        assertEquals(0L, unit.getStorageBytes());
        assertEquals(DysonCraftingUnitType.AE2_MAX_THREADS_PER_UNIT, unit.getAcceleratorThreads());
    }

    @Test
    void maximumCapacityOnlyChangesCpusContainingDysonCraftingUnits() {
        assertEquals(Long.MAX_VALUE, DysonCraftingCapacity.reportStorage(-2L, true));
        assertEquals(4096L, DysonCraftingCapacity.reportStorage(4096L, false));
    }

    @Test
    void maximumCapacityMixinRunsAfterAe2ReturnsItsNativeStorage() throws NoSuchMethodException {
        Method handler = CraftingCPUClusterMixin.class.getDeclaredMethod(
                "dcpAddon$reportMaximumCraftingCapacity", CallbackInfoReturnable.class);
        Inject injection = handler.getAnnotation(Inject.class);

        assertNotNull(injection);
        assertEquals("getAvailableStorage", injection.method()[0]);
        assertEquals("RETURN", injection.at()[0].value());
    }

    @Test
    void onlyDysonParallelUnitChangesTheAggregatedCpuAllowance() {
        assertEquals(16, DysonCraftingCapacity.reportAcceleratorTotal(16, false));
        assertEquals(Integer.MAX_VALUE, DysonCraftingCapacity.reportAcceleratorTotal(16, true));
    }

    @Test
    void parallelAllowanceSaturatesAtAeApiMaximumWithoutOverflow() {
        assertEquals(Integer.MAX_VALUE,
                DysonCraftingCapacity.parallelAllowance(Integer.MAX_VALUE));
        assertEquals(Integer.MAX_VALUE - 1,
                DysonCraftingCapacity.coProcessorsBeforeAllowanceIncrement(Integer.MAX_VALUE));
        assertEquals(Integer.MAX_VALUE - 3,
                DysonCraftingCapacity.remainingParallelAllowance(Integer.MAX_VALUE, 1, 1, 1));
        assertEquals(0,
                DysonCraftingCapacity.remainingParallelAllowance(Integer.MAX_VALUE, Integer.MAX_VALUE, 1, 1));
    }
}
