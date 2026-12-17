package de.quest.kingdom;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;

/** One local story per canonical village. Outcomes carry evidence, not a reward or market mutation. */
final class VillageMarketStory {
    private static final int MAX_EPISODES = 16_384;
    enum Outcome { OPEN, MARKET, SUPPLY }
    record Episode(Outcome outcome, UUID proof, UUID route, String cargo) {}

    private final LivingKingdomsState world;
    private final Map<UUID, Episode> episodes = new HashMap<>();
    private Tag opaque;

    VillageMarketStory(LivingKingdomsState world) { this.world = world; }

    Episode get(UUID village) { return episodes.get(village); }
    boolean canStart(UUID village) {
        return !world.readOnly() && opaque == null && episodes.size() < MAX_EPISODES
                && world.village(village).isPresent() && get(village) == null;
    }
    boolean open(UUID village) { return get(village) != null && get(village).outcome() == Outcome.OPEN; }
    boolean start(UUID village) {
        if (!canStart(village)) return false;
        episodes.put(village, new Episode(Outcome.OPEN, null, null, null));
        world.setDirty();
        return true;
    }
    boolean completeMarket(UUID village, long now) {
        if (world.readOnly() || opaque != null || !open(village)) return false;
        var market = world.anchors().official(village, BuildingScanner.Role.MARKET).orElse(null);
        if (market == null || !world.anchors().maySpawn(market.id(), now)
                || world.marketPlaces().usable(market.id(), now).isEmpty()) return false;
        episodes.put(village, new Episode(Outcome.MARKET, market.id(), null, null));
        world.setDirty();
        return true;
    }

    void load(Tag raw) {
        if (raw == null) return;
        try {
            if (!(raw instanceof CompoundTag root) || !(root.get("schema") instanceof IntTag)
                    || root.getIntOr("schema", 0) != 1 || !(root.get("episodes") instanceof ListTag rows)
                    || rows.size() > MAX_EPISODES) throw new IllegalArgumentException();
            for (Tag value : rows) {
                if (!(value instanceof CompoundTag row)) throw new IllegalArgumentException();
                UUID village = readId(row, "village");
                if (world.village(village).isEmpty()) throw new IllegalArgumentException();
                Outcome outcome = Outcome.valueOf(row.getStringOr("outcome", ""));
                UUID proof = outcome == Outcome.OPEN ? null : readId(row, "proof");
                UUID route = outcome == Outcome.SUPPLY ? readId(row, "route") : null;
                String cargo = outcome == Outcome.SUPPLY ? row.getStringOr("cargo", "") : null;
                if (outcome == Outcome.SUPPLY && (cargo.isEmpty() || cargo.length() > 128 || Identifier.tryParse(cargo) == null)
                        || episodes.putIfAbsent(village, new Episode(outcome, proof, route, cargo)) != null)
                    throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException malformed) {
            opaque = raw.copy();
            episodes.clear();
        }
    }

    Tag toNbt() {
        if (opaque != null) return opaque.copy();
        var root = new CompoundTag();
        root.putInt("schema", 1);
        var rows = new ListTag();
        episodes.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            var row = new CompoundTag();
            var episode = entry.getValue();
            row.putString("village", entry.getKey().toString());
            row.putString("outcome", episode.outcome().name());
            if (episode.proof() != null) row.putString("proof", episode.proof().toString());
            if (episode.route() != null) row.putString("route", episode.route().toString());
            if (episode.cargo() != null) row.putString("cargo", episode.cargo());
            rows.add(row);
        });
        root.put("episodes", rows);
        return root;
    }

    private static UUID readId(CompoundTag row, String key) {
        var id = UUID.fromString(row.getStringOr(key, ""));
        if (!valid(id)) throw new IllegalArgumentException();
        return id;
    }

    private static boolean valid(UUID id) { return id != null && !BuildingSessionPolicy.NONE.equals(id); }
}
