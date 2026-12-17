package de.quest.kingdom;

import de.quest.kingdom.LivingKingdomsState.Origin;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Shared Crown & Compacts history and exclusive membership. Mutations run on the server thread. */
public final class CrownCompacts {
    private static final int SCHEMA = 1;
    private static final int MAX_RECORDS = 16_384;
    static final int MAX_DEFENDERS = 16;
    private static final long VISIT_TICKS = 24_000;
    private final LivingKingdomsState world;
    private final Map<UUID, Charter> charters = new HashMap<>();
    private final Map<UUID, Realm> kingdoms = new HashMap<>();
    private final Map<UUID, UUID> membership = new HashMap<>();
    private final Map<UUID, UUID> crownSeats = new HashMap<>();
    private final Map<UUID, Meeting> meetings = new HashMap<>();
    private final Map<UUID, BlockPos> wayposts = new HashMap<>();
    private final Map<UUID, DefenceVictory> defenceVictories = new HashMap<>();
    private final Map<UUID, Motion> motions = new HashMap<>();
    private final Map<UUID, Map<UUID, Long>> admissionTerms = new HashMap<>();
    private final Map<UUID, List<CouncilEvent>> councilHistory = new HashMap<>();
    private Tag preserved;

    CrownCompacts(LivingKingdomsState world) {
        this.world = world;
    }

    public enum Emblem { OAK, RIVER, HILL, STAR, SHEAF, BRIDGE }
    public enum Outcome { DIPLOMACY, RELIEF, DEFENCE }
    public enum Milestone { CHARTER, CRISIS, CORONATION }
    public enum Rank { NONE, COUNT, SOVEREIGN }
    enum MotionKind { JOIN, MOVE_SEAT }
    enum CouncilChange { JOINED, LEFT, MOVED_SEAT }
    public enum Result { APPLIED, UNCHANGED, STALE, CONFLICT, UNAUTHORIZED, INVALID, READ_ONLY }

    public record Event(UUID id, Milestone kind) {}
    record DefenceVictory(UUID attempt, Set<UUID> fighters) {
        DefenceVictory { fighters = Set.copyOf(fighters); }
    }
    record Meeting(UUID id, UUID host, UUID partner, UUID visitor, long expires, boolean met, UUID consent, UUID initiator) {
        Meeting(UUID id, UUID host, UUID partner, UUID visitor, long expires, boolean met, UUID consent) {
            this(id,host,partner,visitor,expires,met,consent,null);
        }
    }
    public record Realm(UUID id, UUID seat, List<UUID> members, String name, Emblem emblem,
                        long revision, Outcome outcome, List<Event> chronicle) {
        public Realm {
            members = List.copyOf(members);
            chronicle = List.copyOf(chronicle);
        }
        public boolean crowned() { return chronicle.stream().anyMatch(event -> event.kind == Milestone.CORONATION); }
        public Optional<UUID> event(Milestone kind) {
            return chronicle.stream().filter(event -> event.kind == kind).map(Event::id).findFirst();
        }
    }

    record Approval(UUID authority, long villageRevision, boolean npc) {}
    record Motion(UUID id, UUID realm, long revision, MotionKind kind, UUID target, Map<UUID, Approval> approvals) {
        Motion { approvals = Map.copyOf(approvals); }
    }
    record CouncilEvent(CouncilChange change, UUID village, long revision) {}
    public record Charter(UUID id, UUID seat, UUID partner, String name, Emblem emblem, long revision,
                          Map<UUID, Approval> approvals) {
        public Charter { approvals = Map.copyOf(approvals); }
        public boolean approved(UUID village) { return approvals.containsKey(village); }
    }

    public boolean readOnly() { return preserved != null || world.readOnly(); }

    public Optional<Realm> kingdom(UUID id) { return Optional.ofNullable(kingdoms.get(id)); }
    public Optional<Realm> kingdomFor(UUID village) { return kingdom(membership.get(village)); }
    long admissionTerm(UUID realm, UUID village) {
        if (!realm.equals(membership.get(village))) return -1;
        return admissionTerms.getOrDefault(realm, Map.of()).getOrDefault(village, 0L);
    }
    public Optional<Charter> charter(UUID id) { return Optional.ofNullable(charters.get(id)); }
    public Optional<Charter> charterAt(UUID seat) {
        return charters.values().stream().filter(charter -> charter.seat.equals(seat)).findFirst();
    }
    List<Charter> incomingCharters(UUID partner) {
        return charters.values().stream().filter(charter -> charter.partner.equals(partner))
                .sorted(java.util.Comparator.comparing(Charter::id)).limit(24).toList();
    }
    Optional<Meeting> meetingAt(UUID host) { return Optional.ofNullable(meetings.get(host)); }
    public Optional<BlockPos> waypost(UUID realm) { return Optional.ofNullable(wayposts.get(realm)); }

