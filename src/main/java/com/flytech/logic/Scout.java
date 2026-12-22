package com.flytech.logic;

import com.flytech.FlyTech;
import com.flytech.blockentity.FleetMachine;
import appeng.api.stacks.AEItemKey;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.syncher.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import java.util.*;
import static appeng.api.config.Actionable.*;
import static com.flytech.logic.Automation.SOURCE;

/** Flight is transient. Cargo belongs to the pad's persisted inventory, even if a chunk unloads. */
public final class Scout extends Entity {
    private static final EntityDataAccessor<Integer> ROLE=SynchedEntityData.defineId(Scout.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<ItemStack> LOAD=SynchedEntityData.defineId(Scout.class,EntityDataSerializers.ITEM_STACK);
    private FleetMachine pad;
    private BlockPos target;
    private LivingEntity enemy;
    private CompoundTag cell;
    private ListTag dispatchedPlan;
    private long repairOrigin;
    private boolean returning;

    public Scout(EntityType<? extends Scout> type,Level world) { super(type,world); noPhysics=true; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(ROLE,0); b.define(LOAD,ItemStack.EMPTY); }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    public int role() { return entityData.get(ROLE); }
    public ItemStack cargo() { return entityData.get(LOAD); }
    private static Vec3 dock(FleetMachine m) { return Vec3.atCenterOf(m.getBlockPos()).add(0,.76,0); }

    static void dispatch(ServerLevel l,FleetMachine m) {
        var o=m.options;
        var g=m.gridNode().getGrid();
        int power=o.getInt("charge");
        if (power<1024 && Fleet.pay(g,64)) { power=Math.min(1024,power+64); o.putInt("charge",power); m.setChanged(); }
        var flights=m.flights;
        flights.removeIf(Entity::isRemoved);
        if (flights.isEmpty() && !m.vault.view().isEmpty()) {
            var inv=g.getStorageService().getInventory();
            for (var k:List.copyOf(m.vault.view().keySet())) {
                long n=m.vault.view().getLong(k);
                m.vault.extract(k,inv.insert(k,n,MODULATE,SOURCE),MODULATE,SOURCE);
            }
            if (!m.vault.view().isEmpty()) { m.report="货舱待入网"; return; }
            Milestones.award(m,"delivery");
        }
        m.report=flights.size()+" 架在外 · "+power+" AE";
        if (!o.getBoolean("work")) return;
        int role=o.getInt("role");
        var plan=o.getList("plan",10);
        int max=m.kind.equals("star_dock")?Math.clamp(o.getInt("drones"),0,12):(role==1 || role==2)?4:1;
        int cost=m.chip("efficiency")?32:64;
        int checked=0;
        while (flights.size()<max && power>=cost) {
            var f=new Scout(FlyTech.SCOUT.get(),l);
            f.pad=m; f.entityData.set(ROLE,role);
            f.setPos(dock(m));
            if (role==0) {
                if (!o.contains("target")) { m.report="请绑定容器"; return; }
                f.target=BlockPos.of(o.getLong("target"));
                if (!f.target.closerThan(m.getBlockPos(),m.chip("range")?129:65)) { m.report="超出航程"; return; }
            } else if (role==3) {
                f.enemy=l.getEntitiesOfClass(LivingEntity.class,new AABB(m.getBlockPos()).inflate(16),
                        e->e instanceof Enemy && e.isAlive() && Claims.allowed(l,e.blockPosition(),m))
                        .stream().min(Comparator.comparingDouble(f::distanceToSqr)).orElse(null);
                if (f.enemy==null) return;
                f.target=f.enemy.blockPosition();
            } else {
                if (plan.isEmpty()) { m.report="请先导入蓝图"; return; }
                while (checked++<Math.min(96,plan.size())) {
                    if (m.scan>=plan.size()) m.scan=0;
                    var e=plan.getCompound(m.scan++);
                    int n=e.getInt("offset");
                    var base=role==2 ? m.getBlockPos().offset(BlockPos.of(o.getLong("origin"))) : m.getBlockPos().east();
                    var pos=base.offset(n%64,n/4096,n/64%64);
                    if (!pos.closerThan(m.getBlockPos(),129) || !l.isLoaded(pos) || !l.isEmptyBlock(pos)
                            || flights.stream().anyMatch(s->pos.equals(s.target))) continue;
                    f.target=pos; f.cell=e; f.dispatchedPlan=plan; f.repairOrigin=o.getLong("origin"); break;
                }
                if (f.target==null) return;
            }
            if (!l.getWorldBorder().isWithinBounds(f.target) || !l.isLoaded(f.target) || !Claims.allowed(l,f.target,m) || !l.addFreshEntity(f)) return;
            flights.add(f);
            power-=cost; o.putInt("charge",power); m.setChanged();
        }
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel l)) return;
        if (pad==null || pad.isRemoved() || tickCount>1000 || !l.isLoaded(pad.getBlockPos())) { discard(); return; }
        var o=pad.options;
        if (pad.kind.equals("star_dock")&&!pad.active || !pad.enabled() || !pad.isOnline() || !o.getBoolean("work") || role()!=o.getInt("role")
                || (cell!=null && (o.get("plan")!=dispatchedPlan || role()==2 && repairOrigin!=o.getLong("origin")))
                || !l.isLoaded(target) || (enemy!=null && (!enemy.isAlive() || enemy.level()!=l ||
                enemy.distanceToSqr(dock(pad))>400))) returning=true;
        var end=returning?dock(pad):enemy==null?Vec3.atCenterOf(target).add(0,.8,0):enemy.getEyePosition();
        var delta=end.subtract(position());
        if (delta.length()>.42) {
            var next=position().add(delta.normalize().scale(.42));
            if (!l.isLoaded(BlockPos.containing(next))) { discard(); return; }
            setPos(next); setYRot((float)Math.toDegrees(Math.atan2(-delta.x,delta.z)));
            return;
        }
        if (returning) { discard(); return; }
        returning=true;
        if (!Claims.allowed(l,enemy==null?target:enemy.blockPosition(),pad)) return;
        var g=pad.gridNode().getGrid();
        var inv=g.getStorageService().getInventory();
        if (enemy!=null) {
            if (Fleet.pay(g,48)) {
                if (enemy.hurt(l.damageSources().magic(),8)) Milestones.award(pad,"guard");
                l.sendParticles(ParticleTypes.ELECTRIC_SPARK,getX(),getY(),getZ(),12,.25,.25,.25,.06);
            }
        } else if (cell==null) {
            if (target.asLong()!=o.getLong("target")) return;
            var box=l.getCapability(Capabilities.ItemHandler.BLOCK,target,Direction.UP);
            if (box==null) return;
            for (int i=0;i<Math.min(128,box.getSlots());i++) {
                var test=box.extractItem(i,16,true);
                if (test.isEmpty()) continue;
                var key=AEItemKey.of(test);
                if (pad.chip("filter") && !Arrays.asList(o.getString("filter").split(",")).contains(key.getId().toString())) continue;
                int n=(int)inv.insert(key,test.getCount(),SIMULATE,SOURCE);
                if (n==0) continue;
                var actual=box.extractItem(i,n,false);
                if (!actual.isEmpty()) {
                    pad.vault.insertInternal(AEItemKey.of(actual),actual.getCount());
                    entityData.set(LOAD,actual.copy());
                }
                return;
            }
        } else {
            if (!l.isInWorldBounds(target) || !l.getWorldBorder().isWithinBounds(target) || !l.isEmptyBlock(target)
                    || !l.getEntitiesOfClass(LivingEntity.class,new AABB(target)).isEmpty()) return;
            var b=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(cell.getString("block")));
            var state=pad.kind.equals("star_dock")?Blueprints.state(cell):b.defaultBlockState();
            if (!Automation.simple(l,target,state) || !state.canSurvive(l,target)) return;
            var k=AEItemKey.of(b.asItem());
            if (inv.extract(k,1,MODULATE,SOURCE)!=1) { Supply.need(pad,k); pad.report="缺 "+k.getId().getPath(); return; }
            if (!l.setBlockAndUpdate(target,state)) Automation.refund(l,pad,inv,k,1);
            else {
                Milestones.award(pad,role()==2?"patch":"build");
                l.sendParticles(ParticleTypes.END_ROD,getX(),getY(),getZ(),5,.2,.2,.2,.015);
            }
        }
    }
}
