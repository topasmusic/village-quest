package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.quest.story.StoryArcType;
import de.quest.quest.story.StoryLane;
import de.quest.quest.story.StoryQuestService;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Personal evidence for the kingdom story. The charter and its world milestones are shared. */
public final class CrownCompactsProgress {
    public static final StoryArcType ARC = StoryArcType.CROWNS_AND_COMPACTS;
    private static final String SEAT = "compacts.story.seat", REALM = "compacts.story.kingdom";
    private static final String MET = "compacts.story.met";
    private static final String RECAP = "compacts.story.recap";
    private static final String LEGACY_DEFENCE = "compacts.defence.participation";

    private CrownCompactsProgress() {}

    public static boolean unlocked(PlayerQuestData data) {
        return data.storyLanesWritable() && data.hasStoryCompleted(StoryArcType.LIVING_KINGDOMS.id());
    }

    public static UUID seat(PlayerQuestData data) { return uuid(data.getTradeRouteString(SEAT)); }
    public static UUID kingdom(PlayerQuestData data) { return uuid(data.getTradeRouteString(REALM)); }

    static boolean canSelect(PlayerQuestData data, CrownCompacts compacts, UUID village) {
        if (compacts.readOnly() || !unlocked(data) || data.hasStoryCompleted(ARC.id()) || kingdom(data) != null) return false;
        var active = data.getActiveStoryArc(StoryLane.KINGDOM);
        if (active != null && active != ARC) return false;
        UUID selected = seat(data);
        return selected == null || selected.equals(village) || !data.hasTradeRouteFlag(MET)
                || compacts.meetingAt(selected).filter(CrownCompacts.Meeting::met).isEmpty();
    }

    static boolean select(ServerLevel world, ServerPlayer actor, UUID village) {
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        var compacts = LivingKingdomsState.get(world.getServer()).compacts();
        if (!canSelect(data, compacts, village)) return false;
        UUID selected = seat(data);
        if (data.getActiveStoryArc(StoryLane.KINGDOM) != ARC && !StoryQuestService.acceptQuest(world, actor, ARC)) return false;
        if (selected != null && compacts.kingdomFor(selected).isEmpty()
                && compacts.meetingAt(selected).filter(CrownCompacts.Meeting::met).isEmpty()) clearMeeting(data, selected);
        data.setTradeRouteString(SEAT, village.toString());
        quests.setDirty();
        return true;
    }

    public static void abandonCurrentChapter(PlayerQuestData data, int chapter) {
        if (chapter <= 1 && kingdom(data) == null) data.setTradeRouteString(RECAP,"");
        if (chapter == 0 && kingdom(data) == null) {
            data.setTradeRouteString(SEAT,"");
            data.setTradeRouteFlag(MET,false);
        }
        if (chapter == 2) CrownCompactsRoad.resetCurrentInvestigation(data);
    }

    static boolean clearMeeting(PlayerQuestData data, UUID village) {
        if (!village.equals(seat(data)) || kingdom(data) != null || !data.hasTradeRouteFlag(MET)) return false;
        data.setTradeRouteFlag(MET, false);
        data.setStoryChapterProgress(ARC.id(), 0);
        return true;
    }

    static boolean canBind(PlayerQuestData data, CrownCompacts.Realm realm) {
        UUID bound = kingdom(data);
        return unlocked(data) && (bound == null || realm.id().equals(bound))
                && (!data.hasStoryCompleted(ARC.id()) || bound != null && !realm.crowned());
    }

    static boolean pendingRecap(PlayerQuestData data, CrownCompacts.Realm realm) {
        return realm.crowned() && realm.id().toString().equals(data.getTradeRouteString(RECAP));
    }

    static boolean beginRecap(PlayerQuestData data, CrownCompacts.Realm realm) {
        if (!canBind(data, realm) || !realm.crowned() || kingdom(data) != null) return false;
        data.setTradeRouteString(RECAP, realm.id().toString());
        return true;
    }

    static void recordMeeting(ServerLevel world, ServerPlayer actor, UUID village) {
        if (!select(world, actor, village)) return;
        var quests = QuestState.get(world.getServer());
        quests.getPlayerData(actor.getUUID()).setTradeRouteFlag(MET, true);
        quests.setDirty();
        advance(world, actor);
    }

