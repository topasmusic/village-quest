package de.quest.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.client.config.VillageQuestClientConfig;
import de.quest.client.ui.SurfaceMapRenderer;
import de.quest.client.ui.VillageUiTheme;
import de.quest.client.ui.KingdomUiAssets;
import de.quest.client.ui.KingdomUiHints;
import de.quest.client.ui.QuestGuidance;
import de.quest.network.Payloads;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import de.quest.client.compat.GuiGraphics;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** The ledger uses the same server snapshot for its map, routes, caravans and village bonds. */
public final class TradeRouteMapScreen extends CompatScreen {
    private final KingdomUiHints hints=new KingdomUiHints();
    enum ViewMode {
        OVERVIEW("scroll"), MAP("compass"), ROUTES("quests"), CONTRACTS("scroll"),
        CARAVANS("caravan"), BONDS("handshake"), GUIDE("guide");

        private final String icon;
        ViewMode(String icon) { this.icon = icon; }
        Component label() { return text("tab." + name().toLowerCase(java.util.Locale.ROOT)); }
    }

    private static final int WINDOW_WIDTH = 432;
    private static final int WINDOW_HEIGHT = 326;
    private static final int VIEW_X = 32;
    private static final int VIEW_Y = 73;
    private static final int VIEW_WIDTH = 368;
    private static final int VIEW_HEIGHT = 166;
    private static final int TAB_X = 32;
    private static final int TAB_Y = 45;
    private static final int TAB_SIZE = 22;
    private static final List<ViewMode> MAIN_TABS = List.of(ViewMode.ROUTES, ViewMode.MAP, ViewMode.CONTRACTS, ViewMode.CARAVANS);
    private static final int TAB_WIDTH = 89;
    private static final int TAB_GAP = 3;
    private static final int ZOOM_X = VIEW_X + VIEW_WIDTH - 25;
    private static final int ZOOM_Y = VIEW_Y + 34;
    private static final int CONTROL_SIZE = 20;
    private static final int CONTROL_GAP = 3;
    private static final int FOOTER_Y = 242;
    private static final int ROUTE_LIST_WIDTH = 168;
    private static final int ROUTE_DETAILS_X = VIEW_X + 181;
    private static final int ROUTE_DETAILS_WIDTH = VIEW_WIDTH - 181;
    private static final int ROUTE_ACTION_Y = 198;
    private static final int ROUTE_ACTION_GAP = 5;
    private static final int ROUTE_ACTION_WIDTH = (ROUTE_DETAILS_WIDTH - ROUTE_ACTION_GAP) / 2;
    private static final int MAP_SELECTOR_WIDTH = 179;
    private static final int CHIP_WIDTH = 23;
    private static final int CHIP_HEIGHT = 17;
    private static final int FRAME = 0xFF4F321B;
    private static final int PAPER = 0xFFF5E7C7;
    private static final int INK = 0xFF3E2918;
    private static final int BODY = 0xFF5B4635;
    private static final int MUTED = 0xFF80694F;
    private static final int DANGEROUS = 0xFFB9573E;
    private static final int SUSPENDED = 0xFF9B6A29;
    private static final int LIFE_ABANDONED = 1;
    private static final int LIFE_RECOVERING = 2;
    private static final int BONDS_PER_PAGE = 8;
    private static final int SECURED = 0xFF7E8A55;
    private static final int FLOURISHING = 0xFF3E927B;
    private static final int[] ROUTE_COLORS = {
            0xFFB9574E, 0xFF3E927B, 0xFF4E78A8, 0xFFB78936, 0xFF7B609D
    };
    private static final int ROAD_SHADOW = 0xFF604A31;
    private static final int ROAD = 0xFFD2B275;
    private static final int FERRY_SHADOW = 0xFF31515A;
    private static final int FERRY_ROUTE = 0xFF6EB7C4;
    private static final double[] ZOOM_FACTORS = {
            24.0, 16.0, 10.0, 6.0, 3.5, 2.0, 1.0, 0.70, 0.48, 0.32
    };
    private static final String[] ZOOM_LABELS = {
            "4%", "6%", "10%", "17%", "29%", "50%", "100%", "140%", "210%", "310%"
    };
    private static final int DEFAULT_ZOOM_LEVEL = 6;

    private Payloads.TradeRouteMapPayload data;
    private ViewMode viewMode = ViewMode.ROUTES;
    private ViewMode helpParent = ViewMode.ROUTES;
    private int selectedRoute;
    private int bondPage;
    private int zoomLevel = DEFAULT_ZOOM_LEVEL;
    private double centerX;
    private double centerZ;
    private boolean centerInitialized;
    private boolean closeNotified;
    private int heartbeatTicks;
    private boolean mapDragging;
    private int pendingRemovalRoute = -1;
    private long removalConfirmUntil;
    private int villageX, villageZ, villageScroll;
    private boolean villageOpen;
    private Component villageTitle = Component.empty();

    public TradeRouteMapScreen(Payloads.TradeRouteMapPayload data) {
        super(Component.translatable("item.village-quest.caravan_ledger"));
        this.data = data;
        this.selectedRoute = data.routes().isEmpty() ? -1 : data.routes().getFirst().routeIndex();
    }

    public void updateData(Payloads.TradeRouteMapPayload data) {
        this.data = data;
        bondPage = Math.min(bondPage, Math.max(0, (data.bonds().size() - 1) / BONDS_PER_PAGE));
        if (data.routes().stream().noneMatch(route -> route.routeIndex() == selectedRoute)) {
            selectedRoute = data.routes().isEmpty() ? -1 : data.routes().getFirst().routeIndex();
            pendingRemovalRoute = -1;
        }
        if (!centerInitialized) {
            resetMapCenter(false);
        }
    }

    public void showMap() { viewMode = ViewMode.MAP; }
    public void showCaravans() {
        viewMode=ViewMode.CARAVANS;
        if (data.freight().activeRoute()>=0) selectedRoute=data.freight().activeRoute();
    }
    public void showBonds() { viewMode = ViewMode.BONDS; }
    public void showContracts() {
        viewMode = ViewMode.CONTRACTS;
        if (data.freight().activeRoute() >= 0) selectedRoute = data.freight().activeRoute();
        else if (data.freight().recommendedRoute() >= 0) selectedRoute = data.freight().recommendedRoute();
    }

    public void focusRoute(int route) { openRoute(route, ViewMode.ROUTES); }

    void selectTourView(ViewMode view) { viewMode = view; }

