package de.quest.reward;

import net.minecraft.network.chat.Component;

/** Stable identities are independent of quest resets, NPC instances and translated names. */
public enum StoryReward {
    THREE_SHORES_SEAL("three_shores_seal", Kind.RELIC),
    HISTORICAL_SHORE_MAP("historical_shore_map", Kind.WALL),
    RECEPTION_BELL("reception_bell", Kind.TOOL),
    MASTER_BUILDER_HAMMER("master_builder_hammer", Kind.TOOL),
    TRADER_BOOK("trader_book", Kind.TOOL),
    COMPACT_CROWN("compact_crown", Kind.CROWN),
    FOUNDING_CHARTER("founding_charter", Kind.WALL),
    CONCORD_WAYSTONE("concord_waystone", Kind.STANDING),
    KINGDOM_CHRONICLE("kingdom_chronicle", Kind.WALL),
    ROYAL_SUPPLY_CHEST("royal_supply_chest", Kind.STANDING),
    PEACE_BANNER("peace_banner", Kind.STANDING),
    MERCHANT_SIGN("merchant_sign", Kind.WALL),
    HISTORIC_GUILD_SIGN("historic_guild_sign", Kind.WALL),
    COURIER_PAY("courier_pay", Kind.MONEY),
    RAIN_PROVISIONS("rain_provisions", Kind.FOOD),
    MASONS_PLAQUE("masons_plaque", Kind.WALL),
    FRAMED_RUIN_DRAWING("framed_ruin_drawing", Kind.WALL),
    PEACE_CHARTER("peace_charter", Kind.WALL),
    LAST_KINGS_CREST("last_kings_crest", Kind.RELIC),
    ROYAL_RECORD("royal_record", Kind.WALL),
    LAST_WATCH_LANTERN("last_watch_lantern", Kind.RELIC),
    WATCH_BANNER("watch_banner", Kind.WALL),
    CARGO_MARK("cargo_mark", Kind.WALL),
    CARGO_PAY("cargo_pay", Kind.MONEY),
    MASTERPIECE("masterpiece", Kind.STANDING),
    FORGE_MASTER_PLAQUE("forge_master_plaque", Kind.WALL),
    HALL_STANDARD("hall_standard", Kind.WALL),
    MASTER_WORK_PAY("master_work_pay", Kind.MONEY),
    RAIN_PROVISIONS_PAY("rain_provisions_pay", Kind.MONEY);

    public enum Kind { RELIC, TOOL, CROWN, WALL, STANDING, MONEY, FOOD }

    private final String id;
    private final Kind kind;

    StoryReward(String id, Kind kind) {
        this.id = id;
        this.kind = kind;
    }

    public String id() { return id; }
    public Kind kind() { return kind; }
    public boolean placeable() { return kind == Kind.WALL || kind == Kind.STANDING; }

    boolean boundRelic() { return this == LAST_KINGS_CREST || this == LAST_WATCH_LANTERN; }

    public Component label() {
        return kind == Kind.MONEY || kind == Kind.FOOD ? StoryRewardService.text(id)
                : de.quest.registry.ItemNameStyle.name((placeable() ? "block" : "item") + ".village-quest." + id, id);
    }
}
