package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

final class CosmicMiningAE2Layout {
    static final int WIDTH = 460;
    static final int HEIGHT = 378;
    static final int VISIBLE_ROWS = 7;
    static final int ROW_STEP = 22;
    static final int ROW_WIDTH = 196;
    static final Bounds TAB_ITEMS = new Bounds(14, 129, 72, 22);
    static final Bounds TAB_PROCESSED = new Bounds(90, 129, 94, 22);
    static final Bounds TAB_FLUIDS = new Bounds(188, 129, 50, 22);
    static final Bounds SEARCH = new Bounds(14, 156, 164, 20);
    static final Bounds CLEAR = new Bounds(182, 156, 36, 20);
    static final Bounds LIST = new Bounds(14, 182, ROW_WIDTH, ROW_STEP * VISIBLE_ROWS);
    static final Bounds LIST_TRACK = new Bounds(212, 182, 6, ROW_STEP * VISIBLE_ROWS);
    static final Bounds NAME = new Bounds(244, 156, 202, 20);
    static final Bounds ID = new Bounds(244, 182, 202, 20);
    static final Bounds ENABLED = new Bounds(244, 208, 202, 22);
    static final Bounds LIMIT_LABEL = new Bounds(244, 236, 202, 10);
    static final Bounds AMOUNT = new Bounds(244, 252, 202, 20);
    static final Bounds HELP = new Bounds(244, 278, 202, 10);
    static final Bounds SAVE = new Bounds(244, 294, 96, 22);
    static final Bounds RESET = new Bounds(346, 294, 100, 22);
    static final Bounds APPLY_ALL = new Bounds(244, 322, 202, 22);
    static final Bounds TRANSFERRED = new Bounds(244, 350, 202, 10);
    static final Bounds REMAINING = new Bounds(244, 366, 202, 10);

    private CosmicMiningAE2Layout() {
    }

    static int rowY(int index) { return LIST.y() + index * ROW_STEP; }

    static int scrollbarThumbHeight(int trackHeight, int totalRows, int visibleRows) {
        if (trackHeight <= 0 || totalRows <= visibleRows || visibleRows <= 0) return Math.max(0, trackHeight);
        return Math.min(trackHeight, Math.max(14,
                Math.round(trackHeight * visibleRows / (float) totalRows)));
    }

    static int scrollbarThumbY(int trackY, int trackHeight, int thumbHeight,
                               int offset, int maximumOffset) {
        int travel = Math.max(0, trackHeight - thumbHeight);
        if (maximumOffset <= 0 || travel == 0) return trackY;
        int clampedOffset = Math.max(0, Math.min(offset, maximumOffset));
        return trackY + Math.round(travel * (clampedOffset / (float) maximumOffset));
    }

    static Viewport fit(int viewportWidth, int viewportHeight) {
        float scale = Math.min(1.0F, Math.min(Math.max(1, viewportWidth - 12) / (float) WIDTH,
                Math.max(1, viewportHeight - 12) / (float) HEIGHT));
        return new Viewport(scale, (viewportWidth - Math.round(WIDTH * scale)) / 2,
                (viewportHeight - Math.round(HEIGHT * scale)) / 2);
    }

    record Viewport(float scale, int left, int top) {
        int localX(double screenX) { return (int) Math.floor((screenX - left) / scale); }
        int localY(double screenY) { return (int) Math.floor((screenY - top) / scale); }
    }

    record Bounds(int x, int y, int width, int height) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }
}
