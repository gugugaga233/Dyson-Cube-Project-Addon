package com.gugugaga233.dysoncubeprojectaddon.mixin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ServerCreativeCellSafetyMixinTest {
    @Test
    void doesNotDeclareAnUnmappedPlayerField() {
        assertThrows(NoSuchFieldException.class,
                () -> ServerCreativeCellSafetyMixin.class.getDeclaredField("player"));
    }

    @Test
    void remapsTheCreativePacketHandlerAndItsItemRead() throws Exception {
        String mixin = ServerCreativeCellSafetyMixin.class.getName().replace('.', '/');
        String packet = "Lnet/minecraft/network/protocol/game/ServerboundSetCreativeModeSlotPacket;";
        String itemStack = "Lnet/minecraft/world/item/ItemStack;";
        try (var stream = ServerCreativeCellSafetyMixin.class.getResourceAsStream("/dysoncubeproject_addon.refmap.json")) {
            assertNotNull(stream);
            JsonObject refmap = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            for (JsonObject mappings : new JsonObject[]{refmap.getAsJsonObject("mappings"),
                    refmap.getAsJsonObject("data").getAsJsonObject("searge")}) {
                JsonObject entries = mappings.getAsJsonObject(mixin);
                assertEquals("Lnet/minecraft/server/network/ServerGamePacketListenerImpl;m_5964_(" + packet + ")V",
                        entries.get("handleSetCreativeModeSlot").getAsString());
                assertEquals(packet + "m_134564_()" + itemStack,
                        entries.get(packet + "getItem()" + itemStack).getAsString());
            }
        }
    }
}
