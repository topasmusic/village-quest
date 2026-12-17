package de.quest.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.VillageUiTheme;
import de.quest.economy.CurrencyService;
import de.quest.network.CaravanTradePayload;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public final class CaravanTradeScreen extends CompatScreen {
    private static final int WIDTH=316, ROW=29, TOP=79, VISIBLE=5;
    private static final int CLOSE_TOP_INSET=26, CLOSE_LEFT=215;
    private CaravanTradePayload view;
    private int scroll, focus=-1;
    private boolean waiting;

    public CaravanTradeScreen(CaravanTradePayload view) {
        super(Component.translatable("screen.village-quest.market.title"));
        this.view = view;
    }

    public void update(CaravanTradePayload view) {
        this.view = view;
        scroll = Math.min(scroll, Math.max(0, view.offers().size()-VISIBLE));
        focus = Math.min(focus, view.offers().size()-1);
        waiting = false;
    }

    private int visible() { return Math.min(VISIBLE, view.offers().size()); }
    private boolean hasFeedback() { return !view.feedback().getString().isBlank(); }
    private int panelHeight() { return TOP + visible()*ROW + (hasFeedback() ? 56 : 33); }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        VillageUiTheme.drawScreenShade(g, width, height);
        int size=panelHeight();
        int x=(width-WIDTH)/2, y=(height-size)/2;
        int mx=responsiveMouseX(mouseX, WIDTH, size)-x, my=responsiveMouseY(mouseY, WIDTH, size)-y;
        float scale=beginResponsivePanel(g,WIDTH,size);
        try {
            g.fill(x,y,x+WIDTH,y+size,0xffc59a59);
            g.fill(x+2,y+2,x+WIDTH-2,y+size-2,0xff33251e);
            String trader=view.trader().getString();
            de.quest.client.ui.NpcPortraitView.draw(g,view.portrait(),x+14,y+11,26);
            g.drawString(font,VillageUiTheme.ellipsize(font,trader.isBlank()?title.getString():trader,WIDTH-70),
                    x+51,y+12,0xffffe2af,false);
            g.drawString(font, Component.translatable("screen.village-quest.caravan_trade.remaining",view.remaining()),
                    x+51,y+26,0xffd0bf9d,false);
            g.fill(x+13,y+43,x+WIDTH-13,y+64,0xffebd3ab);
            VillageUiTheme.drawWrappedScaled(g,font,Component.translatable("screen.village-quest.caravan_trade.greeting").getString(),
                    x+19,y+46,WIDTH-38,0xff392a21,.82f,2);
            g.drawString(font, Component.translatable("screen.village-quest.market.goods"),
                    x+13,y+67,0xfff3d5a4,false);
            for(int i=0;i<visible();i++) {
                int index=scroll+i, ry=y+TOP+i*ROW;
                var offer=view.offers().get(index);
                g.fill(x+12,ry,x+WIDTH-12,ry+ROW-3,0xff8d6946);
                g.fill(x+13,ry+1,x+WIDTH-13,ry+ROW-4,0xff4b382a);
                g.renderItem(offer.item(),x+18,ry+5);
                String item=offer.item().getCount()+" × "+offer.item().getHoverName().getString();
                g.drawString(font,VillageUiTheme.ellipsize(font,item,122),x+40,ry+9,0xffffe8be,false);
                String price=CurrencyService.formatBalance(offer.price()).getString();
                VillageUiTheme.drawStringScaled(g,font,price,x+166,ry+9,0xfff0c980,
                        Math.min(1f,59f/Math.max(1,font.width(price))));
                VillageUiTheme.drawButton(g,font,x+230,ry+4,68,18,
                        Component.translatable("screen.village-quest.market.buy").getString(),canBuy(index),
                        mx>=230 && mx<298 && my>=TOP+i*ROW+4 && my<TOP+i*ROW+22,focus==index,
                        VillageUiTheme.ButtonTone.OAK);
            }
            int footer=y+TOP+visible()*ROW;
            int line=footer+3;
            int color=view.feedback().getStyle().getColor()==null ? 0xfff3d5a4
                    : view.feedback().getStyle().getColor().getValue() | 0xff000000;
            for (var message:VillageUiTheme.wrapScaledLines(font,view.feedback().getString(),WIDTH-26,.83f).stream().limit(2).toList()) {
                VillageUiTheme.drawStringScaled(g,font,message,x+13,line,color,.83f);
                line+=10;
            }
            int closeY = size - CLOSE_TOP_INSET;
            var balance = Component.translatable("screen.village-quest.market.balance",
                    view.balance()==0 ? Component.literal("0") : CurrencyService.formatBalance(view.balance()));
            String balanceText=balance.getString();
            VillageUiTheme.drawStringScaled(g,font,balanceText,x+13,y+closeY+5,0xfff3d5a4,
                    Math.min(1f,(CLOSE_LEFT-24f)/Math.max(1,font.width(balanceText))));
            VillageUiTheme.drawButton(g,font,x+CLOSE_LEFT,y+closeY,83,18,Component.translatable("gui.done").getString(),
                    true,closeAt(mx,my,size),false,VillageUiTheme.ButtonTone.OAK);
        } finally { endResponsivePanel(g,scale); }
    }

    private boolean canBuy(int index) {
        return index>=0 && index<view.offers().size() && view.remaining()>0 && !waiting;
    }

    private static boolean closeAt(int x, int y, int height) {
        int top = height - CLOSE_TOP_INSET;
        return x >= CLOSE_LEFT && x < CLOSE_LEFT + 83 && y >= top && y < top + 18;
    }

    private void buy(int index) {
        if (!canBuy(index)) return;
        waiting=true;
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK,1f));
        UiTestTour.send(new CaravanTradePayload.Buy(view.session(),index));
    }

    @Override protected boolean handleMouseClicked(MouseButtonEvent click,boolean doubled) {
        if (click.button()!=InputConstants.MOUSE_BUTTON_LEFT) return false;
        int size=panelHeight();
        int mx=responsiveMouseX(click.x(),WIDTH,size)-(width-WIDTH)/2;
        int my=responsiveMouseY(click.y(),WIDTH,size)-(height-size)/2;
        if (closeAt(mx,my,size)) { onClose(); return true; }
        int row=my-TOP;
        if (mx<230 || mx>=298 || row<0 || row>=visible()*ROW || row%ROW<4 || row%ROW>=22) return false;
        buy(scroll+row/ROW);
        return true;
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        scroll=Math.clamp(scroll-(int)Math.signum(vertical),0,Math.max(0,view.offers().size()-VISIBLE));
        return true;
    }

    @Override public boolean keyPressed(KeyEvent key) {
        if (key.key()==InputConstants.KEY_TAB && !view.offers().isEmpty()) {
            focus=focus<0 ? key.hasShiftDown() ? view.offers().size()-1 : 0
                    : Math.floorMod(focus+(key.hasShiftDown()?-1:1),view.offers().size());
            scroll=Math.clamp(scroll,Math.max(0,focus-VISIBLE+1),focus);
            return true;
        }
        if (key.key()==InputConstants.KEY_RETURN || key.key()==InputConstants.KEY_NUMPADENTER) {
            buy(focus);
            return true;
        }
        return super.keyPressed(key);
    }

    @Override public void onClose() {
        if (!waiting && !view.offers().isEmpty()) UiTestTour.send(new CaravanTradePayload.Buy(view.session(),CaravanTradePayload.Buy.CLOSE));
        super.onClose();
    }

    @Override public boolean isPauseScreen() { return false; }
}
