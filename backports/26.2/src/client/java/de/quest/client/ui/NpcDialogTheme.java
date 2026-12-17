package de.quest.client.ui;

import de.quest.client.compat.GuiGraphics;
import net.minecraft.resources.Identifier;

public final class NpcDialogTheme {
    private NpcDialogTheme() {}

    public static void frame(GuiGraphics g,int x,int y,int w,int h) {
        g.fill(x+1,y,x+w-1,y+h,0xff775233);
        g.fill(x,y+1,x+w,y+h-1,0xffa27545);
        g.fill(x+2,y+2,x+w-2,y+h-2,0xff38261f);
        g.fill(x+3,y+3,x+w-3,y+4,0xffc3995a);
        g.fill(x+4,y+h-4,x+w-4,y+h-3,0xff694529);
        for (int corner : new int[]{x+5,x+w-12}) {
            g.fill(corner,y+5,corner+7,y+6,0xffd6b17c);
            g.fill(corner+3,y+6,corner+5,y+9,0xff7c6a42);
        }
    }

    public static void portrait(GuiGraphics g,Identifier skin,int x,int y,int size) {
        g.fill(x-3,y-3,x+size+3,y+size+3,0xff6d4c30);
        g.fill(x-2,y-2,x+size+2,y+size+2,0xffdfb675);
        NpcPortraitView.draw(g,skin,x,y,size);
        g.fill(x-2,y-2,x+1,y-1,0xfffae0aa);
        g.fill(x+size-1,y+size+1,x+size+2,y+size+2,0xffe6c187);
    }

    public static void icon(GuiGraphics g,String state,int x,int y,int size) {
        var path=Identifier.parse("village-quest:textures/gui/ui/dialog/"+state+".png");
        VillageUiTheme.blitScaled(g,path,x,y,size,size,16,16);
    }
}
