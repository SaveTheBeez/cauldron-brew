package com.cauldronbrew;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/** Remembers which cauldrons have a fire under them. Saved with the world. */
public class LitCauldrons extends SavedData {
    public final LongOpenHashSet positions = new LongOpenHashSet();
    public final Map<Long, Brew> brews = new HashMap<>();
    /** Cauldrons sitting on a campfire: checked every few ticks, lit whenever the campfire is. */
    public final LongOpenHashSet watching = new LongOpenHashSet();

    public static LitCauldrons get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(LitCauldrons::new, LitCauldrons::load), "cauldronbrew_lit");
    }

    private static LitCauldrons load(CompoundTag tag, HolderLookup.Provider registries) {
        LitCauldrons data = new LitCauldrons();
        for (long pos : tag.getLongArray("Lit")) {
            data.positions.add(pos);
        }
        for (long pos : tag.getLongArray("Watching")) {
            data.watching.add(pos);
        }
        ListTag list = tag.getList("Brews", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            data.brews.put(entry.getLong("Pos"), Brew.load(entry, registries));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("Lit", positions.toLongArray());
        tag.putLongArray("Watching", watching.toLongArray());
        ListTag list = new ListTag();
        brews.forEach((pos, brew) -> {
            CompoundTag entry = brew.save(registries);
            entry.putLong("Pos", pos);
            list.add(entry);
        });
        tag.put("Brews", list);
        return tag;
    }
}
