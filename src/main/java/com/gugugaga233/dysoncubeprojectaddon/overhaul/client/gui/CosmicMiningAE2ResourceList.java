package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class CosmicMiningAE2ResourceList<T> {
    private final int visibleRows;
    private final Map<T, String> searchIndex = new LinkedHashMap<>();
    private List<T> filtered = List.of();
    private String query = "";
    private int offset;
    private T selected;

    CosmicMiningAE2ResourceList(int visibleRows) {
        this.visibleRows = Math.max(1, visibleRows);
    }

    void replace(Collection<Entry<T>> entries) {
        T anchor = offset < filtered.size() ? filtered.get(offset) : null;
        searchIndex.clear();
        for (Entry<T> entry : entries) {
            searchIndex.putIfAbsent(entry.id(), normalize(entry.id() + " "
                    + entry.localizedName() + " " + entry.englishName() + " " + entry.chineseName()));
        }
        refilter();
        if (anchor != null && filtered.contains(anchor)) offset = filtered.indexOf(anchor);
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
        List<T> matches = new ArrayList<>();
        searchIndex.forEach((id, haystack) -> {
            for (String term : terms) if (!haystack.contains(term)) return;
            matches.add(id);
        });
        filtered = List.copyOf(matches);
        if (selected != null && !filtered.contains(selected)) selected = null;
        clampOffset();
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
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
        offset = Math.max(0, Math.min(offset, Math.max(0, filtered.size() - visibleRows)));
    }

    void select(T id) {
        selected = id != null && filtered.contains(id) ? id : null;
    }

    T selected() { return selected; }
    String query() { return query; }
    int offset() { return offset; }
    int visibleRows() { return visibleRows; }
    int maxOffset() { return Math.max(0, filtered.size() - visibleRows); }
    int total() { return searchIndex.size(); }
    List<T> filtered() { return filtered; }

    record Entry<T>(T id, String localizedName, String englishName, String chineseName) { }
}
