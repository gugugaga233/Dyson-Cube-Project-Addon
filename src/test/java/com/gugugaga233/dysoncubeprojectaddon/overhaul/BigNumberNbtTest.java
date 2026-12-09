package com.gugugaga233.dysoncubeprojectaddon.overhaul;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class BigNumberNbtTest {
    @Test
    void strictReaderAcceptsZeroFractionsHugeValuesAndLegacyTagsWithoutCountFields() {
        BigNumber[] values = {new BigNumber(0), new BigNumber(0.125),
                BigNumber.scientific("9.5", "100000"),
                BigNumber.scientific("3", "100000000000")};
        for (BigNumber original : values) {
            CompoundTag legacy = original.toTag();
            for (String key : new String[]{"mCount", "kCount", "digitsCount", "maxCounterCount", "maxPlus1Count", "maxPlus2Count"}) {
                legacy.remove(key);
            }
            assertEquals(0, original.compareTo(BigNumberNbt.readStrict(legacy)));
        }
    }

    @Test
    void strictReaderRejectsUnknownOrInconsistentEncodedFields() {
        CompoundTag unknown = BigNumber.valueOf(7).toTag();
        unknown.putString("futureField", "unrecognized");
        assertThrows(IllegalArgumentException.class, () -> BigNumberNbt.readStrict(unknown));

        CompoundTag inconsistent = BigNumber.valueOf(7).toTag();
        inconsistent.putInt("mCount", 1);
        assertThrows(IllegalArgumentException.class, () -> BigNumberNbt.readStrict(inconsistent));
    }

    @Test
    void strictReaderKeepsSupportedLegacyOverflowWithoutDiscardingItsLevel() {
        CompoundTag legacy = new CompoundTag();
        legacy.putString("coefficient", "1");
        CompoundTag overflow = new CompoundTag();
        overflow.putString("coefficient", "1");
        CompoundTag digits = new CompoundTag();
        digits.putLong("0", 5);
        overflow.put("m", digits);
        legacy.put("overflow", overflow);

        assertEquals(0, BigNumber.fromTag(legacy).compareTo(BigNumberNbt.readStrict(legacy)));
    }

    @Test
    void strictReaderKeepsValidIntegerWidthsAndEmptySparseLayers() {
        CompoundTag encoded = new CompoundTag();
        encoded.putString("coefficient", "1");
        CompoundTag digits = new CompoundTag();
        digits.putInt("0", 3);
        digits.putByte("1", (byte) 0);
        encoded.put("m", digits);
        encoded.putLong("mCount", 1);
        encoded.put("K", new CompoundTag());

        assertEquals(0, BigNumber.fromTag(encoded).compareTo(BigNumberNbt.readStrict(encoded)));
    }

    @Test
    void strictReaderPreservesAllModernLayersAndEnergyLevels() {
        for (String layer : new String[]{"m", "K", "digits", "maxCounter", "maxPlus1", "maxPlus2"}) {
            CompoundTag encoded = new CompoundTag();
            encoded.putString("coefficient", "3");
            CompoundTag digits = new CompoundTag();
            digits.putLong("65535", Long.MAX_VALUE);
            encoded.put(layer, digits);
            assertEquals(0, BigNumber.fromTag(encoded).compareTo(BigNumberNbt.readStrict(encoded)));
        }
        CompoundTag encoded = new CompoundTag();
        encoded.putString("coefficient", "1");
        CompoundTag level = new CompoundTag();
        CompoundTag digits = new CompoundTag();
        digits.putLong("0", 5);
        level.put("layer0", digits);
        encoded.put("energy_level", level);
        assertEquals(0, BigNumber.fromTag(encoded).compareTo(BigNumberNbt.readStrict(encoded)));
    }

    @Test
    void malformedValueFallsBackWithoutThrowing() {
        CompoundTag root = new CompoundTag();
        root.put("energy", new CompoundTag());

        BigNumber restored = BigNumberNbt.read(root, "energy", BigNumber.valueOf(7L));

        assertEquals(0, BigNumber.valueOf(7L).compareTo(restored));
    }

    @Test
    void malformedCoefficientFallsBackInsteadOfBecomingZero() {
        CompoundTag encoded = new CompoundTag();
        encoded.putString("coefficient", "not-a-number");
        CompoundTag root = new CompoundTag();
        root.put("energy", encoded);

        BigNumber restored = BigNumberNbt.read(root, "energy", BigNumber.valueOf(7L));

        assertEquals(0, BigNumber.valueOf(7L).compareTo(restored));
    }

    @Test
    void malformedExponentLayerFallsBackInsteadOfSilentlyDroppingData() {
        CompoundTag encoded = BigNumber.valueOf(7L).toTag();
        CompoundTag layer = new CompoundTag();
        layer.putString("invalid", "1");
        encoded.put("m", layer);
        CompoundTag root = new CompoundTag();
        root.put("energy", encoded);

        BigNumber restored = BigNumberNbt.read(root, "energy", BigNumber.valueOf(9L));

        assertEquals(0, BigNumber.valueOf(9L).compareTo(restored));
    }

    @Test
    void validScientificValueRoundTrips() {
        BigNumber original = BigNumber.scientific("9.5", "100000");
        CompoundTag root = new CompoundTag();
        root.put("energy", original.toTag());

        BigNumber restored = BigNumberNbt.read(root, "energy", BigNumber.valueOf(0L));

        assertEquals(0, original.compareTo(restored));
    }
}
