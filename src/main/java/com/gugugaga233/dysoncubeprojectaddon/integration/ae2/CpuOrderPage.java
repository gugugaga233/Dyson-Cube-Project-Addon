package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import com.google.gson.Gson;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class CpuOrderPage {
    public static final int PAGE_SIZE = 6;
    public static final int MAX_JSON_LENGTH = 30_000;
    private static final int MAX_NAME_LENGTH = 1024;
    private static final int MAX_AMOUNT_LENGTH = 2048;
    private static final Gson JSON = new Gson();

    private CpuOrderPage() {
    }

    static String encode(String id, int page, int pages, int total, List<Row> rows) {
        String encoded = JSON.toJson(new Response(id, "ready", page, pages, total, rows));
        if (encoded.length() > MAX_JSON_LENGTH || decode(encoded) == null) {
            throw new IllegalArgumentException("CPU order page exceeds display budget");
        }
        return encoded;
    }

    public static String error(String status) {
        return JSON.toJson(new Response("", status, 0, 1, 0, List.of()));
    }

    public static Response decode(String json) {
        if (json == null || json.isBlank() || json.length() > MAX_JSON_LENGTH) return null;
        try {
            Response response = JSON.fromJson(json, Response.class);
            if (response == null || response.status() == null || response.id() == null
                    || response.rows() == null || response.rows().size() > PAGE_SIZE
                    || response.page() < 0 || response.pages() < 1 || response.page() >= response.pages()
                    || response.total() < response.rows().size()) return null;
            if (!response.status().equals("ready")) {
                return List.of("network", "invalid", "busy", "limit").contains(response.status())
                        && response.id().isEmpty() && response.page() == 0 && response.pages() == 1
                        && response.total() == 0 && response.rows().isEmpty() ? response : null;
            }
            if (!uuid(response.id()) || response.pages() != Math.max(1,
                    (response.total() + (long) PAGE_SIZE - 1) / PAGE_SIZE)
                    || response.rows().size() != Math.min(PAGE_SIZE,
                    response.total() - (long) response.page() * PAGE_SIZE)) return null;
            Set<String> identities = new HashSet<>();
            for (Row row : response.rows()) {
                if (row == null || !uuid(row.cpu()) || !uuid(row.id())
                        || !text(row.cpuName(), MAX_NAME_LENGTH) || !text(row.itemName(), MAX_NAME_LENGTH)
                        || !text(row.amount(), MAX_AMOUNT_LENGTH)
                        || !identities.add(row.cpu() + "|" + row.id())) return null;
            }
            return response;
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private static boolean text(String value, int maximum) {
        return value != null && !value.isBlank() && value.length() <= maximum;
    }

    private static boolean uuid(String value) {
        return value != null && value.length() == 36 && UUID.fromString(value).toString().equals(value);
    }

    public record Response(String id, String status, int page, int pages, int total, List<Row> rows) {
        public Response {
            if (rows != null) rows = List.copyOf(rows);
        }
    }

    public record Row(String cpu, String id, String cpuName, String itemName, String amount,
                      boolean suspended, boolean cancellable) {
    }
}
