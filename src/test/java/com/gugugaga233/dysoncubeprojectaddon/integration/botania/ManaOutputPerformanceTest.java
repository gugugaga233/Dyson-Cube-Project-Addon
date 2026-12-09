package com.gugugaga233.dysoncubeprojectaddon.integration.botania;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class ManaOutputPerformanceTest {
    private static final int CYCLES = 10_000;

    @Test
    void hugeBufferAndSixAcceptingPoolsUseFixedWorkPerCycle() {
        assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
            ManaOutputBuffer buffer = new ManaOutputBuffer();
            BigNumber huge = BigNumber.scientific("1", "100000000000");
            buffer.add(huge);
            BigNumber limit = new BigNumber(6_000_000);
            TestPool[] pools = pools(false);
            for (int cycle = 0; cycle < 1_000; cycle++) output(buffer, limit, pools, false);
            long started = System.nanoTime();
            for (int cycle = 0; cycle < CYCLES; cycle++) output(buffer, limit, pools, false);
            long elapsed = System.nanoTime() - started;
            assertEquals(0, huge.compareTo(buffer.getStored()));
            for (TestPool pool : pools) assertEquals(11_000, pool.writes);
            System.out.printf(Locale.ROOT, "MANA_PERF accepting: cycles=%d total_ms=%.3f us_per_cycle=%.3f%n",
                    CYCLES, elapsed / 1_000_000.0D, elapsed / (1_000.0D * CYCLES));
        });
    }

    @Test
    void sixFullPoolsDoNotConsumeManaOrCallReceive() {
        assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
            ManaOutputBuffer buffer = new ManaOutputBuffer();
            BigNumber huge = BigNumber.scientific("1", "100000000000");
            buffer.add(huge);
            BigNumber limit = new BigNumber(6_000_000);
            TestPool[] pools = pools(true);
            for (int cycle = 0; cycle < 1_000; cycle++) output(buffer, limit, pools, true);
            long started = System.nanoTime();
            for (int cycle = 0; cycle < CYCLES; cycle++) output(buffer, limit, pools, true);
            long elapsed = System.nanoTime() - started;
            assertEquals(0, huge.compareTo(buffer.getStored()));
            for (TestPool pool : pools) assertEquals(0, pool.writes);
            System.out.printf(Locale.ROOT, "MANA_PERF full: cycles=%d total_ms=%.3f us_per_cycle=%.3f%n",
                    CYCLES, elapsed / 1_000_000.0D, elapsed / (1_000.0D * CYCLES));
        });
    }

    private static void output(ManaOutputBuffer buffer, BigNumber limit, TestPool[] pools, boolean full) {
        for (TestPool pool : pools) pool.stored = full ? 1_000_000 : 0;
        buffer.push(limit, offered -> ManaTransfer.push(offered, face -> pools[face]));
    }

    private static TestPool[] pools(boolean full) {
        TestPool[] pools = new TestPool[6];
        for (int face = 0; face < pools.length; face++) {
            pools[face] = new TestPool();
            pools[face].stored = full ? 1_000_000 : 0;
        }
        return pools;
    }

    private static final class TestPool implements ManaTransfer.Pool {
        private int stored;
        private int writes;

        @Override public int getCurrentMana() { return stored; }
        @Override public int getMaxMana() { return 1_000_000; }
        @Override public void receiveMana(int amount) { stored += amount; writes++; }
    }
}
