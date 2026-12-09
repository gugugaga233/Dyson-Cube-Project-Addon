package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

record BatchOrdersLayout(int width, int height, int lineHeight, int rowHeight, int visibleRows) {
    static BatchOrdersLayout fit(int width, int height) {
        return fit(width, height, 9);
    }

    static BatchOrdersLayout fit(int width, int height, int lineHeight) {
        int panelWidth = Math.min(384, width - 12);
        int panelHeight = Math.min(368, height - 12);
        int rowHeight = Math.max(24, lineHeight * 2 + 4);
        int listTop = Math.max(24, 14 + lineHeight) + 24;
        int detailBottom = panelHeight - lineHeight - 54;
        int detailHeight = Math.max(38, lineHeight * 3 + 8);
        int rows = Math.clamp((detailBottom - listTop - 6 - detailHeight) / rowHeight, 1, 6);
        return new BatchOrdersLayout(panelWidth, panelHeight, lineHeight, rowHeight, rows);
    }

    int navigationTop() { return Math.max(24, 14 + lineHeight); }
    int listTop() { return navigationTop() + 24; }
    int listBottom() { return listTop() + visibleRows * rowHeight; }
    int detailTop() { return listBottom() + 6; }
    int detailBottom() { return height - lineHeight - 54; }
    int statusTop() { return detailBottom() + 4; }
    int actionsTop() { return height - 46; }
    int backTop() { return height - 24; }
    int detailRows() { return Math.max(1, (detailBottom() - detailTop() - 6) / (lineHeight + 2)); }

    boolean inList(double mouseX, double mouseY) {
        return mouseX >= 12 && mouseX < width - 12 && mouseY >= listTop() && mouseY < listBottom();
    }

    boolean inDetails(double mouseX, double mouseY) {
        return mouseX >= 12 && mouseX < width - 12 && mouseY >= detailTop() && mouseY < detailBottom();
    }
}
