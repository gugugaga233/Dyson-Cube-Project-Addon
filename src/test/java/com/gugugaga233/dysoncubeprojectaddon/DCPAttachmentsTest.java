package com.gugugaga233.dysoncubeprojectaddon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import io.netty.buffer.Unpooled;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

class DCPAttachmentsTest {

    @Test
    void compressionLevelAtNetworkLimitIsAccepted() {
        BigInteger level = BigInteger.ONE.shiftLeft(4096 * 8 - 2);

        assertEquals(4096, CompressionLevelEncoding.encode(level).length);
    }

    @Test
    void oversizedCompressionLevelIsRejectedBeforeEncoding() {
        BigInteger level = BigInteger.ONE.shiftLeft(4096 * 8);

        assertThrows(IllegalArgumentException.class, () -> CompressionLevelEncoding.encode(level));
    }

    @Test
    void nonPositiveCompressionLevelIsRejectedBeforeEncoding() {
        assertThrows(IllegalArgumentException.class, () -> CompressionLevelEncoding.encode(BigInteger.ZERO));
    }

    @Test
    void dysonCellNetworkViewDropsOversizedExactContents() {
        CompoundTag contents = new CompoundTag();
        ListTag entries = new ListTag();
        CompoundTag entry = new CompoundTag();
        entry.putByteArray("oversizedTestData", new byte[2_100_000]);
        entries.add(entry);
        contents.put("entries", entries);
        contents.putInt("typeCount", 256);
        contents.putString("totalDisplay", "1E100000");

        CompoundTag network = DCPAttachments.networkCellContents(contents);

        assertFalse(network.contains("entries"));
        assertEquals(256, network.getInt("typeCount"));
        assertEquals("1E100000", network.getString("totalDisplay"));
        assertTrue(network.getBoolean("networkSummary"));
    }

    @Test
    void boundedCellNetworkViewPreservesEntries() {
        CompoundTag contents = new CompoundTag();
        CompoundTag entry = new CompoundTag();
        entry.putString("id", "minecraft:iron_ingot");
        entry.putString("amount", "162");
        ListTag entries = new ListTag();
        entries.add(entry);
        contents.put("entries", entries);
        contents.putInt("typeCount", 1);
        contents.putString("totalDisplay", "162");

        CompoundTag network = DCPAttachments.networkCellContents(contents);

        assertEquals(contents, network);
        assertFalse(network.getBoolean("networkSummary"));
        assertEquals(1, network.getList("entries", Tag.TAG_COMPOUND).size());
    }

    @Test
    void boundedCellNetworkRoundTripPreservesActualEntriesAndPersistence() {
        CompoundTag contents = new CompoundTag();
        ListTag entries = new ListTag();
        for (int index = 0; index < 130; index++) {
            CompoundTag entry = new CompoundTag();
            entry.putString("id", "test:resource_" + index);
            CompoundTag amount = new CompoundTag();
            amount.putString("coefficient", "1.234567890123456789");
            amount.putString("exponent", "100000000000");
            entry.put("amount", amount);
            entries.add(entry);
        }
        contents.put("entries", entries);
        contents.putInt("typeCount", entries.size());
        contents.putString("totalDisplay", "1E(1E11)");
        contents.putString("batchIdentity", "05f642c7-c84b-4474-bcb1-dd6694881f07");
        contents.putLong("revision", 123L);

        CompoundTag received = roundTrip(contents);
        CompoundTag persisted = DCPAttachments.DYSON_CELL_CONTENTS_CODEC.parse(NbtOps.INSTANCE,
                DCPAttachments.DYSON_CELL_CONTENTS_CODEC.encodeStart(NbtOps.INSTANCE, received)
                        .getOrThrow()).getOrThrow();

        assertEquals(contents, persisted);
        assertEquals(130, persisted.getList("entries", Tag.TAG_COMPOUND).size());
        assertFalse(persisted.getBoolean("networkSummary"));
    }

