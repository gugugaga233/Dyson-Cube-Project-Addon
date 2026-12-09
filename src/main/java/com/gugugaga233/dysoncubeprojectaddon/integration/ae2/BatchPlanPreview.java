package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.stacks.AEItemKey;
import com.google.gson.Gson;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchMaterialPlan;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class BatchPlanPreview {
    public static final int MAX_JSON_LENGTH = 30_000;
    public static final int MAX_AGE_TICKS = 100;
    public static final int MAX_PAGE_ROWS = 24;
    private static final Gson JSON = new Gson();

    private BatchPlanPreview() {
    }

    public static Plan from(WorkbenchMaterialPlan<AEItemKey> plan) {
        List<Material> rows = plan.materials().stream().map(material -> new Material(
                BatchItemIdentity.token(material.key()).toString(), compactCount(material.needed()),
                compactCount(material.available()), compactCount(material.missing()), compactCount(material.craftable())))
                .sorted(Comparator.comparing(Material::item)).toList();
        return new Plan(plan.plan().isComplete() ? "ready" : "inputs", rows);
    }

    static String count(CraftingQuantity quantity) {
        if (quantity.isZero()) return "0";
        var value = quantity.toFluxValue();
        var finite = value.getExactEnergyLong();
        if (finite.isPresent()) return Long.toString(finite.getAsLong());
        String calculation = value.toCalculationString();
        return calculation.endsWith(" FE") ? calculation.substring(0, calculation.length() - 3) : calculation;
    }

    static String compactCount(CraftingQuantity quantity) {
        if (quantity.isZero()) return "0";
        var value = quantity.toFluxValue();
        var finite = value.getExactEnergyLong();
        if (finite.isPresent()) return Long.toString(finite.getAsLong());
        return NumberUtils.getCompactBigNumber(value);
    }

    public static Response decode(String json) {
        if (json == null || json.isBlank() || json.length() > MAX_JSON_LENGTH) return null;
        try {
            Response response = JSON.fromJson(json, Response.class);
            return response == null || response.rows() == null || response.rows().size() > MAX_PAGE_ROWS
                    || response.page() < 0 || response.pages() < 1 || response.page() >= response.pages()
                    || response.id() == null || response.output() == null || response.amount() == null
                    || response.status() == null || response.total() < response.rows().size()
                    || response.rows().stream().anyMatch(row -> row == null || row.item() == null
                    || row.item().length() > BatchItemIdentity.MAX_TOKEN_LENGTH || row.needed() == null
                    || row.available() == null || row.missing() == null || row.craftable() == null) ? null : response;
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    public static String error(String id, String output, String amount, String status) {
        return JSON.toJson(new Response(id, output, amount, status, 0, 1, 0, List.of()));
    }

    public record Plan(String status, List<Material> rows) {
        public Plan {
            rows = List.copyOf(rows);
        }

        public String page(String id, String output, String amount, int requestedPage) {
            List<List<Material>> pages = new ArrayList<>();
            List<Material> current = new ArrayList<>();
            int size = 0;
            for (Material row : rows) {
                int rowSize = JSON.toJson(row).length();
                if (!current.isEmpty() && (current.size() == MAX_PAGE_ROWS || size + rowSize > 23_000)) {
                    pages.add(List.copyOf(current));
                    current.clear();
                    size = 0;
                }
                if (rowSize > 23_000) throw new IllegalArgumentException("material preview exceeds page budget");
                current.add(row);
                size += rowSize;
            }
            if (!current.isEmpty() || pages.isEmpty()) pages.add(List.copyOf(current));
            if (requestedPage < 0 || requestedPage >= pages.size()) {
                throw new IllegalArgumentException("invalid material preview page");
            }
            String json = JSON.toJson(new Response(id, output, amount, status,
                    requestedPage, pages.size(), rows.size(), pages.get(requestedPage)));
            if (json.length() > MAX_JSON_LENGTH) throw new IllegalArgumentException("preview payload too large");
            return json;
        }
    }

    public record Response(String id, String output, String amount, String status,
                             int page, int pages, int total, List<Material> rows) {
    }

    public record Material(String item, String needed, String available, String missing, String craftable) {
        public AEItemKey key() {
            return BatchItemIdentity.resolve(net.minecraft.resources.ResourceLocation.tryParse(item));
        }
    }
}
