package de.quest.client.render;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.VillageUiTheme;
import de.quest.ferry.FerryDiscovery;
import de.quest.network.RuneSightPayload;
import de.quest.network.RuneSightPayload.Lesson;
import de.quest.registry.ModItems;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class RuneSightRenderer {
    private static final String[] SYMBOLS = {"flood", "wave", "key", "eye", "water", "gate", "stairs", "treasure",
            "echo_warning","echo_stores","echo_evacuation","echo_oath"};
    private static final List<Identifier> TEXTURES = java.util.Arrays.stream(SYMBOLS).map(name ->
            Identifier.fromNamespaceAndPath("village-quest", "textures/effect/rune_" + name + ".png")).toList();
    private static RuneSightPayload received;
    private static ClientLevel source;
    private static long expires;
    private static ClientLevel lessonLevel;
    private static Lesson lesson;
    private static volatile Vec3 lessonCenter;
    private static volatile Display display = new Display(List.of(), 0);
    private record Display(List<RuneSightPayload.Mark> marks, long time) {}

    private RuneSightRenderer() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(RuneSightRenderer::refresh);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            received = null;
            source = null;
            display = new Display(List.of(), 0);
            lesson = null;
            lessonLevel = null;
            lessonCenter = null;
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(RuneSightRenderer::submit);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR,
                Identifier.fromNamespaceAndPath("village-quest", "rune_sight"),
                (extractor, delta) -> hud(new GuiGraphics(extractor)));
    }

    public static void receive(Minecraft client, RuneSightPayload view) {
        if (client.level == null || !view.dimension().equals(client.level.dimension().identifier())) return;
        source = client.level;
        received = view;
        expires = source.getGameTime() + 25;
        refresh(client);
    }

    public static void receiveLesson(Minecraft client, Lesson view) {
        if (client.level == null || !view.dimension().equals(client.level.dimension().identifier())) return;
        lessonLevel = client.level;
        lesson = view.visible() ? view : null;
        refresh(client);
    }

    private static void refreshLesson(Minecraft client) {
        if (lesson == null || client.level != lessonLevel) {
            lesson = null;
            lessonLevel = null;
            lessonCenter = null;
            return;
        }
        var stone = lesson.stone();
        var center = Vec3.atBottomCenterOf(stone).add(0, 1.65, 0);
        if (client.player == null || !client.player.isAlive() || client.player.isSpectator()
                || client.player.distanceToSqr(center) > Lesson.VIEW_DISTANCE * Lesson.VIEW_DISTANCE
                || !lessonLevel.hasChunk(stone.getX() >> 4, stone.getZ() >> 4)) {
            lessonCenter = null;
            return;
        }
        var ray = lessonLevel.clip(new ClipContext(client.player.getEyePosition(), center,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, client.player));
        lessonCenter = ray.getType() == HitResult.Type.MISS ? center : null;
    }

    private static boolean equipped(Minecraft client) {
        return client.player != null && client.player.isAlive() && !client.player.isSpectator()
                && client.player.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.RUNE_CIRCLET);
    }

    private static void refresh(Minecraft client) {
        refreshLesson(client);
        if (lessonCenter != null || received == null || client.level == null || client.level != source
                || client.level.getGameTime() >= expires || !equipped(client)) {
            display = new Display(List.of(), 0);
            return;
        }
        var marks = received.marks().stream().filter(mark -> {
            var pos = mark.point();
            if (!client.level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                    || !mark.trace() && client.level.getBlockState(pos).isAir()) return false;
            var surface = surface(mark);
            var view = surface.subtract(client.player.getEyePosition());
            if (view.lengthSqr()>14*14 || view.dot(normal(mark))>=0) return false;
            var ray = client.level.clip(new ClipContext(client.player.getEyePosition(), surface,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, client.player));
            return ray.getType() == HitResult.Type.MISS;
        }).toList();
        display = new Display(marks, client.level.getGameTime());
    }

    private static Vec3 normal(RuneSightPayload.Mark mark) {
        var face=mark.face();
        return new Vec3(face.getStepX(),face.getStepY(),face.getStepZ());
    }

    private static Vec3 surface(RuneSightPayload.Mark mark) {
        return Vec3.atCenterOf(mark.point()).add(normal(mark).scale(0.55));
    }

    private static void submit(LevelRenderContext context) {
        var view = display;
        var demo = lessonCenter;
        if (view.marks().isEmpty() && demo == null) return;
        var camera = context.levelState().cameraRenderState;
        if (camera == null || camera.pos == null) return;
        if (demo != null) {
            var center = demo.subtract(camera.pos);
            var normal = new Vec3(-center.x, 0, -center.z).normalize();
            if (normal.lengthSqr() > 0)
                submitRune(context, center, normal, new Vec3(0, 1, 0), 0.67, Lesson.WAVE_SYMBOL, 255);
        }
        for (var mark : view.marks()) {
            var face = mark.face();
            var normal = normal(mark);
            var centre = surface(mark).subtract(camera.pos);
            if (centre.dot(normal) >= -0.005) continue;
            var up = face.getAxis().isVertical() ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
            int alpha = 236 + (int) (14 * Math.sin((view.time() + Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false) + mark.symbol() * 8) * 0.13));
            submitRune(context, centre, normal, up, mark.symbol() >= 8 ? .29 : .33, mark.symbol(), mark.symbol() >= 8 ? alpha * 3 / 4 : alpha);
        }
    }

    private static void submitRune(LevelRenderContext context, Vec3 centre, Vec3 normal, Vec3 vertical,
                                   double radius, int symbol, int alpha) {
        var side = vertical.cross(normal).scale(radius);
        var up = vertical.scale(radius);
        var points = List.of(centre.subtract(side).subtract(up), centre.add(side).subtract(up),
                centre.add(side).add(up), centre.subtract(side).add(up));
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(),
                RenderTypes.entityTranslucentEmissive(TEXTURES.get(symbol)), (pose, vertices) -> {
                    for (int i = 0; i < points.size(); i++) {
                        var p = points.get(i);
                        vertices.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
                                .setColor(255, 255, 255, alpha)
                                .setUv(i == 0 || i == 3 ? 0 : 1, i < 2 ? 1 : 0)
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0)
                                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
                    }
                });
    }

    private static void hud(GuiGraphics graphics) {
        var client = Minecraft.getInstance();
        if (client.gui.screen() != null || client.gui.hud.isHidden()) return;
        if (client.player == null || !client.options.getCameraType().isFirstPerson()) return;
        var eye=client.player.getEyePosition();
        var look=client.player.getLookAngle();
        if (!equipped(client)) return;
        for (var mark:display.marks()) {
            var delta=surface(mark).subtract(eye);
            if (delta.dot(normal(mark))>=0 || delta.lengthSqr()>14*14 || delta.normalize().dot(look)<.97) continue;
            if (delta.lengthSqr()<=25) {
                String line = mark.trace() && mark.expedition()
                        ? net.minecraft.network.chat.Component.translatable("quest.village-quest.phase_b.read_trace").getString()
                        : FerryDiscovery.text(mark.trace()?"adventure.read_trace":"adventure.read_rune").getString();
                VillageUiTheme.drawStringScaled(graphics,client.font,line,
                        (graphics.guiWidth()-client.font.width(line))/2,graphics.guiHeight()/2+33,0xFFD2F1EF,1f);
            }
            return;
        }
    }


}
