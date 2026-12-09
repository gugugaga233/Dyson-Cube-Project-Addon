package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class BiologicalProgressSavedDataTest {
    private static final UUID OWNER = UUID.fromString("1e46a580-55b7-4073-a9c5-13a38975e2e4");
    private static final UUID OTHER = UUID.fromString("ce1682d7-734c-46bb-b39b-8a29b11c735c");

    @Test
    void captureThenProcessingUnlocksOnlyAfterBothFinalOperations() {
        BiologicalProgressSavedData progress = new BiologicalProgressSavedData();
        progress.recordCapture(OWNER, BigNumber.valueOf(999_999));
        progress.recordProcessing(OWNER, BigNumber.valueOf(999_999));
        assertFalse(progress.isUnlocked(OWNER));

        progress.recordCapture(OWNER, BigNumber.valueOf(1));
        assertFalse(progress.isUnlocked(OWNER));
        progress.recordProcessing(OWNER, BigNumber.valueOf(1));
        assertTrue(progress.isUnlocked(OWNER));
    }

    @Test
    void processingThenCaptureUsesTheSameUnlockBoundary() {
        BiologicalProgressSavedData progress = new BiologicalProgressSavedData();
        progress.recordProcessing(OWNER, BigNumber.valueOf(1_000_001));
        assertFalse(progress.isUnlocked(OWNER));
        progress.recordCapture(OWNER, BigNumber.valueOf(1_000_000));
        assertTrue(progress.isUnlocked(OWNER));
    }

    @Test
    void playersCannotCombineTheirProgress() {
        BiologicalProgressSavedData progress = new BiologicalProgressSavedData();
        progress.recordCapture(OWNER, BigNumber.valueOf(1_000_000));
        progress.recordProcessing(OTHER, BigNumber.valueOf(1_000_000));

        assertFalse(progress.isUnlocked(OWNER));
        assertFalse(progress.isUnlocked(OTHER));
        assertFalse(progress.isUnlocked(null));
        assertAmount("0", progress.processed(OWNER));
        assertAmount("0", progress.captured(OTHER));
    }

    @Test
    void bonusProductsDoNotInflateOperationCounters() {
        BiologicalProgressSavedData progress = new BiologicalProgressSavedData();
        BigNumber batch = BigNumber.valueOf(3);
        BigNumber yielded = BiologicalUpgradeMath.outputAmount(batch, BigInteger.ONE, true);
        progress.recordCapture(OWNER, batch);
        progress.recordProcessing(OWNER, batch);

        assertAmount("600000000", yielded);
        assertAmount("3", progress.captured(OWNER));
        assertAmount("3", progress.processed(OWNER));
        assertFalse(progress.isUnlocked(OWNER));
    }

    @Test
    void saveReloadRetainsIndependentTotalsAndUnlockState() {
        BiologicalProgressSavedData progress = new BiologicalProgressSavedData();
        progress.recordCapture(OWNER, BigNumber.valueOf(1_000_000));
        progress.recordProcessing(OWNER, BigNumber.valueOf(999_999));
        progress.recordProcessing(OTHER, BigNumber.valueOf(5));
        BiologicalProgressSavedData restored = BiologicalProgressSavedData.load(
                null, progress.save(new CompoundTag(), null));

        assertAmount("1000000", restored.captured(OWNER));
        assertAmount("999999", restored.processed(OWNER));
        assertAmount("5", restored.processed(OTHER));
        assertFalse(restored.isUnlocked(OWNER));
        restored.recordProcessing(OWNER, BigNumber.valueOf(1));
        BiologicalProgressSavedData unlocked = BiologicalProgressSavedData.load(
                null, restored.save(new CompoundTag(), null));
        assertTrue(unlocked.isUnlocked(OWNER));
        assertFalse(unlocked.isUnlocked(OTHER));
    }

    @Test
    void legacyHubReloadDoesNotDoubleCountAndReplacementKeepsProgress() {
        BiologicalProgressSavedData progress = new BiologicalProgressSavedData();
        progress.mergeLegacyProgress(OWNER, BigNumber.valueOf(999_999), BigNumber.ZERO);
        progress.mergeLegacyProgress(OWNER, BigNumber.ZERO, BigNumber.valueOf(1_000_000));
        progress.mergeLegacyProgress(OWNER, BigNumber.valueOf(999_999), BigNumber.ZERO);
        assertFalse(progress.isUnlocked(OWNER));
        assertAmount("999999", progress.captured(OWNER));

        progress.recordCapture(OWNER, BigNumber.valueOf(1));
        progress.mergeLegacyProgress(OWNER, BigNumber.ZERO, BigNumber.ZERO);
        assertTrue(progress.isUnlocked(OWNER));
        assertAmount("1000000", progress.captured(OWNER));
        assertAmount("1000000", progress.processed(OWNER));
    }

    @Test
    void recordingAndReadingCountsCannotAliasCallerValues() {
        BiologicalProgressSavedData progress = new BiologicalProgressSavedData();
        BigNumber amount = BigNumber.valueOf(7);
        progress.recordCapture(OWNER, amount);
        progress.recordProcessing(OWNER, amount);
        amount.multiplySmallInteger(10L);
        progress.captured(OWNER).multiplySmallInteger(10L);
        progress.processed(OWNER).multiplySmallInteger(10L);

        assertAmount("7", progress.captured(OWNER));
        assertAmount("7", progress.processed(OWNER));
    }

    @Test
    void invalidAndZeroAmountsDoNotCreateProgress() {
        BiologicalProgressSavedData progress = new BiologicalProgressSavedData();
        progress.recordCapture(null, BigNumber.valueOf(1_000_000));
        progress.recordCapture(OWNER, null);
        progress.recordCapture(OWNER, BigNumber.valueOf(-1));
        progress.recordProcessing(OWNER, BigNumber.ZERO);
        progress.recordProcessing(OWNER, BigNumber.valueOf(-1));

        assertFalse(progress.isUnlocked(OWNER));
        assertTrue(progress.save(new CompoundTag(), null).getCompound("players").isEmpty());
    }

    @Test
    void hugeCountersSurviveSaveReloadWithoutNarrowing() {
        BiologicalProgressSavedData progress = new BiologicalProgressSavedData();
        BigNumber huge = BigNumber.scientific("1", "10000");
        progress.recordCapture(OWNER, huge);
        progress.recordProcessing(OWNER, huge);
        BiologicalProgressSavedData restored = BiologicalProgressSavedData.load(
                null, progress.save(new CompoundTag(), null));

        assertEquals(0, restored.captured(OWNER).compareTo(huge));
        assertEquals(0, restored.processed(OWNER).compareTo(huge));
        assertTrue(restored.isUnlocked(OWNER));
    }

    private static void assertAmount(String expected, BigNumber actual) {
        assertEquals(0, actual.compareTo(new BigNumber(expected)));
    }
}
