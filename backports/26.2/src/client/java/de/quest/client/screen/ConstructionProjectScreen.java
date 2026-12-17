package de.quest.client.screen;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.ConstructionPreview;
import de.quest.client.ui.ConstructionTheme;
import de.quest.client.ui.ConstructionTheme.State;
import de.quest.client.ui.ConstructionTheme.Icon;
import de.quest.client.ui.VillageUiTheme;
import de.quest.hall.HallMaterialBudget;
import de.quest.hall.HallPlan;
import de.quest.network.HallPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import com.mojang.blaze3d.platform.InputConstants;

public final class ConstructionProjectScreen extends ConstructionScreen {
    private static final int GOLD=ConstructionTheme.GOLD, CREAM=ConstructionTheme.CREAM,
            GREEN=ConstructionTheme.GREEN, MUTED=ConstructionTheme.MUTED;
    private static final List<Icon> PHASE_ICONS=List.of(Icon.FOUNDATION,Icon.WALLS,Icon.ROOF,Icon.INTERIOR);
    private record Action(int x,int y,int w,int h,Runnable run) {
        boolean hit(int px,int py) { return inside(px,py,x,y,w,h); }
    }
    private record MaterialRow(HallPayload.Material material, ItemStack stack, Component name, String quantity) {}
    private HallPayload.Construction view;
    private HallPlan plan;
    private ConstructionPreview preview;
    private List<List<MaterialRow>> phaseMaterials;
    private List<Action> visibleActions;
    private int selected, scroll, focus=-1, mx, my;
    private int activePhase, built, supplied, required;
    private boolean canBulkDeliver;
    private double progress;
    private double displayed;
    private long frame;
    private static final int PHASE_Y=45, MATERIAL_Y=44, PHASE_X=10, ROW_HEIGHT=22;
    private int panelW,panelH,left,top,phaseW,phaseH,modelX,modelW,materialX,materialW,rows;

    @Override protected void init() {
        panelW=panelWidth(width);
        panelH=panelHeight(height);
        left=(width-panelW)/2;
        top=(height-panelH)/2;
        phaseW=Math.max(77,panelW*22/100);
        materialW=Math.max(117,panelW*32/100);
        materialX=panelW-materialW-10;
        modelX=PHASE_X+phaseW+5;
        modelW=materialX-modelX-5;
        phaseH=(footerY()-PHASE_Y-12)/4;
        rows=Math.max(1,(footerY()-15-MATERIAL_Y)/ROW_HEIGHT);
        visibleActions=null;
    }

