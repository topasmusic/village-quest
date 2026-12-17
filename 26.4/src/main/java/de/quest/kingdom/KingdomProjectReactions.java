package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import de.quest.village.LivingVillageNetworkState;
import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;

/** Reuses the realm history and the existing private NPC conversation path. */
final class KingdomProjectReactions {
    private static final String TEXT = "message.village-quest.compacts.reaction.";
    private static final long COOLDOWN_TICKS = 6_000;

    record Reaction(String seenKey, String event, String cooldownKey, long tick, Component line) {
        void remember(PlayerQuestData data) {
            data.setTradeRouteString(seenKey, event);
            data.setTradeRouteString(cooldownKey, Long.toString(tick));
        }
    }

    private KingdomProjectReactions() {}

    static Reaction completed(LivingKingdomsState state, KingdomProjects projects, PlayerQuestData data, UUID actor,
                              UUID village, KingdomPersonRegistry.Role role, long now) {
        if (state.compacts().readOnly() || projects.readOnly()
                || !KingdomDiplomacyService.canRead(state, data, actor, village)) return null;
        var realm = state.compacts().kingdomFor(village).orElse(null);
        if (realm == null || !realm.crowned()) return null;
        var event = projects.latestCurrentCompletion(state, realm, village);
        if (event == null) return null;
        String base = "compacts.reaction." + realm.id() + "." + village + "." + role.name().toLowerCase(Locale.ROOT) + ".";
        String id = event.id().toString();
        if (!ready(data.getTradeRouteString(base + "tick"), now) || id.equals(data.getTradeRouteString(base + "done"))) return null;
        return new Reaction(base + "done", id, base + "tick", now, Component.translatable(
                completionKey(role),
                projectLabel(state, event.kind(), event.pair())));
    }

    static String completionKey(KingdomPersonRegistry.Role role) {
        return "message.village-quest.pulse.project." + switch (role) {
            case LEADER -> "leader";
            case INNKEEPER -> "innkeeper";
            case STOREKEEPER -> "storekeeper";
            case TARIN -> "tarin";
            case BERA -> "bera";
            case NELA -> "nela";
            case MARKET_TRADER -> "merchant";
        };
    }

    static Reaction select(LivingKingdomsState state, KingdomProjects projects, PlayerQuestData data, UUID actor,
                            UUID village, KingdomPersonRegistry.Role role, Supplier<LivingVillageNetworkState> network, long now) {
        if (role == KingdomPersonRegistry.Role.INNKEEPER || state.compacts().readOnly()
                || !KingdomDiplomacyService.canRead(state, data, actor, village)) return null;
        var realm = state.compacts().kingdomFor(village).orElse(null);
        if (realm == null) return null;
        String base = "compacts.reaction." + realm.id() + ".";
        String local = base + village + "." + role.name().toLowerCase(Locale.ROOT) + ".";
        String cooldown = local + "tick";
        if (!ready(data.getTradeRouteString(cooldown), now)) return null;
        var candidates = new ArrayList<Reaction>(5);
        if (realm.crowned() && !projects.readOnly()) {
            var event = projects.latestCurrentCompletion(state, realm, village);
            if (event != null) {
                var line = text("done", projectLabel(state, event.kind(), event.pair())).copy();
                if (event.kind() == KingdomProjects.Kind.ROAD && role == KingdomPersonRegistry.Role.MARKET_TRADER)
                    line.append(" ").append(text("road_trader"));
                if (event.kind() == KingdomProjects.Kind.ROAD && role == KingdomPersonRegistry.Role.LEADER)
                    line.append(" ").append(text("road_leader"));
                add(candidates, local, "done", event.id().toString(), cooldown, now, line);
            }
            var project = projects.active(realm.id());
            if (project != null && project.pair().includes(village)
                    && projects.phase(state, realm, project) == KingdomProjects.Phase.ACTIVE
                    && (project.kind() != KingdomProjects.Kind.SUPPLY
                        || KingdomProjectSupply.stillNeeded(state, network.get(), project.supply())))
                add(candidates, local, "started", project.id().toString(), cooldown, now,
                        text("started", projectLabel(state, project.kind(), project.pair())));
        }
        var events = state.compacts().councilHistory(realm.id());
        if (!events.isEmpty()) {
            var latest = events.getLast();
            boolean current = switch (latest.change()) {
                case JOINED -> realm.members().contains(latest.village());
                case MOVED_SEAT -> realm.seat().equals(latest.village()) && realm.members().contains(latest.village());
                case LEFT -> !realm.members().contains(latest.village());
            };
            if (current) add(candidates, local, "council", latest.revision() + "/" + latest.change() + "/" + latest.village(), cooldown, now,
                    text("council." + latest.change().name().toLowerCase(Locale.ROOT), CrownCompactsDesk.villageName(state, latest.village())));
        }
        if (realm.outcome() != null) {
            var milestone = realm.crowned() ? CrownCompacts.Milestone.CORONATION : CrownCompacts.Milestone.CRISIS;
            var resolution = text("crisis." + realm.outcome().name().toLowerCase(Locale.ROOT));
            realm.event(milestone).ifPresent(event -> add(candidates, base, "story", event.toString(), cooldown, now,
                    realm.crowned() ? text("crowned", realm.name(), resolution) : resolution));
        }
        if (realm.crowned() && !projects.readOnly() && projects.agendaRevision(realm.id()) > 0)
            add(candidates, local, "agenda", Long.toString(projects.agendaRevision(realm.id())), cooldown, now,
                    text("agenda", CrownCompactsDesk.agendaLabel(projects.agenda(realm.id()))));
        return candidates.stream().filter(candidate -> !candidate.event().equals(data.getTradeRouteString(candidate.seenKey())))
                .findFirst().orElse(null);
    }

    private static boolean ready(String heard, long now) {
        if (heard.isEmpty()) return true;
        try {
            long tick = Long.parseLong(heard);
            return tick < 0 || now < tick || now - tick >= COOLDOWN_TICKS;
        } catch (NumberFormatException invalid) {
            return true;
        }
    }

    static Component projectLabel(LivingKingdomsState state, KingdomProjects.Kind kind, KingdomProjects.Pair pair) {
        return Component.translatable("screen.village-quest.compacts.project." + kind.name().toLowerCase(Locale.ROOT) + "_pair",
                CrownCompactsDesk.villageName(state, pair.first()), CrownCompactsDesk.villageName(state, pair.second()));
    }

    private static void add(ArrayList<Reaction> candidates, String base, String type, String event, String cooldown, long now, Component line) {
        candidates.add(new Reaction(base + type, event, cooldown, now, line));
    }

    private static Component text(String key, Object... args) { return Component.translatable(TEXT + key, args); }
}
