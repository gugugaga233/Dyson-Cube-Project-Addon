package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CookingOrderPage;

record CookingOrdersLayout(int width, int height, int lineHeight, int rowHeight, int visibleRows,
                           int navigationTop) {
    static CookingOrdersLayout fit(int screenWidth, int screenHeight, int lineHeight) {
        int panelWidth = Math.max(1, Math.min(384, screenWidth - 12));
        int panelHeight = Math.max(1, Math.min(368, screenHeight - 12));
        boolean compact = panelHeight < 180;
        int navigationTop = compact ? Math.max(17, lineHeight + 4) : Math.max(24, 14 + lineHeight);
        int rowHeight = compact ? Math.max(18, lineHeight + 4) : Math.max(20, lineHeight * 2 + 4);
        int listTop = navigationTop + (compact ? 18 : 22);
        int actionsTop = panelHeight - 28;
        int statusTop = actionsTop - lineHeight - 5;
        int detailBottom = statusTop - 4;
        int detailHeight = compact ? lineHeight + 8 : Math.max(38, lineHeight * 3 + 8);
        int rows = Math.clamp((detailBottom - listTop - 6 - detailHeight) / rowHeight,
                1, CookingOrderPage.PAGE_SIZE);
        return new CookingOrdersLayout(panelWidth, panelHeight, lineHeight, rowHeight, rows, navigationTop);
    }

    int listTop() {
        return navigationTop + (height < 180 ? 18 : 22);
    }

    int listBottom() {
        return listTop() + visibleRows * rowHeight;
    }

    int detailTop() {
        return listBottom() + 6;
    }

    int actionsTop() {
        return height - 28;
    }

    int statusTop() {
        return actionsTop() - lineHeight - 5;
    }

    int detailBottom() {
        return statusTop() - 4;
    }

    int detailRows() {
        return Math.max(1, (detailBottom() - detailTop() - 6) / (lineHeight + 2));
    }

    int titleTop() {
        return height < 180 ? 2 : 8;
    }

    boolean inList(double mouseX, double mouseY) {
        return mouseX >= 12 && mouseX < width - 12 && mouseY >= listTop() && mouseY < listBottom();
    }

    boolean inDetails(double mouseX, double mouseY) {
        return mouseX >= 12 && mouseX < width - 12 && mouseY >= detailTop() && mouseY < detailBottom();
    }
}
