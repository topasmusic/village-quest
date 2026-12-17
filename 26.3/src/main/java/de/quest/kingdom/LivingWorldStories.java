package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;

/** Personal local stories use canonical people. Physical trials share one short reservation per village. */
public final class LivingWorldStories {
    private static final String KEY = "kingdoms.living_world_ii.";
    private static final String TEXT = "message.village-quest.living_world_ii.";
    private static final int OPEN = 1, PROVED = 2, COMPLETE = 3;
    private static final int MAX_TRIALS = 8;
    private static final Map<MinecraftServer, Map<UUID, Trial>> TRIALS = new WeakHashMap<>();
    private record Trial(UUID actor, int generation, UUID person, UUID body, LivingWorldPlaces.Selection selection,
                         List<BlockPos> targets, int next, long expires, boolean revisit) {
        Trial advance() { return new Trial(actor, generation, person, body, selection, targets, next + 1, expires, revisit); }
    }

    private LivingWorldStories() {}

    private static String key(UUID person) { return KEY + person; }
    private static String profile(KingdomPersonRegistry.View person) { return person.role().profile.name().toLowerCase(Locale.ROOT); }
    static MutableComponent text(String suffix, Object... args) { return Component.translatable(TEXT + suffix, args); }

    static boolean actionableAtStall(ServerLevel world,ServerPlayer actor,KingdomNpcEntity npc,KingdomPersonRegistry.View person) {
        // The local delivery and its turn-in can only be chosen at Tarin's home.
        if (person==null || person.visit()!=null || !eligible(world,actor,npc,person)) return false;
        var data=QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        int step=data.getTradeRouteInt(key(person.id()));
        return step==OPEN || step==PROVED && world.getGameTime()>provedAt(data,person.id())+20;
    }

    static Component dialogueChoices(ServerLevel world, ServerPlayer actor, KingdomNpcEntity npc,
                                     KingdomPersonRegistry.View person) {
        if (!eligible(world, actor, npc, person)) return Component.empty();
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        if (!data.validProgressGeneration()) return Component.empty();
        int step = data.getTradeRouteInt(key(person.id()));
        String suffix = profile(person);
        var choices = Component.empty();
        if (step < COMPLETE && !(step == 0 && person.visit() != null)) {
            String mode = switch (step) {
                case 0 -> "offer";
                case PROVED -> "return";
                default -> data.hasTradeRouteFlag(pausedKey(person.id())) ? "continue" : "active";
            };
            choices.append(action(npc, mode + "_" + suffix, "dialogue." + mode));
        }
        choices.append(action(npc, "chat", "dialogue.chat"));
        return choices;
    }

    static void talk(ServerLevel world, ServerPlayer actor, KingdomNpcEntity npc, KingdomPersonRegistry.View person) {
        if (!eligible(world, actor, npc, person)) return;
        var state = LivingKingdomsState.get(world.getServer());
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        String key = key(person.id()), profile = profile(person);
        int step = data.getTradeRouteInt(key);
        if (!data.validProgressGeneration()) return;
        if (step == OPEN && data.hasTradeRouteFlag(pausedKey(person.id()))) {
            var prompt = text("resume_prompt");
            NpcSpeechService.privateLine(actor, npc, prompt, prompt.copy().append(action(npc, "resume", "resume_quest")));
            return;
        }
        if (step == PROVED && world.getGameTime() > provedAt(data, person.id()) + 20) {
            if (person.role() == KingdomPersonRegistry.Role.TARIN && person.visit() != null) {
                if (NpcSpeechService.topic(world, actor, npc, tarinLocation(state, world, actor, person)))
                    rememberTarin(quests, data, person);
                return;
            }
            if (NpcSpeechService.topic(world, actor, npc, text(profile + ".return"))) {
                data.setTradeRouteInt(key, COMPLETE);
                rememberTarin(quests, data, person);
                quests.setDirty();
                var reward = switch (person.role()) {
                    case NELA -> de.quest.reward.StoryReward.RECEPTION_BELL;
                    case BERA -> de.quest.reward.StoryReward.MASTER_BUILDER_HAMMER;
                    case TARIN -> de.quest.reward.StoryReward.TRADER_BOOK;
                    default -> null;
                };
                if (reward != null) de.quest.reward.StoryRewardService.awardAtTurnIn(actor,reward);
            }
            return;
        }
        if (step >= PROVED) {
            var line = text(profile + (step == COMPLETE ? ".after" : ".return_later"));
            var chat = Component.empty().append(personLabel(state, actor, person)).append(" · ").append(line);
            if (step == COMPLETE) {
                chat.append(LivingWorldReferrals.append(world, actor, npc, person, data));
                if (person.role() == KingdomPersonRegistry.Role.TARIN && privateLanding(state, data, person, world.getGameTime()) != null)
                    chat.append(action(npc, "revisit", "tarin_revisit"));
            }
            if (NpcSpeechService.privateLine(actor, npc, line, chat) && step == COMPLETE
                    && person.role() == KingdomPersonRegistry.Role.TARIN) {
                rememberTarin(quests, data, person);
                LivingWorldTrade.offer(world, actor, npc, person);
            }
            return;
        }
        var line = text(profile + (step == 0 ? ".intro" : ".open"), placeName(state, actor, person.village()));
        var chat = Component.empty().append(personLabel(state, actor, person)).append(" · ").append(line);
        if (step == 0) {
            if (person.visit() != null) return;
            chat.append(action(npc, "accept_" + profile, "dialogue.accept"))
                    .append(action(npc, "later", "dialogue.later"));
            NpcSpeechService.privateLine(actor, npc, line, chat);
            return;
        }
        switch (person.role()) {
            case NELA -> chat.append(action(npc, "storehouse", "try_storehouse")).append(action(npc, "inn", "try_inn"));
            case BERA -> chat.append(action(npc, "bay", "try_bay")).append(action(npc, "through", "try_through"));
            case TARIN -> chat.append(action(npc, "local", "try_local"))
                    .append(LivingWorldReferrals.append(world, actor, npc, person, data));
            default -> { return; }
        }
        if (NpcSpeechService.privateLine(actor, npc, line, chat)) {
            rememberTarin(quests, data, person);
        }
    }

