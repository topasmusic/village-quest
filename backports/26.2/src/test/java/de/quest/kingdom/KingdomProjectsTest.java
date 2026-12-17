package de.quest.kingdom;

import static de.quest.kingdom.CrownCompacts.Result.APPLIED;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import de.quest.caravan.KingdomRouteConnections.Connection;
import de.quest.caravan.TradeGuildService;
import de.quest.caravan.TradeContractType;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.shrine.VillageBondService;
import de.quest.shrine.VillageBondType;
import de.quest.shrine.VillageContactService;
import de.quest.village.LivingVillageNetworkState;
import de.quest.village.VillageLifeState;
import de.quest.village.VillageLifeState.VillageKey;
import de.quest.village.VillageNeed;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class KingdomProjectsTest {
    private final LivingKingdomsState world = new LivingKingdomsState();
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID courier = UUID.randomUUID();
    private final UUID home = town(alice, 0);
    private final UUID partner = town(bob, 500);
    private final UUID realmId = crown();
    private final KingdomProjects.Pair pair = KingdomProjects.Pair.of(home, partner);

    @BeforeAll
    static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test
    void agendaNeedsTwoCurrentVillagesAndUnavailablePriorityKeepsOtherOffers() {
        var projects = new KingdomProjects();
        assertEquals(KingdomProjects.Agenda.TRADE, projects.agenda(realmId));
        assertFalse(projects.proposeAgenda(world, realm(), bob, partner, KingdomProjects.Agenda.SUPPLY, 0));
        assertTrue(projects.proposeAgenda(world, realm(), alice, home, KingdomProjects.Agenda.SUPPLY, 0));
        UUID motion = projects.agendaMotion(world, realm()).id();
        assertFalse(projects.confirmAgenda(world, realm(), alice, home, home, motion, 1));
        assertFalse(projects.confirmAgenda(world, realm(), courier, partner, partner, motion, 1));
        assertTrue(projects.confirmAgenda(world, realm(), bob, partner, partner, motion, 1));

        var loaded = KingdomProjects.fromNbt(projects.toNbt());
        assertEquals(KingdomProjects.Agenda.SUPPLY, loaded.agenda(realmId));
        var data = new PlayerQuestData();
        VillageContactService.establish(data, world.village(partner).orElseThrow(), VillageBondType.ARCHIVE);
        var view = CrownCompactsDesk.view(world, data, alice, home, 0, loaded, List.of(), null);
        var labels = view.options().stream().map(option -> option.label().getContents())
                .filter(TranslatableContents.class::isInstance).map(TranslatableContents.class::cast)
                .map(TranslatableContents::getKey).toList();
        assertTrue(labels.contains("screen.village-quest.compacts.project.propose_road"));
        assertTrue(labels.contains("screen.village-quest.compacts.project.propose_knowledge"));
        assertTrue(loaded.propose(world, realm(), alice, home, pair, KingdomProjects.Kind.ROAD, 2));
        assertFalse(loaded.proposeAgenda(world, realm(), alice, home, KingdomProjects.Agenda.PEACE, 3));
    }

    @Test
    void residentReactionsUseActualMilestonesAndDoNotRepeatAfterBeingHeard() {
        var data = new PlayerQuestData();
        var projects = new KingdomProjects();
        var reaction = KingdomProjectReactions.select(world, projects, data, alice, home, KingdomPersonRegistry.Role.LEADER, () -> null, 0);
        assertNotNull(reaction);
        var text = assertInstanceOf(TranslatableContents.class, reaction.line().getContents());
        assertEquals("message.village-quest.compacts.reaction.crowned", text.getKey());
        var outcome = assertInstanceOf(net.minecraft.network.chat.Component.class, text.getArgs()[1]);
        assertEquals("message.village-quest.compacts.reaction.crisis.relief",
                assertInstanceOf(TranslatableContents.class, outcome.getContents()).getKey());
        reaction.remember(data);
        assertNull(KingdomProjectReactions.select(world, projects, data, alice, home, KingdomPersonRegistry.Role.STOREKEEPER, () -> null, 1));
        assertNull(KingdomProjectReactions.select(world, projects, data, alice, home, KingdomPersonRegistry.Role.LEADER, () -> null, 7000));
        activate(projects);
        assertNotNull(KingdomProjectReactions.select(world, projects, data, alice, home, KingdomPersonRegistry.Role.LEADER, () -> null, 7000));
    }

    @Test
    void oneHundredValidCompletionsSurviveReloadAndKeepTheOldestContractsConsumed() {
        var projects = new KingdomProjects();
        var route = new Connection(courier, UUID.randomUUID(), home, partner, "active");
        UUID roadContract = UUID.randomUUID();
        activate(projects);
        assertTrue(projects.deliveredRoad(world, route, roadContract));
        UUID oldestSupply = null;
        for (int cycle = 1; cycle <= 100; cycle++) {
            var need = VillageNeed.GRANARY_PANTRY;
            var goal = new KingdomProjects.SupplyGoal(partner, bob, 0, need, cycle, 12);
            assertTrue(projects.proposeSupply(world, realm(), alice, home, goal, projects.revision(realmId)),
                    "New shortage cycle " + cycle);
            var project = projects.active(realmId);
            assertTrue(projects.confirm(world, realm(), bob, partner, partner, project.id(), projects.revision(realmId)));
            var contract = UUID.randomUUID();
            if (oldestSupply == null) oldestSupply = contract;
            var proof = new de.quest.village.VillageSupplyProof(project.id(), contract, route.id(), courier,
                    home, partner, bob, 0, 500, 0, need, cycle, cycle, 12, 32, cycle);
            var duplicate = new de.quest.village.VillageSupplyProof(project.id(), roadContract, route.id(), courier,
                    home, partner, bob, 0, 500, 0, need, cycle, cycle, 12, 32, cycle);
            assertFalse(projects.completeSupply(world, duplicate));
            var replay = new de.quest.village.VillageSupplyProof(project.id(), oldestSupply, route.id(), courier,
                    home, partner, bob, 0, 500, 0, need, cycle, cycle, 12, 32, cycle);
            if (cycle > 1) assertFalse(projects.completeSupply(world, replay));
            assertTrue(projects.completeSupply(world, proof));
            if (cycle == 47 || cycle == 48 || cycle == 99 || cycle == 100) {
                var snapshot = (CompoundTag) projects.toNbt();
                if (cycle == 47) {
                    var legacy = snapshot.copy();
                    legacy.putInt("schema", 1);
                    var row = (CompoundTag) legacy.getListOrEmpty("boards").get(0);
                    row.put("history", row.get("completions"));
                    row.remove("completions");
                    projects = KingdomProjects.fromNbt(legacy);
                } else projects = KingdomProjects.fromNbt(snapshot);
                assertFalse(projects.readOnly());
                assertEquals(snapshot, projects.toNbt());
                assertEquals(cycle + 1, projects.completionCount(realmId));
                assertEquals(48, projects.history(realmId).size());
                assertTrue(projects.completed(realmId, pair, KingdomProjects.Kind.ROAD));
                assertFalse(projects.canProposeSupply(world, realm(), alice, home,
                        new KingdomProjects.SupplyGoal(partner, bob, 0, need, 1, 12)));
            }
        }
    }

    @Test
    void theTwoLeadersAndTheTraderEachRecogniseTheSameDeliveredRoad() {
        var projects = new KingdomProjects();
        activate(projects);
        assertTrue(projects.deliveredRoad(world,
                new Connection(courier, UUID.randomUUID(), home, partner, "active"), UUID.randomUUID()));
        var data = new PlayerQuestData();
        VillageContactService.establish(data, world.village(partner).orElseThrow(), VillageBondType.GRANARY);
        for (var entry : List.of(java.util.Map.entry(home, KingdomPersonRegistry.Role.MARKET_TRADER),
                          java.util.Map.entry(home, KingdomPersonRegistry.Role.LEADER),
                          java.util.Map.entry(partner, KingdomPersonRegistry.Role.LEADER))) {
            var reaction = KingdomProjectReactions.select(world, projects, data, alice, entry.getKey(), entry.getValue(), () -> null, 1);
            assertNotNull(reaction);
            assertEquals("message.village-quest.compacts.reaction.done",
                    assertInstanceOf(TranslatableContents.class, reaction.line().getContents()).getKey());
            reaction.remember(data);
            assertNull(KingdomProjectReactions.select(world, projects, data, alice, entry.getKey(), entry.getValue(), () -> null, 2));
            var later = KingdomProjectReactions.select(world, projects, data, alice, entry.getKey(), entry.getValue(), () -> null, 7000);
            if (later != null) assertNotEquals(reaction.seenKey(), later.seenKey());
        }
    }

    @Test
    void generatedPartnerWithoutAMandateCanRatifyTheFirstProjectAndAnAgendaAtTheFoundingSeat() {
        var solo = soloRealm();
        var realm = solo.realm();
        var pair = KingdomProjects.Pair.of(solo.seat(), solo.partner());
        var projects = new KingdomProjects();
        assertTrue(projects.propose(world, realm, alice, solo.seat(), pair, KingdomProjects.Kind.ROAD, 0));
        var draft = projects.active(realm.id());
        assertFalse(projects.confirm(world, realm, alice, solo.seat(), solo.partner(), draft.id(), 1));
        assertFalse(world.canManageVillage(alice, solo.partner()));

        var data = new PlayerQuestData();
        VillageContactService.establish(data, world.village(solo.partner()).orElseThrow(), VillageBondType.GRANARY);
        var view = CrownCompactsDesk.view(world, data, alice, solo.seat(), 0, projects, List.of(), null);
        assertTrue(view.options().stream().anyMatch(option -> option.target().equals(draft.id())
                && option.label().getContents() instanceof TranslatableContents text
                && text.getKey().equals("screen.village-quest.compacts.project.npc_invite")));
        assertTrue(projects.canRequestNpcConsent(world, realm, alice, solo.seat(), solo.partner(), draft.id(), 1));
        assertFalse(projects.canRequestNpcConsent(world, realm, courier, solo.seat(), solo.partner(), draft.id(), 1));
        var compacts = world.compacts();
        var meeting = compacts.inviteConsent(alice, solo.seat(), solo.partner(), draft.id(), 100).orElseThrow();
        assertEquals(solo.seat(), CrownCompactsDesk.journalCouncil(world, realm, alice, solo.partner()));
        var visiting = CrownCompactsDesk.view(world, data, alice, solo.seat(), 0, projects, List.of(), null);
        assertTrue(visiting.lines().contains(CrownCompactsDesk.consentDirections(world, solo.seat(), solo.partner())));
        var reloaded = LivingKingdomsState.TYPE.codec().parse(NbtOps.INSTANCE,
                LivingKingdomsState.TYPE.codec().encodeStart(NbtOps.INSTANCE, world).getOrThrow()).getOrThrow();
        realm = reloaded.compacts().kingdom(realm.id()).orElseThrow();
        projects = KingdomProjects.fromNbt(projects.toNbt());
        assertEquals(meeting, reloaded.compacts().consentMeeting(alice, solo.seat(), meeting.id(), 101).orElseThrow());
        assertFalse(reloaded.compacts().meet(alice, solo.seat(), meeting.id(), 101));
        assertFalse(projects.confirmNpcConsent(reloaded, realm, alice, solo.seat(), meeting.id(), 0, 101));
        assertFalse(projects.confirmNpcConsent(reloaded, realm, alice, solo.seat(), meeting.id(), 1, meeting.expires()));
        assertTrue(projects.confirmNpcConsent(reloaded, realm, alice, solo.seat(), meeting.id(), 1, 102));
        assertFalse(projects.confirmNpcConsent(reloaded, realm, alice, solo.seat(), meeting.id(), 2, 102));
        assertEquals(KingdomProjects.Phase.ACTIVE, projects.phase(reloaded, realm, projects.active(realm.id())));
        assertTrue(projects.deliveredRoad(reloaded,
                new Connection(alice, UUID.randomUUID(), solo.seat(), solo.partner(), "active"), UUID.randomUUID()));
        assertTrue(projects.proposeAgenda(reloaded, realm, alice, solo.seat(), KingdomProjects.Agenda.SUPPLY, 3));
        var motion = projects.agendaMotion(reloaded, realm);
        assertTrue(projects.canRequestNpcConsent(reloaded, realm, alice, solo.seat(), solo.partner(), motion.id(), 4));
        var agendaMeeting = reloaded.compacts().inviteConsent(alice, solo.seat(), solo.partner(), motion.id(), 200).orElseThrow();
        assertTrue(projects.confirmNpcConsent(reloaded, realm, alice, solo.seat(), agendaMeeting.id(), 4, 201));
        assertEquals(KingdomProjects.Agenda.SUPPLY, projects.agenda(realm.id()));
        assertFalse(reloaded.canManageVillage(alice, solo.partner()));
    }

    @Test
    void aNewPlayerMandateSupersedesAnOutstandingNpcVisit() {
        var solo = soloRealm();
        var projects = new KingdomProjects();
        var pair = KingdomProjects.Pair.of(solo.seat(), solo.partner());
        assertTrue(projects.propose(world, solo.realm(), alice, solo.seat(), pair, KingdomProjects.Kind.ROAD, 0));
        var draft = projects.active(solo.realm().id());
        var meeting = world.compacts().inviteConsent(alice, solo.seat(), solo.partner(), draft.id(), 10).orElseThrow();
        assertTrue(world.recognizeMediator(solo.partner(), bob, true));
        assertFalse(projects.confirmNpcConsent(world, solo.realm(), alice, solo.seat(), meeting.id(), 1, 11));
        assertEquals(1, world.compacts().reconcileMeetings(11).size());
        assertTrue(projects.confirm(world, solo.realm(), bob, solo.partner(), solo.partner(), draft.id(), 1));
    }

    @Test
    void roadRecognitionFollowsItsExactSavedConnectionAndSurvivesBothProjectSchemas() {
        var projects = new KingdomProjects();
        var road = new Connection(courier, UUID.randomUUID(), home, partner, "active");
        var parallel = new Connection(courier, UUID.randomUUID(), home, partner, "active");
        activate(projects);
        assertTrue(projects.deliveredRoad(world, road, UUID.randomUUID()));
        assertTrue(projects.recognisesRoad(world, road));
        assertFalse(projects.recognisesRoad(world, parallel));

        var paused = new Connection(courier, road.id(), home, partner, "paused");
        assertTrue(projects.recognisesRoad(world, paused));
        assertFalse(projects.recognisesRoad(world, new Connection(bob, road.id(), home, partner, "active")));
        assertFalse(projects.recognisesRoad(world, new Connection(courier, road.id(), partner, home, "active")));

        var snapshot = (CompoundTag) projects.toNbt();
        var legacy = snapshot.copy();
        legacy.putInt("schema", 1);
        var row = (CompoundTag) legacy.getListOrEmpty("boards").get(0);
        row.put("history", row.get("completions"));
        row.remove("completions");
        for (var state : List.of(snapshot, legacy)) {
            var loaded = KingdomProjects.fromNbt(state);
            assertFalse(loaded.readOnly());
            assertTrue(loaded.recognisesRoad(world, road));
            assertFalse(loaded.recognisesRoad(world, parallel));
            assertEquals(1, loaded.completionCount(realmId));
        }
        var compacts = world.compacts();
        assertEquals(APPLIED, compacts.leave(bob, realmId, partner, realm().revision()));
        assertFalse(projects.recognisesRoad(world, road));
        assertEquals(1, projects.completionCount(realmId));
        var join = compacts.proposeMotion(alice, home, realmId, realm().revision(),
                CrownCompacts.MotionKind.JOIN, partner).orElseThrow();
        assertEquals(APPLIED, compacts.signMotion(alice, home, realmId, join.id(), false));
        assertEquals(APPLIED, compacts.signMotion(bob, partner, realmId, join.id(), false));
        assertEquals(APPLIED, compacts.ratifyMotion(alice, home, realmId, join.id()));
        var restoredWorld = LivingKingdomsState.fromNbt(LivingKingdomsState.toNbt(world));
        var restored = KingdomProjects.fromNbt(snapshot);
        assertTrue(restored.recognisesRoad(restoredWorld, road));
        assertFalse(restored.recognisesRoad(restoredWorld, parallel));
    }

    @Test
    void aRecognisedRoadSharesOnlyAnActualShortageOnItsActiveDirectRoute() {
        var projects = new KingdomProjects();
        var network = LivingVillageNetworkState.TYPE.codec().parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow();
        network.ensureVillage(bob, 0, 500, 0, VillageBondType.GRANARY);
        var shortage = network.adminSetVillageSupport(bob, 0, 12);
        assertTrue(world.markets().observeHomeNeed(partner, bob, shortage));
        var direct = new Connection(courier, UUID.randomUUID(), home, partner, "active");
        assertNull(KingdomProjectSupply.concordDemand(world, projects, network, direct));
        activate(projects);
        assertTrue(projects.deliveredRoad(world, direct, UUID.randomUUID()));
        assertEquals(shortage.need(), KingdomProjectSupply.concordDemand(world, projects, network, direct).need());
        assertNull(KingdomProjectSupply.concordDemand(world, projects, network,
                new Connection(courier, direct.id(), home, partner, "paused")));
        network.adminSetVillageSupport(bob, 0, 39);
        assertNotNull(KingdomProjectSupply.concordDemand(world, projects, network, direct));
        network.adminSetVillageSupport(bob, 0, 40);
        assertEquals(40, KingdomProjectSupply.supplyStatus(world, network, partner).support());
        assertNull(KingdomProjectSupply.concordDemand(world, projects, network, direct));
        network.adminSetVillageSupport(bob, 0, 75);
        assertEquals(75, KingdomProjectSupply.supplyStatus(world, network, partner).support());
        assertNull(KingdomProjectSupply.concordDemand(world, projects, network, direct));
    }

    @Test
    void aFullyRatifiedRoadOutlivesTheSignersMandateAndReload() {
        var projects = new KingdomProjects();
        assertEquals(LivingKingdomsState.Mutation.APPLIED, world.setDelegate(alice, home, 0, courier, true));
        assertTrue(projects.propose(world, realm(), courier, home, pair, KingdomProjects.Kind.ROAD, 0));
        var id = projects.active(realmId).id();
        UUID partnerDelegate = UUID.randomUUID();
        assertEquals(LivingKingdomsState.Mutation.APPLIED, world.setDelegate(bob, partner, 0, partnerDelegate, true));
        assertTrue(projects.confirm(world, realm(), partnerDelegate, partner, partner, id, 1));
        assertEquals(LivingKingdomsState.Mutation.APPLIED, world.setDelegate(alice, home, 1, courier, false));
        assertEquals(LivingKingdomsState.Mutation.APPLIED, world.setDelegate(bob, partner, 1, partnerDelegate, false));
        var loaded = KingdomProjects.fromNbt(projects.toNbt());
        assertEquals(KingdomProjects.Phase.ACTIVE, loaded.phase(world, realm(), loaded.active(realmId)));
        assertFalse(loaded.cancel(world, realm(), courier, home, id, 2));
        assertFalse(loaded.cancel(world, realm(), partnerDelegate, partner, id, 2));
        assertTrue(loaded.canCancel(world, realm(), loaded.active(realmId), bob, partner));
        assertTrue(loaded.deliveredRoad(world,
                new Connection(bob, UUID.randomUUID(), home, partner, "active"), UUID.randomUUID()));
    }

    @Test
    void revokingTheProposerMandateRequiresFreshApprovalBeforeAnyFreightCanCount() {
        var projects = new KingdomProjects();
        assertEquals(LivingKingdomsState.Mutation.APPLIED, world.setDelegate(alice, home, 0, courier, true));
        assertTrue(projects.propose(world, realm(), courier, home, pair, KingdomProjects.Kind.ROAD, 0));
        var draft = projects.active(realmId).id();
        assertFalse(projects.confirm(world, realm(), courier, home, partner, draft, 1));
        assertEquals(LivingKingdomsState.Mutation.APPLIED, world.setDelegate(alice, home, 1, courier, false));
        assertTrue(projects.confirm(world, realm(), bob, partner, partner, draft, 1));
        assertEquals(KingdomProjects.Phase.WAITING, projects.phase(world, realm(), projects.active(realmId)));
        assertFalse(projects.deliveredRoad(world, new Connection(courier, UUID.randomUUID(), home, partner, "active"), UUID.randomUUID()));
        assertFalse(projects.confirm(world, realm(), alice, home, home, draft, 1));
        assertTrue(projects.confirm(world, realm(), alice, home, home, draft, 2));
        assertEquals(KingdomProjects.Phase.ACTIVE, projects.phase(world, realm(), projects.active(realmId)));
    }

    @Test
    void seatTransferKeepsProjectAndReturningMemberNeedsNewSignaturesEvenAfterReload() {
        var projects = new KingdomProjects();
        UUID project = activate(projects);
        var compact = world.compacts();
        var move = compact.proposeMotion(bob, partner, realmId, realm().revision(),
                CrownCompacts.MotionKind.MOVE_SEAT, partner).orElseThrow();
        assertEquals(APPLIED, compact.signMotion(alice, home, realmId, move.id(), false));
        assertEquals(APPLIED, compact.signMotion(bob, partner, realmId, move.id(), false));
        assertEquals(APPLIED, compact.ratifyMotion(bob, partner, realmId, move.id()));
        assertEquals(KingdomProjects.Phase.ACTIVE, projects.phase(world, realm(), projects.active(realmId)));
        assertEquals(APPLIED, compact.leave(alice, realmId, home, realm().revision()));
        assertEquals(KingdomProjects.Phase.MISSING_MEMBER, projects.phase(world, realm(), projects.active(realmId)));
        var join = compact.proposeMotion(bob, partner, realmId, realm().revision(),
                CrownCompacts.MotionKind.JOIN, home).orElseThrow();
        assertEquals(APPLIED, compact.signMotion(alice, home, realmId, join.id(), false));
        assertEquals(APPLIED, compact.signMotion(bob, partner, realmId, join.id(), false));
        assertEquals(APPLIED, compact.ratifyMotion(bob, partner, realmId, join.id()));

        var restoredWorld = LivingKingdomsState.fromNbt(LivingKingdomsState.toNbt(world));
        var restoredRealm = restoredWorld.compacts().kingdom(realmId).orElseThrow();
        var restored = KingdomProjects.fromNbt(projects.toNbt());
        assertEquals(KingdomProjects.Phase.RENEW_APPROVALS, restored.phase(restoredWorld, restoredRealm, restored.active(realmId)));
        assertFalse(restored.deliveredRoad(restoredWorld, new Connection(courier, UUID.randomUUID(), home, partner, "active"), UUID.randomUUID()));
        assertTrue(restored.confirm(restoredWorld, restoredRealm, alice, home, home, project, 2));
        assertTrue(restored.confirm(restoredWorld, restoredRealm, bob, partner, partner, project, 3));
        assertEquals(KingdomProjects.Phase.ACTIVE, restored.phase(restoredWorld, restoredRealm, restored.active(realmId)));
    }

    @Test
    void supplyPersistsAnActualMatchingNeedChangeAndReconcilesEitherSnapshotOrder() {
        var quests = QuestState.TYPE.codec().parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow();
        var network = LivingVillageNetworkState.TYPE.codec().parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow();
        var contact = VillageContactService.establish(quests.getPlayerData(bob), world.village(partner).orElseThrow(), VillageBondType.GRANARY);
        assertTrue(contact.accepted());
        network.ensureVillage(bob, 0, 500, 0, VillageBondType.GRANARY);
        assertNull(KingdomProjectSupply.shortage(world, network, partner));
        var need = network.adminSetVillageSupport(bob, 0, 12);
        assertTrue(world.markets().observeHomeNeed(partner, bob, need));
        var beforeNetwork = LivingVillageNetworkState.TYPE.codec().encodeStart(NbtOps.INSTANCE, network).getOrThrow();
        var projects = quests.kingdomProjects();
        var goal = KingdomProjectSupply.shortage(world, network, partner);
        assertNotNull(goal);
        assertTrue(projects.proposeSupply(world, realm(), alice, home, goal, 0));
        UUID project = projects.active(realmId).id();
        assertTrue(projects.confirm(world, realm(), bob, partner, partner, project, 1));
        var beforeProject = projects.toNbt();

        var data = quests.getPlayerData(courier);
        UUID routeId = UUID.randomUUID(), contractId = UUID.randomUUID();
        bindDirectRoute(data, routeId);
        var contract = java.util.Arrays.stream(TradeContractType.values()).filter(type -> need.need().matches(type.item()))
                .findFirst().orElseThrow();
        data.setTradeRouteInt("guild_contract_type", contract.ordinal() + 1);
        data.setTradeRouteInt("guild_contract_route", 1);
        data.setTradeRouteInt("guild_contract_due_day", Integer.MAX_VALUE);
        data.setTradeRouteString("guild_contract_instance", contractId.toString());
        data.setTradeRouteFlag("guild_contract_supplied", true);

        var level = mock(ServerLevel.class);
        var server = mock(MinecraftServer.class);
        var life = VillageLifeState.TYPE.codec().parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow();
        when(level.getServer()).thenReturn(server);
        when(level.dimension()).thenReturn(Level.OVERWORLD);
        when(server.isSameThread()).thenReturn(true);
        when(server.getPlayerList()).thenReturn(mock(PlayerList.class));
        try (var q = mockStatic(QuestState.class, CALLS_REAL_METHODS); var k = mockStatic(LivingKingdomsState.class);
             var l = mockStatic(VillageLifeState.class); var n = mockStatic(LivingVillageNetworkState.class)) {
            q.when(() -> QuestState.get(server)).thenReturn(quests);
            k.when(() -> LivingKingdomsState.get(server)).thenReturn(world);
            l.when(() -> VillageLifeState.get(server)).thenReturn(life);
            n.when(() -> LivingVillageNetworkState.get(server)).thenReturn(network);
            assertNull(KingdomProjectSupply.beforeArrival(level, courier, 0, contractId, Items.DIAMOND));
            assertTrue(KingdomProjectSupply.requestedNeeds(level, world, courier).contains(need.need()));
            TradeGuildService.onRouteArrival(level, courier, 0);
        }
        assertEquals(32, network.marketSnapshot(bob, 0).orElseThrow().support());
        assertEquals(1, projects.history(realmId).size());
        var proof = assertInstanceOf(KingdomProjects.SupplyProof.class, projects.history(realmId).getFirst().proof()).delivery();
        assertEquals(contractId, proof.contract());
        assertEquals(12, proof.priorSupport());
        assertEquals(32, proof.support());
        assertFalse(projects.proposeSupply(world, realm(), alice, home, goal, 3));

        var networkAhead = LivingVillageNetworkState.TYPE.codec().parse(NbtOps.INSTANCE,
                LivingVillageNetworkState.TYPE.codec().encodeStart(NbtOps.INSTANCE, network).getOrThrow()).getOrThrow();
        var olderBoard = KingdomProjects.fromNbt(beforeProject);
        assertTrue(olderBoard.reconcileSupplyOnLoad(world, networkAhead));
        assertFalse(olderBoard.reconcileSupplyOnLoad(world, networkAhead));
        assertEquals(projects.history(realmId), olderBoard.history(realmId));

        var boardAhead = KingdomProjects.fromNbt(projects.toNbt());
        var olderNetwork = LivingVillageNetworkState.TYPE.codec().parse(NbtOps.INSTANCE, beforeNetwork).getOrThrow();
        boardAhead.reconcileSupplyOnLoad(world, olderNetwork);
        boardAhead.reconcileSupplyOnLoad(world, olderNetwork);
        assertTrue(olderNetwork.hasSupplyContract(contractId));
        assertEquals(32, olderNetwork.marketSnapshot(bob, 0).orElseThrow().support());
    }

    @Test
    void savedProjectAcceptsOneSuppliedDirectContractAndSharesItsSnapshotWithTheFreightPayment() {
        var quests = QuestState.TYPE.codec().parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow();
        UUID project = activate(quests.kingdomProjects());
        UUID routeId = UUID.randomUUID(), contractId = UUID.randomUUID();
        var data = quests.getPlayerData(courier);
        bindDirectRoute(data, routeId);
        data.setTradeRouteInt("guild_contract_type", 1);
        data.setTradeRouteInt("guild_contract_route", 1);
        data.setTradeRouteInt("guild_contract_due_day", Integer.MAX_VALUE);
        data.setTradeRouteString("guild_contract_instance", contractId.toString());

        var level = mock(ServerLevel.class);
        var server = mock(MinecraftServer.class);
        var life = VillageLifeState.TYPE.codec().parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow();
        var network = LivingVillageNetworkState.TYPE.codec().parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow();
        when(level.getServer()).thenReturn(server);
        when(level.dimension()).thenReturn(Level.OVERWORLD);
        when(server.isSameThread()).thenReturn(true);
        when(server.getPlayerList()).thenReturn(mock(PlayerList.class));
        try (var q = mockStatic(QuestState.class, CALLS_REAL_METHODS); var k = mockStatic(LivingKingdomsState.class);
             var l = mockStatic(VillageLifeState.class); var n = mockStatic(LivingVillageNetworkState.class);
             var villages = mockStatic(VillageBondService.class)) {
            q.when(() -> QuestState.get(server)).thenReturn(quests);
            k.when(() -> LivingKingdomsState.get(server)).thenReturn(world);
            l.when(() -> VillageLifeState.get(server)).thenReturn(life);
            n.when(() -> LivingVillageNetworkState.get(server)).thenReturn(network);
            TradeGuildService.onRouteArrival(level, courier, 0);
            assertTrue(quests.kingdomProjects().history(realmId).isEmpty(), "An empty wagon proves nothing");
            data.setTradeRouteFlag("guild_contract_supplied", true);
            TradeGuildService.onRouteArrival(level, courier, 1);
            assertTrue(quests.kingdomProjects().history(realmId).isEmpty(), "Another route cannot complete the project");
            TradeGuildService.onRouteArrival(level, courier, 0);
            long paid = data.getCurrencyBalance();
            assertTrue(paid > 0);
            TradeGuildService.onRouteArrival(level, courier, 0);
            assertEquals(paid, data.getCurrencyBalance());
            var saved = QuestState.TYPE.codec().encodeStart(NbtOps.INSTANCE, quests).getOrThrow();
            var restored = QuestState.TYPE.codec().parse(NbtOps.INSTANCE, saved).getOrThrow();
            var board = restored.kingdomProjects();
            assertEquals(List.of(new KingdomProjects.Completion(project, KingdomProjects.Kind.ROAD, pair,
                    new KingdomProjects.FreightProof(contractId, routeId, courier, home, partner), java.util.Set.of(alice, bob))), board.history(realmId));
            assertEquals(realmId, board.rewardRealm(world, courier, KingdomProjects.Kind.ROAD));
            assertEquals(realmId, board.rewardRealm(world, bob, KingdomProjects.Kind.ROAD));
            assertNull(board.rewardRealm(world, UUID.randomUUID(), KingdomProjects.Kind.ROAD));
            assertNull(board.active(realmId));
            assertEquals(paid, restored.getPlayerData(courier).getCurrencyBalance());
            assertEquals(1, restored.getPlayerData(courier).getTradeRouteInt("guild_contracts_completed"));
            assertFalse(board.propose(world, realm(), alice, home, pair, KingdomProjects.Kind.ROAD, 3));
        }
    }

    @Test
    void councilOffersRecognisedPartnersAFollowUpTradePact() {
        var projects = new KingdomProjects();
        var data = new PlayerQuestData();
        assertTrue(VillageContactService.establish(data, world.village(partner).orElseThrow(), VillageBondType.FORGE).accepted());
        var route = new Connection(courier, UUID.randomUUID(), home, partner, "active");
        activate(projects);
        assertTrue(projects.deliveredRoad(world, route, UUID.randomUUID()));
        var view = CrownCompactsDesk.view(world, data, alice, home, 0, projects, List.of(route), null);
        assertTrue(view.options().stream().anyMatch(option -> option.target().equals(partner)
                && option.label().getContents() instanceof TranslatableContents label
                && label.getKey().equals("screen.village-quest.compacts.project.trade")));
        assertTrue(hasLine(view.lines(), "screen.village-quest.compacts.project.concord_link"));

        var paused = new Connection(courier, route.id(), home, partner, "paused");
        var pausedView = CrownCompactsDesk.view(world, data, alice, home, 0, projects, List.of(paused), null);
        assertTrue(hasLine(pausedView.lines(), "screen.village-quest.compacts.project.concord_paused"));
        assertFalse(hasLine(pausedView.options().stream().map(CrownCompactsDesk.Option::label).toList(),
                "screen.village-quest.compacts.project.trade"));

        var replacement = new Connection(courier, UUID.randomUUID(), home, partner, "active");
        var replacedView = CrownCompactsDesk.view(world, data, alice, home, 0, projects, List.of(replacement), null);
        assertTrue(hasLine(replacedView.lines(), "screen.village-quest.compacts.project.concord_history"));
        assertTrue(hasLine(replacedView.chronicle(), "screen.village-quest.compacts.project.road_done"));
        assertFalse(hasLine(replacedView.options().stream().map(CrownCompactsDesk.Option::label).toList(),
                "screen.village-quest.compacts.project.trade"));
    }

    private static boolean hasLine(List<net.minecraft.network.chat.Component> lines, String key) {
        return lines.stream().anyMatch(line -> line.getContents() instanceof TranslatableContents text && text.getKey().equals(key));
    }

    @Test
    void cancellationRejectsStaleButtonsAndFutureDataRemainsReadOnly() {
        var projects = new KingdomProjects();
        UUID old = activate(projects);
        assertFalse(projects.cancel(world, realm(), courier, home, old, 2));
        assertTrue(projects.cancel(world, realm(), alice, home, old, 2));
        assertFalse(projects.propose(world, realm(), alice, home, pair, KingdomProjects.Kind.ROAD, 0));
        assertTrue(projects.propose(world, realm(), alice, home, pair, KingdomProjects.Kind.ROAD, 3));
        assertFalse(projects.confirm(world, realm(), bob, partner, partner, old, 4));
        var future = (CompoundTag) projects.toNbt();
        future.putInt("schema", 50);
        var restored = KingdomProjects.fromNbt(future);
        assertTrue(restored.readOnly());
        assertFalse(restored.propose(world, realm(), alice, home, pair, KingdomProjects.Kind.ROAD, 0));
        assertEquals(future, restored.toNbt());
    }

    private UUID activate(KingdomProjects projects) {
        assertTrue(projects.propose(world, realm(), alice, home, pair, KingdomProjects.Kind.ROAD, 0));
        UUID id = projects.active(realmId).id();
        assertTrue(projects.confirm(world, realm(), bob, partner, partner, id, 1));
        return id;
    }

    @Test
    void peaceCountsOnlyTheBoundNativeMediationEvenWhenTheWorldSnapshotArrivesFirst() {
        for (var type : List.of(KingdomDiplomacy.Type.SUPPLY, KingdomDiplomacy.Type.FRIENDSHIP)) {
            var offer = world.diplomacy().offer(alice, home, partner, 0, 0, type, -1, KingdomDiplomacy.Terms.BALANCED).orElseThrow();
            world.diplomacy().accept(bob, offer.id(), offer.revision()).orElseThrow();
        }
        var initial = LivingKingdomsState.toNbt(world);
        var rows = initial.getCompoundOrEmpty("diplomacy").getListOrEmpty("contracts");
        for (var row : rows) if (row instanceof CompoundTag agreement && agreement.getStringOr("type", "").equals("FRIENDSHIP")) {
            agreement.putString("status", "SIGNED");
            agreement.putBoolean("met", true);
        }
        var state = LivingKingdomsState.fromNbt(initial);
        var kingdom = state.compacts().kingdom(realmId).orElseThrow();
        var projects = new KingdomProjects();
        var crises = state.crises();
        var mediation = crises.startLoyalty(alice, home, partner, VillageNeed.GRANARY_PANTRY, 4, 2).orElseThrow();
        assertFalse(projects.propose(state, kingdom, alice, home, pair, KingdomProjects.Kind.PEACE, 0));
        crises.hear(alice, home);
        crises.hear(alice, partner);
        assertTrue(crises.choose(alice, mediation.id(), crises.current(alice).orElseThrow().revision(), KingdomCrisis.Choice.KEEP_HOME));
        assertTrue(projects.propose(state, kingdom, alice, home, pair, KingdomProjects.Kind.PEACE, 0));
        UUID project = projects.active(realmId).id();
        assertTrue(projects.confirm(state, kingdom, bob, partner, partner, project, 1));
        assertFalse(projects.reconcilePeace(state, realmId));
        crises.hear(alice, partner);
        assertTrue(crises.choose(alice, mediation.id(), crises.current(alice).orElseThrow().revision(), KingdomCrisis.Choice.APOLOGIZE));
        crises.hear(alice, home);
        crises.hear(alice, partner);
        assertTrue(crises.ready(alice, true));
        assertTrue(crises.choose(alice, mediation.id(), crises.current(alice).orElseThrow().revision(), KingdomCrisis.Choice.REOPEN));

        var restoredWorld = LivingKingdomsState.fromNbt(LivingKingdomsState.toNbt(state));
        var restored = KingdomProjects.fromNbt(projects.toNbt());
        assertTrue(restored.reconcilePeaceOnLoad(restoredWorld));
        assertFalse(restored.reconcilePeaceOnLoad(restoredWorld));
        assertEquals(List.of(new KingdomProjects.Completion(project, KingdomProjects.Kind.PEACE, pair,
                new KingdomProjects.PeaceProof(mediation.id(), alice), java.util.Set.of(alice, bob))), restored.history(realmId));
        assertEquals(realmId, restored.rewardRealm(restoredWorld, alice, KingdomProjects.Kind.PEACE));
        assertEquals(mediation.id().toString(), restoredWorld.crises().loyaltyReward(alice));
        assertEquals("", restoredWorld.crises().loyaltyReward(bob));
    }

    @Test
    void aRealExchangeRequiresTheSameReaderAtBothVillagesAndSurvivesSaveLoadWithoutAnArchive() {
        var projects = new KingdomProjects();
        var from = UUID.randomUUID();
        var to = UUID.randomUUID();
        assertTrue(projects.propose(world, realm(), alice, home, pair, KingdomProjects.Kind.KNOWLEDGE, 0));
        var id = projects.active(realmId).id();
        assertNull(projects.exchange(world, alice, home, from, KingdomProjects.Topic.GRANARY, false));
        assertTrue(projects.confirm(world, realm(), bob, partner, partner, id, 1));
        var note = projects.exchange(world, alice, home, from, KingdomProjects.Topic.GRANARY, false);
        assertNotNull(note);
        assertFalse(note.shared());
        assertEquals(partner, note.destination());
        assertNull(projects.exchange(world, alice, home, from, KingdomProjects.Topic.GRANARY, false));
        assertFalse(projects.exchange(world, bob, partner, to, KingdomProjects.Topic.FORGE, false).shared());
        assertTrue(projects.history(realmId).isEmpty());

        var restored = KingdomProjects.fromNbt(projects.toNbt());
        assertTrue(restored.exchange(world, alice, partner, to, KingdomProjects.Topic.FORGE, false).shared());
        assertNull(restored.exchange(world, alice, partner, to, KingdomProjects.Topic.FORGE, false));
        var reloaded = KingdomProjects.fromNbt(restored.toNbt());
        assertEquals(List.of(new KingdomProjects.Completion(id, KingdomProjects.Kind.KNOWLEDGE, pair,
                new KingdomProjects.KnowledgeProof(note.study(), partner, to), java.util.Set.of(alice, bob))), reloaded.history(realmId));
        assertNull(reloaded.rewardRealm(world, to, KingdomProjects.Kind.KNOWLEDGE), "An NPC representative is not a recipient");
        assertEquals(realmId, reloaded.rewardRealm(world, alice, KingdomProjects.Kind.KNOWLEDGE));
        assertEquals(realmId, reloaded.rewardRealm(world, bob, KingdomProjects.Kind.KNOWLEDGE));
    }

    private record SoloRealm(UUID seat, UUID partner, CrownCompacts.Realm realm) {}

    private SoloRealm soloRealm() {
        var seat = town(alice, 2500);
        var partner = world.registerGenerated(VillageKey.overworld(3100, 0), new BlockPos(3100, 64, 0),
                "Willow Bank").orElseThrow().id();
        var compacts = world.compacts();
        var meeting = compacts.invite(alice, seat, partner, 10).orElseThrow();
        assertTrue(compacts.meet(alice, seat, meeting.id(), 11));
        var charter = compacts.propose(alice, seat, partner, "Willow Pact", CrownCompacts.Emblem.OAK).orElseThrow();
        assertEquals(APPLIED, compacts.approve(charter.id(), 0, seat, alice));
        assertEquals(APPLIED, compacts.approveGenerated(charter.id(), 0, partner, meeting.visitor()));
        assertEquals(APPLIED, compacts.found(charter.id(), 0, alice));
        assertEquals(APPLIED, compacts.resolve(charter.id(), 0, CrownCompacts.Outcome.RELIEF));
        var crowning = compacts.invite(alice, seat, partner, 20).orElseThrow();
        assertTrue(compacts.meet(alice, seat, crowning.id(), 21));
        return new SoloRealm(seat, partner, compacts.kingdom(charter.id()).orElseThrow());
    }

    private UUID crown() {
        var compact = world.compacts();
        var charter = compact.propose(alice, home, partner, "River Pact", CrownCompacts.Emblem.BRIDGE).orElseThrow();
        assertEquals(APPLIED, compact.approve(charter.id(), 0, home, alice));
        assertEquals(APPLIED, compact.approve(charter.id(), 0, partner, bob));
        assertEquals(APPLIED, compact.found(charter.id(), 0, alice));
        assertEquals(APPLIED, compact.resolve(charter.id(), 0, CrownCompacts.Outcome.RELIEF));
        assertEquals(APPLIED, compact.crown(charter.id(), 1));
        return charter.id();
    }

    private CrownCompacts.Realm realm() { return world.compacts().kingdom(realmId).orElseThrow(); }

    private static void bindDirectRoute(PlayerQuestData data, UUID routeId) {
        data.setTradeRouteFlag("home_bound", true);
        data.setTradeRouteInt("route_count", 1);
        data.setTradeRouteInt("route_0_x", 500);
        data.setTradeRouteString("route_0_connection_id", routeId.toString());
        for (String end : List.of("home", "destination")) {
            String key = "route_0_anchor_" + end;
            data.setTradeRouteFlag(key, true);
            data.setTradeRouteInt(key + "_x", end.equals("home") ? 0 : 500);
            data.setTradeRouteInt(key + "_y", 64);
        }
    }

    private UUID town(UUID owner, int x) {
        return world.registerCustom(UUID.randomUUID(), owner, VillageKey.overworld(x, 0),
                new BlockPos(x, 64, 0), "Town " + x).orElseThrow().id();
    }
}
