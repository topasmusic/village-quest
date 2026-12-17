package de.quest.data;

import de.quest.quest.daily.DailyQuestService;
import de.quest.quest.repeatable.RepeatableTargetProfile;
import de.quest.quest.special.RelicQuestStage;
import de.quest.quest.special.ShardRelicQuestStage;
import de.quest.quest.special.SpecialQuestKind;
import de.quest.quest.story.StoryArcType;
import de.quest.quest.story.StoryLane;
import de.quest.quest.weekly.WeeklyQuestService;
import de.quest.reputation.SocialReputationData;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class PlayerQuestData {
    private de.quest.kingdom.MarketWalletJournal marketWallet=new de.quest.kingdom.MarketWalletJournal();
    public de.quest.kingdom.MarketWalletJournal marketWallet() { return marketWallet; }
    void loadMarketWallet(net.minecraft.nbt.Tag payload) { marketWallet=de.quest.kingdom.MarketWalletJournal.fromNbt(payload); }
    private de.quest.reward.PlayerRewardState vanillaRewards = new de.quest.reward.PlayerRewardState();
    public de.quest.reward.PlayerRewardState vanillaRewards() { return vanillaRewards; }
    void loadVanillaRewards(net.minecraft.nbt.CompoundTag tag) {
        vanillaRewards = de.quest.reward.PlayerRewardState.fromNbt(tag);
    }
    private SocialReputationData socialReputation = new SocialReputationData();

    public SocialReputationData socialReputation() { return socialReputation; }

    void loadSocialReputation(net.minecraft.nbt.CompoundTag tag) {
        socialReputation = SocialReputationData.fromNbt(tag);
    }

    public static final long UNSET_DAY = -1L;
    public static final String PROGRESS_GENERATION = "personal_reset.progress_generation";
    private boolean introProgressReadOnly;
    private java.util.function.BooleanSupplier introRestartAllowed = () -> true;
    void bindIntroRestartGuard(java.util.function.BooleanSupplier guard) { introRestartAllowed = guard; }
    void preserveInvalidIntroProgress() { introProgressReadOnly = true; }
    public int progressGeneration() { return Math.max(1, getTradeRouteInt(PROGRESS_GENERATION)); }

    /** Absent is the legacy first generation; explicit invalid/foreign forms must not become generation one. */
    public boolean validProgressGeneration() {
        return !introProgressReadOnly && (!tradeRouteIntState.containsKey(PROGRESS_GENERATION) || getTradeRouteInt(PROGRESS_GENERATION) > 0)
                && !tradeRouteStringState.containsKey(PROGRESS_GENERATION) && !tradeRouteFlags.contains(PROGRESS_GENERATION);
    }

    /** Full, SELF-only restart, called only after the expiring second command is confirmed. */
    public PlayerQuestData personalRestart() {
        if (!storyLanesWritable()) throw new IllegalStateException("Unknown story lanes are preserved");
        if (!introRestartAllowed.getAsBoolean()) throw new IllegalStateException("Intro delivery is not acknowledged");
        if (!validProgressGeneration()) throw new IllegalStateException("Unknown personal progress generation");
        if (progressGeneration() == Integer.MAX_VALUE) throw new IllegalStateException("Personal progress generation exhausted");
        if (!socialReputation.writable()) throw new IllegalStateException("Unknown reputation data is preserved");
        // Consumed cargo is an outstanding delivery/refund claim, not disposable quest progress.
        if (hasTradeRouteFlag("guild_contract_supplied")
                || tradeRouteIntState.keySet().stream().anyMatch(key -> key.startsWith("guild_contract_refund_"))
                || tradeRouteStringState.keySet().stream().anyMatch(key -> key.startsWith("guild_contract_refund_"))
                || tradeRouteFlags.stream().anyMatch(key -> key.startsWith("guild_contract_refund_")))
            throw new IllegalStateException("Settle supplied freight and refunds before restarting");
        if (!vanillaRewards.writable() || marketWallet.readOnly()) throw new IllegalStateException("Unknown financial state");
        if (marketWallet.marker().filter(marker -> marker.stage() == de.quest.kingdom.MarketTransferMarker.Stage.BEFORE
                || marker.stage() == de.quest.kingdom.MarketTransferMarker.Stage.AFTER).isPresent())
            throw new IllegalStateException("Market transfer in progress");
        for (var item : de.quest.archive.GuildArchiveService.ArchiveItem.values())
            if (getTradeRouteInt("archive.gen." + item.id()) == Integer.MAX_VALUE) throw new IllegalStateException("Archive generation exhausted");
        if (getTradeRouteInt("friends.lutte.generation") == Integer.MAX_VALUE || getTradeRouteInt("friends.marius.generation") == Integer.MAX_VALUE)
            throw new IllegalStateException("Personal item generation exhausted");
        var rewards = vanillaRewards.personalRestart();
        var fresh = new PlayerQuestData();
        fresh.setTradeRouteInt(PROGRESS_GENERATION, progressGeneration() + 1);
        fresh.loadVanillaRewards(rewards);
        // Transfer protocol receipts protect external counterparties even after the personal balance is discarded.
        fresh.marketWallet = de.quest.kingdom.MarketWalletJournal.fromNbt(marketWallet.toNbt());
        fresh.lastRewardDay = lastRewardDay;
        fresh.bonusRewardDay = bonusRewardDay;
        fresh.weeklyRewardCycle = weeklyRewardCycle;
        fresh.starterShardGranted = starterShardGranted;
        tradeRouteIntState.forEach((key, value) -> { if (key.startsWith(PersonalResetReceipts.PREFIX)) fresh.setTradeRouteInt(key, value); });
        tradeRouteStringState.forEach((key, value) -> { if (key.startsWith(PersonalResetReceipts.PREFIX)) fresh.setTradeRouteString(key, value); });
        tradeRouteFlags.forEach(key -> { if (key.startsWith(PersonalResetReceipts.PREFIX)) fresh.setTradeRouteFlag(key, true); });
        PersonalResetReceipts.captureLegacy(this, fresh);
        // Never reset a generation to 1: copies stored anywhere must remain invalid after a new issue.
        for (var item : de.quest.archive.GuildArchiveService.ArchiveItem.values()) {
            String key = "archive.gen." + item.id();
            if (item == de.quest.archive.GuildArchiveService.ArchiveItem.MASTER_BUILDER_HAMMER) {
                // This permanent story reward and any replacement claim survive a personal story restart.
                for (String prefix : java.util.List.of("archive.gen.", "archive.reissues.", "archive.next_day.")) {
                    String field=prefix+item.id();
                    if (tradeRouteIntState.containsKey(field)) fresh.setTradeRouteInt(field,getTradeRouteInt(field));
                }
                continue;
            }
            int old = Math.max(1, getTradeRouteInt(key));
            if (old == Integer.MAX_VALUE) throw new IllegalStateException("Archive generation exhausted");
            fresh.setTradeRouteInt(key, old + 1);
        }
        int mapGeneration = Math.max(1, getTradeRouteInt("friends.lutte.generation"));
        if (mapGeneration == Integer.MAX_VALUE) throw new IllegalStateException("Map generation exhausted");
        fresh.setTradeRouteInt("friends.lutte.generation", mapGeneration + 1);
        int sealGeneration = Math.max(1, getTradeRouteInt("friends.marius.generation"));
        if (sealGeneration == Integer.MAX_VALUE) throw new IllegalStateException("Seal generation exhausted");
        fresh.setTradeRouteInt("friends.marius.generation", sealGeneration + 1);
        fresh.setTradeRouteFlag("personal_reset.fresh_intro", true);
        // Fresh restart is already current-format onboarding. Do not add migration evidence only after its first save/reload.
        de.quest.quest.daily.FirstDailyChoiceService.migratePre24Progress(fresh);
        return fresh;
    }

    private static final String GUILD_TOWN_PREFIX = "guild_town.";
    private static final String PILGRIM_CONTRACT_PROGRESS_PREFIX = "pilgrim_";
    private static final String PILGRIM_READY = "pilgrim_contract_ready";
    private static final String PILGRIM_SUPPRESS_OFFER = "pilgrim_contract_suppress_offer";

    private long currencyBalance;
    private long lastRewardDay = UNSET_DAY;
    private long bonusRewardDay = UNSET_DAY;
    private final Map<String, Integer> dailyIntState = new HashMap<>();
    private final Set<String> dailyFlags = new HashSet<>();
    private final Map<String, Integer> weeklyIntState = new HashMap<>();
    private final Set<String> weeklyFlags = new HashSet<>();
    private final Map<String, Integer> storyIntState = new HashMap<>();
    private final Set<String> storyFlags = new HashSet<>();
    private final Map<String, Integer> tradeRouteIntState = new HashMap<>();
    private final Map<String, String> tradeRouteStringState = new HashMap<>();
    private final Set<String> tradeRouteFlags = new HashSet<>();
    private final Map<String, Integer> pilgrimIntState = new HashMap<>();
    private final Set<String> pilgrimFlags = new HashSet<>();
    private final Set<String> milestoneFlags = new HashSet<>();
    private final Map<String, Integer> reputationState = new HashMap<>();
    private final Map<String, Integer> storyChapterProgressState = new HashMap<>();
    private long progressDay = UNSET_DAY;
    private long acceptedDay = UNSET_DAY;
    private long bonusAcceptedDay = UNSET_DAY;
    private long dailyAcceptanceRevision;
    private long weeklyProgressCycle = UNSET_DAY;
    private long weeklyAcceptedCycle = UNSET_DAY;
    private long weeklyRewardCycle = UNSET_DAY;
    private long dailyOfferNoticeDay = UNSET_DAY;
    private long weeklyOfferNoticeCycle = UNSET_DAY;
    private String storyOfferNoticeKey;
    private DailyQuestService.DailyQuestType dailyChoice;
    private long dailyChoiceDay = UNSET_DAY;
    private int dailyTargetProfile = RepeatableTargetProfile.NORMAL.id();
    private DailyQuestService.DailyQuestType bonusChoice;
    private long bonusChoiceDay = UNSET_DAY;
    private int bonusTargetProfile = RepeatableTargetProfile.NORMAL.id();
    private WeeklyQuestService.WeeklyQuestType weeklyChoice;
    private long weeklyChoiceCycle = UNSET_DAY;
    private int weeklyTargetProfile = RepeatableTargetProfile.NORMAL.id();
    private boolean dailyDiscovered;
    private final Set<String> weeklyDiscovered = new HashSet<>();
    private final Set<String> weeklyCompleted = new HashSet<>();
    private final Set<String> storyDiscovered = new HashSet<>();
    private final Set<String> storyCompleted = new HashSet<>();
    private final Set<String> unlockedProjects = new HashSet<>();
    private boolean pendingDailyOffer;
    private boolean pendingShardOffer;
    private boolean pendingBonusOffer;
    private SpecialQuestKind pendingSpecialOfferKind;
    private boolean questTrackerEnabled;
    private boolean starterShardGranted;
    private ShardRelicQuestStage shardRelicQuestStage = ShardRelicQuestStage.NONE;
    private RelicQuestStage merchantSealQuestStage = RelicQuestStage.NONE;
    private RelicQuestStage shepherdFluteQuestStage = RelicQuestStage.NONE;
    private RelicQuestStage apiaristSmokerQuestStage = RelicQuestStage.NONE;
    private RelicQuestStage surveyorCompassQuestStage = RelicQuestStage.NONE;
    private int shardRelicAmethystProgress;
    private int shardRelicPotionProgress;
    private int shardRelicEnchantProgress;
    private int shardRelicEnderPearlProgress;
    private int shardRelicBlazeRodProgress;
    private int shardRelicEnchantBaseline;
    private int shardRelicEnderPearlBaseline;
    private int shardRelicBlazeRodBaseline;
    private int shardRelicChestX;
    private int shardRelicChestY = Integer.MIN_VALUE;
    private int shardRelicChestZ;
    private int merchantSealTradeProgress;
    private int merchantSealEmeraldProgress;
    private int merchantSealVillagerPurchaseProgress;
    private int merchantSealPilgrimPurchaseProgress;
    private long merchantSealLastUseDay = UNSET_DAY;
    private int shepherdFluteBreedProgress;
    private int shepherdFluteShearProgress;
    private int shepherdFluteWoolProgress;
    private int shepherdFluteWoolBaseline;
    private int apiaristSmokerHoneyProgress;
    private int apiaristSmokerCombProgress;
    private int apiaristSmokerBeeBreedProgress;
    private int apiaristSmokerHoneyBlockProgress;
    private int apiaristSmokerHoneyBlockBaseline;
    private long apiaristSmokerLastUseDay = UNSET_DAY;
    private int apiaristSmokerUsesToday;
    private int surveyorCompassRedstoneProgress;
    private int surveyorCompassLapisProgress;
    private int surveyorCompassCraftedProgress;
    private int surveyorCompassPickaxeReadyProgress;
    private int surveyorCompassPickaxeBaseline;
    private int surveyorCompassModeIndex;
    private long surveyorCompassSearchCooldownUntil;
    private long surveyorCompassHomeCooldownUntil;
    private long surveyorCompassHomeConfirmUntil;
    private long questMasterSummonBlockedUntil;
    private StoryArcType activeStoryArc;
    private StoryArcType kingdomStoryArc;
    private boolean storyLanesReadOnly;
    public boolean storyLanesWritable() { return !storyLanesReadOnly; }
    void preserveUnknownStoryLanes() { storyLanesReadOnly = true; }
    private long storyCooldownUntil;
    private String activePilgrimContractId;
    private int activePilgrimTargetProfile = RepeatableTargetProfile.NORMAL.id();
    private String offeredPilgrimContractId;
    private int offeredPilgrimTargetProfile = RepeatableTargetProfile.NORMAL.id();
    private String offeredPilgrimContractAltId;
    private int offeredPilgrimContractAltTargetProfile = RepeatableTargetProfile.NORMAL.id();
    private long pilgrimOfferDay = UNSET_DAY;

    public long getCurrencyBalance() {
        return currencyBalance;
    }

    public void setCurrencyBalance(long currencyBalance) {
        this.currencyBalance = Math.max(0L, currencyBalance);
    }

    /** For non-market operations. Loading a balance or applying the market receipt uses the raw setter. */
    public void changeCurrencyBalance(long balance) {
        long next = Math.max(0L, balance);
        marketWallet.recordExternalChange(currencyBalance, next);
        currencyBalance = next;
    }

    public long getLastRewardDay() {
        return lastRewardDay;
    }

    public void setLastRewardDay(long lastRewardDay) {
        this.lastRewardDay = lastRewardDay;
    }

    public long getBonusRewardDay() {
        return bonusRewardDay;
    }

    public void setBonusRewardDay(long bonusRewardDay) {
        this.bonusRewardDay = bonusRewardDay;
    }

    public int getDailyInt(String key) {
        if (key == null || key.isEmpty()) {
            return 0;
        }
        return dailyIntState.getOrDefault(key, 0);
    }

    public void setDailyInt(String key, int value) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (value == 0) {
            dailyIntState.remove(key);
        } else {
            dailyIntState.put(key, value);
        }
    }

    public void addDailyInt(String key, int amount) {
        if (amount == 0) {
            return;
        }
        setDailyInt(key, getDailyInt(key) + amount);
    }

    public Map<String, Integer> getDailyIntState() {
        return Collections.unmodifiableMap(dailyIntState);
    }

    public int getWeeklyInt(String key) {
        if (key == null || key.isEmpty()) {
            return 0;
        }
        return weeklyIntState.getOrDefault(key, 0);
    }

    public void setWeeklyInt(String key, int value) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (value == 0) {
            weeklyIntState.remove(key);
        } else {
            weeklyIntState.put(key, value);
        }
    }

    public void addWeeklyInt(String key, int amount) {
        if (amount == 0) {
            return;
        }
        setWeeklyInt(key, getWeeklyInt(key) + amount);
    }

    public Map<String, Integer> getWeeklyIntState() {
        return Collections.unmodifiableMap(weeklyIntState);
    }

    public int getStoryInt(String key) {
        if (key == null || key.isEmpty()) {
            return 0;
        }
        return storyIntState.getOrDefault(key, 0);
    }

    public void setStoryInt(String key, int value) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (value == 0) {
            storyIntState.remove(key);
        } else {
            storyIntState.put(key, value);
        }
    }

    public void addStoryInt(String key, int amount) {
        if (amount == 0) {
            return;
        }
        setStoryInt(key, getStoryInt(key) + amount);
    }

    public Map<String, Integer> getStoryIntState() {
        return Collections.unmodifiableMap(storyIntState);
    }

    public int getTradeRouteInt(String key) {
        if (key == null || key.isEmpty()) {
            return 0;
        }
        return tradeRouteIntState.getOrDefault(key, 0);
    }

    public void setTradeRouteInt(String key, int value) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (value == 0) {
            tradeRouteIntState.remove(key);
        } else {
            tradeRouteIntState.put(key, value);
        }
    }

    public void addTradeRouteInt(String key, int amount) {
        if (amount != 0) {
            setTradeRouteInt(key, getTradeRouteInt(key) + amount);
        }
    }

    public Map<String, Integer> getTradeRouteIntState() {
        return Collections.unmodifiableMap(tradeRouteIntState);
    }

    public String getTradeRouteString(String key) {
        if (key == null || key.isEmpty()) {
            return "";
        }
        return tradeRouteStringState.getOrDefault(key, "");
    }

    public void setTradeRouteString(String key, String value) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (value == null || value.isBlank()) {
            tradeRouteStringState.remove(key);
        } else {
            tradeRouteStringState.put(key, value);
        }
    }

    public Map<String, String> getTradeRouteStringState() {
        return Collections.unmodifiableMap(tradeRouteStringState);
    }

    /** Restore the original personal NPC ledger when loading a retired temporary tour. */
    boolean restoreRetiredNpcTest() {
        String prefix="temp.npctest.", backup=prefix+"backup.";
        int step=getTradeRouteInt(prefix+"step");
        if(step<1 || step>7)return false;
        var ints=new HashMap<>(tradeRouteIntState);
        var strings=new HashMap<>(tradeRouteStringState);
        tradeRouteIntState.keySet().removeIf(key->key.startsWith("friends.") || key.startsWith(prefix));
        tradeRouteStringState.keySet().removeIf(key->key.startsWith("friends.") || key.startsWith(prefix));
        for(var entry:ints.entrySet())if(entry.getKey().startsWith(backup+"friends."))
            setTradeRouteInt(entry.getKey().substring(backup.length()),entry.getValue());
        for(var entry:strings.entrySet())if(entry.getKey().startsWith(backup+"friends."))
            setTradeRouteString(entry.getKey().substring(backup.length()),entry.getValue());
        return true;
    }

    public int getPilgrimInt(String key) {
        if (key == null || key.isEmpty()) {
            return 0;
        }
        return pilgrimIntState.getOrDefault(key, 0);
    }

    public void setPilgrimInt(String key, int value) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (value == 0) {
            pilgrimIntState.remove(key);
        } else {
            pilgrimIntState.put(key, value);
        }
    }

    public void addPilgrimInt(String key, int amount) {
        if (amount == 0) {
            return;
        }
        setPilgrimInt(key, getPilgrimInt(key) + amount);
    }

    public Map<String, Integer> getPilgrimIntState() {
        return Collections.unmodifiableMap(pilgrimIntState);
    }

    public boolean hasDailyFlag(String key) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        return dailyFlags.contains(key);
    }

    public void setDailyFlag(String key, boolean enabled) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (enabled) {
            dailyFlags.add(key);
        } else {
            dailyFlags.remove(key);
        }
    }

    public Set<String> getDailyFlags() {
        return Collections.unmodifiableSet(dailyFlags);
    }

    public boolean hasWeeklyFlag(String key) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        return weeklyFlags.contains(key);
    }

    public void setWeeklyFlag(String key, boolean enabled) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (enabled) {
            weeklyFlags.add(key);
        } else {
            weeklyFlags.remove(key);
        }
    }

    public Set<String> getWeeklyFlags() {
        return Collections.unmodifiableSet(weeklyFlags);
    }

    public boolean hasStoryFlag(String key) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        return storyFlags.contains(key);
    }

    public void setStoryFlag(String key, boolean enabled) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (enabled) {
            storyFlags.add(key);
        } else {
            storyFlags.remove(key);
        }
    }

    public Set<String> getStoryFlags() {
        return Collections.unmodifiableSet(storyFlags);
    }

    public boolean hasTradeRouteFlag(String key) {
        return key != null && !key.isEmpty() && tradeRouteFlags.contains(key);
    }

    public void setTradeRouteFlag(String key, boolean enabled) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (enabled) {
            tradeRouteFlags.add(key);
        } else {
            tradeRouteFlags.remove(key);
        }
    }

    public Set<String> getTradeRouteFlags() {
        return Collections.unmodifiableSet(tradeRouteFlags);
    }

    public void clearTradeRoutes() {
        tradeRouteIntState.keySet().removeIf(PlayerQuestData::isTradeRouteOwnedKey);
        tradeRouteStringState.keySet().removeIf(PlayerQuestData::isTradeRouteOwnedKey);
        tradeRouteFlags.removeIf(PlayerQuestData::isTradeRouteOwnedKey);
    }

    public boolean hasPilgrimFlag(String key) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        return pilgrimFlags.contains(key);
    }

    public void setPilgrimFlag(String key, boolean enabled) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (enabled) {
            pilgrimFlags.add(key);
        } else {
            pilgrimFlags.remove(key);
        }
    }

    public Set<String> getPilgrimFlags() {
        return Collections.unmodifiableSet(pilgrimFlags);
    }

    public boolean hasMilestoneFlag(String key) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        return milestoneFlags.contains(key);
    }

    public void setMilestoneFlag(String key, boolean enabled) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (enabled) {
            milestoneFlags.add(key);
        } else {
            milestoneFlags.remove(key);
        }
    }

    public Set<String> getMilestoneFlags() {
        return Collections.unmodifiableSet(milestoneFlags);
    }

    public int getReputation(String key) {
        if (key == null || key.isEmpty()) {
            return 0;
        }
        return reputationState.getOrDefault(key, 0);
    }

    public void setReputation(String key, int value) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (value <= 0) {
            reputationState.remove(key);
        } else {
            reputationState.put(key, value);
        }
    }

    public void addReputation(String key, int amount) {
        if (amount == 0) {
            return;
        }
        setReputation(key, getReputation(key) + amount);
    }

    public Map<String, Integer> getReputationState() {
        return Collections.unmodifiableMap(reputationState);
    }

    public void clearDailyProgress() {
        dailyIntState.clear();
        dailyFlags.clear();
    }

    public void clearWeeklyProgress() {
        weeklyIntState.clear();
        weeklyFlags.clear();
    }

    public void clearStoryProgress() {
        storyIntState.keySet().removeIf(key -> !key.startsWith(GUILD_TOWN_PREFIX));
        storyFlags.removeIf(key -> !key.startsWith(GUILD_TOWN_PREFIX)
                && !key.startsWith("shared_story_turn_in_consumed.living_kingdoms."));
    }

    public void clearPilgrimProgress() {
        pilgrimIntState.keySet().removeIf(key -> key.startsWith(PILGRIM_CONTRACT_PROGRESS_PREFIX));
        pilgrimFlags.remove(PILGRIM_READY);
        pilgrimFlags.remove(PILGRIM_SUPPRESS_OFFER);
    }

    private static boolean isTradeRouteOwnedKey(String key) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        return key.equals("home_x")
                || key.equals("home_z")
                || key.equals("home_bound")
                || key.equals("home_player_yard")
                || key.equals("route_count")
                || key.startsWith("route_")
                || key.equals("survey_route")
                || key.equals("survey_point_count")
                || key.startsWith("survey_point_")
                || key.equals("survey_was_stopped")
                || key.equals("network_income_day")
                || key.equals("network_income_today")
                || key.equals("network_escrow")
                || key.equals("network_tutorial_event_seen")
                || key.equals("network_warden_charges")
                || key.equals("network_warden_use_day")
                || key.equals("guild_contract_type")
                || key.equals("guild_contract_route")
                || key.equals("guild_contract_due_day")
                || key.equals("guild_contract_supplied");
    }

    public long getProgressDay() {
        return progressDay;
    }

    public void setProgressDay(long progressDay) {
        this.progressDay = progressDay;
    }

    public long getAcceptedDay() {
        return acceptedDay;
    }

    /** Acceptance belongs to an instance; calendar rollover only rotates unaccepted offers. */
    public boolean hasActiveDaily() {
        return dailyChoice != null && acceptedDay != UNSET_DAY && (lastRewardDay < acceptedDay
                || de.quest.quest.daily.FirstDailyChoiceService.isRestartIntroduction(this));
    }

    public boolean hasActiveBonusDaily() {
        return bonusChoice != null && bonusAcceptedDay != UNSET_DAY && bonusRewardDay < bonusAcceptedDay;
    }

    public boolean hasActiveDailySlot() {
        return hasActiveDaily() || hasActiveBonusDaily();
    }

    public boolean hasActiveWeekly() {
        return weeklyChoice != null && weeklyAcceptedCycle != UNSET_DAY && weeklyRewardCycle < weeklyAcceptedCycle;
    }

    public void setAcceptedDay(long acceptedDay) {
        if (this.acceptedDay != acceptedDay) dailyAcceptanceRevision++;
        this.acceptedDay = acceptedDay;
    }

    public long getBonusAcceptedDay() {
        return bonusAcceptedDay;
    }

    public void setBonusAcceptedDay(long bonusAcceptedDay) {
        if (this.bonusAcceptedDay != bonusAcceptedDay) dailyAcceptanceRevision++;
        this.bonusAcceptedDay = bonusAcceptedDay;
    }

    public long dailyAcceptanceRevision() {
        return dailyAcceptanceRevision;
    }

    public long getWeeklyProgressCycle() {
        return weeklyProgressCycle;
    }

    public void setWeeklyProgressCycle(long weeklyProgressCycle) {
        this.weeklyProgressCycle = weeklyProgressCycle;
    }

    public long getWeeklyAcceptedCycle() {
        return weeklyAcceptedCycle;
    }

    public void setWeeklyAcceptedCycle(long weeklyAcceptedCycle) {
        this.weeklyAcceptedCycle = weeklyAcceptedCycle;
    }

    public long getWeeklyRewardCycle() {
        return weeklyRewardCycle;
    }

    public void setWeeklyRewardCycle(long weeklyRewardCycle) {
        this.weeklyRewardCycle = weeklyRewardCycle;
    }

    public long getDailyOfferNoticeDay() {
        return dailyOfferNoticeDay;
    }

    public void setDailyOfferNoticeDay(long dailyOfferNoticeDay) {
        this.dailyOfferNoticeDay = dailyOfferNoticeDay;
    }

    public long getWeeklyOfferNoticeCycle() {
        return weeklyOfferNoticeCycle;
    }

    public void setWeeklyOfferNoticeCycle(long weeklyOfferNoticeCycle) {
        this.weeklyOfferNoticeCycle = weeklyOfferNoticeCycle;
    }

    public String getStoryOfferNoticeKey() {
        return storyOfferNoticeKey;
    }

    public void setStoryOfferNoticeKey(String storyOfferNoticeKey) {
        this.storyOfferNoticeKey = storyOfferNoticeKey == null || storyOfferNoticeKey.isBlank()
                ? null
                : storyOfferNoticeKey;
    }

    public DailyQuestService.DailyQuestType getDailyChoice() {
        return dailyChoice;
    }

    public void setDailyChoice(DailyQuestService.DailyQuestType dailyChoice) {
        this.dailyChoice = dailyChoice;
    }

    public long getDailyChoiceDay() {
        return dailyChoiceDay;
    }

    public void setDailyChoiceDay(long dailyChoiceDay) {
        this.dailyChoiceDay = dailyChoiceDay;
    }

    public RepeatableTargetProfile getDailyTargetProfile() {
        return RepeatableTargetProfile.byId(dailyTargetProfile);
    }

    public void setDailyTargetProfile(RepeatableTargetProfile dailyTargetProfile) {
        this.dailyTargetProfile = (dailyTargetProfile == null ? RepeatableTargetProfile.NORMAL : dailyTargetProfile).id();
    }

    public DailyQuestService.DailyQuestType getBonusChoice() {
        return bonusChoice;
    }

    public void setBonusChoice(DailyQuestService.DailyQuestType bonusChoice) {
        this.bonusChoice = bonusChoice;
    }

    public long getBonusChoiceDay() {
        return bonusChoiceDay;
    }

    public void setBonusChoiceDay(long bonusChoiceDay) {
        this.bonusChoiceDay = bonusChoiceDay;
    }

    public RepeatableTargetProfile getBonusTargetProfile() {
        return RepeatableTargetProfile.byId(bonusTargetProfile);
    }

    public void setBonusTargetProfile(RepeatableTargetProfile bonusTargetProfile) {
        this.bonusTargetProfile = (bonusTargetProfile == null ? RepeatableTargetProfile.NORMAL : bonusTargetProfile).id();
    }

    public WeeklyQuestService.WeeklyQuestType getWeeklyChoice() {
        return weeklyChoice;
    }

    public void setWeeklyChoice(WeeklyQuestService.WeeklyQuestType weeklyChoice) {
        this.weeklyChoice = weeklyChoice;
    }

    public long getWeeklyChoiceCycle() {
        return weeklyChoiceCycle;
    }

    public void setWeeklyChoiceCycle(long weeklyChoiceCycle) {
        this.weeklyChoiceCycle = weeklyChoiceCycle;
    }

    public RepeatableTargetProfile getWeeklyTargetProfile() {
        return RepeatableTargetProfile.byId(weeklyTargetProfile);
    }

    public void setWeeklyTargetProfile(RepeatableTargetProfile weeklyTargetProfile) {
        this.weeklyTargetProfile = (weeklyTargetProfile == null ? RepeatableTargetProfile.NORMAL : weeklyTargetProfile).id();
    }

    public boolean isDailyDiscovered() {
        return dailyDiscovered;
    }

    public void setDailyDiscovered(boolean dailyDiscovered) {
        this.dailyDiscovered = dailyDiscovered;
    }

    public void markWeeklyDiscovered(String weeklyId) {
        if (weeklyId != null && !weeklyId.isEmpty()) {
            weeklyDiscovered.add(weeklyId);
        }
    }

    public Set<String> getWeeklyDiscovered() {
        return Collections.unmodifiableSet(weeklyDiscovered);
    }

    public void markWeeklyCompleted(String weeklyId) {
        if (weeklyId != null && !weeklyId.isEmpty()) {
            weeklyCompleted.add(weeklyId);
        }
    }

    public Set<String> getWeeklyCompleted() {
        return Collections.unmodifiableSet(weeklyCompleted);
    }

    public void setStoryDiscovered(String storyId, boolean discovered) {
        if (storyId == null || storyId.isEmpty()) {
            return;
        }
        if (discovered) {
            storyDiscovered.add(storyId);
        } else {
            storyDiscovered.remove(storyId);
        }
    }

    public Set<String> getStoryDiscovered() {
        return Collections.unmodifiableSet(storyDiscovered);
    }

    public void setStoryCompleted(String storyId, boolean completed) {
        if (storyId == null || storyId.isEmpty()) {
            return;
        }
        if (completed) {
            storyCompleted.add(storyId);
        } else {
            storyCompleted.remove(storyId);
        }
    }

    public boolean hasStoryCompleted(String storyId) {
        if (storyId == null || storyId.isEmpty()) {
            return false;
        }
        return storyCompleted.contains(storyId);
    }

    public Set<String> getStoryCompleted() {
        return Collections.unmodifiableSet(storyCompleted);
    }

    public int getStoryChapterProgress(String storyId) {
        if (storyId == null || storyId.isEmpty()) {
            return 0;
        }
        return storyChapterProgressState.getOrDefault(storyId, 0);
    }

    public void setStoryChapterProgress(String storyId, int progress) {
        if (storyId == null || storyId.isEmpty()) {
            return;
        }
        if (progress <= 0) {
            storyChapterProgressState.remove(storyId);
        } else {
            storyChapterProgressState.put(storyId, progress);
        }
    }

    public Map<String, Integer> getStoryChapterProgressState() {
        return Collections.unmodifiableMap(storyChapterProgressState);
    }

    public boolean hasUnlockedProject(String projectId) {
        if (projectId == null || projectId.isEmpty()) {
            return false;
        }
        return unlockedProjects.contains(projectId);
    }

    public void setUnlockedProject(String projectId, boolean unlocked) {
        if (projectId == null || projectId.isEmpty()) {
            return;
        }
        if (unlocked) {
            unlockedProjects.add(projectId);
        } else {
            unlockedProjects.remove(projectId);
        }
    }

    public Set<String> getUnlockedProjects() {
        return Collections.unmodifiableSet(unlockedProjects);
    }

    public boolean isPendingDailyOffer() {
        return pendingDailyOffer;
    }

    public void setPendingDailyOffer(boolean pendingDailyOffer) {
        this.pendingDailyOffer = pendingDailyOffer;
    }

    public boolean isPendingShardOffer() {
        return pendingShardOffer;
    }

    public void setPendingShardOffer(boolean pendingShardOffer) {
        this.pendingShardOffer = pendingShardOffer;
    }

    public boolean isPendingBonusOffer() {
        return pendingBonusOffer;
    }

    public void setPendingBonusOffer(boolean pendingBonusOffer) {
        this.pendingBonusOffer = pendingBonusOffer;
    }

    public boolean isPendingSpecialOffer() {
        return pendingSpecialOfferKind != null;
    }

    public void setPendingSpecialOffer(boolean pendingSpecialOffer) {
        if (!pendingSpecialOffer) {
            this.pendingSpecialOfferKind = null;
        } else if (this.pendingSpecialOfferKind == null) {
            this.pendingSpecialOfferKind = SpecialQuestKind.SHARD_RELIC;
        }
    }

    public SpecialQuestKind getPendingSpecialOfferKind() {
        return pendingSpecialOfferKind;
    }

    public void setPendingSpecialOfferKind(SpecialQuestKind pendingSpecialOfferKind) {
        this.pendingSpecialOfferKind = pendingSpecialOfferKind;
    }

    public boolean isQuestTrackerEnabled() {
        return questTrackerEnabled;
    }

    public void setQuestTrackerEnabled(boolean questTrackerEnabled) {
        this.questTrackerEnabled = questTrackerEnabled;
    }

    public boolean isStarterShardGranted() {
        return starterShardGranted;
    }

    public void setStarterShardGranted(boolean starterShardGranted) {
        this.starterShardGranted = starterShardGranted;
    }

    public ShardRelicQuestStage getShardRelicQuestStage() {
        return shardRelicQuestStage;
    }

    public void setShardRelicQuestStage(ShardRelicQuestStage shardRelicQuestStage) {
        this.shardRelicQuestStage = shardRelicQuestStage == null ? ShardRelicQuestStage.NONE : shardRelicQuestStage;
    }

    public RelicQuestStage getMerchantSealQuestStage() {
        return merchantSealQuestStage;
    }

    public void setMerchantSealQuestStage(RelicQuestStage merchantSealQuestStage) {
        this.merchantSealQuestStage = merchantSealQuestStage == null ? RelicQuestStage.NONE : merchantSealQuestStage;
    }

    public RelicQuestStage getShepherdFluteQuestStage() {
        return shepherdFluteQuestStage;
    }

    public void setShepherdFluteQuestStage(RelicQuestStage shepherdFluteQuestStage) {
        this.shepherdFluteQuestStage = shepherdFluteQuestStage == null ? RelicQuestStage.NONE : shepherdFluteQuestStage;
    }

    public RelicQuestStage getApiaristSmokerQuestStage() {
        return apiaristSmokerQuestStage;
    }

    public void setApiaristSmokerQuestStage(RelicQuestStage apiaristSmokerQuestStage) {
        this.apiaristSmokerQuestStage = apiaristSmokerQuestStage == null ? RelicQuestStage.NONE : apiaristSmokerQuestStage;
    }

    public RelicQuestStage getSurveyorCompassQuestStage() {
        return surveyorCompassQuestStage;
    }

    public void setSurveyorCompassQuestStage(RelicQuestStage surveyorCompassQuestStage) {
        this.surveyorCompassQuestStage = surveyorCompassQuestStage == null ? RelicQuestStage.NONE : surveyorCompassQuestStage;
    }

    public int getShardRelicAmethystProgress() {
        return shardRelicAmethystProgress;
    }

    public void setShardRelicAmethystProgress(int shardRelicAmethystProgress) {
        this.shardRelicAmethystProgress = Math.max(0, shardRelicAmethystProgress);
    }

    public int getShardRelicPotionProgress() {
        return shardRelicPotionProgress;
    }

    public void setShardRelicPotionProgress(int shardRelicPotionProgress) {
        this.shardRelicPotionProgress = Math.max(0, shardRelicPotionProgress);
    }

    public int getShardRelicEnchantProgress() {
        return shardRelicEnchantProgress;
    }

    public void setShardRelicEnchantProgress(int shardRelicEnchantProgress) {
        this.shardRelicEnchantProgress = Math.max(0, shardRelicEnchantProgress);
    }

    public int getShardRelicEnderPearlProgress() {
        return shardRelicEnderPearlProgress;
    }

    public void setShardRelicEnderPearlProgress(int shardRelicEnderPearlProgress) {
        this.shardRelicEnderPearlProgress = Math.max(0, shardRelicEnderPearlProgress);
    }

    public int getShardRelicBlazeRodProgress() {
        return shardRelicBlazeRodProgress;
    }

    public void setShardRelicBlazeRodProgress(int shardRelicBlazeRodProgress) {
        this.shardRelicBlazeRodProgress = Math.max(0, shardRelicBlazeRodProgress);
    }

    public int getShardRelicEnchantBaseline() {
        return shardRelicEnchantBaseline;
    }

    public void setShardRelicEnchantBaseline(int shardRelicEnchantBaseline) {
        this.shardRelicEnchantBaseline = Math.max(0, shardRelicEnchantBaseline);
    }

    public int getShardRelicEnderPearlBaseline() {
        return shardRelicEnderPearlBaseline;
    }

    public void setShardRelicEnderPearlBaseline(int shardRelicEnderPearlBaseline) {
        this.shardRelicEnderPearlBaseline = Math.max(0, shardRelicEnderPearlBaseline);
    }

    public int getShardRelicBlazeRodBaseline() {
        return shardRelicBlazeRodBaseline;
    }

    public void setShardRelicBlazeRodBaseline(int shardRelicBlazeRodBaseline) {
        this.shardRelicBlazeRodBaseline = Math.max(0, shardRelicBlazeRodBaseline);
    }

    public int getShardRelicChestX() {
        return shardRelicChestX;
    }

    public void setShardRelicChestX(int shardRelicChestX) {
        this.shardRelicChestX = shardRelicChestX;
    }

    public int getShardRelicChestY() {
        return shardRelicChestY;
    }

    public void setShardRelicChestY(int shardRelicChestY) {
        this.shardRelicChestY = shardRelicChestY;
    }

    public int getShardRelicChestZ() {
        return shardRelicChestZ;
    }

    public void setShardRelicChestZ(int shardRelicChestZ) {
        this.shardRelicChestZ = shardRelicChestZ;
    }

    public int getMerchantSealTradeProgress() {
        return merchantSealTradeProgress;
    }

    public void setMerchantSealTradeProgress(int merchantSealTradeProgress) {
        this.merchantSealTradeProgress = Math.max(0, merchantSealTradeProgress);
    }

    public int getMerchantSealEmeraldProgress() {
        return merchantSealEmeraldProgress;
    }

    public void setMerchantSealEmeraldProgress(int merchantSealEmeraldProgress) {
        this.merchantSealEmeraldProgress = Math.max(0, merchantSealEmeraldProgress);
    }

    public int getMerchantSealVillagerPurchaseProgress() {
        return merchantSealVillagerPurchaseProgress;
    }

    public void setMerchantSealVillagerPurchaseProgress(int merchantSealVillagerPurchaseProgress) {
        this.merchantSealVillagerPurchaseProgress = Math.max(0, merchantSealVillagerPurchaseProgress);
    }

    public int getMerchantSealPilgrimPurchaseProgress() {
        return merchantSealPilgrimPurchaseProgress;
    }

    public void setMerchantSealPilgrimPurchaseProgress(int merchantSealPilgrimPurchaseProgress) {
        this.merchantSealPilgrimPurchaseProgress = Math.max(0, merchantSealPilgrimPurchaseProgress);
    }

    public long getMerchantSealLastUseDay() {
        return merchantSealLastUseDay;
    }

    public void setMerchantSealLastUseDay(long merchantSealLastUseDay) {
        this.merchantSealLastUseDay = merchantSealLastUseDay;
    }

    public int getShepherdFluteBreedProgress() {
        return shepherdFluteBreedProgress;
    }

    public void setShepherdFluteBreedProgress(int shepherdFluteBreedProgress) {
        this.shepherdFluteBreedProgress = Math.max(0, shepherdFluteBreedProgress);
    }

    public int getShepherdFluteShearProgress() {
        return shepherdFluteShearProgress;
    }

    public void setShepherdFluteShearProgress(int shepherdFluteShearProgress) {
        this.shepherdFluteShearProgress = Math.max(0, shepherdFluteShearProgress);
    }

    public int getShepherdFluteWoolProgress() {
        return shepherdFluteWoolProgress;
    }

    public void setShepherdFluteWoolProgress(int shepherdFluteWoolProgress) {
        this.shepherdFluteWoolProgress = Math.max(0, shepherdFluteWoolProgress);
    }

    public int getShepherdFluteWoolBaseline() {
        return shepherdFluteWoolBaseline;
    }

    public void setShepherdFluteWoolBaseline(int shepherdFluteWoolBaseline) {
        this.shepherdFluteWoolBaseline = Math.max(0, shepherdFluteWoolBaseline);
    }

    public int getApiaristSmokerHoneyProgress() {
        return apiaristSmokerHoneyProgress;
    }

    public void setApiaristSmokerHoneyProgress(int apiaristSmokerHoneyProgress) {
        this.apiaristSmokerHoneyProgress = Math.max(0, apiaristSmokerHoneyProgress);
    }

    public int getApiaristSmokerCombProgress() {
        return apiaristSmokerCombProgress;
    }

    public void setApiaristSmokerCombProgress(int apiaristSmokerCombProgress) {
        this.apiaristSmokerCombProgress = Math.max(0, apiaristSmokerCombProgress);
    }

    public int getApiaristSmokerBeeBreedProgress() {
        return apiaristSmokerBeeBreedProgress;
    }

    public void setApiaristSmokerBeeBreedProgress(int apiaristSmokerBeeBreedProgress) {
        this.apiaristSmokerBeeBreedProgress = Math.max(0, apiaristSmokerBeeBreedProgress);
    }

    public int getApiaristSmokerHoneyBlockProgress() {
        return apiaristSmokerHoneyBlockProgress;
    }

    public void setApiaristSmokerHoneyBlockProgress(int apiaristSmokerHoneyBlockProgress) {
        this.apiaristSmokerHoneyBlockProgress = Math.max(0, apiaristSmokerHoneyBlockProgress);
    }

    public int getApiaristSmokerHoneyBlockBaseline() {
        return apiaristSmokerHoneyBlockBaseline;
    }

    public void setApiaristSmokerHoneyBlockBaseline(int apiaristSmokerHoneyBlockBaseline) {
        this.apiaristSmokerHoneyBlockBaseline = Math.max(0, apiaristSmokerHoneyBlockBaseline);
    }

    public long getApiaristSmokerLastUseDay() {
        return apiaristSmokerLastUseDay;
    }

    public void setApiaristSmokerLastUseDay(long apiaristSmokerLastUseDay) {
        this.apiaristSmokerLastUseDay = apiaristSmokerLastUseDay;
    }

    public int getApiaristSmokerUsesToday() {
        return apiaristSmokerUsesToday;
    }

    public void setApiaristSmokerUsesToday(int apiaristSmokerUsesToday) {
        this.apiaristSmokerUsesToday = Math.max(0, apiaristSmokerUsesToday);
    }

    public int getSurveyorCompassRedstoneProgress() {
        return surveyorCompassRedstoneProgress;
    }

    public void setSurveyorCompassRedstoneProgress(int surveyorCompassRedstoneProgress) {
        this.surveyorCompassRedstoneProgress = Math.max(0, surveyorCompassRedstoneProgress);
    }

    public int getSurveyorCompassLapisProgress() {
        return surveyorCompassLapisProgress;
    }

    public void setSurveyorCompassLapisProgress(int surveyorCompassLapisProgress) {
        this.surveyorCompassLapisProgress = Math.max(0, surveyorCompassLapisProgress);
    }

    public int getSurveyorCompassCraftedProgress() {
        return surveyorCompassCraftedProgress;
    }

    public void setSurveyorCompassCraftedProgress(int surveyorCompassCraftedProgress) {
        this.surveyorCompassCraftedProgress = Math.max(0, surveyorCompassCraftedProgress);
    }

    public int getSurveyorCompassPickaxeReadyProgress() {
        return surveyorCompassPickaxeReadyProgress;
    }

    public void setSurveyorCompassPickaxeReadyProgress(int surveyorCompassPickaxeReadyProgress) {
        this.surveyorCompassPickaxeReadyProgress = Math.max(0, surveyorCompassPickaxeReadyProgress);
    }

    public int getSurveyorCompassPickaxeBaseline() {
        return surveyorCompassPickaxeBaseline;
    }

    public void setSurveyorCompassPickaxeBaseline(int surveyorCompassPickaxeBaseline) {
        this.surveyorCompassPickaxeBaseline = Math.max(0, surveyorCompassPickaxeBaseline);
    }

    public int getSurveyorCompassModeIndex() {
        return surveyorCompassModeIndex;
    }

    public void setSurveyorCompassModeIndex(int surveyorCompassModeIndex) {
        this.surveyorCompassModeIndex = Math.max(0, surveyorCompassModeIndex);
    }

    public long getSurveyorCompassSearchCooldownUntil() { return surveyorCompassSearchCooldownUntil; }
    public void setSurveyorCompassSearchCooldownUntil(long until) { surveyorCompassSearchCooldownUntil = Math.max(0L, until); }

    public long getSurveyorCompassHomeCooldownUntil() {
        return surveyorCompassHomeCooldownUntil;
    }

    public void setSurveyorCompassHomeCooldownUntil(long surveyorCompassHomeCooldownUntil) {
        this.surveyorCompassHomeCooldownUntil = Math.max(0L, surveyorCompassHomeCooldownUntil);
    }

    public long getSurveyorCompassHomeConfirmUntil() {
        return surveyorCompassHomeConfirmUntil;
    }

    public void setSurveyorCompassHomeConfirmUntil(long surveyorCompassHomeConfirmUntil) {
        this.surveyorCompassHomeConfirmUntil = Math.max(0L, surveyorCompassHomeConfirmUntil);
    }

    public long getQuestMasterSummonBlockedUntil() {
        return questMasterSummonBlockedUntil;
    }

    public void setQuestMasterSummonBlockedUntil(long questMasterSummonBlockedUntil) {
        this.questMasterSummonBlockedUntil = Math.max(0L, questMasterSummonBlockedUntil);
    }

    public StoryArcType getActiveStoryArc() {
        return activeStoryArc;
    }

    public void setActiveStoryArc(StoryArcType activeStoryArc) {
        setActiveStoryArc(StoryLane.forArc(activeStoryArc), activeStoryArc);
    }

    public boolean isKingdomStoryActive() { return kingdomStoryArc == StoryArcType.LIVING_KINGDOMS; }

    public void setKingdomStoryActive(boolean active) {
        if (kingdomStoryArc == null || isKingdomStoryActive()) {
            setActiveStoryArc(StoryLane.KINGDOM, active ? StoryArcType.LIVING_KINGDOMS : null);
        }
    }

    public StoryArcType getActiveStoryArc(StoryLane lane) {
        java.util.Objects.requireNonNull(lane);
        return lane == StoryLane.KINGDOM ? kingdomStoryArc : activeStoryArc;
    }

    public boolean isStoryPaused(StoryArcType arc) {
        if (arc == null || !storyLanesWritable()) return false;
        StoryLane lane = StoryLane.forArc(arc);
        return getActiveStoryArc(lane) == arc && getTradeRouteString(storyPauseKey(lane))
                .equals(arc.id() + ":" + getStoryChapterProgress(arc.id()));
    }

    /** The marker binds to the occupied lane and exact chapter which the player saw. */
    public boolean setStoryPaused(StoryArcType arc, int chapter, boolean paused) {
        if (arc == null || !storyLanesWritable() || chapter < 0 || chapter >= arc.chapterCount()) return false;
        StoryLane lane = StoryLane.forArc(arc);
        if (getActiveStoryArc(lane) != arc || getStoryChapterProgress(arc.id()) != chapter
                || isStoryPaused(arc) == paused) return false;
        setTradeRouteString(storyPauseKey(lane), paused ? arc.id() + ":" + chapter : "");
        return true;
    }

    public void clearStoryPause(StoryLane lane) {
        setTradeRouteString(storyPauseKey(lane), "");
    }

    private static String storyPauseKey(StoryLane lane) {
        return lane == StoryLane.CORE ? "story.pause.core" : "story.pause.kingdom";
    }

    public void setActiveStoryArc(StoryLane lane, StoryArcType arc) {
        java.util.Objects.requireNonNull(lane);
        if (arc != null && StoryLane.forArc(arc) != lane)
            throw new IllegalArgumentException("Story arc belongs to another lane");
        if (lane == StoryLane.KINGDOM) kingdomStoryArc = arc;
        else activeStoryArc = arc;
    }

    /** Load-only conversion, after reading every map; never invokes quest or reward callbacks. */
    public boolean migrateLegacyStoryLane() {
        boolean changed = false;
        if (isKingdomStoryActive() && hasStoryCompleted(StoryArcType.LIVING_KINGDOMS.id())) {
            kingdomStoryArc = null;
            changed = true;
        }
        for (int chapter = 0; chapter < StoryArcType.LIVING_KINGDOMS.chapterCount(); chapter++) {
            if (storyFlags.remove("story_ready_living_kingdoms_" + chapter)) {
                setTradeRouteFlag("kingdoms.story.ready." + chapter, true);
                changed = true;
            }
        }
        return changed;
    }

    public long getStoryCooldownUntil() {
        return storyCooldownUntil;
    }

    public void setStoryCooldownUntil(long storyCooldownUntil) {
        this.storyCooldownUntil = Math.max(0L, storyCooldownUntil);
    }

    public String getActivePilgrimContractId() {
        return activePilgrimContractId;
    }

    public void setActivePilgrimContractId(String activePilgrimContractId) {
        this.activePilgrimContractId = activePilgrimContractId == null || activePilgrimContractId.isEmpty()
                ? null
                : activePilgrimContractId;
    }

    public RepeatableTargetProfile getActivePilgrimTargetProfile() {
        return RepeatableTargetProfile.byId(activePilgrimTargetProfile);
    }

    public void setActivePilgrimTargetProfile(RepeatableTargetProfile activePilgrimTargetProfile) {
        this.activePilgrimTargetProfile = (activePilgrimTargetProfile == null ? RepeatableTargetProfile.NORMAL : activePilgrimTargetProfile).id();
    }

    public String getOfferedPilgrimContractId() {
        return offeredPilgrimContractId;
    }

    public void setOfferedPilgrimContractId(String offeredPilgrimContractId) {
        this.offeredPilgrimContractId = offeredPilgrimContractId == null || offeredPilgrimContractId.isEmpty()
                ? null
                : offeredPilgrimContractId;
    }

    public RepeatableTargetProfile getOfferedPilgrimTargetProfile() {
        return RepeatableTargetProfile.byId(offeredPilgrimTargetProfile);
    }

    public void setOfferedPilgrimTargetProfile(RepeatableTargetProfile offeredPilgrimTargetProfile) {
        this.offeredPilgrimTargetProfile = (offeredPilgrimTargetProfile == null ? RepeatableTargetProfile.NORMAL : offeredPilgrimTargetProfile).id();
    }

    public String getOfferedPilgrimContractAltId() {
        return offeredPilgrimContractAltId;
    }

    public void setOfferedPilgrimContractAltId(String offeredPilgrimContractAltId) {
        this.offeredPilgrimContractAltId = offeredPilgrimContractAltId == null || offeredPilgrimContractAltId.isEmpty()
                ? null
                : offeredPilgrimContractAltId;
    }

    public RepeatableTargetProfile getOfferedPilgrimContractAltTargetProfile() {
        return RepeatableTargetProfile.byId(offeredPilgrimContractAltTargetProfile);
    }

    public void setOfferedPilgrimContractAltTargetProfile(RepeatableTargetProfile offeredPilgrimContractAltTargetProfile) {
        this.offeredPilgrimContractAltTargetProfile = (offeredPilgrimContractAltTargetProfile == null ? RepeatableTargetProfile.NORMAL : offeredPilgrimContractAltTargetProfile).id();
    }

    public long getPilgrimOfferDay() {
        return pilgrimOfferDay;
    }

    public void setPilgrimOfferDay(long pilgrimOfferDay) {
        this.pilgrimOfferDay = pilgrimOfferDay;
    }

    public void resetStoryState() {
        if (!storyLanesWritable()) throw new IllegalStateException("Unknown story lanes are preserved");
        vanillaRewards.forget("story");
        vanillaRewards.forget("kingdom_story");
        clearStoryProgress();
        storyDiscovered.clear();
        storyFlags.removeIf(key -> key.startsWith("shared_story_turn_in_consumed."));
        storyCompleted.clear();
        storyChapterProgressState.clear();
        activeStoryArc = null;
        kingdomStoryArc = null;
        for (int chapter = 0; chapter < StoryArcType.LIVING_KINGDOMS.chapterCount(); chapter++)
            setTradeRouteFlag("kingdoms.story.ready." + chapter, false);
        tradeRouteFlags.removeIf(key -> key.startsWith("compacts.story."));
        tradeRouteStringState.keySet().removeIf(key -> key.startsWith("compacts.story."));
        setTradeRouteString("kingdoms.story.offer_notice", "");
        storyCooldownUntil = 0L;
        storyOfferNoticeKey = null;
    }

    public void resetPilgrimContractState() {
        vanillaRewards.forget("pilgrim");
        clearPilgrimProgress();
        this.activePilgrimContractId = null;
        this.activePilgrimTargetProfile = RepeatableTargetProfile.NORMAL.id();
        this.offeredPilgrimContractId = null;
        this.offeredPilgrimTargetProfile = RepeatableTargetProfile.NORMAL.id();
        this.offeredPilgrimContractAltId = null;
        this.offeredPilgrimContractAltTargetProfile = RepeatableTargetProfile.NORMAL.id();
        this.pilgrimOfferDay = UNSET_DAY;
    }

    public void resetShardRelicQuest() {
        if (this.pendingSpecialOfferKind == SpecialQuestKind.SHARD_RELIC) {
            this.pendingSpecialOfferKind = null;
        }
        this.shardRelicQuestStage = ShardRelicQuestStage.NONE;
        this.shardRelicAmethystProgress = 0;
        this.shardRelicPotionProgress = 0;
        this.shardRelicEnchantProgress = 0;
        this.shardRelicEnderPearlProgress = 0;
        this.shardRelicBlazeRodProgress = 0;
        this.shardRelicEnchantBaseline = 0;
        this.shardRelicEnderPearlBaseline = 0;
        this.shardRelicBlazeRodBaseline = 0;
        this.shardRelicChestX = 0;
        this.shardRelicChestY = Integer.MIN_VALUE;
        this.shardRelicChestZ = 0;
    }

    public void resetMerchantSealQuest() {
        if (this.pendingSpecialOfferKind == SpecialQuestKind.MERCHANT_SEAL) {
            this.pendingSpecialOfferKind = null;
        }
        this.merchantSealQuestStage = RelicQuestStage.NONE;
        this.merchantSealTradeProgress = 0;
        this.merchantSealEmeraldProgress = 0;
        this.merchantSealVillagerPurchaseProgress = 0;
        this.merchantSealPilgrimPurchaseProgress = 0;
    }

    public void resetShepherdFluteQuest() {
        if (this.pendingSpecialOfferKind == SpecialQuestKind.SHEPHERD_FLUTE) {
            this.pendingSpecialOfferKind = null;
        }
        this.shepherdFluteQuestStage = RelicQuestStage.NONE;
        this.shepherdFluteBreedProgress = 0;
        this.shepherdFluteShearProgress = 0;
        this.shepherdFluteWoolProgress = 0;
        this.shepherdFluteWoolBaseline = 0;
    }

    public void resetApiaristSmokerQuest() {
        if (this.pendingSpecialOfferKind == SpecialQuestKind.APIARIST_SMOKER) {
            this.pendingSpecialOfferKind = null;
        }
        this.apiaristSmokerQuestStage = RelicQuestStage.NONE;
        this.apiaristSmokerHoneyProgress = 0;
        this.apiaristSmokerCombProgress = 0;
        this.apiaristSmokerBeeBreedProgress = 0;
        this.apiaristSmokerHoneyBlockProgress = 0;
        this.apiaristSmokerHoneyBlockBaseline = 0;
        this.apiaristSmokerLastUseDay = UNSET_DAY;
        this.apiaristSmokerUsesToday = 0;
    }

    public void resetSurveyorCompassQuest() {
        if (this.pendingSpecialOfferKind == SpecialQuestKind.SURVEYOR_COMPASS) {
            this.pendingSpecialOfferKind = null;
        }
        this.surveyorCompassQuestStage = RelicQuestStage.NONE;
        this.surveyorCompassRedstoneProgress = 0;
        this.surveyorCompassLapisProgress = 0;
        this.surveyorCompassCraftedProgress = 0;
        this.surveyorCompassPickaxeReadyProgress = 0;
        this.surveyorCompassPickaxeBaseline = 0;
        this.surveyorCompassModeIndex = 0;
        this.surveyorCompassSearchCooldownUntil = 0L;
        this.surveyorCompassHomeCooldownUntil = 0L;
        this.surveyorCompassHomeConfirmUntil = 0L;
    }

    public boolean hasShardRelicQuestData() {
        return this.pendingSpecialOfferKind == SpecialQuestKind.SHARD_RELIC
                || this.shardRelicQuestStage != ShardRelicQuestStage.NONE
                || this.shardRelicAmethystProgress > 0
                || this.shardRelicPotionProgress > 0
                || this.shardRelicEnchantProgress > 0
                || this.shardRelicEnderPearlProgress > 0
                || this.shardRelicBlazeRodProgress > 0
                || this.shardRelicEnchantBaseline > 0
                || this.shardRelicEnderPearlBaseline > 0
                || this.shardRelicBlazeRodBaseline > 0
                || this.shardRelicChestY != Integer.MIN_VALUE;
    }

    public boolean hasMerchantSealQuestData() {
        return this.pendingSpecialOfferKind == SpecialQuestKind.MERCHANT_SEAL
                || this.merchantSealQuestStage != RelicQuestStage.NONE
                || this.merchantSealTradeProgress > 0
                || this.merchantSealEmeraldProgress > 0
                || this.merchantSealVillagerPurchaseProgress > 0
                || this.merchantSealPilgrimPurchaseProgress > 0
                || this.merchantSealLastUseDay != UNSET_DAY;
    }

    public boolean hasShepherdFluteQuestData() {
        return this.pendingSpecialOfferKind == SpecialQuestKind.SHEPHERD_FLUTE
                || this.shepherdFluteQuestStage != RelicQuestStage.NONE
                || this.shepherdFluteBreedProgress > 0
                || this.shepherdFluteShearProgress > 0
                || this.shepherdFluteWoolProgress > 0
                || this.shepherdFluteWoolBaseline > 0;
    }

    public boolean hasApiaristSmokerQuestData() {
        return this.pendingSpecialOfferKind == SpecialQuestKind.APIARIST_SMOKER
                || this.apiaristSmokerQuestStage != RelicQuestStage.NONE
                || this.apiaristSmokerHoneyProgress > 0
                || this.apiaristSmokerCombProgress > 0
                || this.apiaristSmokerBeeBreedProgress > 0
                || this.apiaristSmokerHoneyBlockProgress > 0
                || this.apiaristSmokerHoneyBlockBaseline > 0
                || this.apiaristSmokerLastUseDay != UNSET_DAY
                || this.apiaristSmokerUsesToday > 0;
    }

    public boolean hasSurveyorCompassQuestData() {
        return this.pendingSpecialOfferKind == SpecialQuestKind.SURVEYOR_COMPASS
                || this.surveyorCompassQuestStage != RelicQuestStage.NONE
                || this.surveyorCompassRedstoneProgress > 0
                || this.surveyorCompassLapisProgress > 0
                || this.surveyorCompassCraftedProgress > 0
                || this.surveyorCompassPickaxeReadyProgress > 0
                || this.surveyorCompassPickaxeBaseline > 0
                || this.surveyorCompassModeIndex > 0
                || this.surveyorCompassSearchCooldownUntil > 0L
                || this.surveyorCompassHomeCooldownUntil > 0L
                || this.surveyorCompassHomeConfirmUntil > 0L;
    }

    public boolean hasPilgrimContractData() {
        return this.activePilgrimContractId != null
                || this.offeredPilgrimContractId != null
                || this.offeredPilgrimContractAltId != null
                || this.pilgrimOfferDay != UNSET_DAY
                || !this.pilgrimIntState.isEmpty()
                || !this.pilgrimFlags.isEmpty();
    }
}
