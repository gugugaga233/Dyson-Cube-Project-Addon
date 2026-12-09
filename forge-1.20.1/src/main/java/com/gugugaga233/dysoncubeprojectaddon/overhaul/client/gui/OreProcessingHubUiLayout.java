package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

final class OreProcessingHubUiLayout {
    static final int MAIN_WIDTH = 470;
    static final int MAIN_HEIGHT = 468;
    static final int MAIN_LOWER_SHIFT = 33;
    static final int MAIN_PRODUCT_SHIFT = 29;
    static final int STAGE_COUNT = 3;
    static final int STAGE_X = 18;
    static final int STAGE_Y = 34;
    static final int STAGE_SPACING = 146;
    static final int STAGE_WIDTH = 122;
    static final int STAGE_HEIGHT = 45;
    static final int STAGE_LABEL_X = 7;
    static final int STAGE_LABEL_Y = 4;
    static final int STAGE_LABEL_WIDTH = 108;
    static final int STAGE_LABEL_HEIGHT = STAGE_HEIGHT - STAGE_LABEL_Y * 2;
    static final int STATUS_Y = 102;
    static final int STATUS_HEIGHT = 82;
    static final int STATUS_TEXT_WIDTH = 340;
    static final int PROCESSING_CELL_X = 374;
    static final int PROCESSING_CELL_Y = 112;
    static final int PROCESSING_CELL_SIZE = 44;
    static final int PROCESSING_CELL_LABEL_X = 360;
    static final int PROCESSING_CELL_LABEL_Y = 96;
    static final int PICKER_GRID_COLUMNS = 9;
    static final int PICKER_GRID_ROWS = 4;
    static final int PICKER_SLOT_SPACING = 36;
    static final int PICKER_SLOT_SIZE = 34;
    static final int PICKER_GRID_X = (MAIN_WIDTH - PICKER_GRID_COLUMNS * PICKER_SLOT_SPACING + 2) / 2;
    static final int PICKER_GRID_Y = 118;
    static final int PICKER_BACK_X = 382;
    static final int PICKER_BACK_Y = 6;
    static final int PICKER_BACK_WIDTH = 70;
    static final int PICKER_HELP_X = 38;
    static final int PICKER_HELP_Y = 278;
    static final int PICKER_HELP_WIDTH = MAIN_WIDTH - PICKER_HELP_X * 2;
    static final int PICKER_HELP_HEIGHT = 164;
    static final int GRID_X = 18;
    static final int GRID_Y = 283 + MAIN_LOWER_SHIFT + MAIN_PRODUCT_SHIFT;
    static final int GRID_COLUMNS = 8;
    static final int GRID_ROWS = 4;
    static final int CELL_SIZE = 24;
    static final int SETTINGS_SEARCH_Y = 50;
    static final int SETTINGS_LIST_X = 18;
    static final int SETTINGS_LIST_Y = 74;
    static final int SETTINGS_ROW_HEIGHT = 30;
    static final int SETTINGS_ROW_WIDTH = 198;
    static final int SETTINGS_VISIBLE_ROWS = 6;
    static final int SETTINGS_LIST_HEIGHT = SETTINGS_ROW_HEIGHT * SETTINGS_VISIBLE_ROWS;
    static final int SETTINGS_SCROLL_REGION_WIDTH = 205;
    static final int SETTINGS_SCROLLBAR_X = 220;
    static final int SETTINGS_DETAIL_X = 244;
    static final int SETTINGS_DETAIL_WIDTH = 208;
    static final int SETTINGS_BULK_Y = 50;
    static final int SETTINGS_BULK_ALL_X = SETTINGS_DETAIL_X;
    static final int SETTINGS_BULK_ALL_WIDTH = 100;
    static final int SETTINGS_BULK_TAG_X = 350;
    static final int SETTINGS_BULK_TAG_WIDTH = 102;
    static final int SETTINGS_TAG_INPUT_Y = 78;
    static final int SETTINGS_IDENTITY_Y = 104;
    static final int SETTINGS_IDENTITY_HEIGHT = 28;
    static final int SETTINGS_MODE_Y = 137;
    static final int SETTINGS_SAVE_Y = 245;
    static final int SETTINGS_LIMIT_INPUT_Y = 193;
    static final int SETTINGS_HELP_Y = 258;
    static final int SETTINGS_BACK_Y = 6;
    static final int SETTINGS_BACK_X = 382;
    static final int SETTINGS_BACK_WIDTH = 70;
    static final int DETAIL_X = 218;
    static final int DETAIL_Y = 282 + MAIN_LOWER_SHIFT + MAIN_PRODUCT_SHIFT;
    static final int DETAIL_WIDTH = 234;
    static final int DETAIL_HEIGHT = 84;
    static final int DETAIL_LINE_CHARACTERS = 32;
    static final int DETAIL_VISIBLE_LINES = 4;
    static final int SETTINGS_NAME_VISIBLE_LINES = 2;
    static final int DETAIL_IDENTITY_VISIBLE_LINES = 2;
    static final int MAIN_SETTINGS_BUTTON_X = 218;
    static final int MAIN_SETTINGS_BUTTON_Y = 373 + MAIN_LOWER_SHIFT + MAIN_PRODUCT_SHIFT;
    static final int MAIN_SETTINGS_BUTTON_WIDTH = 230;
    static final int MAIN_SETTINGS_BUTTON_HEIGHT = 22;
    static final int REPLACEMENT_QI_BUTTON_X = 18;
    static final int REPLACEMENT_QI_BUTTON_Y = 296;
    static final int REPLACEMENT_QI_BUTTON_WIDTH = MAIN_WIDTH - 36;
    static final int REPLACEMENT_QI_BUTTON_HEIGHT = 22;
    static final int PRODUCT_SUMMARY_Y = 263 + MAIN_LOWER_SHIFT + MAIN_PRODUCT_SHIFT;
    static final int PRODUCT_PAGE_Y = GRID_Y + 2;
    static final int PRODUCT_HELP_Y = GRID_Y + 22;
    static final int PRODUCT_HELP_HEIGHT = 60;

