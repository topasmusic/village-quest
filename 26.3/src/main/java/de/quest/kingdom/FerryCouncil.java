package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import de.quest.ferry.FerryDiscovery;
import de.quest.ferry.FerryStory;
import de.quest.ferry.FerryWizard;
import de.quest.ferry.FerryRuneAdventure;
import de.quest.quest.story.StoryArcType;
import de.quest.quest.story.StoryLane;
import de.quest.quest.story.StoryQuestService;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** All buttons are evaluated twice by LocalStoryConversations, including location and the current speaker. */
final class FerryCouncil {
    record Option(String topic, Component label, String action, String road, Component requirement) {}
    private FerryCouncil() {}

    static List<Option> options(ServerLevel world, ServerPlayer player, PlayerQuestData data, KingdomPersonRegistry.View person) {
        boolean inn = person.role() == KingdomPersonRegistry.Role.INNKEEPER;
        if (!inn && person.role() != KingdomPersonRegistry.Role.LEADER) return List.of();
        String road = FerryDiscovery.road(data);
        var options = new ArrayList<Option>();
        var state = LivingKingdomsState.get(world.getServer());
        for (String exhibit : state.ferryExhibits(person.village(), road)) {
            add(options, person, exhibit, "exhibit");
            if (!state.ferryMarketHome(person.village(), exhibit).isEmpty()) add(options, person, exhibit, "market");
        }
        if (inn) {
            if (FerryWizard.vaultMapAvailable(data)) add(options, person, "wizard", "vault_map");
            else add(options, person, "wizard", FerryWizard.lessonActive(data) ? "resume_wizard" : "wizard",
                    FerryWizard.lessonRequirement(player, data));
            if (FerryRuneAdventure.canDiscussRecovery(data)) add(options, person, "wizard", "rune_recovery");
            String rumourAction = road.isEmpty() ? "rumour" : "other_rumour";
            FerryDiscovery.rumour(world, person.position(), road).ifPresent(rumour ->
                    add(options, person, rumour.road(), rumourAction));
        } else if (FerryRuneAdventure.canReport(data, false)) {
            add(options, person, FerryRuneAdventure.rulingKey(data), "adventure_charter");
            if (FerryRuneAdventure.canReport(data, true))
                add(options, person, FerryRuneAdventure.rulingKey(data), "adventure_map");
        } else if (!FerryRuneAdventure.ruling(data).isEmpty()
                && state.canManageVillage(player.getUUID(), person.village())
                && state.ferryRuling(person.village(), FerryRuneAdventure.rulingKey(data)).isEmpty()) {
            add(options, person, FerryRuneAdventure.rulingKey(data), "adventure_file");
        }
        String alternate = FerryDiscovery.alternateRoad(world, data);
        if (!alternate.isEmpty()) add(options, person, alternate, "switch");
        if (road.isEmpty()) return options;
        String ruling = state.ferryRuling(person.village(), road);

        var active = data.getActiveStoryArc(StoryLane.CORE);
        if (!FerryDiscovery.road(data).isEmpty() && active == null && !data.hasStoryCompleted(StoryArcType.FERRY_ROAD.id()))
            add(options, person, road, "accept");
        if (FerryDiscovery.canRecover(world, data)) add(options, person, road, "recover");
        if (!inn && FerryStory.ready(data)) {
            String decision = FerryStory.decision(data);
            if (active == StoryArcType.FERRY_ROAD && decision.isEmpty()) {
                add(options, person, road, "charter");
                if (FerryStory.hasMap(data)) add(options, person, road, "map");
                add(options, person, road, "defer");
            }
            if ((decision.equals("charter") || decision.equals("map")) && ruling.isEmpty()
                    && state.canManageVillage(player.getUUID(), person.village())) add(options, person, road, "file");
        }
        return options;
    }

    private static void add(List<Option> options, KingdomPersonRegistry.View person, String road, String action) {
        add(options, person, road, action, Component.empty());
    }

    private static void add(List<Option> options, KingdomPersonRegistry.View person, String road, String action, Component requirement) {
        String label = action.startsWith("adventure_") ? action.substring("adventure_".length()) : action;
        options.add(new Option("ferry." + person.village() + "." + road + "." + action,
                FerryDiscovery.text("action." + label), action, road, requirement));
    }

