package de.quest.client.ui;

import de.quest.client.compat.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Textured slate, brass and blueprint surfaces shared by the construction screens. */
public final class ConstructionTheme {
    public static final int CREAM=0xfffae7bc, MUTED=0xffb7b1a3, GOLD=0xffe6b365,
            GREEN=0xffa4d278, TEAL=0xff275a6b, ERROR=0xffe8a08a;
    public static final int BACK=0xff171c20, PANEL=0xff272c30, EDGE=0xff806344;

    public enum State { NORMAL, PRIMARY, SELECTED, LOCKED, OCCUPIED, ERROR }
    public enum Icon {
        FOUNDATION, WALLS, ROOF, INTERIOR, HAMMERS, PLAN, BUILDING, COLLECTION,
        COMPLETE, LOCK, ALERT, MATERIALS, LOCATION, RESTORE, RELOCATE, PAUSE
    }

    private static final Identifier SURFACES=texture("hybrid_surfaces");
    private static final Identifier ICONS=texture("hybrid_icons");
    private static final int SURFACE_WIDTH=1536, SURFACE_HEIGHT=1024, ICON_WIDTH=1263, ICON_HEIGHT=1245;
    private static final Tile FRAME=new Tile(0,0,512,512,100,92);
    private static final Tile HEADER=new Tile(513,165,1023,347,70,21);
    private static final Tile SLATE=new Tile(1025,0,1536,511,79,79);
    private static final Tile PRIMARY=new Tile(0,513,512,1024,67,61);
    private static final Tile BLUEPRINT=new Tile(513,513,1023,1024,36,36);
    private static final Tile SELECTED=new Tile(1025,513,1536,1024,69,69);

    private record Tile(int x0,int y0,int x1,int y1,int cornerX,int cornerY) {}
    private ConstructionTheme() {}

    private static Identifier texture(String name) {
        return Identifier.parse("village-quest:textures/gui/hall/"+name+".png");
    }

    public static void window(GuiGraphics g,int x,int y,int w,int h) {
        g.fill(x+3,y+4,x+w+3,y+h+4,0x9905090c);
        slice(g,FRAME,x,y,w,h,13,13);
    }

    public static void header(GuiGraphics g,Font font,Component title,int x,int y,int w) {
        header(g,font,title,Icon.HAMMERS,x,y,w);
    }

    public static void header(GuiGraphics g,Font font,Component title,Icon glyph,int x,int y,int w) {
        slice(g,HEADER,x,y,w,22,9,4);
        icon(g,glyph,x+4,y,21);
        JournalV3Visuals.heading(g,font,title.getString(),x+29,y+7,w-58,1.04f,CREAM);
    }

    public static void blueprint(GuiGraphics g,int x,int y,int w,int h) {
        region(g,SURFACES,x,y,x+w,y+h,BLUEPRINT.x0,BLUEPRINT.y0,BLUEPRINT.x1,BLUEPRINT.y1,
                SURFACE_WIDTH,SURFACE_HEIGHT);
    }

    public static void card(GuiGraphics g,int x,int y,int w,int h,State state,boolean hot) {
        if (w<4 || h<4) return;
        Tile tile=switch (state) {
            case PRIMARY -> PRIMARY;
            case SELECTED -> SELECTED;
            default -> SLATE;
        };
        int rim=h>28?6:4;
        slice(g,tile,x,y,w,h,rim,rim);
        int wash=switch (state) {
            case LOCKED -> 0x5805080c;
            case OCCUPIED -> 0x504e3024;
            case ERROR -> 0x4c883226;
            default -> hot?0x24ecd89c:0;
        };
        if (wash!=0) g.fill(x+rim,y+rim,x+w-rim,y+h-rim,wash);
        if (hot && state!=State.LOCKED && state!=State.SELECTED)
            g.fill(x+rim,y+1,x+w-rim,y+2,0xaab99763);
    }

    public static void sectionLabel(GuiGraphics g,Font font,Component title,Icon glyph,int x,int y,int maxWidth) {
        icon(g,glyph,x,y-2,15);
        String label=VillageUiTheme.ellipsize(font,title.getString(),Math.max(1,maxWidth-19));
        g.drawString(font,label,x+17,y,GOLD,true);
    }

    public static void icon(GuiGraphics g,Icon icon,int x,int y,int size) {
        int col=icon.ordinal()%4, row=icon.ordinal()/4;
        int sx0=col*ICON_WIDTH/4, sy0=row*ICON_HEIGHT/4;
        int sx1=(col+1)*ICON_WIDTH/4, sy1=(row+1)*ICON_HEIGHT/4;
        region(g,ICONS,x,y,x+size,y+size,sx0,sy0,sx1,sy1,ICON_WIDTH,ICON_HEIGHT);
    }

