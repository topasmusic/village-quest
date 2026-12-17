package de.quest.kingdom;

import de.quest.caravan.KingdomRouteConnections;
import de.quest.village.LivingVillageNetworkState;
import de.quest.village.VillageNeed;
import de.quest.village.VillageSupplyProof;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Shared council projects. The QuestState snapshot commits freight and its project proof together. */
public final class KingdomProjects {
    private static final int SCHEMA = 2;
    private static final int MAX_BOARDS = 16_384;
    private static final int RECENT_HISTORY = 48;
    private static final int MAX_STUDIES = 32;
    private final Map<UUID, Board> boards = new HashMap<>();
    private final HashSet<UUID> consumedContracts = new HashSet<>();
    private final HashSet<UUID> consumedMediations = new HashSet<>();
    private Tag preserved;

    enum Kind { ROAD, KNOWLEDGE, PEACE, SUPPLY }
    enum Phase { WAITING, ACTIVE, MISSING_MEMBER, RENEW_APPROVALS, OBSOLETE }
    enum Topic { COUNCIL, GRANARY, FORGE, PASTURE, APIARY, ARCHIVE }
    enum Agenda {
        TRADE(Kind.ROAD), SUPPLY(Kind.SUPPLY), PEACE(Kind.PEACE);

        private final Kind priority;
        Agenda(Kind priority) { this.priority = priority; }
        boolean prioritizes(Kind kind) { return priority == kind; }
    }

    record Pair(UUID first, UUID second) {
        Pair {
            if (first.compareTo(second) >= 0) throw new IllegalArgumentException("Project villages must be distinct and ordered");
        }
        static Pair of(UUID a, UUID b) { return a.compareTo(b) < 0 ? new Pair(a, b) : new Pair(b, a); }
        boolean includes(UUID village) { return first.equals(village) || second.equals(village); }
        List<UUID> villages() { return List.of(first, second); }
    }

    record Terms(long first, long second) {}
    record Project(UUID id, Kind kind, Pair pair, Terms terms, Map<UUID, UUID> approvals, List<Study> studies,
                   UUID incident, SupplyGoal supply) {
        Project {
            approvals = Map.copyOf(approvals);
            studies = List.copyOf(studies);
        }
    }
    sealed interface Proof permits FreightProof, KnowledgeProof, PeaceProof, SupplyProof {}
    record FreightProof(UUID contract, UUID route, UUID carrier, UUID home, UUID destination) implements Proof {}
    record Study(UUID reader, UUID village, UUID source, Topic topic, boolean archive) {}
    record KnowledgeProof(Study study, UUID destination, UUID representative) implements Proof {}
    record PeaceProof(UUID incident, UUID mediator) implements Proof {
        PeaceProof(UUID incident) { this(incident, null); }
    }
    record SupplyGoal(UUID target, UUID owner, int index, VillageNeed need, int cycle, int support) {
        SupplyGoal {
            if (target == null || owner == null || index < 0 || index >= 1024 || need == null
                    || cycle < 0 || support < 0 || support >= KingdomProjectSupply.SHORTAGE_THRESHOLD) throw new IllegalArgumentException("Invalid shortage");
        }
    }
    record SupplyProof(VillageSupplyProof delivery) implements Proof {}
    record Completion(UUID id, Kind kind, Pair pair, Proof proof, Set<UUID> signers) {
        Completion {
            signers = Set.copyOf(signers);
        }

        Completion(UUID id, Kind kind, Pair pair, Proof proof) {
            this(id, kind, pair, proof, Set.of());
        }

        Set<UUID> participants() {
            var participants = new HashSet<>(signers);
            switch (proof) {
                case FreightProof freight -> participants.add(freight.carrier());
                case KnowledgeProof knowledge -> participants.add(knowledge.study().reader());
                case SupplyProof supply -> participants.add(supply.delivery().carrier());
                case PeaceProof peace -> {
                    if (peace.mediator() != null) participants.add(peace.mediator());
                }
            }
            return Set.copyOf(participants);
        }
    }
    record Exchange(Study study, UUID destination, boolean shared) {}
    record AgendaMotion(UUID id, Agenda choice, UUID seat, UUID proposer, long term) {}

    void awardCompletion(net.minecraft.server.MinecraftServer server, UUID realm, UUID project) {
        if (project == null) return;
        var board = boards.get(realm);
        if (readOnly() || board == null) return;
        var completed = board.completions.stream().filter(entry -> entry.id().equals(project)).findFirst().orElse(null);
        if (completed == null) return;
        var reward = switch (completed.kind()) {
            case ROAD -> de.quest.reward.StoryReward.CONCORD_WAYSTONE;
            case SUPPLY -> de.quest.reward.StoryReward.ROYAL_SUPPLY_CHEST;
            case KNOWLEDGE -> de.quest.reward.StoryReward.KINGDOM_CHRONICLE;
            case PEACE -> de.quest.reward.StoryReward.PEACE_BANNER;
        };
        for (UUID participant : completed.participants()) {
            // An earlier event may have earned a historical claim that has not been captured yet.
            boolean earlier = boards.values().stream().flatMap(other -> other.completions.stream())
                    .anyMatch(entry -> !entry.id().equals(project) && entry.kind() == completed.kind()
                            && entry.participants().contains(participant));
            if (!earlier) de.quest.reward.StoryRewardService.awardProjectCompletion(server, participant, reward, realm);
        }
    }

