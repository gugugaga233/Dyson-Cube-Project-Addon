package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.stacks.AEItemKey;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal.Order;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal.Stage;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

public final class CookingOrderPage {
    public static final int PAGE_SIZE = 6;
    public static final int MAX_JSON_LENGTH = 30_000;
    public static final int MAX_FIELD_LENGTH = 4096;
    private static final int PAGE_BUDGET = 24_000;
    private static final Gson JSON = new Gson();
    private static final Set<String> ERROR_STATUSES = Set.of("network", "invalid", "busy");
    private static final Set<String> RESPONSE_FIELDS = Set.of("id", "status", "page", "pages", "total", "rows");
    private static final Set<String> ROW_FIELDS = Set.of("id", "item", "amount", "remaining", "state",
            "machineDimension", "machinePosition");

    private CookingOrderPage() {
    }

    static View prepare(List<Order> pending, UUID owner, UUID terminal, int requestedPage) {
        if (requestedPage < 0) throw new IllegalArgumentException("invalid cooking order page");
        List<List<Order>> pages = new ArrayList<>();
        List<List<Row>> rowsByPage = new ArrayList<>();
        List<Order> currentOrders = new ArrayList<>();
        List<Row> currentRows = new ArrayList<>();
        Set<UUID> orderIds = new HashSet<>();
        int currentLength = 0;
        for (Order order : pending) {
            if (order == null || !order.owner().equals(owner) || !order.terminal().equals(terminal)
                    || !order.stage().pending() || !orderIds.add(order.id())) {
                throw new IllegalArgumentException("invalid pending cooking order");
            }
            Row row = new Row(order.id().toString(), order.output().toString(),
                    BatchPlanPreview.count(order.outputAmount()), BatchPlanPreview.count(order.remainingOutput()),
                    order.stage().name(), order.machineDimension().toString(), order.machinePosition());
            if (!valid(row)) throw new IllegalArgumentException("cooking order exceeds display field budget");
            int rowLength = JSON.toJson(row).length();
            if (!currentRows.isEmpty() && (currentRows.size() == PAGE_SIZE
                    || currentLength + rowLength > PAGE_BUDGET)) {
                pages.add(List.copyOf(currentOrders));
                rowsByPage.add(List.copyOf(currentRows));
                currentOrders.clear();
                currentRows.clear();
                currentLength = 0;
            }
            if (rowLength > PAGE_BUDGET) throw new IllegalArgumentException("cooking order exceeds page budget");
            currentOrders.add(order);
            currentRows.add(row);
            currentLength += rowLength;
        }
        if (!currentRows.isEmpty() || pages.isEmpty()) {
            pages.add(List.copyOf(currentOrders));
            rowsByPage.add(List.copyOf(currentRows));
        }
        int selectedPage = Math.min(requestedPage, pages.size() - 1);
        return new View(selectedPage, pages.size(), pending.size(),
                pages.get(selectedPage), rowsByPage.get(selectedPage));
    }

    static String encode(String id, View view) {
        String json = JSON.toJson(new Response(id, "ready", view.page(), view.pages(),
                view.total(), view.rows()));
        if (json.length() > MAX_JSON_LENGTH) throw new IllegalArgumentException("cooking order page exceeds payload budget");
        return json;
    }

    public static String error(String status) {
        String safeStatus = status != null && ERROR_STATUSES.contains(status) ? status : "invalid";
        return JSON.toJson(new Response("", safeStatus, 0, 1, 0, List.of()));
    }

