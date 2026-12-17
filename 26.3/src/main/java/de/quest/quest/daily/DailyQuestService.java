package de.quest.quest.daily;

import de.quest.reward.VanillaRewardService;
import de.quest.quest.QuestCompletionMode;
import de.quest.quest.QuestSoundFeedback;
import de.quest.content.daily.PetCollarDailyQuest;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.economy.CurrencyService;
import de.quest.economy.ProsperityService;
import de.quest.economy.QuestExperienceService;
import de.quest.party.QuestPartyService;
import de.quest.painting.PaintingStackFactory;
import de.quest.pilgrim.PilgrimContractService;
import de.quest.quest.QuestBookHelper;
import de.quest.quest.QuestTrackerService;
import de.quest.questmaster.QuestMasterUiService;
import de.quest.quest.repeatable.RepeatableRewardTuning;
import de.quest.quest.repeatable.RepeatableTargetProfile;
import de.quest.quest.repeatable.RepeatableTargetTuning;
import de.quest.quest.special.RelicQuestStage;
import de.quest.quest.special.ShardRelicQuestStage;
import de.quest.reputation.ReputationService;
import de.quest.quest.special.SpecialQuestService;
import de.quest.quest.story.StoryQuestService;
import de.quest.quest.story.VillageProjectService;
import de.quest.questmaster.QuestMasterProgressionService;
import de.quest.quest.weekly.WeeklyQuestService;
import de.quest.registry.ModItems;
import de.quest.shrine.VillageWelcomeService;
import de.quest.util.Texts;
import de.quest.util.QuestCalendarService;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

public final class DailyQuestService {
    public enum DailyQuestDifficulty {
        EASY,
        STANDARD,
        HARD
    }

    public enum DailyQuestCategory {
        COOKING,
        FARM,
        ANIMALS,
        CRAFTING,
        VILLAGE,
        COMBAT
    }

    public enum DailyAdminState {
        NOT_GENERATED,
        OFFER_AVAILABLE,
        OFFER_PENDING,
        ACTIVE,
        COMPLETED,
        NEXTDAY_PREPARED
    }

    public enum DailyQuestType {
        HONEY(DailyQuestCategory.FARM),
        PET_COLLAR(DailyQuestCategory.ANIMALS),
        WHEAT_HARVEST(DailyQuestCategory.COOKING),
        POTATO_HARVEST(DailyQuestCategory.COOKING),
        WOODCUTTING(DailyQuestCategory.CRAFTING),
        COAL_MINING(DailyQuestCategory.CRAFTING),
        WOOL_WEAVING(DailyQuestCategory.ANIMALS),
        RIVER_MEAL(DailyQuestCategory.COOKING),
        AUTUMN_HARVEST(DailyQuestCategory.FARM),
        SMITH_SMELTING(DailyQuestCategory.CRAFTING),
        STALL_NEW_LIFE(DailyQuestCategory.ANIMALS),
        VILLAGE_TRADING(DailyQuestCategory.VILLAGE),
        MARKET_ROUNDS(DailyQuestCategory.VILLAGE),
        ZOMBIE_CULL(DailyQuestCategory.COMBAT),
        SKELETON_PATROL(DailyQuestCategory.COMBAT),
        SPIDER_SWEEP(DailyQuestCategory.COMBAT),
        CREEPER_WATCH(DailyQuestCategory.COMBAT);

        private final DailyQuestCategory category;

        DailyQuestType(DailyQuestCategory category) {
            this.category = category;
        }

        public DailyQuestCategory category() {
            return category;
        }
    }

    private static final int HONEY_TARGET = 5;
    private static final int COMB_TARGET = 2;
    private static final int WHEAT_TARGET = 24;
    private static final int BREAD_TARGET = 6;
    private static final int POTATO_TARGET = 30;
    private static final int CARROT_TARGET = 30;
    private static final int WOOD_TARGET = 64;
    private static final int COAL_TARGET = 32;
    private static final int IRON_TARGET = 40;
    private static final int SMITH_COAL_TARGET = 50;
    private static final int SHEEP_TARGET = 10;
    private static final int WOOL_TARGET = 6;
    private static final int RIVER_FISH_TARGET = 10;
    private static final int RIVER_COOKED_FISH_TARGET = 5;
    private static final int AUTUMN_PUMPKIN_TARGET = 12;
    private static final int AUTUMN_MELON_TARGET = 12;
    private static final int SMITH_SMELT_ORE_TARGET = 50;
    private static final int SMITH_SMELT_INGOT_TARGET = 50;
    private static final int STALL_BREED_TARGET = 10;
    private static final int VILLAGE_TRADE_TARGET = 20;
    private static final int VILLAGE_TRADE_EMERALD_TARGET = 30;
    private static final ThreadLocal<TargetProfileContext> TARGET_PROFILE_CONTEXT = new ThreadLocal<>();
    private static final float MAGIC_SHARD_DROP_CHANCE = 0.10f;

    private enum ActiveQuestSlot {
        NORMAL,
        BONUS
    }

    private record TargetProfileContext(RepeatableTargetProfile profile, boolean introductory, boolean modernSmith, boolean preview) {
        TargetProfileContext(RepeatableTargetProfile profile, boolean introductory, boolean modernSmith) { this(profile,introductory,modernSmith,false); }
    }

    private record QuestStatusSnapshot(Component title, Component progressLine) {}

    private DailyQuestService() {}

    private static long currentDay() {
        return QuestCalendarService.currentDay();
    }

    private static PlayerQuestData data(ServerLevel world, UUID playerId) {
        return QuestState.get(world.getServer()).getPlayerData(playerId);
    }

    private static void setDirty(ServerLevel world) {
        if (world == null) {
            return;
        }
        QuestState.get(world.getServer()).setDirty();
    }

    private static void ensureCurrentProgressDay(PlayerQuestData data) {
        if (data.hasActiveDailySlot()) return;
        long day = currentDay();
        if (data.getProgressDay() != day) {
            data.clearDailyProgress();
            data.setProgressDay(day);
        }
    }

    private static void clearQuestProgress(PlayerQuestData data) {
        data.clearDailyProgress();
        data.setProgressDay(PlayerQuestData.UNSET_DAY);
    }

    private static void clearPendingOffers(PlayerQuestData data) {
        data.setPendingDailyOffer(false);
        data.setPendingShardOffer(false);
        data.setPendingBonusOffer(false);
    }

    public static int getQuestInt(ServerLevel world, UUID playerId, String key) {
        if (TARGET_PROFILE_CONTEXT.get() != null && TARGET_PROFILE_CONTEXT.get().preview()) return 0;
        PlayerQuestData data = data(world, playerId);
        ensureCurrentProgressDay(data);
        DailyQuestType activeType = activeQuestSlot(world, playerId) == ActiveQuestSlot.NORMAL
                ? activeQuestChoice(world, playerId)
                : null;
        if (!FirstDailyChoiceService.isActive(data) && QuestPartyService.usesSharedDailyInt(world, playerId, activeType, key)) {
            return QuestPartyService.getSharedDailyInt(world, playerId, activeType, key);
        }
        return data.getDailyInt(key);
    }

    public static void setQuestInt(ServerLevel world, UUID playerId, String key, int value) {
        PlayerQuestData data = data(world, playerId);
        ensureCurrentProgressDay(data);
        DailyQuestType activeType = activeQuestSlot(world, playerId) == ActiveQuestSlot.NORMAL
                ? activeQuestChoice(world, playerId)
                : null;
        if (!FirstDailyChoiceService.isActive(data) && QuestPartyService.usesSharedDailyInt(world, playerId, activeType, key)) {
            if (QuestPartyService.getSharedDailyInt(world, playerId, activeType, key) == value) {
                return;
            }
            List<UUID> recipients = progressRecipients(world, playerId, activeType);
            Map<UUID, QuestStatusSnapshot> before = captureQuestSnapshots(world, recipients);
            QuestPartyService.setSharedDailyInt(world, playerId, activeType, key, value);
            notifyDailyProgressChange(world, recipients, before);
            return;
        }
        if (data.getDailyInt(key) == value) {
            return;
        }
        QuestStatusSnapshot before = captureActiveQuestSnapshot(world, playerId);
        data.setDailyInt(key, value);
        data.setProgressDay(currentDay());
        setDirty(world);
        notifyDailyProgressChange(world, playerId, before);
    }

    public static void addQuestInt(ServerLevel world, UUID playerId, String key, int amount) {
        if (amount == 0) {
            return;
        }
        PlayerQuestData data = data(world, playerId);
        ensureCurrentProgressDay(data);
        DailyQuestType activeType = activeQuestSlot(world, playerId) == ActiveQuestSlot.NORMAL
                ? activeQuestChoice(world, playerId)
                : null;
        if (!FirstDailyChoiceService.isActive(data) && QuestPartyService.usesSharedDailyInt(world, playerId, activeType, key)) {
            List<UUID> recipients = progressRecipients(world, playerId, activeType);
            Map<UUID, QuestStatusSnapshot> before = captureQuestSnapshots(world, recipients);
            QuestPartyService.addSharedDailyInt(world, playerId, activeType, key, amount);
            notifyDailyProgressChange(world, recipients, before);
            return;
        }
        QuestStatusSnapshot before = captureActiveQuestSnapshot(world, playerId);
        data.addDailyInt(key, amount);
        data.setProgressDay(currentDay());
        setDirty(world);
        notifyDailyProgressChange(world, playerId, before);
    }

    public static boolean hasQuestFlag(ServerLevel world, UUID playerId, String key) {
        if (TARGET_PROFILE_CONTEXT.get() != null && TARGET_PROFILE_CONTEXT.get().preview()) return false;
        PlayerQuestData data = data(world, playerId);
        ensureCurrentProgressDay(data);
        DailyQuestType activeType = activeQuestSlot(world, playerId) == ActiveQuestSlot.NORMAL
                ? activeQuestChoice(world, playerId)
                : null;
        if (!FirstDailyChoiceService.isActive(data) && QuestPartyService.usesSharedDailyFlag(world, playerId, activeType, key)) {
            return QuestPartyService.getSharedDailyFlag(world, playerId, activeType, key);
        }
        return data.hasDailyFlag(key);
    }

    public static void setQuestFlag(ServerLevel world, UUID playerId, String key, boolean enabled) {
        PlayerQuestData data = data(world, playerId);
        ensureCurrentProgressDay(data);
        DailyQuestType activeType = activeQuestSlot(world, playerId) == ActiveQuestSlot.NORMAL
                ? activeQuestChoice(world, playerId)
                : null;
        if (!FirstDailyChoiceService.isActive(data) && QuestPartyService.usesSharedDailyFlag(world, playerId, activeType, key)) {
            if (QuestPartyService.getSharedDailyFlag(world, playerId, activeType, key) == enabled) {
                return;
            }
            List<UUID> recipients = progressRecipients(world, playerId, activeType);
            Map<UUID, QuestStatusSnapshot> before = captureQuestSnapshots(world, recipients);
            QuestPartyService.setSharedDailyFlag(world, playerId, activeType, key, enabled);
            notifyDailyProgressChange(world, recipients, before);
            return;
        }
        if (data.hasDailyFlag(key) == enabled) {
            return;
        }
        QuestStatusSnapshot before = captureActiveQuestSnapshot(world, playerId);
        data.setDailyFlag(key, enabled);
        data.setProgressDay(currentDay());
        setDirty(world);
        notifyDailyProgressChange(world, playerId, before);
    }

    public static boolean hasCompletedToday(ServerLevel world, UUID playerId) {
        return data(world, playerId).getLastRewardDay() == currentDay();
    }

    public static void markCompletedToday(ServerLevel world, UUID playerId) {
        PlayerQuestData data = data(world, playerId);
        boolean firstCompletion = data.getLastRewardDay() != currentDay();
        data.setLastRewardDay(currentDay());
        setDirty(world);
        if (firstCompletion && data.getDailyChoice() != null) {
            de.quest.quest.QuestCompletionHistory.record(data,de.quest.quest.QuestCompletionHistory.key("daily",data.getDailyChoice()));
            de.quest.network.GameplayStatsEvent.send(world.getServer().getPlayerList().getPlayer(playerId),
                    "quest", "completed", "daily_" + data.getDailyChoice().name());
        }
    }

    public static boolean hasCompletedBonusToday(ServerLevel world, UUID playerId) {
        return data(world, playerId).getBonusRewardDay() == currentDay();
    }

