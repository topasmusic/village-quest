package de.quest.config;

import java.util.Locale;

public enum ChatNotice {
    AVAILABLE, QUEST, TRADE, WORLD, TRUST, BUILD, DISCOVERY, TUTORIAL;

    public static final int ALL = (1 << values().length) - 1;

    public int bit() { return 1 << ordinal(); }
    public String key() { return name().toLowerCase(Locale.ROOT); }
    public boolean enabled(int mask) { return (mask & bit()) != 0; }

    public static int legacy(boolean available, boolean caravan) {
        int mask = ALL;
        if (!available) mask &= ~AVAILABLE.bit();
        if (!caravan) mask &= ~(TRADE.bit() | WORLD.bit());
        return mask;
    }
}
