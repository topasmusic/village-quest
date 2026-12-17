package de.quest.client.ui;

import de.quest.client.compat.GuiGraphics;
import net.minecraft.resources.Identifier;

/** Pixel silhouettes shared by the journal, quest overview and tracker. */
public final class QuestDisplayIcon {
    private QuestDisplayIcon() {}

    public static Identifier forQuest(String id) {
        if (id.startsWith("daily")) return texture("daily");
        if (id.startsWith("weekly")) return texture("weekly");
        if (id.startsWith("pilgrim")) return texture("pilgrim");
        if (id.startsWith("special:friend:simon")) return texture("herbs");
        if (id.startsWith("special:friend:lutte")) return texture("flute");
        if (id.startsWith("special:friend:marius")) return texture("masterwork");
        if (id.startsWith("special:encounter")) return texture("encounter");
        if (id.startsWith("special:guild_project")) return texture("hall");
        if (id.startsWith("special:freight:")) return texture("cargo");
        if (id.startsWith("special:lw2_")) return texture("notice");
        if (id.startsWith("story:")) {
            String arc = id.substring(id.lastIndexOf(':') + 1);
            return texture(switch (arc) {
                case "failing_harvest" -> "harvest";
                case "silent_forge" -> "forge";
                case "market_road_troubles" -> "market";
                case "restless_pens" -> "paws";
                case "shadows_on_the_trade_road" -> "shadow";
                case "the_empty_caravan" -> "cargo";
                case "shrines_between_roads" -> "shrine";
                case "night_bells" -> "bells";
                case "living_kingdoms" -> "castle";
                case "crowns_and_compacts" -> "seal";
                case "artifact_journey" -> "shard";
                case "ferry_road" -> "ferry";
                default -> "scroll";
            });
        }
        return texture(switch (id) {
            case "special:relic" -> "shard";
            case "special:merchant_seal" -> "seal";
            case "special:shepherd_flute" -> "flute";
            case "special:apiarist_smoker" -> "bee";
            case "special:surveyor_compass" -> "compass";
            case "special:raphael", "special:friend:raphael" -> "wings";
            case "special:hall_legacy" -> "hall";
            case "special:inn_drawing" -> "inn";
            case "special:market_place" -> "market";
            case "special:regional_road" -> "roads";
            case "special:regional_supply" -> "supply";
            case "special:regional_masons" -> "masterwork";
            case "special:notice_post_story" -> "notice";
            case "special:promise" -> "peace";
            case "special:ferry_wizard" -> "runes";
            case "special:ferry_adventure" -> "flood";
            case "special:ferry_road" -> "ferry";
            case "special:expedition_kingdom" -> "crypt";
            case "special:expedition_watch" -> "watchtower";
            case "special:expedition_cargo" -> "cargo";
            case "special:expedition_master" -> "masterwork";
            default -> "scroll";
        });
    }

    public static void draw(GuiGraphics graphics, Identifier icon, int x, int y, int size) {
        int inset = size <= 8 ? 3 : 0;
        int region = 16 - 2 * inset;
        VillageUiTheme.blitRegionScaled(graphics, icon, x, y, size, size, inset, inset, region, region, 16, 16);
    }

    private static Identifier texture(String key) {
        return Identifier.fromNamespaceAndPath("village-quest", "textures/gui/qa/icons/" + key + ".png");
    }
}