    public static void markBonusCompletedToday(ServerLevel world, UUID playerId) {
        PlayerQuestData data = data(world, playerId);
        boolean firstCompletion = data.getBonusRewardDay() != currentDay();
        data.setBonusRewardDay(currentDay());
        if (firstCompletion && data.getBonusChoice() != null) {
            de.quest.quest.QuestCompletionHistory.record(data,de.quest.quest.QuestCompletionHistory.key("daily:bonus",data.getBonusChoice()));
            de.quest.network.GameplayStatsEvent.send(world.getServer().getPlayerList().getPlayer(playerId),
                    "quest", "completed", "bonus_" + data.getBonusChoice().name());
        }
        // A carried-over bonus also occupies the delivery day's regular Daily allowance.
        data.setLastRewardDay(currentDay());
        setDirty(world);
    }

    public static boolean isAcceptedToday(ServerLevel world, UUID playerId) {
        PlayerQuestData data = data(world, playerId);
        return data.hasActiveDaily() || data.getAcceptedDay() == currentDay();
    }

    public static void setAcceptedToday(ServerLevel world, UUID playerId) {
        PlayerQuestData data = data(world, playerId);
        data.setAcceptedDay(currentDay());
        setDirty(world);
    }

    public static boolean isBonusAcceptedToday(ServerLevel world, UUID playerId) {
        PlayerQuestData data = data(world, playerId);
        return data.hasActiveBonusDaily() || data.getBonusAcceptedDay() == currentDay();
    }

    public static void setBonusAcceptedToday(ServerLevel world, UUID playerId) {
        PlayerQuestData data = data(world, playerId);
        data.setBonusAcceptedDay(currentDay());
        setDirty(world);
    }

    public static boolean cancelToday(ServerLevel world, UUID playerId) {
        if (isBonusAcceptedToday(world, playerId) && !hasCompletedBonusToday(world, playerId)) {
            PlayerQuestData data = data(world, playerId);
            clearQuestProgress(data);
            data.setBonusAcceptedDay(PlayerQuestData.UNSET_DAY);
            data.vanillaRewards().forget("bonus");
            data.setPendingBonusOffer(false);
            setDirty(world);
            if (data.getBonusChoice() != null) {
                de.quest.network.GameplayStatsEvent.send(world.getServer().getPlayerList().getPlayer(playerId),
                        "quest", "abandoned", "bonus_" + data.getBonusChoice().name());
            }
            refreshQuestUi(world, playerId);
            return true;
        }
        if (!data(world, playerId).hasActiveDaily()) {
            return false;
        }
        DailyQuestType cancelledType = activeQuestType(world, playerId);
        PlayerQuestData data = data(world, playerId);
        boolean introductory = FirstDailyChoiceService.isActive(data);
        resetProgressFor(data);
        data.vanillaRewards().forget("daily");
        data.setAcceptedDay(PlayerQuestData.UNSET_DAY);
        FirstDailyChoiceService.cancel(data);
        clearPendingOffers(data);
        setDirty(world);
        if (cancelledType != null) {
            de.quest.network.GameplayStatsEvent.send(world.getServer().getPlayerList().getPlayer(playerId),
                    "quest", "abandoned", "daily_" + cancelledType.name());
        }
        if (!introductory) QuestPartyService.clearDailySessionIfFinished(world, playerId, cancelledType);
        refreshQuestUi(world, playerId);
        return true;
    }

    public static boolean consumePendingDailyOffer(ServerLevel world, UUID playerId) {
        if (playerId == null) {
            return false;
        }
        PlayerQuestData data = data(world, playerId);
        if (!data.isPendingDailyOffer()) {
            return false;
        }
        data.setPendingDailyOffer(false);
        setDirty(world);
        return true;
    }

    public static boolean consumePendingShardOffer(ServerLevel world, UUID playerId) {
        if (playerId == null) {
            return false;
        }
        PlayerQuestData data = data(world, playerId);
        if (!data.isPendingShardOffer()) {
            return false;
        }
        data.setPendingShardOffer(false);
        setDirty(world);
        return true;
    }

    public static boolean consumePendingBonusOffer(ServerLevel world, UUID playerId) {
        if (playerId == null) {
            return false;
        }
        PlayerQuestData data = data(world, playerId);
        if (!data.isPendingBonusOffer()) {
            return false;
        }
        data.setPendingBonusOffer(false);
        setDirty(world);
        return true;
    }

    private static DailyQuestDefinition definitionFor(DailyQuestType quest) {
        return DailyQuestGenerator.definition(quest);
    }

    public static Component journalTitle(DailyQuestType quest) {
        var definition=definitionFor(quest);
        return definition==null?fallbackQuestTitle(quest):definition.title();
    }

    private static DailyQuestDefinition activeDefinition(ServerLevel world, UUID playerId) {
        return definitionFor(activeQuestChoice(world, playerId));
    }

