package de.quest.quest;

import de.quest.network.Payloads;
import de.quest.network.Payloads.JournalPayload;
import de.quest.economy.CurrencyService;
import de.quest.pilgrim.PilgrimContractService;
import de.quest.registry.ModItems;
import de.quest.quest.daily.DailyQuestService;
import de.quest.quest.special.SpecialQuestService;
import de.quest.quest.special.SpecialQuestStatus;
import de.quest.quest.story.StoryQuestService;
import de.quest.quest.story.StoryQuestStatus;
import de.quest.quest.story.VillageProjectService;
import de.quest.quest.story.VillageProjectType;
import de.quest.quest.weekly.WeeklyQuestService;
import de.quest.quest.weekly.WeeklyQuestStatus;
import de.quest.questmaster.QuestMasterUiService;
import de.quest.reputation.ReputationService;
import de.quest.shrine.VillageBondService;
import de.quest.shrine.VillageWelcomeService;
import de.quest.village.LivingVillageNetworkState;
import de.quest.village.LivingVillageNetworkService;
import de.quest.config.VillageQuestServerConfig;
import de.quest.guild.VillageGuildService;
import de.quest.guildtown.GuildTownService;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

public final class QuestBookHelper {
    private static final Set<UUID> JOURNAL_ENABLED = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Long> LAST_JOURNAL_REFRESH = new ConcurrentHashMap<>();

    private QuestBookHelper() {}