    boolean locateWaypost(UUID actor, UUID id, long expected, BlockPos position) {
        Realm realm = kingdoms.get(id);
        if (readOnly() || realm == null || realm.revision != expected || realm.outcome != null
                || realm.members.size() < 2 || !world.canManageVillage(actor, realm.seat) || position == null) return false;
        wayposts.put(id, position.immutable());
        world.setDirty();
        return true;
    }

    public Rank rank(UUID village) {
        var realm = kingdomFor(village).orElse(null);
        if (realm == null) return crownSeats.containsKey(village) ? Rank.SOVEREIGN : Rank.NONE;
        if (!realm.seat.equals(village)) return Rank.NONE;
        return realm.crowned() ? Rank.SOVEREIGN : Rank.COUNT;
    }

    Optional<Motion> motion(UUID realm) { return Optional.ofNullable(motions.get(realm)); }

    List<Motion> invitations(UUID village) {
        return motions.values().stream().filter(motion -> motion.kind == MotionKind.JOIN && motion.target.equals(village))
                .sorted(java.util.Comparator.comparing(Motion::id)).limit(16).toList();
    }

    List<CouncilEvent> councilHistory(UUID realm) { return councilHistory.getOrDefault(realm, List.of()); }

    Optional<Motion> proposeMotion(UUID actor, UUID council, UUID id, long expected, MotionKind kind, UUID target) {
        Realm realm = kingdoms.get(id);
        var pending = motions.get(id);
        if (readOnly() || realm == null || !realm.crowned() || realm.revision != expected || expected == Long.MAX_VALUE
                || !realm.members.contains(council) || !world.canManageVillage(actor, council)
                || pending != null && (kind != MotionKind.MOVE_SEAT || pending.kind != MotionKind.JOIN)) return Optional.empty();
        boolean valid = switch (kind) {
            case JOIN -> realm.seat.equals(council) && realm.members.size() < 4 && compatible(council, target)
                    && !membership.containsKey(target);
            case MOVE_SEAT -> council.equals(target) && !realm.seat.equals(target);
        };
        if (!valid) return Optional.empty();
        var motion = new Motion(UUID.randomUUID(), id, expected, kind, target, Map.of());
        motions.put(id, motion);
        world.setDirty();
        return Optional.of(motion);
    }

    Result signMotion(UUID actor, UUID village, UUID id, UUID operation, boolean generated) {
        if (readOnly()) return Result.READ_ONLY;
        var realm = kingdoms.get(id);
        var motion = motions.get(id);
        if (realm == null || motion == null || !motion.id.equals(operation) || realm.revision != motion.revision) return Result.STALE;
        if (!required(realm, motion).contains(village)) return Result.INVALID;
        var town = world.village(village).orElse(null);
        if (town == null) return Result.INVALID;
        UUID authority = actor;
        if (generated) {
            UUID host = motion.kind == MotionKind.JOIN ? realm.seat : motion.target;
            if (village.equals(host) || !world.canManageVillage(actor, host) || town.origin() != Origin.GENERATED
                    || !town.delegates().isEmpty()) return Result.UNAUTHORIZED;
            var leader = world.people().ensure(village, KingdomPersonRegistry.Role.LEADER, 0).orElse(null);
            if (leader == null || leader.visit() != null || leader.presence() == KingdomPersonRegistry.Presence.DEAD)
                return Result.CONFLICT;
            authority = leader.id();
        }
        var approval = new Approval(authority, town.revision(), generated);
        if (!validApproval(village, approval)) return Result.UNAUTHORIZED;
        if (approval.equals(motion.approvals.get(village))) return Result.UNCHANGED;
        var approvals = new HashMap<>(motion.approvals);
        approvals.put(village, approval);
        motions.put(id, new Motion(motion.id, motion.realm, motion.revision, motion.kind, motion.target, approvals));
        world.setDirty();
        return Result.APPLIED;
    }

    List<UUID> required(Realm realm, Motion motion) {
        return motion.kind == MotionKind.JOIN ? List.of(realm.seat, motion.target) : realm.members;
    }

    boolean approved(Motion motion, UUID village) { return validApproval(village, motion.approvals.get(village)); }

    Result ratifyMotion(UUID actor, UUID council, UUID id, UUID operation) {
        if (readOnly()) return Result.READ_ONLY;
        var realm = kingdoms.get(id);
        var motion = motions.get(id);
        if (realm == null || motion == null || !motion.id.equals(operation) || realm.revision != motion.revision
                || realm.revision == Long.MAX_VALUE) return Result.STALE;
        UUID host = motion.kind == MotionKind.JOIN ? realm.seat : motion.target;
        if (!host.equals(council) || !world.canManageVillage(actor, host)) return Result.UNAUTHORIZED;
        if (required(realm, motion).stream().anyMatch(village -> !approved(motion, village))) return Result.STALE;
        var members = new ArrayList<>(realm.members);
        UUID seat = realm.seat;
        CouncilChange change;
        if (motion.kind == MotionKind.JOIN) {
            if (members.size() >= 4 || membership.containsKey(motion.target) || !compatible(seat, motion.target))
                return Result.CONFLICT;
            members.add(motion.target);
            membership.put(motion.target, id);
            change = CouncilChange.JOINED;
        } else {
            if (!members.contains(motion.target)) return Result.CONFLICT;
            seat = motion.target;
            change = CouncilChange.MOVED_SEAT;
        }
        replaceMembership(realm, seat, members, new CouncilEvent(change, motion.target, realm.revision + 1));
        return Result.APPLIED;
    }

