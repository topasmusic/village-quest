package de.quest.ferry;

import de.quest.data.PlayerQuestData;
import de.quest.data.PersonalResetReceipts;
import java.util.List;

/** Player-side save data. Only the server may turn a checked observation or answer into a finding. */
final class FerryAdventureProgress {
    static final String LESSON = "ferry.adventure.lesson";
    static final String EXPEDITION = "ferry.adventure.expedition";
    private static final String CLAIM = "ferry.adventure.treasure";
    private static final String CHECKPOINT = EXPEDITION + ".checkpoint";
    private static final String RULING = "ferry.adventure.ruling";
    private static final int LESSON_OBSERVED = 2;
    static final int RECHECK = 1 << 18;

    enum Finding {
        FLOOD_MARK, EVACUATION, FERRY_ROUTE,
        WAVE, KEY, EYE, LANGUAGE,
        FIRST_TURN, SECOND_TURN, THIRD_TURN,
        MAP_WATER, MAP_GATE, MAP_STAIRS, MAP_ASSEMBLED,
        COUNTERMAP, WRONG_FIRST, WRONG_SECOND, WRONG_THIRD
    }

    private final PlayerQuestData data;

    FerryAdventureProgress(PlayerQuestData data) { this.data = data; }

    int lesson() { return data.getTradeRouteInt(LESSON); }
    boolean awaitsLessonAnswer() { return lesson() == LESSON_OBSERVED; }
    boolean completedLesson() { return lesson() == LESSON_OBSERVED + 1; }

    void resetLesson() { data.setTradeRouteInt(LESSON, 0); }

    boolean study(int from, int to) {
        if (!data.storyLanesWritable() || lesson() != from || to != from + 1) return false;
        data.setTradeRouteInt(LESSON, to);
        return true;
    }

