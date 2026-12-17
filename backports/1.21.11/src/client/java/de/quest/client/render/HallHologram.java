package de.quest.client.render;

import de.quest.mixin.HallItemLayersAccess;
import de.quest.mixin.HallItemQuadsAccess;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.resources.Identifier;

final class HallHologram {
    private HallHologram() {}

    static boolean hasQuads(ItemStackRenderState model) {
        var access=(HallItemLayersAccess)(Object)model;
        for (int i=0;i<access.vq$layerCount();i++)
            if (!((HallItemQuadsAccess)(Object)access.vq$layers()[i]).vq$quads().isEmpty()) return true;
        return false;
    }

    static void render(WorldRenderContext context,ItemStackRenderState model,int light,float alpha) {
        var access=(HallItemLayersAccess)(Object)model;
        for (int index=0;index<access.vq$layerCount();index++) {
            var layer=(HallItemQuadsAccess)(Object)access.vq$layers()[index];
            var atlases=new HashMap<Identifier,List<BakedQuad>>();
            for (var quad : layer.vq$quads())
                atlases.computeIfAbsent(quad.sprite().atlasLocation(),key->new ArrayList<>()).add(quad);
            context.matrices().pushPose();
            try {
                layer.vq$transform().apply(access.vq$displayContext().leftHand(), context.matrices().last());
                for (var row : atlases.entrySet()) {
                    context.commandQueue().submitCustomGeometry(context.matrices(),
                            RenderTypes.entityTranslucentEmissive(row.getKey()),(pose,out)->{
                        for (var quad : row.getValue()) for (int v=0;v<4;v++) {
                            var p=quad.position(v);
                            var normal=quad.direction();
                            long uv=quad.packedUV(v);
                            out.addVertex(pose,p.x(),p.y(),p.z()).setColor(98,216,250,(int)alpha)
                                    .setUv(UVPair.unpackU(uv),UVPair.unpackV(uv)).setLight(light)
                                    .setOverlay(OverlayTexture.NO_OVERLAY)
                                    .setNormal(pose,normal.getStepX(),normal.getStepY(),normal.getStepZ());
                        }
                    });
                }
            } finally { context.matrices().popPose(); }
        }
    }
}
