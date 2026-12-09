package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.Objects;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntPredicate;

public final class BatchOutputRouter {
    private BatchOutputRouter() {
    }

    public static <S> List<Destination<S>> ordered(List<Destination<S>> destinations) {
        Objects.requireNonNull(destinations, "destinations");
        return destinations.stream().sorted(Comparator
                .comparingInt((Destination<S> destination) -> destination.priority()).reversed()
                .thenComparing(destination -> !destination.preferred())).toList();
    }

    public static long ordinaryAmount(CraftingQuantity amount) {
        Objects.requireNonNull(amount, "amount");
        return amount.toFluxValue().getExactEnergyLong().orElse(0L);
    }

    public record Destination<S>(S storage, int priority, boolean preferred) {
        public Destination {
            Objects.requireNonNull(storage, "storage");
        }
    }

    public static Route select(CraftingQuantity amount, long networkCapacity,
                               int exactCellCount, IntPredicate exactCellCanAccept) {
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(exactCellCanAccept, "exactCellCanAccept");
        if (amount.signum() <= 0 || exactCellCount < 0) {
            throw new IllegalArgumentException("invalid output route request");
        }

        long finiteAmount = ordinaryAmount(amount);
        if (finiteAmount == 0L) {
            for (int index = 0; index < exactCellCount; index++) {
                if (exactCellCanAccept.test(index)) {
                    return new Route(Kind.EXACT_CELL, amount, index);
                }
            }
            return new Route(Kind.NONE, CraftingQuantity.zero(), -1);
        }

        long networkLimit = Math.max(0L, networkCapacity);
        if (networkLimit > 0L) {
            return new Route(Kind.NETWORK,
                    CraftingQuantity.of(Math.min(finiteAmount, networkLimit)), -1);
        }

        for (int index = 0; index < exactCellCount; index++) {
            if (exactCellCanAccept.test(index)) {
                return new Route(Kind.EXACT_CELL, amount, index);
            }
        }
        return new Route(Kind.NONE, CraftingQuantity.zero(), -1);
    }

    public enum Kind {
        NETWORK,
        EXACT_CELL,
        NONE
    }

    public record Route(Kind kind, CraftingQuantity amount, int exactCellIndex) {
        public Route {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(amount, "amount");
        }
    }
}
