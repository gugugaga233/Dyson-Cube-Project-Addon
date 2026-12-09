package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

public final class BatchPreviewSession {
    private String id;
    private String output;
    private String amount;
    private Object network;
    private int tick;
    private BatchPlanPreview.Plan plan;

    public void remember(String id, String output, String amount, Object network, int tick,
                          BatchPlanPreview.Plan plan) {
        this.id = id;
        this.output = output;
        this.amount = amount;
        this.network = network;
        this.tick = tick;
        this.plan = plan;
    }

    public boolean matches(String id, String output, String amount, Object network, int tick) {
        return plan != null && this.id.equals(id) && this.output.equals(output) && this.amount.equals(amount)
                && this.network == network && tick >= this.tick && tick - this.tick <= BatchPlanPreview.MAX_AGE_TICKS;
    }

    public boolean ready(String id, String output, String amount, Object network, int tick) {
        return matches(id, output, amount, network, tick) && plan.status().equals("ready");
    }

    public String page(int page) {
        if (plan == null) throw new IllegalStateException("no material preview");
        return plan.page(id, output, amount, page);
    }

    public void clear() {
        plan = null;
        network = null;
    }
}
