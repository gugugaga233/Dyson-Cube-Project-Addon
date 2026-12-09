package com.gugugaga233.dysoncubeprojectaddon.overhaul;

import com.mojang.logging.LogUtils;
import java.math.BigDecimal;
import java.util.Set;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.slf4j.Logger;
import sonar.fluxnetworks.api.energy.BigNumber;

/** Keeps malformed or obsolete numeric NBT from aborting block-entity loading. */
public final class BigNumberNbt {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String[] LAYER_KEYS = {"m", "K", "digits", "maxCounter", "maxPlus1", "maxPlus2"};
    private static final String[] COUNT_KEYS = {
            "mCount", "kCount", "digitsCount", "maxCounterCount", "maxPlus1Count", "maxPlus2Count"
    };
    private static final Set<String> ABSOLUTE_LAYER_KEYS = Set.of("layer0", "layer1", "layer2", "layer3");
    private static final Set<String> LEGACY_OVERFLOW_KEYS = Set.of("coefficient", "m", "K", "digits", "maxCounter",
            "mCount", "kCount", "digitsCount", "maxCounterCount");
    private static final Set<String> STORED_VALUE_KEYS = Set.of("coefficient", "m", "K", "digits", "maxCounter",
            "maxPlus1", "maxPlus2", "mCount", "kCount", "digitsCount", "maxCounterCount", "maxPlus1Count",
            "maxPlus2Count", "energy_level", "overflow");

    private BigNumberNbt() {
    }

    public static BigNumber readStrict(Tag raw) {
        if (!(raw instanceof CompoundTag encoded) || !hasValidStrictEncoding(encoded)) {
            throw new IllegalArgumentException("Incomplete stored energy value");
        }
        BigNumber value = BigNumber.fromTag(encoded);
        if (value == null || value.signum() < 0) throw new IllegalArgumentException("Invalid stored energy value");
        BigNumber canonical = BigNumber.fromTag(value.toTag());
        if (canonical.compareTo(value) != 0) throw new IllegalArgumentException("Stored energy was not preserved");
        return value.deepCopy();
    }

    public static BigNumber read(CompoundTag parent, String key, BigNumber fallback) {
        if (parent == null || fallback == null || !parent.contains(key, Tag.TAG_COMPOUND)) {
            return fallback == null ? new BigNumber(0) : fallback.deepCopy();
        }
        try {
            CompoundTag encoded = parent.getCompound(key);
            if (!hasValidEncoding(encoded)) {
                LOGGER.warn("Ignoring incomplete BigNumber NBT field {}", key);
                return fallback.deepCopy();
            }
            BigNumber value = BigNumber.fromTag(encoded);
            if (value == null || value.signum() < 0) {
                LOGGER.warn("Ignoring invalid negative BigNumber NBT field {}", key);
                return fallback.deepCopy();
            }
            return value.isImmutable() ? value.deepCopy() : value;
        } catch (RuntimeException exception) {
            LOGGER.warn("Ignoring malformed BigNumber NBT field {}", key, exception);
            return fallback.deepCopy();
        }
    }

    private static boolean hasValidStrictEncoding(CompoundTag encoded) {
        for (String key : encoded.getAllKeys()) {
            if (!STORED_VALUE_KEYS.contains(key)) return false;
        }
        if (!encoded.contains("coefficient", Tag.TAG_STRING)) return false;
        BigDecimal coefficient;
        try {
            coefficient = new BigDecimal(encoded.getString("coefficient"));
        } catch (NumberFormatException exception) {
            return false;
        }
        if (coefficient.signum() < 0 || coefficient.signum() != 0
                && (coefficient.compareTo(new BigDecimal("0.1")) < 0 || coefficient.compareTo(BigDecimal.TEN) >= 0)) {
            return false;
        }

        boolean hasExponent = false;
        for (int layerIndex = 0; layerIndex < LAYER_KEYS.length; layerIndex++) {
            String layerName = LAYER_KEYS[layerIndex];
            int count = encoded.contains(layerName) ? validateSparseLayer(encoded.get(layerName)) : 0;
            if (count < 0 || !validCount(encoded, COUNT_KEYS[layerIndex], count)) return false;
            hasExponent |= count > 0;
        }
        if (encoded.contains("energy_level")) {
            if (encoded.contains("overflow") || !encoded.contains("energy_level", Tag.TAG_COMPOUND)) return false;
            int absoluteState = validateAbsoluteLayer(encoded.getCompound("energy_level"));
            if (absoluteState < 0) return false;
            hasExponent |= absoluteState > 0;
        } else if (encoded.contains("overflow")) {
            if (!encoded.contains("overflow", Tag.TAG_COMPOUND)) return false;
            int legacyState = validateLegacyOverflow(encoded.getCompound("overflow"));
            if (legacyState < 0) return false;
            hasExponent |= legacyState > 0;
        }
        return coefficient.signum() != 0 || !hasExponent;
    }