    static Component action(KingdomNpcEntity npc, String command, String title) {
        return Component.literal(" ").append(text(title).withStyle(style -> style.withColor(0x78B8CC)
                .withClickEvent(new ClickEvent.RunCommand("/vq local_story " + npc.getUUID() + " lw2_" + command))));
    }

    static boolean command(ServerLevel world, ServerPlayer actor, KingdomNpcEntity npc, KingdomPersonRegistry.View person, String topic) {
        if (!eligible(world, actor, npc, person) || KingdomNpcService.refuses(world, actor, npc)) return false;
        var state = LivingKingdomsState.get(world.getServer());
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        if (!data.validProgressGeneration()) return false;
        if (topic.equals("lw2_later")) return true;
        if (topic.equals("lw2_chat")) {
            if (data.getTradeRouteInt(key(person.id())) == COMPLETE) talk(world, actor, npc, person);
            else NpcSpeechService.topic(world, actor, npc, text("dialogue.greeting"));
            return true;
        }
        String suffix = "_" + profile(person);
        int step = data.getTradeRouteInt(key(person.id()));
        if (topic.equals("lw2_accept" + suffix)) {
            if (person.visit() != null || !begin(data, person.id())) return false;
            quests.setDirty();
            var overworld = world.getServer().overworld();
            de.quest.quest.QuestTrackerService.enableForAcceptedQuest(overworld, actor);
            actor.sendSystemMessage(de.quest.util.Texts.acceptedTitle(text(profile(person) + ".title"),
                    net.minecraft.ChatFormatting.GOLD), false);
            talk(world, actor, npc, person);
            de.quest.quest.QuestBookHelper.refreshQuestBook(overworld, actor);
            de.quest.quest.QuestTrackerService.refresh(overworld, actor);
            return true;
        }
        if (topic.equals("lw2_offer" + suffix) && step == 0 && person.visit() == null
                || topic.equals("lw2_active" + suffix) && step == OPEN && !data.hasTradeRouteFlag(pausedKey(person.id()))
                || topic.equals("lw2_continue" + suffix) && step == OPEN && data.hasTradeRouteFlag(pausedKey(person.id()))
                || topic.equals("lw2_return" + suffix) && step == PROVED) {
            talk(world, actor, npc, person);
            return true;
        }
        if (topic.startsWith("lw2_trade_")) return LivingWorldTrade.choose(world, actor, person, topic.substring("lw2_trade_".length()));
        if (topic.equals("lw2_focus")) return LivingWorldTrade.focus(world, actor, person, data);
        if (topic.equals("lw2_resume")) {
            if (person.visit() != null || data.getTradeRouteInt(key(person.id())) != OPEN
                    || !data.hasTradeRouteFlag(pausedKey(person.id()))) return false;
            data.setTradeRouteFlag(pausedKey(person.id()), false);
            quests.setDirty();
            talk(world, actor, npc, person);
            de.quest.quest.QuestTrackerService.refresh(world.getServer().overworld(), actor);
            return true;
        }
        if (topic.startsWith("lw2_refer_")) return LivingWorldReferrals.open(world, actor, npc, person, data,
                topic.substring("lw2_refer_".length()));
        boolean revisit = topic.equals("lw2_revisit") && person.role() == KingdomPersonRegistry.Role.TARIN
                && completed(data, person.id());
        if (!revisit && (data.getTradeRouteInt(key(person.id())) != OPEN || data.hasTradeRouteFlag(pausedKey(person.id())))
                || person.visit() != null) return false;
        var layout = switch (topic) {
            case "lw2_storehouse" -> person.role() == KingdomPersonRegistry.Role.NELA ? LivingWorldPlaces.Layout.STOREHOUSE_RECEPTION : null;
            case "lw2_inn" -> person.role() == KingdomPersonRegistry.Role.NELA ? LivingWorldPlaces.Layout.INN_RECEPTION : null;
            case "lw2_bay" -> person.role() == KingdomPersonRegistry.Role.BERA ? LivingWorldPlaces.Layout.SIDE_BAY : null;
            case "lw2_through" -> person.role() == KingdomPersonRegistry.Role.BERA ? LivingWorldPlaces.Layout.THROUGH : null;
            default -> null;
        };
        boolean local = topic.equals("lw2_local") && person.role() == KingdomPersonRegistry.Role.TARIN;
        if (!local && !revisit && layout == null) return false;
        long now = world.getGameTime();
        var selections = TRIALS.computeIfAbsent(world.getServer(), ignored -> new LinkedHashMap<>());
        selections.entrySet().removeIf(entry -> now > entry.getValue().expires);
        if (selections.containsKey(person.village()) || selections.size() >= MAX_TRIALS) return tell(actor, "busy");
        var selection = revisit ? privateLanding(state, data, person, now) : local ? localHandover(state, person, now)
                : KingdomBuildingService.livingWorldSelection(actor, layout, person.village(), false);
        if (selection == null) {
            if (local || revisit) tell(actor, "tarin_no_landing");
            return false;
        }
        if (state.people().serviceRole(person, now) != selection.binding().layout().role
                && (person.role() != KingdomPersonRegistry.Role.NELA
                    || selection.geometry().approach().distSqr(npc.blockPosition()) > 256)) return tell(actor, "wrong_position");
        var selected = selection.geometry();
        var targets = new ArrayList<BlockPos>();
        targets.add(selected.approach());
        targets.add(selected.work());
        if (person.role() == KingdomPersonRegistry.Role.BERA) targets.add(selected.approach());
        selections.put(person.village(), new Trial(actor.getUUID(), data.progressGeneration(), person.id(), npc.getUUID(),
                selection, List.copyOf(targets), 0, now + 600, revisit));
        actor.sendSystemMessage(text(profile(person) + ".follow"), false);
        return true;
    }

