package com.flytech.logic;

import appeng.api.crafting.*;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.events.GridCraftingCpuChange;
import appeng.api.stacks.*;
import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.core.definitions.*;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.flytech.blockentity.FleetMachine;
import com.flytech.mixin.CarrierCpuAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import java.util.*;
import static appeng.api.config.Actionable.SIMULATE;

/** One CPU per linked carrier. AE2 owns crafting plans, reservations, CPU status and cancellation. */
public final class DeckProvider implements ICraftingProvider {
    private final FleetMachine port;
    private final Map<Flagship,CraftingCPUCluster> cpus=new LinkedHashMap<>();
    private final Map<IPatternDetails,Workshop.Process> patterns=new LinkedHashMap<>();
    private volatile Map<IPatternDetails,RecipeRouting.Score> scores=Map.of();
    private final Map<AEKey,Long> watchedStock=new HashMap<>();
    private RecipeRouting.Mode rankedMode;
    private Set<String> mask=Set.of();
    private int fleetId=-1;
    private Object recipes;
    private AEItemKey frequency;
    private boolean rotatePair;
    public DeckProvider(FleetMachine port) { this.port=port; }
    private final List<CraftingCPUCluster> matrix=new ArrayList<>();
    private Set<String> local=Set.of();
    public Collection<CraftingCPUCluster> cpus() {
        if(matrix.isEmpty())return cpus.values();
        if(cpus.isEmpty())return matrix;
        var all=new ArrayList<>(matrix);
        all.addAll(cpus.values());
        return all;
    }
    long busyMatrixSlots(){return matrix.stream().filter(CraftingCPUCluster::isBusy).count();}
    public void matrix(boolean on){
        if(on==!matrix.isEmpty())return;
        if(on){
            var saved=port.options.getCompound("matrixCPU");
            for(int i=0;i<1024;i++){
                var cpu=newCpu(null);matrix.add(cpu);
                if(saved.contains("slot"+i))cpu.readFromNBT(saved.getCompound("slot"+i),port.getLevel().registryAccess());
                else if(i==0&&!saved.isEmpty()&&!saved.contains("version"))cpu.readFromNBT(saved,port.getLevel().registryAccess());
            }
        }else{saveMatrix();matrix.clear();}
        notifyGrid();
    }
    public void saveMatrix(){
        if(matrix.isEmpty())return;
        var saved=new CompoundTag();saved.putInt("version",2);
        for(int i=0;i<matrix.size();i++){
            var cpu=matrix.get(i);
            if(!cpu.isBusy()&&cpu.craftingLogic.getLastLink()==null)continue;
            var tag=new CompoundTag();cpu.writeToNBT(tag,port.getLevel().registryAccess());saved.put("slot"+i,tag);
        }
        port.options.put("matrixCPU",saved);
    }
    void factories(Set<String> ids){
        if(!local.equals(ids)||!ids.isEmpty()){local=Set.copyOf(ids);refresh();}
    }

