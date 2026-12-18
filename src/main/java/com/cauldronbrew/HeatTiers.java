package com.cauldronbrew;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * How hot each potion is brewed: 1 (gentle), 2 (strong) or 3 (dangerous). It is also how much blaze powder the brew takes at the start.
 * The values are in data/&lt;namespace&gt;/cauldronbrew/heat/*.json, a map of potion id to heat; data packs can change any of them.
 * Potions that aren't listed get 1, or 2 if their id starts with "strong_".
 */
public final class HeatTiers extends SimpleJsonResourceReloadListener {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final HeatTiers INSTANCE = new HeatTiers();
    private static final String BUNDLED = "/data/cauldronbrew/cauldronbrew/heat/vanilla.json";

    private static volatile Map<ResourceLocation, Integer> tiers = bundled();

    private HeatTiers() {
        super(new Gson(), "cauldronbrew/heat");
    }

    /** The heat a potion is brewed at, 1 to 3. Plain water is 0. */
    public static int tier(ResourceLocation potion) {
        if (potion.equals(Brew.WATER)) {
            return 0;
        }
        Integer set = tiers.get(potion);
        if (set != null) {
            return set;
        }
        return potion.getPath().startsWith("strong_") ? 2 : 1;
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, Integer> loaded = new HashMap<>();
        files.forEach((id, json) -> {
            try {
                read(GsonHelper.convertToJsonObject(json, "heat"), loaded);
            } catch (RuntimeException e) {
                LOGGER.error("Skipping cauldron heat file {}: {}", id, e.getMessage());
            }
        });
        tiers = Map.copyOf(loaded);
        LOGGER.info("Loaded heat for {} potions", loaded.size());
    }

    private static void read(JsonObject json, Map<ResourceLocation, Integer> into) {
        json.entrySet().forEach(entry -> into.put(ResourceLocation.parse(entry.getKey()),
                Mth.clamp(GsonHelper.convertToInt(entry.getValue(), entry.getKey()), 1, 3)));
    }

    /** The mod's own file, so the book on a client joining a server still shows the right amounts. */
    private static Map<ResourceLocation, Integer> bundled() {
        Map<ResourceLocation, Integer> map = new HashMap<>();
        try (InputStream in = HeatTiers.class.getResourceAsStream(BUNDLED)) {
            if (in != null) {
                read(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject(), map);
            }
        } catch (Exception e) {
            LOGGER.error("Couldn't read the bundled heat file: {}", e.getMessage());
        }
        return Map.copyOf(map);
    }
}