    Result leave(UUID actor, UUID id, UUID village, long expected) {
        if (readOnly()) return Result.READ_ONLY;
        var realm = kingdoms.get(id);
        if (realm == null || realm.revision != expected || expected == Long.MAX_VALUE) return Result.STALE;
        if (!realm.crowned() || !realm.members.contains(village) || !world.canManageVillage(actor, village)) return Result.UNAUTHORIZED;
        membership.remove(village, id);
        replaceMembership(realm, realm.seat, realm.members.stream().filter(member -> !member.equals(village)).toList(),
                new CouncilEvent(CouncilChange.LEFT, village, realm.revision + 1));
        return Result.APPLIED;
    }

    boolean withdrawMotion(UUID actor, UUID council, UUID id, UUID operation) {
        if (readOnly() || !world.canManageVillage(actor, council)) return false;
        var realm = kingdoms.get(id);
        var motion = motions.get(id);
        if (realm == null || motion == null || !motion.id.equals(operation)
                || !(motion.kind == MotionKind.JOIN ? realm.seat : motion.target).equals(council)) return false;
        motions.remove(id);
        world.setDirty();
        return true;
    }

    private void replaceMembership(Realm realm, UUID seat, List<UUID> members, CouncilEvent event) {
        kingdoms.put(realm.id, new Realm(realm.id, seat, members, realm.name, realm.emblem, realm.revision + 1,
                realm.outcome, realm.chronicle));
        motions.remove(realm.id);
        crownSeats.remove(realm.seat, realm.id);
        if (!members.isEmpty()) crownSeats.put(seat, realm.id);
        var history = new ArrayList<>(councilHistory(realm.id));
        if (history.size() == 12) history.removeFirst();
        history.add(event);
        councilHistory.put(realm.id, List.copyOf(history));
        if (event.change == CouncilChange.JOINED) {
            admissionTerms.computeIfAbsent(realm.id, ignored -> new HashMap<>()).put(event.village, realm.revision + 1);
        } else if (event.change == CouncilChange.LEFT) {
            var terms = admissionTerms.get(realm.id);
            if (terms != null) {
                terms.remove(event.village);
                if (terms.isEmpty()) admissionTerms.remove(realm.id);
            }
        }
        world.setDirty();
    }

    private Optional<Realm> readyToCrown(UUID host, UUID partner) {
        return kingdomFor(host).filter(realm -> realm.seat.equals(host) && realm.members.size() >= 2
                && realm.members.contains(partner) && realm.outcome != null && !realm.crowned()
                && realm.revision < Long.MAX_VALUE);
    }

    private boolean canMeet(UUID host, UUID partner) {
        return !membership.containsKey(host) && !membership.containsKey(partner)
                || readyToCrown(host, partner).isPresent();
    }

    Optional<Meeting> invite(UUID actor, UUID host, UUID partner, long now) {
        return invite(actor, host, partner, null, now);
    }

    Optional<Meeting> inviteConsent(UUID actor, UUID host, UUID partner, UUID proposal, long now) {
        if (proposal == null) return Optional.empty();
        return invite(actor, host, partner, proposal, now);
    }

    static boolean npcGoverned(LivingKingdomsState state, UUID village) {
        return state.village(village).filter(town -> town.origin() == Origin.GENERATED
                && town.delegates().isEmpty()).isPresent();
    }

    private boolean canMeetForConsent(UUID host, UUID partner) {
        return npcGoverned(world, partner) && kingdomFor(host).filter(realm -> realm.crowned()
                && realm.members().contains(realm.seat()) && realm.members().contains(partner)).isPresent();
    }

    private Optional<Meeting> invite(UUID actor, UUID host, UUID partner, UUID consent, long now) {
        if (readOnly() || !world.canManageVillage(actor, host) || !compatible(host, partner)
                || !(consent == null ? canMeet(host, partner) : canMeetForConsent(host, partner))
                || meetings.containsKey(host) || meetings.size() >= MAX_RECORDS
                || world.people().visitors(host).size() >= 4
                || now < 0 || now > Long.MAX_VALUE - VISIT_TICKS) return Optional.empty();
        var local = world.people().ensure(host, KingdomPersonRegistry.Role.LEADER, 0).orElse(null);
        var guest = world.people().ensure(partner, KingdomPersonRegistry.Role.LEADER, 0).orElse(null);
        UUID id = UUID.randomUUID();
        if (local == null || guest == null || local.visit() != null
                || !world.people().departForCompact(guest.id(), guest.revision(), host, id)) return Optional.empty();
        var meeting = new Meeting(id, host, partner, guest.id(), now + VISIT_TICKS, false, consent, actor);
        meetings.put(host, meeting);
        world.setDirty();
        return Optional.of(meeting);
    }

