package de.quest.quest;

import de.quest.caravan.TradeRouteService;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.ferry.FerryWizard;
import de.quest.ferry.PhaseBAdventure;
import de.quest.guildtown.GuildTownProgress;
import de.quest.guildtown.GuildTownService;
import de.quest.hall.HallService;
import de.quest.kingdom.LivingWorldStories;
import de.quest.kingdom.LivingKingdomsState;
import de.quest.network.JourneyPayload;
import de.quest.network.JourneyPayload.Node;
import de.quest.network.JourneyPayload.Path;
import de.quest.network.JourneyPayload.Status;
import de.quest.pilgrim.PilgrimContractService;
import de.quest.quest.daily.DailyQuestService;
import de.quest.quest.special.FriendsQuestService;
import de.quest.quest.special.RaphaelQuestService;
import de.quest.quest.special.RelicQuestProgressionService;
import de.quest.quest.special.RelicQuestStage;
import de.quest.quest.special.ShardRelicQuestService;
import de.quest.quest.special.SpecialQuestKind;
import de.quest.quest.story.StoryArcType;
import de.quest.quest.story.StoryQuestService;
import de.quest.quest.weekly.WeeklyQuestService;
import de.quest.village.VillageLifeState;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Reads existing quest, expedition and building progress for the journal. */
public final class JourneyView {
    private JourneyView() {}

    public static MutableComponent text(String key, Object... args) {
        return Component.translatable("screen.village-quest.journal.journey." + key, args);
    }

    public static JourneyPayload build(ServerLevel world, ServerPlayer player, List<JournalActiveQuest> snapshot) {
        UUID owner = player.getUUID();
        var data = QuestState.get(world.getServer()).getPlayerData(owner);
        var quests = new LinkedHashMap<String, JournalActiveQuest>();
        for (var quest : snapshot) quests.put(quest.entry().id(), quest);

        var rows = new ArrayList<Node>();
        var kingdoms = LivingKingdomsState.get(world.getServer());
        var introduction = QuestGuidanceService.villageJourney(data, kingdoms, VillageLifeState.get(world.getServer()));
        var introStatus = introduction == null ? Status.COMPLETED : switch (introduction.status()) {
            case LOCKED, RECOVERY -> Status.LOCKED;
            case READY -> Status.READY;
            default -> Status.ACTIVE;
        };
        var intro = new Node(Path.VILLAGE, introStatus, text("village_intro"),
                introduction == null ? Component.empty() : introduction.action()).identified("village:intro");
        if (introduction != null && introduction.village() != null)
            intro = intro.withRequirements(QuestGuidanceService.localTrustRequirements(data,
                    data.getTradeRouteInt("guild_intro.welcome_village") - 1, kingdoms));
        rows.add(intro);
        addRecurring(rows, quests, Path.VILLAGE, "daily", DailyQuestService.canShowDailyOffer(world, owner));
        addRecurring(rows, quests, Path.VILLAGE, "weekly", !WeeklyQuestService.isAcceptedThisWeek(world, owner)
                && !WeeklyQuestService.hasCompletedThisWeek(world, owner));

        rows.add(FerryWizard.journey(player, data, quests.get("special:ferry_wizard")));
        for (var arc : StoryArcType.questmasterArcs()) {
            if (arc != StoryArcType.FERRY_ROAD) rows.add(story(world, player, arc, quests));
        }
        rows.add(de.quest.ferry.FerryRuneAdventure.journey(data, quests.get("special:ferry_adventure")));
        rows.addAll(PhaseBAdventure.journey(player, data, quests));

        rows.add(relic(world, owner, data, quests, SpecialQuestKind.APIARIST_SMOKER, data.getApiaristSmokerQuestStage(), "apiarist_smoker").identified("special:apiarist_smoker"));
        rows.add(relic(world, owner, data, quests, SpecialQuestKind.SURVEYOR_COMPASS, data.getSurveyorCompassQuestStage(), "surveyor_compass").identified("special:surveyor_compass"));
        rows.add(relic(world, owner, data, quests, SpecialQuestKind.MERCHANT_SEAL, data.getMerchantSealQuestStage(), "merchant_seal").identified("special:merchant_seal"));
        rows.add(relic(world, owner, data, quests, SpecialQuestKind.SHEPHERD_FLUTE, data.getShepherdFluteQuestStage(), "shepherd_flute").identified("special:shepherd_flute"));
        rows.add(shardRelic(world, player, data, quests.get("special:relic")).identified("special:relic"));
        rows.add(concord(world, owner, data).identified("guild:concord"));
        addRecurring(rows, quests, Path.GUILD, "pilgrim", PilgrimContractService.canOfferContract(world, player));
        rows.addAll(personalStories(world, player, data, quests));
        rows.addAll(LivingWorldStories.journey(world, player, data, quests));
        rows.addAll(GuildTownService.journey(world, player, data, quests));
        rows.addAll(de.quest.guildtown.GuildTownAfterstoryService.journey(data, quests));
        addRecurring(rows, quests, Path.GUILD, "freight", false, "special:freight");
        addRecurring(rows, quests, Path.GUILD, "guild_project", false, "special:guild_");
        addRecurring(rows, quests, Path.VILLAGE, "encounter", false, "special:encounter");
        rows.addAll(regionalStories(world, player, data, quests));
        rows.addAll(archiveArtifacts(world, player));
        rows.addAll(HallService.journey(player));
        return new JourneyPayload(rows);
    }

