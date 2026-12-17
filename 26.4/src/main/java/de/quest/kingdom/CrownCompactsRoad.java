package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import de.quest.registry.ModEntities;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;

/** The compact has its own waypost, messenger and evidence. No trade contract is involved. */
public final class CrownCompactsRoad {
    private static final String TEXT = "screen.village-quest.compacts.road.";
    private static final String EVIDENCE = "compacts.road.evidence", ANSWERS = "compacts.road.answers";
    private static final String RELIEF = "compacts.road.relief";
    private static final int HEARD = 1, MANIFEST = 2, RECEIPT = 4, ALL = HEARD | MANIFEST | RECEIPT;

    private CrownCompactsRoad() {}

    static void resetCurrentInvestigation(PlayerQuestData data) {
        data.setTradeRouteInt(EVIDENCE,0);
        data.setTradeRouteInt(ANSWERS,0);
        data.setTradeRouteFlag(RELIEF,false);
    }

    static boolean investigate(ServerLevel world, ServerPlayer actor, LivingKingdomsState state,
                               CrownCompacts.Realm realm) {
        var anchor = NativeCompactMeetings.council(world, actor, state, realm.seat());
        if (anchor == null) return false;
        var report = state.anchors().report(anchor.id()).orElse(null);
        if (report == null) return false;
        var post = state.compacts().waypost(realm.id()).orElse(null);
        if (!safe(world, post)) {
            var origin = anchor.position().relative(anchor.facing());
            var start = report.walkable().stream().filter(pos -> safe(world, pos))
                    .min(Comparator.comparingDouble(pos -> pos.distSqr(origin))).orElse(null);
            if (start == null) return false;
            post = reachablePost(world, start);
            if (!state.compacts().locateWaypost(actor.getUUID(), realm.id(), realm.revision(), post)) return false;
        }
        actor.sendSystemMessage(location(post));
        return true;
    }

    private static BlockPos reachablePost(ServerLevel world, BlockPos start) {
        var visited = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        queue.add(start);
        visited.add(start);
        while (!queue.isEmpty()) {
            var pos = queue.removeFirst();
            if (pos.distSqr(start) >= 25 && world.canSeeSky(pos)) return pos;
            for (Direction step : Direction.Plane.HORIZONTAL) {
                var next = pos.relative(step);
                if (next.distSqr(start) <= 100 && visited.add(next) && safe(world, next)) queue.addLast(next);
            }
        }
        return start;
    }

    static boolean safe(ServerLevel world, BlockPos pos) {
        return pos != null && world.isInValidBounds(pos.above()) && world.isInValidBounds(pos.below())
                && world.getWorldBorder().isWithinBounds(pos) && world.hasChunkAt(pos)
                && NativeNpcFooting.safe(world.getBlockState(pos), world.getBlockState(pos.above()),
                        world.getBlockState(pos.below()), pos);
    }

    public static Component objective(PlayerQuestData data, LivingKingdomsState state, UUID actor) {
        var compacts = state.compacts();
        var id = CrownCompactsProgress.kingdom(data);
        var post = compacts.waypost(id).orElse(null);
        var realm = compacts.kingdom(id).orElse(null);
        if (realm != null && !canOrganize(state, actor, realm)) {
            if (post == null) return text("defence_help");
            return hasClues(data) ? text("defence_location", post.getX(), post.getY(), post.getZ()) : location(post);
        }
        if (post == null) return text("ask_council");
        if (!hasClues(data)) return location(post);
        return data.hasTradeRouteFlag(RELIEF) ? location(post) : text("return");
    }

    private static Component location(BlockPos post) {
        return text("location", post.getX(), post.getY(), post.getZ());
    }

    static boolean prepareDefence(ServerLevel world, ServerPlayer actor, LivingKingdomsState state, CrownCompacts.Realm realm) {
        if (world.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) {
            actor.sendSystemMessage(text("defence_peaceful"));
            return true;
        }
        if (!investigate(world, actor, state, realm)) return false;
        actor.sendSystemMessage(text("defence_brief"));
        return true;
    }

    private static UUID messengerId(UUID realm) {
        return UUID.nameUUIDFromBytes(("vq-compacts-messenger/" + realm).getBytes(StandardCharsets.UTF_8));
    }

