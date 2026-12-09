package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

final class CosmicMiningHubResourceLayout {
    private CosmicMiningHubResourceLayout() {
    }

    static int columns(int count, int visibleRows, int maxColumns, int defaultLimit) {
        if (count <= 0) return 1;
        int preferred = Math.max(Math.min(defaultLimit, count), divideRoundUp(count, visibleRows));
        return Math.max(1, Math.min(maxColumns, preferred));
    }

    static int rowCount(int count, int columns) {
        return Math.max(1, divideRoundUp(count, columns));
    }

    static int maxScrollRow(int totalRows, int visibleRows) {
        return Math.max(0, totalRows - visibleRows);
    }

    static int thumbHeight(int trackHeight, int totalRows, int visibleRows) {
        if (trackHeight <= 0 || totalRows <= visibleRows || visibleRows <= 0) {
            return Math.max(0, trackHeight);
        }
        return Math.min(trackHeight, Math.max(12,
                Math.round(trackHeight * visibleRows / (float) totalRows)));
    }

    static int thumbY(int trackY, int trackHeight, int thumbHeight,
                      int scrollRow, int maximumScrollRow) {
        int travel = Math.max(0, trackHeight - thumbHeight);
        if (maximumScrollRow <= 0 || travel == 0) return trackY;
        int clampedRow = Math.max(0, Math.min(scrollRow, maximumScrollRow));
        return trackY + Math.round(travel * (clampedRow / (float) maximumScrollRow));
    }

    static int scrollRowAt(int pointerY, int trackY, int trackHeight, int thumbHeight,
                           int dragOffset, int maximumScrollRow) {
        int travel = Math.max(0, trackHeight - thumbHeight);
        if (maximumScrollRow <= 0 || travel == 0) return 0;
        int thumbTop = Math.max(trackY, Math.min(trackY + travel, pointerY - dragOffset));
        return Math.round((thumbTop - trackY) * (maximumScrollRow / (float) travel));
    }

    private static int divideRoundUp(int value, int divisor) {
        return value <= 0 ? 0 : (value + divisor - 1) / divisor;
    }
}