    private static Node story(ServerLevel world, ServerPlayer player, StoryArcType arc, Map<String, JournalActiveQuest> quests) {
        UUID owner = player.getUUID();
        var lane = StoryQuestService.laneFor(arc);
        var path = switch (arc) {
            case LIVING_KINGDOMS, CROWNS_AND_COMPACTS -> Path.KINGDOM;
            case ARTIFACT_JOURNEY -> Path.LEGEND;
            default -> Path.VILLAGE;
        };
        var definition = StoryQuestService.definition(arc);
        String milestone = "story:" + arc.id();
        if (StoryQuestService.isCompleted(world, owner, arc)) {
            return new Node(path, Status.COMPLETED, definition.title(), Component.empty()).identified(milestone)
                    .archived("story:" + arc.id());
        }
        String id = "story:" + lane.name().toLowerCase(Locale.ROOT) + ":" + arc.id();
        var active = quests.get(id);
        if (active != null) {
            var status = StoryQuestService.isPaused(world, owner, arc) ? Status.PAUSED
                    : StoryQuestService.isReadyForClaim(world, player, arc) ? Status.READY : Status.ACTIVE;
            return new Node(path, status, definition.title(), active.entry().shortObjective(), id, -1).identified(milestone);
        }
        var requirements = StoryQuestService.acceptanceRequirements(world, player, arc);
        boolean available = requirements.block() == StoryQuestService.AcceptanceBlock.NONE;
        return new Node(path, available ? Status.AVAILABLE : Status.LOCKED,
                definition.title(), requirements.next(), available ? "questmaster" : "", -1).identified(milestone)
                .withRequirements(ProgressionRequirement.join(requirements.details()));
    }

    private static Node relic(ServerLevel world, UUID owner, PlayerQuestData data, Map<String, JournalActiveQuest> quests,
                              SpecialQuestKind kind, RelicQuestStage stage, String id) {
        var path = RelicQuestProgressionService.pathFor(kind);
        var title = Component.translatable(path.titleKey());
        if (stage == RelicQuestStage.COMPLETED) return new Node(Path.GUILD, Status.COMPLETED, title, Component.empty()).archived("special:" + id);
        var running = quests.get("special:" + id);
        if (running != null) return link(Path.GUILD, stage == RelicQuestStage.READY ? Status.READY : Status.ACTIVE, running);
        var requirements = RelicQuestProgressionService.requirements(world, owner, kind);
        var blockers = RelicQuestProgressionService.blockers(world, owner, kind);
        var missing = requirements.stream().filter(requirement -> !requirement.satisfied()).findFirst();
        boolean available = missing.isEmpty() && blockers.isEmpty();
        var hint = missing.map(ProgressionRequirement::next).orElseGet(() -> available
                ? Component.translatable("quest.village-quest.guidance.accept_story", title) : blockers.getFirst());
        var detail = new ArrayList<Component>();
        requirements.forEach(requirement -> detail.add(requirement.line()));
        detail.addAll(blockers);
        return new Node(Path.GUILD, available ? Status.AVAILABLE : Status.LOCKED, title, hint,
                available ? "questmaster" : "", -1).withRequirements(ProgressionRequirement.join(detail));
    }

    private static Node concord(ServerLevel world, UUID owner, PlayerQuestData data) {
        var title = text("concord");
        if (GuildTownProgress.finaleClaimed(data)) return new Node(Path.GUILD, Status.COMPLETED, title, Component.empty()).archived("guild:concord");
        return new Node(Path.GUILD, GuildTownService.finaleEligible(world, owner) ? Status.READY : Status.LOCKED,
                title, text("concord_progress", GuildTownProgress.completedStoryCount(data),
                GuildTownProgress.completedCommissionCount(data), TradeRouteService.routeCount(world, owner)));
    }