    private record Achievement(Pair pair, Kind kind) {}
    private record SupplyCycle(UUID target, UUID owner, int index, VillageNeed need, int cycle) {}
    private record ProjectReward(UUID actor, Kind kind) {}
    private Map<ProjectReward, UUID> rewardIndex;
    private Map<UUID, UUID> peaceIndex;

    UUID rewardRealm(LivingKingdomsState state, UUID actor, Kind kind) {
        if (readOnly() || state.readOnly()) return null;
        if (rewardIndex == null) {
            rewardIndex = new HashMap<>();
            peaceIndex = new HashMap<>();
            boards.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                for (var completion : entry.getValue().completions) {
                    for (var participant : completion.participants())
                        rewardIndex.putIfAbsent(new ProjectReward(participant, completion.kind()), entry.getKey());
                    if (completion.proof() instanceof PeaceProof peace) peaceIndex.put(peace.incident(), entry.getKey());
                }
            });
        }
        var realm = rewardIndex.get(new ProjectReward(actor, kind));
        if (realm != null || kind != Kind.PEACE) return realm;
        UUID incident = state.crises().mediationReward(actor);
        return incident == null ? null : peaceIndex.get(incident);
    }

    private static final class Board {
        long revision;
        Project project;
        Agenda agenda = Agenda.TRADE;
        AgendaMotion agendaMotion;
        long agendaRevision;
        final List<Completion> completions = new ArrayList<>();
        final Map<Achievement, Integer> latest = new HashMap<>();
        final HashSet<SupplyCycle> supplied = new HashSet<>();
        final Map<UUID, List<KnowledgeProof>> notes = new HashMap<>();

        void record(Completion completion) {
            latest.put(new Achievement(completion.pair, completion.kind), completions.size());
            completions.add(completion);
            if (completion.proof instanceof SupplyProof supply) {
                var proof = supply.delivery;
                supplied.add(new SupplyCycle(proof.target(), proof.owner(), proof.index(), proof.need(), proof.cycle()));
            } else if (completion.proof instanceof KnowledgeProof knowledge) {
                var entries = notes.computeIfAbsent(knowledge.study.reader, ignored -> new ArrayList<>(2));
                if (entries.size() == 2) entries.removeFirst();
                entries.add(knowledge);
            }
        }
    }

    boolean readOnly() { return preserved != null; }
    long revision(UUID realm) { var board = boards.get(realm); return board == null ? 0 : board.revision; }
    Project active(UUID realm) { var board = boards.get(realm); return board == null ? null : board.project; }
    List<Completion> history(UUID realm) {
        var board = boards.get(realm);
        if (board == null) return List.of();
        int size = board.completions.size();
        return List.copyOf(board.completions.subList(Math.max(0, size - RECENT_HISTORY), size));
    }

    int completionCount(UUID realm) {
        var board = boards.get(realm);
        return board == null ? 0 : board.completions.size();
    }

    List<KnowledgeProof> knowledgeNotes(UUID realm, UUID reader) {
        var board = boards.get(realm);
        return board == null ? List.of() : List.copyOf(board.notes.getOrDefault(reader, List.of()).reversed());
    }

    Completion latestCurrentCompletion(LivingKingdomsState state, CrownCompacts.Realm realm, UUID village) {
        var board = boards.get(realm.id());
        if (board == null || !realm.members().contains(village)) return null;
        int newest = -1;
        for (UUID other : realm.members()) {
            if (other.equals(village)) continue;
            var pair = Pair.of(village, other);
            for (Kind kind : Kind.values()) {
                int position = board.latest.getOrDefault(new Achievement(pair, kind), -1);
                if (position <= newest || kind == Kind.PEACE
                        && state.relations().loyaltyCase(pair.first, pair.second, false).isPresent()) continue;
                newest = position;
            }
        }
        return newest < 0 ? null : board.completions.get(newest);
    }

    Agenda agenda(UUID realm) {
        var board = boards.get(realm);
        return board == null ? Agenda.TRADE : board.agenda;
    }

    long agendaRevision(UUID realm) {
        var board = boards.get(realm);
        return board == null ? 0 : board.agendaRevision;
    }

    AgendaMotion agendaMotion(LivingKingdomsState state, CrownCompacts.Realm realm) {
        var board = boards.get(realm.id());
        if (board == null || board.agendaMotion == null || board.project != null) return null;
        var motion = board.agendaMotion;
        return realm.seat().equals(motion.seat) && state.compacts().admissionTerm(realm.id(), motion.seat) == motion.term
                && state.canManageVillage(motion.proposer, motion.seat) ? motion : null;
    }

    boolean canProposeAgenda(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID council) {
        return canChangeAgenda(state, realm) && realm.seat().equals(council)
                && state.canManageVillage(actor, council) && agendaMotion(state, realm) == null;
    }

    boolean proposeAgenda(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID council, Agenda choice, long expected) {
        if (revision(realm.id()) != expected || choice == agenda(realm.id()) || !canProposeAgenda(state, realm, actor, council))
            return false;
        var board = boards.computeIfAbsent(realm.id(), ignored -> new Board());
        board.agendaMotion = new AgendaMotion(UUID.randomUUID(), choice, council, actor,
                state.compacts().admissionTerm(realm.id(), council));
        board.revision++;
        return true;
    }

    boolean canConfirmAgenda(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID council, UUID other) {
        return canChangeAgenda(state, realm) && agendaMotion(state, realm) != null && !realm.seat().equals(other)
                && realm.members().contains(other) && (council.equals(other) || council.equals(realm.seat()))
                && state.canManageVillage(actor, council) && state.canManageVillage(actor, other);
    }

    boolean confirmAgenda(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID council, UUID other,
                          UUID motionId, long expected) {
        var motion = agendaMotion(state, realm);
        if (revision(realm.id()) != expected || motion == null || !motion.id.equals(motionId)
                || !canConfirmAgenda(state, realm, actor, council, other)) return false;
        adoptAgenda(boards.get(realm.id()), motion);
        return true;
    }

    private static void adoptAgenda(Board board, AgendaMotion motion) {
        board.agenda = motion.choice;
        board.agendaMotion = null;
        board.agendaRevision = ++board.revision;
    }

    boolean canRequestNpcConsent(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor,
                                 UUID council, UUID partner, UUID proposal, long expected) {
        if (revision(realm.id()) != expected || !writable(state, realm) || !realm.members().contains(realm.seat())
                || council.equals(partner) || !realm.members().contains(partner)
                || !state.canManageVillage(actor, council) || !CrownCompacts.npcGoverned(state, partner)) return false;
        var project = active(realm.id());
        if (project != null) {
            return project.id.equals(proposal) && project.pair.equals(Pair.of(council, partner))
                    && phase(state, realm, project) == Phase.WAITING
                    && approved(state, realm, project, council);
        }
        var agenda = agendaMotion(state, realm);
        return agenda != null && agenda.id.equals(proposal) && realm.seat().equals(council) && !council.equals(partner);
    }

    /** The native adapter must first verify the two loaded canonical bodies at this council. */
    boolean confirmNpcConsent(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID council,
                              UUID operation, long expected, long now) {
        var meeting = state.compacts().consentMeeting(actor, council, operation, now).orElse(null);
        if (meeting == null || !canRequestNpcConsent(state, realm, actor, council, meeting.partner(), meeting.consent(), expected))
            return false;
        var board = boards.get(realm.id());
        var project = board.project;
        if (project == null) adoptAgenda(board, board.agendaMotion);
        else {
            board.project = new Project(project.id, project.kind, project.pair, project.terms,
                    Map.of(council, project.approvals.get(council), meeting.partner(), meeting.visitor()),
                    project.studies, project.incident, project.supply);
            board.revision++;
        }
        state.compacts().endConsent(meeting);
        return true;
    }

    boolean withdrawAgenda(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID council, UUID motionId, long expected) {
        var motion = agendaMotion(state, realm);
        if (revision(realm.id()) != expected || motion == null || !motion.id.equals(motionId)
                || !canChangeAgenda(state, realm) || !realm.seat().equals(council) || !state.canManageVillage(actor, council))
            return false;
        var board = boards.get(realm.id());
        board.agendaMotion = null;
        board.revision++;
        return true;
    }

    private boolean canChangeAgenda(LivingKingdomsState state, CrownCompacts.Realm realm) {
        return writable(state, realm) && realm.members().size() >= 2 && realm.members().contains(realm.seat())
                && active(realm.id()) == null && (boards.containsKey(realm.id()) || boards.size() < MAX_BOARDS);
    }

    boolean completed(UUID realm, Pair pair, Kind kind) {
        var board = boards.get(realm);
        return board != null && board.latest.containsKey(new Achievement(pair, kind));
    }

    public boolean recognisesRoad(LivingKingdomsState state, KingdomRouteConnections.Connection route) {
        if (readOnly() || state.compacts().readOnly() || route.home().equals(route.destination())) return false;
        var realm = state.compacts().kingdomFor(route.home()).orElse(null);
        if (realm == null || !realm.crowned() || !realm.members().contains(route.destination())) return false;
        var board = boards.get(realm.id());
        if (board == null) return false;
        var position = board.latest.get(new Achievement(Pair.of(route.home(), route.destination()), Kind.ROAD));
        if (position == null || !(board.completions.get(position).proof instanceof FreightProof proof)) return false;
        return proof.route.equals(route.id()) && proof.carrier.equals(route.owner())
                && proof.home.equals(route.home()) && proof.destination.equals(route.destination());
    }

    boolean canPropose(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID council, Pair pair, Kind kind) {
        return kind != Kind.SUPPLY && canStart(state, realm, actor, council, pair)
                && (kind == Kind.PEACE ? openMediation(state, actor, council, pair) != null : !completed(realm.id(), pair, kind));
    }

    private boolean canStart(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID council, Pair pair) {
        var board = boards.get(realm.id());
        return writable(state, realm) && pair.includes(council) && state.canManageVillage(actor, council)
                && currentTerms(state, realm, pair) != null
                && (board == null ? boards.size() < MAX_BOARDS : board.project == null);
    }

    boolean canProposeSupply(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID council, SupplyGoal goal) {
        if (goal == null || council.equals(goal.target)) return false;
        var pair = Pair.of(council, goal.target);
        var board = boards.get(realm.id());
        var cycle = new SupplyCycle(goal.target, goal.owner, goal.index, goal.need, goal.cycle);
        return canStart(state, realm, actor, council, pair) && (board == null || !board.supplied.contains(cycle));
    }

    boolean proposeSupply(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID council, SupplyGoal goal, long expected) {
        if (revision(realm.id()) != expected || !canProposeSupply(state, realm, actor, council, goal)) return false;
        var pair = Pair.of(council, goal.target);
        var board = boards.computeIfAbsent(realm.id(), ignored -> new Board());
        board.project = new Project(UUID.randomUUID(), Kind.SUPPLY, pair, currentTerms(state, realm, pair),
                Map.of(council, actor), List.of(), null, goal);
        board.agendaMotion = null;
        board.revision++;
        return true;
    }

    private UUID openMediation(LivingKingdomsState state, UUID actor, UUID council, Pair pair) {
        return state.crises().current(actor).filter(mediation -> mediation.host().equals(council)
                && !consumedMediations.contains(mediation.id())
                && pair.includes(mediation.other()) && mediation.kind() == KingdomCrisis.Kind.LOYALTY
                && (mediation.phase() == KingdomCrisis.Phase.WITHDRAWN || mediation.phase() == KingdomCrisis.Phase.RECONCILING
                    || mediation.phase() == KingdomCrisis.Phase.READY))
                .flatMap(mediation -> state.relations().loyaltyCase(pair.first, pair.second, false).filter(mediation.id()::equals))
                .orElse(null);
    }

    boolean propose(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID council, Pair pair, Kind kind, long expected) {
        if (revision(realm.id()) != expected || !canPropose(state, realm, actor, council, pair, kind)) return false;
        var board = boards.computeIfAbsent(realm.id(), ignored -> new Board());
        board.project = new Project(UUID.randomUUID(), kind, pair, currentTerms(state, realm, pair),
                Map.of(council, actor), List.of(), kind == Kind.PEACE ? openMediation(state, actor, council, pair) : null, null);
        board.agendaMotion = null;
        board.revision++;
        return true;
    }

    Phase phase(LivingKingdomsState state, CrownCompacts.Realm realm, Project project) {
        var current = currentTerms(state, realm, project.pair);
        if (current == null) return Phase.MISSING_MEMBER;
        if (project.kind == Kind.PEACE
                && state.relations().loyaltyCase(project.pair.first, project.pair.second, false).filter(project.incident::equals).isEmpty()
                && !(project.approvals.size() == 2 && project.terms.equals(current) && peaceProven(state, project)))
            return Phase.OBSOLETE;
        if (!current.equals(project.terms)) return Phase.RENEW_APPROVALS;
        // A ratified council decision binds the villages for these admission terms.
        // A new delegate inherits the work, but an unfinished draft still requires current signers.
        return project.approvals.size() == 2 ? Phase.ACTIVE : Phase.WAITING;
    }

    boolean approved(LivingKingdomsState state, CrownCompacts.Realm realm, Project project, UUID village) {
        return project.pair.includes(village) && project.terms.equals(currentTerms(state, realm, project.pair))
                && (project.approvals.size() == 2 || state.canManageVillage(project.approvals.get(village), village));
    }

    boolean canConfirm(LivingKingdomsState state, CrownCompacts.Realm realm, Project project, UUID actor, UUID council, UUID village) {
        var phase = phase(state, realm, project);
        return writable(state, realm) && (phase == Phase.WAITING || phase == Phase.RENEW_APPROVALS)
                && canManageProject(state, realm, project, actor, council)
                && project.pair.includes(village) && state.canManageVillage(actor, village)
                && !approved(state, realm, project, village);
    }

    boolean confirm(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID council, UUID village,
                    UUID projectId, long expected) {
        var board = boards.get(realm.id());
        if (!matches(board, projectId, expected) || !canConfirm(state, realm, board.project, actor, council, village)) return false;
        var project = board.project;
        var terms = currentTerms(state, realm, project.pair);
        var approvals = new HashMap<UUID, UUID>();
        if (terms.equals(project.terms)) project.approvals.forEach((member, signer) -> {
            if (state.canManageVillage(signer, member)) approvals.put(member, signer);
        });
        approvals.put(village, actor);
        var studies = terms.equals(project.terms) ? project.studies : List.<Study>of();
        board.project = new Project(project.id, project.kind, project.pair, terms, approvals, studies, project.incident, project.supply);
        board.revision++;
        return true;
    }

    boolean canCancel(LivingKingdomsState state, CrownCompacts.Realm realm, Project project, UUID actor, UUID council) {
        return writable(state, realm) && canManageProject(state, realm, project, actor, council);
    }

    boolean cancel(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID council, UUID projectId, long expected) {
        var board = boards.get(realm.id());
        if (!matches(board, projectId, expected) || !canCancel(state, realm, board.project, actor, council)) return false;
        board.project = null;
        board.revision++;
        return true;
    }

    private boolean writable(LivingKingdomsState state, CrownCompacts.Realm realm) {
        return !readOnly() && !state.compacts().readOnly() && realm.crowned() && !realm.members().isEmpty()
                && revision(realm.id()) < Long.MAX_VALUE && state.compacts().kingdom(realm.id()).filter(realm::equals).isPresent();
    }

    private static boolean matches(Board board, UUID projectId, long expected) {
        return board != null && board.revision == expected && board.project != null && board.project.id.equals(projectId);
    }

    private static boolean canManageProject(LivingKingdomsState state, CrownCompacts.Realm realm, Project project,
                                            UUID actor, UUID council) {
        return realm.members().contains(council) && (project.pair.includes(council) || realm.seat().equals(council))
                && state.canManageVillage(actor, council);
    }

    private static Terms currentTerms(LivingKingdomsState state, CrownCompacts.Realm realm, Pair pair) {
        long first = state.compacts().admissionTerm(realm.id(), pair.first);
        long second = state.compacts().admissionTerm(realm.id(), pair.second);
        return first < 0 || second < 0 ? null : new Terms(first, second);
    }

    boolean deliveredRoad(LivingKingdomsState state, KingdomRouteConnections.Connection route, UUID contract) {
        if (readOnly() || contract == null || !route.active() || consumedContracts.contains(contract)) return false;
        var realm = state.compacts().kingdomFor(route.home()).orElse(null);
        if (realm == null || !writable(state, realm)) return false;
        var board = boards.get(realm.id());
        if (board == null || board.project == null) return false;
        var project = board.project;
        if (project.kind != Kind.ROAD || !route.joins(project.pair.first, project.pair.second)
                || phase(state, realm, project) != Phase.ACTIVE) return false;
        var proof = new FreightProof(contract, route.id(), route.owner(), route.home(), route.destination());
        finish(board, project, proof);
        consumedContracts.add(contract);
        return true;
    }

    Study study(Project project, UUID actor) {
        return project.studies.stream().filter(note -> note.reader.equals(actor)).findFirst().orElse(null);
    }

    Exchange exchange(LivingKingdomsState state, UUID actor, UUID village, UUID source, Topic topic, boolean archive) {
        var realm = state.compacts().kingdomFor(village).orElse(null);
        if (realm == null || !writable(state, realm)) return null;
        var board = boards.get(realm.id());
        if (board == null || board.project == null) return null;
        var project = board.project;
        if (project.kind != Kind.KNOWLEDGE || !project.pair.includes(village)
                || phase(state, realm, project) != Phase.ACTIVE) return null;
        var previous = study(project, actor);
        if (previous != null) {
            if (archive || previous.village.equals(village)) return null;
            finish(board, project, new KnowledgeProof(previous, village, source));
            return new Exchange(previous, village, true);
        }
        if (project.studies.size() >= MAX_STUDIES) return null;
        var note = new Study(actor, village, source, topic, archive);
        var studies = new ArrayList<>(project.studies);
        studies.add(note);
        board.project = new Project(project.id, project.kind, project.pair, project.terms, project.approvals, studies, null, null);
        board.revision++;
        UUID destination = project.pair.first.equals(village) ? project.pair.second : project.pair.first;
        return new Exchange(note, destination, false);
    }

    private void finish(Board board, Project project, Proof proof) {
        board.record(new Completion(project.id, project.kind, project.pair, proof, Set.copyOf(project.approvals.values())));
        rewardIndex = null;
        board.project = null;
        board.revision++;
    }

    private static boolean peaceProven(LivingKingdomsState state, Project project) {
        return state.relations().loyaltyCase(project.pair.first, project.pair.second, true).filter(project.incident::equals).isPresent();
    }

    boolean reconcilePeace(LivingKingdomsState state, UUID realmId) {
        var board = boards.get(realmId);
        if (board == null || board.project == null || board.project.kind != Kind.PEACE) return false;
        var realm = state.compacts().kingdom(realmId).orElse(null);
        var project = board.project;
        if (realm == null || !writable(state, realm) || phase(state, realm, project) != Phase.ACTIVE
                || !peaceProven(state, project) || !consumedMediations.add(project.incident)) return false;
        finish(board, project, new PeaceProof(project.incident, state.crises().mediator(project.incident)));
        return true;
    }

    boolean reconcilePeaceOnLoad(LivingKingdomsState state) {
        boolean changed = false;
        for (UUID realm : boards.keySet()) changed |= reconcilePeace(state, realm);
        return changed;
    }

    boolean completeSupply(LivingKingdomsState state, VillageSupplyProof delivery) {
        var realm = state.compacts().kingdomFor(delivery.target()).orElse(null);
        if (realm == null || !writable(state, realm)) return false;
        var board = boards.get(realm.id());
        if (board == null || board.project == null || board.project.kind != Kind.SUPPLY) return false;
        var project = board.project;
        var goal = project.supply;
        if (!project.id.equals(delivery.project()) || !goal.target.equals(delivery.target())
                || !project.pair.equals(Pair.of(delivery.origin(), delivery.target()))
                || !goal.owner.equals(delivery.owner()) || goal.index != delivery.index() || goal.need != delivery.need()
                || goal.cycle != delivery.cycle() || phase(state, realm, project) != Phase.ACTIVE
                || !consumedContracts.add(delivery.contract())) return false;
        finish(board, project, new SupplyProof(delivery));
        return true;
    }

    boolean reconcileSupplyOnLoad(LivingKingdomsState state, LivingVillageNetworkState network) {
        if (readOnly() || state.compacts().readOnly() || network.readOnly()) return false;
        boolean changed = false;
        for (var board : boards.values()) {
            for (var previous : board.completions) {
                if (previous.proof instanceof SupplyProof supply && network.projectSupport(previous.id) == null)
                    network.recoverProjectSupport(supply.delivery);
            }
            if (board.project != null && board.project.kind == Kind.SUPPLY) {
                var delivered = network.projectSupport(board.project.id);
                if (delivered != null) changed |= completeSupply(state, delivered);
            }
        }
        return changed;
    }

    public static KingdomProjects fromNbt(Tag raw) {
        var result = new KingdomProjects();
        if (raw == null) return result;
        try {
            if (!(raw instanceof CompoundTag root) || !(root.get("schema") instanceof IntTag))
                throw new IllegalArgumentException("Unknown project state");
            int schema = root.getIntOr("schema", -1);
            if (schema != 1 && schema != SCHEMA) throw new IllegalArgumentException("Unknown project state");
            var ids = new HashSet<UUID>();
            for (var row : records(root, "boards", MAX_BOARDS)) {
                var board = new Board();
                board.revision = nonNegative(row, "revision");
                if (row.contains("agenda")) {
                    board.agenda = Agenda.valueOf(row.getStringOr("agenda", ""));
                    board.agendaRevision = nonNegative(row, "agendaRevision");
                    if (board.agendaRevision > board.revision) throw new IllegalArgumentException("Invalid agenda revision");
                }
                if (row.contains("agendaMotion")) {
                    var motion = row.getCompoundOrEmpty("agendaMotion");
                    board.agendaMotion = new AgendaMotion(id(motion, "id"), Agenda.valueOf(motion.getStringOr("choice", "")),
                            id(motion, "seat"), id(motion, "proposer"), nonNegative(motion, "term"));
                    if (board.agendaMotion.choice == board.agenda || row.contains("project"))
                        throw new IllegalArgumentException("Invalid agenda proposal");
                }
                if (row.contains("project")) {
                    var project = row.getCompoundOrEmpty("project");
                    var pair = pair(project);
                    var approvals = new HashMap<UUID, UUID>();
                    for (var entry : records(project, "approvals", 2)) {
                        UUID village = id(entry, "village");
                        if (!pair.includes(village) || approvals.putIfAbsent(village, id(entry, "actor")) != null)
                            throw new IllegalArgumentException("Invalid project approval");
                    }
                    var kind = kind(project);
                    var studies = new ArrayList<Study>();
                    if (kind == Kind.KNOWLEDGE && project.contains("studies")) {
                        var readers = new HashSet<UUID>();
                        for (var note : records(project, "studies", MAX_STUDIES)) {
                            var study = readStudy(note);
                            if (!pair.includes(study.village) || !readers.add(study.reader))
                                throw new IllegalArgumentException("Invalid knowledge observation");
                            studies.add(study);
                        }
                    }
                    var active = new Project(id(project, "id"), kind, pair,
                            new Terms(nonNegative(project, "firstTerm"), nonNegative(project, "secondTerm")), approvals, studies,
                            kind == Kind.PEACE ? id(project, "incident") : null,
                            kind == Kind.SUPPLY ? readSupply(project.getCompoundOrEmpty("supply")) : null);
                    if (!ids.add(active.id) || approvals.isEmpty()) throw new IllegalArgumentException("Invalid active project");
                    if (active.supply != null && !pair.includes(active.supply.target)) throw new IllegalArgumentException("Unbound shortage");
                    board.project = active;
                }
                for (var entry : schema == 1 ? records(row, "history", RECENT_HISTORY)
                        : records(row, "completions", Integer.MAX_VALUE)) {
                    var pair = pair(entry);
                    var kind = kind(entry);
                    Proof proof = switch (kind) {
                        case ROAD -> {
                            var freight = new FreightProof(id(entry, "contract"), id(entry, "route"), id(entry, "carrier"),
                                    id(entry, "home"), id(entry, "destination"));
                            if (!pair.equals(Pair.of(freight.home, freight.destination)) || !result.consumedContracts.add(freight.contract))
                                throw new IllegalArgumentException("Invalid freight proof");
                            yield freight;
                        }
                        case KNOWLEDGE -> {
                            var study = readStudy(entry.getCompoundOrEmpty("study"));
                            UUID destination = id(entry, "destination");
                            if (!pair.equals(Pair.of(study.village, destination)))
                                throw new IllegalArgumentException("Invalid exchange proof");
                            yield new KnowledgeProof(study, destination, id(entry, "representative"));
                        }
                        case PEACE -> {
                            UUID incident = id(entry, "incident");
                            if (!result.consumedMediations.add(incident)) throw new IllegalArgumentException("Duplicate mediation");
                            yield new PeaceProof(incident, entry.contains("rewardMediator") ? id(entry, "rewardMediator") : null);
                        }
                        case SUPPLY -> {
                            var delivery = VillageSupplyProof.fromNbt(entry.getCompoundOrEmpty("delivery"));
                            if (!pair.equals(Pair.of(delivery.origin(), delivery.target()))
                                    || !delivery.project().equals(id(entry, "id")) || !result.consumedContracts.add(delivery.contract()))
                                throw new IllegalArgumentException("Invalid supply proof");
                            yield new SupplyProof(delivery);
                        }
                    };
                    var signers = new HashSet<UUID>();
                    if (entry.contains("rewardSigners")) {
                        for (var signer : records(entry, "rewardSigners", 2))
                            if (!signers.add(id(signer, "actor"))) throw new IllegalArgumentException("Duplicate project signer");
                    }
                    var completed = new Completion(id(entry, "id"), kind, pair, proof, signers);
                    if (!ids.add(completed.id)) throw new IllegalArgumentException("Duplicate project proof");
                    board.record(completed);
                }
                if (result.boards.putIfAbsent(id(row, "realm"), board) != null) throw new IllegalArgumentException("Duplicate project board");
            }
        } catch (IllegalArgumentException invalid) {
            result.boards.clear();
            result.consumedContracts.clear();
            result.consumedMediations.clear();
            result.preserved = raw.copy();
        }
        return result;
    }

    public Tag toNbt() {
        if (preserved != null) return preserved.copy();
        var root = new CompoundTag();
        root.putInt("schema", SCHEMA);
        var rows = new ListTag();
        boards.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            var board = entry.getValue();
            var row = new CompoundTag();
            row.putString("realm", entry.getKey().toString());
            row.putLong("revision", board.revision);
            row.putString("agenda", board.agenda.name());
            row.putLong("agendaRevision", board.agendaRevision);
            if (board.agendaMotion != null) {
                var motion = new CompoundTag();
                motion.putString("id", board.agendaMotion.id.toString());
                motion.putString("choice", board.agendaMotion.choice.name());
                motion.putString("seat", board.agendaMotion.seat.toString());
                motion.putString("proposer", board.agendaMotion.proposer.toString());
                motion.putLong("term", board.agendaMotion.term);
                row.put("agendaMotion", motion);
            }
            if (board.project != null) {
                var project = board.project;
                var tag = header(project.id, project.kind, project.pair);
                tag.putLong("firstTerm", project.terms.first);
                tag.putLong("secondTerm", project.terms.second);
                var approvals = new ListTag();
                project.approvals.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(approval -> {
                    var member = new CompoundTag();
                    member.putString("village", approval.getKey().toString());
                    member.putString("actor", approval.getValue().toString());
                    approvals.add(member);
                });
                tag.put("approvals", approvals);
                if (project.incident != null) tag.putString("incident", project.incident.toString());
                if (project.supply != null) tag.put("supply", writeSupply(project.supply));
                if (!project.studies.isEmpty()) {
                    var studies = new ListTag();
                    project.studies.forEach(study -> studies.add(writeStudy(study)));
                    tag.put("studies", studies);
                }
                row.put("project", tag);
            }
            var completions = new ListTag();
            for (var completion : board.completions) {
                var tag = header(completion.id, completion.kind, completion.pair);
                if (!completion.signers().isEmpty()) {
                    var signers = new ListTag();
                    for (var actor : completion.signers().stream().sorted().toList()) {
                        var signer = new CompoundTag();
                        signer.putString("actor", actor.toString());
                        signers.add(signer);
                    }
                    tag.put("rewardSigners", signers);
                }
                switch (completion.proof) {
                    case FreightProof freight -> {
                        tag.putString("contract", freight.contract.toString());
                        tag.putString("route", freight.route.toString());
                        tag.putString("carrier", freight.carrier.toString());
                        tag.putString("home", freight.home.toString());
                        tag.putString("destination", freight.destination.toString());
                    }
                    case KnowledgeProof knowledge -> {
                        tag.put("study", writeStudy(knowledge.study));
                        tag.putString("destination", knowledge.destination.toString());
                        tag.putString("representative", knowledge.representative.toString());
                    }
                    case PeaceProof peace -> {
                        tag.putString("incident", peace.incident.toString());
                        if (peace.mediator() != null) tag.putString("rewardMediator", peace.mediator().toString());
                    }
                    case SupplyProof supply -> tag.put("delivery", supply.delivery.toNbt());
                }
                completions.add(tag);
            }
            row.put("completions", completions);
            rows.add(row);
        });
        root.put("boards", rows);
        return root;
    }

    private static CompoundTag header(UUID id, Kind kind, Pair pair) {
        var tag = new CompoundTag();
        tag.putString("id", id.toString());
        tag.putString("kind", kind.name());
        tag.putString("first", pair.first.toString());
        tag.putString("second", pair.second.toString());
        return tag;
    }

    private static Pair pair(CompoundTag tag) { return new Pair(id(tag, "first"), id(tag, "second")); }
    private static CompoundTag writeSupply(SupplyGoal goal) {
        var tag = new CompoundTag();
        tag.putString("target", goal.target.toString());
        tag.putString("owner", goal.owner.toString());
        tag.putInt("index", goal.index);
        tag.putString("need", goal.need.name());
        tag.putInt("cycle", goal.cycle);
        tag.putInt("support", goal.support);
        return tag;
    }

    private static SupplyGoal readSupply(CompoundTag tag) {
        return new SupplyGoal(id(tag, "target"), id(tag, "owner"), tag.getIntOr("index", -1),
                VillageNeed.valueOf(tag.getStringOr("need", "")), tag.getIntOr("cycle", -1), tag.getIntOr("support", -1));
    }
    private static CompoundTag writeStudy(Study study) {
        var tag = new CompoundTag();
        tag.putString("reader", study.reader.toString());
        tag.putString("village", study.village.toString());
        tag.putString("source", study.source.toString());
        tag.putString("topic", study.topic.name());
        tag.putBoolean("archive", study.archive);
        return tag;
    }

    private static Study readStudy(CompoundTag tag) {
        return new Study(id(tag, "reader"), id(tag, "village"), id(tag, "source"),
                Topic.valueOf(tag.getStringOr("topic", "")), tag.getBooleanOr("archive", false));
    }
    private static Kind kind(CompoundTag tag) { return Kind.valueOf(tag.getStringOr("kind", "")); }
    private static UUID id(CompoundTag tag, String field) { return UUID.fromString(tag.getStringOr(field, "")); }
    private static long nonNegative(CompoundTag tag, String field) {
        long value = tag.getLongOr(field, -1);
        if (value < 0) throw new IllegalArgumentException("Invalid project revision");
        return value;
    }

    private static List<CompoundTag> records(CompoundTag tag, String key, int limit) {
        if (!(tag.get(key) instanceof ListTag list) || list.size() > limit)
            throw new IllegalArgumentException("Invalid project record list");
        var rows = new ArrayList<CompoundTag>(list.size());
        for (Tag entry : list) {
            if (!(entry instanceof CompoundTag row)) throw new IllegalArgumentException("Invalid project record");
            rows.add(row);
        }
        return rows;
    }
}
