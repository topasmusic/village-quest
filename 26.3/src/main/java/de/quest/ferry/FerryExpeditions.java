package de.quest.ferry;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Overworld destinations are shared. Each traveller keeps separate quest evidence. */
final class FerryExpeditions extends SavedData {
    private static final SavedDataType<FerryExpeditions> TYPE = new SavedDataType<>(FerrySites.id("ferry_expeditions"),
            FerryExpeditions::new, CompoundTag.CODEC.xmap(FerryExpeditions::read, FerryExpeditions::write), DataFixTypes.LEVEL);

    enum Stop {
        CROSSING("", null), VAULT("", CROSSING),
        FORGE("royal_forge", null), CASTLE("royal_castle", FORGE), CRYPT("royal_crypt", CASTLE),
        WATCHTOWER("last_watch", null), CARGO("lost_cargo", null), MASTERWORK("old_workshop", null);

        final String template;
        final Stop previous;
        Stop(String template, Stop previous) { this.template = template; this.previous = previous; }
        boolean legacy() { return template.isEmpty(); }
    }
    enum Phase { DORMANT, SEARCHING, RESERVED, WRITING, READY, BLOCKED }

    record Layout(BlockPos origin, BlockPos companion, Rotation rotation, int castleRevision, int cryptRevision, int structureRevision) {
        static final int CURRENT_CASTLE_REVISION = 4;
        static final int CURRENT_CRYPT_REVISION = 2;
        static final int CURRENT_STRUCTURE_REVISION = 1;
        static final int POLISHED_STRUCTURE_REVISION = 2;
        static final int COMPACT_FORGE_REVISION = 3;
        static final int EARTHWORK_STRUCTURE_REVISION = 3;
        static final int VAULT_WITHOUT_STASH_REVISION = 4;

        Layout(BlockPos origin, BlockPos companion, Rotation rotation) { this(origin,companion,rotation,0); }
        Layout(BlockPos origin, BlockPos companion, Rotation rotation, int castleRevision) {
            this(origin, companion, rotation, castleRevision, 0);
        }

        Layout(BlockPos origin, BlockPos companion, Rotation rotation, int castleRevision, int cryptRevision) {
            this(origin, companion, rotation, castleRevision, cryptRevision, 0);
        }

        Layout {
            if (structureRevision < 0 || structureRevision > VAULT_WITHOUT_STASH_REVISION)
                throw new IllegalArgumentException("Unknown structure revision");
            if (castleRevision < 0 || castleRevision > CURRENT_CASTLE_REVISION) throw new IllegalArgumentException("Unknown castle revision");
            if (cryptRevision < 0 || cryptRevision > CURRENT_CRYPT_REVISION) throw new IllegalArgumentException("Unknown crypt revision");
            origin = origin.immutable();
            companion = companion.immutable();
        }

        CompoundTag write() {
            var tag = new CompoundTag();
            tag.putLong("origin", origin.asLong());
            tag.putLong("companion", companion.asLong());
            tag.putString("rotation", rotation.getSerializedName());
            if (castleRevision != 0) tag.putInt("castleRevision",castleRevision);
            if (cryptRevision != 0) tag.putInt("cryptRevision",cryptRevision);
            if (structureRevision != 0) tag.putInt("structureRevision", structureRevision);
            return tag;
        }

        static Layout read(CompoundTag tag) {
            var origin = tag.getLong("origin");
            var companion = tag.getLong("companion");
            String name = tag.getStringOr("rotation", "");
            int castleRevision = tag.getIntOr("castleRevision",0);
            int cryptRevision = tag.getIntOr("cryptRevision",0);
            int structureRevision = tag.getIntOr("structureRevision", 0);
            if (structureRevision < 0 || structureRevision > VAULT_WITHOUT_STASH_REVISION) return null;
            if (origin.isEmpty() || companion.isEmpty() || castleRevision < 0 || castleRevision > CURRENT_CASTLE_REVISION) return null;
            if (cryptRevision < 0 || cryptRevision > CURRENT_CRYPT_REVISION) return null;
            for (var rotation : Rotation.values()) {
                if (rotation.getSerializedName().equals(name))
                    return new Layout(BlockPos.of(origin.get()), BlockPos.of(companion.get()), rotation, castleRevision, cryptRevision, structureRevision);
            }
            return null;
        }
    }