    private OreProcessingHubUiLayout() {
    }

    static int settingsRowY(int visibleRow) {
        return SETTINGS_LIST_Y + visibleRow * SETTINGS_ROW_HEIGHT;
    }

    static SettingsLayout settingsLayout(float scale, int fontLineHeight, boolean showTag) {
        float safeScale = Float.isFinite(scale) && scale > 0 ? scale : 1;
        int inputPixels = Math.max(18, Math.round(18 * safeScale));
        int inputHeight = (int) Math.ceil(inputPixels / safeScale);
        int lineHeight = (int) Math.ceil(Math.max(1, fontLineHeight) / safeScale);
        int controlHeight = Math.max(22, lineHeight + 12);
        int listY = Math.max(SETTINGS_LIST_Y, SETTINGS_SEARCH_Y + inputHeight + 6);
        int rowHeight = Math.max(SETTINGS_ROW_HEIGHT, lineHeight + 6);
        int listHeight = rowHeight * SETTINGS_VISIBLE_ROWS;
        int tagY = Math.max(SETTINGS_TAG_INPUT_Y, SETTINGS_BULK_Y + controlHeight + 6);
        int identityY = Math.max(SETTINGS_IDENTITY_Y,
                showTag ? tagY + inputHeight + 8 : SETTINGS_BULK_Y + controlHeight + 8);
        int identityHeight = Math.max(SETTINGS_IDENTITY_HEIGHT, lineHeight + 4);
        int modeY = identityY + identityHeight + 5;
        int labelY = modeY + controlHeight + 8;
        int limitY = Math.max(SETTINGS_LIMIT_INPUT_Y, labelY + lineHeight + 8);
        int saveY = Math.max(SETTINGS_SAVE_Y, limitY + inputHeight + 12);
        int infoY = saveY + controlHeight + 12;
        int helpY = listY + listHeight + 8;
        return new SettingsLayout(inputPixels, controlHeight, listY, rowHeight, listHeight,
                tagY, identityY, identityHeight,
                modeY, labelY, limitY, saveY, infoY, Math.max(1, MAIN_HEIGHT - 18 - infoY),
                helpY, Math.max(1, MAIN_HEIGHT - 18 - helpY));
    }