    Optional<Meeting> consentMeeting(UUID actor, UUID host, UUID operation, long now) {
        if (readOnly() || !world.canManageVillage(actor, host)) return Optional.empty();
        var meeting = meetings.get(host);
        if (meeting == null || meeting.consent == null || !meeting.id.equals(operation) || meeting.expires <= now
                || !canMeetForConsent(host, meeting.partner)) return Optional.empty();
        return world.people().staff(meeting.partner, KingdomPersonRegistry.Role.LEADER)
                .filter(person -> person.id().equals(meeting.visitor) && host.equals(person.visit())
                        && world.people().visitOperation(person.id()).filter(operation::equals).isPresent())
                .map(person -> meeting);
    }

    void endConsent(Meeting meeting) {
        if (meeting.consent != null && meeting.equals(meetings.get(meeting.host))) releaseMeeting(meeting);
    }

    /** Only called after the native adapter verifies both current bodies on the council floor. */
    boolean meet(UUID actor, UUID host, UUID id, long now) {
        if (readOnly() || !world.canManageVillage(actor, host)) return false;
        var meeting = meetings.get(host);
        if (meeting == null || meeting.consent != null || !meeting.id.equals(id) || meeting.met || meeting.expires <= now
                || !canMeet(host, meeting.partner)) return false;
        var person = world.people().person(meeting.visitor).orElse(null);
        if (person == null || !host.equals(person.visit())
                || !world.people().endCompactVisit(person.id(), person.revision(), id)) return false;
        var coronation = readyToCrown(host, meeting.partner).orElse(null);
        if (coronation == null) {
            meetings.put(host, new Meeting(id, host, meeting.partner, meeting.visitor, meeting.expires, true, null, meeting.initiator));
        } else {
            meetings.remove(host);
            advance(coronation, Milestone.CORONATION, coronation.outcome);
        }
        world.setDirty();
        return true;
    }

    boolean cancelMeeting(UUID actor, UUID host, UUID id) {
        if (readOnly() || !world.canManageVillage(actor, host)) return false;
        var meeting = meetings.get(host);
        if (meeting == null || !meeting.id.equals(id)) return false;
        if (meeting.met) {
            if (membership.containsKey(host)) return false;
            charterAt(host).ifPresent(draft -> charters.remove(draft.id()));
        }
        releaseMeeting(meeting);
        return true;
    }

    List<KingdomPersonRegistry.View> reconcileMeetings(long now) {
        if (readOnly()) return List.of();
        var retired = new ArrayList<KingdomPersonRegistry.View>();
        for (var meeting : List.copyOf(meetings.values())) {
            if (meeting.met) continue;
            var person = world.people().person(meeting.visitor).orElse(null);
            boolean matches = person != null && meeting.host.equals(person.visit())
                    && world.people().visitOperation(person.id()).filter(meeting.id::equals).isPresent();
            if (matches && meeting.expires > now
                    && !world.anchors().knownDetached(meeting.host, BuildingScanner.Role.COUNCIL)
                    && (meeting.consent == null ? canMeet(meeting.host, meeting.partner)
                            : canMeetForConsent(meeting.host, meeting.partner))) continue;
            releaseMeeting(meeting).ifPresent(retired::add);
        }
        return retired;
    }

    private Optional<KingdomPersonRegistry.View> releaseMeeting(Meeting meeting) {
        meetings.remove(meeting.host);
        world.setDirty();
        return world.people().person(meeting.visitor).filter(person -> meeting.host.equals(person.visit())
                && world.people().endCompactVisit(person.id(), person.revision(), meeting.id));
    }

    /** The caller verifies council access, the invitation and the encounter before opening the charter. */
    Optional<Charter> propose(UUID actor, UUID seat, UUID partner, String name, Emblem emblem) {
        if (readOnly() || !world.canManageVillage(actor, seat) || !compatible(seat, partner)
                || membership.containsKey(seat) || membership.containsKey(partner)
                || !LivingKingdomsState.validName(name) || emblem == null) return Optional.empty();
        String normalized = Normalizer.normalize(name.strip(), Normalizer.Form.NFC);
        Charter previous = charterAt(seat).orElse(null);
        if (previous == null && charters.size() >= MAX_RECORDS) return Optional.empty();
        if (previous != null) {
            if (!previous.partner.equals(partner) || previous.revision == Long.MAX_VALUE) return Optional.empty();
            if (previous.name.equals(normalized) && previous.emblem == emblem) return Optional.of(previous);
        }
        Charter proposal = previous == null
                ? new Charter(UUID.randomUUID(), seat, partner, normalized, emblem, 0, Map.of())
                : new Charter(previous.id, seat, partner, normalized, emblem, previous.revision + 1, Map.of());
        charters.put(proposal.id, proposal);
        world.setDirty();
        return Optional.of(proposal);
    }

