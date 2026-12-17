package de.quest.client.render;

import de.quest.client.compat.GuiGraphics;
import de.quest.hall.HallPlan;
import de.quest.network.HallPayload;
import de.quest.network.HallPayload.PlacementAction;
import de.quest.client.ui.ConstructionTheme;
import de.quest.network.HallPayload.PreviewMode;
import de.quest.client.hud.QuestTrackerHud;
import net.minecraft.client.gui.components.ChatComponent;
import de.quest.client.hud.TradeRouteMinimapHud;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import de.quest.registry.ModBlocks;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

public final class HallRenderer {
    private static final Identifier WHITE = Identifier.parse("village-quest:textures/effect/hall_ghost.png");
    private record Face(BlockPos pos, Direction side) {}
    private record Draft(ClientLevel level, HallPayload.Preview data, HallPlan.Bounds bounds,
                         List<BlockPos> chest, BlockPos approach, List<Face> faces) {}
    private record Figure(BlockPos at, ItemStackRenderState model, boolean hologram) {}
    private static Draft draft;
    private static KeyMapping rotateKey, confirmKey, exitKey, visibilityKey, cancelKey;
    private static final int RENDER_RANGE = 52;

    private static ClientLevel galleryLevel;
    private static List<Figure> gallery = List.of();
    private static List<HallPayload.Scaffold> scaffolds = List.of();
    private static long expires;
    private static ClientLevel stoneLevel;
    private static List<BlockPos> stones = List.of();
    private static long stonesExpire;
    private static boolean outline = FabricLoader.getInstance().isModLoaded("iris");

    private HallRenderer() {}