    static boolean discuss(ServerLevel world, ServerPlayer player, KingdomNpcEntity npc, KingdomPersonRegistry.View person,
                           PlayerQuestData data, String topic) {
        var option = options(world, player, data, person).stream().filter(o -> o.topic.equals(topic)).findFirst().orElse(null);
        if (option == null) return false;
        String action = option.action;
        var state = LivingKingdomsState.get(world.getServer());
        String road = option.road;
        if (action.equals("rune_recovery")) return FerryRuneAdventure.discussRecovery(world, player);
        if (action.equals("vault_map")) {
            var village=state.village(person.village()).orElse(null);
            if (village!=null && de.quest.ferry.PhaseBAdventure.trusted(data,person.village()))
                return FerryWizard.collectVaultMap(world,player,village.arrival().atY(0));
            return FerryWizard.collectVaultMap(world,player);
        }
        if (action.equals("wizard") || action.equals("resume_wizard")) {
            var village = state.village(person.village()).orElse(null);
            return village != null && FerryWizard.guide(world, player,
                    village.arrival().getX(), village.arrival().getZ(), person.position());
        }
        if (action.equals("adventure_charter") || action.equals("adventure_map")) {
            String choice = action.equals("adventure_map") ? "map" : "charter";
            if (!NpcSpeechService.topic(world, player, npc, FerryDiscovery.text("answer." + choice))
                    || !FerryRuneAdventure.report(world, data, choice)) return false;
            de.quest.reward.StoryRewardService.awardAtTurnIn(player,
                    de.quest.reward.StoryReward.THREE_SHORES_SEAL,de.quest.reward.StoryReward.HISTORICAL_SHORE_MAP);
            return true;
        }
        if (action.equals("adventure_file")) {
            if (!state.fileFerryRuling(player.getUUID(), person.village(), road, FerryRuneAdventure.ruling(data))) return false;
            player.sendSystemMessage(FerryDiscovery.text("filed"));
            return true;
        }
        if (action.equals("accept")) return StoryQuestService.acceptQuest(world, player, StoryArcType.FERRY_ROAD);
        if (action.equals("file")) {
            if (!state.fileFerryRuling(player.getUUID(), person.village(), road, FerryStory.decision(data))) return false;
            player.sendSystemMessage(FerryDiscovery.text("filed"));
            return true;
        }
        if (action.equals("exhibit"))
            return NpcSpeechService.topic(world, player, npc, FerryDiscovery.text("exhibit." + state.ferryRuling(person.village(), road)));
        if (action.equals("market"))
            return NpcSpeechService.topic(world, player, npc, Component.translatable(
                    "quest.village-quest.ferry.answer.market", state.ferryMarketHome(person.village(), road)));
        if (action.equals("rumour") || action.equals("other_rumour")) {
            var rumour = FerryDiscovery.rumour(world, person.position(), FerryDiscovery.road(data))
                    .filter(result -> result.road().equals(road)).orElse(null);
            if (!road.equals("unknown") && rumour == null) return false;
            var line = rumour == null ? FerryDiscovery.text("answer.rumour_unknown")
                    : rumour.distance() == 0 ? FerryDiscovery.text("answer.rumour_nearby")
                    : Component.translatable("quest.village-quest.ferry.answer.rumour_direction",
                            rumour.direction(), rumour.distance());
            return NpcSpeechService.topic(world, player, npc, line);
        }
        if (action.equals("recover")) return FerryDiscovery.requestCopy(world, player, data);
        if (!NpcSpeechService.topic(world, player, npc, FerryDiscovery.text("answer." + action))) return false;
        var quests = QuestState.get(world.getServer());
        if (action.equals("switch")) {
            if (!FerryDiscovery.changeRoad(world, data, road)) return false;
            quests.setDirty();
        } else if (action.equals("charter") || action.equals("map")) {
            if (!FerryStory.testify(data, action)) return false;
            quests.setDirty();
            player.sendSystemMessage(FerryDiscovery.text("copy." + action));
        }
        return true;
    }
}