    Result approve(UUID charterId, long expected, UUID village, UUID actor) {
        return approve(charterId, expected, village, actor, false);
    }

    /** Only the encounter service calls this after matching the canonical leader and visit operation. */
    Result approveGenerated(UUID charterId, long expected, UUID village, UUID leader) {
        var charter = charters.get(charterId);
        if (charter == null || !charter.partner.equals(village)) return Result.STALE;
        var meeting = meetings.get(charter.seat);
        if (meeting == null || !meeting.met || !meeting.partner.equals(village) || !meeting.visitor.equals(leader)) {
            return Result.UNAUTHORIZED;
        }
        return approve(charterId, expected, village, leader, true);
    }

    private Result approve(UUID charterId, long expected, UUID village, UUID authority, boolean npc) {
        if (readOnly()) return Result.READ_ONLY;
        Charter charter = charters.get(charterId);
        if (charter == null || charter.revision != expected) return Result.STALE;
        if (!charter.seat.equals(village) && !charter.partner.equals(village)) return Result.INVALID;
        if (!compatible(charter.seat, charter.partner) || membership.containsKey(charter.seat)
                || membership.containsKey(charter.partner)) return Result.CONFLICT;
        var view = world.village(village).orElseThrow();
        var signature = new Approval(authority, view.revision(), npc);
        if (!validApproval(village, signature)) return Result.UNAUTHORIZED;
        if (signature.equals(charter.approvals.get(village))) return Result.UNCHANGED;
        var approvals = new HashMap<>(charter.approvals);
        approvals.put(village, signature);
        charters.put(charterId, new Charter(charter.id, charter.seat, charter.partner, charter.name,
                charter.emblem, charter.revision, approvals));
        world.setDirty();
        return Result.APPLIED;
    }

    Result found(UUID charterId, long expected, UUID actor) {
        if (readOnly()) return Result.READ_ONLY;
        Charter charter = charters.get(charterId);
        if (charter == null || charter.revision != expected) return Result.STALE;
        if (!world.canManageVillage(actor, charter.seat)) return Result.UNAUTHORIZED;
        if (!compatible(charter.seat, charter.partner) || membership.containsKey(charter.seat)
                || membership.containsKey(charter.partner) || kingdoms.size() >= MAX_RECORDS) return Result.CONFLICT;
        if (!validApproval(charter.seat, charter.approvals.get(charter.seat))
                || !validApproval(charter.partner, charter.approvals.get(charter.partner))) return Result.STALE;
        var members = List.of(charter.seat, charter.partner);
        var realm = new Realm(charter.id, charter.seat, members, charter.name, charter.emblem,
                0, null, List.of(event(charter.id, Milestone.CHARTER)));
        kingdoms.put(realm.id, realm);
        members.forEach(village -> membership.put(village, realm.id));
        // Release incompatible drafts as soon as the membership is committed.
        charters.values().removeIf(draft -> members.contains(draft.seat) || members.contains(draft.partner));
        meetings.values().removeIf(meeting -> meeting.met && (members.contains(meeting.host) || members.contains(meeting.partner)));
        world.setDirty();
        return Result.APPLIED;
    }

    Result resolve(UUID id, long expected, Outcome outcome) {
        return resolve(id, expected, outcome, null);
    }

    Optional<DefenceVictory> defenceVictory(UUID realm) {
        return Optional.ofNullable(defenceVictories.get(realm));
    }

    Result resolveDefence(UUID id, long expected, UUID attempt, Set<UUID> fighters) {
        if (attempt == null || fighters.isEmpty() || fighters.size() > MAX_DEFENDERS) return Result.INVALID;
        return resolve(id, expected, Outcome.DEFENCE, new DefenceVictory(attempt, fighters));
    }

    private Result resolve(UUID id, long expected, Outcome outcome, DefenceVictory victory) {
        if (readOnly()) return Result.READ_ONLY;
        Realm realm = kingdoms.get(id);
        if (realm == null || realm.revision != expected || realm.revision == Long.MAX_VALUE) return Result.STALE;
        if (realm.members.size() < 2 || outcome == null) return Result.INVALID;
        if (realm.outcome != null) return Result.UNCHANGED;
        if (victory != null) defenceVictories.put(id, victory);
        advance(realm, Milestone.CRISIS, outcome);
        return Result.APPLIED;
    }

