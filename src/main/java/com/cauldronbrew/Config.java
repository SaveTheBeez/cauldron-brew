package com.cauldronbrew;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Settings for modpack makers and server owners, kept per world in saves/&lt;world&gt;/serverconfig/cauldronbrew-server.toml
 * (a server's own copy goes to players who join). They are only there while a world is open: code that can run outside one
 * checks SPEC.isLoaded() first.
 */
public final class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue SETTLE_CHANCE = BUILDER
            .comment("Chance, in percent, that a step ends with a settling period: stop stirring until it reaches 100%.")
            .defineInRange("settleChance", 40, 0, 100);
    public static final ModConfigSpec.IntValue MIN_SETTLE = BUILDER
            .comment("Shortest settling period, in seconds.")
            .defineInRange("minSettleSeconds", 4, 1, 30);
    public static final ModConfigSpec.IntValue MAX_SETTLE = BUILDER
            .comment("Longest settling period, in seconds.")
            .defineInRange("maxSettleSeconds", 6, 1, 30);
    public static final ModConfigSpec.IntValue MIN_STIR_SECONDS = BUILDER
            .comment("Shortest time, in seconds, a step can ask you to keep stirring.")
            .defineInRange("minStirSeconds", 4, 1, 60);
    public static final ModConfigSpec.IntValue MAX_STIR_SECONDS = BUILDER
            .comment("Longest time, in seconds, a step can ask you to keep stirring.")
            .defineInRange("maxStirSeconds", 10, 1, 60);
    public static final ModConfigSpec.IntValue INGREDIENTS_NEEDED = BUILDER
            .comment("Most of one ingredient a step takes. A step takes one for each bottle of water in the cauldron (a full one holds 3), up to this.")
            .defineInRange("ingredientsPerStep", 3, 1, 3);
    public static final ModConfigSpec.IntValue LIGHT_LEVEL = BUILDER
            .comment("Light a lit cauldron gives off. A torch is 14. 0 turns it off.")
            .defineInRange("lightLevel", 12, 0, 15);
    public static final ModConfigSpec.IntValue MAX_HEAT_CHECKS = BUILDER
            .comment("Most heat checks (hold Space to keep the thermometer in the marked zone) in one brew. The first one heats the cauldron at the start.")
            .defineInRange("maxHeatChecks", 2, 1, 5);
    public static final ModConfigSpec.IntValue HEAT_CHECK_CHANCE = BUILDER
            .comment("Chance, in percent, of an extra heat check between steps, while fewer than maxHeatChecks have happened.")
            .defineInRange("heatCheckChance", 35, 0, 100);
    public static final ModConfigSpec.BooleanValue DURABILITY = BUILDER
            .comment("Brewing cauldrons wear out like anvils: they crack as they are used and break after 'brewsPerCauldron' brews.",
                    "Repair one with iron blocks while it is empty and unlit.")
            .define("durability", true);
    public static final ModConfigSpec.IntValue BREWS_PER_CAULDRON = BUILDER
            .comment("How many finished brews a brewing cauldron lasts. A ruined brew doesn't count.")
            .defineInRange("brewsPerCauldron", 20, 1, 20);
    public static final ModConfigSpec.BooleanValue EASY = BUILDER
            .comment("Easy mode: a brew can't be ruined. Stirring the wrong way can reach -100% but you only have to correct it,",
                    "a wrong ingredient is handed back, and there is no blaze powder cost or heat check.")
            .define("easyMode", false);

    public static final ModConfigSpec.IntValue GUIDE_WITCH_CHANCE = BUILDER
            .comment("Chance, in percent, that a witch killed by a player drops a Brewer's Guide.")
            .defineInRange("guideWitchChance", 20, 0, 100);
    public static final ModConfigSpec.IntValue GUIDE_CHEST_CHANCE = BUILDER
            .comment("Chance, in percent, that a village or pillager outpost chest holds a Brewer's Guide. Each village or outpost has one at most.")
            .defineInRange("guideChestChance", 40, 0, 100);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private Config() {
    }
}
