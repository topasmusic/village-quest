package de.quest.client.screen;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.ConstructionTheme;
import de.quest.client.ui.ConstructionTheme.Control;
import de.quest.client.ui.ConstructionTheme.Icon;
import de.quest.client.ui.ConstructionTheme.State;
import de.quest.client.ui.VillageUiTheme;
import de.quest.hall.HallPlan;
import de.quest.network.HallPayload;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Read-only collection view. Unknown exhibit slots have no identifying payload. */
public final class HallCollectionScreen extends ConstructionScreen {
    private static final int INK = ConstructionTheme.CREAM, GOLD = ConstructionTheme.GOLD,
            CREAM = ConstructionTheme.CREAM, GREEN = ConstructionTheme.GREEN;
    private static final int HEADER = 41, FOOTER = 24;
    private static final List<Identifier> CRYSTALS = List.of(crystal(0),crystal(1),crystal(2),crystal(3),crystal(4));
    private HallPayload.Collection view;
    private final Screen parent;
    private int wing, selected = -1, page, detailScroll;
    private boolean help;
    private List<net.minecraft.util.FormattedCharSequence> detailLines = List.of();
    private int left, top, panelWidth, panelHeight, railWidth, railRow, detailsX, detailWidth;
    private int tile, columns, perPage, gridY, detailY, detailBottom;

    public HallCollectionScreen(Screen parent, HallPayload.Collection view) {
        super(text("collection_title"));
        this.parent = parent;
        this.view = view;
        navigationParent(parent);
    }

    public void update(HallPayload.Collection next) {
        var kind = hall().kind();
        view = next;
        wing = 0;
        for (int i=0;i<view.wings().size();i++) if (view.wings().get(i).kind() == kind) wing = i;
        if (selected >= hall().exhibits().size()) selected = -1;
        rebuildWidgets();
    }

    private int headerHeight() { return parent instanceof HallProjectsScreen ? HallProjectsScreen.BODY_TOP : HEADER; }

    private HallPayload.CollectionWing hall() { return view.wings().get(wing); }

    @Override protected void init() {
        panelWidth = panelWidth(width);
        panelHeight = panelHeight(height);
        left = (width-panelWidth)/2;
        top = (height-panelHeight)/2;
        railWidth = Math.min(panelWidth/2,Math.min(144,Math.max(122,panelWidth*38/100)));
        int rowTop = top+headerHeight();
        detailBottom = footerY()-4;
        railRow = Math.max(1,(detailBottom-rowTop)/Math.max(1,view.wings().size()));
        detailsX = left+railWidth+12;
        detailWidth = left+panelWidth-7-detailsX;
        tile = Math.clamp(detailWidth/5,18,29);
        columns = Math.max(1,(detailWidth-14)/(tile+3));
        gridY = rowTop+28;
        int neededRows = Math.max(1,(hall().exhibits().size()+columns-1)/columns);
        int rows = Math.min(neededRows,Math.clamp((detailBottom-gridY-41)/(tile+4),1,3));
        perPage = columns*rows;
        detailY = gridY+rows*(tile+4)+3;
        page = Math.clamp(page,0,lastPage());
        if (selected < page*perPage || selected >= (page+1)*perPage) selected = -1;
        detailLines = wrapDetail();
        for (int i=0; i<view.wings().size(); i++) {
            int index = i;
            var row = view.wings().get(i);
            addRenderableWidget(new Tile(left+7,rowTop+i*railRow,railWidth,railRow-1,
                    wingName(row.kind()),()->selectWing(index)));
        }
        for (int i=page*perPage; i<Math.min(hall().exhibits().size(),(page+1)*perPage); i++) {
            int index = i;
            var slot = hall().exhibits().get(i);
            if (slot.status() != HallPayload.ExhibitStatus.UNKNOWN)
                addRenderableWidget(new Tile(tileX(i),tileY(i),tile,tile,slot.item().getHoverName(),()->selectExhibit(index)));
        }
        int footerY = footerY();
        if (lastPage()>0) {
            int x = left+panelWidth-141;
            var previous = button(Component.literal("‹"),x,footerY,15,()->turnPage(-1));
            var next = button(Component.literal("›"),x+46,footerY,15,()->turnPage(1));
            previous.active = page>0;
            next.active = page<lastPage();
        }
        button(text(help ? "collection.hide_help" : "collection.show_help"),left+10,footerY,
                Math.min(104,panelWidth-(lastPage()>0?154:82)),this::toggleHelp);
        button(Component.translatable("gui.back"),left+panelWidth-71,footerY,61,this::goBack);
        button(Component.literal("×"),closeX(),top+11,16,this::onClose);
        if (parent instanceof HallProjectsScreen workshop) {
            int width = HallProjectsScreen.tabWidth(panelWidth);
            for (var tab : HallProjectsScreen.Tab.values()) addRenderableWidget(HallProjectsScreen.tabButton(
                    tab, HallProjectsScreen.Tab.COLLECTION, left + 8 + tab.ordinal() * (width + 4), top + HallProjectsScreen.TAB_TOP,
                    width, () -> workshop.selectTab(tab)));
        }
    }

