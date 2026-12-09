package com.gugugaga233.dysoncubeprojectaddon.integration.botania;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class BotaniaManaBridgeTest {
    @Test
    void inheritedReceiverMethodsResolveAndOnlyAnActualContractInstanceBinds() {
        BotaniaManaBridge.PoolApi api = BotaniaManaBridge.resolvePoolApi(PoolContract.class);
        assertNotNull(api);
        assertNull(api.bind(new Object()));
        assertNull(api.bind(new SimilarMethods()));
        assertNull(api.bind(null));
        PoolFixture fixture = new PoolFixture();

        BigNumber accepted = ManaTransfer.push(new BigNumber(20), face -> api.bind(fixture));

        assertEquals(0, new BigNumber(20).compareTo(accepted));
        assertEquals(20, fixture.stored);
    }

    @Test
    void missingOrChangedMethodSignaturesFailClosed() {
        assertNull(BotaniaManaBridge.resolvePoolApi((Class<?>) null));
        assertNull(BotaniaManaBridge.resolvePoolApi(MissingMethods.class));
        assertNull(BotaniaManaBridge.resolvePoolApi(WrongCurrentReturn.class));
        assertNull(BotaniaManaBridge.resolvePoolApi(WrongReceiveReturn.class));
        assertNull(BotaniaManaBridge.resolvePoolApi(PoolFixture.class));
    }

    @Test
    void exceptionFromReflectiveReceiverReturnsZero() {
        BotaniaManaBridge.PoolApi api = BotaniaManaBridge.resolvePoolApi(PoolContract.class);
        assertNotNull(api);
        PoolFixture fixture = new PoolFixture() {
            @Override public void receiveMana(int amount) { throw new IllegalStateException("fixture"); }
        };

        assertTrue(ManaTransfer.push(new BigNumber(20), face -> api.bind(fixture)).isZero());
        assertEquals(0, fixture.stored);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void unconfirmedReflectiveWriteDebitsTheBufferAndCannotBeReofferedAfterReload(boolean failWrite) {
        BotaniaManaBridge.PoolApi api = BotaniaManaBridge.resolvePoolApi(PoolContract.class);
        assertNotNull(api);
        PoolFixture first = new PoolFixture() {
            private boolean written;

            @Override
            public int getCurrentMana() {
                if (written) throw new IllegalStateException("post-write balance fixture");
                return super.getCurrentMana();
            }

            @Override
            public void receiveMana(int amount) {
                super.receiveMana(amount);
                written = true;
                if (failWrite) throw new IllegalStateException("after write fixture");
            }
        };
        PoolFixture next = new PoolFixture();
        ManaOutputBuffer buffer = new ManaOutputBuffer();
        buffer.add(new BigNumber(50));

        assertEquals(0, new BigNumber(50).compareTo(buffer.push(new BigNumber(50),
                offered -> ManaTransfer.push(offered, face -> api.bind(face == 0 ? first : next)))));

        assertEquals(50, first.stored);
        assertEquals(0, next.stored);
        assertTrue(buffer.getStored().isZero());
        CompoundTag saved = new CompoundTag();
        buffer.write(saved, "Mana");
        ManaOutputBuffer restored = new ManaOutputBuffer();
        restored.read(saved, "Mana");
        assertTrue(restored.push(new BigNumber(50),
                offered -> ManaTransfer.push(offered, face -> api.bind(next))).isZero());
        assertEquals(0, next.stored);
    }

    @Test
    void partialReflectiveWriteAndExceptionOnlyLeaveTheUnreceivedBudgetForOtherPools() {
        BotaniaManaBridge.PoolApi api = BotaniaManaBridge.resolvePoolApi(PoolContract.class);
        assertNotNull(api);
        PoolFixture first = new PoolFixture() {
            @Override
            public void receiveMana(int amount) {
                super.receiveMana(Math.min(amount, 7));
                throw new IllegalStateException("after partial write fixture");
            }
        };
        PoolFixture next = new PoolFixture();
        ManaOutputBuffer buffer = new ManaOutputBuffer();
        buffer.add(new BigNumber(50));

        assertEquals(0, new BigNumber(50).compareTo(buffer.push(new BigNumber(50),
                offered -> ManaTransfer.push(offered, face -> api.bind(face == 0 ? first : next)))));

        assertEquals(7, first.stored);
        assertEquals(43, next.stored);
        assertTrue(buffer.getStored().isZero());
    }

    @Test
    void absentLevelCannotInitiateOutput() {
        assertTrue(BotaniaManaBridge.pushToAdjacentPools(null, null, new BigNumber(20)).isZero());
    }

    public interface ReceiverContract {
        int getCurrentMana();
        void receiveMana(int amount);
    }

    public interface PoolContract extends ReceiverContract {
        int getMaxMana();
    }

    public interface MissingMethods {
        int getCurrentMana();
    }

    public interface WrongCurrentReturn {
        long getCurrentMana();
        int getMaxMana();
        void receiveMana(int amount);
    }

    public interface WrongReceiveReturn {
        int getCurrentMana();
        int getMaxMana();
        boolean receiveMana(int amount);
    }

    public static class PoolFixture implements PoolContract {
        private int stored;
        @Override public int getCurrentMana() { return stored; }
        @Override public int getMaxMana() { return 100; }
        @Override public void receiveMana(int amount) { stored += amount; }
    }

    public static class SimilarMethods {
        public int getCurrentMana() { return 0; }
        public int getMaxMana() { return 100; }
        public void receiveMana(int amount) { }
    }
}
