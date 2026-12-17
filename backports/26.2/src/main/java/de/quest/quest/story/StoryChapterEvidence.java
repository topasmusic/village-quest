package de.quest.quest.story;

import static de.quest.quest.story.StoryQuestKeys.*;

import de.quest.content.story.EmptyCaravanStoryService;
import de.quest.content.story.NightBellsStoryArc;
import de.quest.data.PlayerQuestData;
import de.quest.party.QuestShareProfiles;
import java.util.List;

/** Personal evidence that can be retried in the named chapter. Earned proofs stay in their own stores. */
final class StoryChapterEvidence {
    private StoryChapterEvidence() {}

    static void clearAttempt(PlayerQuestData data, StoryArcType arc, int chapter) {
        switch (arc) {
            case FAILING_HARVEST, SILENT_FORGE, MARKET_ROAD_TROUBLES, RESTLESS_PENS ->
                    clearSharedObjectives(data, arc, chapter);
            case NIGHT_BELLS -> NightBellsStoryArc.clearAttempt(data, chapter);
            case SHRINES_BETWEEN_ROADS -> clearShrines(data, chapter);
            case SHADOWS_ON_THE_TRADE_ROAD -> clearShadows(data, chapter);
            case THE_EMPTY_CARAVAN -> clearEmptyCaravan(data, chapter);
            // These arcs keep their attempts alongside their village, adventure or artifact state.
            case LIVING_KINGDOMS, CROWNS_AND_COMPACTS, ARTIFACT_JOURNEY, FERRY_ROAD -> { }
        }
    }

    private static void clearSharedObjectives(PlayerQuestData data, StoryArcType arc, int chapter) {
        // These profiles contain the chapter's scored objectives and deduplication keys.
        // Stat baselines are local even when the scored objective is shared.
        var objectives = QuestShareProfiles.storyProfile(arc, chapter);
        if (objectives != null) {
            for (String key : objectives.intKeys()) data.setStoryInt(key, 0);
            for (String key : List.copyOf(data.getStoryFlags())) {
                if (objectives.matchesFlag(key)) data.setStoryFlag(key, false);
            }
        }
        switch (arc) {
            case FAILING_HARVEST -> {
                if (chapter == 2) clearInts(data, FAILING_HARVEST_BREAD_BASELINE);
            }
            case SILENT_FORGE -> {
                if (chapter == 2) clearInts(data, SILENT_FORGE_PICKAXE_BASELINE, SILENT_FORGE_BUCKET_BASELINE,
                        SILENT_FORGE_SHEARS_BASELINE, SILENT_FORGE_SHIELD_BASELINE);
                if (chapter == 3) clearInts(data, SILENT_FORGE_MASTER_EDGE_BASELINE, SILENT_FORGE_MASTER_HELM_BASELINE,
                        SILENT_FORGE_MASTER_CHEST_BASELINE, SILENT_FORGE_MASTER_LEGS_BASELINE, SILENT_FORGE_MASTER_BOOTS_BASELINE);
            }
            case MARKET_ROAD_TROUBLES -> {
                if (chapter == 1) clearInts(data, MARKET_ROAD_PAPER_BASELINE, MARKET_ROAD_BOOK_BASELINE);
            }
            case RESTLESS_PENS -> {
                if (chapter == 2) clearInts(data, RESTLESS_PENS_RIDE_BASELINE);
            }
            default -> { }
        }
    }

    private static void clearShrines(PlayerQuestData data, int chapter) {
        switch (chapter) {
            case 0 -> {
                clearInts(data, SHRINES_VILLAGES_INSPECTED);
                clearFlagPrefix(data, SHRINES_INSPECTED_PREFIX);
            }
            case 1 -> {
                if (!data.hasStoryFlag(SHRINES_RUIN_PLACED))
                    clearInts(data, SHRINES_TARGET_X, SHRINES_TARGET_Y, SHRINES_TARGET_Z);
                clearFlags(data, SHRINES_RUIN_SEARCH_ACTIVE);
            }
            case 2 -> {
                // Three Hands uses the core issued in Broken Heartstone, including its Archive reissue.
                clearInts(data, SHRINES_CRAFTSPEOPLE);
                clearFlagPrefix(data, SHRINES_CRAFTSPERSON_PREFIX);
            }
            case 3 -> clearInts(data, SHRINES_ACTIVATED);
            case 4 -> clearInts(data, SHRINES_TRUSTED_VILLAGES, SHRINES_ACTIVATED);
            case 5 -> {
                clearInts(data, SHRINES_RELAY_CONTRACT_BASELINE, SHRINES_RELAY_SUCCESS_BASELINE);
                clearFlags(data, SHRINES_RELAY_READY);
            }
        }
    }

