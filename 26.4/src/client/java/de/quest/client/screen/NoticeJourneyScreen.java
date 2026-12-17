package de.quest.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.client.ui.VillageUiTheme;
import de.quest.client.ui.QuestArtwork;
import de.quest.client.ui.JournalV3Visuals;
import de.quest.client.ui.KingdomUiAssets;
import de.quest.client.network.UiNavigation;
import de.quest.guildtown.GuildTownStory;
import de.quest.network.UiNavigationPayload.Target;
import de.quest.network.VillageNetworkPayloads;
import java.util.List;
import de.quest.client.compat.GuiGraphics;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The first-village and local-story page of the physical Notice Post. */
public final class NoticeJourneyScreen extends CompatScreen {
    private static final int WIDTH = NoticeJourneyLayout.WIDTH, HEIGHT = NoticeJourneyLayout.HEIGHT;
    private static final int INK = VillageUiTheme.INK, MUTED = VillageUiTheme.BODY, TEAL = VillageUiTheme.TEAL;
    private static final int RULES_X = 36, RULES_Y = 159, RULES_WIDTH = 220, RULES_HEIGHT = 17;
    private VillageNetworkPayloads.NoticeJourneyPayload data;
    private GuildNoticeBoardScreen requestsScreen;
    private String trustFeedback = "";
    private int descriptionScroll, descriptionScrollMax;
    private boolean rulesOpen;
    private Integer pressedAction;

    public NoticeJourneyScreen(VillageNetworkPayloads.NoticeJourneyPayload data) {
        super(Component.translatable("screen.village-quest.notice_journey.title"));
        this.data = data;
    }

    public void updateData(VillageNetworkPayloads.NoticeJourneyPayload data) {
        if (this.data.stage() != data.stage() || !this.data.title().equals(data.title())) {
            descriptionScroll = 0;
            rulesOpen = false;
        }
        this.data = data;
        trustFeedback = "";
        if (requestsScreen != null && data.requests() != null) requestsScreen.updateData(data.requests());
    }

    public boolean matches(int x, int y, int z) {
        return data.worldX() == x && data.worldY() == y && data.worldZ() == z;
    }

    public void updateRequests(VillageNetworkPayloads.NoticeBoardPayload requests) {
        data = new VillageNetworkPayloads.NoticeJourneyPayload(data.worldX(), data.worldY(), data.worldZ(),
                data.stage(), data.village(), data.title(), data.detail(), data.first(), data.firstTarget(),
                data.second(), data.secondTarget(), data.sharedTable(), data.delivery(), data.deliveryCount(),
                requests, data.preview());
    }

    public void showTrustFeedback(String reasonKey) {
        trustFeedback = reasonKey;
        descriptionScroll = 0;
    }