    record SettingsLayout(int inputPixels, int controlHeight, int listY, int rowHeight, int listHeight,
                          int tagInputY,
                          int identityY, int identityHeight, int modeY, int limitLabelY,
                          int limitInputY, int saveY, int infoY, int infoHeight,
                          int helpY, int helpHeight) {
        int rowY(int visibleRow) {
            return listY + visibleRow * rowHeight;
        }
    }

    static ProductLayout productLayout(float scale, int fontLineHeight) {
        float safeScale = Float.isFinite(scale) && scale > 0 ? scale : 1;
        int lineHeight = (int) Math.ceil(Math.max(1, fontLineHeight) / safeScale);
        int pageY = Math.max(PRODUCT_PAGE_Y, PRODUCT_SUMMARY_Y + lineHeight + 4);
        int helpY = Math.max(PRODUCT_HELP_Y, pageY + lineHeight + 4);
        int identityHeight = Math.max(25, lineHeight);
        int identityY = DETAIL_Y + 5;
        int quantityY = identityY + identityHeight + 4;
        return new ProductLayout(pageY, helpY,
                Math.min(PRODUCT_HELP_HEIGHT, Math.max(1, MAIN_SETTINGS_BUTTON_Y - 4 - helpY)),
                identityY, identityHeight, quantityY,
                Math.max(1, DETAIL_Y + DETAIL_HEIGHT - 4 - quantityY));
    }

    record ProductLayout(int pageY, int helpY, int helpHeight, int identityY, int identityHeight,
                         int quantityY, int quantityHeight) {
    }

    static int maxSettingsOffset(int itemCount) {
        return Math.max(0, itemCount - SETTINGS_VISIBLE_ROWS);
    }

    static int maxTextScrollOffset(int lineCount, int visibleLines) {
        return Math.max(0, lineCount - Math.max(1, visibleLines));
    }

    static boolean isSupportedProcessingCell(String itemId) {
        return "dysoncubeproject_addon:dyson_storage_cell".equals(itemId)
                || "dysoncubeproject_addon:dyson_exact_storage_cell".equals(itemId);
    }

    static int playerInventoryIndexForVisualSlot(int visualSlot) {
        if (visualSlot < 0 || visualSlot >= PICKER_GRID_COLUMNS * PICKER_GRID_ROWS) return -1;
        return visualSlot < 27 ? visualSlot + 9 : visualSlot - 27;
    }

    static int playerInventoryIndexAt(int x, int y) {
        for (int visualSlot = 0; visualSlot < PICKER_GRID_COLUMNS * PICKER_GRID_ROWS; visualSlot++) {
            int slotX = PICKER_GRID_X + visualSlot % PICKER_GRID_COLUMNS * PICKER_SLOT_SPACING;
            int slotY = PICKER_GRID_Y + visualSlot / PICKER_GRID_COLUMNS * PICKER_SLOT_SPACING;
            if (x >= slotX && x < slotX + PICKER_SLOT_SIZE
                    && y >= slotY && y < slotY + PICKER_SLOT_SIZE) {
                return playerInventoryIndexForVisualSlot(visualSlot);
            }
        }
        return -1;
    }

    static int stageIndexAt(int x, int y) {
        if (y < STAGE_Y || y >= STAGE_Y + STAGE_HEIGHT) return -1;
        for (int stage = 0; stage < STAGE_COUNT; stage++) {
            int stageX = STAGE_X + stage * STAGE_SPACING;
            if (x >= stageX && x < stageX + STAGE_WIDTH) return stage;
        }
        return -1;
    }

    static int gridRenderedWidth() {
        return (GRID_COLUMNS - 1) * CELL_SIZE + 22;
    }

    static int gridRenderedHeight() {
        return (GRID_ROWS - 1) * CELL_SIZE + 22;
    }

    static boolean insideProductDetailsInteraction(int x, int y) {
        int left = GRID_X + gridRenderedWidth();
        int right = DETAIL_X + DETAIL_WIDTH;
        int top = GRID_Y;
        int bottom = GRID_Y + gridRenderedHeight();
        return x >= left && x < right && y >= top && y < bottom;
    }
}
