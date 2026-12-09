package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.RandomBooleanFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleRandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

final class NaturalResourceFeatureScan {
    private final Consumer<ConfiguredFeature<?, ?>> visitor;
    private final Set<PlacedFeature> visitedPlacements = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<ConfiguredFeature<?, ?>> visitedFeatures = Collections.newSetFromMap(new IdentityHashMap<>());
    private final ArrayDeque<PlacedFeature> pending = new ArrayDeque<>();

    NaturalResourceFeatureScan(Consumer<ConfiguredFeature<?, ?>> visitor) {
        this.visitor = visitor;
    }

    void scan(PlacedFeature root) {
        pending.addLast(root);
        while (!pending.isEmpty()) {
            PlacedFeature placed = pending.removeFirst();
            if (!visitedPlacements.add(placed) || !NaturalResourcePlacement.allowsScan(placed)) continue;
            ConfiguredFeature<?, ?> configured = placed.feature().value();
            if (!visitedFeatures.add(configured)) continue;
            visitor.accept(configured);
            enqueueChildren(configured);
        }
    }

    private void enqueueChildren(ConfiguredFeature<?, ?> configured) {
        Object config = configured.config();
        if (configured.feature() == Feature.RANDOM_SELECTOR && config instanceof RandomFeatureConfiguration selector) {
            for (var choice : selector.features) {
                if (choice.chance > 0) pending.addLast(choice.feature.value());
                if (choice.chance >= 1) return;
            }
            pending.addLast(selector.defaultFeature.value());
        } else if (configured.feature() == Feature.SIMPLE_RANDOM_SELECTOR
                && config instanceof SimpleRandomFeatureConfiguration selector) {
            selector.features.forEach(child -> pending.addLast(child.value()));
        } else if (configured.feature() == Feature.RANDOM_BOOLEAN_SELECTOR
                && config instanceof RandomBooleanFeatureConfiguration selector) {
            pending.addLast(selector.featureTrue.value());
            pending.addLast(selector.featureFalse.value());
        } else {
            try (var children = configured.config().getFeatures()) {
                children.forEach(child -> pending.addLast(new PlacedFeature(Holder.direct(child), List.of())));
            }
        }
    }
}