    public ConstructionProjectScreen(HallPayload.Construction view) {
        super(label("wing."+view.kind().id()));
        update(view);
        displayed=progress;
    }
    public UUID project() { return view.project(); }
    public void update(HallPayload.Construction next) {
        if (next.equals(view)) return;
        if (view == null || next.kind() != view.kind() || !next.version().equals(view.version())) {
            releasePreview();
            plan = HallPlan.forVersion(next.kind(), next.version());
        }
        int previous=activePhase;
        view=next;
        activePhase=findActivePhase();
        if (previous!=activePhase || selected>activePhase) select(activePhase);
        built = supplied = required = 0;
        int total = 0;
        var rows = new ArrayList<List<MaterialRow>>();
        for (var phase : view.phases()) {
            built += phase.built();
            total += phase.total();
            var materials = new ArrayList<MaterialRow>();
            for (var material : phase.materials()) {
                supplied += material.supplied();
                required += material.required();
                if (material.required() > 0) materials.add(new MaterialRow(material,
                        new ItemStack(BuiltInRegistries.ITEM.getValue(HallMaterialBudget.example(material.item()))),
                        HallMaterialBudget.name(material.item()), material.supplied()+" / "+material.required()));
            }
            rows.add(List.copyOf(materials));
        }
        phaseMaterials=List.copyOf(rows);
        progress=view.complete()?1.0:Math.min(.99,built/(double)Math.max(1,total));
        canBulkDeliver=canDeliverAll(view,activePhase);
        visibleActions=null;
        focus=-1;
    }
    private int findActivePhase() {
        for (int i=0;i<view.phases().size();i++) {
            var p=view.phases().get(i);
            if (p.built()<p.total()) return i;
        }
        return view.phases().size()-1;
    }
    private void select(int phase) {
        selected=phase;
        scroll=0;
        visibleActions=null;
    }
    static boolean canDeliverAll(HallPayload.Construction view,int active) {
        return view.manage() && !view.complete() && view.phases().get(active).materials().stream()
                .anyMatch(material -> material.supplied()<material.required());
    }
    private static Component label(String key, Object... args) { return Component.translatable("quest.village-quest.hall."+key,args); }
    private void command(String action) {
        de.quest.client.network.UiNavigation.open(de.quest.network.UiNavigationPayload.Target.HALL_SITE_ACTION, action);
    }
    private void perform(String action) { command(action+" "+project()); }
    private void text(GuiGraphics g,Component value,int x,int y,int max,int color) {
        String s=value.getString();
        if (font.width(s)>max) s=font.plainSubstrByWidth(s,Math.max(1,max-font.width("…")))+"…";
        g.drawString(font,s,x,y,color,false);
    }
    private void center(GuiGraphics g,Component value,int x,int y,int w,int color) {
        String s=value.getString();
        float scale=Math.min(1f,(w-4f)/Math.max(1,font.width(s)));
        var pose=g.pose(); pose.pushMatrix(); pose.translate(x+w*.5f,y); pose.scale(scale,scale);
        g.drawCenteredString(font,s,0,0,color); pose.popMatrix();
    }
    private void bar(GuiGraphics g,int x,int y,int w,int h,double progress,int fill) {
        ConstructionTheme.meter(g,x,y,w,h,progress,fill);
    }
    private List<Action> actions() {
        if (visibleActions != null) return visibleActions;
        var actions = new ArrayList<Action>();
        for (int i=0;i<=activePhase;i++) {
            int phase = i;
            actions.add(new Action(PHASE_X,PHASE_Y+i*(phaseH+3),phaseW,phaseH,()->select(phase)));
        }
        var materials=phaseMaterials.get(selected);
        scroll=Math.clamp(scroll,0,Math.max(0,materials.size()-rows));
        for (int i=scroll;i<Math.min(scroll+rows,materials.size());i++) {
            var material=materials.get(i).material();
            if (view.manage() && material.available() && material.supplied()<material.required())
                actions.add(new Action(supplyX(),MATERIAL_Y+(i-scroll)*ROW_HEIGHT+9,43,11,
                        ()->command("supply "+project()+" "+material.index())));
        }
        if (scroll>0) actions.add(new Action(panelW-43,footerY()-14,14,12,()->scroll(-1)));
        if (scroll<materials.size()-rows) actions.add(new Action(panelW-26,footerY()-14,14,12,()->scroll(1)));
        int footer=footerY();
        if (canBulkDeliver) actions.add(new Action(10,footer,bulkWidth(),18,()->perform("supply_all")));
        if (view.manage()) {
            actions.add(new Action(pauseX(),footer,53,18,()->perform("pause")));
            actions.add(new Action(cancelX(),footer,53,18,()->perform("cancel")));
        } else if (view.restore()) actions.add(new Action(pauseX(),footer,110,18,()->perform("restore")));
        actions.add(new Action(panelW-65,footer,55,18,this::onClose));
        visibleActions=List.copyOf(actions);
        return visibleActions;
    }

    private void scroll(int step) {
        scroll+=step;
        visibleActions=null;
    }

    private static boolean inside(int px,int py,int x,int y,int w,int h) {
        return px>=x && px<x+w && py>=y && py<y+h;
    }

    private int footerY() { return panelH-50; }
    private int pauseX() { return panelW-184; }
    private int cancelX() { return panelW-127; }
    private int bulkWidth() { return pauseX()-15; }
    private int supplyX() { return materialX+materialW-46; }
    private boolean focused(List<Action> actions,int x,int y) {
        return focus>=0 && focus<actions.size() && actions.get(focus).hit(x,y);
    }
    private void button(GuiGraphics g,int x,int y,int w,int h,Component label,boolean enabled,boolean primary,List<Action> actions) {
        button(g,x,y,w,h,label,enabled,primary,null,actions);
    }

