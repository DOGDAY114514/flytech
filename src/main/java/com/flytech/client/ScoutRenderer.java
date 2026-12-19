package com.flytech.client;

import com.flytech.FlyTech;
import com.flytech.logic.Scout;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;

public final class ScoutRenderer extends EntityRenderer<Scout> {
    private final ItemRenderer items;
    public ScoutRenderer(EntityRendererProvider.Context ctx) { super(ctx); items=ctx.getItemRenderer(); }
    @Override public ResourceLocation getTextureLocation(Scout e) { return TextureAtlas.LOCATION_BLOCKS; }
    @Override public void render(Scout e,float yaw,float dt,PoseStack p,MultiBufferSource b,int light) {
        p.pushPose();
        p.mulPose(Axis.YP.rotationDegrees(-yaw));
        p.translate(0,.18+.03*Math.sin((e.tickCount+dt)*.4),0);
        p.scale(.62f,.62f,.62f);
        var body=FlyTech.MODULES.get(switch(e.role()){case 1->"builder";case 2->"fabricator";case 3->"harvester";default->"logistics";});
        items.renderStatic(new ItemStack(body.get()),ItemDisplayContext.NONE,light,OverlayTexture.NO_OVERLAY,p,b,e.level(),0);
        if (!e.cargo().isEmpty()) {
            p.translate(0,-.55,0); p.scale(.42f,.42f,.42f);
            items.renderStatic(e.cargo(),ItemDisplayContext.FIXED,light,OverlayTexture.NO_OVERLAY,p,b,e.level(),0);
        }
        p.popPose();
    }
}
