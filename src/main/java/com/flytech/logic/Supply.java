package com.flytech.logic;

import com.flytech.blockentity.FleetMachine;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.*;
import appeng.api.stacks.AEItemKey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import java.util.*;
import java.util.concurrent.*;
import static appeng.api.config.Actionable.*;
import static com.flytech.logic.Automation.SOURCE;

/** One outstanding calculation per machine. Never wait for a planning thread on the server tick. */
public final class Supply {
    private Future<ICraftingPlan> pending;
    private IGrid original;
    private AEItemKey product;
    private long retry, requested;
    private static final Map<Item,Item> BLOCKS=Map.of(
        Items.IRON_INGOT,Items.IRON_BLOCK, Items.GOLD_INGOT,Items.GOLD_BLOCK, Items.COAL,Items.COAL_BLOCK,
        Items.DIAMOND,Items.DIAMOND_BLOCK, Items.REDSTONE,Items.REDSTONE_BLOCK, Items.EMERALD,Items.EMERALD_BLOCK,
        Items.LAPIS_LAZULI,Items.LAPIS_BLOCK, Items.COPPER_INGOT,Items.COPPER_BLOCK, Items.WHEAT,Items.HAY_BLOCK);

    public void cancel() {
        if (pending!=null) pending.cancel(true);
        pending=null; original=null; product=null;
    }
    static void need(FleetMachine source,AEItemKey key) {
        if (source.gridNode()==null) return;
        var g=source.gridNode().getGrid();
        for (var d:Fleet.devices) if (d instanceof FleetMachine f && f.kind.equals("fabricator")
                && f.enabled() && f.options.getBoolean("work") && f.fleet()==source.fleet()
                && f.isOnline() && f.gridNode().getGrid()==g) {
            f.supply.order(f,g,key,1); return;
        }
    }
    // Called only when the next placement still lacks its item. The job belongs to the
    // plan corner, but the requester must be the online corner elected for this frame.
    private String constructionStatus="";
    private long started;
    void resetConstruction(){cancel();retry=0;constructionStatus="";}
    String construction(FleetMachine port,AEItemKey key,int batch){
        var g=port.plant.grid();long now=port.getLevel().getGameTime();
        if(g==null){cancel();return "等待 ME 网络";}
        if(pending!=null&&(original!=g||!key.equals(product)||requested>batch||now-started>600)){
            cancel();retry=0;
        }
        if(pending!=null){
            if(!pending.isDone())return constructionStatus;
            port.report="等待合成 "+key.getId().getPath();
            finish(port,g);return constructionStatus=port.report;
        }
        if(now<retry)return constructionStatus;
        started=now;order(port,g,key,batch);
        return constructionStatus=port.report;
    }
    private void order(FleetMachine m,IGrid g,AEItemKey key,long n) {
        long now=m.getLevel().getGameTime();
        if (pending!=null || now<retry) return;
        var service=g.getCraftingService();
        if (service.isRequesting(key)) { m.report="合成中 "+key.getId().getPath(); return; }
        retry=now+40;
        if (!service.canEmitFor(key)&&!service.isCraftable(key)) { m.report="缺样板 "+key.getId().getPath(); return; }
        original=g; product=key; requested=Math.min(256,n);
        var requester=new ICraftingSimulationRequester() {
            @Override public appeng.api.networking.security.IActionSource getActionSource() { return SOURCE; }
            @Override public appeng.api.networking.IGridNode getGridNode() { return m.gridNode(); }
        };
        pending=service.beginCraftingCalculation(m.getLevel(),requester,key,requested,CalculationStrategy.REPORT_MISSING_ITEMS);
        m.report="计算 "+key.getId().getPath();
    }
    private void finish(FleetMachine m,IGrid g) {
        if (pending==null || !pending.isDone()) return;
        try {
            var plan=pending.get();
            var svc=g.getCraftingService();
            if (original!=g || svc.isRequesting(product)) return;
            if (m.kind.equals("stock_keeper") && (!product.equals(item(m)) ||
                    count(g,product)>m.options.getInt("limit")-requested)) return;
            if (plan.simulation()) {
                var missing=plan.missingItems().iterator();
                m.report=missing.hasNext()?"缺原料 "+missing.next().getKey().getId().getPath():"原料不足"; return;
            }
            var res=svc.submitJob(plan,null,null,false,SOURCE);
            if (res.successful()) Milestones.award(m,"order");
            m.report=res.successful() ? "已提交 "+product.getId().getPath() : "未提交 "+res.errorCode();
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        catch (ExecutionException|CancellationException e) { m.report="计算失败"; }
        finally { cancel(); }
    }
    static AEItemKey item(FleetMachine m) {
        var id=ResourceLocation.tryParse(m.options.getString("filter"));
        if (id==null || !BuiltInRegistries.ITEM.containsKey(id)) return null;
        var i=BuiltInRegistries.ITEM.get(id);
        return i==Items.AIR ? null : AEItemKey.of(i);
    }
    static long count(IGrid g,AEItemKey k) {
        return g.getStorageService().getInventory().extract(k,Long.MAX_VALUE,SIMULATE,SOURCE);
    }
    static void tick(ServerLevel l,FleetMachine m,IGrid g) {
        var o=m.options;
        if (!o.getBoolean("work")) { m.supply.cancel(); return; }
        switch(m.kind) {
            case "wireless_interface" -> {
                if (!o.contains("target")) { m.report="未绑定容器"; return; }
                var p=BlockPos.of(o.getLong("target"));
                if (!p.closerThan(m.getBlockPos(),m.chip("range")?129:65) || !l.isLoaded(p)) { m.report="超距或未加载"; return; }
                if (Fleet.pay(g,24)) Automation.transfer(l,m,g.getStorageService().getInventory(),p);
                else m.report="缺电";
            }
            case "fabricator" -> m.supply.finish(m,g);
            case "stock_keeper","recycler" -> {
                var key=item(m);
                if (key==null || !o.contains("limit")) { m.report="请设单个物品及数量"; return; }
                if (m.supply.pending!=null) { m.supply.finish(m,g); return; }
                long n=count(g,key), limit=o.getInt("limit");
                if (m.kind.equals("stock_keeper") && n<limit && m.supply.retry>l.getGameTime()) return;
                m.report=n+" / "+limit;
                if (m.kind.equals("stock_keeper")) {
                    if (n<limit) m.supply.order(m,g,key,limit-n);
                } else if (n>limit) recycle(l,m,g,key,n-limit);
            }
        }
    }
    private static void recycle(ServerLevel l,FleetMachine m,IGrid g,AEItemKey key,long extra) {
        var inv=g.getStorageService().getInventory();
        if (m.options.getBoolean("void")) {
            if (Fleet.pay(g,8)) m.report="已销毁 "+inv.extract(key,Math.min(16,extra),MODULATE,SOURCE);
            return;
        }
        Item result=BLOCKS.get(key.getItem());
        if (result==null) { m.report="无压缩配方，保留"; return; }
        var out=AEItemKey.of(result);
        if (extra<9 || inv.insert(out,1,SIMULATE,SOURCE)!=1 || !Fleet.pay(g,16)) return;
        int got=(int)inv.extract(key,9,MODULATE,SOURCE);
        if (got!=9 || inv.insert(out,1,MODULATE,SOURCE)!=1) Automation.refund(l,m,inv,key,got);
        else m.report="已压缩 "+result.getDescription().getString();
    }
    static int[] projection(FleetMachine m) {
        var plan=m.options.getList("plan",10);
        int n=Math.min(192,plan.size());
        int[] points=new int[n*2];
        for (int i=0;i<n;i++) {
            var e=plan.getCompound(i*plan.size()/n);
            points[i*2]=e.getInt("offset");
            points[i*2+1]=Block.getId(BuiltInRegistries.BLOCK.get(ResourceLocation.parse(e.getString("block"))).defaultBlockState());
        }
        return points;
    }
}
