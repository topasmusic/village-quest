package de.quest.kingdom;

import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import de.quest.network.InnQuestChoicesPayload;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Loaded-world adapter for the actual meeting of two canonical village leaders. */
final class NativeCompactMeetings {
    static final String TEXT = "quest.village-quest.story.crowns_and_compacts.";
    private record Scene(UUID operation, long started, long observed, int lines) {}
    private static final Map<MinecraftServer, Map<UUID, Scene>> SCENES = new WeakHashMap<>();

    private NativeCompactMeetings() {}

    static void observe(ServerLevel world, ServerPlayer actor, LivingKingdomsState state, long now) {
        var sessions = SCENES.computeIfAbsent(world.getServer(), ignored -> new HashMap<>());
        sessions.values().removeIf(scene -> now - scene.observed() > 200);
        UUID owner = actor.getUUID();
        for (var anchor : state.anchors().near(world.dimension().identifier().toString(), actor.blockPosition(), 8, 8)) {
            if (anchor.role() != BuildingScanner.Role.COUNCIL) continue;
            UUID host = anchor.villageId();
            var meeting = state.compacts().meetingAt(host).orElse(null);
            if (meeting == null || meeting.met() || meeting.consent() != null || !owner.equals(meeting.initiator())
                    || !state.canManageVillage(owner, host) || now >= meeting.expires()
                    || council(world, actor, state, host) == null) continue;
            var guest = state.people().person(meeting.visitor()).orElse(null);
            if (guest == null || !host.equals(guest.visit())
                    || state.people().visitOperation(guest.id()).filter(meeting.id()::equals).isEmpty()) continue;
            var bodies = NativeKingdomMeetings.bodiesAt(world, actor, state, anchor, guest.body());
            if (bodies == null) break;
            var realm = state.compacts().kingdomFor(host).orElse(null);
            boolean coronation = realm != null && !realm.crowned() && realm.outcome() != null;
            if (!coronation && !CrownCompactsProgress.select(world, actor, host)) break;
            Scene scene = sessions.get(owner);
            if (scene == null || !scene.operation().equals(meeting.id()) || now - scene.observed() > 40)
                scene = new Scene(meeting.id(), now, now, 0);
            int lines = scene.lines();
            long elapsed = now - scene.started();
            bodies.leader().getNavigation().stop();
            bodies.visitor().getNavigation().stop();
            bodies.leader().getLookControl().setLookAt(bodies.visitor());
            bodies.visitor().getLookControl().setLookAt(bodies.leader());
            if (lines < 3 && elapsed >= lines * 60L) {
                boolean hostSpeaking = lines != 1;
                var speaker = hostSpeaking ? bodies.leader() : bodies.visitor();
                Component speech = coronation && lines == 2 ? CrownCompactsRoad.outcome(realm.outcome())
                        : Component.translatable(TEXT + "scene." + (coronation ? "crown" : "charter") + "." + lines);
                NativeNpcActivities.say(world, speaker, speech);
                lines++;
            }
            if (lines == 3 && elapsed >= 200) {
                sessions.remove(owner);
                boolean done = coronation ? crown(actor, host, meeting.id(), true) : meet(actor, host, meeting.id());
                if (done) {
                    if (!coronation) CrownCompactsProgress.recordMeeting(world, actor, host);
                    presentNext(actor, bodies.leader(), coronation, state, host);
                }
            } else sessions.put(owner, new Scene(meeting.id(), scene.started(), now, lines));
            return;
        }
        sessions.remove(owner);
    }

    private static void presentNext(ServerPlayer actor, KingdomNpcEntity host, boolean coronation,
                                    LivingKingdomsState state, UUID village) {
        if (actor.connection==null || !ServerPlayNetworking.canSend(actor, InnQuestChoicesPayload.ID)) return;
        Component next = Component.translatable(TEXT + "scene." + (coronation ? "projects" : "prepare"),
                CrownCompactsDesk.councilLocation(state, village));
        ServerPlayNetworking.send(actor, new InnQuestChoicesPayload(host.getDisplayName(), next, NpcPortrait.texture(host),
                List.of(), true, true,coronation?InnQuestChoicesPayload.Destination.KINGDOM:InnQuestChoicesPayload.Destination.CHARTER));
    }

