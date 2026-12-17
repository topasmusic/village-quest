package de.quest.client.ui;

import de.quest.client.compat.GuiGraphics;
import de.quest.hall.HallPlan;
import java.awt.Color;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;

/** Axonometric elevation assembled in work order from the actual construction block shapes. */
public final class ConstructionPreview implements AutoCloseable {
    private static final int W = 760, H = 246;
    private static final Color BLUEPRINT_EDGE = new Color(96, 173, 199, 83);
    private static final Color SOLID_EDGE = new Color(12, 21, 29, 25);
    private static final AtomicLong NEXT_TEXTURE = new AtomicLong();
    private static final ThreadPoolExecutor RASTERIZER = new ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), task -> Thread.ofPlatform().daemon().name("Village Quest elevations").unstarted(task));
    static { RASTERIZER.allowCoreThreadTimeOut(true); }

    private record Request(int built, boolean thumbnail) {}
    private final Identifier textureId = Identifier.fromNamespaceAndPath("village-quest",
            "dynamic/construction_elevation/" + NEXT_TEXTURE.getAndIncrement());
    private final HallPlan plan;
    private FutureTask<BufferedImage> pending;
    private Request requested, uploaded;
    private DynamicTexture texture;
    private int textureWidth, textureHeight;
    private boolean closed;

    // Accessed only by the raster worker. Each preview has at most one queued or running request.
    private Elevation elevation;

    public ConstructionPreview(HallPlan plan) {
        this.plan = plan;
    }

    private static final class Elevation {
        private record Face(int index, int neighbor, double depth, Polygon shape, Color pigment, Color blueprint) {}
        private final List<Face> faces = new ArrayList<>();
        private final Rectangle drawingBounds;
        private final double scale, offsetX, offsetY;

        Elevation(HallPlan plan) {
            int w = plan.size().getX(), h = plan.size().getY(), d = plan.size().getZ();
            scale = Math.min((W - 34) / (w + .70 * d), (H - 18) / (.34 * w + .49 * d + h));
            offsetX = (W - (w + .70 * d) * scale) / 2;
            offsetY = (H - (.34 * w + .49 * d + h) * scale) / 2 + (h + .49 * d) * scale;
            var full = new HashMap<BlockPos, Integer>();
            var boxes = new ArrayList<List<AABB>>();
            var colors = new ArrayList<Integer>();
            for (var work : plan.work()) {
                var state = work.state(Rotation.NONE);
                var pos = work.pos();
                var shape = state.getShape(EmptyBlockGetter.INSTANCE, pos).toAabbs();
                boxes.add(shape);
                if (shape.size() == 1 && shape.getFirst().equals(FULL_BLOCK)) full.put(pos, boxes.size()-1);
                int rgb = state.getMapColor(EmptyBlockGetter.INSTANCE,pos).col;
                colors.add(rgb == 0 ? 0x889295 : rgb);
            }
            for (int i = 0; i < boxes.size(); i++) {
                var p = plan.work().get(i).pos();
                for (var local : boxes.get(i)) {
                    var b = local.move(p.getX(), p.getY(), p.getZ());
                    double x=b.minX, X=b.maxX, y=b.minY, Y=b.maxY, z=b.minZ, Z=b.maxZ;
                    double depth = .70*(x+X)/2 - (z+Z)/2 + .73*(y+Y)/2;
                    int rgb = colors.get(i);
                    add(i, local.minZ == 0 ? full.getOrDefault(p.north(),-1) : -1, depth, rgb, .95,
                            x,y,z, X,y,z, X,Y,z, x,Y,z);
                    add(i, local.maxX == 1 ? full.getOrDefault(p.east(),-1) : -1, depth, rgb, .76,
                            X,y,z, X,y,Z, X,Y,Z, X,Y,z);
                    add(i, local.maxY == 1 ? full.getOrDefault(p.above(),-1) : -1, depth, rgb, 1.21,
                            x,Y,z, X,Y,z, X,Y,Z, x,Y,Z);
                }
            }
            faces.sort(Comparator.comparingDouble(Face::depth));
            var bounds = new Rectangle();
            bounds.setBounds(0, 0, -1, -1);
            for (var face : faces) bounds.add(face.shape().getBounds());
            bounds.grow(6, 6);
            drawingBounds = faces.isEmpty() ? new Rectangle(0, 0, W, H) : bounds.intersection(new Rectangle(0, 0, W, H));
        }

        private static final AABB FULL_BLOCK = new AABB(0, 0, 0, 1, 1, 1);

        private void add(int index, int neighbor, double depth, int rgb, double shade, double... corners) {
            var shape = new Polygon();
            for (int j = 0; j < corners.length; j += 3) {
                double x=corners[j], y=corners[j+1], z=corners[j+2];
                shape.addPoint((int)Math.round(offsetX+scale*(x+.70*z)), (int)Math.round(offsetY+scale*(.34*x-.49*z-y)));
            }
            var blueprint = new Color(tone(34, shade), tone(84, shade), tone(112, shade), 36);
            shade *= .97 + .015 * (index % 5);
            faces.add(new Face(index, neighbor, depth, shape, new Color(tone(rgb>>16,shade),tone(rgb>>8,shade),tone(rgb,shade)), blueprint));
        }

        private static int tone(int channel, double factor) { return Math.min(255,(int)((channel & 255)*factor)); }

        BufferedImage raster(Request request) {
            double zoom = request.thumbnail ? Math.min(1.0, Math.min(156.0/drawingBounds.width, 72.0/drawingBounds.height)) : 1.0;
            var image = new BufferedImage((int)Math.ceil(drawingBounds.width * zoom),
                    (int)Math.ceil(drawingBounds.height * zoom), BufferedImage.TYPE_INT_ARGB);
            var pen = image.createGraphics();
            try {
                pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);
                pen.scale(zoom, zoom);
                pen.translate(-drawingBounds.x, -drawingBounds.y);
                for (int layer = 0; layer < 2; layer++) {
                    boolean solid = layer == 1;
                    for (var face : faces) {
                        if ((face.index < request.built) != solid) continue;
                        if (face.neighbor >= 0 && (!solid || face.neighbor < request.built)) continue;
                        pen.setColor(solid ? face.pigment : face.blueprint);
                        pen.fillPolygon(face.shape);
                        pen.setColor(solid ? SOLID_EDGE : BLUEPRINT_EDGE);
                        pen.drawPolygon(face.shape);
                    }
                }
            } finally { pen.dispose(); }
            return image;
        }
    }

    private void upload(BufferedImage image) {
        int width = image.getWidth(), height = image.getHeight();
        if (texture == null || textureWidth != width || textureHeight != height) {
            texture = new DynamicTexture(textureId::toString, width, height, false);
            Minecraft.getInstance().getTextureManager().register(textureId, texture);
            textureWidth = width;
            textureHeight = height;
        }
        var pixels = texture.getPixels();
        var data = ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
        for (int y = 0, i = 0; y < height; y++)
            for (int x = 0; x < width; x++, i++) pixels.setPixel(x, y, data[i]);
        texture.upload();
    }

    public boolean draw(GuiGraphics gui, int x, int y, int width, int height, int built) {
        if (closed || width <= 0 || height <= 0) return false;
        prepare(built, false);
        return drawReady(gui, x, y, width, height);
    }

    /** Upload a finished raster on the client thread and report whether the first result has settled. */
    public boolean prepare(int built, boolean thumbnail) {
        if (closed) return false;
        if (pending != null && pending.isDone()) {
            if (pending.state() == Future.State.SUCCESS) {
                var image = pending.resultNow();
                if (requested.thumbnail == thumbnail || texture == null) {
                    upload(image);
                    uploaded = requested;
                }
            } else if (pending.state() == Future.State.FAILED) {
                // A failed plan stays on the placeholder until a new snapshot or screen visit.
                com.mojang.logging.LogUtils.getLogger().warn("Could not draw construction plan {}", plan.kind(),
                        pending.exceptionNow());
                uploaded = requested;
            }
            pending = null;
        }
        preload(built, thumbnail);
        return uploaded != null;
    }

    /** Queue a raster before the preview is visible. Upload stays on the client thread. */
    public void preload(int built, boolean thumbnail) {
        if (closed || pending != null) return;
        built = Math.clamp(built, 0, plan.work().size());
        if (uploaded != null && uploaded.built == built && uploaded.thumbnail == thumbnail) return;
        var request = new Request(built, thumbnail);
        requested = request;
        pending = new FutureTask<>(() -> {
            if (elevation == null) elevation = new Elevation(plan);
            return elevation.raster(request);
        });
        RASTERIZER.execute(pending);
    }

    public boolean drawReady(GuiGraphics gui, int x, int y, int width, int height) {
        if (texture == null || width <= 0 || height <= 0) return false;
        float zoom = Math.min((float)width / textureWidth, (float)height / textureHeight);
        int drawWidth = Math.max(1, Math.round(textureWidth * zoom));
        int drawHeight = Math.max(1, Math.round(textureHeight * zoom));
        int left = x + (width - drawWidth) / 2, top = y + (height - drawHeight) / 2;
        gui.blitRegion(textureId, left, top, left + drawWidth, top + drawHeight, 0, 1, 0, 1);
        return true;
    }

    @Override public void close() {
        closed = true;
        if (pending != null) {
            RASTERIZER.remove(pending);
            pending.cancel(false);
            pending = null;
        }
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(textureId);
            texture = null;
        }
    }
}
