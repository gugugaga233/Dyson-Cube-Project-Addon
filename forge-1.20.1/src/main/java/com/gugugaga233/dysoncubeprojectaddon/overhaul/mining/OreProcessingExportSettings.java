package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.math.BigInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Collections;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.LongUnaryOperator;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonStorageAmountCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

public final class OreProcessingExportSettings {
    public static final int AUTO_TARGET = -2;
    public static final int MAX_AMOUNT_DIGITS = 256;
    private static final int MAX_RULES = 1024;
    static final int MAX_COUNTER_DIGITS = 16_384;
    private static final BigInteger MAX_COUNTER = BigInteger.TEN.pow(MAX_COUNTER_DIGITS).subtract(BigInteger.ONE);
    private static final Pattern INTEGER_AMOUNT = Pattern.compile(
            "^([0-9]+)(?:\\.([0-9]+))?(?:[eE]([+-]?[0-9]+))?$");

    private String targetDimension = "";
    private long targetPosition;
    private final Map<ResourceLocation, Rule> minedItemRules = new LinkedHashMap<>();
    private final Map<ResourceLocation, Rule> processedItemRules = new LinkedHashMap<>();
    private final Map<ResourceLocation, Rule> fluidRules = new LinkedHashMap<>();

    public String targetDimension() { return targetDimension; }
    public long targetPosition() { return targetPosition; }
    public boolean hasTarget() { return !targetDimension.isEmpty(); }

    public boolean setTarget(String dimension, int x, int y, int z) {
        ResourceLocation parsed = parseTargetDimension(dimension);
        if (parsed == null || x < -30_000_000 || x > 30_000_000 || z < -30_000_000 || z > 30_000_000
                || y < -2048 || y > 2048) return false;
        targetDimension = parsed.toString();
        targetPosition = BlockPos.asLong(x, y, z);
        return true;
    }

    @Deprecated
    public boolean setTarget(String dimension, int x, int y, int z, int ignoredLegacySlot) {
        return setTarget(dimension, x, y, z);
    }

    public void clearTarget() {
        targetDimension = "";
        targetPosition = 0L;
    }

    public boolean setNetworkTarget(String dimension, int x, int y, int z) {
        ResourceLocation parsed = parseTargetDimension(dimension);
        if (parsed == null || x < -30_000_000 || x > 30_000_000 || z < -30_000_000 || z > 30_000_000
                || y < -2048 || y > 2048) return false;
        targetDimension = parsed.toString();
        targetPosition = BlockPos.asLong(x, y, z);
        return true;
    }

    private static ResourceLocation parseTargetDimension(String dimension) {
        if (dimension == null || dimension.isBlank()) return null;
        ResourceLocation parsed = ResourceLocation.tryParse(dimension);
        return parsed == null || parsed.getPath().isEmpty() ? null : parsed;
    }

    public void clear() {
        clearTarget();
        minedItemRules.clear();
        processedItemRules.clear();
        fluidRules.clear();
    }

    public Map<ResourceLocation, Rule> rules() {
        return rules(Kind.MINED_ITEM);
    }

    public Map<ResourceLocation, Rule> rules(Kind kind) {
        return Collections.unmodifiableMap(rulesFor(kind));
    }

    public boolean hasEnabledRules() {
        return java.util.stream.Stream.of(minedItemRules, processedItemRules, fluidRules)
                .anyMatch(rules -> rules.values().stream().anyMatch(Rule::enabled));
    }

    public boolean hasEnabledRules(Kind kind) {
        return rulesFor(kind).values().stream().anyMatch(Rule::enabled);
    }

    public boolean configure(ResourceLocation id, boolean enabled, String amount) {
        return configure(id, Kind.ITEM, enabled, amount);
    }

    public boolean configure(ResourceLocation id, Kind kind, boolean enabled, String amount) {
        if (id == null || !validAmount(amount)) return false;
        Map<ResourceLocation, Rule> selected = rulesFor(kind);
        Rule current = selected.get(id);
        if (current == null && selected.size() >= MAX_RULES) return false;
        BigInteger limit = amount.isEmpty() ? null : parseIntegerAmount(amount);
        if (amount.length() > 0 && limit == null) return false;
        selected.put(id, new Rule(enabled, limit, canonicalAmount(amount, limit),
                current == null ? BigInteger.ZERO : current.transferred,
                current == null ? null : current.exactTransferred,
                current == null ? null : current.cellTarget));
        return true;
    }

