package com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetDefinition;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetDefinitionRegistry;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class PlanetaryLightningBufferTest {
    private static final PlanetaryLightningResource HIGH = PlanetaryLightningResource.HIGH_VOLTAGE;
    private static final PlanetaryLightningResource EXTREME = PlanetaryLightningResource.EXTREME_HIGH_VOLTAGE;

    @Test
    void miningProducesBothTiersOnEveryGasGiantAndNeverOnOtherCategories() {
        for (PlanetType type : PlanetType.values()) {
            PlanetaryLightningBuffer buffer = new PlanetaryLightningBuffer();
            BigNumber mined = BigNumber.valueOf(3);
            buffer.produce(PlanetDefinition.builtIn(type), mined, 7);

            long expected = type.category() == PlanetType.Category.GAS_GIANT ? 21 : 0;
            assertAmount(expected, buffer.getStored(HIGH));
            assertAmount(expected, buffer.getStored(EXTREME));
            assertAmount(expected * 2, buffer.getStored());
            assertAmount(3, mined);
        }
    }

    @Test
    void configuredGasCategoryProducesLightningEvenWhenItUsesARockyTemplate() {
        PlanetaryLightningBuffer buffer = new PlanetaryLightningBuffer();
        PlanetDefinition gas = PlanetDefinitionRegistry.parse(
                "custom_gas|Custom Gas|GAS_GIANT|silicate|250|750|125|test:textures/gas.png");
        PlanetDefinition rock = PlanetDefinitionRegistry.parse(
                "custom_rock|Custom Rock|ROCKY|hot_jupiter|250|750|125|test:textures/rock.png");
        buffer.produce(gas, BigNumber.valueOf(3), 7);
        buffer.produce(rock, BigNumber.valueOf(100), 7);
        buffer.produce(gas, BigNumber.valueOf(100), 0);
        buffer.produce(gas, null, 7);
        buffer.produce(gas, BigNumber.valueOf(-1), 7);

        assertAmount(21, buffer.getStored(HIGH));
        assertAmount(21, buffer.getStored(EXTREME));
    }

    @Test
    void legacyUntypedBalanceIsSharedAndCanOnlyBeSpentOnceAcrossTiers() {
        PlanetaryLightningBuffer buffer = legacyBuffer(100);

        assertAmount(100, buffer.getStored());
        assertAmount(100, buffer.getStored(HIGH));
        assertAmount(100, buffer.getStored(EXTREME));
        assertAmount(100, buffer.getLegacyStored());
        assertTrue(buffer.getDedicatedStored(HIGH).isZero());
        assertTrue(buffer.getDedicatedStored(EXTREME).isZero());
        assertAmount(60, buffer.extract(HIGH, BigNumber.valueOf(60), true));
        assertAmount(100, buffer.getStored());
        assertAmount(60, buffer.extract(HIGH, BigNumber.valueOf(60), false));
        assertAmount(40, buffer.getStored(EXTREME));
        assertAmount(40, buffer.extract(EXTREME, BigNumber.valueOf(100), false));
        assertTrue(buffer.getStored(HIGH).isZero());
        assertTrue(buffer.getStored().isZero());
    }

    @Test
    void tierBalancesAndTheUnspentLegacyRemainderSurviveRepeatedSaveLoadsWithoutDuplication() {
        PlanetaryLightningBuffer buffer = legacyBuffer(100);
        buffer.produce(PlanetDefinition.builtIn(PlanetType.HOT_JUPITER), BigNumber.valueOf(7), 2);
        assertAmount(17, buffer.extract(HIGH, BigNumber.valueOf(17), false));

        for (int roundTrip = 0; roundTrip < 3; roundTrip++) {
            CompoundTag saved = new CompoundTag();
            buffer.save(saved);
            assertAmount(97, BigNumber.fromTag(saved.getCompound("gasGiantLightningBuffer")));
            PlanetaryLightningBuffer restored = new PlanetaryLightningBuffer();
            restored.load(saved);
            buffer = restored;

            assertAmount(97, buffer.getStored(HIGH));
            assertAmount(111, buffer.getStored(EXTREME));
            assertAmount(111, buffer.getStored());
            assertAmount(97, buffer.getLegacyStored());
            assertTrue(buffer.getDedicatedStored(HIGH).isZero());
            assertAmount(14, buffer.getDedicatedStored(EXTREME));
        }
    }

    @Test
    void newTierBalancesStayIndependentAndKeepBigNumberPrecisionAcrossReload() {
        PlanetaryLightningBuffer buffer = new PlanetaryLightningBuffer();
        BigNumber mined = BigNumber.scientific("3", "100000");
        BigNumber expected = BigNumber.scientific("21", "100000");
        buffer.produce(PlanetDefinition.builtIn(PlanetType.SUPER_JUPITER), mined, 7);
        BigNumber batch = BigNumber.valueOf(Long.MAX_VALUE);
        assertEquals(0, batch.compareTo(buffer.extract(HIGH, batch, true)));
        assertEquals(0, batch.compareTo(buffer.extract(HIGH, batch, false)));
        assertEquals(0, expected.compareTo(buffer.getStored(EXTREME)));

        CompoundTag saved = new CompoundTag();
        buffer.save(saved);
        PlanetaryLightningBuffer restored = new PlanetaryLightningBuffer();
        restored.load(saved);
        assertEquals(0, expected.deepCopy().subtract(batch).compareTo(restored.getStored(HIGH)));
        assertEquals(0, expected.compareTo(restored.getStored(EXTREME)));
        assertEquals(0, BigNumber.scientific("3", "100000").compareTo(mined));
    }

    @Test
    void rejectedBigNumberOutputRefundsOneTierWithoutNarrowingToLong() {
        PlanetaryLightningBuffer buffer = new PlanetaryLightningBuffer();
        BigNumber balance = BigNumber.scientific("7", "100000000000");
        buffer.produce(PlanetDefinition.builtIn(PlanetType.HOT_JUPITER), balance, 1);
        BigNumber reserved = buffer.extract(HIGH, balance, false);
        assertTrue(buffer.getStored(HIGH).isZero());
        buffer.refund(HIGH, reserved);

        assertEquals(0, balance.compareTo(buffer.getDedicatedStored(HIGH)));
        assertEquals(0, balance.compareTo(buffer.getDedicatedStored(EXTREME)));
        assertEquals(0, BigNumber.scientific("7", "100000000000").compareTo(reserved));
        CompoundTag saved = new CompoundTag();
        buffer.save(saved);
        PlanetaryLightningBuffer restored = new PlanetaryLightningBuffer();
        restored.load(saved);
        assertEquals(0, balance.compareTo(restored.getDedicatedStored(HIGH)));
        assertTrue(restored.getLegacyStored().isZero());
    }

    @Test
    void rejectedOutputRefundsOnlyTheRequestedTierAndPreservesTheTotal() {
        PlanetaryLightningBuffer buffer = legacyBuffer(20);
        assertAmount(15, buffer.extract(HIGH, BigNumber.valueOf(15), false));
        buffer.refund(HIGH, 11);

        assertAmount(16, buffer.getStored());
        assertAmount(16, buffer.getStored(HIGH));
        assertAmount(5, buffer.getStored(EXTREME));
        assertAmount(11, buffer.getDedicatedStored(HIGH));
        assertAmount(5, buffer.getLegacyStored());
        assertTrue(buffer.extract(null, BigNumber.valueOf(10), false).isZero());
        assertTrue(buffer.extract(HIGH, BigNumber.valueOf(-1), false).isZero());
        buffer.refund(HIGH, -1);
        buffer.refund(null, 10);
        assertAmount(16, buffer.getStored());
    }

    private static PlanetaryLightningBuffer legacyBuffer(long amount) {
        CompoundTag legacy = new CompoundTag();
        legacy.put("gasGiantLightningBuffer", BigNumber.valueOf(amount).toTag());
        PlanetaryLightningBuffer buffer = new PlanetaryLightningBuffer();
        buffer.load(legacy);
        return buffer;
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertEquals(0, BigNumber.valueOf(expected).compareTo(actual));
    }
}
