package de.quest.client.screen;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.JournalV3Visuals;
import de.quest.client.ui.KingdomUiAssets;
import de.quest.client.ui.NpcPortraitView;
import de.quest.client.ui.VillageUiTheme;
import de.quest.network.StoryRewardOverviewPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.util.FormattedCharSequence;

public final class StoryRewardOverviewScreen extends CompatScreen {
    private static final int CONTENT_BOTTOM_INSET = 68;
    private final Screen parent;
    private final StoryRewardOverviewPayload overview;
    private final List<Line> rows = new ArrayList<>();
    private final List<RewardLine> rewardRows=new ArrayList<>();
    private int left, top, panelWidth, panelHeight, contentTop, maximumScroll, scroll;

    private record Line(FormattedCharSequence text, int y) {}
    private record RewardLine(StoryRewardOverviewPayload.RewardRow reward,int y) {}

    public StoryRewardOverviewScreen(Screen parent, StoryRewardOverviewPayload overview) {
        super(overview.title());
        this.parent = parent;
        this.overview = overview;
    }

    public Screen parent() { return parent; }

    @Override protected void init() {
        panelWidth = Math.min(316, width - 20);
        contentTop = hasSpeaker() ? 76 : 50;
        rows.clear();
        rewardRows.clear();
        int y = 0;
        for (var paragraph : overview.lines()) {
            for (var line : font.split(paragraph, Math.max(20, panelWidth - 76))) {
                rows.add(new Line(line, y));
                y += font.lineHeight + 3;
            }
            y += 6;
        }
        for (var reward:overview.rewards()) {
            rewardRows.add(new RewardLine(reward,y));
            y+=cardHeight(reward)+4;
        }
        int desiredHeight = contentTop + y + CONTENT_BOTTOM_INSET + 5;
        panelHeight = Math.min(Math.max(146, Math.min(290, desiredHeight)), height - 20);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        maximumScroll = Math.max(0, y - (panelHeight - CONTENT_BOTTOM_INSET - contentTop));
        scroll = Math.clamp(scroll, 0, maximumScroll);
        int buttonY = top + panelHeight - 61;
        if (overview.tradeMap()) {
            addRenderableWidget(new de.quest.client.ui.VillageButton(left + 32, buttonY, (panelWidth - 72) / 2, 18,
                    net.minecraft.network.chat.Component.translatable("quest.village-quest.reward.trade_map"), () -> {
                de.quest.client.network.UiNavigation.open(de.quest.network.UiNavigationPayload.Target.PLANNING_MAP);
            }));
        }
        int closeWidth = overview.tradeMap() ? (panelWidth - 72) / 2 : Math.min(112, panelWidth - 64);
        int closeX = overview.tradeMap() ? left + panelWidth - 32 - closeWidth : left + (panelWidth - closeWidth) / 2;
        addRenderableWidget(new de.quest.client.ui.VillageButton(closeX,buttonY,closeWidth,18,
                net.minecraft.network.chat.Component.translatable("quest.village-quest.reward.overview_close"), this::onClose));
    }

    private int cardHeight(StoryRewardOverviewPayload.RewardRow reward) {
        return Math.max(30,20+11*font.split(reward.status(),Math.max(20, panelWidth-104)).size());
    }

    private boolean hasSpeaker() {
        return !overview.speaker().getString().isBlank();
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float tick) {
        JournalV3Visuals.insetBoard(graphics, left, top, panelWidth, panelHeight);
        KingdomUiAssets.header(graphics, font, getTitle().getString(), left, top, panelWidth);
        if (hasSpeaker()) {
            NpcPortraitView.draw(graphics, overview.portrait(), left + 36, top + 44, 22);
            graphics.drawString(font, VillageUiTheme.ellipsize(font, overview.speaker().getString(), panelWidth - 100),
                    left + 64, top + 49, VillageUiTheme.INK, false);
        }
        graphics.enableScissor(left + 30, top + contentTop - 4, left + panelWidth - 30,
                top + panelHeight - CONTENT_BOTTOM_INSET);
        try {
            for (var row : rows) graphics.drawString(font, row.text(), left + 34, top + contentTop + row.y() - scroll,
                    VillageUiTheme.INK, false);
            for (var row:rewardRows) {
                var reward=row.reward();
                int y=top+contentTop+row.y()-scroll;
                graphics.fill(left+32,y-3,left+panelWidth-34,y+cardHeight(reward)-3,0xffb18c55);
                graphics.fill(left+33,y-2,left+panelWidth-35,y+cardHeight(reward)-4,0xffebd0a0);
                if (!reward.icon().isEmpty()) {
                    graphics.renderItem(reward.icon(),left+39,y+3);
                    if (mouseX>=left+39 && mouseX<left+57 && mouseY>=y+3 && mouseY<y+21
                            && mouseY>=top+contentTop && mouseY<top+panelHeight-CONTENT_BOTTOM_INSET)
                        graphics.setTooltipForNextFrame(font,getTooltipFromItem(minecraft,reward.icon()),mouseX,mouseY);
                }
                String name=reward.name().getString()+(reward.icon().isEmpty()?"":" × "+reward.icon().getCount());
                graphics.drawString(font,VillageUiTheme.ellipsize(font,name,Math.max(20, panelWidth-102)),left+61,y,
                        VillageUiTheme.INK,false);
                int lineY=y+12;
                for (var line:font.split(reward.status(),Math.max(20, panelWidth-104))) {
                    graphics.drawString(font,line,left+61,lineY,reward.delivered()?0xff365d35:0xff784d24,false);
                    lineY+=11;
                }
            }
        } finally {
            graphics.disableScissor();
        }
        if (maximumScroll > 0) {
            int track = panelHeight - CONTENT_BOTTOM_INSET - contentTop + 2;
            int thumb = Math.max(10, track * track / (track + maximumScroll));
            int y = top + contentTop - 3 + (track - thumb) * scroll / maximumScroll;
            graphics.fill(left + panelWidth - 34, y, left + panelWidth - 32, y + thumb, 0xFF3C7771);
        }
        super.render(graphics, mouseX, mouseY, tick);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        scroll = Math.clamp(scroll - (int) (vertical * 24), 0, maximumScroll);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent key) {
        if (key.key() == com.mojang.blaze3d.platform.InputConstants.KEY_PAGEDOWN
                || key.key() == com.mojang.blaze3d.platform.InputConstants.KEY_PAGEUP) {
            scroll = Math.clamp(scroll + (key.key() == com.mojang.blaze3d.platform.InputConstants.KEY_PAGEDOWN ? 70 : -70), 0, maximumScroll);
            return true;
        }
        return super.keyPressed(key);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }
}
