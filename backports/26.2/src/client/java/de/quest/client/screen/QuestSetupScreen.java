package de.quest.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.client.compat.GuiGraphics;
import de.quest.client.config.VillageQuestClientConfig;
import de.quest.client.config.GameplayStats;
import de.quest.client.ui.VillageUiTheme;
import de.quest.config.VillageQuestServerConfig.AdventureProfile;
import de.quest.config.VillageQuestServerConfig.CaravanVisualMode;
import de.quest.config.WorldQuestSettings;
import de.quest.client.network.ClientQuestNetworking;
import de.quest.network.QuestSetupPayloads;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Small journal setup board. World controls always reflect a server-issued session. */
public final class QuestSetupScreen extends CompatScreen {
    private static final int W = JournalScreen.WINDOW_WIDTH, INK = 0xFF493721;
    static int panelHeight() { return JournalScreen.WINDOW_HEIGHT; }
    private static final int PERSONAL_X = W / 2 + 11, COLUMN_WIDTH = W / 2 - 29;
    private QuestSetupPayloads.View view;
    private WorldQuestSettings settings;
    private final boolean[] personal = new boolean[6];
    private final List<Control> controls = new ArrayList<>();
    private boolean pending;
    private String localError = "";
    private record Control(int x, int y, int width, int height, Runnable action) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + width && my >= y && my < y + height; }
    }
    public QuestSetupScreen(QuestSetupPayloads.View view) {
        super(Component.translatable("screen.village-quest.setup.title")); update(view);
    }
    public void update(QuestSetupPayloads.View next) {
        if (next.status() == QuestSetupPayloads.View.SAVED) {
            if (pending && next.session().equals(view.session())) {
                pending = false;
                super.onClose();
            }
            return;
        }
        view = next; settings = next.settings(); pending = false; localError = "";
        var p = VillageQuestClientConfig.get().presentation();
        personal[0] = next.tracker(); personal[1] = next.minimap(); personal[2] = p.questNotifications();
        personal[3] = p.caravanNotifications(); personal[4] = p.sounds(); personal[5] = p.speechBubbles();
    }
    private static String text(String suffix, Object... args) {
        return Component.translatable("screen.village-quest.setup." + suffix, args).getString();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        // Minecraft 26.3 extracts the screen background before this content pass.
        // Requesting the vanilla blur here again crashes with 'Can only blur once per frame'.
        int panelHeight = panelHeight();
        float scale = beginResponsivePanel(g, W, panelHeight);
        try {
            controls.clear();
            int x = (width - W) / 2, y = (height - panelHeight) / 2;
            int mx = responsiveMouseX(mouseX, W, panelHeight), my = responsiveMouseY(mouseY, W, panelHeight);
            // One thin wood edge, the established VQ parchment, no ornamental frame assets.
            g.fill(x, y, x + W, y + panelHeight, 0xFF604125);
            VillageUiTheme.drawPaper(g, x + 3, y + 3, W - 6, panelHeight - 6);
            VillageUiTheme.drawStringScaled(g, font, text(view.firstRun() ? "title" : "settings"), x + 18, y + 14, INK, 1.2f);
            button(g, x + W - 33, y + 9, 22, 20, "×", !pending, mx, my, this::onClose);
            VillageUiTheme.drawWrappedScaled(g, font, text(view.firstRun() ? "intro" : "edit_intro"), x + 18, y + 37, W - 40, INK, .8f, 3);
            VillageUiTheme.drawStringScaled(g, font, text("world"), x + 18, y + 66, INK, .95f);
            VillageUiTheme.drawStringScaled(g, font, text("personal"), x + PERSONAL_X, y + 66, INK, .95f);
            g.fill(x + W / 2, y + 65, x + W / 2 + 1, y + 232, 0x554F321B);
            String[] labels = {"calendar", "profile", "cooldown", "caravans"};
            String[] values = {text(settings.minecraftCalendar() ? "minecraft" : "realtime"),
                    text("profile." + settings.profile().name().toLowerCase(java.util.Locale.ROOT)),
                    text(settings.storyCooldown() ? "on" : "off"),
                    text("caravans." + settings.caravans().name().toLowerCase(java.util.Locale.ROOT))};
            for (int i = 0; i < labels.length; i++) {
                int row = y + 84 + i * 32, index = i;
                VillageUiTheme.drawStringScaled(g, font, text(labels[i]), x + 18, row, INK, .8f);
                button(g, x + 18, row + 10, COLUMN_WIDTH, 19, values[i], view.editable() && !pending, mx, my, () -> cycle(index));
                if (mx >= x + 18 && mx < x + 18 + COLUMN_WIDTH && my >= row && my < row + 29) {
                    var lines = new ArrayList<Component>();
                    lines.add(Component.translatable("screen.village-quest.setup." + labels[i] + ".help"));
                    if (!view.editable()) lines.add(Component.translatable("screen.village-quest.setup.locked_help"));
                    g.setTooltipForNextFrame(font, lines, mx, my);
                }
            }
            int[] toggles = {0, 1, 4, 5};
            String[] labelsPersonal = {"tracker", "minimap", "sounds", "speech"};
            for (int i = 0; i < toggles.length; i++) {
                int index = toggles[i];
                button(g, x + PERSONAL_X, y + 84 + i * 21, COLUMN_WIDTH, 18,
                        text(labelsPersonal[i]) + ": " + text(personal[index] ? "on" : "off"), !pending, mx, my,
                        () -> personal[index] = !personal[index]);
            }
            button(g, x + PERSONAL_X, y + 168, COLUMN_WIDTH, 18, text("chat.title"), !pending, mx, my,
                    () -> minecraft.gui.setScreen(new ChatNotificationsScreen(this)));
            if (GameplayStats.available()) {
                String choice = Component.translatable(GameplayStats.enabled()
                        ? "screen.village-quest.stats.yes" : "screen.village-quest.stats.no").getString();
                button(g, x + PERSONAL_X, y + 189, COLUMN_WIDTH, 18,
                        Component.translatable("screen.village-quest.stats.setting", choice).getString(), !pending, mx, my, () -> {
                            if (GameplayStats.enabled()) {
                                if (!GameplayStats.choose(false)) localError = text("local_error");
                            } else minecraft.gui.setScreen(new StatsConsentScreen(this));
                        });
                if (mx >= x + PERSONAL_X && mx < x + PERSONAL_X + COLUMN_WIDTH && my >= y + 189 && my < y + 207) {
                    g.setTooltipForNextFrame(font, List.of(
                            Component.translatable("screen.village-quest.stats.tooltip.versions"),
                            Component.translatable("screen.village-quest.stats.tooltip.events"),
                            Component.translatable(GameplayStats.localMode() ? "screen.village-quest.stats.tooltip.local" : "screen.village-quest.stats.tooltip.public")), mx, my);
                }
            }
            if (GameplayStats.available()) button(g,x+PERSONAL_X,y+210,COLUMN_WIDTH,18,
                    Component.translatable("screen.village-quest.stats.feedback.open").getString(), !pending, mx,my,
                    () -> minecraft.gui.setScreen(new StatsFeedbackScreen(this)));
            String status = !localError.isEmpty() ? localError : view.status() > 0 ? text("error." + view.status())
                    : pending ? text("saving") : text(view.editable() ? "world_scope" : "locked");
            VillageUiTheme.drawWrappedScaled(g, font, status, x + 18, y + 238, W - 36,
                    !localError.isEmpty() || view.status() > 0 ? 0xFF9A372C : INK, .78f, 3);
            button(g, x + 18, y + 265, COLUMN_WIDTH, 21, text("defaults"), !pending, mx, my, this::recommended);
            button(g, x + PERSONAL_X, y + 265, COLUMN_WIDTH, 21, text("save"), !pending, mx, my, this::save);
        } finally { endResponsivePanel(g, scale); }
    }
    private void cycle(int index) {
        settings = switch (index) {
            case 0 -> new WorldQuestSettings(!settings.minecraftCalendar(), settings.profile(), settings.storyCooldown(), settings.caravans());
            case 1 -> new WorldQuestSettings(settings.minecraftCalendar(), AdventureProfile.values()[(settings.profile().ordinal() + 1) % 3], settings.storyCooldown(), settings.caravans());
            case 2 -> new WorldQuestSettings(settings.minecraftCalendar(), settings.profile(), !settings.storyCooldown(), settings.caravans());
            default -> new WorldQuestSettings(settings.minecraftCalendar(), settings.profile(), settings.storyCooldown(), CaravanVisualMode.values()[(settings.caravans().ordinal() + 1) % 3]);
        };
    }
    private void recommended() {
        if (view.editable()) settings = WorldQuestSettings.recommended();
        var p = VillageQuestClientConfig.Presentation.recommended();
        personal[0] = p.tracker(); personal[1] = p.minimap();
        personal[4] = p.sounds(); personal[5] = p.speechBubbles();
        save();
    }
    private void save() {
        if (pending || !ClientPlayNetworking.canSend(QuestSetupPayloads.Save.ID)) return;
        var p = new VillageQuestClientConfig.Presentation(personal[0], personal[1], personal[2], personal[3], personal[4], personal[5]);
        if (!VillageQuestClientConfig.get().savePresentation(p)) { localError = text("local_error"); return; }
        ClientQuestNetworking.syncPreferences();
        pending = true;
        ClientPlayNetworking.send(new QuestSetupPayloads.Save(view.session(), true,
                view.editable() && !settings.equals(view.settings()), settings, personal[0], personal[1]));
    }
    private void button(GuiGraphics g, int x, int y, int w, int h, String label, boolean enabled,
                        int mx, int my, Runnable action) {
        var control = new Control(x, y, w, h, action);
        VillageUiTheme.drawButton(g, font, x, y, w, h, label, enabled, control.contains(mx, my), false);
        if (enabled) controls.add(control);
    }
    @Override protected boolean handleMouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.handleMouseClicked(click, doubled);
        int panelHeight = panelHeight();
        int mx = responsiveMouseX(click.x(), W, panelHeight), my = responsiveMouseY(click.y(), W, panelHeight);
        for (var control : List.copyOf(controls)) if (control.contains(mx, my)) { control.action.run(); return true; }
        return super.handleMouseClicked(click, doubled);
    }
    @Override public void onClose() {
        if (pending) return;
        if (ClientPlayNetworking.canSend(QuestSetupPayloads.Save.ID))
            ClientPlayNetworking.send(new QuestSetupPayloads.Save(view.session(), false, false, view.settings(), personal[0], personal[1]));
        super.onClose();
    }
}