    public static void register() {
        var category = TradeRouteMinimapHud.keyCategory();
        rotateKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.village-quest.hall_rotate", InputConstants.KEY_R, category));
        confirmKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.village-quest.hall_confirm", InputConstants.KEY_RETURN, category));
        exitKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.village-quest.hall_exit", InputConstants.KEY_ESCAPE, category));
        LevelRenderEvents.COLLECT_SUBMITS.register(HallRenderer::render);
        ClientTickEvents.END_CLIENT_TICK.register(HallRenderer::tick);
        visibilityKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.village-quest.hall_visibility", InputConstants.KEY_H, category));
        cancelKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.village-quest.hall_cancel", InputConstants.KEY_DELETE, category));
        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT,
                Identifier.parse("village-quest:hall_blueprint"), (graphics, tick) -> hint(new GuiGraphics(graphics)));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> dispatcher.register(
                net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal("vq_hall_outline").executes(context -> {
                    outline = !outline;
                    return 1;
                })));
    }

    public static void preview(Minecraft client, HallPayload.Preview view) {
        if (view.mode() == PreviewMode.CLEARED || client.level == null) {
            draft = null;
            return;
        }
        if (draft != null && draft.level() == client.level && draft.data().kind() == view.kind()
                && draft.data().entrance().equals(view.entrance()) && draft.data().rotation() == view.rotation()
                && draft.data().chestFlags() == view.chestFlags()) {
            draft = new Draft(draft.level(), view, draft.bounds(), draft.chest(), draft.approach(), draft.faces());
            return;
        }
        var plan = HallPlan.get(view.kind());
        var positions = plan.work().stream().map(w -> plan.at(view.entrance(), view.rotation(), w.pos())).toList();
        var occupied = new HashSet<>(positions);
        var faces = new ArrayList<Face>();
        for (var pos : positions)
            for (var side : Direction.values()) if (!occupied.contains(pos.relative(side))) faces.add(new Face(pos, side));
        draft = new Draft(client.level, view, plan.bounds(view.entrance(), view.rotation()),
                plan.chest(view.entrance(), view.rotation(), view.attached(), view.mirrorChest()),
                HallPlan.approach(view.entrance(), view.rotation()), List.copyOf(faces));
    }

    public static void figures(Minecraft client, HallPayload.Figures payload) {
        if (client.level == null || client.player == null) return;
        galleryLevel = client.level;
        expires = galleryLevel.getGameTime() + 28;
        scaffolds = List.copyOf(payload.scaffolds());
        gallery = payload.exhibits().stream().map(entry -> {
            var model = new ItemStackRenderState();
            client.getItemModelResolver().updateForLiving(model, entry.item(), ItemDisplayContext.FIXED, client.player);
            if (entry.phantom() && !HallHologram.hasQuads(model))
                client.getItemModelResolver().updateForLiving(model,
                        new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.AMETHYST_SHARD),ItemDisplayContext.FIXED,client.player);
            return new Figure(entry.plinth(),model,entry.phantom());
        }).toList();
    }

    public static void memoryStones(Minecraft client, HallPayload.MemoryStones payload) {
        if (client.level == null || client.player == null) return;
        stoneLevel = client.level;
        stones = List.copyOf(payload.positions());
        stonesExpire = stoneLevel.getGameTime() + 32;
    }

    private static void tick(Minecraft client) {
        if (client.level == null || galleryLevel != client.level || client.level.getGameTime() > expires) {
            gallery = List.of();
            scaffolds = List.of();
        }
        if (client.level == null || client.level != stoneLevel || client.level.getGameTime() > stonesExpire) {
            stones = List.of();
            stoneLevel = null;
        } else if (client.player != null) {
            HallMemoryStoneRenderer.particles(stoneLevel, stones, client.player.position());
        }
        if (draft != null && !sameWorld(client)) draft = null;
    }

    public static boolean placementKey(Minecraft client, int action, KeyEvent event) {
        if (action == InputConstants.RELEASE || client.gui.screen() != null || !sameWorld(client)
                || !draft.data().mode().editing() || !ClientPlayNetworking.canSend(PlacementAction.ID)) return false;
        PlacementAction.Kind intent;
        if (exitKey.matches(event)) intent = PlacementAction.Kind.EXIT;
        else if (visibilityKey.matches(event)) intent = PlacementAction.Kind.TOGGLE_VISIBILITY;
        else if (cancelKey.matches(event)) intent = PlacementAction.Kind.CANCEL;
        else if (draft.data().mode() != PreviewMode.VISIBLE) return false;
        else if (confirmKey.matches(event)) intent = PlacementAction.Kind.CONFIRM;
        else if (!draft.data().attached() && rotateKey.matches(event)) intent = PlacementAction.Kind.ROTATE;
        else return false;
        if (action == InputConstants.PRESS) {
            if (intent == PlacementAction.Kind.CONFIRM)
                de.quest.client.network.UiNavigation.open(de.quest.network.UiNavigationPayload.Target.HALL_PLACEMENT_CONFIRM);
            else ClientPlayNetworking.send(new PlacementAction(intent));
        }
        return true;
    }

    private static boolean sameWorld(Minecraft client) {
        return draft != null && client.level == draft.level() && client.player != null;
    }

    private static void render(LevelRenderContext context) {
        var camera = context.levelState().cameraRenderState;
        if (camera == null || camera.pos == null) return;
        var client = Minecraft.getInstance();
        if (client.level != null && client.level == stoneLevel)
            HallMemoryStoneRenderer.render(context, stoneLevel, stones, camera.pos);
        if (sameWorld(client) && draft.data().mode() == PreviewMode.VISIBLE
                && draft.data().entrance().closerToCenterThan(camera.pos, RENDER_RANGE)
                && client.level.hasChunk(draft.data().entrance().getX() >> 4, draft.data().entrance().getZ() >> 4))
            renderDraft(context, draft, camera.pos);
        if (client.level != null && client.level == galleryLevel) {
            renderGallery(context, client.level, camera.pos);
            var active = scaffolds;
            if (!active.isEmpty()) HallConstructionPropRenderer.render(context, client.level, camera.pos, active);
        }
    }

    private static void renderDraft(LevelRenderContext context, Draft preview, Vec3 eye) {
        var conflict = preview.data().obstruction().orElse(null);
        boolean wire = outline;
        if (!wire) context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucentEmissive(WHITE),
                (pose, vertices) -> {
                    for (var face : preview.faces()) {
                        if (!face.pos().closerToCenterThan(eye, 44)) continue;
                        var dir = face.side();
                        var normal = new Vec3(dir.getStepX(), dir.getStepY(), dir.getStepZ());
                        var vertical = dir.getAxis().isVertical() ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
                        var at = Vec3.atCenterOf(face.pos()).subtract(eye);
                        boolean red = face.pos().equals(conflict);
                        submitQuad(pose, vertices, at.add(normal.scale(red ? .51 : .5)), normal, vertical, .5,
                                red ? 255 : 72, red ? 83 : 159, red ? 75 : 248, red ? 123 : 48);
                    }
                });
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.linesTranslucent(),
                (pose, vertices) -> {
                    var bounds = preview.bounds();
                    bounds(pose, vertices, Vec3.atLowerCornerOf(bounds.min()).subtract(eye),
                            Vec3.atLowerCornerOf(bounds.max()).add(1, 1, 1).subtract(eye),
                            conflict == null ? 78 : 245, conflict == null ? 171 : 96, conflict == null ? 250 : 73);
                    var entrance = Vec3.atLowerCornerOf(preview.data().entrance()).subtract(eye);
                    bounds(pose, vertices, entrance.add(.06, .04, .06), entrance.add(.94, 2.7, .94), 138, 220, 255);
                    var first = preview.chest().getFirst();
                    var last = preview.chest().getLast();
                    var chestMin = new Vec3(Math.min(first.getX(), last.getX()), first.getY(), Math.min(first.getZ(), last.getZ()));
                    var chestMax = new Vec3(Math.max(first.getX(), last.getX()), first.getY(), Math.max(first.getZ(), last.getZ()));
                    bounds(pose, vertices, chestMin.subtract(eye).add(.06, .04, .06),
                            chestMax.subtract(eye).add(.94, .96, .94), 138, 220, 255);
                    var approach = Vec3.atLowerCornerOf(preview.approach()).subtract(eye);
                    var tip = entrance.add(.5,.13,.5);
                    var start = approach.add(.5,.13,.5);
                    var direction = tip.subtract(start).normalize();
                    var shoulder = tip.subtract(direction.scale(.45));
                    var wing = new Vec3(-direction.z,0,direction.x).scale(.28);
                    line(pose,vertices,start,tip,247,199,82);
                    line(pose,vertices,shoulder.add(wing),tip,247,199,82);
                    line(pose,vertices,shoulder.subtract(wing),tip,247,199,82);
                    if (conflict != null) {
                        var box = Vec3.atLowerCornerOf(conflict).subtract(eye);
                        bounds(pose, vertices, box.subtract(.015, .015, .015), box.add(1.015, 1.015, 1.015), 255, 75, 55);
                    }
                });
    }

    private static void bounds(com.mojang.blaze3d.vertex.PoseStack.Pose pose, com.mojang.blaze3d.vertex.VertexConsumer out,
                               Vec3 first, Vec3 end, int r, int g, int b) {
        var corners = new Vec3[8];
        for (int at = 0; at < 8; at++)
            corners[at] = new Vec3((at & 1) == 0 ? first.x : end.x, (at & 2) == 0 ? first.y : end.y, (at & 4) == 0 ? first.z : end.z);
        for (int from = 0; from < 8; from++) for (int axis : new int[]{1, 2, 4}) {
            if ((from & axis) != 0) continue;
            var other = from | axis;
            line(pose, out, corners[from], corners[other], r, g, b);
        }
    }

    private static void renderGallery(LevelRenderContext context, ClientLevel level, Vec3 eye) {
        for (var figure : gallery) {
            var pos = figure.at();
            if (!pos.closerToCenterThan(eye, 27) || !level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                    || !level.getBlockState(pos).is(ModBlocks.EXHIBIT_PLINTH)) continue;
            double time=level.getGameTime()+Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
            double offset=Math.floorMod(pos.asLong(),240);
            var center=Vec3.atBottomCenterOf(pos).add(0,1.34 + Math.sin((time+offset)*Math.TAU/67)*.09,0).subtract(eye);
            context.poseStack().pushPose();
            try {
                context.poseStack().translate(center.x,center.y,center.z);
                context.poseStack().mulPose(com.mojang.math.Axis.YP.rotationDegrees((float) (((time + offset) % 240) * 1.5)));
                context.poseStack().scale(.85f,.85f,.85f);
                int light=net.minecraft.util.LightCoordsUtil.getLightCoords(level,pos.above());
                if (figure.hologram()) HallHologram.render(context,figure.model(),light,(float)(131+10*Math.sin(time*.12)));
                else figure.model().submit(context.poseStack(),context.submitNodeCollector(),light,OverlayTexture.NO_OVERLAY,0);
            } finally { context.poseStack().popPose(); }
        }
    }

    private static void submitQuad(com.mojang.blaze3d.vertex.PoseStack.Pose pose, com.mojang.blaze3d.vertex.VertexConsumer vertices,
            Vec3 center, Vec3 normal, Vec3 up, double size, int r, int g, int b, int a) {
        var side = up.cross(normal).scale(size);
        var vertical = up.scale(size);
        var points = new Vec3[]{center.subtract(side).subtract(vertical), center.add(side).subtract(vertical),
                center.add(side).add(vertical), center.subtract(side).add(vertical)};
        for (int i = 0; i < points.length; i++) {
            var p = points[i];
            vertices.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(r, g, b, a)
                    .setUv(i == 0 || i == 3 ? 0 : 1, i < 2 ? 1 : 0).setLight(0x00F000F0).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
        }
    }

    private static void line(com.mojang.blaze3d.vertex.PoseStack.Pose pose, com.mojang.blaze3d.vertex.VertexConsumer out,
                             Vec3 from, Vec3 to, int r, int g, int b) {
        var normal = to.subtract(from).normalize();
        for (var point : new Vec3[] {from, to})
            out.addVertex(pose, (float) point.x, (float) point.y, (float) point.z).setColor(r, g, b, 213)
                    .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z).setLineWidth(2.5f);
    }

    private static void hint(GuiGraphics graphics) {
        var client = Minecraft.getInstance();
        if (!sameWorld(client) || !draft.data().mode().editing()
                || client.gui.screen() != null || client.gui.hud.isHidden()) return;
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        int limit = Math.min(274, Math.max(64, width / 2 - 10));
        boolean shown = draft.data().mode() == PreviewMode.VISIBLE;
        boolean inReach = draft.data().entrance().closerToCenterThan(client.player.position(), 9);
        var status = shown ? inReach ? draft.data().status() : label("placement.return")
                : label("placement.hidden");
        int color = !shown || !inReach ? 0xfff3dfaa
                : draft.data().obstruction().isPresent() ? 0xffffa596 : 0xffa9dfa0;
        var heading = label("placement.heading", label("wing." + draft.data().kind().id()));
        int boxHeight = 8 + 10 * (client.font.split(heading, limit).size() + client.font.split(status, limit).size());
        var tracker = QuestTrackerHud.activeBounds();
        var reserved = new ArrayList<HintRect>();
        if (tracker != null) reserved.add(new HintRect((int) tracker.x(),(int) tracker.y(),
                (int) Math.ceil(tracker.width()),(int) Math.ceil(tracker.height())));
        int chatRight = ChatComponent.getWidth(client.options.chatWidth().get()) + 14;
        int chatTop = Math.max(0,height-46-ChatComponent.getHeight(client.options.chatHeightUnfocused().get()));
        reserved.add(new HintRect(0,chatTop,chatRight,height-chatTop));
        var statusBox = findHint(width,height,limit+8,boxHeight,false,reserved);
        if (statusBox != null) {
            drawHint(graphics,client,heading,status,statusBox.x(),statusBox.y(),limit,color);
            reserved.add(statusBox);
        }
        var controls=new ArrayList<Shortcut>();
        controls.add(shortcut(client.options.keyUse,"reposition"));
        if (shown && !draft.data().attached()) controls.add(shortcut(rotateKey,"rotate"));
        if (shown && inReach && draft.data().obstruction().isEmpty()) controls.add(shortcut(confirmKey,"confirm"));
        controls.add(shortcut(visibilityKey,shown?"hide":"show"));
        controls.add(shortcut(exitKey,"leave"));
        controls.add(shortcut(cancelKey,"cancel"));
        int preferred=Math.min(210,width-chatRight-12);
        for (int panel : new int[]{preferred,Math.min(190,width/2+10),Math.min(145,width-18)}) {
            if (panel<95) continue;
            int keyWidth=Math.min(panel/2,Math.max(30,controls.stream().mapToInt(c -> client.font.width(c.key())).max().orElse(30)+8));
            var heights=controls.stream().map(c -> 4 + 9*Math.max(
                    client.font.split(c.key(),keyWidth-8).size(),client.font.split(c.action(),panel-keyWidth-14).size())).toList();
            int controlHeight=17+heights.stream().mapToInt(Integer::intValue).sum();
            var box=findHint(width,height,panel,controlHeight,true,reserved);
            if (box==null) continue;
            drawShortcuts(graphics,client,controls,heights,keyWidth,box);
            break;
        }
    }

    private record Shortcut(Component key,Component action) {}
    private static Shortcut shortcut(KeyMapping key,String description) {
        return new Shortcut(key.getTranslatedKeyMessage(),Component.literal(label("placement."+description,"").getString().strip()));
    }

    private static void drawShortcuts(GuiGraphics graphics,Minecraft client,List<Shortcut> controls,List<Integer> heights,
                                      int keyWidth,HintRect box) {
        int x=box.x(), y=box.y();
        ConstructionTheme.card(graphics,x,y,box.width(),box.height(),ConstructionTheme.State.NORMAL,false);
        graphics.drawString(client.font,label("placement.controls"),x+6,y+5,0xffffe3b0,false);
        y+=16;
        for (int i=0;i<controls.size();i++) {
            var row=controls.get(i);
            int h=heights.get(i);
            ConstructionTheme.card(graphics,x+5,y,keyWidth,h-1,ConstructionTheme.State.PRIMARY,false);
            int at=y+3;
            for (var line:client.font.split(row.key(),keyWidth-8)) {
                graphics.drawString(client.font,line,x+9,at,0xffffdfa6,false);
                at+=9;
            }
            at=y+3;
            for (var line:client.font.split(row.action(),box.width()-keyWidth-14)) {
                graphics.drawString(client.font,line,x+keyWidth+10,at,0xffffedc9,false);
                at+=9;
            }
            y+=h;
        }
    }

    record HintRect(int x,int y,int width,int height) {
        boolean intersects(HintRect other) {
            return x < other.x+other.width && x+width > other.x
                    && y < other.y+other.height && y+height > other.y;
        }
    }

    static HintRect findHint(int width,int height,int boxWidth,int boxHeight,boolean bottom,List<HintRect> reserved) {
        int lastRow=height-42-boxHeight;
        int right=width-6-boxWidth;
        var columns=new ArrayList<>(List.of(right,6));
        var rows=new ArrayList<>(bottom?List.of(lastRow,6):List.of(6,lastRow));
        for (var obstruction : reserved) {
            columns.add(obstruction.x()-boxWidth-4);
            columns.add(obstruction.x()+obstruction.width()+4);
            rows.add(obstruction.y()-boxHeight-4);
            rows.add(obstruction.y()+obstruction.height()+4);
        }
        for (int y : rows) for (int x : columns) {
            if (x<6 || x>right || y<6 || y>lastRow) continue;
            var box=new HintRect(x,y,boxWidth,boxHeight);
            if (reserved.stream().noneMatch(box::intersects)) return box;
        }
        return null;
    }

    private static void drawHint(GuiGraphics graphics,Minecraft client,Component heading,Component status,int x,int y,int limit,int color) {
        var main = client.font.split(heading,limit);
        var details = status.getString().isEmpty() ? List.<net.minecraft.util.FormattedCharSequence>of() : client.font.split(status,limit);
        int height=8+10*(main.size()+details.size());
        ConstructionTheme.card(graphics,x,y,limit+8,height,ConstructionTheme.State.NORMAL,false);
        graphics.fill(x+2,y+4,x+3,y+height-4,color);
        y+=4;
        for (var row : main) {
            graphics.drawString(client.font,row,x+5,y,0xffffedc9,true);
            y+=10;
        }
        for (var row : details) {
            graphics.drawString(client.font,row,x+5,y,color,true);
            y+=10;
        }
    }

    private static net.minecraft.network.chat.MutableComponent label(String key,Object... args) {
        return Component.translatable("quest.village-quest.hall."+key,args);
    }
}
