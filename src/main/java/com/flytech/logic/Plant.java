package com.flytech.logic;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.stacks.*;
import com.flytech.FlyTech;
import com.flytech.block.StarGlass;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.*;
import java.util.*;
import static appeng.api.config.Actionable.*;
import static com.flytech.logic.Automation.SOURCE;

public final class Plant implements IEnergyStorage,IItemHandler {
    public static final Set<String> TYPES=Set.of("area_import","area_export","area_power","area_pattern","area_tick","area_repair","area_builder","area_demolisher","area_farm","area_balance","crystal_garden","crystal_refinery","reconstructor","singularity_press","resonator","industry_hub","quantum_matrix","fusion_reactor","void_rift","space_elevator","artificial_sun","dimension_core","dyson_sphere","quantum_copier","universal_factory","black_hole","infinite_core","star_dock","terraformer","star_gate","ship_mine","ship_replicator","ship_collector","ship_production","ship_transport","ship_satellite","ship_hangar");
    public static boolean supports(String id){return TYPES.contains(id);}
    final FleetMachine m;
    final StockPlanner planner=new StockPlanner();
    final ItemStackHandler input=new ItemStackHandler(9){
        @Override protected void onContentsChanged(int slot){m.setChanged();}
    };
    final String id;
    List<AEItemKey> seeds;
    Set<AEKey> emitted=Set.of();
    final Map<AEKey,Long> harvests=new LinkedHashMap<>();
    AEItemKey orderSeed;
    boolean legacyFrame;
    int power;
    int targetCursor;
    BlueprintSurvey survey;
    net.minecraft.nbt.ListTag measuredPlan;
    BlockPos planSize;
    String buildResult="";
    int skipped;
    long nextTransform;
    long last,flow,stock;
    Item requested;
    long requestUntil;
    Item mineral(ServerLevel l){
        if(requested!=null&&requestUntil>=l.getGameTime())return requested;
        var selected=selected();if(Empire.ore(selected))return selected;
        return ORES[l.random.nextInt(ORES.length)];
    }

