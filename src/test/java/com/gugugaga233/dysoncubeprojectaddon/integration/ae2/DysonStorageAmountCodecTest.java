package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.KeyCounter;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.FluxMath8;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.math.BigInteger;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonStorageAmountCodecTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");
    private static final ResourceLocation DIAMOND = ResourceLocation.parse("minecraft:diamond");
    private static final String[] LAYERS = {"m", "K", "digits", "maxCounter", "maxPlus1", "maxPlus2"};
    private static final String[] COUNTS = {
            "mCount", "kCount", "digitsCount", "maxCounterCount", "maxPlus1Count", "maxPlus2Count"
    };

    @Test
    void brokenLayerSurvivesOrdinaryInsertionAndBinaryReload() throws Exception {
        CompoundTag amount = coefficient();
        amount.putString("m", "broken");
        assertEquals(1, BigNumber.fromTag(amount).signum());

        assertPreservedAfterOrdinaryInsertion(amount);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedAmounts")
    void malformedFieldsPreserveTheWholeRowAndDisableOnlyItsId(String description, CompoundTag amount)
            throws Exception {
        assertPreservedAfterOrdinaryInsertion(amount);
        assertThrows(IllegalArgumentException.class, () -> DysonStorageAmountCodec.read(amount), description);
    }

    static Stream<Arguments> malformedAmounts() {
        List<Arguments> cases = new ArrayList<>();
        for (String layer : LAYERS) {
            for (Tag container : List.of(StringTag.valueOf("broken"), new ListTag(),
                    new net.minecraft.nbt.LongArrayTag(new long[]{1L}))) {
                CompoundTag amount = coefficient();
                amount.put(layer, container);
                cases.add(Arguments.of(layer + " container " + container.getId(), amount));
            }
            for (String index : List.of("broken", "-1", "65536", "2147483648", "+1", "01")) {
                CompoundTag amount = coefficient();
                amount.put(layer, digit(index, 1L));
                cases.add(Arguments.of(layer + " index " + index, amount));
            }
            CompoundTag negative = coefficient();
            negative.put(layer, digit("0", -1L));
            cases.add(Arguments.of(layer + " negative digit", negative));
            for (Tag value : List.of(StringTag.valueOf("1"), net.minecraft.nbt.DoubleTag.valueOf(1.5),
                    net.minecraft.nbt.FloatTag.valueOf(1.0F), new CompoundTag())) {
                CompoundTag amount = coefficient();
                CompoundTag digits = digit("1", 7L);
                digits.put("0", value);
                amount.put(layer, digits);
                cases.add(Arguments.of(layer + " digit type " + value.getId(), amount));
            }
        }
        for (int layer = 0; layer < LAYERS.length; layer++) {
            for (Tag count : List.of(StringTag.valueOf("1"), net.minecraft.nbt.IntTag.valueOf(-1),
                    net.minecraft.nbt.IntTag.valueOf(2), net.minecraft.nbt.IntTag.valueOf(65537))) {
                CompoundTag amount = coefficient();
                amount.put(LAYERS[layer], digit("0", 1L));
                amount.put(COUNTS[layer], count);
                cases.add(Arguments.of(COUNTS[layer] + " invalid " + count, amount));
            }
        }
        for (String coefficient : List.of("broken", "NaN", "Infinity", "-1", "10", "0.01")) {
            CompoundTag amount = coefficient();
            amount.putString("coefficient", coefficient);
            cases.add(Arguments.of("coefficient " + coefficient, amount));
        }
        CompoundTag numericCoefficient = coefficient();
        numericCoefficient.putInt("coefficient", 1);
        cases.add(Arguments.of("numeric coefficient", numericCoefficient));
        CompoundTag zeroWithExponent = coefficient();
        zeroWithExponent.putString("coefficient", "0");
        zeroWithExponent.put("m", digit("0", 1));
        cases.add(Arguments.of("zero discards exponent", zeroWithExponent));
        CompoundTag unknown = coefficient();
        unknown.putString("futureExponent", "unrecognized");
        cases.add(Arguments.of("unknown modern field", unknown));
        CompoundTag noCoefficient = new CompoundTag();
        noCoefficient.put("m", digit("0", 7));
        cases.add(Arguments.of("modern layer missing coefficient", noCoefficient));
        for (String layer : List.of("layer0", "layer1", "layer2", "layer3")) {
            for (Tag invalid : List.of(StringTag.valueOf("broken"), digit("65536", 1),
                    digit("-1", 1), digit("01", 1), digit("0", -1), digit("unknown", 1))) {
                CompoundTag amount = new CompoundTag();
                amount.put("layer0", digit("0", 5));
                amount.put(layer, invalid);
                cases.add(Arguments.of("legacy " + layer + " invalid " + invalid, amount));
            }
        }
        CompoundTag unknownLegacy = new CompoundTag();
        unknownLegacy.put("layer0", digit("0", 5));
        unknownLegacy.put("layer4", digit("0", 7));
        cases.add(Arguments.of("unknown legacy layer", unknownLegacy));
        CompoundTag wrongLegacyDigit = new CompoundTag();
        CompoundTag legacyDigits = digit("0", 5);
        legacyDigits.putString("1", "broken");
        wrongLegacyDigit.put("layer0", legacyDigits);
        cases.add(Arguments.of("legacy digit type", wrongLegacyDigit));
        for (CompoundTag invalid : List.of(unknownLegacy, wrongLegacyDigit)) {
            CompoundTag amount = coefficient();
            amount.put("energy_level", invalid);
            cases.add(Arguments.of("invalid energy level " + invalid, amount));
        }
        CompoundTag wrongEnergyLevel = coefficient();
        wrongEnergyLevel.putString("energy_level", "broken");
        cases.add(Arguments.of("energy level container", wrongEnergyLevel));
        CompoundTag ambiguousEnergyLevel = coefficient();
        ambiguousEnergyLevel.put("energy_level", new CompoundTag());
        ambiguousEnergyLevel.put("overflow", new CompoundTag());
        cases.add(Arguments.of("two energy level formats", ambiguousEnergyLevel));
        CompoundTag wrongOverflow = coefficient();
        wrongOverflow.putString("overflow", "broken");
        cases.add(Arguments.of("legacy overflow container", wrongOverflow));
        CompoundTag nestedOverflow = coefficient();
        CompoundTag overflow = new CompoundTag();
        overflow.put("overflow", coefficient());
        nestedOverflow.put("overflow", overflow);
        cases.add(Arguments.of("saturating nested overflow", nestedOverflow));
        CompoundTag compact = FluxMath8.toCompactTag(AbsoluteInteger.parse("5"));
        for (String field : List.of("compactAbsoluteIntegerVersion", "highestPosition", "digits")) {
            CompoundTag missing = compact.copy();
            missing.remove(field);
            cases.add(Arguments.of("compact missing " + field, missing));
            CompoundTag wrong = compact.copy();
            wrong.putString(field, "broken");
            cases.add(Arguments.of("compact type " + field, wrong));
        }
        CompoundTag futureCompact = compact.copy();
        futureCompact.putInt("compactAbsoluteIntegerVersion", 2);
        cases.add(Arguments.of("unknown compact version", futureCompact));
        for (int highest : new int[]{-2, 262144}) {
            CompoundTag invalidPosition = compact.copy();
            invalidPosition.putInt("highestPosition", highest);
            cases.add(Arguments.of("compact position " + highest, invalidPosition));
        }
        CompoundTag compactNegative = compact.copy();
        compactNegative.putByteArray("digits", new byte[]{0, 0, 0, 0, 0, 0, 0, (byte) 0x80});
        cases.add(Arguments.of("compact negative digit", compactNegative));
        CompoundTag truncatedCompact = compact.copy();
        truncatedCompact.putByteArray("digits", new byte[7]);
        cases.add(Arguments.of("compact truncated digit", truncatedCompact));
        CompoundTag compactExtra = compact.copy();
        compactExtra.putString("futureField", "unknown");
        cases.add(Arguments.of("unknown compact field", compactExtra));
        CompoundTag compactEnergyLevel = coefficient();
        compactEnergyLevel.put("energy_level", compact);
        cases.add(Arguments.of("compact energy level unsupported by Flux", compactEnergyLevel));
        for (CompoundTag invalid : List.of(coefficient(), digit("unknown", 1))) {
            CompoundTag invalidOverflow = coefficient();
            invalidOverflow.put("coefficient", StringTag.valueOf("1.5"));
            if (invalid.contains("unknown")) invalidOverflow.put("m", invalid);
            CompoundTag amount = coefficient();
            amount.put("overflow", invalidOverflow);
            cases.add(Arguments.of("ambiguous overflow " + invalidOverflow, amount));
        }
        CompoundTag mixed = coefficient();
        mixed.put("layer0", digit("0", 5));
        cases.add(Arguments.of("mixed modern and legacy fields", mixed));
        return cases.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("legalAmounts")
    void legalModernAndLegacyAmountsRemainReadable(String description, CompoundTag amount, BigNumber expected) {
        CompoundTag original = amount.copy();
        BigNumber decoded = assertTimeoutPreemptively(Duration.ofSeconds(3),
                () -> DysonStorageAmountCodec.read(amount));

        assertEquals(0, expected.compareTo(decoded), description);
        assertEquals(original, amount);
        assertEquals(0, decoded.compareTo(DysonStorageAmountCodec.read(decoded.toTag())));
    }

    static Stream<Arguments> legalAmounts() {
        List<Arguments> cases = new ArrayList<>();
        for (BigNumber value : List.of(BigNumber.ZERO, new BigNumber("0.1"), BigNumber.valueOf(1), BigNumber.valueOf(123456789),
                BigNumber.scientific("7.123456789", "100000000000"))) {
            cases.add(Arguments.of("modern " + value.toScientificString(), value.toTag(), value));
        }
        for (String layer : LAYERS) {
            CompoundTag amount = coefficient();
            amount.put(layer, digit("65535", Long.MAX_VALUE));
            cases.add(Arguments.of("maximum " + layer, amount, BigNumber.fromTag(amount)));
        }
        BigInteger huge = BigInteger.TEN.pow(10_000).add(BigInteger.valueOf(37));
        for (AbsoluteInteger value : List.of(AbsoluteInteger.parse("0"), AbsoluteInteger.parse("42"),
                FluxMath8.fromBigInteger(huge))) {
            cases.add(Arguments.of("native absolute " + value.hashCode(), value.toTag(), FluxMath8.toBigNumber(value)));
            cases.add(Arguments.of("compact absolute " + value.hashCode(), FluxMath8.toCompactTag(value),
                    FluxMath8.toBigNumber(value)));
        }
        CompoundTag maximumAbsolute = new CompoundTag();
        maximumAbsolute.put("layer3", digit("65535", Long.MAX_VALUE));
        cases.add(Arguments.of("maximum native absolute", maximumAbsolute,
                FluxMath8.toBigNumber(AbsoluteInteger.fromTag(maximumAbsolute))));
        CompoundTag maximumEnergyLevel = coefficient();
        maximumEnergyLevel.put("energy_level", maximumAbsolute);
        cases.add(Arguments.of("maximum energy level", maximumEnergyLevel, BigNumber.fromTag(maximumEnergyLevel)));
        CompoundTag oldOverflow = coefficient();
        CompoundTag legacyLevel = coefficient();
        legacyLevel.put("m", digit("0", 5));
        oldOverflow.put("overflow", legacyLevel);
        cases.add(Arguments.of("legacy overflow level", oldOverflow, BigNumber.fromTag(oldOverflow)));
        CompoundTag compactWidths = FluxMath8.toCompactTag(AbsoluteInteger.parse("42"));
        compactWidths.putLong("compactAbsoluteIntegerVersion", 1L);
        compactWidths.putLong("highestPosition", 0L);
        cases.add(Arguments.of("exact compact integer widths", compactWidths, BigNumber.valueOf(42)));
        CompoundTag narrowDigits = coefficient();
        CompoundTag digits = new CompoundTag();
        digits.putByte("0", (byte) 2);
        digits.putShort("1", (short) 3);
        digits.putInt("2", 4);
        narrowDigits.put("m", digits);
        narrowDigits.putInt("mCount", 3);
        cases.add(Arguments.of("exact integer tag widths", narrowDigits, BigNumber.fromTag(narrowDigits)));
        return cases.stream();
    }

    @Test
    void nullAndEmptyAmountsKeepTheirExistingZeroMeaning() {
        assertTrue(DysonStorageAmountCodec.read(null).isZero());
        assertTrue(DysonStorageAmountCodec.read(new CompoundTag()).isZero());
    }

    @Test
    void unreadableRowAlsoDisablesAValidDuplicateOfTheSameId() throws Exception {
        CompoundTag amount = coefficient();
        amount.putString("m", "broken");
        assertPreservedAfterOrdinaryInsertion(amount, true);
    }

    private static void assertPreservedAfterOrdinaryInsertion(CompoundTag amount) throws Exception {
        assertPreservedAfterOrdinaryInsertion(amount, false);
    }

    private static void assertPreservedAfterOrdinaryInsertion(CompoundTag amount, boolean duplicate)
            throws Exception {
        CompoundTag badRow = new CompoundTag();
        badRow.putString("id", IRON.toString());
        badRow.put("amount", amount.copy());
        badRow.putString("unknownRowMetadata", "retain original row");
        badRow.put("opaque", digit("65535", Long.MAX_VALUE));
        CompoundTag root = new CompoundTag();
        DysonStorageCellInventory.saveEntries(root, duplicate
                ? Map.of(DIAMOND, BigNumber.valueOf(12), IRON, BigNumber.valueOf(8))
                : Map.of(DIAMOND, BigNumber.valueOf(12)));
        root.getList("entries", Tag.TAG_COMPOUND).add(badRow.copy());
        ItemStack stack = new ItemStack(Items.STONE);
        stack.set(DysonBatchTestSupport.CONTENTS, root);
        DysonStorageCellInventory cell = DysonBatchTestSupport.cell(stack);

        assertEquals(64, cell.insert(AEItemKey.of(Items.GOLD_INGOT), 64, Actionable.MODULATE,
                DysonBatchTestSupport.SOURCE));
        CompoundTag saved = stack.get(DysonBatchTestSupport.CONTENTS);
        assertTrue(saved.getList("entries", Tag.TAG_COMPOUND).contains(badRow),
                () -> "Ordinary insertion rewrote the unreadable row: " + amount);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.write(saved, new DataOutputStream(bytes));
        CompoundTag restored = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())),
                NbtAccounter.unlimitedHeap());
        ItemStack reloadedStack = new ItemStack(Items.STONE);
        reloadedStack.set(DysonBatchTestSupport.CONTENTS, restored);
        DysonStorageCellInventory reloaded = DysonBatchTestSupport.cell(reloadedStack);

        assertFalse(reloaded.isQuarantined());
        assertEquals(64, reloaded.getExactAmount(GOLD).quoteChunk(100));
        assertEquals(12, reloaded.getExactAmount(DIAMOND).quoteChunk(100));
        assertTrue(reloaded.getExactAmount(IRON).isZero());
        KeyCounter visible = new KeyCounter();
        reloaded.getAvailableStacks(visible);
        assertEquals(0, visible.get(AEItemKey.of(Items.IRON_INGOT)));
        for (Actionable mode : Actionable.values()) {
            assertEquals(0, reloaded.insert(AEItemKey.of(Items.IRON_INGOT), 1, mode,
                    DysonBatchTestSupport.SOURCE));
            assertEquals(0, reloaded.extract(AEItemKey.of(Items.IRON_INGOT), 1, mode,
                    DysonBatchTestSupport.SOURCE));
        }
        assertEquals(1, reloaded.insert(AEItemKey.of(Items.GOLD_INGOT), 1, Actionable.MODULATE,
                DysonBatchTestSupport.SOURCE));
        assertTrue(reloadedStack.get(DysonBatchTestSupport.CONTENTS).getList("entries", Tag.TAG_COMPOUND)
                .contains(badRow));
    }

    private static CompoundTag coefficient() {
        CompoundTag tag = new CompoundTag();
        tag.putString("coefficient", "1");
        return tag;
    }

    private static CompoundTag digit(String index, long value) {
        CompoundTag tag = new CompoundTag();
        tag.putLong(index, value);
        return tag;
    }
}
