package de.quest.client.screen;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.JournalV3Visuals;
import de.quest.client.ui.VillageButton;
import de.quest.client.ui.VillageUiTheme;
import de.quest.client.ui.VillageUiTheme.ButtonTone;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Parchment, measured text and an inner action area for quest investigations. */
abstract class InvestigationScreen extends CompatScreen {
    private static final Identifier IVY=texture("ui/v3/corner_ivy.png");
    private static final int PAPER_TOP=38, ROW_STEP=20, BUTTON_HEIGHT=18;
    // The board uses a 32-pixel nine-slice. Keep the footer above its corner hardware.
    private static final int FRAME_BOTTOM=32, FOOTER_GAP=5, MIN_BODY=35;
    private static final int BODY_PADDING=5;
    protected static final int ACTION_INSET=35;
    protected static final int POSITIVE=0xff28614b, WARNING=0xff873529;
    private static final int HEADING=0xff52391d;

    protected record Artwork(Identifier texture,int sourceHeight,int width,int height) {}
    protected record Paragraph(String text,int color,float scale) {
        static Paragraph title(Component text) { return new Paragraph(text.getString(),HEADING,1.08f); }
        static Paragraph body(Component text) { return new Paragraph(text.getString(),VillageUiTheme.INK,.93f); }
        static Paragraph feedback(Component text,boolean good) { return new Paragraph(text.getString(),good?POSITIVE:WARNING,.93f); }
    }
    private record WrappedParagraph(Paragraph style,List<String> lines,int lineHeight) {
        int height() { return lines.size()*lineHeight+5; }
    }

    private final String icon;
    protected int left,top,panelWidth,panelHeight,scroll;
    private int paperBottom,scrollLimit,artWidth,artHeight,contentHeight,previewHeight;
    private Artwork artwork;
    private List<WrappedParagraph> paragraphs=List.of();

    protected InvestigationScreen(Component title,String icon) {
        super(title);
        this.icon=icon;
    }

    protected final int investigationWidth() { return Math.min(308,Math.max(156,width*89/100)); }
    protected final int actionWidth() { return panelWidth-2*ACTION_INSET; }
    protected final int footerY(int row) { return paperBottom+FOOTER_GAP+previewHeight+row*ROW_STEP; }

    protected final void layout(Artwork image,List<Paragraph> text,int footerRows,int previewHeight,boolean showEnd) {
        panelWidth=investigationWidth();
        artwork=image;
        this.previewHeight=previewHeight;
        var wrapped=new ArrayList<WrappedParagraph>();
        int measured=0;
        for(var paragraph:text) {
            var lines=VillageUiTheme.wrapScaledLines(font,paragraph.text(),actionWidth()-18,paragraph.scale());
            int lineHeight=Math.max(10,Math.round(font.lineHeight*paragraph.scale())+2);
            var block=new WrappedParagraph(paragraph,lines,lineHeight);
            wrapped.add(block);
            measured+=block.height();
        }
        paragraphs=List.copyOf(wrapped);
        int footerHeight=FRAME_BOTTOM+FOOTER_GAP+previewHeight+footerRows*ROW_STEP;
        int required=PAPER_TOP+footerHeight+42;
        int available=Math.min(260,Math.max(height*88/100,Math.min(height-8,required)));
        int textHeight=measured+2*BODY_PADDING;
        artWidth=image==null?0:Math.min(image.width(),actionWidth()-12);
        artHeight=image==null?0:artWidth*image.height()/image.width();
        if (artWidth<82 || artHeight<26) artwork=null;
        contentHeight=textHeight+(artwork==null?0:artHeight+9);
        panelHeight=Math.min(available,PAPER_TOP+Math.max(MIN_BODY,contentHeight)+footerHeight);
        left=(width-panelWidth)/2;
        top=(height-panelHeight)/2;
        paperBottom=top+panelHeight-footerHeight;
        int viewport=paperBottom-top-PAPER_TOP;
        scrollLimit=Math.max(0,contentHeight-viewport);
        scroll=showEnd?Math.clamp(textHeight-viewport-3,0,scrollLimit):Math.clamp(scroll,0,scrollLimit);
    }

    protected final int labelWidth(Component text) {
        return 12+Math.round(font.width(text.getString())*.92f);
    }

