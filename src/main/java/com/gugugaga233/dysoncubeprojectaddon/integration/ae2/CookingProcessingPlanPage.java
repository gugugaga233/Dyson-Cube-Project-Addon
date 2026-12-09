package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.stacks.AEItemKey;
import com.google.gson.Gson;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

public final class CookingProcessingPlanPage {
    public static final int PAGE_SIZE = 5;
    public static final int MAX_JSON_LENGTH = 30_000;
    private static final int PAGE_BUDGET = 24_000;
    private static final int MAX_FIELD_LENGTH = 4096;
    private static final Gson JSON = new Gson();

    private CookingProcessingPlanPage() {
    }

    static Plan from(String output, String amount,
                     List<CookingProcessingCatalog.Choice> choices) {
        List<Row> rows = choices.stream().map(choice -> {
            var quote = choice.quote();
            String status = !quote.missingInput().isZero() ? "inputs"
                    : !quote.missingEnergyFe().isZero() ? "power"
                    : quote.quotaExceeded() ? "quota"
                    : quote.parallelExceeded() ? "parallel" : "ready";
            String machine = choice.machine().getLevel().dimension().location() + "@"
                    + choice.machine().getBlockPos().getX() + ","
                    + choice.machine().getBlockPos().getY() + ","
                    + choice.machine().getBlockPos().getZ();
            return new Row(choice.id().toString(),
                    BatchItemIdentity.token(quote.recipe().input()).toString(),
                    quote.recipe().recipeId().toString(), machine,
                    BatchPlanPreview.count(quote.inputAmount()),
                    BatchPlanPreview.count(quote.outputAmount()),
                    BatchPlanPreview.count(quote.energyRequiredFe()),
                    BatchPlanPreview.count(CraftingQuantity.from(quote.state().available())),
                    BatchPlanPreview.count(quote.missingInput()),
                    BatchPlanPreview.count(CraftingQuantity.from(quote.state().energy())),
                    BatchPlanPreview.count(quote.missingEnergyFe()),
                    BatchPlanPreview.count(CraftingQuantity.from(quote.state().parallelAvailable())),
                    BatchPlanPreview.count(CraftingQuantity.from(quote.state().permitted())), status);
        }).toList();
        return new Plan(output, amount, rows);
    }

    public static Response decode(String json) {
        if (json == null || json.isBlank() || json.length() > MAX_JSON_LENGTH) return null;
        try {
            Response response = JSON.fromJson(json, Response.class);
            if (response == null || response.id() == null || response.output() == null
                    || response.amount() == null || response.status() == null || response.rows() == null
                    || response.rows().size() > PAGE_SIZE || response.page() < 0 || response.pages() < 1
                    || response.page() >= response.pages() || response.total() < response.rows().size()
                    || response.rows().stream().map(Row::id).distinct().count() != response.rows().size()
                    || response.rows().stream().anyMatch(row -> !valid(row))) return null;
            if (response.status().equals("ready")) {
                if (!uuid(response.id()) || !resource(response.output()) || !field(response.amount())
                        || response.total() == 0 && (!response.rows().isEmpty()
                        || response.page() != 0 || response.pages() != 1)
                        || response.total() > 0 && (response.rows().isEmpty()
                        || response.pages() > response.total())) return null;
            } else if (!List.of("network", "invalid", "busy", "stale", "deferred").contains(response.status())
                    || !response.id().isEmpty() || !response.output().isEmpty()
                    || !response.amount().isEmpty() || response.total() != 0
                    || !response.rows().isEmpty() || response.page() != 0 || response.pages() != 1) return null;
            return response;
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    public static String error(String status) {
        return JSON.toJson(new Response("", "", "", status, 0, 1, 0, List.of()));
    }

    private static boolean valid(Row row) {
        if (row == null || !uuid(row.id()) || !resource(row.input()) || !resource(row.recipe())
                || !field(row.machine()) || !field(row.operations()) || !field(row.outputAmount())
                || !field(row.energy()) || !field(row.available()) || !field(row.missing())
                || !field(row.energyAvailable()) || !field(row.energyMissing())
                || !field(row.parallelAvailable()) || !field(row.permitted()) || row.status() == null
                || !List.of("ready", "inputs", "power", "quota", "parallel").contains(row.status())) return false;
        return true;
    }

    private static boolean resource(String value) {
        ResourceLocation id = value == null ? null : ResourceLocation.tryParse(value);
        return id != null && !id.getPath().isEmpty() && value.length() <= MAX_FIELD_LENGTH;
    }

    private static boolean field(String value) {
        return value != null && !value.isBlank() && value.length() <= MAX_FIELD_LENGTH;
    }

    private static boolean uuid(String value) {
        try {
            return value != null && value.length() == 36 && UUID.fromString(value).toString().equals(value);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    public record Row(String id, String input, String recipe, String machine,
                      String operations, String outputAmount, String energy, String available,
                      String missing, String energyAvailable, String energyMissing,
                      String parallelAvailable, String permitted, String status) {
        public AEItemKey inputKey() {
            return BatchItemIdentity.resolve(ResourceLocation.tryParse(input));
        }
    }

    public record Response(String id, String output, String amount, String status,
                           int page, int pages, int total, List<Row> rows) {
        public Response {
            if (rows != null) rows = List.copyOf(rows);
        }
    }

    static final class Plan {
        private final String output;
        private final String amount;
        private final List<Row> rows;

        private Plan(String output, String amount, List<Row> rows) {
            this.output = output;
            this.amount = amount;
            this.rows = List.copyOf(rows);
        }

        String page(String id, int requestedPage) {
            if (requestedPage < 0) throw new IllegalArgumentException("invalid processing-plan page");
            List<List<Row>> pages = new ArrayList<>();
            List<Row> current = new ArrayList<>();
            int size = 0;
            for (Row row : rows) {
                int rowSize = JSON.toJson(row).length();
                if (!current.isEmpty() && (current.size() == PAGE_SIZE || size + rowSize > PAGE_BUDGET)) {
                    pages.add(List.copyOf(current));
                    current.clear();
                    size = 0;
                }
                if (rowSize > PAGE_BUDGET) throw new IllegalArgumentException("processing-plan row exceeds page budget");
                current.add(row);
                size += rowSize;
            }
            if (!current.isEmpty() || pages.isEmpty()) pages.add(List.copyOf(current));
            if (requestedPage >= pages.size()) throw new IllegalArgumentException("invalid processing-plan page");
            String json = JSON.toJson(new Response(id, output, amount, "ready", requestedPage,
                    pages.size(), rows.size(), pages.get(requestedPage)));
            if (json.length() > MAX_JSON_LENGTH) throw new IllegalArgumentException("processing-plan payload too large");
            return json;
        }
    }
}
