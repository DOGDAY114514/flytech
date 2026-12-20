package com.flytech.logic;

import com.flytech.FlyTech;
import com.flytech.block.StarGlass;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid="flytech",value=Dist.CLIENT)
public final class StarGlassCheck {
    static int ticks,age;
    static final BlockPos C=new BlockPos(72,159,56);
    static void log(String s){FlyTech.LOGGER.info("[star-test] "+s);}
    static void verify(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        log("PASS "+message);
    }
    static void look(ServerPlayer p,double x,double y,double z,float pitch) {
        p.teleportTo(p.serverLevel(),C.getX()+x+.5,C.getY()+y,C.getZ()+z+.5,180,pitch);
    }
    static void test(ServerPlayer p,int t) {
        var l=p.serverLevel();
        if(t==10) {
            p.setGameMode(GameType.CREATIVE); p.getAbilities().flying=true; p.onUpdateAbilities();
            p.removeAllEffects();look(p,0,20,25,32);
            l.setDayTime(800); l.setWeatherParameters(8000,0,false,false);
        }
        if(t==42) {
            var rng=RandomSource.create(90421L);
            var placed=l.registryAccess().registryOrThrow(Registries.PLACED_FEATURE)
                    .get(ResourceLocation.parse("flytech:starfall_crater"));
            verify(placed!=null,"placed feature present");
            var feature=l.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE)
                    .get(ResourceLocation.parse("flytech:starfall_crater"));
            for(int x=-24;x<=24;x++)for(int z=-24;z<=24;z++)for(int y=-8;y<=0;y++)
                l.setBlock(C.offset(x,y,z),(y==0?Blocks.GRASS_BLOCK:Blocks.STONE).defaultBlockState(),2);
            l.setBlockAndUpdate(C.east(2),Blocks.CHEST.defaultBlockState());
            verify(!feature.place(l,l.getChunkSource().getGenerator(),rng,C.above()),"protected chest aborts placement");
            l.setBlockAndUpdate(C.east(2),Blocks.GRASS_BLOCK.defaultBlockState());
            verify(feature.place(l,l.getChunkSource().getGenerator(),rng,C.above()),"generated crater");
            int count=0,mask=0,hearts=0;
            for(var pos:BlockPos.betweenClosed(C.offset(-21,-9,-21),C.offset(21,11,21))) {
                var s=l.getBlockState(pos);
                if(s.getBlock() instanceof StarGlass.Matrix m)mask|=1<<m.grade;
                if(s.is(StarGlass.SHELL.get())) count++;
                if(s.is(StarGlass.HEART.get()))hearts++;
            }
            verify(count>500 && mask==15 && hearts==1,"meteorite="+count+" grades="+mask+" hearts="+hearts);
        }
        if(t==62) {
            var test=C.offset(6,4,27);
            var random=RandomSource.create(17);
            var weak=StarGlass.MATRICES.getFirst().get().defaultBlockState();
            l.setBlockAndUpdate(test,weak);
            for(var side:Direction.values()) if(side!=Direction.UP)l.setBlockAndUpdate(test.relative(side),Blocks.STONE.defaultBlockState());
            for(int j=0;j<1000 && l.getBlockState(test)==weak;j++) {
                l.setBlockAndUpdate(test.above(),StarGlass.STAGES.get(2).get().defaultBlockState());
                weak.randomTick(l,test,random);
            }
            verify(l.getBlockState(test).is(StarGlass.GLASS.get()),"damaged degrades");
            for(var side:Direction.values()) l.setBlockAndUpdate(test.relative(side),Blocks.AIR.defaultBlockState());
            l.setBlockAndUpdate(test,Blocks.AIR.defaultBlockState());
            var rng=RandomSource.create(777);
            var base=C.offset(0,4,27);
            var m=StarGlass.MATRICES.getLast().get().defaultBlockState();
            l.setBlockAndUpdate(base,m);
            l.setBlockAndUpdate(base.west(),Blocks.WATER.defaultBlockState());
            for(int i=0;i<24;i++) m.randomTick(l,base,rng);
            for(var d:Direction.values()){
                var b=l.getBlockState(base.relative(d));
                verify(b.is(StarGlass.STAGES.getLast().get()) && b.getValue(AmethystClusterBlock.FACING)==d,"grown "+d);
            }
            verify(l.getBlockState(base.west()).getValue(AmethystClusterBlock.WATERLOGGED),"waterlogged");
            verify(l.getBlockState(base)==m,"flawless survives");
            verify(m.is(appeng.api.ids.AETags.GROWTH_ACCELERATABLE),"growth accelerator");
            var cluster=l.getBlockState(base.above());
            var tool=new ItemStack(Items.IRON_PICKAXE);
            var drops=Block.getDrops(cluster,l,base.above(),null,p,tool);
            verify(drops.size()==1 && drops.getFirst().is(StarGlass.CRYSTAL.get()) && drops.getFirst().getCount()==4,"harvest 4");
            var fortune=tool.copy();
            fortune.enchant(l.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.FORTUNE),3);
            int best=0;
            for(int i=0;i<32;i++)best=Math.max(best,Block.getDrops(cluster,l,base.above(),null,p,fortune).getFirst().getCount());
            verify(best>4,"fortune increases drops");
            verify(Block.getDrops(StarGlass.STAGES.getFirst().get().defaultBlockState(),l,base.above(),null,p,tool).isEmpty(),"immature has no drops");
            for(var rock:StarGlass.MATRICES) verify(Block.getDrops(rock.get().defaultBlockState(),l,base,null,p,tool)
                    .getFirst().is(rock.get().asItem()),"mother grade "+rock.get().grade);
            long recipes=l.getRecipeManager().getRecipes().stream().filter(h->h.id().getNamespace().equals("flytech")
                    &&h.id().getPath().contains("starglass") && Workshop.describe(l,h)!=null).count();
            verify(recipes==9,"nine workshop recipes");
            tool.enchant(l.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH),1);
            verify(Block.getDrops(cluster,l,base.above(),null,p,tool).getFirst().is(StarGlass.STAGES.getLast().get().asItem()),"silk touch");
            for(var d:Direction.values())l.setBlockAndUpdate(base.relative(d),Blocks.AIR.defaultBlockState());
            l.setBlockAndUpdate(base,Blocks.AIR.defaultBlockState());
        }
        if(t==100) { l.setDayTime(14200); look(p,0,16,23,26); }
        if(t==145) {
            l.setDayTime(1000);
            look(p,0,4.15,31.9,16);
            for(int x=-11;x<=11;x++)for(int z=22;z<=37;z++)
                l.setBlockAndUpdate(C.offset(x,2,z),Blocks.POLISHED_DEEPSLATE.defaultBlockState());
            for(int i=0;i<4;i++){
                var pos=C.offset(-3+i*2,3,27);
                l.setBlockAndUpdate(pos,StarGlass.MATRICES.get(i).get().defaultBlockState());
                l.setBlockAndUpdate(pos.above(),StarGlass.STAGES.get(i).get().defaultBlockState());
                l.setBlockAndUpdate(pos.below(),Blocks.SEA_LANTERN.defaultBlockState());
            }
            for(int i=0;i<12;i++)p.getInventory().setItem(i,new ItemStack(StarGlass.CRYSTAL.get()));
        }
        if(t==200) {
            look(p,0,3.6,31.6,13);
            l.setDayTime(13900);
            for(int x=-10;x<=10;x++)for(int y=3;y<=10;y++)
                l.setBlockAndUpdate(C.offset(x,y,24),Blocks.BLACK_CONCRETE.defaultBlockState());
        }
        if(t==246) {
            l.setDayTime(1000);look(p,0,4.3,32,14);
            var row=new Block[]{StarGlass.GLASS.get(),StarGlass.HEART.get(),StarGlass.SHELL.get()};
            for(int x=-3;x<=3;x++)for(int y=3;y<=5;y++) l.setBlockAndUpdate(C.offset(x,y,27),Blocks.AIR.defaultBlockState());
            for(int i=0;i<3;i++)l.setBlockAndUpdate(C.offset(-2+i*2,3,27),row[i].defaultBlockState());
        }
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();
        if(++age>1600) { mc.stop();return; }
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null) return;
        int t=++ticks;
        var server=mc.getSingleplayerServer();var uid=mc.player.getUUID();
        server.execute(()->{var p=server.getPlayerList().getPlayer(uid);if(p!=null)try{test(p,t);}catch(Throwable x){FlyTech.LOGGER.error("[star-test] error "+t,x);}});
        mc.options.hideGui=true;
        if(t==92||t==138||t==185||t==228||t==280)
            Screenshot.grab(mc.gameDirectory,"star"+t+".png",mc.getMainRenderTarget(),s->{});
        if(t==285)try{
            var cls=Class.forName("com.flytech.client.GuideScreen");
            var constructor=cls.getDeclaredConstructor(ItemStack.class);constructor.setAccessible(true);
            var screen=(net.minecraft.client.gui.screens.Screen)constructor.newInstance(new ItemStack(StarGlass.CRYSTAL.get()));
            mc.setScreen(screen);
            var field=cls.getDeclaredField("time");field.setAccessible(true);field.setFloat(screen,1.78f);
        }catch(Exception ex){throw new AssertionError(ex);}
        if(t==300)Screenshot.grab(mc.gameDirectory,"star300.png",mc.getMainRenderTarget(),s->{});
        if(t==310)mc.stop();
    }
}
