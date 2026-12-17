package de.quest.client.screen;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.config.VillageQuestClientConfig;
import de.quest.client.network.ClientQuestNetworking;
import de.quest.client.ui.JournalV3Visuals;
import de.quest.client.ui.KingdomUiAssets;
import de.quest.client.ui.VillageButton;
import de.quest.client.ui.VillageUiTheme;
import de.quest.config.ChatNotice;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public final class ChatNotificationsScreen extends CompatScreen {
    private final Screen parent;
    private static final int W = JournalScreen.WINDOW_WIDTH, H = JournalScreen.WINDOW_HEIGHT;
    private int left, top;
    private boolean error;

    public ChatNotificationsScreen(Screen parent) {
        super(label("title"));
        this.parent = parent;
    }

    @Override protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        int mask = VillageQuestClientConfig.get().chatNoticeMask(profile());
        for (var notice : ChatNotice.values()) {
            var status = Component.translatable("screen.village-quest.setup." + (notice.enabled(mask) ? "on" : "off"));
            addRenderableWidget(new VillageButton(left + 52, top + 43 + 24 * notice.ordinal(), W - 104,
                    21, label(notice.key()).copy().append("  ·  ").append(status), () -> toggle(notice)));
        }
        addRenderableWidget(new VillageButton(left + W - 123, top + H - 37, 71, 18,
                Component.translatable("gui.done"), this::onClose));
    }

    private java.util.UUID profile() { return minecraft.player==null?null:minecraft.player.getUUID(); }

    private void toggle(ChatNotice notice) {
        var config = VillageQuestClientConfig.get();
        error = !config.saveChatNotices(profile(),config.chatNoticeMask(profile()) ^ notice.bit());
        if (!error) ClientQuestNetworking.syncPreferences();
        rebuildWidgets();
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        VillageUiTheme.drawScreenShade(g, width, height);
        float scale = beginResponsivePanel(g, W, H);
        try {
            KingdomUiAssets.panel(g, left, top, W, H);
            JournalV3Visuals.centeredHeading(g, font, title.getString(), left + 15, top + 18,
                    W - 30, 1, 0xffffe0ac);
            if (error) g.drawString(font, Component.translatable("screen.village-quest.setup.local_error"),
                    left + 52, top + H - 33, 0xff9a372c, false);
            super.render(g, responsiveMouseX(mouseX,W,H), responsiveMouseY(mouseY,W,H), delta);
        } finally {
            endResponsivePanel(g, scale);
        }
    }

    @Override protected boolean handleMouseClicked(MouseButtonEvent click, boolean doubled) {
        return super.handleMouseClicked(new MouseButtonEvent(responsiveMouseX(click.x(),W,H),
                responsiveMouseY(click.y(),W,H),click.buttonInfo()), doubled);
    }

    private static Component label(String key) {
        return Component.translatable("screen.village-quest.setup.chat." + key);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
}
