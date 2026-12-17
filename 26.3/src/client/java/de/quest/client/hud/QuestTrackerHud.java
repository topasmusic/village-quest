package de.quest.client.hud;

import de.quest.VillageQuest;
import de.quest.client.config.VillageQuestClientConfig;
import de.quest.client.config.VillageQuestClientConfig.HudPosition;
import de.quest.client.config.VillageQuestClientConfig.TrackerPlacement;
import de.quest.client.screen.QuestTrackerPlacementScreen;
import de.quest.client.config.QuestTrackerFocus;
import de.quest.network.Payloads;
import de.quest.quest.QuestObjectiveProgress;
import de.quest.client.ui.VillageUiTheme;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import de.quest.client.compat.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;

public final class QuestTrackerHud {
    private static final Identifier HUD_LAYER_ID = Identifier.fromNamespaceAndPath(VillageQuest.MOD_ID, "quest_tracker");
    private static final int MAX_CONTENT_WIDTH = 220;
    private static final int LINE_HEIGHT = 10;
    private static final int COMPLETED_OBJECTIVE_COLOR = 0xFFA9DC96;
    private static final int CURRENT_OBJECTIVE_COLOR = 0xFFFFD589;
    private static final int TITLE_COLOR = 0xFFFFF1D9;
    private static final int METER_WIDTH = 27, METER_GAP = 6;
    private static TrackerState state = TrackerState.disabled();
    private static PanelBounds activeBounds;

    public static PanelBounds activeBounds() { return activeBounds; }

    public static boolean pinnedTitleMatches(Component title) {
        var focus=QuestTrackerFocus.current();
        return focus.quest().isEmpty() || state.entries().stream().anyMatch(entry ->
                focus.matches(entry.id(),entry.title()) && entry.title().equals(title));
    }
    private record CompletedStep(Component objective,long until) {}
    private static final java.util.Map<String,CompletedStep> RECENT = new java.util.HashMap<>();
    private static KeyMapping toggleKey;

    private QuestTrackerHud() {}