    private void button(GuiGraphics g,int x,int y,int w,int h,Component label,boolean enabled,boolean primary,Icon glyph,
                        List<Action> actions) {
        boolean hover=inside(mx,my,x,y,w,h);
        boolean hot=enabled && (hover || focused(actions,x,y));
        ConstructionTheme.action(g,font,label,glyph,x,y,w,h,!enabled?State.LOCKED:primary?State.PRIMARY:State.NORMAL,hot);
        int labelRoom=w-8-(glyph==null?0:Math.min(18,h)+2);
        if (hover && font.width(label)*.76f>labelRoom)
            g.setTooltipForNextFrame(font,label,mx,my);
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta) {
        VillageUiTheme.drawScreenShade(g,width,height);
        int footer=footerY();
        int progressY=footer-36;
        mx=mouseX-left; my=mouseY-top;
        var pose=g.pose(); pose.pushMatrix(); pose.translate(left,top);
        var actions = actions();
        try {
            ConstructionTheme.window(g,0,0,panelW,panelH);
            ConstructionTheme.header(g,font,title,8,7,panelW-16);
            ConstructionTheme.blueprint(g,modelX,33,modelW,progressY-37);
            ConstructionTheme.card(g,PHASE_X,32,phaseW,footer-36,State.NORMAL,false);
            ConstructionTheme.card(g,materialX,32,materialW,footer-34,State.NORMAL,false);
            if (plan != null) {
                if (preview == null) preview = new ConstructionPreview(plan);
                if (!preview.draw(g,modelX+4,36,modelW-8,progressY-43,built))
                    ConstructionTheme.icon(g,Icon.PLAN,modelX+(modelW-22)/2,(progressY+9)/2,22);
            } else center(g,label("saved_blocked"),modelX,(progressY+28)/2,modelW,CREAM);
            long now=System.nanoTime();
            double dt=frame==0?0:Math.min(.2,(now-frame)*1e-9);
            frame=now; displayed+=(progress-displayed)*(1-Math.exp(-9*dt));
            int meterWidth=(modelW-4)/2, secondMeter=modelX+meterWidth+4;
            center(g,label("construction.progress"),modelX,progressY,meterWidth,CREAM);
            center(g,label("construction.supplies"),secondMeter,progressY,meterWidth,GOLD);
            bar(g,modelX,progressY+11,meterWidth,13,displayed,GOLD);
            bar(g,secondMeter,progressY+11,meterWidth,13,supplied/(double)Math.max(required,1),GREEN);
            center(g,Component.literal((int)(progress*100)+"%"),modelX,progressY+14,meterWidth,CREAM);
            center(g,Component.literal(supplied+" / "+required),secondMeter,progressY+14,meterWidth,CREAM);
            text(g,label("construction.phases"),PHASE_X+4,35,phaseW-8,GOLD);
            for (int i=0;i<view.phases().size();i++) phase(g,i,actions);
            materialList(g,actions);
            boolean obstructed=view.status().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents status
                    && status.getKey().equals("quest.village-quest.hall.obstruction");
            if (canBulkDeliver) button(g,10,footer,bulkWidth(),18,label("construction.deliver_all"),true,!obstructed,Icon.HAMMERS,actions);
            else if (view.manage() && !view.complete() && !view.restore() && !obstructed)
                text(g,label("construction.supplied"),12,footer+5,bulkWidth(),GREEN);
            if (view.manage()) {
                button(g,pauseX(),footer,53,18,label(view.paused()?"action.resume":"action.pause"),true,false,actions);
                button(g,cancelX(),footer,53,18,label("action.cancel"),true,false,actions);
            } else if (view.restore()) button(g,pauseX(),footer,110,18,label("action.restore"),true,false,Icon.RESTORE,actions);
            String pinned=de.quest.client.config.QuestTrackerFocus.current().quest();
            if (!obstructed && (pinned.isEmpty() || pinned.equals("special:hall_legacy"))) {
                if (view.manage() && view.paused())
                    de.quest.client.ui.QuestGuidance.frame(g,pauseX(),footer,53,18);
                else if (canBulkDeliver) de.quest.client.ui.QuestGuidance.frame(g,10,footer,bulkWidth(),18);
                else if (view.restore()) de.quest.client.ui.QuestGuidance.frame(g,pauseX(),footer,110,18);
            }
            button(g,panelW-65,footer,55,18,Component.translatable("gui.done"),true,false,actions);
            g.fill(12,footer+20,panelW-12,footer+21,0xff775235);
            VillageUiTheme.drawWrappedScaled(g,font,view.status().getString(),
                    12,footer+22,panelW-24,obstructed?ConstructionTheme.ERROR:CREAM,.9f,2);
        } finally { pose.popMatrix(); }
    }

