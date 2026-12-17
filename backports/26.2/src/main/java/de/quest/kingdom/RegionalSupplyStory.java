package de.quest.kingdom;

import de.quest.caravan.KingdomRouteConnections;
import de.quest.caravan.KingdomRouteConnections.Connection;
import de.quest.caravan.TradeContractType;
import de.quest.caravan.TradeGuildService;
import de.quest.caravan.TradeRouteService;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import de.quest.village.GuildCornerLandmarkState;
import de.quest.village.LivingVillageNetworkState;
import de.quest.village.LivingVillageNetworkState.VillageSnapshot;
import de.quest.village.NoticeDeliveryEffect;
import de.quest.village.VillageLifeState;
import de.quest.village.VillageNeed;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/** One personal choice witnessed by the regular notice and guild freight transactions. */
public final class RegionalSupplyStory {
    private static final String KEY = "kingdoms.regional_supply.v1";
    private static final String HEARD = KEY + ".heard";
    private static final String COMMITTED = "kingdoms.regional_supply.v2.committed";
    private static final String TEXT = "message.village-quest.regional_supply.";
    enum Outcome { OPEN, FREIGHT, NOTICE }
    record Case(UUID route, UUID origin, UUID destination, VillageNeed need, int cycle, Outcome outcome) {
        Case finish(Outcome result) { return new Case(route, origin, destination, need, cycle, result); }
    }
    record Talk(Component line, Case next, int mark) {}

    private RegionalSupplyStory() {}

    static boolean canAbandon(PlayerQuestData data) {
        var story = read(data);
        return story != null && story.outcome() == Outcome.OPEN;
    }

    static void abandon(PlayerQuestData data) { data.setTradeRouteString(KEY,""); }

    static Case read(PlayerQuestData data) {
        String saved = data.getTradeRouteString(KEY);
        if (saved.length() > 200) return null;
        String[] row = saved.split("/", -1);
        if (row.length != 6) return null;
        try {
            var origin = UUID.fromString(row[1]);
            var destination = UUID.fromString(row[2]);
            int cycle = Integer.parseInt(row[4]);
            return cycle < 0 || origin.equals(destination) ? null : new Case(UUID.fromString(row[0]), origin,
                    destination, VillageNeed.valueOf(row[3]), cycle, Outcome.valueOf(row[5]));
        } catch (IllegalArgumentException invalid) { return null; }
    }

    static void save(PlayerQuestData data, Case story) {
        data.setTradeRouteString(KEY, identity(story) + "/" + story.outcome);
    }

    private static String identity(Case story) {
        return story.route + "/" + story.origin + "/" + story.destination + "/" + story.need + "/" + story.cycle;
    }

    /** Called synchronously with committed delivery, before the server can snapshot either SavedData. */
    static void rememberReceipt(LivingVillageNetworkState network, UUID actor, PlayerQuestData data, UUID transaction) {
        var story = read(data);
        if (story == null || story.outcome == Outcome.OPEN || !validId(actor) || !validId(transaction)
                || !data.validProgressGeneration()) return;
        // The personal postimage, including its native completion and this marker, shares one document.
        String receipt = receipt(story, actor, transaction, data.progressGeneration());
        data.setTradeRouteString(COMMITTED, receipt);
        network.rememberShortageReceipt(actor, receipt);
    }

    private static String receipt(Case story, UUID actor, UUID transaction, int generation) {
        return "2/" + actor + "/" + identity(story) + "/" + story.outcome + "/" + transaction + "/" + generation;
    }

    private static boolean validId(UUID id) {
        return id != null && !id.equals(BuildingSessionPolicy.NONE);
    }

    public static void recover(ServerPlayer actor) {
        var server = actor.level().getServer();
        if (!server.isSameThread()) return;
        var quests = QuestState.get(server);
        var data = quests.getPlayersView().get(actor.getUUID());
        var story = data == null ? null : read(data);
        if (story == null || story.outcome != Outcome.OPEN) return;
        if (restore(data, actor.getUUID(), LivingVillageNetworkState.get(server).shortageReceipt(actor.getUUID()))) quests.setDirty();
    }

