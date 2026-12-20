package com.flytech.logic;

import appeng.api.networking.*;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.recipes.entropy.EntropyRecipe;
import appeng.recipes.handlers.*;
import appeng.recipes.transform.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.material.*;
import java.util.*;
import java.util.concurrent.*;
import static appeng.api.config.Actionable.*;

/** Bulk operations are accounted per production line. Unaccepted output travels with the ship. */
final class Workshop {
    private final Map<AEKey,Long> buffer=new LinkedHashMap<>();
    private final Map<String,Long> used=new HashMap<>();
    private long cycle=Long.MIN_VALUE;
    private Future<ICraftingPlan> job;
    void collect(ItemStack stack) {
        if(!stack.isEmpty()) buffer.merge(AEItemKey.of(stack),(long)stack.getCount(),Long::sum);
    }
    boolean hasOutput() { return !buffer.isEmpty(); }
    void deliver(IGrid grid) { if(hasOutput()) flush(grid,Automation.SOURCE); }
    private long capacity(long tick,String f) {
        if(tick!=cycle) { used.clear(); cycle=tick; }
        return (long)Factory.SPEED-used.getOrDefault(f,0L);
    }
    // AE2 records the expected output after pushPattern returns, so defer injection to the next entity tick.
    long room(Flagship ship,Process recipe) {
        if(hasOutput() && cycle!=ship.level().getGameTime()) return 0;
        return capacity(ship.level().getGameTime(),recipe.type);
    }
    boolean accept(Flagship ship,Process recipe,int count) {
        var f=recipe.type;
        if(room(ship,recipe)<count) return false;
        ship.industry.fabricate(ship,f);
        used.merge(f,(long)count,Long::sum);
        recipe.outputs.forEach((k,n)->buffer.merge(k,n*count,Long::sum));
        return true;
    }
    private IGrid original;
    private UUID requester;
    String status="";

    void save(CompoundTag t,HolderLookup.Provider regs) {
        var list=new ListTag();
        buffer.forEach((k,v)->{var entry=new CompoundTag(); entry.put("key",k.toTagGeneric(regs));
            entry.putLong("amount",v); list.add(entry);});
        t.put("buffer",list);
    }
    void read(CompoundTag t,HolderLookup.Provider regs) {
        buffer.clear();
        for(var item:t.getList("buffer",10)) {
            var entry=(CompoundTag)item;
            var key=AEKey.fromTagGeneric(regs,entry.getCompound("key"));
            if(key!=null && entry.getLong("amount")>0) buffer.put(key,entry.getLong("amount"));
        }
    }
    boolean pending() { return job!=null; }
    void cancel() {
        if(job!=null) { job.cancel(true); status="计算已取消"; }
        job=null; original=null; requester=null;
    }
    void order(ServerPlayer p,IGrid g,AEKey key) {
        if(pending()) { status="正在计算上一单"; return; }
        var service=g.getCraftingService();
        if(!service.isCraftable(key)) { status="样板已下线"; return; }
        var source=IActionSource.ofPlayer(p);
        var node=g.getNodes().iterator().next();
        var who=new ICraftingSimulationRequester() {
            public IActionSource getActionSource() { return source; }
            public IGridNode getGridNode() { return node; }
        };
        original=g; requester=p.getUUID();
        job=service.beginCraftingCalculation(node.getLevel(),who,key,key instanceof AEFluidKey?1000:1,
                CalculationStrategy.REPORT_MISSING_ITEMS);
        status="计算 ME 合成计划中…";
    }
    void tick(Flagship ship,ServerPlayer p,IGrid g) {
        if(!ship.manage(p)) { cancel(); return; }

        if(job==null) return;
        if(g!=original || !p.getUUID().equals(requester)) { cancel(); return; }
        if(!job.isDone()) return;
        try {
            var plan=job.get();
            if(plan.simulation()) { status="缺少原料，未提交"; return; }
            var result=g.getCraftingService().submitJob(plan,null,null,false,IActionSource.ofPlayer(p));
            status=result.successful()?"已提交至 ME 合成 CPU":"提交失败 "+result.errorCode();
        } catch(InterruptedException e) { Thread.currentThread().interrupt(); status="计算中断"; }
        catch(ExecutionException | CancellationException e) { status="合成计算失败"; }
        finally { job=null; original=null; requester=null; }
    }
    private void flush(IGrid g,IActionSource source) {
        var inv=g.getStorageService().getInventory();
        buffer.replaceAll((k,n)->n-inv.insert(k,n,MODULATE,source));
        buffer.values().removeIf(n->n<=0);
        status=buffer.isEmpty()?"已回存 ME 网络":"暂存舰内，等待 ME 空间";
    }