    // This page exchanges server packets; singleplayer cooldowns must keep advancing.
    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        VillageUiTheme.drawScreenShade(graphics, width, height);
        int uiX = responsiveMouseX(mouseX, WIDTH, HEIGHT);
        int uiY = responsiveMouseY(mouseY, WIDTH, HEIGHT);
        float scale = beginResponsivePanel(graphics, WIDTH, HEIGHT);
        try {
            int left = (width - WIDTH) / 2, top = (height - HEIGHT) / 2;
            VillageUiTheme.drawPanelShadow(graphics, left, top, WIDTH, HEIGHT);
            de.quest.client.ui.JournalV3Visuals.insetBoard(graphics, left, top, WIDTH, HEIGHT);
            VillageUiTheme.drawPaper(graphics, left + 28, top + 45, 504, 136);
            graphics.fill(left+31,top+48,left+529,top+178,0x193E7772);
            VillageUiTheme.drawTitle(graphics, font, title.getString(), "story", left + 150, top + 4, 260);
            var artwork = QuestArtwork.forComponent(data.title()).filter(QuestArtwork.Motif::hasIllustration);
            var story = visibleStory();
            if (trustFeedback.isBlank() && artwork.isPresent()) JournalV3Visuals.illustration(graphics,
                    artwork.get().largeTexture(), left + 36, top + 77, 220, story == null ? 83 : 77);
            else VillageUiTheme.drawIcon(graphics, VillageUiTheme.icon("story"), left + 119, top + 72, 48);
            JournalV3Visuals.centeredHeading(graphics,font,data.village().getString(),left+36,top + 57,220,1.2f,INK);
            VillageUiTheme.drawWrappedScaled(graphics,font,trustFeedback.isBlank() ? data.title().getString()
                    : Component.translatable("screen.village-quest.reputation.title").getString(),
                    left+272,top + 56,244,INK,1.2f,2);
            if (story != null) {
                boolean hover = within(uiX-left,uiY-top,RULES_X,RULES_Y,RULES_WIDTH,RULES_HEIGHT);
                VillageUiTheme.drawNavigationTab(graphics,font,left+RULES_X,top+RULES_Y,RULES_WIDTH,RULES_HEIGHT,
                        Component.translatable("screen.village-quest.notice_journey."+ (rulesOpen ? "show_summary" : "story_details")).getString(),
                        true,hover,rulesOpen);
            }
            String descriptionText = trustFeedback.isBlank() ? storyDescription(story) : Component.translatable(trustFeedback).getString();
            int visibleLines = story != null && !rulesOpen ? 4 : 7;
            List<String> description = VillageUiTheme.wrapScaledLines(font,descriptionText,242,.94f);
            descriptionScrollMax = Math.max(0, description.size() - visibleLines);
            descriptionScroll = Math.max(0, Math.min(descriptionScroll, descriptionScrollMax));
            int descriptionY = top + 88;
            for (int i = 0; i < Math.min(visibleLines, description.size() - descriptionScroll); i++) {
                VillageUiTheme.drawStringScaled(graphics, font, description.get(i + descriptionScroll),
                        left + 272, descriptionY + i * 11, INK, 0.94f);
            }
            VillageUiTheme.drawScrollBar(graphics, left + 522, descriptionY, visibleLines * 11,
                    visibleLines * 11, description.size() * 11, descriptionScroll * 11, descriptionScrollMax * 11);
            if (story != null && !rulesOpen) drawStoryConditions(graphics,left,top,story);
            if (trustFeedback.isBlank()) {
                if(data.stage()==VillageNetworkPayloads.NoticeJourneyPayload.REMEMBERED)
                    JournalV3Visuals.heading(graphics,font,Component.translatable("screen.village-quest.ui_review.completed").getString(),left+40,top + 196,480,1.05f,TEAL);
                else if(data.stage()==VillageNetworkPayloads.NoticeJourneyPayload.AWAY)
                    VillageUiTheme.drawWrappedScaled(graphics,font,Component.translatable("screen.village-quest.ui_review.return",data.village()).getString(),left+40,top + 196,480,INK,.95f,2);
                else drawProgress(graphics, left, top);
            }
            drawButtons(graphics, left, top, uiX, uiY);
            KingdomUiAssets.closeButton(graphics,left,top,WIDTH,HEIGHT,KingdomUiAssets.closeBounds(left,top,WIDTH,HEIGHT).contains(uiX,uiY));
            super.render(graphics, uiX, uiY, delta);
        } finally {
            endResponsivePanel(graphics, scale);
        }
    }

    private GuildTownStory visibleStory() {
        if (!trustFeedback.isBlank()) return null;
        return switch (data.stage()) {
            case VillageNetworkPayloads.NoticeJourneyPayload.AVAILABLE, VillageNetworkPayloads.NoticeJourneyPayload.ACTIVE,
                 VillageNetworkPayloads.NoticeJourneyPayload.CHOOSE, VillageNetworkPayloads.NoticeJourneyPayload.READY -> story();
            default -> null;
        };
    }

    private GuildTownStory story() {
        if (!(data.title().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents title)) return null;
        String prefix = "quest.village-quest.guild_town.story.";
        String key = title.getKey();
        return key.startsWith(prefix) && key.endsWith(".title")
                ? GuildTownStory.byKey(key.substring(prefix.length(),key.length()-6)) : null;
    }

    private String storyDescription(GuildTownStory story) {
        if (story == null) return data.detail().getString();
        if (rulesOpen) return story.instructionLines().getLast().getString();
        if (data.stage()==VillageNetworkPayloads.NoticeJourneyPayload.CHOOSE)
            return Component.translatable("screen.village-quest.notice_journey.choice_prompt").getString();
        return story.instructionLines().getFirst().getString();
    }

    private void drawStoryConditions(GuiGraphics graphics,int left,int top,GuildTownStory story) {
        int x=left+272, y=top+133;
        graphics.fill(x,y,x+242,y+1,0xFFC2A06A);
        VillageUiTheme.drawWrappedScaled(graphics,font,Component.translatable(story==GuildTownStory.LONG_DRIVE
                        ? "screen.village-quest.notice_journey.escort_area" : "screen.village-quest.notice_journey.story_area").getString(),
                x,y+4,242,MUTED,.8f,2);
        if (data.stage()==VillageNetworkPayloads.NoticeJourneyPayload.READY) return;
        if (!data.delivery().isEmpty()) {
            VillageUiTheme.drawScaledItem(graphics,data.delivery(),x,y+24,.75f);
            VillageUiTheme.drawWrappedScaled(graphics,font,Component.translatable(
                    "screen.village-quest.notice_journey.auto_bundle",data.deliveryCount(),data.delivery().getHoverName()).getString(),
                    x+17,y+24,225,INK,.82f,2);
        } else if (story==GuildTownStory.SHARED_TABLE) {
            VillageUiTheme.drawWrappedScaled(graphics,font,Component.translatable(
                    "screen.village-quest.notice_journey.reserve_share_hint").getString(),x,y+24,242,INK,.8f,2);
        }
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        int left = (width - WIDTH) / 2, top = (height - HEIGHT) / 2;
        if (descriptionScrollMax > 0 && within(responsiveMouseX(x, WIDTH, HEIGHT), responsiveMouseY(y, WIDTH, HEIGHT),
                left + 28, top + 45, 504, 136)) {
            descriptionScroll = Math.max(0, Math.min(descriptionScrollMax, descriptionScroll - (int) Math.signum(vertical)));
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override public boolean keyPressed(KeyEvent key) {
        if (descriptionScrollMax > 0) {
            int change = switch (key.key()) {
                case InputConstants.KEY_DOWN -> 1;
                case InputConstants.KEY_UP -> -1;
                case InputConstants.KEY_PAGEDOWN -> 7;
                case InputConstants.KEY_PAGEUP -> -7;
                case InputConstants.KEY_HOME -> -descriptionScrollMax;
                case InputConstants.KEY_END -> descriptionScrollMax;
                default -> 0;
            };
            if (change != 0) {
                descriptionScroll = Math.max(0, Math.min(descriptionScrollMax, descriptionScroll + change));
                return true;
            }
        }
        return super.keyPressed(key);
    }

    private void drawProgress(GuiGraphics graphics, int left, int top) {
        if (data.firstTarget() > 0 && data.stage() != VillageNetworkPayloads.NoticeJourneyPayload.READY
                && data.stage() != VillageNetworkPayloads.NoticeJourneyPayload.AFTERSTORY_READY) {
            String label = data.stage() == VillageNetworkPayloads.NoticeJourneyPayload.INTRO
                    ? Component.translatable("screen.village-quest.notice_journey.greetings").getString()
                    : data.stage() == VillageNetworkPayloads.NoticeJourneyPayload.RESETTLEMENT
                    || data.stage() == VillageNetworkPayloads.NoticeJourneyPayload.RECOVERING
                    ? Component.translatable("screen.village-quest.village_life.settlers").getString()
                    : data.stage() == VillageNetworkPayloads.NoticeJourneyPayload.AFTERSTORY_ACTIVE
                    ? Component.translatable("screen.village-quest.afterstory.supplies").getString()
                    : objectiveLabel(true);
            progress(graphics, left + 40, top + 193, label, data.first(), data.firstTarget(),objectiveIcon(true));
            if (data.secondTarget() > 0) {
                progress(graphics, left + 290, top + 193,
                        Component.translatable(data.stage() == VillageNetworkPayloads.NoticeJourneyPayload.RESETTLEMENT
                                || data.stage() == VillageNetworkPayloads.NoticeJourneyPayload.RECOVERING
                                ? "screen.village-quest.village_life.beds"
                                : objectiveKey(false)).getString(),
                        data.second(), data.secondTarget(),objectiveIcon(false));
            }
        }
        if ((data.stage() == VillageNetworkPayloads.NoticeJourneyPayload.READY
                || data.stage() == VillageNetworkPayloads.NoticeJourneyPayload.AFTERSTORY_READY)
                && !data.delivery().isEmpty()) {
            VillageUiTheme.drawCard(graphics,left+28,top + 189,504,34,false,true);
            graphics.renderItem(data.delivery(), left + 42, top + 197);
            VillageUiTheme.drawWrappedScaled(graphics,font,Component.translatable("screen.village-quest.notice_journey.bundle",
                    data.deliveryCount(),data.delivery().getHoverName()).getString(),left+68,top+198,452,INK,1f,2);
        }
    }

    private Item objectiveIcon(boolean first) {
        var story=story();
        if (story==null) return null;
        return switch(story) {
            case SHARED_TABLE -> first ? Items.WHEAT : Items.BREAD;
            case SPARKS_FOR_THE_ROAD -> first ? Items.IRON_INGOT : Items.RAIL;
            case LONG_DRIVE -> first ? Items.WHEAT : Items.LEAD;
            case LANTERNS_IN_BLOOM -> first ? Items.HONEY_BOTTLE : Items.LANTERN;
            case INK_BETWEEN_VILLAGES -> first ? Items.EMERALD : Items.INK_SAC;
        };
    }

    private String objectiveLabel(boolean first) { return Component.translatable(objectiveKey(first)).getString(); }
    private String objectiveKey(boolean first) {
        var story=story();
        if(story!=null) return "screen.village-quest.notice_journey.objective."+story.key()+"."+(first?"first":"second");
        return "screen.village-quest.notice_journey.objective_"+(first?"one":"two");
    }

    private void progress(GuiGraphics graphics, int x, int y, String label, int current, int target,Item icon) {
        boolean available=data.stage()==VillageNetworkPayloads.NoticeJourneyPayload.AVAILABLE;
        boolean complete=!available && current>=target;
        VillageUiTheme.drawCard(graphics,x-12,y-8,242,38,false,complete);
        String count=available?Component.translatable("screen.village-quest.ui_review.goal",target).getString()
                :(complete?"✓ ":"")+current+" / "+target;
        int countWidth=(int)Math.ceil(font.width(count)*.95f);
        if (icon==null) VillageUiTheme.drawIcon(graphics,VillageUiTheme.icon("story"),x,y-1,13);
        else VillageUiTheme.drawScaledItem(graphics,new ItemStack(icon),x,y-1,.85f);
        VillageUiTheme.drawWrappedScaled(graphics,font,label,x+19,y-2,189-countWidth,INK,.84f,2);
        VillageUiTheme.drawStringScaled(graphics,font,count,x+216-countWidth,y,complete?TEAL:INK,.95f);
        if(available)return;
        graphics.fill(x, y+20, x+216, y+26, 0xFF6A4B30);
        graphics.fill(x+2, y+22, x+214, y+24, 0xFFD7BC8A);
        graphics.fill(x+2, y+22, x+2+Math.round(212f*Math.min(target,current)/target), y+24, TEAL);
    }

    private void drawButtons(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        if(data.stage()==VillageNetworkPayloads.NoticeJourneyPayload.QUESTMASTER) {
            VillageUiTheme.drawPaper(graphics,left+28,top + 189,504,34);
            VillageUiTheme.drawPaper(graphics,left+28,top + 253,504,22);
        } else VillageUiTheme.drawPaper(graphics,left+28,top + 228,504,46);
        for (var button : NoticeJourneyLayout.buttons(data.stage(), data.requests() != null)) {
            if(button.action()==VillageNetworkPayloads.NoticeJourneyActionPayload.REFRESH
                    && within(mouseX,mouseY,left+button.x(),top+button.y(),button.width(),button.height()))
                graphics.setTooltipForNextFrame(font,Component.translatable("screen.village-quest.notice_journey.refresh_hint"),mouseX,mouseY);
            VillageUiTheme.drawButton(graphics, font, left + button.x(), top + button.y(),
                    button.width(), button.height(), Component.translatable(button.action()==NoticeJourneyLayout.REQUESTS
                            && data.requests()!=null && data.requests().intro()!=null ? "screen.village-quest.intro.tab" : button.key()).getString(),
                    actionEnabled(button), button.contains(mouseX - left, mouseY - top), java.util.Objects.equals(pressedAction,button.action()),
                    button.primary()?VillageUiTheme.ButtonTone.TEAL:VillageUiTheme.ButtonTone.PAPER);
            if (actionEnabled(button) && (button.action()==VillageNetworkPayloads.NoticeJourneyActionPayload.DELIVER
                    || button.action()==VillageNetworkPayloads.NoticeJourneyActionPayload.DELIVER_AFTERSTORY)
                    && de.quest.client.hud.QuestTrackerHud.pinnedTitleMatches(data.title()))
                de.quest.client.ui.QuestGuidance.frame(graphics,left+button.x(),top+button.y(),button.width(),button.height());
            if (button.contains(mouseX - left, mouseY - top)) {
                graphics.setTooltipForNextFrame(font, Component.translatable(button.key()), mouseX, mouseY);
            }
        }
    }

    @Override
    protected boolean handleMouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.handleMouseClicked(click, doubled);
        int left = (width - WIDTH) / 2, top = (height - HEIGHT) / 2;
        int x = responsiveMouseX(click.x(), WIDTH, HEIGHT) - left;
        int y = responsiveMouseY(click.y(), WIDTH, HEIGHT) - top;
        if (KingdomUiAssets.closeBounds(0,0,WIDTH,HEIGHT).contains(x,y)) { onClose(); return true; }
        if (visibleStory()!=null && within(x,y,RULES_X,RULES_Y,RULES_WIDTH,RULES_HEIGHT)) {
            rulesOpen=!rulesOpen;
            descriptionScroll=0;
            return true;
        }
        for (var button : NoticeJourneyLayout.buttons(data.stage(), data.requests() != null)) {
            if (!button.contains(x, y)) continue;
            if (!actionEnabled(button)) return true;
            if (button.primary()) pressedAction=button.action();
            if (button.action() != NoticeJourneyLayout.TRUST) trustFeedback = "";
            switch (button.action()) {
                case NoticeJourneyLayout.CLOSE -> onClose();
                case NoticeJourneyLayout.TRUST -> {
                    if (!data.preview()) UiNavigation.open(Target.BOARD_TRUST, position());
                }
                case NoticeJourneyLayout.REQUESTS -> {
                    if (data.requests() == null) return true;
                    if (requestsScreen == null) {
                        requestsScreen = new GuildNoticeBoardScreen(data.requests(), data);
                        requestsScreen.navigationParent(this);
                    }
                    UiTestTour.navigate(requestsScreen);
                }
                case NoticeJourneyLayout.QUESTMASTER -> {
                    if (!data.preview() && UiNavigation.open(Target.QUEST_MASTER)) {
                        onClose();
                    }
                }
                default -> {
                    if (data.preview()) return true;
                    if (button.action() == VillageNetworkPayloads.NoticeJourneyActionPayload.DISPATCH)
                        UiNavigation.open(Target.BOARD_DISPATCH, position());
                    else UiTestTour.send(new VillageNetworkPayloads.NoticeJourneyActionPayload(
                            data.worldX(), data.worldY(), data.worldZ(), button.action()));
                }
            }
            return true;
        }
        return super.handleMouseClicked(click, doubled);
    }

    private boolean actionEnabled(NoticeJourneyLayout.Button button) {
        return !data.preview() || button.action()==NoticeJourneyLayout.CLOSE || button.action()==NoticeJourneyLayout.REQUESTS;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button()==InputConstants.MOUSE_BUTTON_LEFT) pressedAction=null;
        return super.mouseReleased(event);
    }

    private net.minecraft.core.BlockPos position() {
        return new net.minecraft.core.BlockPos(data.worldX(), data.worldY(), data.worldZ());
    }

    private static boolean within(double x, double y, int left, int top, int width, int height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }
}