    static LivingWorldPlaces.Selection localHandover(LivingKingdomsState state, KingdomPersonRegistry.View person, long now) {
        var role = state.people().serviceRole(person, now);
        if (role == BuildingScanner.Role.MARKET) return null;
        var reception = state.livingWorldPlaces().active(person.village(), LivingWorldPlaces.Kind.RECEPTION, now)
                .filter(place -> place.binding().layout().role == role).orElse(null);
        if (reception != null) return new LivingWorldPlaces.Selection(person.village(), reception.binding(), reception.geometry());
        var anchor = state.anchors().official(person.village(), role).orElse(null);
        if (anchor == null) return null;
        var point = anchor.position().relative(anchor.facing(), 2);
        var layout = role == BuildingScanner.Role.INN ? LivingWorldPlaces.Layout.INN_RECEPTION
                : LivingWorldPlaces.Layout.STOREHOUSE_RECEPTION;
        return LivingWorldPlaces.geometry(state, person.village(), anchor.id(), layout, point, now)
                .map(geometry -> new LivingWorldPlaces.Selection(person.village(),
                        new LivingWorldPlaces.Binding(anchor.id(), layout, point, 0), geometry)).orElse(null);
    }

    private static LivingWorldPlaces.Selection privateLanding(LivingKingdomsState state, PlayerQuestData data,
                                                              KingdomPersonRegistry.View person, long now) {
        var fields = data.getTradeRouteString(key(person.id()) + ".landing").split("/");
        if (fields.length != 3) return null;
        try {
            UUID anchor = UUID.fromString(fields[0]);
            var layout = LivingWorldPlaces.Layout.valueOf(fields[1]);
            if (layout.kind != LivingWorldPlaces.Kind.RECEPTION) return null;
            var point = BlockPos.of(Long.parseLong(fields[2]));
            return LivingWorldPlaces.geometry(state, person.village(), anchor, layout, point, now)
                    .map(geometry -> new LivingWorldPlaces.Selection(person.village(),
                            new LivingWorldPlaces.Binding(anchor, layout, point, 0), geometry)).orElse(null);
        } catch (IllegalArgumentException invalid) { return null; }
    }