    public static Response decode(String json) {
        if (json == null || json.isBlank() || json.length() > MAX_JSON_LENGTH) return null;
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            reader.setLenient(false);
            JsonObject encoded = readObject(reader, false);
            if (reader.peek() != JsonToken.END_DOCUMENT) return null;
            Response response = JSON.fromJson(encoded, Response.class);
            if (response == null || response.status() == null || response.id() == null
                    || response.rows() == null || response.rows().size() > PAGE_SIZE
                    || response.page() < 0 || response.pages() < 1 || response.page() >= response.pages()
                    || response.total() < response.rows().size()
                    || response.rows().stream().map(Row::id).distinct().count() != response.rows().size()
                    || response.rows().stream().anyMatch(row -> !valid(row))
                    || response.rows().stream().mapToInt(row -> JSON.toJson(row).length()).sum()
                    > PAGE_BUDGET) return null;
            if (response.status().equals("ready")) {
                if (!uuid(response.id()) || response.total() == 0
                        && (!response.rows().isEmpty() || response.page() != 0 || response.pages() != 1)
                        || response.total() > 0 && (response.rows().isEmpty()
                        || response.pages() > response.total()
                        || response.pages() < (response.total() + PAGE_SIZE - 1L) / PAGE_SIZE
                        || response.total() < response.rows().size() + response.pages() - 1L
                        || response.total() > response.rows().size() + (response.pages() - 1L) * PAGE_SIZE)) return null;
            } else if (!ERROR_STATUSES.contains(response.status()) || !response.id().isEmpty()
                    || response.total() != 0 || !response.rows().isEmpty()
                    || response.page() != 0 || response.pages() != 1) {
                return null;
            }
            return response;
        } catch (IOException | RuntimeException invalid) {
            return null;
        }
    }

    private static JsonObject readObject(JsonReader reader, boolean row) throws IOException {
        Set<String> expected = row ? ROW_FIELDS : RESPONSE_FIELDS;
        Set<String> seen = new HashSet<>();
        JsonObject object = new JsonObject();
        reader.beginObject();
        while (reader.hasNext()) {
            String name = reader.nextName();
            if (!expected.contains(name) || !seen.add(name)) throw new IllegalArgumentException("invalid order field");
            if (!row && name.equals("rows")) {
                JsonArray rows = new JsonArray();
                reader.beginArray();
                while (reader.hasNext()) {
                    if (rows.size() >= PAGE_SIZE) throw new IllegalArgumentException("too many order rows");
                    rows.add(readObject(reader, true));
                }
                reader.endArray();
                object.add(name, rows);
            } else if (row && name.equals("machinePosition")) {
                if (reader.peek() != JsonToken.NUMBER) throw new IllegalArgumentException("invalid machine position");
                object.addProperty(name, Long.parseLong(reader.nextString()));
            } else if (!row && Set.of("page", "pages", "total").contains(name)) {
                if (reader.peek() != JsonToken.NUMBER) throw new IllegalArgumentException("invalid page count");
                object.addProperty(name, Integer.parseInt(reader.nextString()));
            } else {
                if (reader.peek() != JsonToken.STRING) throw new IllegalArgumentException("invalid order text");
                object.addProperty(name, reader.nextString());
            }
        }
        reader.endObject();
        if (!seen.equals(expected)) throw new IllegalArgumentException("missing order field");
        return object;
    }

    private static boolean valid(Row row) {
        if (row == null || !uuid(row.id()) || !field(row.item()) || !field(row.amount())
                || !field(row.remaining()) || row.state() == null || row.state().length() > 32
                || !resource(row.item()) || !resource(row.machineDimension())) return false;
        try {
            return Stage.valueOf(row.state()).pending();
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private static boolean resource(String value) {
        if (!field(value)) return false;
        try {
            ResourceLocation parsed = ResourceLocation.tryParse(value);
            return parsed != null && !parsed.getNamespace().isEmpty() && !parsed.getPath().isEmpty()
                    && parsed.toString().equals(value);
        } catch (RuntimeException invalid) {
            return false;
        }
    }

    private static boolean field(String value) {
        return value != null && !value.isBlank() && value.length() <= MAX_FIELD_LENGTH;
    }

    private static boolean uuid(String value) {
        if (value == null || value.length() != 36) return false;
        try {
            UUID parsed = UUID.fromString(value);
            return parsed.toString().equals(value)
                    && (parsed.getMostSignificantBits() != 0L || parsed.getLeastSignificantBits() != 0L);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    record View(int page, int pages, int total, List<Order> orders, List<Row> rows) {
    }

    public record Response(String id, String status, int page, int pages, int total, List<Row> rows) {
        public Response {
            if (rows != null) rows = List.copyOf(rows);
        }
    }

    public record Row(String id, String item, String amount, String remaining, String state,
                      String machineDimension, long machinePosition) {
        public AEItemKey key() {
            if (!resource(item)) return null;
            try {
                return BatchItemIdentity.resolve(ResourceLocation.tryParse(item));
            } catch (RuntimeException invalid) {
                return null;
            }
        }
    }
}
