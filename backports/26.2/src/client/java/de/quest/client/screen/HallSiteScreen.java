package de.quest.client.screen;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.ConstructionTheme;
import de.quest.client.ui.ConstructionTheme.Control;
import de.quest.client.ui.ConstructionTheme.Icon;
import de.quest.client.ui.ConstructionTheme.State;
import de.quest.client.ui.VillageUiTheme;
import de.quest.hall.HallService;
import de.quest.network.HallPayload;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

public final class HallSiteScreen extends ConstructionScreen {
    private final Screen parent;
    private HallPayload.Site view;
    private int page,left,top,panelWidth,panelHeight,rowsTop,visible,statusLines;
    private java.util.List<net.minecraft.util.FormattedCharSequence> descriptionLines=java.util.List.of();

    public HallSiteScreen(Screen parent,HallPayload.Site view) {
        super(view.title());
        this.parent=parent;
        this.view=view;
        navigationParent(parent);
    }

    public void update(HallPayload.Site current) {
        if (!current.title().equals(view.title())) page=0;
        view=current;
        rebuildWidgets();
    }

    private boolean status(String suffix) {
        return view.status().getContents() instanceof TranslatableContents text
                && text.getKey().startsWith("quest.village-quest.hall."+suffix);
    }

    private Component description() {
        var status=view.status();
        if (confirmed() && status.getContents() instanceof TranslatableContents text && text.getArgs().length==1)
            return HallService.text("management.open_crate_next",text.getArgs()[0]);
        return status;
    }

    @Override protected void init() {
        panelWidth=panelWidth(width);
        panelHeight=panelHeight(height);
        descriptionLines=description().getString().isBlank()?java.util.List.of()
                :font.split(description(),panelWidth-(status("site_error")?48:32));
        statusLines=descriptionLines.size();
        int notice=confirmed()?17:0;
        statusLines=Math.min(statusLines,Math.max(1,(panelHeight-93-notice)/11));
        int fixed=64+notice+statusLines*11;
        visible=Math.max(1,(panelHeight-fixed)/29);
        left=(width-panelWidth)/2;
        top=(height-panelHeight)/2;
        rowsTop=top+35+notice+statusLines*11;
        page=Math.clamp(page,0,lastPage());
        for (int i=page*visible;i<Math.min(view.rows().size(),(page+1)*visible);i++) {
            var row=view.rows().get(i);
            if (!row.command().isEmpty()) button(row.button(),left+panelWidth-100,rowsTop+29*(i-page*visible)+4,
                    88,()->execute(row.command()),State.PRIMARY);
        }
        int foot=top+panelHeight-23;
        if (lastPage()>0) {
            button(Component.literal("‹"),left+12,foot,19,()->scroll(-1),State.NORMAL).active=page>0;
            button(Component.literal("›"),left+34,foot,19,()->scroll(1),State.NORMAL).active=page<lastPage();
        }
        button(Component.translatable(view.rows().isEmpty()?"gui.done":"gui.back"),left+panelWidth-100,foot,
                88,this::onClose,State.NORMAL);
        button(Component.literal("×"),left+panelWidth-29,top+9,19,this::onClose,State.NORMAL);
    }

    private boolean confirmed() { return status("site_confirmed"); }

    private Control button(Component name,int x,int y,int w,Runnable work,State state) {
        return addRenderableWidget(new Control(x,y,w,16,name,work,state));
    }

    private void execute(String command) {
        var args = command.split(" ", 2);
        var target = switch (args[0]) {
            case "select" -> de.quest.network.UiNavigationPayload.Target.HALL_PLAN;
            case "move" -> de.quest.network.UiNavigationPayload.Target.HALL_MOVE;
            case "attach" -> de.quest.network.UiNavigationPayload.Target.HALL_ATTACH;
            case "resume" -> de.quest.network.UiNavigationPayload.Target.HALL_DRAFT_RESUME;
            case "clear" -> de.quest.network.UiNavigationPayload.Target.HALL_DRAFT_CLEAR;
            case "public" -> de.quest.network.UiNavigationPayload.Target.HALL_VISITORS;
            default -> de.quest.network.UiNavigationPayload.Target.HALL_SITE_ACTION;
        };
        var context = target == de.quest.network.UiNavigationPayload.Target.HALL_SITE_ACTION
                ? command : args.length > 1 ? args[1] : "";
        if (target == de.quest.network.UiNavigationPayload.Target.HALL_VISITORS) onClose();
        else if (command.startsWith("move ") || command.startsWith("attach ") || command.equals("resume"))
            minecraft.gui.setScreen(null);
        de.quest.client.network.UiNavigation.open(target, context);
    }

    private int lastPage() { return Math.max(0,(view.rows().size()-1)/visible); }
    private void scroll(int delta) {
        int next=Math.clamp(page+delta,0,lastPage());
        if (next!=page) { page=next; rebuildWidgets(); }
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if (vertical==0 || lastPage()==0 || x<left || x>=left+panelWidth || y<rowsTop || y>=top+panelHeight-27) return false;
        scroll(vertical>0?-1:1);
        return true;
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta) {
        VillageUiTheme.drawScreenShade(g,width,height);
        ConstructionTheme.window(g,left,top,panelWidth,panelHeight);
        ConstructionTheme.header(g,font,view.title(),left+8,top+7,panelWidth-16);
        int y=top+34;
        if (confirmed()) {
            ConstructionTheme.icon(g,Icon.COMPLETE,left+14,y-3,16);
            g.drawString(font,HallService.text("management.site_ready"),left+32,y,ConstructionTheme.GREEN,false);
            y+=17;
        }
        boolean error=status("site_error");
        if (error) ConstructionTheme.icon(g,Icon.ALERT,left+14,y-3,16);
        for (var line : descriptionLines.stream().limit(statusLines).toList()) {
            g.drawString(font,line,left+(error?32:15),y,error?ConstructionTheme.ERROR:ConstructionTheme.CREAM,false);
            y+=11;
        }
        if (descriptionLines.size()>statusLines && mouseX>=left+12 && mouseX<left+panelWidth-12
                && mouseY>=top+34 && mouseY<y)
            g.setTooltipForNextFrame(font,description(),mouseX,mouseY);
        for (int i=page*visible;i<Math.min(view.rows().size(),(page+1)*visible);i++) {
            var row=view.rows().get(i);
            y=rowsTop+(i-page*visible)*29;
            ConstructionTheme.card(g,left+9,y,panelWidth-18,27,State.NORMAL,false);
            var lines=font.split(row.label(),panelWidth-(row.command().isEmpty()?33:121));
            int ty=y+(lines.size()>1?5:9);
            for (var line : lines.stream().limit(2).toList()) {
                g.drawString(font,line,left+15,ty,ConstructionTheme.CREAM,false);
                ty+=9;
            }
            if (lines.size()>2 && mouseX>=left+9 && mouseX<left+panelWidth-9 && mouseY>=y && mouseY<y+27)
                g.setTooltipForNextFrame(font,row.label(),mouseX,mouseY);
        }
        super.render(g,mouseX,mouseY,delta);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() {
        minecraft.gui.setScreen(parent);
        if (parent instanceof ConstructionProjectScreen construction) construction.returnFromDialog();
        if (parent instanceof HallProjectsScreen workshop) workshop.refresh();
    }
}
