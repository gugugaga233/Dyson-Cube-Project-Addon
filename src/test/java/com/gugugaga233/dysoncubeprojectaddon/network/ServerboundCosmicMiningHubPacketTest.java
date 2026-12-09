package com.gugugaga233.dysoncubeprojectaddon.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ServerboundCosmicMiningHubPacketTest {
    @Test
    void explicitRuleActionsSelectTheirOwnResourceKind() {
        Map<String, OreProcessingExportSettings.Kind> kinds = Map.of(
                "ae2_mined_item_rule", OreProcessingExportSettings.Kind.MINED_ITEM,
                "ae2_processed_item_rule", OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                "ae2_fluid_rule", OreProcessingExportSettings.Kind.FLUID);

        kinds.forEach((action, kind) -> {
            assertEquals(kind, ServerboundCosmicMiningHubPacket.ruleKindForAction(action));
            assertTrue(ServerboundCosmicMiningHubPacket.isRuleToggleAction(action));
        });
        assertNull(ServerboundCosmicMiningHubPacket.ruleKindForAction("ae2_item_rule"));
        assertFalse(ServerboundCosmicMiningHubPacket.isRuleToggleAction("ae2_item_rule"));
    }

    @Test
    void toggleValueIsStoredAsNamedStateWithoutReusingTheSlotField() {
        ServerboundCosmicMiningHubPacket enabled = new ServerboundCosmicMiningHubPacket(
                42L, "ae2_processed_item_rule", "test:ingot", 1, "64", 5L);
        ServerboundCosmicMiningHubPacket disabled = new ServerboundCosmicMiningHubPacket(
                42L, "ae2_mined_item_rule", "test:ore", 0, "32", 6L);
        ServerboundCosmicMiningHubPacket allFluids = new ServerboundCosmicMiningHubPacket(
                42L, "ae2_all_fluid_rules", "", 1, "128", 7L);

        assertEquals(-1, enabled.slot);
        assertTrue(enabled.hasRuleEnabled);
        assertTrue(enabled.ruleEnabled);
        assertEquals(OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                ServerboundCosmicMiningHubPacket.ruleKindForAction(enabled.action));
        assertEquals(-1, disabled.slot);
        assertTrue(disabled.hasRuleEnabled);
        assertFalse(disabled.ruleEnabled);
        assertEquals(-1, allFluids.slot);
        assertTrue(allFluids.hasRuleEnabled);
        assertTrue(allFluids.ruleEnabled);
    }
}
