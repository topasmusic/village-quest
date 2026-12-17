package de.quest.kingdom;

import de.quest.caravan.KingdomRouteConnections;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import de.quest.village.LivingVillageNetworkState;
import de.quest.village.VillageLifeState;
import de.quest.village.VillageNeed;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** A storekeeper needs either a verified delivery or a firsthand answer from the other village. */
public final class RegionalRoadStory {
    private static final String KEY = "kingdoms.regional_road.v1";
    private static final String TEXT = "message.village-quest.regional_road.";
    enum Stage { OPEN, REPORT, FREIGHT, DONE_REPORT, DONE_FREIGHT, HEARD_REPORT, HEARD_FREIGHT }
    record Case(UUID route, UUID origin, UUID target, VillageNeed need, int cycle, Stage stage) {
        Case stage(Stage value) { return new Case(route, origin, target, need, cycle, value); }
        boolean done() { return stage != Stage.OPEN && stage != Stage.REPORT && stage != Stage.FREIGHT; }
    }
    record Talk(Component line, Case next) {}

    private RegionalRoadStory() {}

    static boolean canAbandon(PlayerQuestData data) {
        var story = read(data);
        return story != null && (story.stage() == Stage.OPEN || story.stage() == Stage.REPORT);
    }

    static void abandon(PlayerQuestData data) { data.setTradeRouteString(KEY,""); }

    static Case read(PlayerQuestData data) {
        String raw = data.getTradeRouteString(KEY);
        if (raw.length() > 256) return null;
        String[] fields = raw.split("/");
        if (fields.length != 6) return null;
        try {
            var origin = UUID.fromString(fields[1]);
            var target = UUID.fromString(fields[2]);
            int cycle = Integer.parseInt(fields[4]);
            return origin.equals(target) || cycle < 0 ? null : new Case(UUID.fromString(fields[0]), origin, target,
                    VillageNeed.valueOf(fields[3]), cycle, Stage.valueOf(fields[5]));
        } catch (IllegalArgumentException invalid) { return null; }
    }

    static void save(PlayerQuestData data, Case story) {
        data.setTradeRouteString(KEY, story.route + "/" + story.origin + "/" + story.target + "/" + story.need
                + "/" + story.cycle + "/" + story.stage);
    }

    static Talk talk(ServerLevel world, ServerPlayer player, LivingKingdomsState state, QuestState quests,
                     PlayerQuestData data, KingdomPersonRegistry.View person) {
        var village = person.village();
        var actor = player.getUUID();
        var story = read(data);
        if (state.readOnly()) return null;
        if (story == null)
            return data.getTradeRouteString(KEY).isEmpty() ? offer(world, state, quests, data, actor, person) : null;
        if (story.stage == Stage.OPEN && !targetAvailable(world, state, story.target)
                && person.role() == KingdomPersonRegistry.Role.STOREKEEPER) {
            var replacement = offer(world, state, quests, data, actor, person);
            if (replacement != null) return replacement;
        }
        if (village.equals(story.origin) && person.role() == KingdomPersonRegistry.Role.STOREKEEPER) {
            return switch (story.stage) {
                case OPEN -> new Talk(targetAvailable(world, state, story.target)
                        ? openDirections(world, state, data, actor, story) : t("paused_target"), null);
                case REPORT -> new Talk(t("report_done", name(state, story.target)), story.stage(Stage.DONE_REPORT));
                case FREIGHT -> new Talk(t("freight_done", name(state, story.target), story.need.label()), story.stage(Stage.DONE_FREIGHT));
                default -> null;
            };
        }
        if (village.equals(story.target) && person.role() == KingdomPersonRegistry.Role.LEADER) {
            if (story.stage == Stage.OPEN) {
                var supply = KingdomMarketDemandService.snapshot(state, quests, LivingVillageNetworkState.get(world.getServer()), actor, village);
                var report = supply == null ? t("report_unknown", name(state, story.origin))
                        : t("report", supply.condition().label(), supply.need().label(), name(state, story.origin));
                return new Talk(report, story.stage(Stage.REPORT));
            }
            if (story.stage == Stage.DONE_FREIGHT)
                return new Talk(t("target_freight", name(state, story.origin)), story.stage(Stage.HEARD_FREIGHT));
            if (story.stage == Stage.DONE_REPORT)
                return new Talk(t("target_report", name(state, story.origin)), story.stage(Stage.HEARD_REPORT));
        }
        return null;
    }

    private static Talk offer(ServerLevel world, LivingKingdomsState state, QuestState quests,
                              PlayerQuestData data, UUID actor, KingdomPersonRegistry.View person) {
        if (person.role() != KingdomPersonRegistry.Role.STOREKEEPER) return null;
        var village = person.village();
        var server = world.getServer();
        for (var route : KingdomRouteConnections.read(state, VillageLifeState.get(server), actor, data)) {
            if (!route.active() || !route.home().equals(village) || !targetAvailable(world, state, route.destination())) continue;
            var supply = KingdomMarketDemandService.snapshot(state, quests, LivingVillageNetworkState.get(server), actor, route.destination());
            if (supply == null || supply.support() >= 40) continue;
            var started = new Case(route.id(), village, route.destination(), supply.need(), supply.cyclesCompleted(), Stage.OPEN);
            return new Talk(t("offer", name(state, route.destination()), supply.need().label()), started);
        }
        return null;
    }