    Result crown(UUID id, long expected) {
        if (readOnly()) return Result.READ_ONLY;
        Realm realm = kingdoms.get(id);
        if (realm == null || realm.revision != expected || realm.revision == Long.MAX_VALUE) return Result.STALE;
        if (realm.members.size() < 2 || !realm.members.contains(realm.seat) || realm.outcome == null) return Result.INVALID;
        if (realm.crowned()) return Result.UNCHANGED;
        advance(realm, Milestone.CORONATION, realm.outcome);
        return Result.APPLIED;
    }

    private void advance(Realm realm, Milestone milestone, Outcome outcome) {
        var chronicle = new ArrayList<>(realm.chronicle);
        chronicle.add(event(realm.id, milestone));
        kingdoms.put(realm.id, new Realm(realm.id, realm.seat, realm.members, realm.name, realm.emblem,
                realm.revision + 1, outcome, chronicle));
        if (milestone == Milestone.CORONATION) crownSeats.put(realm.seat, realm.id);
        world.setDirty();
    }

    private boolean validApproval(UUID village, Approval approval) {
        if (approval == null || approval.authority == null) return false;
        var view = world.village(village).orElse(null);
        if (view == null || view.revision() != approval.villageRevision) return false;
        if (!approval.npc) return world.canManageVillage(approval.authority, village);
        return view.origin() == Origin.GENERATED && view.delegates().isEmpty()
                && world.people().staff(village, KingdomPersonRegistry.Role.LEADER)
                    .map(person -> person.id().equals(approval.authority)).orElse(false);
    }

    private boolean compatible(UUID seat, UUID partner) {
        if (seat == null || seat.equals(partner)) return false;
        var home = world.village(seat).orElse(null);
        var other = world.village(partner).orElse(null);
        return home != null && other != null && home.legacyKey().dimension().equals(other.legacyKey().dimension());
    }

