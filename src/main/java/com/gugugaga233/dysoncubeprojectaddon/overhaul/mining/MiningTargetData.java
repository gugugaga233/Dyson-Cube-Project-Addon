package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.Random;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class MiningTargetData {
    private static final BigDecimal EARTH_MASS_KG = new BigDecimal("5.9722E24");

    private final String planetTypeId;
    private final PlanetType planetType;
    private final PlanetDefinition planetDefinition;
    private final MiningStarTier starTier;
    private final long seed;
    private final BigNumber initialMassMilliKg;
    private BigNumber remainingMassMilliKg;
    private boolean depleted;

    public MiningTargetData(PlanetType planetType, long seed, BigDecimal initialMassKg,
                            BigDecimal remainingMassKg, boolean depleted) {
        this(planetType, MiningStarTier.SINGLE_PLANET, seed,
                fromKg(initialMassKg), fromKg(remainingMassKg), depleted);
    }

    public MiningTargetData(PlanetType planetType, MiningStarTier starTier, long seed,
                            BigDecimal initialMassKg, BigDecimal remainingMassKg, boolean depleted) {
        this(planetType, starTier, seed, fromKg(initialMassKg), fromKg(remainingMassKg), depleted);
    }

    private MiningTargetData(PlanetType planetType, MiningStarTier starTier, long seed,
                             BigNumber initialMassMilliKg, BigNumber remainingMassMilliKg,
                             boolean depleted) {
        this(PlanetDefinitionRegistry.byId(planetType == null ? null : planetType.id()),
                starTier, seed, initialMassMilliKg, remainingMassMilliKg, depleted);
    }

    private MiningTargetData(PlanetDefinition definition, MiningStarTier starTier, long seed,
                             BigNumber initialMassMilliKg, BigNumber remainingMassMilliKg,
                             boolean depleted) {
        this.planetTypeId = definition.id();
        this.planetType = definition.baseType();
        this.planetDefinition = definition;
        this.starTier = starTier == null ? MiningStarTier.SINGLE_PLANET : starTier;
        this.seed = seed;
        this.initialMassMilliKg = nonNegative(initialMassMilliKg);
        this.remainingMassMilliKg = nonNegative(remainingMassMilliKg);
        this.depleted = depleted || this.remainingMassMilliKg.signum() == 0;
    }

    public static MiningTargetData create(long seed) {
        return create(seed, MiningStarTier.SINGLE_PLANET);
    }

    public static MiningTargetData create(long seed, MiningStarTier starTier) {
        Random random = new Random(seed);
        PlanetDefinition definition = PlanetDefinitionRegistry.random(random);
        MiningStarTier selectedTier = starTier == null ? MiningStarTier.SINGLE_PLANET : starTier;
        BigDecimal mass = rollMassKg(definition, selectedTier, random);
        return new MiningTargetData(definition, selectedTier, seed, fromKg(mass), fromKg(mass), false);
    }

    public static MiningTargetData create(PlanetDefinition definition, long seed, MiningStarTier starTier) {
        if (definition == null) throw new IllegalArgumentException("planet definition is required");
        MiningStarTier selectedTier = starTier == null ? MiningStarTier.SINGLE_PLANET : starTier;
        BigDecimal mass = rollMassKg(definition, selectedTier, new Random(seed));
        return new MiningTargetData(definition, selectedTier, seed, fromKg(mass), fromKg(mass), false);
    }

    public static MiningTargetData createWithEarthMass(long seed, MiningStarTier starTier,
                                                        BigDecimal earthMass) {
        MiningStarTier selectedTier = starTier == null ? MiningStarTier.SINGLE_PLANET : starTier;
        if (selectedTier != MiningStarTier.STAR_END || earthMass == null) {
            throw new IllegalArgumentException("Custom mass is only available for Star End");
        }
        Random random = new Random(seed);
        PlanetDefinition definition = PlanetDefinitionRegistry.random(random);
        BigDecimal mass = earthMass.multiply(EARTH_MASS_KG).stripTrailingZeros();
        return new MiningTargetData(definition, selectedTier, seed, fromKg(mass), fromKg(mass), false);
    }

    private static BigDecimal rollMassKg(PlanetDefinition definition, MiningStarTier tier, Random random) {
        boolean customMassRange = definition.minMilliEarthMass() != definition.baseType().minimumMilliEarthMass()
                || definition.maxMilliEarthMass() != definition.baseType().maximumMilliEarthMass();
        return customMassRange && tier == MiningStarTier.SINGLE_PLANET
                ? definition.rollMassKg(random) : tier.rollMassKg(random);
    }

    public PlanetType planetType() {
        return planetType;
    }

    public String planetTypeId() {
        return planetTypeId;
    }

    public PlanetDefinition definition() {
        return planetDefinition;
    }

    public MiningStarTier starTier() {
        return starTier;
    }

    public long seed() {
        return seed;
    }

    public BigNumber initialMass() {
        return initialMassMilliKg.deepCopy();
    }

    public BigDecimal initialMassKg() {
        return toKgBigDecimal(initialMassMilliKg);
    }

    public BigNumber remainingMass() {
        return remainingMassMilliKg.deepCopy();
    }

    public BigDecimal remainingMassKg() {
        return toKgBigDecimal(remainingMassMilliKg);
    }

    public String initialMassKgDisplay() {
        return displayKg(initialMassMilliKg);
    }

    public String remainingMassKgDisplay() {
        return displayKg(remainingMassMilliKg);
    }

    public boolean depleted() {
        return depleted;
    }

    public boolean hasMiningStarted() {
        return depleted || remainingMassMilliKg.compareTo(initialMassMilliKg) < 0;
    }

    public BigNumber consumeMass(BigNumber requestedMilliKg) {
        if (depleted || requestedMilliKg == null || requestedMilliKg.signum() <= 0) {
            return new BigNumber(0);
        }
        BigNumber consumed = requestedMilliKg.deepCopy();
        remainingMassMilliKg.subtract(consumed);
        if (remainingMassMilliKg.signum() <= 0) {
            remainingMassMilliKg = new BigNumber(0);
            depleted = true;
        }
        return consumed;
    }

    public BigDecimal discardRemainingMass() {
        return toKgBigDecimal(discardRemainingMassExact());
    }

    public BigNumber discardRemainingMassExact() {
        if (depleted) return new BigNumber(0);
        BigNumber discarded = remainingMassMilliKg.deepCopy();
        remainingMassMilliKg = new BigNumber(0);
        depleted = true;
        return discarded;
    }

    public BigDecimal consumeMass(BigDecimal requestedKg) {
        return toKgBigDecimal(consumeMass(fromKg(requestedKg)));
    }

    public String percentRemaining() {
        if (initialMassMilliKg.signum() == 0 || remainingMassMilliKg.signum() == 0) {
            return "0.0000";
        }
        if (remainingMassMilliKg.compareTo(initialMassMilliKg) >= 0) return "100.0000";

        BigInteger remainingExponent = remainingMassMilliKg.toBigIntegerExponent();
        BigInteger initialExponent = initialMassMilliKg.toBigIntegerExponent();
        BigInteger difference = remainingExponent.subtract(initialExponent);
        if (difference.compareTo(BigInteger.valueOf(-18L)) < 0) return "0.0000";

        try {
            int exponent = difference.intValueExact();
            BigDecimal remaining = remainingMassMilliKg.getCoefficient()
                    .scaleByPowerOfTen(exponent);
            BigDecimal initial = initialMassMilliKg.getCoefficient();
            return remaining.multiply(BigDecimal.valueOf(100L))
                    .divide(initial, 4, RoundingMode.HALF_UP)
                    .toPlainString();
        } catch (ArithmeticException ignored) {
            return "0.0000";
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("planetType", planetTypeId);
        tag.putString("planetBaseType", planetType.id());
        CompoundTag definition = new CompoundTag();
        definition.putString("id", planetDefinition.id());
        definition.putString("displayName", planetDefinition.displayName());
        definition.putString("baseType", planetDefinition.baseType().id());
        definition.putString("category", planetDefinition.category().name());
        definition.putInt("minimumMass", planetDefinition.minMilliEarthMass());
        definition.putInt("maximumMass", planetDefinition.maxMilliEarthMass());
        definition.putInt("abundance", planetDefinition.abundanceBasisPoints());
        definition.putString("texture", planetDefinition.texture().toString());
        tag.put("planetDefinition", definition);
        tag.putInt("starTierLevel", starTier.level());
        tag.putLong("seed", seed);
        tag.put("initialMassMilliKgBigNumber", initialMassMilliKg.toTag());
        tag.put("remainingMassMilliKgBigNumber", remainingMassMilliKg.toTag());
        tag.putBoolean("depleted", depleted);
        return tag;
    }

    public static MiningTargetData load(CompoundTag tag) {
        try {
            MiningStarTier tier = tag.contains("starTierLevel")
                    ? MiningStarTier.byLevel(tag.getInt("starTierLevel"))
                    : MiningStarTier.SINGLE_PLANET;
            PlanetDefinition definition = loadDefinition(tag);
            if (tag.contains("initialMassMilliKgBigNumber", Tag.TAG_COMPOUND)
                    && tag.contains("remainingMassMilliKgBigNumber", Tag.TAG_COMPOUND)) {
                return new MiningTargetData(definition, tier,
                        tag.getLong("seed"),
                        nonNegative(BigNumber.fromTag(tag.getCompound("initialMassMilliKgBigNumber"))),
                        nonNegative(BigNumber.fromTag(tag.getCompound("remainingMassMilliKgBigNumber"))),
                        tag.getBoolean("depleted"));
            }

            BigDecimal initial = loadLegacyDecimal(tag, "initialMassKgExact", "initialMassKg");
            BigDecimal remaining = loadLegacyDecimal(tag, "remainingMassKgExact", "remainingMassKg");
            return new MiningTargetData(definition, tier,
                    tag.getLong("seed"), fromKg(initial), fromKg(remaining), tag.getBoolean("depleted"));
        } catch (RuntimeException ignored) {
            return create(tag.getLong("seed"));
        }
    }

    private static PlanetDefinition loadDefinition(CompoundTag tag) {
        if (tag.contains("planetDefinition", Tag.TAG_COMPOUND)) {
            CompoundTag saved = tag.getCompound("planetDefinition");
            ResourceLocation texture = ResourceLocation.tryParse(saved.getString("texture"));
            if (texture != null) {
                try {
                    return new PlanetDefinition(saved.getString("id"), saved.getString("displayName"),
                            PlanetType.byId(saved.getString("baseType")),
                            PlanetType.Category.valueOf(saved.getString("category")),
                            saved.getInt("minimumMass"), saved.getInt("maximumMass"),
                            saved.getInt("abundance"), texture);
                } catch (RuntimeException ignored) {
                }
            }
        }
        String savedBase = tag.getString("planetBaseType");
        PlanetType baseType = savedBase.isEmpty()
                ? PlanetType.byId(tag.getString("planetType")) : PlanetType.byId(savedBase);
        return PlanetDefinition.builtIn(baseType);
    }

    private static BigDecimal loadLegacyDecimal(CompoundTag root, String exactKey, String legacyKey) {
        if (root.contains(exactKey, Tag.TAG_COMPOUND)) {
            CompoundTag tag = root.getCompound(exactKey);
            byte[] unscaled = tag.getByteArray("unscaled");
            if (unscaled.length == 0) return BigDecimal.ZERO;
            return new BigDecimal(new BigInteger(unscaled), tag.getInt("scale"));
        }
        return new BigDecimal(root.getString(legacyKey));
    }

    private static BigNumber fromKg(BigDecimal value) {
        if (value == null || value.signum() <= 0) return new BigNumber(0);
        return new BigNumber(value.scaleByPowerOfTen(3));
    }

    private static BigNumber nonNegative(BigNumber value) {
        return value == null || value.signum() <= 0 ? new BigNumber(0) : value.deepCopy();
    }

    private static BigDecimal toKgBigDecimal(BigNumber milliKg) {
        if (milliKg == null || milliKg.signum() <= 0) return BigDecimal.ZERO;
        BigInteger exponent = milliKg.toBigIntegerExponent();
        try {
            return milliKg.getCoefficient().scaleByPowerOfTen(exponent.intValueExact() - 3);
        } catch (ArithmeticException exception) {
            throw new ArithmeticException("mass is too large for BigDecimal compatibility view");
        }
    }

    private static String displayKg(BigNumber milliKg) {
        BigNumber kilograms = milliKg.deepCopy().divideSmallInteger(1000L);
        return kilograms.toScientificString().replaceFirst(" FE$", "");
    }
}
