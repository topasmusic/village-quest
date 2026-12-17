package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.caravan.KingdomRouteConnections;
import de.quest.village.LivingVillageNetworkState;
import de.quest.network.BuildingPayloads;
import de.quest.network.Payloads.JournalRealm;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Server-issued council options. A button never carries the client's claim of authority or revision. */
public final class CrownCompactsDesk {
    private static final String TEXT = "screen.village-quest.compacts.";
    private static final int CONTACTS_PER_PAGE = 32;
    private enum Action {
        INVITE, MEET, CANCEL, WITHDRAW_CHARTER, EDIT_CHARTER, SIGN, SIGN_NPC, FOUND, RESUME, RECAP, CONFIRM_RECAP,
        WAYPOST, CHECK_MANIFEST, BLAME_COURIER, SHARED_RECEIPT, CLOSE_POST, RELIEF, DEFENCE,
        CALL_CORONATION, CROWN, SKIP_CROWN,
        INVITE_MEMBER, PROPOSE_SEAT, SIGN_MOTION, NPC_MOTION, RATIFY_MOTION, CANCEL_MOTION, LEAVE, CLAIM_REWARDS,
        PROPOSE_ROAD, PROPOSE_KNOWLEDGE, PROPOSE_PEACE, PROPOSE_SUPPLY, CONFIRM_PROJECT, CANCEL_PROJECT, ROAD_TRADE, STUDY_ARCHIVE,
        AGENDA_TRADE, AGENDA_SUPPLY, AGENDA_PEACE, CONFIRM_AGENDA, WITHDRAW_AGENDA,
        INVITE_CONSENT, MEET_CONSENT
    }

