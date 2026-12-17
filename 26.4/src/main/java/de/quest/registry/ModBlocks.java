package de.quest.registry;

import de.quest.VillageQuest;
import de.quest.content.block.WallPlaqueBlock;
import de.quest.content.block.EmberglassLanternBlock;
import de.quest.content.block.GuildMilestoneBlock;
import de.quest.content.block.GuildNoticePostBlock;
import de.quest.content.block.GuildWayshrineBlock;
import java.util.Optional;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.LootTable;

public final class ModBlocks {
    public static Block APIARY_CHARTER_PLAQUE;
    public static Block VILLAGE_LEDGER_PLAQUE;
    public static Block FORGE_CHARTER_PLAQUE;
    public static Block MARKET_CHARTER_PLAQUE;
    public static Block PASTURE_CHARTER_PLAQUE;
    public static Block WATCH_BELL_RELIQUARY;
    public static Block GUILD_WAYSHRINE;
    public static Block GUILD_NOTICE_POST;
    public static Block EMBERGLASS_LANTERN;
    public static Block GUILD_MILESTONE;
    public static Block COUNCIL_SEAT, INN_BARREL, MARKET_DESK, STOREHOUSE_ANCHOR, MARKET_STALL;
    public static Block BUILDER_CRATE, EXHIBIT_PLINTH, MEMORY_STONE;

    private ModBlocks() {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(VillageQuest.MOD_ID, path);
    }

    public static void register() {
        BUILDER_CRATE = hallFixture("builder_crate", de.quest.hall.HallFixtureBlock.Fixture.CRATE);
        EXHIBIT_PLINTH = hallFixture("exhibit_plinth", de.quest.hall.HallFixtureBlock.Fixture.PLINTH);
        MEMORY_STONE = hallFixture("memory_stone", de.quest.hall.HallFixtureBlock.Fixture.STONE);
        for (var reward : de.quest.reward.StoryReward.values())
            if (reward.placeable()) STORY_TROPHIES.put(reward, registerTrophy(reward));
        APIARY_CHARTER_PLAQUE = registerWallPlaque("apiary_charter_plaque");
        VILLAGE_LEDGER_PLAQUE = registerWallPlaque("village_ledger_plaque");
        FORGE_CHARTER_PLAQUE = registerWallPlaque("forge_charter_plaque");
        MARKET_CHARTER_PLAQUE = registerWallPlaque("market_charter_plaque");
        PASTURE_CHARTER_PLAQUE = registerWallPlaque("pasture_charter_plaque");
        WATCH_BELL_RELIQUARY = registerWallPlaque("watch_bell_reliquary");
        // Obsidian uses hardness 50; 25 keeps the shrine durable but mines in roughly half the time.
        GUILD_WAYSHRINE = registerFunctional("guild_wayshrine", GuildWayshrineBlock::new,
                MapColor.STONE, BlockSoundSets.STONE, 25.0f, 1200.0f, state ->
                        state.getValue(GuildWayshrineBlock.ACTIVE) ? 12 : 0, PushReaction.IMMOVEABLE);
        GUILD_NOTICE_POST = registerFunctional("guild_notice_post", GuildNoticePostBlock::new,
                MapColor.WOOD, BlockSoundSets.WOOD, 2.0f, 2.0f, state -> 0, PushReaction.IMMOVEABLE);
        EMBERGLASS_LANTERN = registerFunctional("emberglass_lantern", EmberglassLanternBlock::new,
                MapColor.METAL, BlockSoundSets.LANTERN, 2.5f, state -> 13);
        GUILD_MILESTONE = registerFunctional("guild_milestone", GuildMilestoneBlock::new,
                MapColor.STONE, BlockSoundSets.STONE, 0.8f, 1200.0f, state -> 0, PushReaction.IMMOVEABLE);
        COUNCIL_SEAT = registerAnchor("council_seat", de.quest.kingdom.BuildingScanner.Role.COUNCIL);
        INN_BARREL = registerAnchor("inn_barrel", de.quest.kingdom.BuildingScanner.Role.INN);
        MARKET_DESK = registerAnchor("market_desk", de.quest.kingdom.BuildingScanner.Role.MARKET);
        MARKET_STALL = registerFunctional("market_stall", de.quest.content.block.MarketStallBlock::new,
                MapColor.WOOD, BlockSoundSets.WOOD, 2.0f, 6.0f, state -> 0, PushReaction.IMMOVEABLE);
        STOREHOUSE_ANCHOR = registerAnchor("storehouse_anchor", de.quest.kingdom.BuildingScanner.Role.STOREHOUSE);

        VillageQuest.LOGGER.info("Registered blocks");
    }

