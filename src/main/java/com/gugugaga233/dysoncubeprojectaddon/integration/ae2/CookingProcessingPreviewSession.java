package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.IGrid;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

final class CookingProcessingPreviewSession {
    static final int MAX_AGE_TICKS = 100;
    private String id = "";
    private String output = "";
    private String amount = "";
    private UUID owner;
    private UUID terminal;
    private IGrid grid;
    private int tick;
    private CookingProcessingPlanPage.Plan plan;
    private List<CookingProcessingCatalog.Choice> choices = List.of();

    boolean matches(String id, String output, String amount, UUID owner,
                    UUID terminal, IGrid grid, int now) {
        return plan != null && this.id.equals(id) && this.output.equals(output)
                && this.amount.equals(amount) && Objects.equals(this.owner, owner)
                && Objects.equals(this.terminal, terminal) && this.grid == grid
                && now >= tick && (long) now - tick <= MAX_AGE_TICKS;
    }

    boolean remember(String id, String output, String amount, UUID owner, UUID terminal,
                     IGrid grid, int tick, CookingProcessingPlanPage.Plan plan,
                     List<CookingProcessingCatalog.Choice> choices) {
        try {
            UUID parsed = UUID.fromString(id);
            if (!parsed.toString().equals(id) || output == null || amount == null || owner == null
                    || terminal == null || grid == null || plan == null || choices == null) return false;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        this.id = id;
        this.output = output;
        this.amount = amount;
        this.owner = owner;
        this.terminal = terminal;
        this.grid = grid;
        this.tick = tick;
        this.plan = plan;
        this.choices = List.copyOf(choices);
        return true;
    }

    CookingProcessingPlanPage.Plan plan(String id, String output, String amount,
                                         UUID owner, UUID terminal, IGrid grid, int now) {
        return matches(id, output, amount, owner, terminal, grid, now) ? plan : null;
    }

    CookingProcessingCatalog.Choice select(String id, String output, String amount, String choice,
                                           UUID owner, UUID terminal, IGrid grid, int now) {
        if (!matches(id, output, amount, owner, terminal, grid, now) || choice == null) return null;
        try {
            UUID choiceId = UUID.fromString(choice);
            if (!choiceId.toString().equals(choice)) return null;
            return choices.stream().filter(candidate -> candidate.id().equals(choiceId)).findFirst().orElse(null);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    void clear() {
        id = "";
        output = "";
        amount = "";
        owner = null;
        terminal = null;
        grid = null;
        plan = null;
        choices = List.of();
    }
}
