package com.flytech.logic;

import appeng.api.networking.*;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import java.util.*;
import java.util.concurrent.*;
import static appeng.api.config.Actionable.SIMULATE;
import static com.flytech.logic.Automation.SOURCE;

/** Limit concurrent AE calculations per planner and recheck the grid and deficit before submission. */
final class StockPlanner {
    AEKey sample;
    private final Map<AEKey,Long> goals=new LinkedHashMap<>();
    final Map<AEKey,Long> low=new LinkedHashMap<>();
    private final Set<AEKey> filling=new HashSet<>();
    private final Map<AEKey,StockPlanner> parallel=new LinkedHashMap<>();
    private boolean worker;
    private int cursor;
    private Future<ICraftingPlan> pending;
    private AEKey target;
    private IGrid grid;
    private long amount,started,nextCheck;
    private boolean preview;
    String status="未设置保有量";
    final List<String> report=new ArrayList<>();

    void save(CompoundTag t,HolderLookup.Provider regs) {
        var list=new ListTag();
        goals.forEach((k,v)->{
            var e=new CompoundTag(); e.put("key",k.toTagGeneric(regs)); e.putLong("n",v); e.putLong("low",low.getOrDefault(k,v)); list.add(e);
        });
        t.put("goals",list);
        if(sample!=null)t.put("sample",sample.toTagGeneric(regs));
    }
    void read(CompoundTag t,HolderLookup.Provider regs) {
        cancel(); goals.clear();low.clear();filling.clear();
        sample=t.contains("sample")?AEKey.fromTagGeneric(regs,t.getCompound("sample")):null;
        for(var entry:t.getList("goals",10)) {
            var e=(CompoundTag)entry;
            var k=AEKey.fromTagGeneric(regs,e.getCompound("key"));
            if(k!=null && e.getLong("n")>0) {goals.put(k,e.getLong("n"));low.put(k,e.contains("low")?e.getLong("low"):e.getLong("n"));}
            status="已载入 "+goals.size()+" 个目标";
        }
    }
    boolean previewing() { return pending!=null && preview; }
    void cancel() {
        parallel.values().forEach(StockPlanner::cancel);parallel.clear();
        clearCalculation();
    }
    private void clearCalculation() {
        if(pending!=null) pending.cancel(true);
        pending=null; grid=null;
    }
    String set(long n) {
        if(sample==null) return "请先点击快捷栏样本或在样板页选取产物";
        if(n<=0) { goals.remove(sample);low.remove(sample); return status="已移除目标"; }
        goals.put(sample,n);low.put(sample,n);
        return status="保有 "+name(sample)+" × "+n;
    }
    String next() {
        if(goals.isEmpty()) return "暂无保有目标";
        var keys=new ArrayList<>(goals.keySet());
        sample=keys.get((keys.indexOf(sample)+1)%keys.size());
        return "已选 "+name(sample);
    }
    private static String name(AEKey key) { return key.getDisplayName().getString(); }
    private static long count(IGrid grid,AEKey key) {
        return grid.getStorageService().getInventory().extract(key,Long.MAX_VALUE,SIMULATE,SOURCE);
    }
    void snapshot(CompoundTag n,IGrid g) {
        n.putString("sample",sample==null?"未选样本":name(sample)+(sample instanceof AEFluidKey?" (mB)":""));
        n.putLong("stock",sample==null || g==null?0:count(g,sample));
        n.putLong("goal",goals.getOrDefault(sample,0L));
        n.putInt("goals",goals.size());
        n.putString("status",status);
    }
    String plan(FleetMachine m,AEKey key,long num,boolean analyze) {
        if(key==null || m==null) return "请选样本并连接 ME 网络";
        if(pending!=null) return "正在计算，请稍候";
        var g=m.gridNode().getGrid();
        var svc=g.getCraftingService();
        if(analyze) report.clear();
        if(!analyze && !svc.canEmitFor(key) && !svc.isCraftable(key) && IndustryPanel.source(m,key))return status="调度采集 · "+name(key);
        if(!svc.canEmitFor(key)&&!svc.isCraftable(key)) {
            if(analyze&&m.getLevel() instanceof net.minecraft.server.level.ServerLevel l){
                for(var h:l.getRecipeManager().getRecipes()){
                    var recipe=Workshop.describe(l,h);
                    if(recipe!=null&&recipe.outputs().containsKey(key)){report.add("检查工厂或样板 · "+recipe.type());break;}
                }
            }
            return status="缺少样板 · "+name(key);
        }
        if(!analyze && svc.isRequesting(key)) return status="合成中 · "+name(key);
        grid=g; target=key; amount=num; preview=analyze; started=m.plant==null?m.getLevel().getGameTime():m.getLevel().getServer().getTickCount();
        var node=m.gridNode();
        var requester=new ICraftingSimulationRequester() {
            @Override public IActionSource getActionSource() { return SOURCE; }
            @Override public IGridNode getGridNode() { return node; }
        };
        pending=svc.beginCraftingCalculation(m.getLevel(),requester,key,num,CalculationStrategy.REPORT_MISSING_ITEMS);
        return status="计算 "+name(key)+" × "+num;
    }
    void tick(FleetMachine m,long time) {
        var g=m.gridNode().getGrid();
        if(!parallel.isEmpty()){
            var it=parallel.entrySet().iterator();
            while(it.hasNext()){
                var entry=it.next();var task=entry.getValue();var k=entry.getKey();
                if(!goals.containsKey(k)){task.cancel();it.remove();continue;}
                task.goals.put(k,goals.get(k));task.tick(m,time);
                if(task.pending==null){status=task.status;it.remove();}
            }
        }
        if(pending!=null) {
            if(grid!=g || time-started>600) { cancel(); status="网络变更或计算超时"; return; }
            if(!pending.isDone()) return;
            try {
                var p=pending.get();
                if(preview) {
                    report.clear();
                    long idle=g.getCraftingService().getCpus().stream().filter(c->!c.isBusy()).count();
                    if(idle==0)report.add("缺空闲 CPU");
                    if(g.getEnergyService().getStoredPower()<64)report.add("AE 储能低于 64");
                    report.add(name(target)+" ×"+amount+"  /  "+p.bytes()+" B  /  "+p.patternTimes().size()+" 道工序");
                    p.patternTimes().entrySet().stream().max(Map.Entry.comparingByValue()).ifPresent(e->
                        report.add("最多批次 · "+name(e.getKey().getPrimaryOutput().what())+" ×"+e.getValue()));
                    for(var e:p.missingItems()) report.add("缺料 · "+name(e.getKey())+" ×"+e.getLongValue());
                    for(var e:p.usedItems()) report.add("消耗 · "+name(e.getKey())+" ×"+e.getLongValue());
                    status=p.simulation()?"试算缺料，未下单":"试算完成，未下单";
                } else if(p.simulation()) {
                    for(var e:p.missingItems())IndustryPanel.source(m,e.getKey());
                    var it=p.missingItems().iterator();
                    status=it.hasNext()?"缺料 · "+name(it.next().getKey()):"材料不足";
                } else if(!g.getCraftingService().isRequesting(target)
                        && count(g,target)<=goals.getOrDefault(target,0L)-amount) {
                    var result=g.getCraftingService().submitJob(p,null,null,false,SOURCE);
                    status=result.successful()?"补货 "+name(target)+" ×"+amount:"等待 CPU · "+result.errorCode();
                }
            } catch(InterruptedException ex) { Thread.currentThread().interrupt(); }
            catch(ExecutionException | CancellationException ex) { status="计算失败"; }
            finally { clearCalculation(); }
        } else if(!worker && !goals.isEmpty() && time>=nextCheck) {
            nextCheck=time+40;
            var keys=new ArrayList<>(goals.keySet());
            int slots=Math.clamp(g.getCraftingService().getCpus().stream().filter(c->!c.isBusy()).limit(4).count(),1,4);
            for(int i=0;i<Math.min(16,keys.size())&&parallel.size()+(pending!=null?1:0)<slots;i++){
                var k=keys.get(Math.floorMod(cursor++,keys.size()));
                if(parallel.containsKey(k))continue;
                long missing=goals.get(k)-count(g,k);
                if(missing<=0)filling.remove(k);
                if(goals.get(k)-missing<low.getOrDefault(k,goals.get(k)))filling.add(k);
                if(missing<=0||!filling.contains(k)){if(pending==null)status="已达标 · "+name(k);continue;}
                if(pending==null)plan(m,k,Math.min(missing,65536),false);
                else{
                    var task=new StockPlanner();task.worker=true;task.goals.put(k,goals.get(k));
                    task.plan(m,k,Math.min(missing,65536),false);
                    if(task.pending!=null)parallel.put(k,task);
                }
            }
        }
    }
}
