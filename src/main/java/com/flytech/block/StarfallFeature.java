package com.flytech.block;

import net.minecraft.core.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Glass impact bowl with a breached geode, exposed matrix veins and radial ejecta.
 * Natural placement is centred at chunk +8. Keep all reads and writes in the surrounding 3x3 chunks. */
public final class StarfallFeature extends Feature<NoneFeatureConfiguration> {
    public StarfallFeature() { super(NoneFeatureConfiguration.CODEC); }
    private static boolean vegetation(BlockState s) {
        return s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN)
                || s.is(Blocks.BROWN_MUSHROOM) || s.is(Blocks.RED_MUSHROOM) || s.is(Blocks.DEAD_BUSH);
    }
    private static boolean terrain(BlockState s,boolean generating) {
        return !s.hasBlockEntity() && s.getFluidState().isEmpty() && (s.isAir() || s.is(BlockTags.DIRT)
                || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(BlockTags.TERRACOTTA)
                || generating && (vegetation(s) || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES))
                || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.SNOW) || s.is(Blocks.SNOW_BLOCK)
                || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(BlockTags.FLOWERS));
    }
    private static void put(WorldGenLevel world,BlockPos pos,Block b) {
        world.setBlock(pos,b.defaultBlockState(),2);
    }
    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        var w=ctx.level();
        var c=ctx.origin().below();
        // Neighbouring chunks may have already run their ore and vegetation steps.
        boolean generating=w instanceof net.minecraft.server.level.WorldGenRegion;
        var rng=ctx.random();
        if(c.getY()<w.getMinBuildHeight()+13 || c.getY()+13>=w.getMaxBuildHeight()
                || !w.getBlockState(c).isSolidRender(w,c)) return false;
        int radius=16+rng.nextInt(3);
        double phase=rng.nextDouble()*Math.PI*2;
        int range=radius+2;
        var heights=new int[range*2+1][range*2+1];
        // Preflight the complete footprint. Skip steep cliffs, liquid, structures and previous impacts.
        for(int x=-range;x<=range;x++) for(int z=-range;z<=range;z++) {
            if(x*x+z*z>range*range) continue;
            int top=-10;
            for(int y=10;y>=-9;y--) {
                var pos=c.offset(x,y,z);
                var s=w.getBlockState(pos);
                if(!terrain(s,generating)) return false;
                if(top==-10 && s.isSolidRender(w,pos) && !vegetation(s)) top=y;
            }
            if(top>7 || top< -7) return false;
            heights[x+range][z+range]=top;
        }
        var shell=StarGlass.SHELL.get();
        var glass=StarGlass.GLASS.get();
        for(int x=-range;x<=range;x++) for(int z=-range;z<=range;z++) {
            double distance=Math.hypot(x,z);
            if(distance>range) continue;
            double a=Math.atan2(z,x)+phase;
            double r=distance/(radius+Math.sin(5*a)*.85+Math.sin(9*a)*.55);
            if(r>1) continue;
            int top=heights[x+range][z+range];
            double lip=Math.max(0,1-Math.abs(r-.85)*7);
            double floor=-6+7*Math.min(1,r*r*1.43)+lip*1.7;
            double mix=Math.clamp((r-.72)/.28,0,1);
            int target=(int)Math.round(floor*(1-mix)+top*mix);
            boolean ray=Math.abs(Math.sin(a*6+distance*.095))<.19;
            boolean arc=r>.823 && r<.882 && Math.cos(a*6)>.08;
            boolean rim=r>.79 && r<.92;
            for(int y=10;y>target;y--) {
                var p=c.offset(x,y,z);
                if(!w.isEmptyBlock(p)) put(w,p,Blocks.AIR);
            }
            for(int y=Math.min(top-1,target-2);y<target-1;y++) put(w,c.offset(x,y,z),Blocks.DEEPSLATE);
            put(w,c.offset(x,target-1,z),ray || rim?glass:Blocks.DEEPSLATE);
            put(w,c.offset(x,target,z),ray || arc?StarGlass.VEIN.get():rim?glass:shell);
            if(distance>7 && (rim && rng.nextInt(10)==0 || ray && rng.nextInt(6)==0)) {
                int h=rim?1+rng.nextInt(4):1;
                for(int i=1;i<=h;i++) put(w,c.offset(x,target+i,z),i==h?glass:shell);
                bud(w,c.offset(x,target+h,z),Direction.UP,1+rng.nextInt(3));
            }
        }
        geode(w,c.below(1),rng,phase);
        return true;
    }

    private static void geode(WorldGenLevel w,BlockPos origin,RandomSource rng,double phase) {
        // Two split lobes around a hollow interior. The open seam also admits daylight.
        for(int x=-6;x<=6;x++) for(int z=-6;z<=6;z++) for(int y=-5;y<=6;y++) {
            double u=x*Math.cos(phase)-z*Math.sin(phase);
            double v=x*Math.sin(phase)+z*Math.cos(phase);
            double d=Math.sqrt(u*u*.91+v*v*1.12+y*y);
            if(d>5.65+rng.nextDouble()*.5 || d<3.8) continue;
            if(y>=-2 && Math.abs(v+.24*y)<1.55+Math.max(0,y)*.36) continue;
            var p=origin.offset(x,y,z);
            if(y< -3 && !w.isEmptyBlock(p)) continue;
            boolean seam=y>=-2 && Math.abs(v+.24*y)<2.1+Math.max(0,y)*.36;
            put(w,p,seam || Math.abs(y+.37*u-1)<.48?StarGlass.VEIN.get():
                    rng.nextInt(5)==0?StarGlass.GLASS.get():StarGlass.SHELL.get());
        }
        for(int y=-5;y<0;y++) put(w,origin.above(y),StarGlass.GLASS.get());
        put(w,origin,StarGlass.HEART.get());
        for(int i=0;i<8;i++) {
            double a=phase+i*Math.PI/4;
            var p=origin.offset((int)Math.round(7*Math.cos(a)),0,(int)Math.round(7*Math.sin(a)));
            while(p.getY()>origin.getY()-6 && w.isEmptyBlock(p)) p=p.below();
            var base=p.above();
            put(w,base,StarGlass.MATRICES.get(i==0?3:i%3).get());
            bud(w,base,Direction.UP,i==0?3:rng.nextInt(4));
            for(var side:Direction.Plane.HORIZONTAL) if(rng.nextBoolean()) bud(w,base,side,1+rng.nextInt(3));
        }
        for(var side:Direction.Plane.HORIZONTAL) {
            var p=origin.relative(side,2).below(2);
            put(w,p,StarGlass.MATRICES.get(rng.nextInt(3)).get());
            put(w,p.below(),StarGlass.SHELL.get());
            put(w,p.below(2),StarGlass.SHELL.get());
            bud(w,p,Direction.UP,3);
        }
    }
    private static void bud(WorldGenLevel w,BlockPos base,Direction face,int stage) {
        var at=base.relative(face);
        if(w.isEmptyBlock(at)) w.setBlock(at,StarGlass.STAGES.get(stage).get().defaultBlockState()
                .setValue(AmethystClusterBlock.FACING,face),2);
    }
}
