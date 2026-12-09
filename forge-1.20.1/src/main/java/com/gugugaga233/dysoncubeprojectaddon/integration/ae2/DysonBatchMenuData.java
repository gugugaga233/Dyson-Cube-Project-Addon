package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import java.util.List;

public record DysonBatchMenuData(String view, String snapshot, String status, int page, int pages,
                                 boolean ready, List<Row> rows, Request request) {
    public record Request(String output, String amount) {
    }

    public record Material(String needed, String available, String missing, String craftable, boolean shortage) {
    }

    public record Row(String item, String text, Material material) {
        public Row(String item, String text) {
            this(item, text, null);
        }
    }
}
