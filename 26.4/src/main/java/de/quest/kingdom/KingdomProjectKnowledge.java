package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.shrine.VillageBondService;
import de.quest.shrine.VillageBondType;
import de.quest.shrine.VillageContactService;
import de.quest.shrine.VillageIntroRequestService;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** A real conversation supplies the record, and the same reader presents it in the other village. */
public final class KingdomProjectKnowledge {
    private static final String TEXT = "screen.village-quest.compacts.project.";
    private static final String NOTE_REALM = "compacts.knowledge.last_realm";

    private KingdomProjectKnowledge() {}

    static void talk(ServerLevel world, ServerPlayer actor, KingdomPersonRegistry.View representative) {
        if (representative.visit() != null) return;
        exchange(world, actor, representative.village(), representative.id(), false);
    }

    static boolean hasArchive(LivingKingdomsState state, UUID village) {
        return state.marketHomes().profile(village).filter(profile -> profile.type() == VillageBondType.ARCHIVE).isPresent();
    }

    static boolean copyArchive(ServerLevel world, ServerPlayer actor, UUID village, UUID council) {
        var state = LivingKingdomsState.get(world.getServer());
        return hasArchive(state, village) && state.canManageVillage(actor.getUUID(), village)
                && exchange(world, actor, village, council, true);
    }

    private static boolean exchange(ServerLevel world, ServerPlayer actor, UUID village, UUID source, boolean archive) {
        if (actor.isSpectator() || !actor.isAlive()) return false;
        var server = world.getServer();
        var state = LivingKingdomsState.get(server);
        var realm = state.compacts().kingdomFor(village).orElse(null);
        if (realm == null || !realm.crowned()) return false;
        var quests = QuestState.get(server);
        var projects = quests.kingdomProjects();
        var project = projects.active(realm.id());
        if (project == null || project.kind() != KingdomProjects.Kind.KNOWLEDGE || !project.pair().includes(village)
                || VillageIntroRequestService.blocksActions(world, actor.getUUID())) return false;
        var data = quests.getPlayerData(actor.getUUID());
        if (!realm.id().equals(CrownCompactsProgress.kingdom(data))
                && !KingdomDiplomacyService.canRead(state, data, actor.getUUID(), village)) return false;
        var result = projects.exchange(state, actor.getUUID(), village, source, topic(state, data, village), archive);
        if (result == null) return false;
        data.setTradeRouteString(NOTE_REALM, realm.id().toString());
        quests.setDirty();
        if (result.shared()) projects.awardCompletion(server, realm.id(), project.id());
        var other = CrownCompactsDesk.villageName(state, result.destination());
        actor.sendSystemMessage(Component.translatable(TEXT + (result.shared() ? "knowledge_shared" : "knowledge_learned"),
                other, topic(result.study().topic())));
        return true;
    }

    private static KingdomProjects.Topic topic(LivingKingdomsState state, PlayerQuestData data, UUID village) {
        var profile = state.marketHomes().profile(village).orElse(null);
        if (profile != null) return KingdomProjects.Topic.valueOf(profile.type().name());
        for (int i = 0; i < VillageBondService.historicalVillageCount(data); i++) {
            if (!village.toString().equals(data.getTradeRouteString(VillageBondService.villageKey(i, "canonical_id")))) continue;
            var contact = VillageContactService.read(data, i);
            if (contact != null) return KingdomProjects.Topic.valueOf(contact.type().name());
        }
        return KingdomProjects.Topic.COUNCIL;
    }

    static Component record(LivingKingdomsState state, KingdomProjects.KnowledgeProof proof) {
        return Component.translatable(TEXT + "knowledge_record", CrownCompactsDesk.villageName(state, proof.study().village()),
                CrownCompactsDesk.villageName(state, proof.destination()), topic(proof.study().topic()));
    }

    private static Component topic(KingdomProjects.Topic topic) {
        return Component.translatable(TEXT + "knowledge_topic." + topic.name().toLowerCase(Locale.ROOT));
    }

    public static List<Component> journal(ServerLevel world, UUID actor) {
        var server = world.getServer();
        var quests = QuestState.get(server);
        String savedRealm = quests.getPlayerData(actor).getTradeRouteString(NOTE_REALM);
        if (savedRealm == null || savedRealm.isEmpty()) return List.of();
        UUID realmId;
        try { realmId = UUID.fromString(savedRealm); }
        catch (IllegalArgumentException absent) { return List.of(); }
        var state = LivingKingdomsState.get(server);
        var realm = state.compacts().kingdom(realmId).orElse(null);
        if (realm == null || state.compacts().readOnly()) return List.of();
        var projects = quests.kingdomProjects();
        var lines = new java.util.ArrayList<Component>();
        var project = projects.active(realmId);
        if (project != null && projects.phase(state, realm, project) == KingdomProjects.Phase.ACTIVE) {
            var study = projects.study(project, actor);
            if (study != null) {
                UUID destination = project.pair().first().equals(study.village()) ? project.pair().second() : project.pair().first();
                lines.add(Component.translatable(TEXT + "knowledge_learned",
                        CrownCompactsDesk.villageName(state, destination), topic(study.topic())));
            }
        }
        projects.knowledgeNotes(realmId, actor).forEach(proof -> lines.add(record(state, proof)));
        return List.copyOf(lines);
    }
}