    String metrics="";
    static final int MAX=1_000_000_000;
    static final String[] CRYSTALS={"starglass_crystal","pure_starglass","superconducting_starglass","quantum_starglass","void_starglass","eternal_starglass","stellar_starglass","singularity_starglass","genesis_starglass"};
    public Plant(FleetMachine m){this.m=m;id=m.kind;}
    public void close(){planner.cancel();}
    public void save(CompoundTag t,HolderLookup.Provider r){
        if(Structure.radius(id)>0)t.putBoolean("legacyFrame",legacyFrame);
        if(id.equals("terraformer")&&m.options.getBoolean("work"))t.putInt("terrainProgress",m.scan);
        if(id.equals("dyson_sphere"))t.putString("stellarReserve",Empire.bank(this).toString());
        if(id.equals("black_hole"))t.putLong("massPoints",m.options.getLong("points"));
        if(id.equals("star_dock")){t.putInt("drones",m.options.getInt("drones"));t.putBoolean("fighters",m.options.getBoolean("fighters"));}
        if(power>0)t.putInt("power",power);
        t.put("materials",input.serializeNBT(r));
        var goals=new CompoundTag();planner.save(goals,r);t.put("policy",goals);
    }
    public void load(CompoundTag t,HolderLookup.Provider r){
        // Pre-2.2 industrial saves always have a materials tag, even when their slots are empty.
        legacyFrame=Structure.radius(id)>0&&!MegaWorks.IDS.contains(id)&&(t.contains("legacyFrame")?t.getBoolean("legacyFrame"):t.contains("materials"));
        if(t.contains("terrainProgress"))m.scan=Math.max(0,t.getInt("terrainProgress"));
        if(t.contains("stellarReserve"))m.options.putString("stellarFE",t.getString("stellarReserve"));
        if(t.contains("massPoints"))m.options.putLong("points",t.getLong("massPoints"));
        if(t.contains("drones")){m.options.putInt("drones",t.getInt("drones"));m.options.putBoolean("fighters",t.getBoolean("fighters"));}
        power=Math.clamp(t.getInt("power"),0,MAX);
        if(t.contains("materials"))input.deserializeNBT(r,t.getCompound("materials"));
        planner.read(t.getCompound("policy"),r);
    }
    public int getEnergyStored(){return power;}
    public int getMaxEnergyStored(){return MAX;}
    public boolean canExtract(){return generator();}
    public boolean canReceive(){return !generator();}
    public int receiveEnergy(int n,boolean sim){
        int k=canReceive()?Math.clamp(n,0,MAX-power):0;
        if(!sim&&k>0){power+=k;m.setChanged();}return k;
    }
    public int extractEnergy(int n,boolean sim){
        int k=canExtract()?Math.clamp(n,0,power):0;
        if(!sim&&k>0){power-=k;m.setChanged();}return k;
    }
    public int getSlots(){return 18;}
    public int getSlotLimit(int i){return 64;}
    public boolean isItemValid(int i,ItemStack s){return !id.equals("infinite_core")&&i>=0&&i<9;}
    public ItemStack insertItem(int i,ItemStack s,boolean sim){return isItemValid(i,s)?input.insertItem(i,s,sim):s;}
    private AEItemKey output(int i){
        for(var k:m.vault.view().keySet())if(k instanceof AEItemKey item && i--==9)return item;
        return null;
    }
    public ItemStack getStackInSlot(int i){
        if(id.equals("infinite_core"))return ItemStack.EMPTY;
        if(i<9)return input.getStackInSlot(i);
        var k=output(i);return k==null?ItemStack.EMPTY:k.toStack((int)Math.min(k.getMaxStackSize(),m.vault.view().getLong(k)));
    }
    public ItemStack extractItem(int i,int n,boolean sim){
        // Automation may drain finished goods only. The owner can retrieve materials from the panel.
        if(id.equals("infinite_core")||i<9)return ItemStack.EMPTY;
        var k=output(i);if(k==null||n<=0)return ItemStack.EMPTY;
        int got=(int)m.vault.extract(k,Math.min(k.getMaxStackSize(),n),sim?SIMULATE:MODULATE,SOURCE);
        return got==0?ItemStack.EMPTY:k.toStack(got);
    }
    IGrid grid(){return m.isOnline()?m.gridNode().getGrid():null;}
    static final class Flux {
        static final AEKey FE=resolve();
        static AEKey resolve(){
            if(!net.neoforged.fml.ModList.get().isLoaded("appflux"))return null;
            try{
                String path="com.glodblock.github.appflux.common.me.key.";
                var type=Class.forName(path+"type.EnergyType");
                return (AEKey)Class.forName(path+"FluxKey").getMethod("of",type).invoke(null,type.getField("FE").get(null));
            }catch(ReflectiveOperationException|LinkageError e){FlyTech.LOGGER.warn("Applied Flux key unavailable",e);return null;}
        }
    }
    // All internal prices are expressed in FE. The local buffer absorbs partial transactions.
    int price(int cost){return m.chip("efficiency")?Math.max(1,cost/2):cost;}
    boolean spend(int cost){return spendExact(price(cost));}
    boolean spendExact(int cost){
        var g=grid();
        if(power<cost && canReceive() && g!=null){
            int missing=cost-power;
            if(Flux.FE!=null)receiveEnergy((int)g.getStorageService().getInventory().extract(Flux.FE,missing,MODULATE,SOURCE),false);
            missing=cost-power;
            if(missing>0&&Fleet.pay(g,missing/2d))receiveEnergy(missing,false);
        }
        if(power<cost&&canReceive()&&m.fleet()>0)Empire.draw(this,cost-power);
        if(power<cost){m.report="等待 "+cost+" FE / "+(cost/2)+" AE";return false;}
        power-=cost;m.setChanged();return true;
    }
    boolean generator(){return id.equals("fusion_reactor")||id.equals("artificial_sun")||id.equals("dyson_sphere");}
    private void generate(ServerLevel l){
        int watts=switch(id){case "fusion_reactor"->65536;case "artificial_sun"->1048576;default->16777216;};
        boolean boost=id.equals("fusion_reactor")&&m.options.getBoolean("boost");
        if(boost)watts*=4;
        if(id.equals("fusion_reactor")&&power<=MAX-watts){
            int fuel=m.options.getInt("fuel");
            if(fuel>0||take(AEItemKey.of(StarGlass.CRYSTAL.get()),1)){
                int burns=Math.min(boost?4:1,fuel>0?fuel:120);
                m.options.putInt("fuel",(fuel>0?fuel:120)-burns);power+=65536*burns;
            }else m.report="等待星璃水晶";
        }else if(!id.equals("fusion_reactor"))power=Math.min(MAX,power+watts);
        int before=power;
        var node=m.gridNode();
        if(id.equals("artificial_sun")){AreaWork.broadcast(l,this);Empire.sun(l,this);}
        if(id.equals("dyson_sphere")){Empire.reserve(this);before=power;}
        if(node!=null&&power>0){
            var g=node.getGrid();
            var es=g.getEnergyService();
            if(!node.isPowered() || es.getStoredPower()<100)inject(es,Math.min(4096,power));
            if(m.isOnline()&&Flux.FE!=null&&power>0)
                power-=(int)g.getStorageService().getInventory().insert(Flux.FE,power,MODULATE,SOURCE);
            inject(es,power);
        }
        for(var side:Direction.values()){
            if(power<=0)break;
            var p=m.getBlockPos().relative(side);
            if(!l.isLoaded(p)||!Claims.allowed(l,p,m))continue;
            var target=l.getCapability(Capabilities.EnergyStorage.BLOCK,p,side.getOpposite());
            if(target!=null&&target.canReceive())power-=Math.clamp(target.receiveEnergy(power,false),0,power);
        }
        if(before>0)m.report=(m.report.startsWith("等待")?"等待燃料 · ":"")+"已输出 "+(before-power)+" FE / 10t";
        m.setChanged();
    }
    private void inject(appeng.api.networking.energy.IEnergyService es,int n){
        if(n>1)power-=Math.clamp((int)Math.ceil(n-es.injectPower(n/2d,MODULATE)*2),0,n);
    }
    void flush(){
        var g=grid();if(g==null)return;
        for(var k:List.copyOf(m.vault.view().keySet())){
            long n=g.getStorageService().getInventory().insert(k,m.vault.view().getLong(k),MODULATE,SOURCE);
            if(n>0)m.vault.extract(k,n,MODULATE,SOURCE);
        }
    }
    boolean available(AEItemKey k,int n){
        if(k==null)return false;
        for(int i=0;i<9;i++)if(k.matches(input.getStackInSlot(i)))n-=input.getStackInSlot(i).getCount();
        return n<=0||grid()!=null&&grid().getStorageService().getInventory().extract(k,n,SIMULATE,SOURCE)==n;
    }
    boolean take(AEItemKey k,int n){
        if(k==null||n<=0)return false;
        int local=0;
        for(int i=0;i<9;i++)if(k.matches(input.getStackInSlot(i)))local+=input.getStackInSlot(i).getCount();
        if(local<n){
            var g=grid();if(g==null)return false;
            var inv=g.getStorageService().getInventory();
            if(inv.extract(k,n-local,SIMULATE,SOURCE)<n-local)return false;
            long got=inv.extract(k,n-local,MODULATE,SOURCE);
            if(got!=n-local){m.vault.insertInternal(k,got);return false;}
            n=local;
        }
        for(int i=0;i<9&&n>0;i++)if(k.matches(input.getStackInSlot(i)))n-=input.extractItem(i,n,false).getCount();
        return true;
    }
    void put(ItemStack s,int factor){if(!s.isEmpty())m.vault.insertInternal(AEItemKey.of(s),(long)s.getCount()*factor);}
    void produce(Item item,int n){put(new ItemStack(item),n);m.report=item.getDescription().getString()+" ×"+n;}
    static Item item(String id){return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id.contains(":")?id:"flytech:"+id));}
    static final Item[] ORES={Items.IRON_INGOT,Items.COPPER_INGOT,Items.GOLD_INGOT,Items.REDSTONE,Items.EMERALD,Items.LAPIS_LAZULI,Items.DIAMOND,Items.COAL,Items.QUARTZ,Items.NETHERITE_SCRAP,Items.ENDER_PEARL,Items.AMETHYST_SHARD};
    Item selected(){var name=ResourceLocation.tryParse(m.options.getString(id.equals("black_hole")||id.equals("quantum_copier")?"sampleId":"filter"));return name==null?Items.AIR:BuiltInRegistries.ITEM.get(name);}
    void update(ServerLevel l){
        boolean working=m.enabled()&&m.owner()!=null;
        if(working&&Structure.radius(id)>0)working=Structure.formed(l,m);
        if(working&&id.startsWith("ship_"))working=ShipSystems.docked(l,m);
        if(!working){planner.cancel();Empire.off(this);if(!m.enabled())m.report="已暂停";m.syncVisual(false,new int[0]);m.deck.matrix(false);return;}
        if(Empire.special(l,this))return;
        flush();
        m.report="运行中";
        if(generator())generate(l);
        else if(id.equals("industry_hub")||id.equals("ship_production")||id.equals("dimension_core")){
            if(grid()==null)m.report="等待 ME 网络";
            else if(spend(16))IndustryPanel.control(this,l);
        }else if(id.equals("quantum_matrix")){
            boolean on=grid()!=null&&spend(128);
            m.deck.matrix(on);m.report=on?"1024 个量子 CPU · 忙碌 "+m.deck.busyMatrixSlots():"等待 ME 供电";
        }else if(id.equals("resonator"))AreaWork.resonate(l,this);
        else if(id.startsWith("ship_"))ShipSystems.work(l,this);
        else for(int i=0;i<m.rate();i++)if(!process(l))break;
        flush();
        m.syncVisual(!m.report.startsWith("等待"),new int[0]);
    }
    private boolean process(ServerLevel l){
        switch(id){
            case "crystal_refinery" -> {
                for(int i=0;i<CRYSTALS.length-1;i++){
                    var k=AEItemKey.of(item(CRYSTALS[i]));
                    if(!input.getStackInSlot(0).isEmpty()&&!k.matches(input.getStackInSlot(0)))continue;
                    if(selected()!=Items.AIR&&selected()!=item(CRYSTALS[i+1]))continue;
                    if(!available(k,4))continue;
                    if(!spend(32<<i))return false;
                    if(take(k,4)){produce(item(CRYSTALS[i+1]),1);return true;}
                }
                m.report="等待 4 颗同级星璃";return false;
            }
            case "crystal_garden" -> {
                for(var dir:Direction.values()){
                    var p=m.getBlockPos().relative(dir);
                    if(!l.isLoaded(p)||!Claims.allowed(l,p,m))continue;
                    var s=l.getBlockState(p);
                    if(s.getBlock() instanceof StarGlass.Matrix||s.getBlock() instanceof BuddingAmethystBlock
                        ||BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().contains("budding")){
                        if(!spend(40))return false;
                        for(var face:Direction.values()){
                            var q=p.relative(face);
                            if(!l.isLoaded(q)||!Claims.allowed(l,q,m))continue;
                            var b=l.getBlockState(q);
                            if(b.getBlock() instanceof AmethystClusterBlock&&BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath().endsWith("cluster")){
                                var drops=Automation.drops(l,q,b,m);
                                if(l.removeBlock(q,false))for(var drop:drops)put(drop,1);
                            }
                        }
                        for(int i=0;i<12;i++)l.getBlockState(p).randomTick(l,p,l.random);
                        m.report="培育中";return true;
                    }
                }
                m.report="等待相邻母岩";return false;
            }
            case "singularity_press" -> {
                var k=selected()==Items.AIR?AEItemKey.of(input.getStackInSlot(0)):AEItemKey.of(selected());
                if(k==null||!available(k,512)||!spend(256)||!take(k,512)){m.report="等待同种材料 ×512 和电力";return false;}
                produce(item("industrial_singularity"),1);
            }
            case "reconstructor" -> {
                Item target=selected();
                if(!Arrays.asList(ORES).contains(target)){m.report="指定基础矿产 ID";return false;}
                if(!available(AEItemKey.of(Items.COBBLESTONE),8)||!spend(4096)||!take(AEItemKey.of(Items.COBBLESTONE),8)){m.report="等待圆石 ×8 和电力";return false;}
                produce(target,1);
            }
            case "void_rift","space_elevator" -> {
                if(id.equals("space_elevator")&&m.options.getBoolean("orbit"))return Empire.satellite(l,this);
                if(!spend(8192))return false;
                var ore=mineral(l);
                produce(ore,id.equals("void_rift")?16:64);
            }
            default -> {return false;}
        }
        return true;
    }
}
