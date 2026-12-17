package de.quest.client.ui;

import de.quest.client.compat.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Keeps native focus, click sounds and narration with Village Quest's button art. */
public final class VillageButton extends Button {
    private final VillageUiTheme.ButtonTone tone;

    public VillageButton(int x, int y, int width, int height, Component label, Runnable action) {
        this(x,y,width,height,label,action,VillageUiTheme.ButtonTone.OAK);
    }

    public VillageButton(int x, int y, int width, int height, Component label, Runnable action, VillageUiTheme.ButtonTone tone) {
        super(x, y, width, height, label, ignored -> action.run(), DEFAULT_NARRATION);
        this.tone=tone;
    }

    @Override protected void extractContents(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float delta) {
        VillageUiTheme.drawButton(new GuiGraphics(extractor), Minecraft.getInstance().font, getX(), getY(),
                getWidth(), getHeight(), getMessage().getString(), active, isHovered(), isFocused(), tone);
    }
}
