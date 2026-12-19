package com.flytech.client;

import com.flytech.item.FlightCardItem;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import static com.flytech.client.TerminalScreen.*;

/** Interactive, client-only demonstration. Time is measured in chapters. */
final class GuideScreen extends Screen {
    private static final int STEP_MS = 5500;
    private static final int[] COLORS = {FLUIX, ICE, GREEN};
    private final ItemStack stack;
    private final GuideScene scene;
    private final Component purpose;
    private final Component[] labels = new Component[3], captions = new Component[3];
    private int left, top, w, h;
    private float time, yaw = -26, pitch = 27;
    private long last;
    private boolean paused, rotating, seeking;

    private final Screen recipe;
    @Override public void onClose() {
        if (recipe!=null) minecraft.setScreen(recipe);
        else super.onClose();
    }
    GuideScreen(ItemStack stack) { this(stack,null); }
    GuideScreen(ItemStack stack,Screen recipe) {
        super(stack.getHoverName());
        this.stack = stack;
        this.recipe = recipe;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        String key = id;
        if (stack.getItem() instanceof FlightCardItem card) {
            key = "flight_card";
            purpose = tr("flight_card.purpose", card.tier.perRow);
        } else purpose = tr(id + ".purpose");
        scene = new GuideScene(id, stack);
        for (int i=0; i<3; i++) {
            labels[i] = tr(key + ".step" + (i+1));
            captions[i] = tr(key + ".play" + (i+1));
        }
    }

    static Component tr(String key, Object... args) {
        return Component.translatable("guide.flytech." + key, args);
    }

    @Override protected void init() {
        w = Math.min(460, width-12);
        h = Math.min(324, height-12);
        left = (width-w)/2;
        top = (height-h)/2;
        last = Util.getMillis();
    }

    @Override public boolean isPauseScreen() { return false; }

    private int chapter() { return Math.min(2, (int) time); }
    private void seek(float position) {
        time = Mth.clamp(position, 0, 3);
        last = Util.getMillis();
    }
    private void toggle() {
        if (time >= 3) { seek(0); paused=false; }
        else paused = !paused;
        last = Util.getMillis();
    }
    private void jump(int to) {
        seek(Mth.clamp(to, 0, 2));
        paused = false;
    }
    private void details() {
        paused = true;
        rotating = seeking = false;
        minecraft.pushGuiLayer(new GuideReferenceScreen(stack));
    }
    private void resetView() { yaw = -26; pitch = 27; }
    private void scrub(double x) {
        seek(3f*(float)(x-left-69)/(w-145));
        paused = true;
    }

