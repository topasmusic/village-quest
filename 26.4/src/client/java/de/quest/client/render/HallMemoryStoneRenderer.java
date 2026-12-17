package de.quest.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.google.gson.JsonParser;
import de.quest.hall.HallFixtureBlock;
import de.quest.registry.ModBlocks;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

final class HallMemoryStoneRenderer {
    private static final Identifier CRYSTAL_TEXTURE = Identifier.parse("village-quest:textures/effect/memory_crystal.png");
    private static final Identifier VEINS_TEXTURE = Identifier.parse("village-quest:textures/effect/memory_crystal_veins.png");
    private static final Identifier CORE_TEXTURE = Identifier.parse("village-quest:textures/effect/memory_crystal_core.png");
    private static final int[] TINT, VEIN_ALPHA, CORE_ALPHA;
    private static final List<Face> CRYSTAL;
    private static final int[] SPARK_INTERVAL = {0, 60, 33, 17, 12};
    private static final DustParticleOptions[] SPARK = {
            null, new DustParticleOptions(0x479AB7, .68f), new DustParticleOptions(0x61BDCB, .76f),
            new DustParticleOptions(0x83DBE0, .88f), new DustParticleOptions(0xBDF9EB, 1.0f)
    };
    static {
        try (var source = HallMemoryStoneRenderer.class.getResourceAsStream("/assets/village-quest/geometry/memory_stone.json")) {
            if (source == null) throw new IllegalStateException("Missing Memory Stone geometry");
            var geometry = JsonParser.parseReader(new InputStreamReader(source, StandardCharsets.UTF_8)).getAsJsonObject();
            TINT = geometry.getAsJsonArray("tints").asList().stream().mapToInt(value -> Integer.decode(value.getAsString())).toArray();
            VEIN_ALPHA = geometry.getAsJsonArray("vein_alpha").asList().stream().mapToInt(value -> value.getAsInt()).toArray();
            CORE_ALPHA = geometry.getAsJsonArray("core_alpha").asList().stream().mapToInt(value -> value.getAsInt()).toArray();
            var facets = geometry.getAsJsonArray("facets").asList().stream().mapToDouble(value -> value.getAsDouble()).toArray();
            var crystal = new ArrayList<Face>();
            for (var entry : geometry.getAsJsonArray("shards")) {
                var shape = entry.getAsJsonObject();
                crystal.addAll(shard(shape.get("x").getAsDouble(), shape.get("z").getAsDouble(), shape.get("radius").getAsDouble(),
                        shape.get("foot").getAsDouble(), shape.get("lower").getAsDouble(), shape.get("upper").getAsDouble(),
                        shape.get("tip").getAsDouble(), shape.get("angle").getAsDouble(), facets));
            }
            CRYSTAL = List.copyOf(crystal);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    private record Face(List<Vec3> vertices, Vec3 normal, float shade) {}
    private record Stone(Vec3 center, int rank, int light) {}

    private HallMemoryStoneRenderer() {}

    static void render(LevelSubmitContext context, ClientLevel level, List<BlockPos> positions, Vec3 eye) {
        var visible = new ArrayList<Stone>();
        for (var pos : positions) {
            if (!pos.closerToCenterThan(eye, 33)) continue;
            int rank = rank(level, pos);
            if (rank >= 0) visible.add(new Stone(Vec3.atBottomCenterOf(pos).subtract(eye), rank, net.minecraft.util.LightCoordsUtil.getLightCoords(level,pos.above())));
        }
        if (visible.isEmpty()) return;
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityCutout(CRYSTAL_TEXTURE),
                (pose, out) -> visible.forEach(stone -> emit(pose, out, stone, 255, 0)));
        double phase = (level.getGameTime() % 96L) * (Math.TAU / 96);
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucentEmissive(VEINS_TEXTURE),
                (pose, out) -> visible.forEach(stone -> emit(pose, out, stone,
                        VEIN_ALPHA[stone.rank] + (int) (Math.sin(phase) * stone.rank * 3), 1)));
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucentEmissive(CORE_TEXTURE),
                (pose, out) -> visible.forEach(stone -> emit(pose, out, stone,CORE_ALPHA[stone.rank],2)));
    }

    static void particles(ClientLevel level, List<BlockPos> positions, Vec3 observer) {
        for (var pos : positions) {
            if (!pos.closerToCenterThan(observer, 23)) continue;
            int rank = rank(level, pos);
            if (rank <= 0 || Math.floorMod(level.getGameTime() + pos.asLong(), SPARK_INTERVAL[rank]) != 0) continue;
            var random = level.getRandom();
            int count = rank >= 3 ? rank - 1 : 1;
            for (int i = 0; i < count; i++) {
                double angle = random.nextDouble() * Math.TAU;
                double radius = .29 + random.nextDouble() * .16;
                level.addParticle(SPARK[rank], pos.getX() + .5 + Math.cos(angle) * radius,
                        pos.getY() + .95 + 2.46 * random.nextDouble(), pos.getZ() + .5 + Math.sin(angle) * radius,
                        0, .018 + .004 * rank, 0);
            }
            if (rank == 4 && Math.floorMod(level.getGameTime() + pos.asLong(), 40) == 0)
                level.addParticle(ParticleTypes.END_ROD, pos.getX() + .55, pos.getY() + 3.58, pos.getZ() + .44,
                        0, .025, 0);
        }
    }

    private static int rank(ClientLevel level, BlockPos pos) {
        if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return -1;
        var state = level.getBlockState(pos);
        if (!state.is(ModBlocks.MEMORY_STONE)) return -1;
        for (int dy = 1; dy <= HallFixtureBlock.CRYSTAL_CELLS; dy++)
            if (!level.isEmptyBlock(pos.above(dy))) return -1;
        return state.getValue(HallFixtureBlock.LIGHT);
    }

    private static List<Face> shard(double x, double z, double radius, double foot, double lowerY, double upperY,
                                    double tip, double angle, double[] facets) {
        var lower = new Vec3[6];
        var upper = new Vec3[6];
        for (int side = 0; side < 6; side++) {
            double a = angle - side * Math.TAU / 6;
            double dx = radius * Math.cos(a);
            double dz = radius * Math.sin(a);
            lower[side] = new Vec3(x + dx * .76, lowerY, z + dz * .76);
            upper[side] = new Vec3(x + dx, upperY, z + dz);
        }
        var top = new Vec3(x * 1.11 + .05, tip, z - .06);
        var bottom = new Vec3(x * .78, foot, z + .04);
        var faces = new ArrayList<Face>(18);
        for (int side = 0; side < 6; side++) {
            int next = (side + 1) % 6;
            float shade = (float) facets[side];
            faces.add(face(top, upper[side], upper[next], top, shade * 1.06f));
            faces.add(face(upper[side], lower[side], lower[next], upper[next], shade));
            faces.add(face(lower[side], bottom, lower[next], lower[next], shade * .75f));
        }
        return faces;
    }

    private static Face face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, float shade) {
        return new Face(List.of(a, b, c, d), b.subtract(a).cross(c.subtract(a)).normalize(), shade);
    }

    private static void emit(PoseStack.Pose pose, VertexConsumer out, Stone stone, int alpha, int layer) {
        boolean emissive=layer>0;
        int color=emissive?0xe0fff9:TINT[stone.rank];
        if (alpha<=0) return;
        int light = emissive ? 0x00F000F0 : stone.light;
        for (var face : CRYSTAL) {
            float shade = Math.min(1.0f, face.shade * (emissive ? 1.1f : 1.0f));
            int r = (int) (((color >> 16) & 255) * shade);
            int g = (int) (((color >> 8) & 255) * shade);
            int b = (int) ((color & 255) * shade);
            var center = emissive ? stone.center.add(face.normal.scale(.006*layer)) : stone.center;
            for (int index=0;index<face.vertices.size();index++) {
                var local=face.vertices.get(index);
                float u=index==0 || index==3?.02f:.98f;
                float v=index<2?.98f:.02f;
                out.addVertex(pose, (float) (local.x + center.x), (float) (local.y + center.y), (float) (local.z + center.z))
                        .setColor(r, g, b, alpha)
                        .setUv(u,v).setLight(light).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setNormal(pose, (float) face.normal.x, (float) face.normal.y, (float) face.normal.z);
            }
        }
    }
}
