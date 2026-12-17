package de.quest.hall;

import de.quest.archive.GuildArchiveService;
import de.quest.archive.GuildArchiveService.ArchiveItem;
import de.quest.data.PersonalResetReceipts;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.ferry.FerryWizard;
import de.quest.guildtown.GuildTownProgress;
import de.quest.kingdom.CrownCompactsRewards;
import de.quest.registry.ModItems;
import de.quest.reward.RaphaelRecordDelivery;
import de.quest.reward.StoryReward;
import de.quest.reward.StoryRewardService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.DyeColor;

/** Each catalog entry supplies a display stack, never an inventory grant. */
final class HallExhibits {
    interface Proof { ItemStack preview(ServerPlayer player, ItemStack original); }

    record Exhibit(String id, HallPlan.Kind wing, Supplier<Item> item, String context, Proof proof) {
        ItemStack silhouette() { return new ItemStack(item.get()); }
        Component title() { return silhouette().getHoverName(); }
    }

    private static final List<Exhibit> CATALOG = catalog();
    private static final Map<HallPlan.Kind, List<String>> SLOTS = Map.of(
            HallPlan.Kind.GREAT_HALL, List.of("first_plan"),
            HallPlan.Kind.RELICS, List.of("rune_circlet", "three_shores_seal", "last_kings_crest", "last_watch_lantern",
                    "starreach_ring", "merchant_seal", "shepherd_flute", "surveyors_compass", "wayfarers_sigil"),
            HallPlan.Kind.MASTERS, List.of("reception_bell", "master_builder_hammer", "trader_book", "masons_plaque",
                    "masterpiece", "forge_master_plaque", "apiarists_smoker"),
            HallPlan.Kind.KINGS, List.of("compact_crown", "founding_charter", "concord_waystone", "kingdom_chronicle",
                    "royal_supply_chest", "peace_banner", "peace_charter", "founding_banner"),
            HallPlan.Kind.STORIES, List.of("historical_shore_map", "framed_ruin_drawing", "royal_record", "watch_banner", "raphael_melody"),
            HallPlan.Kind.GUILD, List.of("merchant_sign", "historic_guild_sign", "cargo_mark", "caravan_ledger", "roadwarden_horn",
                    "guild_couriers_satchel", "concord_plaque", "guild_standard", "village_ledger_plaque", "forge_charter_plaque",
                    "pasture_charter_plaque", "apiary_charter_plaque", "market_charter_plaque"));
    private static final Map<String, Exhibit> BY_ID = CATALOG.stream().collect(
            java.util.stream.Collectors.toUnmodifiableMap(Exhibit::id, java.util.function.Function.identity()));
    // Version 1 remains attainable regardless of elective crisis or shared kingdom project outcomes.
    private static final List<String> COLLECTION_ONE = List.of("first_plan", "rune_circlet", "three_shores_seal",
            "last_kings_crest", "last_watch_lantern", "starreach_ring", "merchant_seal", "shepherd_flute",
            "surveyors_compass", "wayfarers_sigil", "reception_bell", "master_builder_hammer", "trader_book",
            "masterpiece", "forge_master_plaque", "apiarists_smoker", "compact_crown", "founding_charter", "founding_banner",
            "historical_shore_map", "framed_ruin_drawing", "royal_record", "watch_banner", "raphael_melody",
            "cargo_mark", "caravan_ledger", "roadwarden_horn", "guild_couriers_satchel", "concord_plaque", "guild_standard");

    private HallExhibits() {}

    static List<Exhibit> all() { return CATALOG; }
    static List<String> target() { return COLLECTION_ONE; }
    static List<Exhibit> wing(HallPlan.Kind kind) {
        return SLOTS.get(kind).stream().map(id -> java.util.Objects.requireNonNull(BY_ID.get(id), id)).toList();
    }

