package de.quest.client.screen;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.VillageUiTheme;
import de.quest.client.ui.VillageUiTheme.ButtonTone;
import de.quest.ferry.FerryDiscovery;
import de.quest.ferry.FerryRuneAdventure;
import de.quest.network.RuneSightPayload;
import de.quest.network.RuneSightPayload.Answer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The party shares locations, while every reader fills their own pages and map. */
public final class FerryAdventureScreen extends InvestigationScreen {
    private static final int SLOT_GAP=4;
    private static final String[] FRAGMENTS = {"water", "gate", "stairs"};
    private static final String[] BEARINGS = {"↑", "→", "↓", "←"};
    private static final String[] NOTES = {"flood_mark", "evacuation", null, "wave", "key", "eye", null,
            "first_turn", "second_turn", "third_turn", "map_water", "map_gate", "map_stairs", null, "countermap"};
    private final Screen parent;
    private final int[] pieces = {0, 1, 2};
    private final int[] turns = {0, 0, 0};
    private RuneSightPayload.Journal journal;
    private boolean notesOpen;
    private boolean puzzleOpen;
    private boolean showFeedback;
    private int selectedAnswer=-1;

    public FerryAdventureScreen(Screen parent, RuneSightPayload.Journal journal) {
        super(FerryDiscovery.text("title"),"compass");
        this.parent = parent;
        this.journal = journal;
        showFeedback=journal.feedback()!=0;
    }

    public boolean matchesResponse(RuneSightPayload.Journal next) { return journal.session().equals(next.session()); }

    public void update(RuneSightPayload.Journal next) {
        if (journal.page() != next.page() || next.feedback() == 1) {
            puzzleOpen = false;
            notesOpen = false;
            scroll = 0;
        }
        selectedAnswer = -1;
        journal = next;
        showFeedback=next.feedback()!=0;
        rebuildWidgets();
    }

    @Override protected void init() {
        boolean puzzle=!notesOpen&&puzzleOpen&&canSolve();
        boolean map=puzzle&&journal.page()==FerryRuneAdventure.PAGE_MAP;
        boolean copying=!notesOpen&&!puzzle&&FerryRuneAdventure.seeksRune(journal.page(),journal.findings());
        var found=foundNotes();
        var paragraphs=new java.util.ArrayList<Paragraph>();
        Artwork art=null;
        if(notesOpen) {
            paragraphs.add(Paragraph.title(tr("notes")));
            for(var note:found) paragraphs.add(Paragraph.body(Component.literal("✓ ").append(tr("finding."+note))));
        } else {
            String scene=switch(journal.page()) {
                case FerryRuneAdventure.PAGE_CROSSING -> "flood";
                case FerryRuneAdventure.PAGE_LANGUAGE,FerryRuneAdventure.PAGE_PATH -> "runes";
                case FerryRuneAdventure.PAGE_MAP,FerryRuneAdventure.PAGE_TREASURE,FerryRuneAdventure.PAGE_COUNCIL -> "map";
                default -> null;
            };
            if(scene!=null && !puzzle) art=new Artwork(texture("qa/riddles/"+scene+".png"),96,156,40);
            String key=puzzle?switch(journal.page()) {
                case FerryRuneAdventure.PAGE_CROSSING -> "question.crossing";
                case FerryRuneAdventure.PAGE_LANGUAGE -> "question.language";
                default -> "question.map";
            }:FerryRuneAdventure.objectiveKey(journal.page(),journal.findings());
            if (map) {
                paragraphs.add(Paragraph.body(tr("assembly_instructions")));
                paragraphs.add(Paragraph.body(tr("route_note")));
            }
            else {
                paragraphs.add(Paragraph.title(tr(puzzle?"investigate":"current_objective")));
                paragraphs.add(Paragraph.body(tr(key)));
            }
            if(journal.feedback()>0) paragraphs.add(Paragraph.feedback(tr(journal.feedback()==5?"trace_missing":journal.feedback()==6?"map_wrong":"feedback."+journal.feedback()),journal.feedback()==1));
        }
        int rows=puzzle?3:1;
        layout(art,paragraphs,rows,map?29:0,showFeedback&&!notesOpen);
        showFeedback=false;

        int x=left+ACTION_INSET;
        int inner=actionWidth();
        int half=(inner-6)/2;
        int column=(inner-2*SLOT_GAP)/3;
        if (puzzle) {
            int action = switch (journal.page()) {
                case FerryRuneAdventure.PAGE_CROSSING -> Answer.ROUTE;
                case FerryRuneAdventure.PAGE_LANGUAGE -> Answer.LANGUAGE;
                default -> Answer.MAP;
            };
            for (int i = 0; i < 3; i++) {
                int index = i;
                int columnX=x+i*(column+SLOT_GAP);
                if (action == Answer.MAP) {
                    var label=Component.literal((i+1)+". ").append(tr("fragment."+FRAGMENTS[pieces[i]]));
                    action(label,columnX,footerY(0),column,ButtonTone.PAPER,()->cycleFragment(index));
                    action(tr("rotate",BEARINGS[turns[i]]),columnX,footerY(1),column,ButtonTone.PAPER,()->{
                        turns[index]=(turns[index]+1)%4;
                        rebuildWidgets();
                    });
                } else {
                    Component name = action == Answer.ROUTE ? Component.literal(java.util.List.of("I","II","III").get(i))
                            : tr("symbol."+java.util.List.of("wave","key","eye").get(i));
                    answerButton(name,columnX,footerY(0),column,action == Answer.ROUTE ? i+1 : i);
                }
            }
            if (map) {
                action(tr("notes"),x,footerY(2),half,ButtonTone.PAPER,()->show(true,true));
                action(tr("assemble"),x+half+6,footerY(2),inner-half-6,ButtonTone.TEAL,this::submitMap);
            } else {
                action(tr("confirm"),x,footerY(1),inner,ButtonTone.TEAL,()->send(action,selectedAnswer)).active=selectedAnswer>=0;
                action(tr("overview"),x,footerY(2),half,ButtonTone.PAPER,()->show(false,false));
                action(tr("notes"),x+half+6,footerY(2),inner-half-6,ButtonTone.PAPER,()->show(true,true));
            }
        } else if (notesOpen) {
            action(tr(puzzleOpen?"investigate":"overview"),x,footerY(0),inner,ButtonTone.PAPER,()->show(puzzleOpen,false));
        } else if (copying) {
            action(tr("copy"),x,footerY(0),found.isEmpty()?inner:half,ButtonTone.TEAL,()->send(Answer.COPY,0));
            if(!found.isEmpty()) action(tr("notes"),x+half+6,footerY(0),inner-half-6,ButtonTone.PAPER,()->show(false,true));
        } else {
            int primaryWidth=found.isEmpty()?inner:half;
            if(canSolve()) action(tr("investigate"),x,footerY(0),primaryWidth,ButtonTone.TEAL,()->show(true,false));
            else action(Component.translatable("gui.done"),x,footerY(0),primaryWidth,ButtonTone.PAPER,this::onClose);
            if(!found.isEmpty()) action(tr("notes"),x+half+6,footerY(0),inner-half-6,ButtonTone.PAPER,()->show(false,true));
        }
    }

