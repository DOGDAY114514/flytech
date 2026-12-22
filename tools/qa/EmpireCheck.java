package com.flytech.logic;

import appeng.api.stacks.*;
import appeng.api.config.Actionable;
import com.flytech.FlyTech;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.nbt.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.*;
import java.nio.file.*;

@EventBusSubscriber(modid="flytech",value=Dist.CLIENT)
public class EmpireCheck {
    static int ticks,age;
    static final BlockPos P=new BlockPos(46,157,38), C=P.offset(2,-1,2);
    static FleetMachine farm,hub,generator,refinery,builder,matrix;
    static ServerLevel l;
    static volatile CompoundTag constructionView,frameView;
    static final BlockPos WORKSHOP=P.offset(-12,0,-12), FRAME=WORKSHOP.offset(-1,0,1);
    static FleetMachine draftsman,materials;
    static CompoundTag cell(String block,int x,int y,int z){
        var e=new CompoundTag();e.putString("block",block);e.putLong("at",new BlockPos(x,y,z).asLong());return e;
    }
    static Block block(String name){return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(name));}
    static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        FlyTech.LOGGER.info("[industry2] PASS "+message);
    }
    static FleetMachine put(ServerPlayer p,BlockPos at,String id){
        l.setBlockAndUpdate(at,FlyTech.MODULES.get(id).get().defaultBlockState());
        var m=(FleetMachine)l.getBlockEntity(at);m.placedBy(p);
        // The compact fixtures below reproduce 2.1 saves in a shared test area.
        if(Structure.radius(id)>0)loadOldFrame(m);
        return m;
    }
    static void loadOldFrame(FleetMachine m){
        var old=new CompoundTag();m.plant.save(old,l.registryAccess());old.remove("legacyFrame");
        m.plant.load(old,l.registryAccess());
    }
    static final List<String> FRAMES=List.of("quantum_matrix","fusion_reactor","void_rift","space_elevator","artificial_sun","dimension_core","dyson_sphere","quantum_copier","universal_factory","black_hole","infinite_core","star_dock","terraformer","star_gate");
    static void largeFrame(ServerPlayer p,int index){
        var id=FRAMES.get(index);var plan=IndustrialFrame.plan(id);
        if(index>=7){
            for(var q:plan.parts())l.getChunk(P.getX()+q.x()>>4,P.getZ()+q.z()>>4);
            check(plan.parts().stream().noneMatch(q->q.x()==0&&q.y()==0&&q.z()==0),"clear controller site "+id);
        }
        var base=P.above(96);
        l.setBlockAndUpdate(base,FlyTech.MODULES.get(id).get().defaultBlockState());
        var m=(FleetMachine)l.getBlockEntity(base);m.placedBy(p);
        var tip=plan.parts().stream().filter(part->!part.glass()).reduce((a,b)->b).orElseThrow();
        var at=base.offset(tip.x(),tip.y(),tip.z());
        check(!m.plant.legacyFrame&&Structure.missingCount(l,m)==plan.parts().size(),"new full frame "+id);
        if(index==0){
            loadOldFrame(m);Structure.assemble(p,m,true);
            check(m.plant.legacyFrame&&Structure.formed(l,m),"2.1 anchor migration");
            l.setBlockAndUpdate(at,Blocks.OBSIDIAN.defaultBlockState());
            Structure.assemble(p,m);
            check(l.getBlockState(at).is(Blocks.OBSIDIAN)&&m.plant.legacyFrame&&Structure.formed(l,m),"blocked expansion keeps old frame online");
            l.removeBlock(at,false);
        }
        var status=Structure.assemble(p,m);
        var snap=new CompoundTag();Structure.snapshot(m,snap);
        check(!m.plant.legacyFrame&&Structure.formed(l,m)&&snap.getInt("frameMetal")==0&&snap.getInt("frameGlass")==0,"assembled full frame "+id+" "+status);
        if(id.equals("quantum_matrix")){
            var slots=new CompoundTag();slots.putInt("version",2);var job=new CompoundTag();job.putLong("marker",987654321L);
            slots.put("slot1023",job);m.options.put("matrixCPU",slots);m.options.putUUID("portId",p.getUUID());
            var data=Block.getDrops(m.getBlockState(),l,base,m).getFirst().get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA).copyTag();
            var restored=new FleetMachine(base,m.getBlockState());restored.loadWithComponents(data,l.registryAccess());
            check(restored.options.getCompound("matrixCPU").equals(slots)&&restored.options.size()==1&&restored.owner()==null&&restored.fleet()==0,"matrix CPU slot retained without previous network identity");
            m.options.remove("matrixCPU");m.options.remove("portId");
        }
        var saved=Block.getDrops(m.getBlockState(),l,base,m).getFirst().get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA).copyTag();
        check(saved.contains("legacyFrame")&&!saved.getBoolean("legacyFrame"),"drop keeps large frame "+id);
        m.plant.load(saved,l.registryAccess());
        l.removeBlock(at,false);m.plant.update(l);
        check(!m.plant.legacyFrame&&!m.active&&!Structure.formed(l,m)&&Structure.missingCount(l,m)==1,"outer frame loss "+id);
        if(index==0){
            p.setGameMode(GameType.SURVIVAL);
            try{
                var frame=com.flytech.block.StarGlass.CASING.get().asItem();
                var glass=com.flytech.block.StarGlass.GLASS.get().asItem();
                l.removeBlock(base.offset(-2,2,2),false);
                m.plant.input.setStackInSlot(0,new ItemStack(glass));
                Structure.assemble(p,m);
                check(m.plant.input.getStackInSlot(0).getCount()==1&&l.isEmptyBlock(at),"short stock takes nothing");
                p.getInventory().add(new ItemStack(frame,2));
                Structure.assemble(p,m);
                check(p.getInventory().countItem(frame)==1&&m.plant.input.getStackInSlot(0).isEmpty()&&Structure.formed(l,m),"survival frame repair exact payment");
            }finally{p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=true;p.onUpdateAbilities();}
        }
        Structure.assemble(p,m);
        check(Structure.formed(l,m),"repair full frame "+id);
        if(id.equals("terraformer")){
            var q=base.east(5);l.setBlockAndUpdate(q,Blocks.STONE.defaultBlockState());m.plant.power=1024;
            FlyerSelection.clear(p);FlyerSelection.select(p,q);FlyerSelection.select(p,q);
            IndustryPanel.action(p,m,"digLand","");m.plant.update(l);check(l.getBlockState(q).is(Blocks.STONE),"terrain confirmation");
            IndustryPanel.action(p,m,"digLand","CLEAR");m.plant.update(l);check(l.isEmptyBlock(q)&&!m.options.getBoolean("work"),"terraformer excavates selected block");
            FlyerSelection.clear(p);
        }
        if(id.equals("star_gate")){
            m.bind(871);var q=base.west(12);l.setBlockAndUpdate(q.below(),Blocks.STONE.defaultBlockState());
            var mark=FlightLog.get(l).add(871,"gate",l,q);var cargo=new net.minecraft.world.entity.item.ItemEntity(l,base.getX()+1.5,base.getY()+1,base.getZ()+.5,new ItemStack(Items.AMETHYST_SHARD,7));
            l.addFreshEntity(cargo);m.plant.power=8192;
            String result=IndustryPanel.action(p,m,"jumpCargo",""+mark.id());
            check(m.plant.power==0&&l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new net.minecraft.world.phys.AABB(q)).stream().anyMatch(e->e.getItem().getCount()==7),"gate preserves cargo "+result);
            var blocked=new net.minecraft.world.entity.item.ItemEntity(l,base.getX()+1.5,base.getY()+1,base.getZ()+.5,new ItemStack(Items.IRON_INGOT)){
                @Override public net.minecraft.world.entity.Entity changeDimension(net.minecraft.world.level.portal.DimensionTransition t){return null;}
            };
            l.addFreshEntity(blocked);m.plant.power=8192;
            String failed=IndustryPanel.action(p,m,"jumpCargo",""+mark.id());
            boolean refunded=failed.contains("失败")&&m.plant.power==8192;
            m.plant.power=8192;l.setBlockAndUpdate(q.below(),Blocks.MAGMA_BLOCK.defaultBlockState());
            boolean safe=IndustryPanel.action(p,m,"jumpCargo",""+mark.id()).contains("安全")&&m.plant.power==8192;
            m.plant.power=8192;l.setBlockAndUpdate(q.below(),Blocks.STONE.defaultBlockState());l.setBlockAndUpdate(q,Blocks.FIRE.defaultBlockState());
            boolean fire=IndustryPanel.action(p,m,"jumpCargo",""+mark.id()).contains("安全")&&m.plant.power==8192;
            l.removeBlock(q,false);m.plant.power=4096;
            boolean discounted=m.install("efficiency")&&IndustryPanel.action(p,m,"jumpCargo",""+mark.id()).contains("失败")&&m.plant.power==4096;
            blocked.discard();l.removeBlock(q.below(),false);
            check(refunded&&safe&&fire&&discounted,"gate cancels safely refund="+refunded+" magma="+safe+" fire="+fire+" discount="+discounted);
        }
        if(id.equals("quantum_copier")){
            var held=p.getMainHandItem();p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Items.DIAMOND));
            IndustryPanel.action(p,m,"scanItem","");p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,held);
            m.options.putBoolean("work",true);m.plant.receiveEnergy(65536,false);m.plant.update(l);
            check(m.vault.view().getLong(AEItemKey.of(Items.DIAMOND))==1&&m.plant.power==0,"replication consumes exactly one cycle");
        }
        if(id.equals("black_hole")){
            IndustryPanel.action(p,m,"eat","minecraft:cobblestone,10");check(!m.options.getBoolean("work"),"black hole requires DELETE");
            IndustryPanel.action(p,m,"eat","minecraft:cobblestone,10,DELETE");check(m.options.getBoolean("work")&&m.options.getLong("reserveCount")==10,"black hole reserve");
            m.options.putLong("points",513);IndustryPanel.action(p,m,"redeem","");check(m.options.getLong("points")==1&&m.vault.view().getLong(AEItemKey.of(Plant.item("industrial_singularity")))==1,"matter exchange");
        }
        if(id.equals("infinite_core"))check(m.plant.insertItem(0,new ItemStack(Items.STONE),false).getCount()==1,"ME-only core blocks hopper access");
        if(id.equals("dyson_sphere")){
            m.plant.power=500000000;Empire.reserve(m.plant);var tmp=new CompoundTag();m.plant.save(tmp,l.registryAccess());m.options.remove("stellarFE");m.plant.load(tmp,l.registryAccess());
            check(Empire.bank(m.plant).longValue()+m.plant.power==500000000,"stellar reserve round trip");
            for(String invalid:List.of("-234","invalid")){
                m.options.putString("stellarFE",invalid);check(Empire.bank(m.plant).signum()==0,"invalid stellar reserve ignored "+invalid);
            }
        }
        if(id.equals("fusion_reactor")){
            m.plant.input.setStackInSlot(0,new ItemStack(Plant.item("starglass_crystal")));IndustryPanel.action(p,m,"boost","");m.plant.update(l);
            check(m.plant.power==262144&&m.options.getInt("fuel")==116,"fusion overclock charges four cycles");
        }
        for(var part:plan.parts())l.removeBlock(base.offset(part.x(),part.y(),part.z()),false);
        l.removeBlock(base,false);
    }
    static FleetMachine dimensionCore,remoteOutput,coreStorage;
    static final Map<String,FleetMachine> extractors=new LinkedHashMap<>();
    static FleetMachine sphere,sphereStorage,liveFactory,liveCore,liveDock,liveHole;
    static FleetMachine remoteMesh;
    static FleetMachine install(ServerPlayer p,BlockPos base,String id){
        for(var q:IndustrialFrame.plan(id).parts())l.getChunk(base.getX()+q.x()>>4,base.getZ()+q.z()>>4);
        var m=put(p,base,id);m.bind(851);l.setBlockAndUpdate(base.below(),block("ae2:creative_energy_cell").defaultBlockState());
        var msg=Structure.assemble(p,m);check(Structure.formed(l,m),"live setup "+id+" "+msg);return m;
    }
    static void multiblocks(ServerPlayer p,int t)throws Exception{
        if(t==90){
            liveFactory=install(p,P.above(29),"universal_factory");
            l.setBlockAndUpdate(P.above(30).east(4),Blocks.FURNACE.defaultBlockState());
            liveCore=install(p,P.above(29).east(33),"infinite_core");
            liveHole=install(p,P.above(20).west(58),"black_hole");
            var buffer=put(p,liveHole.getBlockPos().west(),"graphite_storage");
            buffer.vault.insertInternal(AEItemKey.of(Items.COBBLESTONE),522);buffer.vault.insertInternal(AEItemKey.of(Items.EMERALD),5);
        }
        if(t==186){
            check(liveFactory.isOnline()&&liveFactory.plant.grid().getCraftingService().isCraftable(AEItemKey.of(Items.STONE)),"universal factory publishes stone");
            var inv=liveCore.plant.grid().getStorageService().getInventory();
            for(var k:List.of(AEItemKey.of(Items.DIAMOND),AEFluidKey.of(net.minecraft.world.level.material.Fluids.WATER),Plant.Flux.FE)){
                check(inv.insert(k,4000000000L,Actionable.MODULATE,Automation.SOURCE)==4000000000L&&liveCore.vault.view().getLong(k)==4000000000L,"large ME deposit "+k);
            }
            l.removeBlock(liveCore.getBlockPos().offset(2,2,2),false);liveCore.plant.update(l);
            check(inv.extract(AEItemKey.of(Items.DIAMOND),1,Actionable.SIMULATE,Automation.SOURCE)==0,"broken core unmounts without loss");
            Structure.assemble(p,liveCore);liveCore.plant.update(l);
            check(inv.extract(AEItemKey.of(Items.DIAMOND),1,Actionable.MODULATE,Automation.SOURCE)==1,"storage remounts");
        }
        if(t==192){
            check(liveHole.isOnline(),"black hole ME online");
            IndustryPanel.action(p,liveHole,"eat","minecraft:cobblestone,10,DELETE");
            for(int i=0;i<3;i++)liveHole.plant.update(l);
            var buffer=(FleetMachine)l.getBlockEntity(liveHole.getBlockPos().west());
            check(liveHole.options.getLong("points")==512&&buffer.vault.view().getLong(AEItemKey.of(Items.COBBLESTONE))==10&&buffer.vault.view().getLong(AEItemKey.of(Items.EMERALD))==5,"black hole drains only surplus from ME");
            IndustryPanel.action(p,liveHole,"redeem","");liveHole.plant.update(l);
            check(buffer.vault.view().getLong(AEItemKey.of(Plant.item("industrial_singularity")))==1,"redeemed singularity back in ME");
        }
        if(t==185){
            FleetData.select(l,851,p);liveDock=install(p,P.offset(0,8,74),"star_dock");
            var store=put(p,liveDock.getBlockPos().west(),"graphite_storage");store.vault.insertInternal(AEItemKey.of(Items.STONE),12);
            liveDock.plant.input.setStackInSlot(0,new ItemStack(Plant.item("quantum_starglass"),17));
        }
        if(t==275){
            var dock=liveDock;var o=dock.options;dock.plant.power=250000;
            IndustryPanel.action(p,dock,"makeWing","");IndustryPanel.action(p,dock,"makeDrone","");
            check(dock.isOnline()&&o.getBoolean("fighters")&&o.getInt("drones")==1&&dock.plant.input.getStackInSlot(0).isEmpty(),"shipyard charges 17 crystals for a wing and drone");
            var leader=new Flagship(FlyTech.FLAGSHIP.get(),l);var escort=new Flagship(FlyTech.FLAGSHIP.get(),l);
            try{
                int dx=0;
                for(var ship:List.of(leader,escort)){
                    ship.initialize(851,p.getUUID(),FlightLog.link(dock));ship.setPos(dock.getBlockPos().above(55).east(dx).getCenter());dx+=16;
                    l.addFreshEntity(ship);IndustryPanel.action(p,dock,"selectShip",ship.getStringUUID());IndustryPanel.action(p,dock,ship==leader?"lead":"escort","");
                }
                var snap=new CompoundTag();FleetOps.snapshot(dock.plant,snap);
                check(snap.getList("ships",10).size()==2&&escort.getPersistentData().getUUID("ftEscort").equals(leader.getUUID()),"RTS two ships and escort command");
                dock.plant.input.setStackInSlot(0,new ItemStack(Plant.item("artificial_sun")));IndustryPanel.action(p,dock,"mountCore","artificial_sun");FleetOps.ship(escort,l);
                check(escort.energy()>8192,"onboard artificial sun");
                var point=FlightLog.get(l).add(851,"range",l,dock.getBlockPos().above(8));int before=escort.energy();
                IndustryPanel.action(p,dock,"barrage",""+point.id());check(escort.energy()==before-8192,"orbital cannon payment");
                o.putBoolean("pause",true);IndustryPanel.action(p,dock,"recall","");o.putBoolean("pause",false);
                check(!escort.getPersistentData().hasUUID("ftEscort"),"escort cancelled while dock paused");
            }finally{leader.discard();escort.discard();}
            var cells=new ListTag();cells.add(cell("minecraft:stone",0,0,0));o.put("plan",Blueprints.legacy(cells));
            IndustryPanel.action(p,dock,"buildFleet","");dock.plant.update(l);
        }
        if(t==305){
            var dock=liveDock;var o=dock.options;o.putBoolean("pause",true);o.putBoolean("work",true);
            IndustryPanel.action(p,dock,"haltFleet","");o.putBoolean("pause",false);
            check(!o.getBoolean("work"),"paused dock accepts drone recall");
        }
        if(t==307){
            var dock=liveDock;var o=dock.options;var previous=o.getList("plan",10).copy();
            var wide=TagParser.parseTag("{palette:[{Name:'minecraft:stone'}],blocks:[{pos:[0,0,0],state:0},{pos:[64,0,0],state:0}]}");
            NbtIo.writeCompressed(wide,Path.of("schematics/too-wide.nbt"));
            String error=IndustryPanel.action(p,dock,"blueprintFleet","too-wide.nbt");
            check(error.contains("上限")&&!previous.isEmpty()&&previous.equals(o.getList("plan",10)),"oversized drone blueprint retains previous plan");
        }
        if(t==309){
            check(l.getBlockState(liveDock.getBlockPos().east()).is(Blocks.STONE),"shipyard drone places a real block");
            IndustryPanel.action(p,liveDock,"haltFleet","");
            var cells=new ListTag();cells.add(cell("minecraft:stone",5,0,0));
            Blueprints.replace(liveDock,Blueprints.legacy(cells));IndustryPanel.action(p,liveDock,"buildFleet","");
            liveDock.plant.update(l);
            check(!liveDock.flights.isEmpty()&&l.isEmptyBlock(liveDock.getBlockPos().east(6)),"old drone mission launched");
            String loaded=IndustryPanel.action(p,liveDock,"blueprintFleet","base.nbt");IndustryPanel.action(p,liveDock,"buildFleet","");
            check(loaded.startsWith("已导入")&&liveDock.options.getBoolean("work"),"drone replacement mission active");
        }
        if(t==342){
            check(l.isEmptyBlock(liveDock.getBlockPos().east(6)),"replaced drone blueprint cancels in-flight placement");
        }
        if(t==240){
            var out=l.getServer().getLevel(Level.NETHER);var q=new BlockPos(65,201,43);out.setBlockAndUpdate(q,FlyTech.MODULES.get("dimension_core").get().defaultBlockState());
            remoteMesh=(FleetMachine)out.getBlockEntity(q);remoteMesh.placedBy(p);remoteMesh.bind(896);loadOldFrame(remoteMesh);
            for(var part:IndustrialFrame.plan("legacy").parts())out.setBlockAndUpdate(q.offset(part.x(),part.y(),part.z()),com.flytech.block.StarGlass.GLASS.get().defaultBlockState());
            out.setBlockAndUpdate(q.below(),block("ae2:creative_energy_cell").defaultBlockState());remoteMesh.options.putBoolean("mesh",true);dimensionCore.options.putBoolean("mesh",true);
        }
        if(t==315){
            check(remoteMesh.isOnline()&&remoteMesh.plant.grid()==dimensionCore.plant.grid(),"cross-dimension AE grid merge");remoteMesh.options.putBoolean("mesh",false);
        }
        if(t==320){
            sphere.bind(896);sphere.options.putBoolean("relay",true);sphere.plant.power=10000;sphere.options.putString("stellarFE","2000");
            remoteMesh.plant.power=0;Empire.draw(remoteMesh.plant,3000);
            check(sphere.plant.power==9000&&Empire.bank(sphere.plant).signum()==0&&remoteMesh.plant.power==3000,"Dyson interdimensional bank and buffer accounting");
        }
        if(t==353)check(remoteMesh.gridNode().getGrid()!=dimensionCore.gridNode().getGrid(),"cross-dimension AE grid split");
        if(t==180){
            var base=P.above(96);
            l.setBlockAndUpdate(base,FlyTech.MODULES.get("dyson_sphere").get().defaultBlockState());
            sphere=(FleetMachine)l.getBlockEntity(base);sphere.placedBy(p);
            sphereStorage=put(p,base.west(),"graphite_storage");
            l.setBlockAndUpdate(base.below(),block("ae2:creative_energy_cell").defaultBlockState());
            var n=new CompoundTag();IndustryPanel.snapshot(sphere.plant,n);
            n.putString("kind",sphere.kind);n.putBoolean("open",true);frameView=n;
        }
        if(t==304){
            var plan=IndustrialFrame.plan(sphere.kind);
            var frame=AEItemKey.of(com.flytech.block.StarGlass.CASING.get().asItem());
            var glass=AEItemKey.of(com.flytech.block.StarGlass.GLASS.get().asItem());
            check(sphere.isOnline()&&sphereStorage.isOnline(),"sphere ME connection before assembly");
            p.setGameMode(GameType.SURVIVAL);
            try{
                int fromBag=p.getInventory().countItem(frame.getItem());
                check(fromBag==1,"repair left one frame in bag");
                sphere.plant.input.setStackInSlot(0,glass.toStack(10));
                sphereStorage.vault.insertInternal(frame,plan.casing()-fromBag+3);
                sphereStorage.vault.insertInternal(glass,plan.glass()-10+2);
                var result=IndustryPanel.action(p,sphere,"assemble","");
                check(Structure.formed(l,sphere)&&p.getInventory().countItem(frame.getItem())==0&&sphere.plant.input.getStackInSlot(0).isEmpty()
                    &&sphereStorage.vault.view().getLong(frame)==3&&sphereStorage.vault.view().getLong(glass)==2,"survival ME full sphere mixed payment "+result);
                sphere.plant.update(l);
                check(sphere.active&&sphere.plant.power>0,"full sphere generates FE");
            }finally{p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=true;p.onUpdateAbilities();}
        }
        if(t==330)p.teleportTo(l,76,298,91,150,19);
        if(t==100){
            // A separate platform above the main test avoids broadcasting power into the farm.
            var base=P.above(76);
            for(var id:List.of("void_rift","space_elevator","artificial_sun","dyson_sphere")){
                var m=put(p,base,id);
                var corner=base.offset(2,2,2);
                l.setBlockAndUpdate(corner,Blocks.OBSIDIAN.defaultBlockState());
                Structure.assemble(p,m,true);
                check(l.getBlockState(corner).is(Blocks.OBSIDIAN)&&Structure.missingCount(l,m)==8,"blocked assembly preserves site "+id);
                l.removeBlock(corner,false);
                Structure.assemble(p,m,true);
                check(Structure.formed(l,m),"formed "+id);
                if(m.plant.generator()){
                    boolean solar=id.equals("artificial_sun");
                    var target=put(p,base.east(solar?8:1),"reconstructor");
                    m.plant.update(l);
                    check(m.active&&target.plant.power>0&&m.plant.power+target.plant.power>(solar?1000000:16000000),"FE delivery "+id);
                    l.removeBlock(target.getBlockPos(),false);
                }else{
                    m.plant.receiveEnergy(16384,false);
                    m.plant.requested=Items.DIAMOND;m.plant.requestUntil=l.getGameTime()+5;
                    m.plant.update(l);
                    check(m.active&&m.plant.power==8192&&m.vault.view().getLong(AEItemKey.of(Items.DIAMOND))==(id.equals("void_rift")?16:64),"offline batch "+id);
                }
                int energy=m.plant.power;
                l.removeBlock(corner,false);m.plant.update(l);
                check(!m.active&&m.plant.power==energy,"anchor shutdown "+id);
                l.removeBlock(base,false);
                for(int x:new int[]{-2,2})for(int y:new int[]{0,2})for(int z:new int[]{-2,2})l.removeBlock(base.offset(x,y,z),false);
            }
            for(var id:List.of("void_rift","space_elevator")){
                var site=base.north(id.equals("void_rift")?8:16);
                var extractor=put(p,site,id);
                extractors.put(id,extractor);
                if(id.equals("void_rift")){
                    var reserve=put(p,site.west(2),"quantum_matrix");Structure.assemble(p,reserve,true);
                    put(p,site.west(3),"industry_hub");
                }
                put(p,site.west(),"graphite_storage");
                l.setBlockAndUpdate(site.below(),block("ae2:creative_energy_cell").defaultBlockState());
            }
            dimensionCore=put(p,base,"dimension_core");dimensionCore.bind(896);
            Structure.assemble(p,dimensionCore,true);
            check(Structure.formed(l,dimensionCore),"formed dimension_core");
            coreStorage=put(p,base.west(),"graphite_storage");
            l.setBlockAndUpdate(base.below(),block("ae2:creative_energy_cell").defaultBlockState());
            var world=l.getServer().getLevel(Level.NETHER);
            var at=new BlockPos(59,201,43);
            world.setBlockAndUpdate(at,FlyTech.MODULES.get("reconstructor").get().defaultBlockState());
            remoteOutput=(FleetMachine)world.getBlockEntity(at);remoteOutput.placedBy(p);remoteOutput.bind(897);
            world.setBlockAndUpdate(at.below(),block("ae2:creative_energy_cell").defaultBlockState());
        }
        if(t==250){
            for(var e:extractors.entrySet()){
                var m=e.getValue();var id=e.getKey();
                var store=(FleetMachine)l.getBlockEntity(m.getBlockPos().west());
                check(m.isOnline()&&m.plant.power==0&&store.vault.view().isEmpty(),"ME idle without anchors "+id);
                check(!IndustryPanel.source(m,AEItemKey.of(Items.IRON_ORE)),"unformed extractor rejects mining dispatch "+id);
                Structure.assemble(p,m,true);
                m.plant.requested=Items.GOLD_INGOT;m.plant.requestUntil=l.getGameTime()+5;
                m.plant.update(l);
                check(m.active&&m.vault.view().isEmpty()&&store.vault.view().getLong(AEItemKey.of(Items.GOLD_INGOT))==(id.equals("void_rift")?16:64),"AE only power and ME return "+id);
                IndustryPanel.action(p,m,"orders","");m.plant.update(l);
                check(m.deck.getEmitableItems().contains(AEItemKey.of(Items.DIAMOND)),"ME resource emitter "+id);
                if(id.equals("space_elevator")){
                    IndustryPanel.action(p,m,"miningDim","minecraft:the_end");m.plant.update(l);
                    check(store.vault.view().getLong(AEItemKey.of(Items.ENDER_PEARL))>=64&&m.deck.getEmitableItems().isEmpty(),"End satellite reroutes output");
                    check(!IndustryPanel.source(m,AEItemKey.of(Items.IRON_ORE)),"satellite rejects ordinary mining dispatch");
                }
            }
        }
        if(t==254){
            var source=List.of(farm,(FleetMachine)l.getBlockEntity(P.east(5)),(FleetMachine)l.getBlockEntity(P.south(5)),(FleetMachine)l.getBlockEntity(P.offset(5,0,5))).stream().filter(FleetMachine::isOnline).findFirst().orElseThrow();
            IndustryPanel.action(p,source,"orders","");Resources.farm(source.plant,true);
            check(source.plant.grid().getCraftingService().canEmitFor(AEItemKey.of(Items.WHEAT)),"farm advertises harvested wheat");
            IndustryPanel.action(p,source,"orders","");Resources.farm(source.plant,false);
        }
        if(t==255){
            var rift=extractors.get("void_rift");var manager=(FleetMachine)l.getBlockEntity(rift.getBlockPos().west(3));
            var svc=rift.plant.grid().getCraftingService();
            check(svc.canEmitFor(AEItemKey.of(Items.IRON_ORE))&&svc.getCraftables(key->true).contains(AEItemKey.of(Items.IRON_ORE)),"rift visible in AE terminal");
            IndustryPanel.action(p,manager,"goal","minecraft:iron_ore,1,4");IndustryPanel.action(p,manager,"goal","minecraft:gold_ore,1,4");
        }
        if(t==326){
            var rift=extractors.get("void_rift");var manager=(FleetMachine)l.getBlockEntity(rift.getBlockPos().west(3));
            var stock=rift.plant.grid().getStorageService().getInventory().getAvailableStacks();
            check(stock.get(AEItemKey.of(Items.IRON_ORE))>=4&&stock.get(AEItemKey.of(Items.GOLD_ORE))>=4,"parallel AE ore orders "+manager.report+" "+stock);
        }
        if(t==295){
            l.removeBlock(matrix.getBlockPos().offset(-2,2,2),false);
            matrix.plant.update(l);
            check(!matrix.active&&matrix.deck.cpus().isEmpty(),"anchor shutdown quantum_matrix");
            Structure.assemble(p,matrix,true);matrix.plant.update(l);
            check(matrix.active&&!matrix.deck.cpus().isEmpty(),"quantum_matrix resumes after repair");
        }
        if(t==235){
            check(dimensionCore.isOnline()&&remoteOutput.isOnline()&&coreStorage.isOnline(),"dimension_core grids online");
            var key=AEItemKey.of(Items.AMETHYST_SHARD);
            remoteOutput.vault.insertInternal(key,13);
            dimensionCore.plant.update(l);
            check(remoteOutput.vault.view().getLong(key)==13&&coreStorage.vault.view().getLong(key)==0,"dimension_core isolates other fleets");
            remoteOutput.bind(896);
            var corner=dimensionCore.getBlockPos().offset(-2,0,2);
            l.removeBlock(corner,false);dimensionCore.plant.update(l);
            check(!dimensionCore.active&&remoteOutput.vault.view().getLong(key)==13,"anchor shutdown dimension_core");
            Structure.assemble(p,dimensionCore,true);
            dimensionCore.plant.update(l);dimensionCore.plant.update(l);
            check(remoteOutput.vault.view().getLong(key)==0&&coreStorage.vault.view().getLong(key)==13,"dimension_core resumes Nether to ME without duplication");
        }
    }
    static void test(ServerPlayer p,int t)throws Exception{
        l=p.serverLevel();
        multiblocks(p,t);
        if(t>=112&&t<=172&&t%10==2)largeFrame(p,7+(t-112)/10);
        if(t==202){
            var at=P.above(60);var unit=put(p,at,"crystal_refinery");
            for(int i=6;i<=8;i++){
                var prev=Plant.item(Plant.CRYSTALS[i-1]);var expected=Plant.item(Plant.CRYSTALS[i]);unit.plant.input.setStackInSlot(0,new ItemStack(prev,4));unit.plant.power=500000;unit.plant.update(l);
                check(expected!=Items.AIR&&unit.vault.view().getLong(AEItemKey.of(expected))==1,"refine "+Plant.CRYSTALS[i]);
                var origin=at.east(5);var tip=origin.above();l.setBlockAndUpdate(origin,com.flytech.block.StarGlass.MATRICES.get(i-2).get().defaultBlockState());
                l.setBlockAndUpdate(tip,com.flytech.block.StarGlass.STAGES.get(3).get().defaultBlockState().setValue(AmethystClusterBlock.FACING,Direction.UP));
                var drops=Block.getDrops(l.getBlockState(tip),l,tip,null,p,new ItemStack(Items.DIAMOND_PICKAXE));
                check(drops.stream().anyMatch(s->s.is(expected)),"matrix drop "+Plant.CRYSTALS[i]);l.removeBlock(tip,false);l.removeBlock(origin,false);
            }
            l.removeBlock(at,false);
        }
        if(t>=110&&t<=170&&t%10==0)largeFrame(p,(t-110)/10);
        if(t==4){
            p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=true;p.onUpdateAbilities();
            p.teleportTo(l,54,162,48,147,30);
            l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,l.getServer());l.setDayTime(2000);
            l.setWeatherParameters(8000,0,false,false);
        }
        if(t==28){
            for(int x=0;x<=5;x++)for(int z=0;z<=5;z++){
                var at=P.offset(x,-2,z);
                l.setBlockAndUpdate(at,Blocks.FARMLAND.defaultBlockState());
                if(x>0&&x<5&&z>0&&z<5)l.setBlockAndUpdate(at.above(),Blocks.WHEAT.defaultBlockState());
            }
            l.setBlockAndUpdate(C.below(),block("mysticalagriculture:inferium_farmland").defaultBlockState());
            l.setBlockAndUpdate(C,block("mysticalagriculture:inferium_crop").defaultBlockState());
            farm=put(p,P,"area_farm");put(p,P.east(5),"area_farm");put(p,P.south(5),"area_farm");put(p,P.offset(5,0,5),"area_farm");
            farm.plant.receiveEnergy(500000,false);
            hub=put(p,P.west(3),"industry_hub");
            l.setBlockAndUpdate(P.west(3).below(),block("ae2:creative_energy_cell").defaultBlockState());
            l.setBlockAndUpdate(P.west(4),block("ae2:drive").defaultBlockState());
            var drive=(appeng.blockentity.storage.DriveBlockEntity)l.getBlockEntity(P.west(4));
            drive.getInternalInventory().setItemDirect(0,new ItemStack(Plant.item("appflux:fe_1k_cell")));
            drive.getInternalInventory().setItemDirect(1,new ItemStack(Plant.item("ae2:item_storage_cell_64k")));
            generator=put(p,P.west(5),"fusion_reactor");
            check(Structure.assemble(p,generator,true).contains("就绪"),"anchors");
            generator.plant.input.setStackInSlot(0,new ItemStack(Plant.item("starglass_crystal"),2));
            refinery=put(p,P.west(2),"crystal_refinery");
            refinery.plant.input.setStackInSlot(0,new ItemStack(Plant.item("starglass_crystal"),4));
            builder=put(p,P.offset(0,0,-5),"area_builder");
            matrix=put(p,P.west(6),"quantum_matrix");
            check(Structure.assemble(p,matrix,true).contains("就绪"),"matrix frame");
        }
        if(t==35){
            var card=new ItemStack(Plant.item("ae2:speed_card"));
            check(farm.cards.add(card)&&farm.rate()==5,"AE speed card");
            var copy=new Cards();var tag=new CompoundTag();farm.cards.save(tag,l.registryAccess());copy.load(tag,l.registryAccess());
            check(copy.speed()==5,"persist card");
        }
        if(t==50){
            Files.createDirectories(Path.of("schematics"));
            for(String name:List.of("base.nbt","base.rts","base.litematic","base.json")){
                var file=Path.of("schematics",name);
                if(name.endsWith(".json")){
                    var json=new com.google.gson.JsonObject();json.addProperty("statePosArrayList","{startpos:{X:0,Y:0,Z:0},endpos:{X:0,Y:0,Z:0},blockstatemap:[{Name:'minecraft:stone'}],statelist:[I;0]}");
                    Files.writeString(file,json.toString());
                }else{
                    var tag=TagParser.parseTag(name.endsWith(".litematic")?"{Regions:{a:{Position:{x:0,y:0,z:0},Size:{x:-1,y:1,z:1},BlockStatePalette:[{Name:'minecraft:stone'}],BlockStates:[L;0L]}}}":"{palette:[{Name:'minecraft:stone'}],blocks:[{pos:[0,0,0],state:0}]}");
                    NbtIo.writeCompressed(tag,file);
                }
                check(Blueprints.load(builder,name).contains("已导入"),"blueprint "+name);
            }
            var gadget=Path.of("schematics/gadget.json");
            var gadgetJson=new com.google.gson.JsonObject();
            gadgetJson.addProperty("statePosArrayList","{startpos:{X:-2,Y:4,Z:7},endpos:{X:-1,Y:5,Z:9},blockstatemap:[{Name:'minecraft:stone'},{Name:'minecraft:air'}],statelist:[I;0,1,1,0,1,1,1,1,0,1,1,0]}");
            Files.writeString(gadget,gadgetJson.toString());
            check(Blueprints.load(builder,"gadget.json").contains("已导入 4 格"),"Building Gadgets 3D import");
            var imported=builder.options.getList("plan",10);
            var positions=new HashSet<BlockPos>();
            for(var entry:imported)positions.add(BlockPos.of(((CompoundTag)entry).getLong("at")));
            check(imported.size()==4&&positions.equals(Set.of(BlockPos.ZERO,new BlockPos(1,1,0),new BlockPos(0,0,2),new BlockPos(1,1,2))),"Building Gadgets depth indexing");
            gadgetJson.addProperty("statePosArrayList","{startpos:{X:0,Y:0,Z:0},endpos:{X:0,Y:0,Z:0},blockstatemap:[{Name:'minecraft:stone'}],statelist:[I;9]}");
            Files.writeString(gadget,gadgetJson.toString());
            check(Blueprints.load(builder,"gadget.json").startsWith("文件格式异常"),"reject invalid palette index");
            check(builder.options.getList("plan",10).equals(imported),"failed import retains last plan");
            gadgetJson.addProperty("statePosArrayList","{startpos:{X:0,Y:0,Z:0},endpos:{X:0,Y:0,Z:1},blockstatemap:[{Name:'minecraft:stone'}],statelist:[I;0]}");
            Files.writeString(gadget,gadgetJson.toString());
            check(Blueprints.load(builder,"gadget.json").startsWith("文件格式异常"),"reject truncated gadget volume");
            var packed=TagParser.parseTag("{Regions:{a:{Position:{x:6,y:3,z:9},Size:{x:-22,y:1,z:1},BlockStatePalette:[{Name:'minecraft:air'},{Name:'minecraft:stone'},{Name:'minecraft:dirt'},{Name:'minecraft:sand'},{Name:'minecraft:glass'}],BlockStates:[L;1L,2L]}}}");
            var file=Path.of("schematics/packed.litematic");NbtIo.writeCompressed(packed,file);
            check(Blueprints.load(builder,"packed.litematic").contains("已导入 2 格")&&builder.options.getList("plan",10).getCompound(1).getString("block").equals("minecraft:glass"),"Litematica cross-word palette");
            packed.getCompound("Regions").getCompound("a").putLongArray("BlockStates",new long[]{1});NbtIo.writeCompressed(packed,file);
            check(Blueprints.load(builder,"packed.litematic").startsWith("文件格式异常"),"reject truncated Litematica region");
            var plot=P.offset(2,-1,-3);
            l.setBlockAndUpdate(plot.below(),Blocks.FARMLAND.defaultBlockState());
            farm.plant.insertItem(0,new ItemStack(Items.WHEAT_SEEDS,2),false);
            check(AreaWork.farm(l,plot,farm.plant,1,4,false)&&l.getBlockState(plot).is(Blocks.WHEAT)&&farm.plant.input.getStackInSlot(0).getCount()==1,"offline sow one seed");
            farm.plant.input.setStackInSlot(0,ItemStack.EMPTY);
            if(net.neoforged.fml.ModList.get().isLoaded("create")){
                var origin=P.offset(8,3,7);
                l.setBlockAndUpdate(origin,Blocks.STONE.defaultBlockState());
                l.setBlockAndUpdate(origin.offset(1,1,2),block("create:shaft").defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.X));
                var writer=Class.forName("com.simibubi.create.content.schematics.SchematicExport");
                var result=writer.getMethod("saveSchematic",Path.class,String.class,boolean.class,Level.class,BlockPos.class,BlockPos.class)
                        .invoke(null,Path.of("schematics"),"flytech-check",true,l,origin,origin.offset(1,1,2));
                var actual=(Path)result.getClass().getMethod("file").invoke(result);
                check(Blueprints.load(builder,actual.getFileName().toString()).contains("已导入 2 格"),"Create writer round trip");
                var shaft=builder.options.getList("plan",10).getCompound(1);
                check(Blueprints.state(shaft).is(block("create:shaft"))&&shaft.getString("axis").equals("x")&&BlockPos.of(shaft.getLong("at")).equals(new BlockPos(1,1,2)),"Create shaft orientation and coordinates");
                check(Blueprints.transform(builder,true).contains("90")&&Blueprints.size(builder).equals(new BlockPos(3,2,2)),"rotate non-square plan");
                var turned=builder.options.getList("plan",10).getCompound(1);
                check(turned.getString("axis").equals("z")&&Blueprints.offset(turned).equals(new BlockPos(0,1,1)),"rotate Create shaft position and axis");
                check(Blueprints.legacy(builder.options.getList("plan",10)).getCompound(1).getInt("offset")==4160,"legacy slot conversion");
            }
            var rts=new com.rtsbuilding.rtsbuilding.common.blueprint.model.RtsBlueprint("src","sample",
                    com.rtsbuilding.rtsbuilding.common.blueprint.model.BlueprintFormat.VANILLA_NBT,
                    new Vec3i(1,1,1),List.of(new com.rtsbuilding.rtsbuilding.common.blueprint.model.RtsBlueprintBlock(
                    BlockPos.ZERO,Blocks.STONE.defaultBlockState(),new CompoundTag())),Map.of());
            com.rtsbuilding.rtsbuilding.common.blueprint.io.BlueprintWriters.writeVanillaStructure(rts,Path.of("schematics/rts.nbt"));
            check(Blueprints.load(builder,"rts.nbt").contains("已导入"),"RTS writer round trip");
            builder.plant.receiveEnergy(10000,false);
            builder.plant.input.setStackInSlot(0,new ItemStack(Items.STONE));
            Blueprints.build(l,builder.plant,builder,P.north(4),2,2,1);
            check(l.getBlockState(P.north(4)).is(Blocks.STONE)&&builder.plant.input.getStackInSlot(0).isEmpty(),"build debits");
        }
        if(t==56){
            var list=new ListTag();var a=cell("minecraft:oak_stairs",0,0,0);a.putString("facing","west");list.add(a);list.add(cell("minecraft:stone",2,0,1));
            Blueprints.replace(builder,list);Blueprints.transform(builder,false);
            var first=builder.options.getList("plan",10).getCompound(0);
            check(Blueprints.offset(first).equals(new BlockPos(2,0,0))&&first.getString("facing").equals("east"),"mirror stair direction");
            list.add(cell("minecraft:stone",64,0,1));check(Blueprints.legacy(list)==null,"reject oversized legacy plan");
        }
        if(t==70){
            put(p,WORKSHOP,"area_pattern");put(p,WORKSHOP.east(4),"area_pattern");put(p,WORKSHOP.south(4),"area_pattern");put(p,WORKSHOP.offset(4,0,4),"area_pattern");
            l.setBlockAndUpdate(WORKSHOP.below(),block("ae2:creative_energy_cell").defaultBlockState());
            l.setBlockAndUpdate(WORKSHOP.offset(2,-1,2),Blocks.FURNACE.defaultBlockState());
            materials=put(p,WORKSHOP.west(),"graphite_storage");materials.vault.insertInternal(AEItemKey.of(Items.COBBLESTONE),12);
            var cpu=put(p,WORKSHOP.west(2),"quantum_matrix");Structure.assemble(p,cpu,true);
            put(p,FRAME,"area_builder");put(p,FRAME.east(6),"area_builder");put(p,FRAME.south(6),"area_builder");
            draftsman=put(p,FRAME.offset(6,0,6),"area_builder");
            var plan=new ListTag();for(int x=0;x<5;x++)plan.add(cell("minecraft:stone",x,0,3));
            Blueprints.replace(draftsman,plan);
            l.setBlockAndUpdate(FRAME.offset(1,0,4),Blocks.OBSIDIAN.defaultBlockState());
            l.setBlockAndUpdate(FRAME.offset(2,0,4),Blocks.STONE.defaultBlockState());
        }
        if(t==140)IndustryPanel.action(p,draftsman,"survey","");
        if(t==241){
            var staged=new ListTag();
            var palette=List.of("stone","glass","bricks","gold_block","iron_block","oak_planks","obsidian");
            for(int y=0;y<7;y++)for(int x=0;x<21;x++)for(int z=0;z<17;z++){
                if(y==0||y==5||x==0||z==0||x==20||z==16||y==6&&x>5&&x<15&&z>4&&z<12)
                    staged.add(cell("minecraft:"+palette.get(y),x,y,z));
            }
            Blueprints.replace(builder,staged);
            var preview=new BlueprintSurvey(builder);builder.plant.survey=preview;
            // Keep this empty survey volume above the live factory and below the dimension tests.
            var start=P.offset(-8,68,-9);
            builder.plant.input.setStackInSlot(0,new ItemStack(Items.STONE,25));
            preview.step(l,builder.plant,builder,start,21,17);
            check(!preview.snapshot().getBoolean("done"),"large survey runs in slices");
            preview.step(l,builder.plant,builder,start,21,17);
            var n=new CompoundTag();IndustryPanel.snapshot(builder.plant,n);var sample=n.getCompound("survey");
            check(sample.getBoolean("done")&&sample.getInt("missing")==staged.size()-25&&sample.getInt("pages")==2,"large survey includes local stock and pagination");
            preview.page(1);check(preview.snapshot().getList("rows",10).size()==2,"remainder on second materials page");
            n.putString("kind","area_builder");n.putBoolean("open",true);var options=new CompoundTag();options.putInt("size",staged.size());n.put("options",options);constructionView=n;
        }
        if(t==246){
            var at=WORKSHOP.offset(2,-1,3);
            l.setBlockAndUpdate(at,Blocks.SMOKER.defaultBlockState());
        }
        if(t==284){
            var provider=(FleetMachine)l.getBlockEntity(WORKSHOP);
            check(provider.deck.getAvailablePatterns().stream().anyMatch(pattern->pattern.getPrimaryOutput().what().equals(AEItemKey.of(Items.COOKED_BEEF))),"smoker publishes food pattern");
        }
        if(t==165){
            var n=new CompoundTag();IndustryPanel.snapshot(draftsman.plant,n);var v=n.getCompound("survey");
            n.putString("kind","area_builder");n.putBoolean("open",true);var options=new CompoundTag();options.putInt("size",5);n.put("options",options);constructionView=n;
            check(v.getBoolean("done")&&v.getInt("blocked")==1&&v.getInt("existing")==1&&v.getInt("missing")==3,"survey counts one occupied, one matched, three missing");
            check(materials.vault.view().getLong(AEItemKey.of(Items.COBBLESTONE))==12&&l.isEmptyBlock(FRAME.offset(3,0,4)),"preview consumes nothing");
            check(!draftsman.options.getBoolean("autoBuild"),"construction ordering defaults off");
            var provider=(FleetMachine)l.getBlockEntity(WORKSHOP);
            check(provider.isOnline()&&provider.gridNode().getGrid().getCraftingService().isCraftable(AEItemKey.of(Items.STONE)),"furnace publishes stone pattern "+provider.report);
            draftsman.options.putBoolean("work",true);
            check(Blueprints.transform(draftsman,true).contains("停止"),"running plan cannot rotate");
        }
        if(t==192){
            check(materials.vault.view().getLong(AEItemKey.of(Items.COBBLESTONE))==12&&draftsman.scan==2,"wait at first missing material "+draftsman.report);
            IndustryPanel.action(p,draftsman,"autoBuild","");
        }
        if(t==329){
            check(!draftsman.options.getBoolean("work")&&l.getBlockState(FRAME.offset(5,0,4)).is(Blocks.STONE),"ME construction completion "+draftsman.report+" "+materials.vault.view());
            check(l.getBlockState(FRAME.offset(1,0,4)).is(Blocks.OBSIDIAN)&&draftsman.plant.buildResult.contains("跳过 1 格"),"obstruction preserved and reported");
            check(materials.vault.view().getLong(AEItemKey.of(Items.COBBLESTONE))==9&&materials.vault.view().getLong(AEItemKey.of(Items.STONE))==0,"AE order limited to three missing blocks");
        }
        if(t==61){
            var off=put(p,P.north(10),"crystal_refinery");
            off.plant.input.setStackInSlot(0,new ItemStack(Plant.item("starglass_crystal"),4));
            check(off.plant.extractItem(0,64,true).isEmpty()&&off.plant.extractItem(0,64,false).isEmpty(),"hopper cannot drain input");
            off.plant.update(l);
            check(off.plant.input.getStackInSlot(0).getCount()==4&&off.vault.view().isEmpty(),"no power no consumption");
            off.plant.receiveEnergy(300,false);off.plant.update(l);
            int remaining=off.plant.power;
            off.plant.update(l);
            check(remaining==off.plant.power&&remaining==268,"idle power preserved");
            var copy=new FleetMachine(off.getBlockPos(),off.getBlockState());
            copy.loadWithComponents(off.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
            check(copy.plant.power==268&&copy.plant.extractItem(9,1,false).is(Plant.item("pure_starglass")),"buffer persistence");
            var press=put(p,P.north(12),"singularity_press");
            press.plant.receiveEnergy(4096,false);
            for(int i=0;i<8;i++)press.plant.insertItem(i,new ItemStack(Items.STONE,64),false);
            press.plant.update(l);
            check(press.plant.extractItem(9,1,false).is(Plant.item("industrial_singularity")),"singularity press");
            var re=put(p,P.north(14),"reconstructor");
            re.options.putString("filter","minecraft:diamond");
            re.plant.receiveEnergy(4096,false);re.plant.insertItem(0,new ItemStack(Items.COBBLESTONE,8),false);
            re.plant.update(l);
            check(re.plant.extractItem(9,1,false).is(Items.DIAMOND),"reconstruct");
            var right=P.east(11);
            var power=put(p,right,"area_power");
            var recv=put(p,right.offset(1,0,1),"reconstructor");
            power.plant.receiveEnergy(10000,false);
            AreaWork.supply(l,power.plant,recv.getBlockPos(),4096);
            check(recv.plant.power==4096&&power.plant.power==5904,"wireless FE conservation");
            check(Blueprints.load(builder,"../base.nbt").startsWith("请"),"file boundary");
        }
        if(t==63){
            var corner=P.offset(-13,0,9);
            put(p,corner,"area_import");put(p,corner.east(4),"area_import");put(p,corner.south(4),"area_import");
            var last=put(p,corner.offset(4,0,4),"area_import");last.options.putString("filter","minecraft:gold_ingot");
            l.setBlockAndUpdate(corner.below(),block("ae2:creative_energy_cell").defaultBlockState());
            put(p,corner.west(),"graphite_storage");
            for(int x=1;x<=2;x++){
                var at=corner.offset(x,0,1);l.setBlockAndUpdate(at,Blocks.BARREL.defaultBlockState());
                var box=(net.minecraft.world.Container)l.getBlockEntity(at);
                box.setItem(0,new ItemStack(Items.DIAMOND,2));
                if(x==2)box.setItem(1,new ItemStack(Items.GOLD_INGOT,5));
            }
        }
        if(t==66){
            var corner=P.offset(11,0,10);
            put(p,corner,"area_export");put(p,corner.east(4),"area_export");put(p,corner.south(4),"area_export");
            var last=put(p,corner.offset(4,0,4),"area_export");last.options.putString("filter","minecraft:gold_ingot");
            l.setBlockAndUpdate(corner.below(),block("ae2:creative_energy_cell").defaultBlockState());
            var store=put(p,corner.west(),"graphite_storage");store.vault.insertInternal(AEItemKey.of(Items.GOLD_INGOT),4);
            l.setBlockAndUpdate(corner.offset(1,0,1),Blocks.BARREL.defaultBlockState());
        }
        if(t==163||t==226){
            var corner=P.offset(11,0,10);var box=(net.minecraft.world.Container)l.getBlockEntity(corner.offset(1,0,1));
            if(t==163){
                check(box.getItem(0).is(Items.GOLD_INGOT)&&box.getItem(0).getCount()==4,"export from remote corner");
                ((FleetMachine)l.getBlockEntity(corner.offset(4,0,4))).options.remove("filter");
                ((FleetMachine)l.getBlockEntity(corner.west())).vault.insertInternal(AEItemKey.of(Items.GOLD_INGOT),8);
            }else check(box.getItem(0).getCount()==4,"clearing last export filter stops transfer");
        }
        if(t==155||t==225){
            var corner=P.offset(-13,0,9);var reader=(FleetMachine)l.getBlockEntity(corner);
            var storage=(FleetMachine)l.getBlockEntity(corner.west());
            if(t==155){
                check(storage.vault.view().getLong(AEItemKey.of(Items.GOLD_INGOT))==5&&storage.vault.view().getLong(AEItemKey.of(Items.DIAMOND))==0,"two barrels with remote import filter");
                check(reader.options.getString("filter").isEmpty(),"no stale filter on primary corner");
                ((FleetMachine)l.getBlockEntity(corner.offset(4,0,4))).options.remove("filter");
            }else check(storage.vault.view().getLong(AEItemKey.of(Items.DIAMOND))==4,"clear corner filter resumes import");
        }
        if(t==80){
            var source=P.offset(9,0,-8);
            var nether=l.getServer().getLevel(Level.NETHER);
            nether.setChunkForced(3,2,true);
            FleetData.select(l,822,p);
            var m=put(p,source,"ship_transport");m.bind(822);
            var core=put(p,source.east(),"mothership");core.bind(822);
            l.setBlockAndUpdate(source.below(),block("ae2:creative_energy_cell").defaultBlockState());
            var at=source.south(2);
            l.setBlockAndUpdate(at,Blocks.BARREL.defaultBlockState());
            ((net.minecraft.world.Container)l.getBlockEntity(at)).setItem(0,new ItemStack(Items.EMERALD,6));
        }
        if(t==156){
            var source=P.offset(9,0,-8);
            var m=(FleetMachine)l.getBlockEntity(source);
            var at=source.south(2);
            var nether=l.getServer().getLevel(Level.NETHER);
            var target=new BlockPos(54,190,37);
            var mark=FlightLog.get(l).add(822,"test",nether,target);
            FlyerSelection.clear(p);FlyerSelection.select(p,at);FlyerSelection.select(p,at);
            nether.setBlockAndUpdate(target,Blocks.OBSIDIAN.defaultBlockState());
            Ship.transport(p,m,mark.id());
            check(l.getBlockState(at).is(Blocks.BARREL)&&nether.getBlockState(target).is(Blocks.OBSIDIAN),"blocked landing");
            nether.removeBlock(target,false);
            String msg=Ship.transport(p,m,mark.id());
            check(l.isEmptyBlock(at)&&nether.getBlockEntity(target) instanceof net.minecraft.world.Container c
                    &&c.getItem(0).getCount()==6,"transport "+msg);
        }
        if(t==88){
            var at=P.south(12);
            var impl=put(p,at,"area_pattern");
            put(p,at.east(4),"area_pattern");put(p,at.south(4),"area_pattern");put(p,at.offset(4,0,4),"area_pattern");
            l.setBlockAndUpdate(at.below(),block("ae2:creative_energy_cell").defaultBlockState());
            l.setBlockAndUpdate(at.offset(2,-1,2),Blocks.BLAST_FURNACE.defaultBlockState());
            var store=put(p,at.west(),"graphite_storage");
            store.vault.insertInternal(AEItemKey.of(Items.RAW_IRON),24);
            var cpu=put(p,at.west(2),"quantum_matrix");
            Structure.assemble(p,cpu,true);
            put(p,at.west(3),"industry_hub");
        }
        if(t==116){
            FlyTech.LOGGER.info("[industry2] farm "+farm.report+" "+farm.vault.view()+" generator "+generator.report+" hub "+hub.report+" matrix "+matrix.report);
            check(farm.active&&farm.vault.view().getLong(AEItemKey.of(Items.WHEAT))>=8,"offline FE farm");
            check(farm.vault.view().getLong(AEItemKey.of(Plant.item("mysticalagriculture:inferium_essence")))>0,"Mystical Agriculture harvest");
        }
        if(t==124){
            var g=hub.gridNode().getGrid();var inv=g.getStorageService().getInventory();
            FlyTech.LOGGER.info("[industry2] network "+inv.getAvailableStacks()+" "+refinery.report+" "+matrix.deck.cpus().size());
            check(matrix.deck.cpus().size()==1024&&g.getCraftingService().getCpus().size()>=1024,"1024 visible matrix CPUs");
            check(hub.isOnline()&&generator.isOnline()&&refinery.isOnline(),"network online");
            check(inv.getAvailableStacks().get(AEItemKey.of(Plant.item("pure_starglass")))>0,"refined crystal returned");
            check(matrix.isOnline()&&!matrix.deck.cpus().isEmpty()&&g.getCraftingService().getCpus().stream().anyMatch(cpu->cpu.getCoProcessors()>100000),"matrix CPU");
        }
        if(t==126){
            check(IndustryPanel.action(p,hub,"goal","Invalid ID,3,5").contains("无效"),"invalid stock item ID rejected");
            var carrier=new Flagship(FlyTech.FLAGSHIP.get(),l);carrier.initialize(851,p.getUUID(),new CompoundTag());
            try{
                matrix.deck.attach(carrier);
                check(matrix.deck.cpus().size()==1025&&matrix.deck.cpus().contains(matrix.deck.cpu(carrier)),"matrix and carrier CPUs coexist");
            }finally{matrix.deck.detach(carrier);}
            check(matrix.deck.cpus().size()==1024,"matrix CPUs after carrier detach");
        }
        if(t==125){
            var inv=hub.gridNode().getGrid().getStorageService().getInventory();
            check(inv.insert(AEItemKey.of(Plant.item("mysticalagriculture:inferium_seeds")),1,Actionable.MODULATE,Automation.SOURCE)==1,"ME seed supplied");
        }
        if(t==188){
            var selected=(FleetMachine)l.getBlockEntity(P.east(5));
            selected.options.putString("filter","mysticalagriculture:inferium_seeds");
            var inv=hub.gridNode().getGrid().getStorageService().getInventory().getAvailableStacks();
            check(inv.get(AEItemKey.of(Items.WHEAT_SEEDS))>0&&inv.get(AEItemKey.of(Plant.item("mysticalagriculture:inferium_seeds")))>0,"ME contains two seed types");
            l.removeBlock(C,false);
        }
        if(t==221){
            check(l.getBlockState(C).is(block("mysticalagriculture:inferium_crop")),"sow selected Mystical Agriculture seeds from ME");
            var selected=(FleetMachine)l.getBlockEntity(P.east(5));
            selected.options.putString("filter","minecraft:beetroot_seeds");
            l.removeBlock(C,false);
        }
        if(t==262){
            check(l.isEmptyBlock(C),"missing selected seed keeps plot empty");
            ((FleetMachine)l.getBlockEntity(P.east(5))).options.remove("filter");
        }
        if(t==300)check(AreaWork.crop(l.getBlockState(C)),"automatic sowing resumes after clearing filter");
        if(t==129){
            var inv=generator.plant.grid().getStorageService().getInventory();
            long before=inv.getAvailableStacks().get(Plant.Flux.FE);int stored=generator.plant.power;
            generator.plant.power=0;
            boolean spent=generator.plant.spendExact(81);
            generator.plant.power=stored;
            check(before>81&&!spent&&inv.getAvailableStacks().get(Plant.Flux.FE)==before,"empty generator leaves ME energy untouched");
        }
        if(t==130){
            var g=hub.gridNode().getGrid();var inv=g.getStorageService().getInventory();
            var type=Class.forName("com.glodblock.github.appflux.common.me.key.type.EnergyType");
            var k=(AEKey)Class.forName("com.glodblock.github.appflux.common.me.key.FluxKey").getMethod("of",type).invoke(null,type.getField("FE").get(null));
            long before=inv.getAvailableStacks().get(k);
            check(before>0,"generator to Applied Flux "+before);
            hub.plant.power=0;
            check(hub.plant.spend(81)&&inv.getAvailableStacks().get(k)==before-81,"consume stored FE");
            l.removeBlock(generator.getBlockPos().offset(2,2,2),false);
            l.setBlockAndUpdate(P.west(),FlyTech.MODULES.get("graphite_cable").get().defaultBlockState());
        }
        if(t==170){
            var impl=(FleetMachine)l.getBlockEntity(P.south(12));
            check(!impl.deck.getAvailablePatterns().isEmpty(),"area patterns "+impl.deck.getAvailablePatterns().size());
            var inventory=impl.gridNode().getGrid().getStorageService().getInventory();
            check(impl.gridNode().getGrid().getCraftingService().isCraftable(AEItemKey.of(Items.IRON_INGOT)),"visible processing");
            var manager=(FleetMachine)l.getBlockEntity(P.south(12).west(3));
            IndustryPanel.action(p,manager,"goal","minecraft:iron_ingot,2,4");
        }
        if(t==312){
            var manager=(FleetMachine)l.getBlockEntity(P.south(12).west(3));
            var store=(FleetMachine)l.getBlockEntity(P.south(12).west());
            var stock=store.vault.view();
            check(stock.getLong(AEItemKey.of(Items.IRON_INGOT))==4&&stock.getLong(AEItemKey.of(Items.RAW_IRON))==20,"order completion "+stock+" "+manager.report);
        }
        if(t==186){
            var id=IndustryPanel.action(p,hub,"goal","minecraft:iron_ingot,100,1000");
            var n=new CompoundTag();IndustryPanel.snapshot(hub.plant,n);
            check(n.getLong("low")==100&&n.getLong("goal")==1000,"stock threshold");
        }
        if(t==194){
            check(!generator.active,"missing anchor shutdown");
            check(farm.isOnline()&&hub.gridNode().getGrid().getStorageService().getInventory().getAvailableStacks().get(AEItemKey.of(Items.WHEAT))>0,"reconnect flush");
            p.teleportTo(l,49,161,44,134,30);
            Console.open(p,hub);
        }
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();
        if(++age>2000){mc.stop();return;}
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null)return;
        int t=++ticks;
        var server=mc.getSingleplayerServer();var uid=mc.player.getUUID();
        server.execute(()->{var p=server.getPlayerList().getPlayer(uid);if(p!=null)try{test(p,t);}catch(Throwable x){FlyTech.LOGGER.error("[industry2] error "+t,x);}});
        mc.options.hideGui=true;
        if(t==112||t==209)Screenshot.grab(mc.gameDirectory,"empire"+t+".png",mc.getMainRenderTarget(),s->{});
        if(t==215)try{
            var cls=Class.forName("com.flytech.client.GuideScreen");
            var constructor=cls.getDeclaredConstructor(ItemStack.class);constructor.setAccessible(true);
            var screen=(net.minecraft.client.gui.screens.Screen)constructor.newInstance(new ItemStack(FlyTech.MODULES.get("area_farm").get()));
            mc.setScreen(screen);
            var field=cls.getDeclaredField("time");field.setAccessible(true);field.setFloat(screen,2.35f);
        }catch(Exception ex){throw new AssertionError(ex);}
        if(t==226)Screenshot.grab(mc.gameDirectory,"guide.png",mc.getMainRenderTarget(),s->{});
        if(t==240)mc.setScreen(null);
        if(t==265&&constructionView!=null)try{
            com.flytech.client.FleetScreen.accept(constructionView);
            var field=mc.screen.getClass().getDeclaredField("page");field.setAccessible(true);field.setInt(mc.screen,6);
        }catch(Exception ex){throw new AssertionError(ex);}
        if(t==273)Screenshot.grab(mc.gameDirectory,"construction.png",mc.getMainRenderTarget(),s->{});
        if(t==275)mc.setScreen(null);
        if(t==282&&frameView!=null)try{
            com.flytech.client.FleetScreen.accept(frameView);
            var field=mc.screen.getClass().getDeclaredField("page");field.setAccessible(true);field.setInt(mc.screen,7);
        }catch(Exception ex){throw new AssertionError(ex);}
        if(t==289)Screenshot.grab(mc.gameDirectory,"industrial-preview.png",mc.getMainRenderTarget(),s->{});
        if(t==291)mc.setScreen(null);
        if(t==314)try{
            var cls=Class.forName("com.flytech.client.GuideScreen");
            var constructor=cls.getDeclaredConstructor(ItemStack.class);constructor.setAccessible(true);
            var screen=(net.minecraft.client.gui.screens.Screen)constructor.newInstance(new ItemStack(FlyTech.MODULES.get("dyson_sphere").get()));
            mc.setScreen(screen);
            var field=cls.getDeclaredField("time");field.setAccessible(true);field.setFloat(screen,2.21f);
        }catch(Exception ex){throw new AssertionError(ex);}
        if(t==319)Screenshot.grab(mc.gameDirectory,"dyson-guide.png",mc.getMainRenderTarget(),s->{});
        if(t==322)mc.setScreen(null);
        if(t==364)Screenshot.grab(mc.gameDirectory,"dyson-world.png",mc.getMainRenderTarget(),s->{});
        if(t==375)mc.stop();
    }
}