    record Stage(Phase phase,int cursor,Layout layout,Long baseline,int searchLimit,BlockPos surveyOrigin) {
        static Stage dormant() { return new Stage(Phase.DORMANT,0,null,null,FerryPlacement.MAX_CANDIDATES,null); }
        static Stage search(int cursor) { return search(cursor, FerryPlacement.MAX_CANDIDATES); }
        static Stage search(int cursor,int limit) { return search(cursor,limit,null); }
        static Stage search(int cursor,int limit,BlockPos surveyOrigin) {
            return new Stage(Phase.SEARCHING,cursor,null,null,limit,surveyOrigin);
        }
        boolean exhausted() { return phase == Phase.SEARCHING && cursor >= searchLimit; }
        boolean searchEnded() { return exhausted() && searchLimit>=FerryPlacement.SEARCH_LIMIT; }
        BlockPos destination() { return phase == Phase.READY ? layout.origin() : null; }

        CompoundTag write() {
            var tag = new CompoundTag();
            tag.putString("phase", phase.name());
            tag.putInt("cursor", cursor);
            if (searchLimit != FerryPlacement.MAX_CANDIDATES) tag.putInt("searchLimit", searchLimit);
            if (layout != null) tag.put("layout", layout.write());
            if (baseline != null) tag.putLong("baseline", baseline);
            if (surveyOrigin!=null) tag.putLong("surveyOrigin",surveyOrigin.asLong());
            return tag;
        }

        static Stage read(CompoundTag tag) {
            int cursor = tag.getIntOr("cursor", -1);
            int limit = tag.getIntOr("searchLimit", FerryPlacement.MAX_CANDIDATES);
            if (cursor < 0 || limit < FerryPlacement.MAX_CANDIDATES || limit > FerryPlacement.SEARCH_LIMIT || cursor > limit) return null;
            Phase phase;
            try {
                phase = Phase.valueOf(tag.getStringOr("phase", ""));
            } catch (IllegalArgumentException invalid) {
                return null;
            }
            var layout = Layout.read(tag.getCompoundOrEmpty("layout"));
            return (phase.ordinal() >= Phase.RESERVED.ordinal()) == (layout != null)
                    ? new Stage(phase, cursor, layout, tag.getLong("baseline").orElse(null),limit,tag.getLong("surveyOrigin").map(BlockPos::of).orElse(null)) : null;
        }
    }

    record Route(BlockPos village, Stage crossing, Stage vault, Map<Stop, Stage> journeys) {
        Route(BlockPos village, Stage crossing, Stage vault) { this(village, crossing, vault, Map.of()); }
        Route { journeys = Map.copyOf(journeys); }
        Stage at(Stop stop) {
            return switch (stop) {
                case CROSSING -> crossing;
                case VAULT -> vault;
                default -> journeys.getOrDefault(stop, Stage.dormant());
            };
        }

        Route with(Stop stop, Stage stage) {
            if (stop == Stop.CROSSING) return new Route(village, stage, vault, journeys);
            if (stop == Stop.VAULT) return new Route(village, crossing, stage, journeys);
            var next = new java.util.EnumMap<Stop, Stage>(Stop.class);
            next.putAll(journeys);
            next.put(stop, stage);
            return new Route(village, crossing, vault, next);
        }

        BlockPos centre(Stop stop) {
            if (at(stop).surveyOrigin()!=null) return at(stop).surveyOrigin();
            if (stop.previous == null) return village;
            var prior = at(stop.previous).destination();
            return prior == null ? village : prior;
        }
    }

    private final Map<Long, Route> routes = new LinkedHashMap<>();
    private final java.util.Set<Long> retiredVaultStashes=new java.util.HashSet<>();
    final FerrySearches searches = new FerrySearches(this::setDirty);
    private final Map<java.util.UUID, String> chronicle = new LinkedHashMap<>();

    void share(java.util.UUID realm,String ruling) {
        if (java.util.List.of("remembrance","vigilance","renewal").contains(ruling) && !ruling.equals(chronicle.putIfAbsent(realm,ruling)))
            setDirty();
    }

    String shared(java.util.UUID realm) { return chronicle.getOrDefault(realm,""); }

    static FerryExpeditions get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    long open(BlockPos village) {
        var point = village.immutable();
        long key = point.asLong();
        if (routes.putIfAbsent(key, new Route(point, Stage.search(0), Stage.dormant())) == null) setDirty();
        return key;
    }

    Route route(long key) { return routes.get(key); }

