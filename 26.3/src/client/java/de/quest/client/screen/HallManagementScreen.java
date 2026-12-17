package de.quest.client.screen;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.network.UiNavigation;
import de.quest.client.ui.ConstructionPreview;
import de.quest.client.ui.ConstructionTheme;
import de.quest.client.ui.ConstructionTheme.Control;
import de.quest.client.ui.ConstructionTheme.Icon;
import de.quest.client.ui.ConstructionTheme.State;
import de.quest.client.ui.JournalV3Visuals;
import de.quest.client.ui.VillageUiTheme;
import de.quest.hall.HallPlan;
import de.quest.hall.HallService;
import de.quest.network.HallPayload;
import de.quest.network.UiNavigationPayload.Target;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class HallManagementScreen extends ConstructionScreen {
    private final Screen parent;
    private final HallPayload.ProjectCard card;
    private final HallPlan plan;
    private ConstructionPreview preview;
    private java.util.UUID repairProject;
    private Control restoreControl;
    private HallPayload.BuildingCondition condition;
    private Component restriction=Component.empty();
    private int refreshTicks;
    private int x,y,w,h,modelW,detailX,detailW;
    private final java.util.Map<Control,List<Component>> hoverHelp=new java.util.LinkedHashMap<>();

    public HallManagementScreen(Screen parent, HallPayload.ProjectCard card) {
        super(HallService.name(card.kind()));
        this.parent=parent;
        this.card=card;
        condition=card.buildingCondition();
        for (var row:card.actions()) {
            if (row.command().startsWith("restoration ")) {
                repairProject=java.util.UUID.fromString(row.command().substring("restoration ".length()));
                restriction=row.label();
                break;
            }
        }
        navigationParent(parent);
        plan=HallPlan.forVersion(card.kind(),card.version());
    }

    @Override protected void init() {
        w=panelWidth(width);
        h=panelHeight(height);
        x=(width-w)/2;
        y=(height-h)/2;
        modelW=(w-28)*54/100;
        detailX=x+14+modelW;
        detailW=x+w-8-detailX;
        hoverHelp.clear();
        restoreControl=null;
        int buttonY=y+89;
        for (var row : card.actions()) {
            String type=row.command().split(" ",2)[0];
            var glyph=switch(type) { case "site" -> Icon.LOCATION; case "restoration" -> Icon.RESTORE; default -> Icon.RELOCATE; };
            var control=addRenderableWidget(new Control(detailX+5,buttonY,detailW-10,17,label(type),glyph,
                    ()->action(type,row.command()),type.equals("site")?State.PRIMARY:State.NORMAL));
            var help=label(type+".help");
            if (type.equals("restoration")) {
                restoreControl=control;
                updateRestoreControl();
            } else hoverHelp.put(control,List.of(help));
            buttonY+=18;
        }
        if (card.kind() == HallPlan.Kind.GREAT_HALL && card.state() == HallPayload.ProjectState.COMPLETE
                && parent instanceof HallProjectsScreen workshop && workshop.hasExpansion()) {
            addRenderableWidget(new Control(detailX+5,buttonY,detailW-10,17,
                    HallService.text("workshop.expand"),Icon.PLAN,workshop::openExpansionPlans,State.NORMAL));
        }
        addRenderableWidget(new Control(x+w-30,y+9,20,15,Component.literal("×"),this::onClose,State.NORMAL));
    }

    @Override public void tick() {
        super.tick();
        if (repairProject!=null && refreshTicks--<=0
                && net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(HallPayload.RepairAction.ID)) {
            refreshTicks=19;
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                    new HallPayload.RepairAction(repairProject,HallPayload.RepairAction.Kind.STATUS,List.of()));
        }
    }

    public void updateRepairStatus(HallPayload.RepairStatus status) {
        if (!status.project().equals(repairProject)) return;
        if (status.condition()!=HallPayload.BuildingCondition.UNCHECKED) condition=status.condition();
        restriction=status.restriction();
        updateRestoreControl();
    }

    private void updateRestoreControl() {
        if (restoreControl==null) return;
        restoreControl.active=restriction.getString().isBlank();
        var help=label("restoration.help");
        hoverHelp.put(restoreControl,restoreControl.active?List.of(help):List.of(restriction,help));
    }

    private void action(String type,String command) {
        if (type.equals("site")) {
            card.site().ifPresent(pos -> minecraft.gui.setScreen(new HallSiteScreen(this, new HallPayload.Site(
                    title, HallService.text("workshop.location", pos.toShortString()),
                    List.of(new HallPayload.Row(HallService.text(card.state() == HallPayload.ProjectState.BUILDING
                            ? "workshop.physical_crate" : "management.site.help"), Component.empty(), ""))))));
        } else if (type.equals("restoration")) {
            UiNavigation.open(Target.HALL_RESTORATION, command.substring("restoration ".length()));
        } else if (type.equals("move")) {
            var row=new HallPayload.Row(label("move.prompt"),label("move"),command);
            minecraft.gui.setScreen(new HallSiteScreen(this,new HallPayload.Site(title,label("move.confirm"),List.of(row))));
        }
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta) {
        VillageUiTheme.drawScreenShade(g,width,height);
        ConstructionTheme.window(g,x,y,w,h);
        ConstructionTheme.header(g,font,title,Icon.BUILDING,x+8,y+7,w-16);
        ConstructionTheme.blueprint(g,x+8,y+34,modelW,h-58);
        if (plan!=null) {
            if (preview==null) preview=new ConstructionPreview(plan);
            if (!preview.draw(g,x+13,y+39,modelW-10,h-69,card.state()==HallPayload.ProjectState.BUILDING
                    ? card.built():plan.work().size()))
                ConstructionTheme.icon(g,Icon.PLAN,x+8+(modelW-26)/2,y+34+(h-84)/2,26);
        }
        ConstructionTheme.card(g,detailX,y+34,detailW,h-58,State.NORMAL,false);
        var state=card.state()==HallPayload.ProjectState.COMPLETE?label(
                condition.name().toLowerCase(java.util.Locale.ROOT)):card.condition();
        int color=switch(condition) {
            case INTACT -> ConstructionTheme.GREEN;
            case DAMAGED -> ConstructionTheme.ERROR;
            default -> ConstructionTheme.CREAM;
        };
        var mark=switch(condition) {
            case INTACT -> Icon.COMPLETE;
            case DAMAGED -> Icon.ALERT;
            default -> Icon.PLAN;
        };
        ConstructionTheme.icon(g,mark,detailX+5,y+39,15);
        JournalV3Visuals.heading(g,font,state.getString(),detailX+21,y+43,detailW-28,.93f,color);
        card.site().ifPresent(pos -> VillageUiTheme.drawWrappedScaled(g,font,label("location",pos.toShortString()).getString(),
                detailX+7,y+57,detailW-14,ConstructionTheme.CREAM,.86f,2));
        if (plan!=null && card.state()==HallPayload.ProjectState.BUILDING) {
            int percent=HallProjectsScreen.workPercent(card,plan);
            ConstructionTheme.meter(g,detailX+7,y+77,detailW-36,8,percent/100.0,ConstructionTheme.GREEN);
            VillageUiTheme.drawStringScaled(g,font,percent+"%",detailX+detailW-27,y+77,ConstructionTheme.CREAM,.85f);
        }
        VillageUiTheme.drawWrappedScaled(g,font,label("site.help").getString(),x+12,y+h-16,w-24,ConstructionTheme.MUTED,.85f,1);
        super.render(g,mouseX,mouseY,delta);
        for (var entry:hoverHelp.entrySet()) {
            var control=entry.getKey();
            if (mouseX>=control.getX() && mouseX<control.getX()+control.getWidth()
                    && mouseY>=control.getY() && mouseY<control.getY()+control.getHeight()) {
                g.setTooltipNear(entry.getValue(),new net.minecraft.client.gui.navigation.ScreenRectangle(
                        control.getX(),control.getY(),control.getWidth(),control.getHeight()));
                break;
            }
        }
    }

    private static Component label(String key,Object... values) { return HallService.text("management."+key,values); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public void removed() {
        if (preview!=null) preview.close();
        preview=null;
        super.removed();
    }
}