    private CraftingCPUCluster newCpu(Flagship ship) {
        var pos=port.getBlockPos();
        final int number=matrix.size()+1;
        var cpu=new CraftingCPUCluster(pos,pos);
        var core=new CraftingBlockEntity(AEBlockEntities.CRAFTING_UNIT.get(),pos,AEBlocks.CRAFTING_UNIT.block().defaultBlockState()) {
            @Override public IGridNode getActionableNode() { return port.gridNode(); }
            @Override public void saveChanges() { port.setChanged(); }
            @Override public int getAcceleratorThreads() { return 0; }
            @Override public appeng.block.crafting.AbstractCraftingUnitBlock<?> getUnitBlock() { return AEBlocks.CRAFTING_UNIT.block(); }
            @Override public long getStorageBytes() { return Integer.MAX_VALUE; }
            @Override public Component getCustomName() { return Component.literal(ship==null?"量子计算矩阵 #"+number: "星穹母舰 #"+ship.fleet+" · "+ship.getStringUUID().substring(0,6)); }
        };
        core.setLevel(port.getLevel());
        var access=(CarrierCpuAccess)(Object)cpu;
        access.flytech$attach(core); access.flytech$parallel(Integer.MAX_VALUE);
        cpu.updateName();
        if(ship!=null && ship.cpuTag!=null) {
            cpu.readFromNBT(ship.cpuTag,ship.registryAccess()); ship.cpuTag=null;
        }
        return cpu;
    }
    void attach(Flagship ship) {
        if(!cpus.containsKey(ship)) {
            cpus.put(ship,newCpu(ship)); notifyGrid();
        }
        refresh();
    }
    void detach(Flagship ship) {
        var cpu=cpus.remove(ship);
        if(cpu==null) return;
        ship.cpuTag=new CompoundTag();
        cpu.writeToNBT(ship.cpuTag,ship.registryAccess());
        if(!port.isRemoved()) { notifyGrid(); refresh(); }
    }
    CraftingCPUCluster cpu(Flagship ship) { return cpus.get(ship); }
    private void notifyGrid() {
        var node=port.gridNode();
        if(node!=null) node.getGrid().postEvent(new GridCraftingCpuChange(node));
    }
    // ME matches every output component. Announce the actual pair frequency before a plan
    // is calculated and allocate the next one only after AE2 has received the previous order.
    private Workshop.Process pair(Workshop.Process process,ServerLevel l) {
        if(frequency==null) {
            if(port.options.contains("nextPair")) {
                var key=AEKey.fromTagGeneric(l.registryAccess(),port.options.getCompound("nextPair"));
                if(key instanceof AEItemKey item) frequency=item;
            }
            if(frequency==null) {
                var result=(AEItemKey)process.outputs().keySet().iterator().next();
                var stack=result.toStack(2);
                appeng.blockentity.qnb.QuantumBridgeBlockEntity.assignFrequency(stack);
                frequency=AEItemKey.of(stack);
                port.options.put("nextPair",frequency.toTagGeneric(l.registryAccess()));
                port.setChanged();
            }
        }
        return new Workshop.Process(process.holder(),process.type(),process.inputs(),Map.of(frequency,2L));
    }
    static boolean encodable(Workshop.Process r) {
        if(r.outputs().isEmpty() || r.outputs().size()>3) return false;
        long count=r.inputs().stream().filter(i->!i.tool()).map(i->i.choices().getFirst()).distinct().count();
        return count>0 && count<=9;
    }
    private static boolean accepts(Set<String> installed,Workshop.Process process){
        if(installed.contains(process.type()))return true;
        var recipe=process.holder().value();
        return installed.contains("普通熔炉")&&recipe instanceof net.minecraft.world.item.crafting.SmeltingRecipe
                ||installed.contains("烟熏炉")&&recipe instanceof net.minecraft.world.item.crafting.SmokingRecipe;
    }
    private void refresh() {
        if(!(port.getLevel() instanceof ServerLevel l)) return;
        if(rotatePair && frequency!=null && port.isOnline() && cpus.keySet().stream().noneMatch(s->s.workshop.hasOutput())
                && !port.gridNode().getGrid().getCraftingService().isRequesting(frequency)) {
            port.options.remove("nextPair"); port.setChanged(); frequency=null; rotatePair=false; recipes=null;
        }
        Set<String> installed=new HashSet<>(local);
        for(var s:cpus.keySet()) for(var f:s.layout()) if(s.installed(f)) installed.add(f.title);
        var manager=l.getRecipeManager();
        if(fleetId==port.fleet() && mask.equals(installed) && FactoryCatalog.get(l)==recipes) return;
        fleetId=port.fleet();
        var rules=RecipeRouting.get(l,fleetId);
        recipes=FactoryCatalog.get(l); mask=installed; patterns.clear();
        if(!mask.isEmpty()) for(var holder:manager.getRecipes()) {
            var process=Workshop.describe(l,holder);
            if(process==null || (!local.isEmpty() && process.unique()) || !accepts(mask,process) || !encodable(process)) continue;
            if(!rules.allows(process)) continue;
            if(process.unique()) process=pair(process,l);
            var input=new LinkedHashMap<AEKey,Long>();
            for(var i:process.inputs()) if(!i.tool()) input.merge(i.choices().getFirst(),i.count(),Long::sum);
            var stack=PatternDetailsHelper.encodeProcessingPattern(stacks(input),stacks(process.outputs()));
            var pattern=PatternDetailsHelper.decodePattern(stack,l);
            if(pattern!=null) patterns.putIfAbsent(pattern,process);
        }
        // Skip rebuilding hundreds of scores on idle networks.
        watchedStock.clear();
        for(var process:patterns.values()) for(var input:process.inputs())
            for(var key:input.choices()) watchedStock.put(key,0L);
        rankedMode=null;
        updateScores();
        ICraftingProvider.requestUpdate(port.mainNode());
    }
    void rulesChanged() { recipes=null; refresh(); }
    boolean working() {
        if(cpus.values().stream().anyMatch(CraftingCPUCluster::isBusy)
                || cpus.keySet().stream().anyMatch(s->s.workshop.pending() || s.workshop.hasOutput())) return true;
        if(!port.isOnline()) return false;
        var service=port.gridNode().getGrid().getCraftingService();
        return service.getCpus().stream().anyMatch(cpu->cpu.isBusy());
    }
    void updateScores() {
        if(patterns.isEmpty() || !port.isOnline() || !(port.getLevel() instanceof ServerLevel l)) {
            scores=Map.of(); rankedMode=null; return;
        }
        var stock=port.gridNode().getGrid().getStorageService().getCachedInventory();
        var rules=RecipeRouting.get(l,port.fleet());
        boolean dirty=rankedMode!=rules.mode();
        for(var e:watchedStock.entrySet()) {
            long value=stock.get(e.getKey());
            if(e.getValue()!=value) { e.setValue(value); dirty=true; }
        }
        if(!dirty) return;
        rankedMode=rules.mode();
        var next=new HashMap<IPatternDetails,RecipeRouting.Score>();
        patterns.forEach((pattern,recipe)->next.put(pattern,rules.score(port.fleet(),recipe,stock)));
        scores=Map.copyOf(next);
    }
    // Preserve positions belonging to other fleets and regular AE2 providers.
    public static Collection<IPatternDetails> order(List<DeckProvider> sources,AEKey product,Collection<IPatternDetails> original) {
        if(original==null || original.size()<2 || sources==null || sources.isEmpty()) return original;
        var result=new ArrayList<>(original);
        var ranks=new HashMap<IPatternDetails,RecipeRouting.Score>();
        var positions=new HashMap<Integer,List<Integer>>();
        for(var source:sources) {
            var snapshot=source.scores;
            if(snapshot.isEmpty()) continue;
            for(int i=0;i<result.size();i++) {
                var pattern=result.get(i);
                var score=snapshot.get(pattern);
                if(score!=null && product.equals(pattern.getPrimaryOutput().what()) && ranks.putIfAbsent(pattern,score)==null)
                    positions.computeIfAbsent(score.group(),ignored->new ArrayList<>()).add(i);
            }
        }
        for(var indices:positions.values()) {
            if(indices.size()<2) continue;
            var sorted=indices.stream().map(result::get)
                    .sorted(Comparator.comparing(ranks::get,RecipeRouting.Score.ORDER)).toList();
            for(int i=0;i<indices.size();i++) result.set(indices.get(i),sorted.get(i));
        }
        return result;
    }