    static boolean recordCharter(ServerLevel world, ServerPlayer actor, CrownCompacts.Realm realm) {
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        UUID bound = kingdom(data);
        if (!canBind(data, realm) || bound == null && realm.crowned() && !pendingRecap(data, realm)) return false;
        if (data.getActiveStoryArc(StoryLane.KINGDOM) != ARC && !StoryQuestService.acceptQuest(world, actor, ARC)) return false;
        data.setTradeRouteFlag(MET, true);
        data.setTradeRouteString(SEAT, realm.seat().toString());
        data.setTradeRouteString(REALM, realm.id().toString());
        data.setTradeRouteString(RECAP, "");
        quests.setDirty();
        advance(world, actor);
        if (realm.crowned()) actor.sendSystemMessage(CrownCompactsRoad.outcome(realm.outcome()));
        return true;
    }

    static void advance(ServerLevel world, ServerPlayer actor) {
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        for (int i = 0; i < ARC.chapterCount() && data.getActiveStoryArc(StoryLane.KINGDOM) == ARC; i++) {
            if (!StoryQuestService.isReadyForClaim(world, actor, ARC)
                    || !StoryQuestService.claimFromQuestMaster(world, actor, ARC)) return;
            if (data.hasStoryCompleted(ARC.id())) return;
            if (!StoryQuestService.acceptQuest(world, actor, ARC)) return;
        }
    }

    public static boolean defended(LivingKingdomsState state, PlayerQuestData data, UUID actor) {
        if (!unlocked(data) || state.compacts().readOnly()) return false;
        var realm = state.compacts().kingdom(kingdom(data)).orElse(null);
        if (realm == null || realm.outcome() != CrownCompacts.Outcome.DEFENCE
                || realm.members().stream().noneMatch(village -> state.canManageVillage(actor, village))) return false;
        return state.compacts().defenceVictory(realm.id()).map(victory -> victory.fighters().contains(actor))
                .orElseGet(() -> realm.event(CrownCompacts.Milestone.CRISIS)
                        .filter(event -> event.toString().equals(data.getTradeRouteString(LEGACY_DEFENCE))).isPresent());
    }

    public static void syncDefence(ServerPlayer actor) {
        if (!(actor.level() instanceof ServerLevel world)
                || de.quest.shrine.VillageIntroRequestService.blocksActions(world, actor.getUUID())) return;
        var server = world.getServer();
        var data = QuestState.get(server).getPlayerData(actor.getUUID());
        if (defended(LivingKingdomsState.get(server), data, actor.getUUID())) advance(world, actor);
    }

    public static boolean ready(PlayerQuestData data, CrownCompacts compacts, int chapter) {
        if (!unlocked(data) || compacts.readOnly()) return false;
        if (chapter == 0) {
            var seat = seat(data);
            return seat != null && data.hasTradeRouteFlag(MET)
                    && (compacts.kingdom(kingdom(data)).isPresent()
                        || compacts.meetingAt(seat).filter(CrownCompacts.Meeting::met).isPresent());
        }
        var realm = compacts.kingdom(kingdom(data)).orElse(null);
        if (realm == null) return false;
        return switch (chapter) {
            case 1 -> realm.event(CrownCompacts.Milestone.CHARTER).isPresent();
            case 2 -> realm.outcome() != null;
            case 3 -> realm.crowned();
            default -> false;
        };
    }

    public static Component councilObjective(PlayerQuestData data, LivingKingdomsState state, int chapter) {
        UUID village=seat(data);
        if (village==null) return guidance("choose_council");
        var compacts=state.compacts();
        var meeting=compacts.meetingAt(village).orElse(null);
        var council=CrownCompactsDesk.councilLocation(state,village);
        return switch (chapter) {
            case 1 -> meeting==null ? guidance("invite",council)
                    : guidance("wait",CrownCompactsDesk.villageName(state,meeting.partner()),council);
            case 2 -> {
                var charter=compacts.charterAt(village).orElse(null);
                if (charter==null) yield guidance("prepare",council);
                if (!charter.approved(village)) yield guidance("sign_home",charter.name(),council);
                if (!charter.approved(charter.partner()))
                    yield guidance("sign_partner",charter.name(),CrownCompactsDesk.councilLocation(state,charter.partner()));
                yield guidance("found",charter.name(),council);
            }
            case 4 -> meeting==null ? guidance("call_crown",council) : guidance("wait_crown",council);
            default -> Component.empty();
        };
    }

    private static Component guidance(String step,Object... args) {
        return Component.translatable("quest.village-quest.story.crowns_and_compacts.next."+step,args);
    }

    private static UUID uuid(String value) {
        try { return UUID.fromString(value); }
        catch (IllegalArgumentException badId) { return null; }
    }
}
