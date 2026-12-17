package de.quest.ferry;

import de.quest.ferry.FerryExpeditions.Stop;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** Persistent FIFO of site searches and the individual players awaiting their outcome. */
final class FerrySearches {
    private static final int MAX_ACTIVE = 64;

    record Key(long route, Stop stop) {}
    enum Contact {
        ODRAN, INNKEEPER, BERA, TARIN;

        String id() { return name().toLowerCase(Locale.ROOT); }
    }

    private final Runnable dirty;
    private final LinkedHashSet<Key> active = new LinkedHashSet<>();
    private final LinkedHashSet<Key> queued=new LinkedHashSet<>();
    private final Map<Key,Long> deferUntil=new LinkedHashMap<>();
    private final Map<Key,LinkedHashSet<UUID>> heldNotices=new LinkedHashMap<>();
    private final Map<Key, Map<UUID, Contact>> listeners = new LinkedHashMap<>();

    FerrySearches(Runnable dirty) { this.dirty = dirty; }

    boolean canSchedule(Key key) { return active.contains(key) || active.size() < MAX_ACTIVE; }

    boolean offer(Key key, UUID player, Contact contact) {
        if (!active.contains(key) && !queued.contains(key)) {
            if (canSchedule(key)) active.add(key);
            else queued.add(key);
            dirty.run();
        }
        return listen(key,player,contact);
    }

    boolean listen(Key key, UUID player, Contact contact) {
        if (listeners.computeIfAbsent(key, ignored -> new LinkedHashMap<>()).putIfAbsent(player, contact) != null)
            return false;
        dirty.run();
        return true;
    }

    boolean active(Key key) { return active.contains(key) || queued.contains(key); }
    boolean queued(Key key) { return queued.contains(key); }
    Key next(long now) {
        for (var key:active) if (deferUntil.getOrDefault(key,0L)<=now) return key;
        return null;
    }

    Key next() { return next(Long.MAX_VALUE); }

    void defer(Key key,long until) {
        deferUntil.put(key,until);
        this.yield(key);
        dirty.run();
    }

    boolean markHeld(Key key,UUID player) {
        if (!heldNotices.computeIfAbsent(key,ignored -> new LinkedHashSet<>()).add(player)) return false;
        dirty.run();
        return true;
    }
    boolean hasListeners(Key key) { return listeners.containsKey(key); }

    void yield(Key key) {
        if (active.size() > 1 && active.remove(key)) {
            active.add(key);
            dirty.run();
        }
    }

    void finish(Key key) {
        boolean released=active.remove(key);
        if (released || queued.remove(key)) dirty.run();
        deferUntil.remove(key);
        while (active.size()<MAX_ACTIVE && !queued.isEmpty()) {
            var next=queued.removeFirst();
            if (hasListeners(next)) active.add(next);
            dirty.run();
        }
    }

    Map<UUID, Contact> listeners(Key key) { return Map.copyOf(listeners.getOrDefault(key, Map.of())); }

    List<Key> waiting(UUID player) {
        return listeners.entrySet().stream().filter(entry -> entry.getValue().containsKey(player))
                .map(Map.Entry::getKey).toList();
    }

    Contact take(Key key, UUID player) {
        var players = listeners.get(key);
        if (players == null) return null;
        var contact = players.remove(player);
        if (players.isEmpty()) {
            listeners.remove(key);
            queued.remove(key);
        }
        var notified=heldNotices.get(key);
        if (notified!=null) {
            notified.remove(player);
            if (notified.isEmpty()) heldNotices.remove(key);
        }
        if (contact != null) dirty.run();
        return contact;
    }

    void read(ListTag rows) {
        for (var entry : rows) {
            if (!(entry instanceof CompoundTag row) || !row.contains("route")) continue;
            try {
                var key = new Key(row.getLongOr("route", 0), Stop.valueOf(row.getStringOr("stop", "")));
                if (row.getBooleanOr("active",false) || row.getBooleanOr("queued",false)) {
                    if (canSchedule(key)) {
                        active.add(key);
                        if (row.contains("deferUntil")) deferUntil.put(key,row.getLongOr("deferUntil",0));
                    } else queued.add(key);
                }
                for (var entryPlayer : row.getListOrEmpty("players")) {
                    if (!(entryPlayer instanceof CompoundTag player)) continue;
                    try {
                        var id=UUID.fromString(player.getStringOr("id", ""));
                        var contact=Contact.valueOf(player.getStringOr("contact", ""));
                        listeners.computeIfAbsent(key, ignored -> new LinkedHashMap<>()).putIfAbsent(id, contact);
                        if (player.getBooleanOr("heldNotice",false))
                            heldNotices.computeIfAbsent(key,ignored -> new LinkedHashSet<>()).add(id);
                    } catch (IllegalArgumentException invalid) { /* Skip malformed listener. */ }
                }
            } catch (IllegalArgumentException invalid) { /* Skip unknown destination. */ }
        }
    }

    ListTag write() {
        var keys = new LinkedHashSet<>(active);
        keys.addAll(queued);
        keys.addAll(listeners.keySet());
        var result = new ListTag();
        for (var key : keys) {
            var row = new CompoundTag();
            row.putLong("route", key.route());
            row.putString("stop", key.stop().name());
            row.putBoolean("active", active.contains(key));
            if (queued.contains(key)) row.putBoolean("queued",true);
            if (deferUntil.containsKey(key)) row.putLong("deferUntil",deferUntil.get(key));
            var players = new ListTag();
            listeners.getOrDefault(key, Map.of()).forEach((id, contact) -> {
                var player = new CompoundTag();
                player.putString("id", id.toString());
                player.putString("contact", contact.name());
                var notified=heldNotices.get(key);
                if (notified!=null && notified.contains(id)) player.putBoolean("heldNotice",true);
                players.add(player);
            });
            row.put("players", players);
            result.add(row);
        }
        return result;
    }
}
