package de.quest.client.screen;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2fc;
import org.joml.Vector2f;

/** The atlas camera is rounded once, in board coordinates. */
record AtlasViewport(int x, int y, int width, int height, int drawX, int drawY) {
    static final int MAP_WIDTH = 780, MAP_HEIGHT = 390;

    static AtlasViewport at(int x, int y, int width, int height, double offsetX, double offsetY) {
        return new AtlasViewport(x, y, width, height, x + (int) Math.round(offsetX), y + (int) Math.round(offsetY));
    }

    int right() { return x + width; }
    int bottom() { return y + height; }
    int markerX(float u) { return drawX + Math.round(u * MAP_WIDTH); }
    int markerY(float v) { return drawY + Math.round(v * MAP_HEIGHT); }
    float u(int screenX) { return (screenX - drawX) / (float) MAP_WIDTH; }
    float v(int screenY) { return (screenY - drawY) / (float) MAP_HEIGHT; }

    ScreenRectangle clip(int left, int top, int right, int bottom) {
        int x0 = Math.max(x, left), y0 = Math.max(y, top);
        int x1 = Math.min(right(), right), y1 = Math.min(bottom(), bottom);
        return new ScreenRectangle(x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0));
    }

    ScreenRectangle markerScissor(Matrix3x2fc pose) {
        var first = pose.transformPosition(x, y, new Vector2f());
        var last = pose.transformPosition(right(), bottom(), new Vector2f());
        // The native scissor floors both the origin and the size. Round each edge in screen space instead.
        int x0 = (int) Math.ceil(first.x), y0 = (int) Math.ceil(first.y);
        int x1 = (int) Math.floor(last.x), y1 = (int) Math.floor(last.y);
        return new ScreenRectangle(x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0));
    }
}
