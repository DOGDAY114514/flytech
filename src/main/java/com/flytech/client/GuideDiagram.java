package com.flytech.client;

import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

import static com.flytech.client.TerminalScreen.*;

/** Three illustrated stages, drawn with the active resource pack's item models. */
final class GuideDiagram {
    private final String id;
    private final int capacity;
    private final String[] scenes;
    private final Map<String, ItemStack> icons = new HashMap<>();

    GuideDiagram(String id, int capacity) {
        this.capacity = capacity;
        this.id = id;
        scenes = com.flytech.logic.Plant.supports(id)?flow(id,"ae2:energy_cell","graphite_terminal"):
            com.flytech.FlyTech.INDUSTRY.containsKey(id)?flow("crystal_refinery",id,"graphite_terminal"):
            id.contains("starglass")?flow("starglass_heart","flawless_budding_starglass","starglass_crystal"):switch (id) {
            case "fly_controller" -> flow("fly_controller", "tower", "grid");
            case "me_flyer" -> flow("tower", "binding", "base");
            case "status_controller" -> flow("binding", "upgrade", "lift");
            case "power_flyer" -> flow("under", "low", "high");
            case "chunk_destroyer" -> flow("grid", "preview", "drops");
            case "portal" -> flow("binding","band","portal");
            case "mothership" -> flow("tower","select","lift");
            case "nav_marker" -> flow("mothership","nav_marker","lift");
            case "hangar","wireless_interface" -> flow("minecraft:barrel","binding","stock");
            case "fabricator","stock_keeper" -> flow("grid","recipe","stock");
            case "recycler" -> flow("minecraft:iron_ingot","stock","minecraft:iron_block");
            case "projector" -> flow("select","import","copy");
            case "flying_storage_bus" -> flow("flying_storage_bus","minecraft:barrel","graphite_terminal");
            case "logistics" -> flow("minecraft:chest", "intake", "stock");
            case "builder" -> flow("select", "import", "copy");
            case "harvester" -> flow("crops", "harvest", "yield");
            case "spatial" -> flow("overworld", "band", "portal");
            case "quantum" -> flow("sender", "band", "receiver");
            case "weather" -> flow("rain", "binding", "dry");
            case "wireless" -> flow("tower", "radio", "plug");
            case "graphite_cable" -> flow("tower", "wire", "devices");
            case "graphite_terminal" -> flow("grid", "deposit", "take");
            case "graphite_storage" -> flow("plug", "stock", "devices");
            case "remote" -> flow("remote", "number", "binding");
            case "flight_frame" -> flow("recipe", "frames", "products");
            case "frame_selector" -> flow("points", "height", "base");
            case "chip_speed" -> chip("builder", "fast");
            case "chip_efficiency" -> chip("me_flyer", "save");
            case "chip_range" -> chip("harvester", "expand");
            case "chip_wireless" -> chip("graphite_storage", "radio");
            case "chip_filter" -> chip("logistics", "filter");
            case "chip_dimension" -> chip("quantum", "worlds");
            case "chip_loader" -> chip("wireless", "chunks");
            case "chip_silk" -> chip("harvester", "silk");
            case "chip_fortune" -> chip("harvester", "gems");
            case "chip_repair" -> chip("builder", "repair");
            case "chip_redstone" -> chip("builder", "switch");
            default -> capacity > 0 ? flow("status_controller", "slots", "capacity") : flow(id, id, id);
        };
    }

    private String[] chip(String device, String result) { return flow(id, device, result); }
    private static String[] flow(String first, String second, String last) {
        return new String[]{first, second, last};
    }

