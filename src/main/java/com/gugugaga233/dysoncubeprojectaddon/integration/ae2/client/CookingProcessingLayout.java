package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CookingProcessingPlanPage;

record CookingProcessingLayout(int width, int height, int rowsTop, int rowHeight, int visibleRows,
                               int navigationTop, int navigationHeight, int ordersTop, int statusTop,
                               int operationsTop, int operationsLabelTop, int outputTop, int titleTop,
                               boolean compact, boolean micro) {
    static CookingProcessingLayout fit(int screenWidth, int screenHeight) {
        int panelWidth = Math.max(1, Math.min(360, screenWidth - 12));
        int panelHeight = Math.max(1, Math.min(320, screenHeight - 12));
        boolean compact = panelHeight < 220;
        boolean micro = panelHeight < 176;
        int rowsTop = micro ? 45 : compact ? 80 : 91;
        int navigationHeight = micro ? 14 : 18;
        int ordersTop = panelHeight - (micro ? 45 : 49);
        int statusTop = panelHeight - 23;
        int navigationTop = ordersTop - navigationHeight - 4;
        int rowSpace = Math.max(1, navigationTop - rowsTop - 6);
        int visibleRows = Math.clamp(rowSpace / 18, 1, CookingProcessingPlanPage.PAGE_SIZE);
        int rowHeight = Math.max(1, Math.min(20, rowSpace / visibleRows));
        return new CookingProcessingLayout(panelWidth, panelHeight, rowsTop, rowHeight, visibleRows,
                navigationTop, navigationHeight, ordersTop, statusTop,
                micro ? 27 : compact ? 50 : 57,
                micro ? 31 : compact ? 37 : 44,
                micro ? 4 : compact ? 19 : 27,
                compact ? 4 : 8, compact, micro);
    }

    int contentWidth() {
        return width - 24;
    }

    int refreshWidth() {
        return Math.min(78, Math.max(48, contentWidth() / 2));
    }

    int pageButtonWidth() {
        return contentWidth() >= 180 ? 26 : 18;
    }

    int submitWidth() {
        return Math.min(138, Math.max(36, contentWidth() - detailsLeft() - detailsWidth() - 4));
    }

    int submitLeft() {
        return contentWidth() - submitWidth();
    }

    int ordersHeight() {
        return micro ? 14 : 18;
    }

    int choicesTop() {
        return rowsTop - 13;
    }

    int detailsLeft() {
        return 2 * pageButtonWidth() + 8;
    }

    int detailsWidth() {
        return contentWidth() < 180 ? 38 : 58;
    }

    int detailRows(int lineHeight) {
        return Math.max(1, (visibleRows * rowHeight - 4) / (lineHeight + 2));
    }
}
