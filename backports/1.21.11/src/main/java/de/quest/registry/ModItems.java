package de.quest.registry;

import de.quest.VillageQuest;
import de.quest.content.item.ApiaristSmokerItem;
import de.quest.content.item.CaravanLedgerItem;
import de.quest.content.item.GroschenItem;
import de.quest.content.item.MagicShardItem;
import de.quest.content.item.MerchantSealItem;
import de.quest.content.item.RoadwardenHornItem;
import de.quest.content.item.ShepherdFluteItem;
import de.quest.content.item.StarreachRingItem;
import de.quest.content.item.SurveyorCompassItem;
import de.quest.content.item.CartographersLensItem;
import de.quest.content.story.ShrinesBetweenRoadsStoryArc;
import de.quest.content.item.ShrineRelicItem;
import de.quest.content.item.GuildCourierSatchelItem;
import de.quest.content.item.WayfarersSigilItem;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemLore;

public final class ModItems {
    public static Item LEGACY_COPPER_PENNY;
    public static Item SILVERMARK;
    public static Item CROWN;
    public static Item MAGIC_SHARD;
    public static Item STARREACH_RING;
    public static Item MERCHANT_SEAL;
    public static Item SHEPHERD_FLUTE;
    public static Item APIARISTS_SMOKER;
    public static Item SURVEYORS_COMPASS;
    public static Item VILLAGE_CHECK;
    public static Item WEATHER_TONIC;
    public static Item VILLAGE_WATCH_SEAL;
    public static Item RAPHAEL_MUSIC_DISC;
    public static Item CARAVAN_LEDGER;
    public static Item ROADWARDEN_HORN;
    public static Item APIARY_CHARTER_PLAQUE;
    public static Item VILLAGE_LEDGER_PLAQUE;
    public static Item FORGE_CHARTER_PLAQUE;
    public static Item MARKET_CHARTER_PLAQUE;
    public static Item PASTURE_CHARTER_PLAQUE;
    public static Item WATCH_BELL_RELIQUARY;
    public static Item GUILD_WAYSHRINE;
    public static Item GUILD_NOTICE_POST;
    public static Item EMBERGLASS_LANTERN;
    public static Item GUILD_MILESTONE;
    public static Item COUNCIL_SEAT, INN_BARREL, MARKET_DESK, STOREHOUSE_ANCHOR, MARKET_STALL;
    public static Item WAYFARERS_SIGIL;
    public static Item CARTOGRAPHERS_LENS;
    public static Item GUILD_COURIERS_SATCHEL;
    public static Item CRACKED_SHRINE_CORE;
    public static Item RESTORED_SHRINE_CORE;
    public static Item RUNE_CIRCLET;
    public static Item HALL_BLUEPRINT;
    private static final java.util.EnumMap<de.quest.reward.StoryReward, Item> STORY_REWARDS =
            new java.util.EnumMap<>(de.quest.reward.StoryReward.class);

