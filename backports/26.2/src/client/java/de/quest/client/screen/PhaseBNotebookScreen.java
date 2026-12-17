package de.quest.client.screen;

import de.quest.client.ui.VillageUiTheme.ButtonTone;
import de.quest.network.PhaseBNotebookPayload;
import de.quest.network.PhaseBNotebookPayload.Action;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

public final class PhaseBNotebookScreen extends InvestigationScreen {
    private final Screen parent;
    private PhaseBNotebookPayload view;
    private final ArrayList<Integer> order=new ArrayList<>();
    private boolean showFeedback;

    public PhaseBNotebookScreen(Screen parent,PhaseBNotebookPayload view) {
        super(text("chronicle_title"),"book");
        this.parent=parent;
        this.view=view;
        showFeedback=view.feedback()!=0;
    }

    public boolean matchesResponse(PhaseBNotebookPayload updated) {
        return view.journey()==updated.journey() && view.session().equals(updated.session());
    }

    public void update(PhaseBNotebookPayload updated) {
        if(view.journey()!=updated.journey() || view.artwork()!=updated.artwork() || updated.feedback()!=2) {
            order.clear();
            scroll=0;
        }
        showFeedback=updated.feedback()!=0;
        view=updated;
        rebuildWidgets();
    }

    @Override protected void init() {
        int span=investigationWidth()-2*ACTION_INSET;
        int pieces=view.slots()>0?view.pieces().size():0;
        int columns=pieces;
        if (pieces>0) {
            int widest=view.pieces().stream()
                    .mapToInt(piece -> labelWidth(Component.literal(view.slots()+". ").append(piece)))
                    .max().orElseThrow();
            columns=Math.clamp((span+5)/(widest+5),1,pieces);
        }
        int mapWidth=labelWidth(text("new_map"));
        int traceWidth=labelWidth(text("trace"));
        int closeWidth=labelWidth(text("close"));
        boolean separateChartRow=view.chart() && mapWidth+traceWidth+closeWidth+10>span;
        int pieceRows=columns==0?0:(pieces+columns-1)/columns;
        boolean riddle=switch(view.artwork()) {
            case FORGE, CASTLE, CRYPT, WATCHTOWER, CARGO, MASTERWORK -> true;
            default -> false;
        };
        String path=riddle?"qa/riddles/"+view.artwork().id()+".png":"artwork/phase_b_"+view.artwork().id()+"_192x72.png";
        var artwork=new Artwork(texture(path),riddle?96:72,riddle?140:148,riddle?70:55);
        var notes=new ArrayList<Paragraph>();
        for(var note:view.notes()) {
            boolean chapter=note.getContents() instanceof TranslatableContents translated
                    && translated.getKey().startsWith("quest.village-quest.phase_b.chapter.");
            notes.add(chapter?Paragraph.title(note):Paragraph.body(note));
        }
        if(view.feedback()!=0) notes.add(Paragraph.feedback(text(switch(view.feedback()) {
            case 1 -> "right";
            case 3 -> "equip";
            case 4 -> "too_far";
            case 5 -> "trace_missing";
            case 6 -> "wrong_cargo";
            case 7 -> "incomplete";
            case 8 -> "recheck";
            case 9 -> "unavailable";
            default -> "wrong";
        }),view.feedback()==1));
        layout(pieces>0?null:artwork,notes,1+pieceRows+(pieces>0?1:0)+(separateChartRow?1:0),0,showFeedback);
        showFeedback=false;

        int x=left+ACTION_INSET;
        for(int i=0;i<pieces;i++) {
            int index=i;
            int row=i/columns;
            int col=i%columns;
            int rowColumns=Math.min(columns,pieces-row*columns);
            int buttonWidth=(span-5*(rowColumns-1))/rowColumns;
            var label=view.pieces().get(i).copy();
            if(order.contains(i)) label=Component.literal((order.indexOf(i)+1)+". ").append(label);
            action(label,x+col*(buttonWidth+5),footerY(row),buttonWidth,ButtonTone.PAPER,()->{
                if(order.contains(index)) order.remove(Integer.valueOf(index));
                else if(order.size()<view.slots()) order.add(index);
                rebuildWidgets();
            });
        }
        int footerRow=pieceRows;
        if(pieces>0) {
            action(text(view.artwork()==PhaseBNotebookPayload.Artwork.CARGO?"solve_cargo":"solve"),x,footerY(footerRow++),span,ButtonTone.TEAL,()->send(Action.SOLVE,order))
                    .active=order.size()==view.slots();
        }
        int y=footerY(footerRow);
        if(view.chart()) {
            int chartWidth=separateChartRow?span:span-closeWidth-5;
            mapWidth=Math.max(mapWidth,(chartWidth-5)/2);
            mapWidth=Math.min(mapWidth,chartWidth-traceWidth-5);
            action(text("new_map"),x,y,mapWidth,ButtonTone.PAPER,()->send(Action.MAP,List.of()));
            action(text("trace"),x+mapWidth+5,y,chartWidth-mapWidth-5,ButtonTone.TEAL,()->send(Action.TRACE,List.of()));
            if (separateChartRow)
                action(text("close"),x,footerY(footerRow+1),span,ButtonTone.PAPER,this::onClose);
            else action(text("close"),x+span-closeWidth,y,closeWidth,ButtonTone.PAPER,this::onClose);
        } else {
            action(text("close"),x,y,span,ButtonTone.PAPER,this::onClose);
        }
    }

    private void send(int operation,List<Integer> answer) {
        if(ClientPlayNetworking.canSend(Action.ID)) ClientPlayNetworking.send(new Action(view.journey(),operation,answer,view.session()));
    }

    private static Component text(String key) { return Component.translatable("quest.village-quest.phase_b."+key); }
    @Override protected Component banner() { return view.title(); }
    @Override public void onClose() { if(minecraft!=null) minecraft.gui.setScreen(parent); }
}