    private static Event event(UUID kingdom, Milestone kind) {
        String key = "crowns_and_compacts:" + kingdom + ":" + kind.name();
        return new Event(UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)), kind);
    }

    void load(Tag raw) {
        if (raw == null) return;
        try {
            if (!(raw instanceof CompoundTag root) || !(root.get("schemaVersion") instanceof IntTag)
                    || root.getIntOr("schemaVersion", -1) != SCHEMA) throw new IllegalArgumentException();
            for (CompoundTag row : records(root, "kingdoms", MAX_RECORDS)) {
                Realm realm = readRealm(row);
                if (kingdoms.putIfAbsent(realm.id, realm) != null) throw new IllegalArgumentException();
                for (UUID member : realm.members) {
                    if (membership.putIfAbsent(member, realm.id) != null) throw new IllegalArgumentException();
                }
                if (realm.crowned() && !realm.members.isEmpty()) crownSeats.putIfAbsent(realm.seat, realm.id);
                if (row.contains("defenceVictory")) {
                    var tag = row.getCompoundOrEmpty("defenceVictory");
                    var fighters = records(tag, "fighters", MAX_DEFENDERS).stream().map(fighter -> uuid(fighter, "id")).toList();
                    var victory = new DefenceVictory(uuid(tag, "attempt"), Set.copyOf(fighters));
                    if (realm.outcome != Outcome.DEFENCE || fighters.isEmpty() || victory.fighters().size() != fighters.size())
                        throw new IllegalArgumentException();
                    defenceVictories.put(realm.id, victory);
                }
                if (row.contains("motion")) {
                    var tag = row.getCompoundOrEmpty("motion");
                    var kind = MotionKind.valueOf(tag.getStringOr("kind", ""));
                    var motion = new Motion(uuid(tag, "id"), realm.id, revision(tag, "revision"), kind,
                            uuid(tag, "target"), readApprovals(tag, 4));
                    if (!realm.crowned() || motion.revision != realm.revision
                            || !required(realm, motion).containsAll(motion.approvals.keySet())) throw new IllegalArgumentException();
                    motions.put(realm.id, motion);
                }
                if (row.contains("councilHistory")) {
                    var history = records(row, "councilHistory", 12).stream().map(tag -> new CouncilEvent(
                            CouncilChange.valueOf(tag.getStringOr("change", "")), uuid(tag, "village"),
                            tag.getLongOr("revision", 0))).toList();
                    if (history.stream().anyMatch(event -> event.revision < 0 || event.revision > realm.revision))
                        throw new IllegalArgumentException();
                    councilHistory.put(realm.id, history);
                }
                if (row.contains("admissionTerms")) {
                    var terms = new HashMap<UUID, Long>();
                    for (var term : records(row, "admissionTerms", 4)) {
                        UUID village = uuid(term, "village");
                        long entered = revision(term, "entered");
                        if (!realm.members.contains(village) || entered < 1 || entered > realm.revision
                                || terms.putIfAbsent(village, entered) != null) throw new IllegalArgumentException();
                    }
                    admissionTerms.put(realm.id, terms);
                }
            }
            var seats = new HashSet<UUID>();
            for (CompoundTag row : records(root, "charters", MAX_RECORDS)) {
                Charter charter = readCharter(row);
                if (!seats.add(charter.seat) || kingdoms.containsKey(charter.id)
                        || charters.putIfAbsent(charter.id, charter) != null) throw new IllegalArgumentException();
            }
            if (root.contains("meetings")) for (CompoundTag row : records(root, "meetings", MAX_RECORDS)) {
                var meeting = new Meeting(uuid(row, "id"), uuid(row, "host"), uuid(row, "partner"),
                        uuid(row, "visitor"), revision(row, "expires"), row.getBooleanOr("met", false),
                        row.contains("consent") ? uuid(row, "consent") : null,
                        row.contains("initiator") ? uuid(row, "initiator") : null);
                if (meeting.host.equals(meeting.partner) || meeting.met && meeting.consent != null
                        || meetings.putIfAbsent(meeting.host, meeting) != null) {
                    throw new IllegalArgumentException();
                }
            }
            if (root.contains("wayposts")) for (CompoundTag row : records(root, "wayposts", MAX_RECORDS)) {
                var id = uuid(row, "realm");
                if (!kingdoms.containsKey(id) || !row.contains("pos")
                        || wayposts.putIfAbsent(id, BlockPos.of(row.getLongOr("pos", 0))) != null) {
                    throw new IllegalArgumentException();
                }
            }
        } catch (IllegalArgumentException invalid) {
            charters.clear();
            kingdoms.clear();
            membership.clear();
            crownSeats.clear();
            meetings.clear();
            wayposts.clear();
            defenceVictories.clear();
            motions.clear();
            admissionTerms.clear();
            councilHistory.clear();
            preserved = raw.copy();
        }
    }

    Tag toNbt() {
        if (preserved != null) return preserved.copy();
        var root = new CompoundTag();
        root.putInt("schemaVersion", SCHEMA);
        var realms = new ListTag();
        kingdoms.values().stream().sorted(java.util.Comparator.comparing(Realm::id))
                .forEach(realm -> realms.add(writeRealm(realm)));
        root.put("kingdoms", realms);
        var drafts = new ListTag();
        charters.values().stream().sorted(java.util.Comparator.comparing(Charter::id))
                .forEach(charter -> drafts.add(writeCharter(charter)));
        root.put("charters", drafts);
        var visits = new ListTag();
        meetings.values().stream().sorted(java.util.Comparator.comparing(Meeting::host)).forEach(meeting -> {
            var row = new CompoundTag();
            row.putString("id", meeting.id.toString());
            row.putString("host", meeting.host.toString());
            row.putString("partner", meeting.partner.toString());
            row.putString("visitor", meeting.visitor.toString());
            row.putLong("expires", meeting.expires);
            row.putBoolean("met", meeting.met);
            if (meeting.consent != null) row.putString("consent", meeting.consent.toString());
            if (meeting.initiator != null) row.putString("initiator", meeting.initiator.toString());
            visits.add(row);
        });
        root.put("meetings", visits);
        var posts = new ListTag();
        wayposts.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            var row = new CompoundTag();
            row.putString("realm", entry.getKey().toString());
            row.putLong("pos", entry.getValue().asLong());
            posts.add(row);
        });
        root.put("wayposts", posts);
        return root;
    }

    private CompoundTag writeRealm(Realm realm) {
        var row = header(realm.id, realm.seat, realm.name, realm.emblem, realm.revision);
        var members = new ListTag();
        for (UUID member : realm.members) {
            var tag = new CompoundTag();
            tag.putString("id", member.toString());
            members.add(tag);
        }
        row.put("members", members);
        if (realm.outcome != null) row.putString("outcome", realm.outcome.name());
        var chronicle = new ListTag();
        for (Event event : realm.chronicle) {
            var tag = new CompoundTag();
            tag.putString("id", event.id.toString());
            tag.putString("kind", event.kind.name());
            chronicle.add(tag);
        }
        row.put("chronicle", chronicle);
        var victory = defenceVictories.get(realm.id);
        if (victory != null) {
            var tag = new CompoundTag();
            tag.putString("attempt", victory.attempt().toString());
            var fighters = new ListTag();
            victory.fighters().stream().sorted().forEach(id -> {
                var fighter = new CompoundTag();
                fighter.putString("id", id.toString());
                fighters.add(fighter);
            });
            tag.put("fighters", fighters);
            row.put("defenceVictory", tag);
        }
        var motion = motions.get(realm.id);
        if (motion != null) {
            var tag = new CompoundTag();
            tag.putString("id", motion.id.toString());
            tag.putLong("revision", motion.revision);
            tag.putString("target", motion.target.toString());
            tag.putString("kind", motion.kind.name());
            tag.put("approvals", writeApprovals(motion.approvals));
            row.put("motion", tag);
        }
        var history = new ListTag();
        for (var event : councilHistory(realm.id)) {
            var tag = new CompoundTag();
            tag.putString("change", event.change.name());
            tag.putString("village", event.village.toString());
            if (event.revision > 0) tag.putLong("revision", event.revision);
            history.add(tag);
        }
        if (!history.isEmpty()) row.put("councilHistory", history);
        var terms = new ListTag();
        admissionTerms.getOrDefault(realm.id, Map.of()).entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            var tag = new CompoundTag();
            tag.putString("village", entry.getKey().toString());
            tag.putLong("entered", entry.getValue());
            terms.add(tag);
        });
        if (!terms.isEmpty()) row.put("admissionTerms", terms);
        return row;
    }

    private static Realm readRealm(CompoundTag row) {
        UUID id = uuid(row, "id");
        UUID seat = uuid(row, "seat");
        var members = records(row, "members", 4).stream().map(tag -> uuid(tag, "id")).toList();
        if (new HashSet<>(members).size() != members.size()) throw new IllegalArgumentException();
        var chronicle = new ArrayList<Event>();
        for (var tag : records(row, "chronicle", Milestone.values().length)) {
            var milestone = Milestone.valueOf(tag.getStringOr("kind", ""));
            var event = new Event(uuid(tag, "id"), milestone);
            if (milestone.ordinal() != chronicle.size() || !event.equals(event(id, milestone))) throw new IllegalArgumentException();
            chronicle.add(event);
        }
        var outcome = row.contains("outcome") ? Outcome.valueOf(row.getStringOr("outcome", "")) : null;
        if (chronicle.isEmpty() || (chronicle.size() > 1) != (outcome != null)
                || chronicle.size() < 3 && (members.size() != 2 || !members.contains(seat))) throw new IllegalArgumentException();
        return new Realm(id, seat, members, name(row), Emblem.valueOf(row.getStringOr("emblem", "")),
                revision(row, "revision"), outcome, chronicle);
    }

    private static CompoundTag writeCharter(Charter charter) {
        var row = header(charter.id, charter.seat, charter.name, charter.emblem, charter.revision);
        row.putString("partner", charter.partner.toString());
        row.put("approvals", writeApprovals(charter.approvals));
        return row;
    }

    private static ListTag writeApprovals(Map<UUID, Approval> signatures) {
        var approvals = new ListTag();
        signatures.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            var tag = new CompoundTag();
            tag.putString("village", entry.getKey().toString());
            tag.putString("authority", entry.getValue().authority.toString());
            tag.putLong("revision", entry.getValue().villageRevision);
            tag.putBoolean("npc", entry.getValue().npc);
            approvals.add(tag);
        });
        return approvals;
    }

    private static Charter readCharter(CompoundTag row) {
        UUID seat = uuid(row, "seat");
        UUID partner = uuid(row, "partner");
        if (seat.equals(partner)) throw new IllegalArgumentException();
        var approvals = readApprovals(row, 2);
        if (!List.of(seat, partner).containsAll(approvals.keySet())) throw new IllegalArgumentException();
        return new Charter(uuid(row, "id"), seat, partner, name(row), Emblem.valueOf(row.getStringOr("emblem", "")),
                revision(row, "revision"), approvals);
    }

    private static Map<UUID, Approval> readApprovals(CompoundTag row, int max) {
        var approvals = new HashMap<UUID, Approval>();
        for (var tag : records(row, "approvals", max)) {
            UUID village = uuid(tag, "village");
            var signature = new Approval(uuid(tag, "authority"), revision(tag, "revision"), tag.getBooleanOr("npc", false));
            if (approvals.putIfAbsent(village, signature) != null) throw new IllegalArgumentException();
        }
        return approvals;
    }

    private static CompoundTag header(UUID id, UUID seat, String name, Emblem emblem, long revision) {
        var row = new CompoundTag();
        row.putString("id", id.toString());
        row.putString("seat", seat.toString());
        row.putString("name", name);
        row.putString("emblem", emblem.name());
        row.putLong("revision", revision);
        return row;
    }

    private static List<CompoundTag> records(CompoundTag root, String key, int max) {
        if (!(root.get(key) instanceof ListTag rows) || rows.size() > max) throw new IllegalArgumentException();
        var result = new ArrayList<CompoundTag>(rows.size());
        for (var tag : rows) {
            if (!(tag instanceof CompoundTag row)) throw new IllegalArgumentException();
            result.add(row);
        }
        return result;
    }

    private static String name(CompoundTag row) {
        String name = row.getStringOr("name", "");
        if (!LivingKingdomsState.validName(name)) throw new IllegalArgumentException();
        return name;
    }

    private static UUID uuid(CompoundTag row, String key) {
        return UUID.fromString(row.getStringOr(key, ""));
    }

    private static long revision(CompoundTag row, String key) {
        long value = row.getLongOr(key, -1);
        if (value < 0) throw new IllegalArgumentException();
        return value;
    }
}
