package de.quest.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.client.compat.GuiGraphics;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public abstract class CompatScreen extends Screen {
    private Screen navigationParent;
    private static final float MAX_PANEL_WIDTH_RATIO = 0.82f;
    private static final float MAX_PANEL_HEIGHT_RATIO = 0.86f;

    protected CompatScreen(Component title) {
        super(title);
    }

    @Override
    public boolean keyPressed(KeyEvent key) {
        if (!suppressInventoryKeyClose() && minecraft != null && minecraft.options.keyInventory.matches(key)) {
            onClose();
            return true;
        }
        return super.keyPressed(key);
    }

    /** Allows text-entry overlays to keep the inventory key available as normal input. */
    protected boolean suppressInventoryKeyClose() {
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float delta) {
        GuiGraphics graphics = new GuiGraphics(extractor);
        render(graphics, mouseX, mouseY, delta);
        graphics.renderDeferredTooltip(font, mouseX, mouseY);
        UiTestTour.render(graphics, font, width, height, mouseX, mouseY);
    }

    @Override public final boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT && UiTestTour.click(click.x(), click.y(), width, height)) return true;
        return handleMouseClicked(click, doubled);
    }
    protected boolean handleMouseClicked(MouseButtonEvent click, boolean doubled) {
        return super.mouseClicked(click, doubled);
    }
    @Override public void onClose() {
        if (UiTestTour.active()) { UiTestTour.closed(); return; }
        if (navigationParent != null) minecraft.gui.setScreen(navigationParent);
        else super.onClose();
    }

    public final Screen navigationParent() { return navigationParent; }
    public final void navigationParent(Screen parent) {
        for (var candidate = parent; candidate != null;
                candidate = candidate instanceof CompatScreen screen ? screen.navigationParent() : null) {
            if (candidate == this) return;
        }
        navigationParent = parent;
    }

    @Override public void removed() {
        de.quest.client.network.UiNavigation.left(this);
        super.removed();
    }

    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        super.extractRenderState(unwrap(context), mouseX, mouseY, delta);
    }

    protected void renderBackground(GuiGraphics context, int mouseX, int mouseY, float delta) {
        super.extractBackground(unwrap(context), mouseX, mouseY, delta);
    }

    /**
     * Keeps Village Quest's fixed-layout boards from becoming disproportionately large when
     * Minecraft raises its automatic GUI scale in fullscreen mode. The transform is centered,
     * so existing authored coordinates and textures remain pixel-consistent.
     */
    protected float beginResponsivePanel(GuiGraphics context, int panelWidth, int panelHeight) {
        float scale = responsivePanelScale(panelWidth, panelHeight);
        if (scale < 0.999f) {
            var matrices = context.pose();
            matrices.pushMatrix();
            matrices.translate(this.width / 2.0f, this.height / 2.0f);
            matrices.scale(scale, scale);
            matrices.translate(-this.width / 2.0f, -this.height / 2.0f);
        }
        return scale;
    }

    protected void endResponsivePanel(GuiGraphics context, float scale) {
        if (scale < 0.999f) {
            context.pose().popMatrix();
        }
    }

    protected int responsiveMouseX(double mouseX, int panelWidth, int panelHeight) {
        float scale = responsivePanelScale(panelWidth, panelHeight);
        return Math.round(this.width / 2.0f + ((float) mouseX - this.width / 2.0f) / scale);
    }

    protected int responsiveMouseY(double mouseY, int panelWidth, int panelHeight) {
        float scale = responsivePanelScale(panelWidth, panelHeight);
        return Math.round(this.height / 2.0f + ((float) mouseY - this.height / 2.0f) / scale);
    }

    protected double responsiveDrag(double delta, int panelWidth, int panelHeight) {
        return delta / responsivePanelScale(panelWidth, panelHeight);
    }

    private float responsivePanelScale(int panelWidth, int panelHeight) {
        float widthScale = this.width * MAX_PANEL_WIDTH_RATIO / Math.max(1, panelWidth);
        float heightScale = Math.max(40, this.height) * MAX_PANEL_HEIGHT_RATIO / Math.max(1, panelHeight);
        return Math.max(0.25f, Math.min(1.0f, Math.min(widthScale, heightScale))) * panelSizeFactor();
    }

    /** Compact size shared by every VQ window, pointer conversion, dragging and the UI tour. */
    protected float panelSizeFactor() { return 0.8736f * 1.10f; }

    private static GuiGraphicsExtractor unwrap(GuiGraphics context) {
        try {
            return (GuiGraphicsExtractor) context.getClass().getMethod("unwrap").invoke(context);
        } catch (ReflectiveOperationException ignored) {
        }

        try {
            return (GuiGraphicsExtractor) context.getClass().getMethod("extractor").invoke(context);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Village Quest could not unwrap GuiGraphics for screen rendering", exception);
        }
    }
}
