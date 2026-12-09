package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import java.util.Objects;

/** Atomic lifecycle for one compiled workbench batch. */
public final class BatchExecutionTransaction<K> {
    public enum State {
        NEW,
        PREPARED,
        COMMITTED,
        ROLLED_BACK
    }

    private final CompiledWorkbenchPlan<K> plan;
    private final BatchExecutionBackend<K> backend;
    private BatchExecutionBackend.PreparedBatch<K> prepared;
    private State state = State.NEW;

    public BatchExecutionTransaction(
            CompiledWorkbenchPlan<K> plan,
            BatchExecutionBackend<K> backend) {
        this.plan = Objects.requireNonNull(plan, "plan");
        this.backend = Objects.requireNonNull(backend, "backend");
    }

    public State state() {
        return state;
    }

    public CompiledWorkbenchPlan<K> plan() {
        return plan;
    }

    public void prepare() {
        if (state != State.NEW) {
            throw new IllegalStateException("batch transaction is already resolved");
        }
        prepared = backend.prepare(plan.inputDebits(), plan.finalOutputs())
                .orElseThrow(() -> new PlanningFallback("batch backend rejected the complete plan"));
        state = State.PREPARED;
    }

    public void commit() {
        requireState(State.PREPARED);
        try {
            prepared.commit();
            state = State.COMMITTED;
            prepared = null;
        } catch (RuntimeException | Error failure) {
            rollbackAfterFailure(failure);
            throw failure;
        }
    }

    public void rollback() {
        if (state == State.PREPARED && prepared != null) {
            try {
                prepared.rollback();
            } finally {
                prepared = null;
                state = State.ROLLED_BACK;
            }
        } else if (state == State.NEW) {
            state = State.ROLLED_BACK;
        }
    }

    private void rollbackAfterFailure(Throwable failure) {
        try {
            prepared.rollback();
        } catch (RuntimeException | Error rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        } finally {
            prepared = null;
            state = State.ROLLED_BACK;
        }
    }

    private void requireState(State expected) {
        if (state != expected) {
            throw new IllegalStateException("expected " + expected + " but was " + state);
        }
    }
}
