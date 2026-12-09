package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

record BatchRequestLayout(int width, int height, int columns, int gridRows) {
    static BatchRequestLayout fit(int width, int height) {
        int panelWidth = Math.min(320, width - 12);
        int panelHeight = Math.min(272, height - 12);
        return new BatchRequestLayout(panelWidth, panelHeight, Math.max(1, (panelWidth - 24) / 18),
                panelHeight >= 250 ? 2 : 1);
    }

    int gridTop() { return 94; }
    int detailTop() { return gridTop() + gridRows * 18 + 6; }
    int detailBottom() { return height - 64; }
    int statusTop() { return height - 59; }
    int recoveryTop() { return height - 48; }
    int actionsTop() { return height - 26; }
}
