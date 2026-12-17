package de.quest.quest;

import de.quest.ambient.EncounterQuestService;
import de.quest.caravan.TradeGuildService;
import de.quest.data.QuestState;
import de.quest.party.QuestPartyService;
import de.quest.ferry.PhaseBAdventure;
import de.quest.ferry.FerryRuneAdventure;
import de.quest.guildtown.GuildTownProgress;
import de.quest.guildtown.GuildTownService;
import de.quest.quest.special.SpecialQuestService;
import de.quest.quest.special.FriendsQuestService;
import de.quest.quest.story.StoryQuestService;
import de.quest.kingdom.InnDrawingService;
import de.quest.kingdom.LivingWorldStories;
import de.quest.kingdom.LocalStoryConversations;
import de.quest.network.Payloads.JournalActionPayload;
import de.quest.pilgrim.PilgrimContractService;
import de.quest.quest.daily.DailyQuestService;
import de.quest.quest.special.RaphaelQuestService;
import de.quest.quest.weekly.WeeklyQuestService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Server-owned, single-use capabilities for the actionable entries shown in a journal. */
final class QuestAbandonment {
    private static final int CONFIRMATION_TICKS = 120 * 20;
    private static final Map<UUID, Map<String, Offer>> OFFERS = new HashMap<>();

    private record Offer(UUID token, JournalActiveQuest quest, int generation, long expires) {
        boolean matches(JournalActiveQuest current, int generation, long now) {
            return this.generation == generation && now <= expires && quest.equals(current);
        }
    }

    private QuestAbandonment() {}

    static List<JournalActiveQuest> snapshot(ServerLevel world, ServerPlayer actor, List<JournalActiveQuest> journal) {
        var previous = OFFERS.getOrDefault(actor.getUUID(), Map.of());
        var current = new HashMap<String, Offer>();
        var result = new ArrayList<JournalActiveQuest>(journal.size());
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        long now = world.getServer().overworld().getGameTime();
        for (var quest : journal) {
            var id = quest.entry().id();
            if (!supported(world, actor, quest)) {
                result.add(new JournalActiveQuest(quest.entry(), quest.details(), quest.cancelAction(), null, blocked(world, actor, quest)));
                continue;
            }
            var offer = previous.get(id);
            if (offer == null || !offer.matches(quest, data.progressGeneration(), now))
                offer = new Offer(UUID.randomUUID(), quest, data.progressGeneration(), now + CONFIRMATION_TICKS);
            current.put(id, offer);
            result.add(new JournalActiveQuest(quest.entry(), quest.details(), quest.cancelAction(), offer.token(),
                    effect(world, actor, quest)));
        }
        OFFERS.put(actor.getUUID(), current);
        return List.copyOf(result);
    }

    private static Component note(String key) {
        return Component.translatable("screen.village-quest.journal.abandon." + key);
    }

    private static Component blocked(ServerLevel world, ServerPlayer actor, JournalActiveQuest quest) {
        String id = quest.entry().id();
        if (id.startsWith("special:freight:")) return note("settlement");
        if (id.startsWith("pilgrim:") || id.startsWith("special:guild_project:")) return note("shared");
        if (id.startsWith("hall:")) return note("hall");
        if (id.startsWith("story:")) {
            var arc = de.quest.quest.story.StoryArcType.fromId(id.substring(id.lastIndexOf(':') + 1));
            if (arc != null) {
                int chapter = StoryQuestService.chapterIndex(world, actor.getUUID(), arc);
                if (QuestPartyService.isSharedStoryMember(world, actor.getUUID(), arc, chapter)) return note("shared");
                var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
                if (data.hasStoryFlag(de.quest.quest.story.StoryQuestKeys.sharedTurnInConsumed(arc, chapter)))
                    return note("committed");
            }
        }
        return note(switch (id) {
            case "special:relic" -> "ring_issued";
            case "special:surveyor_compass" -> "calibration";
            case "special:friend:marius" -> "raid";
            case "special:friend:lutte" -> "ordered_map";
            case "special:promise" -> "village_promise";
            case "special:story_rewards", "special:guild_project_rewards" -> "reward_ready";
            case "special:ferry_wizard", "special:ferry_adventure", "special:ferry_road", "story:core:ferry_road",
                    "special:regional_masons", "special:regional_road", "special:regional_supply", "special:notice_post_story" -> "committed";
            case "story:core:shrines_between_roads" -> "shrine_core";
            default -> id.startsWith("story:") ? "shared" : "protected";
        });
    }

