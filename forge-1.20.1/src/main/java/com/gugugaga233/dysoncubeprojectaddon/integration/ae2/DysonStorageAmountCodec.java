package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.FluxMath8;
import java.math.BigDecimal;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

/** Reads both legacy AbsoluteInteger cell amounts and the current Flux BigNumber format. */
public final class DysonStorageAmountCodec {
    private static final String COMPACT_VERSION = "compactAbsoluteIntegerVersion";
    private static final String[] LAYERS = {"m", "K", "digits", "maxCounter", "maxPlus1", "maxPlus2"};
    private static final String[] COUNTS = {
            "mCount", "kCount", "digitsCount", "maxCounterCount", "maxPlus1Count", "maxPlus2Count"
    };
    private static final Set<String> MODERN_FIELDS = Set.of("coefficient", "m", "K", "digits", "maxCounter",
            "maxPlus1", "maxPlus2", "mCount", "kCount", "digitsCount", "maxCounterCount", "maxPlus1Count",
            "maxPlus2Count", "energy_level", "overflow");
    private static final Set<String> ABSOLUTE_FIELDS = Set.of("layer0", "layer1", "layer2", "layer3");
    private static final Set<String> COMPACT_FIELDS = Set.of(COMPACT_VERSION, "highestPosition", "digits");
    private static final Set<String> LEGACY_OVERFLOW_FIELDS = Set.of("coefficient", "m", "K", "digits",
            "maxCounter", "mCount", "kCount", "digitsCount", "maxCounterCount");

    private DysonStorageAmountCodec() {
    }

    static DysonStorageAmount read(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) throw invalid("missing amount");
        if (tag.contains("coefficient")) {
            return DysonStorageAmount.layered(readLayered(tag));
        }
        if (tag.contains(COMPACT_VERSION)) {
            validateCompact(tag);
        } else {
            validateAbsolute(tag);
        }
        return DysonStorageAmount.legacy(FluxMath8.fromCompactTag(tag));
    }

    public static BigNumber readLayered(CompoundTag tag) {
        validateModern(tag);
        return BigNumber.fromTag(tag);
    }

    private static void validateModern(CompoundTag tag) {
        requireKnownFields(tag, MODERN_FIELDS);
        BigDecimal coefficient = coefficient(tag);
        boolean hasExponent = validateLayers(tag, LAYERS.length);
        if (tag.contains("energy_level")) {
            if (tag.contains("overflow")) throw invalid("conflicting energy level formats");
            hasExponent |= validateAbsolute(compound(tag, "energy_level"));
        } else if (tag.contains("overflow")) {
            hasExponent |= validateLegacyOverflow(compound(tag, "overflow"));
        }
        if (coefficient.signum() == 0 && hasExponent) throw invalid("zero coefficient discards exponent data");
    }

    private static BigDecimal coefficient(CompoundTag tag) {
        if (!tag.contains("coefficient", Tag.TAG_STRING)) throw invalid("coefficient is not a string");
        BigDecimal value = new BigDecimal(tag.getString("coefficient"));
        if (value.signum() < 0 || (value.signum() != 0
                && (value.compareTo(new BigDecimal("0.1")) < 0 || value.compareTo(BigDecimal.TEN) >= 0))) {
            throw invalid("coefficient is outside the Flux persisted range");
        }
        return value;
    }

    private static boolean validateLayers(CompoundTag tag, int layerCount) {
        boolean nonzero = false;
        for (int layer = 0; layer < layerCount; layer++) {
            int count = tag.contains(LAYERS[layer]) ? validateDigits(compound(tag, LAYERS[layer])) : 0;
            if (tag.contains(COUNTS[layer]) && integer(tag, COUNTS[layer]) != count) {
                throw invalid("inconsistent layer count: " + COUNTS[layer]);
            }
            nonzero |= count != 0;
        }
        return nonzero;
    }

    private static boolean validateAbsolute(CompoundTag tag) {
        requireKnownFields(tag, ABSOLUTE_FIELDS);
        boolean nonzero = false;
        for (String layer : ABSOLUTE_FIELDS) {
            if (tag.contains(layer)) nonzero |= validateDigits(compound(tag, layer)) != 0;
        }
        return nonzero;
    }

    private static boolean validateLegacyOverflow(CompoundTag tag) {
        requireKnownFields(tag, LEGACY_OVERFLOW_FIELDS);
        boolean nonzero = validateLayers(tag, 4);
        if (!tag.contains("coefficient")) return nonzero;
        BigDecimal value = coefficient(tag);
        if (!tag.getString("coefficient").equals("0") && !tag.getString("coefficient").equals("1")) {
            throw invalid("ambiguous legacy overflow coefficient");
        }
        if (value.signum() == 0 && nonzero) throw invalid("zero legacy overflow coefficient with digits");
        return nonzero || value.signum() != 0;
    }

    private static void validateCompact(CompoundTag tag) {
        requireKnownFields(tag, COMPACT_FIELDS);
        if (integer(tag, COMPACT_VERSION) != 1) throw invalid("unknown compact absolute-integer version");
        long highest = integer(tag, "highestPosition");
        if (highest < -1 || highest >= 4L * BigNumber.DIGITS_SIZE) {
            throw invalid("invalid compact absolute-integer position");
        }
        if (!tag.contains("digits", Tag.TAG_BYTE_ARRAY)
                || tag.getByteArray("digits").length != (highest + 1) * Long.BYTES) {
            throw invalid("invalid compact absolute-integer payload");
        }
    }

    private static int validateDigits(CompoundTag tag) {
        int nonzero = 0;
        for (String key : tag.getAllKeys()) {
            int index = Integer.parseInt(key);
            if (index < 0 || index >= BigNumber.DIGITS_SIZE || !key.equals(Integer.toString(index))) {
                throw invalid("invalid or aliased digit index: " + key);
            }
            long value = integer(tag, key);
            if (value < 0) throw invalid("negative digit: " + key);
            if (value != 0) nonzero++;
        }
        return nonzero;
    }

    private static long integer(CompoundTag tag, String key) {
        Tag value = tag.get(key);
        if (!(value instanceof NumericTag number) || value.getId() < Tag.TAG_BYTE || value.getId() > Tag.TAG_LONG) {
            throw invalid("field is not an exact integer: " + key);
        }
        return number.getAsLong();
    }

    private static CompoundTag compound(CompoundTag tag, String key) {
        if (!(tag.get(key) instanceof CompoundTag value)) throw invalid("field is not a compound: " + key);
        return value;
    }

    private static void requireKnownFields(CompoundTag tag, Set<String> known) {
        for (String key : tag.getAllKeys()) {
            if (!known.contains(key)) throw invalid("unknown field: " + key);
        }
    }

    private static IllegalArgumentException invalid(String reason) {
        return new IllegalArgumentException("Cannot decode Dyson cell amount losslessly: " + reason);
    }
}
