package com.gugugaga233.dysoncubeprojectaddon.overhaul;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;

class StarDefinitionRegistryTest {
    @Test
    void parsesCustomStarAndConvertsToRuntimeData() {
        StarDefinitionRegistry.CustomStar star = StarDefinitionRegistry.parse(
                "test_star|测试恒星|2.5|3.0|6500|9.99e25|true|100|12|example:textures/star/test.png");

        assertEquals("test_star", star.id());
        assertEquals("测试恒星", star.displayName());
        assertEquals(9.99e25, star.basePowerFE());
        assertTrue(star.special());
        assertEquals("测试恒星", star.toStarData().displayName());
    }

    @Test
    void customStarEligibilityUsesConfiguredThreshold() {
        StarDefinitionRegistry.CustomStar star = StarDefinitionRegistry.parse(
                "test_star|Test|1|1|5778|1e20|false|100|12|example:textures/star/test.png");

        assertTrue(!StarDefinitionRegistry.isEligible(star, AbsoluteInteger.parse("11")));
        assertTrue(StarDefinitionRegistry.isEligible(star, AbsoluteInteger.parse("12")));
        assertEquals("test_star", star.toStarData().type());
    }

    @Test
    void customStarEligibilityAcceptsThresholdsBeyondLong() {
        StarDefinitionRegistry.CustomStar star = StarDefinitionRegistry.parse(
                "deep_star|Deep|1|1|5778|1e20|false|100|1e100000|example:textures/star/deep.png");

        var justBelow = sonar.fluxnetworks.api.energy.AbsoluteInteger.parse("1e100000");
        justBelow.decrement();
        assertTrue(!StarDefinitionRegistry.isEligible(star, justBelow));
        assertTrue(StarDefinitionRegistry.isEligible(star,
                sonar.fluxnetworks.api.energy.AbsoluteInteger.parse("1e100000")));
    }

    @Test
    void customStarValidationRejectsNonFiniteAndInvalidWeightValues() {
        assertTrue(DCPConfig.isValidCustomStar(
                "custom_sun|Custom Sun|1|1|5778|3.8e26|false|100|0|example:textures/star/sun.png"));
        assertTrue(!DCPConfig.isValidCustomStar(
                "custom_sun|Custom Sun|NaN|1|5778|3.8e26|false|100|0|example:textures/star/sun.png"));
        assertTrue(!DCPConfig.isValidCustomStar(
                "custom_sun|Custom Sun|1|1|5778|3.8e26|false|0|0|example:textures/star/sun.png"));
        assertTrue(!DCPConfig.isValidCustomStar(
                "custom_sun|Custom Sun|1|1|5778|3.8e26|false|1000001|0|example:textures/star/sun.png"));
        assertTrue(DCPConfig.isValidCustomStar(
                "deep_star|Deep|1|1|5778|3.8e26|false|100|1e100000|example:textures/star/deep.png"));
    }
}
