package de.quest.client.screen;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.JournalV3Visuals;
import de.quest.client.ui.VillageUiTheme;
import de.quest.network.JourneyPayload;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Test-only copy of the .62 Journey paint routine, driven by the same comparison fixtures. */
final class JourneyBaseline62 extends JournalScreen {
    private static final int CONTENT_X = 25, CONTENT_WIDTH = 470;
    private static final int JOURNEY_TOP = 70, JOURNEY_BOTTOM = 232, JOURNEY_GAP = 4;
    private static final int MUTED = 0xFF69513D, INK = 0xFF2D1B12, BODY = 0xFF5B4635, FRAME_LIGHT = 0xFFB88943;
    private final JourneyPayload.Path journeyPath;
    private final List<JourneyPayload.Node> rows;
    private int journeyScroll, journeyScrollMax;

    JourneyBaseline62(JournalScreenData data, JourneyPayload.Path path, JourneyPayload payload) {
        super(data);
        journeyPath = path;
        rows = payload.nodes().stream().filter(row -> row.path() == path).toList();
    }

    @Override protected float panelSizeFactor() { return 0.8736f * 1.10f; }

    @Override void drawJourneyTitle(GuiGraphics graphics, int left, int top) {
        JournalV3Visuals.title(graphics, font, Component.translatable("screen.village-quest.journal.title").getString(),
                left + 174, top + 3, 172);
    }

    @Override boolean journeyHasCompactFooter() { return false; }

    void scrollTo(int offset) { journeyScroll = offset; }

    private List<JourneyPayload.Node> journeyRows() { return rows; }

    private static String journeyText(String key) {
        return Component.translatable("screen.village-quest.journal.journey." + key).getString();
    }

    private String compact(String label, int width, float scale) {
        return VillageUiTheme.ellipsize(font, label, (int)(width / scale));
    }

    private static boolean within(int mx, int my, int x, int y, int width, int height) {
        return mx >= x && my >= y && mx < x + width && my < y + height;
    }

    private static String legacyHint(JourneyPayload.Node node) {
        return node.requirements().equals(Component.empty()) ? node.hint().getString()
                : node.hint().getString() + "\n" + node.requirements().getString();
    }

    private int journeyHeight(JourneyPayload.Node node) {
        int lines = VillageUiTheme.wrapScaledLines(font, legacyHint(node), CONTENT_WIDTH - 54, .84f).size();
        return 29 + lines * 9;
    }

    @Override void drawJourney(GuiGraphics g, int left, int top, int mx, int my) {
        int x = left + CONTENT_X;
        var paths = JourneyPayload.Path.values();
        int tabWidth = (CONTENT_WIDTH - JOURNEY_GAP * (paths.length - 1)) / paths.length;
        for (var path : paths) {
            int tabX = x + path.ordinal() * (tabWidth + JOURNEY_GAP);
            String label = journeyText("path." + path.name().toLowerCase(java.util.Locale.ROOT));
            VillageUiTheme.drawNavigationTab(g, font, tabX, top + 47, tabWidth, 17,
                    compact(label, tabWidth - 8, .82f), true,
                    within(mx, my, tabX, top + 47, tabWidth, 17), path == journeyPath);
        }
        var rows = journeyRows();
        int viewport = JOURNEY_BOTTOM - JOURNEY_TOP;
        int height = rows.stream().mapToInt(node -> journeyHeight(node) + JOURNEY_GAP).sum();
        journeyScrollMax = Math.max(0, height - viewport);
        scrollJourney(0);
        int y = top + JOURNEY_TOP - journeyScroll;
        g.enableScissor(x, top + JOURNEY_TOP, x + CONTENT_WIDTH, top + JOURNEY_BOTTOM);
        try {
            for (var node : rows) {
                int rowHeight = journeyHeight(node);
                if (y + rowHeight > top + JOURNEY_TOP && y < top + JOURNEY_BOTTOM) {
                    drawJourneyRow(g, node, x, y, rowHeight, mx, my, top);
                }
                y += rowHeight + JOURNEY_GAP;
            }
        } finally {
            g.disableScissor();
        }
        if (journeyScrollMax > 0) {
            int thumb = Math.max(12, viewport * viewport / height);
            int barY = top + JOURNEY_TOP + (viewport - thumb) * journeyScroll / journeyScrollMax;
            g.fill(x + CONTENT_WIDTH - 3, barY, x + CONTENT_WIDTH, barY + thumb, FRAME_LIGHT);
        }
    }

    private void drawJourneyRow(GuiGraphics g, JourneyPayload.Node node, int x, int y, int rowHeight,
                                int mx, int my, int top) {
        int rowWidth = CONTENT_WIDTH - 8;
        JournalV3Visuals.paper(g, x, y, rowWidth, rowHeight);
        int tone = switch (node.status()) {
            case COMPLETED, ACTIVE -> 0xFF28736B;
            case AVAILABLE, READY -> 0xFF946713;
            case PAUSED -> 0xFF8B592D;
            case LOCKED, UNKNOWN -> MUTED;
        };
        g.fill(x + 5, y + 5, x + 8, y + rowHeight - 5, tone);
        String icon = switch (node.path()) {
            case VILLAGE -> "village";
            case EXPLORER -> "compass";
            case KINGDOM -> "banner";
            case GUILD -> "handshake";
            case LEGEND -> "guide";
        };
        JournalV3Visuals.sprite(g, icon, x + 13, y + 5, 17, 17);
        boolean link = (!node.questId().isEmpty() && !node.questId().startsWith(JourneyPayload.ARCHIVE)) || node.journalAction() >= 0;
        int titleWidth = rowWidth - (link ? 150 : 34);
        String title = node.title().getString();
        JournalV3Visuals.heading(g, font, compact(title, titleWidth, .95f), x + 35, y + 6, titleWidth, .95f, INK);
        VillageUiTheme.drawStringScaled(g, font, journeyText("status." + node.status().name().toLowerCase(java.util.Locale.ROOT)),
                x + 35, y + 17, tone, .78f);
        if (link) {
            int actionX = x + rowWidth - 110;
            JournalV3Visuals.action(g, font, journeyText("open"), actionX, y + 6, 103, 16,
                    my >= top + JOURNEY_TOP && my < top + JOURNEY_BOTTOM && within(mx, my, actionX, y + 6, 103, 16));
        }
        VillageUiTheme.drawWrappedScaled(g, font, legacyHint(node), x + 35, y + 28,
                CONTENT_WIDTH - 54, BODY, .84f, Integer.MAX_VALUE);
    }

    private void scrollJourney(int delta) {
        journeyScroll = Math.clamp(journeyScroll + delta, 0, journeyScrollMax);
    }

}
