package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

final class TooltipPlacement {
    private static final int SCREEN_MARGIN = 4;
    private static final int PANEL_GAP = 6;

    private TooltipPlacement() {
    }

    static Position find(int screenWidth, int screenHeight, Bounds panel,
                         int tooltipWidth, int tooltipHeight) {
        if (screenWidth <= SCREEN_MARGIN * 2 || screenHeight <= SCREEN_MARGIN * 2
                || tooltipWidth <= 0 || tooltipHeight <= 0
                || tooltipWidth > screenWidth - SCREEN_MARGIN * 2
                || tooltipHeight > screenHeight - SCREEN_MARGIN * 2) {
            return null;
        }

        int centeredY = clamp(panel.top() + panel.height() / 2 - tooltipHeight / 2,
                SCREEN_MARGIN, screenHeight - SCREEN_MARGIN - tooltipHeight);
        Position right = new Position(panel.right() + PANEL_GAP, centeredY);
        if (insideScreen(right, screenWidth, screenHeight, tooltipWidth, tooltipHeight)
                && !overlaps(right, panel, tooltipWidth, tooltipHeight)) return right;

        Position left = new Position(panel.left() - tooltipWidth - PANEL_GAP, centeredY);
        if (insideScreen(left, screenWidth, screenHeight, tooltipWidth, tooltipHeight)
                && !overlaps(left, panel, tooltipWidth, tooltipHeight)) return left;

        int centeredX = clamp(panel.left() + panel.width() / 2 - tooltipWidth / 2,
                SCREEN_MARGIN, screenWidth - SCREEN_MARGIN - tooltipWidth);
        Position below = new Position(centeredX, panel.bottom() + PANEL_GAP);
        if (insideScreen(below, screenWidth, screenHeight, tooltipWidth, tooltipHeight)
                && !overlaps(below, panel, tooltipWidth, tooltipHeight)) return below;

        Position above = new Position(centeredX, panel.top() - tooltipHeight - PANEL_GAP);
        if (insideScreen(above, screenWidth, screenHeight, tooltipWidth, tooltipHeight)
                && !overlaps(above, panel, tooltipWidth, tooltipHeight)) return above;

        return null;
    }

    private static boolean insideScreen(Position position, int screenWidth, int screenHeight,
                                        int tooltipWidth, int tooltipHeight) {
        return position.x() >= SCREEN_MARGIN && position.y() >= SCREEN_MARGIN
                && position.x() + tooltipWidth <= screenWidth - SCREEN_MARGIN
                && position.y() + tooltipHeight <= screenHeight - SCREEN_MARGIN;
    }

    private static boolean overlaps(Position position, Bounds panel,
                                    int tooltipWidth, int tooltipHeight) {
        return position.x() < panel.right() && position.x() + tooltipWidth > panel.left()
                && position.y() < panel.bottom() && position.y() + tooltipHeight > panel.top();
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(value, maximum));
    }

    record Bounds(int left, int top, int width, int height) {
        int right() { return left + width; }
        int bottom() { return top + height; }
    }

    record Position(int x, int y) { }
}
