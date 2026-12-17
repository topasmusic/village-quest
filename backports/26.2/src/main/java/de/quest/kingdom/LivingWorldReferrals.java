package de.quest.kingdom;

import de.quest.caravan.TradeRouteService;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import de.quest.quest.QuestBookHelper;
import de.quest.shrine.VillageNoticeBoardService;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Referrals expose the current native entry points and bind each link to the observed occasion. */
final class LivingWorldReferrals {
    private static final String KEY = "kingdoms.living_world_referral.";
    private enum Kind { BOARD, MARKET, FREIGHT }
    private record Offer(Kind kind, UUID occasion, BooleanSupplier open) {}

    private LivingWorldReferrals() {}

    static Component append(ServerLevel world, ServerPlayer actor, KingdomNpcEntity npc,
                            KingdomPersonRegistry.View person, PlayerQuestData data) {
        var options = Component.empty();
        for (var offer : offers(world, actor, npc, person, data)) {
            options.append(LivingWorldStories.action(npc, "refer_" + offer.occasion,
                    "refer_" + offer.kind.name().toLowerCase(java.util.Locale.ROOT)));
        }
        return options;
    }

    static boolean open(ServerLevel world, ServerPlayer actor, KingdomNpcEntity npc,
                        KingdomPersonRegistry.View person, PlayerQuestData data, String expected) {
        for (var offer : offers(world, actor, npc, person, data)) {
            if (offer.occasion.toString().equals(expected) && offer.open.getAsBoolean()) {
                data.setTradeRouteString(key(person, offer.kind), expected);
                QuestState.get(world.getServer()).setDirty();
                return true;
            }
        }
        return LivingWorldStories.tell(actor, "referral_expired");
    }

    private static List<Offer> offers(ServerLevel world, ServerPlayer actor, KingdomNpcEntity npc,
                                      KingdomPersonRegistry.View person, PlayerQuestData data) {
        if (person.visit() != null || !data.validProgressGeneration()) return List.of();
        var state = LivingKingdomsState.get(world.getServer());
        boolean nela = person.role() == KingdomPersonRegistry.Role.NELA;
        boolean tarin = person.role() == KingdomPersonRegistry.Role.TARIN;
        if (!nela && !tarin || !LivingWorldStories.hasStory(data, person.id())) return List.of();
        boolean completed = LivingWorldStories.completed(data, person.id());
        if (nela && !completed) return List.of();
        long now = world.getServer().overworld().getGameTime();
        var reception = state.livingWorldPlaces().active(person.village(), LivingWorldPlaces.Kind.RECEPTION, now).orElse(null);
        if (nela && (reception == null || npc.blockPosition().distSqr(reception.geometry().work()) > 64
                || LivingWorldPlaces.obstruction(world, reception.geometry()) != null)) return List.of();
        var result = new ArrayList<Offer>(3);
        for (BlockPos point : BlockPos.withinManhattan(actor.blockPosition(), 6, 6, 6)) {
            if (point.distManhattan(actor.blockPosition()) > 6) break;
            if (!world.hasChunkAt(point) || !world.getBlockState(point).is(de.quest.registry.ModBlocks.GUILD_NOTICE_POST)) continue;
            var board = point.immutable();
            VillageNoticeBoardService.referral(world, actor, board, person.village()).ifPresent(receipt ->
                    add(result, person, data, Kind.BOARD, receipt,
                            () -> VillageNoticeBoardService.openReferral(world, actor, board, person.village(), receipt)));
            if (!result.isEmpty()) break;
        }
        if (completed) {
            var visit = state.markets().visit(person.village()).filter(KingdomMarketLedger.VisitView::open).orElse(null);
            if (visit != null) for (var trader : visit.traders()) {
                if (trader.home().equals(person.village()) || trader.goods().stream().noneMatch(goods -> goods.stock() > 0)) continue;
                var body = state.people().person(trader.person()).map(KingdomPersonRegistry.View::body).orElse(null);
                if (body != null && world.getEntity(body) instanceof KingdomNpcEntity merchant
                        && KingdomMarketUiService.canOpen(actor, merchant)) {
                    add(result, person, data, Kind.MARKET, visit.id() + "/" + trader.person(),
                            () -> KingdomMarketUiService.open(world, actor, merchant));
                    break;
                }
            }
            var freight = world == world.getServer().overworld()
                    ? LivingWorldTrade.select(world, actor.getUUID(), data, person.village(), null) : null;
            if (freight != null) {
                var need = freight.need();
                add(result, person, data, Kind.FREIGHT,
                        freight.route().id() + "/" + need.type() + "/" + need.cyclesCompleted() + "/" + need.need(), () -> {
                            QuestBookHelper.closeJournal(actor);
                            TradeRouteService.openMap(world, actor);
                            return true;
                        });
            }
        }
        return result;
    }

    private static void add(List<Offer> result, KingdomPersonRegistry.View person, PlayerQuestData data,
                            Kind kind, String source, BooleanSupplier action) {
        var occasion = UUID.nameUUIDFromBytes((person.id() + "/" + kind + "/" + source).getBytes(StandardCharsets.UTF_8));
        if (!occasion.toString().equals(data.getTradeRouteString(key(person, kind))))
            result.add(new Offer(kind, occasion, action));
    }

    private static String key(KingdomPersonRegistry.View person, Kind kind) { return KEY + person.id() + "." + kind; }
}
