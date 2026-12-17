package de.quest.client.screen;

import de.quest.client.network.UiNavigation;
import de.quest.network.UiNavigationPayload.Target;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.client.config.GameplayStats;
import de.quest.VillageQuest;
import de.quest.client.ui.InventoryJournalTutorialState;
import de.quest.client.ui.QuestArtwork;
import de.quest.client.ui.TutorialHintRenderer;
import de.quest.client.ui.VillageUiTheme;
import de.quest.client.ui.JournalV3Visuals;
import de.quest.network.Payloads;
import de.quest.network.Payloads.JournalActionPayload;
import de.quest.network.JourneyPayload;
import de.quest.quest.special.RelicQuestProgressionService;
import de.quest.registry.ModItems;
import de.quest.reputation.ReputationService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import de.quest.client.compat.GuiGraphics;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Compact, tabbed journal. The old linear book could exceed fourteen pages and made
 * reference material compete with the player's active quests. This view keeps the
 * same data, but reveals details only when the player expands a card.
 */
public class JournalScreen extends CompatScreen {
    private int pendingCancelAction = -1;
    private static final Identifier ATLAS_PATH_TEXTURE = Identifier.fromNamespaceAndPath(
            VillageQuest.MOD_ID, "textures/gui/guild_path_map.png");
    private static final Identifier ATLAS_CHARTERS_TEXTURE = Identifier.fromNamespaceAndPath(
            VillageQuest.MOD_ID, "textures/gui/guild_charters_map.png");
    private static final Identifier ATLAS_TRUST_TEXTURE = Identifier.fromNamespaceAndPath(
            VillageQuest.MOD_ID, "textures/gui/guild_trust_roster.png");
    static final int WINDOW_WIDTH = 520;
    static final int WINDOW_HEIGHT = 294;
    private boolean statsOffer;
    private static final int STATS_WIDTH = 284, STATS_HEIGHT = 104;
    private static final int SETTINGS_X = 4, SETTINGS_Y = 4, SETTINGS_SIZE = 20;
    private static final Identifier SETTINGS_GEAR = Identifier.fromNamespaceAndPath(
            "village-quest", "textures/gui/ui/v3/settings_gear.png");
    private static final int TAB_X = 25;
    private static final int TAB_Y = 25;
    private static final int TAB_WIDTH = 81;
    private static final int TAB_LINK_WIDTH = 25;
    private static final int TAB_HEIGHT = 17;
    private static final int TAB_GAP = 3;
    private static final int CONTENT_X = 25;
    private static final int HOME_NAV_WIDTH = 84;
    private static final int HOME_TASK_WIDTH = 291;
    private static final int TRACKER_MODE_WIDTH = 120;
    private static final int TRACKER_MODE_X = WINDOW_WIDTH - CONTENT_X - TRACKER_MODE_WIDTH;
    private static final int TRACKER_MOVE_WIDTH = 112;
    private static final int TRACKER_MOVE_X = TRACKER_MODE_X - TRACKER_MOVE_WIDTH - 6;
    private static final int CONTENT_Y = 40;
    private static final int CONTENT_WIDTH = WINDOW_WIDTH - 2 * CONTENT_X;
    private static final int CONTENT_TOP = 66;
    private static final int CONTENT_BOTTOM = 224;
    private static final int JOURNEY_TOP = 104, JOURNEY_BOTTOM = 235, JOURNEY_GAP = 4;
    private static final int JOURNEY_TAB_Y = 47, JOURNEY_TAB_HEIGHT = 16;
    private static final int JOURNEY_CARD_X = 20, JOURNEY_CARD_WIDTH = CONTENT_WIDTH - 29;
    private static final int JOURNEY_GROUP_HEIGHT = 16;
    private static final float JOURNEY_BODY_SCALE = .94f;
    private static final int QUEST_X = 25, QUEST_TOP = 65, QUEST_BOTTOM = 232;
    private static final int QUEST_WIDTH = WINDOW_WIDTH - 2 * QUEST_X;
    private static final int QUEST_LIST_WIDTH = 169, QUEST_LIST_ROW = 30, QUEST_GAP = 7;
    private static final int QUEST_LIST_HEIGHT = (QUEST_BOTTOM - QUEST_TOP - 8) / QUEST_LIST_ROW * QUEST_LIST_ROW;
    private static final int QUEST_LIST_INSET = (QUEST_BOTTOM - QUEST_TOP - QUEST_LIST_HEIGHT) / 2;
    private static final int QUEST_FILTER_Y = 44;
    private static final int QUEST_DETAIL_STEP = 10;
    private static final float QUEST_DETAIL_SCALE = .88f;
    private static final String[] QUEST_FILTERS = {"active","available","rewards","completed"};
    private static final int QUEST_FILTER_WIDTH = (TRACKER_MOVE_X-QUEST_X-4)/QUEST_FILTERS.length;
    private static final int CARD_GAP = 5;
    private static final int CARD_COLLAPSED_HEIGHT = 31;
    private static final int CARD_TEXT_INSET = 20;
    private static final int CARD_IMAGE_TEXT_INSET = 84;
    private static final int ILLUSTRATED_CARD_HEIGHT = 34;
    private static final float CARD_TITLE_SCALE = 0.84f;
    private static final float CARD_BODY_SCALE = 0.72f;
    private static final int CARD_DETAIL_STEP = 8;
    private static final int REPUTATION_PROGRESS_HEIGHT = 19;
    private static final int BUTTON_HEIGHT = 16;
    private static final int BUTTON_Y = 240;
    private static final int DONE_BUTTON_WIDTH = 78;
    private static final int FOOTER_RIGHT_INSET = 32;
    private static final int HEADER_WALLET_RIGHT_INSET = 40;
    private static final int HEADER_WALLET_TOP = 10;
    private static final int INK = 0xFF2D1B12;
    private static final int BODY = 0xFF5B4635;
    private static final int MUTED = 0xFF69513D;
    private static final int FRAME_DARK = 0xFF4C2C19;
    private static final int FRAME_LIGHT = 0xFFB88943;
    private static final int PAPER = 0xFFF5E7C7;
    private static final int PAPER_HOVER = 0xFFFFF0D5;
    private static final int PAPER_EXPANDED = 0xFFFFE8B8;
    private static final int TEAL = 0xFF236B68;
    private static final int TEAL_HOVER = 0xFF2E8580;
    private static final int GOLD = 0xFF9A6620;
    private static final int GREEN = 0xFF47713F;
    private static final int BLUE = 0xFF3F667F;
    private static final int RED = 0xFF9B4337;
    private static final int PURPLE = 0xFF725083;
    private static final int SCROLL_TRACK = 0x335B3C21;
    private static final int SCROLL_THUMB = 0xAA7A522B;
    private static final int ATLAS_MAP_X = CONTENT_X;
    private static final int ATLAS_MAP_Y = 64;
    private static final int ATLAS_MAP_WIDTH = CONTENT_WIDTH;
    private static final int ATLAS_MAP_HEIGHT = 168;
    private static final int ATLAS_RENDER_WIDTH = AtlasViewport.MAP_WIDTH;
    private static final int ATLAS_RENDER_HEIGHT = AtlasViewport.MAP_HEIGHT;
    private static final int ATLAS_MARKER_SIZE = 25;
    private static final int ATLAS_DETAIL_WIDTH = 180;
    private static final int ATLAS_DETAIL_HEIGHT = 88;
    private static final int ATLAS_INTRO_X = CONTENT_X;
    private static final int ATLAS_INTRO_Y = 65;
    private static final int ATLAS_INTRO_WIDTH = 224;
    private static final int ATLAS_INTRO_HEIGHT = 100;
    private static final long ATLAS_HINT_DURATION_MS = 4200L;
    private static final int TRUST_LIST_INSET = 6;
    private static final int TRUST_LIST_X = ATLAS_MAP_X + TRUST_LIST_INSET;
    private static final int TRUST_LIST_Y = ATLAS_MAP_Y + TRUST_LIST_INSET;
    private static final int TRUST_LIST_WIDTH = ATLAS_MAP_WIDTH - 2 * TRUST_LIST_INSET;
    private static final int TRUST_ROW_HEIGHT = 30;
    private static final int TRUST_ROW_STEP = 32;
    private static final int TRUST_ICON_X = TRUST_LIST_X + 8;
    private static final int TRUST_ICON_SIZE = 24;
    private static final int TRUST_ICON_Y_OFFSET = -1;
    private static final int TRUST_TEXT_X = TRUST_ICON_X + TRUST_ICON_SIZE + 8;
    private static final int TRUST_RANK_X = TRUST_LIST_X + TRUST_LIST_WIDTH / 2;
    private static final int TRUST_PROGRESS_WIDTH = 96;
    private static final int TRUST_PROGRESS_X = TRUST_LIST_X + TRUST_LIST_WIDTH - 9 - TRUST_PROGRESS_WIDTH;
    private static final int TRUST_COLUMN_GAP = 12;
    private static final int CHARTER_MARKER_SIZE = 22;
    private static final Map<String, Landmark> PATH_LANDMARKS = Map.ofEntries(
            Map.entry("ledger", new Landmark(0.124f, 0.637f)),
            Map.entry("surveyor_compass", new Landmark(0.141f, 0.282f)),
            Map.entry("starreach_ring", new Landmark(0.324f, 0.829f)),
            Map.entry("merchant_seal", new Landmark(0.395f, 0.355f)),
            Map.entry("shepherd_flute", new Landmark(0.440f, 0.609f)),
            Map.entry("apiarist_smoker", new Landmark(0.569f, 0.767f)),
            Map.entry("lens", new Landmark(0.623f, 0.225f)),
            Map.entry("sigil", new Landmark(0.705f, 0.338f)),
            Map.entry("wayshrine", new Landmark(0.862f, 0.248f)),
            Map.entry("notice_board", new Landmark(0.772f, 0.592f)),
            Map.entry("courier_satchel", new Landmark(0.896f, 0.789f))
    );
    private static final Map<String, Landmark> CHARTER_LANDMARKS = Map.ofEntries(
            Map.entry("village_ledger", new Landmark(0.155f, 0.735f)),
            Map.entry("apiary_charter", new Landmark(0.165f, 0.475f)),
            Map.entry("forge_charter", new Landmark(0.275f, 0.190f)),
            Map.entry("market_charter", new Landmark(0.500f, 0.455f)),
            Map.entry("pasture_charter", new Landmark(0.505f, 0.760f)),
            Map.entry("watch_bell", new Landmark(0.610f, 0.170f)),
            Map.entry("caravan_yard", new Landmark(0.825f, 0.715f)),
            Map.entry("wayshrine_network", new Landmark(0.835f, 0.195f))
    );
    private static final Map<String, Landmark> TRUST_LANDMARKS = Map.of(
            "farming", new Landmark(0.175f, 0.235f),
            "crafting", new Landmark(0.815f, 0.245f),
            "animals", new Landmark(0.180f, 0.705f),
            "trade", new Landmark(0.815f, 0.715f),
            "monster_hunting", new Landmark(0.500f, 0.165f)
    );

    private enum Section {
        OVERVIEW("screen.village-quest.journal.v2.tab.overview", "scroll"),
        QUESTS("screen.village-quest.journal.v2.tab.quests", "banner"),
        JOURNEY("screen.village-quest.journal.journey.title", "compass"),
        WORLD("screen.village-quest.journal.tab.world", "village"),
        ATLAS("screen.village-quest.journal.v2.tab.atlas", "atlas"),
        CHRONICLE("screen.village-quest.journal.tab.chronicle", "book"),
        GUIDE("screen.village-quest.journal.v2.tab.guide", "guide");

        private final String key;
        private final String icon;

        Section(String key, String icon) {
            this.key = key;
            this.icon = icon;
        }
    }

    private enum WorldPage {
        VILLAGES("screen.village-quest.reputation.villages"),
        TRUST("screen.village-quest.journal.v2.tab.reputation"),
        PROSPERITY("screen.village-quest.journal.v2.button.prosperity"),
        KINGDOM("screen.village-quest.journal.world.kingdom");

        private final String key;
        WorldPage(String key) { this.key = key; }
    }

    private enum AtlasPage {
        PATH("screen.village-quest.guild_atlas.page.path", ATLAS_PATH_TEXTURE),
        CHARTERS("screen.village-quest.guild_atlas.page.charters", ATLAS_CHARTERS_TEXTURE),
        TRUST("screen.village-quest.guild_atlas.page.trust", ATLAS_TRUST_TEXTURE);

        private final String key;
        private final Identifier texture;

        AtlasPage(String key, Identifier texture) {
            this.key = key;
            this.texture = texture;
        }
    }

    private record AtlasNode(
            String id,
            ItemStack previewStack,
            Component title,
            Component ability,
            Component requirement,
            int status,
            Landmark landmark,
            AtlasEmblem emblem
    ) {
        private AtlasNode(String id, ItemStack previewStack, Component title, Component ability,
                          Component requirement, int status, Landmark landmark) {
            this(id, previewStack, title, ability, requirement, status, landmark, AtlasEmblem.ITEM);
        }
    }

    private enum AtlasEmblem {
        ITEM(null),
        CHARTER_LEDGER("charters/village_ledger"),
        CHARTER_APIARY("charters/apiary"),
        CHARTER_FORGE("charters/forge"),
        CHARTER_MARKET("charters/market"),
        CHARTER_PASTURE("charters/pasture"),
        CHARTER_WATCH("charters/watch"),
        CHARTER_CARAVAN("charters/caravan_yard"),
        CHARTER_WAYSHRINE("charters/wayshrine_network"),
        FARMING("trust/farming"),
        CRAFTING("trust/crafting"),
        ANIMALS("trust/animals"),
        TRADE("trust/trade"),
        WARDEN("trust/road_warden");

        private final Identifier texture;

        AtlasEmblem(String textureName) {
            this.texture = textureName == null ? null : Identifier.fromNamespaceAndPath(
                    VillageQuest.MOD_ID, "textures/gui/" + textureName + ".png");
        }
    }

    private record AtlasDetailPlacement(int x, int y) {}

    private record Landmark(float x, float y) {}

    private record ReputationProgress(int current, int floor, int target, boolean complete) {}

    private JournalScreenData data;
    private Section section = Section.OVERVIEW;
    private JourneyPayload journey;
    private de.quest.network.JournalChroniclePayload chronicle;
    private JourneyPayload.Path journeyPath = JourneyPayload.Path.VILLAGE;
    private static JourneyBoardState journeyMemory;
    private int journeyScroll;
    private int journeyScrollMax;
    private final int[] journeyPathScroll = new int[JourneyPayload.Path.values().length];
    private final java.util.EnumMap<JourneyPayload.Path, JourneyDetail> journeyExpanded = new java.util.EnumMap<>(JourneyPayload.Path.class);
    private final java.util.EnumMap<JourneyPayload.Path, java.util.EnumSet<JourneyChapters.Chapter>> journeyChapters =
            new java.util.EnumMap<>(JourneyPayload.Path.class);
    private boolean returnToJourney;
    private String expandedCardId = "overview_progress";
    private int scrollOffset;
    private int scrollMax;
    private int questFilter, questDetailScroll, questDetailLimit;
    private List<JournalCard> questArchive = List.of();
    private boolean closeNotified;
    private boolean initialized;
    private record PageState(int scroll, int detailScroll, String card, String focus) {}
    private final java.util.EnumMap<Section, PageState> sections = new java.util.EnumMap<>(Section.class);
    private final java.util.EnumMap<WorldPage, PageState> worldPages = new java.util.EnumMap<>(WorldPage.class);
    private AtlasPage atlasPage = AtlasPage.PATH;
    private final double[] atlasOffsetX = new double[AtlasPage.values().length];
    private final double[] atlasOffsetY = new double[AtlasPage.values().length];
    private final boolean[] atlasInitialized = new boolean[AtlasPage.values().length];
    private boolean atlasDragging;
    private double atlasDragDistance;
    private int atlasHoveredNode = -1;
    private boolean atlasHintChecked;
    private long atlasHintUntilMs;
    private boolean atlasIntroChecked;
    private boolean atlasIntroVisible;
    public JournalScreen(JournalScreenData data) {
        this(data, false);
    }
    public JournalScreen(JournalScreenData data, boolean questTab) {
        super(Component.translatable("screen.village-quest.journal.title"));
        this.data = data;
        if (data!=null) de.quest.client.config.QuestTrackerFocus.current().reconcile(data.activeTitles());
        if (questTab) {
            section = Section.QUESTS;
            expandedCardId = "";
        }
    }

    public void updateArchive(de.quest.network.JournalArchivePayload archive) {
        var rows=archive.entries().stream().map(entry -> new JournalCard(entry.id(),entry.title(),
                Component.translatable("screen.village-quest.journal.quest_filter.archive"),
                entry.completions()==0?List.of():List.of(Component.translatable("screen.village-quest.journal.recorded_completions",
                        entry.completions())),TEAL,-1)).toList();
        if (!archive.append()) questArchive=rows;
        else {
            var combined=new ArrayList<>(questArchive);
            combined.addAll(rows);
            questArchive=List.copyOf(combined);
        }
    }

    public void updateJourney(JourneyPayload payload) {
        journey = payload;
    }

    private record JourneyBoardState(JourneyPayload.Path path,int[] scroll,
            java.util.EnumMap<JourneyPayload.Path,java.util.EnumSet<JourneyChapters.Chapter>> chapters) {}

    public static void clearJourneyMemory() { journeyMemory = null; }

    private void enterJourney() {
        section=Section.JOURNEY;
        if (minecraft==null || minecraft.player==null || journeyMemory==null) return;
        journeyPath=journeyMemory.path();
        System.arraycopy(journeyMemory.scroll(),0,journeyPathScroll,0,journeyPathScroll.length);
        journeyScroll=journeyPathScroll[journeyPath.ordinal()];
        journeyChapters.clear();
        journeyMemory.chapters().forEach((path,chapters) -> journeyChapters.put(path,chapters.clone()));
    }

    private void rememberJourney() {
        if (minecraft==null || minecraft.player==null) return;
        var saved=new java.util.EnumMap<JourneyPayload.Path,java.util.EnumSet<JourneyChapters.Chapter>>(JourneyPayload.Path.class);
        journeyChapters.forEach((path,chapters) -> saved.put(path,chapters.clone()));
        journeyMemory=new JourneyBoardState(journeyPath,journeyPathScroll.clone(),saved);
    }
    void selectTourSection(String state) {
        pendingCancelAction=-1;
        section=state.startsWith("atlas_")?Section.ATLAS:state.equals("quests_reset")?Section.QUESTS
                :state.equals("network") || state.startsWith("world_") ? Section.WORLD
                :Section.valueOf(state.toUpperCase(java.util.Locale.ROOT));
        if(state.startsWith("atlas_")) atlasPage=AtlasPage.valueOf(state.substring(6).toUpperCase(java.util.Locale.ROOT));
        if(state.startsWith("world_")) worldPage=WorldPage.valueOf(state.substring(6).toUpperCase(java.util.Locale.ROOT));
    }

    private WorldPage worldPage = WorldPage.VILLAGES;
    private String focusedNetworkCard = "";
    private de.quest.reputation.ReputationViewService.View reputation;
    public void updateReputation(de.quest.reputation.ReputationViewService.View view) {
        if (reputation != null && view.revision() < reputation.revision()) return;
        reputation = view; clampScroll();
    }
    private boolean isTrustPage() { return section == Section.WORLD && worldPage == WorldPage.TRUST; }
    private int contentTop() { return section == Section.WORLD || section == Section.CHRONICLE ? 68 : CONTENT_TOP; }
    private int contentBottom() { return isTrustPage()?QUEST_BOTTOM:CONTENT_BOTTOM; }
    private int cardXOffset() { return CONTENT_X; }
    private int cardViewportWidth() { return CONTENT_WIDTH; }
    private int cardWidth() { return cardViewportWidth() - 12; }

    enum HomeDestination { QUESTS, VILLAGES, QUEST_MASTER }

    static HomeDestination homeDestination(JournalScreenData view) {
        if(!view.activeQuests.isEmpty()) return HomeDestination.QUESTS;
        if (view.storyActive || view.specialActive || view.weeklyActive || view.dailyActive || view.pilgrimActive)
            return HomeDestination.QUESTS;
        return view.realms.isEmpty() && view.networkNextAction.getString().isBlank()
                ? HomeDestination.QUEST_MASTER : HomeDestination.VILLAGES;
    }

    private List<WorldPage> availableWorldPages() {
        var pages = new ArrayList<>(List.of(WorldPage.VILLAGES, WorldPage.TRUST));
        if (canOpenProsperity()) pages.add(WorldPage.PROSPERITY);
        if (!data.realms.isEmpty()) pages.add(WorldPage.KINGDOM);
        return pages;
    }

    private void drawNetworkTabs(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        var pages = availableWorldPages();
        for (int i = 0; i < pages.size(); i++) {
            var page = pages.get(i);
            int x = left + CONTENT_X + i * 76;
            VillageUiTheme.drawNavigationTab(graphics, font, x, top + 44, 73, 16,
                    compact(Component.translatable(page.key).getString(), 66, .76f), true,
                    within(mouseX, mouseY, x, top + 44, 73, 16), page == worldPage);
        }
        if (isTrustPage() && data.hasCaravanLedger) {
            Component label=Component.translatable("screen.village-quest.journal.quests.route_bonds");
            boolean hover=within(mouseX,mouseY,left+325,top+44,92,16);
            VillageUiTheme.drawNavigationTab(graphics,font,left+325,top+44,92,16,
                    compact(label.getString(),83,.76f),true,hover,false);
            if (hover) graphics.setTooltipForNextFrame(font,label,mouseX,mouseY);
        }
        if (isTrustPage() && reputation != null && reputation.villageTotal() > 8) {
            VillageUiTheme.drawButton(graphics, font, left + 422, top + 44, 24, 16, "<",
                    reputation.villagePage() > 0, within(mouseX, mouseY, left + 422, top + 44, 24, 16), false);
            VillageUiTheme.drawButton(graphics, font, left + 451, top + 44, 24, 16, ">",
                    (reputation.villagePage() + 1) * 8 < reputation.villageTotal(), within(mouseX, mouseY, left + 451, top + 44, 24, 16), false);
        }
    }
    private boolean handleNetworkTab(int mouseX, int mouseY, int left, int top) {
        var pages = availableWorldPages();
        for (int i = 0; i < pages.size(); i++) {
            if (!within(mouseX, mouseY, left + CONTENT_X + i * 76, top + 44, 73, 16)) continue;
            openWorld(pages.get(i));
            playClick();
            return true;
        }
        if (isTrustPage() && reputation != null) {
            int page = reputation.villagePage();
            if (page > 0 && within(mouseX, mouseY, left + 422, top + 44, 24, 16)) page--;
            if ((page + 1) * 8 < reputation.villageTotal() && within(mouseX, mouseY, left + 451, top + 44, 24, 16)) page++;
            if (page != reputation.villagePage()) {
                UiTestTour.send(new de.quest.network.ReputationPayloads.PagePayload(page)); scrollOffset = 0; return true;
            }
        }
        return false;
    }

    private PageState pageState() { return new PageState(scrollOffset, questDetailScroll, expandedCardId, focusedNetworkCard); }

    private void restorePage(PageState state) {
        scrollOffset = state == null ? 0 : state.scroll();
        questDetailScroll = state == null ? 0 : state.detailScroll();
        expandedCardId = state == null ? "" : state.card();
        focusedNetworkCard = state == null ? "" : state.focus();
        if (state == null || !expandedCardId.isEmpty()) ensureExpandedCard();
    }

    private void openSection(Section next) {
        if (next == section) return;
        UiNavigation.left(this);
        sections.put(section, pageState());
        if (next == Section.JOURNEY) enterJourney();
        else section = next;
        restorePage(sections.get(next));
        if (next == Section.CHRONICLE) UiNavigation.open(Target.CHRONICLE_PAGE, chronicle == null ? 1 : chronicle.page());
    }

