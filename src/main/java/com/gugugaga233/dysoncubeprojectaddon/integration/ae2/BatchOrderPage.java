package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.stacks.AEItemKey;
import com.google.gson.Gson;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Request;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.State;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

public final class BatchOrderPage {
    public static final int PAGE_SIZE = 6;
    public static final int MAX_JSON_LENGTH = 30_000;
    public static final int MAX_FIELD_LENGTH = 4096;
    private static final int PAGE_BUDGET = 24_000;
    private static final Gson JSON = new Gson();

    private BatchOrderPage() {
    }

    static View prepare(List<Request> pending, int requestedPage) {
        if (requestedPage < 0) throw new IllegalArgumentException("invalid order page");
        List<List<Row>> pages = new ArrayList<>();
        List<List<Request>> requests = new ArrayList<>();
        List<Row> currentRows = new ArrayList<>();
        List<Request> currentRequests = new ArrayList<>();
        int currentLength = 0;
        for (Request request : pending) {
            Row row = new Row(request.id().toString(), request.output().toString(),
                    BatchPlanPreview.count(request.requested()), request.state().name(),
                    BatchPlanPreview.count(request.remaining().getOrDefault(
                            request.output(), CraftingQuantity.zero())),
                    request.remaining().size(), request.escrow().size());
            if (!valid(row)) throw new IllegalArgumentException("order exceeds display field budget");
            int rowLength = JSON.toJson(row).length();
            if (!currentRows.isEmpty() && (currentRows.size() == PAGE_SIZE
                    || currentLength + rowLength > PAGE_BUDGET)) {
                pages.add(List.copyOf(currentRows));
                requests.add(List.copyOf(currentRequests));
                currentRows.clear();
                currentRequests.clear();
                currentLength = 0;
            }
            if (rowLength > PAGE_BUDGET) throw new IllegalArgumentException("order exceeds page budget");
            currentRows.add(row);
            currentRequests.add(request);
            currentLength += rowLength;
        }
        if (!currentRows.isEmpty() || pages.isEmpty()) {
            pages.add(List.copyOf(currentRows));
            requests.add(List.copyOf(currentRequests));
        }
        int selectedPage = Math.min(requestedPage, pages.size() - 1);
        return new View(selectedPage, pages.size(), pending.size(),
                requests.get(selectedPage), pages.get(selectedPage));
    }

    static String encode(String id, View view) {
        String json = JSON.toJson(new Response(id, "ready", view.page(), view.pages(),
                view.total(), view.rows()));
        if (json.length() > MAX_JSON_LENGTH) throw new IllegalArgumentException("order page exceeds payload budget");
        return json;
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
                    || response.total() < response.rows().size()
                    || response.rows().stream().map(Row::id).distinct().count() != response.rows().size()
                    || response.rows().stream().anyMatch(row -> !valid(row))) return null;
            if (response.status().equals("ready")) {
                if (!uuid(response.id()) || response.total() == 0
                        && (!response.rows().isEmpty() || response.page() != 0 || response.pages() != 1)
                        || response.total() > 0 && (response.rows().isEmpty()
                        || response.pages() > response.total())) return null;
            } else if (!List.of("network", "invalid", "busy").contains(response.status())
                    || !response.id().isEmpty() || response.total() != 0
                    || !response.rows().isEmpty() || response.page() != 0 || response.pages() != 1) {
                return null;
            }
            return response;
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private static boolean valid(Row row) {
        if (row == null || !uuid(row.id()) || !field(row.item()) || !field(row.amount())
                || !field(row.remaining()) || row.state() == null || row.state().length() > 32
                || row.outputKinds() < 0 || row.refundKinds() < 0) return false;
        ResourceLocation item = ResourceLocation.tryParse(row.item());
        if (item == null || item.getPath().isEmpty()) return false;
        return State.valueOf(row.state()).pending();
    }

    private static boolean field(String value) {
        return value != null && !value.isBlank() && value.length() <= MAX_FIELD_LENGTH;
    }

    private static boolean uuid(String value) {
        return value != null && value.length() == 36 && UUID.fromString(value).toString().equals(value);
    }

    record View(int page, int pages, int total, List<Request> requests, List<Row> rows) {
    }

    public record Response(String id, String status, int page, int pages, int total, List<Row> rows) {
        public Response {
            if (rows != null) rows = List.copyOf(rows);
        }
    }

    public record Row(String id, String item, String amount, String state, String remaining,
                      int outputKinds, int refundKinds) {
        public AEItemKey key() {
            return BatchItemIdentity.resolve(ResourceLocation.tryParse(item));
        }
    }
}