    @Override
    protected void init() {
        closeNotified = false;
        pendingRemovalRoute = -1;
        if (!centerInitialized) {
            resetMapCenter(false);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (++heartbeatTicks >= 100) {
            heartbeatTicks = 0;
            sendAction(Payloads.TradeRouteActionPayload.ACTION_MAP_HEARTBEAT, -1);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if(villageOpen) { villageOpen=false; return; }
        if(viewMode == ViewMode.GUIDE) { viewMode=helpParent; return; }
        notifyClosed();
        super.onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        VillageUiTheme.drawScreenShade(graphics, width, height); hints.clear();
        int uiMouseX = responsiveMouseX(mouseX, WINDOW_WIDTH, WINDOW_HEIGHT);
        int uiMouseY = responsiveMouseY(mouseY, WINDOW_WIDTH, WINDOW_HEIGHT);
        float panelScale = beginResponsivePanel(graphics, WINDOW_WIDTH, WINDOW_HEIGHT);
        try {
            int left = (width - WINDOW_WIDTH) / 2;
            int top = (height - WINDOW_HEIGHT) / 2;
            VillageUiTheme.drawPanelShadow(graphics, left, top, WINDOW_WIDTH, WINDOW_HEIGHT);
            de.quest.client.ui.JournalV3Visuals.insetBoard(graphics,left,top,WINDOW_WIDTH,WINDOW_HEIGHT);
            drawTabs(graphics, left, top, uiMouseX, uiMouseY);
            drawHeader(graphics, left, top);
            KingdomUiAssets.closeButton(graphics,left,top,WINDOW_WIDTH,WINDOW_HEIGHT,KingdomUiAssets.closeBounds(left,top,WINDOW_WIDTH,WINDOW_HEIGHT).contains(uiMouseX,uiMouseY));
            if(KingdomUiAssets.closeBounds(left,top,WINDOW_WIDTH,WINDOW_HEIGHT).contains(uiMouseX,uiMouseY)) hints.setTooltipForNextFrame(font,
                    Component.translatable("screen.village-quest.building.close"),uiMouseX,uiMouseY);
            switch (viewMode) {
                case OVERVIEW -> drawOverview(graphics, left, top, uiMouseX, uiMouseY);
                case MAP -> drawMapView(graphics, left, top, uiMouseX, uiMouseY);
                case ROUTES -> drawRoutesView(graphics, left, top, uiMouseX, uiMouseY);
                case CONTRACTS -> drawContracts(graphics, left, top, uiMouseX, uiMouseY);
                case CARAVANS -> drawCaravans(graphics, left, top, uiMouseX, uiMouseY);
                case BONDS -> drawBondsView(graphics, left, top, uiMouseX, uiMouseY);
                case GUIDE -> drawGuideView(graphics, left, top);
            }
            VillageUiTheme.drawButton(graphics,font,left+31,top + 270,88,16,
                    Component.translatable(navigationParent() == null && viewMode != ViewMode.GUIDE ? "gui.done" : "gui.back").getString(),true,
                    within(uiMouseX,uiMouseY,left+31,top + 270,88,16),false);
            if (viewMode != ViewMode.GUIDE) {
                drawActionButton(graphics,left+313,top+269,86,ViewMode.GUIDE.label().getString(),true,uiMouseX,uiMouseY);
                VillageUiTheme.drawStringScaled(graphics,font,compact(data.summary().getString(),183,.72f),
                        left+124,top+276,MUTED,.72f);
            }
            if(villageOpen) drawVillageDetails(graphics,left,top,uiMouseX,uiMouseY);
            super.render(graphics, uiMouseX, uiMouseY, delta);
            hints.draw(graphics,font,left,top,WINDOW_WIDTH,WINDOW_HEIGHT);
        } finally {
            endResponsivePanel(graphics, panelScale);
        }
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
        if(villageOpen) {
            if(KingdomUiAssets.closeBounds(left,top,WINDOW_WIDTH,WINDOW_HEIGHT).contains(mouseX,mouseY)) { villageOpen=false; return true; }
            if(within(mouseX,mouseY,left+36,top+264,136,18) && villageRoute()!=null && data.manageable()) {
                selectedRoute=villageRoute().routeIndex(); villageOpen=false; viewMode=ViewMode.ROUTES;
            }
            return true;
        }
        if(KingdomUiAssets.closeBounds(left,top,WINDOW_WIDTH,WINDOW_HEIGHT).contains(mouseX,mouseY)) { onClose(); return true; }
        if(within(mouseX,mouseY,left+31,top + 270,88,16)) { onClose(); return true; }
        if (viewMode != ViewMode.GUIDE && within(mouseX,mouseY,left+313,top+269,86,18)) {
            helpParent = viewMode;
            viewMode = ViewMode.GUIDE;
            return true;
        }
        for (int i = 0; i < MAIN_TABS.size(); i++) {
            int x = left + TAB_X + i * (TAB_WIDTH + TAB_GAP);
            if (within(mouseX, mouseY, x, top + TAB_Y, TAB_WIDTH, TAB_SIZE)) {
                mapDragging = false;
                viewMode = MAIN_TABS.get(i);
                return true;
            }
        }
        return switch (viewMode) {
            case OVERVIEW -> handleOverviewClick(left, top, mouseX, mouseY);
            case CARAVANS -> handleCaravanClick(left, top, mouseX, mouseY);
            case MAP -> {
                if (handleMapClick(mouseX, mouseY, left, top)) {
                    yield true;
                }
                if (within(mouseX, mouseY, left + VIEW_X, top + VIEW_Y,
                        VIEW_WIDTH, VIEW_HEIGHT)) {
                    mapDragging = true;
                    yield true;
                }
                yield super.handleMouseClicked(click, doubled);
            }
            case ROUTES -> handleRoutesClick(mouseX, mouseY, left, top) || super.handleMouseClicked(click, doubled);
            case CONTRACTS -> handleContractsClick(mouseX, mouseY, left, top);
            case BONDS -> handleBondsClick(mouseX, mouseY, left, top)
                    || super.handleMouseClicked(click, doubled);
            case GUIDE -> super.handleMouseClicked(click, doubled);
        };
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dragX, double dragY) {
        if (mapDragging && click.button() == InputConstants.MOUSE_BUTTON_LEFT && viewMode == ViewMode.MAP) {
            Bounds bounds = displayBounds();
            centerX -= responsiveDrag(dragX, WINDOW_WIDTH, WINDOW_HEIGHT)
                    * (bounds.maxX - bounds.minX) / VIEW_WIDTH;
            centerZ -= responsiveDrag(dragY, WINDOW_WIDTH, WINDOW_HEIGHT)
                    * (bounds.maxZ - bounds.minZ) / VIEW_HEIGHT;
            return true;
        }
        return super.mouseDragged(click, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT && mapDragging) {
            mapDragging = false;
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (villageOpen) {
            villageScroll = Math.clamp(villageScroll - (int)(verticalAmount * 21), 0, villageScrollLimit(villageLines()));
            return true;
        }
        int left = (width - WINDOW_WIDTH) / 2;
        int top = (height - WINDOW_HEIGHT) / 2;
        int uiMouseX = responsiveMouseX(mouseX, WINDOW_WIDTH, WINDOW_HEIGHT);
        int uiMouseY = responsiveMouseY(mouseY, WINDOW_WIDTH, WINDOW_HEIGHT);
        if (viewMode == ViewMode.MAP && within(uiMouseX, uiMouseY,
                left + VIEW_X, top + VIEW_Y, VIEW_WIDTH, VIEW_HEIGHT)) {
            setZoom(zoomLevel + (verticalAmount > 0.0 ? 1 : -1));
            return true;
        }
        if (viewMode == ViewMode.BONDS && verticalAmount != 0.0 && within(uiMouseX, uiMouseY,
                left + VIEW_X, top + VIEW_Y, VIEW_WIDTH, VIEW_HEIGHT)) {
            setBondPage(bondPage + (verticalAmount > 0.0 ? -1 : 1));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private void drawTabs(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        for (int i = 0; i < MAIN_TABS.size(); i++) {
            var tab = MAIN_TABS.get(i);
            int x = left + TAB_X + i * (TAB_WIDTH + TAB_GAP);
            int y = top + TAB_Y;
            boolean hovered = within(mouseX, mouseY, x, y, TAB_WIDTH, TAB_SIZE);
            VillageUiTheme.drawTab(graphics, x, y, TAB_WIDTH, TAB_SIZE,
                    viewMode == tab, hovered);
            if (data.manageable() && guidanceAllowed() && tab == guidanceTab())
                QuestGuidance.frame(graphics, x, y, TAB_WIDTH, TAB_SIZE);
            de.quest.client.ui.JournalV3Visuals.sprite(graphics, tab.icon, x + 3, y + 5, 11, 11);
            String label = tab.label().getString();
            float scale = Math.min(.78f, (TAB_WIDTH - 19f) / Math.max(1, font.width(label)));
            VillageUiTheme.drawStringScaled(graphics,font,label,x+16,y+7,VillageUiTheme.LIGHT_TEXT,scale);
            if (hovered) {
                hints.setTooltipForNextFrame(font, tab.label(), mouseX, mouseY);
            }
        }

    }

    private void drawHeader(GuiGraphics graphics, int left, int top) {
        de.quest.client.ui.JournalV3Visuals.title(graphics,font,title.getString(),left+98,top+5,236,"compass");
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("screen.village-quest.trade_route." + key, args);
    }

    private boolean guidanceAllowed() {
        String quest = data.freight().guidanceQuest();
        return QuestGuidance.pinnedAllows(data.freight().objective());
    }

    private ViewMode guidanceTab() {
        var goal=data.freight().objective();
        return QuestGuidance.arrival(goal) ? ViewMode.CARAVANS
                : QuestGuidance.contracts(goal) ? ViewMode.CONTRACTS
                : QuestGuidance.routes(goal) ? ViewMode.ROUTES : null;
    }

    private void drawContracts(GuiGraphics graphics, int left, int top, int mx, int my) {
        int x = left + VIEW_X, y = top + VIEW_Y;
        var freight = data.freight();
        var routes = sortedRoutes();
        for (int i = 0; i < routes.size(); i++) {
            var route = routes.get(i);
            int chipX = x + i * 73;
            VillageUiTheme.drawCard(graphics, chipX, y, 70, 19, within(mx,my,chipX,y,70,19),
                    route.routeIndex() == selectedRoute);
            VillageUiTheme.drawStringScaled(graphics, font, compact(route.name().getString(), 62, .78f),
                    chipX + 4, y + 6, INK, .78f);
            if (within(mx,my,chipX,y,70,19)) hints.setTooltipForNextFrame(font,routeTooltip(route),mx,my);
            int guidedRoute=freight.activeRoute()>=0 ? freight.activeRoute() : freight.recommendedRoute();
            if (guidanceAllowed() && guidanceTab()==ViewMode.CONTRACTS && route.routeIndex()==guidedRoute)
                QuestGuidance.frame(graphics, chipX, y, 70, 19);
        }
        Component objective = freight.objective().equals(Component.empty()) && routes.isEmpty()
                ? text("register_hint") : freight.objective();
        boolean named = !freight.guidanceTitle().equals(Component.empty());
        if (named) VillageUiTheme.drawStringScaled(graphics,font,freight.guidanceTitle().getString(),x+5,y+22,MUTED,.72f);
        VillageUiTheme.drawWrappedScaled(graphics, font, objective.getString(), x + 5, y + (named ? 33 : 26),
                VIEW_WIDTH - 10, INK, .88f, named ? 3 : 4);
        if (within(mx,my,x,y+21,VIEW_WIDTH,44)) hints.setTooltipForNextFrame(font,objective,mx,my);
        if (contractNeedsRouteAction())
            drawActionButton(graphics,x,y+150,157,text("manage_route").getString(),true,mx,my);
        if (freight.activeRoute() >= 0) {
            boolean enabled = data.manageable() && selectedRoute == freight.activeRoute() && freight.canLoad();
            VillageUiTheme.drawWrappedScaled(graphics,font,freight.activeDetails().getString(),
                    x+5,y+72,VIEW_WIDTH-10,INK,.85f,4);
            if (!freight.loaded()) {
                drawActionButton(graphics, x, y + 116, 158, text("freight_load").getString(), enabled, mx, my);
                if (enabled && guidanceAllowed() && guidanceTab()==ViewMode.CONTRACTS)
                    QuestGuidance.frame(graphics, x, y + 116, 158, 18);
                if (!enabled && within(mx,my,x,y+116,158,18))
                    hints.setTooltipForNextFrame(font,text("freight_load_locked"),mx,my);
            } else {
                VillageUiTheme.drawWrappedScaled(graphics,font,text("freight_loaded").getString(),
                        x+5,y+117,VIEW_WIDTH-10,INK,.85f,3);
            }
            return;
        }
        var route = selectedRoute();
        boolean enabled = data.manageable() && route != null && !route.surveying() && !route.settlementSuspended()
                && !(contractNeedsRouteAction() && route.routeIndex() == freight.recommendedRoute());
        var recommended=freight.offers().stream().filter(Payloads.FreightOffer::recommended).findFirst().orElse(null);
        for (int i = 0; i < freight.offers().size(); i++) {
            var offer = freight.offers().get(i);
            int rowY = y + 66 + i * 29;
            drawActionButton(graphics, x, rowY, VIEW_WIDTH, "", enabled, mx, my);
            graphics.renderFakeItem(offer.cargo(), x + 5, rowY + 1);
            String name = offer.title().getString() + "  ·  " + offer.cargo().getCount() + " × "
                    + offer.cargo().getHoverName().getString();
            if (selectedRoute >= 0 && selectedRoute < offer.quotes().size())
                name += "  ·  " + offer.quotes().get(selectedRoute).getString();
            VillageUiTheme.drawStringScaled(graphics, font, compact(name, VIEW_WIDTH - 36, .86f),
                    x + 29, rowY + 5, enabled ? VillageUiTheme.LIGHT_TEXT : INK, .86f);
            if (enabled && guidanceAllowed() && guidanceTab()==ViewMode.CONTRACTS
                    && selectedRoute == freight.recommendedRoute() && offer==recommended)
                QuestGuidance.frame(graphics, x, rowY, VIEW_WIDTH, 18);
            if (within(mx,my,x,rowY,VIEW_WIDTH,18))
                hints.setTooltipForNextFrame(font,enabled ? Component.literal(name)
                        : Component.literal(name).append("\n").append(text("freight_unavailable")), mx, my);
        }
    }

    private boolean contractNeedsRouteAction() {
        return data.manageable() && data.freight().recommendedRoute() >= 0 && guidanceTab() == ViewMode.ROUTES;
    }

    private boolean handleContractsClick(int mx, int my, int left, int top) {
        int x = left + VIEW_X, y = top + VIEW_Y;
        var routes = sortedRoutes();
        for (int i = 0; i < routes.size(); i++) {
            if (within(mx,my,x + i * 73,y,70,19)) {
                selectedRoute = routes.get(i).routeIndex();
                return true;
            }
        }
        var freight = data.freight();
        if (contractNeedsRouteAction() && within(mx,my,x,y+150,157,18)) {
            focusRoute(freight.recommendedRoute());
            return true;
        }
        if (!data.manageable() || selectedRoute() == null) return false;
        if (freight.activeRoute() >= 0) {
            if (!freight.canLoad() || selectedRoute != freight.activeRoute() || !within(mx,my,x,y + 116,158,18)) return false;
            sendAction(Payloads.TradeRouteActionPayload.ACTION_LOAD_CONTRACT, selectedRoute);
            return true;
        }
        if (selectedRoute().surveying() || selectedRoute().settlementSuspended()
                || contractNeedsRouteAction() && selectedRoute == freight.recommendedRoute()) return false;
        for (int i = 0; i < freight.offers().size(); i++) {
            if (!within(mx,my,x,y + 66 + i * 29,VIEW_WIDTH,18)) continue;
            sendAction(Payloads.TradeRouteActionPayload.ACTION_ACCEPT_CONTRACT_BASE + freight.offers().get(i).type(), selectedRoute);
            return true;
        }
        return false;
    }

    private List<Payloads.TradeRouteLineData> caravans() {
        return sortedRoutes().stream().filter(route -> caravan(route.routeIndex()) != null).toList();
    }

    private Payloads.TradeRouteCaravanData caravan(int route) {
        return data.caravans().stream().filter(row -> row.routeIndex() == route).findFirst().orElse(null);
    }

    private static Component routeStatus(Payloads.TradeRouteLineData route) {
        return route.availabilityLabel().getString().isBlank() ? route.statusLabel() : route.availabilityLabel();
    }

    private void drawOverview(GuiGraphics g, int left, int top, int mx, int my) {
        int x = left + VIEW_X, y = top + VIEW_Y;
        VillageUiTheme.drawCard(g,x,y,VIEW_WIDTH,44,false,false);
        drawLedgerLine(g,ViewMode.OVERVIEW.label(),x+9,y+6,VIEW_WIDTH-18,1f);
        VillageUiTheme.drawWrappedScaled(g,font,data.summary().getString(),x+9,y+20,VIEW_WIDTH-18,INK,.84f,2);
        var routes = sortedRoutes();
        if (routes.isEmpty()) {
            VillageUiTheme.drawWrappedScaled(g,font,text("empty_help").getString(),x+9,y+55,VIEW_WIDTH-18,INK,.9f,4);
            return;
        }
        for (int i=0;i<routes.size();i++) {
            var route = routes.get(i);
            int row = y + 49 + i * 27;
            boolean hovered = within(mx,my,x,row,VIEW_WIDTH,25);
            VillageUiTheme.drawCard(g,x,row,VIEW_WIDTH,25,hovered,route.routeIndex() == selectedRoute);
            g.fill(x+5,row+4,x+8,row+21,routeColorByIndex(route.liveryIndex()));
            drawLedgerLine(g,route.name(),x+13,row+4,200,.87f);
            drawLedgerLine(g,routeStatus(route),x+13,row+15,204,.76f);
            drawLedgerLine(g,text("earnings_short",route.lifetimeEarnings()),x+229,row+8,130,.83f);
            if (hovered) hints.setTooltipForNextFrame(font,List.of(route.name(),routeStatus(route)),mx,my);
        }
    }

    private boolean handleOverviewClick(int left, int top, int mx, int my) {
        var routes = sortedRoutes();
        for (int i=0;i<routes.size();i++) {
            if (!within(mx,my,left+VIEW_X,top+VIEW_Y+49+i*27,VIEW_WIDTH,25)) continue;
            openRoute(routes.get(i).routeIndex(),ViewMode.ROUTES);
            return true;
        }
        return false;
    }

    private void drawCaravans(GuiGraphics g, int left, int top, int mx, int my) {
        int x = left + VIEW_X, y = top + VIEW_Y;
        var routes = caravans();
        if (routes.isEmpty()) {
            VillageUiTheme.drawCard(g,x,y,VIEW_WIDTH,VIEW_HEIGHT,false,false);
            VillageUiTheme.drawWrappedScaled(g,font,text("caravans_empty").getString(),x+12,y+13,VIEW_WIDTH-24,INK,.9f,4);
            return;
        }
        var active = routes.stream().filter(route -> route.routeIndex() == selectedRoute).findFirst().orElse(routes.getFirst());
        for (int i=0;i<routes.size();i++) {
            var route = routes.get(i);
            int row = y + i * 31;
            boolean hovered = within(mx,my,x,row,137,28);
            VillageUiTheme.drawCard(g,x,row,137,28,hovered,route == active);
            if (guidanceAllowed() && guidanceTab()==ViewMode.CARAVANS
                    && route.routeIndex()==data.freight().activeRoute())
                QuestGuidance.frame(g,x,row,137,28);
            drawLedgerLine(g,route.name(),x+7,row+5,124,.83f);
            drawLedgerLine(g,routeStatus(route),x+7,row+16,124,.74f);
            if (hovered) hints.setTooltipForNextFrame(font,List.of(route.name(),routeStatus(route)),mx,my);
        }
        int detailX = x + 143, detailWidth = VIEW_WIDTH - 143;
        VillageUiTheme.drawCard(g,detailX,y,detailWidth,166,false,false);
        int tx = detailX+8, room=detailWidth-16;
        drawLedgerLine(g,active.name(),tx,y+6,room,.97f);
        var crew = List.of(active.masterName(),active.traderName(),active.guardName(),active.courierName());
        var roles = List.of("master","trader","guard","courier");
        int lineY = y+20;
        for (int i=0;i<crew.size();i++) {
            if (crew.get(i).isBlank()) continue;
            drawLedgerLine(g,Component.translatable("screen.village-quest.caravan_crew."+roles.get(i),
                    de.quest.caravan.NpcNames.component(crew.get(i))),tx,lineY,room,.78f);
            lineY+=10;
        }
        var trip = caravan(active.routeIndex());
        int progress = Math.clamp(trip.returning() ? 10_000 - trip.progress() : trip.progress(), 0, 10_000) / 100;
        drawLedgerLine(g,text(trip.returning() ? "returning" : "outbound",progress),tx,y+62,room,.85f);
        g.fill(tx,y+75,tx+room,y+81,0xffdbbc87);
        g.fill(tx,y+75,tx+room*progress/100,y+81,VillageUiTheme.TEAL);
        Component status = !active.availabilityLabel().getString().isBlank() ? active.availabilityLabel()
                : trip.boarding() ? text("ferry_boarding") : trip.ferry() ? text("ferry_crossing",formatEta(trip.ferrySecondsRemaining()))
                : text(trip.materialized() ? "caravan_nearby" : "caravan_simulated");
        drawLedgerLine(g,status,tx,y+85,room,.78f);
        var roads = text("route_stats_short",active.roadQuality(),active.waypoints().size());
        drawLedgerLine(g,roads,tx,y+96,room,.78f);
        if (active.estimatedMinutes() > 0) drawLedgerLine(g,text("trip_estimate",active.estimatedMinutes()),tx,y+107,room,.78f);
        if (!active.eventLabel().getString().isBlank()) {
            drawLedgerLine(g,text("event_tooltip",active.eventLabel()),tx,y+118,room,.78f);
            if (within(mx,my,tx,y+115,room,15)) hints.setTooltipForNextFrame(font,
                    List.of(active.eventLabel(),active.eventHelp()),mx,my);
        }
        if (within(mx,my,detailX,y,detailWidth,134)) hints.setTooltipForNextFrame(font,
                List.of(status,roads,text("caravan_local")),mx,my);
    }

    private void drawLedgerLine(GuiGraphics g, Component value, int x, int y, int width, float scale) {
        VillageUiTheme.drawStringScaled(g,font,compact(value.getString(),width,scale),x,y,INK,scale);
    }

    private boolean handleCaravanClick(int left, int top, int mx, int my) {
        var routes = caravans();
        int x = left + VIEW_X, y = top + VIEW_Y;
        for (int i=0;i<routes.size();i++) {
            if (!within(mx,my,x,y+i*31,137,28)) continue;
            selectedRoute = routes.get(i).routeIndex();
            return true;
        }
        return false;
    }

    private void openRoute(int route, ViewMode tab) {
        if (data.routes().stream().noneMatch(row -> row.routeIndex() == route)) return;
        selectedRoute = route;
        viewMode = tab;
    }

    private void drawMapView(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        int mapX = left + VIEW_X;
        int mapY = top + VIEW_Y;
        Bounds bounds = displayBounds();
        graphics.enableScissor(mapX, mapY, mapX + VIEW_WIDTH, mapY + VIEW_HEIGHT);
        SurfaceMapRenderer.drawScreen(graphics, mapX, mapY, VIEW_WIDTH, VIEW_HEIGHT,
                bounds.minX, bounds.maxX, bounds.minZ, bounds.maxZ, !mapDragging);
        drawRoutesOnMap(graphics, bounds, left, top, mouseX, mouseY);
        for(var bond:VillageQuestClientConfig.get().showVillageMarkers()?data.bonds():List.<Payloads.TradeRouteBondData>of()) {
            Point p=pointFor(bond.worldX(),bond.worldZ(),bounds,left,top,false);
            boolean routeNode = data.nodes().stream().anyMatch(n->n.worldX()==bond.worldX() && n.worldZ()==bond.worldZ());
            if (routeNode) {
                if (bond.emblem() >= 0) drawEmblem(graphics, p.x - 14, p.y - 13, bond.emblem());
                continue;
            }
            KingdomUiAssets.detailIcon(graphics,KingdomUiAssets.DetailIcon.FOUNDING,p.x-11,p.y-11,22);
            drawLifeBadge(graphics,p.x+7,p.y+5,bond.lifeStatus());
            if (bond.emblem() >= 0) drawEmblem(graphics, p.x - 14, p.y - 13, bond.emblem());
            if(Math.abs(mouseX-p.x)<=12 && Math.abs(mouseY-p.y)<=12)
                hints.setTooltipForNextFrame(font,List.of(bond.type(),Component.translatable("screen.village-quest.trade_route.village_open")),mouseX,mouseY);
        }
        graphics.disableScissor();
        VillageUiTheme.drawMapRim(graphics,mapX,mapY,VIEW_WIDTH,VIEW_HEIGHT);
        drawMapControls(graphics, left, top, mouseX, mouseY);
        drawMapFooter(graphics, left, top, mouseX, mouseY);
    }

    private static final int[] EMBLEM_COLORS = {0xFF326549, 0xFF32699A, 0xFF795335, 0xFF6B4B91, 0xFFA77B29, 0xFF94474A};
    private static final int[][] EMBLEM_PIXELS = {
            {0b00100, 0b01110, 0b11111, 0b00100, 0b00100},
            {0b11000, 0b01100, 0b00110, 0b00011, 0b00001},
            {0b00100, 0b01100, 0b01110, 0b11110, 0b11111},
            {0b00100, 0b10101, 0b01110, 0b10101, 0b00100},
            {0b10101, 0b10101, 0b01110, 0b00100, 0b00100},
            {0b00000, 0b11111, 0b10101, 0b10101, 0b10001}
    };

    private static void drawEmblem(GuiGraphics graphics, int x, int y, int emblem) {
        graphics.fill(x, y, x + 9, y + 9, 0xFF402E24);
        graphics.fill(x + 1, y + 1, x + 8, y + 8, EMBLEM_COLORS[emblem]);
        for (int row = 0; row < 5; row++) for (int column = 0; column < 5; column++) {
            if ((EMBLEM_PIXELS[emblem][row] & (16 >> column)) != 0)
                graphics.fill(x + 2 + column, y + 2 + row, x + 3 + column, y + 3 + row, 0xFFFFECC1);
        }
    }

    private void drawRoutesOnMap(GuiGraphics graphics, Bounds bounds, int left, int top,
                                 int mouseX, int mouseY) {
        VillageQuestClientConfig config = VillageQuestClientConfig.get();
        Payloads.TradeRouteNodeData home = data.nodes().stream()
                .filter(Payloads.TradeRouteNodeData::home).findFirst().orElse(null);
        if (home == null) {
            drawShrineMarkers(graphics, bounds, left, top, mouseX, mouseY);
            drawPlayerMarker(graphics, bounds, left, top, mouseX, mouseY, config);
            return;
        }
        for (Payloads.TradeRouteLineData route : sortedRoutes()) {
            Payloads.TradeRouteNodeData destination = node(route.routeIndex() + 1);
            if (destination == null) {
                continue;
            }
            List<WorldPoint> path = routePath(home, destination, route);
            if (config.showRouteLines()) {
                for (int i = 1; i < path.size(); i++) {
                    Point from = pointFor(path.get(i - 1).x, path.get(i - 1).z, bounds, left, top, false);
                    Point to = pointFor(path.get(i).x, path.get(i).z, bounds, left, top, false);
                    boolean ferry = path.get(i - 1).ocean || path.get(i).ocean;
                    if (route.settlementSuspended()) {
                        drawDashedLine(graphics, from.x, from.y, to.x, to.y, MUTED,
                                route.routeIndex() == selectedRoute ? 3 : 2, 5, 4);
                    } else if (ferry) {
                        drawDashedLine(graphics, from.x, from.y, to.x, to.y, FERRY_SHADOW,
                                route.routeIndex() == selectedRoute ? 4 : 3, 6, 3);
                        drawDashedLine(graphics, from.x, from.y, to.x, to.y, FERRY_ROUTE,
                                route.routeIndex() == selectedRoute ? 2 : 1, 6, 3);
                    } else {
                        if(route.routeIndex()==selectedRoute)
                            drawLine(graphics,from.x,from.y,to.x,to.y,0xFFF1D49A,7);
                        drawLine(graphics, from.x, from.y, to.x, to.y, ROAD_SHADOW,
                                route.routeIndex() == selectedRoute ? 5 : 4);
                        drawLine(graphics, from.x, from.y, to.x, to.y, ROAD,
                                route.routeIndex() == selectedRoute ? 3 : 2);
                        drawLine(graphics, from.x, from.y, to.x, to.y,
                                routeColorByIndex(route.liveryIndex()), route.routeIndex() == selectedRoute ? 2 : 1);
                    }
                }
            }
            if (route.routeIndex() == selectedRoute) {
                if (route.surveyEndpoints() != null) {
                    drawSurveyEndpoint(graphics, bounds, left, top, mouseX, mouseY, route.surveyEndpoints().home(),
                            "home", "survey_home_xyz");
                    drawSurveyEndpoint(graphics, bounds, left, top, mouseX, mouseY, route.surveyEndpoints().destination(),
                            "waypoint", "survey_destination_xyz");
                }
                for (Payloads.TradeRoutePointData waypoint : route.waypoints()) {
                    Point point = pointFor(waypoint.worldX(), waypoint.worldZ(), bounds, left, top, false);
                    VillageUiTheme.drawMarker(graphics, waypoint.ocean() ? "ferry" : "waypoint",
                            point.x, point.y, waypoint.ocean() ? 13 : 11);
                    if (Math.abs(mouseX - point.x) <= 7 && Math.abs(mouseY - point.y) <= 7) {
                        List<Component> tooltip = new ArrayList<>();
                        if (waypoint.ocean()) {
                            tooltip.add(Component.translatable(
                                    "screen.village-quest.trade_route.ferry_waypoint"));
                        }
                        tooltip.add(Component.literal("[" + waypoint.worldX() + ", " + waypoint.worldZ() + "]"));
                        hints.setTooltipForNextFrame(font, tooltip, mouseX, mouseY);
                    }
                }
            }
            Payloads.TradeRouteCaravanData caravan = data.caravans().stream()
                    .filter(value -> value.routeIndex() == route.routeIndex()).findFirst().orElse(null);
            if (caravan != null && config.showCaravanMarkers()) {
                WorldPoint world = pointAlong(path, caravan.progress());
                Point point = pointFor(world.x, world.z, bounds, left, top, false);
                VillageUiTheme.drawMarker(graphics,
                        caravan.ferry() || caravan.boarding() ? "ferry"
                                : route.eventLabel().getString().isEmpty() ? "caravan" : "danger",
                        point.x, point.y, route.routeIndex() == selectedRoute ? 22 : 18);
                if (Math.abs(mouseX - point.x) <= 11 && Math.abs(mouseY - point.y) <= 11) {
                    List<Component> tooltip = new ArrayList<>();
                    tooltip.add(route.name());
                    tooltip.add(Component.translatable("screen.village-quest.trade_route.caravan_coordinates",
                            (int) Math.round(world.x), (int) Math.round(world.z)));
                    tooltip.add(caravan.boarding()
                            ? Component.translatable("screen.village-quest.trade_route.ferry_boarding")
                            : caravan.ferry()
                            ? Component.translatable("screen.village-quest.trade_route.ferry_crossing",
                            formatEta(caravan.ferrySecondsRemaining()))
                            : Component.translatable(caravan.materialized()
                            ? "screen.village-quest.trade_route.caravan_nearby"
                            : "screen.village-quest.trade_route.caravan_simulated"));
                    if (!route.eventLabel().getString().isEmpty()) {
                        tooltip.add(Component.translatable("screen.village-quest.trade_route.event_tooltip",
                                route.eventLabel()));
                    }
                    hints.setTooltipForNextFrame(font, tooltip, mouseX, mouseY);
                }
            }
        }
        if (config.showVillageMarkers()) {
            List<LabelBox> placedLabels = new ArrayList<>();
            for(var marker:data.nodes()) {
                Point p=pointFor(marker.worldX(),marker.worldZ(),bounds,left,top,false);
                placedLabels.add(new LabelBox(p.x-13,p.y-13,p.x+13,p.y+13));
            }
            for(var marker:data.shrines()) {
                Point p=shrinePoint(marker,bounds,left,top);
                placedLabels.add(new LabelBox(p.x-10,p.y-10,p.x+10,p.y+10));
            }
            for (Payloads.TradeRouteNodeData node : data.nodes()) {
                Point point = pointFor(node.worldX(), node.worldZ(), bounds, left, top, false);
                KingdomUiAssets.detailIcon(graphics,node.home()?KingdomUiAssets.DetailIcon.THRONE:KingdomUiAssets.DetailIcon.FOUNDING,
                        point.x-12, point.y-12,24);
                if(!node.playerYard()) drawLifeBadge(graphics,point.x+7,point.y+5,node.lifeStatus());
                boolean hovered = Math.abs(mouseX - point.x) <= 13 && Math.abs(mouseY - point.y) <= 13;
                if (hovered) {
                    List<Component> tooltip = new ArrayList<>();
                    tooltip.add(node.name());
                    if (!node.playerYard()) {
                        tooltip.add(lifeStatusLabel(node.lifeStatus()));
                    }
                    tooltip.add(Component.literal("X " + node.worldX() + "  Z " + node.worldZ()));
                    hints.setTooltipForNextFrame(font, tooltip, mouseX, mouseY);
                } else {
                    float labelScale = nodeLabelScale();
                    if (labelScale > 0.0f) {
                        int renderedLimit = zoomLevel <= 3 ? 80 : zoomLevel <= 5 ? 120 : 180;
                        String label = compact(node.name().getString(), renderedLimit, labelScale);
                        float labelWidth = font.width(label) * labelScale;
                        float labelX = Math.max(left+VIEW_X+3,Math.min(left+VIEW_X+VIEW_WIDTH-labelWidth-3,point.x-labelWidth/2f));
                        float labelY = Math.min(top+VIEW_Y+VIEW_HEIGHT-10,point.y+(node.home()?14:12));
                        LabelBox candidate = new LabelBox(labelX - 2.0f, labelY - 1.0f,
                                labelX + labelWidth + 2.0f,
                                labelY + font.lineHeight * labelScale + 1.0f);
                        if (placedLabels.stream().noneMatch(candidate::overlaps)) {
                            de.quest.client.ui.JournalV3Visuals.paper(graphics,(int)labelX-3,(int)labelY-2,Math.round(labelWidth)+6,12);
                            VillageUiTheme.drawStringScaled(graphics, font, label,
                                    labelX, labelY, INK, labelScale);
                            placedLabels.add(candidate);
                        }
                    }
                }
            }
        }
        drawShrineMarkers(graphics, bounds, left, top, mouseX, mouseY);
        drawPlayerMarker(graphics, bounds, left, top, mouseX, mouseY, config);
    }

    private void drawShrineMarkers(GuiGraphics graphics, Bounds bounds, int left, int top,
                                   int mouseX, int mouseY) {
        for (Payloads.TradeRouteShrineData shrine : data.shrines()) {
            Point anchor=pointFor(shrine.worldX(),shrine.worldZ(),bounds,left,top,false);
            Point point=shrinePoint(shrine,bounds,left,top);
            if(!anchor.equals(point))drawLine(graphics,anchor.x,anchor.y,point.x,point.y,INK,1);
            VillageUiTheme.drawMarker(graphics, "shrine", point.x, point.y, 17);
            if (Math.abs(mouseX - point.x) <= 9 && Math.abs(mouseY - point.y) <= 9) {
                hints.setTooltipForNextFrame(font, List.of(shrine.name(), Component.translatable(
                        "screen.village-quest.trade_route.shrine_coordinates",
                        shrine.worldX(), shrine.worldY(), shrine.worldZ())), mouseX, mouseY);
            }
        }
        for (Payloads.TradeRouteDecorationData decoration : data.decorations()) {
            Point point = pointFor(decoration.worldX(), decoration.worldZ(), bounds, left, top, false);
            VillageUiTheme.drawMarker(graphics, decoration.type() == 0 ? "notice" : "milestone",
                    point.x, point.y, decoration.type() == 0 ? 13 : 11);
            if (Math.abs(mouseX - point.x) <= 7 && Math.abs(mouseY - point.y) <= 7) {
                hints.setTooltipForNextFrame(font, Component.translatable(
                        decoration.type() == 0 ? "screen.village-quest.trade_route.notice_coordinates"
                                : "screen.village-quest.trade_route.milestone_coordinates",
                        decoration.worldX(), decoration.worldY(), decoration.worldZ()), mouseX, mouseY);
            }
        }
    }

    /** Offset a co-located shrine badge, retaining a leader to its true world anchor. */
    private Point shrinePoint(Payloads.TradeRouteShrineData shrine,Bounds bounds,int left,int top) {
        Point p=pointFor(shrine.worldX(),shrine.worldZ(),bounds,left,top,false);
        boolean grouped=VillageQuestClientConfig.get().showVillageMarkers() &&
                (data.nodes().stream().anyMatch(n->{Point q=pointFor(n.worldX(),n.worldZ(),bounds,left,top,false);return Math.abs(q.x-p.x)<24 && Math.abs(q.y-p.y)<24;})
                || data.bonds().stream().anyMatch(n->{Point q=pointFor(n.worldX(),n.worldZ(),bounds,left,top,false);return Math.abs(q.x-p.x)<24 && Math.abs(q.y-p.y)<24;}));
        return grouped?new Point(Math.clamp(p.x+21,left+VIEW_X+10,left+VIEW_X+VIEW_WIDTH-10),
                Math.clamp(p.y-18,top+VIEW_Y+10,top+VIEW_Y+VIEW_HEIGHT-10)):p;
    }

    private void drawPlayerMarker(GuiGraphics graphics, Bounds bounds, int left, int top,
                                  int mouseX, int mouseY, VillageQuestClientConfig config) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || !config.showPlayerMarker()) {
            return;
        }
        Point player = pointFor(client.player.getX(), client.player.getZ(), bounds, left, top, true);
        VillageUiTheme.drawMarker(graphics, "player", player.x, player.y, 21);
        if (Math.abs(mouseX - player.x) <= 11 && Math.abs(mouseY - player.y) <= 11) {
            hints.setTooltipForNextFrame(font,
                    Component.translatable("screen.village-quest.trade_route.player_coordinates",
                            client.player.getBlockX(), client.player.getBlockZ()), mouseX, mouseY);
        }
    }

    private void drawMapControls(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        String[] icons = {"plus", "minus", "focus"};
        String[] labels = {
                "screen.village-quest.trade_route.zoom_in",
                "screen.village-quest.trade_route.zoom_out",
                "screen.village-quest.trade_route.recenter"
        };
        for (int i = 0; i < icons.length; i++) {
            int x = left + ZOOM_X;
            int y = top + ZOOM_Y + i * (CONTROL_SIZE + CONTROL_GAP);
            boolean enabled = i == 0 ? zoomLevel < ZOOM_FACTORS.length - 1
                    : i == 1 ? zoomLevel > 0 : true;
            boolean hovered = enabled && within(mouseX, mouseY, x, y, CONTROL_SIZE, CONTROL_SIZE);
            VillageUiTheme.drawButton(graphics, font, x, y, CONTROL_SIZE, CONTROL_SIZE,
                    "", enabled, hovered, false);
            VillageUiTheme.drawIcon(graphics, VillageUiTheme.icon(icons[i]), x + 3, y + 3, 14);
            if (within(mouseX, mouseY, x, y, CONTROL_SIZE, CONTROL_SIZE)) {
                hints.setTooltipForNextFrame(font, Component.translatable(labels[i]), mouseX, mouseY);
            }
        }
        String zoom = ZOOM_LABELS[zoomLevel];
        int zoomWidth = font.width(zoom) + 6;
        int zoomY = top + ZOOM_Y + 3 * (CONTROL_SIZE + CONTROL_GAP) + 1;
        graphics.fill(left + ZOOM_X + CONTROL_SIZE - zoomWidth, zoomY,
                left + ZOOM_X + CONTROL_SIZE, zoomY + 11, 0xD9F4E3BE);
        graphics.drawString(font, zoom, left + ZOOM_X + CONTROL_SIZE - zoomWidth + 3,
                zoomY + 2, MUTED, false);
    }

    private void drawMapFooter(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        VillageUiTheme.drawPaper(graphics,left+VIEW_X,top+FOOTER_Y-3,VIEW_WIDTH,28);
        Payloads.TradeRouteLineData selected = selectedRoute();
        VillageUiTheme.drawButton(graphics,font,left+VIEW_X+4,top+FOOTER_Y,MAP_SELECTOR_WIDTH-4,CHIP_HEIGHT,
                selected==null?"—":selected.name().getString(),selected!=null,
                within(mouseX,mouseY,left+VIEW_X+4,top+FOOTER_Y,MAP_SELECTOR_WIDTH-4,CHIP_HEIGHT),true);
        if(selected!=null && within(mouseX,mouseY,left+VIEW_X+4,top+FOOTER_Y,MAP_SELECTOR_WIDTH-4,CHIP_HEIGHT))
            hints.setTooltipForNextFrame(font,List.of(selected.name(),Component.translatable("screen.village-quest.trade_route.next_route")),mouseX,mouseY);
        String summary = selected == null
                ? Component.translatable("screen.village-quest.trade_route.empty").getString()
                : (selected.availabilityLabel().getString().isEmpty()
                ? selected.statusLabel().getString() : selected.availabilityLabel().getString());
        summary = compact(summary,VIEW_WIDTH-12,.68f);
        VillageUiTheme.drawStringScaled(graphics, font, summary,
                left + VIEW_X + 5, top + FOOTER_Y + 17, MUTED, 0.68f);
        String[] legend={"road","ferry","suspended"};
        for(int i=0;i<legend.length;i++) {
            int x=left+VIEW_X+MAP_SELECTOR_WIDTH+8+i*59,y=top+FOOTER_Y+8;
            if(i==0) drawLine(graphics,x,y,x+12,y,ROAD_SHADOW,2);
            else drawDashedLine(graphics,x,y,x+12,y,i==1?FERRY_ROUTE:MUTED,2,3,2);
            var label=Component.translatable("screen.village-quest.trade_route.legend."+legend[i]);
            VillageUiTheme.drawStringScaled(graphics,font,compact(label.getString(),42,.62f),x+15,y-3,INK,.62f);
            if (within(mouseX,mouseY,x,y-6,57,13)) hints.setTooltipForNextFrame(font,label,mouseX,mouseY);
        }
    }

    private void drawSurveyEndpoint(GuiGraphics graphics, Bounds bounds, int left, int top,
                                    int mouseX, int mouseY, Payloads.TradeRouteEndpointData endpoint,
                                    String icon, String label) {
        Point marker = pointFor(endpoint.x(), endpoint.z(), bounds, left, top, false);
        VillageUiTheme.drawMarker(graphics, icon, marker.x, marker.y, 13);
        if (Math.abs(mouseX - marker.x) <= 7 && Math.abs(mouseY - marker.y) <= 7) {
            hints.setTooltipForNextFrame(font, surveyEndpointLabel(label, endpoint), mouseX, mouseY);
        }
    }

    private void drawRoutesView(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        List<Payloads.TradeRouteLineData> routes = sortedRoutes();
        int listX = left + VIEW_X;
        int listY = top + VIEW_Y + 5;
        int rowWidth = ROUTE_LIST_WIDTH;
        int rowHeight = 29;
        for (int i = 0; i < routes.size(); i++) {
            Payloads.TradeRouteLineData route = routes.get(i);
            int y = listY + i * 30;
            boolean selected = route.routeIndex() == selectedRoute;
            boolean hovered = within(mouseX, mouseY, listX, y, rowWidth, rowHeight);
            VillageUiTheme.drawCard(graphics, listX, y, rowWidth, rowHeight, hovered, selected);
            if (guidanceAllowed() && guidanceTab()==ViewMode.ROUTES && route.routeIndex() == data.freight().recommendedRoute())
                QuestGuidance.frame(graphics, listX, y, rowWidth, rowHeight);
            graphics.fill(listX + 6, y + 5, listX + 9, y + rowHeight - 5,
                    routeColorByIndex(route.liveryIndex()));
            VillageUiTheme.drawStringScaled(graphics, font,
                    compact(route.name().getString(), 105, 0.80f),
                    listX + 14, y + 7, INK, 0.80f);
            String status = route.surveying()
                    ? Component.translatable("screen.village-quest.trade_route.surveying").getString()
                    : !route.availabilityLabel().getString().isEmpty()
                    ? route.availabilityLabel().getString()
                    : route.statusLabel().getString();
            VillageUiTheme.drawStringScaled(graphics, font, compact(status, 105, 0.72f),
                    listX + 14, y + 18,
                    route.settlementSuspended() ? SUSPENDED : route.paused() ? MUTED : INK, 0.82f);
            String quality = route.roadQuality() + "%";
            VillageUiTheme.drawStringScaled(graphics, font, quality,
                    listX + rowWidth - font.width(quality) * 0.75f - 8,
                    y + 7, MUTED, 0.75f);
            String operation = route.paused() || route.settlementSuspended() ? "Ⅱ" : "▶";
            int operationX = listX + rowWidth - 17;
            VillageUiTheme.drawStringScaled(graphics, font, operation,
                    operationX, y + 18, route.paused() || route.settlementSuspended()
                            ? MUTED : routeColorByIndex(route.liveryIndex()), 0.70f);
            boolean operationHovered = within(mouseX, mouseY, operationX - 2, y + 15, 12, 12);
            if (operationHovered) {
                hints.setTooltipForNextFrame(font, route.settlementSuspended()
                        ? route.availabilityLabel() : Component.translatable(route.paused()
                        ? "screen.village-quest.trade_route.state.paused.tooltip"
                        : "screen.village-quest.trade_route.state.running.tooltip"), mouseX, mouseY);
            } else if (hovered) {
                hints.setTooltipForNextFrame(font, routeTooltip(route), mouseX, mouseY);
            }
        }
        if (routes.isEmpty()) {
            drawWrapped(graphics,
                    Component.translatable("screen.village-quest.trade_route.register_hint").getString(),
                    listX + 8, listY + 8, rowWidth - 16, MUTED, 8);
        }

        if (data.manageable() && data.freight().canRegister()) {
            drawActionButton(graphics, listX, top + FOOTER_Y, ROUTE_LIST_WIDTH, text("register_village").getString(), true, mouseX, mouseY);
            if (guidanceAllowed() && data.freight().registerRecommended())
                QuestGuidance.frame(graphics, listX, top + FOOTER_Y, ROUTE_LIST_WIDTH, 18);
        }
        int detailX = left + ROUTE_DETAILS_X;
        int detailY = top + VIEW_Y + 5;
        int detailWidth = ROUTE_DETAILS_WIDTH;
        Payloads.TradeRouteLineData selected = selectedRoute();
        int detailHeight = routeDetailHeight(selected);
        VillageUiTheme.drawCard(graphics, detailX, detailY, detailWidth, detailHeight, false, true);
        if (selected != null) {
            graphics.fill(detailX + 6, detailY + 6, detailX + 9, detailY + detailHeight - 6,
                    routeColorByIndex(selected.liveryIndex()));
            VillageUiTheme.drawStringScaled(graphics, font,
                    compact(selected.name().getString(), detailWidth - 24, 0.86f),
                    detailX + 12, detailY + 8, INK, 0.86f);
            if (selected.surveyEndpoints() != null) {
                Component feedback = selected.availabilityLabel();
                drawSurveyDetails(graphics, selected.surveyEndpoints(), feedback, detailX, detailY, detailWidth);
                if (within(mouseX, mouseY, detailX, detailY, detailWidth, detailHeight)
                        && surveyFeedback(feedback)) {
                    hints.setTooltipForNextFrame(font, List.of(feedback), mouseX, mouseY);
                }
            } else if (surveyFeedback(selected.availabilityLabel())) {
                VillageUiTheme.drawWrappedScaled(graphics,font,selected.availabilityLabel().getString(),
                        detailX+12,detailY+23,detailWidth-24,INK,.94f,9);
            } else {
                VillageUiTheme.drawStringScaled(graphics, font,
                        compact(selected.availabilityLabel().getString().isEmpty()
                                ? selected.statusLabel().getString()
                                : selected.availabilityLabel().getString(), detailWidth - 24, 0.85f),
                        detailX + 12, detailY + 21,
                        selected.settlementSuspended() ? SUSPENDED : selected.paused() ? MUTED : INK, 0.85f);
                String[] lines = {
                        Component.translatable("screen.village-quest.trade_route.route_stats_short",
                                selected.roadQuality(), selected.waypoints().size()).getString(),
                        Component.translatable("screen.village-quest.trade_route.earnings_short",
                                selected.lifetimeEarnings()).getString(),
                        Component.translatable("screen.village-quest.trade_route.specialization",
                                selected.specializationLabel()).getString(),
                        Component.translatable("screen.village-quest.trade_route.approach",
                                selected.incidentApproachLabel().getString().isBlank()?Component.translatable("screen.village-quest.ui_review.none"):selected.incidentApproachLabel()).getString()
                };
                int y = detailY + 34;
                for (String line : lines) {
                    VillageUiTheme.drawStringScaled(graphics, font,
                            compact(line, detailWidth - 24, 0.82f),
                            detailX + 12, y, INK, 0.82f);
                    y += 9;
                }
                if (!selected.eventLabel().getString().isEmpty()) {
                    VillageUiTheme.drawStringScaled(graphics, font,
                            compact(selected.eventLabel().getString(), detailWidth - 24, 0.70f),
                            detailX + 12, detailY + 72, DANGEROUS, 0.66f);
                }
                if (within(mouseX,mouseY,detailX,detailY,detailWidth,detailHeight)) {
                    var detail=new ArrayList<Component>();
                    detail.add(selected.name());
                    detail.add(selected.availabilityLabel().getString().isBlank()?selected.statusLabel():selected.availabilityLabel());
                    for (String line : lines) detail.add(Component.literal(line));
                    if (!selected.eventLabel().getString().isBlank()) detail.add(selected.eventLabel());
                    hints.setTooltipForNextFrame(font,detail,mouseX,mouseY);
                }
            }
            drawRouteActions(graphics, selected, detailX, top + ROUTE_ACTION_Y, mouseX, mouseY);
        }
    }

    private void drawSurveyDetails(GuiGraphics graphics, Payloads.TradeRouteSurveyEndpoints endpoints,
                                   Component feedback, int x, int y, int width) {
        Component home = surveyEndpointLabel("survey_home_xyz", endpoints.home());
        Component destination = surveyEndpointLabel("survey_destination_xyz", endpoints.destination());
        VillageUiTheme.drawStringScaled(graphics, font, compact(home.getString(), width - 24, 0.80f),
                x + 12, y + 23, INK, 0.80f);
        VillageUiTheme.drawStringScaled(graphics, font, compact(destination.getString(), width - 24, 0.80f),
                x + 12, y + 35, INK, 0.80f);
        Component guidance = surveyFeedback(feedback) ? feedback
                : text(endpoints.checking() ? "survey_checking" : "survey_order");
        VillageUiTheme.drawWrappedScaled(graphics, font, guidance.getString(),
                x + 12, y + 50, width - 24, surveyFeedback(feedback) && !endpoints.checking() ? INK : MUTED, .90f, 6);
    }

    private static int routeDetailHeight(Payloads.TradeRouteLineData route) {
        return route != null && (route.surveyEndpoints() != null || surveyFeedback(route.availabilityLabel())) ? 114 : 82;
    }

    private static boolean surveyFeedback(Component component) {
        return component.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                && text.getKey().startsWith("message.village-quest.trade_route.survey.");
    }

    private static Component surveyEndpointLabel(String key, Payloads.TradeRouteEndpointData endpoint) {
        return text(key, endpoint.x(), endpoint.y() == null ? "?" : endpoint.y(), endpoint.z());
    }

    private record RouteControl(int action,String label,boolean enabled) {}
    private static final int RENAME_ROUTE=-1;

    private List<RouteControl> routeControls(Payloads.TradeRouteLineData route) {
        boolean checking=route.surveyEndpoints()!=null && route.surveyEndpoints().checking();
        boolean confirming = pendingRemovalRoute == route.routeIndex()
                && removalConfirmUntil >= System.currentTimeMillis();
        boolean usable=data.manageable()&&!checking;
        boolean otherSurvey=data.routes().stream().anyMatch(other->other.surveying() && other.routeIndex()!=route.routeIndex());
        return route.surveying()
                ? List.of(new RouteControl(Payloads.TradeRouteActionPayload.ACTION_SURVEY_MARK,"survey_mark_short",usable),
                          new RouteControl(Payloads.TradeRouteActionPayload.ACTION_SURVEY_FINISH,"survey_finish",usable),
                          new RouteControl(Payloads.TradeRouteActionPayload.ACTION_SURVEY_CANCEL,"survey_cancel",data.manageable()),
                          new RouteControl(Payloads.TradeRouteActionPayload.ACTION_REMOVE,confirming?"remove_confirm":"remove",data.manageable()))
                : List.of(new RouteControl(Payloads.TradeRouteActionPayload.ACTION_TOGGLE,route.paused()?"resume_short":"pause_short",usable),
                          new RouteControl(Payloads.TradeRouteActionPayload.ACTION_SURVEY_START,"survey_start",usable&&!otherSurvey),
                          new RouteControl(RENAME_ROUTE,"rename",data.manageable()),
                          new RouteControl(Payloads.TradeRouteActionPayload.ACTION_REMOVE,confirming?"remove_confirm":"remove",data.manageable()));
    }

    static int nextRouteAction(Payloads.TradeRouteLineData route,boolean targeted) {
        if (route.surveying() && route.surveyEndpoints()!=null) return switch (route.surveyEndpoints().next()) {
            case MARK -> Payloads.TradeRouteActionPayload.ACTION_SURVEY_MARK;
            case INSTALL -> Payloads.TradeRouteActionPayload.ACTION_SURVEY_FINISH;
            default -> 0;
        };
        if (!targeted || route.surveying()) return 0;
        if (QuestGuidance.key(route.availabilityLabel()).endsWith(".anchor_moved"))
            return Payloads.TradeRouteActionPayload.ACTION_SURVEY_START;
        return route.paused() && !route.settlementSuspended() && route.eventLabel().getString().isBlank()
                ? Payloads.TradeRouteActionPayload.ACTION_TOGGLE : 0;
    }

    private void drawRouteActions(GuiGraphics graphics, Payloads.TradeRouteLineData route,
                                  int x, int y, int mouseX, int mouseY) {
        boolean targeted=guidanceAllowed() && guidanceTab()==ViewMode.ROUTES
                && route.routeIndex()==data.freight().recommendedRoute();
        int next=targeted || de.quest.client.config.QuestTrackerFocus.current().quest().isEmpty()
                ? nextRouteAction(route,targeted) : 0;
        var controls=routeControls(route);
        for (int i=0;i<controls.size();i++) {
            var control=controls.get(i);
            int bx=x+routeControlX(i),by=y+routeControlY(i);
            var label=text(control.label());
            drawActionButton(graphics,bx,by,ROUTE_ACTION_WIDTH,label.getString(),control.enabled(),mouseX,mouseY);
            if (control.enabled() && next==control.action())
                QuestGuidance.frame(graphics,bx,by,ROUTE_ACTION_WIDTH,18);
            if (within(mouseX,mouseY,bx,by,ROUTE_ACTION_WIDTH,18) && control.enabled())
                hints.setTooltipForNextFrame(font,control.action()==Payloads.TradeRouteActionPayload.ACTION_SURVEY_MARK
                        ? text("survey_waypoint") : label,mouseX,mouseY);
        }
        if (route.surveyEndpoints()!=null && route.surveyEndpoints().next()==Payloads.SurveyNext.TRAVEL)
            VillageUiTheme.drawWrappedScaled(graphics,font,text("survey_continue").getString(),x+3,y+46,
                    ROUTE_DETAILS_WIDTH-6,MUTED,.72f,2);
    }

    private static int routeControlX(int slot) {
        return slot%2*(ROUTE_ACTION_WIDTH+ROUTE_ACTION_GAP);
    }

    private static int routeControlY(int slot) {
        return slot/2*22;
    }

    private void drawActionButton(GuiGraphics graphics, int x, int y, int width, String label,
                                  boolean enabled, int mouseX, int mouseY) {
        VillageUiTheme.drawButton(graphics, font, x, y, width, 18, label, enabled,
                enabled && within(mouseX, mouseY, x, y, width, 18), false);
        if(!enabled && !data.manageable() && within(mouseX,mouseY,x,y,width,18))
            hints.setTooltipForNextFrame(font,Component.translatable("message.village-quest.trade_route.locked"),mouseX,mouseY);
    }

    private void drawGuideView(GuiGraphics graphics, int left, int top) {
        int x = left + VIEW_X + 10;
        int y = top + VIEW_Y + 8;
        int cardWidth = VIEW_WIDTH - 20;
        VillageUiTheme.drawCard(graphics, x, y, cardWidth, 66, false, true);
        VillageUiTheme.drawStringScaled(graphics, font,
                Component.translatable("screen.village-quest.trade_route.guide_navigation").getString(),
                x + 24, y + 8, INK, 0.86f);
        VillageUiTheme.drawWrappedScaled(graphics, font,
                Component.translatable("screen.village-quest.trade_route.guide_navigation.body").getString(),
                x + 24, y + 23, cardWidth - 48, INK, 0.85f, 4);
        y += 70;
        VillageUiTheme.drawCard(graphics, x, y, cardWidth, 66, false, false);
        VillageUiTheme.drawStringScaled(graphics, font,
                Component.translatable("screen.village-quest.trade_route.guide_routes").getString(),
                x + 24, y + 8, INK, 0.86f);
        VillageUiTheme.drawWrappedScaled(graphics, font,
                Component.translatable("screen.village-quest.trade_route.survey_tooltip").getString(),
                x + 24, y + 23, cardWidth - 128, INK, 0.85f, 4);
        VillageUiTheme.drawMarker(graphics, "home", x + cardWidth - 74, y + 31, 25);
        VillageUiTheme.drawMarker(graphics, "caravan", x + cardWidth - 38, y + 31, 23);
    }

    private void drawBondsView(GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        int cardWidth = 179;
        int cardHeight = 34;
        int start = bondPage * BONDS_PER_PAGE;
        int end = Math.min(data.bonds().size(), start + BONDS_PER_PAGE);
        if (data.bonds().isEmpty()) {
            VillageUiTheme.drawCard(graphics, left + VIEW_X + 8, top + VIEW_Y + 8,
                    VIEW_WIDTH - 16, 72, false, true);
            VillageUiTheme.drawWrappedScaled(graphics, font,
                    Component.translatable("screen.village-quest.trade_route.bonds_empty").getString(),
                    left + VIEW_X + 24, top + VIEW_Y + 26, VIEW_WIDTH - 48, MUTED, 0.78f, 4);
        }
        for (int i = start; i < end; i++) {
            Payloads.TradeRouteBondData bond = data.bonds().get(i);
            int visible = i - start;
            int column = visible / 4;
            int row = visible % 4;
            int x = left + VIEW_X + column * (cardWidth + 8);
            int y = top + VIEW_Y + 5 + row * (cardHeight + 4);
            boolean hovered = within(mouseX, mouseY, x, y, cardWidth, cardHeight);
            VillageUiTheme.drawCard(graphics, x, y, cardWidth, cardHeight, hovered, false);
            VillageUiTheme.drawMarker(graphics,
                    bond.lifeStatus() == LIFE_ABANDONED ? "danger" : "village",
                    x + 15, y + 17, 17);
            drawLifeBadge(graphics,x+20,y+20,bond.lifeStatus());
            VillageUiTheme.drawStringScaled(graphics, font,
                    compact(bond.type().getString(), cardWidth - 78, 0.78f), x + 29, y + 6, INK, 0.78f);
            VillageUiTheme.drawStringScaled(graphics, font,
                    compact(!bond.connected()
                                    ? Component.translatable("screen.village-quest.trade_route.bond_historical").getString()
                                    : bond.lifeStatus() == 0
                                    ? bond.condition().getString() + " · " + bond.need().getString()
                                    : lifeStatusLabel(bond.lifeStatus()).getString(),
                            cardWidth - 38, 0.62f), x + 29, y + 18, BODY, 0.62f);
            String level = bond.level().getString();
            VillageUiTheme.drawStringScaled(graphics, font, level,
                    x + cardWidth - font.width(level) * 0.68f - 7, y + 6, FLOURISHING, 0.68f);
            if (hovered) {
                List<Component> tooltip = new ArrayList<>();
                tooltip.add(bond.type());
                tooltip.add(bond.identityOrigin());
                tooltip.add(ReputationPanel.relationshipText("bond",bond.level()));
                tooltip.add(ReputationPanel.relationshipText("map_details"));
                if (!bond.connected()) {
                    tooltip.add(Component.translatable(
                            "screen.village-quest.trade_route.bond_historical_detail"));
                    tooltip.add(lifeStatusLabel(bond.lifeStatus()));
                } else if (bond.lifeStatus() == 0) {
                    tooltip.add(lifeStatusLabel(bond.lifeStatus()));
                    tooltip.add(bond.condition());
                    tooltip.add(bond.need());
                    tooltip.add(bond.request());
                } else {
                    tooltip.add(lifeStatusLabel(bond.lifeStatus()));
                    tooltip.add(Component.translatable(
                            "screen.village-quest.village_life.resettle_hint"));
                }
                if (bond.connected()) tooltip.add(Component.translatable(
                        "screen.village-quest.trade_route.bond_supply",
                        bond.support(), 100, bond.energyProgress(), 3));
                tooltip.add(Component.translatable("screen.village-quest.trade_route.bond_coordinates",
                        bond.worldX(), bond.worldZ()));
                tooltip.add(Component.translatable("screen.village-quest.trade_route.bond_requests",
                        bond.completions()));
                hints.setTooltipForNextFrame(font, tooltip, mouseX, mouseY);
            }
        }
        String summary = Component.translatable("screen.village-quest.trade_route.bonds_summary",
                data.bonds().size(), data.shrines().size()).getString();
        VillageUiTheme.drawStringScaled(graphics, font, summary,
                left + VIEW_X + 4, top + FOOTER_Y + 18, MUTED, 0.75f);
        int pages = Math.max(1, (data.bonds().size() + BONDS_PER_PAGE - 1) / BONDS_PER_PAGE);
        VillageUiTheme.drawStringScaled(graphics, font,
                Component.translatable("screen.village-quest.trade_route.bond_page",
                        bondPage + 1, pages).getString(),
                left + VIEW_X + VIEW_WIDTH - 111, top + FOOTER_Y + 18, MUTED, 0.72f);
        drawActionButton(graphics, left + VIEW_X + VIEW_WIDTH - 54, top + FOOTER_Y + 10,
                24, "<", bondPage > 0, mouseX, mouseY);
        drawActionButton(graphics, left + VIEW_X + VIEW_WIDTH - 26, top + FOOTER_Y + 10,
                24, ">", bondPage + 1 < pages, mouseX, mouseY);
    }

    private boolean handleBondsClick(int mouseX, int mouseY, int left, int top) {
        for(int n=0;n<BONDS_PER_PAGE;n++) {
            int index=bondPage*BONDS_PER_PAGE+n; if(index>=data.bonds().size()) break;
            int x=left+VIEW_X+(n/4)*187,y=top+VIEW_Y+5+(n%4)*38;
            if(within(mouseX,mouseY,x,y,179,34)) { var b=data.bonds().get(index); openVillage(b.worldX(),b.worldZ(),b.type()); return true; }
        }
        int y = top + FOOTER_Y + 10;
        if (within(mouseX, mouseY, left + VIEW_X + VIEW_WIDTH - 54, y, 24, 18)) {
            setBondPage(bondPage - 1);
            return true;
        }
        if (within(mouseX, mouseY, left + VIEW_X + VIEW_WIDTH - 26, y, 24, 18)) {
            setBondPage(bondPage + 1);
            return true;
        }
        return false;
    }

    private void setBondPage(int requested) {
        bondPage = Math.max(0, Math.min(requested,
                Math.max(0, (data.bonds().size() - 1) / BONDS_PER_PAGE)));
    }

    private boolean handleMapClick(int mouseX, int mouseY, int left, int top) {
        for (int i = 0; i < 3; i++) {
            int x = left + ZOOM_X;
            int y = top + ZOOM_Y + i * (CONTROL_SIZE + CONTROL_GAP);
            if (!within(mouseX, mouseY, x, y, CONTROL_SIZE, CONTROL_SIZE)) {
                continue;
            }
            if (i == 0) {
                setZoom(zoomLevel + 1);
            } else if (i == 1) {
                setZoom(zoomLevel - 1);
            } else {
                resetMapCenter(true);
            }
            return true;
        }
        if(VillageQuestClientConfig.get().showVillageMarkers() && within(mouseX,mouseY,left+VIEW_X,top+VIEW_Y,VIEW_WIDTH,VIEW_HEIGHT)) {
            Bounds bounds=displayBounds();
            for(var bond:data.bonds()) {
                Point p=pointFor(bond.worldX(),bond.worldZ(),bounds,left,top,false);
                if(Math.abs(mouseX-p.x)<=12 && Math.abs(mouseY-p.y)<=12) { openVillage(bond.worldX(),bond.worldZ(),bond.type()); return true; }
            }
            for(var node:data.nodes()) {
                Point p=pointFor(node.worldX(),node.worldZ(),bounds,left,top,false);
                if(Math.abs(mouseX-p.x)<=12 && Math.abs(mouseY-p.y)<=12) { openVillage(node.worldX(),node.worldZ(),node.name()); return true; }
            }
        }
        List<Payloads.TradeRouteLineData> routes = sortedRoutes();
        if(!routes.isEmpty() && within(mouseX,mouseY,left+VIEW_X+4,top+FOOTER_Y,MAP_SELECTOR_WIDTH-4,CHIP_HEIGHT)) {
            int current=0;for(int i=0;i<routes.size();i++)if(routes.get(i).routeIndex()==selectedRoute)current=i;
            selectedRoute=routes.get((current+1)%routes.size()).routeIndex();
            return true;
        }
        return false;
    }

    private boolean handleRoutesClick(int mouseX, int mouseY, int left, int top) {
        if (data.manageable() && data.freight().canRegister()
                && within(mouseX,mouseY,left + VIEW_X,top + FOOTER_Y,ROUTE_LIST_WIDTH,18)) {
            sendAction(Payloads.TradeRouteActionPayload.ACTION_REGISTER_VILLAGE, -1);
            return true;
        }
        List<Payloads.TradeRouteLineData> routes = sortedRoutes();
        int listX = left + VIEW_X;
        int listY = top + VIEW_Y + 5;
        for (int i = 0; i < routes.size(); i++) {
            if (within(mouseX, mouseY, listX, listY + i * 30, ROUTE_LIST_WIDTH, 29)) {
                selectedRoute = routes.get(i).routeIndex();
                pendingRemovalRoute = -1;
                return true;
            }
        }
        Payloads.TradeRouteLineData route = selectedRoute();
        if (route == null || !data.manageable()) {
            return false;
        }
        var controls=routeControls(route);
        for (int i=0;i<controls.size();i++) {
            if (!within(mouseX,mouseY,left+ROUTE_DETAILS_X+routeControlX(i),top+ROUTE_ACTION_Y+routeControlY(i),
                    ROUTE_ACTION_WIDTH,18)) continue;
            var control=controls.get(i);
            if (control.enabled()) useRouteControl(route,control.action());
            return true;
        }
        return false;
    }

    private void useRouteControl(Payloads.TradeRouteLineData route,int action) {
        if (action==RENAME_ROUTE) {
            openRouteRename(route);
        } else if (action==Payloads.TradeRouteActionPayload.ACTION_REMOVE) {
            long now = System.currentTimeMillis();
            if (pendingRemovalRoute == route.routeIndex() && removalConfirmUntil >= now) {
                pendingRemovalRoute = -1;
                sendAction(Payloads.TradeRouteActionPayload.ACTION_REMOVE, route.routeIndex());
            } else {
                pendingRemovalRoute = route.routeIndex();
                removalConfirmUntil = now + 30_000L;
            }
        } else {
            sendAction(action,route.routeIndex());
            if (action==Payloads.TradeRouteActionPayload.ACTION_SURVEY_START) onClose();
        }
    }

    private void sendAction(int action, int routeIndex) {
        UiTestTour.send(new Payloads.TradeRouteActionPayload(action, routeIndex));
    }

    private void setZoom(int value) {
        zoomLevel = Math.max(0, Math.min(ZOOM_FACTORS.length - 1, value));
        SurfaceMapRenderer.invalidateScreen();
    }

    private float nodeLabelScale() {
        return switch (zoomLevel) {
            case 0, 1 -> 0.0f;
            case 2 -> 0.50f;
            case 3 -> 0.60f;
            case 4 -> 0.70f;
            case 5 -> 0.82f;
            default -> 1.0f;
        };
    }

    private void resetMapCenter(boolean preferPlayer) {
        Minecraft client = Minecraft.getInstance();
        if (preferPlayer && client.player != null) {
            centerX = client.player.getX();
            centerZ = client.player.getZ();
        } else {
            Bounds bounds = networkBounds();
            centerX = (bounds.minX + bounds.maxX) / 2.0;
            centerZ = (bounds.minZ + bounds.maxZ) / 2.0;
        }
        centerInitialized = true;
        SurfaceMapRenderer.invalidateScreen();
    }

    private Bounds displayBounds() {
        Bounds base = networkBounds();
        double factor = ZOOM_FACTORS[zoomLevel];
        int halfWidth = Math.max(64, (int) Math.round((base.maxX - base.minX) * factor / 2.0));
        int halfHeight = Math.max(48, (int) Math.round((base.maxZ - base.minZ) * factor / 2.0));
        int minX = (int) Math.floor(centerX - halfWidth);
        int minZ = (int) Math.floor(centerZ - halfHeight);
        return new Bounds(minX, minX + halfWidth * 2, minZ, minZ + halfHeight * 2);
    }

    private Bounds networkBounds() {
        if (data.nodes().isEmpty() && data.bonds().isEmpty()) {
            Minecraft client = Minecraft.getInstance();
            int x = client.player == null ? 0 : client.player.getBlockX();
            int z = client.player == null ? 0 : client.player.getBlockZ();
            return new Bounds(x - 192, x + 192, z - 128, z + 128);
        }
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (Payloads.TradeRouteNodeData node : data.nodes()) {
            minX = Math.min(minX, node.worldX());
            maxX = Math.max(maxX, node.worldX());
            minZ = Math.min(minZ, node.worldZ());
            maxZ = Math.max(maxZ, node.worldZ());
        }
        for (Payloads.TradeRouteLineData route : data.routes()) {
            for (Payloads.TradeRoutePointData point : route.waypoints()) {
                minX = Math.min(minX, point.worldX());
                maxX = Math.max(maxX, point.worldX());
                minZ = Math.min(minZ, point.worldZ());
                maxZ = Math.max(maxZ, point.worldZ());
            }
        }
        for (Payloads.TradeRouteBondData bond : data.bonds()) {
            minX = Math.min(minX, bond.worldX()); maxX = Math.max(maxX, bond.worldX());
            minZ = Math.min(minZ, bond.worldZ()); maxZ = Math.max(maxZ, bond.worldZ());
        }
        for (Payloads.TradeRouteShrineData shrine : data.shrines()) {
            minX = Math.min(minX, shrine.worldX()); maxX = Math.max(maxX, shrine.worldX());
            minZ = Math.min(minZ, shrine.worldZ()); maxZ = Math.max(maxZ, shrine.worldZ());
        }
        for (Payloads.TradeRouteDecorationData decoration : data.decorations()) {
            minX = Math.min(minX, decoration.worldX()); maxX = Math.max(maxX, decoration.worldX());
            minZ = Math.min(minZ, decoration.worldZ()); maxZ = Math.max(maxZ, decoration.worldZ());
        }
        int paddingX = Math.max(72, (maxX - minX) / 8);
        int paddingZ = Math.max(54, (maxZ - minZ) / 8);
        return new Bounds(minX - paddingX, maxX + paddingX, minZ - paddingZ, maxZ + paddingZ);
    }

    private List<Payloads.TradeRouteLineData> sortedRoutes() {
        return data.routes().stream()
                .sorted(Comparator.comparingInt(Payloads.TradeRouteLineData::routeIndex)).toList();
    }

    private void openVillage(int x,int z,Component title) {
        villageX=x; villageZ=z; villageTitle=title; villageScroll=0; villageOpen=true; mapDragging=false;
    }
    private Payloads.TradeRouteLineData villageRoute() {
        return data.nodes().stream().filter(n -> !n.home() && n.worldX()==villageX && n.worldZ()==villageZ)
                .flatMap(n -> data.routes().stream().filter(r -> r.routeIndex()==n.nodeIndex()-1)).findFirst().orElse(null);
    }
    private List<String> villageHeadings() {
        return List.of(text("village_group_state").getString(), text("village_group_kingdom").getString(),
                text("village_group_trade").getString());
    }

    List<String> villageLines() {
        var headings = villageHeadings();
        var paragraphs=new ArrayList<String>();
        paragraphs.add(headings.get(0));
        paragraphs.add(Component.translatable("screen.village-quest.trade_route.bond_coordinates",villageX,villageZ).getString());
        var bond=data.bonds().stream().filter(b -> b.worldX()==villageX && b.worldZ()==villageZ).findFirst();
        if(bond.isPresent()) {
            var b=bond.get(); if(b.details().isEmpty()) paragraphs.add(lifeStatusLabel(b.lifeStatus()).getString());
            if(b.connected() && b.lifeStatus()==0) {
                paragraphs.add(b.condition().getString()); paragraphs.add(b.need().getString()); paragraphs.add(b.request().getString());
                paragraphs.add(Component.translatable("screen.village-quest.trade_route.bond_supply",b.support(),100,b.energyProgress(),3).getString());
            } else paragraphs.add(Component.translatable("screen.village-quest.trade_route."+(!b.connected()?"bond_not_connected":"bond_inactive")).getString());
            paragraphs.add(headings.get(1));
            paragraphs.add(Component.translatable("screen.village-quest.trade_route.bond_recognition",b.level()).getString());
            b.details().forEach(c -> paragraphs.add(c.getString()));
        }
        paragraphs.add(headings.get(2));
        var route=villageRoute();
        boolean home=data.nodes().stream().anyMatch(n -> n.home() && n.worldX()==villageX && n.worldZ()==villageZ);
        if(home) {
            paragraphs.add(data.summary().getString());
            data.routes().forEach(r -> paragraphs.add(r.name().getString()+" · "+(r.availabilityLabel().getString().isBlank()?r.statusLabel():r.availabilityLabel()).getString()));
        } else paragraphs.add(route==null?Component.translatable("screen.village-quest.trade_route.village_no_route").getString():route.name().getString());
        if(route!=null) {
            paragraphs.add((route.availabilityLabel().getString().isBlank()?route.statusLabel():route.availabilityLabel()).getString());
            paragraphs.add(Component.translatable("screen.village-quest.trade_route.route_stats_short",route.roadQuality(),route.waypoints().size()).getString());
        }
        return paragraphs.stream().filter(line -> !line.isBlank())
                .flatMap(paragraph -> VillageUiTheme.wrapScaledLines(font, paragraph, 346, .8f).stream()).toList();
    }

    private static int villageScrollLimit(List<String> lines) { return Math.max(0, lines.size()*10 - 194); }

    private void drawVillageDetails(GuiGraphics g,int l,int t,int mx,int my) {
        hints.clear();
        de.quest.client.ui.JournalV3Visuals.insetBoard(g,l,t,WINDOW_WIDTH,WINDOW_HEIGHT);
        KingdomUiAssets.managementHeader(g,font,villageTitle.getString(),KingdomUiAssets.DetailIcon.FOUNDING,l,t,WINDOW_WIDTH);
        var lines=villageLines();
        int limit=villageScrollLimit(lines);
        villageScroll=Math.clamp(villageScroll,0,limit);
        KingdomUiAssets.card(g,l+34,t+47,364,203,false);
        g.enableScissor(l+42,t+52,l+389,t+246);
        try {
            var headings = villageHeadings();
            for(int i=0;i<lines.size();i++) {
                String line = lines.get(i);
                VillageUiTheme.drawStringScaled(g,font,line,l+43,t+53+i*10-villageScroll,
                        headings.contains(line) ? 0xFF3A6354 : INK,.8f);
            }
        } finally { g.disableScissor(); }
        VillageUiTheme.drawScrollBar(g,l+391,t+52,194,194,lines.size()*10,villageScroll,limit);
        var close=KingdomUiAssets.closeBounds(l,t,WINDOW_WIDTH,WINDOW_HEIGHT);
        KingdomUiAssets.closeButton(g,l,t,WINDOW_WIDTH,WINDOW_HEIGHT,close.contains(mx,my));
        if(close.contains(mx,my)) hints.setTooltipForNextFrame(font,Component.translatable("screen.village-quest.building.back"),mx,my);
        var route = villageRoute();
        drawActionButton(g,l+36,t+264,136,Component.translatable("screen.village-quest.trade_route.manage_route").getString(),
                route!=null && data.manageable(),mx,my);
        if(route==null || !data.manageable()) {
            var reason=Component.translatable("screen.village-quest.trade_route."+(route==null?"manage_no_route":"read_only"));
            VillageUiTheme.drawWrappedScaled(g,font,reason.getString(),l+184,t+266,207,MUTED,.68f,2);
            if(within(mx,my,l+36,t+264,136,18)) hints.setTooltipForNextFrame(font,reason,mx,my);
        }
    }

    private Payloads.TradeRouteLineData selectedRoute() {
        return data.routes().stream().filter(route -> route.routeIndex() == selectedRoute)
                .findFirst().orElse(null);
    }

    private Payloads.TradeRouteNodeData node(int index) {
        return data.nodes().stream().filter(node -> node.nodeIndex() == index).findFirst().orElse(null);
    }

    private void drawLifeBadge(GuiGraphics graphics,int x,int y,int status) {
        int color=status==LIFE_ABANDONED?DANGEROUS:status==LIFE_RECOVERING?SUSPENDED:SECURED;
        String glyph=status==LIFE_ABANDONED?"!":status==LIFE_RECOVERING?"~":"+";
        graphics.fill(x-1,y-1,x+8,y+9,PAPER);
        VillageUiTheme.drawStringScaled(graphics,font,glyph,x,y,color,.8f);
    }
    private static Component lifeStatusLabel(int status) {
        return Component.translatable("screen.village-quest.trade_route.saved_village_status",Component.translatable(status == LIFE_ABANDONED
                ? "screen.village-quest.village_life.abandoned"
                : status == LIFE_RECOVERING
                ? "screen.village-quest.village_life.recovering"
                : "screen.village-quest.village_life.active"));
    }

    private List<Component> routeTooltip(Payloads.TradeRouteLineData route) {
        List<Component> tooltip = new ArrayList<>();
        addWrappedTooltip(tooltip, route.name());
        addWrappedTooltip(tooltip, Component.translatable(route.paused()
                ? "screen.village-quest.trade_route.state.paused"
                : "screen.village-quest.trade_route.state.running"));
        addWrappedTooltip(tooltip, route.statusLabel());
        addWrappedTooltip(tooltip, route.availabilityLabel());
        addWrappedTooltip(tooltip, Component.translatable(
                "screen.village-quest.trade_route.quality_short", route.roadQuality()));
        addWrappedTooltip(tooltip, Component.translatable(
                "screen.village-quest.trade_route.waypoints", route.waypoints().size()));
        addWrappedTooltip(tooltip, Component.translatable(
                "screen.village-quest.trade_route.distance_direct", route.straightBlocks()));
        addWrappedTooltip(tooltip, Component.translatable(route.surveying()
                        ? "screen.village-quest.trade_route.distance_draft"
                        : "screen.village-quest.trade_route.distance_path", route.surveyedBlocks()));
        addWrappedTooltip(tooltip, Component.translatable(
                "screen.village-quest.trade_route.travel_estimate",
                route.estimatedBlocks(), route.estimatedMinutes(), route.expectedLegs()));
        if (route.unusuallyLong()) {
            addWrappedTooltip(tooltip, Component.translatable(
                    "screen.village-quest.trade_route.long_warning"));
        }
        long ferryPoints = route.waypoints().stream().filter(Payloads.TradeRoutePointData::ocean).count();
        if (ferryPoints > 0) {
            addWrappedTooltip(tooltip, Component.translatable(
                    "screen.village-quest.trade_route.ferry_points", ferryPoints));
        }
        addWrappedTooltip(tooltip, Component.translatable("screen.village-quest.trade_route.specialization",
                route.specializationLabel()));
        addWrappedTooltip(tooltip, Component.translatable("screen.village-quest.trade_route.upgrades",
                route.upgradeSummary()));
        addWrappedTooltip(tooltip, Component.translatable("screen.village-quest.caravan_crew.master",
                de.quest.caravan.NpcNames.component(route.masterName())));
        addWrappedTooltip(tooltip, Component.translatable("screen.village-quest.caravan_crew.trader",
                de.quest.caravan.NpcNames.component(route.traderName())));
        addWrappedTooltip(tooltip, Component.translatable("screen.village-quest.caravan_crew.guard",
                de.quest.caravan.NpcNames.component(route.guardName())));
        addWrappedTooltip(tooltip, Component.translatable("screen.village-quest.caravan_crew.courier",
                de.quest.caravan.NpcNames.component(route.courierName())));
        if (!route.eventHelp().getString().isEmpty()) {
            addWrappedTooltip(tooltip, route.eventHelp());
        }
        return tooltip;
    }

    private void addWrappedTooltip(List<Component> tooltip, Component line) {
        String text = line == null ? "" : line.getString().trim();
        if (text.isEmpty()) {
            return;
        }
        StringBuilder current = new StringBuilder();
        for (String word : text.split("\\s+")) {
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (!current.isEmpty() && font.width(candidate) > 240) {
                tooltip.add(Component.literal(current.toString()));
                current.setLength(0);
                current.append(word);
            } else {
                current.setLength(0);
                current.append(candidate);
            }
        }
        if (!current.isEmpty()) {
            tooltip.add(Component.literal(current.toString()));
        }
    }

    private void openRouteRename(Payloads.TradeRouteLineData route) {
        if (minecraft == null || route == null) {
            return;
        }
        UiTestTour.navigate(new RenameRouteScreen(route));
    }

    private final class RenameRouteScreen extends CompatScreen {
        private final Payloads.TradeRouteLineData route;
        private net.minecraft.client.gui.components.EditBox input;
        private int x, y;

        RenameRouteScreen(Payloads.TradeRouteLineData route) {
            super(text("rename"));
            this.route = route;
            navigationParent(TradeRouteMapScreen.this);
        }

        @Override protected boolean suppressInventoryKeyClose() { return true; }
        @Override public boolean isPauseScreen() { return false; }

        @Override protected void init() {
            String value = input == null ? "" : input.getValue();
            x = (width-246)/2;
            y = (height-104)/2;
            input = addRenderableWidget(new net.minecraft.client.gui.components.EditBox(font,x+16,y+39,214,21,title));
            input.setMaxLength(24);
            input.setHint(route.name());
            input.setValue(value);
            setInitialFocus(input);
            addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.translatable("gui.done"),
                    button -> save()).bounds(x+16,y+73,102,19).build());
            addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.translatable("gui.cancel"),
                    button -> onClose()).bounds(x+128,y+73,102,19).build());
        }