    private static JournalPayload buildPayload(ServerLevel world, ServerPlayer player, int action,List<JournalActiveQuest> quests) {
        UUID pid = player.getUUID();

        DailyQuestService.QuestStatus daily = DailyQuestService.openQuestStatus(world, pid);
        boolean dailyActive = daily != null;
        Component dailyTitle = dailyActive ? daily.title() : Component.empty();
        Component dailyProgress = dailyActive ? daily.progressLine() : Component.empty();
        WeeklyQuestStatus weekly = WeeklyQuestService.openStatus(world, pid);
        boolean weeklyActive = weekly != null;
        Component weeklyTitle = weeklyActive ? weekly.title() : Component.empty();
        Component weeklyProgress = weeklyActive
                ? de.quest.reward.VanillaRewardService.joinLines(weekly.lines())
                : Component.empty();
        if(!dailyActive && DailyQuestService.hasCompletedToday(world,pid)) {
            dailyTitle=Component.translatable("screen.village-quest.questmaster.daily.completed_today");
            dailyProgress=Component.translatable("screen.village-quest.questmaster.daily.next_reset",
                    de.quest.util.QuestCalendarService.remaining(false));
        }
        if(!weeklyActive && WeeklyQuestService.hasCompletedThisWeek(world,pid)) {
            weeklyTitle=Component.translatable("screen.village-quest.questmaster.weekly.completed");
            weeklyProgress=Component.translatable("screen.village-quest.questmaster.weekly.next_reset_in",
                    de.quest.util.QuestCalendarService.remaining(true));
        }
        StoryQuestStatus story = StoryQuestService.openStatus(world, pid);
        boolean storyActive = story != null;
        Component storyTitle = storyActive ? story.title() : Component.empty();
        Component storyProgress = storyActive
                ? de.quest.reward.VanillaRewardService.joinLines(story.lines())
                : Component.empty();
        if (!storyActive && !de.quest.questmaster.QuestMasterProgressionService.isStoryCategoryUnlocked(world,pid)) {
            storyTitle=StoryQuestService.definition(de.quest.quest.story.StoryArcType.FAILING_HARVEST).title();
            storyProgress=QuestGuidanceService.firstStory().action();
        }
        PilgrimContractService.PilgrimContractStatus pilgrim = PilgrimContractService.openStatus(world, pid);
        boolean pilgrimActive = pilgrim != null;
        Component pilgrimTitle = pilgrimActive ? pilgrim.title() : Component.empty();
        Component pilgrimProgress = pilgrimActive
                ? de.quest.reward.VanillaRewardService.joinLines(pilgrim.lines())
                : Component.empty();
        SpecialQuestStatus special = SpecialQuestService.openStatus(world, pid);
        boolean specialActive = special != null;
        Component specialTitle = specialActive ? special.title() : Component.empty();
        Component specialProgress = specialActive
                ? de.quest.reward.VanillaRewardService.joinLines(special.lines())
                : Component.empty();

        int total = DailyQuestService.getDailyQuestCount()
                + WeeklyQuestService.getWeeklyQuestCount()
                + StoryQuestService.getStoryArcCount()
                + SpecialQuestService.TOTAL_SPECIAL_QUESTS;
        int discovered = (DailyQuestService.hasDiscoveredDaily(world, pid) ? 1 : 0)
                + WeeklyQuestService.discoveredCount(world, pid)
                + StoryQuestService.discoveredCount(world, pid)
                + SpecialQuestService.discoveredCount(world, pid);
        int completed = (DailyQuestService.isDailyCompleted(world, pid) ? 1 : 0)
                + WeeklyQuestService.completedCount(world, pid)
                + StoryQuestService.completedCount(world, pid)
                + SpecialQuestService.completedCount(world, pid);
        int active = (DailyQuestService.isDailyActive(world, pid) ? 1 : 0)
                + WeeklyQuestService.activeCount(world, pid)
                + StoryQuestService.activeCount(world, pid)
                + (pilgrimActive ? 1 : 0)
                + SpecialQuestService.activeCount(world, pid);
        long currencyBalance = CurrencyService.getBalance(world, pid);
        int farmingReputation = ReputationService.get(world, pid, ReputationService.ReputationTrack.FARMING);
        int craftingReputation = ReputationService.get(world, pid, ReputationService.ReputationTrack.CRAFTING);
        int animalReputation = ReputationService.get(world, pid, ReputationService.ReputationTrack.ANIMALS);
        int tradeReputation = ReputationService.get(world, pid, ReputationService.ReputationTrack.TRADE);
        int monsterReputation = ReputationService.get(world, pid, ReputationService.ReputationTrack.MONSTER_HUNTING);
        boolean hasStarreachRing = hasInventoryItem(player, ModItems.STARREACH_RING);
        boolean hasMerchantSeal = hasInventoryItem(player, ModItems.MERCHANT_SEAL);
        boolean hasShepherdFlute = hasInventoryItem(player, ModItems.SHEPHERD_FLUTE);
        boolean hasApiaristSmoker = hasInventoryItem(player, ModItems.APIARISTS_SMOKER);
        boolean hasSurveyorCompass = hasInventoryItem(player, ModItems.SURVEYORS_COMPASS);
        boolean hasCaravanLedger = hasInventoryItem(player, ModItems.CARAVAN_LEDGER);
        boolean hasVillageLedgerProject = VillageProjectService.isUnlocked(world, pid, VillageProjectType.VILLAGE_LEDGER);
        boolean hasApiaryCharterProject = VillageProjectService.isUnlocked(world, pid, VillageProjectType.APIARY_CHARTER);
        boolean hasForgeCharterProject = VillageProjectService.isUnlocked(world, pid, VillageProjectType.FORGE_CHARTER);
        boolean hasMarketCharterProject = VillageProjectService.isUnlocked(world, pid, VillageProjectType.MARKET_CHARTER);
        boolean hasPastureCharterProject = VillageProjectService.isUnlocked(world, pid, VillageProjectType.PASTURE_CHARTER);
        boolean hasWatchBellProject = VillageProjectService.isUnlocked(world, pid, VillageProjectType.WATCH_BELL);
        boolean hasCaravanYardProject = VillageProjectService.isUnlocked(world, pid, VillageProjectType.CARAVAN_YARD);
        boolean hasWayshrineNetworkProject = VillageProjectService.isUnlocked(world, pid, VillageProjectType.WAYSHRINE_NETWORK);
        LivingVillageNetworkState.NetworkSnapshot networkProgress =
                LivingVillageNetworkState.get(world.getServer()).network(pid);
        List<VillageBondService.VillageBondView> networkVillages = VillageBondService.villages(world, pid);
        Payloads.NetworkSummaryData networkSummary = new Payloads.NetworkSummaryData(
                networkProgress.rank(),
                networkProgress.renown(),
                networkProgress.nextRankThreshold(),
                LivingVillageNetworkService.honorLabel(networkProgress.rank()),
                networkProgress.specialization().label(),
                Component.translatable("text.village-quest.adventure_profile."
                        + VillageQuestServerConfig.get().adventureProfile().name().toLowerCase(Locale.ROOT)));
        var social = de.quest.data.QuestState.get(world.getServer()).getPlayerData(pid).socialReputation();
        String socialDimension = world.dimension().identifier().toString();
        List<Payloads.NetworkVillageData> networkVillageData = networkVillages.stream()
                .map(village -> new Payloads.NetworkVillageData(
                        village.index(),
                        de.quest.kingdom.KingdomVillageService.identityLabel(world, village.x(), village.z(), village.type().label()),
                        village.level().label(),
                        village.network().condition().label(),
                        village.network().condition().key(),
                        village.network().need().label(),
                        village.network().support(),
                        village.network().energyProgress(),
                        social.localTrust(new de.quest.village.VillageLifeState.VillageKey(socialDimension, village.x(), village.z())),
                        de.quest.reputation.SocialReputationService.enabled() && social.activeCase() != null
                                && social.activeCase().affected().contains(new de.quest.village.VillageLifeState.VillageKey(socialDimension, village.x(), village.z())),
                        de.quest.kingdom.LivingKingdomsState.get(world.getServer()).byLegacy(
                                new de.quest.village.VillageLifeState.VillageKey(socialDimension,village.x(),village.z()))
                                .map(de.quest.kingdom.LivingKingdomsState.VillageView::id).orElse(de.quest.network.BuildingPayloads.NONE),
                        de.quest.kingdom.KingdomVillageService.lastKnown(world,village.x(),village.z()),
                        de.quest.kingdom.KingdomVillageService.journalStats(world,pid,village.x(),village.z()),
                        de.quest.reputation.VillageRelationship.project(de.quest.data.QuestState.get(world.getServer()).getPlayerData(pid), village.index(),
                                new de.quest.village.VillageLifeState.VillageKey(socialDimension,village.x(),village.z()),pid,
                                de.quest.kingdom.LivingKingdomsState.get(world.getServer()),de.quest.reputation.SocialReputationService.enabled())))
                .toList();
        List<Component> networkGuildLines = new java.util.ArrayList<>(VillageGuildService.statusLines(world, pid));
        networkGuildLines.add(Component.translatable("message.village-quest.kingdom.attack_warning.rules"));
        networkGuildLines.addAll(1, de.quest.kingdom.KingdomProjectKnowledge.journal(world, pid));
        networkGuildLines.addAll(de.quest.kingdom.KingdomVillageService.guestArrivals(world,pid));
        var artifactData=de.quest.data.QuestState.get(world.getServer()).getPlayerData(pid);
        if(artifactData.hasMilestoneFlag(de.quest.kingdom.ArtifactJourneyProgress.PREFIX+"finale")) {
            networkGuildLines.add(Component.translatable("quest.village-quest.story.artifact_journey.title_earned"));
            networkGuildLines.add(Component.translatable(de.quest.kingdom.ArtifactJourneyProgress.choice(artifactData)==1
                    ?"quest.village-quest.story.artifact_journey.epilogue_reserve":"quest.village-quest.story.artifact_journey.epilogue_road"));
        }
        VillageBondService.VillageBondView priorityVillage = networkVillages.stream()
                .min(Comparator.comparingInt(village -> village.network().support())).orElse(null);
        Component introductionNextAction = VillageWelcomeService.journalNextAction(world, pid);
        if (introductionNextAction.getString().isBlank()
                && StoryQuestService.activeArcType(world,pid,de.quest.quest.story.StoryLane.KINGDOM)!=null)
            introductionNextAction=QuestGuidanceService.story(world,player,de.quest.quest.story.StoryArcType.LIVING_KINGDOMS).action();
        Component guildTownNextAction = GuildTownService.journalNextAction(world, pid);
        Component networkNextAction = !introductionNextAction.getString().isBlank()
                ? introductionNextAction
                : !guildTownNextAction.getString().isBlank()
                        ? guildTownNextAction
                : priorityVillage == null
                        ? Component.translatable("screen.village-quest.journal.network.next.discover")
                        : Component.translatable("screen.village-quest.journal.network.next.supply",
                        de.quest.kingdom.KingdomVillageService.identityLabel(world, priorityVillage.x(), priorityVillage.z(), priorityVillage.type().label()), priorityVillage.network().need().label(),
                        priorityVillage.network().support(), 100);

        return new JournalPayload(
                action,
                total,
                discovered,
                completed,
                active,
                currencyBalance,
                farmingReputation,
                craftingReputation,
                animalReputation,
                tradeReputation,
                monsterReputation,
                hasStarreachRing,
                hasMerchantSeal,
                hasShepherdFlute,
                hasApiaristSmoker,
                hasSurveyorCompass,
                hasCaravanLedger,
                dailyActive,
                dailyTitle,
                dailyProgress,
                weeklyActive,
                weeklyTitle,
                weeklyProgress,
                storyActive,
                storyTitle,
                storyProgress,
                pilgrimActive,
                pilgrimTitle,
                pilgrimProgress,
                specialActive,
                specialTitle,
                specialProgress,
                hasVillageLedgerProject,
                hasApiaryCharterProject,
                hasForgeCharterProject,
                hasMarketCharterProject,
                hasPastureCharterProject,
                hasWatchBellProject,
                hasCaravanYardProject,
                hasWayshrineNetworkProject,
                QuestMasterUiService.buildGuildPathNodes(world, player),
                networkNextAction,
                networkSummary,
                networkVillageData,
                networkGuildLines, quests,
                de.quest.kingdom.CrownCompactsDesk.journal(world, pid),
                de.quest.kingdom.CrownCompactsRewards.distinction(artifactData)
        );
    }