    public void updateChronicle(de.quest.network.JournalChroniclePayload payload) {
        if (chronicle == null || chronicle.page() != payload.page()) {
            scrollOffset = 0;
            expandedCardId = payload.total() == 0 ? "" : "personal_chronicle";
        }
        chronicle = payload;
        if (expandedCardId.isEmpty()) ensureExpandedCard();
    }

    private void drawChronicleControls(GuiGraphics g, int left, int top, int mx, int my) {
        String archive = Component.translatable("screen.village-quest.journal.journey.archive").getString();
        String journey = Component.translatable("screen.village-quest.journal.journey.title").getString();
        drawButton(g,left+CONTENT_X,top+44,100,archive,within(mx,my,left+CONTENT_X,top+44,100,BUTTON_HEIGHT));
        drawButton(g,left+CONTENT_X+105,top+44,100,journey,within(mx,my,left+CONTENT_X+105,top+44,100,BUTTON_HEIGHT));
        if (chronicle == null || chronicle.pages() == 1) return;
        VillageUiTheme.drawButton(g,font,left+422,top+44,24,BUTTON_HEIGHT,"‹",chronicle.page() > 1,
                within(mx,my,left+422,top+44,24,BUTTON_HEIGHT),false);
        VillageUiTheme.drawButton(g,font,left+451,top+44,24,BUTTON_HEIGHT,"›",chronicle.page() < chronicle.pages(),
                within(mx,my,left+451,top+44,24,BUTTON_HEIGHT),false);
    }

    private boolean handleChronicleControl(int mx, int my, int left, int top) {
        if (within(mx,my,left+CONTENT_X,top+44,100,BUTTON_HEIGHT)) {
            openSection(Section.QUESTS);
            questFilter = QUEST_FILTERS.length-1;
            scrollOffset = questDetailScroll = 0;
        } else if (within(mx,my,left+CONTENT_X+105,top+44,100,BUTTON_HEIGHT)) {
            openSection(Section.JOURNEY);
            selectJourneyPath(JourneyPayload.Path.EXPLORER);
        } else if (chronicle != null && chronicle.page() > 1 && within(mx,my,left+422,top+44,24,BUTTON_HEIGHT)) {
            UiNavigation.open(Target.CHRONICLE_PAGE,chronicle.page()-1);
        } else if (chronicle != null && chronicle.page() < chronicle.pages() && within(mx,my,left+451,top+44,24,BUTTON_HEIGHT)) {
            UiNavigation.open(Target.CHRONICLE_PAGE,chronicle.page()+1);
        } else return false;
        playClick();
        return true;
    }

    private void openWorld(WorldPage next) {
        openSection(Section.WORLD);
        if (next == WorldPage.PROSPERITY) {
            openProsperity();
            return;
        }
        if (worldPage == next) return;
        UiNavigation.left(this);
        worldPages.put(worldPage, pageState());
        worldPage = next;
        restorePage(worldPages.get(next));
    }

    public void updateData(JournalScreenData data) {
        this.data = data;
        if (data!=null) de.quest.client.config.QuestTrackerFocus.current().reconcile(data.activeTitles());
        if (worldPage == WorldPage.KINGDOM && data.realms.isEmpty()) {
            if (section == Section.WORLD) openWorld(WorldPage.VILLAGES);
            else {
                worldPage = WorldPage.VILLAGES;
                var previous = worldPages.get(worldPage);
                if (previous == null) sections.remove(Section.WORLD);
                else sections.put(Section.WORLD, previous);
            }
        }
        pendingCancelAction = -1;
        if (!expandedCardId.isEmpty()) ensureExpandedCard();
    }

