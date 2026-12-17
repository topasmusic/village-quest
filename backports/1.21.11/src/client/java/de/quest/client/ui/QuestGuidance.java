package de.quest.client.ui;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.config.QuestTrackerFocus;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

public final class QuestGuidance {
    private QuestGuidance() {}
    public static boolean arrival(Component objective) {
        return switch (key(objective)) {
            case "message.village-quest.promise.next.arrival", "quest.village-quest.tracker.freight.arrival" -> true;
            default -> false;
        };
    }

    public static String key(Component objective) {
        return objective != null && objective.getContents() instanceof TranslatableContents text ? text.getKey() : "";
    }

    public static boolean contracts(Component objective) {
        String key = key(objective);
        if (key.startsWith("quest.village-quest.tracker.freight.")) return true;
        if (!key.startsWith("message.village-quest.promise.next.")) return false;
        return switch (key.substring(key.lastIndexOf('.') + 1)) {
            case "contract", "no_offer", "load", "arrival", "other_contract", "wait_stock" -> true;
            default -> false;
        };
    }

    public static boolean routes(Component objective) {
        String key = key(objective);
        return contracts(objective) || key.equals("message.village-quest.promise.next.route")
                || key.equals("message.village-quest.promise.next.route_ready")
                || key.equals("message.village-quest.promise.next.route_survey")
                || key.equals("message.village-quest.promise.next.route_resume")
                || key.equals("message.village-quest.promise.next.route_blocked")
                || key.equals("message.village-quest.promise.next.register_home")
                || key.equals("message.village-quest.promise.next.register_destination")
                || key.equals("message.village-quest.promise.next.route_origin")
                || key.equals("message.village-quest.promise.next.repair_route");
    }

    public static boolean council(Component objective) {
        return switch (key(objective)) {
            case "message.village-quest.promise.next.council", "message.village-quest.promise.next.apologize",
                    "message.village-quest.promise.next.reopen", "message.village-quest.promise.next.friendship" -> true;
            default -> false;
        };
    }

    public static boolean kingdom(Component objective) {
        return key(objective).startsWith("quest.village-quest.story.crowns_and_compacts.next.");
    }

    public static boolean pinnedAllows(Component objective) {
        String id = QuestTrackerFocus.current().quest();
        if (id.isEmpty()) return true;
        String key = key(objective);
        return key.startsWith("message.village-quest.promise.next.") && id.equals("special:promise")
                || key.startsWith("quest.village-quest.tracker.freight.") && id.startsWith("special:freight:")
                || kingdom(objective) && id.equals("story:kingdom:crowns_and_compacts");
    }

    public static void frame(GuiGraphics graphics, int x, int y, int width, int height) {
        if (width < 10 || height < 9) return;
        int glow = 0x55FFC64E;
        int light = 0xFFFFECAB;
        int shadow = 0xFF71430E;
        graphics.fill(x, y, x + width, y + 2, light);
        graphics.fill(x, y + height - 2, x + width, y + height, light);
        graphics.fill(x, y + 2, x + 2, y + height - 2, light);
        graphics.fill(x + width - 2, y + 2, x + width, y + height - 2, light);
        graphics.fill(x + 2, y + 2, x + width - 2, y + 3, glow);
        graphics.fill(x + 2, y + height - 3, x + width - 2, y + height - 2, glow);
        // Pixel star marks the action even when the frame color is hard to distinguish.
        int starX = x + 6, starY = y + 4;
        graphics.fill(starX - 4, starY - 1, starX + 5, starY + 2, shadow);
        graphics.fill(starX - 1, starY - 4, starX + 2, starY + 5, shadow);
        graphics.fill(starX - 3, starY, starX + 4, starY + 1, light);
        graphics.fill(starX, starY - 3, starX + 1, starY + 4, light);
    }
}