    public boolean setCellTarget(ResourceLocation id, Kind kind, AE2StorageCellTarget target) {
        Rule rule = rulesFor(kind).get(id);
        if (rule == null) {
            if (!configure(id, kind, false, "")) return false;
            rule = rulesFor(kind).get(id);
        }
        rule.cellTarget = target;
        return true;
    }

    public boolean configureAll(Map<Kind, ? extends Collection<ResourceLocation>> resources,
                                boolean enabled, String amount) {
        if (resources == null || resources.isEmpty() || !validAmount(amount)) return false;
        Map<Kind, Set<ResourceLocation>> targets = new EnumMap<>(Kind.class);
        for (var entry : resources.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) return false;
            Kind kind = entry.getKey() == Kind.ITEM ? Kind.MINED_ITEM : entry.getKey();
            Set<ResourceLocation> ids = targets.computeIfAbsent(kind,
                    ignored -> new LinkedHashSet<>(rulesFor(kind).keySet()));
            ids.addAll(entry.getValue());
            if (ids.contains(null) || ids.size() > MAX_RULES) return false;
        }
        BigInteger limit = amount.isEmpty() ? null : parseIntegerAmount(amount);
        String limitText = canonicalAmount(amount, limit);
        targets.forEach((kind, ids) -> {
            Map<ResourceLocation, Rule> rules = rulesFor(kind);
            for (ResourceLocation id : ids) {
                Rule current = rules.get(id);
                rules.put(id, new Rule(enabled, limit, limitText,
                        current == null ? BigInteger.ZERO : current.transferred,
                        current == null ? null : current.exactTransferred,
                        current == null ? null : current.cellTarget));
            }
        });
        return true;
    }

    public AE2StorageCellTarget cellTarget(ResourceLocation id, Kind kind) {
        Rule rule = rulesFor(kind).get(id);
        return rule == null ? null : rule.cellTarget;
    }

    public boolean reset(ResourceLocation id) {
        return reset(id, Kind.ITEM);
    }

    public boolean reset(ResourceLocation id, Kind kind) {
        Rule rule = rulesFor(kind).get(id);
        if (rule == null) return false;
        rule.transferred = BigInteger.ZERO;
        rule.exactTransferred = null;
        return true;
    }

    public long quote(ResourceLocation id, long available) {
        return quote(id, Kind.ITEM, available);
    }

    public long quote(ResourceLocation id, Kind kind, long available) {
        Rule rule = rulesFor(kind).get(id);
        if (rule == null || !rule.enabled || available <= 0) return 0;
        if (rule.limit == null) return available;
        if (rule.exactTransferred != null) {
            return quoteExact(id, kind, BigNumber.valueOf(available)).quoteChunk(available);
        }
        BigInteger remaining = rule.limit.subtract(rule.transferred).max(BigInteger.ZERO);
        return remaining.min(BigInteger.valueOf(available)).longValueExact();
    }

    public long transfer(ResourceLocation id, Kind kind, long available,
                         LongUnaryOperator insertion) {
        if (insertion == null) return 0;
        long offered = quote(id, kind, available);
        if (offered <= 0) return 0;
        long inserted = Math.max(0, Math.min(offered, insertion.applyAsLong(offered)));
        recordTransferred(id, kind, inserted);
        return inserted;
    }

    public void recordTransferred(ResourceLocation id, long inserted) {
        recordTransferred(id, Kind.ITEM, inserted);
    }

    public void recordTransferred(ResourceLocation id, Kind kind, long inserted) {
        Rule rule = rulesFor(kind).get(id);
        if (rule != null && inserted > 0) {
            if (rule.exactTransferred != null) {
                recordTransferredExact(id, kind, BigNumber.valueOf(inserted));
                return;
            }
            rule.transferred = rule.transferred.add(BigInteger.valueOf(inserted))
                    .min(rule.limit == null ? MAX_COUNTER : rule.limit);
        }
    }

    public BigNumber quoteExact(ResourceLocation id, Kind kind, BigNumber available) {
        Rule rule = rulesFor(kind).get(id);
        if (rule == null || !rule.enabled || available == null || available.signum() <= 0) {
            return BigNumber.valueOf(0L);
        }
        if (rule.limit == null) return available.deepCopy();
        BigNumber remaining = BigNumber.valueOf(rule.limit).subtract(rule.transferredAmount());
        if (remaining.signum() <= 0) return BigNumber.valueOf(0L);
        return remaining.compareTo(available) < 0 ? remaining : available.deepCopy();
    }

    public void recordTransferredExact(ResourceLocation id, Kind kind, BigNumber inserted) {
        Rule rule = rulesFor(kind).get(id);
        if (rule == null || inserted == null || inserted.signum() <= 0) return;
        rule.exactTransferred = rule.transferredAmount().add(inserted.deepCopy());
        if (rule.limit != null) {
            BigNumber maximum = BigNumber.valueOf(rule.limit);
            if (rule.exactTransferred.compareTo(maximum) > 0) rule.exactTransferred = maximum;
        }
    }

    public String encodeRules() {
        return encodeRules(Kind.ITEM);
    }

    public String encodeRules(Kind kind) {
        StringBuilder encoded = new StringBuilder();
        rulesFor(kind).forEach((id, rule) -> {
            if (!encoded.isEmpty()) encoded.append(';');
            encoded.append(id).append(',').append(rule.enabled).append(',')
                    .append(rule.limitText()).append(',').append(rule.transferredText());
            if (rule.cellTarget != null) encoded.append(',').append(rule.cellTarget.encode());
        });
        return encoded.toString();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("schemaVersion", 3);
        tag.putString("targetDimension", targetDimension);
        tag.putLong("targetPosition", targetPosition);
        tag.put("minedItemRules", saveRules(minedItemRules));
        tag.put("processedItemRules", saveRules(processedItemRules));
        tag.put("fluidRules", saveRules(fluidRules));
        return tag;
    }

    private static ListTag saveRules(Map<ResourceLocation, Rule> rules) {
        ListTag entries = new ListTag();
        rules.forEach((id, rule) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("id", id.toString());
            entry.putBoolean("enabled", rule.enabled);
            entry.putString("limit", rule.limitText);
            entry.putString("transferred", rule.transferred.toString());
            if (rule.exactTransferred != null) entry.put("transferredExact", rule.exactTransferred.toTag());
            if (rule.cellTarget != null) entry.putString("cellTarget", rule.cellTarget.encode());
            entries.add(entry);
        });
        return entries;
    }

    public void load(CompoundTag tag) {
        targetDimension = "";
        targetPosition = 0L;
        minedItemRules.clear();
        processedItemRules.clear();
        fluidRules.clear();
        ResourceLocation dimension = parseTargetDimension(tag.getString("targetDimension"));
        if (dimension != null && tag.contains("targetPosition", Tag.TAG_LONG)) {
            targetDimension = dimension.toString();
            targetPosition = tag.getLong("targetPosition");
        }
        if (tag.contains("minedItemRules", Tag.TAG_LIST)) {
            loadRules(tag.getList("minedItemRules", Tag.TAG_COMPOUND), Kind.MINED_ITEM);
        } else {
            loadRules(tag.getList("rules", Tag.TAG_COMPOUND), Kind.MINED_ITEM);
        }
        loadRules(tag.getList("processedItemRules", Tag.TAG_COMPOUND), Kind.PROCESSED_ITEM);
        loadRules(tag.getList("fluidRules", Tag.TAG_COMPOUND), Kind.FLUID);
    }

    public void loadLegacyProcessedRules(CompoundTag tag) {
        OreProcessingExportSettings legacy = new OreProcessingExportSettings();
        legacy.load(tag);
        mergeRules(legacy, Kind.MINED_ITEM, Kind.PROCESSED_ITEM);
    }

    public boolean mergeLegacyProcessorSettings(OreProcessingExportSettings legacy,
                                                boolean allowEnable) {
        if (legacy == null) return false;
        if (hasTargetConflict(legacy) || hasRuleConflict(legacy) || exceedsRuleCapacity(legacy)) return true;
        return !combineLegacyProcessorSettings(legacy, allowEnable);
    }

    public boolean combineLegacyProcessorSettings(OreProcessingExportSettings legacy,
                                                   boolean allowEnable) {
        if (legacy == null || exceedsRuleCapacity(legacy)) return false;
        if (!hasTarget() && legacy.hasTarget()) {
            targetDimension = legacy.targetDimension;
            targetPosition = legacy.targetPosition;
        }
        mergeRules(legacy, Kind.MINED_ITEM, Kind.PROCESSED_ITEM, allowEnable);
        mergeRules(legacy, Kind.PROCESSED_ITEM, Kind.PROCESSED_ITEM, allowEnable);
        mergeRules(legacy, Kind.FLUID, Kind.FLUID, allowEnable);
        return true;
    }

    private boolean hasTargetConflict(OreProcessingExportSettings legacy) {
        return hasTarget() && legacy.hasTarget()
                && (!targetDimension.equals(legacy.targetDimension)
                || targetPosition != legacy.targetPosition);
    }

    private boolean hasRuleConflict(OreProcessingExportSettings legacy) {
        Set<ResourceLocation> processedIds = new HashSet<>();
        for (Kind sourceKind : new Kind[]{Kind.MINED_ITEM, Kind.PROCESSED_ITEM}) {
            for (ResourceLocation id : legacy.rulesFor(sourceKind).keySet()) {
                if (processedItemRules.containsKey(id) || !processedIds.add(id)) return true;
            }
        }
        for (ResourceLocation id : legacy.fluidRules.keySet()) {
            if (fluidRules.containsKey(id)) return true;
        }
        return false;
    }

    private boolean exceedsRuleCapacity(OreProcessingExportSettings legacy) {
        Set<ResourceLocation> processedIds = new HashSet<>(processedItemRules.keySet());
        processedIds.addAll(legacy.rulesFor(Kind.MINED_ITEM).keySet());
        processedIds.addAll(legacy.rulesFor(Kind.PROCESSED_ITEM).keySet());
        Set<ResourceLocation> fluidIds = new HashSet<>(fluidRules.keySet());
        fluidIds.addAll(legacy.fluidRules.keySet());
        return processedIds.size() > MAX_RULES || fluidIds.size() > MAX_RULES;
    }

    public void mergeRules(OreProcessingExportSettings source, Kind sourceKind, Kind targetKind) {
        mergeRules(source, sourceKind, targetKind, true);
    }

    public void mergeRules(OreProcessingExportSettings source, Kind sourceKind, Kind targetKind,
                           boolean allowEnable) {
        if (source == null) return;
        Map<ResourceLocation, Rule> destination = rulesFor(targetKind);
        source.rulesFor(sourceKind).forEach((id, incoming) -> {
            Rule migrated = incoming.copy(incoming.enabled && allowEnable);
            Rule existing = destination.get(id);
            if (existing == null) {
                destination.put(id, migrated);
                return;
            }
            BigInteger mergedLimit = existing.limit == null || migrated.limit == null
                    ? null : existing.limit.add(migrated.limit).min(MAX_COUNTER);
            BigInteger mergedTransferred = existing.transferred.add(migrated.transferred).min(MAX_COUNTER);
            String limitText = mergedLimit == null ? "" : canonicalAmount(mergedLimit.toString(), mergedLimit);
            destination.put(id, new Rule(existing.enabled || migrated.enabled,
                    mergedLimit, limitText, mergedTransferred,
                    existing.exactTransferred == null && migrated.exactTransferred == null ? null
                            : existing.transferredAmount().add(migrated.transferredAmount()),
                    existing.cellTarget == null ? migrated.cellTarget : existing.cellTarget));
        });
    }

    private void loadRules(ListTag entries, Kind kind) {
        Map<ResourceLocation, Rule> target = rulesFor(kind);
        for (int index = 0; index < Math.min(entries.size(), MAX_RULES); index++) {
            CompoundTag entry = entries.getCompound(index);
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("id"));
            String transferred = entry.getString("transferred");
            if (transferred.isEmpty() || transferred.length() > MAX_COUNTER_DIGITS
                    || !transferred.matches("[0-9]+")) continue;
            String storedLimit = normalizeStoredAmount(entry.getString("limit"));
            if (storedLimit != null && configure(id, kind,
                    entry.getBoolean("enabled"), storedLimit)) {
                target.get(id).transferred = new BigInteger(transferred);
                target.get(id).cellTarget = AE2StorageCellTarget.decode(entry.getString("cellTarget"));
                if (entry.contains("cellTarget") && !entry.contains("cellTarget", Tag.TAG_STRING)
                        || !entry.getString("cellTarget").isEmpty() && target.get(id).cellTarget == null) {
                    target.remove(id);
                    continue;
                }
                if (entry.contains("transferredExact")) {
                    try {
                        target.get(id).exactTransferred = DysonStorageAmountCodec.readLayered(
                                entry.getCompound("transferredExact"));
                    } catch (IllegalArgumentException exception) {
                        target.remove(id);
                    }
                }
            }
        }
    }

    static String normalizeStoredAmount(String amount) {
        if (amount == null || amount.isEmpty()) return "";
        if (amount.length() <= MAX_AMOUNT_DIGITS) return amount;
        if (amount.length() > MAX_COUNTER_DIGITS || !amount.matches("[0-9]+")) return null;

        int end = amount.length();
        while (end > 1 && amount.charAt(end - 1) == '0') end--;
        String significant = amount.substring(0, end);
        if (significant.length() >= amount.length()) return null;
        String compact = significant + "e" + (amount.length() - end);
        return compact.length() <= MAX_AMOUNT_DIGITS ? compact : null;
    }

    private static String canonicalAmount(String amount, BigInteger parsed) {
        if (amount == null || amount.isEmpty() || parsed == null) return "";
        String expanded = parsed.toString();
        return expanded.length() <= MAX_AMOUNT_DIGITS ? expanded : amount;
    }

    private Map<ResourceLocation, Rule> rulesFor(Kind kind) {
        return switch (kind) {
            case FLUID -> fluidRules;
            case PROCESSED_ITEM -> processedItemRules;
            case ITEM, MINED_ITEM -> minedItemRules;
        };
    }

    public enum Kind { ITEM, MINED_ITEM, PROCESSED_ITEM, FLUID }

    private static boolean validAmount(String amount) {
        return amount != null && amount.length() <= MAX_AMOUNT_DIGITS
                && (amount.isEmpty() || parseIntegerAmount(amount) != null);
    }

    public static BigInteger parseIntegerAmount(String amount) {
        if (amount == null || amount.isEmpty()) return BigInteger.ZERO;
        Matcher matcher = INTEGER_AMOUNT.matcher(amount);
        if (!matcher.matches()) return null;
        String integerPart = matcher.group(1);
        String fractionPart = matcher.group(2) == null ? "" : matcher.group(2);
        BigInteger exponent;
        try {
            exponent = matcher.group(3) == null ? BigInteger.ZERO : new BigInteger(matcher.group(3));
        } catch (NumberFormatException exception) {
            return null;
        }
        String digits = integerPart + fractionPart;
        BigInteger decimalPosition = BigInteger.valueOf(integerPart.length()).add(exponent);
        BigInteger digitsLength = BigInteger.valueOf(digits.length());
        if (decimalPosition.signum() <= 0) {
            return digits.matches("0+") ? BigInteger.ZERO : null;
        }
        if (decimalPosition.compareTo(digitsLength) < 0) {
            int split = decimalPosition.intValueExact();
            if (!digits.substring(split).matches("0+")) return null;
            digits = digits.substring(0, split);
        } else if (decimalPosition.compareTo(BigInteger.valueOf(MAX_COUNTER_DIGITS)) > 0) {
            return null;
        } else {
            digits = digits + "0".repeat(decimalPosition.intValueExact() - digits.length());
        }
        digits = digits.replaceFirst("^0+(?!$)", "");
        return new BigInteger(digits);
    }

    public static final class Rule {
        private final boolean enabled;
        private final BigInteger limit;
        private final String limitText;
        private BigInteger transferred;
        private BigNumber exactTransferred;
        private AE2StorageCellTarget cellTarget;

        private Rule(boolean enabled, BigInteger limit, String limitText, BigInteger transferred) {
            this(enabled, limit, limitText, transferred, null, null);
        }

        private Rule(boolean enabled, BigInteger limit, String limitText, BigInteger transferred,
                     BigNumber exactTransferred, AE2StorageCellTarget cellTarget) {
            this.enabled = enabled;
            this.limit = limit;
            this.limitText = limitText;
            this.transferred = transferred;
            this.exactTransferred = exactTransferred == null ? null : exactTransferred.deepCopy();
            this.cellTarget = cellTarget;
        }

        public boolean enabled() {
            return enabled;
        }

        public String limitText() {
            return limitText;
        }

        public AE2StorageCellTarget cellTarget() {
            return cellTarget;
        }

        public String displayTransferred() {
            return com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils.getCompactBigNumber(transferredAmount());
        }

        private BigNumber transferredAmount() {
            return exactTransferred == null ? BigNumber.valueOf(transferred) : exactTransferred.deepCopy();
        }

        private String transferredText() {
            return exactTransferred == null ? transferred.toString()
                    : exactTransferred.toCalculationString().replaceFirst(" FE$", "");
        }

        private Rule copy(boolean enabled) {
            return new Rule(enabled, limit, limitText, transferred, exactTransferred, cellTarget);
        }
    }
}
