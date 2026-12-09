package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CookingOrderPage;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal.Stage;
import java.util.UUID;

final class CookingOrdersSelection {
    private CookingOrderPage.Response page;
    private String selectedId = "";
    private boolean awaitingPage = true;
    private boolean awaitingAction;

    void beginPageRequest() {
        page = null;
        selectedId = "";
        awaitingPage = true;
        awaitingAction = false;
    }

    boolean receive(CookingOrderPage.Response response) {
        if (awaitingAction || response == null || response.rows() == null) return false;
        if (response.status().equals("ready") && !validId(response.id())) return false;
        if (!awaitingPage && response.equals(page)) return false;
        boolean requested = awaitingPage;
        String previousId = selectedId;
        page = response;
        awaitingPage = false;
        selectedId = "";
        if (response.status().equals("ready") && response.rows().stream()
                .anyMatch(row -> row.id().equals(previousId))) {
            selectedId = previousId;
        } else if (requested && response.status().equals("ready") && !response.rows().isEmpty()) {
            selectedId = response.rows().getFirst().id();
        }
        return true;
    }

    void unavailable() {
        page = null;
        selectedId = "";
        awaitingPage = false;
        awaitingAction = false;
    }

    boolean select(String id) {
        if (awaitingPage || awaitingAction || page == null || !page.status().equals("ready") || id == null) {
            return false;
        }
        boolean present = page.rows().stream().anyMatch(row -> row.id().equals(id));
        if (present) selectedId = id;
        return present;
    }

    boolean canAct(Action action, boolean connected) {
        CookingOrderPage.Row row = selected();
        if (!connected || awaitingPage || awaitingAction || page == null || row == null
                || !page.status().equals("ready") || !validId(page.id())) return false;
        Stage stage;
        try {
            stage = Stage.valueOf(row.state());
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        if (!stage.pending()) return false;
        return switch (action) {
            case RESUME -> stage != Stage.NEEDS_REVIEW;
            case CANCEL -> stage == Stage.PREPARED || stage == Stage.ACQUIRING;
        };
    }

    boolean beginAction(Action action, boolean connected) {
        if (!canAct(action, connected)) return false;
        awaitingAction = true;
        return true;
    }

    void finishAction() {
        awaitingAction = false;
    }

    CookingOrderPage.Response page() {
        return page;
    }

    CookingOrderPage.Row selected() {
        if (page == null || selectedId.isEmpty()) return null;
        return page.rows().stream().filter(row -> row.id().equals(selectedId)).findFirst().orElse(null);
    }

    boolean awaitingPage() {
        return awaitingPage;
    }

    boolean awaitingAction() {
        return awaitingAction;
    }

    String selectedId() {
        return selectedId;
    }

    private static boolean validId(String value) {
        if (value == null || value.length() != 36) return false;
        try {
            UUID id = UUID.fromString(value);
            return id.toString().equals(value)
                    && (id.getMostSignificantBits() != 0L || id.getLeastSignificantBits() != 0L);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    enum Action {
        RESUME, CANCEL
    }
}
