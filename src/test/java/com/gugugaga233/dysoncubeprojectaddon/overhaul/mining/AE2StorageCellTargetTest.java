package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class AE2StorageCellTargetTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final AE2StorageCellTarget TARGET = new AE2StorageCellTarget("minecraft:overworld",
            BlockPos.asLong(12, 64, -4), 3, "minecraft:stone", UUID.randomUUID().toString());

    @Test
    void locatorRoundTripsAndRejectsMalformedOrUnboundedTargets() {
        assertEquals(TARGET, AE2StorageCellTarget.decode(TARGET.encode()));
        for (String invalid : new String[]{"", "wrong", "minecraft:overworld@0@-1@minecraft:stone@",
                "minecraft:overworld@0@4096@minecraft:stone@", "minecraft:overworld@0@1@minecraft:stone@bad"}) {
            assertNull(AE2StorageCellTarget.decode(invalid));
        }
    }

    @Test
    void eachSourceAndResourceKeepsItsCellAcrossRuleEditsAndReloads() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, true, "100");
        settings.setCellTarget(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, TARGET);
        settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, false, "200");
        settings.recordTransferred(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 25);
        OreProcessingExportSettings restored = new OreProcessingExportSettings();
        restored.load(settings.save());

        assertEquals(TARGET, restored.cellTarget(IRON, OreProcessingExportSettings.Kind.MINED_ITEM));
        assertNull(restored.cellTarget(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM));
        assertNull(restored.cellTarget(IRON, OreProcessingExportSettings.Kind.FLUID));
        assertEquals(settings.encodeRules(OreProcessingExportSettings.Kind.MINED_ITEM),
                restored.encodeRules(OreProcessingExportSettings.Kind.MINED_ITEM));
        restored.reset(IRON, OreProcessingExportSettings.Kind.MINED_ITEM);
        assertEquals(TARGET, restored.cellTarget(IRON, OreProcessingExportSettings.Kind.MINED_ITEM));
        restored.setCellTarget(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, null);
        assertNull(restored.cellTarget(IRON, OreProcessingExportSettings.Kind.MINED_ITEM));
    }

    @Test
    void wholeHugeTransferCountersRemainCompactAndRespectFiniteQuotaAfterReload() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, true, "");
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        assertEquals(0, huge.compareTo(settings.quoteExact(IRON,
                OreProcessingExportSettings.Kind.MINED_ITEM, huge)));
        settings.recordTransferredExact(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, huge);
        OreProcessingExportSettings restored = new OreProcessingExportSettings();
        restored.load(settings.save());
        assertEquals(settings.encodeRules(OreProcessingExportSettings.Kind.MINED_ITEM),
                restored.encodeRules(OreProcessingExportSettings.Kind.MINED_ITEM));
        assertTrue(restored.encodeRules(OreProcessingExportSettings.Kind.MINED_ITEM).length() < 512);
        restored.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, true, "1e100");
        assertTrue(restored.quoteExact(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, huge).isZero());
        restored.reset(IRON, OreProcessingExportSettings.Kind.MINED_ITEM);
        assertEquals(0, BigNumber.scientific("1", "100").compareTo(restored.quoteExact(IRON,
                OreProcessingExportSettings.Kind.MINED_ITEM, huge)));
    }

    @Test
    void damagedSelectedTargetOrExactCounterCannotEnableUnrestrictedOutputAfterReload() {
        for (int damage = 0; damage < 5; damage++) {
            var settings = new OreProcessingExportSettings();
            settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, true, "100");
            settings.setCellTarget(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, TARGET);
            CompoundTag saved = settings.save();
            CompoundTag rule = saved.getList("minedItemRules", Tag.TAG_COMPOUND).getCompound(0);
            switch (damage) {
                case 0 -> rule.putString("cellTarget", "invalid");
                case 1 -> rule.put("transferredExact", BigNumber.valueOf(-1L).toTag());
                case 2 -> rule.put("transferredExact", new CompoundTag());
                case 3 -> rule.putString("transferredExact", "invalid");
                case 4 -> rule.putInt("cellTarget", 2);
                default -> throw new AssertionError(damage);
            }
            var restored = new OreProcessingExportSettings();
            restored.load(saved);
            assertEquals(0, restored.quote(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 100L));
            assertTrue(restored.quoteExact(IRON, OreProcessingExportSettings.Kind.MINED_ITEM,
                    BigNumber.valueOf(100L)).isZero());
        }
    }
}