    public static Item storyReward(de.quest.reward.StoryReward reward) {
        return STORY_REWARDS.get(reward);
    }
    /** Save-facing compatibility only; never exposed through recipes or creative tabs. */
    public static Item LEGACY_ROADMENDERS_MALLET;
    public static Item LEGACY_DORMANT_WAYSTONE;
    public static Item LEGACY_ATTUNED_WAYSTONE;

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(VillageQuest.MOD_ID, path);
    }

    public static void register() {
        HALL_BLUEPRINT = registerSpecial("hall_blueprint", de.quest.hall.HallBlueprintItem::new,
                lore("item.village-quest.hall_blueprint.lore"));
        for (var reward : de.quest.reward.StoryReward.values()) {
            if (reward.placeable()) {
                var item = registerBlockItem(reward.id(), ModBlocks.storyReward(reward), 1);
                STORY_REWARDS.put(reward, item);
            }
            else if (reward.kind() != de.quest.reward.StoryReward.Kind.MONEY && reward.kind() != de.quest.reward.StoryReward.Kind.FOOD) {
                var identifier = id(reward.id());
                var properties = namedProperties(ResourceKey.create(Registries.ITEM, identifier)).stacksTo(1)
                        .component(DataComponents.LORE, reward == de.quest.reward.StoryReward.LAST_KINGS_CREST
                                ? loreLines("item.village-quest.last_kings_crest.lore", 3)
                                : lore("item." + VillageQuest.MOD_ID + "." + reward.id() + ".lore"));
                if (reward == de.quest.reward.StoryReward.COMPACT_CROWN)
                    properties.component(DataComponents.EQUIPPABLE, net.minecraft.world.item.equipment.Equippable
                            .builder(net.minecraft.world.entity.EquipmentSlot.HEAD).build());
                STORY_REWARDS.put(reward, Registry.register(BuiltInRegistries.ITEM, identifier,
                        new de.quest.reward.StoryRewardItems(properties, reward)));
            }
        }
        var melodySound = id("music_disc.raphael_melody");
        Registry.register(BuiltInRegistries.SOUND_EVENT, melodySound, SoundEvent.createVariableRangeEvent(melodySound));
        var melodyDisc = id("raphael_music_disc");
        RAPHAEL_MUSIC_DISC = Registry.register(BuiltInRegistries.ITEM, melodyDisc,
                new Item(namedProperties(ResourceKey.create(Registries.ITEM, melodyDisc)).stacksTo(1)
                        .jukeboxPlayable(ResourceKey.create(Registries.JUKEBOX_SONG, id("raphael_melody")))));
        var watchId=id("village_watch_seal");
        VILLAGE_WATCH_SEAL=Registry.register(BuiltInRegistries.ITEM,watchId,new de.quest.content.item.VillageWatchSealItem(
                namedProperties(ResourceKey.create(Registries.ITEM,watchId)).stacksTo(1)
                        .component(DataComponents.LORE,loreLines("item.village-quest.village_watch_seal.lore",3))));
        var tonicId=id("weather_tonic");
        WEATHER_TONIC=Registry.register(BuiltInRegistries.ITEM,tonicId,new de.quest.content.item.WeatherTonicItem(
                namedProperties(ResourceKey.create(Registries.ITEM,tonicId)).stacksTo(16)
                .component(DataComponents.CONSUMABLE,net.minecraft.world.item.component.Consumables.DEFAULT_DRINK)
                .component(DataComponents.LORE,loreLines("item.village-quest.weather_tonic.lore",2))));

        Identifier copperId = id("legacy_copper_penny");
        ResourceKey<Item> copperKey = ResourceKey.create(Registries.ITEM, copperId);
        LEGACY_COPPER_PENNY = new GroschenItem(new Item.Properties()
                .setId(copperKey)
                .component(DataComponents.LORE, lore("item." + VillageQuest.MOD_ID + ".legacy_copper_penny.lore")), ChatFormatting.DARK_GRAY);
        Registry.register(BuiltInRegistries.ITEM, copperId, LEGACY_COPPER_PENNY);

        Identifier ironId = id("silvermark");
        ResourceKey<Item> ironKey = ResourceKey.create(Registries.ITEM, ironId);
        SILVERMARK = new GroschenItem(new Item.Properties()
                .setId(ironKey)
                .component(DataComponents.LORE, lore("item." + VillageQuest.MOD_ID + ".silvermark.lore")), ChatFormatting.GRAY);
        Registry.register(BuiltInRegistries.ITEM, ironId, SILVERMARK);

        Identifier goldId = id("crown");
        ResourceKey<Item> goldKey = ResourceKey.create(Registries.ITEM, goldId);
        CROWN = new GroschenItem(new Item.Properties()
                .setId(goldKey)
                .component(DataComponents.LORE, lore("item." + VillageQuest.MOD_ID + ".crown.lore")), ChatFormatting.GOLD);
        Registry.register(BuiltInRegistries.ITEM, goldId, CROWN);

        Identifier shardId = id("magic_shard");
        ResourceKey<Item> shardKey = ResourceKey.create(Registries.ITEM, shardId);
        MAGIC_SHARD = new MagicShardItem(namedProperties(shardKey)
                .component(DataComponents.LORE, loreLines("item." + VillageQuest.MOD_ID + ".magic_shard.lore", 4)));
        Registry.register(BuiltInRegistries.ITEM, shardId, MAGIC_SHARD);

        var circlet = id("rune_circlet");
        RUNE_CIRCLET = Registry.register(BuiltInRegistries.ITEM, circlet,
                new Item(namedProperties(ResourceKey.create(Registries.ITEM, circlet)).stacksTo(1)
                        .component(DataComponents.LORE, lore("item.village-quest.rune_circlet.lore"))
                        .component(DataComponents.EQUIPPABLE, net.minecraft.world.item.equipment.Equippable
                                .builder(net.minecraft.world.entity.EquipmentSlot.HEAD).build())));

        Identifier ringId = id("starreach_ring");
        ResourceKey<Item> ringKey = ResourceKey.create(Registries.ITEM, ringId);
        STARREACH_RING = new StarreachRingItem(namedProperties(ringKey)
                .stacksTo(1)
                .component(DataComponents.LORE, loreLines("item." + VillageQuest.MOD_ID + ".starreach_ring.lore", 2)));
        Registry.register(BuiltInRegistries.ITEM, ringId, STARREACH_RING);

        Identifier sealId = id("merchant_seal");
        ResourceKey<Item> sealKey = ResourceKey.create(Registries.ITEM, sealId);
        MERCHANT_SEAL = new MerchantSealItem(namedProperties(sealKey)
                .stacksTo(1)
                .component(DataComponents.LORE, loreLines("item." + VillageQuest.MOD_ID + ".merchant_seal.lore", 3)));
        Registry.register(BuiltInRegistries.ITEM, sealId, MERCHANT_SEAL);

        Identifier fluteId = id("shepherd_flute");
        ResourceKey<Item> fluteKey = ResourceKey.create(Registries.ITEM, fluteId);
        SHEPHERD_FLUTE = new ShepherdFluteItem(namedProperties(fluteKey)
                .stacksTo(1)
                .component(DataComponents.LORE, loreLines("item." + VillageQuest.MOD_ID + ".shepherd_flute.lore", 2)));
        Registry.register(BuiltInRegistries.ITEM, fluteId, SHEPHERD_FLUTE);

        Identifier smokerId = id("apiarists_smoker");
        ResourceKey<Item> smokerKey = ResourceKey.create(Registries.ITEM, smokerId);
        APIARISTS_SMOKER = new ApiaristSmokerItem(namedProperties(smokerKey)
                .stacksTo(1)
                .component(DataComponents.LORE, loreLines("item." + VillageQuest.MOD_ID + ".apiarists_smoker.lore", 3)));
        Registry.register(BuiltInRegistries.ITEM, smokerId, APIARISTS_SMOKER);

        Identifier compassId = id("surveyors_compass");
        ResourceKey<Item> compassKey = ResourceKey.create(Registries.ITEM, compassId);
        SURVEYORS_COMPASS = new SurveyorCompassItem(namedProperties(compassKey)
                .stacksTo(1)
                .component(DataComponents.LORE, loreLines("item." + VillageQuest.MOD_ID + ".surveyors_compass.lore", 3)));
        Registry.register(BuiltInRegistries.ITEM, compassId, SURVEYORS_COMPASS);

        Identifier ledgerId = id("caravan_ledger");
        ResourceKey<Item> ledgerKey = ResourceKey.create(Registries.ITEM, ledgerId);
        CARAVAN_LEDGER = new CaravanLedgerItem(namedProperties(ledgerKey)
                .stacksTo(1)
                .component(DataComponents.LORE, loreLines("item." + VillageQuest.MOD_ID + ".caravan_ledger.lore", 4)));
        Registry.register(BuiltInRegistries.ITEM, ledgerId, CARAVAN_LEDGER);

        Identifier hornId = id("roadwarden_horn");
        ResourceKey<Item> hornKey = ResourceKey.create(Registries.ITEM, hornId);
        ROADWARDEN_HORN = new RoadwardenHornItem(namedProperties(hornKey)
                .stacksTo(1)
                .component(DataComponents.LORE, loreLines("item." + VillageQuest.MOD_ID + ".roadwarden_horn.lore", 3)));
        Registry.register(BuiltInRegistries.ITEM, hornId, ROADWARDEN_HORN);

        APIARY_CHARTER_PLAQUE = registerBlockItem("apiary_charter_plaque", ModBlocks.APIARY_CHARTER_PLAQUE);
        VILLAGE_LEDGER_PLAQUE = registerBlockItem("village_ledger_plaque", ModBlocks.VILLAGE_LEDGER_PLAQUE);
        FORGE_CHARTER_PLAQUE = registerBlockItem("forge_charter_plaque", ModBlocks.FORGE_CHARTER_PLAQUE);
        MARKET_CHARTER_PLAQUE = registerBlockItem("market_charter_plaque", ModBlocks.MARKET_CHARTER_PLAQUE);
        PASTURE_CHARTER_PLAQUE = registerBlockItem("pasture_charter_plaque", ModBlocks.PASTURE_CHARTER_PLAQUE);
        WATCH_BELL_RELIQUARY = registerBlockItem("watch_bell_reliquary", ModBlocks.WATCH_BELL_RELIQUARY);
        GUILD_WAYSHRINE = registerBlockItem("guild_wayshrine", ModBlocks.GUILD_WAYSHRINE);
        GUILD_NOTICE_POST = registerBlockItem("guild_notice_post", ModBlocks.GUILD_NOTICE_POST, 16);
        EMBERGLASS_LANTERN = registerBlockItem("emberglass_lantern", ModBlocks.EMBERGLASS_LANTERN, 64);
        GUILD_MILESTONE = registerBlockItem("guild_milestone", ModBlocks.GUILD_MILESTONE, 64);
        COUNCIL_SEAT = registerBlockItem("council_seat", ModBlocks.COUNCIL_SEAT, 16);
        INN_BARREL = registerBlockItem("inn_barrel", ModBlocks.INN_BARREL, 16);
        MARKET_STALL = registerBlockItem("market_stall", ModBlocks.MARKET_STALL, 16);
        MARKET_DESK = registerBlockItem("market_desk", ModBlocks.MARKET_DESK, 16);
        STOREHOUSE_ANCHOR = registerBlockItem("storehouse_anchor", ModBlocks.STOREHOUSE_ANCHOR, 16);

        WAYFARERS_SIGIL = registerSpecial("wayfarers_sigil", WayfarersSigilItem::new, 3);
        CARTOGRAPHERS_LENS = registerSpecial("cartographers_lens", CartographersLensItem::new, cartographersLensLore());
        GUILD_COURIERS_SATCHEL = registerSpecial("guild_couriers_satchel", GuildCourierSatchelItem::new, 3);
        VILLAGE_CHECK = registerSpecial("village_check", de.quest.content.item.VillageCheckItem::new, 3);
        CRACKED_SHRINE_CORE = registerSpecial("cracked_shrine_core", properties -> new ShrineRelicItem(properties, false), 2);
        RESTORED_SHRINE_CORE = registerSpecial("restored_shrine_core", properties -> new ShrineRelicItem(properties, true), 2);

        LEGACY_ROADMENDERS_MALLET = registerCompatibilityItem("roadmenders_mallet");
        LEGACY_DORMANT_WAYSTONE = registerCompatibilityItem("dormant_waystone");
        LEGACY_ATTUNED_WAYSTONE = registerCompatibilityItem("attuned_waystone");

        VillageQuest.LOGGER.info("Registered items");
    }

    private static ItemLore lore(String translationKey) {
        return new ItemLore(List.of(Component.translatable(translationKey).withStyle(ChatFormatting.GRAY)));
    }

    private static ItemLore loreLines(String translationKey, int lineCount) {
        List<Component> lines = new java.util.ArrayList<>(lineCount);
        for (int line = 1; line <= lineCount; line++) {
            lines.add(Component.translatable(translationKey + "." + line).withStyle(ChatFormatting.DARK_GRAY));
        }
        return new ItemLore(List.copyOf(lines));
    }

    private static Item registerBlockItem(String path, net.minecraft.world.level.block.Block block) {
        return registerBlockItem(path, block, 1);
    }

    private static Item registerBlockItem(String path, net.minecraft.world.level.block.Block block, int stackSize) {
        Identifier itemId = id(path);
        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, itemId);
        return Registry.register(BuiltInRegistries.ITEM, itemId, new BlockItem(block, blockItemProperties(itemKey, stackSize)));
    }

    static Item.Properties blockItemProperties(ResourceKey<Item> itemKey, int stackSize) {
        String path = itemKey.identifier().getPath();
        Item.Properties properties = new Item.Properties().setId(itemKey).stacksTo(stackSize).useBlockDescriptionPrefix()
                .component(DataComponents.ITEM_NAME, ItemNameStyle.name(itemKey, "block"));
        if (!java.util.Set.of("council_seat","inn_barrel","market_desk","storehouse_anchor","market_stall").contains(path))
            properties.component(DataComponents.LORE, lore("item." + VillageQuest.MOD_ID + "." + path + ".lore"));
        return properties;
    }

    private static Item.Properties namedProperties(ResourceKey<Item> key) {
        return new Item.Properties().setId(key).component(DataComponents.ITEM_NAME, ItemNameStyle.name(key, "item"));
    }

    private static Item registerSpecial(String path,
                                        java.util.function.Function<Item.Properties, Item> factory,
                                        int loreLineCount) {
        return registerSpecial(path, factory, loreLines("item." + VillageQuest.MOD_ID + "." + path + ".lore", loreLineCount));
    }

    static ItemLore cartographersLensLore() {
        String key = "item.village-quest.cartographers_lens.lore.";
        return new ItemLore(List.of(
                Component.translatable(key + "1").withStyle(ChatFormatting.DARK_GRAY),
                Component.translatable(key + "2").withStyle(ChatFormatting.DARK_GRAY),
                Component.translatable(key + "3", ShrinesBetweenRoadsStoryArc.REQUIRED_VILLAGE_SURVEYS)
                        .withStyle(ChatFormatting.DARK_GRAY)));
    }

    private static Item registerSpecial(String path,
                                        java.util.function.Function<Item.Properties, Item> factory,
                                        ItemLore itemLore) {
        Identifier itemId = id(path);
        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, itemId);
        Item item = factory.apply(namedProperties(itemKey).stacksTo(1)
                .component(DataComponents.LORE, itemLore));
        Registry.register(BuiltInRegistries.ITEM, itemId, item);
        return item;
    }

    private static Item registerCompatibilityItem(String path) {
        Identifier itemId = id(path);
        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, itemId);
        Item item = new Item(new Item.Properties().setId(itemKey).stacksTo(1));
        Registry.register(BuiltInRegistries.ITEM, itemId, item);
        return item;
    }

}

