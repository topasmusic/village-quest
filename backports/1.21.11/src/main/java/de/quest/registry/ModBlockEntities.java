package de.quest.registry;

import de.quest.VillageQuest;
import de.quest.content.block.GuildWayshrineBlockEntity;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
    public static BlockEntityType<GuildWayshrineBlockEntity> GUILD_WAYSHRINE;
    public static BlockEntityType<de.quest.content.block.KingdomAnchorBlockEntity> KINGDOM_ANCHOR;
    public static BlockEntityType<de.quest.content.block.StoryTrophyBlock.Memory> STORY_TROPHY;

    private ModBlockEntities() {}

    public static void register() {
        STORY_TROPHY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(VillageQuest.MOD_ID, "story_trophy"),
                net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder.create(
                        de.quest.content.block.StoryTrophyBlock.Memory::new, ModBlocks.trophyBlocks().toArray(net.minecraft.world.level.block.Block[]::new)).build());
        GUILD_WAYSHRINE = Registry.register(
                BuiltInRegistries.BLOCK_ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(VillageQuest.MOD_ID, "guild_wayshrine"),
                net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder.create(GuildWayshrineBlockEntity::new, ModBlocks.GUILD_WAYSHRINE).build()
        );
        KINGDOM_ANCHOR = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(VillageQuest.MOD_ID, "kingdom_anchor"),
                net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder.create(de.quest.content.block.KingdomAnchorBlockEntity::new,
                        ModBlocks.COUNCIL_SEAT, ModBlocks.INN_BARREL, ModBlocks.MARKET_DESK, ModBlocks.STOREHOUSE_ANCHOR).build());
        VillageQuest.LOGGER.info("Registered block entities");
    }
}
