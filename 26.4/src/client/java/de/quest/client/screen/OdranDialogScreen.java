package de.quest.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.caravan.NpcNames;
import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.VillageUiTheme;
import de.quest.client.ui.NpcDialogTheme;
import de.quest.client.ui.JournalV3Visuals;
import de.quest.ferry.FerryDiscovery;
import de.quest.network.OdranDialogPayload;
import de.quest.registry.ModItems;
import java.util.List;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

public final class OdranDialogScreen extends CompatScreen {
    private static final int WIDTH = 302, ROW_HEIGHT = 26;
    private static final int GOLD = 0xffa78150, CREAM = 0xfff5dfb2;
    private static final Identifier PORTRAIT = Identifier.fromNamespaceAndPath("village-quest",
            "textures/entity/" + NpcNames.RUNE_WIZARD.texture() + ".png");
    private static final List<String> ANSWERS = List.of("rune.sun", "rune.wave", "rune.gate", "repeat");
    private static final List<String> SYMBOLS = List.of("☀", "≈", "∩", "↺");
    private OdranDialogPayload view;
    private int focus;
    private boolean waiting;

    public OdranDialogScreen(OdranDialogPayload view) {
        super(FerryDiscovery.text("wizard.title"));
        this.view = view;
    }

    public void update(OdranDialogPayload next) {
        view = next;
        waiting = false;
        focus = 0;
        if (view.state() == OdranDialogPayload.REWARD && minecraft != null)
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(Holder.direct(SoundEvents.PLAYER_LEVELUP), .8f, .35f));
    }

    private boolean question() {
        return view.state() == OdranDialogPayload.QUESTION || view.state() == OdranDialogPayload.WRONG;
    }

    private List<String> lines() {
        String line = switch (view.state()) {
            case OdranDialogPayload.WRONG -> "try_again";
            case OdranDialogPayload.REWARD -> "reward";
            case OdranDialogPayload.PENDING -> "reward_pending";
            default -> "question";
        };
        return VillageUiTheme.wrapScaledLines(font, FerryDiscovery.text("wizard." + line).getString(), WIDTH-42, 1f);
    }

    private int boxHeight(List<String> lines) { return 16 + lines.size()*11; }
    private int panelHeight(int boxHeight) { return 57 + boxHeight + (question() ? 4*ROW_HEIGHT : 88); }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        var lines = lines();
        int box = boxHeight(lines), height = panelHeight(box);
        int left = (width-WIDTH)/2, top = (this.height-height)/2;
        int hover = rowAt(mouseX, mouseY, box, height);
        VillageUiTheme.drawScreenShade(graphics, width, this.height);
        float scale = beginResponsivePanel(graphics, WIDTH, height);
        try {
            NpcDialogTheme.frame(graphics,left,top,WIDTH,height);
            NpcDialogTheme.portrait(graphics,PORTRAIT,left+13,top+13,24);
            graphics.drawString(font, FerryDiscovery.text("wizard.speaker"), left+47, top+14, CREAM, false);
            graphics.drawString(font, title, left+47, top+28, 0xffc7a574, false);
            JournalV3Visuals.close(graphics,left+WIDTH-28,top+10,18,18,hover==-2);
            int y = top+47;
            JournalV3Visuals.paper(graphics,left+12,y,WIDTH-24,box);
            for (int i=0; i<lines.size(); i++)
                graphics.drawString(font, lines.get(i), left+21, y+8+i*11, VillageUiTheme.INK, false);
            y+=box+5;
            if (question()) {
                for (int i=0; i<ANSWERS.size(); i++) {
                    int choiceY = y + i * ROW_HEIGHT;
                    String label = FerryDiscovery.text("wizard."+ANSWERS.get(i)).getString();
                    if (i==ANSWERS.size()-1) {
                        VillageUiTheme.drawButton(graphics,font,left+13,choiceY,WIDTH-26,ROW_HEIGHT-4,
                                SYMBOLS.get(i)+"   "+label,!waiting,hover==i,focus==i,VillageUiTheme.ButtonTone.OAK);
                    } else {
                        boolean active = hover==i || focus==i;
                        graphics.fill(left+13,choiceY,left+WIDTH-13,choiceY+ROW_HEIGHT-4,active?GOLD:0xff72563f);
                        graphics.fill(left+14,choiceY+1,left+WIDTH-14,choiceY+ROW_HEIGHT-5,active?0xff664933:0xff473429);
                        graphics.fill(left+19,choiceY+4,left+34,choiceY+ROW_HEIGHT-8,0xff2f241c);
                        graphics.drawCenteredString(font,SYMBOLS.get(i),left+26,choiceY+7,GOLD);
                        graphics.drawString(font,label,left+43,choiceY+7,CREAM,false);
                        graphics.drawString(font,"›",left+WIDTH-26,choiceY+7,GOLD,false);
                    }
                }
            } else {
                boolean received = view.state() == OdranDialogPayload.REWARD;
                var status = FerryDiscovery.text(received ? "wizard.reward_received" : "wizard.reward_waiting");
                graphics.drawCenteredString(font, status, left+WIDTH/2, y+1, received ? 0xffa8d79a : CREAM);
                graphics.fill(left+13, y+16, left+WIDTH-13, y+60, 0xff8d6946);
                graphics.fill(left+14, y+17, left+WIDTH-14, y+59, 0xff494032);
                var circlet = new ItemStack(ModItems.RUNE_CIRCLET);
                graphics.renderItem(circlet, left+20, y+24);
                graphics.drawString(font, circlet.getHoverName().copy().append(" × 1"), left+43, y+22, 0xffb1e1e2, false);
                VillageUiTheme.drawWrappedScaled(graphics,font,Component.translatable("item.village-quest.rune_circlet.lore").getString(),
                        left+43,y+35,WIDTH-65,CREAM,.88f,2);
                VillageUiTheme.drawButton(graphics, font, left+13, y+65, WIDTH-26, 19,
                        Component.translatable("gui.done").getString(), true, hover==0, true, VillageUiTheme.ButtonTone.OAK);
            }
        } finally { endResponsivePanel(graphics, scale); }
    }

    private int rowAt(double x, double y, int box, int height) {
        int mx = responsiveMouseX(x,WIDTH,height)-(width-WIDTH)/2;
        int my = responsiveMouseY(y,WIDTH,height)-(this.height-height)/2;
        if (mx>=WIDTH-28 && mx<WIDTH-10 && my>=10 && my<30) return -2;
        int relative = my-(52+box);
        if (!question()) return mx>=13 && mx<WIDTH-13 && relative>=65 && relative<84 ? 0 : -1;
        if (mx<13 || mx>=WIDTH-13 || relative<0 || relative>=4*ROW_HEIGHT
                || relative%ROW_HEIGHT>=ROW_HEIGHT-4) return -1;
        return relative/ROW_HEIGHT;
    }

    private void choose(int index) {
        if (index==-2 || !question()) { onClose(); return; }
        if (waiting) return;
        waiting = true;
        UiTestTour.send(new OdranDialogPayload.Action(view.session(), index));
        if (index==OdranDialogPayload.Action.REPEAT) super.onClose();
    }

    @Override protected boolean handleMouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button()!=InputConstants.MOUSE_BUTTON_LEFT) return false;
        int box=boxHeight(lines());
        int row=rowAt(click.x(),click.y(),box,panelHeight(box));
        if (row==-1) return false;
        choose(row);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent key) {
        if (question() && (key.key()==InputConstants.KEY_TAB || key.key()==InputConstants.KEY_UP
                || key.key()==InputConstants.KEY_DOWN)) {
            int step=key.key()==InputConstants.KEY_UP || key.hasShiftDown() ? -1 : 1;
            focus=Math.floorMod(focus+step,ANSWERS.size());
            return true;
        }
        if (key.key()==InputConstants.KEY_RETURN || key.key()==InputConstants.KEY_NUMPADENTER
                || key.key()==InputConstants.KEY_SPACE) {
            choose(focus);
            return true;
        }
        return super.keyPressed(key);
    }

    @Override public void onClose() {
        if (question() && !waiting)
            UiTestTour.send(new OdranDialogPayload.Action(view.session(), OdranDialogPayload.Action.CLOSE));
        super.onClose();
    }

    @Override public boolean isPauseScreen() { return false; }
}
