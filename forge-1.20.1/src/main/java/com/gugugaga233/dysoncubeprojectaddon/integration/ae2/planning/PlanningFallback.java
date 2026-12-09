package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

public final class PlanningFallback extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final Reason reason;

    public PlanningFallback(String message) {
        this(Reason.UNSUPPORTED_RECIPE, message);
    }

    public PlanningFallback(Reason reason, String message) {
        super(message);
        this.reason = java.util.Objects.requireNonNull(reason, "reason");
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        UNSUPPORTED_RECIPE,
        MISSING_INPUTS
    }
}