        private void save() {
            var value = input.getValue().strip();
            if (value.isEmpty()) return;
            onClose();
            de.quest.client.network.UiNavigation.open(de.quest.network.UiNavigationPayload.Target.CARAVAN_RENAME, route.routeIndex(), value);
        }

        @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent key) {
            if (key.key() == InputConstants.KEY_RETURN || key.key() == InputConstants.KEY_NUMPADENTER) {
                save();
                return true;
            }
            return super.keyPressed(key);
        }

        @Override public void render(GuiGraphics g, int mx, int my, float delta) {
            VillageUiTheme.drawScreenShade(g,width,height);
            de.quest.client.ui.JournalV3Visuals.insetBoard(g,x,y,246,104);
            de.quest.client.ui.JournalV3Visuals.title(g,font,title.getString(),x+30,y+7,186,"caravan");
            super.render(g,mx,my,delta);
        }
    }

    private List<WorldPoint> routePath(Payloads.TradeRouteNodeData home,
                                       Payloads.TradeRouteNodeData destination,
                                       Payloads.TradeRouteLineData route) {
        List<WorldPoint> path = new ArrayList<>(route.waypoints().size() + 2);
        var endpoints = route.surveyEndpoints();
        path.add(endpoints == null ? new WorldPoint(home.worldX(), home.worldZ(), false)
                : new WorldPoint(endpoints.home().x(), endpoints.home().z(), false));
        for (Payloads.TradeRoutePointData waypoint : route.waypoints()) {
            path.add(new WorldPoint(waypoint.worldX(), waypoint.worldZ(), waypoint.ocean()));
        }
        path.add(endpoints == null ? new WorldPoint(destination.worldX(), destination.worldZ(), false)
                : new WorldPoint(endpoints.destination().x(), endpoints.destination().z(), false));
        return path;
    }

    private WorldPoint pointAlong(List<WorldPoint> path, int progress) {
        double total = 0.0;
        for (int i = 1; i < path.size(); i++) {
            total += path.get(i - 1).distance(path.get(i));
        }
        if (total <= 0.0) {
            return path.getFirst();
        }
        double remaining = total * Math.max(0, Math.min(10_000, progress)) / 10_000.0;
        for (int i = 1; i < path.size(); i++) {
            WorldPoint from = path.get(i - 1);
            WorldPoint to = path.get(i);
            double length = from.distance(to);
            if (remaining <= length) {
                double factor = remaining / Math.max(0.001, length);
                return new WorldPoint(from.x + (to.x - from.x) * factor,
                        from.z + (to.z - from.z) * factor, from.ocean || to.ocean);
            }
            remaining -= length;
        }
        return path.getLast();
    }

    private Point pointFor(double worldX, double worldZ, Bounds bounds,
                           int left, int top, boolean clamp) {
        double nx = (worldX - bounds.minX) / Math.max(1.0, bounds.maxX - bounds.minX);
        double nz = (worldZ - bounds.minZ) / Math.max(1.0, bounds.maxZ - bounds.minZ);
        if (clamp) {
            nx = Math.max(0.02, Math.min(0.98, nx));
            nz = Math.max(0.02, Math.min(0.98, nz));
        }
        return new Point(left + VIEW_X + (int) Math.round(nx * VIEW_WIDTH),
                top + VIEW_Y + (int) Math.round(nz * VIEW_HEIGHT));
    }

    private void drawLine(GuiGraphics graphics, int x0, int y0, int x1, int y1, int color, int thickness) {
        int dx = Math.abs(x1 - x0);
        int sx = x0 < x1 ? 1 : -1;
        int dy = -Math.abs(y1 - y0);
        int sy = y0 < y1 ? 1 : -1;
        int error = dx + dy;
        int radius = Math.max(0, thickness / 2);
        while (true) {
            graphics.fill(x0 - radius, y0 - radius, x0 + radius + 1, y0 + radius + 1, color);
            if (x0 == x1 && y0 == y1) {
                break;
            }
            int twice = error * 2;
            if (twice >= dy) {
                error += dy;
                x0 += sx;
            }
            if (twice <= dx) {
                error += dx;
                y0 += sy;
            }
        }
    }

    private void drawDashedLine(GuiGraphics graphics, int x0, int y0, int x1, int y1,
                                int color, int thickness, int dashLength, int gapLength) {
        double length = Math.hypot(x1 - x0, y1 - y0);
        if (length <= 0.0) {
            return;
        }
        double cycle = Math.max(1, dashLength + gapLength);
        for (double start = 0.0; start < length; start += cycle) {
            double end = Math.min(length, start + dashLength);
            int sx = (int) Math.round(x0 + (x1 - x0) * (start / length));
            int sy = (int) Math.round(y0 + (y1 - y0) * (start / length));
            int ex = (int) Math.round(x0 + (x1 - x0) * (end / length));
            int ey = (int) Math.round(y0 + (y1 - y0) * (end / length));
            drawLine(graphics, sx, sy, ex, ey, color, thickness);
        }
    }

    private String formatEta(int totalSeconds) {
        int seconds = Math.max(0, totalSeconds);
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    private int routeColor(int status) {
        return switch (status) {
            case 3 -> FLOURISHING;
            case 2 -> SECURED;
            default -> DANGEROUS;
        };
    }

    private int routeColorByIndex(int routeIndex) {
        return ROUTE_COLORS[Math.floorMod(routeIndex, ROUTE_COLORS.length)];
    }

    private void drawWrapped(GuiGraphics graphics, String text, int x, int y,
                             int maxWidth, int color, int maxLines) {
        StringBuilder line = new StringBuilder();
        int count = 0;
        for (String word : text.split("\\s+")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.width(next) > maxWidth) {
                graphics.drawString(font, line.toString(), x, y, color, false);
                y += font.lineHeight + 2;
                count++;
                if (count >= maxLines) {
                    return;
                }
                line.setLength(0);
                line.append(word);
            } else {
                if (!line.isEmpty()) {
                    line.append(' ');
                }
                line.append(word);
            }
        }
        if (!line.isEmpty() && count < maxLines) {
            graphics.drawString(font, VillageUiTheme.ellipsize(font, line.toString(), maxWidth),
                    x, y, color, false);
        }
    }

    private String compact(String text, int renderedWidth, float scale) {
        return VillageUiTheme.ellipsize(font, text,
                Math.max(1, (int) Math.floor(renderedWidth / scale)));
    }

    private boolean within(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    private void notifyClosed() {
        if (closeNotified) {
            return;
        }
        closeNotified = true;
        sendAction(Payloads.TradeRouteActionPayload.ACTION_CLOSE, -1);
    }

    private record Bounds(int minX, int maxX, int minZ, int maxZ) {}
    private record Point(int x, int y) {}
    private record LabelBox(float left, float top, float right, float bottom) {
        private boolean overlaps(LabelBox other) {
            return left < other.right && right > other.left
                    && top < other.bottom && bottom > other.top;
        }
    }
    private record WorldPoint(double x, double z, boolean ocean) {
        private double distance(WorldPoint other) {
            double dx = other.x - x;
            double dz = other.z - z;
            return Math.sqrt(dx * dx + dz * dz);
        }
    }
}