    private static Component effect(ServerLevel world, ServerPlayer actor, JournalActiveQuest quest) {
        String id = quest.entry().id();
        if (id.equals("special:relic")) return note("relic");
        if (id.equals("story:core:the_empty_caravan")
                && StoryQuestService.hasStoryFlag(world, actor.getUUID(), de.quest.quest.story.StoryQuestKeys.EMPTY_CARAVAN_PEACEFUL_SUPPLIES))
            return note("checkpoint");
        if (id.startsWith("special:expedition_") || id.equals("special:ferry_adventure")
                || id.equals("story:kingdom:crowns_and_compacts") || id.equals("story:core:ferry_road")
                || id.equals("special:ferry_road")) return note("checkpoint");
        return Component.empty();
    }

    static void closed(UUID owner) { OFFERS.remove(owner); }

    static boolean consume(ServerLevel world, ServerPlayer actor, JournalActiveQuest quest, UUID token) {
        var entries = OFFERS.get(actor.getUUID());
        var id = quest.entry().id();
        var offer = entries == null ? null : entries.get(id);
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        if (offer == null || !offer.token().equals(token)
                || !offer.matches(quest, data.progressGeneration(), world.getServer().overworld().getGameTime())
                || !supported(world, actor, quest)) return false;
        entries.remove(id);
        return true;
    }

    static boolean supported(ServerLevel world, ServerPlayer actor, JournalActiveQuest quest) {
        var id = quest.entry().id();
        var player = actor.getUUID();
        if (SpecialQuestService.canAbandon(world, actor, id) || FriendsQuestService.canAbandon(world, actor, id)
                || StoryQuestService.canAbandon(world, actor, id) || PhaseBAdventure.canAbandon(world, actor, id)
                || LocalStoryConversations.canAbandon(world, actor, id) || FerryRuneAdventure.canAbandon(world, actor, id)) return true;
        if (id.startsWith("story:local:") || id.startsWith("story:commission:")) return true;
        if (id.startsWith("pilgrim:")) return PilgrimContractService.canAbandon(world, player);
        if (id.startsWith("special:freight:")) return TradeGuildService.canAbandon(world, player);
        if (id.equals(RaphaelQuestService.TRACKER)) return RaphaelQuestService.active(actor.level(), player);
        if (id.equals(InnDrawingService.TRACKER)) return true;
        return switch (quest.cancelAction()) {
            case JournalActionPayload.ACTION_CANCEL_DAILY, JournalActionPayload.ACTION_CANCEL_WEEKLY,
                    JournalActionPayload.ACTION_ABANDON_SPECIALIST, 2 -> true;
            default -> false;
        };
    }

    static void reset(ServerLevel world, ServerPlayer actor, JournalActiveQuest quest) {
        var id = quest.entry().id();
        var player = actor.getUUID();
        if (SpecialQuestService.abandon(world, actor, id) || FriendsQuestService.abandon(world, actor, id)
                || StoryQuestService.abandon(world, actor, id) || PhaseBAdventure.abandon(world, actor, id)
                || LocalStoryConversations.abandon(world, actor, id) || FerryRuneAdventure.abandon(world, actor, id)) return;
        if (id.startsWith("story:commission:")) GuildTownService.abandonCommission(world, actor);
        else if (id.startsWith("story:local:")) {
            var quests = QuestState.get(world.getServer());
            if (GuildTownProgress.abandonStory(quests.getPlayerData(player))) quests.setDirty();
        }
        else if (id.startsWith("pilgrim:")) PilgrimContractService.abandon(world, player);
        else if (id.startsWith("special:freight:")) TradeGuildService.abandon(world, player);
        else if (id.equals(RaphaelQuestService.TRACKER)) RaphaelQuestService.abandon(actor);
        else if (id.equals(InnDrawingService.TRACKER)) InnDrawingService.abandon(actor);
        else switch (quest.cancelAction()) {
            case JournalActionPayload.ACTION_CANCEL_DAILY -> DailyQuestService.cancelToday(world, player);
            case JournalActionPayload.ACTION_CANCEL_WEEKLY -> WeeklyQuestService.cancelThisWeek(world, player);
            case JournalActionPayload.ACTION_ABANDON_SPECIALIST -> LivingWorldStories.abandon(actor, id);
            case 2 -> EncounterQuestService.cancel(actor);
            default -> { }
        }
    }
}
