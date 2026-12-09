package com.gugugaga233.dysoncubeprojectaddon.integration.botania;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class ManaTransferTest {
    @Test
    void partialAcceptanceUsesObservedDifferenceAndDoesNotMutateRequest() {
        FixturePool first = new FixturePool(90, 100, Integer.MAX_VALUE);
        FixturePool second = new FixturePool(0, 100, 7);
        BigNumber request = new BigNumber(50);

        assertAmount(17, ManaTransfer.push(request, face -> face == 0 ? first : face == 1 ? second : null));

        assertAmount(50, request);
        assertEquals(100, first.stored);
        assertEquals(7, second.stored);
        assertEquals(1, first.writes);
        assertEquals(1, second.writes);
    }

    @Test
    void oneWritePerNeighborEvenIfTheSameObjectIsReturnedAgain() {
        FixturePool pool = new FixturePool(0, 100, 7);

        assertAmount(42, ManaTransfer.push(new BigNumber(100), face -> pool));
        assertEquals(6, pool.writes);
    }

    @Test
    void fullAndInvalidPoolsAreNotWrittenAndLookupStopsAfterSixFaces() {
        FixturePool full = new FixturePool(100, 100, Integer.MAX_VALUE);
        FixturePool invalid = new FixturePool(-1, 100, Integer.MAX_VALUE);
        AtomicInteger lookups = new AtomicInteger();

        assertAmount(0, ManaTransfer.push(new BigNumber(100), face -> {
            lookups.incrementAndGet();
            return face == 0 ? full : face == 1 ? invalid : null;
        }));
        assertEquals(6, lookups.get());
        assertEquals(0, full.writes);
        assertEquals(0, invalid.writes);
    }

    @Test
    void rejectedWriteConsumesNoBudgetForTheNextPool() {
        FixturePool rejected = new FixturePool(0, 100, 0);
        FixturePool accepting = new FixturePool(0, 100, Integer.MAX_VALUE);

        assertAmount(50, ManaTransfer.push(new BigNumber(50), face -> face == 0 ? rejected : accepting));
        assertEquals(50, accepting.stored);
        assertEquals(1, rejected.writes);
    }

    @Test
    void brokenLookupOrPoolDoesNotPreventOtherFacesFromWorking() {
        FixturePool broken = new FixturePool(0, 100, 0) {
            @Override
            public void receiveMana(int amount) {
                throw new NoSuchMethodError("changed API fixture");
            }
        };
        FixturePool accepting = new FixturePool(0, 100, Integer.MAX_VALUE);

        assertAmount(50, ManaTransfer.push(new BigNumber(50), face -> {
            if (face == 0) throw new ReflectiveOperationException("lookup fixture");
            return face == 1 ? broken : accepting;
        }));
        assertEquals(50, accepting.stored);
    }

    @Test
    void successfulWriteWithUnreadableBalanceDoesNotRepeatItsBudgetOnAnotherPool() {
        FixturePool unreadable = new FixturePool(0, 100, Integer.MAX_VALUE) {
            private int reads;

            @Override
            public int getCurrentMana() {
                if (++reads > 1) throw new IllegalStateException("post-write balance fixture");
                return super.getCurrentMana();
            }
        };
        FixturePool next = new FixturePool(0, 100, Integer.MAX_VALUE);

        assertAmount(50, ManaTransfer.push(new BigNumber(50), face -> face == 0 ? unreadable : next));

        assertEquals(50, unreadable.stored);
        assertEquals(0, next.stored);
        assertEquals(0, next.writes);
    }

    @Test
    void partialWriteThenExceptionUsesTheObservedCreditBeforeTryingAnotherPool() {
        FixturePool partial = new FixturePool(0, 100, 7) {
            @Override
            public void receiveMana(int amount) {
                super.receiveMana(amount);
                throw new IllegalStateException("after partial write fixture");
            }
        };
        FixturePool next = new FixturePool(0, 100, Integer.MAX_VALUE);

        assertAmount(50, ManaTransfer.push(new BigNumber(50), face -> face == 0 ? partial : next));

        assertEquals(7, partial.stored);
        assertEquals(43, next.stored);
        assertEquals(50, partial.stored + next.stored);
    }

    @Test
    void writeAndFollowingBalanceFailuresConsumeTheUnconfirmedOfferOnlyOnce() {
        FixturePool unreadable = new FixturePool(0, 100, Integer.MAX_VALUE) {
            private int reads;

            @Override
            public int getCurrentMana() {
                if (++reads > 1) throw new IllegalStateException("post-write balance fixture");
                return super.getCurrentMana();
            }

            @Override
            public void receiveMana(int amount) {
                super.receiveMana(amount);
                throw new IllegalStateException("after write fixture");
            }
        };
        FixturePool next = new FixturePool(0, 100, Integer.MAX_VALUE);

        assertAmount(50, ManaTransfer.push(new BigNumber(50), face -> face == 0 ? unreadable : next));

        assertEquals(50, unreadable.stored);
        assertEquals(0, next.stored);
    }

    @Test
    void unreadablePoolBeforeAnyWriteDoesNotConsumeTheNextPoolsBudget() {
        FixturePool unreadable = new FixturePool(0, 100, Integer.MAX_VALUE) {
            @Override
            public int getCurrentMana() {
                throw new IllegalStateException("before write fixture");
            }
        };
        FixturePool next = new FixturePool(0, 100, Integer.MAX_VALUE);

        assertAmount(50, ManaTransfer.push(new BigNumber(50), face -> face == 0 ? unreadable : next));

        assertEquals(0, unreadable.writes);
        assertEquals(50, next.stored);
    }

    @Test
    void hugeRequestHasSixFiniteWritesAndCanReturnMoreThanIntMax() {
        BigNumber request = BigNumber.scientific("1", "100000000000");
        AtomicInteger lookups = new AtomicInteger();
        AtomicInteger writes = new AtomicInteger();

        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> {
            BigNumber accepted = ManaTransfer.push(request, face -> {
                lookups.incrementAndGet();
                return new FixturePool(0, Integer.MAX_VALUE, Integer.MAX_VALUE) {
                    @Override
                    public void receiveMana(int amount) {
                        assertEquals(Integer.MAX_VALUE, amount);
                        writes.incrementAndGet();
                        super.receiveMana(amount);
                    }
                };
            });
            assertAmount(ManaTransfer.MAX_PER_CALL, accepted);
        });
        assertEquals(6, lookups.get());
        assertEquals(6, writes.get());
        assertEquals(0, request.compareTo(BigNumber.scientific("1", "100000000000")));
    }

    @Test
    void onlyPositiveWholeManaIsOffered() {
        AtomicInteger lookups = new AtomicInteger();
        for (BigNumber invalid : new BigNumber[]{null, new BigNumber(0), new BigNumber(-1), new BigNumber("0.9")}) {
            assertTrue(ManaTransfer.push(invalid, face -> {
                lookups.incrementAndGet();
                return null;
            }).isZero());
        }
        assertEquals(0, lookups.get());
        FixturePool pool = new FixturePool(0, 10, Integer.MAX_VALUE);
        assertAmount(3, ManaTransfer.push(new BigNumber("3.9"), face -> pool));
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertEquals(0, BigNumber.valueOf(expected).compareTo(actual));
    }

    private static class FixturePool implements ManaTransfer.Pool {
        private int stored;
        private final int maximum;
        private final int acceptanceLimit;
        private int writes;

        private FixturePool(int stored, int maximum, int acceptanceLimit) {
            this.stored = stored;
            this.maximum = maximum;
            this.acceptanceLimit = acceptanceLimit;
        }

        @Override public int getCurrentMana() { return stored; }
        @Override public int getMaxMana() { return maximum; }

        @Override
        public void receiveMana(int amount) {
            assertTrue(amount > 0);
            writes++;
            stored += Math.min(amount, Math.min(acceptanceLimit, maximum - stored));
        }
    }
}
