package de.quest.content.story;

import de.quest.quest.EncounterEntityLifecycle;

import de.quest.entity.CaravanMerchantEntity;
import de.quest.entity.QuestMasterEntity;
import de.quest.entity.TraitorEntity;
import de.quest.quest.DifficultyObjectiveMode;
import de.quest.quest.DifficultyObjectiveState;
import de.quest.quest.daily.DailyQuestService;
import de.quest.quest.story.StoryArcType;
import de.quest.quest.story.StoryQuestKeys;
import de.quest.quest.story.StoryQuestService;
import de.quest.quest.special.SurveyorCompassQuestService;
import de.quest.registry.ModEntities;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.level.levelgen.Heightmap;

public final class EmptyCaravanStoryService {
    public static final int CLUE_TARGET = 3;
    public static final int WITNESS_TARGET = 3;
    public static final int BAIT_SCHEDULED = 1;
    public static final int BAIT_ACTIVE = 2;
    public static final int BAIT_WON = 3;
    public static final int PEACEFUL_CHECKPOINT_TARGET = 3;
    static final int PEACEFUL_SUPPLY_BREAD = 12;
    static final int PEACEFUL_SUPPLY_PLANKS = 16;

    private static final int MIN_TARGET_DISTANCE = 88;
    private static final int MAX_TARGET_DISTANCE = 150;
    private static final int TARGET_TRIGGER_RADIUS = 10;
    private static final String TAG_BAIT = "vq_empty_caravan_bait";
    private static final String TAG_ATTACKER = "vq_empty_caravan_attacker";
    private static final String TAG_OWNER_PREFIX = "vq_empty_caravan_owner_";
    private static final Map<UUID, BaitRuntime> ACTIVE_BAITS = new HashMap<>();

    private EmptyCaravanStoryService() {}

    public static boolean ambientConflict(ServerLevel world,BlockPos position) {
        return ACTIVE_BAITS.values().stream().flatMap(r -> r.allIds().stream()).map(world::getEntity)
                .anyMatch(e -> e!=null && e.blockPosition().distSqr(position)<=64*64);
    }

