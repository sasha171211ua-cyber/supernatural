package com.supernatural.site;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

import java.util.HashMap;
import java.util.Map;

/** Що вже сталося на кожній ділянці (ключ — її origin). Зберігається у світі. */
public class SiteData extends PersistentState {
    public static final int VISITED = 1; // були у склепі
    public static final int SPRUNG = 2; // яма вже провалилася
    public static final int SLAMMED = 4; // двері будинку вже грюкнули
    private static final PersistentState.Type<SiteData> TYPE = new PersistentState.Type<>(SiteData::new, SiteData::load, null);

    private final Map<Long, Integer> flags = new HashMap<>();

    public static SiteData of(ServerWorld w) {
        return w.getPersistentStateManager().getOrCreate(TYPE, "supernatural_sites");
    }

    public boolean has(long key, int flag) {
        return (flags.getOrDefault(key, 0) & flag) != 0;
    }

    public void mark(long key, int flag) {
        flags.merge(key, flag, (a, b) -> a | b);
        markDirty();
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        NbtCompound all = new NbtCompound();
        flags.forEach((k, v) -> all.putInt(Long.toString(k), v));
        nbt.put("sites", all);
        return nbt;
    }

    private static SiteData load(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        SiteData d = new SiteData();
        NbtCompound all = nbt.getCompound("sites");
        for (String k : all.getKeys()) d.flags.put(Long.parseLong(k), all.getInt(k));
        return d;
    }
}