    public static void meter(GuiGraphics g,int x,int y,int w,int h,double progress,int fill) {
        if (w<6 || h<5) return;
        slice(g,SLATE,x,y,w,h,3,2);
        int length=(int)Math.round((w-6)*Math.clamp(progress,0,1));
        if (length==0) return;
        g.fill(x+3,y+2,x+3+length,y+h-2,fill);
        g.fill(x+3,y+2,x+3+length,y+3,0x67fff3c0);
        if (h>7) g.fill(x+3,y+h-3,x+3+length,y+h-2,0x480d2029);
    }

    public static void action(GuiGraphics g,Font font,Component title,int x,int y,int w,int h,State state,boolean hot) {
        action(g,font,title,null,x,y,w,h,state,hot);
    }

    public static void action(GuiGraphics g,Font font,Component title,Icon glyph,int x,int y,int w,int h,State state,boolean hot) {
        card(g,x,y,w,h,state,hot);
        String text=title.getString();
        int art=glyph==null?0:h<=15?Math.min(12,h):Math.min(18,h);
        int gap=art==0?0:2;
        int available=Math.max(1,w-8-art-gap);
        float scale=Math.clamp(available/(float)Math.max(1,font.width(text)),.76f,1f);
        text=VillageUiTheme.ellipsize(font,text,(int)(available/scale));
        float labelX=x+(w-font.width(text)*scale-art-gap)/2f;
        if (glyph!=null) icon(g,glyph,Math.round(labelX),y+(h-art)/2,art);
        VillageUiTheme.drawStringScaled(g,font,text,labelX+art+gap,y+(h-8*scale)/2,
                state==State.LOCKED?MUTED:CREAM,scale);
    }

    private static void slice(GuiGraphics g,Tile tile,int x,int y,int w,int h,int cornerW,int cornerH) {
        if (w<2 || h<2) return;
        int dx=Math.min(cornerW,(w-1)/2), dy=Math.min(cornerH,(h-1)/2);
        sliceRow(g,tile,x,w,dx,y,y+dy,tile.y0,tile.y0+tile.cornerY);
        sliceRow(g,tile,x,w,dx,y+dy,y+h-dy,tile.y0+tile.cornerY,tile.y1-tile.cornerY);
        sliceRow(g,tile,x,w,dx,y+h-dy,y+h,tile.y1-tile.cornerY,tile.y1);
    }

    private static void sliceRow(GuiGraphics g,Tile tile,int x,int w,int corner,int y0,int y1,int v0,int v1) {
        int innerLeft=tile.x0+tile.cornerX, innerRight=tile.x1-tile.cornerX;
        region(g,SURFACES,x,y0,x+corner,y1,tile.x0,v0,innerLeft,v1,SURFACE_WIDTH,SURFACE_HEIGHT);
        region(g,SURFACES,x+corner,y0,x+w-corner,y1,innerLeft,v0,innerRight,v1,SURFACE_WIDTH,SURFACE_HEIGHT);
        region(g,SURFACES,x+w-corner,y0,x+w,y1,innerRight,v0,tile.x1,v1,SURFACE_WIDTH,SURFACE_HEIGHT);
    }

    private static void region(GuiGraphics g,Identifier art,int x0,int y0,int x1,int y1,int u0,int v0,int u1,int v1,
                               int artWidth,int artHeight) {
        if (x1<=x0 || y1<=y0) return;
        g.blitRegion(art,x0,y0,x1,y1,(float)u0/artWidth,(float)u1/artWidth,(float)v0/artHeight,(float)v1/artHeight);
    }

    public static final class Control extends Button {
        private final State state;
        private final Icon glyph;

        public Control(int x,int y,int width,int height,Component label,Runnable click,State state) {
            this(x,y,width,height,label,null,click,state);
        }

        public Control(int x,int y,int width,int height,Component label,Icon glyph,Runnable click,State state) {
            super(x,y,width,height,label,ignored -> click.run(),DEFAULT_NARRATION);
            this.state=state;
            this.glyph=glyph;
        }

        @Override protected void extractContents(GuiGraphicsExtractor extractor,int mouseX,int mouseY,float delta) {
            action(new GuiGraphics(extractor),Minecraft.getInstance().font,getMessage(),glyph,getX(),getY(),getWidth(),getHeight(),
                    active?state:State.LOCKED,active && (isHovered() || isFocused()));
        }
    }
}
