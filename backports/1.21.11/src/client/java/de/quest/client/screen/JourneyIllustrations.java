package de.quest.client.screen;

import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.JournalV3Visuals;
import de.quest.client.ui.VillageUiTheme;
import de.quest.network.JourneyPayload.Node;
import de.quest.network.JourneyPayload.Path;
import de.quest.network.JourneyPayload.Status;
import net.minecraft.resources.Identifier;

final class JourneyIllustrations {
    private JourneyIllustrations() {}

    static String pathIcon(Path path) {
        return switch (path) {
            case VILLAGE -> "village";
            case EXPLORER -> "compass";
            case KINGDOM -> "banner";
            case GUILD -> "handshake";
            case LEGEND -> "book";
        };
    }

    static void milestone(GuiGraphics graphics, Node node, int x, int y) {
        if (node.status() == Status.UNKNOWN) {
            graphics.fill(x + 4, y + 3, x + 14, y + 5, 0xFF725F50);
            graphics.fill(x + 2, y + 5, x + 16, y + 13, 0xFF725F50);
            graphics.fill(x + 5, y + 13, x + 13, y + 16, 0xFF725F50);
            graphics.fill(x + 8, y + 6, x + 10, y + 9, 0xFFEDDCB4);
            graphics.fill(x + 8, y + 11, x + 10, y + 13, 0xFFEDDCB4);
            return;
        }
        String id = node.id();
        String item = switch (id) {
            case "story:failing_harvest" -> "guild_notice_post_inventory";
            case "story:silent_forge", "explorer:expedition:forge" -> "forge_master_plaque";
            case "story:market_road_troubles", "special:market_place" -> "merchant_sign";
            case "story:restless_pens", "special:shepherd_flute" -> "shepherd_flute";
            case "story:night_bells", "specialist:nela" -> "reception_bell";
            case "story:shadows_on_the_trade_road", "artifact:roadwarden_horn" -> "roadwarden_horn";
            case "story:the_empty_caravan", "artifact:caravan_ledger" -> "caravan_ledger";
            case "story:shrines_between_roads", "artifact:wayfarers_sigil" -> "wayfarers_sigil";
            case "special:ferry_wizard" -> "rune_circlet";
            case "explorer:milestone:2" -> "historical_shore_map";
            case "explorer:expedition:0" -> "last_kings_crest";
            case "explorer:expedition:1" -> "last_watch_lantern";
            case "explorer:expedition:2" -> "cargo_mark";
            case "explorer:expedition:3" -> "masterpiece";
            case "story:living_kingdoms" -> "founding_charter";
            case "story:crowns_and_compacts", "hall:kings" -> "compact_crown";
            case "story:artifact_journey", "special:promise" -> "peace_charter";
            case "specialist:bera" -> "master_builder_hammer";
            case "specialist:tarin" -> "trader_book";
            case "special:friend:raphael" -> "raphael_music_disc";
            case "special:relic", "hall:relics" -> "starreach_ring";
            case "special:apiarist_smoker" -> "apiarists_smoker";
            case "special:surveyor_compass" -> "cartographers_lens";
            case "special:merchant_seal" -> "merchant_seal";
            case "guild:concord" -> "concord_waystone";
            case "hall:great_hall" -> "hall_blueprint";
            case "hall:masters" -> "masons_plaque";
            case "hall:stories", "special:inn_drawing" -> "framed_ruin_drawing";
            case "hall:guild" -> "hall_standard";
            case "hall:collection" -> "royal_record";
            case "special:regional_road", "artifact:guild_couriers_satchel" -> "guild_couriers_satchel";
            case "special:regional_supply" -> "royal_supply_chest";
            case "special:regional_masons" -> "masons_plaque";
            case "special:notice_post_story" -> "historic_guild_sign";
            case "artifact:village_check" -> "village_check";
            default -> familyItem(id);
        };
        if (item.isEmpty()) {
            JournalV3Visuals.sprite(graphics, pathIcon(node.path()), x, y, 18, 18);
            return;
        }
        int source = item.equals("raphael_music_disc") || item.equals("rune_circlet") || item.equals("weather_tonic")
                || item.equals("village_watch_seal") ? 16 : 32;
        var texture = Identifier.fromNamespaceAndPath("village-quest", "textures/item/" + item + ".png");
        VillageUiTheme.blitScaled(graphics, texture, x, y, 18, 18, source, source);
    }

    private static String familyItem(String id) {
        if (id.startsWith("special:friend:simon")) return "weather_tonic";
        if (id.startsWith("special:friend:lutte")) return "cartographers_lens";
        if (id.startsWith("special:friend:marius")) return "village_watch_seal";
        if (id.startsWith("story:local:") || id.startsWith("guild:afterstory:")) return "guild_notice_post_inventory";
        if (id.startsWith("story:commission:")) return "guild_milestone_inventory";
        return "";
    }
}
