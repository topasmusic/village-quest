package de.quest.client.hud;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.VillageUiTheme;
import de.quest.ferry.FerryDiscovery;
import de.quest.network.FerryReadingPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class FerryHintHud {
    private static FerryReadingPayload.Hint hint;
    private static ClientLevel hintLevel;
    private static long expires;

    private FerryHintHud() {}

    public static void register() {
        HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR,
                Identifier.fromNamespaceAndPath("village-quest", "ferry_hint"),
                (extractor, delta) -> render(new GuiGraphics(extractor)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            hint = null;
            hintLevel = null;
        });
    }

    public static void receive(Minecraft client, FerryReadingPayload.Hint next) {
        if (client.level == null || !client.level.dimension().identifier().equals(next.dimension())) return;
        hint = next;
        hintLevel = client.level;
        expires = client.level.getGameTime() + 14;
    }

    private static void render(GuiGraphics graphics) {
        var client = Minecraft.getInstance();
        if (hint == null || client.level == null || client.level != hintLevel
                || client.level.getGameTime() >= expires || client.gui.screen() != null || client.gui.hud.isHidden()
                || client.player == null || client.player.isSpectator()) return;
        if (!(client.player.pick(5, 1, false) instanceof net.minecraft.world.phys.BlockHitResult hit)
                || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK
                || !hit.getBlockPos().equals(hint.position())) return;
        var name = FerryDiscovery.text(hint.fragment() ? "hint.fragment" : "reading." + hint.entry() + ".title");
        String text = Component.translatable("quest.village-quest.ferry.hint.use", name,
                client.options.keyUse.getTranslatedKeyMessage()).getString();
        int width = client.font.width(text);
        int x = (graphics.guiWidth() - width) / 2;
        VillageUiTheme.drawStringScaled(graphics, client.font, text, x, graphics.guiHeight() / 2 + 12, 0xFFF4E7CF, 1f);
    }
}