    static boolean restore(PlayerQuestData data, UUID actor, String receipt) {
        var story = read(data);
        if (story == null || story.outcome != Outcome.OPEN || !validId(actor) || !data.validProgressGeneration()
                || !receipt.startsWith("2/") || !receipt.equals(data.getTradeRouteString(COMMITTED))) return false;
        var fields = receipt.split("/", -1);
        if (fields.length != 10) return false;
        try {
            var outcome = Outcome.valueOf(fields[7]);
            var transaction = UUID.fromString(fields[8]);
            var finished = story.finish(outcome);
            if (outcome == Outcome.OPEN || !validId(transaction)
                    || !receipt.equals(receipt(finished, actor, transaction, data.progressGeneration()))) return false;
            save(data, finished);
            return true;
        } catch (IllegalArgumentException malformed) { return false; }
    }

    static void heard(PlayerQuestData data, Talk talk) {
        if (talk.next != null) save(data, talk.next);
        if (talk.mark != 0) data.setTradeRouteInt(HEARD, data.getTradeRouteInt(HEARD) | talk.mark);
    }

    static Talk talk(ServerLevel world, ServerPlayer actor, LivingKingdomsState state, QuestState quests,
                     PlayerQuestData data, KingdomPersonRegistry.View person) {
        if (state.readOnly()) return null;
        var story = read(data);
        if (story == null) {
            if (!data.getTradeRouteString(KEY).isEmpty() || person.role() != KingdomPersonRegistry.Role.STOREKEEPER) return null;
            return offer(world, actor, state, quests, data, person.village());
        }
        if (story.outcome == Outcome.OPEN) {
            if (person.role() != KingdomPersonRegistry.Role.STOREKEEPER || !story.origin.equals(person.village())) return null;
            var line = currentNeed(world, state, quests, actor.getUUID(), story) ? directions(world, actor, state, data, story) : null;
            if (line == null) {
                var next = offer(world, actor, state, quests, data, person.village());
                return next == null ? new Talk(t("paused"), null, 0) : next;
            }
            return new Talk(line, null, 0);
        }
        int mark = person.role() == KingdomPersonRegistry.Role.STOREKEEPER && story.origin.equals(person.village()) ? 1
                : person.role() == KingdomPersonRegistry.Role.LEADER && story.destination.equals(person.village()) ? 2 : 0;
        if (mark == 0 || (data.getTradeRouteInt(HEARD) & mark) != 0) return null;
        String line = story.outcome.name().toLowerCase(Locale.ROOT) + (mark == 1 ? "_store" : "_leader");
        return new Talk(t(line, story.need.label()), null, mark);
    }

    private static Talk offer(ServerLevel world, ServerPlayer actor, LivingKingdomsState state, QuestState quests,
                              PlayerQuestData data, UUID origin) {
        var server = world.getServer();
        if (data.getTradeRouteInt("route_count") <= 0) return null;
        var life = VillageLifeState.get(server);
        var routes = KingdomRouteConnections.read(state, life, actor.getUUID(), data);
        if (routes.isEmpty()) return null;
        var network = LivingVillageNetworkState.get(server);
        int rank = TradeGuildService.guildRank(world, actor.getUUID());
        for (var route : routes) {
            if (!route.active() || !route.home().equals(origin)) continue;
            var target = state.village(route.destination()).orElse(null);
            if (target == null || target.origin() != LivingKingdomsState.Origin.GENERATED
                    || life.status(target.legacyKey()) != VillageLifeState.Status.ACTIVE || board(world, target) == null
                    || state.anchors().official(target.id(), BuildingScanner.Role.COUNCIL).isEmpty()
                    || state.anchors().knownDetached(target.id(), BuildingScanner.Role.COUNCIL)) continue;
            var before = KingdomMarketDemandService.personalSnapshot(state, quests, network, actor.getUUID(), target.id());
            if (before == null || before.support() >= 40 || freightType(before.need(), rank) == null) continue;
            var next = new Case(route.id(), origin, target.id(), before.need(), before.cyclesCompleted(), Outcome.OPEN);
            var line = directions(world, actor, state, data, next);
            if (line != null) return new Talk(line, next, 0);
        }
        return null;
    }

    static TradeContractType freightType(VillageNeed need, int rank) {
        for (var type : TradeContractType.values())
            if (type.requiredGuildRank() <= rank && need.matches(type.item())) return type;
        return null;
    }

