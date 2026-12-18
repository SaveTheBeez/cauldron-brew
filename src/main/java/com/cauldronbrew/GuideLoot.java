package com.cauldronbrew;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.HashSet;
import java.util.Set;

/**
 * Adds the Brewer's Guide to loot. Which loot is chosen in data/cauldronbrew/loot_modifiers. For chests, at most one guide per
 * village or outpost: the structures that already gave one are remembered in the world's data.
 */
public class GuideLoot extends LootModifier {
    public static final MapCodec<GuideLoot> CODEC = RecordCodecBuilder.mapCodec(instance -> codecStart(instance)
            .and(Codec.BOOL.optionalFieldOf("once_per_structure", false).forGetter(modifier -> modifier.oncePerStructure))
            .apply(instance, GuideLoot::new));

    public static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> SERIALIZERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, CauldronBrew.MOD_ID);
    public static final DeferredHolder<MapCodec<? extends IGlobalLootModifier>, MapCodec<GuideLoot>> BREWERS_GUIDE =
            SERIALIZERS.register("brewers_guide", () -> CODEC);

    private final boolean oncePerStructure;

    public GuideLoot(LootItemCondition[] conditions, boolean oncePerStructure) {
        super(conditions);
        this.oncePerStructure = oncePerStructure;
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        int chance = oncePerStructure ? Config.GUIDE_CHEST_CHANCE.get() : Config.GUIDE_WITCH_CHANCE.get();
        if (context.getRandom().nextInt(100) >= chance) {
            return loot;
        }
        if (oncePerStructure) {
            ServerLevel level = context.getLevel();
            Vec3 origin = context.getParamOrNull(LootContextParams.ORIGIN);
            if (origin != null) {
                StructureStart start = level.structureManager().getStructureWithPieceAt(BlockPos.containing(origin), structure -> true);
                if (start.isValid()) {
                    ResourceLocation id = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
                    String key = level.dimension().location() + "|" + id + "|" + start.getChunkPos().toLong();
                    Given given = Given.get(level);
                    if (!given.structures.add(key)) {
                        return loot; // This village or outpost already has its guide.
                    }
                    given.setDirty();
                }
            }
        }
        loot.add(new ItemStack(ModItems.BREWERS_GUIDE.get()));
        return loot;
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }

    /** The villages and outposts that have had their guide, kept with the overworld's data. */
    public static final class Given extends SavedData {
        final Set<String> structures = new HashSet<>();

        static Given get(ServerLevel level) {
            return level.getServer().overworld().getDataStorage().computeIfAbsent(
                    new SavedData.Factory<>(Given::new, Given::load), "cauldronbrew_guides");
        }

        private static Given load(CompoundTag tag, HolderLookup.Provider registries) {
            Given given = new Given();
            ListTag list = tag.getList("Structures", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                given.structures.add(list.getString(i));
            }
            return given;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag list = new ListTag();
            structures.forEach(key -> list.add(StringTag.valueOf(key)));
            tag.put("Structures", list);
            return tag;
        }
    }
}
