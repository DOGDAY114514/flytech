package com.flytech.logic;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEItemKey;
import com.flytech.FlyTech;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import java.util.*;

public final class Equipment extends Item {
    private final String id;
    private Equipment(String id){super(new Properties().stacksTo(1));this.id=id;}
    public static Item create(String id){
        if(id.endsWith("starglass")||id.equals("industrial_singularity"))return new Item(new Properties());
        if(id.equals("quantum_armor"))return new ArmorItem(ArmorMaterials.NETHERITE,ArmorItem.Type.CHESTPLATE,new Properties().durability(4096));
        if(id.equals("crystal_wings"))return new ArmorItem(ArmorMaterials.DIAMOND,ArmorItem.Type.CHESTPLATE,new Properties().durability(2048));
        return new Equipment(id);
    }
    private static int fleet(ServerPlayer p){return p.getPersistentData().getInt("flytechSelected");}
    static FleetMachine network(ServerPlayer p){
        int id=fleet(p);
        if(id==0||!FleetData.allowed(p.serverLevel(),id,p))return null;
        for(var d:Fleet.devices)if(d instanceof FleetMachine m&&m.fleet()==id&&!m.isRemoved()&&m.enabled()&&m.isOnline()
                &&m.mayOperate(p)&&(m.kind.equals("graphite_terminal")||m.kind.equals("industry_hub")||m.kind.equals("mothership")))return m;
        return null;
    }
    @Override public boolean isCorrectToolForDrops(ItemStack stack,BlockState state){return id.equals("omni_tool");}
    @Override public float getDestroySpeed(ItemStack stack,BlockState state){return id.equals("omni_tool")?95:1;}
    @Override public InteractionResultHolder<ItemStack> use(Level world,Player user,InteractionHand hand){
        var stack=user.getItemInHand(hand);
        if(user instanceof ServerPlayer p&&!p.isSpectator()){
            var msg=activate(p,stack);
            if(!msg.isEmpty())p.displayClientMessage(Component.literal(msg),true);
        }
        return InteractionResultHolder.sidedSuccess(stack,world.isClientSide);
    }
    private String activate(ServerPlayer p,ItemStack stack){
        if(id.equals("omni_tool")){
            boolean silk=stack.getOrDefault(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY).isEmpty()
                    ||stack.getEnchantments().keySet().stream().noneMatch(h->h.is(Enchantments.SILK_TOUCH));
            stack.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
            stack.enchant(p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(silk?Enchantments.SILK_TOUCH:Enchantments.FORTUNE),silk?1:10);
            return silk?"精准采集":"时运 X";
        }
        var m=network(p);
        if(m==null)return "用平板选择非零编号，连接同号黑曜终端、中枢或母舰";
        var g=m.gridNode().getGrid();var l=p.serverLevel();var o=p.getPersistentData();
        if(id.equals("void_pack")){
            if(!Fleet.pay(g,4))return "缺电";
            Console.backpack(p,m);return "";
        }
        if(id.equals("quantum_porter")){
            var points=new ArrayList<>(FlightLog.get(l).chart(fleet(p)).values());
            if(points.isEmpty())return "暂无航点";
            int i=Math.floorMod(o.getInt("ftWaypoint"),points.size());
            if(p.isShiftKeyDown()){
                i=(i+1)%points.size();o.putInt("ftWaypoint",i);return "目的地 · "+points.get(i).name();
            }
            var point=points.get(i);var dest=point.level(l);var at=point.pos().above();
            if(dest==null||!dest.isLoaded(at)||!dest.isInWorldBounds(at)||!dest.getWorldBorder().isWithinBounds(at)
                    ||!Claims.allowed(dest,at,p.getUUID())||!dest.isEmptyBlock(at)||!dest.isEmptyBlock(at.above())
                    ||!dest.getBlockState(at.below()).isSolid()||!Fleet.pay(g,2048))return "落点未加载、受阻或缺电";
            p.teleportTo(dest,at.getX()+.5,at.getY(),at.getZ()+.5,p.getYRot(),p.getXRot());p.fallDistance=0;
            return "抵达 "+point.name();
        }
        var sel=FlyerSelection.get(p);
        if(sel==null||!sel.hasB()||!p.mayBuild())return "先用框选器选区";
        var a=sel.a();var b=sel.b();
        if((Math.abs(a.getX()-b.getX())+1L)*(Math.abs(a.getY()-b.getY())+1)*(Math.abs(a.getZ()-b.getZ())+1)>4096)return "最大 4096 格";
        boolean build=id.equals("genesis_wand");
        if(!p.isShiftKeyDown())return build?"副手拿方块，潜行右键填充空位":"潜行右键确认回收实心方块";
        var sample=p.getOffhandItem();
        var inv=g.getStorageService().getInventory();int n=0;
        for(var cursor:BlockPos.betweenClosed(a,b)){
            var pos=cursor.immutable();
            if(!AreaWork.available(l,pos,m)||!l.mayInteract(p,pos)||!Claims.allowed(l,pos,p.getUUID()))continue;
            if(build){
                if(!(sample.getItem() instanceof BlockItem block))return "副手放建筑方块";
                var s=block.getBlock().defaultBlockState();
                if(!l.isEmptyBlock(pos)||!Automation.simple(l,pos,s)||!l.isUnobstructed(s,pos,net.minecraft.world.phys.shapes.CollisionContext.empty()))continue;
                var key=AEItemKey.of(block);
                if(!Fleet.pay(g,10)||inv.extract(key,1,Actionable.MODULATE,Automation.SOURCE)!=1)break;
                if(l.setBlockAndUpdate(pos,s))n++;else Automation.refund(l,m,inv,key,1);
            }else{
                var s=l.getBlockState(pos);
                if(!Automation.simple(l,pos,s)||!Fleet.pay(g,20))continue;
                var drops=Automation.drops(l,pos,s,m);
                if(l.destroyBlock(pos,false)){
                    for(var drop:drops)if(!drop.isEmpty())Automation.refund(l,m,inv,AEItemKey.of(drop),drop.getCount());
                    n++;
                }
            }
        }
        return "完成 "+n+" 格";
    }
    static boolean wings(ServerPlayer p){return p.getItemBySlot(EquipmentSlot.CHEST).is(FlyTech.INDUSTRY.get("crystal_wings").get());}
    static void players(MinecraftServer server,int tick){
        if(tick%20!=0)return;
        for(var p:server.getPlayerList().getPlayers()){
            var armor=p.getItemBySlot(EquipmentSlot.CHEST);
            if(!armor.is(FlyTech.INDUSTRY.get("quantum_armor").get()))continue;
            var m=network(p);if(m==null||!Fleet.pay(m.gridNode().getGrid(),64))continue;
            armor.setDamageValue(Math.max(0,armor.getDamageValue()-64));
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE,45,2,false,false));
        }
    }
    public static void tick(PlayerTickEvent.Post e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!wings(p)||!p.getAbilities().flying||p.isSpectator())return;
        if(p.isShiftKeyDown()){p.setDeltaMovement(Vec3.ZERO);p.hurtMarked=true;}
        else if(p.isSprinting()){p.setDeltaMovement(p.getLookAngle().scale(1.8));p.hurtMarked=true;}
        if(p.tickCount%3==0){
            var right=Vec3.directionFromRotation(0,p.getYRot()+90);
            for(int i:new int[]{-1,1})for(int k=1;k<=5;k++){
                var v=p.position().add(right.scale(.23*i*k)).add(0,1.2+.09*k,0);
                p.serverLevel().sendParticles(ParticleTypes.END_ROD,v.x,v.y,v.z,1,0,.04,0,0);
            }
        }
    }
}
