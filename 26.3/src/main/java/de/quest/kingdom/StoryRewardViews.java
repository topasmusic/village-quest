package de.quest.kingdom;

import de.quest.caravan.TradeGuildService;
import de.quest.caravan.TradeRouteService;
import de.quest.data.QuestState;
import de.quest.network.StoryRewardOverviewPayload;
import de.quest.reward.StoryReward;
import de.quest.reward.StoryRewardService;
import de.quest.shrine.VillageBondService;
import de.quest.util.TimeUtil;
import de.quest.village.VillageCondition;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public final class StoryRewardViews {
    private StoryRewardViews() {}

    public static void openTradeBook(ServerPlayer actor) {
        var world = actor.level();
        if (world != world.getServer().overworld()) {
            actor.sendSystemMessage(StoryRewardService.text("trade_unavailable"));
            return;
        }
        var actorId = actor.getUUID();
        var title = StoryRewardService.text("trade_title", TradeRouteService.routeCount(world, actorId));
        var lines = new ArrayList<Component>();
        var villages = VillageBondService.knownVillages(world, actorId);
        for (var village : villages.stream().limit(12).toList()) {
            var snapshot = village.network();
            var pos = new BlockPos(village.x(), 0, village.z());
            var name = KingdomVillageService.name(world, village.x(), village.z(), village.type().label());
            if (snapshot == null) {
                lines.add(StoryRewardService.text("trade_unknown", name));
                continue;
            }
            boolean current = world.hasChunkAt(pos) && snapshot.lastInteractionDay() >= TimeUtil.currentDay() - 1;
            String key = current ? "trade_need" : "trade_last_known";
            if (!current || snapshot.condition() == VillageCondition.STRAINED || snapshot.condition() == VillageCondition.CRISIS)
                lines.add(StoryRewardService.text(key, name, snapshot.need().label()));
        }
        if (lines.isEmpty()) lines.add(StoryRewardService.text(villages.isEmpty() ? "trade_no_news" : "trade_no_shortages"));
        boolean canPlanFreight = TradeRouteService.hasRouteAccess(world, actorId)
                && TradeRouteService.routeCount(world, actorId) > 0;
        var offers = canPlanFreight ? TradeGuildService.planningOffers(world, actorId) : java.util.List.<de.quest.caravan.TradeContractType>of();
        if (offers.isEmpty()) lines.add(StoryRewardService.text("trade_no_freight"));
        for (var offer : offers)
            lines.add(StoryRewardService.text("trade_offer", offer.title(), offer.amount(),
                    new ItemStack(offer.item()).getHoverName()));
        send(actor, title, lines, true);
    }

    public static int showPlanningMap(ServerPlayer actor) {
        if (!StoryRewardService.canAct(actor)) return 0;
        var book = de.quest.registry.ModItems.storyReward(StoryReward.TRADER_BOOK);
        if (!actor.getMainHandItem().is(book) && !actor.getOffhandItem().is(book)) return 0;
        TradeRouteService.openPlanningMap(actor.level(), actor);
        return 1;
    }

    public static int openWornCrown(ServerPlayer actor) {
        var stack = actor.getItemBySlot(EquipmentSlot.HEAD);
        if (!stack.is(de.quest.registry.ModItems.storyReward(StoryReward.COMPACT_CROWN)) || !StoryRewardService.canAct(actor))
            return 0;
        var world = actor.level();
        var state = LivingKingdomsState.get(world.getServer());
        var id = StoryRewardEvidence.parse(StoryRewardService.itemRealm(stack));
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        if (permittedRealm(state, data, actor.getUUID(), id) == null) {
            actor.sendSystemMessage(StoryRewardService.text("crown_unavailable"), true);
            return 0;
        }
        return de.quest.quest.QuestBookHelper.openJournal(world,actor) ? 1 : 0;
    }

    private static void send(ServerPlayer actor, Component title, List<Component> lines, boolean map) {
        if (ServerPlayNetworking.canSend(actor, StoryRewardOverviewPayload.ID)) {
            ServerPlayNetworking.send(actor, new StoryRewardOverviewPayload(title, lines, map));
        } else {
            actor.sendSystemMessage(title.copy().withStyle(ChatFormatting.GOLD));
            lines.forEach(actor::sendSystemMessage);
        }
    }

    private static CrownCompacts.Realm permittedRealm(LivingKingdomsState state, de.quest.data.PlayerQuestData data,
                                                       UUID actor, UUID id) {
        if (id == null || state.readOnly() || state.compacts().readOnly()
                || !(id.equals(CrownCompactsProgress.kingdom(data)) || id.equals(CrownCompactsRewards.earnedRealm(data)))) return null;
        return state.compacts().kingdom(id).filter(CrownCompacts.Realm::crowned)
                .filter(realm -> realm.members().stream().anyMatch(village -> state.canManageVillage(actor, village)))
                .orElse(null);
    }

    public static void inspectTrophy(ServerPlayer actor, String realmId) {
        var world = actor.level();
        var id = StoryRewardEvidence.parse(realmId);
        if (id == null) return;
        var state = LivingKingdomsState.get(world.getServer());
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        var realm = permittedRealm(state, data, actor.getUUID(), id);
        if (realm != null) actor.sendSystemMessage(StoryRewardService.text("trophy_realm",
                Component.literal(realm.name()), CrownCompactsDesk.emblem(realm.emblem())), true);
    }
}