    private static List<Exhibit> catalog() {
        var entries = new ArrayList<Exhibit>();
        entries.add(new Exhibit("first_plan", HallPlan.Kind.GREAT_HALL, () -> ModItems.HALL_BLUEPRINT, "first_plan",
                (player, held) -> HallService.hasBlueprint(player, held) ? new ItemStack(ModItems.HALL_BLUEPRINT) : ItemStack.EMPTY));
        entries.add(new Exhibit("rune_circlet", HallPlan.Kind.RELICS, () -> ModItems.RUNE_CIRCLET, "rune_circlet",
                (player, held) -> FerryWizard.hasCircletProof(player, held) ? new ItemStack(ModItems.RUNE_CIRCLET) : ItemStack.EMPTY));
        for (var reward : StoryReward.values()) {
            if (reward.kind() == StoryReward.Kind.MONEY || reward.kind() == StoryReward.Kind.FOOD || reward == StoryReward.HALL_STANDARD) continue;
            var wing = switch (reward) {
                case THREE_SHORES_SEAL, LAST_WATCH_LANTERN, LAST_KINGS_CREST -> HallPlan.Kind.RELICS;
                case RECEPTION_BELL, MASTER_BUILDER_HAMMER, TRADER_BOOK, MASTERPIECE, FORGE_MASTER_PLAQUE, MASONS_PLAQUE -> HallPlan.Kind.MASTERS;
                case COMPACT_CROWN, FOUNDING_CHARTER, CONCORD_WAYSTONE, KINGDOM_CHRONICLE,
                        ROYAL_SUPPLY_CHEST, PEACE_BANNER, PEACE_CHARTER -> HallPlan.Kind.KINGS;
                case HISTORICAL_SHORE_MAP, FRAMED_RUIN_DRAWING, ROYAL_RECORD, WATCH_BANNER -> HallPlan.Kind.STORIES;
                default -> HallPlan.Kind.GUILD;
            };
            entries.add(new Exhibit(reward.id(), wing, () -> ModItems.storyReward(reward), reward.id(),
                    (player, held) -> StoryRewardService.displayCopy(player, reward, held)));
        }
        for (var item : ArchiveItem.values()) {
            if (item == ArchiveItem.VILLAGE_CHECK || item == ArchiveItem.MASTER_BUILDER_HAMMER) continue;
            var wing = switch (item) {
                case SHEPHERD_FLUTE, MERCHANT_SEAL, STARREACH_RING, SURVEYORS_COMPASS, WAYFARERS_SIGIL -> HallPlan.Kind.RELICS;
                case APIARISTS_SMOKER -> HallPlan.Kind.MASTERS;
                default -> HallPlan.Kind.GUILD;
            };
            entries.add(new Exhibit(item.id(), wing, () -> GuildArchiveService.item(item), "archive", (player, held) -> {
                var data = data(player);
                boolean earned = GuildArchiveService.wasIssued(data, item) || GuildArchiveService.eligible(player.level(), player, item);
                boolean original = held == null || GuildArchiveService.isValidOwnedStack(player.level(), player, held, item);
                return earned && original ? new ItemStack(GuildArchiveService.item(item)) : ItemStack.EMPTY;
            }));
        }
        entries.add(new Exhibit("raphael_melody", HallPlan.Kind.STORIES, () -> ModItems.RAPHAEL_MUSIC_DISC, "raphael_melody",
                (player, held) -> RaphaelRecordDelivery.exhibitionProof(player, held)
                        ? new ItemStack(ModItems.RAPHAEL_MUSIC_DISC) : ItemStack.EMPTY));
        entries.add(new Exhibit("founding_banner", HallPlan.Kind.KINGS, () -> Items.BANNER.pick(DyeColor.WHITE), "founding_banner",
                CrownCompactsRewards::bannerDisplay));
        entries.add(guildMemory("concord_plaque", () -> ModItems.GUILD_MILESTONE, "concord_title", "item.village-quest.concord_plaque"));
        entries.add(guildMemory("guild_standard", () -> Items.BANNER.pick(DyeColor.WHITE), "concord_title", "item.village-quest.guild_standard"));
        entries.add(guildMemory("village_ledger_plaque", () -> ModItems.VILLAGE_LEDGER_PLAQUE, "story_memory_shared_table",
                "item.village-quest.guild_town.memory.shared_table"));
        entries.add(guildMemory("forge_charter_plaque", () -> ModItems.FORGE_CHARTER_PLAQUE, "story_memory_sparks_for_the_road",
                "item.village-quest.guild_town.memory.sparks_for_the_road"));
        entries.add(guildMemory("pasture_charter_plaque", () -> ModItems.PASTURE_CHARTER_PLAQUE, "story_memory_long_drive",
                "item.village-quest.guild_town.memory.long_drive"));
        entries.add(guildMemory("apiary_charter_plaque", () -> ModItems.APIARY_CHARTER_PLAQUE, "story_memory_lanterns_in_bloom",
                "item.village-quest.guild_town.memory.lanterns_in_bloom"));
        entries.add(guildMemory("market_charter_plaque", () -> ModItems.MARKET_CHARTER_PLAQUE, "story_memory_ink_between_villages",
                "item.village-quest.guild_town.memory.ink_between_villages"));
        return List.copyOf(entries);
    }

    private static Exhibit guildMemory(String id, Supplier<Item> item, String receipt, String label) {
        return new Exhibit(id, HallPlan.Kind.GUILD, item, "guild_memory", (player, held) -> {
            var data = data(player);
            if (!GuildTownProgress.hasReward(data, receipt) && !PersonalResetReceipts.has(data, "town." + receipt))
                return ItemStack.EMPTY;
            if (held != null && (!held.is(item.get()) || !sameNamedMemory(held, label))) return ItemStack.EMPTY;
            var model = new ItemStack(item.get());
            model.set(DataComponents.CUSTOM_NAME, Component.translatable(label));
            return model;
        });
    }

    private static boolean sameNamedMemory(ItemStack stack, String label) {
        var name = stack.get(DataComponents.CUSTOM_NAME);
        return name != null && name.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translated
                && translated.getKey().equals(label);
    }

    private static PlayerQuestData data(ServerPlayer player) {
        return QuestState.get(player.level().getServer()).getPlayerData(player.getUUID());
    }
}
