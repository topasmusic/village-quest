package de.quest.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Construction panels already shade the world behind their opaque slate surfaces. */
abstract class ConstructionScreen extends CompatScreen {
    private static final int PANEL_WIDTH = 422;
    private static final int PANEL_HEIGHT = 212;

    protected ConstructionScreen(Component title) {
        super(title);
    }

    static int panelWidth(int viewport) { return compactSize(viewport, 542, 332, PANEL_WIDTH); }
    static int panelHeight(int viewport) { return compactSize(viewport, 272, 184, PANEL_HEIGHT); }

    private static int compactSize(int viewport, int previousSize, int minimum, int maximum) {
        int available = Math.max(1, viewport - 12);
        return Math.min(available, Math.clamp(Math.round(Math.min(previousSize, available) * .78f), minimum, maximum));
    }

    @Override protected final void extractBlurredBackground(GuiGraphicsExtractor graphics) {
        // Avoid scheduling a full-frame blur for these in-world panels.
    }
}