    record Option(Action action, UUID target, long revision, CrownCompacts.Emblem emblem, UUID subject, Component label) {
        UUID token() {
            String key = action.name() + "/" + target + "/" + revision + "/" + emblem + "/" + subject;
            return UUID.nameUUIDFromBytes(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        boolean requiresMandate() { return action != Action.SIGN_MOTION; }
        boolean editsCharter() { return action == Action.EDIT_CHARTER; }
        BuildingPayloads.CompactButton button(boolean guided) {
            var section = switch (action) {
                case PROPOSE_ROAD, PROPOSE_KNOWLEDGE, PROPOSE_PEACE, PROPOSE_SUPPLY, CONFIRM_PROJECT, CANCEL_PROJECT,
                        ROAD_TRADE, STUDY_ARCHIVE, INVITE_CONSENT, MEET_CONSENT -> BuildingPayloads.CompactSection.PROJECT;
                case AGENDA_TRADE, AGENDA_SUPPLY, AGENDA_PEACE, CONFIRM_AGENDA, WITHDRAW_AGENDA ->
                        BuildingPayloads.CompactSection.AGENDA;
                case INVITE_MEMBER, PROPOSE_SEAT, SIGN_MOTION, NPC_MOTION, RATIFY_MOTION, CANCEL_MOTION, LEAVE, CLAIM_REWARDS ->
                        BuildingPayloads.CompactSection.MANAGEMENT;
                default -> BuildingPayloads.CompactSection.STORY;
            };
            return new BuildingPayloads.CompactButton(token(), label, action == Action.EDIT_CHARTER || action == Action.LEAVE,
                    emblem == null ? -1 : emblem.ordinal(),section,guided);
        }
    }
    private record ContactPage(int index, int count) {
        private static final ContactPage EMPTY = new ContactPage(0, 1);
    }
    record View(List<Component> lines, List<Option> options, boolean crowned, ContactPage contacts,
                List<Component> chronicle, String draftName, int draftEmblem, String realmName, int realmEmblem) {
        View(List<Component> lines, List<Option> options, boolean crowned, ContactPage contacts,
                List<Component> chronicle, String draftName, int draftEmblem) {
            this(lines,options,crowned,contacts,chronicle,draftName,draftEmblem,"",-1);
        }
        View(List<Component> lines, List<Option> options, boolean crowned, ContactPage contacts, List<Component> chronicle) {
            this(lines,options,crowned,contacts,chronicle,"",-1);
        }
        View(List<Component> lines, List<Option> options, boolean crowned, ContactPage contacts) {
            this(lines, options, crowned, contacts, List.of());
        }
        static final View EMPTY = new View(List.of(), List.of(), false, ContactPage.EMPTY);
        View {
            lines = List.copyOf(lines);
            options = List.copyOf(options);
            chronicle = List.copyOf(chronicle);
        }
        BuildingPayloads.CompactPanel panel() { return panel(null, Component.empty()); }

        BuildingPayloads.CompactPanel panel(Option suggested, Component guidance) {
            var display = new ArrayList<Component>();
            if (!guidance.equals(Component.empty())) display.add(guidance);
            display.addAll(lines);
            return new BuildingPayloads.CompactPanel(display.stream().limit(24).toList(),
                    options.stream().map(option -> option.button(option.equals(suggested))).toList(),
                    crowned, contacts.index(), contacts.count(), chronicle,draftName,draftEmblem,realmName,realmEmblem);
        }
        int contactPage() { return contacts.index(); }
        int contactPages() { return contacts.count(); }
    }

    private CrownCompactsDesk() {}

    static View view(LivingKingdomsState state, PlayerQuestData data, UUID actor, UUID village, int contactPage,
                     KingdomProjects projects, List<KingdomRouteConnections.Connection> connections,
                     LivingVillageNetworkState network) {
        var town = state.village(village).orElse(null);
        if (town == null || !KingdomDiplomacyService.canRead(state, data, actor, village)) return View.EMPTY;
        var compacts = state.compacts();
        var realm = compacts.kingdomFor(village).orElse(null);
        var incoming = compacts.incomingCharters(village);
        var invitations = compacts.invitations(village);
        boolean manager = state.canManageVillage(actor, village);
        if (realm == null && (!manager || !data.hasStoryCompleted("living_kingdoms") && incoming.isEmpty() && invitations.isEmpty())) return View.EMPTY;
        var lines = new ArrayList<Component>();
        var options = new ArrayList<Option>();
        var page = ContactPage.EMPTY;
        if (compacts.readOnly() || !data.storyLanesWritable()) {
            return new View(List.of(t("read_only")), List.of(), false, page);
        }
        if (realm != null) {
            List<Component> chronicle = List.of();
            lines.add(t("realm", realm.name(), emblem(realm.emblem()), realm.members().size()));
            if (realm.outcome() != null) lines.add(CrownCompactsRoad.outcome(realm.outcome()));
            if (manager && CrownCompactsProgress.canBind(data, realm)) {
                var bound = CrownCompactsProgress.kingdom(data);
                if (realm.crowned() && bound == null) {
                    boolean pending = CrownCompactsProgress.pendingRecap(data, realm);
                    if (pending) lines.add(t("recap_confirm_hint"));
                    add(options, pending ? Action.CONFIRM_RECAP : Action.RECAP, realm.id(), realm.revision(),
                            t(pending ? "recap_confirm" : "recap_start"));
                } else if (bound == null || realm.crowned()) {
                    add(options, Action.RESUME, realm.id(), realm.revision(), t("resume"));
                } else if (!realm.seat().equals(village)) {
                    if (realm.outcome() == null) lines.add(CrownCompactsRoad.text("defence_help"));
                } else if (realm.outcome() == null) {
                    road(data, state, actor, realm, lines, options);
                } else if (realm.members().size() >= 2) {
                    var ceremony = compacts.meetingAt(village).orElse(null);
                    if (ceremony == null) {
                        add(options, Action.CALL_CORONATION, realm.id(), realm.revision(), t("call_coronation"));
                    } else {
                        lines.add(t("coronation_wait"));
                        if (ceremony.initiator() == null) add(options, Action.CROWN, ceremony.id(), realm.revision(), t("crown"));
                        add(options, Action.SKIP_CROWN, ceremony.id(), realm.revision(), t("skip_crown"));
                        add(options, Action.CANCEL, ceremony.id(), 0, t("cancel"));
                    }
                }
            }
            if (realm.crowned()) {
                var known = KingdomDiplomacyService.contacts(state, data, village);
                var visible = visibleMembers(state, actor, village, realm, known);
                crownCouncil(state, data, actor, village, realm, manager, known, visible,
                        lines, options, projects, connections, network);
                chronicle = chronicle(state, realm, visible, projects);
                if (manager && realm.seat().equals(village) && realm.members().size() < 4 && compacts.motion(realm.id()).isEmpty()) {
                    page = addContacts(compacts, town, known, contactPage, realm, lines, options);
                }
            }
            return new View(lines.stream().limit(24).toList(), options, realm.crowned(), page, chronicle,
                    "",-1,realm.name(),realm.emblem().ordinal());
        }
        boolean founding = CrownCompactsProgress.canSelect(data, compacts, village);
        UUID former = KingdomStoryProgress.target(data);
        if (founding && former != null && state.canManageVillage(actor, former)) {
            state.village(former).ifPresent(prior -> lines.add(t("suggested", prior.name())));
        }
        var draft = compacts.charterAt(village).orElse(null);
        var meeting = compacts.meetingAt(village).orElse(null);
        if (draft != null) {
            lines.add(t("charter", draft.name(), emblem(draft.emblem())));
            lines.add(t("signatures", (draft.approved(village) ? 1 : 0) + (draft.approved(draft.partner()) ? 1 : 0)));
            if (!draft.approved(village)) add(options, Action.SIGN, draft.id(), draft.revision(), t("sign", draft.name()));
            var partner = state.village(draft.partner()).orElse(null);
            if (!draft.approved(draft.partner()) && partner != null && partner.origin() == LivingKingdomsState.Origin.GENERATED
                    && partner.delegates().isEmpty() && meeting != null && meeting.met()) {
                add(options, Action.SIGN_NPC, draft.id(), draft.revision(), t("npc_sign", partner.name()));
            }
            if (founding && draft.approved(village) && draft.approved(draft.partner())) {
                add(options, Action.FOUND, draft.id(), draft.revision(), t("found", draft.name()));
            }
        }
        if (meeting != null && meeting.met()) {
            lines.add(t("met"));
            add(options, Action.WITHDRAW_CHARTER, meeting.id(), draft == null ? -1 : draft.revision(), t("withdraw_charter"));
            if (founding) {
                for (var design : CrownCompacts.Emblem.values()) {
                    options.add(new Option(Action.EDIT_CHARTER, meeting.id(), draft == null ? -1 : draft.revision(),
                            design, null, emblem(design)));
                }
            }
        } else if (meeting != null) {
            lines.add(t("waiting"));
            if (founding && meeting.initiator() == null) add(options, Action.MEET, meeting.id(), 0, t("meet"));
            add(options, Action.CANCEL, meeting.id(), 0, t("cancel"));
        }
        for (var other : incoming) {
            add(options, Action.SIGN, other.id(), other.revision(), t("sign", other.name()));
        }
        for (var motion : invitations) {
            compacts.kingdom(motion.realm()).ifPresent(inviting -> add(options, Action.SIGN_MOTION, motion.id(),
                    motion.revision(), t("accept_join", inviting.name())));
        }
        if (meeting == null && founding) {
            page = addContacts(compacts, town, KingdomDiplomacyService.contacts(state, data, village),
                    contactPage, null, lines, options);
        }
        return new View(lines, options.stream().limit(64).toList(), false, page, List.of(),
                draft == null ? "" : draft.name(), draft == null ? -1 : draft.emblem().ordinal());
    }

    private static ContactPage addContacts(CrownCompacts compacts, LivingKingdomsState.VillageView town,
                                           List<LivingKingdomsState.VillageView> known, int requestedPage,
                                           CrownCompacts.Realm realm, List<Component> lines, List<Option> options) {
        var eligible = known.stream()
                .filter(other -> other.legacyKey().dimension().equals(town.legacyKey().dimension())
                        && compacts.kingdomFor(other.id()).isEmpty()).toList();
        if (realm == null) lines.add(t(eligible.isEmpty() ? "no_partner" : "choose"));
        int pageSize = Math.min(CONTACTS_PER_PAGE, 64 - options.size());
        int pages = Math.max(1, (eligible.size() + pageSize - 1) / pageSize);
        int page = Math.clamp(requestedPage, 0, pages - 1);
        eligible.stream().skip((long) page * pageSize).limit(pageSize).forEach(other -> {
            if (realm == null) add(options, Action.INVITE, other.id(), other.revision(), t("invite", other.name()));
            else add(options, Action.INVITE_MEMBER, other.id(), realm.revision(), t("invite_member", other.name()));
        });
        return new ContactPage(page, pages);
    }

    static String saveCharter(ServerPlayer actor, UUID village, int contactPage, Option option, String name) {
        if (!LivingKingdomsState.validName(name)) return "screen.village-quest.building.name_invalid";
        var world = actor.level();
        var state = LivingKingdomsState.get(world.getServer());
        var meeting = state.compacts().meetingAt(village).orElse(null);
        if (meeting == null || !meeting.met() || !meeting.id().equals(option.target()))
            return "screen.village-quest.compacts.meeting_required";
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        if (!CrownCompactsProgress.canSelect(data, state.compacts(), village))
            return "screen.village-quest.compacts.charter_conflict";
        long current = state.compacts().charterAt(village).map(CrownCompacts.Charter::revision).orElse(-1L);
        if (option.revision() != current) return "screen.village-quest.compacts.action_changed";
        return act(actor, village, contactPage, option, name)
                ? "screen.village-quest.compacts.saved" : "screen.village-quest.compacts.charter_conflict";
    }

    static boolean act(ServerPlayer actor, UUID village, int contactPage, Option option, String name) {
        if (!(actor.level() instanceof ServerLevel world)
                || de.quest.shrine.VillageIntroRequestService.blocksActions(world, actor.getUUID())) return false;
        var state = LivingKingdomsState.get(world.getServer());
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        var projects = quests.kingdomProjects();
        var network = LivingVillageNetworkState.get(world.getServer());
        var council = NativeCompactMeetings.council(world, actor, state, village);
        var connections = option.action() == Action.ROAD_TRADE ? KingdomRouteConnections.read(world.getServer())
                : List.<KingdomRouteConnections.Connection>of();
        if (council == null
                || !state.canManageVillage(actor.getUUID(), village) && option.action() != Action.SIGN_MOTION
                || !view(state, data, actor.getUUID(), village, contactPage, projects, connections, network).options().contains(option)) return false;
        var compacts = state.compacts();
        var charter = compacts.charter(option.target()).orElse(null);
        var meeting = compacts.meetingAt(village).orElse(null);
        var memberRealm = compacts.kingdomFor(village).orElse(null);
        var motion = memberRealm == null
                ? compacts.invitations(village).stream().filter(entry -> entry.id().equals(option.target())).findFirst().orElse(null)
                : compacts.motion(memberRealm.id()).filter(entry -> entry.id().equals(option.target())).orElse(null);
        return switch (option.action()) {
            case INVITE -> CrownCompactsProgress.select(world, actor, village)
                    && NativeCompactMeetings.invite(actor, village, option.target());
            case MEET -> {
                if (!CrownCompactsProgress.select(world, actor, village)
                        || !NativeCompactMeetings.meet(actor, village, option.target())) yield false;
                CrownCompactsProgress.recordMeeting(world, actor, village);
                yield true;
            }
            case CANCEL -> NativeCompactMeetings.cancel(actor, village, option.target());
            case WITHDRAW_CHARTER -> {
                if (!NativeCompactMeetings.cancel(actor, village, option.target())) yield false;
                if (CrownCompactsProgress.clearMeeting(data, village)) QuestState.get(world.getServer()).setDirty();
                yield true;
            }
            case EDIT_CHARTER -> {
                if (meeting == null || !meeting.met()) yield false;
                var draft = compacts.propose(actor.getUUID(), village, meeting.partner(), name, option.emblem());
                draft.ifPresent(updated -> actor.sendSystemMessage(t("charter_ready", updated.name(), emblem(updated.emblem()))));
                yield draft.isPresent();
            }
            case SIGN -> accepted(compacts.approve(option.target(), option.revision(), village, actor.getUUID()));
            case SIGN_NPC -> charter != null && meeting != null
                    && accepted(compacts.approveGenerated(charter.id(), option.revision(), charter.partner(), meeting.visitor()));
            case FOUND -> {
                if (!accepted(compacts.found(option.target(), option.revision(), actor.getUUID()))) yield false;
                compacts.kingdom(option.target()).ifPresent(realm -> CrownCompactsProgress.recordCharter(world, actor, realm));
                yield true;
            }
            case RESUME, CONFIRM_RECAP -> {
                var realm = compacts.kingdom(option.target()).orElseThrow();
                yield CrownCompactsProgress.recordCharter(world, actor, realm);
            }
            case RECAP -> {
                var realm = compacts.kingdom(option.target()).orElseThrow();
                if (!CrownCompactsProgress.beginRecap(data, realm)) yield false;
                QuestState.get(world.getServer()).setDirty();
                actor.sendSystemMessage(t("recap_record", realm.name(), CrownCompactsRoad.outcome(realm.outcome())));
                yield true;
            }
            case WAYPOST, CHECK_MANIFEST, BLAME_COURIER, SHARED_RECEIPT, CLOSE_POST, RELIEF, DEFENCE -> {
                var realm = compacts.kingdom(option.target()).orElseThrow();
                yield switch (option.action()) {
                    case WAYPOST -> CrownCompactsRoad.investigate(world, actor, state, realm);
                    case CHECK_MANIFEST -> CrownCompactsRoad.answer(world, actor, state, realm, false, true);
                    case BLAME_COURIER -> CrownCompactsRoad.answer(world, actor, state, realm, false, false);
                    case SHARED_RECEIPT -> CrownCompactsRoad.answer(world, actor, state, realm, true, true);
                    case CLOSE_POST -> CrownCompactsRoad.answer(world, actor, state, realm, true, false);
                    case RELIEF -> CrownCompactsRoad.prepareRelief(world, actor);
                    case DEFENCE -> CrownCompactsRoad.prepareDefence(world, actor, state, realm);
                    default -> false;
                };
            }
            case CALL_CORONATION -> {
                var realm = compacts.kingdom(option.target()).orElseThrow();
                var partner = realm.members().stream().filter(member -> !member.equals(village)).findFirst().orElse(null);
                yield partner != null && NativeCompactMeetings.invite(actor, village, partner);
            }
            case CROWN, SKIP_CROWN -> NativeCompactMeetings.crown(actor, village, option.target(), option.action() == Action.SKIP_CROWN);
            case INVITE_MEMBER -> memberRealm != null && compacts.proposeMotion(actor.getUUID(), village, memberRealm.id(),
                    option.revision(), CrownCompacts.MotionKind.JOIN, option.target()).isPresent();
            case PROPOSE_SEAT -> memberRealm != null && compacts.proposeMotion(actor.getUUID(), village, memberRealm.id(),
                    option.revision(), CrownCompacts.MotionKind.MOVE_SEAT, village).isPresent();
            case SIGN_MOTION, NPC_MOTION -> motion != null && accepted(compacts.signMotion(actor.getUUID(),
                    option.subject() == null ? village : option.subject(), motion.realm(), motion.id(),
                    option.action() == Action.NPC_MOTION));
            case CANCEL_MOTION -> motion != null && compacts.withdrawMotion(actor.getUUID(), village, motion.realm(), motion.id());
            case RATIFY_MOTION -> motion != null && ratify(world, actor, state, village, motion);
            case LEAVE -> memberRealm != null && memberRealm.name().equals(name.strip())
                    && accepted(compacts.leave(actor.getUUID(), memberRealm.id(), village, option.revision()));
            case CLAIM_REWARDS -> CrownCompactsRewards.claim(world, actor, option.target());
            case PROPOSE_ROAD, PROPOSE_KNOWLEDGE, PROPOSE_PEACE, PROPOSE_SUPPLY, CONFIRM_PROJECT, CANCEL_PROJECT -> {
                if (memberRealm == null) yield false;
                boolean saved = switch (option.action()) {
                    case PROPOSE_ROAD, PROPOSE_KNOWLEDGE, PROPOSE_PEACE -> projects.propose(state, memberRealm, actor.getUUID(), village,
                            KingdomProjects.Pair.of(village, option.target()), projectKind(option.action()), option.revision());
                    case PROPOSE_SUPPLY -> projects.proposeSupply(state, memberRealm, actor.getUUID(), village,
                            KingdomProjectSupply.shortage(state, network, option.target()), option.revision());
                    case CONFIRM_PROJECT -> projects.confirm(state, memberRealm, actor.getUUID(), village, option.subject(),
                            option.target(), option.revision());
                    case CANCEL_PROJECT -> projects.cancel(state, memberRealm, actor.getUUID(), village,
                            option.target(), option.revision());
                    default -> false;
                };
                if (saved) quests.setDirty();
                yield saved;
            }
            case ROAD_TRADE -> KingdomDiplomacyService.offerRoadTrade(actor, state, data, village, option.target());
            case INVITE_CONSENT -> memberRealm != null && NativeCompactMeetings.inviteConsent(world, actor, state,
                    projects, memberRealm, village, option.subject(), option.target(), option.revision());
            case MEET_CONSENT -> memberRealm != null && NativeCompactMeetings.finishConsent(world, actor, state,
                    quests, memberRealm, village, option.target(), option.revision());
            case STUDY_ARCHIVE -> KingdomProjectKnowledge.copyArchive(world, actor, village, council.id());
            case AGENDA_TRADE, AGENDA_SUPPLY, AGENDA_PEACE, CONFIRM_AGENDA, WITHDRAW_AGENDA -> {
                if (memberRealm == null) yield false;
                boolean saved = switch (option.action()) {
                    case AGENDA_TRADE, AGENDA_SUPPLY, AGENDA_PEACE -> projects.proposeAgenda(state, memberRealm, actor.getUUID(),
                            village, agendaChoice(option.action()), option.revision());
                    case CONFIRM_AGENDA -> projects.confirmAgenda(state, memberRealm, actor.getUUID(), village, option.subject(),
                            option.target(), option.revision());
                    case WITHDRAW_AGENDA -> projects.withdrawAgenda(state, memberRealm, actor.getUUID(), village,
                            option.target(), option.revision());
                    default -> false;
                };
                if (saved) quests.setDirty();
                yield saved;
            }
        };
    }

    private static KingdomProjects.Kind projectKind(Action action) {
        return switch (action) {
            case PROPOSE_ROAD -> KingdomProjects.Kind.ROAD;
            case PROPOSE_KNOWLEDGE -> KingdomProjects.Kind.KNOWLEDGE;
            case PROPOSE_PEACE -> KingdomProjects.Kind.PEACE;
            case PROPOSE_SUPPLY -> KingdomProjects.Kind.SUPPLY;
            default -> throw new IllegalArgumentException("Not a project offer");
        };
    }

    private static KingdomProjects.Agenda agendaChoice(Action action) {
        return switch (action) {
            case AGENDA_TRADE -> KingdomProjects.Agenda.TRADE;
            case AGENDA_SUPPLY -> KingdomProjects.Agenda.SUPPLY;
            case AGENDA_PEACE -> KingdomProjects.Agenda.PEACE;
            default -> throw new IllegalArgumentException("Not an agenda choice");
        };
    }

    static Component agendaLabel(KingdomProjects.Agenda agenda) {
        return t("project.agenda." + agenda.name().toLowerCase(Locale.ROOT));
    }

    private static boolean ratify(ServerLevel world, ServerPlayer actor, LivingKingdomsState state,
                                  UUID village, CrownCompacts.Motion motion) {
        var leader = motion.kind() == CrownCompacts.MotionKind.MOVE_SEAT
                ? NativeCompactMeetings.localLeader(world, actor, state, village) : null;
        if (motion.kind() == CrownCompacts.MotionKind.MOVE_SEAT && leader == null) {
            actor.sendSystemMessage(t("seat_leader_wait"));
            return false;
        }
        if (!accepted(state.compacts().ratifyMotion(actor.getUUID(), village, motion.realm(), motion.id()))) return false;
        if (leader != null) {
            KingdomNpcService.available(world, leader).ifPresent(leader::refreshAppearance);
            actor.sendSystemMessage(t("seat_ceremony", leader.getDisplayName(), state.village(village).orElseThrow().name()));
        }
        return true;
    }

    private static void crownCouncil(LivingKingdomsState state, PlayerQuestData data, UUID actor, UUID village,
                                     CrownCompacts.Realm realm, boolean manager, List<LivingKingdomsState.VillageView> known,
                                     java.util.Set<UUID> visible, List<Component> lines, List<Option> options,
                                     KingdomProjects projects, List<KingdomRouteConnections.Connection> connections,
                                     LivingVillageNetworkState network) {
        var compacts = state.compacts();
        if (visible.contains(realm.seat())) {
            state.people().staff(realm.seat(), KingdomPersonRegistry.Role.LEADER).ifPresent(person ->
                    lines.add(t("sovereign", sovereign(person))));
        }
        if (realm.members().size() < 2 || !realm.members().contains(realm.seat())) lines.add(t("paused"));
        projects(state, actor, village, realm, manager, visible, known, lines, options, projects, connections, network);
        if (manager) npcConsent(state, actor, village, realm, projects, network, lines, options);
        addMembers(state, realm, visible, lines);
        var motion = compacts.motion(realm.id()).orElse(null);
        if (manager) {
            add(options, Action.LEAVE, realm.id(), realm.revision(), t("leave", realm.name()));
            if (!realm.seat().equals(village) && (motion == null || motion.kind() == CrownCompacts.MotionKind.JOIN))
                add(options, Action.PROPOSE_SEAT, realm.id(), realm.revision(), t("propose_seat"));
        }
        if (motion != null) {
            var required = compacts.required(realm, motion);
            lines.add(t(motion.kind() == CrownCompacts.MotionKind.JOIN ? "join_pending" : "move_pending",
                    required.stream().filter(member -> compacts.approved(motion, member)).count(), required.size()));
        }
        known.stream().filter(town -> connections.stream().anyMatch(route -> route.owner().equals(actor)
                    && route.joins(village, town.id()))
                || java.util.Arrays.stream(KingdomDiplomacy.Type.values()).anyMatch(type ->
                    state.diplomacy().between(village, town.id(), type)
                        .filter(deal -> deal.status() == KingdomDiplomacy.Status.SIGNED).isPresent()))
                .limit(Math.max(0, 24 - lines.size())).forEach(town -> lines.add(t("known_link", town.name())));
        if (motion == null) return;
        var required = compacts.required(realm, motion);
        UUID host = motion.kind() == CrownCompacts.MotionKind.JOIN ? realm.seat() : motion.target();
        if (manager && required.contains(village)) add(options, Action.SIGN_MOTION, motion.id(), motion.revision(), t("sign_motion"));
        if (host.equals(village) && motion.kind() == CrownCompacts.MotionKind.MOVE_SEAT) {
            required.stream().filter(member -> !member.equals(village) && state.canManageVillage(actor, member))
                    .forEach(member -> state.village(member).ifPresent(town -> options.add(new Option(Action.SIGN_MOTION,
                            motion.id(), motion.revision(), null, member, t("sign_for_member", town.name())))));
        }
        if (manager && host.equals(village)) {
            for (UUID member : required) if (!member.equals(host) && !compacts.approved(motion, member) && visible.contains(member)) {
                state.village(member).filter(town -> town.origin() == LivingKingdomsState.Origin.GENERATED && town.delegates().isEmpty())
                        .ifPresent(town -> options.add(new Option(Action.NPC_MOTION, motion.id(), motion.revision(),
                                null, member, t("ask_motion", town.name()))));
            }
            if (required.stream().allMatch(member -> compacts.approved(motion, member)))
                add(options, Action.RATIFY_MOTION, motion.id(), motion.revision(),
                        t(motion.kind() == CrownCompacts.MotionKind.JOIN ? "ratify_join" : "ratify_seat"));
            add(options, Action.CANCEL_MOTION, motion.id(), motion.revision(), t("cancel_motion"));
        }
    }

    private static void npcConsent(LivingKingdomsState state, UUID actor, UUID council, CrownCompacts.Realm realm,
                                   KingdomProjects projects, LivingVillageNetworkState network, List<Component> lines,
                                   List<Option> options) {
        var project = projects.active(realm.id());
        var motion = projects.agendaMotion(state, realm);
        UUID proposal = project != null ? project.id() : motion != null ? motion.id() : null;
        boolean actionable = proposal != null && (project == null || project.kind() != KingdomProjects.Kind.SUPPLY
                || KingdomProjectSupply.stillNeeded(state, network, project.supply()));
        long revision = projects.revision(realm.id());
        var meeting = state.compacts().meetingAt(council).orElse(null);
        if (meeting != null) {
            if (meeting.consent() == null) return;
            boolean current = actionable && meeting.consent().equals(proposal)
                    && projects.canRequestNpcConsent(state, realm, actor, council, meeting.partner(), proposal, revision);
            lines.add(current ? consentDirections(state, council, meeting.partner()) : t("project.npc_stale"));
            if (options != null) {
                if (current) add(options, Action.MEET_CONSENT, meeting.id(), revision, t("project.npc_meet"));
                add(options, Action.CANCEL, meeting.id(), 0, t("project.npc_cancel"));
            }
            return;
        }
        if (!actionable) return;
        boolean hint = false;
        for (var partner : realm.members()) {
            if (!projects.canRequestNpcConsent(state, realm, actor, council, partner, proposal, revision)) continue;
            if (!hint) lines.add(t("project.npc_hint", councilLocation(state, council)));
            hint = true;
            if (options != null) options.add(new Option(Action.INVITE_CONSENT, proposal, revision, null, partner,
                    t("project.npc_invite", villageName(state, partner))));
        }
    }

    static Component consentDirections(LivingKingdomsState state, UUID host, UUID partner) {
        return t("project.npc_wait_for", villageName(state, partner), councilLocation(state, host));
    }

    static Component councilLocation(LivingKingdomsState state, UUID village) {
        var anchor = state.anchors().official(village, BuildingScanner.Role.COUNCIL).orElse(null);
        var name = villageName(state, village);
        if (anchor == null) return name;
        var pos = anchor.position();
        return t("project.council_location", name, pos.getX(), pos.getY(), pos.getZ());
    }

    private static void projects(LivingKingdomsState state, UUID actor, UUID council, CrownCompacts.Realm realm,
                                 boolean manager, java.util.Set<UUID> visible, List<LivingKingdomsState.VillageView> known,
                                 List<Component> lines, List<Option> options, KingdomProjects projects,
                                 List<KingdomRouteConnections.Connection> connections, LivingVillageNetworkState network) {
        if (projects.readOnly()) {
            lines.add(t("project.read_only"));
            return;
        }
        long revision = projects.revision(realm.id());
        var agenda = projects.agenda(realm.id());
        lines.add(t("project.agenda_current", agendaLabel(agenda)));
        var project = projects.active(realm.id());
        if (project != null && (visible.containsAll(project.pair().villages()) || manager)) {
            var pair = project.pair();
            var phase = projectStatus(state, actor, realm, project, projects, Optional.of(connections), network, lines);
            if (phase == KingdomProjects.Phase.ACTIVE && project.kind() == KingdomProjects.Kind.KNOWLEDGE
                    && projects.study(project, actor) == null && manager && pair.includes(council)
                    && KingdomProjectKnowledge.hasArchive(state, council)) {
                add(options, Action.STUDY_ARCHIVE, project.id(), revision, t("project.knowledge_copy"));
            }
            for (UUID member : pair.villages()) {
                if (phase != KingdomProjects.Phase.OBSOLETE && projects.canConfirm(state, realm, project, actor, council, member)) {
                    options.add(new Option(Action.CONFIRM_PROJECT, project.id(), revision, null, member,
                            t("project.confirm", villageName(state, member))));
                }
            }
            if (projects.canCancel(state, realm, project, actor, council))
                add(options, Action.CANCEL_PROJECT, project.id(), revision, t("project.cancel"));
        } else if (project == null && manager) {
            var offers = new ArrayList<Option>();
            for (UUID partner : realm.members()) {
                if (partner.equals(council) || !visible.contains(partner)) continue;
                var pair = KingdomProjects.Pair.of(council, partner);
                if (projects.canPropose(state, realm, actor, council, pair, KingdomProjects.Kind.ROAD)) {
                    add(offers, Action.PROPOSE_ROAD, partner, revision, t("project.propose_road", villageName(state, partner)));
                }
                if (projects.canPropose(state, realm, actor, council, pair, KingdomProjects.Kind.KNOWLEDGE)) {
                    add(offers, Action.PROPOSE_KNOWLEDGE, partner, revision, t("project.propose_knowledge", villageName(state, partner)));
                }
                if (projects.canPropose(state, realm, actor, council, pair, KingdomProjects.Kind.PEACE)) {
                    add(offers, Action.PROPOSE_PEACE, partner, revision, t("project.propose_peace", villageName(state, partner)));
                }
                var shortage = KingdomProjectSupply.shortage(state, network, partner);
                if (projects.canProposeSupply(state, realm, actor, council, shortage))
                    add(offers, Action.PROPOSE_SUPPLY, partner, revision,
                            t("project.propose_supply", villageName(state, partner), shortage.need().label()));
            }
            if (!offers.isEmpty()) {
                boolean preferred = offers.stream().anyMatch(option -> agenda.prioritizes(projectKind(option.action())));
                lines.add(t(preferred ? "project.pick" : "project.agenda_fallback"));
                offers.sort(java.util.Comparator.comparing(option -> !agenda.prioritizes(projectKind(option.action()))));
                options.addAll(offers);
            } else lines.add(t("project.no_offers"));
        } else if (project == null) {
            lines.add(t("project.manager_only"));
        } else {
            lines.add(t("project.unseen"));
        }
        if (manager) agendaOptions(state, projects, realm, actor, council, revision, lines, options);
        for (var partner : concordPartners(realm, council, visible, projects)) {
            var label = villageName(state, partner);
            var road = concordRoad(state, projects, connections, council, partner);
            lines.add(concordStatus(state, road, label));
            if (road != null && road.active() && manager && !state.diplomacy().readOnly()
                    && known.stream().anyMatch(town -> town.id().equals(partner))
                    && state.diplomacy().between(council, partner, KingdomDiplomacy.Type.TRADE).isEmpty())
                add(options, Action.ROAD_TRADE, partner, revision, t("project.trade", label));
        }
    }

    private static KingdomRouteConnections.Connection concordRoad(LivingKingdomsState state, KingdomProjects projects,
            List<KingdomRouteConnections.Connection> connections, UUID council, UUID partner) {
        return connections.stream().filter(route -> route.joins(council, partner) && projects.recognisesRoad(state, route))
                .findFirst().orElse(null);
    }

    private static Component concordStatus(LivingKingdomsState state, KingdomRouteConnections.Connection road,
                                           Component partner) {
        if (road == null) return t("project.concord_history", partner);
        return t(road.active() ? "project.concord_link" : "project.concord_paused",
                villageName(state, road.home()), villageName(state, road.destination()));
    }

    private static List<UUID> concordPartners(CrownCompacts.Realm realm, UUID council, java.util.Set<UUID> visible,
                                               KingdomProjects projects) {
        if (projects.readOnly()) return List.of();
        return realm.members().stream().filter(partner -> !partner.equals(council) && visible.contains(partner)
                && projects.completed(realm.id(), KingdomProjects.Pair.of(council, partner), KingdomProjects.Kind.ROAD)).toList();
    }

    private static KingdomProjects.Phase projectStatus(LivingKingdomsState state, UUID actor, CrownCompacts.Realm realm,
                                                        KingdomProjects.Project project, KingdomProjects projects,
                                                        Optional<List<KingdomRouteConnections.Connection>> connections,
                                                        LivingVillageNetworkState network, List<Component> lines) {
        var pair = project.pair();
        var phase = projects.phase(state, realm, project);
        if (project.kind() == KingdomProjects.Kind.SUPPLY && phase != KingdomProjects.Phase.MISSING_MEMBER
                && !KingdomProjectSupply.stillNeeded(state, network, project.supply())) phase = KingdomProjects.Phase.OBSOLETE;
        var trophy = switch (project.kind()) {
            case ROAD -> de.quest.reward.StoryReward.CONCORD_WAYSTONE;
            case KNOWLEDGE -> de.quest.reward.StoryReward.KINGDOM_CHRONICLE;
            case SUPPLY -> de.quest.reward.StoryReward.ROYAL_SUPPLY_CHEST;
            case PEACE -> de.quest.reward.StoryReward.PEACE_BANNER;
        };
        lines.add(de.quest.reward.StoryRewardService.preview(trophy));
        lines.add(t("project." + project.kind().name().toLowerCase(Locale.ROOT) + "_pair",
                villageName(state, pair.first()), villageName(state, pair.second())));
        switch (phase) {
            case ACTIVE -> {
                if (project.kind() == KingdomProjects.Kind.ROAD) {
                    lines.add(t(connections.map(routes -> routes.stream().anyMatch(route -> route.active()
                            && route.joins(pair.first(), pair.second())) ? "project.road_deliver" : "project.road_route")
                            .orElse("project.road_journal")));
                } else if (project.kind() == KingdomProjects.Kind.KNOWLEDGE) {
                    var study = projects.study(project, actor);
                    lines.add(study == null ? t("project.knowledge_visit") : t("project.knowledge_take",
                            villageName(state, pair.first().equals(study.village()) ? pair.second() : pair.first())));
                } else if (project.kind() == KingdomProjects.Kind.PEACE) lines.add(t("project.peace_mediate"));
                else {
                    var goal = project.supply();
                    lines.add(t("project.supply_deliver", goal.need().label(), villageName(state, goal.target())));
                    if (connections.map(routes -> routes.stream().noneMatch(route -> route.active()
                            && route.destination().equals(goal.target()) && pair.includes(route.home()))).orElse(false))
                        lines.add(t("project.supply_route"));
                }
            }
            case MISSING_MEMBER -> lines.add(t("project.member_left"));
            case RENEW_APPROVALS -> lines.add(t("project.renew"));
            case OBSOLETE -> lines.add(t(project.kind() == KingdomProjects.Kind.SUPPLY
                    ? "project.supply_obsolete" : "project.peace_obsolete"));
            case WAITING -> pair.villages().stream().filter(v -> !projects.approved(state, realm, project, v))
                    .forEach(v -> lines.add(t("project.waiting", villageName(state, v))));
        }
        return phase;
    }

    private static java.util.Set<UUID> visibleMembers(LivingKingdomsState state, UUID actor, UUID council,
                                                     CrownCompacts.Realm realm, List<LivingKingdomsState.VillageView> known) {
        var visible = new java.util.HashSet<UUID>();
        visible.add(council);
        known.forEach(town -> visible.add(town.id()));
        realm.members().stream().filter(member -> state.canManageVillage(actor, member)).forEach(visible::add);
        return visible;
    }

    private static void addMembers(LivingKingdomsState state, CrownCompacts.Realm realm, java.util.Set<UUID> visible,
                                   List<Component> lines) {
        for (UUID member : realm.members()) if (visible.contains(member)) state.village(member).ifPresent(town -> {
            var council = state.anchors().official(member, BuildingScanner.Role.COUNCIL).orElse(null);
            lines.add(t("member", town.name(), t(council == null ? "status_no_council"
                    : council.phase() == BuildingOperation.Phase.ACTIVE ? "status_active" : "status_inactive")));
        });
    }

    private static List<Component> chronicle(LivingKingdomsState state, CrownCompacts.Realm realm,
                                             java.util.Set<UUID> visible, KingdomProjects projects) {
        var lines = new ArrayList<Component>();
        int count = projects.completionCount(realm.id());
        if (count > 0) lines.add(t("project.lifetime", count));
        for (var completed : projects.history(realm.id()).reversed()) {
            var pair = completed.pair();
            if (!visible.containsAll(pair.villages())) continue;
            switch (completed.proof()) {
                case KingdomProjects.FreightProof ignored ->
                        lines.add(t("project.road_done", villageName(state, pair.first()), villageName(state, pair.second())));
                case KingdomProjects.KnowledgeProof note -> lines.add(KingdomProjectKnowledge.record(state, note));
                case KingdomProjects.PeaceProof ignored ->
                        lines.add(t("project.peace_done", villageName(state, pair.first()), villageName(state, pair.second())));
                case KingdomProjects.SupplyProof supplied ->
                        lines.add(t("project.supply_done", villageName(state, supplied.delivery().target()), supplied.delivery().need().label()));
            }
        }
        state.compacts().councilHistory(realm.id()).reversed().stream()
                .filter(event -> visible.contains(event.village()))
                .forEach(event -> state.village(event.village()).ifPresent(town ->
                        lines.add(t("history." + event.change().name().toLowerCase(Locale.ROOT), town.name()))));
        lines.add(t("chronicle_crowned"));
        if (realm.outcome() != null) lines.add(CrownCompactsRoad.outcome(realm.outcome()));
        lines.add(t("chronicle_founded"));
        return List.copyOf(lines);
    }

    public static List<JournalRealm> journal(ServerLevel world, UUID actor) {
        var server = world.getServer();
        var state = LivingKingdomsState.get(server);
        var quests = QuestState.get(server);
        var data = quests.getPlayerData(actor);
        if (state.compacts().readOnly() || !data.storyLanesWritable()) return List.of();
        var known = KingdomDiplomacyService.contacts(state, data, BuildingPayloads.NONE);
        var hosts = new LinkedHashMap<UUID, UUID>();
        state.compacts().kingdom(CrownCompactsProgress.kingdom(data)).filter(CrownCompacts.Realm::crowned).ifPresent(realm ->
                realm.members().stream().filter(member -> state.canManageVillage(actor, member)).findFirst()
                        .ifPresent(member -> hosts.put(realm.id(), member)));
        known.stream().sorted(java.util.Comparator.comparing(town -> !state.canManageVillage(actor, town.id())))
                .forEach(town -> state.compacts().kingdomFor(town.id()).filter(CrownCompacts.Realm::crowned)
                        .ifPresent(realm -> hosts.putIfAbsent(realm.id(), town.id())));
        if (hosts.isEmpty()) return List.of();
        var network = LivingVillageNetworkState.get(server);
        var projects = quests.kingdomProjects();
        var connections = KingdomRouteConnections.read(server);
        return hosts.entrySet().stream().limit(8).map(host -> {
            var realm = state.compacts().kingdom(host.getKey()).orElseThrow();
            var council = journalCouncil(state, realm, actor, host.getValue());
            var visible = visibleMembers(state, actor, council, realm, known);
            var lines = new ArrayList<Component>();
            lines.add(t("realm", realm.name(), emblem(realm.emblem()), realm.members().size()));
            if (projects.readOnly()) lines.add(t("project.read_only"));
            else {
                lines.add(t("project.agenda_current", agendaLabel(projects.agenda(realm.id()))));
                var project = projects.active(realm.id());
                boolean manager = state.canManageVillage(actor, council);
                if (project == null) {
                    lines.add(manager ? t("project.council_next", councilLocation(state, council)) : t("project.manager_only"));
                    var motion = projects.agendaMotion(state, realm);
                    if (manager && motion != null) lines.add(t("project.agenda_wait", agendaLabel(motion.choice())));
                } else if (visible.containsAll(project.pair().villages()) || manager) {
                    projectStatus(state, actor, realm, project, projects, Optional.empty(), network, lines);
                    if (manager) lines.add(t("project.agenda_locked"));
                } else lines.add(t("project.unseen"));
            }
            if (state.canManageVillage(actor, council)) npcConsent(state, actor, council, realm, projects, network, lines, null);
            addMembers(state, realm, visible, lines);
            for (var village : realm.members()) {
                if (!visible.contains(village)) continue;
                var town = state.village(village).orElse(null);
                if (town == null) continue;
                var supply = KingdomMarketDemandService.snapshot(state, quests, network, actor, village);
                var name = Component.literal(town.name());
                if (supply == null) lines.add(de.quest.reward.StoryRewardService.text("trade_unknown", name));
                else if (supply.condition() == de.quest.village.VillageCondition.STRAINED
                        || supply.condition() == de.quest.village.VillageCondition.CRISIS)
                    lines.add(de.quest.reward.StoryRewardService.text("trade_last_known", name, supply.need().label()));
            }
            concordPartners(realm, council, visible, projects).forEach(partner ->
                    lines.add(concordStatus(state, concordRoad(state, projects, connections, council, partner),
                            villageName(state, partner))));
            var history = new ArrayList<>(chronicle(state, realm, visible, projects));
            var legacy = de.quest.ferry.PhaseBAdventure.sharedEntry(world,realm.id());
            if (!legacy.getString().isEmpty()) history.add(legacy);
            return new JournalRealm(realm.id(), Component.literal(realm.name()), lines, history);
        }).toList();
    }

    static UUID journalCouncil(LivingKingdomsState state, CrownCompacts.Realm realm, UUID actor, UUID fallback) {
        var managed = realm.members().stream().filter(member -> state.canManageVillage(actor, member)).toList();
        return managed.stream().filter(member -> state.compacts().meetingAt(member)
                        .filter(meeting -> meeting.consent() != null).isPresent()).findFirst()
                .or(() -> managed.stream().filter(member -> state.anchors().official(member, BuildingScanner.Role.COUNCIL)
                        .filter(anchor -> anchor.phase() == BuildingOperation.Phase.ACTIVE).isPresent()).findFirst())
                .orElse(fallback);
    }

    private static void agendaOptions(LivingKingdomsState state, KingdomProjects projects, CrownCompacts.Realm realm,
                                      UUID actor, UUID council, long revision, List<Component> lines, List<Option> options) {
        if (projects.active(realm.id()) != null) {
            lines.add(t("project.agenda_locked"));
            return;
        }
        var motion = projects.agendaMotion(state, realm);
        if (motion != null) {
            lines.add(t("project.agenda_wait", agendaLabel(motion.choice())));
            for (UUID other : realm.members()) {
                if (projects.canConfirmAgenda(state, realm, actor, council, other)) {
                    options.add(new Option(Action.CONFIRM_AGENDA, motion.id(), revision, null, other,
                            t("project.agenda_confirm", villageName(state, other), agendaLabel(motion.choice()))));
                }
            }
            if (realm.seat().equals(council)) add(options, Action.WITHDRAW_AGENDA, motion.id(), revision, t("project.agenda_withdraw"));
        } else if (projects.canProposeAgenda(state, realm, actor, council)) {
            for (var choice : List.of(Action.AGENDA_TRADE, Action.AGENDA_SUPPLY, Action.AGENDA_PEACE)) {
                if (agendaChoice(choice) != projects.agenda(realm.id()))
                    add(options, choice, realm.id(), revision, t("project.agenda_propose", agendaLabel(agendaChoice(choice))));
            }
        }
    }

    static Component villageName(LivingKingdomsState state, UUID village) {
        return state.village(village).<Component>map(town -> Component.literal(town.name()))
                .orElseGet(() -> t("project.unknown_village"));
    }

    private static void road(PlayerQuestData data, LivingKingdomsState state, UUID actor, CrownCompacts.Realm realm,
                             List<Component> lines, List<Option> options) {
        if (realm.members().size() < 2) return;
        lines.add(CrownCompactsRoad.text("decision.intro"));
        lines.add(CrownCompactsRoad.objective(data, state, actor));
        add(options, Action.WAYPOST, realm.id(), realm.revision(), CrownCompactsRoad.text("find_post"));
        if (!CrownCompactsRoad.hasClues(data)) return;
        boolean agreement = CrownCompactsRoad.secondQuestion(data);
        lines.add(CrownCompactsRoad.text(agreement ? "agreement" : "evidence"));
        add(options, agreement ? Action.SHARED_RECEIPT : Action.CHECK_MANIFEST, realm.id(), realm.revision(),
                CrownCompactsRoad.text(agreement ? "share_receipt" : "check_manifest"));
        add(options, agreement ? Action.CLOSE_POST : Action.BLAME_COURIER, realm.id(), realm.revision(),
                CrownCompactsRoad.text(agreement ? "close_post" : "blame_courier"));
        if (!CrownCompactsRoad.reliefPrepared(data))
            add(options, Action.RELIEF, realm.id(), realm.revision(), CrownCompactsRoad.text("prepare_relief"));
        else lines.add(CrownCompactsRoad.text("relief_ready"));
        add(options, Action.DEFENCE, realm.id(), realm.revision(), CrownCompactsRoad.text("prepare_defence"));
    }

    private static boolean accepted(CrownCompacts.Result result) {
        return result == CrownCompacts.Result.APPLIED || result == CrownCompacts.Result.UNCHANGED;
    }
    private static void add(List<Option> options, Action action, UUID target, long revision, Component label) {
        options.add(new Option(action, target, revision, null, null, label));
    }
    public static Component emblem(CrownCompacts.Emblem emblem) {
        return t("emblem." + emblem.name().toLowerCase(Locale.ROOT));
    }
    static Component sovereign(KingdomPersonRegistry.View person) {
        return Component.translatable("entity.village-quest.compact_title." + (person.female() ? "queen" : "king"), person.displayName());
    }
    private static Component t(String key, Object... args) {
        return Component.translatable(TEXT + key, args);
    }
}