    public static void register() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.village-quest.quest_tracker", InputConstants.KEY_PERIOD,
                TradeRouteMinimapHud.keyCategory()));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey.consumeClick()) {
                if (client.player != null && ClientPlayNetworking.canSend(Payloads.QuestTrackerActionPayload.ID)) {
                    ClientPlayNetworking.send(new Payloads.QuestTrackerActionPayload());
                }
            }
        });
        HudElementRegistry.attachElementAfter(
                VanillaHudElements.BOSS_BAR,
                HUD_LAYER_ID,
                (extractor, tickCounter) -> render(new GuiGraphics(extractor))
        );
    }

    public static void update(TrackerState trackerState) {
        var next = trackerState == null ? TrackerState.disabled() : trackerState;
        if (!next.enabled()) RECENT.clear();
        else if (state.enabled()) {
            var previous=new java.util.HashMap<String,Component>();
            for (var entry:state.entries()) previous.put(entry.id(),entry.shortObjective());
            long now=System.currentTimeMillis();
            RECENT.values().removeIf(step->step.until()<=now);
            for (var entry:next.entries()) {
                var old=previous.get(entry.id());
                if (old!=null && differentStep(old,entry.shortObjective()))
                    RECENT.put(entry.id(),new CompletedStep(old,now+2600));
            }
        }
        state=next;
        if (state.enabled()) QuestTrackerFocus.current().reconcile(activeTitles(state));
    }

    static boolean differentStep(Component previous,Component next) {
        if (previous.getString().isBlank() || previous.getString().equals(next.getString())) return false;
        if (previous.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents before
                && next.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents after)
            return !before.getKey().equals(after.getKey()) && !after.getKey().contains(".recheck");
        return false;
    }

    private static java.util.Map<String, Component> activeTitles(TrackerState s) {
        var titles = new java.util.LinkedHashMap<String, Component>();
        for(var entry:s.entries()) titles.put(entry.id(),entry.title());
        return titles;
    }

    record Page<T>(List<T> lines, int number, int count, int rows) {}
    static <T> Page<T> page(List<T> pinned, List<T> others, int capacity, long milliseconds) {
        capacity = Math.max(2, capacity);
        // Keep the whole chosen quest fixed when it fits; retain its heading on very small HUDs.
        if(pinned.size()==capacity && others.isEmpty()) return new Page<>(List.copyOf(pinned),1,1,pinned.size());
        int fixed = pinned.size() >= capacity ? 1 : pinned.size();
        var rotating = new ArrayList<T>(pinned.subList(fixed, pinned.size()));
        rotating.addAll(others);
        int room = capacity - fixed, count = Math.max(1, (rotating.size() + room - 1) / room);
        int page = (int) Math.floorMod(milliseconds / 7000, count);
        var shown = new ArrayList<T>(pinned.subList(0, fixed));
        shown.addAll(rotating.subList(Math.min(rotating.size(), page * room), Math.min(rotating.size(), (page + 1) * room)));
        return new Page<>(List.copyOf(shown), page + 1, count, count>1 ? capacity : shown.size());
    }

    private static void render(GuiGraphics drawContext) {
        activeBounds = null;
        Minecraft client = Minecraft.getInstance();
        TrackerState tracker = state;
        if (!tracker.enabled() || tracker.entries().isEmpty()) {
            return;
        }

        if (client.gui.hud.isHidden() || client.player == null || client.gui.screen() instanceof QuestTrackerPlacementScreen) {
            return;
        }
        var config = VillageQuestClientConfig.get();
        activeBounds = renderPanel(drawContext, tracker, config.questTrackerPosition(), config.trackerPlacement(), false);
    }

    public static PanelBounds renderPlacementPreview(GuiGraphics drawContext, HudPosition corner,
                                                      TrackerPlacement placement) {
        return renderPanel(drawContext, state, corner, placement, true);
    }

    private static PanelBounds renderPanel(GuiGraphics drawContext, TrackerState tracker,
                                           HudPosition corner, TrackerPlacement placement, boolean preview) {
        Font renderer = Minecraft.getInstance().font;
        VillageQuestClientConfig config = VillageQuestClientConfig.get();
        float scale = config.questTrackerScale();
        int logicalWidth = Math.max(1, (int) Math.floor(drawContext.guiWidth() / scale));
        int logicalHeight = Math.max(1, (int) Math.floor(drawContext.guiHeight() / scale));
        int margin = Math.max(4, Math.round(8.0f / scale));
        int wrapWidth = Math.min(MAX_CONTENT_WIDTH,Math.max(24,logicalWidth-margin*2-20));
        List<RenderEntry> renderLines = new ArrayList<>();
        List<RenderEntry> pinnedLines = new ArrayList<>();
        var focus = QuestTrackerFocus.current();
        var titles = activeTitles(tracker);
        boolean pinned = titles.containsKey(focus.quest()) && focus.matches(focus.quest(), titles.get(focus.quest()));
        for (var entry : tracker.entries()) {
            boolean chosen=pinned && entry.id().equals(focus.quest());
            if (focus.onlyPinned() && !chosen) continue;
            var output=chosen?pinnedLines:renderLines;
            var icon=de.quest.client.ui.QuestDisplayIcon.forQuest(entry.id());
            addSection(output,renderer,entry.title(),entry.shortObjective(),wrapWidth,icon);
            var step=RECENT.get(entry.id());
            if (step!=null && step.until()>System.currentTimeMillis())
                addRows(output,recentCompletionLines(renderer,step.objective(),wrapWidth),COMPLETED_OBJECTIVE_COLOR,null);
        }
        if (preview && pinnedLines.isEmpty() && renderLines.isEmpty()) {
            var example = Component.translatable("screen.village-quest.tracker.placement.preview");
            for (String line : wrapText(renderer, example.getString(), wrapWidth)) {
                renderLines.add(new RenderEntry(line,TITLE_COLOR,null,null));
            }
        }

        if (pinnedLines.isEmpty() && renderLines.isEmpty()) return null;

        int maxWidth=1;
        for (var lines : List.of(pinnedLines,renderLines)) {
            for (RenderEntry line : lines) {
                int width=renderer.width(line.text())+(line.icon()==null?0:10)
                        +(line.quantity()==null?0:METER_WIDTH+METER_GAP);
                maxWidth=Math.max(maxWidth,width);
            }
        }
        int capacity=Math.max(2,(logicalHeight-2*margin-42)/LINE_HEIGHT);
        var visible = page(pinnedLines, renderLines, capacity, System.currentTimeMillis());
        int pages=visible.count();
        int boxWidth=Math.max(1, Math.min(logicalWidth-2*margin,maxWidth+20));
        int boxHeight=visible.rows()*LINE_HEIGHT+30+(pages>1?12:0);
        int travelX = Math.max(0, logicalWidth - boxWidth - 2 * margin);
        int travelY = Math.max(0, logicalHeight - boxHeight - 2 * margin);
        double horizontal = placement != null ? placement.x() : switch (corner) {
            case TOP_LEFT, BOTTOM_LEFT -> 0;
            case TOP_RIGHT, BOTTOM_RIGHT -> 1;
        };
        double vertical = placement != null ? placement.y() : switch (corner) {
            case TOP_LEFT, TOP_RIGHT -> 0;
            case BOTTOM_LEFT, BOTTOM_RIGHT -> 1;
        };
        int x = margin + (int) Math.round(horizontal * travelX);
        int y = margin + (int) Math.round(vertical * travelY);

        var matrices = drawContext.pose();
        matrices.pushMatrix();
        matrices.scale(scale, scale);

        drawBackground(drawContext,x,y,boxWidth,boxHeight,config.questTrackerBackgroundOpacity());
        String header=VillageUiTheme.ellipsize(renderer,Component.translatable("text.village-quest.tracker.header").getString(),boxWidth-16);
        drawContext.drawString(renderer,header,x+8,y+6,TITLE_COLOR,true);
        int textX=x+10,textY=y+24;
        for (RenderEntry entry : visible.lines()) {
            int iconInset=entry.icon()==null?0:10;
            if (entry.icon()!=null) de.quest.client.ui.QuestDisplayIcon.draw(drawContext,entry.icon(),textX,textY,8);
            drawContext.drawString(renderer,entry.text(),textX+iconInset,textY,entry.color(),true);
            if (entry.quantity()!=null) {
                int meterX=x+boxWidth-10-METER_WIDTH;
                drawContext.fill(meterX,textY+2,meterX+METER_WIDTH,textY+7,0xFF866741);
                drawContext.fill(meterX+1,textY+3,meterX+METER_WIDTH-1,textY+6,0xFF1D1712);
                int filled=entry.quantity().pixels(METER_WIDTH-2);
                if (filled>0) drawContext.fill(meterX+1,textY+3,meterX+1+filled,textY+6,entry.color());
            }
            textY+=LINE_HEIGHT;
        }
        if (pages>1) drawContext.drawString(renderer,
                Component.translatable("screen.village-quest.journal.page",visible.number(),pages),
                textX,y+boxHeight-12,TITLE_COLOR,true);
        matrices.popMatrix();
        return new PanelBounds(x * scale, y * scale, boxWidth * scale, boxHeight * scale,
                margin * scale, travelX * scale, travelY * scale);
    }

    public record PanelBounds(float x, float y, float width, float height, float margin,
                              float travelX, float travelY) {
        public boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }

        public TrackerPlacement placementAt(double left, double top, TrackerPlacement previous) {
            return new TrackerPlacement(fraction(left, margin, travelX, previous.x()),
                    fraction(top, margin, travelY, previous.y()));
        }

        private static double fraction(double pixel, float margin, float travel, double previous) {
            return travel == 0 ? previous : Math.clamp((pixel - margin) / travel, 0, 1);
        }
    }

    /** Every pixel of the panel receives one alpha layer, including the header. */
    static void drawBackground(GuiGraphics g,int x,int y,int width,int height,float opacity) {
        int alpha=Math.round(Math.max(0,Math.min(1,opacity))*255);
        // Keep the configurable opacity uniform across header, body and frame.
        g.fill(x+width,y+2,x+width+2,y+height+2,(alpha/3)<<24|0x18120D);
        g.fill(x+2,y+height,x+width,y+height+2,(alpha/3)<<24|0x18120D);
        border(g,x,y,width,height,alpha<<24|VillageUiTheme.WOOD&0xFFFFFF);
        border(g,x+1,y+1,width-2,height-2,alpha<<24|VillageUiTheme.GOLD&0xFFFFFF);
        g.fill(x+2,y+2,x+width-2,y+19,alpha<<24|0x2B2420);
        g.fill(x+2,y+19,x+width-2,y+height-2,alpha<<24|0x36281F);
    }

    private static void border(GuiGraphics g,int x,int y,int width,int height,int color) {
        g.fill(x,y,x+width,y+1,color);
        g.fill(x,y+height-1,x+width,y+height,color);
        g.fill(x,y+1,x+1,y+height-1,color);
        g.fill(x+width-1,y+1,x+width,y+height-1,color);
    }

    private static void addSection(List<RenderEntry> output,Font font,Component title,Component objective,int width,
                                   Identifier icon) {
        output.add(new RenderEntry(VillageUiTheme.ellipsize(font,title.getString(),width-(icon==null?0:10)),
                TITLE_COLOR,icon,null));
        var rows=de.quest.quest.QuestShortObjective.rows(objective).stream()
                .flatMap(row->QuestObjectiveProgress.parts(row).isEmpty() ? java.util.stream.Stream.of(row)
                        : QuestObjectiveProgress.parts(row).stream().map(QuestObjectiveProgress.Part::line)).toList();
        for (Component line : rows) {
            boolean completed=isCompletedObjective(line);
            var quantity=width>=78?QuestObjectiveProgress.quantity(line).orElse(null):null;
            int available=width-(quantity==null?0:METER_WIDTH+METER_GAP);
            String prefix=completed?"✓ ":"› ";
            var wrapped=objectiveLines(font,Component.literal(prefix).append(line),available);
            addRows(output,wrapped,completed?COMPLETED_OBJECTIVE_COLOR:CURRENT_OBJECTIVE_COLOR,quantity);
        }
    }

    private static void addRows(List<RenderEntry> output,List<String> rows,int color,QuestObjectiveProgress.Quantity quantity) {
        for (int i=0;i<rows.size();i++) output.add(new RenderEntry(rows.get(i),color,null,i==rows.size()-1?quantity:null));
    }

    static List<String> recentCompletionLines(Font font,Component objective,int width) {
        return wrapText(font,"✓ "+objective.getString(),width);
    }

    static List<String> objectiveLines(Font font,Component objective,int width) {
        return wrapText(font,objective.getString(),width);
    }

    static boolean isCompletedObjective(Component component) {
        return de.quest.quest.QuestObjectiveProgress.complete(component);
    }

    private static List<String> wrapText(Font font, String text, int width) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isBlank()) {
            lines.add("");
            return lines;
        }

        for (String paragraph : text.split("\\R", -1)) {
            StringBuilder current = new StringBuilder();
            for (String word : paragraph.trim().split("\\s+")) {
                if (word.isEmpty()) {
                    continue;
                }
                String candidate = current.isEmpty() ? word : current + " " + word;
                if (!current.isEmpty() && font.width(candidate) > width) {
                    lines.add(current.toString());
                    current.setLength(0);
                    current.append(word);
                } else {
                    current.setLength(0);
                    current.append(candidate);
                }
            }
            if (!current.isEmpty()) {
                lines.add(current.toString());
            }
        }

        if (lines.isEmpty()) {
            lines.add("");
        }
        List<String> bounded=new ArrayList<>();
        for(String line:lines) {
            StringBuilder part=new StringBuilder();
            for(int cp:line.codePoints().toArray()) {
                String glyph=new String(Character.toChars(cp));
                if(!part.isEmpty() && font.width(part+glyph)>width) { bounded.add(part.toString());part.setLength(0); }
                part.append(glyph);
            }
            bounded.add(part.toString());
        }
        return bounded;
    }

    private record RenderEntry(String text,int color,Identifier icon,QuestObjectiveProgress.Quantity quantity) {}

    public record TrackerState(boolean enabled,List<de.quest.quest.TrackerEntry> entries) {
        public TrackerState { entries=de.quest.quest.TrackerEntry.checkedSnapshot(entries); }
        public static TrackerState disabled() { return new TrackerState(false,List.of()); }
    }

}