    void draw(GuiGraphics g, Font font, int width) {
        inset(g, 0, 0, width, 94);
        g.fillGradient(2, 2, width-2, 71, 0xFF111727, 0xFF0A101C);
        for (int x=6; x<width-4; x+=8)
            for (int y=6; y<68; y+=8) rect(g, x, y, 1, 1, 0xFF2A3449);
        rect(g, 2, 70, width-4, 1, LINE);
        int[] colors = {FLUIX, ICE, GREEN};
        String key = id.startsWith("flight_card_") ? "flight_card" : id;
        for (int i=0; i<3; i++) {
            int cx = width*(2*i+1)/6;
            if (i>0) {
                int boundary = width*i/3;
                arrow(g, boundary, 35);
                rect(g, boundary, 75, 1, 13, LINE);
            }
            g.pose().pushPose();
            g.pose().translate(cx, 36, 0);
            scene(g, font, scenes[i]);
            g.pose().popPose();

            var caption = GuideScreen.tr(key + ".step" + (i+1));
            int col = width/3;
            float scale = Math.min(1, (col-24f) / Math.max(1, font.width(caption)));
            int half = (int) (font.width(caption)*scale+17)/2;
            cut(g, cx-half, 75, 13, 13, colors[i]);
            g.drawString(font, Integer.toString(i+1), cx-half+4, 78, INK, false);
            g.pose().pushPose();
            g.pose().translate(cx-half+17, 78, 0);
            g.pose().scale(scale, scale, 1);
            g.drawString(font, caption, 0, 0, TEXT, false);
            g.pose().popPose();
        }
    }

    private static void arrow(GuiGraphics g, int x, int y) {
        rect(g, x-11, y-1, 19, 2, 0xFF396477);
        int dx = (int) ((Util.getMillis()/60) % 16);
        rect(g, x-11+dx, y-1, 4, 2, ICE);
        for (int k=0; k<6; k++) rect(g, x+5+k, y-6+k, 2, 12-2*k, ICE);
    }

    static void icon(GuiGraphics g, ItemStack stack, int x, int y, int size) {
        g.pose().pushPose();
        g.pose().translate(x-size/2f, y-size/2f, 0);
        g.pose().scale(size/16f, size/16f, 1);
        g.renderFakeItem(stack, 0, 0);
        g.pose().popPose();
    }

    private void item(GuiGraphics g, String name, int x, int y, int size) {
        var stack = icons.computeIfAbsent(name, n -> new ItemStack(BuiltInRegistries.ITEM.get(
                ResourceLocation.parse(n.contains(":") ? n : "flytech:" + n))));
        icon(g, stack, x, y, size);
    }

    private static void tag(GuiGraphics g, Font font, String label, int x, int y, int color) {
        int w = font.width(label);
        cut(g, x-w/2-3, y-2, w+6, 12, INK);
        g.drawString(font, label, x-w/2, y, color, false);
    }

    private void tower(GuiGraphics g, int x, int y) {
        item(g, "fly_controller", x, y+11, 27);
        item(g, "me_flyer", x, y-12, 35);
    }