    private static Block hallFixture(String path, de.quest.hall.HallFixtureBlock.Fixture fixture) {
        var id = id(path);
        var material = fixture == de.quest.hall.HallFixtureBlock.Fixture.CRATE;
        var settings = BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id))
                .mapColor(material ? MapColor.WOOD : MapColor.STONE).sound(material ? BlockSoundSets.WOOD : BlockSoundSets.STONE)
                .strength(2.0f, 6.0f).noOcclusion().noLootTable().pushReaction(PushReaction.IMMOVEABLE)
                .lightLevel(state -> fixture == de.quest.hall.HallFixtureBlock.Fixture.STONE
                        ? 2 + state.getValue(de.quest.hall.HallFixtureBlock.LIGHT) * 3 : 0);
        return Registry.register(BuiltInRegistries.BLOCK, id, material ? new de.quest.hall.HallBuilderChestBlock(settings)
                : new de.quest.hall.HallFixtureBlock(settings, fixture));
    }

    private static Block registerAnchor(String path, de.quest.kingdom.BuildingScanner.Role role) {
        return registerFunctional(path, properties -> new de.quest.content.block.KingdomAnchorBlock(properties, role),
                MapColor.WOOD, BlockSoundSets.WOOD, 2.5f, 6.0f, state -> 0, PushReaction.IMMOVEABLE);
    }

    private static Block registerFunctional(String path,
                                            java.util.function.Function<BlockBehaviour.Properties, Block> factory,
                                            MapColor mapColor,
                                            ResourceKey<BlockSoundSet> sound,
                                            float strength,
                                            java.util.function.ToIntFunction<net.minecraft.world.level.block.state.BlockState> lightLevel) {
        return registerFunctional(path, factory, mapColor, sound, strength, strength, lightLevel);
    }

    private static Block registerFunctional(String path,
                                            java.util.function.Function<BlockBehaviour.Properties, Block> factory,
                                            MapColor mapColor,
                                            ResourceKey<BlockSoundSet> sound,
                                            float destroyTime,
                                            float explosionResistance,
                                            java.util.function.ToIntFunction<net.minecraft.world.level.block.state.BlockState> lightLevel) {
        return registerFunctional(path, factory, mapColor, sound, destroyTime, explosionResistance,
                lightLevel, PushReaction.PUSH_PULL);
    }

    private static Block registerFunctional(String path,
                                            java.util.function.Function<BlockBehaviour.Properties, Block> factory,
                                            MapColor mapColor,
                                            ResourceKey<BlockSoundSet> sound,
                                            float destroyTime,
                                            float explosionResistance,
                                            java.util.function.ToIntFunction<net.minecraft.world.level.block.state.BlockState> lightLevel,
                                            PushReaction pushReaction) {
        Identifier blockId = id(path);
        ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, blockId);
        ResourceKey<LootTable> lootKey = ResourceKey.create(Registries.LOOT_TABLE, blockId.withPath(value -> "blocks/" + value));
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.of()
                .setId(blockKey)
                .overrideLootTable(Optional.of(lootKey))
                .mapColor(mapColor)
                .sound(sound)
                .strength(destroyTime, explosionResistance)
                .pushReaction(pushReaction)
                .noOcclusion()
                .lightLevel(lightLevel);
        Block block = factory.apply(properties);
        Registry.register(BuiltInRegistries.BLOCK, blockId, block);
        return block;
    }

    private static Block registerWallPlaque(String path) {
        Identifier blockId = id(path);
        ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, blockId);
        ResourceKey<LootTable> lootKey = ResourceKey.create(Registries.LOOT_TABLE, blockId.withPath(value -> "blocks/" + value));
        Block block = new WallPlaqueBlock(wallDecorProperties(blockKey, lootKey, MapColor.WOOD, BlockSoundSets.WOOD));
        Registry.register(BuiltInRegistries.BLOCK, blockId, block);
        return block;
    }

    private static final java.util.EnumMap<de.quest.reward.StoryReward, Block> STORY_TROPHIES =
            new java.util.EnumMap<>(de.quest.reward.StoryReward.class);

    public static Block storyReward(de.quest.reward.StoryReward reward) {
        return STORY_TROPHIES.get(reward);
    }

    static java.util.Set<Block> trophyBlocks() { return java.util.Set.copyOf(STORY_TROPHIES.values()); }

    private static Block registerTrophy(de.quest.reward.StoryReward reward) {
        var id = id(reward.id());
        var key = ResourceKey.create(Registries.BLOCK, id);
        var loot = ResourceKey.create(Registries.LOOT_TABLE, id.withPath(value -> "blocks/" + value));
        boolean standing = reward.kind() == de.quest.reward.StoryReward.Kind.STANDING;
        var shape = switch (reward) {
            case CONCORD_WAYSTONE -> net.minecraft.world.phys.shapes.Shapes.or(Block.box(2, 0, 3, 14, 3, 13),
                    Block.box(4, 3, 5, 12, 15, 11));
            case ROYAL_SUPPLY_CHEST -> Block.box(1, 0, 2, 15, 12, 14);
            case MASTERPIECE -> Block.box(2, 0, 3, 14, 12, 13);
            case PEACE_BANNER -> net.minecraft.world.phys.shapes.Shapes.or(Block.box(7, 0, 7, 9, 16, 9),
                    Block.box(2, 4, 7, 14, 15, 9));
            default -> net.minecraft.world.phys.shapes.Shapes.empty();
        };
        var block = new de.quest.content.block.StoryTrophyBlock(
                wallDecorProperties(key, loot, reward == de.quest.reward.StoryReward.CONCORD_WAYSTONE ? MapColor.STONE : MapColor.WOOD,
                        reward == de.quest.reward.StoryReward.CONCORD_WAYSTONE ? BlockSoundSets.STONE : BlockSoundSets.WOOD), standing, shape);
        return Registry.register(BuiltInRegistries.BLOCK, id, block);
    }

    private static BlockBehaviour.Properties wallDecorProperties(ResourceKey<Block> blockKey,
                                                                 ResourceKey<LootTable> lootKey,
                                                                 MapColor mapColor,
                                                                 ResourceKey<BlockSoundSet> sound) {
        return BlockBehaviour.Properties.of()
                .setId(blockKey)
                .overrideLootTable(Optional.of(lootKey))
                .mapColor(mapColor)
                .sound(sound)
                .strength(1.0f)
                .noOcclusion()
                .noCollision();
    }
}
