package com.flytech.logic;

import com.flytech.blockentity.FleetMachine;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

public final class Defence {
    private static AABB field(Fleet.Layer a) {
        return new AABB(a.x,a.y-FlyerRegistry.SHIELD_DEPTH,a.z,a.x+a.w,a.y+1,a.z+a.d);
    }
    public static void projectile(EntityTickEvent.Pre event) {
        var e=event.getEntity();
        if (!(e instanceof AbstractArrow || e instanceof Fireball) || !(e.level() instanceof ServerLevel l)) return;
        for (var a:Fleet.layers) if (a.level==l && a.active("shield")) {
            var b=field(a);
            if (b.contains(e.position())) continue;
            var hit=b.clip(e.position(),e.position().add(e.getDeltaMovement()));
            if (hit.isPresent() && Fleet.pay(a.grid(),24)) {
                ripple(l,hit.get()); e.discard(); event.setCanceled(true); return;
            }
        }
    }
    public static void explosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel l)) return;
        for (var a:Fleet.layers) if (a.level==l && a.active("shield")) {
            var b=field(a);
            if (event.getAffectedBlocks().stream().noneMatch(p->b.contains(Vec3.atCenterOf(p)))
                    && event.getAffectedEntities().stream().noneMatch(e->b.contains(e.position()))) continue;
            if (!Fleet.pay(a.grid(),256)) continue;
            event.getAffectedBlocks().removeIf(p->b.contains(Vec3.atCenterOf(p)));
            event.getAffectedEntities().removeIf(e->b.contains(e.position()));
            ripple(l,event.getExplosion().center());
        }
    }
    static void ripple(ServerLevel l,Vec3 hit) {
        for (int i=0;i<20;i++) {
            double angle=Math.PI*i/10;
            l.sendParticles(ParticleTypes.END_ROD,hit.x,hit.y,hit.z,0,Math.cos(angle),Math.sin(angle),Math.sin(angle*2)*.4,.12);
        }
    }
    static void tick(MinecraftServer server,int tick) {
        if (tick%4!=0) return;
        for (var p:server.getPlayerList().getPlayers()) {
            var l=p.serverLevel();
            if (p.isSpectator() || p.isPassenger() || p.isShiftKeyDown()) continue;
            var data=p.getPersistentData();
            if (!(l.getBlockEntity(p.blockPosition().below()) instanceof FleetMachine m) || !gate(m)) {
                data.remove("flytechPortal"); continue;
            }
            if (data.getBoolean("flytechPortal") || !FleetData.allowed(l,m.fleet(),p)) continue;
            var dest=peer(m);
            if (dest==null) { m.report="需要唯一配对端"; continue; }
            var out=(ServerLevel)dest.getLevel();
            var at=dest.getBlockPos().above();
            if (!out.isInWorldBounds(at.above()) || !out.getWorldBorder().isWithinBounds(at)
                    || !out.isEmptyBlock(at) || !out.isEmptyBlock(at.above()) || !Claims.allowed(out,at,p.getUUID())
                    || !Fleet.pay(m.gridNode().getGrid(),4096)) { m.report="出口阻塞或缺电"; continue; }
            data.putBoolean("flytechPortal",true);
            ripple(l,p.position());
            p.teleportTo(out,at.getX()+.5,at.getY(),at.getZ()+.5,p.getYRot(),p.getXRot());
            Milestones.award(p,"warp");
            p.fallDistance=0; ripple(out,p.position());
        }
    }
    private static boolean gate(FleetMachine m) {
        return m.kind.equals("portal") && m.fleet()>0 && m.enabled() && m.isOnline() && m.options.getBoolean("work");
    }
    static FleetMachine peer(FleetMachine m) {
        FleetMachine found=null;
        for (var d:Fleet.devices) if (d instanceof FleetMachine f && f!=m && gate(f)
                && f.fleet()==m.fleet() && f.options.getInt("band")==m.options.getInt("band")
                && f.gridNode().getGrid()==m.gridNode().getGrid()) {
            if (found!=null) return null;
            found=f;
        }
        return found;
    }
}
