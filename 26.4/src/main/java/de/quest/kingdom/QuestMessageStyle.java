package de.quest.kingdom;

import de.quest.config.ChatNotice;
import de.quest.config.ClientPreferenceService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;

/** Village Quest chat prefix and the categories of explicitly optional notices. */
public final class QuestMessageStyle {
    private static final String PREFIX = "[VQ] ";
    private QuestMessageStyle() {}

    public static Component prefix(Component message) {
        if (message.getString().startsWith(PREFIX)) return message;
        return Component.empty().append(Component.literal(PREFIX).withStyle(ChatFormatting.GOLD)).append(message);
    }

    public static Component present(ServerPlayer player, Component message) {
        if (message == null || !isVillageQuest(message, 0) || message.getString().isBlank()) return message;
        var category = message.getContents() instanceof TranslatableContents text ? notice(text.getKey()) : null;
        return category == null || ClientPreferenceService.allows(player, category) ? prefix(message) : null;
    }

    public static void notify(ServerPlayer player, ChatNotice category, Component message) {
        if (ClientPreferenceService.allows(player, category)) player.sendSystemMessage(message, false);
    }

    private static boolean isVillageQuest(Component message, int depth) {
        if (depth >= 8) return false;
        if (message.getContents() instanceof TranslatableContents text
                && text.getKey().contains(".village-quest.")) return true;
        for (var child : message.getSiblings()) if (isVillageQuest(child, depth + 1)) return true;
        return false;
    }

    static ChatNotice notice(String key) {
        return switch (key) {
            case "message.village-quest.trade_route.provisional_unlocked",
                 "message.village-quest.trade_route.yard_unlocked",
                 "message.village-quest.questmaster.story_unlocked",
                 "message.village-quest.questmaster.special_unlocked",
                 "message.village-quest.questmaster.shard_special_unlocked",
                 "message.village-quest.roadwarden_horn.awarded" -> ChatNotice.DISCOVERY;
            case "quest.village-quest.hall.finished",
                 "quest.village-quest.hall.phase_complete",
                 "quest.village-quest.hall.dedication_visit" -> ChatNotice.BUILD;
            case "message.village-quest.guild_intro.daily_complete",
                 "message.village-quest.questtracker.auto_enabled" -> ChatNotice.TUTORIAL;
            case "message.village-quest.story.ready" -> ChatNotice.QUEST;
            case "message.village-quest.trade_route.event.resolved",
                 "message.village-quest.caravan_crew.life_lost" -> ChatNotice.TRADE;
            default -> null;
        };
    }
}