    static boolean activity(ServerLevel world, KingdomNpcEntity npc, KingdomPersonRegistry.View person,
                            KingdomAnchorRegistry.AnchorView anchor, BuildingScanner.Report report, long now) {
        var server = world.getServer();
        var map = TRIALS.get(server);
        var localVillage = person.visit() == null ? person.village() : person.visit();
        var trial = map == null ? null : map.get(localVillage);
        if (trial != null && now > trial.expires) {
            map.remove(localVillage);
            trial = null;
        }
        var state = LivingKingdomsState.get(server);
        if (trial != null && trial.person.equals(person.id())) {
            var actor = server.getPlayerList().getPlayer(trial.actor);
            var quests = QuestState.get(server);
            var data = quests.getPlayersView().get(trial.actor);
            var binding = trial.selection.binding();
            var geometry = LivingWorldPlaces.geometry(state, person.village(), binding.anchor(), binding.layout(), binding.point(), now);
            if (actor == null || data == null || !data.validProgressGeneration() || data.progressGeneration() != trial.generation
                    || now > trial.expires || !trial.body.equals(npc.getUUID())
                    || actor.level() != world || !actor.isAlive() || actor.isSpectator() || actor.distanceToSqr(npc) > 256
                    || npc.isSleeping() || geometry.isEmpty() || !geometry.get().equals(trial.selection.geometry())
                    || LivingWorldPlaces.obstruction(world, trial.selection.geometry()) != null
                    || binding.layout().kind == LivingWorldPlaces.Kind.WORKPLACE && !LivingWorldPlaces.surface(world, binding.point())) {
                map.remove(person.village());
                if (actor != null && actor.level() == world) tell(actor, "paused");
                return false;
            }
            if (!anchor.id().equals(binding.anchor())) {
                var selectedFloor = state.anchors().report(binding.anchor()).orElseThrow().walkable();
                var shared = new java.util.HashSet<>(report.walkable());
                shared.addAll(selectedFloor);
                ((KingdomNpcNavigation) npc.getNavigation()).certifyFloors(shared, now);
            }
            var target = trial.targets.get(trial.next);
            if (npc.distanceToSqr(target.getX() + 0.5, target.getY(), target.getZ() + 0.5) > 1.25) {
                move(npc, target);
                return true;
            }
            if (trial.next == 1) {
                var playerPoint = playerPosition(trial.selection.geometry());
                if (actor.blockPosition().distSqr(playerPoint) > 2 || !actor.hasLineOfSight(npc)) return true;
                npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
            }
            if (trial.next + 1 < trial.targets.size()) {
                if (trial.next == 0) {
                    var spot = playerPosition(trial.selection.geometry());
                    actor.sendSystemMessage(text("trial_stand", spot.getX(), spot.getY(), spot.getZ()), false);
                }
                map.put(person.village(), trial.advance());
            }
            else {
                map.remove(person.village());
                if (trial.revisit) tell(actor, "tarin_revisited");
                else if (prove(data, person.id(), now)) {
                    if (person.role() == KingdomPersonRegistry.Role.TARIN)
                        data.setTradeRouteString(key(person.id()) + ".landing",
                                binding.anchor() + "/" + binding.layout() + "/" + binding.point().asLong());
                    quests.setDirty();
                    tell(actor, profile(person) + ".proved");
                }
            }
            return true;
        }
        return LivingWorldVillageScenes.activity(world, state, npc, person, anchor, report, now, trial != null);
    }

    private static BlockPos playerPosition(LivingWorldPlaces.Geometry place) {
        if (place.assist() != null) return place.assist();
        return place.waiting() != null ? place.waiting() : place.approach();
    }

