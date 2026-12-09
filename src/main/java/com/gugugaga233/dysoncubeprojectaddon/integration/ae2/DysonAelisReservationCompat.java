package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import java.util.function.Supplier;

public final class DysonAelisReservationCompat {
    private static final ThreadLocal<Scope> ACTIVE = new ThreadLocal<>();

    private DysonAelisReservationCompat() {
    }

    public static <T> T availability(Supplier<T> action) {
        return within(Scope.AVAILABILITY, action);
    }

    public static <T> T submission(Supplier<T> action) {
        return within(Scope.SUBMISSION, action);
    }

    static boolean active() {
        return ACTIVE.get() != null;
    }

    static boolean submitting() {
        return ACTIVE.get() == Scope.SUBMISSION;
    }

    static long extractionLimit(long requested) {
        return ACTIVE.get() == Scope.AVAILABILITY
                ? Math.min(requested, MiningPortMEStorage.OPERATIONAL_WINDOW) : requested;
    }

    private static <T> T within(Scope scope, Supplier<T> action) {
        Scope previous = ACTIVE.get();
        ACTIVE.set(scope);
        try {
            return action.get();
        } finally {
            if (previous == null) ACTIVE.remove();
            else ACTIVE.set(previous);
        }
    }

    private enum Scope {
        AVAILABILITY,
        SUBMISSION
    }
}
