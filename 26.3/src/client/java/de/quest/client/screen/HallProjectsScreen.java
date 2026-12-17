package de.quest.client.screen;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.network.UiNavigation;
import de.quest.client.ui.ConstructionPreview;
import de.quest.client.ui.ConstructionTheme;
import de.quest.client.ui.ConstructionTheme.Control;
import de.quest.client.ui.ConstructionTheme.Icon;
import de.quest.client.ui.ConstructionTheme.State;
import de.quest.client.ui.VillageUiTheme;
import de.quest.hall.HallPlan;
import de.quest.hall.HallService;
import de.quest.network.HallPayload;
import de.quest.network.UiNavigationPayload.Target;
import java.util.EnumMap;
import java.util.List;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class HallProjectsScreen extends ConstructionScreen {
    static final int TAB_TOP = 35;
    static final int BODY_TOP = 54;
    enum Tab {
        OVERVIEW(Icon.HAMMERS), BLUEPRINTS(Icon.PLAN), BUILDINGS(Icon.BUILDING), COLLECTION(Icon.COLLECTION);

        private final Icon icon;
        Tab(Icon icon) { this.icon = icon; }
        Component label() { return HallProjectsScreen.label("workshop." + name().toLowerCase(java.util.Locale.ROOT)); }
    }

    private HallPayload.Projects view;
    private final Screen parent;
    private final EnumMap<HallPlan.Kind,ConstructionPreview> previews=new EnumMap<>(HallPlan.Kind.class);
    private final EnumMap<Tab,HallPlan.Kind> selection = new EnumMap<>(Tab.class);
    private final EnumMap<Tab,Integer> scroll = new EnumMap<>(Tab.class);
    private List<HallPayload.ProjectCard> cards = List.of();
    private List<HallPlan> plans = List.of();
    private Component detailText = Component.empty();
    private List<String> detailLines = List.of();
    private boolean availableBlueprints;
    private boolean revealModels;
    private Tab tab = Tab.OVERVIEW;
    private HallCollectionScreen collection;
    private int chosen;
    private int x,y,w,h,modelW,detailsX,detailsW;
    private int contentY,contentH,columns,tileW,tileH,infoY,detailScroll;
    private static final int GAP=4;

    public HallProjectsScreen(Screen parent, HallPayload.Projects view) {
        super(label("workshop.title"));
        this.parent=parent;
        this.view=view;
        navigationParent(parent);
    }

    public void update(HallPayload.Projects next) {
        if (view.equals(next)) return;
        var previous=selected();
        for (var card : view.cards()) {
            if (next.cards().stream().anyMatch(row->row.kind()==card.kind() && row.version().equals(card.version()))) continue;
            var old=previews.remove(card.kind());
            if (old!=null) old.close();
        }
        if (previous != null) selection.put(tab, previous.kind());
        view=next;
        if (minecraft != null && minecraft.gui.screen() == this) rebuildWidgets();
    }

    private HallPayload.ProjectCard selected() {
        return cards.isEmpty()?null:cards.get(chosen);
    }

    void select(int index) {
        if (index<0 || index>=cards.size() || index==chosen) return;
        UiNavigation.left(this);
        chosen=index;
        selection.put(tab, cards.get(index).kind());
        detailScroll=0;
        rebuildWidgets();
    }

    public void focus(String context) {
        if (context.equals("collection")) {
            tab = Tab.OVERVIEW;
            openCollectionOnInit = true;
            return;
        }
        for (var card : view.cards()) {
            if (!card.kind().id().equals(context)) continue;
            tab = hasSite(card) ? Tab.BUILDINGS : Tab.BLUEPRINTS;
            selection.put(tab, card.kind());
            return;
        }
    }

    private boolean openCollectionOnInit;

    @Override public void tick() {
        super.tick();
        if (openCollectionOnInit) {
            openCollectionOnInit = false;
            selectTab(Tab.COLLECTION);
        }
    }

    void selectTab(Tab next) {
        if (next == Tab.COLLECTION) {
            if (collection == null) UiNavigation.open(Target.HALL_COLLECTION);
            else {
                if (minecraft.gui.screen() != collection) minecraft.gui.setScreen(collection);
                UiNavigation.open(Target.HALL_COLLECTION);
            }
            return;
        }
        UiNavigation.left(this);
        scroll.put(tab, detailScroll);
        if (tab != next) revealModels = false;
        tab = next;
        detailScroll = scroll.getOrDefault(next, 0);
        if (minecraft.gui.screen() == this) rebuildWidgets();
        else minecraft.gui.setScreen(this);
    }

    public void collection(HallCollectionScreen screen) { collection = screen; }

    void refresh() { UiNavigation.open(Target.WORKSHOP); }

    void selectTourTab(Tab tab) { this.tab = tab; }

    boolean hasExpansion() {
        return view.cards().stream().anyMatch(card -> card.kind() != HallPlan.Kind.GREAT_HALL
                && card.state() == HallPayload.ProjectState.AVAILABLE);
    }

    void openExpansionPlans() {
        view.cards().stream().filter(card -> card.kind() != HallPlan.Kind.GREAT_HALL
                && card.state() == HallPayload.ProjectState.AVAILABLE).findFirst().ifPresent(card -> {
            selection.put(Tab.BLUEPRINTS, card.kind());
            selectTab(Tab.BLUEPRINTS);
        });
    }

    private void browseBlueprints() {
        view.cards().stream().filter(card -> card.state() == HallPayload.ProjectState.AVAILABLE).findFirst()
                .ifPresent(card -> selection.put(Tab.BLUEPRINTS, card.kind()));
        scroll.put(Tab.BLUEPRINTS, 0);
        selectTab(Tab.BLUEPRINTS);
    }

    private static boolean hasSite(HallPayload.ProjectCard card) {
        return card.site().isPresent() || card.state() == HallPayload.ProjectState.BUILDING
                || card.state() == HallPayload.ProjectState.COMPLETE;
    }

    static Control tabButton(Tab tab, Tab active, int x, int y, int width, Runnable click) {
        return new Control(x,y,width,15,tab.label(),tab.icon,click,tab == active ? State.SELECTED : State.NORMAL);
    }

    static int tabWidth(int panelWidth) { return (panelWidth - 28) / Tab.values().length; }

    @Override protected void init() {
        w=panelWidth(width);
        h=panelHeight(height);
        x=(width-w)/2;
        y=(height-h)/2;
        contentY=y+BODY_TOP;
        contentH=h-BODY_TOP-29;
        modelW=(w-27)*43/100;
        detailsX=x+15+modelW;
        detailsW=x+w-9-detailsX;
        columns=detailsW>=151?3:2;
        cards = view.cards().stream().filter(card -> switch (tab) {
            case OVERVIEW -> card.state() == HallPayload.ProjectState.BUILDING;
            case BUILDINGS -> hasSite(card);
            default -> true;
        }).toList();
        availableBlueprints = view.cards().stream().anyMatch(row -> row.state() == HallPayload.ProjectState.AVAILABLE);
        plans = cards.stream().map(card -> HallPlan.forVersion(card.kind(), card.version())).toList();
        chosen = 0;
        for (int i=0;i<cards.size();i++) if (cards.get(i).kind() == selection.get(tab)) chosen = i;
        if (!cards.isEmpty()) selection.put(tab, cards.get(chosen).kind());
        preloadModels();
        int tileRows=Math.max(1,(cards.size()+columns-1)/columns);
        tileW=(detailsW-(columns-1)*GAP)/columns;
        tileH=Math.clamp((contentH-58)/tileRows-GAP,23,39);
        infoY=contentY+tileRows*(tileH+GAP)+1;
        int tabWidth = tabWidth(w);
        for (var item : Tab.values()) addRenderableWidget(tabButton(item, tab,
                x + 8 + item.ordinal() * (tabWidth + 4), y + TAB_TOP, tabWidth, () -> selectTab(item)));
        for (int i=0;i<cards.size();i++) {
            int index=i;
            var card=cards.get(i);
            var tile=addRenderableWidget(new PlanTile(tileX(i),tileY(i),tileW,tileH,
                    HallService.name(card.kind()),()->select(index)));
            tile.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                    HallService.name(card.kind()).copy().append(" · ").append(status(card))));
        }
        var card=selected();
        if (card != null) {
            var info = card.condition().copy();
            card.funding().ifPresent(funding -> info.append("\n")
                    .append(label("section."+funding.phase())).append(" · ")
                    .append(HallService.text("workshop.funding",funding.supplied(),funding.required())));
            card.site().ifPresent(pos -> info.append("\n").append(HallService.text("workshop.location",pos.toShortString())));
            detailText = info;
            detailLines = cardLines(info);
        }
        if (card!=null && !card.actions().isEmpty()) {
            var action=card.actions().getFirst();
            boolean existing=hasSite(card);
            button(existing?label("management.open"):action.button(),detailsX+7,detailActionY(),detailsW-14,16,
                    () -> {
                        if (existing) minecraft.gui.setScreen(new HallManagementScreen(this,card));
                        else {
                            if (card.kind() == HallPlan.Kind.GREAT_HALL) minecraft.gui.setScreen(null);
                            UiNavigation.open(Target.HALL_PLAN, card.kind().id());
                        }
                    },State.PRIMARY);
        } else if (card == null && tab == Tab.OVERVIEW) {
            button(label("workshop.browse_blueprints"),detailsX,contentY+contentH-26,detailsW-11,19,
                    this::browseBlueprints,State.PRIMARY);
        }
        var visitor=view.extras().stream().filter(action->action.command().equals("public")).findFirst();
        var site=view.extras().stream().filter(action->!action.command().equals("public") && !action.command().equals("collection")).toList();
        int slot=(w-26)/2, foot=y+h-26;
        visitor.ifPresent(action -> button(label("public_hall"),x+10,foot,slot,17,()->openActions(
                label("projects.visitor_confirm"),action.label(),List.of(action)),State.NORMAL));
        if (!site.isEmpty()) button(label("projects.site_actions"),x+14+slot,foot,slot,17,
                ()->openActions(label("projects.site_actions"),Component.empty(),site),State.NORMAL);
        button(Component.literal("↻"),x+w-52,y+9,19,15,this::refresh,State.NORMAL)
                .setTooltip(net.minecraft.client.gui.components.Tooltip.create(label("projects.refresh")));
        button(Component.literal("×"),x+w-29,y+9,19,15,this::onClose,State.NORMAL);
    }

    private void openActions(Component title, Component body, List<HallPayload.Row> actions) {
        minecraft.gui.setScreen(new HallSiteScreen(this,new HallPayload.Site(title,body,actions)));
    }

    private Control button(Component name,int x,int y,int w,int h,Runnable click,State state) {
        return addRenderableWidget(new Control(x,y,w,h,name,click,state));
    }

    static Component status(HallPayload.ProjectCard card) {
        var name=card.state().name().toLowerCase(java.util.Locale.ROOT);
        return label("projects."+name);
    }

    static int workPercent(HallPayload.ProjectCard card,HallPlan plan) {
        return card.state()==HallPayload.ProjectState.COMPLETE?100:
                Math.clamp(100*card.built()/Math.max(1,plan.work().size()),0,99);
    }

    List<String> cardLines(Component body) {
        return body.getString().lines().flatMap(line ->
                VillageUiTheme.wrapScaledLines(font,line,detailsW-14,.9f).stream()).toList();
    }

    private int tileX(int index) { return detailsX+index%columns*(tileW+GAP); }
    private int tileY(int index) { return contentY+index/columns*(tileH+GAP); }
    private int detailActionY() { return contentY+contentH-22; }

    private static int previewProgress(HallPayload.ProjectCard card, HallPlan plan) {
        return card.state() == HallPayload.ProjectState.BUILDING ? card.built() : plan.work().size();
    }

    private void preloadModels() {
        if (view.cards().isEmpty()) return;
        var lead = selected();
        if (lead == null) {
            lead = view.cards().stream().filter(card -> card.kind() == selection.get(Tab.BLUEPRINTS))
                    .findFirst().orElse(view.cards().getFirst());
        }
        preloadModel(lead, false);
        for (var card : view.cards()) {
            if (card != lead) preloadModel(card, true);
        }
    }

    private void preloadModel(HallPayload.ProjectCard card, boolean thumbnail) {
        var plan = HallPlan.forVersion(card.kind(), card.version());
        if (plan == null) return;
        var preview = previews.computeIfAbsent(card.kind(), kind -> new ConstructionPreview(plan));
        preview.preload(previewProgress(card, plan), thumbnail);
    }

    private void prepareModels() {
        boolean settled = true;
        for (int i = 0; i < cards.size(); i++) {
            var card = cards.get(i);
            var preview = previews.get(card.kind());
            if (preview != null && !preview.prepare(previewProgress(card, plans.get(i)), i != chosen)) {
                settled = false;
            }
        }
        // On a cold tab switch, reveal the elevations in one frame as their first rasters finish.
        revealModels |= settled;
    }

    private void model(GuiGraphics g,int index,int x,int y,int w,int h) {
        if (w<=0 || h<=0) return;
        var preview = previews.get(cards.get(index).kind());
        if (revealModels && preview != null && preview.drawReady(g,x,y,w,h)) return;
        int size=Math.min(Math.min(w,h),24);
        ConstructionTheme.icon(g,Icon.PLAN,x+(w-size)/2,y+(h-size)/2,size);
    }

    private void tile(GuiGraphics g,int i,int mx,int my) {
        var card=cards.get(i);
        int px=tileX(i),py=tileY(i);
        boolean locked=card.state()==HallPayload.ProjectState.LOCKED;
        boolean hot=mx>=px && mx<px+tileW && my>=py && my<py+tileH;
        ConstructionTheme.card(g,px,py,tileW,tileH,i==chosen?State.SELECTED:locked?State.LOCKED:State.NORMAL,hot);
        int labelY=py+tileH-12;
        int imageY=py+3, imageHeight=labelY-imageY-1;
        ConstructionTheme.blueprint(g,px+5,imageY,tileW-10,imageHeight);
        model(g,i,px+8,imageY,tileW-16,imageHeight);
        if (locked) g.fill(px+5,imageY,px+tileW-5,imageY+imageHeight,0x770b141c);
        var icon=switch(card.state()) {
            case LOCKED -> Icon.LOCK;
            case COMPLETE -> Icon.COMPLETE;
            case BUILDING -> Icon.HAMMERS;
            case AVAILABLE -> Icon.PLAN;
        };
        int markSize=Math.min(locked?19:11,imageHeight);
        int markX=locked?px+(tileW-markSize)/2:px+tileW-markSize-7;
        int markY=locked?imageY+(imageHeight-markSize)/2:imageY;
        ConstructionTheme.icon(g,icon,markX,markY,markSize);
        fit(g,label("collection.wing."+card.kind().id()).getString(),px+7,labelY,tileW-14,
                locked?ConstructionTheme.MUTED:ConstructionTheme.CREAM);
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta) {
        VillageUiTheme.drawScreenShade(g,width,height);
        ConstructionTheme.window(g,x,y,w,h);
        ConstructionTheme.header(g,font,title,Icon.PLAN,x+8,y+7,w-16);
        var card=selected();
        if (card!=null) {
            prepareModels();
            int previewX=x+9;
            ConstructionTheme.blueprint(g,previewX,contentY,modelW,contentH);
            var plan=plans.get(chosen);
            model(g,chosen,previewX+8,contentY+5,modelW-16,contentH-48);
            for (int i=0;i<cards.size();i++) tile(g,i,mouseX,mouseY);
            int captionY=contentY+contentH-42;
            ConstructionTheme.card(g,previewX+4,captionY,modelW-8,38,State.NORMAL,false);
            fit(g,HallService.name(card.kind()).getString(),previewX+10,captionY+7,modelW-20,ConstructionTheme.CREAM);
            int color=switch (card.state()) {
                case COMPLETE, AVAILABLE -> ConstructionTheme.GREEN;
                case BUILDING -> ConstructionTheme.GOLD;
                case LOCKED -> ConstructionTheme.MUTED;
            };
            var glyph=card.state()==HallPayload.ProjectState.LOCKED?Icon.LOCK:
                    card.state()==HallPayload.ProjectState.BUILDING?Icon.HAMMERS:Icon.COMPLETE;
            ConstructionTheme.icon(g,glyph,previewX+9,captionY+19,13);
            fit(g,status(card).getString(),previewX+23,captionY+21,modelW-30,color);
            if (plan!=null && card.state()==HallPayload.ProjectState.BUILDING)
                ConstructionTheme.meter(g,previewX+10,captionY+31,modelW-20,5,workPercent(card,plan)/100.0,ConstructionTheme.GREEN);
            int paneHeight=contentY+contentH-infoY;
            ConstructionTheme.card(g,detailsX,infoY,detailsW,paneHeight,State.NORMAL,false);
            var heading=card.state()==HallPayload.ProjectState.LOCKED || card.state()==HallPayload.ProjectState.AVAILABLE
                    ? label("management.requirements") : label("management.status");
            fit(g,heading.getString(),detailsX+7,infoY+6,detailsW-14,ConstructionTheme.GOLD);
            var lines=detailLines;
            int textTop=infoY+15;
            int textBottom=card.actions().isEmpty()?contentY+contentH-6:detailActionY()-1;
            int limit=Math.max(0,(textBottom-textTop+1)/9);
            detailScroll=Math.clamp(detailScroll,0,Math.max(0,lines.size()-limit));
            for (int row=detailScroll;row<Math.min(lines.size(),detailScroll+limit);row++) {
                var line=lines.get(row);
                VillageUiTheme.drawStringScaled(g,font,line,detailsX+7,textTop+(row-detailScroll)*9,
                        line.startsWith("✓")?ConstructionTheme.GREEN:ConstructionTheme.CREAM,.9f);
            }
            if (lines.size()>limit && mouseX>=detailsX && mouseX<detailsX+detailsW && mouseY>=infoY && mouseY<textBottom)
                g.setTooltipForNextFrame(font,detailText,mouseX,mouseY);
        } else {
            boolean overview = tab == Tab.OVERVIEW;
            ConstructionTheme.blueprint(g,x+9,contentY,modelW,contentH);
            int iconSize = Math.min(58, contentH-12);
            ConstructionTheme.icon(g,overview?Icon.PLAN:Icon.BUILDING,
                    x+9+(modelW-iconSize)/2,contentY+(contentH-iconSize)/2,iconSize);
            ConstructionTheme.card(g,detailsX-6,contentY,detailsW+6,contentH,State.NORMAL,false);
            if (overview) {
                fit(g,label("workshop.no_progress_title").getString(),detailsX+4,contentY+9,detailsW-15,ConstructionTheme.GOLD);
            }
            String key = !overview ? "workshop.no_buildings"
                    : availableBlueprints
                    ? "workshop.no_progress" : "workshop.no_available_blueprints";
            VillageUiTheme.drawWrappedScaled(g,font,label(key).getString(),detailsX+4,contentY+(overview?24:11),
                    detailsW-15,ConstructionTheme.CREAM,.9f,4);
        }
        super.render(g,mouseX,mouseY,delta);
    }

    @Override public boolean mouseScrolled(double mx,double my,double horizontal,double vertical) {
        if (vertical==0 || mx<detailsX || mx>=detailsX+detailsW || my<infoY || my>=contentY+contentH) return false;
        detailScroll-=(int)Math.signum(vertical);
        return true;
    }

    private void fit(GuiGraphics g,String value,int x,int y,int w,int color) {
        VillageUiTheme.drawStringScaled(g,font,VillageUiTheme.ellipsize(font,value,(int)(w/.88f)),x,y,color,.88f);
    }

    static Component label(String key) { return HallService.text(key); }
    public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public void removed() {
        previews.values().forEach(ConstructionPreview::close);
        previews.clear();
        revealModels = false;
        super.removed();
    }

    private static final class PlanTile extends Button {
        PlanTile(int x,int y,int w,int h,Component name,Runnable action) {
            super(x,y,w,h,name,ignored->action.run(),DEFAULT_NARRATION);
        }

        @Override protected void extractContents(GuiGraphicsExtractor g,int mx,int my,float delta) {
            if (!isFocused()) return;
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            int color=ConstructionTheme.GOLD;
            g.fill(x+2,y+2,x+w-2,y+3,color);
            g.fill(x+2,y+h-3,x+w-2,y+h-2,color);
        }
    }
}
