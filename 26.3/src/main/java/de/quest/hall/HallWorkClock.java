package de.quest.hall;

/** Credits ticks of this world only. Discard time observed in an ineligible state. */
final class HallWorkClock {
    long observed = -1;
    int credit;

    boolean observe(long now, int ceiling) {
        if (ceiling <= 0) {
            if (observed == -1 && credit == 0) return false;
            reset();
            return true;
        }
        if (now == observed) return false;
        if (observed < 0 || now < observed) credit = 0;
        else credit = (int) Math.min(ceiling, credit + Math.min(ceiling, now - observed));
        observed = now;
        return true;
    }

    void reset() {
        observed = -1;
        credit = 0;
    }
}