    Long route() {
        String value = data.getTradeRouteString(EXPEDITION);
        if (value.isEmpty()) return null;
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    boolean expeditionAbandoned() { return data.hasTradeRouteFlag(EXPEDITION + ".abandoned"); }

    Long checkpointRoute() {
        try { return Long.valueOf(data.getTradeRouteString(CHECKPOINT)); }
        catch (NumberFormatException invalid) { return null; }
    }

    boolean canAbandonExpedition() {
        return route() != null && !claimed() && ruling().isEmpty() && data.storyLanesWritable();
    }

    boolean abandonExpedition() {
        if (!canAbandonExpedition()) return false;
        long route = route();
        List<Finding> current;
        if (!has(Finding.FERRY_ROUTE)) {
            current = List.of(Finding.FLOOD_MARK, Finding.EVACUATION);
        } else if (!has(Finding.LANGUAGE)) {
            current = List.of(Finding.WAVE, Finding.KEY, Finding.EYE);
        } else if (!has(Finding.THIRD_TURN)) {
            current = List.of(Finding.FIRST_TURN, Finding.SECOND_TURN, Finding.WRONG_FIRST,
                    Finding.WRONG_SECOND, Finding.WRONG_THIRD);
        } else if (!has(Finding.MAP_ASSEMBLED)) {
            current = List.of(Finding.MAP_WATER, Finding.MAP_GATE, Finding.MAP_STAIRS);
        } else {
            current = List.of();
        }
        for (var finding : current) data.setTradeRouteInt(key(route,finding),0);
        data.setTradeRouteInt(retryKey(),0);
        data.setTradeRouteString(CHECKPOINT, has(Finding.FERRY_ROUTE) ? Long.toString(route) : "");
        data.setTradeRouteString(EXPEDITION,"");
        data.setTradeRouteFlag(EXPEDITION + ".abandoned",true);
        return true;
    }

    boolean attach(long route) {
        if (!data.storyLanesWritable() || lesson() != LESSON_OBSERVED + 1) return false;
        var saved = this.route();
        if (saved != null) return saved == route;
        if (!data.getTradeRouteString(EXPEDITION).isEmpty()) return false;
        var checkpoint = checkpointRoute();
        data.setTradeRouteString(EXPEDITION, Long.toString(checkpoint == null ? route : checkpoint));
        data.setTradeRouteString(CHECKPOINT,"");
        data.setTradeRouteFlag(EXPEDITION + ".abandoned",false);
        return true;
    }

    boolean has(Finding finding) {
        var route = route();
        return route != null && data.getTradeRouteInt(key(route, finding)) == 1;
    }

    boolean observe(Finding finding) {
        if (finding == retryFinding() && data.storyLanesWritable()) {
            data.setTradeRouteInt(retryKey(), 0);
            return true;
        }
        return switch (finding) {
            case FLOOD_MARK, EVACUATION -> record(finding);
            case WAVE, KEY, EYE -> has(Finding.FERRY_ROUTE) && record(finding);
            case FIRST_TURN -> has(Finding.LANGUAGE) && record(finding);
            case SECOND_TURN -> has(Finding.FIRST_TURN) && record(finding);
            case THIRD_TURN -> has(Finding.SECOND_TURN) && record(finding);
            case MAP_WATER, MAP_GATE, MAP_STAIRS -> has(Finding.THIRD_TURN) && record(finding);
            case COUNTERMAP -> has(Finding.LANGUAGE) && record(finding);
            case FERRY_ROUTE, LANGUAGE, MAP_ASSEMBLED, WRONG_FIRST, WRONG_SECOND, WRONG_THIRD -> false;
        };
    }

    boolean answerRoute(int highWaterMark) {
        if (has(Finding.FERRY_ROUTE) || !has(Finding.FLOOD_MARK) || !has(Finding.EVACUATION) || retryFinding() != null)
            return false;
        return highWaterMark == 3 ? record(Finding.FERRY_ROUTE) : requireRecheck(Finding.FLOOD_MARK);
    }

    boolean answerLanguage(int symbol) {
        if (has(Finding.LANGUAGE) || !has(Finding.WAVE) || !has(Finding.KEY) || !has(Finding.EYE) || retryFinding() != null)
            return false;
        return symbol == 1 ? record(Finding.LANGUAGE) : requireRecheck(Finding.WAVE);
    }

    boolean assembleMap(List<Integer> order, List<Integer> turns) {
        if (has(Finding.MAP_ASSEMBLED) || !has(Finding.MAP_WATER) || !has(Finding.MAP_GATE)
                || !has(Finding.MAP_STAIRS) || retryFinding() != null) return false;
        return List.of(1, 0, 2).equals(order) && List.of(1, 0, 3).equals(turns) ? record(Finding.MAP_ASSEMBLED)
                : requireRecheck(Finding.MAP_WATER);
    }

    private String retryKey() { return EXPEDITION + "." + route() + ".retry"; }

    Finding retryFinding() {
        if (route() == null) return null;
        int value = data.getTradeRouteInt(retryKey());
        if (value <= 0 || value > Finding.values().length) return null;
        return Finding.values()[value-1];
    }

    private boolean requireRecheck(Finding clue) {
        if (data.storyLanesWritable()) data.setTradeRouteInt(retryKey(), clue.ordinal()+1);
        return false;
    }

    boolean readyForTreasure() {
        return has(Finding.FERRY_ROUTE) && has(Finding.LANGUAGE) && has(Finding.THIRD_TURN)
                && has(Finding.MAP_ASSEMBLED) && !claimed();
    }

    boolean claim() {
        if (!data.storyLanesWritable() || !readyForTreasure()) return false;
        data.setTradeRouteInt(CLAIM, 1);
        return true;
    }

    boolean claimed() { return data.getTradeRouteInt(CLAIM) == 1; }

    boolean earnedTreasure() { return claimed() || PersonalResetReceipts.has(data, CLAIM); }

    boolean recordPayout() {
        if (!claimed() || PersonalResetReceipts.has(data, CLAIM)) return false;
        PersonalResetReceipts.record(data, CLAIM);
        return true;
    }

    int findings() {
        int flags = 0;
        for (var finding : Finding.values()) if (has(finding)) flags |= 1 << finding.ordinal();
        return retryFinding() == null ? flags : flags | RECHECK;
    }

    String ruling() { return data.getTradeRouteString(RULING); }

    boolean report(String choice) {
        if (!claimed() || !ruling().isEmpty() || !data.storyLanesWritable()
                || !(choice.equals("charter") || choice.equals("map") && has(Finding.COUNTERMAP))) return false;
        data.setTradeRouteString(RULING, choice);
        return true;
    }

    private boolean record(Finding finding) {
        var route = route();
        if (route == null || !data.storyLanesWritable()) return false;
        var key = key(route, finding);
        if (data.getTradeRouteInt(key) != 0) return false;
        data.setTradeRouteInt(key, 1);
        return true;
    }

    private static String key(long route, Finding finding) {
        return EXPEDITION + "." + route + "." + finding.name();
    }
}
