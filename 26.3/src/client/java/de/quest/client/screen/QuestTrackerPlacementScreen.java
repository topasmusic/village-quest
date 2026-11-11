package de.quest.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.client.compat.GuiGraphics;
import de.quest.client.config.VillageQuestClientConfig;
import de.quest.client.config.VillageQuestClientConfig.HudPosition;
import de.quest.client.config.VillageQuestClientConfig.TrackerPlacement;
import de.quest.client.hud.QuestTrackerHud;
import de.quest.client.hud.QuestTrackerHud.PanelBounds;
import de.quest.client.ui.VillageUiTheme;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Local HUD editor. Only Save applies the draft to the tracker configuration. */
public final class QuestTrackerPlacementScreen extends CompatScreen {
    private final JournalScreen journal;
    private HudPosition corner;
    private TrackerPlacement draft;
    private PanelBounds bounds;
    private double grabX;
    private double grabY;
    private boolean dragging;
    private boolean saveFailed;

    QuestTrackerPlacementScreen(JournalScreen journal) {
        super(Component.translatable("screen.village-quest.tracker.placement.title"));
        this.journal = journal;
        var config = VillageQuestClientConfig.get();
        corner = config.questTrackerPosition();
        draft = config.trackerPlacement();
    }

    @Override
    protected void init() {
        bounds = null;
        dragging = false;
        int buttonWidth = Math.min(100, (width - 24) / 3);
        int x = (width - 3 * buttonWidth - 8) / 2;
        int y = height - 28;
        addRenderableWidget(Button.builder(Component.translatable("screen.village-quest.tracker.placement.save"),
                button -> save()).bounds(x, y, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.village-quest.tracker.placement.reset"),
                button -> { corner = HudPosition.TOP_LEFT; draft = null; saveFailed = false; })
                .bounds(x + buttonWidth + 4, y, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> onClose())
                .bounds(x + 2 * (buttonWidth + 4), y, buttonWidth, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        bounds = QuestTrackerHud.renderPlacementPreview(graphics, corner, draft);
        Component hint = Component.translatable(saveFailed ? "command.village-quest.questtracker.position_failed"
                : "screen.village-quest.tracker.placement.hint");
        int hintWidth = Math.min(width - 12, font.width(hint) + 12);
        int left = (width - hintWidth) / 2;
        graphics.fill(left, height - 55, left + hintWidth, height - 31, 0xDE231C16);
        VillageUiTheme.drawWrappedScaled(graphics, font, hint.getString(), left + 6, height - 52,
                hintWidth - 12, VillageUiTheme.LIGHT_TEXT, 0.85f, 2);
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    protected boolean handleMouseClicked(MouseButtonEvent click, boolean doubled) {
        if (super.handleMouseClicked(click, doubled)) return true;
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT || bounds == null
                || !bounds.contains(click.x(), click.y())) return false;
        grabX = click.x() - bounds.x();
        grabY = click.y() - bounds.y();
        dragging = true;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dragX, double dragY) {
        if (!dragging || click.button() != InputConstants.MOUSE_BUTTON_LEFT || bounds == null) {
            return super.mouseDragged(click, dragX, dragY);
        }
        TrackerPlacement previous = draft != null ? draft : new TrackerPlacement(
                corner == HudPosition.TOP_RIGHT || corner == HudPosition.BOTTOM_RIGHT ? 1 : 0,
                corner == HudPosition.BOTTOM_LEFT || corner == HudPosition.BOTTOM_RIGHT ? 1 : 0);
        draft = bounds.placementAt(click.x() - grabX, click.y() - grabY, previous);
        saveFailed = false;
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (dragging && click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            dragging = false;
            return true;
        }
        return super.mouseReleased(click);
    }

    private void save() {
        if (VillageQuestClientConfig.get().saveTrackerPlacement(corner, draft)) {
            journal.onClose();
        } else {
            saveFailed = true;
        }
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(journal);
    }
}