    @Override
    protected void init() {
        if (!UiTestTour.active() && GameplayStats.offer()) statsOffer = true;
        this.closeNotified = false;
        pendingCancelAction = -1;
        this.atlasDragging = false;
        this.atlasHoveredNode = -1;
        if (!initialized) {
            initialized = true;
            ensureExpandedCard();
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent key) {
        if (section == Section.JOURNEY) {
            if (key.key() == InputConstants.KEY_LEFT || key.key() == InputConstants.KEY_RIGHT) {
                var paths = JourneyPayload.Path.values();
                int step = key.key() == InputConstants.KEY_LEFT ? -1 : 1;
                selectJourneyPath(paths[Math.floorMod(journeyPath.ordinal() + step, paths.length)]);
                return true;
            }
            if (key.key() == InputConstants.KEY_UP || key.key() == InputConstants.KEY_DOWN) {
                scrollJourney(key.key() == InputConstants.KEY_DOWN ? 26 : -26);
                return true;
            }
            if (key.key() == InputConstants.KEY_PAGEUP || key.key() == InputConstants.KEY_PAGEDOWN) {
                scrollJourney(key.key() == InputConstants.KEY_PAGEDOWN ? 140 : -140);
                return true;
            }
        }
        if (section==Section.QUESTS && (key.key()==InputConstants.KEY_UP || key.key()==InputConstants.KEY_DOWN)) {
            var cards=filteredQuests();
            if (!cards.isEmpty()) {
                int index=cards.indexOf(selectedQuest(cards));
                index=Math.clamp(index+(key.key()==InputConstants.KEY_UP?-1:1),0,cards.size()-1);
                selectQuest(cards.get(index));
                scrollOffset=Math.clamp(scrollOffset,Math.max(0,(index+1)*QUEST_LIST_ROW-QUEST_LIST_HEIGHT),index*QUEST_LIST_ROW);
                return true;
            }
        }
        if (section==Section.QUESTS && (key.key()==InputConstants.KEY_RETURN || key.key()==InputConstants.KEY_NUMPADENTER)) {
            var selected=selectedQuest(filteredQuests());
            if (selected!=null && selected.cancelAction()>=0 && isExpedition(selected)) {
                openJournalDetail(selected.cancelAction(),selected.id());
                return true;
            }
        }
        if (section==Section.QUESTS && (key.key()==InputConstants.KEY_PAGEUP || key.key()==InputConstants.KEY_PAGEDOWN)) {
            int delta=key.key()==InputConstants.KEY_PAGEDOWN?90:-90;
            questDetailScroll=Math.clamp(questDetailScroll+delta,0,questDetailLimit);
            return true;
        }
        if (section == Section.WORLD && (key.key() == InputConstants.KEY_LEFT || key.key() == InputConstants.KEY_RIGHT)) {
            var pages = availableWorldPages().stream().filter(page -> page != WorldPage.PROSPERITY).toList();
            int direction = key.key() == InputConstants.KEY_RIGHT ? 1 : -1;
            openWorld(pages.get(Math.floorMod(pages.indexOf(worldPage) + direction, pages.size())));
            return true;
        }
        if ((section == Section.WORLD || section == Section.CHRONICLE) && handleNetworkCardKey(key)) return true;
        if (this.minecraft != null && this.minecraft.options.keyInventory.matches(key)) {
            onClose();
            return true;
        }
        return super.keyPressed(key);
    }

    private boolean handleNetworkCardKey(KeyEvent key) {
        if (key.key() == InputConstants.KEY_PAGEUP || key.key() == InputConstants.KEY_PAGEDOWN) {
            int page = CONTENT_BOTTOM - contentTop();
            scrollOffset += key.key() == InputConstants.KEY_PAGEDOWN ? page - 24 : 24 - page;
            clampScroll();
            return true;
        }
        if (key.key() != InputConstants.KEY_TAB && key.key() != InputConstants.KEY_RETURN
                && key.key() != InputConstants.KEY_NUMPADENTER) return false;
        var cards = cardsForSection();
        int selected = -1;
        for (int i = 0; i < cards.size(); i++) {
            if (cards.get(i).id().equals(focusedNetworkCard)) { selected = i; break; }
        }
        if (key.key() != InputConstants.KEY_TAB) {
            if (selected < 0) return false;
            var card = cards.get(selected);
            if (card.id().equals("council_distinction")) UiTestTour.send(new JournalActionPayload(card.cancelAction()));
            else expandedCardId = card.id().equals(expandedCardId) ? "" : card.id();
            playClick();
        } else {
            if (cards.isEmpty()) return false;
            int step = key.hasShiftDown() ? -1 : 1;
            if (selected < 0 && step < 0) selected = 0;
            selected = Math.floorMod(selected + step, cards.size());
            focusedNetworkCard = cards.get(selected).id();
        }
        int rowStart = 0;
        for (int i = 0; i < selected; i++) rowStart += cardHeight(cards.get(i), cardWidth()) + CARD_GAP;
        int rowEnd = rowStart + 30;
        int page = CONTENT_BOTTOM - contentTop();
        if (rowStart < scrollOffset) scrollOffset = rowStart;
        if (rowEnd > scrollOffset + page) scrollOffset = rowEnd - page;
        return true;
    }

    @Override
    public void onClose() {
        if (returnToJourney && section == Section.QUESTS) {
            returnToJourney = false;
            openSection(Section.JOURNEY);
            return;
        }
        if (!this.closeNotified) {
            this.closeNotified = true;
            sendJournalClose();
        }
        super.onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        VillageUiTheme.drawScreenShade(graphics, width, height);
        int uiMouseX = responsiveMouseX(mouseX, WINDOW_WIDTH, WINDOW_HEIGHT);
        int uiMouseY = responsiveMouseY(mouseY, WINDOW_WIDTH, WINDOW_HEIGHT);
        float panelScale = beginResponsivePanel(graphics, WINDOW_WIDTH, WINDOW_HEIGHT);
        try {
            int left = (width - WINDOW_WIDTH) / 2;
            int top = (height - WINDOW_HEIGHT) / 2;
            VillageUiTheme.drawPanelShadow(graphics, left, top, WINDOW_WIDTH, WINDOW_HEIGHT);
            if (section == Section.ATLAS) {
                drawAtlas(graphics, left, top, uiMouseX, uiMouseY);
            } else {
                drawJournalBackground(graphics, left, top);
                drawHeader(graphics, left, top);
                drawTabs(graphics, left, top, uiMouseX, uiMouseY);
                if (section == Section.WORLD) drawNetworkTabs(graphics, left, top, uiMouseX, uiMouseY);
                if (section == Section.CHRONICLE) drawChronicleControls(graphics, left, top, uiMouseX, uiMouseY);
                if (section == Section.JOURNEY) drawJourney(graphics, left, top, uiMouseX, uiMouseY);
                else drawCards(graphics, left, top, uiMouseX, uiMouseY);
                drawFooterButtons(graphics, left, top, uiMouseX, uiMouseY);
            }
            super.render(graphics, uiMouseX, uiMouseY, delta);
            drawSettingsGear(graphics, left, top, uiMouseX, uiMouseY);

            if (shouldShowQuestMasterTutorial()) {
                var target = homeQuestMasterTarget(left, top);
                TutorialHintRenderer.drawHint(
                        graphics, font,
                        Component.translatable("screen.village-quest.journal.active.questmaster_button_tutorial"),
                        width, height, target.x(), target.y(), target.width(), target.height(),
                        TutorialHintRenderer.Placement.ABOVE, true,
                        (int) Math.round(Math.sin(System.currentTimeMillis() / 180.0d) * 2.0d)
                );
            }
            if (statsOffer) drawStatsOffer(graphics, uiMouseX, uiMouseY);
        } finally {
            endResponsivePanel(graphics, panelScale);
        }
    }

    private void drawStatsOffer(GuiGraphics g, int mx, int my) {
        int x = (width - STATS_WIDTH) / 2, y = (height - STATS_HEIGHT) / 2;
        VillageUiTheme.drawPanelShadow(g, x, y, STATS_WIDTH, STATS_HEIGHT);
        VillageUiTheme.drawPaper(g, x, y, STATS_WIDTH, STATS_HEIGHT);
        g.fill(x-2,y-2,x+STATS_WIDTH+2,y+2,0xFF604125);
        g.fill(x-2,y+STATS_HEIGHT-2,x+STATS_WIDTH+2,y+STATS_HEIGHT+2,0xFF604125);
        g.fill(x-2,y+2,x+2,y+STATS_HEIGHT-2,0xFF604125);
        g.fill(x+STATS_WIDTH-2,y+2,x+STATS_WIDTH+2,y+STATS_HEIGHT-2,0xFF604125);
        VillageUiTheme.drawStringScaled(g, font, Component.translatable("screen.village-quest.stats.title").getString(),
                x + 12, y + 10, INK, 1);
        VillageUiTheme.drawWrappedScaled(g, font, Component.translatable(GameplayStats.localMode() ? "screen.village-quest.stats.description.local" : "screen.village-quest.stats.description").getString(),
                x + 12, y + 26, STATS_WIDTH - 24, INK, .85f, 5);
        for (int i = 0; i < 2; i++) {
            int bx = x + 12 + i * 132;
            String label = Component.translatable(i == 0 ? "screen.village-quest.stats.review" : "screen.village-quest.stats.no").getString();
            VillageUiTheme.drawButton(g, font, bx, y + 75, 128, 21, label, true, within(mx, my, bx, y + 75, 128, 21), false);
        }
    }

    void drawJourneyTitle(GuiGraphics graphics, int left, int top) {
        JournalV3Visuals.title(graphics, font, title.getString(), left + 174, top + 3, 172);
    }

    boolean journeyHasCompactFooter() { return true; }

    private void drawHeader(GuiGraphics graphics, int left, int top) {
        graphics.enableScissor(left,top,left+WINDOW_WIDTH,top+43);
        try {
            if (section == Section.JOURNEY) drawJourneyTitle(graphics,left,top);
            else JournalV3Visuals.title(graphics,font,title.getString(),left+174,top+3,172);
        } finally {
            graphics.disableScissor();
        }
        String sectionText = Component.translatable(section.key).getString();
        if (section == Section.GUIDE)
            JournalV3Visuals.heading(graphics,font,sectionText,left+CONTENT_X+7,top+CONTENT_Y+8,240,1.08f,INK);
        VillageUiTheme.drawWalletStrip(graphics, font, left, top, WINDOW_WIDTH, data.currencyBalance,
                HEADER_WALLET_RIGHT_INSET, HEADER_WALLET_TOP);
    }

    private static final Section[] NAV_SECTIONS = {Section.OVERVIEW,Section.QUESTS,Section.JOURNEY,Section.WORLD,Section.ATLAS};
    private static final List<Section> NAV_LINKS = List.of(Section.CHRONICLE,Section.GUIDE);
    private void drawTabs(GuiGraphics g, int left, int top, int mouseX, int mouseY) {
        for(int i=0;i<NAV_SECTIONS.length;i++) {
            int x=left+TAB_X+i*(TAB_WIDTH+TAB_GAP),y=top+TAB_Y;
            boolean selected=NAV_SECTIONS[i]==section;
            boolean hover=within(mouseX,mouseY,x,y,TAB_WIDTH,TAB_HEIGHT);
            VillageUiTheme.drawTab(g,x,y,TAB_WIDTH,TAB_HEIGHT,selected,hover);
            if (!selected) {
                g.fill(x+2,y+2,x+TAB_WIDTH-2,y+TAB_HEIGHT-2,hover?0x8c61452f:0xb04b3526);
                g.fill(x+3,y+1,x+TAB_WIDTH-3,y+2,hover?0xffad8659:0xff866445);
            }
            boolean guided = NAV_SECTIONS[i] == Section.QUESTS && !selected && !data.activeQuests.isEmpty();
            int badgeSpace = guided ? 6 : 0;
            JournalV3Visuals.sprite(g,NAV_SECTIONS[i].icon,x+5+badgeSpace,y+2,13,13);
            String label=Component.translatable(NAV_SECTIONS[i].key).getString();
            float labelScale=Math.min(.86f,(TAB_WIDTH-24f-badgeSpace)/Math.max(1,font.width(label)));
            VillageUiTheme.drawStringScaled(g,font,label,x+20+badgeSpace,y+5,selected?VillageUiTheme.LIGHT_TEXT:0xfff5e1c4,labelScale);
            if (guided) de.quest.client.ui.QuestGuidance.frame(g,x,y,TAB_WIDTH,TAB_HEIGHT);
            if(hover)g.setTooltipForNextFrame(font,Component.literal(label),mouseX,mouseY);
        }
        for (int i=0;i<NAV_LINKS.size();i++) {
            var link=NAV_LINKS.get(i);
            int x=left+tabLinkX(i),y=top+TAB_Y;
            boolean hover=within(mouseX,mouseY,x,y,TAB_LINK_WIDTH,TAB_HEIGHT);
            VillageUiTheme.drawTab(g,x,y,TAB_LINK_WIDTH,TAB_HEIGHT,section==link,hover);
            JournalV3Visuals.sprite(g,link.icon,x+6,y+2,13,13);
            if (hover) g.setTooltipForNextFrame(font,Component.translatable(link.key),mouseX,mouseY);
        }
    }

    private static int tabLinkX(int link) {
        return TAB_X + NAV_SECTIONS.length * (TAB_WIDTH+TAB_GAP) + link*(TAB_LINK_WIDTH+TAB_GAP);
    }

    private static String journeyText(String key) {
        return Component.translatable("screen.village-quest.journal.journey." + key).getString();
    }

    private record JourneyDetail(JourneyChapters.Chapter chapter, String id) {}
    private record JourneyCardLayout(JourneyChapters.Section section, JourneyPayload.Node node, int y, int height,
                                     int titleHeight, int actionY, boolean expandable, boolean expanded) {}
    record JourneyProgress(int done, int total) {}

    static JourneyProgress journeyProgress(List<JourneyPayload.Node> rows) {
        int done = 0, total = 0;
        for (var row : rows) {
            if (row.repeatable()) continue;
            total++;
            if (row.status() == JourneyPayload.Status.COMPLETED) done++;
        }
        return new JourneyProgress(done, total);
    }

    private List<JourneyPayload.Node> journeyRows() {
        if (journey == null) return List.of();
        var rows = new ArrayList<JourneyPayload.Node>();
        for (boolean repeatable : new boolean[]{false, true})
            for (var row : journey.nodes())
                if (row.path() == journeyPath && row.repeatable() == repeatable) rows.add(row);
        return List.copyOf(rows);
    }

    private static boolean journeyCanOpen(JourneyPayload.Node node) {
        return node.journalAction() >= 0 || !node.questId().isEmpty();
    }

    private static boolean journeyHasRequirements(JourneyPayload.Node node) {
        return !node.requirements().equals(Component.empty());
    }

    private int journeyStep(float scale) {
        return Math.max(7, Math.round((font.lineHeight + 2) * scale));
    }

    private int journeyTextHeight(Component text, int width, float scale) {
        return VillageUiTheme.wrapScaledLines(font, text.getString(), width, scale).size() * journeyStep(scale);
    }

    private List<JourneyCardLayout> journeyLayout(List<JourneyPayload.Node> rows) {
        var cards = new ArrayList<JourneyCardLayout>();
        int y = 0;
        var open = openJourneyChapters();
        for (var group : JourneyChapters.sections(journeyPath, rows)) {
            cards.add(new JourneyCardLayout(group, null, y, JOURNEY_GROUP_HEIGHT, 0, 0, false, false));
            y += JOURNEY_GROUP_HEIGHT + JOURNEY_GAP;
            if (!open.contains(group.chapter())) continue;
            if (group.rows().isEmpty()) {
                var hint = Component.translatable("screen.village-quest.journal.journey."
                        + (rows.isEmpty() ? "empty"
                        : rows.stream().anyMatch(row -> !row.repeatable() && row.status() != JourneyPayload.Status.COMPLETED)
                                ? "no_next_steps" : "no_open_milestones"));
                cards.add(new JourneyCardLayout(group, new JourneyPayload.Node(journeyPath, JourneyPayload.Status.UNKNOWN,
                        Component.empty(), hint), y, 22, 0, 0, false, false));
                y += 22 + JOURNEY_GAP;
                continue;
            }
            for (var node : group.rows()) {
                int titleHeight = Math.max(journeyStep(1), journeyTextHeight(node.title(), JOURNEY_CARD_WIDTH - 167, 1));
                int bodyHeight = node.hint().equals(Component.empty()) ? 0
                        : journeyTextHeight(node.hint(), JOURNEY_CARD_WIDTH - 170, JOURNEY_BODY_SCALE);
                boolean expandable = journeyHasRequirements(node);
                var selection = new JourneyDetail(group.chapter(), node.id());
                boolean expanded = expandable && selection.equals(journeyExpanded.get(journeyPath));
                int detail = expanded ? 8 + journeyTextHeight(node.requirements(), JOURNEY_CARD_WIDTH - 46, JOURNEY_BODY_SCALE) : 0;
                int base = Math.max(journeyCanOpen(node) || expandable ? 33 : 25, 10 + titleHeight + bodyHeight);
                cards.add(new JourneyCardLayout(group, node, y, base + detail, titleHeight, 16, expandable, expanded));
                y += base + detail + JOURNEY_GAP;
            }
        }
        return List.copyOf(cards);
    }

    private java.util.EnumSet<JourneyChapters.Chapter> openJourneyChapters() {
        return journeyChapters.computeIfAbsent(journeyPath, ignored -> java.util.EnumSet.of(JourneyChapters.Chapter.NEXT));
    }

    private static int journeyTabWidth() {
        return (CONTENT_WIDTH - JOURNEY_GAP * (JourneyPayload.Path.values().length - 1)) / JourneyPayload.Path.values().length;
    }

    void drawJourney(GuiGraphics g, int left, int top, int mx, int my) {
        int x = left + CONTENT_X;
        int tabWidth = journeyTabWidth();
        for (var path : JourneyPayload.Path.values()) {
            int tabX = x + path.ordinal() * (tabWidth + JOURNEY_GAP), tabY = top + JOURNEY_TAB_Y;
            String id = path.name().toLowerCase(java.util.Locale.ROOT);
            boolean hover = within(mx, my, tabX, tabY, tabWidth, JOURNEY_TAB_HEIGHT);
            String label = journeyText("tab." + id);
            VillageUiTheme.drawNavigationTab(g, font, tabX, tabY, tabWidth, JOURNEY_TAB_HEIGHT, label,
                    true, hover, path == journeyPath);
            if (hover) g.setTooltipForNextFrame(font, Component.literal(journeyText("path." + id)), mx, my);
        }
        var rows = journeyRows();
        drawJourneyHeader(g, x, top, journeyProgress(rows));
        int viewport = JOURNEY_BOTTOM - JOURNEY_TOP;
        var cards = journeyLayout(rows);
        int height = cards.isEmpty() ? 0 : cards.getLast().y() + cards.getLast().height();
        journeyScrollMax = Math.max(0, height - viewport);
        if (journey!=null) scrollJourney(0);
        int origin = top + JOURNEY_TOP - journeyScroll;
        g.enableScissor(x, top + JOURNEY_TOP, x + CONTENT_WIDTH, top + JOURNEY_BOTTOM);
        try {
            for (var card : cards) {
                int y = origin + card.y();
                if (y + card.height() <= top + JOURNEY_TOP || y >= top + JOURNEY_BOTTOM) continue;
                if (card.node() == null) drawJourneyChapter(g, card.section(), x, y, mx, my, top);
                else drawJourneyCard(g, card, x, y, top, mx, my);
            }
        } finally {
            g.disableScissor();
        }
        VillageUiTheme.drawScrollBar(g, x + CONTENT_WIDTH - 4, top + JOURNEY_TOP, viewport, viewport,
                height, journeyScroll, journeyScrollMax);
    }

    private void drawJourneyChapter(GuiGraphics g, JourneyChapters.Section section, int x, int y, int mx, int my, int top) {
        boolean open = openJourneyChapters().contains(section.chapter());
        boolean visible = journeyLineVisible(y+4,.95f,top);
        boolean hover = visible && my >= top + JOURNEY_TOP && my < top + JOURNEY_BOTTOM
                && within(mx, my, x + 3, y, CONTENT_WIDTH - 13, JOURNEY_GROUP_HEIGHT);
        JournalV3Visuals.paper(g, x + 3, y, CONTENT_WIDTH - 13, JOURNEY_GROUP_HEIGHT);
        if (section.chapter()==JourneyChapters.Chapter.NEXT && open)
            g.fill(x+6,y+2,x+CONTENT_WIDTH-13,y+JOURNEY_GROUP_HEIGHT-2,0x19538779);
        if (open || hover) g.fill(x + 4, y + 2, x + 7, y + JOURNEY_GROUP_HEIGHT - 2, open ? TEAL : GOLD);
        if (!visible) return;
        String label = (open ? "▼ " : "▶ ") + journeyText(section.chapter().key());
        JournalV3Visuals.heading(g, font, label, x + 12, y + 4, CONTENT_WIDTH - 121, .95f, INK);
        if (section.total() > 0) {
            String count = section.chapter() == JourneyChapters.Chapter.COMPLETED
                    ? Integer.toString(section.done()) : section.done() + " / " + section.total();
            VillageUiTheme.drawStringScaled(g, font, count, x + CONTENT_WIDTH - 22 - font.width(count)*.9f, y + 4, BODY, .9f);
        }
    }

    private void drawJourneyHeader(GuiGraphics g, int x, int top, JourneyProgress progress) {
        int y = top + 67;
        String path = journeyPath.name().toLowerCase(java.util.Locale.ROOT);
        var count = Component.translatable("screen.village-quest.journal.journey.count", progress.done(), progress.total()).getString();
        int countWidth = (int)Math.ceil(font.width(count) * .85f);
        JournalV3Visuals.heading(g, font, journeyText("path." + path), x + 12, y + 4,
                CONTENT_WIDTH - countWidth - 34, 1.05f, INK);
        VillageUiTheme.drawStringScaled(g, font, count, x + CONTENT_WIDTH - countWidth - 12, y + 5, BODY, .85f);
        VillageUiTheme.drawStringScaled(g, font, compact(journeyText("description." + path),CONTENT_WIDTH-24,.9f),
                x + 12, y + 16, BODY, .9f);
        int track = CONTENT_WIDTH - 24;
        g.fill(x + 12, y + 28, x + 12 + track, y + 31, 0xFF9C754C);
        int filled = progress.total() == 0 ? 0 : track * progress.done() / progress.total();
        if (filled > 0) g.fill(x + 12, y + 28, x + 12 + filled, y + 31, TEAL);
    }

    private boolean journeyLineVisible(int y,float scale,int top) {
        return y>=top+JOURNEY_TOP && y+font.lineHeight*scale<=top+JOURNEY_BOTTOM;
    }

    private void drawJourneyLines(GuiGraphics g,String text,int x,int y,int width,int color,float scale,int top) {
        for (String line : VillageUiTheme.wrapScaledLines(font,text,width,scale)) {
            if (journeyLineVisible(y,scale,top)) VillageUiTheme.drawStringScaled(g,font,line,x,y,color,scale);
            y+=journeyStep(scale);
        }
    }

    private void drawJourneyCard(GuiGraphics g, JourneyCardLayout card, int x, int y, int top, int mx, int my) {
        var node = card.node();
        int cardX = x + JOURNEY_CARD_X;
        if (node.title().equals(Component.empty())) {
            drawJourneyLines(g,node.hint().getString(),cardX,y+4,JOURNEY_CARD_WIDTH-12,MUTED,.94f,top);
            return;
        }
        int tone = switch (node.status()) {
            case COMPLETED -> 0xFF386245;
            case ACTIVE -> 0xFF166A66;
            case AVAILABLE, READY -> 0xFF805112;
            case PAUSED -> 0xFF804639;
            case LOCKED, UNKNOWN -> 0xFF65534C;
        };
        JournalV3Visuals.paper(g, cardX, y, JOURNEY_CARD_WIDTH, card.height());
        g.fill(cardX + 1, y + 3, cardX + 3, y + card.height() - 3, 0x8c000000 | (tone & 0x00ffffff));
        drawJourneyMarker(g, node.status(), x + 3, y + 5, tone);
        JourneyIllustrations.milestone(g, node, cardX + 7, y + 6);
        int textX = cardX + 32;
        drawJourneyLines(g,node.title().getString(),textX,y+6,JOURNEY_CARD_WIDTH-167,INK,1,top);
        int right = cardX + JOURNEY_CARD_WIDTH - 7;
        String state = journeyText("status." + node.status().name().toLowerCase(java.util.Locale.ROOT));
        float stateScale = Math.min(.86f, 105f / Math.max(1, font.width(state)));
        int stateWidth = (int)(font.width(state) * stateScale);
        if (journeyLineVisible(y+5,stateScale,top))
            VillageUiTheme.drawStringScaled(g, font, state, right - stateWidth, y + 5, tone, stateScale);
        int hintY = y + 6 + card.titleHeight();
        int hintWidth = JOURNEY_CARD_WIDTH - 170;
        drawJourneyLines(g,node.hint().getString(),textX,hintY,hintWidth,BODY,JOURNEY_BODY_SCALE,top);
        int buttonY = y + card.actionY();
        boolean inViewport = my >= top + JOURNEY_TOP && my < top + JOURNEY_BOTTOM;
        boolean actionVisible=buttonY>=top+JOURNEY_TOP && buttonY+13<=top+JOURNEY_BOTTOM;
        if (card.expandable() && actionVisible) {
            boolean hover = inViewport && within(mx, my, right - 16, buttonY, 16, 13);
            JournalV3Visuals.secondary(g,font,"",right-16,buttonY,16,13,hover);
            String arrow=card.expanded()?"▲":"▼";
            VillageUiTheme.drawStringScaled(g,font,arrow,right-8-font.width(arrow)*.4f,buttonY+3,INK,.8f);
            if (hover) g.setTooltipForNextFrame(font, Component.literal(journeyText(card.expanded()
                    ? "hide_requirements" : journeyHasRequirements(node) ? "requirements" : "read_step")), mx, my);
        }
        if (journeyCanOpen(node) && actionVisible) {
            int buttonX = right - 124;
            String label = journeyText(node.questId().startsWith(JourneyPayload.ARCHIVE) ? "archive" : "open");
            VillageUiTheme.drawButton(g,font,buttonX,buttonY,106,13,label,true,
                    inViewport && within(mx,my,buttonX,buttonY,106,13),false);
        }
        if (card.expanded()) {
            int detailY = y+card.height()-5-journeyTextHeight(node.requirements(),JOURNEY_CARD_WIDTH-46,JOURNEY_BODY_SCALE);
            g.fill(textX, detailY - 2, cardX + JOURNEY_CARD_WIDTH - 11, detailY - 1, 0xFFC2A06A);
            drawJourneyLines(g,node.requirements().getString(),textX+3,detailY,
                    JOURNEY_CARD_WIDTH-46,BODY,JOURNEY_BODY_SCALE,top);
        }
    }

    private static void drawJourneyMarker(GuiGraphics g, JourneyPayload.Status status, int x, int y, int tone) {
        g.fill(x + 2, y, x + 10, y + 13, tone);
        g.fill(x, y + 2, x + 12, y + 11, tone);
        int ink = 0xFFFFEDC0;
        switch (status) {
            case COMPLETED -> drawCheck(g, x + 3, y + 4);
            case LOCKED -> drawLock(g, x + 3, y + 2);
            case PAUSED -> {
                g.fill(x + 3, y + 3, x + 5, y + 10, ink);
                g.fill(x + 7, y + 3, x + 9, y + 10, ink);
            }
            case READY -> {
                g.fill(x + 3, y + 3, x + 9, y + 5, ink);
                g.fill(x + 5, y + 5, x + 7, y + 10, ink);
            }
            case AVAILABLE -> {
                g.fill(x + 5, y + 3, x + 7, y + 10, ink);
                g.fill(x + 3, y + 5, x + 9, y + 7, ink);
            }
            case ACTIVE -> {
                g.fill(x + 4, y + 3, x + 8, y + 4, ink);
                g.fill(x + 4, y + 9, x + 8, y + 10, ink);
                g.fill(x + 3, y + 4, x + 4, y + 9, ink);
                g.fill(x + 8, y + 4, x + 9, y + 9, ink);
                g.fill(x + 5, y + 4, x + 6, y + 7, ink);
                g.fill(x + 6, y + 6, x + 8, y + 7, ink);
            }
            case UNKNOWN -> {
                g.fill(x + 4, y + 3, x + 8, y + 4, ink);
                g.fill(x + 7, y + 4, x + 8, y + 6, ink);
                g.fill(x + 5, y + 6, x + 7, y + 7, ink);
                g.fill(x + 5, y + 9, x + 6, y + 10, ink);
            }
        }
    }

    private void scrollJourney(int delta) {
        int previous=journeyScroll;
        journeyScroll = Math.clamp(journeyScroll + delta, 0, journeyScrollMax);
        journeyPathScroll[journeyPath.ordinal()] = journeyScroll;
        if (journeyScroll!=previous) rememberJourney();
    }

    private void selectJourneyPath(JourneyPayload.Path path) {
        if (journeyPath == path) return;
        journeyPath = path;
        journeyScroll = journeyPathScroll[path.ordinal()];
        rememberJourney();
    }

    private boolean handleJourneyClick(int mx, int my, int left, int top) {
        int x = left + CONTENT_X;
        int tabWidth = journeyTabWidth();
        for (var path : JourneyPayload.Path.values()) {
            if (within(mx, my, x + path.ordinal() * (tabWidth + JOURNEY_GAP), top + JOURNEY_TAB_Y, tabWidth, JOURNEY_TAB_HEIGHT)) {
                selectJourneyPath(path);
                playClick();
                return true;
            }
        }
        if (!within(mx, my, x, top + JOURNEY_TOP, CONTENT_WIDTH, JOURNEY_BOTTOM - JOURNEY_TOP)) return false;
        int origin = top + JOURNEY_TOP - journeyScroll;
        int cardX = x + JOURNEY_CARD_X;
        int right = cardX + JOURNEY_CARD_WIDTH - 7;
        for (var card : journeyLayout(journeyRows())) {
            var node = card.node();
            if (node == null) {
                if (!journeyLineVisible(origin+card.y()+4,.95f,top)) continue;
                if (!within(mx, my, x + 3, origin + card.y(), CONTENT_WIDTH - 13, JOURNEY_GROUP_HEIGHT)) continue;
                var chapter = card.section().chapter();
                if (openJourneyChapters().remove(chapter)) {
                    var expanded = journeyExpanded.get(journeyPath);
                    if (expanded != null && expanded.chapter() == chapter) journeyExpanded.remove(journeyPath);
                } else openJourneyChapters().add(chapter);
                rememberJourney();
                playClick();
                return true;
            }
            int actionY = origin + card.y() + card.actionY();
            if (actionY<top+JOURNEY_TOP || actionY+13>top+JOURNEY_BOTTOM) continue;
            if (card.expandable() && within(mx, my, right - 16, actionY, 16, 13)) {
                if (card.expanded()) journeyExpanded.remove(journeyPath);
                else journeyExpanded.put(journeyPath, new JourneyDetail(card.section().chapter(), node.id()));
                playClick();
                return true;
            }
            if (journeyCanOpen(node) && within(mx, my, right - 124, actionY, 106, 13)) {
                if (node.journalAction() >= 0) {
                    openJournalDetail(node.journalAction(), node.id());
                    playClick();
                } else openJourneyQuest(node.questId());
                return true;
            }
        }
        return true;
    }

    private void openJourneyQuest(String id) {
        if (id.equals("questmaster")) {
            summonQuestMasterFromJournal();
            return;
        }
        boolean archived = id.startsWith(JourneyPayload.ARCHIVE);
        if (archived) id = id.substring(JourneyPayload.ARCHIVE.length());
        int previousFilter = questFilter;
        openSection(Section.QUESTS);
        questFilter = archived ? QUEST_FILTERS.length - 1 : 0;
        var cards = filteredQuests();
        for (int row = 0; row < cards.size(); row++) {
            var card = cards.get(row);
            if (!card.id().equals(id)) continue;
            selectQuest(card);
            returnToJourney = true;
            scrollOffset = Math.max(0, (row + 1) * QUEST_LIST_ROW - QUEST_LIST_HEIGHT);
            playClick();
            return;
        }
        questFilter = previousFilter;
        openSection(Section.JOURNEY);
    }

    private void drawAtlas(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        graphics.fill(left+12,top+22,left+WINDOW_WIDTH-12,top+WINDOW_HEIGHT-14,VillageUiTheme.WOOD);
        if (atlasPage == AtlasPage.TRUST) {
            JournalV3Visuals.paper(graphics, left + ATLAS_MAP_X, top + 38, ATLAS_MAP_WIDTH, 222);
        } else {
            JournalV3Visuals.paper(graphics,left+101,top+38,401,222);
        }
        ensureAtlasInitialized();
        startAtlasIntroIfNeeded();
        if (!atlasIntroVisible) {
            startAtlasHintIfNeeded();
        }
        List<AtlasNode> nodes = atlasNodes();
        if (atlasPage == AtlasPage.TRUST) {
            atlasDragging = false;
            drawTrustRoster(graphics, left, top, mouseX, mouseY, nodes);
            drawSharedOuterFrame(graphics, left, top);
            String atlasTitle = Component.translatable("screen.village-quest.guild_atlas.title").getString();
            JournalV3Visuals.title(graphics,font,atlasTitle,left+174,top+3,172);
            drawTabs(graphics, left, top, mouseX, mouseY);
            drawAtlasPageTabs(graphics, left, top, mouseX, mouseY);
            drawAtlasFooter(graphics, left, top, mouseX, mouseY);
            if (atlasIntroVisible) {
                drawAtlasIntro(graphics, left, top, mouseX, mouseY, nodes);
            }
            return;
        }
        boolean moving = atlasDragging && atlasDragDistance > 2.0;
        int hovered = moving ? -1 : atlasNodeAt(mouseX, mouseY, left, top, nodes);
        AtlasDetailPlacement previousDetail = atlasDetailPlacement(left, top, nodes, atlasHoveredNode);
        if (hovered >= 0) {
            atlasHoveredNode = hovered;
        } else if (moving || previousDetail == null || !within(mouseX, mouseY,
                previousDetail.x(), previousDetail.y(), ATLAS_DETAIL_WIDTH, atlasDetailHeight(nodes.get(atlasHoveredNode)))) {
            atlasHoveredNode = -1;
        }
        AtlasDetailPlacement detail = atlasDetailPlacement(left, top, nodes, atlasHoveredNode);

        var viewport = atlasViewport(left, top);
        graphics.blitRegion(atlasPage.texture, viewport.x(), viewport.y(), viewport.right(), viewport.bottom(),
                viewport.u(viewport.x()), viewport.u(viewport.right()), viewport.v(viewport.y()), viewport.v(viewport.bottom()));
        drawAtlasFog(graphics, viewport, nodes);
        var pose = graphics.pose();
        var clip = viewport.markerScissor(pose);
        pose.pushMatrix().identity();
        try {
            graphics.enableScissor(clip.left(), clip.top(), clip.right(), clip.bottom());
        } finally {
            pose.popMatrix();
        }
        try {
            for (int i = 0; i < nodes.size(); i++) {
                AtlasNode node = nodes.get(i);
                int centerX = viewport.markerX(node.landmark().x());
                int centerY = viewport.markerY(node.landmark().y());
                if (centerX < viewport.x() - ATLAS_MARKER_SIZE || centerX > viewport.right() + ATLAS_MARKER_SIZE
                        || centerY < viewport.y() - ATLAS_MARKER_SIZE || centerY > viewport.bottom() + ATLAS_MARKER_SIZE)
                    continue;
                drawAtlasMarker(graphics, node, centerX, centerY, i == hovered || i == atlasHoveredNode);
            }
        } finally {
            graphics.disableScissor();
        }

        drawSharedOuterFrame(graphics, left, top);
        String atlasTitle = Component.translatable("screen.village-quest.guild_atlas.title").getString();
        JournalV3Visuals.title(graphics,font,atlasTitle,left+174,top+3,172);
        drawTabs(graphics, left, top, mouseX, mouseY);
        drawAtlasPageTabs(graphics, left, top, mouseX, mouseY);
        drawAtlasCurrentButton(graphics, left, top, mouseX, mouseY);
        drawAtlasDetail(graphics, nodes, detail);
        drawAtlasFooter(graphics, left, top, mouseX, mouseY);
        if (atlasIntroVisible) {
            drawAtlasIntro(graphics, left, top, mouseX, mouseY, nodes);
        }
    }

    private void drawAtlasPageTabs(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        int[] widths = {40, 65, 57};
        int x = left + 320;
        AtlasPage[] pages = AtlasPage.values();
        for (int i = 0; i < pages.length; i++) {
            AtlasPage page = pages[i];
            boolean hovered = within(mouseX, mouseY, x, top + 44, widths[i], 15);
            VillageUiTheme.drawNavigationTab(graphics, font, x, top + 44, widths[i], 15,
                    compact(Component.translatable(page.key).getString(), widths[i] - 8, 0.58f),
                    true, hovered, page == atlasPage);
            x += widths[i] + 2;
        }
    }

    private void drawAtlasCurrentButton(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        int x = left + ATLAS_MAP_X + 6;
        int y = top + 44;
        boolean hovered = within(mouseX, mouseY, x, y, 49, 15);
        VillageUiTheme.drawButton(graphics, font, x, y, 49, 15,
                Component.translatable("screen.village-quest.guild_atlas.current").getString(),
                true, hovered, false);
        var nodes=atlasNodes();
        AtlasNode context=atlasHoveredNode>=0 && atlasHoveredNode<nodes.size()?nodes.get(atlasHoveredNode):null;
        if(context==null)context=nodes.stream().filter(n->n.status()==1).findFirst().orElse(null);
        if(context==null && !nodes.isEmpty())context=nodes.getFirst();
        if(context!=null) {
            // The map owns this inset; the entire navigation row remains unobstructed.
            int contextY=top+ATLAS_MAP_Y+3;
            JournalV3Visuals.paper(graphics,x,contextY,ATLAS_MAP_WIDTH-12,16);
            VillageUiTheme.drawStringScaled(graphics,font,compact(Component.translatable(atlasHoveredNode>=0?"screen.village-quest.ui_review.selected":"screen.village-quest.ui_review.current",context.title()).getString(),ATLAS_MAP_WIDTH-28,.82f),x+6,contextY+4,INK,.82f);
            if(within(mouseX,mouseY,x,contextY,ATLAS_MAP_WIDTH-12,16)) graphics.setTooltipForNextFrame(font,List.of(context.title(),context.ability(),context.requirement()),mouseX,mouseY);
        }
    }

    private void drawTrustRoster(GuiGraphics graphics, int left, int top, int mouseX, int mouseY,
                                 List<AtlasNode> nodes) {
        graphics.fill(left + ATLAS_MAP_X, top + ATLAS_MAP_Y,
                left + ATLAS_MAP_X + ATLAS_MAP_WIDTH, top + ATLAS_MAP_Y + ATLAS_MAP_HEIGHT,
                0xFFF0D39B);

        int hovered = trustRosterNodeAt(mouseX, mouseY, left, top, nodes.size());
        atlasHoveredNode = hovered;
        for (int i = 0; i < nodes.size(); i++) {
            AtlasNode node = nodes.get(i);
            int rowY = top + TRUST_LIST_Y + i * TRUST_ROW_STEP;
            JournalV3Visuals.paper(graphics,left+TRUST_LIST_X,rowY,TRUST_LIST_WIDTH,TRUST_ROW_HEIGHT);
            if(i==hovered) graphics.fill(left+TRUST_LIST_X+2,rowY+2,
                    left+TRUST_LIST_X+TRUST_LIST_WIDTH-2,rowY+TRUST_ROW_HEIGHT-2,0x22365E59);

            drawAtlasEmblem(graphics, node.emblem(),
                    left + TRUST_ICON_X + TRUST_ICON_SIZE / 2,
                    rowY + TRUST_ICON_SIZE / 2 + TRUST_ICON_Y_OFFSET);

            int accent = trustAccent(node.id());
            ReputationService.ReputationTrack track = trustTrack(node.id());
            ReputationProgress progress = reputationProgress(track);
            String title = node.title().getString();
            int titleWidth = TRUST_RANK_X - TRUST_TEXT_X - TRUST_COLUMN_GAP;
            JournalV3Visuals.heading(graphics, font, title, left + TRUST_TEXT_X, rowY + 4,
                    titleWidth, trustTextScale(title, titleWidth - 2, .84f), INK);
            String rank = Component.translatable(ReputationService.rankFor(progress.current()).translationKey()).getString();
            int rankWidth = TRUST_PROGRESS_X - TRUST_RANK_X - TRUST_COLUMN_GAP;
            VillageUiTheme.drawStringScaled(graphics, font, rank, left + TRUST_RANK_X, rowY + 4,
                    BODY, trustTextScale(rank, rankWidth, .78f));
            String reward = node.requirement().getString();
            int rewardWidth = TRUST_PROGRESS_X - TRUST_TEXT_X - TRUST_COLUMN_GAP;
            var rewardLines = VillageUiTheme.wrapScaledLines(font, reward, rewardWidth, .72f);
            if (rewardLines.size() <= 2) {
                for (int line = 0; line < rewardLines.size(); line++) {
                    VillageUiTheme.drawStringScaled(graphics, font, rewardLines.get(line), left + TRUST_TEXT_X,
                            rowY + (rewardLines.size() == 1 ? 18 : 13 + line * 8), MUTED, .72f);
                }
            } else {
                VillageUiTheme.drawStringScaled(graphics, font, reward, left + TRUST_TEXT_X, rowY + 18,
                        MUTED, trustTextScale(reward, rewardWidth, .72f));
            }

            String progressLabel = progress.complete()
                    ? Component.translatable("screen.village-quest.guild_path.node.status.complete").getString()
                    : progress.current() + "/" + progress.target();
            VillageUiTheme.drawStringScaled(graphics, font,
                    progressLabel,
                    left + TRUST_PROGRESS_X, rowY + 4,
                    progress.complete() ? TEAL : BODY, trustTextScale(progressLabel, TRUST_PROGRESS_WIDTH, .72f));

            int barX = left + TRUST_PROGRESS_X;
            int barY = rowY + 19;
            graphics.fill(barX, barY, barX + TRUST_PROGRESS_WIDTH, barY + 5, FRAME_DARK);
            graphics.fill(barX + 1, barY + 1, barX + TRUST_PROGRESS_WIDTH - 1, barY + 4,
                    0xFF6A4A2B);
            int range = Math.max(1, progress.target() - progress.floor());
            int earned = progress.complete()
                    ? range
                    : Math.max(0, Math.min(range, progress.current() - progress.floor()));
            int filled = Math.round((TRUST_PROGRESS_WIDTH - 2) * (earned / (float) range));
            if (filled > 0) {
                graphics.fill(barX + 1, barY + 1, barX + 1 + filled, barY + 4, accent);
            }
        }

        if (hovered >= 0 && hovered < nodes.size()) {
            AtlasNode node = nodes.get(hovered);
            ReputationProgress progress = reputationProgress(trustTrack(node.id()));
            Component progressLine = progress.complete()
                    ? Component.translatable("screen.village-quest.journal.v2.reputation.progress.complete")
                    : Component.translatable("screen.village-quest.journal.v2.reputation.progress",
                            progress.current(), progress.target());
            graphics.setTooltipForNextFrame(font, List.of(
                    node.title(), node.ability(), progressLine, node.requirement()), mouseX, mouseY);
        }
    }

    private float trustTextScale(String text, int width, float normalScale) {
        return Math.min(normalScale, width / (float) Math.max(1, font.width(text)));
    }

    private static int trustRosterNodeAt(int mouseX, int mouseY, int left, int top, int nodeCount) {
        for (int i = 0; i < nodeCount; i++) {
            int rowY = top + TRUST_LIST_Y + i * TRUST_ROW_STEP;
            if (within(mouseX, mouseY, left + TRUST_LIST_X, rowY,
                    TRUST_LIST_WIDTH, TRUST_ROW_HEIGHT)) {
                return i;
            }
        }
        return -1;
    }

    private static ReputationService.ReputationTrack trustTrack(String id) {
        return switch (id) {
            case "farming" -> ReputationService.ReputationTrack.FARMING;
            case "crafting" -> ReputationService.ReputationTrack.CRAFTING;
            case "animals" -> ReputationService.ReputationTrack.ANIMALS;
            case "trade" -> ReputationService.ReputationTrack.TRADE;
            default -> ReputationService.ReputationTrack.MONSTER_HUNTING;
        };
    }

    private static int trustAccent(String id) {
        return switch (id) {
            case "farming" -> GREEN;
            case "crafting" -> GOLD;
            case "animals" -> TEAL;
            case "trade" -> BLUE;
            default -> RED;
        };
    }

    private void drawAtlasMarker(GuiGraphics graphics, AtlasNode node,
                                 int centerX, int centerY, boolean hovered) {
        if (atlasPage == AtlasPage.CHARTERS && node.emblem() != AtlasEmblem.ITEM) {
            drawCharterMarker(graphics, node, centerX, centerY, hovered);
            return;
        }
        int half = ATLAS_MARKER_SIZE / 2;
        int x = centerX - half;
        int y = centerY - half;
        int accent = node.status() == 2 ? TEAL : node.status() == 1 ? GOLD : 0xFF706457;
        if (node.status() == 1) {
            long phase = (System.currentTimeMillis() / 310L) % 5L;
            int pulse = phase == 0L || phase == 4L ? 2 : 1;
            graphics.fill(centerX - half - pulse, centerY - half - pulse,
                    centerX + half + pulse + 1, centerY + half + pulse + 1, 0x3A9D6D22);
        }
        drawAtlasMarkerFrame(graphics, x, y, accent, hovered,
                node.status() == 0 ? 0xFFD1B989 : 0xFFF0D7A1);
        if (node.emblem() == AtlasEmblem.ITEM) {
            drawScaledItem(graphics, node.previewStack(), centerX - 6, centerY - 7, 0.72f);
        } else {
            drawAtlasEmblem(graphics, node.emblem(), centerX, centerY);
        }
        if (node.status() == 0) {
            graphics.fill(x + 4, y + 4, x + ATLAS_MARKER_SIZE - 4,
                    y + ATLAS_MARKER_SIZE - 4, 0x69493E34);
            drawLock(graphics, x + 15, y + 13);
        } else if (node.status() == 2) {
            drawAtlasCompletionSeal(graphics, x + 15, y + 15);
        }
        if (hovered) {
            drawAtlasMarkerLabel(graphics, node.title().getString(), centerX, centerY - half - 4);
        }
    }

    private void drawCharterMarker(GuiGraphics graphics, AtlasNode node,
                                   int centerX, int centerY, boolean hovered) {
        if (node.status() == 1) {
            long phase = (System.currentTimeMillis() / 310L) % 5L;
            int alpha = phase == 0L || phase == 4L ? 0x52 : 0x34;
            graphics.fill(centerX - 7, centerY - 11, centerX + 7, centerY - 9,
                    (alpha << 24) | 0x00D7A34B);
        }
        drawCharterMarkerBacking(graphics, centerX, centerY, hovered);
        drawAtlasEmblem(graphics, node.emblem(), centerX, centerY, CHARTER_MARKER_SIZE);
        if (node.status() == 0) {
            graphics.fill(centerX + 2, centerY + 2, centerX + 10, centerY + 10, 0xC443342B);
            drawCharterLock(graphics, centerX + 4, centerY + 3);
        } else if (node.status() == 2) {
            drawCharterCompletionSeal(graphics, centerX + 5, centerY + 5);
        }
        if (hovered) {
            drawAtlasMarkerLabel(graphics, node.title().getString(), centerX,
                    centerY - CHARTER_MARKER_SIZE / 2 - 4);
        }
    }

    private static void drawCharterMarkerBacking(GuiGraphics graphics, int centerX, int centerY,
                                                  boolean hovered) {
        int shadow = 0x66160D08;
        graphics.fill(centerX - 7, centerY - 12, centerX + 7, centerY + 12, shadow);
        graphics.fill(centerX - 10, centerY - 10, centerX + 10, centerY + 10, shadow);
        graphics.fill(centerX - 12, centerY - 7, centerX + 12, centerY + 7, shadow);

        int outline = hovered ? 0xFFD7A23E : 0xFF2B190F;
        graphics.fill(centerX - 6, centerY - 11, centerX + 6, centerY + 11, outline);
        graphics.fill(centerX - 9, centerY - 9, centerX + 9, centerY + 9, outline);
        graphics.fill(centerX - 11, centerY - 6, centerX + 11, centerY + 6, outline);
    }

    private static void drawCharterLock(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y + 3, x + 5, y + 7, 0xFFD9A83B);
        graphics.fill(x + 1, y + 1, x + 2, y + 4, 0xFFD9A83B);
        graphics.fill(x + 3, y + 1, x + 4, y + 4, 0xFFD9A83B);
        graphics.fill(x + 2, y, x + 3, y + 1, 0xFFD9A83B);
        graphics.fill(x + 2, y + 4, x + 3, y + 6, 0xFF513118);
    }