    private static void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.renderOutline(x, y, w, h, color);
        for (int dx : new int[]{x, x+w-1}) for (int dy : new int[]{y, y+h-1})
            rect(g, dx-1, dy-1, 3, 3, color);
    }

    private void structure(GuiGraphics g, boolean missing) {
        for (int i=-1; i<=1; i++) {
            item(g, "minecraft:stone_bricks", i*16, 12, 20);
            if (i!=0) item(g, "minecraft:stone_bricks", i*16, -3, 20);
        }
        if (!missing) item(g, "minecraft:sea_lantern", 0, -14, 20);
        else outline(g, -7, -22, 15, 15, GREEN);
    }

    private void scene(GuiGraphics g, Font f, String scene) {
        switch (scene) {
            case "tower" -> tower(g, 0, 0);
            case "grid" -> {
                item(g, "ae2:energy_cell", -18, 0, 25);
                item(g, "graphite_cable", 0, 0, 18);
                item(g, "fly_controller", 18, 0, 25);
            }
            case "binding" -> {
                item(g, "remote", -17, 3, 29);
                item(g, id.equals("remote") ? "me_flyer" : id, 15, 3, 30);
                tag(g,f,"#71",0,-21,FLUIX);
            }
            case "base", "dry" -> {
                rect(g,-21,-16,43,33,0x4838D6FF);
                outline(g,-21,-16,43,33,ICE);
                for (int x : new int[]{-21,21}) for (int y : new int[]{-16,16})
                    item(g,"me_flyer",x,y,20);
                if (scene.equals("dry")) item(g,"weather",0,0,23);
            }
            case "upgrade" -> {
                item(g,"status_controller",0,-8,32);
                for(int i=0;i<3;i++) item(g,new String[]{"flight_card_ii","flight_card_iii","flight_card_iv"}[i],(i-1)*17,17,16);
            }
            case "lift" -> {
                tower(g,0,0);
                for(int sign : new int[]{-1,1}) {
                    rect(g,sign*24-1,-14,2,29,ICE);
                    for(int i=0;i<5;i++) rect(g,sign*24-i,sign*(17-i),2*i+1,2,ICE);
                }
            }
            case "under" -> {
                item(g,"fly_controller",0,-10,28);
                item(g,"power_flyer",0,12,35);
            }
            case "low", "high" -> {
                item(g,"power_flyer",0,-5,36);
                tag(g,f,scene.equals("low")?"#71   1":"#71   2",0,17,AMBER);
            }
            case "preview" -> {
                for(int i=-1;i<=1;i++) for(int j=0;j<2;j++) item(g,"minecraft:stone",i*14,4+j*12,17);
                outline(g,-24,-5,49,31,RED);
                item(g,"chunk_destroyer",0,-15,25);
            }
            case "drops", "yield", "stock" -> {
                item(g,"graphite_storage",0,8,34);
                item(g,scene.equals("yield")?"minecraft:wheat":"minecraft:iron_ingot",-11,-16,17);
                item(g,scene.equals("stock")?"minecraft:water_bucket":scene.equals("yield")?"minecraft:wheat_seeds":"minecraft:cobblestone",11,-16,17);
            }
            case "intake" -> {
                item(g,"minecraft:chest",0,12,28);
                item(g,"logistics",0,-11,34);
            }
            case "select", "points" -> {
                if (scene.equals("select")) structure(g,false);
                else item(g,"frame_selector",0,0,27);
                outline(g,-26,-24,53,48,AMBER);
                tag(g,f,"A",-27,-27,AMBER);
                tag(g,f,"B",27,19,AMBER);
            }
            case "import" -> {
                item(g,"frame_selector",-16,-7,25);
                item(g,"builder",9,5,40);
            }
            case "copy", "repair" -> {
                structure(g,scene.equals("repair"));
                outline(g,-26,-24,53,48,GREEN);
            }
            case "crops", "harvest" -> {
                for(int i=-1;i<=1;i++) {
                    item(g,"minecraft:farmland",i*16,16,20);
                    item(g,"minecraft:wheat",i*16,3,17);
                }
                if (scene.equals("harvest")) item(g,"harvester",0,-15,30);
            }
            case "overworld", "portal", "sender", "receiver", "band" -> {
                item(g,id,0,-6,35);
                if (scene.equals("band")) tag(g,f,"#71  /  03",0,18,ICE);
                else {
                    boolean nether = scene.equals("portal");
                    for(int i=-1;i<=1;i++) item(g,nether?"minecraft:netherrack":"minecraft:grass_block",i*16,17,19);
                }
            }
            case "rain" -> {
                for(int i=-3;i<=3;i++) for (int j=0;j<2;j++) rect(g,i*8,-24+j*15+Math.abs(i)%3*3,1,8,ICE);
                item(g,"minecraft:grass_block",0,13,25);
            }
            case "radio" -> {
                item(g,"me_flyer",-19,0,24);
                item(g,id.equals("wireless")?"wireless":"graphite_storage",20,0,22);
                for (int i=-1;i<=1;i++) rect(g,i*5,-1,3,2,ICE);
                tag(g,f,"64 m",0,17,ICE);
            }
            case "plug", "devices", "wire" -> {
                String a = scene.equals("plug") ? "wireless" : "graphite_cable";
                String b = scene.equals("wire") ? a : scene.equals("devices") ? "graphite_terminal" : "graphite_storage";
                item(g,a,-12,0,30);
                item(g,b,12,0,30);
            }
            case "deposit", "take" -> {
                boolean put = scene.equals("deposit");
                item(g,put?"minecraft:iron_ingot":"graphite_terminal",-20,0,21);
                arrow(g,0,0);
                item(g,put?"graphite_terminal":"minecraft:iron_ingot",20,0,21);
            }
            case "number" -> {
                outline(g,-26,-13,53,26,FLUIX);
                tag(g,f,"# 71_",0,-4,TEXT);
            }
            case "recipe" -> {
                for (int x=-1;x<=1;x++) for(int y=-1;y<=1;y++) {
                    g.renderOutline(x*18-9,y*18-9,18,18,LINE);
                    if (x==0 || y==0) item(g,x==0 && y==0?"minecraft:copper_ingot":"minecraft:iron_ingot",x*18,y*18,15);
                }
            }
            case "frames" -> {
                item(g,"flight_frame",0,-3,34);
                tag(g,f,"x4",0,17,GREEN);
            }
            case "products" -> {
                item(g,"fly_controller",-14,0,28);
                item(g,"remote",16,0,26);
            }
            case "height" -> {
                for(int i=-1;i<=1;i++) item(g,"minecraft:stone",i*16,7,19);
                tag(g,f,"Y = 100",0,-16,AMBER);
            }
            case "slots" -> {
                String[] tiers = {"ii","iii","iv","v","vi"};
                for (int i=0;i<tiers.length;i++) {
                    String name="flight_card_"+tiers[i];
                    int x=(i-2)*13;
                    if (id.equals(name)) outline(g,x-7,-9,15,18,ICE);
                    item(g,name,x,0,12);
                }
            }
            case "capacity" -> {
                tower(g,0,0);
                tag(g,f,"x"+capacity,22,13,GREEN);
            }
            case "fast", "save" -> {
                item(g,scene.equals("fast")?"builder":"ae2:energy_cell",0,-4,34);
                tag(g,f,scene.equals("fast")?"x4":"-50% AE",0,17,GREEN);
            }
            case "expand", "chunks" -> {
                outline(g,-23,-23,47,47,ICE);
                if (scene.equals("expand")) {
                    outline(g,-12,-12,25,25,FLUIX);
                    tag(g,f,"17x17",0,-4,TEXT);
                } else {
                    rect(g,0,-22,1,45,LINE);
                    rect(g,-22,0,45,1,LINE);
                    item(g,"wireless",-11,11,19);
                    rect(g,1,-22,22,22,0x6634E8C0);
                }
            }
            case "filter" -> {
                item(g,"minecraft:iron_ingot",-16,0,22);
                item(g,"minecraft:coal",16,0,22);
                outline(g,-29,-13,26,26,GREEN);
            }
            case "worlds" -> {
                item(g,"minecraft:grass_block",-16,0,25);
                item(g,"minecraft:netherrack",16,0,25);
            }
            case "silk", "gems" -> {
                item(g,"minecraft:diamond_ore",-21,0,20);
                arrow(g,0,0);
                item(g,scene.equals("silk")?"minecraft:diamond_ore":"minecraft:diamond",21,0,20);
            }
            case "switch" -> {
                item(g,"minecraft:redstone_torch",-17,0,25);
                item(g,"builder",14,0,30);
                rect(g,-13,15,36,2,RED);
            }
            default -> item(g,scene,0,0,40);
        }
    }
}
