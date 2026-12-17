package de.quest.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.JournalV3Visuals;
import de.quest.client.ui.NpcDialogTheme;
import de.quest.client.ui.VillageUiTheme;
import de.quest.network.InnQuestChoicesPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public final class InnQuestChoicesScreen extends CompatScreen {
    private static final int MAX_WIDTH = 306, HEADER = 36, PAD = 11, STEP = 10, FOOTER = 26;
    private static final float BODY_SCALE = .9f;
    private record RewardRow(ItemStack stack,List<String> lines) {
        int height() { return Math.max(19,lines.size()*STEP+4); }
    }
    private record Row(int y, int height, Component category, List<String> group, List<String> action,
                       List<String> requirement,List<RewardRow> rewards,String icon, int accent, InnQuestChoicesPayload.Choice choice) {}

    private static final String TEXT = "screen.village-quest.quest_dialog.";
    private final InnQuestChoicesPayload view;
    private int pendingTicks;
    private Component feedback = Component.empty();
    private List<Row> rows = List.of();
    private List<String> dialogue = List.of();
    private int panelWidth, panelHeight, left, top, contentHeight, scroll, focus = -1;

    public InnQuestChoicesScreen(InnQuestChoicesPayload view) {
        super(view.heading());
        this.view = view;
    }

    @Override protected void init() {
        panelWidth = view.conversation() ? Math.clamp(Math.round(width * .64f), Math.min(215,width-18), MAX_WIDTH)
                : Math.clamp(width - 20, 160, MAX_WIDTH);
        String spoken = view.dialogue().getString();
        if (view.conversation() && spoken.startsWith("[VQ]")) spoken = spoken.substring(4).stripLeading();
        dialogue = VillageUiTheme.wrapScaledLines(font, spoken, panelWidth - 2 * PAD - 15, BODY_SCALE);
        int y = dialogue.isEmpty() ? 0 : dialogue.size()*STEP + 17;
        var layout = new ArrayList<Row>();
        String lastGroup = "";
        for (var choice : view.choices().stream().sorted(java.util.Comparator.comparing(InnQuestChoicesPayload.Choice::kind)).toList()) {
            boolean grouped = !choice.action().getString().isBlank();
            String groupName = grouped ? choice.title().getString() : "";
            var group = groupName.isBlank() || groupName.equals(lastGroup) ? List.<String>of()
                    : wrap(choice.title(), panelWidth - 2*PAD - 14);
            lastGroup = groupName;
            Component caption=grouped ? choice.action() : choice.title();
            var action=VillageUiTheme.wrapScaledLines(font,actionLabel(caption.getString()),panelWidth-2*PAD-48,BODY_SCALE);
            var requirements=wrap(choice.requirement(),panelWidth-2*PAD-48);
            String key=choice.kind()==InnQuestChoicesPayload.Kind.NEXT_INFO
                    ? "info" : choice.kind().name().toLowerCase(Locale.ROOT);
            Component category=Component.translatable("screen.village-quest.quest_dialog.kind."+key);
            if (category.getString().strip().equalsIgnoreCase(caption.getString().strip())) category=Component.empty();
            int accent=switch(choice.kind()) {
                case TURN_IN -> 0xff436b39;
                case NEW -> 0xff86601e;
                case ACTIVE -> 0xff2e6866;
                case LOCKED -> 0xff6a6255;
                default -> 0xff604632;
            };
            var rewards=choice.rewards().stream().map(stack -> new RewardRow(stack,
                    VillageUiTheme.wrapScaledLines(font,Component.translatable("quest.village-quest.reward.preview_item",
                            stack.getCount(),stack.getHoverName()).getString(),panelWidth-2*PAD-58,.76f))).toList();
            int rowHeight=Math.max(26,12+(action.size()+requirements.size()+group.size())*STEP+
                    (category.getString().isBlank()?0:8)+rewards.stream().mapToInt(RewardRow::height).sum());
            layout.add(new Row(y,rowHeight,category,group,action,requirements,rewards,choice.mapIcon()?"map":key,accent,choice));
            y += rowHeight + 4;
        }
        rows = List.copyOf(layout);
        contentHeight = y;
        panelHeight = Math.min(contentHeight + HEADER + bottomSpace(), Math.max(105, Math.min(height-18, 302)));
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        scroll = Math.clamp(scroll, 0, maxScroll());
    }

    private List<String> wrap(Component text, int available) {
        return VillageUiTheme.wrapScaledLines(font,text.getString(),available,BODY_SCALE);
    }

    static String actionLabel(String label) {
        String value = label.strip();
        return value.startsWith("[") && value.endsWith("]") && value.indexOf(']') == value.length()-1
                ? value.substring(1,value.length()-1).strip() : value;
    }

    private int bottomSpace() { return (view.conversation() ? FOOTER : PAD) + 32; }
    private int viewport() { return panelHeight - HEADER - bottomSpace(); }
    private int maxScroll() { return Math.max(0,contentHeight - viewport()); }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        VillageUiTheme.drawScreenShade(graphics,width,height);
        float scale = beginResponsivePanel(graphics,panelWidth,panelHeight);
        try {
            int x = responsiveMouseX(mouseX,panelWidth,panelHeight);
            int y = responsiveMouseY(mouseY,panelWidth,panelHeight);
            int hot = actionPending() ? -1 : rowAt(x,y);
            var readyQuests=rows.stream().filter(row -> row.choice().kind()==InnQuestChoicesPayload.Kind.TURN_IN
                    && de.quest.client.hud.QuestTrackerHud.pinnedTitleMatches(row.choice().title())).toList();
            NpcDialogTheme.frame(graphics,left,top,panelWidth,panelHeight);
            boolean portrait = !view.portrait().equals(InnQuestChoicesPayload.NO_PORTRAIT);
            if (portrait) NpcDialogTheme.portrait(graphics,view.portrait(),left+PAD+2,top+8,20);
            int heading = portrait ? 41 : PAD;
            JournalV3Visuals.heading(graphics,font,title.getString(),left+heading,top+11,
                    panelWidth-heading-(view.conversation()?PAD:35),1f,0xfff8ebd1);
            if (!view.identity().getString().isBlank()) {
                int available = panelWidth - heading - PAD - (view.conversation() ? 0 : 24);
                VillageUiTheme.drawStringScaled(graphics, font,
                        VillageUiTheme.ellipsize(font, view.identity().getString(), (int)(available/.72f)),
                        left + heading, top + 23, 0xffe6c691, .72f);
            }
            if (view.conversation()) {
                boolean next = view.destination() != InnQuestChoicesPayload.Destination.NONE;
                int closeX=left+PAD+(next?2*panelWidth/3-14:0), footerY=top+panelHeight-FOOTER+3;
                VillageUiTheme.drawButton(graphics,font,closeX,footerY,left+panelWidth-PAD-closeX,18,
                        Component.translatable(next?"screen.village-quest.compacts.talk_later":"screen.village-quest.quest_dialog.leave")
                                .getString(),true,closeAt(x,y),false);
                if (next) {
                    int w=closeX-left-PAD-4;
                    VillageUiTheme.drawButton(graphics,font,left+PAD,footerY,w,18,nextLabel().getString(),!actionPending(),nextAt(x,y),false);
                    String pin=de.quest.client.config.QuestTrackerFocus.current().quest();
                    if (!actionPending() && (view.destination()==InnQuestChoicesPayload.Destination.CHARTER
                            || view.destination()==InnQuestChoicesPayload.Destination.KINGDOM
                            ? pin.isEmpty() || pin.equals("story:kingdom:crowns_and_compacts")
                            : pin.isEmpty() || pin.equals("special:promise")))
                        de.quest.client.ui.QuestGuidance.frame(graphics,left+PAD,footerY,w,18);
                }
            } else JournalV3Visuals.close(graphics,left+panelWidth-29,top+9,18,18,closeAt(x,y));
            Component status = actionPending() ? Component.translatable(TEXT + "sending") : feedback;
            if (!status.getString().isBlank()) {
                int statusY = top + panelHeight - bottomSpace() + 4;
                VillageUiTheme.drawWrappedScaled(graphics,font,status.getString(),left+PAD,statusY,
                        panelWidth-2*PAD,actionPending()?0xfff8ebd1:0xffffb9a2,.78f,3);
            }
            int start = top + HEADER;
            graphics.enableScissor(left+PAD,start,left+panelWidth-PAD,start+viewport());
            try {
                int rowX = left+PAD;
                int rowW = panelWidth-2*PAD;
                if (!dialogue.isEmpty()) {
                    int sy = start-scroll;
                    JournalV3Visuals.paper(graphics,rowX,sy,rowW,dialogue.size()*STEP+12);
                    lines(graphics,dialogue,rowX+7,sy+5,VillageUiTheme.INK);
                }
                for (int i = 0; i < rows.size(); i++) {
                    var row = rows.get(i);
                    int sy = start + row.y() - scroll;
                    if (sy+row.height()<=start || sy>=start+viewport()) continue;
                    JournalV3Visuals.paper(graphics,rowX,sy,rowW,row.height());
                    boolean locked=row.choice().kind()==InnQuestChoicesPayload.Kind.LOCKED;
                    graphics.fill(rowX+2,sy+2,rowX+4,sy+row.height()-2,row.accent());
                    if (locked) graphics.fill(rowX+4,sy+2,rowX+rowW-2,sy+row.height()-2,0x33736557);
                    else if (i==hot || i==focus) graphics.fill(rowX+4,sy+2,rowX+rowW-2,sy+row.height()-2,0x33387060);
                    NpcDialogTheme.icon(graphics,row.icon(),rowX+6,sy+(row.height()-18)/2,18);
                    if (!locked) graphics.drawString(font,"›",rowX+rowW-11,sy+(row.height()-8)/2,row.accent(),false);
                    boolean evidence = row.choice().kind()==InnQuestChoicesPayload.Kind.NEXT_INFO
                            && (de.quest.client.config.QuestTrackerFocus.current().quest().isEmpty()
                                || de.quest.client.config.QuestTrackerFocus.current().quest().equals("story:kingdom:crowns_and_compacts"));
                    if (!actionPending() && (evidence || readyQuests.size()==1 && readyQuests.getFirst()==row))
                        de.quest.client.ui.QuestGuidance.frame(graphics,rowX,sy,rowW,row.height());
                    sy=lines(graphics,row.group(),rowX+29,sy+4,VillageUiTheme.INK);
                    if (!row.category().getString().isBlank()) {
                        VillageUiTheme.drawStringScaled(graphics,font,row.category().getString(),rowX+29,sy,0xff70563e,.68f);
                        sy+=8;
                    }
                    sy=lines(graphics,row.action(),rowX+29,sy,locked?row.accent():VillageUiTheme.INK);
                    sy=lines(graphics,row.requirement(),rowX+29,sy,0xff5c6550);
                    int rewardX=rowX+29;
                    for (var reward : row.rewards()) {
                        graphics.renderFakeItem(reward.stack(),rewardX,sy);
                        int labelY=sy+3;
                        for (String line:reward.lines()) {
                            VillageUiTheme.drawStringScaled(graphics,font,line,rewardX+18,labelY,VillageUiTheme.INK,.76f);
                            labelY+=STEP;
                        }
                        if (y>=start && y<start+viewport() && x>=rewardX && x<rowX+rowW-8
                                && y>=sy && y<sy+reward.height())
                            graphics.setTooltipForNextFrame(font,getTooltipFromItem(minecraft,reward.stack()),x,y);
                        sy+=reward.height();
                    }
                }
            } finally {
                graphics.disableScissor();
            }
            if (maxScroll() > 0)
                VillageUiTheme.drawScrollBar(graphics,left+panelWidth-9,start,viewport(),viewport(),contentHeight,scroll,maxScroll());
        } finally {
            endResponsivePanel(graphics,scale);
        }
    }

    private int lines(GuiGraphics graphics,List<String> rows,int x,int y,int color) {
        for (var line : rows) {
            VillageUiTheme.drawStringScaled(graphics,font,line,x,y,color,BODY_SCALE);
            y += STEP;
        }
        return y;
    }

    private int rowAt(int x,int y) {
        int viewportY = y-top-HEADER;
        if (x<left+PAD || x>=left+panelWidth-PAD || viewportY<0 || viewportY>=viewport()) return -1;
        int target = viewportY+scroll;
        for (int i=0; i<rows.size(); i++) {
            var row = rows.get(i);
            if (target>=row.y() && target<row.y()+row.height()) return i;
        }
        return -1;
    }

    private boolean closeAt(int x,int y) {
        if (view.conversation()) return x>=left+PAD+(view.destination()==InnQuestChoicesPayload.Destination.NONE?0:2*panelWidth/3-14) && x<left+panelWidth-PAD
                && y>=top+panelHeight-FOOTER+3 && y<top+panelHeight-FOOTER+21;
        return x>=left+panelWidth-29 && x<left+panelWidth-11 && y>=top+9 && y<top+27;
    }

    private boolean nextAt(int x,int y) {
        return view.destination()!=InnQuestChoicesPayload.Destination.NONE && x>=left+PAD
                && x<left+PAD+2*panelWidth/3-18 && y>=top+panelHeight-FOOTER+3 && y<top+panelHeight-FOOTER+21;
    }

    private Component nextLabel() {
        return Component.translatable(switch (view.destination()) {
            case ROUTES -> "screen.village-quest.journal.quests.open_routes";
            case CONTRACTS -> "screen.village-quest.journal.quests.open_contracts";
            case CARAVANS -> "screen.village-quest.journal.quests.open_caravans";
            case CHARTER -> "screen.village-quest.compacts.prepare";
            default -> "screen.village-quest.journal.quests.open_council";
        });
    }

    private void openNext() {
        var target = switch (view.destination()) {
            case ROUTES, CONTRACTS, CARAVANS -> de.quest.network.UiNavigationPayload.Target.CARAVAN_MAP;
            default -> de.quest.network.UiNavigationPayload.Target.COUNCIL;
        };
        if (actionPending()) return;
        start(de.quest.client.network.UiNavigation.open(target,view.destination().name().toLowerCase(Locale.ROOT)));
    }

    private void choose(int index) {
        if (actionPending() || rows.get(index).choice().kind()==InnQuestChoicesPayload.Kind.LOCKED) return;
        var command = rows.get(index).choice().command();
        if (!UiTestTour.active() && command.startsWith("/vq _dialog ")) {
            String[] parts = command.split(" ");
            if (parts.length == 4) start(de.quest.client.network.UiNavigation.open(
                    de.quest.network.UiNavigationPayload.Target.DIALOG, Integer.parseInt(parts[3]), parts[2]));
        } else {
            onClose();
            UiTestTour.command(command.substring(1));
        }
    }

    private void start(boolean sent) {
        if (sent) {
            feedback = Component.empty();
            pendingTicks = 1;
        } else actionFeedback(Component.translatable(TEXT + "action_failed"));
    }

    public boolean actionPending() { return pendingTicks > 0; }

    public void actionFeedback(Component message) {
        pendingTicks = 0;
        feedback = message.getString().isBlank() ? Component.translatable(TEXT + "action_failed") : message;
    }

    @Override public void tick() {
        super.tick();
        if (actionPending() && ++pendingTicks >= 200) {
            de.quest.client.network.UiNavigation.cancel(this);
            actionFeedback(Component.translatable(TEXT + "timeout"));
        }
    }

    @Override protected boolean handleMouseClicked(MouseButtonEvent click,boolean doubled) {
        if (click.button()!=InputConstants.MOUSE_BUTTON_LEFT) return super.handleMouseClicked(click,doubled);
        int x=responsiveMouseX(click.x(),panelWidth,panelHeight);
        int y=responsiveMouseY(click.y(),panelWidth,panelHeight);
        if (nextAt(x,y)) { openNext(); return true; }
        if (closeAt(x,y)) { onClose(); return true; }
        int row=rowAt(x,y);
        if (row<0) return false;
        choose(row);
        return true;
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        scroll = Math.clamp(scroll-(int)Math.signum(vertical)*24,0,maxScroll());
        return true;
    }

    @Override public boolean keyPressed(KeyEvent key) {
        if (key.key()==InputConstants.KEY_UP || key.key()==InputConstants.KEY_DOWN || key.key()==InputConstants.KEY_TAB) {
            if (rows.isEmpty()) return super.keyPressed(key);
            int step=key.key()==InputConstants.KEY_UP || key.hasShiftDown() ? -1 : 1;
            focus=Math.floorMod(focus<0 && step<0 ? -1 : focus+step,rows.size());
            var row=rows.get(focus);
            if (row.y()<scroll) scroll=row.y();
            else if (row.y()+row.height()>scroll+viewport()) scroll=row.y()+row.height()-viewport();
            scroll=Math.clamp(scroll,0,maxScroll());
            return true;
        }
        if (focus>=0 && (key.key()==InputConstants.KEY_RETURN || key.key()==InputConstants.KEY_NUMPADENTER)) {
            choose(focus);
            return true;
        }
        return super.keyPressed(key);
    }
}
