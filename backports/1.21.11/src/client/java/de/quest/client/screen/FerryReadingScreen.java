package de.quest.client.screen;

import de.quest.client.ui.VillageUiTheme.ButtonTone;
import de.quest.ferry.FerryDiscovery;
import java.util.List;
import net.minecraft.network.chat.Component;

public final class FerryReadingScreen extends InvestigationScreen {
    private final Component entry;

    public FerryReadingScreen(String key) {
        super(FerryDiscovery.text("reading." + key + ".title"),"book");
        entry = FerryDiscovery.text("reading." + key + ".body");
    }

    @Override protected void init() {
        layout(null,List.of(Paragraph.body(entry)),1,0,false);
        action(Component.translatable("gui.done"),left+ACTION_INSET,footerY(0),actionWidth(),ButtonTone.PAPER,this::onClose);
    }
}
