package de.quest.client.screen;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.ConstructionTheme;
import de.quest.client.ui.ConstructionTheme.Control;
import de.quest.client.ui.ConstructionTheme.Icon;
import de.quest.client.ui.ConstructionTheme.State;
import de.quest.client.ui.VillageUiTheme;
import de.quest.hall.HallService;
import de.quest.network.HallPayload;
import de.quest.network.HallPayload.RepairAction.Kind;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public final class HallRestorationScreen extends ConstructionScreen {
    private static final int GOLD=0xffffdc99, CREAM=0xffffedcd, ROW=20;
    private final Screen parent;
    private HallPayload.Restoration view;
    private final LinkedHashSet<Integer> selected=new LinkedHashSet<>();
    private boolean waiting;
    private record MaterialRow(Identifier material, List<HallPayload.RepairLine> damage, int required) {}
    private List<MaterialRow> materials=List.of();
    private Map<Identifier,Integer> selectedCost=Map.of();
    private int x,y,w,h,visibleRows,scroll;
    private final Map<Control,Component> buttonHelp=new java.util.LinkedHashMap<>();

    public HallRestorationScreen(Screen parent,HallPayload.Restoration view) {
        super(label("title"));
        this.parent=parent;
        this.view=view;
    }

    public java.util.UUID project() { return view.project(); }

    public void update(HallPayload.Restoration next) {
        view=next;
        waiting=false;
        selected.retainAll(next.entries().stream().filter(HallPayload.RepairLine::available)
                .map(HallPayload.RepairLine::index).toList());
        if (!view.ordered().isEmpty()) selected.clear();
        rebuildWidgets();
    }

    @Override protected void init() {
        w=panelWidth(width);
        h=panelHeight(height);
        x=(width-w)/2;
        y=(height-h)/2;
        visibleRows=Math.max(1,(h-128)/ROW);
        materials=grouped();
        selectedCost=cost(selected);
        buttonHelp.clear();
        scroll=Math.clamp(scroll,0,Math.max(0,materials.size()-visibleRows));
        boolean browsing=view.ordered().isEmpty();

        for (int i=scroll;i<Math.min(materials.size(),scroll+visibleRows);i++) {
            var row=materials.get(i);
            if (!browsing || row.damage().isEmpty()) continue;
            var ids=row.damage().stream().map(HallPayload.RepairLine::index).toList();
            boolean checked=selected.containsAll(ids);
            var box=button(Component.literal(checked?"☑":"☐"),x+12,y+68+(i-scroll)*ROW,18,
                    checked?State.SELECTED:State.NORMAL,()->{
                if (checked) selected.removeAll(ids); else selected.addAll(ids);
                rebuildWidgets();
            });
            box.active=!waiting;
        }

        int footer=y+h-24, half=(w-32)/2, third=(w-36)/3;
        if (browsing) {
            var all=repairable();
            var toggle=button(label(selected.containsAll(all)?"deselect_all":"select_all"),x+w-133,y+42,122,State.NORMAL,()->{
                if (selected.containsAll(all)) selected.clear(); else selected.addAll(all);
                rebuildWidgets();
            });
            toggle.active=!waiting && !all.isEmpty();
            var choice=button(label("repair_selected"),x+10,footer,third,State.NORMAL,
                    ()->send(Kind.REPAIR_SELECTED,List.copyOf(selected)));
            var entire=button(label("repair_all",all.size()),x+16+third,footer,third,State.PRIMARY,
                    ()->send(Kind.REPAIR_ALL,all));
            configure(choice, selected);
            configure(entire, all);
            if (view.refund()) {
                var claim=button(label("claim"),x+12,y+h-47,Math.min(96,third),State.NORMAL,()->send(Kind.CLAIM,List.of()));
                claim.active=!waiting;
            }
        } else {
            var begin=button(label("begin"),x+10,footer,third,State.PRIMARY,()->send(Kind.BEGIN,List.of()));
            begin.active=!waiting && view.loaded();
            var cancel=button(Component.translatable("gui.cancel"),x+16+third,footer,third,State.NORMAL,
                    ()->send(Kind.CANCEL,List.of()));
            cancel.active=!waiting && view.loaded();
        }
        button(Component.translatable("gui.back"),x+w-third-10,footer,third,State.NORMAL,this::onClose);
    }

    private Control button(Component caption,int left,int top,int width,State state,Runnable action) {
        return addRenderableWidget(new Control(left,top,width,16,caption,action,state));
    }

    private void configure(Control button, java.util.Collection<Integer> indices) {
        var missing=cost(indices).entrySet().stream()
                .filter(row -> view.inventory().getOrDefault(row.getKey(),0)<row.getValue()).toList();
        button.active=!waiting && view.loaded() && !indices.isEmpty() && missing.isEmpty();
        if (!missing.isEmpty()) {
            var row=missing.getFirst();
            buttonHelp.put(button,label("missing_amount",
                    row.getValue()-view.inventory().getOrDefault(row.getKey(),0),de.quest.hall.HallMaterialBudget.name(row.getKey())));
        }
    }

    private List<Integer> repairable() {
        return view.entries().stream().filter(HallPayload.RepairLine::available).map(HallPayload.RepairLine::index).toList();
    }

    private Map<Identifier,Integer> cost(java.util.Collection<Integer> indices) {
        var costs=new TreeMap<Identifier,Integer>();
        var ids=java.util.Set.copyOf(indices);
        for (var row:view.entries()) if (row.available() && ids.contains(row.index()))
            row.material().ifPresent(item->costs.merge(item,row.amount(),Integer::sum));
        return costs;
    }

    private List<MaterialRow> grouped() {
        if (!view.ordered().isEmpty()) return new TreeMap<>(view.delivered()).entrySet().stream()
                .map(row->new MaterialRow(row.getKey(),List.of(),row.getValue())).toList();
        var groups=new TreeMap<Identifier,List<HallPayload.RepairLine>>();
        for (var entry:view.entries()) if (entry.available())
            entry.material().ifPresent(item->groups.computeIfAbsent(item,unused->new ArrayList<>()).add(entry));
        return groups.entrySet().stream().map(row->new MaterialRow(row.getKey(),List.copyOf(row.getValue()),
                row.getValue().stream().mapToInt(HallPayload.RepairLine::amount).sum())).toList();
    }

    private void send(Kind kind,List<Integer> indices) {
        if (!waiting && ClientPlayNetworking.canSend(HallPayload.RepairAction.ID)) {
            ClientPlayNetworking.send(new HallPayload.RepairAction(project(),kind,indices));
            waiting=true;
            rebuildWidgets();
        }
    }

    @Override public boolean mouseScrolled(double mouseX,double mouseY,double horizontal,double vertical) {
        if (vertical==0 || mouseX<x+8 || mouseX>=x+w-8 || mouseY<y+65 || mouseY>y+h-51) return false;
        scroll+=vertical>0?-1:1;
        rebuildWidgets();
        return true;
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta) {
        VillageUiTheme.drawScreenShade(g,width,height);
        ConstructionTheme.window(g,x,y,w,h);
        ConstructionTheme.header(g,font,title,Icon.RESTORE,x+7,y+6,w-14);
        g.drawString(font,HallService.name(view.hall()),x+10,y+29,CREAM,false);
        long conflicts=view.entries().stream().filter(entry->!entry.available()).count();
        Component state = !view.loaded()?label("unloaded"):waiting?label("checking")
                : !view.ordered().isEmpty()?label("delivered",view.ordered().size())
                : view.entries().isEmpty()?label("clear"):label("missing",view.entries().size());
        g.drawString(font,state,x+10,y+44,view.loaded()?CREAM:ConstructionTheme.ERROR,false);
        ConstructionTheme.card(g,x+8,y+62,w-16,h-112,State.NORMAL,false);
        super.render(g,mouseX,mouseY,delta);
        for (int i=scroll;i<Math.min(materials.size(),scroll+visibleRows);i++) {
            var row=materials.get(i);
            int rowY=y+70+(i-scroll)*ROW;
            var id=row.material();
            var budget=de.quest.hall.HallMaterialBudget.example(id);
            var name=de.quest.hall.HallMaterialBudget.name(id);
            int owned=view.ordered().isEmpty()?view.inventory().getOrDefault(id,0):row.required();
            int missing=Math.max(0,row.required()-owned);
            String quantities=owned+" / "+row.required();
            if (missing>0) quantities+=" · "+label("missing_short",missing).getString();
            int edge=x+w-18, quantityX=edge-font.width(quantities);
            g.renderFakeItem(new ItemStack(BuiltInRegistries.ITEM.getValue(budget)),x+35,rowY-3);
            g.drawString(font,VillageUiTheme.ellipsize(font,name.getString(),quantityX-x-61),x+56,rowY,CREAM,false);
            g.drawString(font,quantities,quantityX,rowY,missing>0?ConstructionTheme.ERROR:ConstructionTheme.GREEN,false);
            if (mouseX>=x+34 && mouseX<edge && mouseY>=rowY-3 && mouseY<rowY+14) {
                var details=new ArrayList<Component>();
                details.add(name);
                details.add(label("group_count",row.damage().size(),selectedCost.getOrDefault(id,0)));
                row.damage().stream().limit(3).forEach(item->details.add(label("location",item.pos().toShortString())));
                g.setTooltipForNextFrame(font,details,mouseX,mouseY);
            }
        }
        var summary=label("selection",selected.size(),repairable().size()).copy();
        if (conflicts>0) summary.append(" · ").append(label("conflicts",conflicts));
        var firstConflict=view.entries().stream().filter(entry->!entry.available()).findFirst();
        int summaryX=x+(view.refund() && view.ordered().isEmpty()?115:12);
        VillageUiTheme.drawWrappedScaled(g,font,summary.getString(),summaryX,y+h-45,x+w-12-summaryX,GOLD,.82f,2);
        if(firstConflict.isPresent() && mouseY>=y+h-48 && mouseY<y+h-26 && mouseX>=summaryX && mouseX<x+w-9)
            g.setTooltipForNextFrame(font,label("conflict",firstConflict.get().pos().toShortString()),mouseX,mouseY);
        for (var entry:buttonHelp.entrySet()) {
            var button=entry.getKey();
            if (mouseX>=button.getX() && mouseX<button.getX()+button.getWidth()
                    && mouseY>=button.getY() && mouseY<button.getY()+button.getHeight())
                g.setTooltipForNextFrame(font,entry.getValue(),mouseX,mouseY);
        }
    }

    public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    private static Component label(String key,Object... args) { return HallService.text("restoration."+key,args); }
}