    boolean requestVault(long key) {
        var route = route(key);
        return route != null && route.crossing().phase() == Phase.READY && route.vault().phase() == Phase.DORMANT
                && replace(key, Stop.VAULT, route.vault(), Stage.search(0));
    }

    boolean seek(long key, Stop stop) {
        if (stop.legacy()) return false;
        var route = route(key);
        if (route == null || route.at(stop).phase() != Phase.DORMANT
                || stop.previous != null && route.at(stop.previous).destination() == null) return false;
        return replace(key, stop, route.at(stop), Stage.search(0));
    }

    boolean seekTestCrypt(long key) {
        var route = route(key);
        return route != null && route.at(Stop.CRYPT).phase() == Phase.DORMANT
                && replace(key, Stop.CRYPT, route.at(Stop.CRYPT), Stage.search(0));
    }

    boolean advanceSearch(long key, Stop stop, int cursor) {
        var route = route(key);
        if (route == null) return false;
        var stage = route.at(stop);
        return stage.phase() == Phase.SEARCHING && cursor > stage.cursor()
                && cursor <= stage.searchLimit() && replace(key, stop, stage, Stage.search(cursor,stage.searchLimit(),stage.surveyOrigin()));
    }

    boolean reserve(long key, Stop stop, int cursor, Layout layout) {
        var route = route(key);
        if (route == null || layout == null) return false;
        var stage = route.at(stop);
        return stage.phase() == Phase.SEARCHING && cursor > stage.cursor()
                && cursor <= stage.searchLimit() && replace(key, stop, stage, new Stage(Phase.RESERVED,cursor,layout,null,stage.searchLimit(),stage.surveyOrigin()));
    }

    boolean reject(long key, Stop stop, Layout layout) {
        var route = route(key);
        if (route == null || layout == null) return false;
        var stage = route.at(stop);
        return stage.phase() == Phase.RESERVED && layout.equals(stage.layout())
                && replace(key, stop, stage, Stage.search(stage.cursor(),stage.searchLimit(),stage.surveyOrigin()));
    }

    boolean beginPlacement(long key, Stop stop, Layout layout, long baseline) {
        return advancePlacement(key, stop, layout, Phase.RESERVED, Phase.WRITING, baseline);
    }

    boolean complete(long key, Stop stop, Layout layout) {
        return advancePlacement(key, stop, layout, Phase.WRITING, Phase.READY, null);
    }

    boolean block(long key, Stop stop, Layout layout) {
        return advancePlacement(key, stop, layout, Phase.WRITING, Phase.BLOCKED, null);
    }

    boolean abandonUnwritten(long key, Stop stop, Layout layout) {
        var route = route(key);
        if (route == null || layout == null) return false;
        var stage = route.at(stop);
        return stage.phase() == Phase.WRITING && layout.equals(stage.layout())
                && replace(key, stop, stage, Stage.search(stage.cursor(),stage.searchLimit(),stage.surveyOrigin()));
    }

    /** Leaves the other stop and all personal findings in place. Searches only beyond the lost reservation. */
    boolean replaceLostSite(long key, Stop stop, Layout layout) {
        var route = route(key);
        if (route == null || layout == null) return false;
        var stage = route.at(stop);
        if (stage.phase()!=Phase.READY || !layout.equals(stage.layout())) return false;
        int limit=Math.min(FerryPlacement.SEARCH_LIMIT,Math.max(stage.searchLimit(),stage.cursor()+FerryPlacement.MAX_CANDIDATES));
        if (!replace(key,stop,stage,Stage.search(stage.cursor(),limit,stage.surveyOrigin()))) return false;
        if (stop==Stop.VAULT && layout.structureRevision()>=Layout.EARTHWORK_STRUCTURE_REVISION) retiredVaultStashes.add(key);
        return true;
    }

    boolean retiredVaultStash(long route) { return retiredVaultStashes.contains(route); }

    boolean widenSearch(long key,Stop stop) {
        var route=route(key);
        if (route==null) return false;
        var stage=route.at(stop);
        return stage.exhausted() && stage.searchLimit()<FerryPlacement.SEARCH_LIMIT
                && replace(key,stop,stage,Stage.search(stage.cursor(),
                        Math.min(FerryPlacement.SEARCH_LIMIT,stage.searchLimit()+FerryPlacement.MAX_CANDIDATES),stage.surveyOrigin()));
    }

