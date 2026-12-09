package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

final class OreProcessingHubNavigation {
    private Page page = Page.MAIN;

    boolean isSettingsOpen() {
        return page == Page.SETTINGS;
    }

    boolean isProcessingCellPickerOpen() {
        return page == Page.PROCESSING_CELL_PICKER;
    }

    boolean isSubpageOpen() {
        return page != Page.MAIN;
    }

    void openSettings() {
        page = Page.SETTINGS;
    }

    void openProcessingCellPicker() {
        page = Page.PROCESSING_CELL_PICKER;
    }

    boolean returnToMain() {
        if (page == Page.MAIN) return false;
        page = Page.MAIN;
        return true;
    }

    boolean escape() {
        return returnToMain();
    }

    static int scrollOffset(int current, double wheelDelta, int itemCount, int visibleCount) {
        int maximum = Math.max(0, itemCount - Math.max(1, visibleCount));
        int bounded = Math.max(0, Math.min(current, maximum));
        if (!Double.isFinite(wheelDelta) || wheelDelta == 0.0D) return bounded;
        return wheelDelta > 0.0D ? Math.max(0, bounded - 1) : Math.min(maximum, bounded + 1);
    }

    static int nextTextPageOffset(int current, int lineCount, int visibleCount) {
        int visible = Math.max(1, visibleCount);
        int maximum = OreProcessingHubUiLayout.maxTextScrollOffset(lineCount, visible);
        int bounded = Math.max(0, Math.min(current, maximum));
        return bounded >= maximum ? 0 : bounded + Math.min(visible, maximum - bounded);
    }

    static int detailScrollOffset(int current, double wheelDelta, int textLength,
                                  int charactersPerLine, int visibleLines) {
        int maximum = detailMaxScrollOffset(textLength, charactersPerLine, visibleLines);
        return scrollOffset(current, wheelDelta, maximum + 1, 1);
    }

    static int detailMaxScrollOffset(int textLength, int charactersPerLine, int visibleLines) {
        int lineWidth = Math.max(1, charactersPerLine);
        int visible = Math.max(1, visibleLines);
        int length = Math.max(0, textLength);
        int totalLines = Math.max(1, length / lineWidth + (length % lineWidth == 0 ? 0 : 1));
        return Math.max(0, totalLines - visible);
    }

    private enum Page {
        MAIN,
        SETTINGS,
        PROCESSING_CELL_PICKER
    }
}
