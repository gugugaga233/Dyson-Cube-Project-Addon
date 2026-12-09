package com.gugugaga233.dysoncubeprojectaddon.integration.botania;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class ManaOutputBufferTest {
    @Test
    void debitsOnlyAcceptedManaAndReturnsDefensiveCopies() {
        ManaOutputBuffer buffer = new ManaOutputBuffer();
        BigNumber input = new BigNumber(100);
        buffer.add(input);
        input.subtract(new BigNumber(99));
        buffer.getStored().subtract(new BigNumber(99));

        assertAmount(new BigNumber(30), buffer.push(new BigNumber(80), offered -> {
            assertAmount(new BigNumber(80), offered);
            return new BigNumber(30);
        }));
        assertAmount(new BigNumber(70), buffer.getStored());
        assertTrue(buffer.push(new BigNumber(50), offered -> new BigNumber(0)).isZero());
        assertAmount(new BigNumber(70), buffer.getStored());
    }

    @Test
    void sourceBalanceAndCycleLimitBoundTheOffer() {
        ManaOutputBuffer buffer = new ManaOutputBuffer();
        buffer.add(new BigNumber(100));
        assertAmount(new BigNumber(40), buffer.push(new BigNumber(40), offered -> offered));
        assertAmount(new BigNumber(60), buffer.push(new BigNumber(100), offered -> offered));
        AtomicInteger outputs = new AtomicInteger();
        assertTrue(buffer.push(new BigNumber(100), offered -> {
            outputs.incrementAndGet();
            return offered;
        }).isZero());
        assertEquals(0, outputs.get());
    }

    @Test
    void invalidCreditsAndLimitsDoNothing() {
        ManaOutputBuffer buffer = new ManaOutputBuffer();
        buffer.add(null);
        buffer.add(new BigNumber(-1));
        buffer.add(new BigNumber(0));
        assertTrue(buffer.getStored().isZero());
        buffer.add(new BigNumber(20));
        assertTrue(buffer.push(null, offered -> offered).isZero());
        assertTrue(buffer.push(new BigNumber(-1), offered -> offered).isZero());
        assertAmount(new BigNumber(20), buffer.getStored());
    }

    @Test
    void roundTripAndMissingOrMalformedNbtAreSafe() {
        ManaOutputBuffer buffer = new ManaOutputBuffer();
        buffer.add(new BigNumber(123));
        CompoundTag saved = new CompoundTag();
        buffer.write(saved, "Mana");
        ManaOutputBuffer restored = new ManaOutputBuffer();
        restored.read(saved, "Mana");
        assertAmount(new BigNumber(123), restored.getStored());
        restored.read(new CompoundTag(), "Mana");
        assertTrue(restored.getStored().isZero());
        saved.getCompound("Mana").putString("coefficient", "bad-number");
        restored.read(saved, "Mana");
        assertTrue(restored.getStored().isZero());
    }

    @Test
    void hugeBalanceAllowsRepeatedOutputDespiteAcceptedFluxPrecisionAbsorption() {
        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> {
            ManaOutputBuffer buffer = new ManaOutputBuffer();
            BigNumber huge = BigNumber.scientific("1", "100000000000");
            buffer.add(huge);
            assertAmount(new BigNumber(30), buffer.push(new BigNumber(30), offered -> offered));
            CompoundTag saved = new CompoundTag();
            buffer.write(saved, "Mana");
            assertAmount(huge, BigNumber.fromTag(saved.getCompound("Mana")));
            ManaOutputBuffer restored = new ManaOutputBuffer();
            restored.read(saved, "Mana");
            assertAmount(huge, restored.getStored());
            assertAmount(new BigNumber(7), restored.push(new BigNumber(7), offered -> offered));
            assertAmount(huge, restored.getStored());
            restored.write(saved, "Mana");
            assertAmount(huge, BigNumber.fromTag(saved.getCompound("Mana")));
        });
    }

    private static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual));
    }
}
