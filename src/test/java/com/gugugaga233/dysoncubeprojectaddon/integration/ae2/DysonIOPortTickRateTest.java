package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;

import appeng.api.networking.ticking.TickRateModulation;
import org.junit.jupiter.api.Test;

class DysonIOPortTickRateTest {
    @Test
    void exactTransferIsUrgentEvenWhenNormalCellsAreInstalled() {
        assertEquals(TickRateModulation.URGENT,
                DysonIOPortBlockEntity.nextTickRate(true, false, true));
    }

    @Test
    void idleNormalCellWithoutTransferKeepsIdleSchedule() {
        assertEquals(TickRateModulation.IDLE,
                DysonIOPortBlockEntity.nextTickRate(false, false, true));
    }

    @Test
    void activeNormalTransferRequestsUrgentTickWhileBudgetRemains() {
        assertEquals(TickRateModulation.URGENT,
                DysonIOPortBlockEntity.nextTickRate(false, true, true));
    }

    @Test
    void blockedExactCellKeepsPeriodicRetryScheduled() {
        assertEquals(TickRateModulation.IDLE,
                DysonIOPortBlockEntity.nextTickRate(false, false, true));
    }

    @Test
    void emptyPortWithoutPendingWorkSleeps() {
        assertEquals(TickRateModulation.SLEEP,
                DysonIOPortBlockEntity.nextTickRate(false, false, false));
    }

    @Test
    void nativeSpeedCardsStayInstalledAndRaiseNormalTransferBudget() {
        assertEquals(1L << 20, DysonIOPortBlockEntity.normalOperationsForSpeedCards(0, false));
        assertEquals(1L << 21, DysonIOPortBlockEntity.normalOperationsForSpeedCards(1, false));
        assertEquals(1L << 22, DysonIOPortBlockEntity.normalOperationsForSpeedCards(2, false));
        assertEquals(1L << 23, DysonIOPortBlockEntity.normalOperationsForSpeedCards(3, false));
        assertEquals(Long.MAX_VALUE, DysonIOPortBlockEntity.normalOperationsForSpeedCards(0, true));
        assertEquals(1L << 30, DysonIOPortBlockEntity.normalOperationsForSpeedCards(64, false));
    }
}