    private static int validateSparseLayer(Tag rawLayer) {
        if (!(rawLayer instanceof CompoundTag layer)) return -1;
        int nonzeroCount = 0;
        for (String indexText : layer.getAllKeys()) {
            int index;
            try {
                index = Integer.parseInt(indexText);
            } catch (NumberFormatException exception) {
                return -1;
            }
            if (index < 0 || index >= BigNumber.DIGITS_SIZE || !indexText.equals(Integer.toString(index))) return -1;
            Tag rawDigit = layer.get(indexText);
            if (!(rawDigit instanceof NumericTag digit) || rawDigit.getId() < Tag.TAG_BYTE
                    || rawDigit.getId() > Tag.TAG_LONG || digit.getAsLong() < 0L) return -1;
            if (digit.getAsLong() != 0L) nonzeroCount++;
        }
        return nonzeroCount;
    }

    private static int validateAbsoluteLayer(CompoundTag encoded) {
        for (String layerName : encoded.getAllKeys()) {
            if (!ABSOLUTE_LAYER_KEYS.contains(layerName)) return -1;
        }
        int nonzeroCount = 0;
        for (String layerName : ABSOLUTE_LAYER_KEYS) {
            if (!encoded.contains(layerName)) continue;
            int count = validateSparseLayer(encoded.get(layerName));
            if (count < 0) return -1;
            nonzeroCount += count;
        }
        return nonzeroCount;
    }

    private static int validateLegacyOverflow(CompoundTag encoded) {
        for (String key : encoded.getAllKeys()) {
            if (!LEGACY_OVERFLOW_KEYS.contains(key)) return -1;
        }
        boolean hasDigits = false;
        for (int layerIndex = 0; layerIndex < 4; layerIndex++) {
            String layerName = LAYER_KEYS[layerIndex];
            int count = encoded.contains(layerName) ? validateSparseLayer(encoded.get(layerName)) : 0;
            if (count < 0 || !validCount(encoded, COUNT_KEYS[layerIndex], count)) return -1;
            hasDigits |= count > 0;
        }
        if (encoded.contains("coefficient")) {
            if (!encoded.contains("coefficient", Tag.TAG_STRING)) return -1;
            String coefficient = encoded.getString("coefficient");
            if (!coefficient.equals("0") && !coefficient.equals("1")) return -1;
            if (coefficient.equals("0") && hasDigits) return -1;
            if (coefficient.equals("1")) hasDigits = true;
        }
        return hasDigits ? 1 : 0;
    }

    private static boolean validCount(CompoundTag encoded, String key, int count) {
        Tag rawCount = encoded.get(key);
        return rawCount == null || rawCount instanceof NumericTag number && rawCount.getId() >= Tag.TAG_BYTE
                && rawCount.getId() <= Tag.TAG_LONG && number.getAsLong() == count;
    }

    private static boolean hasValidEncoding(CompoundTag encoded) {
        if (!encoded.contains("coefficient", Tag.TAG_STRING)) return false;
        try {
            new BigDecimal(encoded.getString("coefficient"));
        } catch (NumberFormatException exception) {
            return false;
        }
        for (String layerName : LAYER_KEYS) {
            if (!encoded.contains(layerName)) continue;
            if (!encoded.contains(layerName, Tag.TAG_COMPOUND)) return false;
            CompoundTag layer = encoded.getCompound(layerName);
            for (String indexText : layer.getAllKeys()) {
                int index;
                try {
                    index = Integer.parseInt(indexText);
                } catch (NumberFormatException exception) {
                    return false;
                }
                if (index < 0 || index >= 65_536 || !layer.contains(indexText, Tag.TAG_LONG)
                        || layer.getLong(indexText) < 0L) return false;
            }
        }
        return (!encoded.contains("energy_level") || encoded.contains("energy_level", Tag.TAG_COMPOUND))
                && (!encoded.contains("overflow") || encoded.contains("overflow", Tag.TAG_COMPOUND));
    }
}
