package de.quest.kingdom;

import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import de.quest.village.LivingVillageNetworkState;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;

/** Opportunistic routines at certified places, using the existing loaded entity worklist. */
final class LivingWorldVillageScenes {
    private static final Map<MinecraftServer, Map<UUID, Workshop>> WORKSHOPS = new WeakHashMap<>();
    private static final Map<MinecraftServer, Set<String>> LAST_WORK = new WeakHashMap<>();
    record PositionPair(BlockPos bera, BlockPos nela) {}
    private record Workshop(String occasion, UUID bera, UUID nela, LivingWorldPlaces.Active place,
                            long expires, int stage) {
        Workshop advance() { return new Workshop(occasion, bera, nela, place, expires, stage + 1); }
    }

    private LivingWorldVillageScenes() {}

    static boolean activity(ServerLevel world, LivingKingdomsState state, KingdomNpcEntity npc,
                            KingdomPersonRegistry.View person, KingdomAnchorRegistry.AnchorView anchor,
                            BuildingScanner.Report report, long now, boolean trialActive) {
        if (npc.isSleeping() || trialActive || npc.hurtTime > 0) {
            if (trialActive && (person.role() == KingdomPersonRegistry.Role.BERA || person.role() == KingdomPersonRegistry.Role.NELA))
                cancelWorkshop(world, person.village());
            return false;
        }
        var places = state.livingWorldPlaces();
        if (person.visit() != null) return visitingReception(world, state, npc, person, anchor, report, now);
        long phase = phase(person.village(), now);
        UUID arriving = phase == 1 ? visitingTrader(state, person.village()) : null;
        var visitor = arriving == null ? null : actualVisitor(world, state, arriving);
        boolean receiving = visitor != null
                && places.active(person.village(), LivingWorldPlaces.Kind.RECEPTION, now).isPresent();
        if ((person.role() == KingdomPersonRegistry.Role.BERA || person.role() == KingdomPersonRegistry.Role.NELA)
                && workshop(world, state, npc, person, anchor, report, now, receiving)) return true;
        if (person.role() == KingdomPersonRegistry.Role.NELA || person.role() == KingdomPersonRegistry.Role.INNKEEPER
                && person.guest() < 0 && state.people().staff(person.village(), KingdomPersonRegistry.Role.NELA)
                        .filter(p -> p.body() != null && world.getEntity(p.body()) instanceof KingdomNpcEntity companion
                                && KingdomNpcService.available(world, companion).isPresent()).isEmpty()) {
            var reception = places.active(person.village(), LivingWorldPlaces.Kind.RECEPTION, now).orElse(null);
            if (reception != null && reception.binding().anchor().equals(anchor.id())) {
                if (visitor != null && visitor.blockPosition().distSqr(reception.geometry().work()) > 64) visitor = null;
                var source = state.markets().homeNeedSource(person.village()).orElse(null);
                boolean shortage = source != null && LivingVillageNetworkState.get(world.getServer())
                        .marketSnapshot(source.owner(), source.index()).filter(stock -> stock.support() < 40).isPresent();
                BlockPos target = visitor != null || shortage || phase == 1 ? reception.geometry().work() : reception.geometry().approach();
                if (visitor != null && npc.distanceToSqr(visitor) <= 36 && npc.hasLineOfSight(visitor) && npc.beginSmallTalk(now))
                    NpcSpeechService.exchange(world, npc, visitor, LivingWorldStories.text("arrival"), LivingWorldStories.text("arrival_reply"));
                return use(world, npc, report, target, now);
            }
        }
        if (person.role() == KingdomPersonRegistry.Role.TARIN && anchor.role() != BuildingScanner.Role.MARKET) {
            var reception = places.active(person.village(), LivingWorldPlaces.Kind.RECEPTION, now).orElse(null);
            var point = reception != null && reception.binding().anchor().equals(anchor.id()) ? reception.geometry()
                    : java.util.Optional.ofNullable(LivingWorldStories.localHandover(state, person, now))
                        .map(LivingWorldPlaces.Selection::geometry).orElse(null);
            if (point != null) return use(world, npc, report, phase == 3 ? point.work() : point.approach(), now);
        }
        return false;
    }