    private static void drawCharterCompletionSeal(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y + 1, x + 6, y + 5, 0xFF4A2B19);
        graphics.fill(x + 1, y, x + 5, y + 6, 0xFF4A2B19);
        graphics.fill(x + 1, y + 1, x + 5, y + 5, 0xFF236B68);
        graphics.fill(x + 1, y + 3, x + 2, y + 4, 0xFFF6D37A);
        graphics.fill(x + 2, y + 4, x + 3, y + 5, 0xFFF6D37A);
        graphics.fill(x + 3, y + 2, x + 4, y + 4, 0xFFF6D37A);
        graphics.fill(x + 4, y + 1, x + 5, y + 3, 0xFFF6D37A);
    }

    private static void drawAtlasEmblem(GuiGraphics graphics, AtlasEmblem emblem,
                                        int centerX, int centerY) {
        drawAtlasEmblem(graphics, emblem, centerX, centerY, TRUST_ICON_SIZE);
    }

    private static void drawAtlasEmblem(GuiGraphics graphics, AtlasEmblem emblem,
                                        int centerX, int centerY, int size) {
        if (emblem.texture == null) {
            return;
        }
        VillageUiTheme.blitScaled(graphics, emblem.texture,
                centerX - size / 2, centerY - size / 2,
                size, size, 32, 32);
    }

    private void drawAtlasMarkerFrame(GuiGraphics graphics, int x, int y, int accent,
                                      boolean hovered, int paperColor) {
        int size = ATLAS_MARKER_SIZE;
        graphics.fill(x + 3, y + 3, x + size + 2, y + size + 2, 0x660E0906);
        graphics.fill(x + 3, y, x + size - 3, y + size, 0xFF3A2417);
        graphics.fill(x, y + 3, x + size, y + size - 3, 0xFF3A2417);
        graphics.fill(x + 2, y + 2, x + size - 2, y + size - 2, accent);
        graphics.fill(x + 4, y + 4, x + size - 4, y + size - 4, paperColor);
        graphics.fill(x + 5, y + 5, x + size - 5, y + 6, hovered ? 0xFFFFF0C8 : 0xFFF7DFAC);
        graphics.fill(x + 4, y + size - 6, x + size - 4, y + size - 4,
                nodeFrameFooterColor(accent, hovered));
        graphics.fill(x + 2, y + 2, x + 5, y + 5, 0xFFC9943E);
        graphics.fill(x + size - 5, y + 2, x + size - 2, y + 5, 0xFFC9943E);
    }

    private static int nodeFrameFooterColor(int accent, boolean hovered) {
        return hovered ? 0xFFD7A34B : accent;
    }

    private static void drawAtlasCompletionSeal(GuiGraphics graphics, int x, int y) {
        graphics.fill(x + 1, y, x + 6, y + 7, 0xFF4A2B19);
        graphics.fill(x, y + 1, x + 7, y + 6, 0xFF4A2B19);
        graphics.fill(x + 1, y + 1, x + 6, y + 6, 0xFF236B68);
        drawCheck(graphics, x + 1, y + 1);
    }

    private void drawAtlasMarkerLabel(GuiGraphics graphics, String label, int centerX, int bottomY) {
        float scale = 0.58f;
        String visible = VillageUiTheme.ellipsize(font, label, 118);
        int textWidth = Math.round(font.width(visible) * scale);
        int labelWidth = textWidth + 8;
        int x = centerX - labelWidth / 2;
        int y = bottomY - 10;
        graphics.fill(x, y, x + labelWidth, y + 9, 0xEEDFC08A);
        graphics.fill(x, y, x + labelWidth, y + 1, 0xFF76512A);
        graphics.fill(x, y + 8, x + labelWidth, y + 9, 0xFF76512A);
        VillageUiTheme.drawStringScaled(graphics, font, visible, x + 4, y + 2, INK, scale);
    }

    private AtlasDetailPlacement atlasDetailPlacement(int left, int top, List<AtlasNode> nodes,
                                                       int nodeIndex) {
        if (nodeIndex < 0 || nodeIndex >= nodes.size()) {
            return null;
        }
        Landmark landmark = nodes.get(nodeIndex).landmark();
        var viewport = atlasViewport(left, top);
        int centerX = viewport.markerX(landmark.x());
        int centerY = viewport.markerY(landmark.y());
        int markerHalf = (atlasPage == AtlasPage.CHARTERS ? CHARTER_MARKER_SIZE : ATLAS_MARKER_SIZE) / 2;
        int minX = left + 74;
        int maxX = left + WINDOW_WIDTH - ATLAS_DETAIL_WIDTH - 10;
        int rightCandidate = centerX + markerHalf + 10;
        int leftCandidate = centerX - markerHalf - ATLAS_DETAIL_WIDTH - 10;
        int x;
        if (rightCandidate <= maxX) {
            x = Math.max(minX, rightCandidate);
        } else if (leftCandidate >= minX) {
            x = Math.min(maxX, leftCandidate);
        } else {
            x = centerX < left + WINDOW_WIDTH / 2 ? maxX : minX;
        }
        int minY = top + 52;
        int detailHeight = atlasDetailHeight(nodes.get(nodeIndex));
        int maxY = top + WINDOW_HEIGHT - 32 - detailHeight;
        int y = Math.max(minY, Math.min(maxY, centerY - detailHeight / 2));
        return new AtlasDetailPlacement(x, y);
    }

    private void drawAtlasDetail(GuiGraphics graphics, List<AtlasNode> nodes,
                                 AtlasDetailPlacement placement) {
        if (placement == null || atlasHoveredNode < 0 || atlasHoveredNode >= nodes.size()) {
            return;
        }
        AtlasNode node = nodes.get(atlasHoveredNode);
        int x = placement.x();
        int y = placement.y();
        int detailHeight = atlasDetailHeight(node);
        drawAtlasTranslucentCard(graphics, x, y, ATLAS_DETAIL_WIDTH, detailHeight);
        drawScaledItem(graphics, node.previewStack(), x + 8, y + 6, 0.68f);
        VillageUiTheme.drawWrappedScaled(graphics, font, node.title().getString(),
                x + 27, y + 6, ATLAS_DETAIL_WIDTH - 35, INK, 0.84f, 2);
        Component status = Component.translatable("screen.village-quest.guild_path.node.status." + switch (node.status()) {
            case 2 -> "complete";
            case 1 -> "current";
            default -> "locked";
        });
        VillageUiTheme.drawStringScaled(graphics, font, status.getString(), x + 8, y + 26,
                node.status() == 2 ? TEAL : node.status() == 1 ? GOLD : MUTED, 0.72f);
        graphics.fill(x + 8, y + 36, x + ATLAS_DETAIL_WIDTH - 8, y + 37, 0xCCB89A70);
        String abilityLabel = Component.translatable(switch (atlasPage) {
            case PATH -> "screen.village-quest.guild_path.ability";
            case CHARTERS -> "screen.village-quest.guild_atlas.detail.effect";
            case TRUST -> "screen.village-quest.guild_atlas.detail.standing";
        }).getString();
        String requirementLabel = Component.translatable(switch (atlasPage) {
            case PATH -> "screen.village-quest.guild_path.requirement";
            case CHARTERS -> "screen.village-quest.guild_atlas.detail.chronicle";
            case TRUST -> "screen.village-quest.guild_atlas.detail.next";
        }).getString();
        String abilityText = stripLeadingLabel(node.ability().getString(), abilityLabel);
        VillageUiTheme.drawStringScaled(graphics, font, abilityLabel, x + 8, y + 40, GOLD, 0.76f);
        int abilityLines = VillageUiTheme.drawWrappedScaled(graphics, font, abilityText,
                x + 8, y + 50, ATLAS_DETAIL_WIDTH - 16, BODY, 0.72f, Integer.MAX_VALUE);
        int requirementLabelY = y + 50 + Math.max(1, abilityLines) * 8 + 3;
        VillageUiTheme.drawStringScaled(graphics, font, requirementLabel, x + 8, requirementLabelY, GOLD, 0.76f);
        int requirementY = requirementLabelY + 8;
        VillageUiTheme.drawWrappedScaled(graphics, font, node.requirement().getString(),
                x + 8, requirementY, ATLAS_DETAIL_WIDTH - 16, MUTED, 0.72f, Integer.MAX_VALUE);
    }

    private int atlasDetailHeight(AtlasNode node) {
        String label=Component.translatable(switch (atlasPage) {
            case PATH -> "screen.village-quest.guild_path.ability";
            case CHARTERS -> "screen.village-quest.guild_atlas.detail.effect";
            case TRUST -> "screen.village-quest.guild_atlas.detail.standing";
        }).getString();
        int abilityLines = VillageUiTheme.wrapScaledLines(font,stripLeadingLabel(node.ability().getString(),label),ATLAS_DETAIL_WIDTH-16,.72f).size();
        int chronicleLines = VillageUiTheme.wrapScaledLines(font, node.requirement().getString(), ATLAS_DETAIL_WIDTH - 16, 0.72f).size();
        return Math.max(ATLAS_DETAIL_HEIGHT, 70 + (Math.max(1, abilityLines) + Math.max(1, chronicleLines)) * 8);
    }

    private static void drawAtlasTranslucentCard(GuiGraphics graphics, int x, int y,
                                                 int width, int height) {
        graphics.fill(x + 2, y + 3, x + width + 2, y + height + 3, 0x660E0906);
        graphics.fill(x + 3, y + 3, x + width - 3, y + height - 3, 0xF2F5E7C7);
        graphics.fill(x, y, x + width, y + 2, 0xD94C2C19);
        graphics.fill(x, y + height - 2, x + width, y + height, 0xD94C2C19);
        graphics.fill(x, y + 2, x + 2, y + height - 2, 0xD94C2C19);
        graphics.fill(x + width - 2, y + 2, x + width, y + height - 2, 0xD94C2C19);
        graphics.fill(x + 2, y + 2, x + width - 2, y + 3, 0xC8D7A34B);
        graphics.fill(x + 2, y + height - 3, x + width - 2, y + height - 2, 0xC89A6620);
        graphics.fill(x + 2, y + 3, x + 3, y + height - 3, 0xC8D7A34B);
        graphics.fill(x + width - 3, y + 3, x + width - 2, y + height - 3, 0xC89A6620);
    }

    private void drawAtlasFog(GuiGraphics graphics, AtlasViewport viewport,
                              List<AtlasNode> nodes) {
        if (nodes.isEmpty() || nodes.stream().noneMatch(node -> node.status() == 0)) {
            return;
        }
        List<Landmark> revealed = nodes.stream()
                .filter(node -> node.status() > 0)
                .map(AtlasNode::landmark)
                .toList();
        int cell = 10;
        for (int textureY = 0; textureY < ATLAS_RENDER_HEIGHT; textureY += cell) {
            int y = viewport.drawY() + textureY;
            int bottom = Math.min(viewport.drawY() + ATLAS_RENDER_HEIGHT, y + cell);
            if (bottom <= viewport.y() || y >= viewport.bottom()) {
                continue;
            }
            for (int textureX = 0; textureX < ATLAS_RENDER_WIDTH; textureX += cell) {
                int x = viewport.drawX() + textureX;
                int right = Math.min(viewport.drawX() + ATLAS_RENDER_WIDTH, x + cell);
                var clipped = viewport.clip(x, y, right, bottom);
                if (clipped.width() == 0) {
                    continue;
                }
                double normalizedX = (textureX + (right - x) * 0.5) / ATLAS_RENDER_WIDTH;
                double normalizedY = (textureY + (bottom - y) * 0.5) / ATLAS_RENDER_HEIGHT;
                double nearest = Double.MAX_VALUE;
                for (Landmark landmark : revealed) {
                    double dx = normalizedX - landmark.x();
                    double dy = (normalizedY - landmark.y()) * 0.85;
                    nearest = Math.min(nearest, Math.sqrt(dx * dx + dy * dy));
                }
                double transition = Math.max(0.0, Math.min(1.0, (nearest - 0.14) / 0.24));
                double smooth = transition * transition * (3.0 - 2.0 * transition);
                int alpha = (int) Math.round(0xB8 * smooth);
                if (alpha > 0) {
                    graphics.fill(clipped.left(), clipped.top(), clipped.right(), clipped.bottom(),
                            (alpha << 24) | 0x000C151C);
                }
            }
        }
    }

    private void drawAtlasIntro(GuiGraphics graphics, int left, int top, int mouseX, int mouseY,
                                List<AtlasNode> nodes) {
        int x = left + ATLAS_INTRO_X;
        int y = top + ATLAS_INTRO_Y;
        VillageUiTheme.drawCard(graphics, x, y, ATLAS_INTRO_WIDTH, ATLAS_INTRO_HEIGHT, true, true);
        VillageUiTheme.drawStringScaled(graphics, font,
                Component.translatable("screen.village-quest.guild_atlas.tutorial.title").getString(),
                x + 12, y + 10, INK, 0.76f);
        VillageUiTheme.drawWrappedScaled(graphics, font,
                Component.translatable("screen.village-quest.guild_atlas.tutorial.explore").getString(),
                x + 12, y + 27, ATLAS_INTRO_WIDTH - 24, BODY, 0.52f, 2);
        VillageUiTheme.drawWrappedScaled(graphics, font,
                Component.translatable("screen.village-quest.guild_atlas.tutorial.fog").getString(),
                x + 12, y + 43, ATLAS_INTRO_WIDTH - 24, MUTED, 0.49f, 2);
        AtlasNode current = nodes.stream().filter(node -> node.status() == 1).findFirst()
                .orElseGet(() -> nodes.isEmpty() ? null : nodes.getLast());
        String next = current == null ? "-" : current.title().getString();
        VillageUiTheme.drawStringScaled(graphics, font,
                Component.translatable("screen.village-quest.guild_atlas.tutorial.next", next).getString(),
                x + 12, y + 64, GOLD, 0.52f);
        boolean hovered = within(mouseX, mouseY, x + ATLAS_INTRO_WIDTH - 73,
                y + ATLAS_INTRO_HEIGHT - 23, 61, 16);
        VillageUiTheme.drawButton(graphics, font, x + ATLAS_INTRO_WIDTH - 73,
                y + ATLAS_INTRO_HEIGHT - 23, 61, 16,
                Component.translatable("screen.village-quest.guild_atlas.tutorial.dismiss").getString(),
                true, hovered, false);
    }

    private void drawAtlasFooter(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        JournalV3Visuals.paper(graphics,left+ATLAS_MAP_X,top+236,ATLAS_MAP_WIDTH,24);
        long hintRemaining = atlasPage == AtlasPage.TRUST
                ? 0L : atlasHintUntilMs - System.currentTimeMillis();
        if (hintRemaining > 0L) {
            int alpha = hintRemaining < 700L ? (int) Math.max(0L, 170L * hintRemaining / 700L) : 170;
            graphics.fill(left + ATLAS_MAP_X + 6, top + 240, left + ATLAS_MAP_X + 196, top + 254, alpha << 24 | 0x002B1A10);
            VillageUiTheme.drawStringScaled(graphics, font,
                    Component.translatable("screen.village-quest.guild_atlas.hint").getString(),
                    left + ATLAS_MAP_X + 10, top + 245, (Math.min(255, alpha + 70) << 24) | 0x00F1D29A, 0.56f);
        }
        boolean closeHover = within(mouseX, mouseY, left + 420, top + 239, 68, 17);
        VillageUiTheme.drawButton(graphics, font, left + 420, top + 239, 68, 17,
                Component.translatable("screen.village-quest.guild_path.close").getString(),
                true, closeHover, false);
    }

    private void drawSharedOuterFrame(GuiGraphics graphics, int left, int top) {
        VillageUiTheme.drawFrame(graphics, left, top, WINDOW_WIDTH, WINDOW_HEIGHT);
        JournalV3Visuals.ornaments(graphics,left,top,WINDOW_WIDTH,WINDOW_HEIGHT);
        VillageUiTheme.drawButton(graphics,font,left+WINDOW_WIDTH-25,top+3,20,20,"×",true,false,false);
    }

    private void drawSettingsGear(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        int x = left + SETTINGS_X, y = top + SETTINGS_Y;
        boolean hovered = within(mouseX, mouseY, x, y, SETTINGS_SIZE, SETTINGS_SIZE);
        // Keep the frame's golden hardware; cover only its old decorative jewel.
        graphics.fill(x + 4, y + 4, x + 16, y + 16, hovered ? 0xFF346D65 : 0xFF173C38);
        VillageUiTheme.blitScaled(graphics, SETTINGS_GEAR, x + 3, y + 3, 14, 14, 32, 32);
        if (hovered) graphics.setTooltipForNextFrame(font,
                Component.translatable("screen.village-quest.setup.settings"), mouseX, mouseY);
    }

    private void drawJournalBackground(GuiGraphics graphics, int left, int top) {
        graphics.fill(left+12,top+22,left+WINDOW_WIDTH-12,top+WINDOW_HEIGHT-14,VillageUiTheme.WOOD);
        if (section!=Section.QUESTS) JournalV3Visuals.paper(graphics,left+CONTENT_X-5,top+43,CONTENT_WIDTH+10,217);
        drawSharedOuterFrame(graphics, left, top);

    }

    private void startAtlasHintIfNeeded() {
        if (atlasHintChecked) {
            return;
        }
        atlasHintChecked = true;
        if (InventoryJournalTutorialState.shouldShowAtlasDragHint()) {
            atlasHintUntilMs = System.currentTimeMillis() + ATLAS_HINT_DURATION_MS;
            if (!UiTestTour.active()) InventoryJournalTutorialState.markAtlasDragHintSeen();
        }
    }

    private void startAtlasIntroIfNeeded() {
        if (atlasIntroChecked) {
            return;
        }
        atlasIntroChecked = true;
        atlasIntroVisible = !UiTestTour.active() && InventoryJournalTutorialState.shouldShowAtlasIntro();
    }

    private static String stripLeadingLabel(String text, String label) {
        if (text == null || text.isBlank() || label == null || label.isBlank()
                || text.length() < label.length()
                || !text.regionMatches(true, 0, label, 0, label.length())) {
            return text == null ? "" : text;
        }
        String remainder = text.substring(label.length()).stripLeading();
        if (remainder.startsWith(":")) {
            remainder = remainder.substring(1).stripLeading();
        }
        return remainder.isBlank() ? text : remainder;
    }

    private void drawCards(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        if (section == Section.OVERVIEW) { drawHome(graphics, left, top, mouseX, mouseY); return; }
        if (section == Section.QUESTS) { drawQuestPage(graphics,left,top,mouseX,mouseY); return; }
        List<JournalCard> cards = cardsForSection();
        int viewportX = left + cardXOffset();
        int viewportY = top + contentTop();
        int viewportWidth = cardViewportWidth();
        int cardWidth = cardWidth();
        int viewportHeight = contentBottom() - contentTop();
        int contentHeight = contentHeight(cards, cardWidth);
        scrollMax = Math.max(0, contentHeight - viewportHeight);
        clampScroll();

        graphics.enableScissor(viewportX, viewportY, viewportX + viewportWidth, viewportY + viewportHeight);
        int y = viewportY - scrollOffset;
        for (JournalCard card : cards) {
            int cardHeight = cardHeight(card, cardWidth);
            if (y + cardHeight >= viewportY && y <= viewportY + viewportHeight) {
                drawCard(graphics, card, viewportX, y, cardWidth, cardHeight, mouseX, mouseY);
            }
            y += cardHeight + CARD_GAP;
        }
        graphics.disableScissor();
        drawScrollBar(graphics, viewportX + viewportWidth - 3, viewportY, viewportHeight, contentHeight);
    }

    private List<JournalCard> filteredQuests() {
        var cards=cardsForSection();
        if (questFilter==QUEST_FILTERS.length-1) {
            var archive=new ArrayList<>(questArchive);
            cards.stream().filter(card -> card.id().endsWith("_reset")).forEach(archive::add);
            return List.copyOf(archive);
        }
        if (questFilter==1) {
            if (journey==null) return List.of();
            return journey.nodes().stream().filter(node->node.status()==JourneyPayload.Status.AVAILABLE)
                    .map(node->new JournalCard("available:"+node.id(),node.title(),
                            Component.translatable("screen.village-quest.journal.quest_filter.available"),
                            List.of(node.hint(),node.requirements()),TEAL,-1)).toList();
        }
        if (questFilter==2) return cards.stream()
                .filter(card -> card.cancelAction()==JournalActionPayload.ACTION_STORY_REWARDS).toList();
        return cards.stream().filter(card -> !card.id().endsWith("_reset") && !card.id().equals("story_locked")
                && !card.id().equals("active_none") && card.cancelAction()!=JournalActionPayload.ACTION_STORY_REWARDS).toList();
    }

    private static boolean isExpedition(JournalCard card) {
        return card.cancelAction()==JournalActionPayload.ACTION_FERRY_JOURNAL
                || JournalActionPayload.isExpeditionAction(card.cancelAction());
    }

    private JournalCard selectedQuest(List<JournalCard> cards) {
        return cards.stream().filter(card -> card.id().equals(expandedCardId)).findFirst()
                .orElse(cards.isEmpty()?null:cards.getFirst());
    }

    private void selectQuest(JournalCard card) {
        expandedCardId=card.id();
        pendingCancelAction=-1;
        questDetailScroll=0;
    }

    private void drawQuestPage(GuiGraphics g,int left,int top,int mx,int my) {
        int x=left+QUEST_X,y=top+QUEST_TOP;
        int panelHeight=QUEST_BOTTOM-QUEST_TOP;
        int detailX=x+QUEST_LIST_WIDTH+QUEST_GAP, detailWidth=QUEST_WIDTH-QUEST_LIST_WIDTH-QUEST_GAP;
        var cards=filteredQuests();
        var selected=selectedQuest(cards);
        int listTop=y+QUEST_LIST_INSET, listHeight=QUEST_LIST_HEIGHT;
        scrollMax=Math.max(0,cards.size()*QUEST_LIST_ROW-listHeight);
        clampScroll();
        int filterWidth=QUEST_FILTER_WIDTH;
        for (int i=0;i<QUEST_FILTERS.length;i++) {
            int fx=x+i*filterWidth, fy=top+QUEST_FILTER_Y;
            var label=Component.translatable("screen.village-quest.journal.quest_filter."+QUEST_FILTERS[i]);
            boolean hover=within(mx,my,fx,fy,filterWidth-1,BUTTON_HEIGHT);
            VillageUiTheme.drawNavigationTab(g,font,fx,fy,filterWidth-1,BUTTON_HEIGHT,label.getString(),true,hover,i==questFilter);
            if (hover) g.setTooltipForNextFrame(font,label,mx,my);
        }
        g.fill(x,y,x+QUEST_LIST_WIDTH,y+panelHeight,0xff9e7549);
        g.fill(x+1,y+1,x+QUEST_LIST_WIDTH-1,y+panelHeight-1,0xff3e2e24);
        g.enableScissor(x+3,listTop,x+QUEST_LIST_WIDTH-3,listTop+listHeight);
        try {
            for(int i=0;i<cards.size();i++) {
                var card=cards.get(i);
                int row=listTop+i*QUEST_LIST_ROW-scrollOffset;
                if (row+QUEST_LIST_ROW<=listTop || row>=listTop+listHeight) continue;
                boolean picked=card==selected;
                boolean hot=within(mx,my,x+4,row,QUEST_LIST_WIDTH-9,QUEST_LIST_ROW-2);
                g.fill(x+4,row,x+QUEST_LIST_WIDTH-6,row+QUEST_LIST_ROW-2,picked?0xffc69e63:hot?0xff9e7c56:0xff816243);
                g.fill(x+5,row+1,x+QUEST_LIST_WIDTH-7,row+QUEST_LIST_ROW-3,picked?0xff76532e:hot?0xff5e4532:0xff49362a);
                drawQuestIcon(g,card,x+8,row+6);
                VillageUiTheme.drawStringScaled(g,font,compact(card.subtitle().getString(),QUEST_LIST_WIDTH-39,.72f),
                        x+29,row+3,0xffe2c6a0,.72f);
                var titles=VillageUiTheme.wrapScaledLines(font,card.title().getString(),QUEST_LIST_WIDTH-39,.85f);
                for (int line=0;line<Math.min(2,titles.size());line++) {
                    String label=titles.get(line);
                    if (line==1 && titles.size()>2) label=compact(label+"…",QUEST_LIST_WIDTH-39,.85f);
                    VillageUiTheme.drawStringScaled(g,font,label,x+29,row+10+line*8,picked?0xffffecc8:0xfff5e2c0,.85f);
                }
                if (hot && my>=listTop && my<listTop+listHeight) g.setTooltipForNextFrame(font,card.title(),mx,my);
            }
        } finally { g.disableScissor(); }
        if (scrollMax>0) {
            int thumb=Math.max(10,listHeight*listHeight/(listHeight+scrollMax));
            int scrollY=listTop+(listHeight-thumb)*scrollOffset/scrollMax;
            g.fill(x+QUEST_LIST_WIDTH-4,scrollY,x+QUEST_LIST_WIDTH-2,scrollY+thumb,0xffbc9462);
        }
        if (selected==null) {
            drawEmptyQuestCard(g,detailX,y,detailWidth);
            if (questFilter==1) drawAvailableQuestActions(g,detailX,y+panelHeight-19,mx,my);
            questDetailLimit=0;
            questDetailScroll=0;
            return;
        }
        expandedCardId=selected.id();
        boolean expedition=isExpedition(selected) && selected.cancelAction()>=0;
        boolean active = isActiveQuestCard(selected) && questFilter==0;
        var shortcut=questShortcut(selected);
        var pause = active ? storyPause(selected) : null;
        var abandon = active ? abandonment(selected) : null;
        boolean separatePause = pause != null && abandon != null;
        int detailsViewport = panelHeight - (active || expedition || questFilter==1 || questFilter==2 || !shortcut.isEmpty() ? 22 : 0)
                - (separatePause ? 22 : 0);
        int detailHeight=Math.max(detailsViewport,cardHeight(selected,detailWidth));
        questDetailLimit=detailHeight-detailsViewport;
        questDetailScroll=Math.clamp(questDetailScroll,0,questDetailLimit);
        g.enableScissor(detailX,y,detailX+detailWidth,y+detailsViewport);
        try { drawCard(g,selected,detailX,y-questDetailScroll,detailWidth,detailHeight,mx,my); }
        finally { g.disableScissor(); }
        if (questDetailLimit>0) {
            int thumb=Math.max(10,detailsViewport*detailsViewport/detailHeight);
            int scrollY=y+(detailsViewport-thumb)*questDetailScroll/questDetailLimit;
            g.fill(detailX+detailWidth-4,scrollY,detailX+detailWidth-2,scrollY+thumb,FRAME_LIGHT);
        }
        int bx=detailX+8, by=y+panelHeight-19, bw=detailWidth-16;
        if (separatePause) drawStoryPause(g, pause, bx, by-22, bw, mx, my);
        if (expedition) {
            int actionWidth=active ? (bw-6)/2 : bw;
            drawButton(g,bx,by,actionWidth,Component.translatable("quest.village-quest.ferry.adventure.journal").getString(),
                    within(mx,my,bx,by,actionWidth,BUTTON_HEIGHT));
            bx += actionWidth + 6;
            bw -= actionWidth + 6;
        }
        if (!shortcut.isEmpty() && !expedition) {
            int actionWidth=active?(bw-6)/2:bw;
            drawButton(g,bx,by,actionWidth,Component.translatable(switch (shortcut) {
                case "council" -> "screen.village-quest.journal.quests.open_council";
                case "charter" -> "screen.village-quest.compacts.prepare";
                case "kingdom" -> "screen.village-quest.journal.quests.open_kingdom";
                case "contracts" -> "screen.village-quest.journal.quests.open_contracts";
                case "caravans" -> "screen.village-quest.journal.quests.open_caravans";
                default -> "screen.village-quest.journal.quests.open_routes";
            }).getString(),
                    within(mx,my,bx,by,actionWidth,BUTTON_HEIGHT));
            if (de.quest.client.config.QuestTrackerFocus.current().quest().isEmpty()
                    || de.quest.client.config.QuestTrackerFocus.current().matches(selected.id(),selected.title()))
                de.quest.client.ui.QuestGuidance.frame(g,bx,by,actionWidth,BUTTON_HEIGHT);
            bx+=actionWidth+6;
            bw-=actionWidth+6;
        }
        if (questFilter==1) {
            drawAvailableQuestActions(g,detailX,by,mx,my);
        } else if (questFilter==2) {
            drawButton(g,bx,by,bw,Component.translatable("screen.village-quest.journal.quest_filter.rewards").getString(),
                    within(mx,my,bx,by,bw,BUTTON_HEIGHT));
        } else if (active) {
            boolean hover = within(mx,my,bx,by,bw,BUTTON_HEIGHT);
            if (pause != null && abandon == null) {
                drawStoryPause(g, pause, bx, by, bw, mx, my);
                return;
            }
            boolean allowed = abandon != null;
            VillageUiTheme.drawButton(g,font,bx,by,bw,BUTTON_HEIGHT,abandonText("action").getString(),
                    allowed,hover && allowed,false);
            if (hover && !allowed) g.setTooltipForNextFrame(font,selected.abandonNote().equals(Component.empty())
                    ? abandonText("protected") : selected.abandonNote(),mx,my);
        }
    }

    private void drawAvailableQuestActions(GuiGraphics g,int x,int y,int mx,int my) {
        drawButton(g,x+12,y,117,Component.translatable("screen.village-quest.journal.active.questmaster_button").getString(),
                within(mx,my,x+12,y,117,BUTTON_HEIGHT));
        drawButton(g,x+137,y,114,Component.translatable(Section.JOURNEY.key).getString(),
                within(mx,my,x+137,y,114,BUTTON_HEIGHT));
    }

    private void drawEmptyQuestCard(GuiGraphics g,int x,int y,int width) {
        String titleKey=switch (questFilter) {
            case 0 -> "screen.village-quest.journal.active.none";
            case 1 -> "screen.village-quest.journal.quests.available_title";
            case 2 -> "screen.village-quest.journal.quest_filter.rewards";
            case 3 -> "screen.village-quest.journal.archive.none";
            default -> "screen.village-quest.journal.quest_filter.none";
        };
        var title=VillageUiTheme.wrapScaledLines(font,Component.translatable(titleKey).getString(),width-24,.94f);
        String tipKey=switch (questFilter) {
            case 0 -> "screen.village-quest.journal.active.none_hint";
            case 1 -> "screen.village-quest.journal.quests.available_hint";
            case 2 -> "screen.village-quest.journal.quests.rewards_empty";
            default -> "";
        };
        var tip=tipKey.isEmpty()?List.<String>of():VillageUiTheme.wrapScaledLines(font,
                Component.translatable(tipKey).getString(),width-24,.85f);
        int height=24+title.size()*11+(tip.isEmpty()?0:4+tip.size()*10);
        JournalV3Visuals.paper(g,x,y,width,height);
        int row=y+12;
        for (String line:title) {
            VillageUiTheme.drawStringScaled(g,font,line,x+12,row,INK,.94f);
            row+=11;
        }
        row+=4;
        for (String line:tip) {
            VillageUiTheme.drawStringScaled(g,font,line,x+12,row,BODY,.85f);
            row+=10;
        }
    }

    private String questShortcut(JournalCard card) {
        var objective=data.activeQuests.stream().filter(quest->quest.entry().id().equals(card.id()))
                .map(quest->quest.entry().shortObjective()).findFirst().orElse(null);
        if (de.quest.client.ui.QuestGuidance.council(objective)) return "council";
        String step = de.quest.client.ui.QuestGuidance.key(objective);
        if (step.equals("quest.village-quest.story.crowns_and_compacts.next.prepare")) return "charter";
        if (de.quest.client.ui.QuestGuidance.kingdom(objective) && !step.endsWith(".wait") && !step.endsWith(".wait_crown"))
            return "kingdom";
        if (step.equals("screen.village-quest.compacts.road.ask_council") || step.equals("screen.village-quest.compacts.road.return"))
            return "kingdom";
        if (data.hasCaravanLedger && de.quest.client.ui.QuestGuidance.routes(objective))
            return de.quest.client.ui.QuestGuidance.arrival(objective) ? "caravans"
                    : de.quest.client.ui.QuestGuidance.contracts(objective) ? "contracts" : "routes";
        return "";
    }

    private static Component abandonText(String key, Object... args) {
        return Component.translatable("screen.village-quest.journal.abandon." + key, args);
    }

    private static Component storyPauseText(String key) {
        return Component.translatable("screen.village-quest.journal.story_pause." + key);
    }

    private static de.quest.network.StoryPausePayload storyPause(JournalCard card) {
        return de.quest.network.StoryPausePayload.isAction(card.cancelAction())
                ? de.quest.network.StoryPausePayload.fromAction(card.id(), card.cancelAction()) : null;
    }

    private void drawStoryPause(GuiGraphics g, de.quest.network.StoryPausePayload pause,
                                int x, int y, int width, int mouseX, int mouseY) {
        boolean hover = within(mouseX, mouseY, x, y, width, BUTTON_HEIGHT);
        drawButton(g, x, y, width, storyPauseText(pause.pause() ? "pause" : "resume").getString(), hover);
        if (hover && pause.pause()) g.setTooltipForNextFrame(font, storyPauseText("effect"), mouseX, mouseY);
    }

    private void sendStoryPause(de.quest.network.StoryPausePayload pause) {
        if (UiTestTour.active()) return;
        UiTestTour.send(pause);
        playClick();
    }

    private static Component abandonment(JournalCard card) {
        if (card.abandonToken() == null) return null;
        if (!card.abandonNote().equals(Component.empty())) return card.abandonNote();
        return switch (card.cancelAction()) {
            case JournalActionPayload.ACTION_CANCEL_DAILY -> abandonText("daily");
            case JournalActionPayload.ACTION_CANCEL_WEEKLY -> abandonText("weekly");
            case JournalActionPayload.ACTION_ABANDON_SPECIALIST -> abandonText("specialist");
            case 2 -> abandonText("encounter");
            default -> abandonText("reset");
        };
    }

    private void confirmAbandon(JournalCard selected, Component effect) {
        var confirm = new net.minecraft.client.gui.screens.ConfirmScreen(confirmed -> {
            minecraft.gui.setScreen(this);
            if (confirmed) UiTestTour.send(new Payloads.AbandonQuestPayload(selected.id(), selected.abandonToken()));
        }, abandonText("title",selected.title()),effect,abandonText("action"),abandonText("keep"));
        minecraft.gui.setScreen(confirm);
    }

    private void drawQuestIcon(GuiGraphics g,JournalCard card,int x,int y) {
        var icon=de.quest.client.ui.QuestDisplayIcon.forQuest(card.id());
        de.quest.client.ui.QuestDisplayIcon.draw(g,icon,x,y,16);
    }

    /** V3 composition: landscape + four discoveries, next step, real tasks and Chronicle. */
    private void drawHome(GuiGraphics g,int left,int top,int mouseX,int mouseY) {
        int x=left+CONTENT_X,y=top+44;
        JournalV3Visuals.paper(g,x,y,4*HOME_NAV_WIDTH+1,136);
        VillageUiTheme.blitScaled(g,VillageUiTheme.JOURNAL_HERO,x+2,y+2,4*HOME_NAV_WIDTH-3,93,288,96);
        JournalV3Visuals.textWash(g,x+2,y+2,220,85);
        String title=Component.translatable("screen.village-quest.journal.home.title").getString();
        JournalV3Visuals.heading(g,font,title,x+12,y+15,157,1.65f,INK);
        VillageUiTheme.drawWrappedScaled(g,font,Component.translatable("screen.village-quest.journal.home.subtitle").getString(),
                x+12,y+39,156,INK,.88f,3);
        if (data.distinction == Payloads.JournalDistinction.VISIBLE) {
            JournalV3Visuals.paper(g,x+7,y+71,174,20);
            JournalV3Visuals.sprite(g,"banner",x+10,y+72,15,17);
            JournalV3Visuals.heading(g,font,Component.translatable("screen.village-quest.compacts.reward.title").getString(),
                    x+28,y+77,147,.84f,INK);
        }
        String[] keys={Section.QUESTS.key,"screen.village-quest.journal.home.discoveries",
                "screen.village-quest.reputation.villages","screen.village-quest.journal.v2.tab.reputation"};
        String[] icons={"scroll","compass","village","handshake"};
        for(int i=0;i<4;i++) {
            int bx=x+i*HOME_NAV_WIDTH;boolean hover=within(mouseX,mouseY,bx,top+141,HOME_NAV_WIDTH,37);
            if(i>0)g.fill(bx,top+146,bx+1,top+173,0xFFC69A50);
            if(hover)g.fill(bx+3,top+142,bx+HOME_NAV_WIDTH-2,top+177,0x22FFFFFF);
            JournalV3Visuals.sprite(g,icons[i],bx+(HOME_NAV_WIDTH-24)/2,top+142,24,24);
            String label=Component.translatable(keys[i]).getString();
            VillageUiTheme.drawStringScaled(g,font,compact(label,HOME_NAV_WIDTH-4,.82f),bx+(HOME_NAV_WIDTH-Math.min(HOME_NAV_WIDTH-4,font.width(label)*.82f))/2,
                    top+168,INK,.82f);
            if(hover)g.setTooltipForNextFrame(font,Component.translatable(keys[i]),mouseX,mouseY);
        }
        JournalCard next=new JournalContentBuilder(data).overviewCards().get(2);
        int nx=left+368;
        JournalV3Visuals.paper(g,nx,y,132,136);
        JournalV3Visuals.section(g,font,Component.translatable("screen.village-quest.journal.home.next").getString(),nx+3,y+3,126,.84f,"scroll");
        var instruction=homeInstruction(next);
        Optional<QuestArtwork.Motif> motif=artworkFor(next);
        if (instruction.isEmpty()) {
            motif.ifPresent(m->JournalV3Visuals.illustration(g,m.largeTexture(),nx+8,top+68,116,32));
            if(motif.isEmpty())JournalV3Visuals.sprite(g,"scroll",nx+50,top+68,32,32);
        }
        var nextTitle=VillageUiTheme.wrapScaled(font,next.subtitle().getString(),116,1.04f);
        int nextTitleY=top+(instruction.isPresent()?69:104);
        int titleLines=Math.min(2,nextTitle.size());
        for(int row=0;row<titleLines;row++)
            JournalV3Visuals.centeredHeading(g,font,nextTitle.get(row),nx+8,nextTitleY+row*10,116,1.04f,INK);
        if (instruction.isPresent()) VillageUiTheme.drawWrappedScaled(g,font,instruction.get().getString(),nx+8,top+92,116,BODY,.76f,8);
        else if(!next.details().isEmpty()) {
            var objective=de.quest.client.ui.QuestObjectiveRows.rows(next.details().getFirst());
            if(!objective.isEmpty()) {
                VillageUiTheme.drawStringScaled(g,font,compact(Component.translatable("screen.village-quest.ui_review.continue_objectives").getString(),116,.74f),nx+8,top+137,INK,.74f);
                for(int i=0;i<Math.min(2,objective.size());i++) {
                    var row=objective.get(i);int ox=nx+8+i*58;
                    VillageUiTheme.drawScaledItem(g,new net.minecraft.world.item.ItemStack(row.item()),ox,top+146,.6f);
                    String count=row.current()+"/"+row.target();
                    float scale=Math.min(.72f,42f/Math.max(1,font.width(count)));
                    VillageUiTheme.drawStringScaled(g,font,count,ox+12,top+148,BODY,scale);
                }
            } else {
                int objectiveY=nextTitleY+titleLines*10+2;
                drawHomeObjective(g,next.details().getFirst(),nx+8,objectiveY,Math.max(1,(top+156-objectiveY)/9));
            }
        }
        JournalV3Visuals.action(g,font,Component.translatable("screen.village-quest.journal.home.open").getString(),
                nx+8,top+158,116,17,within(mouseX,mouseY,nx+8,top+158,116,17));
        if(within(mouseX,mouseY,nx+5,y+21,122,90)) {
            var lines=new ArrayList<Component>();lines.add(next.subtitle());lines.addAll(next.details());
            g.setTooltipForNextFrame(font,lines,mouseX,mouseY);
        }
        drawHomeTasks(g,left,top,mouseX,mouseY);
        int cx=left+322,cy=top+180;
        JournalV3Visuals.paper(g,cx,cy,178,76);
        JournalV3Visuals.heading(g,font,Component.translatable("screen.village-quest.journal.home.chronicle").getString(),cx+10,cy+7,160,1.1f,INK);
        JournalV3Visuals.sprite(g,"banner",cx+8,cy+24,35,47);
        VillageUiTheme.drawWrappedScaled(g,font,Component.translatable("screen.village-quest.journal.home.chronicle_body").getString(),
                cx+49,cy+24,119,BODY,.84f,3);
        JournalV3Visuals.action(g,font,Component.translatable("screen.village-quest.journal.home.chronicle_open").getString(),
                cx+49,cy+56,119,15,within(mouseX,mouseY,cx+49,cy+56,119,15));
    }

    private void drawHomeObjective(GuiGraphics g, Component objective, int x, int y, int visibleLines) {
        float scale=.82f;
        var lines=VillageUiTheme.wrapScaledLines(font,objective.getString(),116,scale);
        for (int i=0;i<Math.min(visibleLines,lines.size());i++) {
            String text=lines.get(i);
            if (i==visibleLines-1 && lines.size()>visibleLines) {
                while (!text.isEmpty() && font.width(text+" …")*scale>116) {
                    int lastSpace=text.lastIndexOf(' ');
                    text=lastSpace<0 ? "" : text.substring(0,lastSpace);
                }
                text=text.isEmpty()?"…":text+" …";
            }
            VillageUiTheme.drawStringScaled(g,font,text,x,y+i*9,BODY,scale);
        }
    }
    static Optional<Component> homeInstruction(JournalCard card) {
        if (!card.details().isEmpty() && card.details().getFirst().getContents()
                instanceof net.minecraft.network.chat.contents.TranslatableContents content
                && content.getKey().startsWith("quest.village-quest.story.living_kingdoms.next."))
            return Optional.of(Component.translatable(content.getKey(),content.getArgs()));
        return Optional.empty();
    }
    private List<JournalCard> homeQuests() {
        return new JournalContentBuilder(data).activeQuestCards().stream()
                .sorted(java.util.Comparator.comparingInt(c -> de.quest.client.config.QuestTrackerFocus.current()
                        .matches(c.id(),c.title()) ? -1 : questPriority(c.id()))).toList();
    }
    record QuestMasterTarget(int x, int y, int width, int height) {}

    static QuestMasterTarget homeQuestMasterTarget(int left, int top) {
        return new QuestMasterTarget(left + 239, top + 184, 70, 15);
    }

    private void drawHomeTasks(GuiGraphics g,int left,int top,int mx,int my) {
        int x=left+CONTENT_X,y=top+180;
        JournalV3Visuals.paper(g,x,y,HOME_TASK_WIDTH,76);
        JournalV3Visuals.sprite(g,"scroll",x+4,y+3,19,19);
        JournalV3Visuals.heading(g,font,Component.translatable("screen.village-quest.journal.home.tasks").getString(),x+25,y+7,110,1.1f,INK);
        var masterTarget = homeQuestMasterTarget(left, top);
        String master=Component.translatable("screen.village-quest.journal.active.questmaster_button").getString();
        JournalV3Visuals.tealButton(g,font,master,masterTarget.x(),masterTarget.y(),
                masterTarget.width(),masterTarget.height(),true,
                within(mx,my,masterTarget.x(),masterTarget.y(),masterTarget.width(),masterTarget.height()));
        if(within(mx,my,masterTarget.x(),masterTarget.y(),masterTarget.width(),masterTarget.height()))g.setTooltipForNextFrame(font,Component.literal(master),mx,my);
        var quests=homeQuests();scrollMax=Math.max(0,quests.size()*28-50);clampScroll();
        g.enableScissor(x+5,y+21,x+HOME_TASK_WIDTH-6,y+71);
        for(int i=0;i<quests.size();i++) {
            var card=quests.get(i);int rowY=y+21+i*28-scrollOffset;
            if(rowY+27<y+21 || rowY>y+71)continue;
            int rowWidth = HOME_TASK_WIDTH - 13;
            JournalV3Visuals.paper(g,x+5,rowY,rowWidth,27);
            if(within(mx,my,x+5,rowY,rowWidth,27))g.fill(x+6,rowY+1,x+rowWidth+4,rowY+26,0x22FFFFFF);
            drawQuestIcon(g,card,x+11,rowY+5);
            VillageUiTheme.drawStringScaled(g,font,compact(card.title().getString(),rowWidth-42,.9f),x+32,rowY+4,INK,.9f);
            VillageUiTheme.drawStringScaled(g,font,compact(card.subtitle().getString(),rowWidth-42,.72f),x+32,rowY+16,BODY,.72f);
            VillageUiTheme.drawStringScaled(g,font,"›",x+rowWidth-5,rowY+9,INK,.9f);
            if(within(mx,my,x+5,rowY,rowWidth,27) && my>=y+21 && my<y+71) {
                var lines=new ArrayList<Component>();lines.add(card.title());lines.addAll(card.details());g.setTooltipForNextFrame(font,lines,mx,my);
            }
        }
        g.disableScissor();VillageUiTheme.drawScrollBar(g,x+HOME_TASK_WIDTH-5,y+22,47,50,quests.size()*28,scrollOffset,scrollMax);
    }
    private boolean handleHomeClick(int mx,int my,int left,int top) {
        for(int i=0;i<4;i++)if(within(mx,my,left+CONTENT_X+i*HOME_NAV_WIDTH,top+141,HOME_NAV_WIDTH,37)) {
            switch (i) {
                case 0 -> openSection(Section.QUESTS);
                case 1 -> openSection(Section.ATLAS);
                case 2 -> openWorld(WorldPage.VILLAGES);
                case 3 -> openWorld(WorldPage.TRUST);
            }
            playClick();
            return true;
        }
        if(within(mx,my,left+376,top+158,116,17)) {
            switch(homeDestination(data)) {
                case QUEST_MASTER -> summonQuestMasterFromJournal();
                case QUESTS -> openHomeQuest(homeQuests().getFirst());
                case VILLAGES -> {
                    openWorld(data.realms.isEmpty() ? WorldPage.VILLAGES : WorldPage.KINGDOM);
                    scrollOffset = 0;
                    expandedCardId = data.realms.isEmpty() ? "network_next" : "council_overview_" + data.realms.getFirst().id();
                }
            }
            playClick();return true;
        }
        if(within(mx,my,left+371,top+236,119,15)) {
            openSection(Section.CHRONICLE);playClick();return true;
        }
        var masterTarget = homeQuestMasterTarget(left, top);
        if(within(mx,my,masterTarget.x(),masterTarget.y(),masterTarget.width(),masterTarget.height())) {summonQuestMasterFromJournal();return true;}
        if(within(mx,my,left+CONTENT_X+5,top+201,HOME_TASK_WIDTH-13,50)) {
            int i=(my-(top+201)+scrollOffset)/28;var quests=homeQuests();
            if(i<quests.size()) {openHomeQuest(quests.get(i));playClick();return true;}
        }
        return false;
    }

    private void openHomeQuest(JournalCard card) {
        openSection(Section.QUESTS);
        questFilter = 0;
        selectQuest(card);
        var index = filteredQuests().indexOf(card);
        scrollOffset = Math.max(0, (index + 1) * QUEST_LIST_ROW - QUEST_LIST_HEIGHT);
    }

    private void drawCard(GuiGraphics graphics, JournalCard card, int x, int y, int cardWidth,
                          int cardHeight, int mouseX, int mouseY) {
        boolean expanded = card.id().equals(expandedCardId);
        boolean hovered = within(mouseX, mouseY, x, y, cardWidth, cardHeight);
        JournalV3Visuals.paper(graphics,x,y,cardWidth,cardHeight);
        if(hovered)graphics.fill(x+3,y+3,x+cardWidth-3,y+cardHeight-3,0x12FFFFFF);
        if ((section == Section.WORLD || section == Section.CHRONICLE) && card.id().equals(focusedNetworkCard))
            graphics.fill(x+3,y+3,x+cardWidth-3,y+5,TEAL);
        graphics.fill(x + 6, y + 6, x + 8, y + cardHeight - 6, card.accent());
        int headingInset = headingInset(card);
        if (section!=Section.QUESTS) artworkFor(card).ifPresent(motif -> JournalV3Visuals.thumbnail(graphics,
                motif.smallTexture(), x + 12, y + 5, 64, 24));
        List<String> headings = cardHeadingLines(card,cardWidth);
        for(int i=0;i<headings.size();i++) JournalV3Visuals.heading(graphics,font,headings.get(i),
                x+headingInset,y+6+i*10,cardWidth-headingInset-headingControlsWidth(card),.92f,INK);
        List<String> subtitles = (card.id().equals("overview_next") || card.id().equals("network_next"))
                ? wrapText(card.subtitle().getString(), Math.round((cardWidth - headingInset - 28) / CARD_BODY_SCALE))
                : List.of(compact(card.subtitle().getString(), cardWidth - headingInset - 28, CARD_BODY_SCALE));
        for (int i = 0; i < subtitles.size(); i++) {
            VillageUiTheme.drawStringScaled(graphics, font, subtitles.get(i),
                    x + headingInset, y + 18 + (headings.size()-1)*10 + i * CARD_DETAIL_STEP, BODY, CARD_BODY_SCALE);
        }
        boolean distinction = card.id().equals("council_distinction");
        if (distinction) {
            JournalV3Visuals.sprite(graphics,"banner",x+cardWidth-27,y+4,19,19);
            if (hovered) graphics.setTooltipForNextFrame(font,card.subtitle(),mouseX,mouseY);
        } else if (section!=Section.QUESTS) {
            graphics.fill(x+cardWidth-23,y+4,x+cardWidth-5,y+22,TEAL);
            JournalV3Visuals.chevron(graphics,x+cardWidth-22,y+5,16,expanded);
            if (within(mouseX,mouseY,x+cardWidth-23,y+4,18,18))
                graphics.setTooltipForNextFrame(font,Component.translatable(expanded
                        ? "screen.village-quest.journal.collapse_details" : "screen.village-quest.journal.expand_details"),mouseX,mouseY);
        }
        if (isActiveQuestCard(card)) {
            boolean pinned = de.quest.client.config.QuestTrackerFocus.current().matches(card.id(), card.title());
            int px = x + cardWidth - 55, py = y + 4;
            graphics.fill(px, py, px + 20, py + 18, pinned ? TEAL : 0xFFC9AF7F);
            int ink = pinned ? 0xFFF5E4BA : INK;
            graphics.fill(px+6,py+4,px+14,py+6,ink);
            graphics.fill(px+8,py+6,px+12,py+11,ink);
            graphics.fill(px+5,py+10,px+15,py+12,ink);
            graphics.fill(px+9,py+12,px+11,py+16,ink);
            if (within(mouseX,mouseY,px,py,20,18)) graphics.setTooltipForNextFrame(font,
                    Component.translatable("screen.village-quest.tracker."+(pinned?"unpin":"pin")), mouseX,mouseY);
        }
        if (!(section == Section.QUESTS && isExpedition(card)) && (card.cancelAction() == JournalActionPayload.ACTION_RAPHAEL_NOTEBOOK
                || card.cancelAction() == JournalActionPayload.ACTION_FERRY_JOURNAL
                || card.cancelAction() == JournalActionPayload.ACTION_STORY_REWARDS
                || JournalActionPayload.isExpeditionAction(card.cancelAction())
                || card.cancelAction() == JournalActionPayload.ACTION_DISCOVERIES
                || card.cancelAction() == JournalActionPayload.ACTION_HALL)) {
            int bx = x + cardWidth - 87, by = y + 3;
            graphics.fill(bx, by, bx + 18, by + 19, TEAL);
            boolean expedition = isExpedition(card);
            boolean reward = card.cancelAction() == JournalActionPayload.ACTION_STORY_REWARDS;
            boolean discoveries = card.cancelAction() == JournalActionPayload.ACTION_DISCOVERIES
                    || card.cancelAction() == JournalActionPayload.ACTION_HALL;
            VillageUiTheme.drawStringScaled(graphics, font, expedition || discoveries ? "◇" : reward ? "+" : "♪", bx + 5, by + 5, 0xFFF5E4BA, 1.0f);
            if (within(mouseX, mouseY, bx, by, 18, 19)) graphics.setTooltipForNextFrame(font,
                    Component.translatable(card.cancelAction() == JournalActionPayload.ACTION_HALL ? "quest.village-quest.hall.title"
                            : discoveries ? "quest.village-quest.phase_b.chronicle_title"
                            : reward ? "quest.village-quest.reward.claim" : expedition ? "quest.village-quest.ferry.adventure.journal"
                            : "quest.village-quest.raphael.notebook"), mouseX, mouseY);
        } else if (card.cancelAction() >= 0 && !distinction && section != Section.QUESTS) {
            int cx=x+cardWidth-78,cy=y+12;
            if(pendingCancelAction==card.cancelAction()) graphics.fill(cx-9,cy-9,cx+10,cy+10,0x44AA3027);
            if(within(mouseX,mouseY,cx-9,cy-9,18,19)) graphics.setTooltipForNextFrame(font,
                    Component.translatable("screen.village-quest.ui_review.cancel_confirm"),mouseX,mouseY);
            for(int i=-5;i<=5;i++) {
                graphics.fill(cx+i,cy+i,cx+i+2,cy+i+2,0xFFAA3027);
                graphics.fill(cx+i,cy-i,cx+i+2,cy-i+2,0xFFAA3027);
            }
        }

        boolean socialGuild = card.id().equals("social_guild") && reputation != null;
        if (socialGuild) {
            int barX = x + CARD_TEXT_INSET, barY = y + 30, barWidth = cardWidth - CARD_TEXT_INSET - 18;
            graphics.fill(barX, barY, barX + barWidth, barY + 4, FRAME_DARK);
            int trust = reputation.guildTrust();
            graphics.fill(barX, barY, barX + ReputationPanel.progressPixels(trust, barWidth), barY + 4, TEAL);
            VillageUiTheme.drawStringScaled(graphics, font, Integer.toString(ReputationPanel.progressFloor(trust)), barX, barY + 6, BODY, 0.6f);
            String target = Integer.toString(ReputationPanel.progressTarget(trust));
            VillageUiTheme.drawStringScaled(graphics, font, target, barX + barWidth - Math.round(font.width(target) * 0.6f), barY + 6, BODY, 0.6f);
        }
        if (!expanded) {
            return;
        }
        int lineY = y + collapsedCardHeight(card, cardWidth) + (socialGuild ? 17 : 0);
        if (section==Section.QUESTS) {
            drawQuestDetails(graphics,card,x,lineY,cardWidth,mouseX,mouseY);
            return;
        }
        if (card.id().equals("overview_progress")) {
            for (int i = 0; i < card.details().size(); i++) {
                VillageUiTheme.drawStringScaled(graphics, font,
                        compact(card.details().get(i).getString(), (cardWidth - CARD_TEXT_INSET - 18) / 2, CARD_BODY_SCALE),
                        x + CARD_TEXT_INSET + (i % 2) * (cardWidth - CARD_TEXT_INSET - 18) / 2,
                        lineY + (i / 2) * CARD_DETAIL_STEP, BODY, CARD_BODY_SCALE);
            }
            return;
        }
        ReputationService.ReputationTrack reputationTrack = reputationTrack(card);
        if (reputationTrack != null) {
            ReputationProgress progress = reputationProgress(reputationTrack);
            String progressLabel = progress.complete()
                    ? Component.translatable("screen.village-quest.journal.v2.reputation.progress.complete").getString()
                    : Component.translatable("screen.village-quest.journal.v2.reputation.progress",
                            progress.current(), progress.target()).getString();
            VillageUiTheme.drawStringScaled(graphics, font,
                    compact(progressLabel, cardWidth - CARD_TEXT_INSET - 18, 0.64f),
                    x + CARD_TEXT_INSET, lineY, BODY, 0.64f);

            int barX = x + CARD_TEXT_INSET;
            int barY = lineY + 9;
            int barWidth = cardWidth - CARD_TEXT_INSET - 18;
            graphics.fill(barX, barY, barX + barWidth, barY + 6, FRAME_DARK);
            graphics.fill(barX + 1, barY + 1, barX + barWidth - 1, barY + 5, 0xFF6A4A2B);
            int range = Math.max(1, progress.target() - progress.floor());
            int earned = progress.complete()
                    ? range
                    : Math.max(0, Math.min(range, progress.current() - progress.floor()));
            int filled = Math.round((barWidth - 2) * (earned / (float) range));
            if (filled > 0) {
                graphics.fill(barX + 1, barY + 1, barX + 1 + filled, barY + 5, card.accent());
            }
            lineY += REPUTATION_PROGRESS_HEIGHT;
        }
        for (var line : compactDetails(card, cardWidth)) {
            VillageUiTheme.drawStringScaled(graphics, font, line.text(),
                    x + CARD_TEXT_INSET, lineY, line.complete()?0xFF306C42:BODY, CARD_BODY_SCALE);
            lineY += CARD_DETAIL_STEP;
        }
        if (socialGuild) drawTrustRules(graphics,x+CARD_TEXT_INSET,lineY,cardWidth-CARD_TEXT_INSET-14);
    }

    private static final String QUEST_GIVER_KEY = "screen.village-quest.journal.quest_giver";
    private static final String QUEST_REWARD_HEADING = "screen.village-quest.questmaster.rewards";

    private int drawQuestDetails(GuiGraphics g,JournalCard card,int x,int y,int width,int mouseX,int mouseY) {
        int row=y;
        var artwork=detailArtwork(card);
        boolean localStory=card.id().startsWith("story:local:");
        boolean drawing=card.id().equals("special:inn_drawing");
        if (artwork.isPresent() && !localStory && !drawing) {
            if (g!=null) JournalV3Visuals.illustration(g,artwork.orElseThrow(),x+12,row,width-24,61);
            row+=66;
        }
        var giver=new ArrayList<Component>();
        var context=new ArrayList<Component>();
        var objectives=new ArrayList<Component>();
        var progress=new ArrayList<Component>();
        var rewards=new ArrayList<Component>();
        var rules=new ArrayList<Component>();
        var location=new ArrayList<Component>();
        var clues=new ArrayList<Component>();
        var controls=new ArrayList<Component>();
        boolean rewardBlock=false;
        boolean first=true;
        boolean hasObjective=isActiveQuestCard(card)
                || card.cancelAction()==JournalActionPayload.ACTION_CANCEL_DAILY
                || card.cancelAction()==JournalActionPayload.ACTION_CANCEL_WEEKLY;
        for (Component detail : card.details()) {
            String key=detail.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t?t.getKey():"";
            if (key.equals(QUEST_REWARD_HEADING)) rewardBlock=true;
            else if (rewardBlock || key.equals("quest.village-quest.reward.preview")
                    || key.equals("quest.village-quest.reward.preview_item")) rewards.add(detail);
            else if (key.equals(QUEST_GIVER_KEY)) giver.add(detail);
            else if (localStory && key.endsWith(".rules")) rules.add(detail);
            else if (localStory && key.equals("screen.village-quest.ui_review.objective_row")) objectives.add(detail);
            else if (first && hasObjective && !localStory) objectives.add(detail);
            else if (drawing && key.endsWith(".location")) location.add(detail);
            else if (drawing && key.contains(".clue_")) clues.add(detail);
            else if (drawing && key.endsWith(".controls")) controls.add(detail);
            else if (key.contains(".progress") || !de.quest.quest.QuestObjectiveProgress.parts(detail).isEmpty()
                    || de.quest.quest.QuestObjectiveProgress.quantity(detail).isPresent()) progress.add(detail);
            else context.add(detail);
            first=false;
        }
        var shownObjectives=new java.util.HashSet<String>();
        objectives=uniqueObjectiveRows(objectives,shownObjectives);
        progress=uniqueObjectiveRows(progress,shownObjectives);
        if (g!=null && !giver.isEmpty()) JournalV3Visuals.sprite(g,"handshake",x+13,row,11,11);
        for (Component source : giver) row=drawQuestDetailLine(g,source,x+27,row,width-43,TEAL,false);
        row=drawQuestDetailSection(g,"screen.village-quest.journal.detail.objectives",objectives,x,row,width,true);
        row=drawQuestDetailSection(g,"screen.village-quest.journal.detail.progress",progress,x,row,width,true);
        row=drawQuestRewardSection(g,rewards,x,row,width,mouseX,mouseY);
        if (drawing && !context.isEmpty())
            row=drawQuestDetailSection(g,"screen.village-quest.journal.detail.story",context,x,row,width,false);
        else for (Component source : context) row=drawQuestDetailLine(g,source,x+14,row,width-30,BODY,false);
        row=drawQuestDetailSection(g,"screen.village-quest.journal.detail.location",location,x,row,width,false);
        row=drawQuestDetailSection(g,"screen.village-quest.journal.detail.clues",clues,x,row,width,false);
        row=drawQuestDetailSection(g,"screen.village-quest.journal.detail.controls",controls,x,row,width,false);
        row=drawQuestDetailSection(g,"screen.village-quest.notice_journey.story_details",rules,x,row,width,false);
        if (drawing) {
            if (g!=null) VillageUiTheme.blitScaled(g,net.minecraft.resources.Identifier.fromNamespaceAndPath("village-quest",
                    "textures/gui/artwork/ruin_sketch.png"),x+(width-68)/2,row+5,68,68,128,128);
            row+=76;
        }
        if (artwork.isPresent() && localStory) {
            if (g!=null) JournalV3Visuals.illustration(g,artwork.orElseThrow(),x+12,row+5,width-24,45);
            row+=55;
        }
        return row-y+5;
    }

    private int drawQuestRewardSection(GuiGraphics g,List<Component> lines,int x,int y,int width,int mouseX,int mouseY) {
        if (lines.isEmpty()) return y;
        if (g!=null) {
            g.fill(x+13,y+2,x+width-14,y+3,FRAME_LIGHT);
            JournalV3Visuals.heading(g,font,Component.translatable(QUEST_REWARD_HEADING).getString(),x+14,y+6,width-29,.88f,INK);
        }
        int row=y+19;
        for (var line : lines) {
            if (line.getStyle().getHoverEvent() instanceof net.minecraft.network.chat.HoverEvent.ShowItem item) {
                var stack=item.item().create();
                if (g!=null) {
                    g.renderFakeItem(stack,x+13,row);
                    int viewportTop=(height-WINDOW_HEIGHT)/2+QUEST_TOP;
                    if (within(mouseX,mouseY,x+13,row,width-28,18)
                            && mouseY>=viewportTop && mouseY<viewportTop+QUEST_BOTTOM-QUEST_TOP)
                        g.setTooltipForNextFrame(font,stack.is(de.quest.registry.ModItems.CROWN) || stack.is(de.quest.registry.ModItems.SILVERMARK)
                                ? List.of(line) : getTooltipFromItem(minecraft,stack),mouseX,mouseY);
                }
                row=Math.max(row+18,drawQuestDetailLine(g,line,x+34,row+4,width-50,BODY,false));
            } else row=drawQuestDetailLine(g,line,x+14,row,width-30,BODY,false);
        }
        return row;
    }

    static ArrayList<Component> uniqueObjectiveRows(List<Component> sources,java.util.Set<String> shown) {
        var rows=new ArrayList<Component>();
        for (Component source : sources) for (Component part : de.quest.quest.QuestObjectiveProgress.separate(source)) {
            String text=part.getString().strip();
            if (!text.isEmpty() && shown.add(text)) rows.add(part);
        }
        return rows;
    }

    private int drawQuestDetailSection(GuiGraphics g,String key,List<Component> lines,int x,int y,int width,boolean objective) {
        if (lines.isEmpty()) return y;
        if (g!=null) {
            g.fill(x+13,y+2,x+width-14,y+3,FRAME_LIGHT);
            JournalV3Visuals.heading(g,font,Component.translatable(key).getString(),x+14,y+6,width-29,.88f,INK);
        }
        int row=y+19;
        for (Component source : lines)
            row=drawQuestDetailLine(g,source,x+14,row,width-30,objective?INK:BODY,objective);
        return row;
    }

    private int drawQuestDetailLine(GuiGraphics g,Component source,int x,int y,int width,int color,boolean objective) {
        boolean complete=objective && de.quest.quest.QuestObjectiveProgress.complete(source);
        var quantity=objective?de.quest.quest.QuestObjectiveProgress.quantity(source):Optional.<de.quest.quest.QuestObjectiveProgress.Quantity>empty();
        if (g!=null && objective) VillageUiTheme.drawStringScaled(g,font,complete?"✓":"›",x,y,
                complete?0xFF306C42:TEAL,QUEST_DETAIL_SCALE);
        int inset=objective?10:0;
        for (String line : VillageUiTheme.wrapScaledLines(font,source.getString(),width-inset,QUEST_DETAIL_SCALE)) {
            if (g!=null) VillageUiTheme.drawStringScaled(g,font,line,x+inset,y,complete?0xFF306C42:color,QUEST_DETAIL_SCALE);
            y+=QUEST_DETAIL_STEP;
        }
        if (quantity.isPresent()) {
            int barWidth=Math.min(110,width-inset);
            if (g!=null) {
                g.fill(x+inset,y,x+inset+barWidth,y+2,0xFFC6AA76);
                int filled=quantity.orElseThrow().pixels(barWidth);
                if (filled>0) g.fill(x+inset,y,x+inset+filled,y+2,TEAL);
            }
            y+=5;
        }
        return y;
    }

    private int drawTrustRules(GuiGraphics g,int x,int y,int width) {
        int half=(width-10)/2;
        boolean editable=reputation.enabled() && reputation.writable();
        int left=trustSection(g,x,y,editable?half:width,ReputationPanel.text("trust_benefits"),
                ReputationPanel.trustBenefits(reputation));
        if (!editable) return left;
        int right=trustSection(g,x+half+10,y,half,ReputationPanel.text("trust_earning"),ReputationPanel.trustSources());
        int row=y+Math.max(left,right)+2;
        row=drawTrustNote(g,ReputationPanel.text("trust_other_requirements"),x,row,width,MUTED)+5;
        if (reputation.rewardPercent()>0)
            row=drawTrustNote(g,ReputationPanel.text("trust_bonus_note"),x,row,width,MUTED)+3;
        int limitsHeight=trustSection(null,x,row,width-12,ReputationPanel.text("trust_limits"),trustLimitRows());
        if (g!=null) {
            g.fill(x,row,x+width,row+limitsHeight+8,0xffc8ac7c);
            g.fill(x+1,row+1,x+width-1,row+limitsHeight+7,0xffedd9b0);
            trustSection(g,x+6,row+4,width-12,ReputationPanel.text("trust_limits"),trustLimitRows());
        }
        row+=limitsHeight+13;
        if (trustLineVisible(g,row,.84f))
            JournalV3Visuals.heading(g,font,ReputationPanel.text("trust_bond").getString(),x,row,width,.84f,INK);
        row+=13;
        int optionWidth=(width-32)/2;
        var one=ReputationPanel.text("trust_requests");
        var two=ReputationPanel.text("trust_mix");
        int optionHeight=Math.max(trustOption(g,x,row,optionWidth,
                Integer.toString(de.quest.shrine.VillageBondProgression.TRUSTED_REQUESTS),one),
                trustOption(g,x+width-optionWidth,row,optionWidth,
                        "1 + "+de.quest.shrine.VillageBondProgression.MAX_TRADES,two));
        if (trustLineVisible(g,row+7,.78f)) JournalV3Visuals.centeredHeading(g,font,ReputationPanel.text("trust_or").getString(),
                x+optionWidth,row+7,width-2*optionWidth,.78f,INK);
        row+=optionHeight+4;
        row=drawTrustNote(g,ReputationPanel.text("trust_mandate"),x,row,width,BODY);
        row=drawTrustNote(g,ReputationPanel.text("trust_local_exclusion"),x,row,width,MUTED);
        return row-y+4;
    }

    private List<ReputationPanel.RuleLine> trustLimitRows() {
        return List.of(
                new ReputationPanel.RuleLine("+",ReputationPanel.text("trust_limit_guild",
                        de.quest.reputation.SocialReputationRules.REPEATABLE_GUILD_CAP),TEAL),
                new ReputationPanel.RuleLine("+",ReputationPanel.text("trust_limit_local",
                        de.quest.reputation.SocialReputationRules.REPEATABLE_VILLAGE_CAP),TEAL));
    }

    private int trustOption(GuiGraphics g,int x,int y,int width,String number,Component label) {
        int bottom=drawTrustNote(null,label,x+6,y+17,width-12,BODY)+4;
        if (g!=null) {
            g.fill(x,y,x+width,bottom,0xffc8ac7c);
            g.fill(x+1,y+1,x+width-1,bottom-1,0xffedd9b0);
            if (trustLineVisible(g,y+4,1.05f)) JournalV3Visuals.centeredHeading(g,font,number,x,y+4,width,1.05f,TEAL);
            drawTrustNote(g,label,x+6,y+17,width-12,BODY);
        }
        return bottom-y;
    }

    private int trustSection(GuiGraphics g,int x,int y,int width,Component title,List<ReputationPanel.RuleLine> notes) {
        if (g!=null) g.fill(x,y,x+width,y+12,0xffe6cea1);
        if (trustLineVisible(g,y+2,.84f))
            JournalV3Visuals.heading(g,font,title.getString(),x+3,y+2,width-6,.84f,INK);
        int row=y+15;
        for (var note : notes) {
            if (trustLineVisible(g,row,.86f)) VillageUiTheme.drawStringScaled(g,font,note.symbol(),x,row,note.color(),.86f);
            row=drawTrustNote(g,note.text(),x+10,row,width-10,note.color())+2;
        }
        return row-y;
    }

    private int drawTrustNote(GuiGraphics g,Component note,int x,int y,int width,int color) {
        int row=y;
        for (String line : VillageUiTheme.wrapScaledLines(font,note.getString(),width,.8f)) {
            if (trustLineVisible(g,row,.8f)) VillageUiTheme.drawStringScaled(g,font,line,x,row,color,.8f);
            row+=9;
        }
        return row;
    }

    private boolean trustLineVisible(GuiGraphics g,int y,float scale) {
        int top=(height-WINDOW_HEIGHT)/2;
        return g!=null && y>=top+contentTop() && y+font.lineHeight*scale<=top+contentBottom();
    }

    private void drawFooterButtons(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        if(section==Section.OVERVIEW)return;
        if (section==Section.QUESTS) {
            var focus = de.quest.client.config.QuestTrackerFocus.current();
            if (!UiTestTour.active()) {
                int moveX = left + TRACKER_MOVE_X;
                int moveY = top + QUEST_FILTER_Y;
                drawButton(graphics, moveX, moveY, TRACKER_MOVE_WIDTH,
                        Component.translatable("screen.village-quest.tracker.placement.title").getString(),
                        within(mouseX, mouseY, moveX, moveY, TRACKER_MOVE_WIDTH, BUTTON_HEIGHT));
            }
            int x=left+TRACKER_MODE_X,y=top+QUEST_FILTER_Y;
            boolean hover=within(mouseX,mouseY,x,y,TRACKER_MODE_WIDTH,BUTTON_HEIGHT);
            drawButton(graphics,x,y,TRACKER_MODE_WIDTH,Component.translatable(
                    "screen.village-quest.tracker."+(focus.onlyPinned()?"only":"all")).getString(),
                    hover);
            if(hover) graphics.setTooltipForNextFrame(font,
                    Component.translatable("screen.village-quest.tracker.filter_hint"),mouseX,mouseY);
        }
        int doneX = left + WINDOW_WIDTH - FOOTER_RIGHT_INSET - DONE_BUTTON_WIDTH;
        if (section == Section.JOURNEY && journeyHasCompactFooter()) {
            drawButton(graphics, doneX, top + BUTTON_Y, DONE_BUTTON_WIDTH,
                    Component.translatable("screen.village-quest.journal.done").getString(),
                    within(mouseX, mouseY, doneX, top + BUTTON_Y, DONE_BUTTON_WIDTH, BUTTON_HEIGHT));
            return;
        }
        int questMasterX = doneX - 84;
        int prosperityX = questMasterX - 74;
        int mapX = prosperityX - 58;
        if (data.hasCaravanLedger) {
            drawButton(graphics, mapX, top + BUTTON_Y, 52,
                    Component.translatable("screen.village-quest.journal.v2.button.map").getString(),
                    within(mouseX, mouseY, mapX, top + BUTTON_Y, 52, BUTTON_HEIGHT));
            if (data.activeQuests.stream().anyMatch(quest ->
                    de.quest.client.ui.QuestGuidance.routes(quest.entry().shortObjective())
                    && de.quest.client.ui.QuestGuidance.pinnedAllows(quest.entry().shortObjective())))
                de.quest.client.ui.QuestGuidance.frame(graphics,mapX,top + BUTTON_Y,52,BUTTON_HEIGHT);
        }
        if (canOpenProsperity()) {
            drawButton(graphics, prosperityX, top + BUTTON_Y, 68,
                    Component.translatable("screen.village-quest.journal.v2.button.prosperity").getString(),
                    within(mouseX, mouseY, prosperityX, top + BUTTON_Y, 68, BUTTON_HEIGHT));
        }
        drawButton(graphics, questMasterX, top + BUTTON_Y, 78,
                Component.translatable("screen.village-quest.journal.active.questmaster_button").getString(),
                within(mouseX, mouseY, questMasterX, top + BUTTON_Y, 78, BUTTON_HEIGHT));
        drawButton(graphics, doneX, top + BUTTON_Y, DONE_BUTTON_WIDTH,
                Component.translatable("screen.village-quest.journal.done").getString(),
                within(mouseX, mouseY, doneX, top + BUTTON_Y, DONE_BUTTON_WIDTH, BUTTON_HEIGHT));
    }

    private void drawButton(GuiGraphics graphics, int x, int y, int buttonWidth, String label, boolean hovered) {
        VillageUiTheme.drawButton(graphics, font, x, y, buttonWidth, BUTTON_HEIGHT,
                label, true, hovered, false);
    }

    @Override
    protected boolean handleMouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.handleMouseClicked(click, doubled);
        }
        int left = (width - WINDOW_WIDTH) / 2;
        int top = (height - WINDOW_HEIGHT) / 2;
        int mouseX = responsiveMouseX(click.x(), WINDOW_WIDTH, WINDOW_HEIGHT);
        int mouseY = responsiveMouseY(click.y(), WINDOW_WIDTH, WINDOW_HEIGHT);
        if (statsOffer) {
            int x = (width - STATS_WIDTH) / 2, y = (height - STATS_HEIGHT) / 2;
            if (within(mouseX, mouseY, x + 12, y + 75, 128, 21)) {
                statsOffer = false;
                minecraft.gui.setScreen(new StatsConsentScreen(this));
                return true;
            }
            if (within(mouseX, mouseY, x + 144, y + 75, 128, 21)) {
                statsOffer = false;
                return true;
            }
            if (within(mouseX, mouseY, x, y, STATS_WIDTH, STATS_HEIGHT)) return true;
            statsOffer = false;
        }
        if(within(mouseX,mouseY,left+WINDOW_WIDTH-25,top+3,20,20)) {onClose();return true;}
        if (within(mouseX,mouseY,left+SETTINGS_X,top+SETTINGS_Y,SETTINGS_SIZE,SETTINGS_SIZE)) {
            UiNavigation.open(Target.SETTINGS);
            return true;
        }
        for(int i=0;i<NAV_SECTIONS.length;i++) {
            int x=left+TAB_X+i*(TAB_WIDTH+TAB_GAP);
            if(within(mouseX,mouseY,x,top+TAB_Y,TAB_WIDTH,TAB_HEIGHT)) {
                pendingCancelAction=-1;
                returnToJourney=false;
                openSection(NAV_SECTIONS[i]);playClick();return true;
            }
        }
        for (int i=0;i<NAV_LINKS.size();i++) {
            if (within(mouseX,mouseY,left+tabLinkX(i),top+TAB_Y,TAB_LINK_WIDTH,TAB_HEIGHT)) {
                pendingCancelAction=-1;
                returnToJourney=false;
                openSection(NAV_LINKS.get(i)); playClick(); return true;
            }
        }

        if (section == Section.ATLAS) {
            return handleAtlasMouseClicked(mouseX, mouseY, left, top)
                    || super.handleMouseClicked(click, doubled);
        }

        if (isTrustPage() && data.hasCaravanLedger && within(mouseX,mouseY,left+325,top+44,92,16)) {
            UiNavigation.open(Target.CARAVAN_MAP,"bonds"); return true;
        }
        if (section == Section.WORLD && handleNetworkTab(mouseX, mouseY, left, top)) return true;
        if (section == Section.CHRONICLE && handleChronicleControl(mouseX, mouseY, left, top)) return true;
        if (section == Section.OVERVIEW) return handleHomeClick(mouseX,mouseY,left,top);
        if (section == Section.JOURNEY && handleJourneyClick(mouseX, mouseY, left, top)) return true;
        if (section == Section.QUESTS && returnToJourney
                && within(mouseX, mouseY, left + CONTENT_X, top + BUTTON_Y, 130, BUTTON_HEIGHT)) {
            returnToJourney = false;
            openSection(Section.JOURNEY);
            playClick();
            return true;
        }

        if (section == Section.QUESTS && !UiTestTour.active() && click.button() == InputConstants.MOUSE_BUTTON_LEFT
                && within(mouseX, mouseY, left + TRACKER_MOVE_X, top + QUEST_FILTER_Y, TRACKER_MOVE_WIDTH, BUTTON_HEIGHT)) {
            minecraft.gui.setScreen(new QuestTrackerPlacementScreen(this));
            playClick();
            return true;
        }
        if (section==Section.QUESTS && within(mouseX,mouseY,left+TRACKER_MODE_X,top+QUEST_FILTER_Y,TRACKER_MODE_WIDTH,BUTTON_HEIGHT)) {
            if (!UiTestTour.active()) de.quest.client.config.QuestTrackerFocus.current().toggleOnlyPinned();
            playClick(); return true;
        }
        if (section==Section.QUESTS && within(mouseX,mouseY,left+QUEST_X,top+QUEST_FILTER_Y,
                QUEST_FILTER_WIDTH*QUEST_FILTERS.length,BUTTON_HEIGHT)) {
            questFilter=(mouseX-left-QUEST_X)/QUEST_FILTER_WIDTH;
            scrollOffset=questDetailScroll=0;
            pendingCancelAction=-1;
            playClick();
            return true;
        }
        if (section==Section.QUESTS && questFilter==1) {
            int detailX=left+QUEST_X+QUEST_LIST_WIDTH+QUEST_GAP;
            int row=top+QUEST_BOTTOM-19;
            if (within(mouseX,mouseY,detailX+12,row,117,BUTTON_HEIGHT)) {
                summonQuestMasterFromJournal(); return true;
            }
            if (within(mouseX,mouseY,detailX+137,row,114,BUTTON_HEIGHT)) {
                openSection(Section.JOURNEY); return true;
            }
        }

        int doneX = left + WINDOW_WIDTH - FOOTER_RIGHT_INSET - DONE_BUTTON_WIDTH;
        if (section == Section.JOURNEY) {
            if (within(mouseX, mouseY, doneX, top + BUTTON_Y, DONE_BUTTON_WIDTH, BUTTON_HEIGHT)) {
                onClose();
                return true;
            }
            return super.handleMouseClicked(click, doubled);
        }
        int questMasterX = doneX - 84;
        int prosperityX = questMasterX - 74;
        int mapX = prosperityX - 58;
        if (data.hasCaravanLedger && within(mouseX, mouseY, mapX, top + BUTTON_Y, 52, BUTTON_HEIGHT)) {
            openRouteMap();
            return true;
        }
        if (canOpenProsperity()
                && within(mouseX, mouseY, prosperityX, top + BUTTON_Y, 68, BUTTON_HEIGHT)) {
            openProsperity();
            return true;
        }
        if (within(mouseX, mouseY, questMasterX, top + BUTTON_Y, 78, BUTTON_HEIGHT)) {
            summonQuestMasterFromJournal();
            return true;
        }
        if (within(mouseX, mouseY, doneX, top + BUTTON_Y, DONE_BUTTON_WIDTH, BUTTON_HEIGHT)) {
            onClose();
            return true;
        }

        var cards = section==Section.QUESTS ? filteredQuests() : cardsForSection();
        int cardX = left + cardXOffset();
        int cardWidth = cardWidth();
        int y = top + contentTop() - scrollOffset;
        if (section==Section.QUESTS) {
            cardX=left+QUEST_X;
            int listTop=top+QUEST_TOP+QUEST_LIST_INSET;
            if (within(mouseX,mouseY,cardX,listTop,QUEST_LIST_WIDTH,QUEST_LIST_HEIGHT)) {
                int row=(mouseY-listTop+scrollOffset)/QUEST_LIST_ROW;
                if (row<cards.size()) { selectQuest(cards.get(row)); playClick(); return true; }
                return false;
            }
            var selected=selectedQuest(cards);
            if (selected==null) return false;
            cards=List.of(selected);
            expandedCardId=selected.id();
            cardX+=QUEST_LIST_WIDTH+QUEST_GAP;
            cardWidth=QUEST_WIDTH-QUEST_LIST_WIDTH-QUEST_GAP;
            boolean expedition = isExpedition(selected) && selected.cancelAction() >= 0;
            boolean active = isActiveQuestCard(selected) && questFilter==0;
            int bx = cardX + 8, by = top + QUEST_BOTTOM - 19, bw = cardWidth - 16;
            var pause = active ? storyPause(selected) : null;
            var abandon = active ? abandonment(selected) : null;
            if (pause != null && abandon != null && within(mouseX,mouseY,bx,by-22,bw,BUTTON_HEIGHT)) {
                sendStoryPause(pause);
                return true;
            }
            if (questFilter==2 && within(mouseX,mouseY,bx,by,bw,BUTTON_HEIGHT)) {
                openJournalDetail(JournalActionPayload.ACTION_STORY_REWARDS,selected.id());
                return true;
            }
            if (expedition) {
                int actionWidth = active ? (bw-6)/2 : bw;
                if (within(mouseX,mouseY,bx,by,actionWidth,BUTTON_HEIGHT)) {
                    openJournalDetail(selected.cancelAction(), selected.id());
                    playClick();
                    return true;
                }
                bx += actionWidth + 6;
                bw -= actionWidth + 6;
            }
            String shortcut=questShortcut(selected);
            if (!shortcut.isEmpty() && !expedition) {
                int actionWidth=active?(bw-6)/2:bw;
                if (within(mouseX,mouseY,bx,by,actionWidth,BUTTON_HEIGHT)) {
                    if (List.of("council","kingdom","charter").contains(shortcut))
                        UiNavigation.open(Target.COUNCIL,shortcut.equals("council")?"mediation":shortcut);
                    else UiNavigation.open(Target.CARAVAN_MAP,shortcut);
                    playClick();
                    return true;
                }
                bx+=actionWidth+6;
                bw-=actionWidth+6;
            }
            if (active && within(mouseX,mouseY,bx,by,bw,BUTTON_HEIGHT)) {
                if (abandon != null) {
                    if (!UiTestTour.active()) confirmAbandon(selected, abandon);
                } else if (pause != null) {
                    sendStoryPause(pause);
                }
                return true;
            }
            y=top+QUEST_TOP-questDetailScroll;
        }
        for (JournalCard card : cards) {
            int height = cardHeight(card, cardWidth);
            if (mouseY >= top + (section==Section.QUESTS?QUEST_TOP:contentTop())
                    && mouseY < top + (section==Section.QUESTS?QUEST_BOTTOM:contentBottom()) && within(mouseX, mouseY, cardX, y, cardWidth, height)) {
                if (section == Section.WORLD || section == Section.CHRONICLE) focusedNetworkCard = card.id();
                if (isActiveQuestCard(card) && within(mouseX,mouseY,cardX+cardWidth-55,y+4,20,18)) {
                    pendingCancelAction=-1;
                    if (!UiTestTour.active()) de.quest.client.config.QuestTrackerFocus.current().toggle(card.id(),card.title());
                    playClick(); return true;
                }
                if (card.id().equals("council_distinction")) {
                    UiTestTour.send(new JournalActionPayload(card.cancelAction()));
                    playClick();
                    return true;
                }
                if (card.cancelAction() >= 0 && (section != Section.QUESTS || !isExpedition(card)
                        && (abandonment(card) == null || card.cancelAction()==JournalActionPayload.ACTION_RAPHAEL_NOTEBOOK))
                        && within(mouseX, mouseY, cardX + cardWidth - 87, y + 3, 18, 19)) {
                    if(card.cancelAction()==JournalActionPayload.ACTION_RAPHAEL_NOTEBOOK
                            || card.cancelAction()==JournalActionPayload.ACTION_FERRY_JOURNAL
                            || card.cancelAction()==JournalActionPayload.ACTION_STORY_REWARDS
                            || JournalActionPayload.isExpeditionAction(card.cancelAction())
                            || card.cancelAction()==JournalActionPayload.ACTION_DISCOVERIES
                            || card.cancelAction()==JournalActionPayload.ACTION_HALL
                            || pendingCancelAction==card.cancelAction()) {
                        openJournalDetail(card.cancelAction(), card.id());
                        pendingCancelAction=-1;
                    } else pendingCancelAction=card.cancelAction();
                    playClick();
                    return true;
                }
                if (card.id().equals("social_recent")) { openSection(Section.CHRONICLE); playPageTurn(); return true; }
                pendingCancelAction=-1;
                if (section==Section.QUESTS) return true;
                expandedCardId = card.id().equals(expandedCardId) ? "" : card.id();
                clampScroll();
                playPageTurn();
                return true;
            }
            y += height + CARD_GAP;
        }
        return super.handleMouseClicked(click, doubled);
    }

    private boolean handleAtlasMouseClicked(int mouseX, int mouseY, int left, int top) {
        if (atlasIntroVisible) {
            int introX = left + ATLAS_INTRO_X;
            int introY = top + ATLAS_INTRO_Y;
            if (within(mouseX, mouseY, introX + ATLAS_INTRO_WIDTH - 73,
                    introY + ATLAS_INTRO_HEIGHT - 23, 61, 16)) {
                atlasIntroVisible = false;
                if (!UiTestTour.active()) {
                    InventoryJournalTutorialState.markAtlasIntroSeen();
                    InventoryJournalTutorialState.markAtlasDragHintSeen();
                }
                atlasHintChecked = true;
                atlasHintUntilMs = 0L;
                playClick();
            }
            return true;
        }
        int x = left + 320;
        int[] widths = {40, 65, 57};
        AtlasPage[] pages = AtlasPage.values();
        for (int i = 0; i < pages.length; i++) {
            if (within(mouseX, mouseY, x, top + 44, widths[i], 15)) {
                atlasPage = pages[i];
                atlasHoveredNode = -1;
                ensureAtlasInitialized();
                playPageTurn();
                return true;
            }
            x += widths[i] + 2;
        }
        if (atlasPage != AtlasPage.TRUST
                && within(mouseX, mouseY, left + ATLAS_MAP_X + 6, top + 44, 49, 15)) {
            centerAtlasOnCurrent();
            playClick();
            return true;
        }
        if (within(mouseX, mouseY, left + 420, top + 239, 68, 17)) {
            onClose();
            return true;
        }
        if (atlasPage == AtlasPage.TRUST) {
            return trustRosterNodeAt(mouseX, mouseY, left, top, atlasNodes().size()) >= 0;
        }
        AtlasDetailPlacement detail = atlasDetailPlacement(left, top, atlasNodes(), atlasHoveredNode);
        if (detail != null && within(mouseX, mouseY,
                detail.x(), detail.y(), ATLAS_DETAIL_WIDTH, atlasDetailHeight(atlasNodes().get(atlasHoveredNode)))) {
            return true;
        }
        if (within(mouseX, mouseY, left + ATLAS_MAP_X, top + ATLAS_MAP_Y,
                ATLAS_MAP_WIDTH, ATLAS_MAP_HEIGHT)) {
            atlasDragging = true;
            atlasDragDistance = 0.0;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dragX, double dragY) {
        if (section == Section.ATLAS && atlasDragging && click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            double adjustedX = responsiveDrag(dragX, WINDOW_WIDTH, WINDOW_HEIGHT);
            double adjustedY = responsiveDrag(dragY, WINDOW_WIDTH, WINDOW_HEIGHT);
            int index = atlasPage.ordinal();
            atlasOffsetX[index] += adjustedX;
            atlasOffsetY[index] += adjustedY;
            atlasDragDistance += Math.abs(adjustedX) + Math.abs(adjustedY);
            clampAtlasOffset();
            atlasHoveredNode = -1;
            return true;
        }
        return super.mouseDragged(click, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT && atlasDragging) {
            atlasDragging = false;
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        pendingCancelAction=-1;
        if (section == Section.ATLAS) {
            return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }
        int left = (width - WINDOW_WIDTH) / 2;
        int top = (height - WINDOW_HEIGHT) / 2;
        int uiMouseX = responsiveMouseX(mouseX, WINDOW_WIDTH, WINDOW_HEIGHT);
        int uiMouseY = responsiveMouseY(mouseY, WINDOW_WIDTH, WINDOW_HEIGHT);
        if (section == Section.JOURNEY) {
            if (!within(uiMouseX, uiMouseY, left + CONTENT_X, top + JOURNEY_TOP, CONTENT_WIDTH, JOURNEY_BOTTOM - JOURNEY_TOP))
                return false;
            scrollJourney(-(int) Math.signum(verticalAmount) * 24);
            return true;
        }
        if(section==Section.OVERVIEW) {
            if(scrollMax>0 && within(uiMouseX,uiMouseY,left+109,top+201,199,50)) {scrollOffset-=(int)Math.signum(verticalAmount)*28;clampScroll();return true;}
            return false;
        }
        if (section==Section.QUESTS && within(uiMouseX,uiMouseY,left+QUEST_X,top+QUEST_TOP,
                QUEST_WIDTH,QUEST_BOTTOM-QUEST_TOP)) {
            int delta=(int)Math.signum(verticalAmount)*QUEST_LIST_ROW;
            if (uiMouseX<left+QUEST_X+QUEST_LIST_WIDTH) {
                scrollOffset-=delta;
                clampScroll();
            } else questDetailScroll=Math.clamp(questDetailScroll-delta,0,questDetailLimit);
            return true;
        }
        if (scrollMax > 0 && within(uiMouseX, uiMouseY,
                left + cardXOffset(), top + contentTop(), cardViewportWidth(), contentBottom() - contentTop())) {
            scrollOffset -= (int) Math.signum(verticalAmount) * 22;
            clampScroll();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private List<JournalCard> cardsForSection() {
        JournalContentBuilder content = new JournalContentBuilder(data);
        return switch (section) {
            case OVERVIEW -> content.overviewCards().subList(0, 2);
            case QUESTS -> content.activeQuestCards().stream().sorted(java.util.Comparator.comparingInt(
                    card -> questPriority(card.id()))).toList();
            case WORLD -> switch (worldPage) {
                case VILLAGES, PROSPERITY -> content.networkCards();
                case TRUST -> ReputationPanel.trustCards(reputation);
                case KINGDOM -> content.kingdomCards();
            };
            case CHRONICLE -> {
                var cards = new ArrayList<JournalCard>();
                if (chronicle != null && chronicle.total() > 0)
                    cards.add(new JournalCard("personal_chronicle", Component.translatable(Section.CHRONICLE.key),
                            de.quest.guildtown.GuildTownService.chronicleHeader(chronicle), chronicle.entries(), GOLD, -1));
                cards.addAll(content.realmChronicle());
                cards.addAll(ReputationPanel.historyCards(reputation));
                yield cards;
            }
            case ATLAS, JOURNEY -> List.of();
            case GUIDE -> {var all=new ArrayList<>(content.guideCards());all.addAll(content.overviewCards().subList(0,2));yield List.copyOf(all);}
        };
    }

    private static int questPriority(String id) {
        if(id.contains(":")) id=id.substring(0,id.indexOf(':'));
        return switch (id) {
            case "story" -> 0;
            case "special" -> 1;
            case "weekly" -> 2;
            case "daily" -> 3;
            case "pilgrim" -> 4;
            default -> 5;
        };
    }

    private List<AtlasNode> atlasNodes() {
        return switch (atlasPage) {
            case PATH -> pathAtlasNodes();
            case CHARTERS -> charterAtlasNodes();
            case TRUST -> trustAtlasNodes();
        };
    }

    private List<AtlasNode> pathAtlasNodes() {
        List<AtlasNode> nodes = new ArrayList<>();
        for (int i = 0; i < data.guildPathNodes.size(); i++) {
            Payloads.GuildPathNodeData node = data.guildPathNodes.get(i);
            Landmark fallback = new Landmark(0.08f + Math.min(1.0f, i / 10.0f) * 0.84f, 0.5f);
            nodes.add(new AtlasNode(node.nodeId(), node.previewStack(), node.title(), node.ability(),
                    node.requirement(), node.status(), PATH_LANDMARKS.getOrDefault(node.nodeId(), fallback)));
        }
        return List.copyOf(nodes);
    }

    private List<AtlasNode> charterAtlasNodes() {
        String[] ids = {"village_ledger", "apiary_charter", "forge_charter", "market_charter",
                "pasture_charter", "watch_bell", "caravan_yard", "wayshrine_network"};
        Item[] items = {ModItems.VILLAGE_LEDGER_PLAQUE, ModItems.APIARY_CHARTER_PLAQUE,
                ModItems.FORGE_CHARTER_PLAQUE, ModItems.MARKET_CHARTER_PLAQUE,
                ModItems.PASTURE_CHARTER_PLAQUE, ModItems.WATCH_BELL_RELIQUARY,
                ModItems.CARAVAN_LEDGER, ModItems.GUILD_WAYSHRINE};
        AtlasEmblem[] emblems = {AtlasEmblem.CHARTER_LEDGER, AtlasEmblem.CHARTER_APIARY,
                AtlasEmblem.CHARTER_FORGE, AtlasEmblem.CHARTER_MARKET,
                AtlasEmblem.CHARTER_PASTURE, AtlasEmblem.CHARTER_WATCH,
                AtlasEmblem.CHARTER_CARAVAN, AtlasEmblem.CHARTER_WAYSHRINE};
        boolean[] complete = {data.hasVillageLedgerProject, data.hasApiaryCharterProject,
                data.hasForgeCharterProject, data.hasMarketCharterProject,
                data.hasPastureCharterProject, data.hasWatchBellProject,
                data.hasCaravanYardProject, data.hasWayshrineNetworkProject};
        int firstIncomplete = -1;
        for (int i = 0; i < complete.length; i++) {
            if (!complete[i]) {
                firstIncomplete = i;
                break;
            }
        }
        List<AtlasNode> nodes = new ArrayList<>(ids.length);
        for (int i = 0; i < ids.length; i++) {
            String prefix = "quest.village-quest.project." + ids[i];
            int status = complete[i] ? 2 : i == firstIncomplete ? 1 : 0;
            nodes.add(new AtlasNode(ids[i], itemStack(items[i]),
                    Component.translatable(prefix + ".title"),
                    Component.translatable(prefix + ".effect"),
                    Component.translatable(complete[i] ? prefix + ".memory" : prefix + ".description"),
                    status, CHARTER_LANDMARKS.get(ids[i]), emblems[i]));
        }
        return List.copyOf(nodes);
    }

    private List<AtlasNode> trustAtlasNodes() {
        return List.of(
                trustAtlasNode("farming", ModItems.APIARY_CHARTER_PLAQUE,
                        ReputationService.ReputationTrack.FARMING, data.farmingReputation),
                trustAtlasNode("crafting", ModItems.FORGE_CHARTER_PLAQUE,
                        ReputationService.ReputationTrack.CRAFTING, data.craftingReputation),
                trustAtlasNode("animals", ModItems.PASTURE_CHARTER_PLAQUE,
                        ReputationService.ReputationTrack.ANIMALS, data.animalReputation),
                trustAtlasNode("trade", ModItems.MARKET_CHARTER_PLAQUE,
                        ReputationService.ReputationTrack.TRADE, data.tradeReputation),
                trustAtlasNode("monster_hunting", ModItems.WATCH_BELL_RELIQUARY,
                        ReputationService.ReputationTrack.MONSTER_HUNTING, data.monsterReputation)
        );
    }

    private AtlasNode trustAtlasNode(String id, Item item, ReputationService.ReputationTrack track, int value) {
        Component rank = Component.translatable(ReputationService.rankFor(value).translationKey());
        ReputationProgress progress = reputationProgress(track);
        return new AtlasNode(id, itemStack(item), Component.translatable(track.translationKey()),
                Component.translatable("screen.village-quest.guild_atlas.trust.standing", value, rank),
                Component.literal(storyAwareNextUnlockLine(track, value)), progress.complete() ? 2 : 1,
                TRUST_LANDMARKS.get(id), switch (id) {
                    case "farming" -> AtlasEmblem.FARMING;
                    case "crafting" -> AtlasEmblem.CRAFTING;
                    case "animals" -> AtlasEmblem.ANIMALS;
                    case "trade" -> AtlasEmblem.TRADE;
                    default -> AtlasEmblem.WARDEN;
                });
    }

    private static ItemStack itemStack(Item item) {
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    private void ensureAtlasInitialized() {
        int index = atlasPage.ordinal();
        if (!atlasInitialized[index]) {
            centerAtlasOnCurrent();
            atlasInitialized[index] = true;
        }
    }

    private void centerAtlasOnCurrent() {
        if (atlasPage == AtlasPage.TRUST) {
            int index = atlasPage.ordinal();
            atlasOffsetX[index] = 0.0;
            atlasOffsetY[index] = 0.0;
            return;
        }
        List<AtlasNode> nodes = atlasNodes();
        AtlasNode target = null;
        for (AtlasNode node : nodes) {
            if (node.status() == 1) {
                target = node;
                break;
            }
        }
        if (target == null) {
            for (int i = nodes.size() - 1; i >= 0; i--) {
                if (nodes.get(i).status() == 2) {
                    target = nodes.get(i);
                    break;
                }
            }
        }
        Landmark landmark = target == null ? new Landmark(0.5f, 0.5f) : target.landmark();
        int index = atlasPage.ordinal();
        atlasOffsetX[index] = ATLAS_MAP_WIDTH / 2.0 - landmark.x() * ATLAS_RENDER_WIDTH;
        atlasOffsetY[index] = ATLAS_MAP_HEIGHT / 2.0 - landmark.y() * ATLAS_RENDER_HEIGHT;
        clampAtlasOffset();
    }

    private void clampAtlasOffset() {
        int index = atlasPage.ordinal();
        atlasOffsetX[index] = Math.max(ATLAS_MAP_WIDTH - ATLAS_RENDER_WIDTH,
                Math.min(0.0, atlasOffsetX[index]));
        atlasOffsetY[index] = Math.max(ATLAS_MAP_HEIGHT - ATLAS_RENDER_HEIGHT,
                Math.min(0.0, atlasOffsetY[index]));
    }

    private double currentAtlasOffsetX() {
        return atlasOffsetX[atlasPage.ordinal()];
    }

    private double currentAtlasOffsetY() {
        return atlasOffsetY[atlasPage.ordinal()];
    }

    private AtlasViewport atlasViewport(int left, int top) {
        return AtlasViewport.at(left + ATLAS_MAP_X, top + ATLAS_MAP_Y, ATLAS_MAP_WIDTH, ATLAS_MAP_HEIGHT,
                currentAtlasOffsetX(), currentAtlasOffsetY());
    }

    private int atlasNodeAt(int mouseX, int mouseY, int left, int top, List<AtlasNode> nodes) {
        var viewport = atlasViewport(left, top);
        if (!within(mouseX, mouseY, viewport.x(), viewport.y(), viewport.width(), viewport.height())) {
            return -1;
        }
        int markerSize = atlasPage == AtlasPage.CHARTERS ? CHARTER_MARKER_SIZE : ATLAS_MARKER_SIZE;
        for (int i = nodes.size() - 1; i >= 0; i--) {
            Landmark landmark = nodes.get(i).landmark();
            int centerX = viewport.markerX(landmark.x());
            int centerY = viewport.markerY(landmark.y());
            if (within(mouseX, mouseY, centerX - markerSize / 2,
                    centerY - markerSize / 2, markerSize, markerSize)) {
                return i;
            }
        }
        return -1;
    }

    private static void drawScaledItem(GuiGraphics graphics, ItemStack stack, int x, int y, float scale) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        var matrices = graphics.pose();
        matrices.pushMatrix();
        matrices.translate(x, y);
        matrices.scale(scale, scale);
        graphics.renderItem(stack, 0, 0);
        matrices.popMatrix();
    }

    private static void drawLock(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y + 4, x + 7, y + 10, 0xFFD9A83B);
        graphics.fill(x + 1, y + 1, x + 2, y + 5, 0xFFD9A83B);
        graphics.fill(x + 5, y + 1, x + 6, y + 5, 0xFFD9A83B);
        graphics.fill(x + 2, y, x + 5, y + 1, 0xFFD9A83B);
        graphics.fill(x + 3, y + 6, x + 4, y + 9, 0xFF5A3518);
    }

    private static void drawCheck(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y + 2, x + 2, y + 4, 0xFFEBF6D2);
        graphics.fill(x + 2, y + 3, x + 4, y + 5, 0xFFEBF6D2);
        graphics.fill(x + 4, y, x + 6, y + 4, 0xFFEBF6D2);
    }

    private int contentHeight(List<JournalCard> cards, int width) {
        int result = 0;
        for (JournalCard card : cards) {
            result += cardHeight(card, width) + CARD_GAP;
        }
        return Math.max(0, result - CARD_GAP);
    }

    private int cardHeight(JournalCard card, int width) {
        int socialExtra = card.id().equals("social_guild") ? 17 : 0;
        if (!card.id().equals(expandedCardId)) {
            return collapsedCardHeight(card, width) + socialExtra;
        }
        if (section==Section.QUESTS)
            return collapsedCardHeight(card,width)+drawQuestDetails(null,card,0,0,width,0,0);
        int extra = reputationTrack(card) == null ? 6 : REPUTATION_PROGRESS_HEIGHT + 4;
        int details = card.id().equals("overview_progress") ? (card.details().size() + 1) / 2 : compactDetails(card, width).size();
        int trust = socialExtra>0 && reputation!=null ? drawTrustRules(null,0,0,width-CARD_TEXT_INSET-14) : 0;
        return collapsedCardHeight(card, width) + socialExtra + extra + details * CARD_DETAIL_STEP + trust;
    }

    private int collapsedCardHeight(JournalCard card, int width) {
        int baseHeight = (section!=Section.QUESTS && artworkFor(card).isPresent() ? ILLUSTRATED_CARD_HEIGHT : CARD_COLLAPSED_HEIGHT)
                + (cardHeadingLines(card,width).size()-1)*10;
        if (!card.id().equals("overview_next") && !card.id().equals("network_next")) return baseHeight;
        int lines = wrapText(card.subtitle().getString(), Math.round((width - cardHeadingInset(card) - 28) / CARD_BODY_SCALE)).size();
        return baseHeight + Math.max(0, lines - 1) * CARD_DETAIL_STEP;
    }

    private List<String> cardHeadingLines(JournalCard card,int width) {
        int available=Math.max(24,width-headingInset(card)-headingControlsWidth(card));
        var lines=VillageUiTheme.wrapScaledLines(font,card.title().getString(),available,.92f);
        return lines.isEmpty()?List.of(card.title().getString()):lines;
    }

    private int headingControlsWidth(JournalCard card) {
        return card.cancelAction()>=0 && !card.id().equals("council_distinction") ? 98 : isActiveQuestCard(card) ? 65 : 28;
    }
    private boolean isActiveQuestCard(JournalCard card) { return data!=null && data.activeTitles().containsKey(card.id()); }

    static Optional<QuestArtwork.Motif> artworkFor(JournalCard card) {
        if (card.id().equals("story:kingdom:crowns_and_compacts")) {
            for (Component detail : card.details()) {
                if (detail.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents label
                        && label.getKey().equals("text.village-quest.story.chapter_label")) {
                    var chapterArt = QuestArtwork.forComponent(detail);
                    if (chapterArt.isPresent()) return chapterArt;
                }
            }
        }
        Optional<QuestArtwork.Motif> motif = QuestArtwork.forQuest(card.id(), card.title());
        if (motif.isEmpty()) motif = QuestArtwork.forComponent(card.subtitle());
        return motif.filter(QuestArtwork.Motif::hasIllustration);
    }

    static String kingdomArtwork(List<Component> details) {
        for (var line : details) {
            if (line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tr) {
                switch (tr.getKey()) {
                    case "quest.village-quest.phase_b.chapter.castle": return "castle";
                    case "quest.village-quest.phase_b.chapter.forge": return "forge";
                    case "quest.village-quest.phase_b.chapter.crypt": return "crypt";
                    case "quest.village-quest.phase_b.chapter.legacy": return "kingdom_legacy";
                }
            }
        }
        return "kingdom_intro";
    }

    private static Optional<net.minecraft.resources.Identifier> detailArtwork(JournalCard card) {
        String expedition = switch(card.id()) {
            case "special:expedition_kingdom" -> kingdomArtwork(card.details());
            case "special:expedition_watch" -> "watchtower";
            case "special:expedition_cargo" -> "cargo";
            case "special:expedition_master" -> "masterwork";
            default -> null;
        };
        if (expedition==null) return artworkFor(card).map(QuestArtwork.Motif::largeTexture);
        return Optional.of(net.minecraft.resources.Identifier.fromNamespaceAndPath("village-quest",
                "textures/gui/artwork/phase_b_"+expedition+"_192x72.png"));
    }

    private int headingInset(JournalCard card) {
        return section==Section.QUESTS?CARD_TEXT_INSET:cardHeadingInset(card);
    }

    static int cardHeadingInset(JournalCard card) {
        return artworkFor(card).isPresent() ? CARD_IMAGE_TEXT_INSET : CARD_TEXT_INSET;
    }

    private List<de.quest.client.ui.QuestObjectiveText.Line> compactDetails(JournalCard card, int cardWidth) {
        int renderedWidth = Math.max(12, cardWidth - CARD_TEXT_INSET - 18);
        int unscaledWidth = Math.max(1, (int) Math.floor(renderedWidth / CARD_BODY_SCALE));
        return wrappedDetails(card, unscaledWidth);
    }

    private String compact(String text, int renderedWidth, float scale) {
        return VillageUiTheme.ellipsize(font, text,
                Math.max(1, (int) Math.floor(renderedWidth / scale)));
    }

    private List<de.quest.client.ui.QuestObjectiveText.Line> wrappedDetails(JournalCard card, int width) {
        var lines = new ArrayList<de.quest.client.ui.QuestObjectiveText.Line>();
        for (Component detail : card.details()) {
            lines.addAll(de.quest.client.ui.QuestObjectiveText.wrap(detail, text -> wrapText(text, width)));
        }
        return lines;
    }

    private void ensureExpandedCard() {
        List<JournalCard> cards = cardsForSection();
        if (cards.stream().noneMatch(card -> card.id().equals(expandedCardId))) {
            expandedCardId = cards.isEmpty() ? "" : cards.getFirst().id();
        }
    }

    private void drawScrollBar(GuiGraphics graphics, int x, int y, int height, int contentHeight) {
        VillageUiTheme.drawScrollBar(graphics, x - 2, y, height,
                height, contentHeight, scrollOffset, scrollMax);
    }

    private void drawFrame(GuiGraphics graphics, int x, int y, int frameWidth, int frameHeight, int fill) {
        graphics.fill(x, y, x + frameWidth, y + frameHeight, FRAME_DARK);
        graphics.fill(x + 1, y + 1, x + frameWidth - 1, y + frameHeight - 1, FRAME_LIGHT);
        graphics.fill(x + 2, y + 2, x + frameWidth - 2, y + frameHeight - 2, fill);
    }

    private void openRouteMap() {
        UiNavigation.open(Target.CARAVAN_MAP);
    }

    private boolean canOpenProsperity() {
        return data.hasApiaryCharterProject
                || data.hasForgeCharterProject
                || data.hasMarketCharterProject
                || data.hasPastureCharterProject
                || data.hasWatchBellProject
                || data.hasCaravanYardProject
                || data.hasCaravanLedger;
    }

    private void openProsperity() {
        UiNavigation.open(Target.PROSPERITY);
    }

    private void summonQuestMasterFromJournal() {
        if (minecraft == null || minecraft.player == null) return;
        if (UiNavigation.open(Target.QUEST_MASTER)) {
            InventoryJournalTutorialState.markQuestMasterButtonHintSeen();
            onClose();
        }
    }

    private void openJournalDetail(int action, String id) {
        if (action == JournalActionPayload.ACTION_HALL) {
            UiNavigation.open(Target.WORKSHOP, id.startsWith("hall:") ? id.substring(5) : "journal");
        } else if (action == JournalActionPayload.ACTION_RAPHAEL_NOTEBOOK
                || action == JournalActionPayload.ACTION_FERRY_JOURNAL
                || action == JournalActionPayload.ACTION_STORY_REWARDS
                || action == JournalActionPayload.ACTION_DISCOVERIES
                || JournalActionPayload.isExpeditionAction(action)) {
            UiNavigation.open(Target.JOURNAL_DETAIL, action);
        } else UiTestTour.send(new JournalActionPayload(action));
    }

    private void sendJournalClose() {
        if (minecraft != null && minecraft.player != null) {
            UiTestTour.command("vq journal close");
        }
    }

    private boolean shouldShowQuestMasterTutorial() {
        return !UiTestTour.active() && section == Section.OVERVIEW && InventoryJournalTutorialState.shouldShowQuestMasterButtonHint();
    }

    private void playClick() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
        }
    }

    private void playPageTurn() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0f));
        }
    }

    private void clampScroll() {
        scrollOffset = Math.max(0, Math.min(scrollOffset, Math.max(0, scrollMax)));
    }

    private String storyAwareNextUnlockLine(ReputationService.ReputationTrack track, int value) {
        RelicQuestProgressionService.RelicUnlockPath path = RelicQuestProgressionService.pathFor(track);
        ReputationService.ReputationUnlock nextUnlock = ReputationService.nextReputationUnlock(track, value);
        boolean storyMet = hasStoryProjectForTrack(track);
        if (path != null && !storyMet) {
            String storyTitle = Component.translatable("quest.village-quest.story."
                    + path.requiredStoryArc().id() + ".title").getString();
            if (nextUnlock != null && nextUnlock.requiredReputation() >= path.requiredReputation()) {
                return Component.translatable("screen.village-quest.journal.reputation.next_unlock_story",
                        Component.translatable(nextUnlock.titleKey()).getString(), storyTitle,
                        path.requiredReputation()).getString();
            }
            if (nextUnlock == null) {
                return Component.translatable("screen.village-quest.journal.reputation.story_required",
                        Component.translatable(path.titleKey()).getString(), storyTitle).getString();
            }
        }
        if (nextUnlock == null) {
            int mastery = ReputationService.masteryLevel(value);
            if (mastery < ReputationService.MAX_MASTERY) {
                int nextMastery = ReputationService.MASTERY_START
                        + (mastery + 1) * ReputationService.MASTERY_STEP;
                return Component.translatable("text.village-quest.reputation.next_mastery",
                        mastery + 1, nextMastery).getString();
            }
            return Component.translatable("screen.village-quest.journal.reputation.all_unlocked").getString();
        }
        return Component.translatable("screen.village-quest.journal.reputation.next_unlock",
                Component.translatable(nextUnlock.titleKey()).getString(),
                nextUnlock.requiredReputation()).getString();
    }

    private ReputationService.ReputationTrack reputationTrack(JournalCard card) {
        if (card == null || !card.id().startsWith("rep_")) {
            return null;
        }
        try {
            return ReputationService.ReputationTrack.valueOf(card.id().substring(4));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private ReputationProgress reputationProgress(ReputationService.ReputationTrack track) {
        int current = reputationValue(track);
        ReputationService.ReputationUnlock next = ReputationService.nextReputationUnlock(track, current);
        if (next != null) {
            int floor = 0;
            for (ReputationService.ReputationUnlock unlock : ReputationService.reputationUnlocksFor(track)) {
                if (unlock.requiredReputation() >= next.requiredReputation()) {
                    break;
                }
                floor = unlock.requiredReputation();
            }
            return new ReputationProgress(current, floor, next.requiredReputation(), false);
        }

        int mastery = ReputationService.masteryLevel(current);
        if (mastery < ReputationService.MAX_MASTERY) {
            int floor = ReputationService.MASTERY_START + mastery * ReputationService.MASTERY_STEP;
            int target = floor + ReputationService.MASTERY_STEP;
            return new ReputationProgress(current, floor, target, false);
        }
        int cap = ReputationService.MASTERY_START
                + ReputationService.MAX_MASTERY * ReputationService.MASTERY_STEP;
        return new ReputationProgress(Math.max(current, cap), cap - ReputationService.MASTERY_STEP, cap, true);
    }

    private int reputationValue(ReputationService.ReputationTrack track) {
        return switch (track) {
            case FARMING -> data.farmingReputation;
            case CRAFTING -> data.craftingReputation;
            case ANIMALS -> data.animalReputation;
            case TRADE -> data.tradeReputation;
            case MONSTER_HUNTING -> data.monsterReputation;
        };
    }

    private boolean hasStoryProjectForTrack(ReputationService.ReputationTrack track) {
        return switch (track) {
            case FARMING -> data.hasApiaryCharterProject;
            case CRAFTING -> data.hasForgeCharterProject;
            case ANIMALS -> data.hasPastureCharterProject;
            case TRADE -> data.hasMarketCharterProject;
            case MONSTER_HUNTING -> data.hasWatchBellProject;
        };
    }

    private List<String> wrapText(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isBlank()) return lines;
        StringBuilder line = new StringBuilder();
        for (String word : text.trim().split("\\s+")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.width(candidate) > maxWidth) {
                lines.add(line.toString());
                line.setLength(0);
                line.append(word);
            } else {
                if (!line.isEmpty()) line.append(' ');
                line.append(word);
            }
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }

    private String ellipsize(String text, int maxWidth) {
        if (font.width(text) <= maxWidth) return text;
        String suffix = "\u2026";
        String value = text;
        while (!value.isEmpty() && font.width(value + suffix) > maxWidth) {
            value = value.substring(0, value.length() - 1);
        }
        return value + suffix;
    }

    private static boolean within(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseY >= y && mouseX < x + width && mouseY < y + height;
    }
}
