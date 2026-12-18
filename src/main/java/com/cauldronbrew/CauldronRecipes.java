package com.cauldronbrew;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Recipes from data packs: data/&lt;namespace&gt;/cauldronbrew/recipes/&lt;name&gt;.json. They are looked at before the vanilla potion recipes,
 * so they can add a recipe, replace one or switch one off. See RECIPES.md.
 */
public final class CauldronRecipes extends SimpleJsonResourceReloadListener {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final CauldronRecipes INSTANCE = new CauldronRecipes();
    private static final ResourceLocation WATER = ResourceLocation.withDefaultNamespace("water");

    /**
     * @param input       the potion that is in the cauldron
     * @param test        what counts as the ingredient
     * @param result      the potion it becomes; null when the recipe is switched off
     * @param stirSeconds seconds to stir; 0 for random
     * @param direction   1 clockwise, -1 counter-clockwise, 0 random
     * @param waitSeconds seconds to let it settle after stirring; 0 for no settling, -1 for random (see the config)
     */
    public record Entry(ResourceLocation id, ResourceLocation input, Predicate<ItemStack> test, Holder<Potion> result,
                        int stirSeconds, int direction, int waitSeconds) {
        public boolean disabled() {
            return result == null;
        }
    }

    private static volatile List<Entry> entries = List.of();
    private static volatile int version;

    /** Goes up each time the data pack recipes are loaded. */
    public static int version() {
        return version;
    }

    public static boolean hasEntries() {
        return !entries.isEmpty();
    }

    /**
     * What this ingredient does to this potion: data pack recipes first, then the potion recipes of vanilla and other mods.
     * Null when it does nothing (or a data pack switched it off).
     */
    public static ItemStack step(net.minecraft.world.item.alchemy.PotionBrewing recipes, ItemStack potion, ItemStack ingredient) {
        Entry custom = find(potion, ingredient);
        if (custom != null) {
            return custom.disabled() ? null : PotionContents.createItemStack(potion.getItem(), custom.result());
        }
        return recipes.hasMix(potion, ingredient) ? recipes.mix(ingredient, potion) : null;
    }

    private CauldronRecipes() {
        super(new Gson(), "cauldronbrew/recipes");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        List<Entry> loaded = new ArrayList<>();
        files.forEach((id, json) -> {
            try {
                loaded.add(parse(id, GsonHelper.convertToJsonObject(json, "recipe")));
            } catch (RuntimeException e) {
                LOGGER.error("Skipping cauldron recipe {}: {}", id, e.getMessage());
            }
        });
        entries = List.copyOf(loaded);
        version++;
        LOGGER.info("Loaded {} cauldron recipes from data packs", loaded.size());
    }

    private static Entry parse(ResourceLocation id, JsonObject json) {
        ResourceLocation input = ResourceLocation.parse(GsonHelper.getAsString(json, "input"));
        if (!BuiltInRegistries.POTION.containsKey(input)) {
            throw new IllegalArgumentException("unknown potion '" + input + "'");
        }
        String ingredient = GsonHelper.getAsString(json, "ingredient");
        Predicate<ItemStack> test;
        if (ingredient.startsWith("#")) {
            TagKey<Item> tag = TagKey.create(Registries.ITEM, ResourceLocation.parse(ingredient.substring(1)));
            test = stack -> stack.is(tag);
        } else {
            ResourceLocation itemId = ResourceLocation.parse(ingredient);
            Item item = BuiltInRegistries.ITEM.getOptional(itemId)
                    .orElseThrow(() -> new IllegalArgumentException("unknown item '" + itemId + "'"));
            test = stack -> stack.is(item);
        }
        Holder<Potion> result = null;
        if (!GsonHelper.getAsBoolean(json, "disabled", false)) {
            ResourceLocation resultId = ResourceLocation.parse(GsonHelper.getAsString(json, "result"));
            result = BuiltInRegistries.POTION.getHolder(resultId)
                    .orElseThrow(() -> new IllegalArgumentException("unknown potion '" + resultId + "'"));
        }
        int direction = 0;
        String way = GsonHelper.getAsString(json, "direction", "random");
        if (way.equals("clockwise")) {
            direction = 1;
        } else if (way.equals("counter_clockwise")) {
            direction = -1;
        } else if (!way.equals("random")) {
            throw new IllegalArgumentException("direction must be clockwise, counter_clockwise or random");
        }
        return new Entry(id, input, test, result,
                Math.max(0, GsonHelper.getAsInt(json, "stir_seconds", 0)), direction,
                GsonHelper.getAsInt(json, "wait_seconds", -1));
    }

    /** Whether any working data pack recipe takes this as its ingredient. */
    public static boolean isIngredient(ItemStack stack) {
        for (Entry entry : entries) {
            if (!entry.disabled() && entry.test().test(stack)) {
                return true;
            }
        }
        return false;
    }

    /** The data pack recipe for this potion and ingredient, if there is one (later files win). */
    public static Entry find(ItemStack potion, ItemStack ingredient) {
        ResourceLocation current = potion.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).potion()
                .flatMap(Holder::unwrapKey).map(key -> key.location()).orElse(WATER);
        List<Entry> all = entries;
        for (int i = all.size() - 1; i >= 0; i--) {
            Entry entry = all.get(i);
            if (entry.input().equals(current) && entry.test().test(ingredient)) {
                return entry;
            }
        }
        return null;
    }
}
