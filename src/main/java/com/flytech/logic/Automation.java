package com.flytech.logic;

import com.flytech.*;
import com.flytech.blockentity.*;
import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.api.storage.MEStorage;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import java.util.*;
import static appeng.api.config.Actionable.*;

public final class Automation {
    static final IActionSource SOURCE=IActionSource.empty();
    public static boolean matches(OwnedMachine m,BlockState state) {
        return !m.chip("filter") || m.options.getString("filter").isBlank() ||
                Arrays.asList(m.options.getString("filter").split(",")).contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
    }
    public static List<ItemStack> drops(ServerLevel l,BlockPos p,BlockState state,OwnedMachine m) {
        ItemStack tool=new ItemStack(Items.NETHERITE_PICKAXE);
        if (m.chip("silk") || m.chip("fortune")) {
            var enchant=m.chip("silk") ? Enchantments.SILK_TOUCH : Enchantments.FORTUNE;
            tool.enchant(l.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                    .getOrThrow(enchant), m.chip("silk") ? 1 : 3);
        }
        return Block.getDrops(state,l,p,null,null,tool);
    }
    static void run(ServerLevel l,FleetMachine m,IGrid grid) {
        if (grid==null || !m.options.getBoolean("work") || !List.of("builder","harvester","logistics").contains(m.kind)) return;
        var storage=grid.getStorageService().getInventory();
        for (int i=0;i<m.rate();i++) {
            if (!Fleet.pay(grid,m.chip("efficiency") ? 8 : 16)) { m.report="缺电"; return; }
            switch (m.kind) {
                case "builder" -> build(l,m,storage);
                case "harvester" -> harvest(l,m,storage);
                case "logistics" -> transfer(l,m,storage,m.getBlockPos().below());
                default -> { return; }
            }
            if (!m.options.getBoolean("work")) return;
        }
    }
    static boolean simple(ServerLevel l,BlockPos p,BlockState s) {
        return !s.isAir() && !s.hasBlockEntity() && s.getFluidState().isEmpty()
                && s.getBlock().asItem() instanceof BlockItem item && item.getBlock()==s.getBlock()
                && s.getDestroySpeed(l,p)>=0 && s.isCollisionShapeFullBlock(l,p)
                && !FlyTechConfig.protectedBlocks().contains(s.getBlock());
    }
    static String capture(ServerPlayer p,FleetMachine m) {
        return capture(p,m,null);
    }
    static String capture(ServerPlayer p,FleetMachine m,CompoundTag target) {
        var sel=FlyerSelection.get(p);
        if (sel==null || !sel.hasB()) return "先用框选器选择两个角";
        var a=sel.a(); var b=sel.b();
        int w=Math.abs(a.getX()-b.getX())+1,d=Math.abs(a.getZ()-b.getZ())+1,h=Math.abs(a.getY()-b.getY())+1;
        if (w>64 || d>64 || h>64 || w*d*h>4096) return "蓝图上限 4096 格，单边 64";
        var base=new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));
        ListTag list=new ListTag();
        var l=p.serverLevel();
        for (int y=0;y<h;y++) for (int x=0;x<w;x++) for (int z=0;z<d;z++) {
            var pos=base.offset(x,y,z);
            if (!l.isLoaded(pos) || !Claims.allowed(l,pos,m==null?p.getUUID():m.owner())) return "选区未加载或无权限";
            var s=l.getBlockState(pos);
            if (!simple(l,pos,s)) continue;
            var e=new CompoundTag();
            e.putInt("offset",x+64*z+4096*y);
            e.putString("block",BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString());
            if(m!=null&&m.kind.equals("area_builder")){
                var props=NbtUtils.writeBlockState(s).getCompound("Properties");
                for(String k:List.of("facing","axis","rotation","horizontal_facing"))if(props.contains(k,8))e.putString(k,props.getString(k));
            }
            list.add(e);
        }
        if (list.isEmpty()) return "选区内没有可复制的实心方块";
        if(target!=null) { target.put("plan",list); return "蓝图导入 "+list.size()+" 格"; }
        if(m.kind.equals("area_builder")){
            Blueprints.replace(m,list);return "已框选 "+list.size()+" 格 · 西北角内侧对齐";
        }
        m.options.putLong("origin",base.subtract(m.getBlockPos()).asLong());
        m.options.put("plan",list); m.options.putBoolean("work",false); m.scan=0; m.setChanged();
        return "已导入 "+list.size()+" 格 · 建造从东侧开始，修复使用原址";
    }
    private static void build(ServerLevel l,FleetMachine m,MEStorage storage) {
        var list=m.options.getList("plan",10);
        if (list.isEmpty()) { m.report="请导入蓝图"; return; }
        for (int i=0;i<Math.min(32,list.size());i++) {
            if (m.scan>=list.size()) {
                m.scan=0;
                if (!m.chip("repair")) {
                    m.options.putBoolean("work",false); m.report="扫描完成"; m.setChanged(); return;
                }
            }
            var e=list.getCompound(m.scan);
            int n=e.getInt("offset");
            var p=m.getBlockPos().offset(1+n%64,n/4096,(n/64)%64);
            if (!l.isLoaded(p)) { m.report="等待区块"; return; }
            if (!l.isInWorldBounds(p) || !l.getWorldBorder().isWithinBounds(p) || !l.isEmptyBlock(p)) { m.scan++; continue; }
            var b=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(e.getString("block")));
            var s=b.defaultBlockState();
            if (!Claims.allowed(l,p,m)) { m.report="领地保护"; return; }
            if (!simple(l,p,s) || !s.canSurvive(l,p)) { m.scan++; continue; }
            var key=AEItemKey.of(b.asItem());
            if (storage.extract(key,1,MODULATE,SOURCE)!=1) { m.report="缺 "+key.getId().getPath(); Supply.need(m,key); return; }
            if (!l.setBlockAndUpdate(p,s)) refund(l,m,storage,key,1);
            m.report=(++m.scan)+"/"+list.size();
            return;
        }
    }
    static void refund(ServerLevel l,FleetMachine m,MEStorage storage,AEItemKey key,int count) {
        if (count<=0) return;
        int left=count-(int)storage.insert(key,count,MODULATE,SOURCE);
        if (left>0) Block.popResource(l,m.getBlockPos(),key.toStack(left));
    }
    private static void harvest(ServerLevel l,FleetMachine m,MEStorage storage) {
        boolean mining=m.options.getBoolean("mine");
        int r=m.chip("range") ? 8 : 4;
        int w=r*2+1, volume=w*w*(mining ? 32 : 3);
        for (int i=0;i<48;i++) {
            int j=m.scan++%volume;
            if (m.scan>=volume) m.scan=0;
            var p=m.getBlockPos().offset(j%w-r,-1-j/(w*w),j/w%w-r);
            if (!l.isLoaded(p) || !l.getWorldBorder().isWithinBounds(p)) continue;
            var s=l.getBlockState(p);
            if (!matches(m,s) || s.hasBlockEntity() || FlyTechConfig.protectedBlocks().contains(s.getBlock())) continue;
            boolean crop=s.getBlock() instanceof CropBlock c && c.isMaxAge(s);
            if (mining ? !s.is(net.minecraft.tags.BlockTags.create(ResourceLocation.parse("c:ores")))
                    || s.getDestroySpeed(l,p)<0 : !crop) continue;
            if (!Claims.allowed(l,p,m)) continue;
            var drops=drops(l,p,s,m);
            if (crop) {
                var seed=drops.stream().filter(t -> t.is(s.getBlock().asItem())).findFirst();
                if (seed.isEmpty()) continue;
                seed.get().shrink(1);
                if (!l.setBlockAndUpdate(p,((CropBlock)s.getBlock()).getStateForAge(0))) continue;
            } else if (!l.destroyBlock(p,false)) continue;
            for (var stack:drops) if (!stack.isEmpty()) refund(l,m,storage,AEItemKey.of(stack),stack.getCount());
            m.report="已采集 "+p.toShortString();
            return;
        }
    }
    static void transfer(ServerLevel l,FleetMachine m,MEStorage storage,BlockPos p) {
        transfer(l,m,storage,p,m.options.getBoolean("export"),m.options.getString("filter"));
    }
    static void transfer(ServerLevel l,FleetMachine m,MEStorage storage,BlockPos p,boolean out,String filter) {
        if (!l.isLoaded(p) || !Claims.allowed(l,p,m)) { m.report="区域不可用"; return; }
        var inv=l.getCapability(Capabilities.ItemHandler.BLOCK,p,Direction.UP);
        var tank=l.getCapability(Capabilities.FluidHandler.BLOCK,p,Direction.UP);
        var filters=Arrays.asList(filter.split(","));
        boolean restricted=m.kind.equals("area_import")?!filter.isBlank():m.chip("filter");
        m.report="等待货物";
        // A tank may accept less than it simulated. Retry that remainder before any new transfer.
        for (var k:List.copyOf(m.vault.view().keySet())) {
            long n=m.vault.view().getLong(k);
            m.vault.extract(k,storage.insert(k,n,MODULATE,SOURCE),MODULATE,SOURCE);
            if (!m.vault.view().isEmpty()) { m.report="缓冲等待入网"; return; }
        }
        if (out) {
            if (filters.isEmpty() || filters.getFirst().isEmpty() || (!m.chip("filter") && !m.kind.equals("area_export"))) {
                m.report=m.kind.equals("area_export")?"请设置导出资源 ID":"导出需要过滤芯片和 ID"; return;
            }
            for (String id:filters) {
                var key=ResourceLocation.tryParse(id);
                if (key==null) continue;
                if (inv!=null && BuiltInRegistries.ITEM.containsKey(key)) {
                    var item=AEItemKey.of(BuiltInRegistries.ITEM.get(key));
                    if (item==null) continue;
                    int n=(int)storage.extract(item,Math.min(16,item.getItem().getDefaultMaxStackSize()),SIMULATE,SOURCE);
                    if (n>0) n-=ItemHandlerHelper.insertItemStacked(inv,item.toStack(n),true).getCount();
                    if (n>0) {
                        n=(int)storage.extract(item,n,MODULATE,SOURCE);
                        if (n>0) refund(l,m,storage,item,ItemHandlerHelper.insertItemStacked(inv,item.toStack(n),false).getCount());
                        m.report="导出 "+n; return;
                    }
                }
                if (tank!=null && BuiltInRegistries.FLUID.containsKey(key)) {
                    var fluid=AEFluidKey.of(BuiltInRegistries.FLUID.get(key));
                    if (fluid==null) continue;
                    int n=tank.fill(fluid.toStack(1000),FluidAction.SIMULATE);
                    n=(int)storage.extract(fluid,n,MODULATE,SOURCE);
                    if (n>0) {
                        int filled=tank.fill(fluid.toStack(n),FluidAction.EXECUTE);
                        m.vault.insertInternal(fluid,n-filled);
                        m.report="导出 "+filled+" mB"; return;
                    }
                }
            }
            return;
        }
        if (inv!=null) for (int i=0;i<Math.min(64,inv.getSlots());i++) {
            int slot=Math.floorMod(m.scan++,inv.getSlots());
            var stack=inv.extractItem(slot,16,true);
            if (stack.isEmpty()) continue;
            var key=AEItemKey.of(stack);
            if (restricted && !filters.contains(key.getId().toString())) continue;
            int n=(int)storage.insert(key,stack.getCount(),SIMULATE,SOURCE);
            if (n<=0) continue;
            var actual=inv.extractItem(slot,n,false);
            if (!actual.isEmpty()) refund(l,m,storage,AEItemKey.of(actual),actual.getCount());
            m.report="入网 "+actual.getCount();
            break;
        }
        if (tank!=null) {
            var fluid=tank.drain(1000,FluidAction.SIMULATE);
            if (fluid.isEmpty()) return;
            var key=AEFluidKey.of(fluid);
            if (restricted && !filters.contains(key.getId().toString())) return;
            int n=(int)storage.insert(key,fluid.getAmount(),SIMULATE,SOURCE);
            if (n<=0) return;
            var actual=tank.drain(key.toStack(n),FluidAction.EXECUTE);
            if (actual.isEmpty()) return;
            var real=AEFluidKey.of(actual);
            long sent=storage.insert(real,actual.getAmount(),MODULATE,SOURCE);
            m.vault.insertInternal(real,actual.getAmount()-sent);
            m.report="入网 "+sent+" mB";
        }
    }
}
