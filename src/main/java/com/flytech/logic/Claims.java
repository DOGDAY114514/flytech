package com.flytech.logic;

import com.flytech.FlyTech;
import com.flytech.blockentity.OwnedMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.UUID;

/** Automation acts for the placing player. Check the live claim on every mutation,
 * including while that player is offline. FTB Chunks is an optional dependency. */
public final class Claims {
    private static final boolean PRESENT = ModList.get().isLoaded("ftbchunks");
    private static Bridge api;
    private static boolean warned;

    private Claims() {}

    public static boolean allowed(ServerLevel level, BlockPos pos, OwnedMachine m) {
        return allowed(level,pos,m.owner());
    }

    public static boolean allowed(ServerLevel level, BlockPos pos, UUID actor) {
        if (!PRESENT) return true;
        try {
            if (api == null) api = new Bridge();
            return api.permits(level,pos,actor);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            if (!warned) {
                warned = true;
                FlyTech.LOGGER.error("Could not verify FTB Chunks ownership. Blocking automated edits.",ex);
            }
            return false;
        }
    }

    private static final class Bridge {
        private static final String API = "dev.ftb.mods.ftbchunks.api.";
        private final Method getApi, manager, chunk, teamData, team, members, owner;
        private final Constructor<?> location;

        Bridge() throws ReflectiveOperationException {
            Class<?> key = Class.forName("dev.ftb.mods.ftblibrary.math.ChunkDimPos");
            location = key.getConstructor(Level.class,BlockPos.class);
            getApi = Class.forName(API+"FTBChunksAPI").getMethod("api");
            manager = getApi.getReturnType().getMethod("getManager");
            chunk = manager.getReturnType().getMethod("getChunk",key);
            teamData = chunk.getReturnType().getMethod("getTeamData");
            team = teamData.getReturnType().getMethod("getTeam");
            members = team.getReturnType().getMethod("getMembers");
            owner = team.getReturnType().getMethod("getOwner");
        }

        boolean permits(ServerLevel level, BlockPos pos, UUID actor) throws ReflectiveOperationException {
            var claims = manager.invoke(getApi.invoke(null));
            var claim = chunk.invoke(claims,location.newInstance(level,pos));
            if (claim == null) return true;
            if (actor == null) return false;
            var group = team.invoke(teamData.invoke(claim));
            return actor.equals(owner.invoke(group)) || ((Set<?>)members.invoke(group)).contains(actor);
        }
    }
}
