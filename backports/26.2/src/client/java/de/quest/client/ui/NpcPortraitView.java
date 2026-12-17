package de.quest.client.ui;

import de.quest.client.compat.GuiGraphics;
import de.quest.kingdom.NpcPortrait;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

public final class NpcPortraitView {
    private NpcPortraitView() {}

    public static void draw(GuiGraphics graphics,Identifier skin,int x,int y,int size) {
        if (NpcPortrait.NONE.equals(skin)) return;
        graphics.fill(x-1,y-1,x+size+1,y+size+1,0xffad8550);
        graphics.fill(x,y,x+size,y+size,0xff392a21);
        var pose=graphics.pose();
        pose.pushMatrix();
        pose.translate(x,y);
        pose.scale(size/8f,size/8f);
        graphics.blit(RenderPipelines.GUI_TEXTURED,skin,0,0,8,8,8,8,64,64);
        graphics.blit(RenderPipelines.GUI_TEXTURED,skin,0,0,40,8,8,8,64,64);
        pose.popMatrix();
    }
}
