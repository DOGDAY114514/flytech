package com.flytech.logic;

import appeng.api.stacks.AEItemKey;
import com.flytech.blockentity.FleetMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

/** A requested, read-only survey. No inventory reservations, chunk loads or world changes. */
final class BlueprintSurvey {
    private static final int BATCH=1024, POINTS=1536, PAGE=5;
    private final ListTag plan;
    private final Map<AEItemKey,Integer> needed=new LinkedHashMap<>();
    private final List<Part> parts=new ArrayList<>();
    private final int[] points;
    private final int stride;
    private int cursor, samples, page, existing, blocked, missing;
    private BlockPos origin, obstruction;
    private int width,depth;
    private boolean done;
    private String message="等待同高同号的四角";
    private record Part(String name,int count,int shortage) {}

    BlueprintSurvey(FleetMachine control){
        plan=control.options.getList("plan",10);
        stride=Math.max(1,(plan.size()+POINTS-1)/POINTS);
        points=new int[(plan.size()+stride-1)/stride];
    }
    void step(ServerLevel level,Plant power,FleetMachine control,BlockPos base,int w,int d){
        if(control.options.get("plan")!=plan){control.plant.survey=null;return;}
        if(origin==null){origin=base;width=w;depth=d;}
        if(!origin.equals(base)||w!=width||d!=depth){control.plant.survey=new BlueprintSurvey(control);return;}
        if(done)return;
        var size=Blueprints.size(control);
        var start=base.below(size.getY()-1);
        int stop=Math.min(plan.size(),cursor+BATCH);
        for(;cursor<stop;cursor++){
            var entry=plan.getCompound(cursor);
            var q=Blueprints.offset(entry);
            var pos=start.offset(q);
            int mode=0;
            if(q.getX()<0||q.getZ()<0||q.getX()>=w||q.getZ()>=d||!AreaWork.available(level,pos,control))mode=2;
            else {
                var state=Blueprints.state(entry);
                var world=level.getBlockState(pos);
                if(!Blueprints.placeable(level,pos,state))mode=2;
                else if(!world.isAir())mode=Blueprints.matches(entry,state,world)?1:2;
                else needed.merge(AEItemKey.of(state.getBlock().asItem()),1,Integer::sum);
            }
            if(mode==1)existing++;
            if(mode==2){blocked++;if(obstruction==null)obstruction=pos;}
            if(cursor%stride==0)points[samples++]=q.getX()|(q.getZ()<<8)|(q.getY()<<16)|(mode<<24);
        }
        message="检查中 "+cursor+" / "+plan.size();
        if(cursor<plan.size())return;
        var grid=power.grid();
        var stock=grid==null?null:grid.getStorageService().getCachedInventory();
        for(var e:needed.entrySet()){
            var key=e.getKey();int n=e.getValue();
            for(int i=0;i<power.input.getSlots();i++){
                var stack=power.input.getStackInSlot(i);
                if(key.matches(stack))n-=stack.getCount();
            }
            int lack=(int)Math.max(0,(long)n-(stock==null?0:stock.get(key)));
            missing+=lack;
            parts.add(new Part(key.getDisplayName().getString(),e.getValue(),lack));
        }
        parts.sort(Comparator.comparingInt(Part::shortage).reversed().thenComparing(Part::name));
        needed.clear();done=true;
        message=obstruction==null?"检查完毕 · 材料按当前库存估算":"首处受阻 "+obstruction.toShortString();
    }
    void disconnected(FleetMachine control){
        if(origin!=null)control.plant.survey=new BlueprintSurvey(control);
    }
    void page(int delta){page=Math.clamp(page+delta,0,Math.max(0,(parts.size()-1)/PAGE));}
    CompoundTag snapshot(){
        var n=new CompoundTag();n.putString("summary",message);n.putBoolean("done",done);
        n.putInt("existing",existing);n.putInt("blocked",blocked);n.putInt("missing",missing);
        n.putInt("page",page+1);n.putInt("pages",Math.max(1,(parts.size()+PAGE-1)/PAGE));
        n.putIntArray("points",Arrays.copyOf(points,samples));
        var rows=new ListTag();
        for(int i=page*PAGE;i<Math.min(parts.size(),page*PAGE+PAGE);i++){
            var part=parts.get(i);var row=new CompoundTag();
            row.putString("name",part.name);row.putInt("count",part.count);row.putInt("lack",part.shortage);rows.add(row);
        }
        n.put("rows",rows);return n;
    }
}
