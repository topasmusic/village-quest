package de.quest.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.ConstructionTheme;
import de.quest.client.ui.ConstructionTheme.Control;
import de.quest.client.ui.ConstructionTheme.Icon;
import de.quest.client.ui.ConstructionTheme.State;
import de.quest.client.ui.VillageUiTheme;
import de.quest.hall.HallPlan;
import de.quest.hall.HallService;
import de.quest.network.HallPayload;
import de.quest.network.HallPayload.ExpansionState;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public final class HallExpansionScreen extends ConstructionScreen {
    private final Screen parent;
    private HallPayload.Planner view;
    private String selected="";
    private int x,y,w,h,mapBottom,mapWidth,minX,minZ,maxX,maxZ;
    private double scale,left,top;
    private final Map<String,int[]> markers=new LinkedHashMap<>();
    private boolean waiting;
    private boolean confirming;
    private int request;
    private HallPlan.Kind requestedWing;

    public HallExpansionScreen(Screen parent,HallPayload.Planner view) {
        super(text("title"));
        this.parent=parent;
        navigationParent(parent);
        this.view=view;
        requestedWing=view.wing();
        request=view.request();
    }

    public java.util.UUID token() { return view.token(); }
    public Screen parent() { return parent; }
    public void update(HallPayload.Planner next) {
        if (next.request()!=request || next.wing()!=requestedWing) return;
        view=next;
        waiting=false;
        confirming=false;
        rebuildWidgets();
    }

    private HallPayload.Socket selectedSocket() {
        return view.sockets().stream().filter(s->s.id().equals(selected)).findFirst().orElse(null);
    }

    @Override protected void init() {
        w=panelWidth(width);
        h=panelHeight(height);
        x=(width-w)/2; y=(height-h)/2;
        mapBottom=y+h-117;
        mapWidth=w-(w>=300?102:16);
        var all=new java.util.ArrayList<>(view.sites());
        view.sockets().forEach(s->all.add(s.shape()));
        minX=all.stream().mapToInt(s->s.min().getX()).min().orElse(0)-2;
        minZ=all.stream().mapToInt(s->s.min().getZ()).min().orElse(0)-2;
        maxX=all.stream().mapToInt(s->s.max().getX()).max().orElse(0)+2;
        maxZ=all.stream().mapToInt(s->s.max().getZ()).max().orElse(0)+2;
        scale=Math.min((mapWidth-10)/(double)(maxX-minX),Math.max(10,mapBottom-y-31)/(double)(maxZ-minZ));
        left=x+8+(mapWidth-(maxX-minX)*scale)/2;
        top=y+25+(mapBottom-y-28-(maxZ-minZ)*scale)/2;
        markers.clear();
        int column=(w-20)/2;
        var modules=java.util.Arrays.stream(HallPlan.Kind.values()).filter(kind->kind!=HallPlan.Kind.GREAT_HALL).toList();
        for (int i=0;i<modules.size();i++) {
            var kind=modules.get(i);
            boolean unlocked=view.choices().contains(kind);
            var label=Component.literal(unlocked?"":"▣ ").append(HallService.name(kind));
            button(label,x+7,mapBottom+15+i*11,column,()->send(kind,"",false),
                    kind==requestedWing?State.SELECTED:State.NORMAL).active=unlocked && !confirming;
        }
        for (int i=0;i<view.sockets().size();i++) {
            var socket=view.sockets().get(i);
            var at=socket.shape().entrance();
            markers.put(socket.id(),new int[]{px(at.getX()),pz(at.getZ())});
            boolean picked=socket.id().equals(selected);
            button(Component.literal((picked?"◆ ":symbol(socket.shape().state())+" ")).append(socketName(socket.id())),
                    x+13+column,mapBottom+15+i*11,column,()->select(socket.id()),
                    picked?State.SELECTED:socket.shape().state()==ExpansionState.FREE?State.NORMAL:State.OCCUPIED).active=!confirming;
        }
        var socket=selectedSocket();
        button(text("confirm"),x+7,y+h-19,column,()->send(view.wing(),selected,true),State.PRIMARY).active=!waiting
                && socket!=null && socket.shape().state()==ExpansionState.FREE;
        button(Component.translatable("gui.back"),x+13+column,y+h-19,column,this::onClose,State.NORMAL);
    }

    private int px(int v) { return (int)Math.round(left+(v-minX)*scale); }
    private int pz(int v) { return (int)Math.round(top+(v-minZ)*scale); }
    private Control button(Component title,int left,int top,int width,Runnable action,State state) {
        return addRenderableWidget(new Control(left,top,width,10,title,action,state));
    }

    private void select(String id) {
        selected=id;
        rebuildWidgets();
    }

    private void send(HallPlan.Kind kind,String socket,boolean confirm) {
        if (confirming) return;
        var target = confirm ? de.quest.network.UiNavigationPayload.Target.HALL_EXPANSION_CONFIRM
                : de.quest.network.UiNavigationPayload.Target.HALL_EXPANSION;
        if (!de.quest.client.network.UiNavigation.open(target, request+1,
                view.token() + " " + kind.id() + " " + socket)) return;
        waiting=true;
        confirming=confirm;
        requestedWing=kind;
        request++;
        rebuildWidgets();
    }

    @Override protected boolean handleMouseClicked(MouseButtonEvent click,boolean doubled) {
        if (click.button()==InputConstants.MOUSE_BUTTON_LEFT && !confirming) {
            String nearest=null;
            double distance=Double.POSITIVE_INFINITY;
            for (var row:markers.entrySet()) {
                var m=row.getValue();
                double dx=click.x()-m[0], dy=click.y()-m[1];
                double squared=dx*dx+dy*dy;
                if (Math.abs(dx)<=6 && Math.abs(dy)<=6 && squared<distance) {
                    nearest=row.getKey();
                    distance=squared;
                }
            }
            if (nearest!=null) {
                select(nearest);
                return true;
            }
        }
        return super.handleMouseClicked(click,doubled);
    }

    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        VillageUiTheme.drawScreenShade(g,width,height);
        ConstructionTheme.window(g,x,y,w,h);
        ConstructionTheme.header(g,font,title,Icon.PLAN,x+8,y+5,w-16);
        ConstructionTheme.blueprint(g,x+8,y+27,mapWidth,mapBottom-y-27);
        var port=selectedSocket();
        for (var socket:view.sockets()) {
            var state=socket.shape().state();
            if (state!=ExpansionState.BUILT && state!=ExpansionState.RESERVED)
                drawSite(g,socket.shape(),socket.id().equals(selected)?2:1);
        }
        for (var site:view.sites()) drawSite(g,site,0);
        if (w>=300) drawLegend(g,mx,my);
        for (var socket : view.sockets()) {
            var m=markers.get(socket.id());
            boolean selected=socket.id().equals(this.selected);
            g.fill(m[0]-5,m[1]-5,m[0]+6,m[1]+6,selected?0xffe4dbac:0xff29485d);
            g.drawCenteredString(font,symbol(socket.shape().state()),m[0],m[1]-4,
                    selected?0xff2d322a:markerColor(socket.shape().state()));
            if (Math.abs(mx-m[0])<=6 && Math.abs(my-m[1])<=6)
                g.setTooltipForNextFrame(font,java.util.List.of(HallService.text("join."+socket.id()),socket.reason()),mx,my);
        }
        int column=(w-20)/2;
        g.drawString(font,HallService.name(requestedWing),x+8,mapBottom+4,0xffffdc95,false);
        g.drawString(font,text("connections"),x+14+column,mapBottom+4,0xffffdc95,false);
        var status=waiting ? text("checking") : port==null?text("pick"):port.reason();
        var lines=font.split(status,w-18);
        for (int i=0;i<Math.min(2,lines.size());i++)
            g.drawString(font,lines.get(i),x+8,y+h-43+i*9,
                    port==null?0xffffecce:markerColor(port.shape().state()),false);
        if (port!=null && my>=y+h-46 && my<y+h-19)
            g.setTooltipForNextFrame(font,port.reason(),mx,my);
        super.render(g,mx,my,delta);
    }

    private void drawLegend(GuiGraphics g,int mx,int my) {
        int lx=x+mapWidth+12, ly=y+27, lw=w-mapWidth-20;
        ConstructionTheme.card(g,lx,ly,lw,mapBottom-ly,State.NORMAL,false);
        var icons=List.of(Icon.COMPLETE,Icon.LOCK,Icon.ALERT,Icon.PLAN);
        var entries=List.of("suitable","occupied","blocked","unchecked");
        int step=Math.clamp((mapBottom-ly-5)/entries.size(),8,15);
        for (int i=0;i<entries.size();i++) {
            int lineY=ly+5+i*step;
            ConstructionTheme.icon(g,icons.get(i),lx+5,lineY-1,Math.min(13,step));
            String wording=text("legend."+entries.get(i)).getString();
            VillageUiTheme.drawStringScaled(g,font,VillageUiTheme.ellipsize(font,wording,(int)((lw-22)/.86f)),
                    lx+19,lineY,ConstructionTheme.CREAM,.86f);
            if (mx>=lx && mx<lx+lw && my>=lineY-1 && my<lineY+step-1)
                g.setTooltipForNextFrame(font,Component.literal(wording),mx,my);
        }
    }

    private void drawSite(GuiGraphics g,HallPayload.SiteShape shape,int emphasis) {
        int l=px(shape.min().getX()),r=px(shape.max().getX()+1),t=pz(shape.min().getZ()),b=pz(shape.max().getZ()+1);
        if (r-l<3 || b-t<3) return;
        int tone=emphasis!=0?markerColor(shape.state()):shape.state()==ExpansionState.RESERVED?0xffd5ab73:0xff97c6d9;
        int edge=emphasis==1?0x58000000|(tone&0xffffff):tone;
        g.fill(l,t,r,b,emphasis==2?0x492d6885:emphasis==1?0x18000000|(tone&0xffffff):0x343e6f86);
        g.fill(l,t,r,t+1,edge);
        g.fill(l,b-1,r,b,edge);
        g.fill(l,t+1,l+1,b-1,edge);
        g.fill(r-1,t+1,r,b-1,edge);
        if (emphasis==2) for (int dx=3;dx<r-l-2;dx+=4)
            for (int dy=2;dy<b-t-2;dy+=4) g.fill(l+dx,t+dy,l+dx+1,t+dy+1,0x68b4d2d6);
        if (r-l>5 && b-t>5) {
            if (shape.rotation()==net.minecraft.world.level.block.Rotation.NONE
                    || shape.rotation()==net.minecraft.world.level.block.Rotation.CLOCKWISE_180)
                g.fill((l+r)/2,t+2,(l+r)/2+1,b-2,edge);
            else g.fill(l+2,(t+b)/2,r-2,(t+b)/2+1,edge);
        }
    }
    private static String symbol(ExpansionState state) { return switch(state) {
        case FREE -> "+"; case BUILT -> "✓"; case RESERVED -> "▣"; case BLOCKED -> "×"; case UNLOADED -> "?";
    }; }
    private static int markerColor(ExpansionState state) { return switch(state) {
        case FREE -> 0xffa5dc9b; case BUILT,RESERVED -> 0xffdfc281; case BLOCKED -> 0xfff4a395; case UNLOADED -> 0xffb6c9d9;
    }; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    private static Component socketName(String id) {
        return switch (id) {
            case "east", "west", "rear" -> text("connection."+id);
            default -> HallService.text("join."+id);
        };
    }
    private static Component text(String key) { return HallService.text("planner."+key); }
}
