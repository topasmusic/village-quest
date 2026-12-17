package de.quest.client.render;

import de.quest.hall.HallScaffoldModel;
import de.quest.hall.HallScaffoldModel.Material;
import de.quest.network.HallPayload.Scaffold;
import de.quest.network.HallPayload.ScaffoldKind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;

/** Textured temporary models using the same sky and block light as the adjacent terrain. */
final class HallConstructionPropRenderer {
    private static final Identifier ATLAS = Identifier.parse("village-quest:textures/effect/construction_props.png");
    private static final float TILE = 18, ATLAS_WIDTH = TILE * Material.values().length;
    private static final Map<MeshKey,List<Surface>> MESHES = new HashMap<>();
    private record MeshKey(ScaffoldKind kind,int height,int span) {}
    private record Surface(Vec3 center,Vec3 normal,Vec3[] corners,Direction face,Material material,boolean turnGrain) {}

    private HallConstructionPropRenderer() {}

    static void render(LevelSubmitContext context,ClientLevel level,Vec3 eye,List<Scaffold> props) {
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(),RenderTypes.entityCutout(ATLAS),(pose,out) -> {
            for (var prop : props) {
                if (!prop.base().closerToCenterThan(eye,44) || !level.hasChunk(prop.base().getX()>>4,prop.base().getZ()>>4)) continue;
                var origin=Vec3.atBottomCenterOf(prop.base());
                float yaw=(float)Math.toRadians(-prop.facing().toYRot());
                var key=new MeshKey(prop.kind(),prop.height(),prop.span());
                for (var surface : MESHES.computeIfAbsent(key,HallConstructionPropRenderer::mesh)) {
                    var sample=surface.center().add(surface.normal().scale(.075)).yRot(yaw).add(origin);
                    var samplePos=BlockPos.containing(sample);
                    if (!level.hasChunk(samplePos.getX()>>4,samplePos.getZ()>>4)) continue;
                    int light=LightCoordsUtil.getLightCoords(level,samplePos);
                    var normal=surface.normal().yRot(yaw);
                    int shade=surface.face()==Direction.UP?255:surface.face()==Direction.DOWN?147
                            :Math.abs(normal.x)>.6?201:224;
                    for (int i=0;i<4;i++) {
                        var v=surface.corners()[i].yRot(yaw).add(origin).subtract(eye);
                        boolean right=i==1 || i==2, bottom=i<2;
                        boolean alongU=surface.turnGrain()?bottom:right;
                        float u=(surface.material().ordinal()*TILE+(alongU?16.5f:1.5f))/ATLAS_WIDTH;
                        float texV=((surface.turnGrain()?right:bottom)?16.5f:1.5f)/TILE;
                        out.addVertex(pose,(float)v.x,(float)v.y,(float)v.z).setColor(shade,shade,shade,255)
                                .setUv(u,texV).setLight(light).setOverlay(OverlayTexture.NO_OVERLAY)
                                .setNormal(pose,(float)normal.x,(float)normal.y,(float)normal.z);
                    }
                }
            }
        });
    }

    private static List<Surface> mesh(MeshKey key) {
        var faces=new ArrayList<Surface>();
        for (var part : HallScaffoldModel.parts(key.kind(),key.height(),key.span())) {
            var dimensions=new Vec3(part.dx(),part.dy(),part.dz());
            var low=new Vec3(part.x()-.5,part.y(),part.z()-.5);
            var pivot=new Vec3(part.x()+part.dx()*.5-.5,part.y(),part.z()-.5);
            boolean wood=part.material()==Material.TIMBER || part.material()==Material.PLANK;
            for (var face : Direction.values()) {
                var normal=new Vec3(face.getStepX(),face.getStepY(),face.getStepZ());
                var up=face.getAxis().isVertical()?new Vec3(0,0,1):new Vec3(0,1,0);
                var side=up.cross(normal);
                double spanUp=up.y==0?part.dz():part.dy();
                double spanSide=side.x==0?part.dz():part.dx();
                double depth=face.getAxis().choose(part.dx(),part.dy(),part.dz());
                var material=wood && depth>spanUp && depth>spanSide ? Material.END_GRAIN : part.material();
                var base=low.add(dimensions.scale(.5)).add(normal.scale(depth*.5))
                        .subtract(up.scale(spanUp*.5)).subtract(side.scale(spanSide*.5));
                var adjustedNormal=normal.xRot((float)part.tilt());
                for (int row=0;row<Math.ceil(spanUp);row++) for (int col=0;col<Math.ceil(spanSide);col++) {
                    var a=base.add(up.scale(row)).add(side.scale(col));
                    var vertical=up.scale(Math.min(1,spanUp-row));
                    var horizontal=side.scale(Math.min(1,spanSide-col));
                    var center=transform(a.add(vertical.scale(.5)).add(horizontal.scale(.5)),pivot,part.tilt());
                    var corners=new Vec3[]{a,a.add(horizontal),a.add(horizontal).add(vertical),a.add(vertical)};
                    for (int vertex=0;vertex<4;vertex++) corners[vertex]=transform(corners[vertex],pivot,part.tilt());
                    faces.add(new Surface(center,adjustedNormal,corners,face,material,wood && spanSide>spanUp));
                }
            }
        }
        return List.copyOf(faces);
    }

    private static Vec3 transform(Vec3 point,Vec3 pivot,double tilt) {
        return tilt==0?point:point.subtract(pivot).xRot((float)tilt).add(pivot);
    }
}