    static boolean resumeDialogue(ServerLevel world, ServerPlayer actor, LivingKingdomsState state, KingdomNpcEntity npc,
                                  KingdomPersonRegistry.View person) {
        UUID village=person.village();
        if (actor.connection==null || person.role()!=KingdomPersonRegistry.Role.LEADER || person.visit()!=null
                || localLeader(world,actor,state,village)!=npc || !state.canManageVillage(actor.getUUID(),village)
                || !ServerPlayNetworking.canSend(actor,InnQuestChoicesPayload.ID)) return false;
        var data=QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        var charter=state.compacts().charterAt(village).orElse(null);
        if (charter!=null || !CrownCompactsProgress.canSelect(data,state.compacts(),village)
                || state.compacts().meetingAt(village).filter(CrownCompacts.Meeting::met).isEmpty()) return false;
        var next=Component.translatable(TEXT+"scene.prepare",CrownCompactsDesk.councilLocation(state,village));
        QuestActionDialogs.send(actor,new InnQuestChoicesPayload(npc.getDisplayName(),next,NpcPortrait.texture(npc),
                List.of(),true,false,InnQuestChoicesPayload.Destination.CHARTER),npc);
        return true;
    }

    static boolean invite(ServerPlayer actor, UUID host, UUID partner) {
        if (!(actor.level() instanceof ServerLevel world)) return false;
        var state = LivingKingdomsState.get(world.getServer());
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        if (!data.storyLanesWritable() || !data.hasStoryCompleted("living_kingdoms")
                || council(world, actor, state, host) == null
                || state.compacts().kingdomFor(host).filter(realm -> realm.members().contains(partner)).isEmpty()
                    && KingdomDiplomacyService.contacts(state, data, host).stream().noneMatch(v -> v.id().equals(partner))) return false;
        var previous = state.people().staff(partner, KingdomPersonRegistry.Role.LEADER)
                .map(KingdomPersonRegistry.View::body).orElse(null);
        var meeting = state.compacts().invite(actor.getUUID(), host, partner, now(world));
        if (meeting.isEmpty()) return false;
        NativeKingdomMeetings.discard(world, previous);
        return true;
    }

    static boolean inviteConsent(ServerLevel world, ServerPlayer actor, LivingKingdomsState state, KingdomProjects projects,
                                 CrownCompacts.Realm realm, UUID host, UUID partner, UUID proposal, long expected) {
        if (council(world, actor, state, host) == null
                || !projects.canRequestNpcConsent(state, realm, actor.getUUID(), host, partner, proposal, expected)) return false;
        var previous = state.people().staff(partner, KingdomPersonRegistry.Role.LEADER)
                .map(KingdomPersonRegistry.View::body).orElse(null);
        if (state.compacts().inviteConsent(actor.getUUID(), host, partner, proposal, now(world)).isEmpty()) return false;
        NativeKingdomMeetings.discard(world, previous);
        actor.sendSystemMessage(CrownCompactsDesk.consentDirections(state, host, partner));
        return true;
    }

    static boolean finishConsent(ServerLevel world, ServerPlayer actor, LivingKingdomsState state, QuestState quests,
                                 CrownCompacts.Realm realm, UUID host, UUID operation, long expected) {
        var anchor = council(world, actor, state, host);
        var meeting = state.compacts().consentMeeting(actor.getUUID(), host, operation, now(world)).orElse(null);
        if (anchor == null || meeting == null) return false;
        var guest = state.people().person(meeting.visitor()).orElseThrow();
        var bodies = NativeKingdomMeetings.bodiesAt(world, actor, state, anchor, guest.body());
        if (bodies == null) {
            actor.sendSystemMessage(Component.translatable("screen.village-quest.compacts.project.npc_wait"));
            return false;
        }
        if (!quests.kingdomProjects().confirmNpcConsent(state, realm, actor.getUUID(), host, operation, expected, now(world)))
            return false;
        quests.setDirty();
        actor.sendSystemMessage(Component.translatable("screen.village-quest.compacts.project.npc_accepted",
                bodies.visitor().getDisplayName(), CrownCompactsDesk.villageName(state, meeting.partner())));
        NativeKingdomMeetings.discard(world, guest.body());
        return true;
    }

    static boolean meet(ServerPlayer actor, UUID host, UUID operation) {
        if (!(actor.level() instanceof ServerLevel world) || operation == null) return false;
        var state = LivingKingdomsState.get(world.getServer());
        var anchor = council(world, actor, state, host);
        var meeting = state.compacts().meetingAt(host).orElse(null);
        if (anchor == null || meeting == null || meeting.met() || !operation.equals(meeting.id())) return false;
        var guest = state.people().person(meeting.visitor()).orElse(null);
        if (guest == null || !host.equals(guest.visit())) return false;
        var bodies = NativeKingdomMeetings.bodiesAt(world, actor, state, anchor, guest.body());
        if (bodies == null || !state.compacts().meet(actor.getUUID(), host, operation, now(world))) return false;
        var history = state.relations().between(host, meeting.partner()).orElse(null);
        String relation = history == null ? "new" : history.loyaltyBroken() && !history.loyaltyRepaired()
                ? "uneasy" : history.deliveries() > 0 || history.aidRemembered() ? "familiar" : "new";
        actor.sendSystemMessage(Component.translatable(TEXT + "meeting." + relation,
                bodies.leader().getDisplayName(), bodies.visitor().getDisplayName()));
        state.people().staff(host, KingdomPersonRegistry.Role.LEADER).ifPresent(leader ->
                actor.sendSystemMessage(Component.translatable(TEXT + "meeting.host." + leader.personality(), bodies.leader().getDisplayName())));
        actor.sendSystemMessage(Component.translatable(TEXT + "meeting.guest." + guest.personality(),
                bodies.visitor().getDisplayName()));
        NativeKingdomMeetings.discard(world, guest.body());
        return true;
    }

