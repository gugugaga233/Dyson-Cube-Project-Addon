package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class OreProcessingSmeltSettings {
    private static final int MAX_RULES = 1024;
    private static final int MAX_COUNTER_DIGITS = OreProcessingExportSettings.MAX_COUNTER_DIGITS;
    private static final BigInteger MAX_COUNTER = BigInteger.TEN.pow(MAX_COUNTER_DIGITS).subtract(BigInteger.ONE);
    private final Map<ResourceLocation, Rule> rules = new LinkedHashMap<>();

    public Rule rule(ResourceLocation id) {
        return rules.getOrDefault(id, Rule.disabled());
    }

    public Set<ResourceLocation> configuredItems() {
        return Collections.unmodifiableSet(rules.keySet());
    }

    public boolean configure(ResourceLocation id, Mode mode, String amount) {
        if (id == null || mode == null || amount == null
                || amount.length() > OreProcessingExportSettings.MAX_AMOUNT_DIGITS
                || !rules.containsKey(id) && rules.size() >= MAX_RULES) return false;
        BigInteger limit = amount.isEmpty() ? null : OreProcessingExportSettings.parseIntegerAmount(amount);
        if (!amount.isEmpty() && limit == null) return false;
        Rule current = rules.get(id);
        rules.put(id, new Rule(mode, limit,
                canonicalAmount(amount, limit), current == null ? BigInteger.ZERO : current.processed));
        return true;
    }

    public boolean configureAll(Collection<ResourceLocation> inputs, Mode mode, String amount) {
        if (inputs == null || inputs.isEmpty() || mode == null || amount == null
                || amount.length() > OreProcessingExportSettings.MAX_AMOUNT_DIGITS
                || mode == Mode.LIMITED && amount.isEmpty()) return false;
        BigInteger limit = amount.isEmpty() ? null : OreProcessingExportSettings.parseIntegerAmount(amount);
        if (!amount.isEmpty() && limit == null) return false;
        Set<ResourceLocation> targets = new LinkedHashSet<>(inputs);
        if (targets.contains(null)) return false;
        Set<ResourceLocation> combined = new LinkedHashSet<>(rules.keySet());
        combined.addAll(targets);
        if (combined.size() > MAX_RULES) return false;
        String limitText = canonicalAmount(amount, limit);
        for (ResourceLocation id : targets) {
            Rule current = rules.get(id);
            rules.put(id, new Rule(mode, limit, limitText,
                    current == null ? BigInteger.ZERO : current.processed));
        }
        return true;
    }

    public int configureMatching(Collection<ResourceLocation> inputs, String itemTag, Mode mode, String amount) {
        if (inputs == null || itemTag == null || itemTag.length() > 256) return 0;
        String tagText = itemTag.trim();
        TagKey<Item> tag = null;
        if (!tagText.isEmpty()) {
            ResourceLocation tagId = ResourceLocation.tryParse(
                    tagText.startsWith("#") ? tagText.substring(1) : tagText);
            if (tagId == null) return 0;
            tag = TagKey.create(Registries.ITEM, tagId);
            if (BuiltInRegistries.ITEM.getTag(tag).isEmpty()) return 0;
        }
        Set<ResourceLocation> targets = new LinkedHashSet<>();
        for (ResourceLocation id : inputs) {
            if (id == null) return 0;
            if (BuiltInRegistries.ITEM.containsKey(id)
                    && (tag == null || BuiltInRegistries.ITEM.get(id).builtInRegistryHolder().is(tag))) {
                targets.add(id);
            }
        }
        return configureAll(targets, mode, amount) ? targets.size() : 0;
    }

    public BigNumber quote(ResourceLocation id, BigNumber available) {
        Rule rule = rules.get(id);
        if (rule == null || available == null || available.signum() <= 0 || rule.mode == Mode.OFF) {
            return new BigNumber(0);
        }
        if (rule.mode == Mode.ALL) return available.deepCopy();
        if (rule.limit == null) return new BigNumber(0);
        BigInteger remaining = rule.limit.subtract(rule.processed).max(BigInteger.ZERO);
        BigNumber limited = new BigNumber(new BigDecimal(remaining));
        return available.compareTo(limited) <= 0 ? available.deepCopy() : limited;
    }

    public void recordProcessed(ResourceLocation id, BigNumber amount) {
        Rule rule = rules.get(id);
        if (rule == null || amount == null || amount.signum() <= 0) return;
        BigInteger processed = toIntegerAmount(amount);
        rule.processed = rule.processed.add(processed).min(MAX_COUNTER);
    }

    public boolean reset(ResourceLocation id) {
        Rule rule = rules.get(id);
        if (rule == null) return false;
        rule.processed = BigInteger.ZERO;
        return true;
    }

    public String encodeRules() {
        StringBuilder encoded = new StringBuilder();
        rules.forEach((id, rule) -> {
            if (!encoded.isEmpty()) encoded.append(';');
            encoded.append(id).append(',').append(rule.mode.name()).append(',')
                    .append(rule.limitText).append(',').append(rule.processed);
        });
        return encoded.toString();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag entries = new ListTag();
        rules.forEach((id, rule) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("id", id.toString());
            entry.putString("mode", rule.mode.name());
            entry.putString("limit", rule.limitText);
            entry.putString("processed", rule.processed.toString());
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
            if (id == null) continue;
            Mode mode;
            try {
                mode = Mode.valueOf(entry.getString("mode"));
            } catch (IllegalArgumentException exception) {
                continue;
            }
            String limitText = entry.getString("limit");
            BigInteger processed;
            try {
                String processedText = entry.getString("processed");
                if (processedText.isEmpty() || processedText.length() > MAX_COUNTER_DIGITS
                        || !processedText.matches("[0-9]+")) continue;
                processed = new BigInteger(processedText);
            } catch (NumberFormatException exception) {
                continue;
            }
            String normalizedLimit = OreProcessingExportSettings.normalizeStoredAmount(limitText);
            if (normalizedLimit != null && configure(id, mode, normalizedLimit)) {
                Rule loaded = rules.get(id);
                loaded.processed = processed;
            }
        }
    }

    private static BigInteger toIntegerAmount(BigNumber amount) {
        BigInteger exponent = amount.toBigIntegerExponent();
        if (exponent.compareTo(BigInteger.valueOf(MAX_COUNTER_DIGITS - 1L)) > 0) {
            return MAX_COUNTER;
        }
        BigDecimal decimal = amount.getCoefficient().scaleByPowerOfTen(exponent.intValueExact());
        return decimal.setScale(0, java.math.RoundingMode.DOWN).toBigInteger();
    }

    private static String canonicalAmount(String amount, BigInteger parsed) {
        if (amount == null || amount.isEmpty() || parsed == null) return "";
        String expanded = parsed.toString();
        return expanded.length() <= OreProcessingExportSettings.MAX_AMOUNT_DIGITS
                ? expanded : amount;
    }

    public enum Mode {
        OFF,
        ALL,
        LIMITED
    }

    public static final class Rule {
        private final Mode mode;
        private final BigInteger limit;
        private final String limitText;
        private BigInteger processed;

        private Rule(Mode mode, BigInteger limit, String limitText, BigInteger processed) {
            this.mode = mode;
            this.limit = limit;
            this.limitText = limitText;
            this.processed = processed;
        }

        private static Rule disabled() {
            return new Rule(Mode.OFF, null, "", BigInteger.ZERO);
        }

        public Mode mode() { return mode; }
        public String limit() { return limitText; }
        public String processed() { return processed.toString(); }
    }
}
