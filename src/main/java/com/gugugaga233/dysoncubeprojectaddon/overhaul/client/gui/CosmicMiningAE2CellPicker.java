package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

final class CosmicMiningAE2CellPicker {
    static final int VISIBLE_ROWS = 8;
    private List<Entry> candidates = List.of();
    private List<Entry> filtered = List.of();
    private String query = "";
    private int offset;

    void replace(Collection<Entry> entries) {
        AE2StorageCellTarget anchor = offset < filtered.size() ? filtered.get(offset).target() : null;
        candidates = List.copyOf(entries);
        refilter();
        if (anchor != null) {
            for (int index = 0; index < filtered.size(); index++) {
                if (filtered.get(index).target().equals(anchor)) {
                    offset = index;
                    break;
                }
            }
        }
        clampOffset();
    }

    void setQuery(String value) {
        String next = value == null ? "" : value;
        if (query.equals(next)) return;
        query = next;
        offset = 0;
        refilter();
    }

    private void refilter() {
        String normalized = normalize(query).strip();
        String[] terms = normalized.isEmpty() ? new String[0] : normalized.split("\\s+");
        List<Entry> matches = new ArrayList<>();
        for (Entry entry : candidates) {
            boolean matchesQuery = true;
            for (String term : terms) {
                if (!entry.searchText().contains(term)) {
                    matchesQuery = false;
                    break;
                }
            }
            if (matchesQuery) matches.add(entry);
        }
        filtered = List.copyOf(matches);
        clampOffset();
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    void scroll(int delta) {
        offset += delta;
        clampOffset();
    }

    void scrollToFraction(double fraction) {
        if (!Double.isFinite(fraction)) return;
        offset = (int) Math.round(Math.max(0.0D, Math.min(1.0D, fraction)) * maxOffset());
    }

    private void clampOffset() {
        offset = Math.max(0, Math.min(offset, maxOffset()));
    }

    Selection selectionAt(int row, ResourceKind kind) {
        int index = offset + row;
        if (row < 0 || row >= VISIBLE_ROWS || index >= filtered.size()) return null;
        return new Selection(actionFor(kind), filtered.get(index).target().encode());
    }

    static String actionFor(ResourceKind kind) {
        return switch (kind) {
            case MINED_ITEM -> "ae2_cell_mined_item";
            case PROCESSED_ITEM -> "ae2_cell_processed_item";
            case FLUID -> "ae2_cell_fluid";
        };
    }

    AE2StorageCellTarget targetAt(int row) {
        int index = offset + row;
        return row < 0 || row >= VISIBLE_ROWS || index >= filtered.size()
                ? null : filtered.get(index).target();
    }

    int offset() { return offset; }
    int total() { return candidates.size(); }
    int filteredCount() { return filtered.size(); }
    int maxOffset() { return Math.max(0, filtered.size() - VISIBLE_ROWS); }
    List<Entry> filtered() { return filtered; }
    String query() { return query; }

    enum ResourceKind { MINED_ITEM, PROCESSED_ITEM, FLUID }

    static final class Entry {
        private final AE2StorageCellTarget target;
        private final String searchText;

        Entry(AE2StorageCellTarget target, String localizedName, String englishName, String chineseName) {
            this.target = target;
            this.searchText = normalize(target.itemId() + " " + localizedName + " "
                    + englishName + " " + chineseName);
        }

        AE2StorageCellTarget target() { return target; }
        String searchText() { return searchText; }
    }

    record Selection(String action, String encodedTarget) { }
}