    private static Node shardRelic(ServerLevel world, ServerPlayer player, PlayerQuestData data, JournalActiveQuest running) {
        var title = Component.translatable("quest.village-quest.special.shards.title");
        return switch (data.getShardRelicQuestStage()) {
            case COMPLETED -> new Node(Path.GUILD, Status.COMPLETED, title, Component.empty()).archived("special:relic");
            case TRIAL_READY -> running == null ? new Node(Path.GUILD, Status.READY, title,
                    Component.translatable("quest.village-quest.guidance.claim")) : link(Path.GUILD, Status.READY, running);
            case CACHE_HUNT, TRIAL_ACTIVE -> running == null
                    ? new Node(Path.GUILD, Status.ACTIVE, title,
                    Component.translatable("screen.village-quest.questmaster.story.unavailable"))
                    : link(Path.GUILD, Status.ACTIVE, running);
            case NONE -> {
                var hint = ShardRelicQuestService.shardRequirement(player).copy();
                boolean available = ShardRelicQuestService.enoughShards(player);
                if (available && data.isPendingSpecialOffer() && data.getPendingSpecialOfferKind() != SpecialQuestKind.SHARD_RELIC) {
                    hint.append("\n").append(Component.translatable("screen.village-quest.questmaster.special.locked_other"));
                    available = false;
                } else if (available && DailyQuestService.openQuestStatus(world, player.getUUID()) != null) {
                    hint.append("\n").append(text("relic_daily"));
                    available = false;
                }
                if (available) hint.append("\n").append(Component.translatable("quest.village-quest.guidance.accept_story", title));
                yield new Node(Path.GUILD, available ? Status.AVAILABLE : Status.LOCKED, title, hint);
            }
        };
    }

    private static void addRecurring(List<Node> rows, Map<String, JournalActiveQuest> quests, Path path,
                                     String type, boolean offered) {
        addRecurring(rows, quests, path, type, offered, "");
    }

    private static void addRecurring(List<Node> rows, Map<String, JournalActiveQuest> quests, Path path,
                                     String type, boolean offered, String prefix) {
        var active = quests.values().stream().filter(quest -> prefix.isEmpty()
                ? quest.entry().category().equals(type) : quest.entry().id().startsWith(prefix)).findFirst();
        var row = active.map(quest -> link(path, Status.ACTIVE, quest)).orElseGet(
                () -> new Node(path, offered ? Status.AVAILABLE : Status.LOCKED,
                        text("repeatable." + type), text("repeatable_info." + type)));
        rows.add(row.identified("repeat:" + type).recurring());
    }

    static List<Node> personalStories(ServerLevel world, ServerPlayer player, PlayerQuestData data,
                                     Map<String, JournalActiveQuest> quests) {
        var rows = new ArrayList<Node>();
        var progress = new de.quest.quest.special.FriendsQuestProgress(data);
        var guests = List.of("lutte", "simon", "marius");
        var nearby = de.quest.quest.special.FriendsQuestUiService.nearbyGuests(world, player);
        for (int guest = 0; guest < guests.size(); guest++) {
            String who = guests.get(guest);
            var contact = de.quest.caravan.NpcNames.guest(de.quest.caravan.NpcNames.GUESTS.get(guest));
            String id = "special:friend:" + who;
            int stage = progress.stage(who);
            for (int chapter = 1; chapter <= 3; chapter++) {
                String milestone = id + ":" + chapter;
                var title = FriendsQuestService.tr(who + "." + chapter + ".title");
                boolean completed = chapter <= stage || de.quest.data.PersonalResetReceipts.friendPaid(data, who, chapter - 1);
                var running = stage + 1 == chapter ? quests.get(id) : null;
                Node row;
                if (completed) {
                    row = new Node(Path.VILLAGE, Status.COMPLETED, title, Component.empty());
                    if (chapter <= stage) row = row.archived(milestone);
                } else if (running != null) {
                    row = link(Path.VILLAGE, FriendsQuestService.ready(world, player, who) ? Status.READY : Status.ACTIVE, running);
                } else {
                    boolean current = chapter == stage + 1;
                    boolean introduced = current && (nearby.contains(guest) || stage > 0 || progress.number(who + ".met") > 0);
                    boolean forge = !who.equals("lutte") || chapter != 3
                            || StoryQuestService.isCompleted(world, player.getUUID(), StoryArcType.SILENT_FORGE);
                    boolean available = current && nearby.contains(guest) && forge;
                    var hint = forge ? text("guest_contact", contact)
                            : text("complete_story", StoryQuestService.definition(StoryArcType.SILENT_FORGE).title());
                    row = new Node(Path.VILLAGE, available ? Status.AVAILABLE : introduced ? Status.LOCKED : Status.UNKNOWN,
                            introduced ? title : text("unknown"), hint);
                }
                rows.add(row.identified(milestone));
            }
        }
        String herbs = "special:friend:simon_herbs";
        var herbsTitle = FriendsQuestService.tr("simon.herbs.title");
        var runningHerbs = quests.get(herbs);
        var herbsHint = text("guest_contact", de.quest.caravan.NpcNames.guest(de.quest.caravan.NpcNames.GUESTS.get(1)));
        Node herbsRow = runningHerbs != null
                ? link(Path.VILLAGE, FriendsQuestService.herbsReady(player) ? Status.READY : Status.ACTIVE, runningHerbs)
                : new Node(Path.VILLAGE, Status.LOCKED, text("repeatable.herbs"), herbsHint);
        rows.add(herbsRow.identified(herbs).recurring());
        rows.add(RaphaelQuestService.journey(world, player, quests.get(RaphaelQuestService.TRACKER), nearby.contains(3)));
        return List.copyOf(rows);
    }