    private static List<GenericStack> stacks(Map<AEKey,Long> values) {
        return values.entrySet().stream().map(e->new GenericStack(e.getKey(),e.getValue())).toList();
    }
    @Override public Set<AEKey> getEmitableItems(){return port.plant==null?Set.of():port.plant.emitted;}
    @Override public List<IPatternDetails> getAvailablePatterns() { return List.copyOf(patterns.keySet()); }
    private int cursor;
    private Collection<Flagship> dispatch() {
        if(cpus.size()<2) return cpus.keySet();
        var ships=new ArrayList<>(cpus.keySet());
        Collections.rotate(ships,-Math.floorMod(cursor++,ships.size()));
        return ships;
    }
    @Override public boolean isBusy() { return !port.enabled() || !port.isOnline() || (cpus.isEmpty() && (local.isEmpty() || !port.active)); }
    public int batch(IPatternDetails pattern,appeng.crafting.inv.ListCraftingInventory inventory,
                     appeng.api.networking.energy.IEnergyService power,int requested) {
        var recipe=patterns.get(pattern);
        if(recipe==null || isBusy()) return 0;
        var grid=port.gridNode().getGrid();
        var perRun=new KeyCounter();
        for(var entry:recipe.inputs()) {
            if(entry.tool()) {
                if(entry.choices().stream().noneMatch(k->grid.getStorageService().getInventory()
                        .extract(k,entry.count(),SIMULATE,Automation.SOURCE)>=entry.count())) return 0;
            } else perRun.add(entry.choices().getFirst(),entry.count());
        }
        for(var e:perRun) {
            long have=inventory.extract(e.getKey(),e.getLongValue()*requested,SIMULATE);
            requested=(int)Math.min(requested,have/e.getLongValue());
        }
        if(requested<2) return 0;
        var multiplier=appeng.api.config.PowerMultiplier.CONFIG;
        double cost=appeng.crafting.execution.CraftingCpuHelper.calculatePatternPower(new KeyCounter[]{perRun});
        if(cost>0) requested=(int)Math.min(requested,power.extractAEPower(cost*requested,SIMULATE,multiplier)/cost);
        for(var ship:dispatch()) {
            if(ship.isRemoved() || !ship.supports(recipe.type()) || ship.network(false)!=grid) continue;
            int count=(int)Math.min(requested,ship.workshop.room(ship,recipe));
            if(count<2) continue;
            var apply=appeng.api.config.Actionable.MODULATE;
            if(power.extractAEPower(cost*count,apply,multiplier)+.0001<cost*count) return 0;
            if(!ship.workshop.accept(ship,recipe,count)) return 0;
            if(recipe.unique()) rotatePair=true;
            for(var e:perRun) inventory.extract(e.getKey(),e.getLongValue()*count,apply);
            return count;
        }
        return 0;
    }
    @Override public boolean pushPattern(IPatternDetails pattern,KeyCounter[] inputs) {
        var recipe=patterns.get(pattern);
        if(recipe==null || isBusy()) return false;
        var grid=port.gridNode().getGrid();
        var provided=new KeyCounter();
        for(var counter:inputs) provided.addAll(counter);
        for(var entry:recipe.inputs()) {
            if(entry.tool()) {
                if(entry.choices().stream().noneMatch(k->grid.getStorageService().getInventory()
                        .extract(k,entry.count(),SIMULATE,Automation.SOURCE)>=entry.count())) return false;
            } else {
                var key=entry.choices().getFirst();
                if(provided.get(key)<entry.count()) return false;
                provided.remove(key,entry.count());
            }
        }
        provided.removeZeros();
        if(provided.size()!=0) return false;
        if(port.plant!=null && accepts(local,recipe)){
            if(!port.plant.spend(Math.max(1,64/port.rate()))) return false;
            recipe.outputs().forEach(port.vault::insertInternal);
            return true;
        }
        for(var ship:dispatch()) {
            if(!ship.isRemoved() && ship.supports(recipe.type()) && ship.network(false)==grid
                    && ship.workshop.accept(ship,recipe,1)) {
                if(recipe.unique()) rotatePair=true;
                return true;
            }
        }
        return false;
    }
}
