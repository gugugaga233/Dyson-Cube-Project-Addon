package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

public final class OreProcessingSmeltSettings {
    public static final int MAX_AMOUNT_LENGTH = 256;
    private static final int MAX_RULES = 1024;
    private static final int MAX_COUNTER_DIGITS = 16_384;
    private static final BigInteger MAX_COUNTER = BigInteger.TEN.pow(MAX_COUNTER_DIGITS).subtract(BigInteger.ONE);
    private static final BigNumber COUNTER_BOUND = BigNumber.scientific("1", Integer.toString(MAX_COUNTER_DIGITS));
    private final Map<ResourceLocation, Rule> rules = new LinkedHashMap<>();

    public boolean configure(Collection<ResourceLocation> ids, Mode mode, String text) {
        if (ids.isEmpty() || mode == null || text == null || text.length() > MAX_AMOUNT_LENGTH) return false;
        BigInteger limit = mode == Mode.LIMITED ? parseAmount(text) : null;
        if (mode == Mode.LIMITED && limit == null) return false;
        Set<ResourceLocation> unique = Set.copyOf(ids);
        if (rules.size() + unique.stream().filter(id -> !rules.containsKey(id)).count() > MAX_RULES) return false;
        for (ResourceLocation id : unique) {
            Rule previous = rules.get(id);
            rules.put(id, new Rule(mode, limit, limit == null ? "" : text,
                    previous == null ? BigInteger.ZERO : previous.processed()));
        }
        return true;
    }

    private static BigInteger parseAmount(String text) {
        if (!text.matches("[0-9]+(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?")) return null;
        try {
            BigDecimal amount = new BigDecimal(text).stripTrailingZeros();
            if (amount.scale() > 0 || (long) amount.precision() - amount.scale() > MAX_COUNTER_DIGITS) return null;
            return amount.toBigIntegerExact();
        } catch (ArithmeticException | NumberFormatException invalid) {
            return null;
        }
    }

    public Set<ResourceLocation> configuredItems() {
        return Set.copyOf(rules.keySet());
    }

    public BigNumber quote(ResourceLocation id, BigNumber available) {
        Rule rule = rules.get(id);
        if (rule == null || rule.mode() == Mode.OFF) return BigNumber.valueOf(0L);
        if (rule.mode() == Mode.ALL) return available.deepCopy();
        BigInteger remaining = rule.limit().subtract(rule.processed());
        if (remaining.signum() <= 0) return BigNumber.valueOf(0L);
        BigNumber limit = BigNumber.valueOf(remaining);
        if (counterAmount(limit).compareTo(remaining) > 0) {
            limit = BigNumber.scientific("1", Integer.toString(remaining.toString().length() - 1));
        }
        return available.quote(limit);
    }

    public void recordProcessed(ResourceLocation id, BigNumber amount) {
        Rule rule = rules.get(id);
        if (rule != null && amount.signum() > 0 && !rule.processed().equals(MAX_COUNTER)) {
            rules.put(id, new Rule(rule.mode(), rule.limit(), rule.limitText(),
                    rule.processed().add(counterAmount(amount)).min(MAX_COUNTER)));
        }
    }

    public boolean reset(ResourceLocation id) {
        Rule current = rules.get(id);
        if (current == null) return false;
        rules.put(id, new Rule(current.mode(), current.limit(), current.limitText(), BigInteger.ZERO));
        return true;
    }

    private static BigInteger counterAmount(BigNumber amount) {
        if (amount.compareTo(COUNTER_BOUND) >= 0) return MAX_COUNTER;
        if (amount.compareTo(BigNumber.valueOf(1L)) < 0) return BigInteger.ZERO;
        return amount.getCoefficient().scaleByPowerOfTen(amount.toBigIntegerExponent().intValueExact()).toBigInteger();
    }

    public String describe(ResourceLocation id) {
        Rule rule = rules.get(id);
        if (rule == null) return Mode.OFF.name() + ",,0";
        String processed = rule.processed().toString();
        if (processed.length() > 32) processed = processed.substring(0, 1) + "e" + (processed.length() - 1);
        return rule.mode().name() + "," + rule.limitText() + "," + processed;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag entries = new ListTag();
        rules.forEach((id, rule) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("id", id.toString());
            entry.putString("mode", rule.mode().name());
            entry.putString("limit", rule.limitText());
            entry.putString("processed", rule.processed().toString());
            entries.add(entry);
        });
        tag.put("rules", entries);
        return tag;
    }

    public void load(CompoundTag tag) {
        rules.clear();
        ListTag entries = tag.getList("rules", Tag.TAG_COMPOUND);
        for (int index = 0; index < Math.min(entries.size(), MAX_RULES); index++) {
            CompoundTag entry = entries.getCompound(index);
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("id"));
            String text = entry.getString("limit");
            String processed = entry.getString("processed");
            if (id == null || processed.length() > MAX_COUNTER_DIGITS || !processed.matches("[0-9]+")) continue;
            try {
                Mode mode = Mode.valueOf(entry.getString("mode"));
                if (!configure(Set.of(id), mode, text)) continue;
                Rule rule = rules.get(id);
                rules.put(id, new Rule(mode, rule.limit(), rule.limitText(), new BigInteger(processed)));
            } catch (IllegalArgumentException invalid) {
                continue;
            }
        }
    }

    public enum Mode { OFF, ALL, LIMITED }

    private record Rule(Mode mode, BigInteger limit, String limitText, BigInteger processed) {
    }
}
