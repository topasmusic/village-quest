package de.quest.ferry;

final class RuneRecovery {
    enum Surface { UNKNOWN, USABLE, LOST, BLOCKED }

    private RuneRecovery() {}

    static boolean certifiable(Surface primary, Surface reserve, boolean personalVisit) {
        return personalVisit && damaged(primary) && damaged(reserve);
    }

    static int visibleSurface(Surface primary, boolean primaryInRange, Surface reserve, boolean reserveInRange) {
        if (primary == Surface.USABLE && primaryInRange) return 0;
        if (reserve == Surface.USABLE && reserveInRange) return 1;
        return -1;
    }

    private static boolean damaged(Surface surface) {
        return surface == Surface.LOST || surface == Surface.BLOCKED;
    }

    static String witness(long route, long origin, long companion, String clue) {
        return route + "/" + origin + "/" + companion + "/" + clue;
    }

    static boolean verifies(String saved, long route, long origin, long companion, String clue) {
        return !saved.isEmpty() && saved.equals(witness(route, origin, companion, clue));
    }
}