    private void phase(GuiGraphics g,int i,List<Action> actions) {
        var p=view.phases().get(i);
        boolean locked=i>activePhase, done=p.built()==p.total() && (i<activePhase || view.complete()), current=i==activePhase && !done;
        int x=PHASE_X, y=PHASE_Y+i*(phaseH+3);
        boolean hover=inside(mx,my,x,y,phaseW,phaseH);
        boolean hot=!locked && (hover || focused(actions,x,y));
        var state=locked?State.LOCKED:i==selected?State.SELECTED:State.NORMAL;
        ConstructionTheme.card(g,x+2,y,phaseW-4,phaseH,state,hot);
        ConstructionTheme.icon(g,PHASE_ICONS.get(i),x+4,y+2,19);
        var phaseName=label("section."+i);
        if (locked) {
            ConstructionTheme.icon(g,Icon.LOCK,x+phaseW-17,y+phaseH-13,12);
            if (hover) g.setTooltipForNextFrame(font,List.of(phaseName,label("construction.phase_locked",label("section."+(i-1)))),mx,my);
        } else if (done) ConstructionTheme.icon(g,Icon.COMPLETE,x+phaseW-17,y+phaseH-13,12);
        else if (current) ConstructionTheme.icon(g,Icon.HAMMERS,x+phaseW-17,y+phaseH-13,12);
        float nameScale=Math.clamp((phaseW-29f)/Math.max(1,font.width(phaseName)),.74f,.85f);
        String visible=VillageUiTheme.ellipsize(font,phaseName.getString(),(int)((phaseW-29)/nameScale));
        VillageUiTheme.drawStringScaled(g,font,visible,x+24,y+3,
                locked?MUTED:done?GREEN:current?GOLD:CREAM,nameScale);
        int percent=done?100:Math.min(99,100*p.built()/Math.max(1,p.total()));
        bar(g,x+24,y+phaseH-8,phaseW-45,6,percent/100.0,done?GREEN:GOLD);
        if (hover && !locked) g.setTooltipForNextFrame(font,phaseName.copy().append(" · "+percent+"%"),mx,my);
    }
    private void materialList(GuiGraphics g,List<Action> actions) {
        var materials=phaseMaterials.get(selected);
        text(g,label("construction.required"),materialX+5,35,materialW-10,GOLD);
        for (int i=scroll;i<Math.min(scroll+rows,materials.size());i++) {
            var row=materials.get(i);
            var m=row.material();
            int y=MATERIAL_Y+(i-scroll)*ROW_HEIGHT;
            boolean paid=m.supplied()==m.required();
            ConstructionTheme.card(g,materialX,y,materialW,ROW_HEIGHT-2,State.NORMAL,false);
            g.renderItem(row.stack(),materialX+3,y+1);
            text(g,row.name(),materialX+21,y+2,materialW-28,CREAM);
            String quantity=row.quantity();
            int quantityWidth=supplyX()-materialX-24;
            float quantityScale=Math.min(.82f,quantityWidth/(float)Math.max(1,font.width(quantity)));
            VillageUiTheme.drawStringScaled(g,font,quantity,materialX+21,y+12,paid?GREEN:CREAM,quantityScale);
            g.fill(materialX+21,y+19,supplyX()-3,y+20,0xff3d535a);
            int filled=Math.round((supplyX()-materialX-24)*m.supplied()/(float)m.required());
            if (filled>0) g.fill(materialX+21,y+19,materialX+21+filled,y+20,paid?GREEN:GOLD);
            if (paid) ConstructionTheme.icon(g,Icon.COMPLETE,materialX+materialW-18,y+8,12);
            else button(g,supplyX(),y+9,43,11,label("action.supply"),m.available() && view.manage(),false,actions);
            if (inside(mx,my,materialX,y,materialW,ROW_HEIGHT-2))
                g.setTooltipForNextFrame(font,List.of(row.name(),Component.literal(quantity),
                        label("material_missing",m.required()-m.supplied())),mx,my);
        }
        if (materials.size()>rows) {
            button(g,panelW-43,footerY()-14,14,12,Component.literal("▲"),scroll>0,false,actions);
            button(g,panelW-26,footerY()-14,14,12,Component.literal("▼"),scroll<materials.size()-rows,false,actions);
        }
    }
    @Override protected boolean handleMouseClicked(MouseButtonEvent e,boolean twice) {
        int x=(int)Math.floor(e.x()-left);
        int y=(int)Math.floor(e.y()-top);
        if (e.button()==InputConstants.MOUSE_BUTTON_LEFT)
            for (var a:actions()) if (a.hit(x,y)) { focus=-1; activate(a); return true; }
        return super.handleMouseClicked(e,twice);
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        double py=y-top, px=x-left;
        if (px<materialX || px>=materialX+materialW || py<MATERIAL_Y || py>=footerY()-14 || vertical==0) return false;
        scroll(-(int)Math.signum(vertical));
        focus=-1;
        return true;
    }
    @Override public boolean keyPressed(KeyEvent e) {
        var actions=actions();
        if (e.key()==InputConstants.KEY_TAB && !actions.isEmpty()) {
            focus=focus<0 ? e.hasShiftDown() ? actions.size()-1 : 0
                    : Math.floorMod(focus+(e.hasShiftDown()?-1:1),actions.size());
            return true;
        }
        if ((e.key()==InputConstants.KEY_RETURN || e.key()==InputConstants.KEY_NUMPADENTER
                || e.key()==InputConstants.KEY_SPACE) && focus>=0 && focus<actions.size()) {
            activate(actions.get(focus)); return true;
        }
        return super.keyPressed(e);
    }
    private void activate(Action action) {
        if (minecraft != null && minecraft.getSoundManager() != null)
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK,1f));
        action.run().run();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() {
        UiTestTour.command("vq hall close_site " + project());
        releasePreview();
        super.removed();
    }

    private void releasePreview() {
        if (preview!=null) { preview.close(); preview=null; }
    }

    void returnFromDialog() { perform("site"); }
}
