package de.quest.ferry;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** A notebook answer is valid for one view of a particular player's current puzzle. */
final class ExpeditionAnswerSessions {
    static final ExpeditionAnswerSessions FERRY = new ExpeditionAnswerSessions();
    static final ExpeditionAnswerSessions PHASE_B = new ExpeditionAnswerSessions();
    private static final int LIFETIME = 20 * 600;
    private record Ticket(UUID token, Long route, int stage, long expires) {}
    private final Map<ServerLevel, Map<UUID, Ticket>> worlds = new WeakHashMap<>();

    UUID issue(ServerPlayer actor, Long route, int stage) {
        long time = actor.level().getGameTime();
        var sessions = worlds.computeIfAbsent(actor.level(), level -> new HashMap<>());
        sessions.values().removeIf(ticket -> ticket.expires() < time);
        var ticket = new Ticket(UUID.randomUUID(), route, stage, time+LIFETIME);
        sessions.put(actor.getUUID(), ticket);
        return ticket.token();
    }

    boolean consume(ServerPlayer actor, UUID token, Long route, int stage) {
        var sessions = worlds.get(actor.level());
        if (sessions == null) return false;
        var ticket = sessions.get(actor.getUUID());
        if (ticket == null || !ticket.token().equals(token)) return false;
        sessions.remove(actor.getUUID());
        return ticket.expires() >= actor.level().getGameTime() && ticket.stage() == stage
                && java.util.Objects.equals(ticket.route(), route);
    }

    void disconnect(ServerLevel world, UUID actor) {
        var sessions = worlds.get(world);
        if (sessions != null) sessions.remove(actor);
    }
}
