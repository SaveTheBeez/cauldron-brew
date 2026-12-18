package com.cauldronbrew;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionContents;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every potion the cauldron can make and which ingredient turns which potion into which: worked out from the potion recipes (vanilla's,
 * other mods' and data pack ones), so the recipe book can show the way to a potion and the cauldron can follow a chosen recipe.
 */
public final class PotionGraph {
    public static final ResourceLocation WATER = ResourceLocation.withDefaultNamespace("water");

    public record Edge(ResourceLocation from, ResourceLocation to, Item ingredient) {
    }

    /** One graph for each potion-brewing registry (the server's and the client's), rebuilt when the data pack recipes change. */
    private static final Map<PotionBrewing, PotionGraph> CACHE = new java.util.WeakHashMap<>();
    private final int version = CauldronRecipes.version();

    private final Map<ResourceLocation, List<Edge>> out = new HashMap<>();
    private final Map<ResourceLocation, List<Edge>> in = new HashMap<>();
    private final Map<ResourceLocation, Map<ResourceLocation, Integer>> distances = new HashMap<>();

    public static synchronized PotionGraph get(PotionBrewing brewing) {
        PotionGraph graph = CACHE.get(brewing);
        if (graph == null || graph.version != CauldronRecipes.version()) {
            graph = new PotionGraph(brewing);
            CACHE.put(brewing, graph);
        }
        return graph;
    }

    private PotionGraph(PotionBrewing brewing) {
        boolean everything = CauldronRecipes.hasEntries();
        List<Item> candidates = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (everything || brewing.isIngredient(new ItemStack(item))) {
                candidates.add(item);
            }
        }
        for (Holder.Reference<Potion> potion : BuiltInRegistries.POTION.holders().toList()) {
            ResourceLocation from = potion.key().location();
            if (isDud(potion)) {
                continue;
            }
            ItemStack bottle = PotionContents.createItemStack(Items.POTION, potion);
            Set<ResourceLocation> seen = new LinkedHashSet<>();
            for (Item item : candidates) {
                ItemStack result = CauldronRecipes.step(brewing, bottle, new ItemStack(item));
                if (result == null || !result.is(Items.POTION)) {
                    continue;
                }
                Holder<Potion> made = result.getOrDefault(net.minecraft.core.component.DataComponents.POTION_CONTENTS, PotionContents.EMPTY)
                        .potion().orElse(null);
                if (made == null || isDud(made) || !(made instanceof Holder.Reference<Potion> ref)) {
                    continue;
                }
                ResourceLocation to = ref.key().location();
                if (!to.equals(from) && seen.add(to)) { // The first ingredient found for each way is the one shown.
                    Edge edge = new Edge(from, to, item);
                    out.computeIfAbsent(from, key -> new ArrayList<>()).add(edge);
                    in.computeIfAbsent(to, key -> new ArrayList<>()).add(edge);
                }
            }
        }
    }

    private static boolean isDud(Holder<Potion> potion) {
        return potion.unwrapKey().map(key -> key.location().getNamespace().equals("minecraft")
                && (key.location().getPath().equals("mundane") || key.location().getPath().equals("thick"))).orElse(false);
    }

    /** Every potion that can be made starting from water, but water itself. */
    public Set<ResourceLocation> reachable() {
        Set<ResourceLocation> found = new LinkedHashSet<>();
        ArrayDeque<ResourceLocation> queue = new ArrayDeque<>();
        queue.add(WATER);
        found.add(WATER);
        while (!queue.isEmpty()) {
            for (Edge edge : out.getOrDefault(queue.poll(), List.of())) {
                if (found.add(edge.to())) {
                    queue.add(edge.to());
                }
            }
        }
        found.remove(WATER);
        return found;
    }

    /** How many steps from each potion to {@code target}. */
    private Map<ResourceLocation, Integer> distancesTo(ResourceLocation target) {
        return distances.computeIfAbsent(target, goal -> {
            Map<ResourceLocation, Integer> far = new HashMap<>();
            ArrayDeque<ResourceLocation> queue = new ArrayDeque<>();
            far.put(goal, 0);
            queue.add(goal);
            while (!queue.isEmpty()) {
                ResourceLocation at = queue.poll();
                for (Edge edge : in.getOrDefault(at, List.of())) {
                    if (far.putIfAbsent(edge.from(), far.get(at) + 1) == null) {
                        queue.add(edge.from());
                    }
                }
            }
            return far;
        });
    }

    /** Steps from {@code from} to {@code target}, or null when there is no way. */
    public Integer distance(ResourceLocation from, ResourceLocation target) {
        return distancesTo(target).get(from);
    }

    /** The ingredient to add to {@code from} to get closer to {@code target}; null when there is none. */
    public Item next(ResourceLocation from, ResourceLocation target) {
        Integer here = distance(from, target);
        if (here == null || here == 0) {
            return null;
        }
        for (Edge edge : out.getOrDefault(from, List.of())) {
            Integer there = distance(edge.to(), target);
            if (there != null && there == here - 1) {
                return edge.ingredient();
            }
        }
        return null;
    }

    /** The ingredients, in order, from water to {@code target}; empty when there is no way. */
    public List<Item> route(ResourceLocation target) {
        List<Item> steps = new ArrayList<>();
        ResourceLocation at = WATER;
        Integer left = distance(at, target);
        if (left == null) {
            return steps;
        }
        while (left > 0) {
            for (Edge edge : out.getOrDefault(at, List.of())) {
                Integer there = distance(edge.to(), target);
                if (there != null && there == left - 1) {
                    steps.add(edge.ingredient());
                    at = edge.to();
                    left = there;
                    break;
                }
            }
        }
        return steps;
    }
}