    protected final VillageButton action(Component text,int x,int y,int width,ButtonTone tone,Runnable press) {
        var button=new VillageButton(x,y,width,BUTTON_HEIGHT,text,press,tone);
        if(labelWidth(text)>width) button.setTooltip(Tooltip.create(text));
        return addRenderableWidget(button);
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta) {
        VillageUiTheme.drawScreenShade(g,width,height);
        VillageUiTheme.drawPanelShadow(g,left,top,panelWidth,panelHeight);
        VillageUiTheme.drawPaper(g,left+12,top+20,panelWidth-24,panelHeight-32);
        VillageUiTheme.drawFrame(g,left,top,panelWidth,panelHeight);
        drawIvy(g,left+3,top+panelHeight-60,true);
        drawIvy(g,left+panelWidth-21,top+panelHeight-60,false);
        drawBanner(g);
        int bodyTop=top+PAPER_TOP;
        int right=left+panelWidth-ACTION_INSET;
        JournalV3Visuals.paper(g,left+ACTION_INSET,bodyTop,actionWidth(),paperBottom-bodyTop);
        int y=bodyTop+BODY_PADDING-scroll;
        g.enableScissor(left+ACTION_INSET+2,bodyTop+3,right-2,paperBottom-3);
        try {
            for(var paragraph:paragraphs) {
                for(String line:paragraph.lines()) {
                    VillageUiTheme.drawStringScaled(g,font,line,left+ACTION_INSET+7,y,paragraph.style().color(),paragraph.style().scale());
                    y+=paragraph.lineHeight();
                }
                y+=5;
            }
            if(artwork!=null) drawArtwork(g,y+3);
        } finally {
            g.disableScissor();
        }
        if(scrollLimit>0) VillageUiTheme.drawScrollBar(g,right-6,bodyTop+4,Math.max(1,paperBottom-bodyTop-8),
                paperBottom-bodyTop,contentHeight,scroll,scrollLimit);
        if(previewHeight>0) renderPreview(g,left+panelWidth/2,paperBottom+FOOTER_GAP,actionWidth());
        super.render(g,mouseX,mouseY,delta);
    }

    protected void renderPreview(GuiGraphics g,int center,int y,int span) {}

    protected Component banner() { return title; }

    private void drawBanner(GuiGraphics g) {
        int bannerWidth=panelWidth-68;
        JournalV3Visuals.titlePlate(g,left+34,top+1,bannerWidth);
        String label=banner().getString();
        float scale=Math.min(1.35f,(bannerWidth-34f)/Math.max(1,font.width(label)));
        int textWidth=Math.round(font.width(label)*scale);
        int start=left+(panelWidth-textWidth-25)/2;
        JournalV3Visuals.sprite(g,icon,start,top+2,19,19);
        JournalV3Visuals.heading(g,font,label,start+25,top+8,textWidth+3,scale,VillageUiTheme.INK);
    }

    private static void drawIvy(GuiGraphics g,int x,int y,boolean reflected) {
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x+(reflected?18:0),y);
        if(reflected) pose.scale(-1,1);
        VillageUiTheme.blitScaled(g,IVY,0,0,18,53,42,80);
        pose.popMatrix();
    }

    private void drawArtwork(GuiGraphics g,int y) {
        int x=left+(panelWidth-artWidth)/2;
        int crop=Math.clamp(192*artHeight/artWidth,1,artwork.sourceHeight());
        g.fill(x-2,y-2,x+artWidth+2,y+artHeight+2,0xff90632f);
        g.fill(x-1,y-1,x+artWidth+1,y+artHeight+1,0xffedcc8f);
        VillageUiTheme.blitRegionScaled(g,artwork.texture(),x,y,artWidth,artHeight,
                0,(artwork.sourceHeight()-crop)/2,192,crop,192,artwork.sourceHeight());
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if(scrollLimit==0) return super.mouseScrolled(x,y,horizontal,vertical);
        scroll=Math.clamp(scroll-(int)Math.signum(vertical)*23,0,scrollLimit);
        return true;
    }

    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent key) {
        if (key.key()==com.mojang.blaze3d.platform.InputConstants.KEY_PAGEUP
                || key.key()==com.mojang.blaze3d.platform.InputConstants.KEY_PAGEDOWN) {
            int amount=key.key()==com.mojang.blaze3d.platform.InputConstants.KEY_PAGEDOWN?40:-40;
            scroll=Math.clamp(scroll+amount,0,scrollLimit);
            return true;
        }
        return super.keyPressed(key);
    }

    protected static Identifier texture(String path) {
        return Identifier.fromNamespaceAndPath("village-quest","textures/gui/"+path);
    }

    @Override public boolean isPauseScreen() { return false; }
}
