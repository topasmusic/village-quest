package de.quest.kingdom;

import java.util.LinkedHashMap;
import java.util.UUID;

/** A desk can forget old responses without making their mutations replayable. */
final class CompactRequestHistory<T> {
    private static final int RESPONSE_LIMIT = 128;
    private final LinkedHashMap<UUID, T> results = new LinkedHashMap<>();
    private long newest;

    T cached(UUID request) {
        return results.get(request);
    }

    boolean accepts(UUID request) {
        return request.getLeastSignificantBits() > newest;
    }

    void remember(UUID request, T result) {
        if (!accepts(request)) throw new IllegalArgumentException("Invalid council request sequence");
        newest = request.getLeastSignificantBits();
        results.put(request, result);
        if (results.size() > RESPONSE_LIMIT) results.pollFirstEntry();
    }
}