    private static boolean workshop(ServerLevel world, LivingKingdomsState state, KingdomNpcEntity npc,
                                    KingdomPersonRegistry.View person, KingdomAnchorRegistry.AnchorView anchor,
                                    BuildingScanner.Report report, long now, boolean receiving) {
        var village = person.village();
        var server = world.getServer();
        var scenes = WORKSHOPS.computeIfAbsent(server, ignored -> new LinkedHashMap<>());
        var scene = scenes.get(village);
        var place = state.livingWorldPlaces().active(village, LivingWorldPlaces.Kind.WORKPLACE, now).orElse(null);
        if (receiving || place == null || !LivingWorldPlaces.surface(world, place.binding().point())
                || LivingWorldPlaces.obstruction(world, place.geometry()) != null) {
            cancelWorkshop(world, village);
            return false;
        }
        boolean assistant = person.role() == KingdomPersonRegistry.Role.NELA;
        var otherRole = assistant ? KingdomPersonRegistry.Role.BERA : KingdomPersonRegistry.Role.NELA;
        var other = state.people().staff(village, otherRole).map(KingdomPersonRegistry.View::body)
                .map(body -> workingBody(world, body)).orElse(null);
        if (other == null || !ready(npc) || other.blockPosition().distSqr(place.geometry().approach()) > 576) {
            cancelWorkshop(world, village);
            return false;
        }
        var bera = assistant ? other : npc;
        var nela = assistant ? npc : other;
        if (scene == null) {
            scenes.entrySet().removeIf(entry -> entry.getValue().expires < now);
            if (assistant || scenes.size() >= 8) return false;
            String occasion = workOccasion(world, state, village);
            var last = LAST_WORK.computeIfAbsent(server, ignored -> new LinkedHashSet<>());
            if (occasion == null || last.contains(village + "/" + occasion)) return false;
            scene = new Workshop(occasion, bera.getUUID(), nela.getUUID(), place, now + 440, 0);
            scenes.put(village, scene);
        }
        if (now > scene.expires || !scene.place.equals(place) || !scene.bera.equals(bera.getUUID())
                || !scene.nela.equals(nela.getUUID())) {
            cancelWorkshop(world, village);
            return false;
        }
        var target = positions(place.geometry(), scene.stage);
        if (target == null) {
            var last = LAST_WORK.get(server);
            last.add(village + "/" + scene.occasion);
            if (last.size() > 128) last.remove(last.iterator().next());
            scenes.remove(village);
            return false;
        }
        if (at(bera, target.bera) && at(nela, target.nela) && !assistant) {
            if (scene.stage == 1) bera.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
            if (place.geometry().assist() != null ? scene.stage == 1 : scene.stage == 5)
                nela.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
            scenes.put(village, scene.advance());
        }
        var destination = assistant ? target.nela : target.bera;
        if (!anchor.id().equals(place.binding().anchor())) {
            var floor = new java.util.HashSet<>(report.walkable());
            state.anchors().report(place.binding().anchor()).ifPresent(work -> floor.addAll(work.walkable()));
            ((KingdomNpcNavigation) npc.getNavigation()).certifyFloors(floor, now);
        }
        if (at(npc, destination)) return true;
        if (LivingWorldStories.move(npc, destination)) return true;
        cancelWorkshop(world, village);
        return false;
    }

    static PositionPair positions(LivingWorldPlaces.Geometry place, int stage) {
        if (place.assist() != null) return switch (stage) {
            case 0, 2 -> new PositionPair(place.approach(), place.exit());
            case 1 -> new PositionPair(place.work(), place.assist());
            default -> null;
        };
        return switch (stage) {
            case 0, 2 -> new PositionPair(place.approach(), place.waiting());
            case 1 -> new PositionPair(place.work(), place.waiting());
            case 3, 7 -> new PositionPair(place.exit(), place.waiting());
            case 4, 6 -> new PositionPair(place.exit(), place.approach());
            case 5 -> new PositionPair(place.exit(), place.work());
            default -> null;
        };
    }

    private static String workOccasion(ServerLevel world, LivingKingdomsState state, UUID village) {
        var visit = state.markets().visit(village).filter(KingdomMarketLedger.VisitView::open).orElse(null);
        var trader = visitingTrader(state, village);
        if (visit != null && trader != null && actualVisitor(world, state, trader) != null) return "visit/" + visit.id();
        var source = state.markets().homeNeedSource(village).orElse(null);
        if (source != null) {
            var supply = LivingVillageNetworkState.get(world.getServer()).marketSnapshot(source.owner(), source.index()).orElse(null);
            if (supply != null && supply.support() < 40) return "need/" + supply.cyclesCompleted() + "/" + supply.need();
        }
        return state.compacts().kingdomFor(village).stream()
                .flatMap(realm -> QuestState.get(world.getServer()).kingdomProjects().history(realm.id()).reversed().stream())
                .filter(done -> done.pair().includes(village) && done.kind() != KingdomProjects.Kind.KNOWLEDGE)
                .map(done -> "project/" + done.id()).findFirst().orElse(null);
    }

