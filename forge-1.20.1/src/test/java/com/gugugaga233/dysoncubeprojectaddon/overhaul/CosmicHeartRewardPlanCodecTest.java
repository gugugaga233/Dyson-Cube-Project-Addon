package com.gugugaga233.dysoncubeprojectaddon.overhaul;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.AbsoluteInteger;

class CosmicHeartRewardPlanCodecTest {
    @Test
    void exactTokenCopiesTheWholeBatchWithoutDecimalExpansion() {
        AbsoluteInteger exact = FluxMath8.fromBigInteger(BigInteger.TEN.pow(10_000));

        AbsoluteInteger[] parsed = CosmicHeartRewardPlanCodec.parse("0;*;0", 3, exact);

        assertNotNull(parsed);
        assertEquals(0, parsed[1].compareTo(exact));
        assertEquals(0, parsed[0].compareTo(new AbsoluteInteger()));
        assertEquals(0, parsed[2].compareTo(new AbsoluteInteger()));
    }

    @Test
    void exactTokenMustBeUniqueAndExclusive() {
        AbsoluteInteger exact = AbsoluteInteger.parse("100");

        assertNull(CosmicHeartRewardPlanCodec.parse("*;*;0", 3, exact));
        assertNull(CosmicHeartRewardPlanCodec.parse("1;*;0", 3, exact));
        assertNull(CosmicHeartRewardPlanCodec.parse("0;*;1", 3, exact));
    }

    @Test
    void regularPlansStillSupportScientificNotation() {
        AbsoluteInteger[] parsed = CosmicHeartRewardPlanCodec.parse(
                "1E3;2;0", 3, AbsoluteInteger.parse("50"));

        assertNotNull(parsed);
        assertEquals(BigInteger.valueOf(1_000L), FluxMath8.toBigInteger(parsed[0]));
        assertEquals(BigInteger.valueOf(2L), FluxMath8.toBigInteger(parsed[1]));
    }
}