    static boolean cancel(ServerPlayer actor, UUID host, UUID operation) {
        if (!(actor.level() instanceof ServerLevel world) || operation == null) return false;
        var state = LivingKingdomsState.get(world.getServer());
        var meeting = state.compacts().meetingAt(host).orElse(null);
        if (meeting == null || !operation.equals(meeting.id()) || council(world, actor, state, host) == null) return false;
        var body = state.people().person(meeting.visitor())
                .filter(guest -> state.people().visitOperation(guest.id()).filter(operation::equals).isPresent())
                .map(KingdomPersonRegistry.View::body).orElse(null);
        if (!state.compacts().cancelMeeting(actor.getUUID(), host, operation)) return false;
        NativeKingdomMeetings.discard(world, body);
        return true;
    }

    static boolean crown(ServerPlayer actor, UUID host, UUID operation, boolean skip) {
        if (!(actor.level() instanceof ServerLevel world)) return false;
        var state = LivingKingdomsState.get(world.getServer());
        var realm = state.compacts().kingdomFor(host).orElse(null);
        var anchor = council(world, actor, state, host);
        var meeting = state.compacts().meetingAt(host).orElse(null);
        if (realm == null || realm.crowned() || realm.outcome() == null || anchor == null || meeting == null
                || !operation.equals(meeting.id()) || !realm.members().contains(meeting.partner())) return false;
        var guest = state.people().person(meeting.visitor()).orElse(null);
        if (guest == null || !host.equals(guest.visit())) return false;
        var bodies = NativeKingdomMeetings.bodiesAt(world, actor, state, anchor, guest.body());
        if (bodies == null || !state.compacts().meet(actor.getUUID(), host, operation, now(world))) return false;
        state.people().staff(host, KingdomPersonRegistry.Role.LEADER).ifPresent(bodies.leader()::refreshAppearance);
        if (!skip) {
            NativeNpcActivities.say(world, bodies.leader(), CrownCompactsRoad.outcome(realm.outcome()));
            actor.sendSystemMessage(Component.translatable(TEXT + "coronation.scene",
                    bodies.visitor().getDisplayName(), bodies.leader().getDisplayName(), realm.name()));
        }
        NativeKingdomMeetings.discard(world, guest.body());
        CrownCompactsProgress.advance(world, actor);
        actor.sendSystemMessage(Component.translatable(TEXT + "coronation.projects", CrownCompactsDesk.councilLocation(state, host)));
        return true;
    }

    static KingdomNpcEntity localLeader(ServerLevel world, ServerPlayer actor, LivingKingdomsState state, UUID host) {
        var anchor = council(world, actor, state, host);
        var person = state.people().staff(host, KingdomPersonRegistry.Role.LEADER).orElse(null);
        if (anchor == null || person == null || person.visit() != null || person.body() == null
                || !(world.getEntity(person.body()) instanceof KingdomNpcEntity npc) || !npc.isAlive() || npc.isSleeping()
                || actor.distanceToSqr(npc) > 64 || !actor.hasLineOfSight(npc)
                || state.anchors().report(anchor.id()).filter(report -> report.walkable().contains(npc.blockPosition())).isEmpty()
                || KingdomNpcService.available(world, npc).filter(current -> current.id().equals(person.id())).isEmpty()) return null;
        return npc;
    }

    static KingdomAnchorRegistry.AnchorView council(ServerLevel world, ServerPlayer actor,
                                                   LivingKingdomsState state, UUID village) {
        if (!world.getServer().isSameThread() || !actor.isAlive() || actor.isSpectator()) return null;
        return state.anchors().official(village, BuildingScanner.Role.COUNCIL)
                .filter(anchor -> anchor.dimension().equals(world.dimension().identifier().toString())
                        && actor.blockPosition().distSqr(anchor.position()) <= 64
                        && KingdomBuildingService.certifiedCouncil(world, state, anchor))
                .orElse(null);
    }

    private static long now(ServerLevel world) {
        return world.getServer().overworld().getGameTime();
    }
}
