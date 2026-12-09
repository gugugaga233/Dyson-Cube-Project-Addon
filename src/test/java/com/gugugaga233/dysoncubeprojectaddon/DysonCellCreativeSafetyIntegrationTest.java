package com.gugugaga233.dysoncubeprojectaddon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import com.gugugaga233.dysoncubeprojectaddon.testsupport.TestRuntimeRegistrationContext;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2Integration;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

@Isolated("Exercises registered Minecraft item and component packet codecs")
class DysonCellCreativeSafetyIntegrationTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TestRuntimeRegistrationContext.ensureInitializedFor(DysonCellCreativeSafetyIntegrationTest.class);
    }

    @Test
    void oversizedNetworkPayloadCannotReplaceOrClearAuthoritativeCell() {
        ItemStack serverCell = cell(40_000);
        CompoundTag authoritativeContents = contents(serverCell).copy();
        ItemStack incoming = networkRoundTrip(serverCell);

        assertTrue(contents(incoming).getBoolean("networkSummary"));
        assertFalse(contents(incoming).contains("entries"));
        assertTrue(DysonCellCreativeSafety.blocksUpdate(serverCell, incoming));
        assertEquals(authoritativeContents, contents(serverCell));

        assertTrue(DysonCellCreativeSafety.blocksUpdate(serverCell, networkRoundTrip(ItemStack.EMPTY)));
        assertEquals(authoritativeContents, contents(serverCell));
    }

    @Test
    void boundedNetworkPayloadKeepsFullContentsAndRemainsAllowed() {
        ItemStack serverCell = cell(0);
        ItemStack incoming = networkRoundTrip(serverCell);

        assertEquals(contents(serverCell), contents(incoming));
        assertFalse(DysonCellCreativeSafety.blocksUpdate(serverCell, incoming));
    }

    private static ItemStack cell(int opaquePayloadBytes) {
        CompoundTag entry = new CompoundTag();
        entry.putString("id", "minecraft:iron_ingot");
        entry.putString("amount", "1E542");
        ListTag entries = new ListTag();
        entries.add(entry);
        CompoundTag contents = new CompoundTag();
        contents.put("entries", entries);
        contents.putInt("typeCount", 1);
        contents.putString("totalDisplay", "1E542");
        if (opaquePayloadBytes > 0) contents.putByteArray("opaque", new byte[opaquePayloadBytes]);
        ItemStack stack = new ItemStack(AE2Integration.DYSON_STORAGE_CELL.get());
        stack.set(DCPAttachments.DYSON_AE_CELL_CONTENTS, contents);
        return stack;
    }

    private static CompoundTag contents(ItemStack stack) {
        return stack.get(DCPAttachments.DYSON_AE_CELL_CONTENTS);
    }

    private static ItemStack networkRoundTrip(ItemStack stack) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(
                Unpooled.buffer(), RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY),
                ConnectionType.NEOFORGE);
        try {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, stack);
            return ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer);
        } finally {
            buffer.release();
        }
    }
}