    private static boolean at(KingdomNpcEntity npc, BlockPos position) {
        return npc.distanceToSqr(position.getX() + 0.5, position.getY(), position.getZ() + 0.5) <= 0.6;
    }

    private static KingdomNpcEntity workingBody(ServerLevel world, UUID body) {
        return world.getEntity(body) instanceof KingdomNpcEntity npc && ready(npc)
                && KingdomNpcService.available(world, npc).isPresent() && world.isPositionEntityTicking(npc.blockPosition()) ? npc : null;
    }

    private static boolean ready(KingdomNpcEntity npc) {
        return npc.isAlive() && !npc.isSleeping() && npc.hurtTime == 0 && npc.getTarget() == null;
    }

    private static void cancelWorkshop(ServerLevel world, UUID village) {
        var scenes = WORKSHOPS.get(world.getServer());
        var scene = scenes == null ? null : scenes.remove(village);
        if (scene == null) return;
        if (world.getEntity(scene.bera) instanceof KingdomNpcEntity bera && ready(bera)) bera.getNavigation().stop();
        if (world.getEntity(scene.nela) instanceof KingdomNpcEntity nela && ready(nela)) nela.getNavigation().stop();
    }

    private static long phase(UUID village, long now) {
        return Math.floorMod(now / 160 + village.getLeastSignificantBits(), 4);
    }

    private static UUID visitingTrader(LivingKingdomsState state, UUID village) {
        return state.markets().visit(village).filter(KingdomMarketLedger.VisitView::open).stream()
                .flatMap(visit -> visit.traders().stream()).filter(trader -> !trader.home().equals(village))
                .map(KingdomMarketLedger.TraderView::person).findFirst().orElse(null);
    }

    private static boolean visitingReception(ServerLevel world, LivingKingdomsState state, KingdomNpcEntity npc,
                                             KingdomPersonRegistry.View person, KingdomAnchorRegistry.AnchorView market,
                                             BuildingScanner.Report report, long now) {
        var village = market.villageId();
        if (market.role() != BuildingScanner.Role.MARKET || phase(village, now) != 1
                || !person.id().equals(visitingTrader(state, village))) return false;
        var reception = state.livingWorldPlaces().active(village, LivingWorldPlaces.Kind.RECEPTION, now).orElse(null);
        var stand = state.marketDays().appearancePlace(village, person.id(), now).orElse(null);
        if (reception == null || stand == null) return false;
        var meeting = reception.geometry().approach();
        if (stand.position().distSqr(meeting) > 64 || !world.isPositionEntityTicking(meeting)) return false;
        if (npc.distanceToSqr(meeting.getX() + 0.5, meeting.getY(), meeting.getZ() + 0.5) <= 1.25) return true;
        var floor = new java.util.HashSet<>(report.walkable());
        state.anchors().report(reception.binding().anchor()).ifPresent(room -> floor.addAll(room.walkable()));
        var navigation = (KingdomNpcNavigation) npc.getNavigation();
        navigation.certifyFloors(floor, now);
        boolean moving = LivingWorldStories.move(npc, meeting);
        if (!moving) navigation.certify(report, now);
        return moving;
    }

    private static KingdomNpcEntity actualVisitor(ServerLevel world, LivingKingdomsState state, UUID id) {
        UUID body = state.people().person(id).map(KingdomPersonRegistry.View::body).orElse(null);
        if (body != null && world.getEntity(body) instanceof KingdomNpcEntity npc && KingdomNpcService.available(world, npc).isPresent()
                && world.isPositionEntityTicking(npc.blockPosition()) && !npc.isSleeping()) return npc;
        return null;
    }

    private static boolean use(ServerLevel world, KingdomNpcEntity npc, BuildingScanner.Report report, BlockPos target, long now) {
        if (!report.walkable().contains(target) || !world.isPositionEntityTicking(target)) return false;
        if (npc.distanceToSqr(target.getX() + 0.5, target.getY(), target.getZ() + 0.5) > 1.25)
            return LivingWorldStories.move(npc, target);
        if (npc.beginPatrol(now)) npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
        return true;
    }
}