    private Control button(Component title,int x,int y,int w,Runnable click) {
        return addRenderableWidget(new Control(x,y,w,15,title,click,State.NORMAL));
    }

    private int closeX() { return left+panelWidth-29; }
    private int footerY() { return top+panelHeight-FOOTER; }

    private void selectWing(int index) {
        wing=index;
        page=detailScroll=0;
        selected=-1;
        help=false;
        rebuildWidgets();
    }

    private void selectExhibit(int index) {
        selected=index;
        help=false;
        detailScroll=0;
        rebuildWidgets();
    }

    private void toggleHelp() {
        help=!help;
        detailScroll=0;
        rebuildWidgets();
    }

    private int tileX(int index) { return detailsX+7+(index%perPage%columns)*(tile+3); }
    private int tileY(int index) { return gridY+(index%perPage/columns)*(tile+4); }
    private int lastPage() { return Math.max(0,(hall().exhibits().size()-1)/Math.max(1,perPage)); }

    private void turnPage(int direction) {
        page=Math.clamp(page+direction,0,lastPage());
        selected=-1;
        detailScroll=0;
        rebuildWidgets();
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if (vertical==0 || x<detailsX || x>=detailsX+detailWidth || y>=detailBottom || y<gridY) return false;
        int step=vertical>0?-1:1;
        if (y>=detailY) detailScroll=Math.clamp(detailScroll+step,0,maxDetailScroll(detailLines));
        else if (y<detailY-3 && lastPage()>0) turnPage(step);
        else return false;
        return true;
    }