    private static void clearShadows(PlayerQuestData data, int chapter) {
        switch (chapter) {
            case 0 -> {
                clearInts(data, SHADOWS_HOME_VILLAGERS, SHADOWS_HOME_VILLAGE_X, SHADOWS_HOME_VILLAGE_Z, SHADOWS_REMOTE_VILLAGES);
                clearFlagPrefix(data, SHADOWS_HOME_VILLAGER_PREFIX);
                clearFlagPrefix(data, SHADOWS_REMOTE_VILLAGER_PREFIX);
                clearFlagPrefix(data, SHADOWS_REMOTE_VILLAGE_DONE_PREFIX);
                for (String key : List.copyOf(data.getStoryIntState().keySet())) {
                    if (key.startsWith(SHADOWS_REMOTE_VILLAGE_TALKS_PREFIX)) data.setStoryInt(key, 0);
                }
            }
            case 1 -> clearInts(data, SHADOWS_TOOLSMITH_CALIBRATED);
            case 2, 3, 5 -> {
                clearInts(data, SHADOWS_RESCUE_TARGET_X, SHADOWS_RESCUE_TARGET_Z, SHADOWS_RESCUE_KIND, SHADOWS_OBJECTIVE_MODE);
                if (chapter == 5) clearInts(data, SHADOWS_FINAL_TARGET_DAY, SHADOWS_FINAL_WON);
                else clearInts(data, SHADOWS_RESCUE_TARGET_DAY, chapter == 2 ? SHADOWS_FIRST_SIGNAL_WINS : SHADOWS_HOLDING_WINS);
            }
            // The Archive must be able to replace a letter already handed to the player.
            case 4 -> { }
        }
    }

    private static void clearEmptyCaravan(PlayerQuestData data, int chapter) {
        switch (chapter) {
            case 0 -> clearInts(data, EMPTY_CARAVAN_TARGET_X, EMPTY_CARAVAN_TARGET_Z, EMPTY_CARAVAN_SITE_FOUND);
            case 1 -> clearInts(data, EMPTY_CARAVAN_TARGET_X, EMPTY_CARAVAN_TARGET_Z, EMPTY_CARAVAN_CLUES);
            case 3 -> {
                clearInts(data, EMPTY_CARAVAN_WITNESSES);
                clearFlagPrefix(data, EMPTY_CARAVAN_WITNESS_PREFIX);
            }
            case 4 -> {
                clearInts(data, EMPTY_CARAVAN_TARGET_X, EMPTY_CARAVAN_TARGET_Z);
                if (data.getStoryInt(EMPTY_CARAVAN_BAIT_STATE) == EmptyCaravanStoryService.BAIT_WON) return;
                clearInts(data, EMPTY_CARAVAN_PEACEFUL_CHECKPOINTS);
                if (data.hasStoryFlag(EMPTY_CARAVAN_PEACEFUL_SUPPLIES)) {
                    // Start a fresh leg with the agreed approach and the supplies already paid.
                    data.setStoryInt(EMPTY_CARAVAN_BAIT_STATE, EmptyCaravanStoryService.BAIT_SCHEDULED);
                } else {
                    clearInts(data, EMPTY_CARAVAN_BAIT_STATE, EMPTY_CARAVAN_OBJECTIVE_MODE);
                    clearFlags(data, EMPTY_CARAVAN_CHOICE_AMNESTY, EMPTY_CARAVAN_CHOICE_JUSTICE);
                }
            }
        }
    }

    private static void clearInts(PlayerQuestData data, String... keys) {
        for (String key : keys) data.setStoryInt(key, 0);
    }

    private static void clearFlags(PlayerQuestData data, String... keys) {
        for (String key : keys) data.setStoryFlag(key, false);
    }

    private static void clearFlagPrefix(PlayerQuestData data, String prefix) {
        for (String key : List.copyOf(data.getStoryFlags())) {
            if (key.startsWith(prefix)) data.setStoryFlag(key, false);
        }
    }
}
