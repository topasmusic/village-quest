package de.quest.kingdom;

import static de.quest.kingdom.CrownCompacts.Result.*;
import static org.junit.jupiter.api.Assertions.*;

import de.quest.data.PlayerQuestData;
import de.quest.shrine.VillageBondType;
import de.quest.shrine.VillageContactService;
import de.quest.village.VillageLifeState.VillageKey;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class CrownCompactsTest {
    @Test
    void journalDistinctionRequiresTheEarnedReceiptAndIsOffByDefault() {
        var data = new de.quest.data.PlayerQuestData();
        var locked = de.quest.network.Payloads.JournalDistinction.LOCKED;
        var hidden = de.quest.network.Payloads.JournalDistinction.HIDDEN;
        var visible = de.quest.network.Payloads.JournalDistinction.VISIBLE;
        assertEquals(locked, CrownCompactsRewards.distinction(data));
        assertFalse(CrownCompactsRewards.setJournalTitle(data, true));
        data.setTradeRouteString(de.quest.data.PersonalResetReceipts.PREFIX + "compacts.realm", UUID.randomUUID().toString());
        assertEquals(hidden, CrownCompactsRewards.distinction(data));
        assertTrue(CrownCompactsRewards.setJournalTitle(data, true));
        assertFalse(CrownCompactsRewards.setJournalTitle(data, true));
        assertEquals(visible, CrownCompactsRewards.distinction(data));
        assertEquals(hidden, CrownCompactsRewards.distinction(data.personalRestart()));
        assertTrue(CrownCompactsRewards.setJournalTitle(data, false));
        assertEquals(hidden, CrownCompactsRewards.distinction(data));
    }

    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID carol = UUID.randomUUID();
    private final LivingKingdomsState world = new LivingKingdomsState();
    private final KingdomProjects projects = new KingdomProjects();
    private final UUID seat = village(alice, 100);
    private final UUID partner = village(bob, 200);
    private final UUID rival = village(carol, 300);

    @BeforeAll
    static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test
    void completedFoundersKeepMembershipOffersWithoutGettingAnotherFoundingInvitation() {
        var charter = crowned();
        var offer = world.compacts().proposeMotion(alice, seat, charter.id(), 2, CrownCompacts.MotionKind.JOIN, rival).orElseThrow();
        var contact = village(bob, 500);
        var data = new PlayerQuestData();
        data.setStoryCompleted("living_kingdoms", true);
        know(data, contact);
        assertTrue(CrownCompactsDesk.view(world, data, carol, rival, 0, projects, List.of(), null).options().stream()
                .anyMatch(option -> option.target().equals(contact)));
        data.setStoryCompleted(CrownCompactsProgress.ARC.id(), true);

        var actions = CrownCompactsDesk.view(world, data, carol, rival, 0, projects, List.of(), null).options();
        assertEquals(List.of(offer.id()), actions.stream().map(CrownCompactsDesk.Option::target).toList());
    }

    @Test
    void compactContactPagesCoverDistinctPartnersAndClampToTheLastFullPage() {
        var data = new PlayerQuestData();
        data.setStoryCompleted("living_kingdoms", true);
        var expected = new java.util.TreeSet<UUID>();
        for (int count = 0; count <= 64; count++) {
            if (count > 0) {
                var id = village(bob, 1000 + count * 100);
                expected.add(id);
                know(data, id);
            }
            if (count != 0 && count != 1 && count != 32 && count != 33 && count != 64) continue;
            var first = CrownCompactsDesk.view(world, data, alice, seat, 0, projects, List.of(), null);
            var last = CrownCompactsDesk.view(world, data, alice, seat, Integer.MAX_VALUE, projects, List.of(), null);
            assertEquals(count > 32 ? 2 : 1, first.panel().contactPages());
            assertEquals(count > 32 ? 1 : 0, last.panel().contactPage());
            assertEquals(expected.stream().limit(32).toList(), first.options().stream().map(CrownCompactsDesk.Option::target).toList());
            assertEquals(expected.stream().skip(count > 32 ? 32 : 0).toList(),
                    last.options().stream().map(CrownCompactsDesk.Option::target).toList());
        }
    }

    @Test
    void partnerWithBothCluesStillSeesExactWaypostCoordinates() {
        var charter = signed(seat, alice);
        assertEquals(APPLIED, world.compacts().found(charter.id(), 0, alice));
        assertTrue(world.compacts().locateWaypost(alice, charter.id(), 0, new BlockPos(105, 66, 103)));
        var data = new PlayerQuestData();
        data.setStoryCompleted("living_kingdoms", true);
        data.setTradeRouteString("compacts.story.kingdom", charter.id().toString());
        data.setTradeRouteInt("compacts.road.evidence", 7);

        var objective = CrownCompactsRoad.objective(data, world, bob);
        var text = assertInstanceOf(TranslatableContents.class, objective.getContents());
        assertArrayEquals(new Object[] {105, 66, 103}, text.getArgs());
    }

    @Test
    void waveUsesNearbySafeLedgesWithinTheHeightAndHorizontalLimits() {
        var post = new BlockPos(100, 64, 100);
        var rise = post.offset(4, 2, 0);
        var dip = post.offset(-5, -3, 0);
        var available = Set.of(rise, dip, post.offset(4, 4, 0), post.offset(7, 1, 0), post.offset(3, 1, 0));
        assertEquals(List.of(rise, dip), CrownCompactsDefence.wavePositions(post, available::contains));
        assertTrue(CrownCompactsDefence.wavePositions(post, pos -> false).isEmpty());
    }

    @Test
    void onlyAWinningFighterWithCurrentMandateGetsPersonalCreditAfterReload() {
        var charter = signed(seat, alice);
        var compacts = world.compacts();
        assertEquals(APPLIED, compacts.found(charter.id(), 0, alice));
        assertEquals(LivingKingdomsState.Mutation.APPLIED, world.setDelegate(bob, partner, 0, carol, true));
        var data = new PlayerQuestData();
        data.setStoryCompleted("living_kingdoms", true);
        data.setTradeRouteString("compacts.story.kingdom", charter.id().toString());
        assertFalse(CrownCompactsProgress.defended(world, data, carol));

        var attempt = UUID.randomUUID();
        assertEquals(STALE, compacts.resolveDefence(charter.id(), 1, attempt, Set.of(carol)));
        assertTrue(compacts.defenceVictory(charter.id()).isEmpty());
        assertEquals(APPLIED, compacts.resolveDefence(charter.id(), 0, attempt, Set.of(carol)));
        var restored = reload(world);
        assertEquals(attempt, restored.compacts().defenceVictory(charter.id()).orElseThrow().attempt());
        assertEquals(UNCHANGED, restored.compacts().resolveDefence(charter.id(), 1, UUID.randomUUID(), Set.of(alice)));
        assertFalse(CrownCompactsProgress.defended(restored, data, alice));
        assertFalse(CrownCompactsProgress.defended(restored, data, bob));
        assertTrue(CrownCompactsProgress.defended(restored, data, carol));
        assertEquals(LivingKingdomsState.Mutation.APPLIED, restored.setDelegate(bob, partner, 1, carol, false));
        assertFalse(CrownCompactsProgress.defended(restored, data, carol));
    }

    @Test
    void signedCharterAndSingleCrisisOutcomeSurviveReloadAndReplay() {
        var charter = signed(seat, alice);
        var afterRestart = reload(world);
        var compacts = afterRestart.compacts();
        assertEquals(APPLIED, compacts.found(charter.id(), 0, alice));
        assertEquals(APPLIED, compacts.resolve(charter.id(), 0, CrownCompacts.Outcome.RELIEF));
        assertEquals(STALE, compacts.resolve(charter.id(), 0, CrownCompacts.Outcome.DEFENCE));
        assertEquals(UNCHANGED, compacts.resolve(charter.id(), 1, CrownCompacts.Outcome.DIPLOMACY));
        assertEquals(APPLIED, compacts.crown(charter.id(), 1));
        var restored = reload(afterRestart).compacts().kingdomFor(partner).orElseThrow();
        assertEquals(compacts.kingdomFor(seat).orElseThrow(), restored);
        assertEquals(CrownCompacts.Outcome.RELIEF, restored.outcome());
        assertEquals(3, restored.chronicle().size());
        assertTrue(restored.crowned());
    }

    @Test
    void competingChartersCannotClaimTheSameVillage() {
        var first = signed(seat, alice);
        var second = signed(rival, carol);
        assertEquals(APPLIED, world.compacts().found(first.id(), 0, alice));
        assertEquals(STALE, world.compacts().found(second.id(), 0, carol));
        assertEquals(first.id(), reload(world).compacts().kingdomFor(partner).orElseThrow().id());
        assertTrue(world.compacts().kingdomFor(rival).isEmpty());
    }

    @Test
    void editedCharterRequiresBothSidesToConfirmTheNewRevision() {
        var first = signed(seat, alice);
        var edited = world.compacts().propose(alice, seat, partner, "New banner", CrownCompacts.Emblem.STAR).orElseThrow();
        assertEquals(first.id(), edited.id());
        assertEquals(STALE, world.compacts().approve(first.id(), 0, partner, bob));
        assertEquals(STALE, world.compacts().found(edited.id(), edited.revision(), alice));
        assertEquals(APPLIED, world.compacts().approve(edited.id(), edited.revision(), seat, alice));
        assertEquals(STALE, world.compacts().found(edited.id(), edited.revision(), alice));
        assertEquals(APPLIED, world.compacts().approve(edited.id(), edited.revision(), partner, bob));
        assertEquals(APPLIED, world.compacts().found(edited.id(), edited.revision(), alice));
    }

    @Test
    void revokedDelegateCannotRatifyThroughAnOldSignature() {
        var charter = signed(seat, alice);
        assertEquals(LivingKingdomsState.Mutation.APPLIED, world.setDelegate(bob, partner, 0, carol, true));
        assertEquals(APPLIED, world.compacts().approve(charter.id(), 0, partner, carol));
        assertEquals(LivingKingdomsState.Mutation.APPLIED, world.setDelegate(bob, partner, 1, carol, false));
        assertEquals(STALE, reload(world).compacts().found(charter.id(), 0, alice));
        assertEquals(UNAUTHORIZED, world.compacts().approve(charter.id(), 0, partner, carol));
    }

    @Test
    void futureWorldSectionSurvivesWithoutFreezingVillageAdministration() {
        var saved = LivingKingdomsState.toNbt(world);
        var section = saved.getCompoundOrEmpty("crownsAndCompacts");
        section.putInt("schemaVersion", 99);
        section.putString("opaqueData", "keep");
        var restored = LivingKingdomsState.fromNbt(saved);
        assertTrue(restored.compacts().readOnly());
        assertTrue(restored.compacts().propose(alice, seat, partner, "New", CrownCompacts.Emblem.OAK).isEmpty());
        assertEquals(LivingKingdomsState.Mutation.APPLIED, restored.rename(alice, seat, 0, "New village name"));
        assertEquals(section, LivingKingdomsState.toNbt(restored).get("crownsAndCompacts"));
    }

    @Test
    void anotherVisitSystemCannotEndAStoryVisitAfterReload() {
        var visitor = world.people().ensure(partner, KingdomPersonRegistry.Role.LEADER, 0).orElseThrow();
        assertTrue(world.people().depart(visitor.id(), visitor.revision(), seat));
        var saved = LivingKingdomsState.toNbt(world);
        var person = saved.getCompoundOrEmpty("people").getListOrEmpty("records").getCompoundOrEmpty(0);
        UUID operation = UUID.randomUUID();
        person.putString("visitOperation", operation.toString());
        var restored = LivingKingdomsState.fromNbt(saved);
        var current = restored.people().person(visitor.id()).orElseThrow();
        assertFalse(restored.people().endVisit(current.id(), current.revision(), false));
        assertEquals(operation.toString(), LivingKingdomsState.toNbt(restored)
                .getCompoundOrEmpty("people").getListOrEmpty("records").getCompoundOrEmpty(0)
                .getStringOr("visitOperation", ""));
        assertFalse(restored.people().depart(current.id(), current.revision(), rival));
        assertFalse(restored.people().endCompactVisit(current.id(), current.revision(), UUID.randomUUID()));
        assertTrue(restored.people().endCompactVisit(current.id(), current.revision(), operation));
        var available = restored.people().person(current.id()).orElseThrow();
        UUID next = UUID.randomUUID();
        assertTrue(restored.people().departForCompact(available.id(), available.revision(), rival, next));
        var visiting = restored.people().person(current.id()).orElseThrow();
        assertFalse(restored.people().endCompactVisit(visiting.id(), visiting.revision(), operation));
        assertEquals(next, reload(restored).people().visitOperation(current.id()).orElseThrow());
    }

    @Test
    void generatedLeaderWithoutHomeCouncilRetainsOneInvitationAcrossReload() {
        UUID town = world.registerGenerated(VillageKey.overworld(420, 100), new BlockPos(420, 64, 100),
                "Bridge End").orElseThrow().id();
        assertTrue(world.anchors().official(town, BuildingScanner.Role.COUNCIL).isEmpty());
        var invitation = world.compacts().invite(alice, seat, town, 5).orElseThrow();
        assertTrue(world.compacts().invite(carol, rival, town, 5).isEmpty());
        var restored = reload(world);
        assertEquals(invitation, restored.compacts().meetingAt(seat).orElseThrow());
        assertEquals(invitation.id(), restored.people().visitOperation(invitation.visitor()).orElseThrow());
        assertFalse(restored.compacts().cancelMeeting(carol, seat, invitation.id()));
        restored.compacts().reconcileMeetings(invitation.expires());
        assertTrue(restored.compacts().meetingAt(seat).isEmpty());
        assertTrue(restored.people().visitOperation(invitation.visitor()).isEmpty());
        assertTrue(restored.compacts().invite(carol, rival, town, invitation.expires()).isPresent());
        assertFalse(restored.canManageVillage(alice, town));
    }

    @Test
    void coronationReservesBothFoundingLeadersAndKeepsTheSamePeopleAfterReload() {
        var charter = signed(seat, alice);
        assertEquals(APPLIED, world.compacts().found(charter.id(), 0, alice));
        assertEquals(CrownCompacts.Rank.COUNT, world.compacts().rank(seat));
        assertEquals(CrownCompacts.Rank.NONE, world.compacts().rank(partner));
        assertTrue(world.compacts().invite(alice, seat, partner, 1).isEmpty());
        assertEquals(APPLIED, world.compacts().resolve(charter.id(), 0, CrownCompacts.Outcome.DIPLOMACY));
        var invitation = world.compacts().invite(alice, seat, partner, 2).orElseThrow();
        var leader = world.people().staff(seat, KingdomPersonRegistry.Role.LEADER).orElseThrow().id();
        assertTrue(world.compacts().invite(carol, rival, partner, 2).isEmpty());
        var restored = reload(world);
        assertTrue(restored.compacts().meet(alice, seat, invitation.id(), 3));
        assertFalse(restored.compacts().meet(alice, seat, invitation.id(), 3));
        assertTrue(restored.compacts().kingdomFor(seat).orElseThrow().crowned());
        assertEquals(CrownCompacts.Rank.SOVEREIGN, restored.compacts().rank(seat));
        assertEquals(leader, restored.people().staff(seat, KingdomPersonRegistry.Role.LEADER).orElseThrow().id());
        assertEquals(invitation.visitor(), restored.people().staff(partner, KingdomPersonRegistry.Role.LEADER).orElseThrow().id());
    }

    @Test
    void onlyTheSeatManagerCanLocateTheWaypostBeforeTheSharedResolution() {
        var charter = signed(seat, alice);
        var compacts = world.compacts();
        assertEquals(APPLIED, compacts.found(charter.id(), 0, alice));
        var position = new BlockPos(105, 64, 102);
        assertFalse(compacts.locateWaypost(bob, charter.id(), 0, position));
        assertFalse(compacts.locateWaypost(alice, charter.id(), 1, position));
        assertTrue(compacts.locateWaypost(alice, charter.id(), 0, position));
        var restored = reload(world).compacts();
        assertEquals(position, restored.waypost(charter.id()).orElseThrow());
        assertEquals(APPLIED, restored.resolve(charter.id(), 0, CrownCompacts.Outcome.RELIEF));
        assertFalse(restored.locateWaypost(alice, charter.id(), 1, position.east()));
    }

    @Test
    void seatCanMoveAfterOldSeatWithdrawsAndTheLastMemberCanArchiveTheRealm() {
        var charter = crowned();
        var compacts = world.compacts();
        assertEquals(APPLIED, compacts.leave(alice, charter.id(), seat, 2));
        assertTrue(compacts.kingdomFor(seat).isEmpty());
        assertEquals(CrownCompacts.Rank.SOVEREIGN, compacts.rank(seat));
        assertEquals(List.of(partner), compacts.kingdom(charter.id()).orElseThrow().members());
        var motion = compacts.proposeMotion(bob, partner, charter.id(), 3, CrownCompacts.MotionKind.MOVE_SEAT, partner).orElseThrow();
        assertEquals(INVALID, compacts.signMotion(alice, seat, charter.id(), motion.id(), false));
        assertEquals(APPLIED, compacts.signMotion(bob, partner, charter.id(), motion.id(), false));
        var restored = reload(world).compacts();
        assertEquals(APPLIED, restored.ratifyMotion(bob, partner, charter.id(), motion.id()));
        assertEquals(CrownCompacts.Rank.SOVEREIGN, restored.rank(partner));
        assertEquals(CrownCompacts.Rank.NONE, restored.rank(seat));
        assertEquals(compacts.kingdom(charter.id()).orElseThrow().chronicle(), restored.kingdom(charter.id()).orElseThrow().chronicle());
        assertEquals(APPLIED, restored.leave(bob, charter.id(), partner, 4));
        assertTrue(restored.kingdomFor(partner).isEmpty());
        assertTrue(restored.kingdom(charter.id()).orElseThrow().crowned());
        assertEquals(3, restored.councilHistory(charter.id()).size());
    }

    @Test
    void seatRecoveryCanSupersedeAJoinProposalAndCollectTheOldSeatsVoteAtTheNewCouncil() {
        var charter = crowned();
        var compacts = world.compacts();
        var admission = compacts.proposeMotion(alice, seat, charter.id(), 2, CrownCompacts.MotionKind.JOIN, rival).orElseThrow();
        var transfer = compacts.proposeMotion(bob, partner, charter.id(), 2, CrownCompacts.MotionKind.MOVE_SEAT, partner).orElseThrow();
        assertEquals(STALE, compacts.signMotion(carol, rival, charter.id(), admission.id(), false));
        assertEquals(APPLIED, compacts.signMotion(alice, seat, charter.id(), transfer.id(), false));
        assertEquals(APPLIED, compacts.signMotion(bob, partner, charter.id(), transfer.id(), false));
        assertEquals(APPLIED, compacts.ratifyMotion(bob, partner, charter.id(), transfer.id()));
    }

    @Test
    void voluntaryAdmissionRechecksBothMandatesAndKeepsMembershipExclusive() {
        var charter = crowned();
        var compacts = world.compacts();
        var motion = compacts.proposeMotion(alice, seat, charter.id(), 2, CrownCompacts.MotionKind.JOIN, rival).orElseThrow();
        assertEquals(UNAUTHORIZED, compacts.signMotion(alice, rival, charter.id(), motion.id(), false));
        assertEquals(APPLIED, compacts.signMotion(alice, seat, charter.id(), motion.id(), false));
        assertEquals(STALE, compacts.ratifyMotion(alice, seat, charter.id(), motion.id()));
        assertEquals(APPLIED, compacts.signMotion(carol, rival, charter.id(), motion.id(), false));
        assertEquals(APPLIED, compacts.ratifyMotion(alice, seat, charter.id(), motion.id()));
        assertEquals(charter.id(), reload(world).compacts().kingdomFor(rival).orElseThrow().id());
        assertEquals(STALE, compacts.ratifyMotion(alice, seat, charter.id(), motion.id()));
    }

    @Test
    void withdrawingAMetPartnerInvalidatesTheSignedCharterAcrossReloadAndAllowsANewPartner() {
        var compacts = world.compacts();
        var meeting = compacts.invite(alice, seat, partner, 10).orElseThrow();
        assertTrue(compacts.meet(alice, seat, meeting.id(), 11));
        var first = signed(seat, alice);
        compacts = reload(world).compacts();
        assertFalse(compacts.cancelMeeting(bob, seat, meeting.id()));
        assertTrue(compacts.cancelMeeting(alice, seat, meeting.id()));
        assertEquals(STALE, compacts.found(first.id(), first.revision(), alice));
        assertEquals(STALE, compacts.approve(first.id(), first.revision(), partner, bob));
        var replacement = compacts.invite(alice, seat, rival, 12).orElseThrow();
        assertFalse(compacts.meet(alice, seat, meeting.id(), 13));
        assertTrue(compacts.meet(alice, seat, replacement.id(), 13));
        var revised = compacts.propose(alice, seat, rival, "Three Roads", CrownCompacts.Emblem.BRIDGE).orElseThrow();
        assertEquals(APPLIED, compacts.approve(revised.id(), revised.revision(), seat, alice));
        assertEquals(APPLIED, compacts.approve(revised.id(), revised.revision(), rival, carol));
        assertEquals(APPLIED, compacts.found(revised.id(), revised.revision(), alice));
        assertFalse(compacts.cancelMeeting(alice, seat, replacement.id()));
        assertTrue(compacts.kingdomFor(partner).isEmpty());
    }

    @Test
    void aPartnerMandateCanJoinOnlyItsBoundCrisisAndCannotOrganizeIt() {
        var charter = signed(seat, alice);
        assertEquals(APPLIED, world.compacts().found(charter.id(), 0, alice));
        var realm = world.compacts().kingdom(charter.id()).orElseThrow();
        var data = new PlayerQuestData();
        data.setStoryCompleted("living_kingdoms", true);
        assertFalse(CrownCompactsRoad.mayParticipate(world, data, bob, realm));
        data.setTradeRouteString("compacts.story.kingdom", realm.id().toString());
        assertTrue(CrownCompactsRoad.mayParticipate(world, data, bob, realm));
        assertFalse(CrownCompactsRoad.canOrganize(world, bob, realm));
        assertTrue(CrownCompactsRoad.canOrganize(world, alice, realm));
        assertFalse(CrownCompactsRoad.mayParticipate(world, data, carol, realm));
        assertEquals(APPLIED, world.compacts().resolve(realm.id(), realm.revision(), CrownCompacts.Outcome.DEFENCE));
        assertFalse(CrownCompactsRoad.mayParticipate(world, data, bob, world.compacts().kingdom(realm.id()).orElseThrow()));
    }

    @Test
    void beginningTheRecapKeepsPersonalChaptersAndSharedEventsUnchanged() {
        var charter = crowned();
        var realm = world.compacts().kingdom(charter.id()).orElseThrow();
        var data = new PlayerQuestData();
        data.setStoryCompleted("living_kingdoms", true);
        assertFalse(CrownCompactsProgress.pendingRecap(data, realm));
        assertTrue(CrownCompactsProgress.beginRecap(data, realm));
        assertTrue(CrownCompactsProgress.pendingRecap(data, realm));
        assertNull(CrownCompactsProgress.kingdom(data));
        assertEquals(0, data.getStoryChapterProgress(CrownCompactsProgress.ARC.id()));
        assertFalse(CrownCompactsProgress.ready(data, world.compacts(), 2));
        assertEquals(realm, world.compacts().kingdom(realm.id()).orElseThrow());
    }

    @Test
    void withdrawalClearsOnlyTheUnfoundedPersonalMeeting() {
        var data = new PlayerQuestData();
        var arc = CrownCompactsProgress.ARC.id();
        data.setTradeRouteString("compacts.story.seat", seat.toString());
        data.setTradeRouteFlag("compacts.story.met", true);
        data.setStoryChapterProgress(arc, 1);
        assertFalse(CrownCompactsProgress.clearMeeting(data, rival));
        assertTrue(CrownCompactsProgress.clearMeeting(data, seat));
        assertEquals(0, data.getStoryChapterProgress(arc));
        data.setTradeRouteFlag("compacts.story.met", true);
        data.setStoryChapterProgress(arc, 2);
        data.setTradeRouteString("compacts.story.kingdom", UUID.randomUUID().toString());
        assertFalse(CrownCompactsProgress.clearMeeting(data, seat));
        assertEquals(2, data.getStoryChapterProgress(arc));
    }

    private CrownCompacts.Charter crowned() {
        var charter = signed(seat, alice);
        assertEquals(APPLIED, world.compacts().found(charter.id(), 0, alice));
        assertEquals(APPLIED, world.compacts().resolve(charter.id(), 0, CrownCompacts.Outcome.RELIEF));
        assertEquals(APPLIED, world.compacts().crown(charter.id(), 1));
        return charter;
    }

    private CrownCompacts.Charter signed(UUID home, UUID actor) {
        var charter = world.compacts().propose(actor, home, partner, "Two Rivers", CrownCompacts.Emblem.RIVER).orElseThrow();
        assertEquals(APPLIED, world.compacts().approve(charter.id(), charter.revision(), home, actor));
        assertEquals(APPLIED, world.compacts().approve(charter.id(), charter.revision(), partner, bob));
        return charter;
    }

    private UUID village(UUID owner, int coordinate) {
        return world.registerCustom(UUID.randomUUID(), owner, VillageKey.overworld(coordinate, 100),
                new BlockPos(coordinate, 64, 100), "Village " + coordinate).orElseThrow().id();
    }

    private void know(PlayerQuestData data, UUID id) {
        assertTrue(VillageContactService.establish(data, world.village(id).orElseThrow(), VillageBondType.GRANARY).accepted());
    }

    private static LivingKingdomsState reload(LivingKingdomsState state) {
        return LivingKingdomsState.fromNbt(LivingKingdomsState.toNbt(state));
    }
}