    @Override public boolean mouseClicked(double x,double y,int button) {
        double u=x-left, v=y-top;
        if (button!=0 || u<8 || u>=w-8 || v<6 || v>=h-6) return false;
        if (v<32) {
            if (u>=w-70) onClose();
            else if (u>=w-130) details();
        } else if (v>=h-31) {
            if (u<64) toggle();
            else if (u>=w-69) { seek(0); paused=false; }
            else { seeking=true; scrub(x); }
        } else if (v>=h-54) {
            jump((int)((u-8)*3/(w-16)));
        } else if (v<h-86) {
            if (u>w-65 && v<54) resetView();
            else rotating=true;
        }
        return true;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if (button!=0) return false;
        if (seeking) scrub(x);
        if (rotating) {
            yaw += (float)dx*.7f;
            pitch = Mth.clamp(pitch+(float)dy*.45f, 12, 58);
        }
        return rotating || seeking;
    }
    @Override public boolean mouseReleased(double x,double y,int button) {
        if (button==0) rotating = seeking = false;
        return super.mouseReleased(x,y,button);
    }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        switch (key) {
            case GLFW.GLFW_KEY_SPACE -> toggle();
            case GLFW.GLFW_KEY_LEFT -> jump(chapter()-1);
            case GLFW.GLFW_KEY_RIGHT -> jump(chapter()+1);
            case GLFW.GLFW_KEY_R -> { seek(0); paused=false; }
            case GLFW.GLFW_KEY_HOME -> resetView();
            default -> {
                if (minecraft.options.keyInventory.matches(key,scan)) onClose();
                else return super.keyPressed(key,scan,mods);
            }
        }
        return true;
    }

    private void button(GuiGraphics g,int x,int y,int size,Component label,int color,int mx,int my) {
        boolean hover=mx>=x && mx<x+size && my>=y && my<y+18;
        cut(g,x,y,size,18,hover?color:LINE);
        cut(g,x+1,y+1,size-2,16,hover?0xFF283348:0xFF171B29);
        g.drawCenteredString(font,label,x+size/2,y+5,hover?TEXT:color);
    }

    private void fit(GuiGraphics g,Component label,int x,int y,int max,int color) {
        float s=Math.min(1,max/(float)Math.max(1,font.width(label)));
        g.pose().pushPose();
        g.pose().translate(x,y,0);
        g.pose().scale(s,s,1);
        g.drawString(font,label,0,0,color,false);
        g.pose().popPose();
    }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        long now=Util.getMillis();
        if (!paused && !seeking && minecraft.isWindowActive()) {
            time=Math.min(3,time+Math.min(150,now-last)/(float)STEP_MS);
            if (time>=3) paused=true;
        }
        last=now;
        int step=chapter(), color=COLORS[step];
        mx-=left; my-=top;
        g.fill(0,0,width,height,0xD4080912);
        g.pose().pushPose();
        g.pose().translate(left,top,0);
        cut(g,-2,-2,w+4,h+4,INK);
        cut(g,0,0,w,h,0xFF52576D);
        cut(g,1,1,w-2,h-2,BLACK);
        g.fillGradient(3,3,w-3,34,0xFF29213C,BLACK);
        rect(g,12,0,44,2,FLUIX);
        GuideDiagram.icon(g,stack,23,18,24);
        fit(g,title,41,7,w-176,TEXT);
        fit(g,purpose,41,20,w-176,MUTED);
        button(g,w-130,8,55,tr("details"),FLUIX,mx,my);
        button(g,w-70,8,61,tr("back"),TEXT,mx,my);

        int bottom=h-86;
        inset(g,8,34,w-16,bottom-34);
        g.fillGradient(10,36,w-10,bottom-2,0xFF141A30,0xFF242838);
        for(int x=18;x<w-13;x+=14)for(int y=43;y<bottom-4;y+=14)
            rect(g,x,y,1,1,0xFF3A4056);
        g.enableScissor(left+10,top+36,left+w-10,top+bottom-2);
        try {
            scene.draw(g,w,36,bottom-2,time,yaw,pitch);
        } finally {
            g.disableScissor();
        }
        g.pose().translate(0,0,450);
        g.drawString(font,"0"+(step+1)+" / 03",16,43,color,false);
        button(g,w-64,38,50,tr("reset"),MUTED,mx,my);
        g.drawString(font,tr("rotate"),16,bottom-15,MUTED,false);
        rect(g,12,bottom+5,2,21,color);
        var lines=font.split(captions[step],w-36);
        int y=bottom+(lines.size()==1?12:6);
        if (lines.size()>2) {
            g.pose().pushPose();
            g.pose().translate(21,y,0);
            g.pose().scale(.82f,.82f,1);
            g.drawWordWrap(font,captions[step],0,0,(int)((w-36)/.82f),TEXT);
            g.pose().popPose();
        } else for (var line:lines) {
            g.drawString(font,line,21,y,TEXT,false);
            y+=11;
        }
        for (int i=0;i<3;i++) {
            int x=8+i*(w-16)/3, size=8+(i+1)*(w-16)/3-x-2;
            boolean hover=mx>=x && mx<x+size && my>=h-54 && my<h-32;
            cut(g,x,h-54,size,21,i==step?0xFF28314A:hover?0xFF212638:0xFF151924);
            rect(g,x+1,h-35,size-2,2,i==step?color:LINE);
            fit(g,Component.literal((i+1)+"  ").withColor(COLORS[i]&0xffffff)
                .append(labels[i].copy().withColor((i==step||hover?TEXT:MUTED)&0xffffff)),x+7,h-48,size-12,TEXT);
        }
        button(g,9,h-26,54,tr(paused?"play":"pause"),ICE,mx,my);
        button(g,w-69,h-26,60,tr("replay"),FLUIX,mx,my);
        int length=w-145, progress=(int)(length*time/3);
        rect(g,69,h-19,length,4,LINE);
        rect(g,69,h-19,progress,4,color);
        for(int i=1;i<=2;i++)rect(g,69+i*length/3,h-21,1,8,MUTED);
        rect(g,67+progress,h-21,4,8,TEXT);
        g.pose().popPose();
    }
}
