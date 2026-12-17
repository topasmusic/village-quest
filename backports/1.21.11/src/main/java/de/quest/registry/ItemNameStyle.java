package de.quest.registry;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

/** The display color describes the item's role. Rarity, enchantments and custom names are independent. */
public final class ItemNameStyle {
    private ItemNameStyle() {}

    public static Component name(String key, String path) {
        var component = Component.translatable(key);
        var color = color(path);
        return color == null ? component : component.withStyle(color);
    }

    static ChatFormatting color(String path) {
        return switch (path) {
            case "magic_shard", "rune_circlet", "starreach_ring" -> ChatFormatting.AQUA;
            case "merchant_seal", "village_check", "merchant_sign", "cargo_mark", "peace_banner",
                    "hall_blueprint", "guild_notice_post", "guild_milestone", "council_seat", "inn_barrel",
                    "market_desk", "storehouse_anchor", "market_stall" -> ChatFormatting.YELLOW;
            case "raphael_music_disc", "framed_ruin_drawing", "historic_guild_sign",
                    "masons_plaque", "apiary_charter_plaque", "village_ledger_plaque", "forge_charter_plaque",
                    "market_charter_plaque", "pasture_charter_plaque", "watch_bell_reliquary" -> ChatFormatting.LIGHT_PURPLE;
            case "weather_tonic", "village_watch_seal", "watch_banner", "forge_master_plaque" -> ChatFormatting.GREEN;
            case "apiarists_smoker", "shepherd_flute", "surveyors_compass", "cartographers_lens", "wayfarers_sigil",
                    "caravan_ledger", "roadwarden_horn", "guild_couriers_satchel", "cracked_shrine_core",
                    "restored_shrine_core", "last_kings_crest", "last_watch_lantern", "royal_record", "masterpiece",
                    "hall_standard" -> ChatFormatting.GOLD;
            case "legacy_copper_penny" -> ChatFormatting.DARK_GRAY;
            case "silvermark" -> ChatFormatting.GRAY;
            case "crown" -> ChatFormatting.GOLD;
            default -> null;
        };
    }

    static Component name(ResourceKey<Item> key, String prefix) {
        var id = key.identifier();
        return name(prefix + "." + id.getNamespace() + "." + id.getPath(), id.getPath());
    }
}