    private static ActiveQuestSlot activeQuestSlot(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return null;
        }
        PlayerQuestData data = data(world, playerId);
        if (data.hasActiveBonusDaily()) return ActiveQuestSlot.BONUS;
        if (data.hasActiveDaily()) return ActiveQuestSlot.NORMAL;
        return null;
    }

    private static DailyQuestType activeQuestChoice(ServerLevel world, UUID playerId) {
        ActiveQuestSlot slot = activeQuestSlot(world, playerId);
        if (slot == null) {
            return null;
        }
        if (slot == ActiveQuestSlot.BONUS) {
            PlayerQuestData data = data(world, playerId);
            return data.getBonusChoice();
        }
        return ensureQuestChoice(world, playerId);
    }

    public static boolean isTrackingQuest(ServerLevel world, UUID playerId, DailyQuestType questType) {
        if (world == null || playerId == null || questType == null) {
            return false;
        }
        return activeQuestChoice(world, playerId) == questType;
    }

    private static DailyQuestType ensureQuestChoice(ServerLevel world, UUID playerId) {
        return ensureQuestChoice(world, playerId, data(world, playerId));
    }

    private static DailyQuestType ensureQuestChoice(ServerLevel world, UUID playerId, PlayerQuestData data) {
        if (data.hasActiveDailySlot()) return data.getDailyChoice();
        long day = currentDay();
        long chosenDay = data.getDailyChoiceDay();
        DailyQuestType choice = data.getDailyChoice();
        if (FirstDailyChoiceService.isActive(data) && choice != null) {
            if (chosenDay != day) {
                data.setDailyChoiceDay(day);
                data.setDailyTargetProfile(RepeatableTargetProfile.LIGHT);
                resetProgressFor(data);
                setDirty(world);
            }
            return choice;
        }
        if (choice == null || chosenDay != day) {
            DailyQuestType excludedType = chosenDay == day - 1 ? choice : null;
            DailyQuestCategory excludedCategory = excludedType == null ? null : excludedType.category();
            DailyQuestDefinition definition = DailyQuestGenerator.pick(world, excludedType, excludedCategory);
            choice = definition == null ? DailyQuestType.HONEY : definition.type();
            data.setDailyChoice(choice);
            data.setDailyChoiceDay(day);
            data.setDailyTargetProfile(rollTargetProfile(world));
            resetProgressFor(data);
            setDirty(world);
        }
        return choice;
    }

    private static boolean hasBonusChoiceToday(PlayerQuestData data) {
        return data != null && data.getBonusChoice() != null
                && (data.hasActiveBonusDaily() || data.getBonusChoiceDay() == currentDay());
    }

    private static boolean playerHasMagicShard(ServerPlayer player) {
        return player != null && ModItems.MAGIC_SHARD != null && countInventoryItem(player, ModItems.MAGIC_SHARD) > 0;
    }

    private static boolean canOfferShardPrompt(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null || ModItems.MAGIC_SHARD == null) {
            return false;
        }
        UUID playerId = player.getUUID();
        PlayerQuestData data = data(world, playerId);
        return hasCompletedToday(world, playerId)
                && !data.hasActiveDailySlot()
                && !hasCompletedBonusToday(world, playerId)
                && !isBonusAcceptedToday(world, playerId)
                && !hasBonusChoiceToday(data)
                && playerHasMagicShard(player);
    }

    private static DailyQuestType rollBonusQuestChoice(ServerLevel world, DailyQuestType excludedType) {
        if (world == null) {
            return null;
        }
        DailyQuestCategory excludedCategory = excludedType == null ? null : excludedType.category();
        DailyQuestDefinition definition = DailyQuestGenerator.pick(world, excludedType, excludedCategory);
        if (definition == null) {
            definition = DailyQuestGenerator.pick(world, excludedType);
        }
        if (definition == null) {
            definition = DailyQuestGenerator.pick(world);
        }
        return definition == null ? null : definition.type();
    }

    public static void acceptQuest(ServerLevel world, ServerPlayer player) {
        acceptQuest(world, player, true);
    }

    static boolean acceptOfferedQuest(ServerLevel world, ServerPlayer player, DailyChoiceService.Offer offer) {
        PlayerQuestData data = data(world, player.getUUID());
        if (offer.day() != currentDay() || data.hasActiveDailySlot() || hasCompletedToday(world, player.getUUID())) return false;
        data.setDailyChoice(offer.type());
        data.setDailyChoiceDay(offer.day());
        data.setDailyTargetProfile(QuestPartyService.rewardDailyProfile(world, player.getUUID(), offer.type(), offer.profile()));
        resetProgressFor(data);
        setDirty(world);
        acceptQuest(world, player, false);
        return data.hasActiveDaily() && data.getDailyChoice() == offer.type();
    }

    private static void acceptQuest(ServerLevel world, ServerPlayer player, boolean resolveShared) {
        UUID playerId = player.getUUID();
        if (FirstDailyChoiceService.canChoose(world, playerId)) {
            showQuestOfferCompact(world, player);
            return;
        }
        markDailyDiscovered(world, playerId);
        PlayerQuestData data = data(world, playerId);
        clearPendingOffers(data);
        if (hasCompletedToday(world, playerId) || data.hasActiveDailySlot()) {
            de.quest.network.GameplayStatsEvent.send(player,"reject","acceptance",hasCompletedToday(world,playerId)?"cooldown":"unavailable");
            return;
        }

        DailyQuestType choice = ensureQuestChoice(world, playerId, data);
        DailyQuestType sharedChoice = resolveShared && !FirstDailyChoiceService.isActive(data)
                ? QuestPartyService.resolveSharedDailyChoice(world, playerId, choice) : choice;
        if (sharedChoice != null && sharedChoice != choice) {
            choice = sharedChoice;
            data.setDailyChoice(choice);
            data.setDailyChoiceDay(currentDay());
            resetProgressFor(data);
            setDirty(world);
        }
        DailyQuestDefinition definition = definitionFor(choice);
        final DailyQuestType rewardChoice = choice;
        String rewardKey = FirstDailyChoiceService.isActive(data) ? "intro" : QuestPartyService.rewardDailyKey(world, playerId, choice);
        if (!de.quest.reward.VanillaRewardService.prepare(world, player, "daily", rewardKey,
                de.quest.reward.VanillaRewardService.dailyIdentity(rewardChoice.name()),
                QuestPartyService.rewardDailyProfile(world, playerId, choice, data.getDailyTargetProfile()),
                () -> acceptQuest(world, player, resolveShared))) return;
        setAcceptedToday(world, playerId);
        de.quest.network.GameplayStatsEvent.send(player, "quest", "started", "daily_" + choice.name());
        if (definition != null) {
            withTargetProfile(data, ActiveQuestSlot.NORMAL, () -> definition.onAccepted(world, player));
        }
        if (!FirstDailyChoiceService.isActive(data)) QuestPartyService.onDailyQuestAccepted(world, player, choice, definition);

        Component title = definition == null ? fallbackQuestTitle(choice) : definition.title();
        player.sendSystemMessage(Texts.acceptedTitle(title, ChatFormatting.GREEN), false);
        QuestSoundFeedback.playAccepted(world, player);
        QuestTrackerService.enableForAcceptedQuest(world, player);
        sendCurrentProgressActionbar(world, player);
        refreshQuestUi(world, playerId);
    }

    public static void acceptBonusQuest(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return;
        }

        UUID playerId = player.getUUID();
        PlayerQuestData data = data(world, playerId);
        clearPendingOffers(data);
        if (data.hasActiveDailySlot() || !hasCompletedToday(world, playerId)
                || !hasBonusChoiceToday(data) || hasCompletedBonusToday(world, playerId)) {
            return;
        }

        if (!de.quest.reward.VanillaRewardService.prepare(world, player, "bonus", "daily:" + data.getBonusChoice().name(),
                de.quest.reward.VanillaRewardService.dailyIdentity(data.getBonusChoice().name()), data.getBonusTargetProfile(),
                () -> acceptBonusQuest(world, player))) return;
        clearQuestProgress(data);
        setBonusAcceptedToday(world, playerId);
        de.quest.network.GameplayStatsEvent.send(player, "quest", "started", "bonus_" + data.getBonusChoice().name());
        DailyQuestDefinition definition = definitionFor(data.getBonusChoice());
        if (definition != null) {
            withTargetProfile(data, ActiveQuestSlot.BONUS, () -> definition.onAccepted(world, player));
        }

        Component title = definition == null ? fallbackQuestTitle(data.getBonusChoice()) : definition.title();
        player.sendSystemMessage(Texts.acceptedTitle(title, ChatFormatting.LIGHT_PURPLE), false);
        QuestSoundFeedback.playAccepted(world, player);
        QuestTrackerService.enableForAcceptedQuest(world, player);
        sendCurrentProgressActionbar(world, player);
        refreshQuestUi(world, playerId);
    }

    public static boolean activateShardBonusQuestOffer(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null || ModItems.MAGIC_SHARD == null) {
            return false;
        }

        UUID playerId = player.getUUID();
        PlayerQuestData data = data(world, playerId);
        clearPendingOffers(data);
        if (!canOfferShardPrompt(world, player)) {
            return false;
        }
        if (!consumeInventoryItem(player, ModItems.MAGIC_SHARD, 1)) {
            player.sendSystemMessage(Component.translatable("message.village-quest.questmaster.shard_missing").withStyle(ChatFormatting.RED), false);
            return false;
        }

        DailyQuestType normalQuest = ensureQuestChoice(world, playerId, data);
        DailyQuestType bonusQuest = rollBonusQuestChoice(world, normalQuest);
        if (bonusQuest == null) {
            player.sendSystemMessage(Component.translatable("message.village-quest.questmaster.shard_failed").withStyle(ChatFormatting.RED), false);
            return false;
        }

        clearQuestProgress(data);
        data.setBonusChoice(bonusQuest);
        data.setBonusChoiceDay(currentDay());
        data.setBonusTargetProfile(rollTargetProfile(world));
        setDirty(world);
        showBonusQuestOfferCompact(world, player);
        refreshQuestUi(world, playerId);
        return true;
    }

    private static Component fallbackQuestTitle(DailyQuestType quest) {
        return switch (quest) {
            case HONEY -> Component.translatable("quest.village-quest.daily.honey.title");
            case PET_COLLAR -> Component.translatable("quest.village-quest.daily.pet_collar.title");
            case WHEAT_HARVEST -> Component.translatable("quest.village-quest.daily.wheat.title");
            case POTATO_HARVEST -> Component.translatable("quest.village-quest.daily.potato.title");
            case WOODCUTTING -> Component.translatable("quest.village-quest.daily.wood.title");
            case COAL_MINING -> Component.translatable("quest.village-quest.daily.coal.title");
            case WOOL_WEAVING -> Component.translatable("quest.village-quest.daily.wool.title");
            case RIVER_MEAL -> Component.translatable("quest.village-quest.daily.river.title");
            case AUTUMN_HARVEST -> Component.translatable("quest.village-quest.daily.autumn.title");
            case SMITH_SMELTING -> Component.translatable("quest.village-quest.daily.smelt.title");
            case STALL_NEW_LIFE -> Component.translatable("quest.village-quest.daily.stall.title");
            case VILLAGE_TRADING -> Component.translatable("quest.village-quest.daily.trade.title");
            case MARKET_ROUNDS -> Component.translatable("quest.village-quest.daily.market_rounds.title");
            case ZOMBIE_CULL -> Component.translatable("quest.village-quest.daily.zombie_cull.title");
            case SKELETON_PATROL -> Component.translatable("quest.village-quest.daily.skeleton_patrol.title");
            case SPIDER_SWEEP -> Component.translatable("quest.village-quest.daily.spider_sweep.title");
            case CREEPER_WATCH -> Component.translatable("quest.village-quest.daily.creeper_watch.title");
        };
    }

    private static Component progressLine(ServerLevel world, UUID playerId, DailyQuestType quest) {
        DailyQuestDefinition definition = definitionFor(quest);
        if (definition != null) {
            PlayerQuestData data = data(world, playerId);
            return withTargetProfile(data, slotForQuest(data, quest), () -> definition.progressLine(world, playerId));
        }
        return Component.empty();
    }

    public static boolean rerollQuestForToday(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return false;
        }
        UUID playerId = player.getUUID();
        if (isDailyActive(world, playerId) || hasCompletedToday(world, playerId)) {
            player.sendSystemMessage(Component.translatable("message.village-quest.daily.reroll.active")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        PlayerQuestData data = data(world, playerId);
        int day = (int) currentDay();
        int used = data.getPilgrimInt("balance.daily_reroll_day") == day
                ? data.getPilgrimInt("balance.daily_reroll_count") : 0;
        int allowance = ReputationService.totalMastery(world, playerId) >= 3 ? 2 : 1;
        if (used >= allowance) {
            player.sendSystemMessage(Component.translatable("message.village-quest.daily.reroll.used", allowance)
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        DailyQuestType previous = ensureQuestChoice(world, playerId, data);
        DailyQuestDefinition replacement = DailyQuestGenerator.pick(world, previous, previous.category());
        if (replacement == null) {
            replacement = DailyQuestGenerator.pick(world, previous);
        }
        if (replacement == null) {
            return false;
        }
        data.setDailyChoice(replacement.type());
        DailyChoiceService.invalidateOffers(data);
        data.setDailyChoiceDay(currentDay());
        data.setDailyTargetProfile(rollTargetProfile(world));
        resetProgressFor(data);
        data.setPilgrimInt("balance.daily_reroll_day", day);
        data.setPilgrimInt("balance.daily_reroll_count", used + 1);
        setDirty(world);
        player.sendSystemMessage(Component.translatable("message.village-quest.daily.reroll.success",
                replacement.title(), used + 1, allowance).withStyle(ChatFormatting.GREEN), false);
        refreshQuestUi(world, playerId);
        return true;
    }

    private static QuestStatusSnapshot captureActiveQuestSnapshot(ServerLevel world, UUID playerId) {
        QuestStatus status = openQuestStatus(world, playerId);
        if (status == null) {
            return null;
        }
        return new QuestStatusSnapshot(status.title().copy(), status.progressLine().copy());
    }

    private static Map<UUID, QuestStatusSnapshot> captureQuestSnapshots(ServerLevel world, List<UUID> playerIds) {
        Map<UUID, QuestStatusSnapshot> snapshots = new LinkedHashMap<>();
        if (playerIds == null) {
            return snapshots;
        }
        for (UUID playerId : playerIds) {
            snapshots.put(playerId, captureActiveQuestSnapshot(world, playerId));
        }
        return snapshots;
    }

    private static void refreshQuestUi(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return;
        }
        ServerPlayer player = world.getServer().getPlayerList().getPlayer(playerId);
        if (player == null) {
            return;
        }
        QuestBookHelper.refreshQuestBook(world, player);
        QuestTrackerService.refresh(world, player);
        QuestMasterUiService.refreshIfOpen(world, player);
    }

    private static void notifyDailyProgressChange(ServerLevel world, UUID playerId, QuestStatusSnapshot before) {
        Map<UUID, QuestStatusSnapshot> snapshots = new LinkedHashMap<>();
        snapshots.put(playerId, before);
        notifyDailyProgressChange(world, List.of(playerId), snapshots);
    }

    private static void notifyDailyProgressChange(ServerLevel world,
                                                  List<UUID> playerIds,
                                                  Map<UUID, QuestStatusSnapshot> beforeSnapshots) {
        if (world == null || playerIds == null || playerIds.isEmpty()) {
            return;
        }
        for (UUID playerId : playerIds) {
            QuestStatusSnapshot before = beforeSnapshots.get(playerId);
            QuestStatusSnapshot after = captureActiveQuestSnapshot(world, playerId);
            boolean changed = before == null
                    ? after != null
                    : after == null
                    || !before.progressLine().getString().equals(after.progressLine().getString())
                    || !before.title().getString().equals(after.title().getString());
            if (!changed) {
                continue;
            }

            refreshQuestUi(world, playerId);

            if (after == null) {
                continue;
            }
            ServerPlayer player = world.getServer().getPlayerList().getPlayer(playerId);
            if (player == null) {
                continue;
            }
            player.sendSystemMessage(after.progressLine(), true);
            QuestSoundFeedback.playProgressChange(
                    world,
                    player,
                    before == null ? List.of() : List.of(before.progressLine()),
                    List.of(after.progressLine())
            );
        }
    }

    public static Component displayKey(DailyQuestType quest) {
        return DailyQuestCatalog.displayName(quest);
    }

    private static void resetProgressFor(PlayerQuestData data) {
        clearQuestProgress(data);
        data.setAcceptedDay(PlayerQuestData.UNSET_DAY);
    }

    public static DailyQuestDifficulty difficulty(DailyQuestType type) {
        return DailyQuestCatalog.difficulty(type);
    }

    public static String alias(DailyQuestType quest) {
        return DailyQuestCatalog.alias(quest);
    }

    public static String categoryId(DailyQuestCategory category) {
        return DailyQuestCatalog.categoryId(category);
    }

    public static String difficultyId(DailyQuestDifficulty difficulty) {
        return DailyQuestCatalog.difficultyId(difficulty);
    }

    public static String adminStateId(DailyAdminState state) {
        return DailyQuestCatalog.adminStateId(state);
    }

    public static DailyQuestCompletion buildCompletion(DailyQuestType type,
                                                       Component title,
                                                       Component completionLine1,
                                                       Component completionLine2,
                                                       Component completionLine3,
                                                       ItemStack rewardB,
                                                       ItemStack rewardC) {
        DailyQuestCatalog.RewardProfile profile = rewardProfile(type);
        ReputationService.ReputationReward reputationReward = rewardFor(type);
        return new DailyQuestCompletion(
                title,
                completionLine1,
                completionLine2,
                completionLine3,
                profile.currencyReward(),
                tunedRewardStack(rewardB),
                tunedRewardStack(rewardC),
                profile.levels(),
                reputationReward == null ? null : reputationReward.track(),
                reputationReward == null ? 0 : reputationReward.amount()
        );
    }

    private static DailyQuestCatalog.RewardProfile rewardProfile(DailyQuestType type) {
        return DailyQuestCatalog.rewardProfile(type, contextTargetProfile());
    }

    public static long rewardCurrency(DailyQuestType type) {
        return rewardProfile(type).currencyReward();
    }

    public static int rewardLevels(DailyQuestType type) {
        return rewardProfile(type).levels();
    }

    private static ReputationService.ReputationReward rewardFor(DailyQuestType type) {
        ReputationService.ReputationReward reward = ReputationService.rewardFor(type);
        if (reward == null) {
            return null;
        }
        return new ReputationService.ReputationReward(
                reward.track(),
                RepeatableRewardTuning.adjustReputation(reward.amount(), contextTargetProfile())
        );
    }

    private static RepeatableTargetProfile rollTargetProfile(ServerLevel world) {
        return world == null ? RepeatableTargetProfile.NORMAL : RepeatableTargetProfile.random(world.getRandom());
    }

    private static RepeatableTargetProfile profileForSlot(PlayerQuestData data, ActiveQuestSlot slot) {
        if (data == null || slot == null) {
            return RepeatableTargetProfile.NORMAL;
        }
        return slot == ActiveQuestSlot.BONUS ? data.getBonusTargetProfile() : data.getDailyTargetProfile();
    }

    private static ActiveQuestSlot slotForQuest(PlayerQuestData data, DailyQuestType quest) {
        if (data != null
                && quest != null
                && data.getBonusChoice() == quest
                && (data.hasActiveBonusDaily() || data.getBonusChoiceDay() == currentDay())) {
            return ActiveQuestSlot.BONUS;
        }
        return ActiveQuestSlot.NORMAL;
    }

    private static RepeatableTargetProfile contextTargetProfile() {
        TargetProfileContext context = TARGET_PROFILE_CONTEXT.get();
        return context == null || context.profile() == null ? RepeatableTargetProfile.NORMAL : context.profile();
    }

    private static <T> T withTargetProfile(PlayerQuestData data, ActiveQuestSlot slot, Supplier<T> supplier) {
        TargetProfileContext previous = TARGET_PROFILE_CONTEXT.get();
        TARGET_PROFILE_CONTEXT.set(new TargetProfileContext(
                profileForSlot(data, slot),
                slot == ActiveQuestSlot.NORMAL && FirstDailyChoiceService.isActive(data),
                modernSmithContract(data, slot)));
        try {
            return supplier.get();
        } finally {
            if (previous == null) {
                TARGET_PROFILE_CONTEXT.remove();
            } else {
                TARGET_PROFILE_CONTEXT.set(previous);
            }
        }
    }

    private static void withTargetProfile(PlayerQuestData data, ActiveQuestSlot slot, Runnable action) {
        withTargetProfile(data, slot, () -> {
            action.run();
            return null;
        });
    }

    private static int tunedTarget(int baseTarget, String salt) {
        TargetProfileContext context = TARGET_PROFILE_CONTEXT.get();
        if (context != null && context.introductory()) {
            return FirstDailyChoiceService.introductoryTarget(salt, baseTarget);
        }
        return RepeatableTargetTuning.adjust(baseTarget, contextTargetProfile(), salt);
    }

    public static Component previewFirstChoiceProgressLine(ServerLevel world, UUID playerId,
                                                           DailyQuestType questType) {
        DailyQuestDefinition definition = definitionFor(questType);
        if (world == null || playerId == null || definition == null
                || !FirstDailyChoiceService.choices().contains(questType)) {
            return Component.empty();
        }
        TargetProfileContext previous = TARGET_PROFILE_CONTEXT.get();
        TARGET_PROFILE_CONTEXT.set(new TargetProfileContext(RepeatableTargetProfile.LIGHT, true, true, true));
        try {
            return definition.progressLine(world, playerId);
        } finally {
            if (previous == null) TARGET_PROFILE_CONTEXT.remove();
            else TARGET_PROFILE_CONTEXT.set(previous);
        }
    }

    public static Component previewOfferedProgress(ServerLevel world, UUID playerId, DailyChoiceService.Offer offer) {
        return withOfferProfile(QuestPartyService.rewardDailyProfile(world, playerId, offer.type(), offer.profile()),
                () -> definitionFor(offer.type()).progressLine(world, playerId));
    }

    public static DailyQuestCompletion previewOfferedCompletion(ServerLevel world, UUID playerId, DailyChoiceService.Offer offer) {
        return withOfferProfile(QuestPartyService.rewardDailyProfile(world, playerId, offer.type(), offer.profile()),
                () -> definitionFor(offer.type()).completionFor(world));
    }

    private static <T> T withOfferProfile(RepeatableTargetProfile profile, Supplier<T> supplier) {
        TargetProfileContext previous = TARGET_PROFILE_CONTEXT.get();
        TARGET_PROFILE_CONTEXT.set(new TargetProfileContext(profile, false, true, true));
        try { return supplier.get(); }
        finally {
            if (previous == null) TARGET_PROFILE_CONTEXT.remove();
            else TARGET_PROFILE_CONTEXT.set(previous);
        }
    }

    public static DailyQuestCompletion previewFirstChoiceCompletion(ServerLevel world,
                                                                     DailyQuestType questType) {
        DailyQuestDefinition definition = definitionFor(questType);
        if (world == null || definition == null || !FirstDailyChoiceService.choices().contains(questType)) {
            return null;
        }
        TargetProfileContext previous = TARGET_PROFILE_CONTEXT.get();
        TARGET_PROFILE_CONTEXT.set(new TargetProfileContext(RepeatableTargetProfile.LIGHT, true, true, true));
        try {
            return definition.completionFor(world);
        } finally {
            if (previous == null) TARGET_PROFILE_CONTEXT.remove();
            else TARGET_PROFILE_CONTEXT.set(previous);
        }
    }

    private static ItemStack tunedRewardStack(ItemStack reward) {
        return RepeatableRewardTuning.adjustRewardStack(reward, contextTargetProfile());
    }

    public static DailyQuestCompletion previewCompletion(ServerLevel world, UUID playerId, DailyQuestType questType, boolean bonus) {
        if (world == null || playerId == null || questType == null) {
            return null;
        }
        DailyQuestDefinition definition = definitionFor(questType);
        if (definition == null) {
            return null;
        }
        PlayerQuestData data = data(world, playerId);
        return withTargetProfile(data, bonus ? ActiveQuestSlot.BONUS : ActiveQuestSlot.NORMAL,
                () -> definition.completionFor(world));
    }

    /** Read-only instructions and complete hand-in bundle under the correct saved target profile. */
    public static List<Component> descriptionLines(ServerLevel world, UUID playerId, DailyQuestType type, boolean bonus) {
        if(definitionFor(type)==null)return List.of();
        return withTargetProfile(data(world,playerId),bonus?ActiveQuestSlot.BONUS:ActiveQuestSlot.NORMAL,
                () -> descriptionWithCurrentProfile(world,playerId,type));
    }
    public static List<Component> previewOfferedDescription(ServerLevel world,UUID playerId,DailyChoiceService.Offer offer) {
        return withOfferProfile(QuestPartyService.rewardDailyProfile(world,playerId,offer.type(),offer.profile()),
                () -> descriptionWithCurrentProfile(world,playerId,offer.type()));
    }
    public static List<Component> previewFirstChoiceDescription(ServerLevel world,UUID playerId,DailyQuestType type) {
        TargetProfileContext previous=TARGET_PROFILE_CONTEXT.get();
        TARGET_PROFILE_CONTEXT.set(new TargetProfileContext(RepeatableTargetProfile.LIGHT,true,true,true));
        try { return descriptionWithCurrentProfile(world,playerId,type); }
        finally { if(previous==null)TARGET_PROFILE_CONTEXT.remove();else TARGET_PROFILE_CONTEXT.set(previous); }
    }
    private static List<Component> descriptionWithCurrentProfile(ServerLevel world,UUID playerId,DailyQuestType type) {
            var lines=new ArrayList<Component>(definitionFor(type).descriptionLines(world,playerId));
            if(lines.isEmpty()) return List.copyOf(lines);
            var tail=lines.getLast().copy();
            if(type==DailyQuestType.SMITH_SMELTING) {
                delivery(tail,net.minecraft.world.item.Items.RAW_IRON,smithSmeltRawDeliveryTarget());
                delivery(tail,net.minecraft.world.item.Items.IRON_INGOT,smithSmeltIngotTarget());
            } else if(type==DailyQuestType.RIVER_MEAL) {
                de.quest.quest.QuestRuleText.appendDelivery(tail,Component.translatable("quest.village-quest.instructions.fish_delivery",riverCookedFishTarget()));
            }
            lines.set(lines.size()-1,tail); return List.copyOf(lines);
    }
    private static void delivery(net.minecraft.network.chat.MutableComponent text,net.minecraft.world.item.Item item,int amount) {
        if(amount>0)de.quest.quest.QuestRuleText.appendDelivery(text,Component.translatable("quest.village-quest.instructions.delivery",amount,Component.translatable(item.getDescriptionId())));
    }

    public static Component previewProgressLine(ServerLevel world, UUID playerId, boolean bonus) {
        PlayerQuestData data = data(world, playerId);
        DailyQuestType choice = bonus && hasBonusChoiceToday(data)
                ? data.getBonusChoice()
                : ensureQuestChoice(world, playerId, data);
        DailyQuestDefinition definition = definitionFor(choice);
        if (definition == null) {
            return Component.empty();
        }
        return withTargetProfile(data, bonus ? ActiveQuestSlot.BONUS : ActiveQuestSlot.NORMAL,
                () -> definition.progressLine(world, playerId));
    }

    public static boolean isQuestReady(ServerLevel world, ServerPlayer player, boolean bonus) {
        if (world == null || player == null) {
            return false;
        }
        UUID playerId = player.getUUID();
        PlayerQuestData data = data(world, playerId);
        DailyQuestType choice = bonus && hasBonusChoiceToday(data)
                ? data.getBonusChoice()
                : activeQuestChoice(world, playerId);
        DailyQuestDefinition definition = definitionFor(choice);
        if (definition == null) {
            return false;
        }
        return withTargetProfile(data, bonus ? ActiveQuestSlot.BONUS : ActiveQuestSlot.NORMAL,
                () -> definition.isComplete(world, player));
    }

    public static Component claimBlockedMessage(ServerLevel world, ServerPlayer player, boolean bonus) {
        if (world == null || player == null) {
            return null;
        }
        UUID playerId = player.getUUID();
        PlayerQuestData data = data(world, playerId);
        DailyQuestType choice = bonus && hasBonusChoiceToday(data)
                ? data.getBonusChoice()
                : activeQuestChoice(world, playerId);
        DailyQuestDefinition definition = definitionFor(choice);
        if (definition == null) {
            return null;
        }
        return withTargetProfile(data, bonus ? ActiveQuestSlot.BONUS : ActiveQuestSlot.NORMAL,
                () -> definition.claimBlockedMessage(world, player));
    }

    public static boolean setQuestChoiceForToday(ServerLevel world, UUID playerId, DailyQuestType quest) {
        if (quest == null) {
            return false;
        }
        PlayerQuestData data = data(world, playerId);
        markDailyDiscovered(world, playerId);
        long day = currentDay();
        data.setDailyChoice(quest);
        data.setDailyChoiceDay(day);
        data.setDailyTargetProfile(rollTargetProfile(world));
        resetProgressFor(data);
        data.setBonusRewardDay(PlayerQuestData.UNSET_DAY);
        data.setBonusAcceptedDay(PlayerQuestData.UNSET_DAY);
        data.setBonusChoice(null);
        data.setBonusChoiceDay(PlayerQuestData.UNSET_DAY);
        data.setBonusTargetProfile(RepeatableTargetProfile.NORMAL);
        clearPendingOffers(data);
        setDirty(world);
        return true;
    }

    public static boolean adminResetDailyState(ServerLevel world, UUID playerId) {
        if (playerId == null) {
            return false;
        }

        PlayerQuestData data = data(world, playerId);
        data.vanillaRewards().forget("daily");
        data.vanillaRewards().forget("bonus");
        boolean changed = false;
        long day = currentDay();

        if (!data.getDailyIntState().isEmpty() || !data.getDailyFlags().isEmpty()) {
            data.clearDailyProgress();
            changed = true;
        }
        if (data.getProgressDay() != PlayerQuestData.UNSET_DAY) {
            data.setProgressDay(PlayerQuestData.UNSET_DAY);
            changed = true;
        }
        if (data.getAcceptedDay() == day) {
            data.setAcceptedDay(PlayerQuestData.UNSET_DAY);
            changed = true;
        }
        if (data.getDailyChoiceDay() == day || data.getDailyChoice() != null) {
            data.setDailyChoice(null);
            data.setDailyChoiceDay(PlayerQuestData.UNSET_DAY);
            data.setDailyTargetProfile(RepeatableTargetProfile.NORMAL);
            changed = true;
        }
        if (data.getLastRewardDay() == day) {
            data.setLastRewardDay(PlayerQuestData.UNSET_DAY);
            changed = true;
        }
        if (data.getBonusRewardDay() == day) {
            data.setBonusRewardDay(PlayerQuestData.UNSET_DAY);
            changed = true;
        }
        if (data.getBonusAcceptedDay() == day) {
            data.setBonusAcceptedDay(PlayerQuestData.UNSET_DAY);
            changed = true;
        }
        if (data.getBonusChoiceDay() == day || data.getBonusChoice() != null) {
            data.setBonusChoice(null);
            data.setBonusChoiceDay(PlayerQuestData.UNSET_DAY);
            data.setBonusTargetProfile(RepeatableTargetProfile.NORMAL);
            changed = true;
        }
        if (data.isPendingDailyOffer() || data.isPendingShardOffer() || data.isPendingBonusOffer()) {
            clearPendingOffers(data);
            changed = true;
        }

        if (changed) {
            setDirty(world);
        }
        return changed;
    }

    public static DailyQuestType adminPrepareNextDaily(ServerLevel world, UUID playerId) {
        if (playerId == null) {
            return null;
        }

        PlayerQuestData data = data(world, playerId);
        data.vanillaRewards().forget("daily");
        data.vanillaRewards().forget("bonus");
        DailyQuestType previousChoice = ensureQuestChoice(world, playerId, data);
        long day = currentDay();
        boolean changed = false;

        if (!data.getDailyIntState().isEmpty() || !data.getDailyFlags().isEmpty()) {
            data.clearDailyProgress();
            changed = true;
        }
        if (data.getProgressDay() != PlayerQuestData.UNSET_DAY) {
            data.setProgressDay(PlayerQuestData.UNSET_DAY);
            changed = true;
        }
        if (data.getAcceptedDay() == day) {
            data.setAcceptedDay(PlayerQuestData.UNSET_DAY);
            changed = true;
        }
        if (data.getLastRewardDay() == day) {
            data.setLastRewardDay(PlayerQuestData.UNSET_DAY);
            changed = true;
        }
        if (data.getBonusRewardDay() == day) {
            data.setBonusRewardDay(PlayerQuestData.UNSET_DAY);
            changed = true;
        }
        if (data.getBonusAcceptedDay() == day) {
            data.setBonusAcceptedDay(PlayerQuestData.UNSET_DAY);
            changed = true;
        }
        if (data.getBonusChoiceDay() == day || data.getBonusChoice() != null) {
            data.setBonusChoice(null);
            data.setBonusChoiceDay(PlayerQuestData.UNSET_DAY);
            data.setBonusTargetProfile(RepeatableTargetProfile.NORMAL);
            changed = true;
        }
        if (data.isPendingDailyOffer() || data.isPendingShardOffer() || data.isPendingBonusOffer()) {
            clearPendingOffers(data);
            changed = true;
        }

        long simulatedPreviousDay = day - 1;
        if (data.getDailyChoiceDay() != simulatedPreviousDay) {
            data.setDailyChoiceDay(simulatedPreviousDay);
            changed = true;
        }

        if (changed) {
            setDirty(world);
        }
        return previousChoice;
    }

    public static DailyQuestType questFromString(String s) {
        if (s == null) {
            return null;
        }
        String norm = s.trim().toLowerCase();
        return switch (norm) {
            case "honey" -> DailyQuestType.HONEY;
            case "pet" -> DailyQuestType.PET_COLLAR;
            case "bakery" -> DailyQuestType.WHEAT_HARVEST;
            case "kitchen" -> DailyQuestType.POTATO_HARVEST;
            case "workshop" -> DailyQuestType.WOODCUTTING;
            case "smith" -> DailyQuestType.COAL_MINING;
            case "wool" -> DailyQuestType.WOOL_WEAVING;
            case "river" -> DailyQuestType.RIVER_MEAL;
            case "harvest" -> DailyQuestType.AUTUMN_HARVEST;
            case "smelt" -> DailyQuestType.SMITH_SMELTING;
            case "stall" -> DailyQuestType.STALL_NEW_LIFE;
            case "trade" -> DailyQuestType.VILLAGE_TRADING;
            case "market_rounds", "rounds" -> DailyQuestType.MARKET_ROUNDS;
            case "zombie" -> DailyQuestType.ZOMBIE_CULL;
            case "skeleton" -> DailyQuestType.SKELETON_PATROL;
            case "spider" -> DailyQuestType.SPIDER_SWEEP;
            case "creeper" -> DailyQuestType.CREEPER_WATCH;
            default -> null;
        };
    }

    public static QuestStatus openQuestStatus(ServerLevel world, UUID playerId) {
        DailyQuestType quest = activeQuestChoice(world, playerId);
        if (quest == null) {
            return null;
        }
        DailyQuestDefinition definition = definitionFor(quest);
        Component title = definition == null ? fallbackQuestTitle(quest) : definition.title();
        Component progress = progressLine(world, playerId, quest);
        return new QuestStatus(title, progress);
    }

    public static int getDailyQuestCount() {
        return DailyQuestGenerator.count();
    }

    public static boolean isDailyActive(ServerLevel world, UUID playerId) {
        return activeQuestSlot(world, playerId) != null;
    }

    public static boolean isDailyCompleted(ServerLevel world, UUID playerId) {
        return hasCompletedToday(world, playerId) || hasCompletedBonusToday(world, playerId);
    }

    public static DailyQuestType activeQuestType(ServerLevel world, UUID playerId) {
        return activeQuestChoice(world, playerId);
    }

    public static DailyQuestType previewQuestChoice(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return null;
        }
        return ensureQuestChoice(world, playerId);
    }

    public static DailyAdminInfo adminInfo(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return new DailyAdminInfo(null, DailyAdminState.NOT_GENERATED, false, false, PlayerQuestData.UNSET_DAY);
        }

        PlayerQuestData data = data(world, playerId);
        long day = currentDay();
        DailyQuestType choice = data.getDailyChoice();
        long choiceDay = data.getDailyChoiceDay();
        DailyAdminState state = resolveAdminState(data, day);
        return new DailyAdminInfo(choice, state, data.isPendingDailyOffer(), data.isDailyDiscovered(), choiceDay);
    }

    public static boolean canShowDailyOffer(ServerLevel world, UUID playerId) {
        return playerId != null
                && (FirstDailyChoiceService.canChoose(data(world, playerId)) || !hasCompletedToday(world, playerId))
                && !isDailyActive(world, playerId);
    }

    public static DailyQuestType adminShowDailyOffer(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null || !canShowDailyOffer(world, player.getUUID())) {
            return null;
        }
        showQuestOfferCompact(world, player);
        return adminInfo(world, player.getUUID()).quest();
    }

    public static void markDailyDiscovered(ServerLevel world, UUID playerId) {
        if (playerId == null) {
            return;
        }
        PlayerQuestData data = data(world, playerId);
        data.setDailyDiscovered(true);
        setDirty(world);
    }

    public static boolean hasDiscoveredDaily(ServerLevel world, UUID playerId) {
        if (playerId == null) {
            return false;
        }
        return data(world, playerId).isDailyDiscovered();
    }

    public static boolean hasPendingDailyOffer(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return false;
        }
        return data(world, playerId).isPendingDailyOffer();
    }

    public static boolean hasPendingQuestMasterOffer(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return false;
        }
        PlayerQuestData data = data(world, playerId);
        return data.isPendingDailyOffer()
                || data.isPendingShardOffer()
                || data.isPendingBonusOffer()
                || SpecialQuestService.hasPendingOffer(world, playerId);
    }

    public static void handleQuestMasterInteraction(ServerLevel world, ServerPlayer player) {
        handleQuestMasterInteraction(world, player, false);
    }

    public static void handleQuestMasterInteraction(ServerLevel world, ServerPlayer player, boolean skipSpecialOffer) {
        if (world == null || player == null) {
            return;
        }

        if (SpecialQuestService.handleQuestMasterInteraction(world, player, skipSpecialOffer)) {
            return;
        }

        UUID playerId = player.getUUID();
        if (FirstDailyChoiceService.canChoose(data(world, playerId))) {
            showFirstDailyChoicesCompact(world, player);
            return;
        }
        if (isBonusAcceptedToday(world, playerId) && !hasCompletedBonusToday(world, playerId)) {
            boolean done = claimFromQuestMaster(world, player);
            if (done) {
                return;
            }

            QuestStatus status = openQuestStatus(world, playerId);
            if (status != null) {
                player.sendSystemMessage(Texts.dailyTitle(status.title(), ChatFormatting.LIGHT_PURPLE), false);
                player.sendSystemMessage(status.progressLine(), false);
            }
            return;
        }

        if (hasCompletedToday(world, playerId)) {
            PlayerQuestData data = data(world, playerId);
            if (hasCompletedBonusToday(world, playerId)) {
                player.sendSystemMessage(Component.translatable("message.village-quest.questmaster.completed_all_today"), false);
                return;
            }
            if (hasBonusChoiceToday(data)) {
                showBonusQuestOfferCompact(world, player);
                return;
            }
            if (canOfferShardPrompt(world, player)) {
                showShardPrompt(world, player);
                return;
            }
            player.sendSystemMessage(Component.translatable("message.village-quest.questmaster.completed_today"), false);
            return;
        }

        if (!isAcceptedToday(world, playerId)) {
            showQuestOfferCompact(world, player);
            return;
        }

        boolean done = claimFromQuestMaster(world, player);
        if (done) {
            return;
        }

        QuestStatus status = openQuestStatus(world, playerId);
        if (status != null) {
            player.sendSystemMessage(Texts.dailyTitle(status.title(), ChatFormatting.GREEN), false);
            player.sendSystemMessage(status.progressLine(), false);
        }
    }

    public static void showQuestOfferCompact(ServerLevel world, ServerPlayer player) {
        UUID playerId = player.getUUID();
        if (FirstDailyChoiceService.canChoose(world, playerId)) {
            showFirstDailyChoicesCompact(world, player);
            return;
        }
        markDailyDiscovered(world, playerId);
        if (hasCompletedToday(world, playerId) || isDailyActive(world, playerId)) {
            return;
        }

        PlayerQuestData data = data(world, playerId);
        clearPendingOffers(data);
        data.setPendingDailyOffer(true);
        setDirty(world);

        DailyQuestType quest = ensureQuestChoice(world, playerId, data);
        DailyQuestDefinition definition = definitionFor(quest);
        Component questTitle = definition == null ? fallbackQuestTitle(quest) : definition.title();
        Component paragraph1 = definition == null ? Component.empty() : descriptionLines(world,playerId,definition.type(),data.isPendingBonusOffer()).get(0);
        Component paragraph2 = definition == null ? Component.empty() : descriptionLines(world,playerId,definition.type(),data.isPendingBonusOffer()).get(1);
        Component divider = Component.literal("------------------------------").withStyle(ChatFormatting.GRAY);
        Component accept = Component.translatable("text.village-quest.daily.offer.accept").withStyle(style -> style
                .withColor(ChatFormatting.GRAY)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/vq daily accept")));

        Component questBody = Component.empty()
                .append(divider.copy())
                .append(Component.literal("\n"))
                .append(Texts.dailyTitle(questTitle, ChatFormatting.GREEN))
                .append(Component.literal("\n\n"))
                .append(paragraph1)
                .append(Component.literal("\n\n"))
                .append(paragraph2)
                .append(Component.literal("\n\n\n"))
                .append(accept)
                .append(Component.literal("\n"))
                .append(divider.copy());
        player.sendSystemMessage(questBody, false);
    }

    private static void showFirstDailyChoicesCompact(ServerLevel world, ServerPlayer player) {
        Component divider = Component.literal("------------------------------").withStyle(ChatFormatting.GRAY);
        net.minecraft.network.chat.MutableComponent body = Component.empty()
                .append(divider.copy()).append(Component.literal("\n"))
                .append(Component.translatable("message.village-quest.guild_intro.daily_choices.title")
                        .withStyle(ChatFormatting.GOLD))
                .append(Component.literal("\n\n"))
                .append(Component.translatable("message.village-quest.guild_intro.daily_choices.body")
                        .withStyle(ChatFormatting.GRAY));
        if (FirstDailyChoiceService.isRestart(data(world, player.getUUID())))
            body.append(Component.literal("\n\n")).append(Component.translatable("screen.village-quest.guild_intro.unpaid_replay")
                    .withStyle(ChatFormatting.GRAY));
        for (DailyQuestType choice : FirstDailyChoiceService.choices()) {
            DailyQuestDefinition definition = definitionFor(choice);
            if (definition == null) continue;
            String commandKey = switch (choice) {
                case WHEAT_HARVEST -> "bakery";
                case WOODCUTTING -> "workshop";
                case WOOL_WEAVING -> "wool";
                default -> "";
            };
            body.append(Component.literal("\n\n"))
                    .append(Component.literal("â€¢ ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(definition.title().copy().withStyle(style -> style
                            .withColor(ChatFormatting.GREEN)
                            .withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand(
                                    "/vq daily choose " + commandKey))));
            for(var instruction:previewFirstChoiceDescription(world,player.getUUID(),choice))
                body.append(Component.literal("\n")).append(instruction);
        }
        body.append(Component.literal("\n")).append(divider.copy());
        player.sendSystemMessage(body, false);
    }

    private static void showShardPrompt(ServerLevel world, ServerPlayer player) {
        UUID playerId = player.getUUID();
        PlayerQuestData data = data(world, playerId);
        clearPendingOffers(data);
        data.setPendingShardOffer(true);
        setDirty(world);

        Component divider = Component.literal("------------------------------").withStyle(ChatFormatting.GRAY);
        Component title = Component.translatable("text.village-quest.daily.shard.title").withStyle(ChatFormatting.LIGHT_PURPLE);
        Component paragraph1 = Component.translatable("text.village-quest.daily.shard.body.1");
        Component paragraph2 = Component.translatable("text.village-quest.daily.shard.body.2");
        Component accept = Component.translatable("text.village-quest.daily.shard.accept").withStyle(style -> style
                .withColor(ChatFormatting.GRAY)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/vq daily accept")));

        Component body = Component.empty()
                .append(divider.copy())
                .append(Component.literal("\n"))
                .append(title)
                .append(Component.literal("\n\n"))
                .append(paragraph1)
                .append(Component.literal("\n\n"))
                .append(paragraph2)
                .append(Component.literal("\n\n\n"))
                .append(accept)
                .append(Component.literal("\n"))
                .append(divider.copy());
        player.sendSystemMessage(body, false);
    }

    private static void showBonusQuestOfferCompact(ServerLevel world, ServerPlayer player) {
        UUID playerId = player.getUUID();
        PlayerQuestData data = data(world, playerId);
        if (!hasBonusChoiceToday(data) || hasCompletedBonusToday(world, playerId) || isBonusAcceptedToday(world, playerId)) {
            return;
        }

        clearPendingOffers(data);
        data.setPendingBonusOffer(true);
        setDirty(world);

        DailyQuestDefinition definition = definitionFor(data.getBonusChoice());
        Component questTitle = definition == null ? fallbackQuestTitle(data.getBonusChoice()) : definition.title();
        Component paragraph1 = definition == null ? Component.empty() : descriptionLines(world,playerId,definition.type(),data.isPendingBonusOffer()).get(0);
        Component paragraph2 = definition == null ? Component.empty() : descriptionLines(world,playerId,definition.type(),data.isPendingBonusOffer()).get(1);
        Component divider = Component.literal("------------------------------").withStyle(ChatFormatting.GRAY);
        Component prefix = Component.translatable("text.village-quest.daily.shard.quest_prefix").withStyle(ChatFormatting.LIGHT_PURPLE);
        Component accept = Component.translatable("text.village-quest.daily.offer.accept").withStyle(style -> style
                .withColor(ChatFormatting.GRAY)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/vq daily accept")));

        Component questBody = Component.empty()
                .append(divider.copy())
                .append(Component.literal("\n"))
                .append(prefix)
                .append(Component.literal("\n"))
                .append(Texts.dailyTitle(questTitle, ChatFormatting.LIGHT_PURPLE))
                .append(Component.literal("\n\n"))
                .append(paragraph1)
                .append(Component.literal("\n\n"))
                .append(paragraph2)
                .append(Component.literal("\n\n\n"))
                .append(accept)
                .append(Component.literal("\n"))
                .append(divider.copy());
        player.sendSystemMessage(questBody, false);
    }

    public static void onServerTick(MinecraftServer server) {
        ServerLevel world = server.overworld();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID playerId = player.getUUID();
            PlayerQuestData data = data(world, playerId);
            ensureCurrentProgressDay(data);

            DailyQuestDefinition definition = activeDefinition(world, playerId);
            if (definition != null) {
                withTargetProfile(data, activeQuestSlot(world, playerId), () -> definition.onServerTick(world, player));
            }
        }
    }

    public static void sendCurrentProgressActionbar(ServerLevel world, ServerPlayer player) {
        DailyQuestDefinition definition = activeDefinition(world, player.getUUID());
        if (definition == null) {
            return;
        }
        DailyQuestType type = activeQuestChoice(world, player.getUUID());
        PlayerQuestData data = data(world, player.getUUID());
        if (isSharedNormalDaily(world, player.getUUID(), type)) {
            for (UUID memberId : QuestPartyService.activeDailyMembers(world, player.getUUID(), type, false)) {
                ServerPlayer member = world.getServer().getPlayerList().getPlayer(memberId);
                if (member != null) {
                    PlayerQuestData memberData = data(world, memberId);
                    member.sendSystemMessage(withTargetProfile(memberData, ActiveQuestSlot.NORMAL, () -> definition.progressLine(world, memberId)), true);
                }
            }
            return;
        }
        player.sendSystemMessage(withTargetProfile(data, activeQuestSlot(world, player.getUUID()), () -> definition.progressLine(world, player.getUUID())), true);
    }

    public static void onSuccessfulPetCollarRecolor(ServerLevel world, ServerPlayer player) {
        DailyQuestDefinition definition = activeDefinition(world, player.getUUID());
        if (definition instanceof PetCollarDailyQuest) {
            withTargetProfile(
                    data(world, player.getUUID()),
                    activeQuestSlot(world, player.getUUID()),
                    () -> PetCollarDailyQuest.trackSuccessfulRecolor(world, player)
            );
        }
    }

    public static void onBeeNestInteract(ServerLevel world, ServerPlayer player, net.minecraft.world.level.block.state.BlockState state, ItemStack inHand) {
        DailyQuestDefinition definition = activeDefinition(world, player.getUUID());
        if (definition != null) {
            withTargetProfile(data(world, player.getUUID()), activeQuestSlot(world, player.getUUID()), () -> definition.onBeeNestInteract(world, player, state, inHand));
        }
    }

    public static void onBlockBreak(ServerLevel world, ServerPlayer player, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        DailyQuestDefinition definition = activeDefinition(world, player.getUUID());
        if (definition != null) {
            withTargetProfile(data(world, player.getUUID()), activeQuestSlot(world, player.getUUID()), () -> definition.onBlockBreak(world, player, pos, state));
        }
        WeeklyQuestService.onBlockBreak(world, player, pos, state);
    }

    /** Captures the accepted daily so a queued tree cannot advance a replacement quest. */
    public static java.util.function.IntConsumer captureWoodcuttingProgress(ServerLevel world, ServerPlayer player) {
        UUID playerId = player.getUUID();
        if (!(activeDefinition(world, playerId) instanceof de.quest.content.daily.WoodcuttingDailyQuest quest)) {
            return null;
        }
        PlayerQuestData accepted = data(world, playerId);
        long revision = accepted.dailyAcceptanceRevision();
        ActiveQuestSlot slot = activeQuestSlot(world, playerId);
        return count -> {
            if (world.getServer().getPlayerList().getPlayer(playerId) == player && player.level() == world
                    && data(world, playerId) == accepted && accepted.dailyAcceptanceRevision() == revision
                    && activeQuestSlot(world, playerId) == slot) {
                withTargetProfile(accepted, slot, () -> quest.onLogsChopped(world, player, count));
            }
        };
    }

    public static void onEntityUse(ServerLevel world, ServerPlayer player, net.minecraft.world.entity.Entity entity, ItemStack inHand) {
        DailyQuestDefinition definition = activeDefinition(world, player.getUUID());
        if (definition != null) {
            withTargetProfile(data(world, player.getUUID()), activeQuestSlot(world, player.getUUID()), () -> definition.onEntityUse(world, player, entity, inHand));
        }
        WeeklyQuestService.onEntityUse(world, player, entity, inHand);
    }

    public static void onSheepSheared(ServerLevel world, ServerPlayer player, net.minecraft.world.entity.animal.sheep.Sheep sheep) {
        DailyQuestDefinition definition = activeDefinition(world, player.getUUID());
        if (definition != null) {
            withTargetProfile(data(world, player.getUUID()), activeQuestSlot(world, player.getUUID()), () -> definition.onSheepSheared(world, player, sheep));
        }
        WeeklyQuestService.onSheepSheared(world, player, sheep);
        StoryQuestService.onSheepSheared(world, player, sheep);
    }

    public static void onTrackedItemPickup(ServerLevel world, ServerPlayer player, ItemStack stack, int count) {
        DailyQuestDefinition definition = activeDefinition(world, player.getUUID());
        if (definition != null) {
            withTargetProfile(data(world, player.getUUID()), activeQuestSlot(world, player.getUUID()), () -> definition.onTrackedItemPickup(world, player, stack, count));
        }
        WeeklyQuestService.onTrackedItemPickup(world, player, stack, count);
        StoryQuestService.onTrackedItemPickup(world, player, stack, count);
        SpecialQuestService.onTrackedItemPickup(world, player, stack, count);
        de.quest.guildtown.GuildTownService.onTrackedItemPickup(world, player, stack, count);
    }

    public static void onFurnaceOutput(ServerLevel world, ServerPlayer player, ItemStack stack) {
        DailyQuestDefinition definition = activeDefinition(world, player.getUUID());
        if (definition != null) {
            withTargetProfile(data(world, player.getUUID()), activeQuestSlot(world, player.getUUID()), () -> definition.onFurnaceOutput(world, player, stack));
        }
        StoryQuestService.onFurnaceOutput(world, player, stack);
        WeeklyQuestService.onFurnaceOutput(world, player, stack);
        PilgrimContractService.onFurnaceOutput(world, player, stack);
        de.quest.guildtown.GuildTownService.onFurnaceOutput(world, player, stack);
    }

    public static void onVillagerTrade(ServerLevel world, ServerPlayer player, ItemStack stack) {
        DailyQuestDefinition definition = activeDefinition(world, player.getUUID());
        if (definition != null) {
            withTargetProfile(data(world, player.getUUID()), activeQuestSlot(world, player.getUUID()), () -> definition.onVillagerTrade(world, player, stack));
        }
        StoryQuestService.onVillagerTrade(world, player, stack);
        WeeklyQuestService.onVillagerTrade(world, player, stack);
        SpecialQuestService.onVillagerTrade(world, player, stack);
        PilgrimContractService.onVillagerTrade(world, player, stack);
        de.quest.guildtown.GuildTownService.onVillagerTrade(world, player);
    }

    public static void onAnimalLove(ServerLevel world, ServerPlayer player, Animal animal) {
        DailyQuestDefinition definition = activeDefinition(world, player.getUUID());
        if (definition != null) {
            withTargetProfile(data(world, player.getUUID()), activeQuestSlot(world, player.getUUID()), () -> definition.onAnimalLove(world, player, animal));
        }
        StoryQuestService.onAnimalLove(world, player, animal);
        WeeklyQuestService.onAnimalLove(world, player, animal);
        SpecialQuestService.onAnimalLove(world, player, animal);
        PilgrimContractService.onAnimalLove(world, player, animal);
        de.quest.guildtown.GuildTownService.onAnimalLove(world, player, animal);
    }

    public static void onMonsterKill(ServerLevel world, ServerPlayer player, Entity killedEntity) {
        DailyQuestDefinition definition = activeDefinition(world, player.getUUID());
        if (definition != null) {
            withTargetProfile(data(world, player.getUUID()), activeQuestSlot(world, player.getUUID()), () -> definition.onMonsterKill(world, player, killedEntity));
        }
        WeeklyQuestService.onMonsterKill(world, player, killedEntity);
    }

    public static boolean completeIfEligible(ServerLevel world, ServerPlayer player) {
        return completeIfEligible(world, player, false);
    }

    public static void recordWheatFunnel(ServerLevel world, ServerPlayer player, String step) {
        var slot = activeQuestSlot(world, player.getUUID());
        if (slot != null) de.quest.network.GameplayStatsEvent.send(player, "funnel",
                slot == ActiveQuestSlot.BONUS ? "bonus_wheat_harvest" : "daily_wheat_harvest", step);
    }

    public static boolean claimFromQuestMaster(ServerLevel world, ServerPlayer player) {
        return completeIfEligible(world, player, true);
    }

    private static boolean completeIfEligible(ServerLevel world, ServerPlayer player, boolean questMasterClaim) {
        if (de.quest.shrine.VillageIntroRequestService.blocksActions(world,player.getUUID())) return false;
        UUID playerId = player.getUUID();
        ActiveQuestSlot slot = activeQuestSlot(world, playerId);
        if (slot == null) {
            return false;
        }

        DailyQuestDefinition definition = activeDefinition(world, playerId);
        if (definition == null) {
            return false;
        }
        if (!questMasterClaim && definition.completionMode(world) == QuestCompletionMode.QUESTMASTER_TURN_IN) {
            return false;
        }
        PlayerQuestData data = data(world, playerId);
        DailyQuestType questType = activeQuestChoice(world, playerId);
        if (slot == ActiveQuestSlot.NORMAL && data.getLastRewardDay() == currentDay()) {
            player.sendSystemMessage(Component.translatable("screen.village-quest.questmaster.daily.completed_today"), false);
            return false;
        }
        if (FirstDailyChoiceService.isActive(data)
                && !de.quest.reward.VanillaRewardService.prepare(world,player,"daily","intro",
                    questType.name()+":"+data.getAcceptedDay(),data.getDailyTargetProfile(),() -> claimFromQuestMaster(world,player))) return false;
        boolean shared = slot == ActiveQuestSlot.NORMAL && isSharedNormalDaily(world, playerId, questType);
        boolean requirementsConsumed = slot == ActiveQuestSlot.NORMAL && (shared
                ? QuestPartyService.dailyTurnInRequirementsConsumed(world, playerId, questType)
                : data.hasDailyFlag(DailyQuestKeys.SHARED_TURN_IN_CONSUMED));
        if (!requirementsConsumed && !withTargetProfile(data, slot, () -> definition.isComplete(world, player))) {
            Component blocked = withTargetProfile(data, slot, () -> definition.claimBlockedMessage(world, player));
            if (questType == DailyQuestType.WHEAT_HARVEST) {
                boolean materials = blocked != null
                        && blocked.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents reason
                        && reason.getKey().startsWith("text.village-quest.turnin_missing.");
                recordWheatFunnel(world, player, materials ? "turnin_materials" : "turnin_progress");
            }
            if (blocked != null) player.sendSystemMessage(blocked, false);
            else if (questMasterClaim) {
                Component objective = withTargetProfile(data, slot, () -> definition.progressLine(world, playerId));
                if (!objective.getString().isBlank()) player.sendSystemMessage(objective, false);
            }
            return false;
        }
        DailyQuestCompletion completion = withTargetProfile(data, slot, () -> definition.completionFor(world));
        if (!canQueueCompletion(world, player, slot, completion, questMasterClaim)) return false;
        if (!requirementsConsumed
                && !withTargetProfile(data, slot, () -> definition.consumeCompletionRequirements(world, player))) {
            if (questType == DailyQuestType.WHEAT_HARVEST) recordWheatFunnel(world, player, "turnin_materials");
            return false;
        }
        if (!requirementsConsumed && shared) {
            QuestPartyService.markDailyTurnInRequirementsConsumed(world, playerId, questType);
        }

        boolean allowMagicShardDrop = slot == ActiveQuestSlot.NORMAL;
        if (shared) {
            List<ServerPlayer> recipients = onlinePlayers(world, QuestPartyService.activeDailyMembers(world, playerId, questType, false));
            boolean completed = false;
            for (ServerPlayer recipient : recipients) {
                if (de.quest.shrine.VillageIntroRequestService.blocksActions(world,recipient.getUUID())
                        || !canQueueCompletion(world, recipient, ActiveQuestSlot.NORMAL, completion, true)) continue;
                boolean storyWasUnlocked = QuestMasterProgressionService.isStoryCategoryUnlocked(world, recipient.getUUID());
                if (!deliverCompletion(world, recipient, questType, completion, true)) continue;
                completed = true;
                markCompletedToday(world, recipient.getUUID());
                de.quest.reputation.SocialReputationService.recordQuestCompletion(world.getServer(), recipient.getUUID(),
                        de.quest.reputation.SocialReputationRules.BenefitKind.DAILY, currentDay(), "normal");
                if (FirstDailyChoiceService.complete(data(world, recipient.getUUID()))) {
                    VillageWelcomeService.unlockAfterFirstDaily(world, recipient);
                }
                QuestMasterProgressionService.onNormalDailyCompleted(world, recipient, storyWasUnlocked);
                refreshQuestUi(world, recipient.getUUID());
            }
            QuestPartyService.clearDailySessionIfFinished(world, playerId, questType);
            return completed;
        }
        boolean storyWasUnlocked = QuestMasterProgressionService.isStoryCategoryUnlocked(world, playerId);
        if (!deliverCompletion(world, player, questType, completion, allowMagicShardDrop)) return false;
        de.quest.reputation.SocialReputationService.recordQuestCompletion(world.getServer(), playerId,
                de.quest.reputation.SocialReputationRules.BenefitKind.DAILY, currentDay(),
                slot == ActiveQuestSlot.BONUS ? "bonus" : "normal");
        if (slot == ActiveQuestSlot.BONUS) {
            markBonusCompletedToday(world, playerId);
        } else {
            markCompletedToday(world, playerId);
            if (FirstDailyChoiceService.complete(data)) {
                VillageWelcomeService.unlockAfterFirstDaily(world, player);
            }
            QuestMasterProgressionService.onNormalDailyCompleted(world, player, storyWasUnlocked);
        }
        refreshQuestUi(world, playerId);
        return true;
    }

    public static boolean adminForceCompleteDaily(ServerLevel world, ServerPlayer player) {
        if (player != null && de.quest.shrine.VillageIntroRequestService.blocksActions(world,player.getUUID())) return false;
        if (world == null || player == null) {
            return false;
        }

        UUID playerId = player.getUUID();
        ActiveQuestSlot slot = activeQuestSlot(world, playerId);
        if (slot == null) {
            return false;
        }

        DailyQuestDefinition definition = activeDefinition(world, playerId);
        if (definition == null) {
            return false;
        }

        DailyQuestType questType = activeQuestChoice(world, playerId);
        boolean allowMagicShardDrop = slot == ActiveQuestSlot.NORMAL;
        DailyQuestCompletion completion = withTargetProfile(data(world, playerId), slot, () -> definition.completionFor(world));
        if (!canQueueCompletion(world, player, slot, completion, true)) return false;
        if (slot == ActiveQuestSlot.NORMAL && isSharedNormalDaily(world, playerId, questType)) {
            List<ServerPlayer> recipients = onlinePlayers(world, QuestPartyService.activeDailyMembers(world, playerId, questType, false));
            boolean completed = false;
            for (ServerPlayer recipient : recipients) {
                if (de.quest.shrine.VillageIntroRequestService.blocksActions(world,recipient.getUUID())
                        || !canQueueCompletion(world, recipient, ActiveQuestSlot.NORMAL, completion, true)) continue;
                boolean storyWasUnlocked = QuestMasterProgressionService.isStoryCategoryUnlocked(world, recipient.getUUID());
                if (!deliverCompletion(world, recipient, questType, completion, allowMagicShardDrop)) continue;
                completed = true;
                markCompletedToday(world, recipient.getUUID());
                if (FirstDailyChoiceService.complete(data(world, recipient.getUUID()))) {
                    VillageWelcomeService.unlockAfterFirstDaily(world, recipient);
                }
                QuestMasterProgressionService.onNormalDailyCompleted(world, recipient, storyWasUnlocked);
                refreshQuestUi(world, recipient.getUUID());
            }
            QuestPartyService.clearDailySessionIfFinished(world, playerId, questType);
            return completed;
        }
        boolean storyWasUnlocked = QuestMasterProgressionService.isStoryCategoryUnlocked(world, playerId);
        if (!deliverCompletion(world, player, questType, completion, allowMagicShardDrop)) return false;
        if (slot == ActiveQuestSlot.BONUS) {
            markBonusCompletedToday(world, playerId);
        } else {
            markCompletedToday(world, playerId);
            if (FirstDailyChoiceService.complete(data(world, playerId))) {
                VillageWelcomeService.unlockAfterFirstDaily(world, player);
            }
            QuestMasterProgressionService.onNormalDailyCompleted(world, player, storyWasUnlocked);
        }
        refreshQuestUi(world, playerId);
        return true;
    }

    private static void appendRewardLine(net.minecraft.network.chat.MutableComponent body, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        body.append(Component.empty().append(Component.literal("    ")).append(formatRewardLine(stack)))
                .append(Component.literal("\n"));
    }

    private static void appendCurrencyRewardLine(net.minecraft.network.chat.MutableComponent body, long amount) {
        if (amount <= 0L) {
            return;
        }
        body.append(Component.empty()
                        .append(Component.literal("    "))
                        .append(CurrencyService.formatDelta(amount)))
                .append(Component.literal("\n"));
    }

    private static void appendTextRewardLine(net.minecraft.network.chat.MutableComponent body, Component line) {
        if (line == null || line.getString().isEmpty()) {
            return;
        }
        body.append(Component.empty()
                        .append(Component.literal("    "))
                        .append(line))
                .append(Component.literal("\n"));
    }

    private static boolean deliverCompletion(ServerLevel world,
                                          ServerPlayer player,
                                          DailyQuestType questType,
                                          DailyQuestCompletion completion,
                                          boolean allowMagicShardDrop) {
        ItemStack bonusReward = allowMagicShardDrop ? maybeRollMagicShardReward(world, player.getUUID()) : ItemStack.EMPTY;
        if (!de.quest.reward.VanillaRewardService.queueQuestGoods(world, player, completion.rewardB(), completion.rewardC(), bonusReward)) return false;
        String extraSlot = activeQuestSlot(world, player.getUUID()) == ActiveQuestSlot.BONUS ? "bonus" : "daily";
        PlayerQuestData accepted = data(world, player.getUUID());
        long acceptedDay = extraSlot.equals("bonus") ? accepted.getBonusAcceptedDay() : accepted.getAcceptedDay();
        de.quest.reward.VanillaRewardService.complete(world, player, extraSlot, questType.name() + ":" + acceptedDay);
        ReputationService.ReputationTrack track = completion.reputationTrack();
        long actualCurrencyReward = ProsperityService.applyFestivalBonus(world, player.getUUID(),
                completion.currencyReward() + VillageProjectService.bonusCurrency(world, player.getUUID(), track));
        if (actualCurrencyReward > 0L) {
            CurrencyService.addBalance(world, player.getUUID(), actualCurrencyReward);
        }
        int actualReputationReward = 0;
        if (track != null && completion.reputationAmount() > 0) {
            actualReputationReward = VillageProjectService.applyReputationReward(world, player.getUUID(), track, completion.reputationAmount());
        }
        int projectExperienceBonus = VillageProjectService.bonusLevels(world, player.getUUID(), track);
        QuestExperienceService.grant(
                player,
                completion.levels(),
                projectExperienceBonus,
                QuestExperienceService.RewardType.DAILY
        );

        Component divider = Component.literal("------------------------------").withStyle(ChatFormatting.GRAY);
        Component rewardsTitle = Component.translatable("text.village-quest.daily.rewards").withStyle(ChatFormatting.GRAY);
        Component levelLine = Component.empty().append(Component.literal("    "))
                .append(QuestExperienceService.rewardLine(
                        completion.levels(),
                        projectExperienceBonus,
                        QuestExperienceService.RewardType.DAILY
                ));

        net.minecraft.network.chat.MutableComponent rewardBody = Component.empty()
                .append(divider.copy()).append(Component.literal("\n"))
                .append(Texts.completedTitle(completion.title(), ChatFormatting.GREEN))
                .append(Component.literal("\n\n"))
                .append(completion.completionLine1()).append(Component.literal("\n"))
                .append(completion.completionLine2()).append(Component.literal("\n\n"))
                .append(completion.completionLine3()).append(Component.literal("\n\n"))
                .append(rewardsTitle).append(Component.literal(":\n\n"));

        appendCurrencyRewardLine(rewardBody, actualCurrencyReward);
        if (track != null && actualReputationReward > 0) {
            appendTextRewardLine(rewardBody, ReputationService.formatRewardLine(track, actualReputationReward));
        }
        appendTextRewardLine(rewardBody, VillageProjectService.formatBonusRewardLine(world, player.getUUID(), track));
        appendTextRewardLine(rewardBody, VillageProjectService.formatRewardEchoLine(world, player.getUUID(), track));
        appendRewardLine(rewardBody, completion.rewardB());
        appendRewardLine(rewardBody, completion.rewardC());
        appendRewardLine(rewardBody, bonusReward);
        rewardBody.append(levelLine).append(Component.literal("\n"))
                .append(divider.copy());

        player.sendSystemMessage(rewardBody, false);
        world.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.9f, 1.0f);
        return true;
    }

    private static boolean canQueueCompletion(ServerLevel world, ServerPlayer player, ActiveQuestSlot slot,
                                              DailyQuestCompletion completion, boolean notifyPlayer) {
        int slots = (completion.rewardB().isEmpty() ? 0 : 1) + (completion.rewardC().isEmpty() ? 0 : 1);
        if (slot == ActiveQuestSlot.NORMAL && ModItems.MAGIC_SHARD != null) slots++;
        return de.quest.reward.VanillaRewardService.canQueueQuestGoods(world, player, slots, notifyPlayer);
    }

    private static ItemStack maybeRollMagicShardReward(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null || ModItems.MAGIC_SHARD == null) {
            return ItemStack.EMPTY;
        }

        PlayerQuestData data = data(world, playerId);
        if (!data.isStarterShardGranted()) {
            data.setStarterShardGranted(true);
            setDirty(world);
            if (!hasHistoricalQuestCompletionEvidence(data)) {
                return new ItemStack(ModItems.MAGIC_SHARD);
            }
        }

        if (world.getRandom().nextFloat() >= MAGIC_SHARD_DROP_CHANCE) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(ModItems.MAGIC_SHARD);
    }

    private static boolean hasHistoricalQuestCompletionEvidence(PlayerQuestData data) {
        if (data == null) {
            return false;
        }
        return data.getLastRewardDay() != PlayerQuestData.UNSET_DAY
                || data.getBonusRewardDay() != PlayerQuestData.UNSET_DAY
                || !data.getReputationState().isEmpty()
                || data.getShardRelicQuestStage() != ShardRelicQuestStage.NONE
                || data.getMerchantSealQuestStage() != RelicQuestStage.NONE
                || data.getShepherdFluteQuestStage() != RelicQuestStage.NONE
                || data.getApiaristSmokerQuestStage() != RelicQuestStage.NONE
                || data.getSurveyorCompassQuestStage() != RelicQuestStage.NONE;
    }

    private static DailyAdminState resolveAdminState(PlayerQuestData data, long day) {
        if (data.hasActiveDaily()) return DailyAdminState.ACTIVE;
        if (data.getLastRewardDay() == day) {
            return DailyAdminState.COMPLETED;
        }
        if (data.hasActiveDaily()) {
            return DailyAdminState.ACTIVE;
        }

        DailyQuestType choice = data.getDailyChoice();
        long choiceDay = data.getDailyChoiceDay();
        if (choice == null) {
            return DailyAdminState.NOT_GENERATED;
        }
        if (choiceDay == day) {
            return data.isPendingDailyOffer()
                    ? DailyAdminState.OFFER_PENDING
                    : DailyAdminState.OFFER_AVAILABLE;
        }
        if (choiceDay == day - 1) {
            return DailyAdminState.NEXTDAY_PREPARED;
        }
        return DailyAdminState.NOT_GENERATED;
    }

    public static int countInventoryItem(Player player, Item item) {
        return DailyQuestInventory.count(player, item);
    }

    public static int countInventoryItems(Player player, Item... items) {
        return DailyQuestInventory.count(player, items);
    }

    public static boolean consumeInventoryItem(Player player, Item item, int amount) {
        return DailyQuestInventory.consume(player, item, amount);
    }

    public static boolean consumeInventoryItems(Player player, int amount, Item... items) {
        return DailyQuestInventory.consume(player, amount, items);
    }

    public static int getCraftedStat(ServerPlayer player, Item item) {
        return DailyQuestInventory.crafted(player, item);
    }

    public static int countCompletionItem(ServerLevel world, ServerPlayer player, Item item) {
        if (player == null) {
            return 0;
        }
        DailyQuestType type = activeQuestChoice(world, player.getUUID());
        if (isSharedNormalDaily(world, player.getUUID(), type)) {
            return QuestPartyService.countDailyTurnInItem(world, player.getUUID(), type, item);
        }
        return countInventoryItem(player, item);
    }

    public static int countCompletionItems(ServerLevel world, ServerPlayer player, Item... items) {
        if (player == null || items == null || items.length == 0) {
            return 0;
        }
        int total = 0;
        for (Item item : items) {
            total += countCompletionItem(world, player, item);
        }
        return total;
    }

    public static boolean consumeCompletionItem(ServerLevel world, ServerPlayer player, Item item, int amount) {
        if (player == null) {
            return false;
        }
        DailyQuestType type = activeQuestChoice(world, player.getUUID());
        if (isSharedNormalDaily(world, player.getUUID(), type)) {
            return QuestPartyService.consumeDailyTurnInItem(world, player.getUUID(), type, item, amount);
        }
        return consumeInventoryItem(player, item, amount);
    }

    public static boolean consumeCompletionItemRequirements(ServerLevel world,
                                                            ServerPlayer player,
                                                            Map<Item, Integer> requirements) {
        if (player == null || requirements == null || requirements.isEmpty()) {
            return false;
        }
        for (Map.Entry<Item, Integer> requirement : requirements.entrySet()) {
            Item item = requirement.getKey();
            int amount = requirement.getValue() == null ? 0 : requirement.getValue();
            if (item == null || amount <= 0 || countCompletionItem(world, player, item) < amount) {
                return false;
            }
        }
        for (Map.Entry<Item, Integer> requirement : requirements.entrySet()) {
            if (!consumeCompletionItem(world, player, requirement.getKey(), requirement.getValue())) {
                return false;
            }
        }
        return true;
    }

    public static boolean consumeCompletionItems(ServerLevel world, ServerPlayer player, int amount, Item... items) {
        if (player == null || amount <= 0 || items == null || items.length == 0) {
            return false;
        }
        DailyQuestType type = activeQuestChoice(world, player.getUUID());
        if (!isSharedNormalDaily(world, player.getUUID(), type)) {
            return consumeInventoryItems(player, amount, items);
        }
        if (countCompletionItems(world, player, items) < amount) {
            return false;
        }
        int remaining = amount;
        for (Item item : items) {
            if (remaining <= 0) {
                break;
            }
            int available = countCompletionItem(world, player, item);
            if (available <= 0) {
                continue;
            }
            int toConsume = Math.min(remaining, available);
            if (!QuestPartyService.consumeDailyTurnInItem(world, player.getUUID(), type, item, toConsume)) {
                return false;
            }
            remaining -= toConsume;
        }
        return remaining <= 0;
    }

    public static int getPickedUpStat(ServerPlayer player, Item item) {
        return DailyQuestInventory.pickedUp(player, item);
    }

    public static int getCustomStat(ServerPlayer player, Identifier stat) {
        return DailyQuestInventory.custom(player, stat);
    }

    public static int sumPickedUpStats(ServerPlayer player, Item... items) {
        return DailyQuestInventory.sumPickedUp(player, items);
    }

    private static Component formatRewardLine(ItemStack stack) {
        var hover = stack.getDisplayName().getStyle().getHoverEvent();
        net.minecraft.network.chat.MutableComponent base = stack.getDisplayName().copy();
        if (hover != null) {
            base = base.withStyle(style -> style.withHoverEvent(hover));
        }
        if (stack.getCount() > 1) {
            base = Component.empty().append(base)
                    .append(Component.literal(" x" + stack.getCount()).withStyle(ChatFormatting.GRAY));
        }
        return base;
    }

    public static ItemStack createCompanionPainting(ServerLevel world, boolean cat) {
        return PaintingStackFactory.create(world, cat ? "eure_majestaet" : "treuer_begleiter");
    }

    public static int honeyTarget() {
        return tunedTarget(HONEY_TARGET, "daily.honey.honey");
    }

    public static int petCollarTarget() {
        return tunedTarget(3, "daily.pet_collar.recolors");
    }

    public static int combTarget() {
        return tunedTarget(COMB_TARGET, "daily.honey.comb");
    }

    public static int wheatTarget() {
        return tunedTarget(WHEAT_TARGET, "daily.wheat.crop");
    }

    /**
     * Fresh harvest work includes the wheat consumed by the required bread so a
     * player who follows the stages naturally still retains the delivery bundle.
     */
    public static int wheatHarvestTarget() {
        return wheatTarget() + breadTarget() * 3;
    }

    public static int breadTarget() {
        return tunedTarget(BREAD_TARGET, "daily.wheat.bread");
    }

    public static int potatoTarget() {
        return tunedTarget(POTATO_TARGET, "daily.potato.potato");
    }

    public static int carrotTarget() {
        return tunedTarget(CARROT_TARGET, "daily.potato.carrot");
    }

    public static int woodTarget() {
        return tunedTarget(WOOD_TARGET, "daily.wood.log");
    }

    public static int coalTarget() {
        return tunedTarget(COAL_TARGET, "daily.coal.coal");
    }

    public static int ironTarget() {
        return tunedTarget(IRON_TARGET, "daily.coal.iron");
    }

    public static int smithCoalTarget() {
        return tunedTarget(SMITH_COAL_TARGET, "daily.smith.coal");
    }

    public static int sheepTarget() {
        return tunedTarget(SHEEP_TARGET, "daily.wool.sheep");
    }

    public static int woolTarget() {
        return tunedTarget(WOOL_TARGET, "daily.wool.wool");
    }

    public static int riverFishTarget() {
        return tunedTarget(RIVER_FISH_TARGET, "daily.river.fish");
    }

    public static int riverCookedFishTarget() {
        return tunedTarget(RIVER_COOKED_FISH_TARGET, "daily.river.cooked");
    }

    public static int autumnPumpkinTarget() {
        return tunedTarget(AUTUMN_PUMPKIN_TARGET, "daily.autumn.pumpkin");
    }

    public static int autumnMelonTarget() {
        return tunedTarget(AUTUMN_MELON_TARGET, "daily.autumn.melon");
    }

    private static boolean modernSmithContract(PlayerQuestData data, ActiveQuestSlot slot) {
        if (data == null) return true;
        long acceptedDay = slot == ActiveQuestSlot.BONUS ? data.getBonusAcceptedDay() : data.getAcceptedDay();
        boolean accepted = slot == ActiveQuestSlot.BONUS ? data.hasActiveBonusDaily() : data.hasActiveDaily();
        if (!accepted) return true;
        return data.vanillaRewards().snapshot(slot == ActiveQuestSlot.BONUS ? "bonus" : "daily",
                "SMITH_SMELTING:" + acceptedDay).getIntOr("version", 0) >= 1;
    }
    public static int smithSmeltRawDeliveryTarget() {
        var context = TARGET_PROFILE_CONTEXT.get();
        if (context != null && context.modernSmith()) return 0;
        return tunedTarget(SMITH_SMELT_ORE_TARGET, "daily.smelting.ore");
    }

    /** Includes the raw iron consumed while making the required ingots. */
    public static int smithSmeltOreTarget() {
        return smithSmeltRawDeliveryTarget() + smithSmeltIngotTarget();
    }

    public static int smithSmeltIngotTarget() {
        return tunedTarget(SMITH_SMELT_INGOT_TARGET, "daily.smelting.ingot");
    }

    public static int stallBreedTarget() {
        return tunedTarget(STALL_BREED_TARGET, "daily.stall.breed");
    }

    public static int villageTradeTarget() {
        return tunedTarget(VILLAGE_TRADE_TARGET, "daily.trade.trades");
    }

    public static int villageTradeEmeraldTarget() {
        return tunedTarget(VILLAGE_TRADE_EMERALD_TARGET, "daily.trade.emeralds");
    }

    public record DailyAdminInfo(DailyQuestType quest,
                                 DailyAdminState state,
                                 boolean pendingOffer,
                                 boolean discovered,
                                 long choiceDay) {}

    public record QuestStatus(Component title, Component progressLine) {}

    private static boolean isSharedNormalDaily(ServerLevel world, UUID playerId, DailyQuestType type) {
        return activeQuestSlot(world, playerId) == ActiveQuestSlot.NORMAL
                && !FirstDailyChoiceService.isActive(data(world, playerId))
                && type != null
                && QuestPartyService.isSharedDailyMember(world, playerId, type);
    }

    private static List<UUID> progressRecipients(ServerLevel world, UUID playerId, DailyQuestType type) {
        if (isSharedNormalDaily(world, playerId, type)) {
            return QuestPartyService.activeDailyMembers(world, playerId, type, false);
        }
        return List.of(playerId);
    }

    private static List<ServerPlayer> onlinePlayers(ServerLevel world, List<UUID> playerIds) {
        List<ServerPlayer> players = new ArrayList<>();
        if (world == null || playerIds == null) {
            return players;
        }
        for (UUID memberId : playerIds) {
            ServerPlayer member = world.getServer().getPlayerList().getPlayer(memberId);
            if (member != null) {
                players.add(member);
            }
        }
        return players;
    }
}
