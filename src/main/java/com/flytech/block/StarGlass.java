package com.flytech.block;

import com.flytech.FlyTech;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import org.joml.Vector3f;

/** From the impact shell to an accelerator-compatible, six-sided crystal farm. */
public final class StarGlass {
    private static final DeferredRegister<Feature<?>> FEATURES=DeferredRegister.create(Registries.FEATURE,FlyTech.MOD_ID);
    public static final DeferredHolder<Feature<?>,StarfallFeature> CRATER=FEATURES.register("starfall_crater",StarfallFeature::new);
    public static final DeferredItem<Item> CRYSTAL=FlyTech.ITEMS.registerSimpleItem("starglass_crystal");
    private static BlockBehaviour.Properties glass(int light) {
        return BlockBehaviour.Properties.ofFullCopy(Blocks.GLASS).strength(1.8f,6f)
                .sound(SoundType.AMETHYST).lightLevel(s->light).noOcclusion().requiresCorrectToolForDrops();
    }
    private static DeferredBlock<TransparentBlock> solid(String id,int glow) {
        return FlyTech.BLOCKS.register(id,()->new TransparentBlock(glass(glow)));
    }
    public static final DeferredBlock<Block> CASING=FlyTech.BLOCKS.register("industrial_frame",()->new Block(
            BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK).strength(2.5f,12f).lightLevel(s->5)));
    public static final DeferredBlock<TransparentBlock> GLASS=solid("starglass_block",3);
    public static final DeferredBlock<TransparentBlock> SHELL=solid("starglass_meteorite",1);
    public static final DeferredBlock<TransparentBlock> VEIN=solid("starglass_vein",10);
    public static final DeferredBlock<Heart> HEART=FlyTech.BLOCKS.register("starglass_heart",Heart::new);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<Lens>> LENS=
            FlyTech.BLOCK_ENTITIES.register("starglass_heart",()->BlockEntityType.Builder.of(Lens::new,HEART.get()).build(null));
    private static DeferredBlock<Matrix> matrix(String grade,int index) {
        return FlyTech.BLOCKS.register(grade+"_budding_starglass",()->new Matrix(index));
    }
    public static final List<DeferredBlock<Matrix>> MATRICES=List.of(matrix("damaged",0),matrix("chipped",1),
            matrix("flawed",2),matrix("flawless",3),matrix("stellar",4),matrix("singularity",5),matrix("genesis",6));
    private static DeferredBlock<Shard> shard(String id,int stage) {
        return FlyTech.BLOCKS.register(id,()->new Shard(stage));
    }
    public static final List<DeferredBlock<Shard>> STAGES=List.of(shard("small_starglass_bud",0),
            shard("medium_starglass_bud",1),shard("large_starglass_bud",2),shard("starglass_cluster",3));
    private static final List<DeferredBlock<? extends Block>> DISPLAY=new ArrayList<>();
    public static void register(IEventBus bus) {
        FEATURES.register(bus);
        DISPLAY.addAll(List.of(GLASS,SHELL,VEIN,HEART,CASING));
        DISPLAY.addAll(MATRICES); DISPLAY.addAll(STAGES);
        DISPLAY.forEach(b->FlyTech.ITEMS.registerSimpleBlockItem(b));
    }
    public static void display(CreativeModeTab.Output output) {
        output.accept(CRYSTAL.get());
        DISPLAY.forEach(b->output.accept(b.get()));
    }
    public static final class Matrix extends TransparentBlock {
        public final int grade;
        Matrix(int grade) {
            super(glass(3+grade*2).randomTicks());
            this.grade=grade;
        }
        @Override protected void randomTick(BlockState state,ServerLevel l,BlockPos pos,RandomSource random) {
            if(random.nextInt(4)>grade) return;
            // One uniformly selected available face, without replacing someone else's crystal.
            Direction chosen=null;
            int next=0,available=0;
            boolean wet=false;
            for(var face:Direction.values()) {
                var at=pos.relative(face);
                if(!l.isInWorldBounds(at) || !l.isLoaded(at) || !l.getWorldBorder().isWithinBounds(at)) continue;
                var target=l.getBlockState(at);
                int step=0;
                if(target.getBlock() instanceof Shard s && s.stage<3 && target.getValue(Shard.FACING)==face)
                    step=s.stage+1;
                else if(!target.isAir() && !(target.is(Blocks.WATER) && target.getFluidState().isSource())) continue;
                if(random.nextInt(++available)==0) {
                    chosen=face; next=step; wet=target.getFluidState().is(Fluids.WATER);
                }
            }
            if(chosen==null) return;
            var at=pos.relative(chosen);
            var bud=STAGES.get(next).get().defaultBlockState().setValue(Shard.FACING,chosen).setValue(Shard.WATERLOGGED,wet);
            if(!l.setBlockAndUpdate(at,bud)) return;
            if(next==3) {
                l.playSound(null,at,SoundEvents.AMETHYST_CLUSTER_PLACE,SoundSource.BLOCKS,.48f,1.3f);
                l.sendParticles(ParticleTypes.END_ROD,at.getX()+.5,at.getY()+.5,at.getZ()+.5,12,.22,.22,.22,.035);
                if(grade<3 && random.nextInt(8)==0) {
                    Block lower=grade==0?GLASS.get():MATRICES.get(grade-1).get();
                    l.setBlockAndUpdate(pos,lower.defaultBlockState());
                }
            }
        }
        @Override public void animateTick(BlockState state,Level l,BlockPos p,RandomSource r) {
            if(r.nextInt(7-grade)==0) sparkle(l,p,r,grade>=3);
            if(grade>=4){
                var color=grade==4?new Vector3f(1,.52f,.14f):grade==5?new Vector3f(.69f,.25f,1):new Vector3f(.16f,1,.74f);
                double phase=l.getGameTime()*.07+grade;
                l.addParticle(new DustParticleOptions(color,.82f),p.getX()+.5+Math.sin(phase)*.82,p.getY()+r.nextFloat(),p.getZ()+.5+Math.cos(phase)*.82,0,.02,0);
            }
        }
    }
    public static final class Shard extends AmethystClusterBlock {
        public final int stage;
        @Override protected List<ItemStack> getDrops(BlockState state,net.minecraft.world.level.storage.loot.LootParams.Builder context){
            var drops=super.getDrops(state,context);
            var center=context.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN);
            if(stage==3&&center!=null&&context.getLevel().getBlockState(BlockPos.containing(center).relative(state.getValue(FACING).getOpposite())).getBlock() instanceof Matrix matrix&&matrix.grade>=4){
                var key=switch(matrix.grade){case 4->"stellar_starglass";case 5->"singularity_starglass";default->"genesis_starglass";};
                if(drops.stream().anyMatch(s->s.is(CRYSTAL.get())))return new ArrayList<>(List.of(new ItemStack(FlyTech.INDUSTRY.get(key).get())));
            }
            return drops;
        }
        Shard(int stage) {
            super(5+stage*3,5-stage,BlockBehaviour.Properties.ofFullCopy(Blocks.AMETHYST_CLUSTER)
                    .sound(SoundType.AMETHYST_CLUSTER).noOcclusion().lightLevel(s->4+stage*3));
            this.stage=stage;
        }
        @Override public void animateTick(BlockState state,Level l,BlockPos p,RandomSource r) {
            if(stage<3 && r.nextInt(6)!=0) return;
            var face=state.getValue(FACING);
            var tip=p.getCenter().relative(face,(5+stage*3)/16.0-.5);
            l.addParticle(ParticleTypes.END_ROD,tip.x+r.nextGaussian()*.12,tip.y+r.nextGaussian()*.12,tip.z+r.nextGaussian()*.12,
                    face.getStepX()*.015,.01+face.getStepY()*.015,face.getStepZ()*.015);
        }
    }
    public static final class Lens extends BlockEntity {
        public Lens(BlockPos pos,BlockState state) { super(LENS.get(),pos,state); }
    }
    public static final class Heart extends TransparentBlock implements EntityBlock {
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Lens(pos,state); }
        Heart() { super(glass(15).strength(3f,12f)); }
        @Override public void animateTick(BlockState state,Level l,BlockPos p,RandomSource r) {
            sparkle(l,p,r,true);
            double phase=l.getGameTime()*.065;
            for(int j=0;j<3;j++) {
                double a=phase+Math.PI*2*j/3;
                double x=Math.cos(a),z=Math.sin(a);
                for(int k=0;k<3;k++) {
                    double radius=.72+k*.11;
                    l.addParticle(k==0?ParticleTypes.END_ROD:j==0?LILAC:ICE,
                            p.getX()+.5+radius*x,p.getY()+.55+.38*Math.sin(a*2)+k*.08,
                            p.getZ()+.5+radius*z,-z*.025,.014,x*.025);
                }
            }
        }
    }
    private static final DustParticleOptions ICE=new DustParticleOptions(new Vector3f(.22f,.95f,1),.68f);
    private static final DustParticleOptions LILAC=new DustParticleOptions(new Vector3f(.76f,.42f,1),.82f);
    private static void sparkle(Level l,BlockPos p,RandomSource r,boolean bright) {
        var side=Direction.getRandom(r);
        if(!l.isEmptyBlock(p.relative(side))) return;
        var v=p.getCenter().relative(side,.59).add(r.nextGaussian()*.13,r.nextGaussian()*.13,r.nextGaussian()*.13);
        l.addParticle(bright?ParticleTypes.END_ROD:r.nextBoolean()?ICE:LILAC,v.x,v.y,v.z,0,.022,0);
    }
}