    public static boolean openJournal(ServerLevel world, ServerPlayer player) {
        return openJournal(world, player, false);
    }

    public static boolean openJournal(ServerLevel world, ServerPlayer player, boolean questTab) {
        if (!de.quest.network.ProgressionProtocol.require(player)) return false;
        UUID pid = player.getUUID();
        JOURNAL_ENABLED.add(pid);
        sendSnapshot(world,player,questTab ? JournalPayload.ACTION_OPEN_QUESTS : JournalPayload.ACTION_OPEN);
        return true;
    }

    public static boolean isJournalOpen(UUID player) { return JOURNAL_ENABLED.contains(player); }

    public static boolean toggleJournal(ServerLevel world, ServerPlayer player) {
        if (JOURNAL_ENABLED.contains(player.getUUID())) {
            closeJournal(player);
            return false;
        }
        return openJournal(world, player);
    }

    public static void closeJournal(ServerPlayer player) {
        if (player == null) {
            return;
        }
        UUID pid = player.getUUID();
        QuestAbandonment.closed(pid);
        if (!JOURNAL_ENABLED.remove(pid)) {
            return;
        }
        LAST_JOURNAL_REFRESH.remove(pid);
        sendPayload(player, new JournalPayload(
                JournalPayload.ACTION_CLOSE,
                0,
                0,
                0,
                0,
                0L,
                0,
                0,
                0,
                0,
                0,
                false,
                false,
                false,
                false,
                false,
                false,
                false,
                Component.empty(),
                Component.empty(),
                false,
                Component.empty(),
                Component.empty(),
                false,
                Component.empty(),
                Component.empty(),
                false,
                Component.empty(),
                Component.empty(),
                false,
                Component.empty(),
                Component.empty(),
                false,
                false,
                false,
                false,
                false,
                false,
                false,
                false,
                java.util.List.of(),
                Component.empty(),
                new Payloads.NetworkSummaryData(0, 0, 0,
                        Component.empty(), Component.empty(), Component.empty()),
                java.util.List.of(),
                java.util.List.of()
        ));
    }

