package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Allocates one compiled input debit across already snapshotted sources. */
public final class BatchSourceAllocator {
    private BatchSourceAllocator() {
    }

    public static <K, S> Optional<Allocation<K, S>> allocate(
            Map<K, CraftingQuantity> required,
            Map<K, ? extends List<Source<K, S>>> sources) {
        Objects.requireNonNull(required, "required");
        Objects.requireNonNull(sources, "sources");

        Map<K, CraftingQuantity> remaining = new LinkedHashMap<>();
        required.forEach((key, amount) -> {
            if (key == null || amount == null || amount.signum() < 0) {
                throw new IllegalArgumentException("required amounts must be non-negative");
            }
            if (amount.signum() > 0) remaining.put(key, amount);
        });

        List<Claim<K, S>> claims = new ArrayList<>();
        for (Map.Entry<K, CraftingQuantity> requiredEntry : remaining.entrySet()) {
            K key = requiredEntry.getKey();
            CraftingQuantity outstanding = requiredEntry.getValue();
            List<Source<K, S>> candidates = sources.containsKey(key)
                    ? sources.get(key) : List.of();
            for (Source<K, S> source : candidates) {
                if (source == null || source.amount() == null || source.amount().signum() <= 0) {
                    continue;
                }
                CraftingQuantity claimed = outstanding.min(source.amount());
                if (claimed.isZero()) continue;
                claims.add(new Claim<>(source, claimed));
                outstanding = outstanding.subtract(claimed);
                if (outstanding.isZero()) break;
            }
            if (!outstanding.isZero()) return Optional.empty();
        }
        return Optional.of(new Allocation<>(claims));
    }

    public record Source<K, S>(K key, S token, CraftingQuantity amount) {
        public Source {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(amount, "amount");
        }
    }

    public record Claim<K, S>(Source<K, S> source, CraftingQuantity amount) {
        public Claim {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(amount, "amount");
        }
    }

    public record Allocation<K, S>(List<Claim<K, S>> claims) {
        public Allocation {
            claims = List.copyOf(claims);
        }
    }
}