    private static boolean staffExists(LivingKingdomsState state, UUID village) {
        return state.anchors().official(village, BuildingScanner.Role.COUNCIL).isPresent()
                && !state.anchors().knownDetached(village, BuildingScanner.Role.COUNCIL);
    }

    private static boolean targetAvailable(ServerLevel world, LivingKingdomsState state, UUID village) {
        var target = state.village(village).orElse(null);
        return target != null && staffExists(state, village)
                && VillageLifeState.get(world.getServer()).status(target.legacyKey()) == VillageLifeState.Status.ACTIVE;
    }

    private static Component openDirections(ServerLevel world, LivingKingdomsState state, PlayerQuestData data,
                                            UUID actor, Case story) {
        int index = KingdomRouteConnections.indexOf(data, story.route);
        var route = KingdomRouteConnections.route(state, VillageLifeState.get(world.getServer()), actor, data, index).orElse(null);
        return route != null && observes(story, route, story.need, story.cycle)
                ? t("directions", name(state, story.target), story.need.label()) : t("directions_report", name(state, story.target));
    }

    static boolean observes(Case story, KingdomRouteConnections.Connection route, VillageNeed need, int cycle) {
        return story != null && (story.stage == Stage.OPEN || story.stage == Stage.REPORT)
                && route.active() && story.route.equals(route.id()) && story.origin.equals(route.home())
                && story.target.equals(route.destination()) && story.need == need && story.cycle == cycle;
    }

    public record Freight(KingdomRouteConnections.Connection route, LivingVillageNetworkState.VillageSnapshot before) {}

    public static Freight beforeFreight(ServerLevel world, UUID actor, int index, net.minecraft.world.item.Item item) {
        var server = world.getServer();
        if (!server.isSameThread() || world != server.overworld() || item == null) return null;
        var quests = QuestState.get(server);
        var data = quests.getPlayersView().get(actor);
        var story = data == null ? null : read(data);
        if (story == null || story.done() || !story.need.matches(item)) return null;
        var state = LivingKingdomsState.get(server);
        var route = KingdomRouteConnections.route(state, VillageLifeState.get(server), actor, data, index).orElse(null);
        if (route == null || !observes(story, route, story.need, story.cycle)) return null;
        var before = KingdomMarketDemandService.snapshot(state, quests, LivingVillageNetworkState.get(server), actor, story.target);
        return before != null && before.support() < 40 && observes(story, route, before.need(), before.cyclesCompleted())
                ? new Freight(route, before) : null;
    }

    static boolean delivered(PlayerQuestData data, KingdomRouteConnections.Connection route,
                             LivingVillageNetworkState.VillageSnapshot after, Freight freight) {
        if (freight == null || !freight.route.equals(route) || after == null) return false;
        var before = freight.before;
        var story = read(data);
        if (!observes(story, route, before.need(), before.cyclesCompleted())
                || after.index() != before.index() || after.x() != before.x() || after.z() != before.z()
                || after.type() != before.type() || after.revision() <= before.revision()
                || !(after.cyclesCompleted() == before.cyclesCompleted() + 1 || after.cyclesCompleted() == before.cyclesCompleted()
                    && after.need() == before.need() && after.support() > before.support())) return false;
        save(data, story.stage(Stage.FREIGHT));
        return true;
    }

    public static List<JournalActiveQuest> journal(ServerLevel world, ServerPlayer player) {
        var data = QuestState.get(world.getServer()).getPlayerData(player.getUUID());
        var story = read(data);
        if (story == null || story.done()) return List.of();
        var state = LivingKingdomsState.get(world.getServer());
        var origin = state.village(story.origin).orElse(null);
        if (state.readOnly() || origin == null || state.anchors().official(story.origin, BuildingScanner.Role.STOREHOUSE).isEmpty()
                || state.anchors().knownDetached(story.origin, BuildingScanner.Role.STOREHOUSE))
            return journalEntry(t("paused_origin"), null, null);
        if (story.stage == Stage.OPEN && !targetAvailable(world, state, story.target))
            return journalEntry(t("paused_target"), null, null);
        var objective = story.stage == Stage.OPEN ? t("short", name(state, story.target)) : t("return", origin.name());
        var details = story.stage == Stage.OPEN ? openDirections(world, state, data, player.getUUID(), story) : objective;
        var anchor = state.anchors().official(story.stage == Stage.OPEN ? story.target : story.origin,
                story.stage == Stage.OPEN ? BuildingScanner.Role.COUNCIL : BuildingScanner.Role.STOREHOUSE).orElseThrow();
        return journalEntry(objective, details, anchor.position());
    }

    private static List<JournalActiveQuest> journalEntry(Component objective, Component details, BlockPos pos) {
        return List.of(new JournalActiveQuest(new TrackerEntry("special:regional_road", "special", t("title"), objective),
                pos == null ? List.of(objective) : List.of(details, t("location", pos.getX(), pos.getY(), pos.getZ())), -1));
    }

    static Component t(String key, Object... args) { return Component.translatable(TEXT + key, args); }
    private static Component name(LivingKingdomsState state, UUID village) {
        return state.village(village).<Component>map(v -> Component.literal(v.name())).orElseGet(() -> t("missing_village"));
    }
}
