package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CpuOrderPage;

final class CpuOrderSelectionState {
    CpuOrderPage.Response page;
    String selectedCpu = "";
    String selectedId = "";
    private String previousSnapshot = "";
    private boolean acceptingPages = true;
    boolean awaitingPage = true;
    boolean awaitingAction;

    void requestPage(CpuOrderPage.Response baseline) {
        unavailable();
        if (baseline != null && baseline.status().equals("ready")) previousSnapshot = baseline.id();
        acceptingPages = true;
        awaitingPage = true;
    }

    boolean receive(CpuOrderPage.Response response) {
        if (response == null || !acceptingPages || awaitingAction
                || response.status().equals("ready") && response.id().equals(previousSnapshot)
                || response.equals(page)) return false;
        if (page != null && page.status().equals("ready") && !page.id().equals(response.id())) {
            previousSnapshot = page.id();
        }
        page = response;
        clearSelection();
        awaitingPage = false;
        if (!response.status().equals("ready")) acceptingPages = false;
        return true;
    }

    boolean select(String cpuId, String requestId) {
        if (awaitingPage || awaitingAction || page == null || !page.status().equals("ready")
                || page.rows().stream().noneMatch(row -> row.cpu().equals(cpuId) && row.id().equals(requestId))) {
            return false;
        }
        selectedCpu = cpuId;
        selectedId = requestId;
        return true;
    }

    CpuOrderPage.Row selected() {
        return page == null ? null : page.rows().stream()
                .filter(row -> row.cpu().equals(selectedCpu) && row.id().equals(selectedId)).findFirst().orElse(null);
    }

    boolean canAct(String action) {
        var row = selected();
        if (awaitingPage || awaitingAction || row == null || !page.status().equals("ready")) return false;
        return switch (action) {
            case "pause" -> !row.suspended();
            case "resume" -> row.suspended();
            case "cancel" -> row.cancellable();
            default -> false;
        };
    }

    Action beginAction(String action) {
        if (!canAct(action)) return null;
        var row = selected();
        var command = new Action(page.id(), row.cpu(), row.id(), action);
        unavailable();
        awaitingAction = true;
        return command;
    }

    void clearSelection() {
        selectedCpu = "";
        selectedId = "";
    }

    void unavailable() {
        if (page != null && page.status().equals("ready")) previousSnapshot = page.id();
        page = null;
        clearSelection();
        acceptingPages = false;
        awaitingPage = false;
        awaitingAction = false;
    }

    record Action(String snapshotId, String cpuId, String requestId, String action) {
    }
}