    public static void resetAllSessions() {
        JOURNAL_ENABLED.clear();
        LAST_JOURNAL_REFRESH.clear();
    }

    public static void handleDisconnect(UUID playerId) {
        if (playerId == null) {
            return;
        }
        JOURNAL_ENABLED.remove(playerId);
        QuestAbandonment.closed(playerId);
        de.quest.reputation.ReputationInteractionService.remove(playerId);
        LAST_JOURNAL_REFRESH.remove(playerId);
    }

    public static void onServerTick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID pid = player.getUUID();
            if (!JOURNAL_ENABLED.contains(pid)) {
                continue;
            }
            ServerLevel world = (ServerLevel) player.level();
            long now = world.getGameTime();
            long last = LAST_JOURNAL_REFRESH.getOrDefault(pid, -200L);
            if ((now - last) >= 40L) {
                refreshQuestBook(world, player);
                LAST_JOURNAL_REFRESH.put(pid, now);
            }
        }
    }

    public static void refreshQuestBook(ServerLevel world, ServerPlayer player) {
        if (!JOURNAL_ENABLED.contains(player.getUUID())) {
            return;
        }
        sendSnapshot(world,player,JournalPayload.ACTION_UPDATE);
    }

    private static void sendSnapshot(ServerLevel world,ServerPlayer player,int action) {
        if (!de.quest.network.ProgressionProtocol.require(player)) return;
        var quests=QuestAbandonment.snapshot(world, player, QuestTrackerService.journalEntries(world,player));
        var first=quests.subList(0,Math.min(quests.size(),TrackerEntry.MAX_ENTRIES));
        var payload=buildPayload(world,player,action,first);
        de.quest.network.ActiveQuestOverflowPayload.send(player,false,quests);
        sendPayload(player,payload);
        if (ServerPlayNetworking.canSend(player, de.quest.network.JourneyPayload.ID)) {
            ServerPlayNetworking.send(player, JourneyView.build(world, player, quests));
        }
    }

    private static void sendPayload(ServerPlayer player, JournalPayload payload) {
        if (!de.quest.network.ProgressionProtocol.require(player)) return;
        ServerPlayNetworking.send(player, payload);
        if (payload.action() != JournalPayload.ACTION_CLOSE) {
            de.quest.reputation.ReputationInteractionService.sendJournal(player);
            sendArchive(player);
        }
    }

    private static void sendArchive(ServerPlayer player) {
        if (!ServerPlayNetworking.canSend(player,de.quest.network.JournalArchivePayload.ID)) return;
        var world=player.level().getServer().overworld();
        var data=de.quest.data.QuestState.get(world.getServer()).getPlayerData(player.getUUID());
        var records=new java.util.ArrayList<de.quest.network.JournalArchivePayload.Entry>();
        for (var arc:de.quest.quest.story.StoryArcType.values()) {
            if (!StoryQuestService.isCompleted(world,player.getUUID(),arc)) continue;
            var title=arc==de.quest.quest.story.StoryArcType.FERRY_ROAD
                    ? de.quest.ferry.FerryDiscovery.text("title") : Component.translatable("quest.village-quest.story."+arc.id()+".title");
            records.add(new de.quest.network.JournalArchivePayload.Entry("story:"+arc.id(),title));
        }
        records.addAll(de.quest.ferry.FerryRuneAdventure.archive(data));
        records.addAll(de.quest.ferry.PhaseBAdventure.archive(data));
        if (de.quest.guildtown.GuildTownProgress.finaleClaimed(data))
            records.add(new de.quest.network.JournalArchivePayload.Entry("guild:concord", JourneyView.text("concord")));
        records.addAll(QuestCompletionHistory.entries(data));
        records.addAll(SpecialQuestService.archive(world,player.getUUID()));
        records.addAll(de.quest.guildtown.GuildTownAfterstoryService.archive(data));
        records.addAll(de.quest.ambient.EncounterQuestService.archive(player));
        records.addAll(de.quest.reward.StoryRewardService.archive(world,player,data));
        records.addAll(de.quest.kingdom.LivingWorldStories.archive(world,data));
        if (de.quest.data.PersonalResetReceipts.has(data,de.quest.hall.HallGallery.COMPLETION_RECEIPT))
            records.add(new de.quest.network.JournalArchivePayload.Entry("special:hall_legacy",
                    Component.translatable("quest.village-quest.hall.title")));
        int freight=de.quest.caravan.TradeGuildService.completedContracts(data);
        if (freight>0) records.add(new de.quest.network.JournalArchivePayload.Entry("special:freight:completed",
                Component.translatable("screen.village-quest.journal.freight_completed"),freight));
        int pageSize=de.quest.network.JournalArchivePayload.PAGE_SIZE;
        for (int start=0;start<Math.max(1,records.size());start+=pageSize)
            ServerPlayNetworking.send(player,new de.quest.network.JournalArchivePayload(start>0,
                    records.subList(start,Math.min(records.size(),start+pageSize))));
    }
    private static boolean hasInventoryItem(ServerPlayer player, Item item) {
        if (player == null || item == null) {
            return false;
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (player.getInventory().getItem(i).is(item)) {
                return true;
            }
        }
        return player.getOffhandItem().is(item);
    }
}