    static void observe(ServerLevel world, ServerPlayer actor, LivingKingdomsState state) {
        if (!actor.isAlive() || actor.isSpectator()) return;
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        var realm = activeRealm(world, actor, state, data);
        if (realm == null) return;
        var post = state.compacts().waypost(realm.id()).orElse(null);
        if (post == null || actor.blockPosition().distSqr(post) > 32 * 32
                || !safe(world, post) || !world.isPositionEntityTicking(post)
                || world.getEntity(messengerId(realm.id())) != null) return;
        var messenger = ModEntities.COMPACT_MESSENGER.create(world, EntitySpawnReason.EVENT);
        if (messenger == null) return;
        messenger.setUUID(messengerId(realm.id()));
        messenger.preview(22, text("messenger"));
        messenger.snapTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 0, 0);
        if (world.noCollision(messenger, messenger.getBoundingBox())) world.addFreshEntity(messenger);
    }

    public static void tickMessenger(ServerLevel world, KingdomNpcEntity messenger) {
        var state = LivingKingdomsState.get(world.getServer());
        var post = messenger.blockPosition();
        if (!safe(world, post) || world.players().stream().noneMatch(actor -> {
            if (actor.blockPosition().distSqr(post) > 40 * 40) return false;
            var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
            var realm = activeRealm(world, actor, state, data);
            return realm != null && messengerId(realm.id()).equals(messenger.getUUID())
                    && state.compacts().waypost(realm.id()).filter(post::equals).isPresent();
        })) messenger.discard();
    }

    public static void talk(ServerLevel world, ServerPlayer actor, KingdomNpcEntity messenger) {
        var context = atMessenger(world, actor, messenger);
        if (context == null) return;
        var data = context.data();
        remember(world, data, HEARD);
        showEvidence(world, actor, messenger, context, text("statement"));
    }

    private static void showEvidence(ServerLevel world, ServerPlayer actor, KingdomNpcEntity messenger,
                                     Encounter context, Component dialogue) {
        var data = context.data();
        var choices = new java.util.ArrayList<de.quest.network.InnQuestChoicesPayload.Choice>();
        int evidence = data.getTradeRouteInt(EVIDENCE);
        for (String action : java.util.List.of("manifest", "receipt")) {
            int flag = action.equals("manifest") ? MANIFEST : RECEIPT;
            boolean soleUnread = (evidence & (MANIFEST | RECEIPT)) == ((MANIFEST | RECEIPT) ^ flag);
            choices.add(new de.quest.network.InnQuestChoicesPayload.Choice(text(action), "/vq compact_road " + action,
                    false, soleUnread ? de.quest.network.InnQuestChoicesPayload.Kind.NEXT_INFO
                            : de.quest.network.InnQuestChoicesPayload.Kind.INFO));
        }
        boolean organizer = canOrganize(LivingKingdomsState.get(world.getServer()), actor.getUUID(), context.realm());
        if (organizer && reliefPrepared(data)) choices.add(InnQuestChoices.choice(text("deliver"), "/vq compact_road deliver"));
        if (hasClues(data) && world.getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL) {
            choices.add(InnQuestChoices.choice(text("defend"), "/vq compact_road defend"));
            if (organizer && CrownCompactsDefence.running(world, context.realm()))
                choices.add(InnQuestChoices.choice(text("abort"), "/vq compact_road abort"));
        }
        if (actor.connection != null && net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(
                actor, de.quest.network.InnQuestChoicesPayload.ID)) {
            QuestActionDialogs.send(actor,new de.quest.network.InnQuestChoicesPayload(messenger.getDisplayName(),
                    dialogue,NpcPortrait.texture(messenger),choices),messenger);
        } else {
            actor.sendSystemMessage(dialogue);
            for (var option : choices) actor.sendSystemMessage(button(option.command().substring("/vq compact_road ".length())));
        }
    }

    static boolean reliefPrepared(PlayerQuestData data) { return data.hasTradeRouteFlag(RELIEF); }

    public static int command(ServerPlayer actor, String action) {
        if (actor == null || !(actor.level() instanceof ServerLevel world)) return 0;
        var state = LivingKingdomsState.get(world.getServer());
        var id = CrownCompactsProgress.kingdom(QuestState.get(world.getServer()).getPlayerData(actor.getUUID()));
        if (id == null || !(world.getEntity(messengerId(id)) instanceof KingdomNpcEntity messenger)) return 0;
        var context = atMessenger(world, actor, messenger);
        if (context == null || !context.data().hasTradeRouteFlag(RELIEF) && action.equals("deliver")) return 0;
        var data = context.data();
        if ((data.getTradeRouteInt(EVIDENCE) & HEARD) == 0) return 0;
        switch (action) {
            case "defend", "abort" -> {
                return hasClues(data) && CrownCompactsDefence.command(world, actor, context.realm(),
                        messenger.blockPosition(), action.equals("abort")) ? 1 : 0;
            }
            case "manifest" -> remember(world, data, MANIFEST);
            case "receipt" -> remember(world, data, RECEIPT);
            case "deliver" -> {
                if (!finish(world, actor, state, context.realm(), CrownCompacts.Outcome.RELIEF)) return 0;
                data.setTradeRouteFlag(RELIEF, false);
                QuestState.get(world.getServer()).setDirty();
            }
            default -> { return 0; }
        }
        Component result = text(action + "_read");
        if (action.equals("deliver")) actor.sendSystemMessage(result);
        else {
            if (hasClues(data)) result = result.copy().append(Component.literal("\n\n"))
                    .append(text(canOrganize(state, actor.getUUID(), context.realm()) ? "return" : "defence_help"));
            if (QuestActionDialogs.selectedReply(actor,messenger)) showEvidence(world,actor,messenger,context,result);
            else actor.sendSystemMessage(result);
        }
        de.quest.quest.QuestBookHelper.refreshQuestBook(world,actor);
        de.quest.quest.QuestTrackerService.refresh(world,actor);
        return 1;
    }

    private record Encounter(PlayerQuestData data, CrownCompacts.Realm realm) {}

    private static Encounter atMessenger(ServerLevel world, ServerPlayer actor, KingdomNpcEntity messenger) {
        if (!messenger.isAlive() || messenger.getType() != ModEntities.COMPACT_MESSENGER
                || actor.distanceToSqr(messenger) > 25 || !actor.hasLineOfSight(messenger)) return null;
        var state = LivingKingdomsState.get(world.getServer());
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        var realm = activeRealm(world, actor, state, data);
        if (realm == null || !messengerId(realm.id()).equals(messenger.getUUID())
                || state.compacts().waypost(realm.id()).filter(messenger.blockPosition()::equals).isEmpty()
                || !safe(world, messenger.blockPosition())) return null;
        return new Encounter(data, realm);
    }

    static CrownCompacts.Realm activeRealm(ServerLevel world, ServerPlayer actor, LivingKingdomsState state,
                                                  PlayerQuestData data) {
        if (state.compacts().readOnly() || !CrownCompactsProgress.unlocked(data)
                || !actor.isAlive() || actor.isSpectator()
                || de.quest.shrine.VillageIntroRequestService.blocksActions(world, actor.getUUID())) return null;
        var realm = state.compacts().kingdom(CrownCompactsProgress.kingdom(data)).orElse(null);
        if (realm == null || !mayParticipate(state, data, actor.getUUID(), realm)
                || state.village(realm.seat()).filter(town ->
                    town.legacyKey().dimension().equals(world.dimension().identifier().toString())).isEmpty()) return null;
        return realm;
    }

    static boolean mayParticipate(LivingKingdomsState state, PlayerQuestData data, UUID actor, CrownCompacts.Realm realm) {
        return !state.compacts().readOnly() && CrownCompactsProgress.unlocked(data)
                && realm.id().equals(CrownCompactsProgress.kingdom(data))
                && realm.outcome() == null && realm.members().size() >= 2
                && realm.members().stream().anyMatch(member -> state.canManageVillage(actor, member));
    }

    static boolean canOrganize(LivingKingdomsState state, UUID actor, CrownCompacts.Realm realm) {
        return realm.members().contains(realm.seat()) && state.canManageVillage(actor, realm.seat());
    }

    static boolean hasClues(PlayerQuestData data) { return (data.getTradeRouteInt(EVIDENCE) & ALL) == ALL; }
    static boolean secondQuestion(PlayerQuestData data) { return data.getTradeRouteInt(ANSWERS) == 1; }

    static boolean answer(ServerLevel world, ServerPlayer actor, LivingKingdomsState state,
                          CrownCompacts.Realm realm, boolean agreement, boolean correct) {
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        if (!hasClues(data) || agreement != secondQuestion(data)) return false;
        if (!correct) {
            actor.sendSystemMessage(text(agreement ? "rethink_agreement" : "rethink_manifest"));
            return true;
        }
        if (agreement) return finish(world, actor, state, realm, CrownCompacts.Outcome.DIPLOMACY);
        data.setTradeRouteInt(ANSWERS, 1);
        quests.setDirty();
        actor.sendSystemMessage(text("accepted_evidence"));
        return true;
    }

    static boolean prepareRelief(ServerLevel world, ServerPlayer actor) {
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        if (!hasClues(data)) return false;
        data.setTradeRouteFlag(RELIEF, true);
        quests.setDirty();
        actor.sendSystemMessage(text("relief_ready"));
        return true;
    }

    static boolean finish(ServerLevel world, ServerPlayer actor, LivingKingdomsState state,
                          CrownCompacts.Realm realm, CrownCompacts.Outcome outcome) {
        if (!canOrganize(state, actor.getUUID(), realm)
                || state.compacts().resolve(realm.id(), realm.revision(), outcome) != CrownCompacts.Result.APPLIED) return false;
        actor.sendSystemMessage(outcome(outcome));
        CrownCompactsProgress.advance(world, actor);
        return true;
    }

    static Component outcome(CrownCompacts.Outcome outcome) {
        return switch (outcome) {
            case DIPLOMACY -> text("outcome.diplomacy");
            case RELIEF -> text("outcome.relief");
            case DEFENCE -> text("outcome.defence");
        };
    }

    private static void remember(ServerLevel world, PlayerQuestData data, int flag) {
        int before = data.getTradeRouteInt(EVIDENCE);
        if ((before & flag) != 0) return;
        data.setTradeRouteInt(EVIDENCE, before | flag);
        QuestState.get(world.getServer()).setDirty();
    }

    private static Component button(String action) {
        return text(action).copy().withStyle(style -> style.withColor(0x78B8CC)
                .withClickEvent(new ClickEvent.RunCommand("/vq compact_road " + action)));
    }

    static Component text(String key, Object... args) { return Component.translatable(TEXT + key, args); }
}