    private static List<Node> archiveArtifacts(ServerLevel world, ServerPlayer player) {
        var rows = new ArrayList<Node>();
        for (var item : de.quest.archive.GuildArchiveService.ArchiveItem.values()) {
            // These five have their own dedicated trials, represented above.
            switch (item) {
                case STARREACH_RING, MERCHANT_SEAL, SHEPHERD_FLUTE, APIARISTS_SMOKER, SURVEYORS_COMPASS -> { continue; }
                default -> { }
            }
            boolean earned = de.quest.archive.GuildArchiveService.eligible(world, player, item);
            var title = Component.translatable(de.quest.archive.GuildArchiveService.item(item).getDescriptionId());
            rows.add(new Node(Path.GUILD, earned ? Status.COMPLETED : Status.LOCKED, title,
                    earned ? Component.empty() : text("archive_artefact")).identified("artifact:" + item.id()));
        }
        return List.copyOf(rows);
    }

    private static List<Node> regionalStories(ServerLevel world, ServerPlayer player, PlayerQuestData data,
                                             Map<String, JournalActiveQuest> quests) {
        var archive = new LinkedHashMap<String, Component>();
        for (var entry : de.quest.reward.StoryRewardService.archive(world, player, data))
            archive.put(entry.id(), entry.title());
        var titles = new LinkedHashMap<String, String>();
        titles.put("market_place", "message.village-quest.market_story.title");
        titles.put("notice_post_story", "message.village-quest.notice_post_story.title");
        titles.put("regional_road", "message.village-quest.regional_road.title");
        titles.put("regional_supply", "message.village-quest.regional_supply.title");
        titles.put("regional_masons", "message.village-quest.regional_masons.title");
        titles.put("inn_drawing", "quest.village-quest.inn_drawing.title");
        titles.put("promise", "message.village-quest.promise.title");
        var rows = new ArrayList<Node>();
        titles.forEach((key, title) -> {
            String id = "special:" + key;
            var running = quests.get(id);
            if (archive.containsKey(id)) {
                rows.add(new Node(Path.KINGDOM, Status.COMPLETED, archive.get(id), Component.empty()).identified(id).archived(id));
            } else if (running != null) {
                rows.add(link(Path.KINGDOM, Status.ACTIVE, running).identified(id));
            } else {
                String hint = switch (key) {
                    case "market_place" -> "regional_hint.market";
                    case "notice_post_story", "inn_drawing" -> "regional_hint.inn";
                    case "regional_road", "regional_supply" -> "regional_hint.storehouse";
                    case "regional_masons" -> "regional_hint.masons";
                    case "promise" -> "regional_hint.council";
                    default -> throw new IllegalStateException("Unknown Journey contact " + key);
                };
                rows.add(new Node(Path.KINGDOM, Status.LOCKED, Component.translatable(title),
                        text(hint)).identified(id));
            }
        });
        return List.copyOf(rows);
    }

    private static Node link(Path path, Status status, JournalActiveQuest quest) {
        return new Node(path, status, quest.entry().title(), quest.entry().shortObjective(), quest.entry().id(), -1);
    }
}