    public static void onServerTick(MinecraftServer server) {
        if (server == null || server.overworld().getGameTime() % 10L != 0L) {
            return;
        }
        ServerLevel world = server.overworld();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID playerId = player.getUUID();
            if (StoryQuestService.activeArcType(world, playerId) != StoryArcType.THE_EMPTY_CARAVAN) {
                cleanupPlayer(world, playerId);
                continue;
            }
            if (player.level() != world) continue;
            int chapter = StoryQuestService.chapterIndex(world, playerId, StoryArcType.THE_EMPTY_CARAVAN);
            if (chapter == 0) {
                tickEmptySite(world, player);
            } else if (chapter == 1) {
                tickClueTrail(world, player);
            } else if (chapter == 4) {
                tickBait(world, player);
            } else {
                cleanupPlayer(world, playerId);
            }
        }
    }

    public static void resetRuntimeState() {
        ACTIVE_BAITS.clear();
    }

    public static void despawnAll(ServerLevel world) {
        if (world != null) {
            for (BaitRuntime runtime : ACTIVE_BAITS.values()) {
                discardEntities(world, runtime);
            }
            for (Entity entity : allEntities(world)) {
                if (entity.entityTags().contains(TAG_BAIT) || entity.entityTags().contains(TAG_ATTACKER)) {
                    entity.discard();
                }
            }
        }
        resetRuntimeState();
    }

    public static void beginEmptySite(ServerLevel world, ServerPlayer player) {
        scheduleTarget(world, player, "message.village-quest.story.the_empty_caravan.target.empty_site");
    }

    public static void beginClueTrail(ServerLevel world, ServerPlayer player) {
        scheduleTarget(world, player, "message.village-quest.story.the_empty_caravan.target.clue");
    }

    public static boolean chooseApproach(ServerLevel world,
                                         ServerPlayer player,
                                         Entity entity,
                                         ItemStack inHand) {
        if (world == null
                || player == null
                || !(entity instanceof QuestMasterEntity)
                || inHand == null
                || StoryQuestService.activeArcType(world, player.getUUID()) != StoryArcType.THE_EMPTY_CARAVAN
                || StoryQuestService.chapterIndex(world, player.getUUID(), StoryArcType.THE_EMPTY_CARAVAN) != 4) {
            return false;
        }
        if (player.level() != world || world != world.getServer().overworld()
                || StoryQuestService.getQuestInt(world, player.getUUID(), StoryQuestKeys.EMPTY_CARAVAN_BAIT_STATE) != 0) return false;
        boolean amnesty = inHand.getItem() instanceof BannerItem;
        boolean justice = inHand.is(Items.IRON_SWORD);
        if (!amnesty && !justice) {
            return false;
        }
        UUID playerId = player.getUUID();
        StoryQuestService.setQuestIntQuietly(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_OBJECTIVE_MODE,
                DifficultyObjectiveMode.forDifficulty(world.getDifficulty()).serializedId());
        StoryQuestService.setStoryFlag(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_CHOICE_AMNESTY, amnesty);
        StoryQuestService.setStoryFlag(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_CHOICE_JUSTICE, justice);
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_BAIT_STATE, BAIT_SCHEDULED);
        scheduleTarget(world, player, "message.village-quest.story.the_empty_caravan.target.bait");
        player.sendSystemMessage(Component.translatable(amnesty
                ? "message.village-quest.story.the_empty_caravan.choice.amnesty"
                : "message.village-quest.story.the_empty_caravan.choice.justice").withStyle(ChatFormatting.GOLD), false);
        return true;
    }

    public static BlockPos currentTarget(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null
                || StoryQuestService.activeArcType(world, playerId) != StoryArcType.THE_EMPTY_CARAVAN) {
            return null;
        }
        int x = StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_TARGET_X);
        int z = StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_TARGET_Z);
        if (x == 0 && z == 0) {
            return null;
        }
        int y = world.hasChunk(x >> 4, z >> 4) ? world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : world.getSeaLevel();
        return new BlockPos(x, y, z);
    }

    public static Component currentTargetLabel(ServerLevel world, UUID playerId) {
        if (currentTarget(world, playerId) == null) {
            return null;
        }
        int chapter = StoryQuestService.chapterIndex(world, playerId, StoryArcType.THE_EMPTY_CARAVAN);
        return Component.translatable(switch (chapter) {
            case 0 -> "text.village-quest.special.surveyor_compass.mode.empty_caravan";
            case 1 -> "text.village-quest.special.surveyor_compass.mode.forged_trail";
            case 4 -> "text.village-quest.special.surveyor_compass.mode.bait_caravan";
            default -> "text.village-quest.special.surveyor_compass.mode.empty_caravan";
        });
    }

    private static void tickEmptySite(ServerLevel world, ServerPlayer player) {
        UUID playerId = player.getUUID();
        if (StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_SITE_FOUND) > 0) {
            return;
        }
        ensureTarget(world, player, "message.village-quest.story.the_empty_caravan.target.empty_site");
        BlockPos target = currentTarget(world, playerId);
        if (!isNear(player, target, TARGET_TRIGGER_RADIUS)) {
            return;
        }
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_SITE_FOUND, 1);
        world.sendParticles(ParticleTypes.SMOKE, target.getX() + 0.5, target.getY() + 0.8, target.getZ() + 0.5,
                18, 2.5, 0.5, 2.5, 0.02);
        SoundEvents.CHAIN.breakSound().ifPresent(sound ->
                world.playSound(null, target, sound, SoundSource.PLAYERS, 0.7f, 0.8f));
        player.sendSystemMessage(Component.translatable("message.village-quest.story.the_empty_caravan.site_found")
                .withStyle(ChatFormatting.GOLD), false);
        StoryQuestService.completeIfEligible(world, player);
    }

    private static void tickClueTrail(ServerLevel world, ServerPlayer player) {
        UUID playerId = player.getUUID();
        int clues = StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_CLUES);
        if (clues >= CLUE_TARGET) {
            return;
        }
        ensureTarget(world, player, "message.village-quest.story.the_empty_caravan.target.clue");
        BlockPos target = currentTarget(world, playerId);
        if (!isNear(player, target, 7)) {
            return;
        }
        clues++;
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_CLUES, clues);
        world.sendParticles(ParticleTypes.WAX_OFF, target.getX() + 0.5, target.getY() + 0.4, target.getZ() + 0.5,
                12, 1.2, 0.2, 1.2, 0.02);
        world.playSound(null, target, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 0.95f + clues * 0.08f);
        player.sendSystemMessage(Component.translatable("message.village-quest.story.the_empty_caravan.clue_found",
                clues, CLUE_TARGET).withStyle(ChatFormatting.GREEN), false);
        if (clues < CLUE_TARGET) {
            scheduleTarget(world, player, "message.village-quest.story.the_empty_caravan.target.clue");
        }
        StoryQuestService.completeIfEligible(world, player);
    }

    private static void tickBait(ServerLevel world, ServerPlayer player) {
        UUID playerId = player.getUUID();
        DifficultyObjectiveState.Transition transition = DifficultyObjectiveState.transition(
                StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_OBJECTIVE_MODE),
                world.getDifficulty());
        if (transition.initialized()) {
            StoryQuestService.setQuestIntQuietly(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_OBJECTIVE_MODE,
                    transition.persistedValue());
        } else if (transition.switched()) {
            cleanupPlayer(world, playerId);
            StoryQuestService.setQuestIntQuietly(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_BAIT_STATE, 0);
            StoryQuestService.setQuestIntQuietly(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_PEACEFUL_CHECKPOINTS, 0);
            StoryQuestService.setStoryFlag(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_PEACEFUL_SUPPLIES, false);
            StoryQuestService.setStoryFlag(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_CHOICE_AMNESTY, false);
            StoryQuestService.setStoryFlag(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_CHOICE_JUSTICE, false);
            clearTarget(world, playerId);
            StoryQuestService.setQuestIntQuietly(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_OBJECTIVE_MODE,
                    transition.persistedValue());
            player.sendSystemMessage(Component.translatable(
                    "message.village-quest.difficulty_objective.switched",
                    Component.translatable(transition.mode() == DifficultyObjectiveMode.PEACEFUL
                            ? "message.village-quest.difficulty_objective.mode.peaceful"
                            : "message.village-quest.difficulty_objective.mode.combat")
            ).withStyle(ChatFormatting.GOLD), false);
            return;
        }
        int state = StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_BAIT_STATE);
        if (state == BAIT_WON || state == 0) {
            return;
        }
        if (transition.mode() == DifficultyObjectiveMode.PEACEFUL) {
            tickPeacefulBait(world, player, state);
            return;
        }
        if (state == BAIT_ACTIVE && !ACTIVE_BAITS.containsKey(playerId)) {
            StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_BAIT_STATE, BAIT_SCHEDULED);
            state = BAIT_SCHEDULED;
        }
        ensureTarget(world, player, "message.village-quest.story.the_empty_caravan.target.bait");
        BlockPos target = currentTarget(world, playerId);
        if (state == BAIT_SCHEDULED && isNear(player, target, 22)) {
            BaitRuntime runtime = spawnBait(world, player, target);
            if (runtime != null) {
                ACTIVE_BAITS.put(playerId, runtime);
                StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_BAIT_STATE, BAIT_ACTIVE);
                player.sendSystemMessage(Component.translatable("message.village-quest.story.the_empty_caravan.bait_sprung")
                        .withStyle(ChatFormatting.RED), false);
                world.playSound(null, target, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 0.8f, 1.1f);
            }
            return;
        }
        BaitRuntime runtime = ACTIVE_BAITS.get(playerId);
        if (runtime == null) {
            return;
        }
        runtime.attackerIds.removeIf(id -> {
            Entity entity = findEntity(world, id);
            boolean defeated = EncounterEntityLifecycle.defeated(id, entity);
            if (defeated) EncounterEntityLifecycle.forget(id);
            return defeated;
        });
        if (runtime.attackerIds.stream().anyMatch(id -> EncounterEntityLifecycle.terminated(id))) {
            cleanupPlayer(world, playerId);
            StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_BAIT_STATE, BAIT_SCHEDULED);
            return;
        }
        if (runtime.attackerIds.isEmpty()) {
            discardEntities(world, runtime);
            ACTIVE_BAITS.remove(playerId);
            StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_BAIT_STATE, BAIT_WON);
            player.sendSystemMessage(Component.translatable("message.village-quest.story.the_empty_caravan.bait_won")
                    .withStyle(ChatFormatting.GREEN), false);
            StoryQuestService.completeIfEligible(world, player);
        }
    }

    private static void tickPeacefulBait(ServerLevel world, ServerPlayer player, int state) {
        UUID playerId = player.getUUID();
        if (state != BAIT_SCHEDULED) {
            StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_BAIT_STATE, BAIT_SCHEDULED);
        }
        ensureTarget(world, player, "message.village-quest.story.the_empty_caravan.target.bait");
        BlockPos target = currentTarget(world, playerId);
        if (!isNear(player, target, 12)) {
            return;
        }
        boolean supplies = StoryQuestService.hasStoryFlag(
                world, playerId, StoryQuestKeys.EMPTY_CARAVAN_PEACEFUL_SUPPLIES);
        if (!supplies) {
            if (DailyQuestService.countInventoryItem(player, Items.BREAD) < PEACEFUL_SUPPLY_BREAD
                    || DailyQuestService.countInventoryItem(player, Items.OAK_PLANKS) < PEACEFUL_SUPPLY_PLANKS) {
                player.sendSystemMessage(Component.translatable(
                        "message.village-quest.story.the_empty_caravan.peaceful.supplies_required",
                        PEACEFUL_SUPPLY_BREAD,
                        PEACEFUL_SUPPLY_PLANKS
                ).withStyle(ChatFormatting.YELLOW), true);
                return;
            }
            if (!DailyQuestService.consumeInventoryItem(player, Items.BREAD, PEACEFUL_SUPPLY_BREAD)
                    || !DailyQuestService.consumeInventoryItem(player, Items.OAK_PLANKS, PEACEFUL_SUPPLY_PLANKS)) {
                return;
            }
            supplies = true;
            StoryQuestService.setStoryFlag(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_PEACEFUL_SUPPLIES, true);
        }
        int checkpoints = Math.min(
                PEACEFUL_CHECKPOINT_TARGET,
                StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_PEACEFUL_CHECKPOINTS) + 1);
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_PEACEFUL_CHECKPOINTS, checkpoints);
        if (PeacefulEscortProgress.complete(checkpoints, PEACEFUL_CHECKPOINT_TARGET, supplies)) {
            StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_BAIT_STATE, BAIT_WON);
            clearTarget(world, playerId);
            player.sendSystemMessage(Component.translatable(
                    "message.village-quest.story.the_empty_caravan.peaceful.completed"
            ).withStyle(ChatFormatting.GREEN), false);
            StoryQuestService.completeIfEligible(world, player);
            return;
        }
        scheduleTarget(world, player, "message.village-quest.story.the_empty_caravan.target.bait");
        player.sendSystemMessage(Component.translatable(
                "message.village-quest.story.the_empty_caravan.peaceful.checkpoint",
                checkpoints,
                PEACEFUL_CHECKPOINT_TARGET
        ).withStyle(ChatFormatting.GOLD), false);
    }

    private static BaitRuntime spawnBait(ServerLevel world, ServerPlayer player, BlockPos target) {
        BaitRuntime runtime = new BaitRuntime();
        for (int i = 0; i < 3; i++) {
            BlockPos spawn = safeSurface(world, target.getX() + i * 2 - 2, target.getZ());
            if (spawn == null) {
                continue;
            }
            CaravanMerchantEntity merchant = new CaravanMerchantEntity(ModEntities.CARAVAN_MERCHANT, world);
            merchant.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
            merchant.setDespawnTicks(20 * 60 * 10);
            merchant.refreshEncounterControl(i == 0);
            merchant.setCustomName(Component.translatable("entity.village-quest.bait_caravan_merchant"));
            merchant.addTag(TAG_BAIT);
            merchant.addTag(ownerTag(player.getUUID()));
            if (EncounterEntityLifecycle.spawn(world, merchant)) {
                runtime.merchantIds.add(merchant.getUUID());
            }
        }
        boolean amnesty = StoryQuestService.hasStoryFlag(world, player.getUUID(), StoryQuestKeys.EMPTY_CARAVAN_CHOICE_AMNESTY);
        int attackerCount = amnesty ? 3 : 5;
        for (int i = 0; i < attackerCount; i++) {
            double angle = Math.PI * 2.0 * i / attackerCount;
            BlockPos spawn = safeSurface(world,
                    target.getX() + (int) Math.round(Math.cos(angle) * 9.0),
                    target.getZ() + (int) Math.round(Math.sin(angle) * 9.0));
            if (spawn == null) {
                continue;
            }
            TraitorEntity traitor = new TraitorEntity(ModEntities.TRAITOR, world);
            traitor.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
            traitor.addTag(TAG_ATTACKER);
            traitor.addTag(ownerTag(player.getUUID()));
            if (EncounterEntityLifecycle.spawn(world, traitor)) {
                traitor.setTarget(player);
                runtime.attackerIds.add(traitor.getUUID());
            }
        }
        if (runtime.attackerIds.isEmpty()) {
            discardEntities(world, runtime);
            return null;
        }
        return runtime;
    }

    private static void ensureTarget(ServerLevel world, ServerPlayer player, String messageKey) {
        if (currentTarget(world, player.getUUID()) == null) {
            scheduleTarget(world, player, messageKey);
        }
    }

    private static void scheduleTarget(ServerLevel world, ServerPlayer player, String messageKey) {
        if (world == null || player == null || player.level() != world || world != world.getServer().overworld()) return;
        BlockPos target = findTarget(world, player.blockPosition());
        StoryQuestService.setQuestInt(world, player.getUUID(), StoryQuestKeys.EMPTY_CARAVAN_TARGET_X, target.getX());
        StoryQuestService.setQuestInt(world, player.getUUID(), StoryQuestKeys.EMPTY_CARAVAN_TARGET_Z, target.getZ());
        SurveyorCompassQuestService.selectEmptyCaravanMode(world, player.getUUID());
        player.sendSystemMessage(Component.translatable(messageKey).withStyle(ChatFormatting.YELLOW), false);
    }

    private static void clearTarget(ServerLevel world, UUID playerId) {
        StoryQuestService.setQuestIntQuietly(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_TARGET_X, 0);
        StoryQuestService.setQuestIntQuietly(world, playerId, StoryQuestKeys.EMPTY_CARAVAN_TARGET_Z, 0);
    }

    private static BlockPos findTarget(ServerLevel world, BlockPos origin) {
        for (int attempt = 0; attempt < 20; attempt++) {
            double angle = world.getRandom().nextDouble() * Math.PI * 2.0;
            int distance = world.getRandom().nextInt(MIN_TARGET_DISTANCE, MAX_TARGET_DISTANCE + 1);
            int x = origin.getX() + (int) Math.round(Math.cos(angle) * distance);
            int z = origin.getZ() + (int) Math.round(Math.sin(angle) * distance);
            BlockPos surface = safeSurface(world, x, z);
            if (surface != null && world.getWorldBorder().isWithinBounds(surface)) {
                return surface;
            }
        }
        int x = origin.getX() + MIN_TARGET_DISTANCE;
        int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, origin.getZ());
        return new BlockPos(x, y, origin.getZ());
    }

    private static BlockPos safeSurface(ServerLevel world, int x, int z) {
        int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos feet = new BlockPos(x, y, z);
        if (!world.getBlockState(feet).isAir()) {
            feet = feet.above();
        }
        BlockPos below = feet.below();
        if (!world.getBlockState(feet).isAir()
                || !world.getBlockState(feet.above()).isAir()
                || world.getBlockState(below).isAir()
                || !world.getBlockState(below).getFluidState().isEmpty()) {
            return null;
        }
        return feet;
    }

    private static boolean isNear(ServerPlayer player, BlockPos target, int radius) {
        return player != null && target != null && player.level() == player.level().getServer().overworld()
                && player.level().hasChunkAt(target) && player.blockPosition().distSqr(target) <= radius * (double) radius;
    }

    public static void cleanupPlayer(ServerLevel world, UUID playerId) {
        BaitRuntime runtime = ACTIVE_BAITS.remove(playerId);
        if (runtime != null) {
            discardEntities(world, runtime);
        }
    }

    private static void discardEntities(ServerLevel world, BaitRuntime runtime) {
        for (UUID id : runtime.allIds()) {
            EncounterEntityLifecycle.forget(id);
            Entity entity = findEntity(world, id);
            if (entity != null) {
                entity.discard();
            }
        }
    }

    private static Entity findEntity(ServerLevel world, UUID entityId) {
        return world == null || entityId == null ? null : world.getEntity(entityId);
    }

    private static List<Entity> allEntities(ServerLevel world) {
        List<Entity> entities = new ArrayList<>();
        if (world != null) {
            for (Entity entity : world.getAllEntities()) {
                entities.add(entity);
            }
        }
        return entities;
    }

    private static String ownerTag(UUID playerId) {
        return TAG_OWNER_PREFIX + playerId;
    }

    private static final class BaitRuntime {
        private final List<UUID> merchantIds = new ArrayList<>();
        private final List<UUID> attackerIds = new ArrayList<>();

        private List<UUID> allIds() {
            List<UUID> ids = new ArrayList<>(merchantIds);
            ids.addAll(attackerIds);
            return ids;
        }
    }
}