    boolean relocateSearch(long key,Stop stop,BlockPos village) {
        var route=route(key);
        if (route==null) return false;
        var stage=route.at(stop);
        if (!stage.searchEnded()
                || stage.surveyOrigin()!=null || route.village().closerThan(village,768)
                || route.centre(stop).closerThan(village,768)) return false;
        return replace(key,stop,stage,Stage.search(0,FerryPlacement.MAX_CANDIDATES,village.immutable()));
    }

    private boolean advancePlacement(long key, Stop stop, Layout layout, Phase expected, Phase next, Long baseline) {
        var route = route(key);
        if (route == null || layout == null) return false;
        var stage = route.at(stop);
        return stage.phase() == expected && layout.equals(stage.layout())
                && replace(key, stop, stage, new Stage(next,stage.cursor(),layout,baseline,stage.searchLimit(),stage.surveyOrigin()));
    }

    private boolean replace(long key, Stop stop, Stage expected, Stage next) {
        var route = route(key);
        if (route == null || !route.at(stop).equals(expected)) return false;
        routes.put(key, route.with(stop, next));
        setDirty();
        return true;
    }

    static FerryExpeditions read(CompoundTag root) {
        var result = new FerryExpeditions();
        result.searches.read(root.getListOrEmpty("scheduledSearches"));
        root.getLongArray("retiredVaultStashes").ifPresent(keys -> {
            for (long key:keys) result.retiredVaultStashes.add(key);
        });
        root.forEach((key, value) -> {
            if (!(value instanceof CompoundTag row)) return;
            if (key.equals("sharedChronicle")) {
                row.forEach((realm,entry) -> {
                    try { result.share(java.util.UUID.fromString(realm),row.getStringOr(realm,"")); }
                    catch (IllegalArgumentException ignored) { }
                });
                return;
            }
            long packed;
            try {
                packed = Long.parseLong(key);
            } catch (NumberFormatException invalid) {
                return;
            }
            var crossing = Stage.read(row.getCompoundOrEmpty("crossing"));
            var vault = Stage.read(row.getCompoundOrEmpty("vault"));
            if (crossing == null || vault == null || crossing.phase() == Phase.DORMANT) return;
            var journeys = new java.util.EnumMap<Stop, Stage>(Stop.class);
            var extra = row.getCompoundOrEmpty("journeys");
            for (var stop : Stop.values()) {
                if (stop.legacy() || !extra.contains(stop.name())) continue;
                var stage = Stage.read(extra.getCompoundOrEmpty(stop.name()));
                if (stage != null && stage.phase() != Phase.DORMANT) journeys.put(stop, stage);
            }
            result.routes.put(packed, new Route(BlockPos.of(packed), crossing, vault, journeys));
        });
        // A .91 search could finish while an offline player was still waiting for its result.
        result.routes.forEach((routeKey,route) -> {
            for (var stop:Stop.values()) {
                var stage=route.at(stop);
                if (!stage.exhausted() || stage.searchLimit()!=FerryPlacement.RECOVERY_LIMIT) continue;
                var key=new FerrySearches.Key(routeKey,stop);
                if (result.searches.active(key)) continue;
                var listener=result.searches.listeners(key).entrySet().stream().findFirst();
                if (listener.isPresent()) {
                    var waiting=listener.get();
                    result.searches.offer(key,waiting.getKey(),waiting.getValue());
                }
            }
        });
        return result;
    }

    CompoundTag write() {
        var root = new CompoundTag();
        if (!retiredVaultStashes.isEmpty())
            root.putLongArray("retiredVaultStashes",retiredVaultStashes.stream().mapToLong(Long::longValue).sorted().toArray());
        var scheduled = searches.write();
        if (!scheduled.isEmpty()) root.put("scheduledSearches", scheduled);
        if (!chronicle.isEmpty()) {
            var history = new CompoundTag();
            chronicle.forEach((realm,ruling) -> history.putString(realm.toString(),ruling));
            root.put("sharedChronicle",history);
        }
        routes.forEach((key, route) -> {
            var row = new CompoundTag();
            row.put("crossing", route.crossing().write());
            row.put("vault", route.vault().write());
            if (!route.journeys().isEmpty()) {
                var journeys = new CompoundTag();
                route.journeys().forEach((stop, stage) -> journeys.put(stop.name(), stage.write()));
                row.put("journeys", journeys);
            }
            root.put(Long.toString(key), row);
        });
        return root;
    }
}
