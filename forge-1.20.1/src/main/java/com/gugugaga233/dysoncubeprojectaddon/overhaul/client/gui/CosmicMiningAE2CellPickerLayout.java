package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

final class CosmicMiningAE2CellPickerLayout {
    static final Bounds SEARCH = new Bounds(14, 32, 386, 20);
    static final Bounds CLEAR = new Bounds(404, 32, 42, 20);
    static final Bounds AUTO = new Bounds(14, 58, 432, 22);
    static final Bounds HELP = new Bounds(14, 85, 432, 12);
    static final Bounds LIST = new Bounds(14, 98, 426, 216);
    static final Bounds TRACK = new Bounds(440, 98, 6, 216);
    static final Bounds COUNT = new Bounds(14, 328, 432, 14);
    static final int ROW_STEP = 27;
    static final int ROW_HEIGHT = 25;

    private CosmicMiningAE2CellPickerLayout() { }

    static int rowY(int row) { return LIST.y() + row * ROW_STEP; }

    static int thumbHeight(int totalRows) {
        if (totalRows <= CosmicMiningAE2CellPicker.VISIBLE_ROWS) return TRACK.height();
        return Math.min(TRACK.height(), Math.max(18,
                Math.round(TRACK.height() * CosmicMiningAE2CellPicker.VISIBLE_ROWS / (float) totalRows)));
    }

    static int thumbY(int offset, int maximumOffset, int thumbHeight) {
        int travel = Math.max(0, TRACK.height() - thumbHeight);
        if (maximumOffset <= 0 || travel == 0) return TRACK.y();
        int clampedOffset = Math.max(0, Math.min(offset, maximumOffset));
        return TRACK.y() + Math.round(travel * (clampedOffset / (float) maximumOffset));
    }

    record Bounds(int x, int y, int width, int height) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }
}