    public static VillageNeed freightNeed(ServerLevel world, UUID actor) {
        if (!world.getServer().isSameThread() || world != world.getServer().overworld()) return null;
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayersView().get(actor);
        var story = data == null ? null : read(data);
        if (story == null || story.outcome != Outcome.OPEN) return null;
        var state = LivingKingdomsState.get(world.getServer());
        var life = VillageLifeState.get(world.getServer());
        if (KingdomRouteConnections.read(state, life, actor, data).stream().noneMatch(route -> accepted(story, route))) return null;
        return currentNeed(world, state, quests, actor, story) ? story.need : null;
    }

    private static boolean currentNeed(ServerLevel world, LivingKingdomsState state, QuestState quests, UUID actor, Case story) {
        if (state.village(story.destination).isEmpty()) return false;
        var stock = KingdomMarketDemandService.personalSnapshot(state, quests, LivingVillageNetworkState.get(world.getServer()),
                actor, story.destination);
        return matches(story, stock) && stock.support() < 40;
    }

    private static Component directions(ServerLevel world, ServerPlayer actor, LivingKingdomsState state, PlayerQuestData data, Case story) {
        var target = state.village(story.destination).orElse(null);
        if (target == null || VillageLifeState.get(world.getServer()).status(target.legacyKey()) != VillageLifeState.Status.ACTIVE)
            return null;
        var routes = KingdomRouteConnections.read(state, VillageLifeState.get(world.getServer()), actor.getUUID(), data);
        boolean freight = routes.stream().anyMatch(route -> accepted(story, route));
        boolean localAccess = de.quest.reputation.SocialReputationRules.decision(
                de.quest.reputation.SocialReputationRules.ServiceKind.NOTICE_ACCEPT, data.socialReputation(), target.legacyKey()).allowed();
        var site = localAccess && TradeRouteService.isRegisteredDestination(state, data, target.legacyKey().dimension(),
                target.legacyKey().anchorX(), target.legacyKey().anchorZ()) ? board(world, target) : null;
        if (site == null && !freight) return null;
        var type = freightType(story.need, TradeGuildService.guildRank(world, actor.getUUID()));
        if (site == null && type == null) return null;
        if (site == null) return t("freight_only", target.name(), type.title(), story.need.label());
        if (!freight || type == null) return t("notice_only", target.name(), story.need.label(), site.getX(), site.getY(), site.getZ());
        return t("choice", target.name(), type.title(), story.need.label(), site.getX(), site.getY(), site.getZ());
    }

    private static BlockPos board(ServerLevel world, LivingKingdomsState.VillageView target) {
        var key = target.legacyKey();
        var landmarks = GuildCornerLandmarkState.get(world.getServer());
        var site = landmarks.snapshot(new GuildCornerLandmarkState.VillageKey(key.dimension(), key.anchorX(), key.anchorZ())).orElse(null);
        if (site == null || !landmarks.isCurrentGeneratedPost(site)) return null;
        return !world.hasChunkAt(site.cornerPos()) || world.getBlockState(site.cornerPos()).is(de.quest.registry.ModBlocks.GUILD_NOTICE_POST)
                ? site.cornerPos() : null;
    }

    public static List<JournalActiveQuest> journal(ServerLevel world, ServerPlayer actor) {
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        var story = read(data);
        if (story == null || story.outcome != Outcome.OPEN) return List.of();
        var state = LivingKingdomsState.get(world.getServer());
        var details = currentNeed(world, state, quests, actor.getUUID(), story)
                ? directions(world, actor, state, data, story) : null;
        if (details == null) return List.of(new JournalActiveQuest(
                new TrackerEntry("special:regional_supply", "special", t("title"), t("paused")), List.of(t("paused")), -1));
        return List.of(new JournalActiveQuest(new TrackerEntry("special:regional_supply", "special", t("title"), t("short")), List.of(details), -1));
    }

    public static VillageSnapshot beforeFreight(ServerLevel world, UUID actor, int index, Item item) {
        if (!world.getServer().isSameThread() || world != world.getServer().overworld()) return null;
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayersView().get(actor);
        var story = data == null ? null : read(data);
        if (story == null || story.outcome != Outcome.OPEN || !story.need.matches(item)) return null;
        var state = LivingKingdomsState.get(world.getServer());
        var route = KingdomRouteConnections.route(state, VillageLifeState.get(world.getServer()), actor, data, index).orElse(null);
        if (!accepted(story, route)) return null;
        return beforeNotice(world, actor, route.destination(), item);
    }

