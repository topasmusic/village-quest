package de.quest.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.VillageQuest;
import de.quest.client.ui.VillageUiTheme;
import de.quest.client.ui.QuestArtwork;
import de.quest.client.ui.JournalV3Visuals;
import de.quest.network.Payloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import de.quest.client.compat.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class QuestMasterScreen extends CompatScreen {
    private static final Identifier BOARD_TEXTURE = Identifier.fromNamespaceAndPath(
            VillageQuest.MOD_ID, "textures/gui/journal_board.png");
    private static final int BOARD_TEXTURE_WIDTH = 416;
    private static final int BOARD_TEXTURE_HEIGHT = 234;

    public record CategoryView(String categoryId, Component label, int entryCount) {}

    public record EntryView(
            String entryId,
            String categoryId,
            Component title,
            Component subtitle,
            Component status,
            boolean partyShareable,
            Component partyStatus,
            List<Component> descriptionLines,
            List<Component> objectiveLines,
            List<Component> rewardLines,
            int primaryAction,
            Component primaryLabel,
            boolean primaryEnabled,
            int secondaryAction,
            Component secondaryLabel,
            boolean secondaryEnabled,
            boolean locked
    ) {}

    public record PartyMemberView(
            String playerId,
            Component name,
            boolean leader,
            boolean self
    ) {}

    public record PartyCandidateView(
            String playerId,
            Component name,
            Component status,
            boolean inviteable
    ) {}

    public record PartyView(
            boolean hasParty,
            boolean leader,
            Component summary,
            List<PartyMemberView> members,
            List<PartyCandidateView> candidates
    ) {}

    public record QuestMasterData(
            int entityId,
            Component questMasterName,
            List<CategoryView> categories,
            List<EntryView> entries,
            PartyView party,
            long storyCooldownUntil
    ) {}

    private record DetailLine(String text, int color, int indent, boolean spacer, boolean descriptionPreview,
                              de.quest.client.ui.QuestObjectiveRows.Row objective,net.minecraft.world.item.ItemStack reward) {
        DetailLine(String text,int color,int indent,boolean spacer,boolean preview) { this(text,color,indent,spacer,preview,null,null); }
        int height() { return spacer ? 3 : objective != null ? 20 : reward != null ? 17 : DETAIL_LINE_STEP; }
    }

    private record ButtonAction(int action, Component label, boolean enabled) {}

    private record ButtonSlot(ButtonAction action, int x, int width) {}
    private record PartyRow(String label, String status, String playerId, boolean inviteable, boolean heading) {}

    private static final int WINDOW_WIDTH = 560;
    private static final int WINDOW_HEIGHT = 315;

    private static final int TITLE_Y = 14;

    private static final int CATEGORY_SLOT_X = 26;
    private static final int CATEGORY_SLOT_Y = 44;
    private static final int CATEGORY_SLOT_WIDTH = 80;
    private static final int CATEGORY_SLOT_HEIGHT = 32;
    private static final int CATEGORY_SLOT_GAP = 4;

    private static final int CONTENT_HEADER_X = 117;
    private static final int CONTENT_HEADER_Y = 52;
    private static final int LIST_PANEL_X = 114;
    private static final int LIST_PANEL_Y = 66;
    private static final int LIST_PANEL_WIDTH = 172;
    private static final int LIST_PANEL_HEIGHT = 192;
    private static final int ENTRY_X = LIST_PANEL_X;
    private static final int ENTRY_Y = LIST_PANEL_Y;
    private static final int ENTRY_WIDTH = LIST_PANEL_WIDTH;
    private static final int ENTRY_HEIGHT = 51;
    private static final int ENTRY_GAP = 4;

    private static final int DETAIL_HEADER_X = 295;
    private static final int DETAIL_HEADER_Y = 62;
    private static final int DETAIL_HEADER_WIDTH = 235;
    // Two title lines plus the category/party label must fit above the body.
    private static final int DETAIL_HEADER_HEIGHT = 42;

    private static final int DETAIL_BODY_X = DETAIL_HEADER_X;
    private static final int DETAIL_BODY_Y = DETAIL_HEADER_Y + DETAIL_HEADER_HEIGHT;
    private static final int DETAIL_BODY_WIDTH = DETAIL_HEADER_WIDTH;
    private static final int DETAIL_BODY_HEIGHT = 198 - DETAIL_HEADER_HEIGHT;
    private static final int DETAIL_HEADER_HORIZONTAL_PADDING = 12;
    private static final int DETAIL_TEXT_LEFT = 12;
    private static final int DETAIL_TEXT_RIGHT = 15;
    private static final int DETAIL_TEXT_TOP = 5;
    private static final int DETAIL_TEXT_BOTTOM = 7;
    private static final float DETAIL_TEXT_SCALE = 0.94f;
    private static final int DETAIL_LINE_STEP = 10;
    private static final int DESCRIPTION_POPUP_WIDTH = 196;
    private static final int DESCRIPTION_POPUP_PADDING = 6;
    private static final int DESCRIPTION_POPUP_OFFSET = 12;
    private static final int DESCRIPTION_POPUP_MARGIN = 8;

    private static final int BUTTON_Y = 264;
    private static final int BUTTON_HEIGHT = 18;
    private static final int PARTY_BUTTON_WIDTH = 48;
    private static final int PARTY_BUTTON_HEIGHT = 15;
    private static final int PARTY_BUTTON_X = DETAIL_HEADER_X + DETAIL_HEADER_WIDTH - PARTY_BUTTON_WIDTH - 6;
    private static final int PARTY_BUTTON_Y = 44;
    private static final int PARTY_DRAWER_X = DETAIL_HEADER_X;
    private static final int PARTY_DRAWER_Y = DETAIL_HEADER_Y;
    private static final int PARTY_DRAWER_WIDTH = DETAIL_HEADER_WIDTH;
    private static final int PARTY_DRAWER_HEIGHT = DETAIL_HEADER_HEIGHT + DETAIL_BODY_HEIGHT;
    private static final int PARTY_ROW_HEIGHT = 18;
    private static final int PARTY_VISIBLE_CANDIDATES = 6;

    private static final int TITLE = 0xFF2B170E;
    private static final int BODY = 0xFF5C4030;
    private static final int MUTED = 0xFF8A715E;
    private static final int SECTION_HEADER = 0xFF8F5A2F;
    private static final int SLOT_FILL = 0xFFE5C785;
    private static final int SLOT_HOVER = 0xFFFFF0CF;
    private static final int SLOT_LOCKED = 0xFFE5D7BF;
    private static final int ENTRY_BG = 0xFFF2DEB6;
    private static final int ENTRY_HOVER = 0xFFF8EAC8;
    private static final int ENTRY_SELECTED = 0xFFDCC58A;
    private static final int ENTRY_SELECTED_HOVER = 0xFFF0DDAA;
    private static final int ENTRY_LOCKED = 0xFFE5D7BF;
    private static final int FRAME_DARK = 0xFF5A321E;
    private static final int FRAME_LIGHT = 0xFFB88943;
    private static final int STATUS_TEXT = 0xFFF8EFD8;
    private static final int STATUS_AVAILABLE = 0xFF8D5A1C;
    private static final int STATUS_ACTIVE = 0xFF285C36;
    private static final int STATUS_READY = 0xFF936617;
    private static final int STATUS_DONE = 0xFF3E5C67;
    private static final int STATUS_LOCKED = 0xFF6D6256;
    private static final int BUTTON_ENABLED_OVERLAY = 0x22000000;
    private static final int BUTTON_HOVER_OVERLAY = 0x33000000;
    private static final int BUTTON_DISABLED_OVERLAY = 0x55000000;
    private static final int BUTTON_TEXT = 0xFFF9ECD4;
    private static final int BUTTON_DISABLED_TEXT = 0xFFD2BEA4;
    private static final int PARTY_BUTTON_FILL = 0xFF5C2F1C;
    private static final int PARTY_BUTTON_HOVER_FILL = 0xFF7A4126;
    private static final int PARTY_BUTTON_ACTIVE_FILL = 0xFF236B68;
    private static final int PARTY_BUTTON_ACTIVE_HOVER_FILL = 0xFF2E8580;
    private static final int PARTY_BUTTON_TEXT = 0xFFF6E9D1;
    private static final int PARTY_DRAWER_FILL = 0xFFF5E7C9;
    private static final int PARTY_SECTION = 0xFF7D4A22;
    private static final int PARTY_MUTED = 0xFF7F6A57;
    private static final int SCROLL_TRACK = 0x33A77A42;
    private static final int SCROLL_THUMB = 0xAA7C4A27;
    private static final String CATEGORY_DAILY = "daily";
    private static final String CATEGORY_WEEKLY = "weekly";
    private static final String CATEGORY_STORY = "story";
    private static final String ENTRY_DAILY_MAIN = "daily_main";
    private static final String ENTRY_WEEKLY = "weekly_main";
    private static final String ENTRY_STORY_COOLDOWN = "story_cooldown";

    private QuestMasterData data;
    private String selectedCategoryId = "";
    private String selectedEntryId = "";
    private boolean closeNotified = false;
    private int entryListScrollOffset = 0;
    private int entryListScrollMax = 0;
    private int detailScrollOffset = 0;
    private int detailScrollMax = 0;
    private boolean partyDrawerOpen = false;
    private int partyCandidateScrollIndex = 0;
    private Component hoveredEntryTooltip;
    private List<Component> hoveredDescriptionLines = List.of();

    public QuestMasterScreen(QuestMasterData data) {
        super(Component.translatable("screen.village-quest.questmaster.title"));
        this.data = data;
    }

    void selectTourCategory(String category) {
        selectedCategoryId = category;
        ensureSelection();
    }

    public void updateData(QuestMasterData data) {
        String previousCategory = this.selectedCategoryId;
        String previousEntry = this.selectedEntryId;
        this.data = data;
        this.selectedCategoryId = previousCategory;
        this.selectedEntryId = previousEntry;
        ensureSelection();
        updateEntryListScrollBounds(getVisibleEntries().size());
        // Routine server refreshes must not pull a manually scrolled list back
        // to its selected card. Reveal only a replacement selection.
        if (!previousCategory.equals(this.selectedCategoryId) || !previousEntry.equals(this.selectedEntryId)) {
            ensureSelectedEntryVisible();
        }
        clampDetailScroll();
        clampPartyDrawerState();
    }

    @Override
    protected void init() {
        ensureSelection();
        clampEntryListScroll();
        ensureSelectedEntryVisible();
        clampPartyDrawerState();
        this.closeNotified = false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        notifyClosed();
        super.onClose();
    }

    @Override
    public boolean keyPressed(KeyEvent key) {
        if (this.minecraft != null && this.minecraft.options.keyInventory.matches(key)) {
            this.onClose();
            return true;
        }
        if (detailScrollMax > 0 && !this.partyDrawerOpen) {
            int change = switch (key.key()) {
                case InputConstants.KEY_DOWN -> 12;
                case InputConstants.KEY_UP -> -12;
                case InputConstants.KEY_PAGEDOWN -> 120;
                case InputConstants.KEY_PAGEUP -> -120;
                case InputConstants.KEY_HOME -> -detailScrollMax;
                case InputConstants.KEY_END -> detailScrollMax;
                default -> 0;
            };
            if (change != 0) {
                detailScrollOffset = Math.max(0, Math.min(detailScrollMax, detailScrollOffset + change));
                return true;
            }
        }
        return super.keyPressed(key);
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        this.hoveredEntryTooltip = null;
        this.hoveredDescriptionLines = List.of();

        VillageUiTheme.drawScreenShade(context, this.width, this.height);
        int uiMouseX = responsiveMouseX(mouseX, WINDOW_WIDTH, WINDOW_HEIGHT);
        int uiMouseY = responsiveMouseY(mouseY, WINDOW_WIDTH, WINDOW_HEIGHT);
        float panelScale = beginResponsivePanel(context, WINDOW_WIDTH, WINDOW_HEIGHT);
        try {
            int left = (this.width - WINDOW_WIDTH) / 2;
            int top = (this.height - WINDOW_HEIGHT) / 2;
            VillageUiTheme.drawPanelShadow(context, left, top, WINDOW_WIDTH, WINDOW_HEIGHT);
            drawBoard(context, left, top);
            drawHeader(context, left, top);
            VillageUiTheme.drawButton(context, font, left + 444, top + 8, 72, 18,
                    Component.translatable("screen.village-quest.reputation.title").getString(), true,
                    isWithin(uiMouseX, uiMouseY, left + 444, top + 8, 72, 18), false);
            drawSidebar(context, left, top, uiMouseX, uiMouseY);
            drawEntryList(context, left, top, uiMouseX, uiMouseY);
            drawDetailPanel(context, left, top, uiMouseX, uiMouseY);
            drawPartyDrawer(context, left, top, uiMouseX, uiMouseY);
            drawFooter(context, left, top, uiMouseX, uiMouseY);

            super.render(context, uiMouseX, uiMouseY, delta);
            if (this.hoveredEntryTooltip != null) {
                context.setTooltipForNextFrame(this.font, this.hoveredEntryTooltip, uiMouseX, uiMouseY);
            }
        } finally {
            endResponsivePanel(context, panelScale);
        }
    }

    @Override
    protected boolean handleMouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.handleMouseClicked(click, doubled);
        }

        int left = (this.width - WINDOW_WIDTH) / 2;
        int top = (this.height - WINDOW_HEIGHT) / 2;
        int mouseX = responsiveMouseX(click.x(), WINDOW_WIDTH, WINDOW_HEIGHT);
        int mouseY = responsiveMouseY(click.y(), WINDOW_WIDTH, WINDOW_HEIGHT);
        if(isWithin(mouseX,mouseY,left+WINDOW_WIDTH-25,top+3,20,20)){onClose();return true;}

        if (isWithin(mouseX, mouseY, left + 444, top + 8, 72, 18)) {
            if (UiTestTour.active()) UiTestTour.send(new de.quest.network.ReputationPayloads.OpenPayload(
                    1, net.minecraft.core.BlockPos.ZERO, data.entityId()));
            else de.quest.client.network.UiNavigation.open(de.quest.network.UiNavigationPayload.Target.QUESTMASTER_TRUST, data.entityId());
            return true;
        }
        List<CategoryView> categories = data.categories();
        for (int i = 0; i < categories.size(); i++) {
            CategoryView category = categories.get(i);
            if (!categoryHasEntries(category.categoryId())) {
                continue;
            }
            int x = left + CATEGORY_SLOT_X;
            int y = top + CATEGORY_SLOT_Y + (i * (CATEGORY_SLOT_HEIGHT + CATEGORY_SLOT_GAP));
            if (isWithin(mouseX, mouseY, x, y, CATEGORY_SLOT_WIDTH, CATEGORY_SLOT_HEIGHT)) {
                this.selectedCategoryId = category.categoryId();
                this.selectedEntryId = "";
                ensureSelection();
                this.entryListScrollOffset = 0;
                this.detailScrollOffset = 0;
                clampPartyDrawerState();
                playClick();
                return true;
            }
        }

        List<EntryView> entries = getVisibleEntries();
        int entryViewportY = top + ENTRY_Y;
        int entryViewportHeight = entryViewportHeight();
        for (int i = 0; i < entries.size(); i++) {
            int x = left + ENTRY_X;
            int y = entryViewportY + (i * (ENTRY_HEIGHT + ENTRY_GAP)) - this.entryListScrollOffset;
            if ((y + ENTRY_HEIGHT) < entryViewportY || y > entryViewportY + entryViewportHeight) {
                continue;
            }
            if (isWithin(mouseX, mouseY, x, y, ENTRY_WIDTH, ENTRY_HEIGHT)
                    && isWithin(mouseX, mouseY, left + ENTRY_X, entryViewportY, ENTRY_WIDTH, entryViewportHeight)) {
                this.selectedEntryId = entries.get(i).entryId();
                this.detailScrollOffset = 0;
                ensureSelectedEntryVisible();
                clampPartyDrawerState();
                playClick();
                return true;
            }
        }

        EntryView selected = getSelectedEntry();
        if (selected != null) {
            if (isPartyDrawerAvailable(selected)
                    && isWithin(mouseX, mouseY, left + PARTY_BUTTON_X, top + PARTY_BUTTON_Y, PARTY_BUTTON_WIDTH, PARTY_BUTTON_HEIGHT)) {
                this.partyDrawerOpen = !this.partyDrawerOpen;
                clampPartyDrawerState();
                playClick();
                return true;
            }
            if (this.partyDrawerOpen && handlePartyDrawerClick(selected, mouseX, mouseY, left, top)) {
                playClick();
                return true;
            }
            for (ButtonSlot slot : buttonSlots(selected)) {
                if (isWithin(mouseX, mouseY, left + slot.x(), top + BUTTON_Y, slot.width(), BUTTON_HEIGHT)) {
                    if (slot.action().enabled()) {
                        UiTestTour.send(new Payloads.QuestMasterActionPayload(
                                data.entityId(),
                                slot.action().action(),
                                selected.entryId()
                        ));
                        playClick();
                    }
                    return true;
                }
            }
        }

        return super.handleMouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int left = (this.width - WINDOW_WIDTH) / 2;
        int top = (this.height - WINDOW_HEIGHT) / 2;
        int uiMouseX = responsiveMouseX(mouseX, WINDOW_WIDTH, WINDOW_HEIGHT);
        int uiMouseY = responsiveMouseY(mouseY, WINDOW_WIDTH, WINDOW_HEIGHT);
        if (this.entryListScrollMax > 0 && isWithin(uiMouseX, uiMouseY, left + ENTRY_X, top + ENTRY_Y, ENTRY_WIDTH, entryViewportHeight())) {
            int step = this.font.lineHeight * 2;
            this.entryListScrollOffset -= (int) Math.signum(verticalAmount) * step;
            clampEntryListScroll();
            return true;
        }
        if (this.detailScrollMax > 0 && !this.partyDrawerOpen && isWithin(uiMouseX, uiMouseY, left + DETAIL_BODY_X, top + DETAIL_BODY_Y, DETAIL_BODY_WIDTH, DETAIL_BODY_HEIGHT)) {
            int step = this.font.lineHeight * 2;
            this.detailScrollOffset -= (int) Math.signum(verticalAmount) * step;
            clampDetailScroll();
            return true;
        }
        if (this.partyDrawerOpen
                && isWithin(uiMouseX, uiMouseY, left + PARTY_DRAWER_X, top + PARTY_DRAWER_Y, PARTY_DRAWER_WIDTH, PARTY_DRAWER_HEIGHT)) {
            this.partyCandidateScrollIndex -= (int) Math.signum(verticalAmount);
            clampPartyDrawerState();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private void drawBoard(GuiGraphics context, int left, int top) {
        context.fill(left+12,top+22,left+WINDOW_WIDTH-12,top+WINDOW_HEIGHT-14,VillageUiTheme.WOOD);
        JournalV3Visuals.paper(context,left+112,top+38,420,244);
        VillageUiTheme.drawFrame(context,left,top,WINDOW_WIDTH,WINDOW_HEIGHT);
        JournalV3Visuals.ornaments(context,left,top,WINDOW_WIDTH,WINDOW_HEIGHT);
    }

    private void drawHeader(GuiGraphics context, int left, int top) {
        JournalV3Visuals.title(context,font,title.getString(),left+150,top+3,260,"scroll");
        VillageUiTheme.drawButton(context,font,left+WINDOW_WIDTH-25,top+3,20,20,"×",true,false,false);

        CategoryView selected = selectedCategory();
        if (selected != null) {
            String categoryLabel = ellipsize(selected.label().getString(), LIST_PANEL_WIDTH - 24);
            JournalV3Visuals.heading(context,font,categoryLabel,left+CONTENT_HEADER_X,top+CONTENT_HEADER_Y,LIST_PANEL_WIDTH-24,1.15f,TITLE);
            String count = Integer.toString(selected.entryCount());
            int countX = left + CONTENT_HEADER_X + Math.round(this.font.width(categoryLabel)*1.15f) + 6;
            context.drawString(this.font, count, countX, top + CONTENT_HEADER_Y, MUTED, false);
        }
        String masterName = ellipsize(data.questMasterName().getString(), 180);
        VillageUiTheme.drawStringScaled(context, this.font, masterName,
                left + DETAIL_HEADER_X + 3, top + CONTENT_HEADER_Y + 1, BODY, 0.78f);
    }

    private void drawSidebar(GuiGraphics context, int left, int top, int mouseX, int mouseY) {
        List<CategoryView> categories = data.categories();
        for (int i = 0; i < categories.size(); i++) {
            CategoryView category = categories.get(i);
            int x = left + CATEGORY_SLOT_X;
            int y = top + CATEGORY_SLOT_Y + (i * (CATEGORY_SLOT_HEIGHT + CATEGORY_SLOT_GAP));
            boolean hovered = isWithin(mouseX, mouseY, x, y, CATEGORY_SLOT_WIDTH, CATEGORY_SLOT_HEIGHT);
            boolean selected = category.categoryId().equals(selectedCategoryId);
            boolean locked = !categoryHasEntries(category.categoryId());
            drawCategorySlot(context, x, y, category, hovered, selected, locked, mouseX, mouseY);
        }
    }

    private void drawCategorySlot(GuiGraphics context, int x, int y, CategoryView category, boolean hovered, boolean selected, boolean locked, int mouseX, int mouseY) {
        int visibleCount = locked ? 0 : category.entryCount();
        VillageUiTheme.drawTab(context, x, y, CATEGORY_SLOT_WIDTH, CATEGORY_SLOT_HEIGHT,
                selected && !locked, hovered && !locked);
        VillageUiTheme.drawIcon(context, VillageUiTheme.icon(categoryIcon(category.categoryId())),
                x+5,y+5,22);
        VillageUiTheme.drawWrappedScaled(context,font,category.label().getString(),x+32,y+8,CATEGORY_SLOT_WIDTH-39,STATUS_TEXT,.78f,2);
        if (locked) {
            context.fill(x + 4, y + 4, x + CATEGORY_SLOT_WIDTH - 4,
                    y + CATEGORY_SLOT_HEIGHT - 4, 0x669A8B76);
        }
        if (visibleCount > 0) {
            String count = Integer.toString(visibleCount);
            int badgeX = x + CATEGORY_SLOT_WIDTH - this.font.width(count) - 8;
            context.fill(badgeX - 2, y + 4, x + CATEGORY_SLOT_WIDTH - 4, y + 14, 0xCC5A321E);
            context.drawString(this.font, count, badgeX, y + 5, STATUS_TEXT, false);
        }
        if (hovered) {
            Component tooltip = Component.literal(category.label().getString() + " (" + visibleCount + ")");
            context.setTooltipForNextFrame(this.font, tooltip, mouseX, mouseY);
        }
    }

    private void drawEntryList(GuiGraphics context, int left, int top, int mouseX, int mouseY) {
        List<EntryView> entries = getVisibleEntries();
        updateEntryListScrollBounds(entries.size());
        if (entries.isEmpty()) {
            String empty = Component.translatable("screen.village-quest.questmaster.empty").getString();
            int x = left + LIST_PANEL_X + (LIST_PANEL_WIDTH - this.font.width(empty)) / 2;
            context.drawString(this.font, empty, x, top + LIST_PANEL_Y + (LIST_PANEL_HEIGHT / 2), MUTED, false);
            return;
        }

        int viewportX = left + ENTRY_X;
        int viewportY = top + ENTRY_Y;
        int viewportHeight = entryViewportHeight();
        context.enableScissor(viewportX, viewportY, viewportX + ENTRY_WIDTH, viewportY + viewportHeight);
        for (int i = 0; i < entries.size(); i++) {
            EntryView entry = entries.get(i);
            int x = viewportX;
            int y = viewportY + (i * (ENTRY_HEIGHT + ENTRY_GAP)) - this.entryListScrollOffset;
            if ((y + ENTRY_HEIGHT) < viewportY || y > viewportY + viewportHeight) {
                continue;
            }
            boolean hovered = isWithin(mouseX, mouseY, x, y, ENTRY_WIDTH, ENTRY_HEIGHT);
            boolean selected = entry.entryId().equals(selectedEntryId);
            drawEntryCard(context, x, y, entry, hovered, selected);
        }
        context.disableScissor();
        drawEntryListScrollIndicator(context, left, top, viewportHeight, entries.size());
    }

    private void drawEntryCard(GuiGraphics context, int x, int y, EntryView entry, boolean hovered, boolean selected) {
        JournalV3Visuals.paper(context,x,y,ENTRY_WIDTH,ENTRY_HEIGHT);
        if(selected || hovered)context.fill(x+2,y+2,x+ENTRY_WIDTH-2,y+ENTRY_HEIGHT-2,selected?0x44365E59:0x12FFFFFF);
        if(selected)context.fill(x+2,y+2,x+ENTRY_WIDTH-2,y+4,0xFFF3CB75);
        context.fill(x+2,y+2,x+4,y+ENTRY_HEIGHT-2,selected?VillageUiTheme.TEAL:categoryAccent(entry.categoryId()));
        var art=QuestArtwork.forQuest(entry.entryId(),entry.title()).filter(QuestArtwork.Motif::hasIllustration);
        art.ifPresent(m->JournalV3Visuals.thumbnail(context,m.smallTexture(),x+7,y+11,64,24));
        var replacement = archiveItem(entry.entryId());
        if (replacement != null) VillageUiTheme.drawScaledItem(context,new net.minecraft.world.item.ItemStack(replacement),x+26,y+12,1.5f);
        else if (art.isEmpty()) JournalV3Visuals.sprite(context,"scroll",x+22,y+13,24,24);
        int textX=x+77,textWidth=ENTRY_WIDTH-87;
        VillageUiTheme.drawWrappedScaled(context,font,entry.title().getString(),textX,y+7,textWidth,TITLE,1.05f,2);
        VillageUiTheme.drawWrappedScaled(context,font,entry.status().getString(),textX,y+33,textWidth,pickStatusColor(entry),.75f,2);
        if(hovered)this.hoveredEntryTooltip=entry.title();
        if(entry.locked())context.fill(x+3,y+3,x+ENTRY_WIDTH-3,y+ENTRY_HEIGHT-3,0x339A8B76);
    }

    private void drawDetailPanel(GuiGraphics context, int left, int top, int mouseX, int mouseY) {
        EntryView entry = getSelectedEntry();
        if (entry == null) {
            String empty = Component.translatable("screen.village-quest.questmaster.empty").getString();
            int textX = left + DETAIL_BODY_X + 6;
            int textY = top + DETAIL_BODY_Y + 6;
            drawWrappedLines(context, empty, textX, textY, DETAIL_BODY_WIDTH - 12, BODY, 5);
            return;
        }

        JournalV3Visuals.paper(context,left+DETAIL_HEADER_X,top+DETAIL_HEADER_Y,DETAIL_HEADER_WIDTH,DETAIL_HEADER_HEIGHT+DETAIL_BODY_HEIGHT);
        context.fill(left + DETAIL_HEADER_X + 6, top + DETAIL_HEADER_Y + 6,
                left + DETAIL_HEADER_X + 8, top + DETAIL_HEADER_Y + DETAIL_HEADER_HEIGHT + DETAIL_BODY_HEIGHT - 6,
                VillageUiTheme.TEAL);
        drawDetailHeader(context, left + DETAIL_HEADER_X, top + DETAIL_HEADER_Y, entry);
        drawDetailBody(context, left + DETAIL_BODY_X, top + DETAIL_BODY_Y, entry, mouseX, mouseY);
        if (isPartyDrawerAvailable(entry)) {
            drawPartyToggleButton(
                    context,
                    left + PARTY_BUTTON_X,
                    top + PARTY_BUTTON_Y,
                    PARTY_BUTTON_WIDTH,
                    PARTY_BUTTON_HEIGHT,
                    Component.translatable("screen.village-quest.questmaster.party.button"),
                    this.partyDrawerOpen,
                    isWithin(mouseX, mouseY, left + PARTY_BUTTON_X, top + PARTY_BUTTON_Y, PARTY_BUTTON_WIDTH, PARTY_BUTTON_HEIGHT)
            );
        }
        drawTemplateButtons(context, left, top, mouseX, mouseY, entry);
    }

    private void drawFooter(GuiGraphics context, int left, int top, int mouseX, int mouseY) {
        String timerText = footerTimerText();
        if (timerText == null || timerText.isBlank()) {
            return;
        }

        // Match the action row: two wrapped lines must end inside the parchment at y282.
        VillageUiTheme.drawWrappedScaled(context, font, timerText, left + CONTENT_HEADER_X,
                top + BUTTON_Y, LIST_PANEL_WIDTH - 4, MUTED, .68f, 2);
        if (isWithin(mouseX, mouseY, left + LIST_PANEL_X, top + BUTTON_Y - 3, LIST_PANEL_WIDTH, 21))
            context.setTooltipForNextFrame(font,Component.literal(timerText),mouseX,mouseY);
    }

    private void drawDetailHeader(GuiGraphics context, int x, int y, EntryView entry) {
        int contentWidth = DETAIL_HEADER_WIDTH - (DETAIL_HEADER_HORIZONTAL_PADDING * 2);
        int badgeWidth=Math.min(contentWidth/2,16+(int)Math.ceil(font.width(entry.status().getString())*.76f));
        float titleScale = 1.08f;
        int titleLines = VillageUiTheme.drawWrappedScaled(context,font,entry.title().getString(),
                x+DETAIL_HEADER_HORIZONTAL_PADDING,y+7,contentWidth-badgeWidth-7,TITLE,titleScale,2);
        int titleStep = Math.max(7, Math.round((font.lineHeight + 2) * titleScale));
        int subtitleY = y + 7 + Math.max(0, titleLines - 1) * titleStep
                + (int) Math.ceil(font.lineHeight * titleScale) + 4;

        String subtitle = entry.subtitle().getString();
        if (hasVisibleLabel(entry.partyStatus())) {
            subtitle = subtitle.isBlank()
                    ? entry.partyStatus().getString()
                    : subtitle + " / " + entry.partyStatus().getString();
        }
        VillageUiTheme.drawStringScaled(context, this.font,
                compactScaled(subtitle, contentWidth, 0.78f),
                x + DETAIL_HEADER_HORIZONTAL_PADDING, subtitleY, BODY, 0.78f);
        drawStatusTag(context, entry, x+DETAIL_HEADER_WIDTH-DETAIL_HEADER_HORIZONTAL_PADDING-badgeWidth,
                y+10,badgeWidth);
    }

    private void drawDetailBody(GuiGraphics context, int x, int y, EntryView entry, int mouseX, int mouseY) {
        int textX = x + DETAIL_TEXT_LEFT;
        int textY = y + DETAIL_TEXT_TOP;
        int textWidth = DETAIL_BODY_WIDTH - DETAIL_TEXT_LEFT - DETAIL_TEXT_RIGHT;
        int viewportHeight = DETAIL_BODY_HEIGHT - DETAIL_TEXT_TOP - DETAIL_TEXT_BOTTOM;
        int clipTop = textY;
        int clipBottom = textY + viewportHeight;
        List<DetailLine> lines = buildDetailLines(entry,
                Math.max(1, (int) Math.floor(textWidth / DETAIL_TEXT_SCALE)));
        var artwork = QuestArtwork.forOffer(entry.entryId(), entry.title(), entry.subtitle()).filter(QuestArtwork.Motif::hasIllustration);
        int illustrationHeight = artwork.isPresent() ? Math.min(38,Math.round(textWidth*72f/192f))+5 : 0;
        int contentHeight = measureDetailHeight(lines) + illustrationHeight;
        this.detailScrollMax = Math.max(0, contentHeight - viewportHeight);
        clampDetailScroll();

        context.enableScissor(x + DETAIL_TEXT_LEFT - 2, clipTop,
                x + DETAIL_BODY_WIDTH - DETAIL_TEXT_RIGHT + 2, clipBottom);
        try {
        int cursorY = textY - this.detailScrollOffset;
        boolean illustrationDrawn=false;
        for (DetailLine line : lines) {
            if (!illustrationDrawn && artwork.isPresent() && line.descriptionPreview()) {
                JournalV3Visuals.illustration(context,artwork.orElseThrow().largeTexture(),textX,cursorY,
                        textWidth,illustrationHeight-5);
                cursorY+=illustrationHeight;
                illustrationDrawn=true;
            }
            if (line.spacer()) {
                cursorY += 3;
                continue;
            }
            if (line.objective() != null) {
                var row=line.objective();
                // Scissor clips partially visible rows, preserving continuous scroll geometry.
                VillageUiTheme.drawScaledItem(context,new net.minecraft.world.item.ItemStack(row.item()),textX+2,cursorY+1,.75f);
                String count=row.current()+" / "+row.target();
                int countWidth=Math.round(font.width(count)*.8f);
                int labelWidth=Math.max(8,textWidth-23-countWidth-7);
                JournalV3Visuals.heading(context,font,row.label().getString(),textX+19,cursorY+2,labelWidth,.82f,
                        row.target()>0 && row.current()>=row.target()?0xFF306C42:BODY);
                VillageUiTheme.drawStringScaled(context,font,count,textX+textWidth-countWidth-2,cursorY+2,
                        row.target()>0 && row.current()>=row.target()?0xFF306C42:BODY,.8f);
                int barWidth=textWidth-23;
                context.fill(textX+19,cursorY+13,textX+19+barWidth,cursorY+17,0xFFB89E70);
                context.fill(textX+19,cursorY+13,textX+19+row.filledPixels(barWidth),cursorY+17,VillageUiTheme.TEAL);
            } else if (line.reward()!=null) {
                VillageUiTheme.drawScaledItem(context,line.reward(),textX+2,cursorY+1,.8f);
                VillageUiTheme.drawStringScaled(context,font,line.text(),textX+line.indent(),cursorY+3,line.color(),DETAIL_TEXT_SCALE);
                if (mouseX>=textX && mouseX<textX+textWidth && mouseY>=cursorY && mouseY<cursorY+line.height()
                        && mouseY>=clipTop && mouseY<clipBottom)
                    context.setTooltipForNextFrame(font,getTooltipFromItem(minecraft,line.reward()),mouseX,mouseY);
            } else if (cursorY + DETAIL_LINE_STEP > clipTop && cursorY < clipBottom) {
                if(line.indent()==0) JournalV3Visuals.heading(context,font,line.text(),textX,cursorY,textWidth,DETAIL_TEXT_SCALE,line.color());
                else VillageUiTheme.drawStringScaled(context, this.font, line.text(),
                        textX + line.indent(), cursorY, line.color(), DETAIL_TEXT_SCALE);
            }
            cursorY += line.height();
        }
        if (!illustrationDrawn && artwork.isPresent()) JournalV3Visuals.illustration(
                context,artwork.orElseThrow().largeTexture(),textX,cursorY,textWidth,illustrationHeight-5);
        } finally {
            context.disableScissor();
        }
        drawScrollIndicator(context, x, y, viewportHeight, contentHeight);
    }

    private List<DetailLine> buildDetailLines(EntryView entry, int maxWidth) {
        List<DetailLine> lines = new ArrayList<>();
        if (entry.locked()) {
            List<Component> requirements = entry.objectiveLines().isEmpty()
                    ? entry.descriptionLines()
                    : entry.objectiveLines();
            if (requirements.size()>1 && requirementIcon(requirements.getFirst().getString()).isEmpty()
                    && requirements.stream().anyMatch(row -> !requirementIcon(row.getString()).isEmpty())) {
                addStyledDetailSection(lines, Component.translatable("screen.village-quest.journal.home.next"),
                        List.of(requirements.getFirst()), maxWidth);
                requirements=requirements.subList(1,requirements.size());
            }
            addStyledDetailSection(lines,
                    Component.translatable("screen.village-quest.questmaster.unlock_requirements"),
                    requirements,
                    maxWidth);
            if (!entry.objectiveLines().isEmpty()) {
                addDetailSection(lines, Component.translatable("screen.village-quest.questmaster.description"), entry.descriptionLines(), maxWidth, BODY, true);
            }
        } else {
            addDetailSection(lines, Component.translatable("screen.village-quest.questmaster.objectives"), entry.objectiveLines(), maxWidth, BODY, false);
            addDetailSection(lines, Component.translatable("screen.village-quest.questmaster.rewards"), entry.rewardLines(), maxWidth, SECTION_HEADER, false);
            addDetailSection(lines, Component.translatable("screen.village-quest.questmaster.description"), entry.descriptionLines(), maxWidth, BODY, true);
        }
        if (entry.locked()) addDetailSection(lines, Component.translatable("screen.village-quest.questmaster.rewards"), entry.rewardLines(), maxWidth, SECTION_HEADER, false);
        return lines;
    }

    private void addStyledDetailSection(List<DetailLine> lines, Component heading, List<Component> content, int maxWidth) {
        if (content == null || content.isEmpty()) {
            return;
        }
        if (!lines.isEmpty()) {
            lines.add(new DetailLine("", BODY, 0, true, false));
        }
        lines.add(new DetailLine(heading.getString(), TITLE, 0, false, false));
        for (Component component : content) {
            for (String paragraph : component.getString().split("\\R")) {
                String icon=requirementIcon(paragraph);
                int color=icon.equals("✓ ") ? 0xFF306C42 : component.getStyle().getColor() == null
                        ? BODY : 0xFF000000 | component.getStyle().getColor().getValue();
                boolean first=true;
                for (String wrapped : wrapText(paragraph.substring(icon.length()), maxWidth - 13)) {
                    lines.add(new DetailLine((first ? icon : "")+wrapped, color, first || icon.isEmpty()?3:12, false, false));
                    first=false;
                }
                if (icon.isEmpty() && content.size()>1) lines.add(new DetailLine("", BODY, 0, true, false));
            }
        }
    }

    private static String requirementIcon(String row) {
        if (row.startsWith("✓ ")) return "✓ ";
        if (row.startsWith("○ ")) return "○ ";
        return "";
    }

    private void addDetailSection(List<DetailLine> lines, Component heading, List<Component> content, int maxWidth, int bodyColor, boolean descriptionPreview) {
        if (content == null || content.isEmpty()) {
            return;
        }
        if (!lines.isEmpty()) {
            lines.add(new DetailLine("", BODY, 0, true, false));
        }
        lines.add(new DetailLine(heading.getString(), TITLE, 0, false, descriptionPreview));
        boolean firstParagraph=true;
        for (Component component : content) {
            if(descriptionPreview && !firstParagraph) lines.add(new DetailLine("",bodyColor,0,true,true));
            firstParagraph=false;
            var objectives=de.quest.client.ui.QuestObjectiveRows.rows(component);
            if(!objectives.isEmpty()) {
                for(var row:objectives) lines.add(new DetailLine("",bodyColor,5,false,false,row,null));
                continue;
            }
            if (component.getStyle().getHoverEvent() instanceof net.minecraft.network.chat.HoverEvent.ShowItem item) {
                var wrap=wrapText(component.getString(),maxWidth-26);
                if (!wrap.isEmpty()) {
                    lines.add(new DetailLine(wrap.getFirst(),bodyColor,19,false,descriptionPreview,null,item.item().create()));
                    for (String continuation:wrap.subList(1,wrap.size()))
                        lines.add(new DetailLine(continuation,bodyColor,19,false,descriptionPreview));
                }
                continue;
            }
            if(component.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                    && t.getKey().equals("screen.village-quest.questmaster.reward.currency")
                    && component.getSiblings().isEmpty() && t.getArgs().length==1) {
                Object amount=t.getArgs()[0];
                component=amount instanceof Component c ? c : Component.literal(String.valueOf(amount));
                // Currency is one styled sentence, not a list of objective components.
                for(String wrapped:collectWrappedLines(List.of(component),maxWidth-5,Integer.MAX_VALUE))
                    lines.add(new DetailLine(wrapped,bodyColor,5,false,descriptionPreview));
                continue;
            }
            for (Component row : de.quest.client.ui.QuestObjectiveRows.separate(component)) {
                String value=row.getString();
                if(value.isBlank()) {
                    if(value.contains("\n\n")) lines.add(new DetailLine("",bodyColor,0,true,descriptionPreview));
                    continue;
                }
                boolean subheading=de.quest.quest.QuestRuleText.heading(row);
                for (String wrapped : collectWrappedLines(List.of(row), maxWidth - 5, Integer.MAX_VALUE))
                    lines.add(wrapped.isEmpty()?new DetailLine("",bodyColor,0,true,descriptionPreview):new DetailLine(wrapped,
                            subheading?TITLE:de.quest.quest.QuestObjectiveProgress.complete(row)?0xFF306C42:bodyColor,subheading?2:5,false,descriptionPreview));
            }
        }
    }

    private int measureDetailHeight(List<DetailLine> lines) {
        int height = 0;
        for (DetailLine line : lines) {
            height += line.height();
        }
        return height;
    }

    private void drawScrollIndicator(GuiGraphics context, int x, int y, int viewportHeight, int contentHeight) {
        if (contentHeight <= viewportHeight) {
            return;
        }
        int trackX = x + DETAIL_BODY_WIDTH - 9;
        int trackY = y + DETAIL_TEXT_TOP;
        int trackHeight = DETAIL_BODY_HEIGHT - DETAIL_TEXT_TOP - DETAIL_TEXT_BOTTOM;
        VillageUiTheme.drawScrollBar(context, trackX - 2, trackY, trackHeight,
                viewportHeight, contentHeight, this.detailScrollOffset, this.detailScrollMax);
    }

    private void drawDescriptionPopup(GuiGraphics context, int mouseX, int mouseY) {
        int textWidth = DESCRIPTION_POPUP_WIDTH - (DESCRIPTION_POPUP_PADDING * 2);
        int lineAdvance = this.font.lineHeight + 1;
        int maxPopupHeight = Math.max(72, this.height - (DESCRIPTION_POPUP_MARGIN * 2));
        int maxLines = Math.max(2, (maxPopupHeight - (DESCRIPTION_POPUP_PADDING * 2) - this.font.lineHeight - 6) / lineAdvance);
        List<String> lines = collectWrappedLines(this.hoveredDescriptionLines, textWidth, maxLines);
        if (lines.isEmpty()) {
            return;
        }

        int popupHeight = (DESCRIPTION_POPUP_PADDING * 2) + this.font.lineHeight + 6 + (lines.size() * lineAdvance);
        int popupX = mouseX + DESCRIPTION_POPUP_OFFSET;
        if (popupX + DESCRIPTION_POPUP_WIDTH > this.width - DESCRIPTION_POPUP_MARGIN) {
            popupX = mouseX - DESCRIPTION_POPUP_WIDTH - DESCRIPTION_POPUP_OFFSET;
        }
        popupX = Math.max(DESCRIPTION_POPUP_MARGIN, popupX);

        int popupY = mouseY - 8;
        if (popupY + popupHeight > this.height - DESCRIPTION_POPUP_MARGIN) {
            popupY = this.height - popupHeight - DESCRIPTION_POPUP_MARGIN;
        }
        popupY = Math.max(DESCRIPTION_POPUP_MARGIN, popupY);

        VillageUiTheme.drawCard(context, popupX, popupY, DESCRIPTION_POPUP_WIDTH, popupHeight, false, true);
        context.drawString(
                this.font,
                Component.translatable("screen.village-quest.questmaster.description").getString(),
                popupX + DESCRIPTION_POPUP_PADDING,
                popupY + DESCRIPTION_POPUP_PADDING,
                SECTION_HEADER,
                false
        );
        int separatorY = popupY + DESCRIPTION_POPUP_PADDING + this.font.lineHeight + 2;
        context.fill(
                popupX + DESCRIPTION_POPUP_PADDING,
                separatorY,
                popupX + DESCRIPTION_POPUP_WIDTH - DESCRIPTION_POPUP_PADDING,
                separatorY + 1,
                SCROLL_TRACK
        );

        int lineY = separatorY + 4;
        for (String line : lines) {
            context.drawString(this.font, line, popupX + DESCRIPTION_POPUP_PADDING, lineY, BODY, false);
            lineY += lineAdvance;
        }
    }

    private void drawEntryListScrollIndicator(GuiGraphics context, int left, int top, int viewportHeight, int entryCount) {
        int contentHeight = entryContentHeight(entryCount);
        if (contentHeight <= viewportHeight) {
            return;
        }
        int trackX = left + LIST_PANEL_X + LIST_PANEL_WIDTH - 5;
        int trackY = top + ENTRY_Y;
        VillageUiTheme.drawScrollBar(context, trackX - 2, trackY, viewportHeight,
                viewportHeight, contentHeight, this.entryListScrollOffset, this.entryListScrollMax);
    }

    private void drawTemplateButtons(GuiGraphics context, int left, int top, int mouseX, int mouseY, EntryView entry) {
        JournalV3Visuals.paper(context,left+112,top+260,420,22);
        for(ButtonSlot slot:buttonSlots(entry)) {
            boolean hover=isWithin(mouseX,mouseY,left+slot.x(),top+BUTTON_Y,slot.width(),BUTTON_HEIGHT);
            if(slot.action().enabled() && slot.action().action()==entry.primaryAction())
                JournalV3Visuals.action(context,font,slot.action().label().getString(),left+slot.x(),top+BUTTON_Y,slot.width(),BUTTON_HEIGHT,hover);
            else if(slot.action().enabled()) JournalV3Visuals.secondary(context,font,slot.action().label().getString(),left+slot.x(),top+BUTTON_Y,slot.width(),BUTTON_HEIGHT,hover);
            else drawTemplateButton(context,left+slot.x(),top+BUTTON_Y,slot.width(),BUTTON_HEIGHT,slot.action().label(),false,hover);
            if (slot.action().enabled() && slot.action().action()==Payloads.QuestMasterActionPayload.ACTION_CLAIM
                    && de.quest.client.hud.QuestTrackerHud.pinnedTitleMatches(entry.title()))
                de.quest.client.ui.QuestGuidance.frame(context,left+slot.x(),top+BUTTON_Y,slot.width(),BUTTON_HEIGHT);
        }
    }

    private void drawPartyDrawer(GuiGraphics context, int left, int top, int mouseX, int mouseY) {
        EntryView selected = getSelectedEntry();
        if (!partyDrawerOpen || selected == null || !isPartyDrawerAvailable(selected) || data.party() == null) return;
        int x = left + PARTY_DRAWER_X, y = top + PARTY_DRAWER_Y;
        VillageUiTheme.drawCard(context, x, y, PARTY_DRAWER_WIDTH, PARTY_DRAWER_HEIGHT, false, true);
        VillageUiTheme.drawStringScaled(context, font, Component.translatable("screen.village-quest.questmaster.party.title").getString(),
                x + 10, y + 8, TITLE, .82f);
        VillageUiTheme.drawStringScaled(context, font, compactScaled(data.party().summary().getString(), PARTY_DRAWER_WIDTH - 20, .72f),
                x + 10, y + 21, PARTY_MUTED, .72f);
        int rowY = y + 35;
        for (PartyRow row : visiblePartyRows()) {
            boolean hovered = isWithin(mouseX, mouseY, x + 8, rowY - 1, PARTY_DRAWER_WIDTH - 20, PARTY_ROW_HEIGHT);
            if (hovered && row.inviteable()) context.fill(x + 6, rowY - 1, x + PARTY_DRAWER_WIDTH - 12, rowY + 12, 0x22365E59);
            int labelWidth = row.status().isBlank() ? PARTY_DRAWER_WIDTH - 26 : PARTY_DRAWER_WIDTH - 68;
            VillageUiTheme.drawStringScaled(context, font, compactScaled(row.label(), labelWidth, .72f), x + 10, rowY + 2,
                    row.heading() ? VillageUiTheme.GOLD : BODY, .72f);
            VillageUiTheme.drawStringScaled(context, font, compactScaled(row.status(), 36, .62f),
                    x + PARTY_DRAWER_WIDTH - 50, rowY + 3, row.inviteable() ? VillageUiTheme.TEAL : PARTY_MUTED, .62f);
            if (hovered) context.setTooltipForNextFrame(font, Component.literal(row.label() + " " + row.status()), mouseX, mouseY);
            rowY += PARTY_ROW_HEIGHT;
        }
        VillageUiTheme.drawScrollBar(context, x + PARTY_DRAWER_WIDTH - 8, y + 34, PARTY_VISIBLE_CANDIDATES * PARTY_ROW_HEIGHT,
                PARTY_VISIBLE_CANDIDATES * PARTY_ROW_HEIGHT, partyRows().size() * PARTY_ROW_HEIGHT,
                partyCandidateScrollIndex * PARTY_ROW_HEIGHT, candidateScrollMax() * PARTY_ROW_HEIGHT);
        if (data.party().hasParty()) {
            drawTemplateButton(context, x + 6, y + PARTY_DRAWER_HEIGHT - 22, PARTY_DRAWER_WIDTH - 12, 14,
                    Component.translatable(data.party().leader() ? "screen.village-quest.questmaster.party.disband" : "screen.village-quest.questmaster.party.leave"),
                    true, isWithin(mouseX, mouseY, x + 6, y + PARTY_DRAWER_HEIGHT - 22, PARTY_DRAWER_WIDTH - 12, 14));
        }
    }

    private List<PartyRow> partyRows() {
        if (data.party() == null) return List.of();
        var rows = new ArrayList<PartyRow>();
        rows.add(new PartyRow(Component.translatable("screen.village-quest.questmaster.party.members").getString(), "", "", false, true));
        for (PartyMemberView member : data.party().members()) rows.add(new PartyRow(member.name().getString()
                + (member.leader() ? " [L]" : "") + (member.self() ? " *" : ""), "", "", false, false));
        rows.add(new PartyRow(Component.translatable("screen.village-quest.questmaster.party.online").getString(), "", "", false, true));
        for (PartyCandidateView candidate : data.party().candidates()) rows.add(new PartyRow(candidate.name().getString(),
                candidate.status().getString(), candidate.playerId(), candidate.inviteable(), false));
        return rows;
    }

    private List<PartyRow> visiblePartyRows() {
        var rows = partyRows();
        int from = Math.max(0, Math.min(partyCandidateScrollIndex, Math.max(0, rows.size() - PARTY_VISIBLE_CANDIDATES)));
        return rows.subList(from, Math.min(rows.size(), from + PARTY_VISIBLE_CANDIDATES));
    }

    private void drawTemplateButton(GuiGraphics context, int x, int y, int width, int height, Component label, boolean enabled, boolean hovered) {
        VillageUiTheme.drawButton(context, this.font, x, y, width, height,
                label.getString(), enabled, hovered && enabled, false);
    }

    private void drawPartyToggleButton(GuiGraphics context, int x, int y, int width, int height, Component label, boolean active, boolean hovered) {
        VillageUiTheme.drawButton(context, this.font, x, y, width, height,
                label.getString(), true, hovered, active);
    }

    private void drawStatusTag(GuiGraphics context, EntryView entry, int x, int y, int maxWidth) {
        String statusText=entry.status().getString();
        float scale=Math.min(.76f,(maxWidth-12f)/Math.max(1,font.width(statusText)));
        context.fill(x,y-2,x+maxWidth,y+9,0xFFD1A14C);
        context.fill(x+1,y-1,x+maxWidth-1,y+8,entry.locked()?0xFF7D715D:0xFF315854);
        VillageUiTheme.drawStringScaled(context,font,statusText,x+6,y,STATUS_TEXT,scale);
    }

    private void ensureSelection() {
        List<CategoryView> categories = data.categories();
        if (categories.isEmpty()) {
            this.selectedCategoryId = "";
            this.selectedEntryId = "";
            return;
        }

        boolean hasCategory = categories.stream().anyMatch(category -> category.categoryId().equals(selectedCategoryId));
        if (!hasCategory) {
            this.selectedCategoryId = categories.getFirst().categoryId();
        }

        List<EntryView> visibleEntries = getVisibleEntries();
        boolean hasEntry = visibleEntries.stream().anyMatch(entry -> entry.entryId().equals(selectedEntryId));
        if (!hasEntry) {
            this.selectedEntryId = visibleEntries.isEmpty() ? "" : visibleEntries.getFirst().entryId();
            this.detailScrollOffset = 0;
        }
    }

    private void ensureSelectedEntryVisible() {
        List<EntryView> visibleEntries = getVisibleEntries();
        updateEntryListScrollBounds(visibleEntries.size());
        if (visibleEntries.isEmpty()) {
            this.entryListScrollOffset = 0;
            return;
        }

        int selectedIndex = -1;
        for (int i = 0; i < visibleEntries.size(); i++) {
            if (visibleEntries.get(i).entryId().equals(selectedEntryId)) {
                selectedIndex = i;
                break;
            }
        }
        if (selectedIndex < 0) {
            return;
        }

        int selectedTop = selectedIndex * (ENTRY_HEIGHT + ENTRY_GAP);
        int selectedBottom = selectedTop + ENTRY_HEIGHT;
        int viewportHeight = entryViewportHeight();
        if (selectedTop < this.entryListScrollOffset) {
            this.entryListScrollOffset = selectedTop;
        } else if (selectedBottom > this.entryListScrollOffset + viewportHeight) {
            this.entryListScrollOffset = selectedBottom - viewportHeight;
        }
        clampEntryListScroll();
    }

    private List<EntryView> getVisibleEntries() {
        List<EntryView> visible = new ArrayList<>();
        for (EntryView entry : data.entries()) {
            if (entry.categoryId().equals(selectedCategoryId)) {
                visible.add(entry);
            }
        }
        return visible;
    }

    private boolean categoryHasEntries(String categoryId) {
        for (EntryView entry : data.entries()) {
            if (entry.categoryId().equals(categoryId)) {
                return true;
            }
        }
        return false;
    }

    private EntryView getSelectedEntry() {
        for (EntryView entry : data.entries()) {
            if (entry.entryId().equals(selectedEntryId)) {
                return entry;
            }
        }
        List<EntryView> visibleEntries = getVisibleEntries();
        return visibleEntries.isEmpty() ? null : visibleEntries.getFirst();
    }

    private CategoryView selectedCategory() {
        for (CategoryView category : data.categories()) {
            if (category.categoryId().equals(this.selectedCategoryId)) {
                return category;
            }
        }
        return null;
    }

    private static net.minecraft.world.item.Item archiveItem(String entry) {
        String prefix = de.quest.archive.GuildArchiveService.ENTRY_PREFIX;
        if (!entry.startsWith(prefix)) return null;
        String id = entry.substring(prefix.length());
        return switch (id) {
            case "cartographers_lens" -> de.quest.registry.ModItems.CARTOGRAPHERS_LENS;
            case "cracked_shrine_core" -> de.quest.registry.ModItems.CRACKED_SHRINE_CORE;
            default -> de.quest.archive.GuildArchiveService.item(de.quest.archive.GuildArchiveService.ArchiveItem.byId(id));
        };
    }

    private String categoryIcon(String categoryId) {
        return switch (categoryId) {
            case "daily" -> "daily";
            case "weekly" -> "weekly";
            case "story" -> "story";
            case "special" -> "special";
            default -> "quests";
        };
    }

    private int categoryAccent(String categoryId) {
        return switch (categoryId) {
            case "daily" -> 0xFF3F667F;
            case "weekly" -> 0xFF9A6620;
            case "story" -> 0xFF47713F;
            case "special" -> 0xFF725083;
            default -> VillageUiTheme.TEAL;
        };
    }

    private void notifyClosed() {
        if (this.closeNotified || data.entityId() < 0) {
            return;
        }
        this.closeNotified = true;
        UiTestTour.send(new Payloads.QuestMasterSessionPayload(
                data.entityId(),
                Payloads.QuestMasterSessionPayload.ACTION_CLOSE
        ));
    }

    private void playClick() {
        if (this.minecraft == null) {
            return;
        }
        this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    private void drawFrame(GuiGraphics context, int x, int y, int width, int height, int outer, int inner, int fill) {
        context.fill(x, y, x + width, y + height, outer);
        context.fill(x + 1, y + 1, x + width - 1, y + height - 1, inner);
        context.fill(x + 3, y + 3, x + width - 3, y + height - 3, fill);
    }

    private int drawWrappedLines(GuiGraphics context, String text, int x, int y, int maxWidth, int color, int maxLines) {
        List<String> lines = wrapText(text, maxWidth);
        int lineCount = Math.min(lines.size(), maxLines);
        for (int i = 0; i < lineCount; i++) {
            String rendered = lines.get(i);
            if (i == lineCount - 1 && lines.size() > maxLines) {
                rendered = ellipsize(rendered, maxWidth);
            }
            context.drawString(this.font, rendered, x, y, color, false);
            y += this.font.lineHeight + 1;
        }
        return y;
    }

    private List<String> collectWrappedLines(List<Component> lines, int maxWidth, int maxLines) {
        List<String> wrapped = new ArrayList<>();
        if (lines == null || lines.isEmpty()) {
            return wrapped;
        }
        for (Component line : lines) {
            for (String wrappedLine : wrapText(line.getString(), maxWidth)) {
                if (wrapped.size() == maxLines) {
                    int last = wrapped.size() - 1;
                    wrapped.set(last, ellipsize(wrapped.get(last), maxWidth));
                    return wrapped;
                }
                wrapped.add(wrappedLine);
            }
        }
        return wrapped;
    }

    private List<String> wrapText(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return lines;
        }

        for(String paragraph:text.split("\\R",-1)) {
        if(paragraph.isBlank()) { lines.add(""); continue; }
        StringBuilder current = new StringBuilder();
        for (String word : paragraph.strip().split("\\s+")) {
            if (current.length() == 0) {
                current.append(word);
                continue;
            }
            String candidate = current + " " + word;
            if (this.font.width(candidate) > maxWidth) {
                lines.add(current.toString());
                current.setLength(0);
                current.append(word);
            } else {
                current.append(' ').append(word);
            }
        }

        if (current.length() > 0) {
            lines.add(current.toString());
        }
        }
        return lines;
    }

    private String ellipsize(String text, int maxWidth) {
        if (text == null || text.isBlank()) {
            return "";
        }
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        String trimmed = text;
        while (!trimmed.isEmpty() && this.font.width(trimmed + ellipsis) > maxWidth) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed + ellipsis;
    }

    private String compactScaled(String text, int maxWidth, float scale) {
        return ellipsize(text, Math.max(1, (int) Math.floor(maxWidth / scale)));
    }

    private int pickStatusColor(EntryView entry) {
        if (entry.locked()) {
            return STATUS_LOCKED;
        }
        if (entry.primaryEnabled() && entry.primaryAction() == Payloads.QuestMasterActionPayload.ACTION_CLAIM) {
            return STATUS_READY;
        }
        if (entry.primaryEnabled() && entry.primaryAction() == Payloads.QuestMasterActionPayload.ACTION_ACCEPT) {
            return STATUS_AVAILABLE;
        }
        if (entry.secondaryEnabled() && entry.secondaryAction() == Payloads.QuestMasterActionPayload.ACTION_CANCEL) {
            return STATUS_ACTIVE;
        }
        return STATUS_DONE;
    }

    private boolean hasVisibleLabel(Component label) {
        return label != null && !label.getString().isBlank();
    }

    private String footerTimerText() {
        EntryView selected = getSelectedEntry();
        if (CATEGORY_STORY.equals(this.selectedCategoryId)
                && selected != null
                && ENTRY_STORY_COOLDOWN.equals(selected.entryId())) {
            long remaining = Math.max(0L, data.storyCooldownUntil() - System.currentTimeMillis());
            if (remaining > 0L) {
                return Component.translatable(
                        "screen.village-quest.questmaster.story_timer",
                        formatRemainingResetTime(remaining)
                ).getString();
            }
        }
        if (CATEGORY_WEEKLY.equals(this.selectedCategoryId)
                && selected != null
                && ENTRY_WEEKLY.equals(selected.entryId())
                && shouldShowResetTimer(selected)) {
            return serverResetLine(selected);
        }
        if (!CATEGORY_DAILY.equals(this.selectedCategoryId)) {
            return null;
        }
        for (EntryView entry : data.entries()) {
            if (!ENTRY_DAILY_MAIN.equals(entry.entryId())) {
                continue;
            }
            if (shouldShowResetTimer(entry)) {
                return serverResetLine(entry);
            }
        }
        return null;
    }

    static String serverResetLine(EntryView entry) {
        return entry == null || entry.objectiveLines().isEmpty() ? null : entry.objectiveLines().getFirst().getString();
    }

    private boolean shouldShowResetTimer(EntryView entry) {
        return entry != null
                && !entry.locked()
                && entry.status().getString().equals(Component.translatable("screen.village-quest.questmaster.status.completed").getString())
                && !hasVisibleLabel(entry.primaryLabel())
                && !hasVisibleLabel(entry.secondaryLabel());
    }

    private ButtonAction visibleButtonAction(EntryView entry) {
        if (entry == null) {
            return null;
        }
        if (hasVisibleLabel(entry.primaryLabel())) {
            return new ButtonAction(entry.primaryAction(), entry.primaryLabel(), entry.primaryEnabled());
        }
        if (hasVisibleLabel(entry.secondaryLabel())) {
            return new ButtonAction(entry.secondaryAction(), entry.secondaryLabel(), entry.secondaryEnabled());
        }
        return null;
    }

    private List<ButtonSlot> buttonSlots(EntryView entry) {
        if (entry == null) {
            return List.of();
        }
        List<ButtonAction> actions = new ArrayList<>();
        if (hasVisibleLabel(entry.secondaryLabel())) {
            actions.add(new ButtonAction(entry.secondaryAction(), entry.secondaryLabel(), entry.secondaryEnabled()));
        }
        if (hasVisibleLabel(entry.primaryLabel())) {
            actions.add(new ButtonAction(entry.primaryAction(), entry.primaryLabel(), entry.primaryEnabled()));
        }
        if (actions.isEmpty()) {
            return List.of();
        }
        if (actions.size() == 1) {
            return List.of(new ButtonSlot(actions.getFirst(), DETAIL_HEADER_X + 55, 172));
        }
        return List.of(
                new ButtonSlot(actions.get(0), DETAIL_HEADER_X + 8, 64),
                new ButtonSlot(actions.get(1), DETAIL_HEADER_X + 95, 132)
        );
    }

    private boolean handlePartyDrawerClick(EntryView selected, int mouseX, int mouseY, int left, int top) {
        int x = left + PARTY_DRAWER_X;
        int y = top + PARTY_DRAWER_Y;
        if (!isWithin(mouseX, mouseY, x, y, PARTY_DRAWER_WIDTH, PARTY_DRAWER_HEIGHT)) {
            return false;
        }

        int rowY = y + 35;
        for (PartyRow row : visiblePartyRows()) {
            if (row.inviteable() && isWithin(mouseX, mouseY, x + 8, rowY - 1, PARTY_DRAWER_WIDTH - 20, PARTY_ROW_HEIGHT)) {
                UiTestTour.send(new Payloads.QuestMasterPartyActionPayload(data.entityId(),
                        Payloads.QuestMasterPartyActionPayload.ACTION_INVITE, row.playerId()));
                return true;
            }
            rowY += PARTY_ROW_HEIGHT;
        }

        if (data.party().hasParty()
                && isWithin(mouseX, mouseY, x + 6, y + PARTY_DRAWER_HEIGHT - 22, PARTY_DRAWER_WIDTH - 12, 14)) {
            UiTestTour.send(new Payloads.QuestMasterPartyActionPayload(
                    data.entityId(),
                    data.party().leader()
                            ? Payloads.QuestMasterPartyActionPayload.ACTION_DISBAND
                            : Payloads.QuestMasterPartyActionPayload.ACTION_LEAVE,
                    ""
            ));
            return true;
        }

        return true;
    }

    private void clampDetailScroll() {
        this.detailScrollOffset = Math.max(0, Math.min(this.detailScrollOffset, this.detailScrollMax));
    }

    private boolean isPartyDrawerAvailable(EntryView entry) {
        return entry != null && entry.partyShareable();
    }

    private void clampPartyDrawerState() {
        if (!isPartyDrawerAvailable(getSelectedEntry())) {
            this.partyDrawerOpen = false;
        }
        this.partyCandidateScrollIndex = Math.max(0, Math.min(this.partyCandidateScrollIndex, candidateScrollMax()));
    }

    private List<PartyCandidateView> visibleCandidates() {
        List<PartyCandidateView> candidates = data.party().candidates();
        if (candidates.isEmpty()) {
            return List.of();
        }
        int from = Math.min(this.partyCandidateScrollIndex, Math.max(0, candidates.size() - 1));
        int to = Math.min(candidates.size(), from + PARTY_VISIBLE_CANDIDATES);
        return candidates.subList(from, to);
    }

    private int candidateScrollMax() {
        return Math.max(0, partyRows().size() - PARTY_VISIBLE_CANDIDATES);
    }

    private int entryViewportHeight() {
        return LIST_PANEL_HEIGHT - (ENTRY_Y - LIST_PANEL_Y);
    }

    private int entryContentHeight(int entryCount) {
        if (entryCount <= 0) {
            return 0;
        }
        return (entryCount * (ENTRY_HEIGHT + ENTRY_GAP)) - ENTRY_GAP;
    }

    private void updateEntryListScrollBounds(int entryCount) {
        this.entryListScrollMax = Math.max(0, entryContentHeight(entryCount) - entryViewportHeight());
        clampEntryListScroll();
    }

    private void clampEntryListScroll() {
        this.entryListScrollOffset = Math.max(0, Math.min(this.entryListScrollOffset, this.entryListScrollMax));
    }

    private String formatRemainingResetTime(long millis) {
        long totalSeconds = Math.max(0L, millis / 1000L);
        long hours = TimeUnit.SECONDS.toHours(totalSeconds);
        long minutes = TimeUnit.SECONDS.toMinutes(totalSeconds) - TimeUnit.HOURS.toMinutes(hours);
        long seconds = totalSeconds - TimeUnit.HOURS.toSeconds(hours) - TimeUnit.MINUTES.toSeconds(minutes);
        return String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds);
    }

    private boolean isWithin(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }
}
