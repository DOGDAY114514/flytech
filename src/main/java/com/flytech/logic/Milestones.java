package com.flytech.logic;

import com.flytech.blockentity.FleetMachine;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;

final class Milestones {
    private Milestones() {}
    static void award(FleetMachine m,String task) {
        if (m.owner()==null || !(m.getLevel() instanceof ServerLevel l)) return;
        award(l.getServer().getPlayerList().getPlayer(m.owner()),task);
    }
    static void award(ServerPlayer player,String task) {
        if (player==null) return;
        var entry=player.serverLevel().getServer().getAdvancements().get(ResourceLocation.parse("flytech:missions/"+task));
        if (entry!=null) player.getAdvancements().award(entry,"done");
    }
}