    private void show(boolean puzzle, boolean notes) {
        puzzleOpen = puzzle;
        notesOpen = notes;
        scroll = 0;
        rebuildWidgets();
    }

    private boolean canSolve() {
        if (FerryRuneAdventure.needsRecheck(journal.findings())) return false;
        return switch (journal.page()) {
            case FerryRuneAdventure.PAGE_CROSSING -> (journal.findings() & 3) == 3;
            case FerryRuneAdventure.PAGE_LANGUAGE -> (journal.findings() & 56) == 56
                    && !FerryRuneAdventure.seeksRune(journal.page(),journal.findings());
            case FerryRuneAdventure.PAGE_MAP -> (journal.findings() & 7168) == 7168;
            default -> false;
        };
    }

    private void cycleFragment(int index) {
        int previous = pieces[index], next = (previous + 1) % 3;
        for (int slot = 0; slot < pieces.length; slot++) if (pieces[slot] == next) {
            int previousTurn=turns[index];
            turns[index]=turns[slot];
            turns[slot]=previousTurn;
            pieces[slot]=previous;
            pieces[index]=next;
            break;
        }
        rebuildWidgets();
    }

    private void answerButton(Component text, int x, int y, int width, int choice) {
        var label = selectedAnswer == choice ? Component.literal("✓ ").append(text) : text;
        action(label,x,y,width,ButtonTone.PAPER,() -> { selectedAnswer=choice; rebuildWidgets(); });
    }

    private java.util.List<String> foundNotes() {
        var notes = new java.util.ArrayList<String>();
        for (int i = 0; i < NOTES.length; i++)
            if (NOTES[i] != null && (journal.findings() & 1 << i) != 0) notes.add(NOTES[i]);
        return notes;
    }

    @Override protected void renderPreview(GuiGraphics g,int center,int y,int span) {
        if(!notesOpen&&puzzleOpen&&canSolve()&&journal.page()==FerryRuneAdventure.PAGE_MAP) {
            int column=(span-2*SLOT_GAP)/3;
            int start=center-span/2;
            for(int i=0;i<3;i++) {
                int x=start+i*(column+SLOT_GAP);
                VillageUiTheme.drawPaper(g,x,y,column,29);
                drawScrap(g,x+column/2,y+14,pieces[i],turns[i]);
            }
        }
    }

    private static void drawScrap(GuiGraphics g, int x, int y, int fragment, int turn) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.rotate(turn * (float) Math.PI / 2);
        int parchment = 0xFFCBAC75, ink = 0xFF624B35;
        g.fill(-13, -11, 13, 11, parchment);
        g.fill(-12, -13, 10, 13, parchment);
        if (fragment == 0) {
            g.fill(-9, -11, -5, 10, 0xFF438784);
            g.fill(-5, -6, -2, 8, 0xFF438784);
            g.fill(-2, 1, 1, 8, 0xFF438784);
        } else if (fragment == 1) {
            g.fill(-9, -5, -5, 7, ink);
            g.fill(5, -5, 9, 7, ink);
            g.fill(-9, -8, 9, -5, ink);
        } else {
            for (int step = 0; step < 3; step++)
                g.fill(-9 + step * 3, -4 + step * 4, 5, -2 + step * 4, ink);
        }
        g.fill(-1, -10, 1, 0, 0xFF425C4A);
        g.fill(-3, -8, 3, -6, 0xFF425C4A);
        pose.popMatrix();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() {
        if (notesOpen) show(puzzleOpen,false);
        else if (puzzleOpen) show(false,false);
        else if (minecraft!=null) minecraft.gui.setScreen(parent);
    }

    private static Component tr(String key, Object... args) { return Component.translatable("quest.village-quest.ferry.adventure." + key,args); }

    private void send(int action, int value) {
        if (ClientPlayNetworking.canSend(Answer.ID)) ClientPlayNetworking.send(new Answer(action, value, journal.session()));
    }

    private void submitMap() {
        int packed = 0;
        for (int i = 0; i < pieces.length; i++) {
            packed |= pieces[i] << (i * 2);
            packed |= turns[i] << (6 + i * 2);
        }
        send(Answer.MAP, packed);
    }
}