    private void renderHeader(GuiGraphics g) {
        ConstructionTheme.card(g,left+7,top+5,panelWidth-14,28,State.NORMAL,false);
        int stoneX=left+12, stoneY=top+9, stoneSize=20;
        var stone = CRYSTALS.get(Math.clamp(view.light(),0,4));
        ConstructionTheme.blueprint(g,stoneX,stoneY,stoneSize,stoneSize);
        g.blitRegion(stone,stoneX+1,stoneY+1,stoneX+stoneSize-1,stoneY+stoneSize-1,0,1,0,1);

        int textX=stoneX+stoneSize+5, textRight=closeX()-6;
        g.drawString(font,VillageUiTheme.ellipsize(font,title.getString(),textRight-textX),textX,top+10,CREAM,false);
        var count=view.displayed()+" / "+view.target()+"   "+view.percent()+"%";
        int countX=textRight-font.width(count);
        g.drawString(font,count,countX,top+20,GOLD,false);
        var progress=text("collection.progress_short").getString();
        int meterX=textX;
        if (font.width(progress)+36<=countX-textX) {
            g.drawString(font,progress,textX,top+20,CREAM,false);
            meterX+=font.width(progress)+6;
        }
        ConstructionTheme.meter(g,meterX,top+21,countX-6-meterX,6,view.percent()/100.0,ConstructionTheme.GREEN);
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta) {
        VillageUiTheme.drawScreenShade(g,width,height);
        ConstructionTheme.window(g,left,top,panelWidth,panelHeight);
        renderHeader(g);

        int rowTop=top+headerHeight();
        for (int i=0; i<view.wings().size(); i++) {
            var row=view.wings().get(i);
            int x=left+7,y=rowTop+i*railRow;
            int rowHeight=railRow-1;
            boolean hover=mouseX>=x && mouseX<x+railWidth && mouseY>=y && mouseY<y+rowHeight;
            ConstructionTheme.card(g,x,y,railWidth,rowHeight,
                    i==wing?State.SELECTED:row.open()?State.NORMAL:State.LOCKED,hover);
            int iconSize=Math.max(1,Math.min(16,rowHeight-6));
            ConstructionTheme.icon(g,icon(row.kind()),x+5,y+(rowHeight-iconSize)/2,iconSize);
            if (!row.open()) ConstructionTheme.icon(g,Icon.LOCK,x+iconSize,y+rowHeight-11,8);
            Component name=text("collection.wing."+row.kind().id());
            int labelX=x+25, labelRight=x+railWidth-6;
            float scale=.76f;
            float lineHeight=font.lineHeight*scale;
            int lineStep=(int)Math.ceil(lineHeight);
            boolean twoLines=rowHeight>=lineStep*2+6;
            if (!twoLines) scale=.9f;
            float textY=y+(rowHeight-(font.lineHeight*scale+(twoLines?lineStep:0)))/2f;
            String tally=row.displayed()+"/"+row.exhibits().size();
            float tallyX=labelRight-font.width(tally)*scale;
            int statusWidth=(int)((tallyX-labelX-4)/scale);
            int titleWidth=twoLines?(int)((labelRight-labelX)/scale):statusWidth;
            VillageUiTheme.drawStringScaled(g,font,VillageUiTheme.ellipsize(font,name.getString(),titleWidth),
                    labelX,textY,CREAM,scale);
            float tallyY=textY+(twoLines?lineStep:0);
            String status=state(row).getString();
            if (twoLines) {
                VillageUiTheme.drawStringScaled(g,font,VillageUiTheme.ellipsize(font,status,statusWidth),
                        labelX,tallyY,row.open()?0xffb4d5ae:0xffd1b69a,scale);
            }
            VillageUiTheme.drawStringScaled(g,font,tally,tallyX,tallyY,twoLines||!row.open()?CREAM:0xffb4d5ae,scale);
            if (hover && (!row.open() || !twoLines || font.width(name)>titleWidth || font.width(status)>statusWidth)) {
                var heading=wingName(row.kind()).copy().append(" · ").append(state(row));
                g.setTooltipNear(row.open()?List.of(heading):List.of(heading,row.unlock()),
                        new net.minecraft.client.gui.navigation.ScreenRectangle(x,y,railWidth,rowHeight));
            }
        }
        ConstructionTheme.card(g,detailsX,rowTop,detailWidth,detailBottom-rowTop,State.NORMAL,false);
        g.drawString(font,VillageUiTheme.ellipsize(font,wingName(hall().kind()).getString(),detailWidth-15),
                detailsX+7,rowTop+5,INK,false);
        int statusWidth = detailWidth-14;
        g.drawString(font,VillageUiTheme.ellipsize(font,state(hall()).getString(),statusWidth),
                detailsX+7,rowTop+18,hall().open()?GREEN:INK,false);
        if (lastPage()>0) {
            int previousX=left+panelWidth-141, footerY=footerY();
            g.drawCenteredString(font,(page+1)+"/"+(lastPage()+1),previousX+31,footerY+4,CREAM);
            if (mouseY>=footerY && mouseY<footerY+15) {
                if (mouseX>=previousX && mouseX<previousX+15) g.setTooltipForNextFrame(font,text("collection.previous_page"),mouseX,mouseY);
                if (mouseX>=previousX+46 && mouseX<previousX+61) g.setTooltipForNextFrame(font,text("collection.next_page"),mouseX,mouseY);
            }
        }
        for (int i=page*perPage; i<Math.min(hall().exhibits().size(),(page+1)*perPage); i++) {
            var slot=hall().exhibits().get(i);
            int x=tileX(i),y=tileY(i);
            var slotState=i==selected?State.SELECTED:switch(slot.status()) {
                case UNKNOWN, LOCKED -> State.LOCKED;
                case DISPLAYED -> State.PRIMARY;
                default -> State.NORMAL;
            };
            ConstructionTheme.card(g,x,y,tile,tile,slotState,false);
            if (slot.status()==HallPayload.ExhibitStatus.UNKNOWN)
                g.drawCenteredString(font,"?",x+tile/2,y+(tile-8)/2,ConstructionTheme.MUTED);
            else {
                g.renderFakeItem(slot.item(),x+(tile-16)/2,y+(tile-16)/2);
                if (slot.status()==HallPayload.ExhibitStatus.LOCKED) {
                    g.fill(x+1,y+1,x+tile-1,y+tile-1,0x99544337);
                    ConstructionTheme.icon(g,Icon.LOCK,x+tile-10,y+tile-10,10);
                }
                if (slot.status()==HallPayload.ExhibitStatus.DISPLAYED)
                    ConstructionTheme.icon(g,Icon.COMPLETE,x+tile-10,y+tile-10,10);
                if (i!=selected && mouseX>=x && mouseX<x+tile && mouseY>=y && mouseY<y+tile)
                    g.setTooltipNear(List.of(slot.item().getHoverName()),
                            new net.minecraft.client.gui.navigation.ScreenRectangle(x,y,tile,tile));
            }
        }
        if (detailY<detailBottom) {
            g.fill(detailsX+6,detailY,detailsX+detailWidth-6,detailY+1,0xffae8757);
            boolean art=hasExhibitDetail();
            int advance=art?33:0;
            if (art) {
                int itemX=detailsX+7,itemY=detailY+5;
                ConstructionTheme.blueprint(g,itemX,itemY,29,28);
                var pose=g.pose();
                pose.pushMatrix();
                pose.translate(itemX+2,itemY+1);
                pose.scale(1.6f,1.6f);
                g.renderFakeItem(hall().exhibits().get(selected).item(),0,0);
                pose.popMatrix();
            }
            var lines=detailLines;
            int max=maxDetailScroll(lines);
            int offset=Math.min(detailScroll,max);
            g.enableScissor(detailsX+4,detailY+3,detailsX+detailWidth-4,detailBottom-3);
            try {
                for (int i=offset;i<lines.size() && detailY+14+10*(i-offset)<=detailBottom-3;i++)
                    g.drawString(font,lines.get(i),detailsX+8+advance,detailY+5+10*(i-offset),INK,false);
            } finally { g.disableScissor(); }
            if (max>0) g.drawString(font,offset<max?"↓":"↑",detailsX+detailWidth-11,detailBottom-11,INK,false);
        }
        super.render(g,mouseX,mouseY,delta);
    }

