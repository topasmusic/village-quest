package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.village.LivingVillageNetworkState;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/** A bounded baseline of what the player last heard at a village. Events stay in their original saves. */
final class VillageReturnMemory {
    private static final String KEY = "kingdoms.village_return.v1";
    private static final int LIMIT = 16;
    private static final long MIN_ABSENCE = 2400;
    record Visit(UUID village, long tick, UUID project, int cycle, int condition) {}
    record Update(Visit visit, Component line) {
        void remember(PlayerQuestData data) {
            var visits = new ArrayList<>(read(data));
            visits.removeIf(old -> old.village.equals(visit.village));
            visits.addFirst(visit);
            data.setTradeRouteString(KEY, String.join(";", visits.stream().limit(LIMIT).map(v ->
                    v.village + "/" + v.tick + "/" + (v.project == null ? "" : v.project) + "/" + v.cycle + "/" + v.condition).toList()));
        }
    }

    private VillageReturnMemory() {}

    static List<Visit> read(PlayerQuestData data) {
        String raw = data.getTradeRouteString(KEY);
        if (raw.length() > 2048) return List.of();
        var visits = new ArrayList<Visit>();
        for (String entry : raw.split(";")) {
            var row = entry.split("/", -1);
            if (row.length != 5) continue;
            try {
                var visit = new Visit(UUID.fromString(row[0]), Long.parseLong(row[1]),
                        row[2].isEmpty() ? null : UUID.fromString(row[2]), Integer.parseInt(row[3]), Integer.parseInt(row[4]));
                if (visit.tick < 0 || visit.cycle < -1 || visit.condition < -1 || visit.condition > 4
                        || visits.stream().anyMatch(v -> v.village.equals(visit.village))) continue;
                visits.add(visit);
                if (visits.size() == LIMIT) break;
            } catch (IllegalArgumentException ignored) { /* Unknown rows are not evidence. */ }
        }
        return visits;
    }

    static Update atStaff(ServerLevel world, LivingKingdomsState state, QuestState quests, PlayerQuestData data,
                          UUID actor, KingdomPersonRegistry.View person) {
        if (state.readOnly() || person.role() != KingdomPersonRegistry.Role.INNKEEPER
                && person.role() != KingdomPersonRegistry.Role.STOREKEEPER) return null;
        var village = person.village();
        long now = world.getGameTime();
        var supply = KingdomMarketDemandService.snapshot(state, quests, LivingVillageNetworkState.get(world.getServer()), actor, village);
        var realm = state.compacts().kingdomFor(village).orElse(null);
        var project = realm != null && realm.crowned() && KingdomDiplomacyService.canRead(state, data, actor, village)
                ? quests.kingdomProjects().latestCurrentCompletion(state, realm, village) : null;
        var visit = new Visit(village, now, project == null ? null : project.id(),
                supply == null ? -1 : supply.cyclesCompleted(), supply == null ? -1 : supply.condition().id());
        var last = read(data).stream().filter(v -> v.village.equals(village)).findFirst().orElse(null);
        if (last != null && now >= last.tick && now - last.tick < MIN_ABSENCE) return null;
        var line = contrast(last, visit);
        if (line != null && project != null && last.project != null && !project.id().equals(last.project)
                && line.equals(Component.translatable("message.village-quest.village_return.project"))) {
            line = Component.translatable("message.village-quest.village_return.project_named",
                    KingdomProjectReactions.projectLabel(state, project.kind(), project.pair()));
        }
        return new Update(visit, line);
    }

    static Component contrast(Visit last, Visit current) {
        if (last == null || !last.village.equals(current.village) || current.tick < last.tick
                || current.tick - last.tick < MIN_ABSENCE) return null;
        if (current.project != null && !current.project.equals(last.project))
            return Component.translatable("message.village-quest.village_return.project");
        if (last.cycle >= 0 && current.cycle > last.cycle)
            return Component.translatable("message.village-quest.village_return.cycle");
        if (last.cycle >= 0 && current.cycle == last.cycle && last.condition >= 0 && current.condition >= 0
                && last.condition != current.condition)
            return Component.translatable(current.condition > last.condition
                    ? "message.village-quest.village_return.better" : "message.village-quest.village_return.worse");
        return null;
    }
}
