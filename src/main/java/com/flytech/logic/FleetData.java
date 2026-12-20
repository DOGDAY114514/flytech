package com.flytech.logic;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

public final class FleetData extends SavedData {
    public final CompoundTag groups;
    final Map<Integer,RecipeRouting> routing=new HashMap<>();
    private FleetData(CompoundTag tag) { groups = tag; }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider regs) { return groups.copy(); }
    public static FleetData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                new Factory<>(() -> new FleetData(new CompoundTag()), (t,r) -> new FleetData(t)), "flytech_fleets");
    }
    public static CompoundTag profile(ServerLevel level, int id) {
        return get(level).groups.getCompound(String.valueOf(id));
    }
    public static boolean owner(CompoundTag g, Player p) {
        return !p.isSpectator() && (p.hasPermissions(2) || g.hasUUID("owner") && g.getUUID("owner").equals(p.getUUID()));
    }
    public static boolean listed(CompoundTag g, String key, Player p) {
        return Arrays.asList(g.getString(key).split(",")).contains(p.getUUID().toString());
    }
    public static boolean allowed(ServerLevel level, int id, Player p) {
        var g = profile(level,id);
        return !p.isSpectator() && (id == 0 || owner(g,p) || listed(g,"allow",p));
    }
    public static boolean select(ServerLevel level, int id, Player p) {
        if (id < 0 || id > 9999 || p.isSpectator()) return false;
        var data = get(level);
        if (id > 0 && !data.groups.contains(""+id)) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("owner", p.getUUID());
            tag.putString("name","基地 " + id);
            data.groups.put(""+id,tag);
            data.setDirty();
        }
        if (!allowed(level,id,p)) return false;
        p.getPersistentData().putInt("flytechSelected",id);
        return true;
    }
}