    record Input(List<AEKey> choices,long count,boolean tool) {}
    record Process(RecipeHolder<?> holder,String type,List<Input> inputs,Map<AEKey,Long> outputs) {
        boolean unique() {
            return type.equals("爆炸") && outputs.size()==1 && outputs.keySet().iterator().next().getId().toString().equals("ae2:quantum_entangled_singularity");
        }
    }
    private static AEFluidKey fluid(Fluid f) {
        return AEFluidKey.of(f instanceof FlowingFluid flow?flow.getSource():f);
    }
    private static void add(List<Input> in,Ingredient ingredient,boolean tool) {
        if(ingredient==null || ingredient.isEmpty()) return;
        in.add(new Input(Arrays.stream(ingredient.getItems()).filter(i->!i.isEmpty() && ingredient.test(i))
                .map(i->(AEKey)AEItemKey.of(i)).toList(),1,tool));
    }
    private static void output(Map<AEKey,Long> out,ItemStack item) {
        if(!item.isEmpty()) out.merge(AEItemKey.of(item),(long)item.getCount(),Long::sum);
    }
    static Process describe(ServerLevel l,RecipeHolder<?> holder) {
        var catalog=FactoryCatalog.get(l);
        try {
            return describeRecipe(l,holder,catalog);
        } catch(RuntimeException ex) {
            if(catalog.failed.add(holder.id())) com.flytech.FlyTech.LOGGER.warn("Incompatible ship recipe {}",holder.id(),ex);
            return null;
        }
    }
    private static Process describeRecipe(ServerLevel l,RecipeHolder<?> holder,FactoryCatalog catalog) {
        var r=holder.value();
        var in=new ArrayList<Input>();
        var out=new LinkedHashMap<AEKey,Long>();
        String type;
        if(r instanceof InscriberRecipe ins) {
            type="压印";
            boolean reuse=ins.getProcessType()==InscriberProcessType.INSCRIBE;
            add(in,ins.getMiddleInput(),false);
            add(in,ins.getTopOptional(),reuse); add(in,ins.getBottomOptional(),reuse);
        } else if(r instanceof ChargerRecipe ch) {
            type="充能"; add(in,ch.getIngredient(),false);
        } else if(r instanceof TransformRecipe tr) {
            for(var i:r.getIngredients()) add(in,i,false);
            var condition=tr.getCircumstance();
            if(condition.isExplosion()) {
                type="爆炸"; add(in,Ingredient.of(Items.TNT),false);
            } else {
                type="浸泡";
                in.add(new Input(condition.getFluidsForRendering().stream().map(f->(AEKey)fluid(f)).distinct().toList(),1000,true));
            }
        } else if(r instanceof EntropyRecipe er) {
            type="熵变";
            er.getInput().block().ifPresent(b->add(in,Ingredient.of(b.block()),false));
            er.getInput().fluid().ifPresent(f->in.add(new Input(List.of(fluid(f.fluid())),f.fluid()==Fluids.FLOWING_WATER?125:1000,false)));
            er.getOutput().block().ifPresent(b->output(out,new ItemStack(b.block())));
            er.getOutput().fluid().ifPresent(f->out.put(fluid(f.fluid()),f.fluid()==Fluids.FLOWING_WATER?125L:1000L));
            er.getDrops().forEach(stack->output(out,stack));
        } else if(r.getClass()==ShapedRecipe.class || r.getClass()==ShapelessRecipe.class
                || catalog.recipeSource(holder.id()) && (r instanceof ShapedRecipe || r instanceof ShapelessRecipe)) {
            type="装配";
            var crafting=(CraftingRecipe)r;
            var stacks=new ArrayList<ItemStack>();
            for(var i:r.getIngredients()) {
                if(i.isEmpty()) { stacks.add(ItemStack.EMPTY); continue; }
                var choices=i.getItems();
                if(choices.length==0 || choices[0].isEmpty()) return null;
                stacks.add(choices[0].copyWithCount(1));
                // Container returns and output components must match the exact item we encode.
                in.add(new Input(List.of(AEItemKey.of(choices[0])),1,false));
            }
            int w=r instanceof ShapedRecipe shaped?shaped.getWidth():Math.min(3,stacks.size());
            if(w==0 || w>3 || stacks.size()>9) return null;
            while(stacks.size()%w!=0) stacks.add(ItemStack.EMPTY);
            var input=CraftingInput.of(w,stacks.size()/w,stacks);
            if(!crafting.matches(input,l)) return null;
            var result=crafting.assemble(input,l.registryAccess());
            if(result.isEmpty()) return null;
            output(out,result);
            for(var remainder:crafting.getRemainingItems(input)) output(out,remainder);
        } else if(r.getClass()==StonecutterRecipe.class || r.getClass()==SmeltingRecipe.class
                || r.getClass()==BlastingRecipe.class || r.getClass()==SmokingRecipe.class || r.getClass()==CampfireCookingRecipe.class
                || catalog.recipeSource(holder.id()) && (r instanceof StonecutterRecipe || r instanceof AbstractCookingRecipe)) {
            type=r instanceof StonecutterRecipe?"切石":"熔炼";
            for(var i:r.getIngredients()) add(in,i,false);
        } else return catalog.machines.get(holder);
        if(!(r instanceof EntropyRecipe || r instanceof CraftingRecipe)) output(out,r.getResultItem(l.registryAccess()));
        if(in.isEmpty() || (out.isEmpty() && !(r instanceof EntropyRecipe)) || in.stream().anyMatch(i->i.choices.isEmpty())) return null;
        return new Process(holder,type,in,out);
    }
    String run(ServerPlayer p,IGrid g,Process process,boolean bulk) {
        var factory=process.type();
        if(!(p.getVehicle() instanceof Flagship ship) || !ship.supports(factory)) return "请先安装对应工厂";
        var level=p.serverLevel();
        if(RecipeRouting.get(level,ship.fleet).disabled(process)) return "此配方已禁用，请先在调度页启用";
        if(level.getRecipeManager().byKey(process.holder.id()).orElse(null)!=process.holder) return "配方已刷新，请重新打开";
        if(!buffer.isEmpty()) return "先为 ME 腾出输出空间";
        var source=IActionSource.ofPlayer(p);
        var inv=g.getStorageService().getInventory();
        var required=new LinkedHashMap<AEKey,Long>();
        var consume=new LinkedHashMap<AEKey,Long>();
        var items=new ArrayList<ItemStack>();
        for(var input:process.inputs) {
            var key=input.choices.stream().filter(k->{
                long need=required.getOrDefault(k,0L)+input.count;
                return inv.extract(k,need,SIMULATE,source)==need;
            }).findFirst().orElse(null);
            if(key==null) return "缺少 "+input.choices.getFirst().getId().getPath()+" ×"+input.count;
            required.merge(key,input.count,Long::sum);
            if(!input.tool) {
                consume.merge(key,input.count,Long::sum);
                if(key instanceof AEItemKey item) items.add(item.toStack());
            }
        }
        long batches=Math.min(bulk && !process.unique()?Factory.SPEED:1,capacity(level.getGameTime(),factory));
        for(var entry:consume.entrySet()) {
            long count=entry.getValue();
            long reserve=required.get(entry.getKey())-count;
            long available=inv.extract(entry.getKey(),count*batches+reserve,SIMULATE,source);
            batches=Math.min(batches,(available-reserve)/count);
        }
        if(batches<1) return "本刻已达上限或缺料";
        var output=new LinkedHashMap<>(process.outputs);
        if(process.holder.value() instanceof TransformRecipe tr) {
            var input=new TransformRecipeInput(items.subList(0,tr.getIngredients().size()));
            // AE2 world transformations use their circumstance and ingredients, never Recipe.matches.
            output.clear(); output(output,tr.assemble(input,level.registryAccess()));
        }
        for(var e:output.entrySet()) if(inv.insert(e.getKey(),e.getValue(),SIMULATE,source)<e.getValue()) return "ME 输出空间不足";
        final long amount=batches;
        output.replaceAll((k,n)->n*amount);
        consume.replaceAll((k,n)->n*amount);
        if(!Fleet.pay(g,256)) return "加工需要 256 AE";
        for(var e:consume.entrySet()) {
            long n=inv.extract(e.getKey(),e.getValue(),MODULATE,source);
            if(n>0) buffer.put(e.getKey(),n);
            if(n!=e.getValue()) { flush(g,source); return "库存有变，原料退回或暂存"; }
        }
        used.merge(factory,amount,Long::sum);
        buffer.clear(); buffer.putAll(output); flush(g,source);
        ship.industry.fabricate(ship,factory);
        return "完成 "+amount+" 次 · "+status;
    }
}