    static boolean move(KingdomNpcEntity npc, BlockPos target) {
        var navigation = npc.getNavigation();
        if (!navigation.isDone() && navigation.getPath() != null && navigation.getPath().getTarget().equals(target))
            return true;
        return navigation.moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 0.65);
    }

    static boolean prove(PlayerQuestData data, UUID person, long now) {
        if (data.getTradeRouteInt(key(person)) != OPEN) return false;
        data.setTradeRouteInt(key(person), PROVED);
        data.setTradeRouteString(key(person) + ".proved", Long.toString(now));
        return true;
    }

    static boolean begin(PlayerQuestData data, UUID person) {
        if (data.getTradeRouteInt(key(person)) != 0) return false;
        data.setTradeRouteInt(key(person), OPEN);
        return true;
    }

    static boolean completed(PlayerQuestData data, UUID person) { return data.getTradeRouteInt(key(person)) == COMPLETE; }

    static String rewardProof(KingdomPersonRegistry people, PlayerQuestData data, KingdomPersonRegistry.Role role) {
        return data.getTradeRouteIntState().entrySet().stream()
                .filter(entry -> entry.getValue() == COMPLETE && entry.getKey().startsWith(KEY))
                .map(entry -> StoryRewardEvidence.parse(entry.getKey().substring(KEY.length())))
                .filter(java.util.Objects::nonNull)
                .filter(id -> people.person(id).filter(person -> person.role() == role).isPresent())
                .sorted().map(UUID::toString).findFirst().orElse("");
    }
    static boolean hasStory(PlayerQuestData data, UUID person) { return data.getTradeRouteInt(key(person)) > 0; }

    public static UUID noticeCandidate(ServerLevel world, PlayerQuestData data, UUID village) {
        return LivingKingdomsState.get(world.getServer()).people().staff(village, KingdomPersonRegistry.Role.TARIN)
                .map(KingdomPersonRegistry.View::id).filter(person -> data.getTradeRouteInt(key(person)) == OPEN)
                .orElse(null);
    }

    public static void finishNotice(PlayerQuestData data, UUID person, UUID transaction, long gameTime) {
        if (person != null && prove(data, person, gameTime))
            data.setTradeRouteString(key(person) + ".delivery", transaction.toString());
    }

    private static long provedAt(PlayerQuestData data, UUID person) {
        try { return Long.parseLong(data.getTradeRouteString(key(person) + ".proved")); }
        catch (NumberFormatException invalid) { return 0; }
    }

    private static String pausedKey(UUID person) { return key(person) + ".abandoned"; }

    public static boolean abandon(ServerPlayer actor, String tracker) {
        if (!tracker.startsWith("special:lw2_")) return false;
        var server = actor.level().getServer();
        var quests = QuestState.get(server);
        var data = quests.getPlayerData(actor.getUUID());
        var person = StoryRewardEvidence.parse(tracker.substring("special:lw2_".length()));
        if (person == null || !data.validProgressGeneration() || !resetAssignment(data, person)) return false;
        var trials = TRIALS.get(server);
        if (trials != null) trials.values().removeIf(trial -> trial.actor.equals(actor.getUUID()) && trial.person.equals(person));
        quests.setDirty();
        return true;
    }

    static boolean resetAssignment(PlayerQuestData data, UUID person) {
        String assignment = key(person);
        int phase = data.getTradeRouteInt(assignment);
        if (phase != OPEN && phase != PROVED) return false;
        data.setTradeRouteInt(assignment, 0);
        data.setTradeRouteString(assignment + ".proved", "");
        data.setTradeRouteString(assignment + ".delivery", "");
        data.setTradeRouteFlag(pausedKey(person), false);
        return true;
    }

    public static List<JournalActiveQuest> journal(ServerLevel world, ServerPlayer actor) {
        var state = LivingKingdomsState.get(world.getServer());
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        return data.getTradeRouteIntState().entrySet().stream().filter(entry -> entry.getKey().startsWith(KEY)
                        && entry.getValue() > 0 && entry.getValue() < COMPLETE).sorted(Map.Entry.comparingByKey())
                .map(entry -> journal(state, world, actor, entry.getKey().substring(KEY.length()), entry.getValue(),
                        data.hasTradeRouteFlag(entry.getKey() + ".abandoned")))
                .flatMap(java.util.Optional::stream).toList();
    }

    public static List<de.quest.network.JournalArchivePayload.Entry> archive(ServerLevel world,PlayerQuestData data) {
        var people=LivingKingdomsState.get(world.getServer()).people();
        var entries=new ArrayList<de.quest.network.JournalArchivePayload.Entry>();
        data.getTradeRouteIntState().entrySet().stream().filter(entry->entry.getValue()==COMPLETE && entry.getKey().startsWith(KEY))
                .sorted(Map.Entry.comparingByKey()).forEach(entry->{
                    var id=StoryRewardEvidence.parse(entry.getKey().substring(KEY.length()));
                    if(id==null) return;
                    var person=people.person(id).orElse(null);
                    if(person!=null && person.role().profile!=null)
                        entries.add(new de.quest.network.JournalArchivePayload.Entry("special:lw2_"+id,
                                Component.translatable("screen.village-quest.journal.specialist_completion",
                                        text(profile(person)+".title"),person.displayName())));
                });
        return List.copyOf(entries);
    }

    private static java.util.Optional<JournalActiveQuest> journal(LivingKingdomsState state, ServerLevel world,
                                                                 ServerPlayer actor, String id, int step, boolean paused) {
        try {
            var person = state.people().person(UUID.fromString(id)).orElse(null);
            if (person == null || person.role().profile == null) return java.util.Optional.empty();
            var profile = profile(person);
            var objective = paused ? text("dialogue.paused", personLabel(state, actor, person))
                    : text(profile + (step == OPEN ? ".objective" : ".return_later"),
                    placeName(state, actor, person.village()));
            var details = new ArrayList<Component>();
            details.add(objective);
            details.add(Component.translatable("screen.village-quest.journal.quest_giver",person.displayName()));
            var reward = switch (person.role()) {
                case NELA -> de.quest.reward.StoryReward.RECEPTION_BELL;
                case BERA -> de.quest.reward.StoryReward.MASTER_BUILDER_HAMMER;
                case TARIN -> de.quest.reward.StoryReward.TRADER_BOOK;
                default -> null;
            };
            if (reward != null) details.add(de.quest.reward.StoryRewardService.preview(reward));
            if (person.role() == KingdomPersonRegistry.Role.TARIN) details.add(tarinLocation(state, world, actor, person));
            return java.util.Optional.of(new JournalActiveQuest(
                    new TrackerEntry("special:lw2_" + id, "special", text(profile + ".title"), objective), details,
                    de.quest.network.Payloads.JournalActionPayload.ACTION_ABANDON_SPECIALIST));
        } catch (IllegalArgumentException invalid) { return java.util.Optional.empty(); }
    }

    /** One roadmap milestone per role. Per-person records remain in the active journal and archive. */
    public static List<de.quest.network.JourneyPayload.Node> journey(ServerLevel world, ServerPlayer actor,
            PlayerQuestData data, Map<String, JournalActiveQuest> quests) {
        var people = LivingKingdomsState.get(world.getServer()).people();
        var counts = new java.util.EnumMap<KingdomPersonRegistry.Role, int[]>(KingdomPersonRegistry.Role.class);
        var links = new java.util.EnumMap<KingdomPersonRegistry.Role, String>(KingdomPersonRegistry.Role.class);
        var archived = new java.util.EnumMap<KingdomPersonRegistry.Role, String>(KingdomPersonRegistry.Role.class);
        data.getTradeRouteIntState().entrySet().stream()
                .filter(entry -> entry.getKey().startsWith(KEY) && entry.getValue() >= OPEN && entry.getValue() <= COMPLETE)
                .sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                    var id = StoryRewardEvidence.parse(entry.getKey().substring(KEY.length()));
                    if (id == null) return;
                    var person = people.person(id).orElse(null);
                    if (person == null || person.role().profile == null) return;
                    var count = counts.computeIfAbsent(person.role(), ignored -> new int[4]);
                    String questId = "special:lw2_" + id;
                    if (entry.getValue() == COMPLETE) {
                        count[3]++;
                        archived.putIfAbsent(person.role(), questId);
                    } else {
                        int state = entry.getValue() == PROVED ? 2 : data.hasTradeRouteFlag(pausedKey(id)) ? 0 : 1;
                        count[state]++;
                        if (quests.containsKey(questId)) {
                            String previous = links.get(person.role());
                            if (previous == null || journeyPriority(journeyStatus(data, questId)) > journeyPriority(journeyStatus(data, previous)))
                                links.put(person.role(), questId);
                        }
                    }
                });
        var offers = offeredRoles(world, actor, data);
        var rows = new ArrayList<de.quest.network.JourneyPayload.Node>();
        for (var role : KingdomPersonRegistry.Role.values()) {
            if (role.profile == null) continue;
            String name = role.profile.name().toLowerCase(Locale.ROOT);
            var count = counts.getOrDefault(role, new int[4]);
            var status = count[3] > 0 ? de.quest.network.JourneyPayload.Status.COMPLETED
                    : count[2] > 0 ? de.quest.network.JourneyPayload.Status.READY
                    : count[1] > 0 ? de.quest.network.JourneyPayload.Status.ACTIVE
                    : count[0] > 0 ? de.quest.network.JourneyPayload.Status.PAUSED
                    : offers.contains(role) ? de.quest.network.JourneyPayload.Status.AVAILABLE
                    : de.quest.network.JourneyPayload.Status.LOCKED;
            String id = links.get(role);
            var active = id == null ? null : quests.get(id);
            var hint = active == null ? de.quest.quest.JourneyView.text("guest_contact", Component.literal(role.name().substring(0, 1) + name.substring(1)))
                    : active.entry().shortObjective().copy();
            if (count[3] > 0 || count[0] + count[1] + count[2] > 1)
                hint.append("\n").append(de.quest.quest.JourneyView.text("local_summary", count[1], count[0], count[2], count[3]));
            var row = new de.quest.network.JourneyPayload.Node(de.quest.network.JourneyPayload.Path.VILLAGE, status,
                    text(name + ".title"), hint).identified("specialist:" + name);
            if (archived.containsKey(role)) row = row.archived(archived.get(role));
            else if (active != null) row = row.link(id, -1);
            rows.add(row);
        }
        return List.copyOf(rows);
    }

    private static java.util.Set<KingdomPersonRegistry.Role> offeredRoles(ServerLevel world, ServerPlayer actor, PlayerQuestData data) {
        var offers = java.util.EnumSet.noneOf(KingdomPersonRegistry.Role.class);
        if (!data.validProgressGeneration() || actor.level() != world) return offers;
        for (var npc : world.getEntitiesOfClass(KingdomNpcEntity.class, actor.getBoundingBox().inflate(6))) {
            var person = KingdomNpcService.available(world, npc).orElse(null);
            if (person != null && person.visit() == null && data.getTradeRouteInt(key(person.id())) == 0
                    && eligible(world, actor, npc, person)) offers.add(person.role());
        }
        return offers;
    }

    public static void journeyOffers(ServerLevel world, ServerPlayer actor, PlayerQuestData data,
                                      List<de.quest.quest.JourneyOpportunityNotifier.Offer> target) {
        var roles = offeredRoles(world, actor, data);
        if (roles.isEmpty()) return;
        var known = java.util.EnumSet.noneOf(KingdomPersonRegistry.Role.class);
        var people = LivingKingdomsState.get(world.getServer()).people();
        for (var entry : data.getTradeRouteIntState().entrySet()) {
            if (entry.getValue() <= 0 || !entry.getKey().startsWith(KEY)) continue;
            var person = StoryRewardEvidence.parse(entry.getKey().substring(KEY.length()));
            if (person != null) people.person(person).ifPresent(view -> known.add(view.role()));
        }
        for (var role : roles) {
            String id = role.name().toLowerCase(Locale.ROOT);
            if (!known.contains(role)) target.add(new de.quest.quest.JourneyOpportunityNotifier.Offer("specialist." + id,
                    text(id + ".title"), de.quest.quest.JourneyView.text("guest_contact",
                    Component.literal(role.name().substring(0, 1) + id.substring(1))), true, true));
        }
    }

    private static int journeyPriority(de.quest.network.JourneyPayload.Status status) {
        return switch (status) {
            case READY -> 3;
            case ACTIVE -> 2;
            case PAUSED -> 1;
            default -> 0;
        };
    }

    public static de.quest.network.JourneyPayload.Status journeyStatus(PlayerQuestData data, String trackerId) {
        if (!trackerId.startsWith("special:lw2_")) return de.quest.network.JourneyPayload.Status.ACTIVE;
        var person = StoryRewardEvidence.parse(trackerId.substring("special:lw2_".length()));
        if (person == null) return de.quest.network.JourneyPayload.Status.ACTIVE;
        if (data.hasTradeRouteFlag(pausedKey(person))) return de.quest.network.JourneyPayload.Status.PAUSED;
        return data.getTradeRouteInt(key(person)) == PROVED ? de.quest.network.JourneyPayload.Status.READY
                : de.quest.network.JourneyPayload.Status.ACTIVE;
    }

    private static void rememberTarin(QuestState quests, PlayerQuestData data, KingdomPersonRegistry.View person) {
        if (person.role() != KingdomPersonRegistry.Role.TARIN) return;
        var observed = (person.visit() == null ? person.village() : person.visit()).toString();
        var key = key(person.id()) + ".last_seen";
        if (!observed.equals(data.getTradeRouteString(key))) {
            data.setTradeRouteString(key, observed);
            quests.setDirty();
        }
    }

    static Component tarinLocation(LivingKingdomsState state, ServerLevel world, ServerPlayer actor,
                                   KingdomPersonRegistry.View person) {
        var home = placeName(state, actor, person.village());
        var homepoint = state.anchors().official(person.village(), BuildingScanner.Role.STOREHOUSE).isPresent()
                ? text("tarin_storehouse") : text("tarin_inn");
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        var journey = state.marketTravel().journey(person.id()).orElse(null);
        if (journey == null || journey.phase() == KingdomMarketTravel.Phase.HOME)
            return text("tarin_home", home, homepoint);
        var host = placeName(state, actor, journey.host());
        if (person.body() != null && world.getEntity(person.body()) instanceof KingdomNpcEntity trader
                && KingdomNpcService.available(world, trader).filter(active -> journey.host().equals(active.visit())).isPresent()
                && world.isPositionEntityTicking(trader.blockPosition())
                && (journey.phase() == KingdomMarketTravel.Phase.STAY || journey.phase() == KingdomMarketTravel.Phase.EVENING))
            return text("tarin_confirmed", host, home, homepoint);
        var last = parseVillage(data.getTradeRouteString(key(person.id()) + ".last_seen"));
        var line = text(journey.paused() ? "tarin_paused" : journey.phase() == KingdomMarketTravel.Phase.RETURNING
                ? "tarin_returning" : "tarin_planned", host, home, homepoint);
        if (last != null && state.village(last).isPresent())
            line.append(" ").append(text("tarin_last_seen", placeName(state, actor, last)));
        return line;
    }

    private static UUID parseVillage(String saved) {
        try { return UUID.fromString(saved); }
        catch (IllegalArgumentException invalid) { return null; }
    }

    private static Component personLabel(LivingKingdomsState state, ServerPlayer actor, KingdomPersonRegistry.View person) {
        return text("person_home", person.displayName(), placeName(state, actor, person.village()));
    }

    private static Component placeName(LivingKingdomsState state, ServerPlayer actor, UUID id) {
        var village = state.village(id).orElseThrow();
        var place = village.legacyKey();
        boolean local = place.dimension().equals(actor.level().dimension().identifier().toString())
                && village.arrival().distSqr(actor.blockPosition()) <= 4096
                && actor.level().hasChunkAt(village.arrival());
        if (state.hasNamesake(village) && (local || state.canManageVillage(actor.getUUID(), id)))
            return text("namesake", village.name(), place.anchorX(), place.anchorZ());
        return Component.literal(village.name());
    }

    private static boolean eligible(ServerLevel world, ServerPlayer actor, KingdomNpcEntity npc, KingdomPersonRegistry.View person) {
        if (person == null || person.role().profile == null || !world.getServer().isSameThread() || actor.level() != world
                || actor.isSpectator() || !actor.isAlive() || actor.isRemoved() || !npc.isAlive() || npc.isSleeping()
                || npc.hurtTime > 0 || actor.distanceToSqr(npc) > 36 || !actor.hasLineOfSight(npc)
                || !world.isPositionEntityTicking(npc.blockPosition())
                || de.quest.shrine.VillageIntroRequestService.blocksActions(world, actor.getUUID())) return false;
        var state = LivingKingdomsState.get(world.getServer());
        UUID village = person.visit() == null ? person.village() : person.visit();
        return state.anchors().official(village, state.people().serviceRole(person, world.getGameTime()))
                .filter(anchor -> anchor.position().distSqr(npc.blockPosition()) <= 256
                        && state.anchors().mayContinue(anchor.id(), world.getGameTime())).isPresent();
    }

    static boolean tell(ServerPlayer actor, String key) {
        actor.sendSystemMessage(text(key), false);
        return false;
    }
}
