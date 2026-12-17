package de.quest.shrine;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.guild.VillageGuildState;
import de.quest.kingdom.LivingWorldStories;
import de.quest.kingdom.RegionalSupplyStory;
import de.quest.util.TimeUtil;
import de.quest.village.LivingVillageNetworkState;
import de.quest.village.NoticeDeliveryEffect;
import de.quest.village.VillageRequestOffer;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** One outstanding world effect per ordinary delivery actor, across independent SavedData files. */
final class NoticeDeliveryRecovery {
    private static final String PENDING = "delivery_inventory.notice_pending";
    private static final String APPLIED = "delivery_inventory.notice_acknowledged";
    private static final Completion NOTHING_PENDING = new Completion(null, 0, false);
    record Completion(LivingVillageNetworkState.SupportResult support, int charges, boolean regionalReward) {}

    private NoticeDeliveryRecovery() {}

    static NoticeDeliveryEffect prepare(ServerLevel world, ServerPlayer player, PlayerQuestData data,
                                        VillageNoticeContext context, VillageRequestOffer offer, UUID transaction) {
        var server = world.getServer();
        var network = LivingVillageNetworkState.get(server);
        var view = context.bond();
        var before = network.snapshot(player.getUUID(), view.index()).orElse(null);
        if (world != server.overworld() || before == null || !before.equals(view.network())
                || !network.canApplyNotice(player.getUUID()) || !data.validProgressGeneration()) return null;
        var guilds = VillageGuildState.get(server);
        var guild = guilds.guildFor(player.getUUID()).map(VillageGuildState.GuildSnapshot::id).orElse(null);
        if (guild != null && !guilds.canApplyNotice(player.getUUID())) return null;
        var effect = new NoticeDeliveryEffect(player.getUUID(), transaction, data.progressGeneration(),
                context.villageId(), context.dimension(), view.index(), view.x(), view.z(), view.type(),
                before.need(), before.cyclesCompleted(), Math.max(1, offer.support()), TimeUtil.currentDay(),
                offer.primaryNeed(), world.getGameTime(), guild, offer.primaryNeed()
                        ? LivingWorldStories.noticeCandidate(world, data, context.villageId()) : null,
                RegionalSupplyStory.prepareNoticeReceipt(world, player.getUUID(), context.villageId(),
                        offer.request().item(), transaction));
        // The target row may have been created by opening this board. Establish its durable baseline first.
        return OrdinaryDeliveryInventory.persistSavedData(player, LivingVillageNetworkState.TYPE, network)
                ? effect : null;
    }

    static void remember(PlayerQuestData data, NoticeDeliveryEffect effect) {
        data.setTradeRouteString(PENDING, effect.encode());
    }

    static boolean recover(ServerPlayer player) {
        return complete(player) != null;
    }

    static Completion complete(ServerPlayer player) {
        var server = player.level().getServer();
        var quests = QuestState.get(server);
        var data = quests.getPlayersView().get(player.getUUID());
        if (data == null || data.getTradeRouteString(PENDING).isEmpty()) return NOTHING_PENDING;
        String raw = data.getTradeRouteString(PENDING);
        var effect = NoticeDeliveryEffect.decode(raw);
        if (effect == null || !effect.actor().equals(player.getUUID()) || !data.validProgressGeneration()
                || effect.generation() != data.progressGeneration()
                || !effect.transaction().toString().equals(data.getTradeRouteString(OrdinaryDeliveryInventory.COMMITTED))
                || !effect.village().toString().equals(data.getTradeRouteString(VillageBondService.villageKey(effect.index(), "canonical_id")))
                || !VillageBondService.matchesStoredDimension(data, VillageBondService.villageKey(effect.index(), "dimension"), effect.dimension()))
            return null;

        String acknowledged = data.getTradeRouteString(APPLIED);
        if (acknowledged.equals(effect.transaction().toString()))
            return acknowledge(player, quests, data, raw, acknowledged) ? NOTHING_PENDING : null;
        if (!acknowledged.isEmpty() || !OrdinaryDeliveryInventory.persistSavedData(player, QuestState.TYPE, quests))
            return null;

        var network = LivingVillageNetworkState.get(server);
        var support = network.applyNotice(effect);
        if (support == null || !OrdinaryDeliveryInventory.persistSavedData(player, LivingVillageNetworkState.TYPE, network))
            return null;
        if (effect.guild() != null) {
            var guilds = VillageGuildState.get(server);
            if (!guilds.applyNoticeRenown(effect.guild(), effect.actor(), effect.transaction(), effect.primary() ? 8 : 5)
                    || !OrdinaryDeliveryInventory.persistSavedData(player, VillageGuildState.TYPE, guilds)) return null;
        }

        var world = server.overworld();
        boolean regionalReward = RegionalSupplyStory.finishRecoveredNotice(data, effect);
        LivingWorldStories.finishNotice(data, effect.tarin(), effect.transaction(), effect.gameTime());
        int charges = support.needAdvanced()
                ? VillageBondService.addWayshrineChargesForVillage(world, effect.actor(), effect.index(), 1) : 0;
        VillageBondService.updateStoryBondProgress(world, player);
        return acknowledge(player, quests, data, raw, effect.transaction().toString())
                ? new Completion(support, charges, regionalReward) : null;
    }

    private static boolean acknowledge(ServerPlayer player, QuestState quests, PlayerQuestData data, String raw, String receipt) {
        // Personal consequences and removal of the pending operation are a single QuestState snapshot.
        data.setTradeRouteString(PENDING, "");
        data.setTradeRouteString(APPLIED, "");
        if (OrdinaryDeliveryInventory.persistSavedData(player, QuestState.TYPE, quests)) return true;
        // A failed readback leaves the in-memory postimage gated until the next verified save.
        data.setTradeRouteString(PENDING, raw);
        data.setTradeRouteString(APPLIED, receipt);
        quests.setDirty();
        return false;
    }
}
