package de.quest.quest;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.network.Payloads;
import de.quest.pilgrim.PilgrimContractService;
import de.quest.quest.daily.DailyQuestService;
import de.quest.quest.special.SpecialQuestService;
import de.quest.quest.special.SpecialQuestStatus;
import de.quest.quest.story.StoryQuestService;
import de.quest.quest.story.StoryQuestStatus;
import de.quest.quest.weekly.WeeklyQuestService;
import de.quest.quest.weekly.WeeklyQuestStatus;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class QuestTrackerService {
    private static final String AUTO_HINT_SHOWN = "quest_tracker_auto_hint_shown";
    private static final String CLIENT_DEFAULT_APPLIED = "config.quest_tracker_default_applied.2_1_1";
    private static final Map<UUID, Long> LAST_TRACKER_REFRESH = new ConcurrentHashMap<>();
    private static final Map<UUID,List<TrackerEntry>> LAST_ENTRIES = new ConcurrentHashMap<>();

    private QuestTrackerService() {}

    private static PlayerQuestData data(ServerLevel world, UUID playerId) {
        return QuestState.get(world.getServer()).getPlayerData(playerId);
    }

    public static boolean isEnabled(ServerLevel world, UUID playerId) {
        return world != null && playerId != null && data(world, playerId).isQuestTrackerEnabled();
    }

    public static boolean setEnabled(ServerLevel world, ServerPlayer player, boolean enabled) {
        if (world == null || player == null) {
            return false;
        }
        PlayerQuestData data = data(world, player.getUUID());
        if (data.isQuestTrackerEnabled() == enabled) {
            refresh(world, player);
            return enabled;
        }
        data.setQuestTrackerEnabled(enabled);
        QuestState.get(world.getServer()).setDirty();
        if (!enabled) {
            LAST_TRACKER_REFRESH.remove(player.getUUID());
        }
        refresh(world, player);
        return enabled;
    }

    public static boolean toggle(ServerLevel world, ServerPlayer player) {
        return setEnabled(world, player, !isEnabled(world, player.getUUID()));
    }

    public static void applyClientDefault(ServerLevel world, ServerPlayer player, boolean enabledByDefault) {
        if (world == null || player == null) return;
        PlayerQuestData data = data(world, player.getUUID());
        if (data.hasMilestoneFlag(CLIENT_DEFAULT_APPLIED)) return;
        data.setMilestoneFlag(CLIENT_DEFAULT_APPLIED, true);
        data.setQuestTrackerEnabled(enabledByDefault);
        QuestState.get(world.getServer()).setDirty();
        refresh(world, player);
    }

    public static void closeTracker(ServerPlayer player) {
        if (player == null) {
            return;
        }
        LAST_TRACKER_REFRESH.remove(player.getUUID());
        LAST_ENTRIES.remove(player.getUUID());
        if (de.quest.network.ProgressionProtocol.require(player))
            ServerPlayNetworking.send(player, new Payloads.QuestTrackerPayload(false,List.of()));
    }

    public static void resetAllRuntimeState() {
        LAST_TRACKER_REFRESH.clear();
        LAST_ENTRIES.clear();
    }

    public static void handleDisconnect(UUID playerId) {
        if (playerId != null) {
            LAST_TRACKER_REFRESH.remove(playerId);
            LAST_ENTRIES.remove(playerId);
        }
    }

    public static void enableForAcceptedQuest(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return;
        }

        QuestAbandonment.closed(player.getUUID());
        PlayerQuestData data = data(world, player.getUUID());
        boolean changed = false;
        if (!data.isQuestTrackerEnabled()) {
            data.setQuestTrackerEnabled(true);
            changed = true;
        }

        boolean showHint = !data.hasMilestoneFlag(AUTO_HINT_SHOWN);
        if (showHint) {
            data.setMilestoneFlag(AUTO_HINT_SHOWN, true);
            changed = true;
        }

        if (changed) {
            QuestState.get(world.getServer()).setDirty();
        }

        if (showHint) {
            MutableComponent command = Component.literal("/vq questtracker").withStyle(ChatFormatting.AQUA);
            player.sendSystemMessage(Component.translatable("message.village-quest.questtracker.auto_enabled", command).withStyle(ChatFormatting.GRAY), false);
        }
    }

    public static void onServerTick(MinecraftServer server) {
        ServerLevel world = server.overworld();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!isEnabled(world, player.getUUID())) {
                continue;
            }
            long now = world.getGameTime();
            long last = LAST_TRACKER_REFRESH.getOrDefault(player.getUUID(), -100L);
            if ((now - last) >= 20L) {
                refresh(world, player);
            }
        }
    }

    public static void refresh(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return;
        }
        if (!de.quest.network.ProgressionProtocol.require(player)) return;
        boolean enabled=isEnabled(world,player.getUUID());
        if (!enabled) {
            LAST_ENTRIES.remove(player.getUUID());
            ServerPlayNetworking.send(player,new Payloads.QuestTrackerPayload(false,List.of()));
        } else {
            var entries=hudEntries(world,player);
            if (!entries.equals(LAST_ENTRIES.put(player.getUUID(),entries))) {
                if (entries.size()>TrackerEntry.MAX_ENTRIES) {
                    var snapshot=entries.stream().map(entry->new JournalActiveQuest(entry,List.of(),-1)).toList();
                    de.quest.network.ActiveQuestOverflowPayload.send(player,true,snapshot);
                }
                ServerPlayNetworking.send(player,new Payloads.QuestTrackerPayload(true,
                        entries.subList(0,Math.min(entries.size(),TrackerEntry.MAX_ENTRIES))));
            }
        }
        LAST_TRACKER_REFRESH.put(player.getUUID(), world.getGameTime());
    }

    private static List<TrackerEntry> hudEntries(ServerLevel world, ServerPlayer player) {
        return journalEntries(world,player).stream().map(JournalActiveQuest::entry)
                .filter(entry -> !entry.id().equals(de.quest.kingdom.InnDrawingService.TRACKER)
                        || de.quest.kingdom.InnDrawingService.active(data(world,player.getUUID())))
                .filter(entry -> !entry.id().equals("special:promise") || de.quest.kingdom.KingdomCrisisService.active(player))
                .map(entry -> new TrackerEntry(entry.id(),entry.category(),entry.title(),QuestShortObjective.hud(entry.shortObjective())))
                .toList();
    }

    public static void abandon(ServerPlayer actor, String id, UUID token) {
        var world = actor.level().getServer().overworld();
        if (!TrackerEntry.validId(id) || !de.quest.reward.StoryRewardService.canAct(actor)
                || !QuestBookHelper.isJournalOpen(actor.getUUID())
                || !data(world, actor.getUUID()).validProgressGeneration()) return;
        var quest = journalEntries(world, actor).stream().filter(row -> row.entry().id().equals(id)).findFirst().orElse(null);
        if (quest == null || !QuestAbandonment.consume(world, actor, quest, token)) {
            actor.sendSystemMessage(Component.translatable("screen.village-quest.journal.abandon.stale"),true);
            QuestBookHelper.refreshQuestBook(world, actor);
            return;
        }
        QuestAbandonment.reset(world, actor, quest);
        QuestBookHelper.refreshQuestBook(world, actor);
        refresh(world, actor);
    }

    /** One complete active snapshot for journal identities and HUD focus reconciliation. */
    public static List<JournalActiveQuest> journalEntries(ServerLevel world,ServerPlayer player) {
        var entries=new java.util.ArrayList<JournalActiveQuest>();
        DailyQuestService.QuestStatus daily = DailyQuestService.openQuestStatus(world, player.getUUID());
        boolean dailyActive = daily != null;
        Component dailyTitle = dailyActive ? daily.title() : Component.empty();
        List<Component> dailyLines = dailyActive ? List.of(daily.progressLine()) : List.of();

        WeeklyQuestStatus weekly = WeeklyQuestService.openStatus(world, player.getUUID());
        boolean weeklyActive = weekly != null;
        Component weeklyTitle = weeklyActive ? weekly.title() : Component.empty();
        List<Component> weeklyLines = weeklyActive ? weekly.lines() : List.of();

        boolean bonus=data(world,player.getUUID()).hasActiveBonusDaily();
        if(dailyActive) add(entries,QuestCompletionHistory.key(bonus?"daily:bonus":"daily",DailyQuestService.activeQuestType(world,player.getUUID())),
                "daily",dailyTitle,dailyLines,Payloads.JournalActionPayload.ACTION_CANCEL_DAILY);
        if(weeklyActive) add(entries,"weekly:"+WeeklyQuestService.activeQuestType(world,player.getUUID()).name().toLowerCase(java.util.Locale.ROOT),
                "weekly",weeklyTitle,weeklyLines,Payloads.JournalActionPayload.ACTION_CANCEL_WEEKLY);
        for(var lane:de.quest.quest.story.StoryLane.values()) {
            var arc=StoryQuestService.activeArcType(world,player.getUUID(),lane);
            if(arc==null) continue;
            var status=StoryQuestService.openStatus(world,player.getUUID(),lane);
            if(status==null) continue;
            boolean paused = StoryQuestService.isPaused(world, player.getUUID(), arc);
            var next=QuestGuidanceService.story(world,player,arc);
            Component objective=paused ? StoryQuestService.pauseText("hint")
                    : lane==de.quest.quest.story.StoryLane.KINGDOM || next.status()!=QuestGuidanceService.Status.ACTIVE
                    ?QuestShortObjective.compactAction(next.action()):StoryQuestService.currentChapter(world,player.getUUID(),arc)
                            .shortObjective(world,player.getUUID(),status.lines());
            if(!paused && arc==de.quest.quest.story.StoryArcType.ARTIFACT_JOURNEY && next.status()==QuestGuidanceService.Status.ACTIVE)
                objective=de.quest.kingdom.ArtifactJourneyService.shortObjective(data(world,player.getUUID()));
            var details=new java.util.ArrayList<Component>(); details.add(paused ? objective : next.action()); details.addAll(status.lines());
            int action = player.connection != null && ServerPlayNetworking.canSend(player, de.quest.network.JourneyPayload.ID)
                    && StoryQuestService.supportsPause(world, player.getUUID(), arc)
                    ? de.quest.network.StoryPausePayload.action(StoryQuestService.chapterIndex(world, player.getUUID(), arc), paused) : -1;
            entries.add(new JournalActiveQuest(new TrackerEntry("story:"+lane.name().toLowerCase(java.util.Locale.ROOT)+":"+arc.id(),
                    "story",status.title(),objective),details,action));
        }
        // Full instructions accompany the existing short HUD objectives.
        for(int i=0;i<entries.size();i++) {
            var entry=entries.get(i);var details=new java.util.ArrayList<Component>();
            var rewards=List.<Component>of();
            details.add(Component.translatable("screen.village-quest.journal.quest_giver",
                    Component.translatable("entity.village-quest.quest_master")));
            if(entry.entry().category().equals("daily")) {
                var type=DailyQuestService.activeQuestType(world,player.getUUID());
                details.addAll(DailyQuestService.descriptionLines(world,player.getUUID(),type,bonus));
                rewards=de.quest.questmaster.QuestMasterUiService.dailyJournalRewards(world,player.getUUID(),type,bonus);
            } else if(entry.entry().category().equals("weekly")) {
                var type=WeeklyQuestService.activeQuestType(world,player.getUUID());
                details.addAll(WeeklyQuestService.descriptionLines(world,player.getUUID(),type));
                rewards=de.quest.questmaster.QuestMasterUiService.weeklyJournalRewards(world,player.getUUID(),type);
            } else if(entry.entry().category().equals("story")) {
                for(var lane:de.quest.quest.story.StoryLane.values()) {
                    var arc=StoryQuestService.activeArcType(world,player.getUUID(),lane);
                    if(arc!=null && entry.entry().id().endsWith(":"+arc.id())) {
                        var chapter=StoryQuestService.currentChapter(world,player.getUUID(),arc);
                        if(chapter!=null) {
                            details.addAll(chapter.descriptionLines(world,player.getUUID()));
                            rewards=StoryQuestService.previewRewardLines(world,player.getUUID(),arc,chapter.buildCompletion(world,player.getUUID()));
                        }
                    }
                }
            }
            details.addAll(entry.details());
            if (!rewards.isEmpty()) {
                details.add(Component.translatable("screen.village-quest.questmaster.rewards"));
                details.addAll(rewards);
            }
            entries.set(i,new JournalActiveQuest(entry.entry(),details.subList(0,Math.min(64,details.size())),entry.cancelAction()));
        }
        entries.addAll(de.quest.guildtown.GuildTownService.journalEntries(data(world,player.getUUID())));

        PilgrimContractService.PilgrimContractStatus pilgrim = PilgrimContractService.openStatus(world, player.getUUID());
        boolean pilgrimActive = pilgrim != null;
        Component pilgrimTitle = pilgrimActive ? pilgrim.title() : Component.empty();
        List<Component> pilgrimLines = pilgrimActive ? pilgrim.lines() : List.of();

        var pilgrimDetails=new java.util.ArrayList<Component>();
        if(pilgrimActive) {
            pilgrimDetails.add(Component.translatable("screen.village-quest.journal.quest_giver",
                    Component.translatable("entity.village-quest.pilgrim")));
            pilgrimDetails.addAll(PilgrimContractService.activeDescriptionLines(world,player));
        }
        pilgrimDetails.addAll(pilgrimLines);
        if(pilgrimActive) entries.add(new JournalActiveQuest(new TrackerEntry("pilgrim:"+PilgrimContractService.activeType(data(world,player.getUUID())).name().toLowerCase(java.util.Locale.ROOT),
                "pilgrim",pilgrimTitle,PilgrimContractService.shortObjective(world,player,pilgrimLines)),pilgrimDetails,-1));
        entries.addAll(SpecialQuestService.journalEntries(world,player.getUUID()));
        entries.addAll(de.quest.ambient.EncounterQuestService.journal(player));
        entries.addAll(de.quest.caravan.TradeGuildService.journalEntries(world,player));
        entries.addAll(de.quest.guildtown.GuildTownService.sharedProjectJournalEntries(world,player.getUUID()));
        entries.addAll(de.quest.reward.StoryRewardService.journal(player));
        entries.addAll(de.quest.ferry.PhaseBAdventure.journal(player,data(world,player.getUUID())));
        entries.addAll(de.quest.hall.HallService.journal(player));
        entries.addAll(de.quest.kingdom.InnDrawingService.journal(data(world,player.getUUID())));
        entries.addAll(de.quest.ferry.FerryDiscovery.journal(data(world,player.getUUID())));
        entries.addAll(de.quest.ferry.FerryRuneAdventure.journal(world,data(world,player.getUUID())));
        entries.addAll(de.quest.kingdom.KingdomCrisisService.journal(world,player));
        entries.addAll(de.quest.kingdom.VillageMarketStoryService.journal(world,player));
        entries.addAll(de.quest.kingdom.RegionalRoadStory.journal(world,player));
        entries.addAll(de.quest.kingdom.NoticePostStory.journal(world,player));
        entries.addAll(de.quest.kingdom.RegionalSupplyStory.journal(world,player));
        entries.addAll(de.quest.kingdom.LivingWorldStories.journal(world,player));
        entries.addAll(de.quest.kingdom.RegionalMasonsStory.journal(world,player));
        var afterstories=de.quest.guildtown.GuildTownAfterstoryService.journalEntries(data(world,player.getUUID()),player);
        entries.addAll(afterstories);
        return JournalActiveQuest.checkedSnapshot(entries.stream().map(QuestTrackerService::storyRewardPreview).toList());
    }

    private static JournalActiveQuest storyRewardPreview(JournalActiveQuest quest) {
        var reward = switch (quest.entry().id()) {
            case "special:market_place" -> de.quest.reward.StoryReward.MERCHANT_SIGN;
            case "special:notice_post_story" -> de.quest.reward.StoryReward.HISTORIC_GUILD_SIGN;
            case "special:regional_road" -> de.quest.reward.StoryReward.COURIER_PAY;
            case "special:regional_supply" -> de.quest.reward.StoryReward.RAIN_PROVISIONS;
            case "special:regional_masons" -> de.quest.reward.StoryReward.MASONS_PLAQUE;
            case "special:inn_drawing" -> de.quest.reward.StoryReward.FRAMED_RUIN_DRAWING;
            case "special:expedition_master" -> de.quest.reward.StoryReward.MASTERPIECE;
            case "special:promise" -> de.quest.reward.StoryReward.PEACE_CHARTER;
            default -> null;
        };
        if (reward == null || quest.details().size() >= 61) return quest;
        var details = new java.util.ArrayList<>(quest.details());
        details.addAll(de.quest.reward.StoryRewardService.previewRows(reward));
        if (reward == de.quest.reward.StoryReward.RAIN_PROVISIONS)
            details.addAll(de.quest.reward.StoryRewardService.previewRows(de.quest.reward.StoryReward.RAIN_PROVISIONS_PAY));
        if (reward == de.quest.reward.StoryReward.MASTERPIECE)
            details.addAll(de.quest.reward.StoryRewardService.previewRows(de.quest.reward.StoryReward.MASTER_WORK_PAY));
        return new JournalActiveQuest(quest.entry(), details, quest.cancelAction());
    }

    public static void add(List<JournalActiveQuest> entries,String id,String category,Component title,List<Component> lines,int cancel) {
        entries.add(new JournalActiveQuest(new TrackerEntry(id,category,title,QuestShortObjective.current(lines)),lines,cancel));
    }
}