    private boolean hasExhibitDetail() {
        return !help && selected>=0 && detailBottom-detailY>=36
                && !hall().exhibits().get(selected).item().isEmpty();
    }

    private List<net.minecraft.util.FormattedCharSequence> wrapDetail() {
        Component body;
        if (help) body=text("collection_help").append(" ").append(text("collection_version"));
        else if (!hall().open()) body=selected<0 ? hall().unlock()
                : hall().exhibits().get(selected).item().getHoverName().copy().append("\n").append(hall().unlock());
        else if (selected<0) body=text("collection.choose_exhibit");
        else {
            var slot=hall().exhibits().get(selected);
            body=slot.item().getHoverName().copy().append(" · ")
                    .append(text(slot.status()==HallPayload.ExhibitStatus.DISPLAYED?"collection.displayed":"collection.earned"))
                    .append("\n").append(slot.description());
            if (!slot.displayHint().getString().isEmpty()) body=body.copy().append("\n").append(slot.displayHint());
        }
        return font.split(body,Math.max(30,detailWidth-(hasExhibitDetail()?54:21)));
    }

    private int maxDetailScroll(List<?> lines) { return Math.max(0,lines.size()-Math.max(1,(detailBottom-detailY-7)/10)); }
    private static Component state(HallPayload.CollectionWing row) {
        if (!row.open()) return text("collection.locked");
        if (row.displayed()==row.exhibits().size()) return text("collection.displayed");
        if (row.displayed()>0 || row.exhibits().stream().anyMatch(slot -> slot.status()==HallPayload.ExhibitStatus.EARNED))
            return text("collection.earned");
        return text("projects.available");
    }

    private static Component wingName(HallPlan.Kind kind) { return text("wing."+kind.id()); }
    private static Identifier crystal(int rank) {
        return Identifier.fromNamespaceAndPath("village-quest","textures/gui/hall/legacy_crystal_"+rank+".png");
    }
    private static net.minecraft.network.chat.MutableComponent text(String key,Object... args) {
        return Component.translatable("quest.village-quest.hall."+key,args);
    }

    private static Icon icon(HallPlan.Kind kind) {
        return switch (kind) {
            case GREAT_HALL, KINGS -> Icon.BUILDING;
            case RELICS -> Icon.COLLECTION;
            case MASTERS -> Icon.HAMMERS;
            case STORIES -> Icon.PLAN;
            case GUILD -> Icon.INTERIOR;
        };
    }

    private void goBack() {
        if (parent instanceof HallProjectsScreen) onClose();
        else de.quest.client.network.UiNavigation.open(de.quest.network.UiNavigationPayload.Target.WORKSHOP);
    }

    public Screen returnScreen() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }

    private static final class Tile extends Button {
        Tile(int x,int y,int w,int h,Component label,Runnable action) {
            super(x,y,w,h,label,ignored->action.run(),DEFAULT_NARRATION);
        }
        @Override protected void extractContents(GuiGraphicsExtractor g,int x,int y,float delta) {
            if (!isFocused()) return;
            int l=getX(),t=getY(),r=l+getWidth(),b=t+getHeight();
            g.fill(l,t,r,t+1,CREAM);
            g.fill(l,b-1,r,b,CREAM);
            g.fill(l,t,l+1,b,CREAM);
            g.fill(r-1,t,r,b,CREAM);
        }
    }
}