    public static VillageSnapshot beforeNotice(ServerLevel world, UUID actor, UUID village, Item item) {
        if (!world.getServer().isSameThread() || world != world.getServer().overworld()) return null;
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayersView().get(actor);
        var story = data == null ? null : read(data);
        if (story == null || story.outcome != Outcome.OPEN || !story.destination.equals(village) || !story.need.matches(item)) return null;
        var current = KingdomMarketDemandService.personalSnapshot(LivingKingdomsState.get(world.getServer()), quests,
                LivingVillageNetworkState.get(world.getServer()), actor, village);
        return matches(story, current) && current.support() < 40 ? current : null;
    }

    public static String prepareNoticeReceipt(ServerLevel world, UUID actor, UUID village, Item item, UUID transaction) {
        if (!validId(transaction) || beforeNotice(world, actor, village, item) == null) return "";
        var data = QuestState.get(world.getServer()).getPlayerData(actor);
        return receipt(read(data).finish(Outcome.NOTICE), actor, transaction, data.progressGeneration());
    }

    /** The committed operation already contains the exact open case observed at the board. */
    public static boolean finishRecoveredNotice(PlayerQuestData data, NoticeDeliveryEffect effect) {
        var story = read(data);
        if (story == null || story.outcome != Outcome.OPEN || !story.destination.equals(effect.village())
                || story.need != effect.need() || story.cycle != effect.cycle()) return false;
        var finished = story.finish(Outcome.NOTICE);
        var expected = receipt(finished, effect.actor(), effect.transaction(), effect.generation());
        if (!expected.equals(effect.shortageReceipt())) return false;
        save(data, finished);
        de.quest.reward.StoryRewardService.recordCompletionBonus(data, de.quest.reward.StoryReward.RAIN_PROVISIONS_PAY);
        data.setTradeRouteString(COMMITTED, expected);
        return true;
    }

    public static void rewardDelivery(ServerPlayer player) {
        de.quest.reward.StoryRewardService.awardAtTurnIn(player,de.quest.reward.StoryReward.RAIN_PROVISIONS,
                de.quest.reward.StoryReward.RAIN_PROVISIONS_PAY);
    }

    static boolean finishNotice(PlayerQuestData data, UUID village, VillageSnapshot before, VillageSnapshot after, Item item) {
        var story = read(data);
        return story != null && story.destination.equals(village) && finish(data, story, before, after, item, Outcome.NOTICE);
    }

    static boolean finishFreight(PlayerQuestData data, Connection route, VillageSnapshot before, VillageSnapshot after, Item item) {
        var story = read(data);
        return accepted(story, route) && finish(data, story, before, after, item, Outcome.FREIGHT);
    }

    private static boolean accepted(Case story, Connection route) {
        return story != null && route != null && route.active() && story.route.equals(route.id())
                && story.origin.equals(route.home()) && story.destination.equals(route.destination());
    }

    private static boolean matches(Case story, VillageSnapshot stock) {
        return stock != null && stock.need() == story.need && stock.cyclesCompleted() == story.cycle;
    }

    private static boolean finish(PlayerQuestData data, Case story, VillageSnapshot before, VillageSnapshot after, Item item, Outcome result) {
        if (story.outcome != Outcome.OPEN || !story.need.matches(item) || !matches(story, before)
                || after == null || before.index() != after.index() || before.type() != after.type()
                || before.x() != after.x() || before.z() != after.z() || after.revision() <= before.revision()
                || !(after.cyclesCompleted() == before.cyclesCompleted() && before.need() == after.need()
                        && after.support() > before.support() || (long) after.cyclesCompleted() == (long) before.cyclesCompleted() + 1)) return false;
        save(data, story.finish(result));
        de.quest.reward.StoryRewardService.recordCompletionBonus(data, de.quest.reward.StoryReward.RAIN_PROVISIONS_PAY);
        return true;
    }

    static Component t(String key, Object... args) { return Component.translatable(TEXT + key, args); }
}