    @Test
    void persistenceDecodePreservesMalformedAndUnknownRowsForSafeInventoryInspection() {
        CompoundTag contents = new CompoundTag();
        CompoundTag malformedAmount = new CompoundTag();
        malformedAmount.putInt("compactAbsoluteIntegerVersion", 1);
        malformedAmount.putInt("highestPosition", 0);
        malformedAmount.putByteArray("digits", new byte[0]);
        CompoundTag malformed = new CompoundTag();
        malformed.putString("id", "minecraft:iron_ingot");
        malformed.put("amount", malformedAmount);
        CompoundTag unknown = new CompoundTag();
        unknown.putString("id", "future:resource");
        CompoundTag futureAmount = new CompoundTag();
        futureAmount.putString("future-format", "opaque data");
        unknown.put("amount", futureAmount);
        ListTag entries = new ListTag();
        entries.add(malformed);
        entries.add(unknown);
        contents.put("entries", entries);

        CompoundTag decoded = DCPAttachments.DYSON_CELL_CONTENTS_CODEC.parse(NbtOps.INSTANCE,
                contents.copy()).getOrThrow();

        assertEquals(contents, decoded);
        assertEquals(entries, decoded.getList("entries", Tag.TAG_COMPOUND));
    }

    @Test
    void payloadBudgetIsCheckedBeforeEncodingAndDoesNotMutateTheOriginal() throws IOException {
        CompoundTag contents = new CompoundTag();
        contents.putByteArray("payload", new byte[0]);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.writeUnnamedTag(contents, new DataOutputStream(bytes));
        contents.putByteArray("payload", new byte[DCPAttachments.MAX_CELL_NETWORK_BYTES - bytes.size()]);
        assertFalse(DCPAttachments.requiresCellNetworkSummary(contents));
        assertEquals(contents, roundTrip(contents));

        contents.putByteArray("payload", new byte[DCPAttachments.MAX_CELL_NETWORK_BYTES - bytes.size() + 1]);
        CompoundTag before = contents.copy();
        CompoundTag received = roundTrip(contents);
        assertTrue(received.getBoolean("networkSummary"));
        assertFalse(received.contains("payload"));
        assertEquals(before, contents);
    }

    @Test
    void unicodeAndLegacySummariesCannotBypassThePayloadBudget() {
        CompoundTag unicode = new CompoundTag();
        unicode.putString("payload", "矿".repeat(30_000));
        assertTrue(DCPAttachments.requiresCellNetworkSummary(unicode));
        assertTrue(roundTrip(unicode).getBoolean("networkSummary"));

        CompoundTag summary = new CompoundTag();
        summary.putBoolean("networkSummary", true);
        summary.putInt("typeCount", 130);
        summary.putString("totalDisplay", "1E542");
        assertEquals(summary, roundTrip(summary));
    }

    @Test
    void retainedSummaryFieldsStayWithinTheFinalNetworkBudget() throws IOException {
        for (String display : new String[] {"1".repeat(40_000), "矿".repeat(40_000)}) {
            for (boolean existingSummary : new boolean[] {false, true}) {
                CompoundTag contents = new CompoundTag();
                contents.putBoolean("networkSummary", existingSummary);
                contents.putInt("typeCount", 130);
                contents.putString("totalDisplay", display);
                CompoundTag original = contents.copy();

                CompoundTag received = roundTrip(contents);

                assertTrue(received.getBoolean("networkSummary"));
                assertEquals(130, received.getInt("typeCount"));
                assertEquals("?", received.getString("totalDisplay"));
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                NbtIo.writeUnnamedTag(received, new DataOutputStream(bytes));
                assertTrue(bytes.size() <= DCPAttachments.MAX_CELL_NETWORK_BYTES);
                assertEquals(original, contents);
            }
        }
    }

    private static CompoundTag roundTrip(CompoundTag contents) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            DCPAttachments.DYSON_CELL_STREAM_CODEC.encode(buffer, contents);
            return DCPAttachments.DYSON_CELL_STREAM_CODEC.decode(buffer);
        } finally {
            buffer.release();
        }
    }
}

