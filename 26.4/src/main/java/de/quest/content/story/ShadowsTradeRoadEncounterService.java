package de.quest.content.story;

import de.quest.quest.EncounterEntityLifecycle;

import net.minecraft.util.Prediction;
import de.quest.archive.GuildArchiveService;
import de.quest.archive.GuildArchiveService.ArchiveItem;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.config.VillageQuestServerConfig;
import de.quest.entity.CaravanMerchantEntity;
import de.quest.entity.TraitorEntity;
import de.quest.pilgrim.PilgrimContractService;
import de.quest.party.QuestPartyService;
import de.quest.quest.QuestBookHelper;
import de.quest.quest.QuestTrackerService;
import de.quest.quest.DifficultyObjectiveMode;
import de.quest.quest.DifficultyObjectiveState;
import de.quest.quest.daily.DailyQuestService;
import de.quest.quest.special.SurveyorCompassQuestService;
import de.quest.quest.story.StoryArcType;
import de.quest.quest.story.StoryQuestKeys;
import de.quest.quest.story.StoryQuestService;
import de.quest.quest.story.VillageProjectService;
import de.quest.quest.story.VillageProjectType;
import de.quest.questmaster.QuestMasterUiService;
import de.quest.registry.ModEntities;
import de.quest.registry.ModItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.Registry;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.BossEvent;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.Level;
import net.minecraft.world.Difficulty;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class ShadowsTradeRoadEncounterService {
    public static final int RUMOR_UNLOCK_TARGET = 3;
    public static final int RESCUE_KIND_FIRST_SIGNAL = 1;
    public static final int RESCUE_KIND_HOLDING = 2;
    public static final int RESCUE_KIND_FINAL = 3;
    public static final int HOME_VILLAGER_TARGET = 6;
    public static final int REMOTE_VILLAGE_TARGET = 4;
    public static final int REMOTE_VILLAGER_TARGET = 2;
    public static final int HOLDING_TARGET_WINS = 2;

    private static final TagKey<Structure> ROADMARK_VILLAGES =
            TagKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath("village-quest", "roadmark_villages"));
    private static final int VILLAGE_DETECTION_MARGIN = 16;

    private static final int MIN_RESCUE_DISTANCE = 320;
    private static final int MAX_RESCUE_DISTANCE = 500;
    private static final int MAX_SPAWN_ATTEMPTS = 48;
    private static final int TRIGGER_RADIUS = 24;
    private static final int HOSTILE_SPAWN_MIN_RADIUS = 16;
    private static final int HOSTILE_SPAWN_MAX_RADIUS = 26;
    private static final int HOSTILE_LEASH_RADIUS = 45;
    private static final int HOSTILE_MAX_Y_DELTA = 14;
    private static final int LAST_HOSTILE_MARK_THRESHOLD = 2;
    private static final int LAST_HOSTILE_MARK_DELAY_TICKS = 20 * 25;
    private static final int LAST_HOSTILE_MARK_REPEAT_TICKS = 20 * 12;
    private static final int LAST_HOSTILE_MARK_DURATION_TICKS = 20 * 14;
    private static final int HOSTILE_SPAWN_GLOW_TICKS = 20 * 5;
    private static final int MERCHANT_RETREAT_TRIGGER_RADIUS = 7;
    private static final int MERCHANT_RETURN_RADIUS = 10;
    private static final int MERCHANT_MAX_RADIUS = 22;
    private static final int MERCHANT_RETREAT_DISTANCE = 9;
    private static final int MERCHANT_SPAWN_MIN_RADIUS = 3;
    private static final int MERCHANT_SPAWN_MAX_RADIUS = 9;
    private static final int MERCHANT_SPAWN_MIN_DISTANCE = 3;
    private static final int ENCOUNTER_MAX_VERTICAL_DELTA = 3;
    private static final int ENCOUNTER_FOOTPRINT_RADIUS = 8;
    private static final int ENCOUNTER_MIN_LEVEL_SAMPLES = 50;
    private static final int[] MERCHANT_SPAWN_RADII = {3, 5, 7, 9, 12, 16, 20};
    private static final int MERCHANT_SPAWN_ANGLE_STEPS = 16;
    private static final int FAILED_SITE_RELOCATION_MIN_RADIUS = 12;
    private static final int FAILED_SITE_RELOCATION_MAX_RADIUS = 48;
    private static final double MERCHANT_RETREAT_SPEED = 1.0D;
    private static final double MERCHANT_RETURN_SPEED = 0.78D;
    private static final int AGGRO_TICKS = 20 * 7;
    private static final int NEXT_WAVE_DELAY_TICKS = 40;
    private static final int WAVE_PULSE_DELAY_TICKS = 20 * 3;
    private static final int WAVE_PULSE_SIZE = 2;
    private static final int COURIER_DESPAWN_TICKS = 20 * 60 * 5;
    private static final int SURVIVOR_DESPAWN_TICKS = 20 * 45;
    static final int PEACEFUL_SUPPLY_BREAD = 8;
    static final int PEACEFUL_ESCORT_CHECKPOINTS = 3;
    static final int PEACEFUL_FINAL_CHECKPOINTS = 4;
    private static final String TAG_CARAVAN = "vq_trade_road_caravan";
    private static final String TAG_TRAITOR = "vq_trade_road_traitor";
    private static final String TAG_HOSTILE = "vq_trade_road_hostile";

    private static final ConcurrentMap<UUID, ActiveEncounter> ACTIVE = new ConcurrentHashMap<>();
    private static final ConcurrentMap<UUID, UUID> LETTER_COURIERS = new ConcurrentHashMap<>();
    private static final ConcurrentMap<UUID, Long> COURIER_MISSING_SINCE = new ConcurrentHashMap<>();

    private ShadowsTradeRoadEncounterService() {}

    public record VillageMarker(String key, int centerX, int centerZ,
                                int minX, int maxX, int minZ, int maxZ,
                                List<de.quest.village.GuildCornerCandidateSearch.StructureFootprint> pieces,
                                List<de.quest.village.GuildCornerCandidateSearch.StructureFootprint> buildings,
                                List<de.quest.village.GuildCornerCandidateSearch.StructureFootprint> roads) {
        public VillageMarker {
            pieces = pieces == null ? List.of() : List.copyOf(pieces);
            buildings = buildings == null ? List.of() : List.copyOf(buildings);
            roads = roads == null ? List.of() : List.copyOf(roads);
        }
        public VillageMarker(String key, int centerX, int centerZ, int minX, int maxX, int minZ, int maxZ,
                             List<de.quest.village.GuildCornerCandidateSearch.StructureFootprint> pieces,
                             List<de.quest.village.GuildCornerCandidateSearch.StructureFootprint> buildings) {
            this(key, centerX, centerZ, minX, maxX, minZ, maxZ, pieces, buildings, List.of());
        }
        public VillageMarker(String key, int centerX, int centerZ, int minX, int maxX, int minZ, int maxZ,
                             List<de.quest.village.GuildCornerCandidateSearch.StructureFootprint> pieces) {
            this(key, centerX, centerZ, minX, maxX, minZ, maxZ, pieces, pieces);
        }
        public VillageMarker(String key, int centerX, int centerZ, int minX, int maxX, int minZ, int maxZ) {
            this(key, centerX, centerZ, minX, maxX, minZ, maxZ, List.of());
        }
    }
    public record DistressTarget(BlockPos pos, Component label) {}

    private record WaveSpec(int zombies, int skeletons, int spiders, int traitors) {}
    private enum HostileSpawnType {
        ZOMBIE,
        SKELETON,
        SPIDER,
        TRAITOR
    }
    private record EncounterSpec(int kind, int merchants, Component bossBarTitle, boolean finalConvoy, List<WaveSpec> waves) {}

    private static final class ActiveEncounter {
        private final UUID playerId;
        private final EncounterSpec spec;
        private final BlockPos anchorPos;
        private final ServerBossEvent bossBar;
        private final List<UUID> merchantIds = new ArrayList<>();
        private final List<UUID> guardMerchantIds = new ArrayList<>();
        private final List<UUID> hostileIds = new ArrayList<>();
        private final List<HostileSpawnType> pendingSpawns = new ArrayList<>();
        private final Map<UUID, Integer> aggroTicks = new HashMap<>();
        private final List<BlockPos> peacefulCheckpoints = new ArrayList<>();
        private int waveIndex;
        private int nextWaveDelayTicks;
        private int wavePulseDelayTicks;
        private int lastHostileMarkDelayTicks = LAST_HOSTILE_MARK_DELAY_TICKS;
        private int peacefulCheckpointIndex;
        private boolean peacefulSuppliesDelivered;

        private ActiveEncounter(UUID playerId, EncounterSpec spec, BlockPos anchorPos) {
            this.playerId = playerId;
            this.spec = spec;
            this.anchorPos = anchorPos;
            this.bossBar = new ServerBossEvent(UUID.randomUUID(), spec.bossBarTitle(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
            this.bossBar.setProgress(1.0f);
        }
    }

    /** Read-only active combat anchors; never creates a village, encounter or chunk. */
    public static boolean ambientConflict(BlockPos position) {
        return ACTIVE.values().stream().anyMatch(e -> !e.spec.waves().isEmpty() && e.anchorPos.distSqr(position)<=64*64);
    }

    private static final EncounterSpec FIRST_SIGNAL_SPEC = new EncounterSpec(
            RESCUE_KIND_FIRST_SIGNAL,
            3,
            Component.translatable("bossbar.village-quest.shadows.first_signal"),
            false,
            List.of(
                    new WaveSpec(4, 1, 1, 0),
                    new WaveSpec(5, 3, 2, 0)
            )
    );
    private static final EncounterSpec HOLDING_SPEC = new EncounterSpec(
            RESCUE_KIND_HOLDING,
            3,
            Component.translatable("bossbar.village-quest.shadows.holding"),
            false,
            List.of(
                    new WaveSpec(4, 2, 2, 0),
                    new WaveSpec(5, 3, 2, 0),
                    new WaveSpec(5, 3, 2, 0)
            )
    );
    private static final EncounterSpec FINAL_SPEC = new EncounterSpec(
            RESCUE_KIND_FINAL,
            6,
            Component.translatable("bossbar.village-quest.shadows.final_convoy"),
            true,
            List.of(
                    new WaveSpec(5, 3, 2, 0),
                    new WaveSpec(6, 4, 3, 0),
                    new WaveSpec(8, 4, 3, 0),
                    new WaveSpec(0, 0, 0, 3)
            )
    );

    private static EncounterSpec encounterSpec(int kind) {
        return switch (kind) {
            case RESCUE_KIND_FIRST_SIGNAL -> FIRST_SIGNAL_SPEC;
            case RESCUE_KIND_HOLDING -> HOLDING_SPEC;
            case RESCUE_KIND_FINAL -> FINAL_SPEC;
            default -> null;
        };
    }

    public static void resetRuntimeState() {
        ACTIVE.values().forEach(encounter -> encounter.bossBar.removeAllPlayers());
        ACTIVE.clear();
        LETTER_COURIERS.values().forEach(EncounterEntityLifecycle::forget);
        LETTER_COURIERS.clear();
        COURIER_MISSING_SINCE.clear();
    }

    public static int despawnAll(ServerLevel world) {
        if (world == null) {
            return 0;
        }
        int removed = 0;
        List<Entity> targets = new ArrayList<>();
        for (Entity entity : world.getAllEntities()) {
            if (!entity.isAlive()) {
                continue;
            }
            if (entity.entityTags().contains(TAG_CARAVAN)
                    || entity.entityTags().contains(TAG_TRAITOR)
                    || entity.entityTags().contains(TAG_HOSTILE)) {
                targets.add(entity);
            }
        }
        for (Entity entity : targets) {
            entity.discard();
            removed++;
        }
        resetRuntimeState();
        return removed;
    }

    public static boolean hasUnlockPrerequisites(ServerLevel world, UUID playerId) {
        return world != null && playerId != null && unlockRequirements(world, playerId).stream()
                .allMatch(de.quest.quest.ProgressionRequirement::satisfied);
    }

    static List<de.quest.quest.ProgressionRequirement> unlockRequirements(ServerLevel world, UUID playerId) {
        boolean bell = world != null && playerId != null
                && VillageProjectService.isUnlocked(world, playerId, VillageProjectType.WATCH_BELL);
        int rumors = world == null || playerId == null ? 0 : completedRumorCount(world, playerId);
        return List.of(new de.quest.quest.ProgressionRequirement(bell, de.quest.quest.JourneyView.text("require.watch_bell"),
                        de.quest.quest.JourneyView.text("next.watch_bell")),
                new de.quest.quest.ProgressionRequirement(rumors >= RUMOR_UNLOCK_TARGET,
                        de.quest.quest.JourneyView.text("require.rumors", rumors, RUMOR_UNLOCK_TARGET),
                        de.quest.quest.JourneyView.text("repeatable_info.pilgrim")));
    }

    public static int completedRumorCount(ServerLevel world, UUID playerId) {
        return PilgrimContractService.completedCombatContractCount(world, playerId);
    }

    public static boolean hasCompass(ServerPlayer player) {
        if (player == null || ModItems.SURVEYORS_COMPASS == null) {
            return false;
        }
        ServerLevel world = (ServerLevel) player.level();
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            if (GuildArchiveService.isValidOwnedStack(world, player,
                    player.getInventory().getItem(slot), ArchiveItem.SURVEYORS_COMPASS)) {
                return true;
            }
        }
        return GuildArchiveService.isValidOwnedStack(world, player,
                player.getOffhandItem(), ArchiveItem.SURVEYORS_COMPASS);
    }

    public static VillageMarker currentVillage(ServerLevel world, BlockPos pos) {
        if (world == null || pos == null || world.dimension() != Level.OVERWORLD) {
            return null;
        }
        var kingdoms = de.quest.kingdom.LivingKingdomsState.get(world.getServer());
        String dimension = world.dimension().identifier().toString();
        if (kingdoms.isAmbiguousAt(dimension, pos)) return null;
        VillageMarker registered = de.quest.kingdom.KingdomVillageService.current(kingdoms, dimension, pos);
        if (registered != null && kingdoms.byLegacy(new de.quest.village.VillageLifeState.VillageKey(
                dimension, registered.centerX(), registered.centerZ())).orElseThrow().origin()
                == de.quest.kingdom.LivingKingdomsState.Origin.CUSTOM) return registered;
        StructureStart start = world.structureManager().getStructureWithPieceAt(pos, ROADMARK_VILLAGES);
        if (start != null && !start.getPieces().isEmpty()) {
            return villageMarker(start);
        }

        // A village is usually much less solid than its structure footprint: paths,
        // squares, and large CTOV districts can all sit between individual pieces.
        // Search only already-loaded neighboring chunks for a referenced village whose
        // full horizontal bounds are close to the player. This broadens interaction
        // without accepting arbitrary villager groups or loading remote terrain.
        Registry<Structure> structures = world.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        ChunkPos playerChunk = ChunkPos.containing(pos);
        int chunkRadius = (VILLAGE_DETECTION_MARGIN + 15) / 16;
        StructureStart nearest = null;
        long nearestDistanceSqr = Long.MAX_VALUE;
        for (int chunkX = playerChunk.x() - chunkRadius; chunkX <= playerChunk.x() + chunkRadius; chunkX++) {
            for (int chunkZ = playerChunk.z() - chunkRadius; chunkZ <= playerChunk.z() + chunkRadius; chunkZ++) {
                if (!world.hasChunk(chunkX, chunkZ)) {
                    continue;
                }
                for (StructureStart candidate : world.structureManager().startsForStructure(
                        chunkX, chunkZ,
                        structure -> structures.wrapAsHolder(structure).is(ROADMARK_VILLAGES))) {
                    if (candidate == null || candidate.getPieces().isEmpty()) {
                        continue;
                    }
                    BoundingBox box = candidate.getBoundingBox();
                    long dx = distanceToRange(pos.getX(), box.minX(), box.maxX());
                    long dz = distanceToRange(pos.getZ(), box.minZ(), box.maxZ());
                    long distanceSqr = dx * dx + dz * dz;
                    if (distanceSqr <= (long) VILLAGE_DETECTION_MARGIN * VILLAGE_DETECTION_MARGIN
                            && distanceSqr < nearestDistanceSqr) {
                        nearest = candidate;
                        nearestDistanceSqr = distanceSqr;
                    }
                }
            }
        }
        return nearest == null ? registered : villageMarker(nearest);
    }

    private static VillageMarker villageMarker(StructureStart start) {
        BoundingBox box = start.getBoundingBox();
        int centerX = (box.minX() + box.maxX()) / 2;
        int centerZ = (box.minZ() + box.maxZ()) / 2;
        return new VillageMarker(centerX + "_" + centerZ, centerX, centerZ,
                box.minX(), box.maxX(), box.minZ(), box.maxZ(), start.getPieces().stream().map(piece -> {
                    BoundingBox footprint = piece.getBoundingBox();
                    return new de.quest.village.GuildCornerCandidateSearch.StructureFootprint(
                            footprint.minX(), footprint.maxX(), footprint.minZ(), footprint.maxZ());
                }).toList(), start.getPieces().stream()
                        .filter(piece -> piece instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece pool
                                && isVillageBuilding(pool.getElement()))
                        .map(piece -> {
                            BoundingBox footprint = piece.getBoundingBox();
                            return new de.quest.village.GuildCornerCandidateSearch.StructureFootprint(
                                    footprint.minX(), footprint.maxX(), footprint.minZ(), footprint.maxZ());
                        }).toList(),start.getPieces().stream()
                        .filter(piece -> piece instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece pool
                                && isVillageRoad(pool.getElement()))
                        .map(piece -> {
                            BoundingBox footprint=piece.getBoundingBox();
                            return new de.quest.village.GuildCornerCandidateSearch.StructureFootprint(
                                    footprint.minX(),footprint.maxX(),footprint.minZ(),footprint.maxZ());
                        }).toList());
    }

    static boolean isVillageRoad(net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement element) {
        if (element instanceof net.minecraft.world.level.levelgen.structure.pools.ListPoolElement list)
            return list.getElements().stream().anyMatch(ShadowsTradeRoadEncounterService::isVillageRoad);
        if (!(element instanceof net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement single)) return false;
        Identifier location = single.getTemplateLocation();
        if (location == null) return false;
        String path = location.getPath();
        return path.contains("/streets/") || path.contains("/street/") || path.contains("/roads/")
                || path.contains("/paths/") || path.contains("/town_centers/") || path.contains("/town_center/");
    }

    static boolean isVillageBuilding(net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement element) {
        if (element instanceof net.minecraft.world.level.levelgen.structure.pools.ListPoolElement list)
            return list.getElements().stream().anyMatch(ShadowsTradeRoadEncounterService::isVillageBuilding);
        if (!(element instanceof net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement single)) return false;
        Identifier location = single.getTemplateLocation();
        if (location == null) return false;
        String path = location.getPath();
        return path.contains("/houses/") || path.contains("/house/") || path.contains("/jobsite/");
    }

    private static int distanceToRange(int value, int min, int max) {
        if (value < min) {
            return min - value;
        }
        return value > max ? value - max : 0;
    }

    public static boolean hasHomeVillage(ServerLevel world, UUID playerId) {
        return playerId != null && (StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.SHADOWS_HOME_VILLAGERS) > 0
                || StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.SHADOWS_HOME_VILLAGE_X) != 0
                || StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.SHADOWS_HOME_VILLAGE_Z) != 0);
    }

    public static void bindHomeVillage(ServerLevel world, UUID playerId, VillageMarker village) {
        if (world == null || playerId == null || village == null) {
            return;
        }
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.SHADOWS_HOME_VILLAGE_X, village.centerX());
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.SHADOWS_HOME_VILLAGE_Z, village.centerZ());
    }

    public static boolean isHomeVillage(ServerLevel world, UUID playerId, VillageMarker village) {
        if (world == null || playerId == null || village == null || !hasHomeVillage(world, playerId)) {
            return false;
        }
        return StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.SHADOWS_HOME_VILLAGE_X) == village.centerX()
                && StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.SHADOWS_HOME_VILLAGE_Z) == village.centerZ();
    }

    public static boolean isDistressModeAvailable(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return false;
        }
        if (ACTIVE.containsKey(playerId)) {
            return true;
        }
        StoryArcType activeArc = StoryQuestService.activeArcType(world, playerId);
        if (activeArc != StoryArcType.SHADOWS_ON_THE_TRADE_ROAD) {
            return false;
        }
        int kind = scheduledEncounterKind(world, playerId);
        return kind == RESCUE_KIND_FIRST_SIGNAL
                || kind == RESCUE_KIND_HOLDING
                || kind == RESCUE_KIND_FINAL;
    }

    public static DistressTarget currentDistressTarget(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return null;
        }
        ActiveEncounter encounter = ACTIVE.get(playerId);
        if (encounter != null) {
            return new DistressTarget(encounter.anchorPos, distressLabel(encounter.spec.kind));
        }
        int x = StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.SHADOWS_RESCUE_TARGET_X);
        int z = StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.SHADOWS_RESCUE_TARGET_Z);
        int kind = scheduledEncounterKind(world, playerId);
        if (kind == 0) {
            return null;
        }
        int y = world.hasChunk(x >> 4, z >> 4) ? world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : world.getSeaLevel();
        return new DistressTarget(new BlockPos(x, y, z), distressLabel(kind));
    }

    public static int currentDistressKind(ServerLevel world, UUID playerId) {
        if (playerId == null) {
            return 0;
        }
        ActiveEncounter encounter = ACTIVE.get(playerId);
        if (encounter != null) {
            return encounter.spec.kind();
        }
        return scheduledEncounterKind(world, playerId);
    }

    public static void onServerTick(MinecraftServer server) {
        if (server == null) {
            return;
        }
        ServerLevel world = server.overworld();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            StoryArcType activeArc = StoryQuestService.activeArcType(world, player.getUUID());
            if (activeArc != StoryArcType.SHADOWS_ON_THE_TRADE_ROAD) {
                cleanupPlayerRuntime(world, player.getUUID(), false);
                clearCourier(world, player.getUUID());
                continue;
            }

            int chapterIndex = StoryQuestService.chapterIndex(world, player.getUUID(), StoryArcType.SHADOWS_ON_THE_TRADE_ROAD);
            if (chapterIndex == 2) {
                tickRescueChapter(world, player, StoryQuestKeys.SHADOWS_FIRST_SIGNAL_WINS, 1, RESCUE_KIND_FIRST_SIGNAL, 0);
            } else if (chapterIndex == 3) {
                tickRescueChapter(world, player, StoryQuestKeys.SHADOWS_HOLDING_WINS, HOLDING_TARGET_WINS, RESCUE_KIND_HOLDING, 0);
            } else if (chapterIndex == 4) {
                ensureCourier(world, player);
            } else if (chapterIndex == 5) {
                tickRescueChapter(world, player, StoryQuestKeys.SHADOWS_FINAL_WON, 1, RESCUE_KIND_FINAL, 2);
            } else {
                cleanupPlayerRuntime(world, player.getUUID(), false);
                clearCourier(world, player.getUUID());
            }
        }
    }

    public static void onFirstSignalAccepted(ServerLevel world, ServerPlayer player) {
        initializeObjectiveMode(world, player);
        scheduleEncounter(world, player, RESCUE_KIND_FIRST_SIGNAL, 0);
    }

    public static void onHoldingAccepted(ServerLevel world, ServerPlayer player) {
        initializeObjectiveMode(world, player);
        scheduleEncounter(world, player, RESCUE_KIND_HOLDING, 0);
    }

    public static void onLetterAccepted(ServerLevel world, ServerPlayer player) {
        ensureCourier(world, player);
    }

    public static void onFinalAccepted(ServerLevel world, ServerPlayer player) {
        initializeObjectiveMode(world, player);
        scheduleEncounter(world, player, RESCUE_KIND_FINAL, 2);
    }

    public static List<Component> rescueProgressLines(ServerLevel world, UUID playerId, String winsKey, int targetWins, boolean finalConvoy) {
        List<Component> lines = new ArrayList<>();
        if (world == null || playerId == null) {
            return lines;
        }
        lines.add(Component.translatable(
                finalConvoy
                        ? "quest.village-quest.story.shadows_on_the_trade_road.chapter_6.progress.1"
                        : "quest.village-quest.story.shadows_on_the_trade_road.rescue.progress.count",
                StoryQuestService.getQuestInt(world, playerId, winsKey),
                targetWins
        ).withStyle(ChatFormatting.GRAY));

        if (StoryQuestService.getQuestInt(world,playerId,winsKey)>=targetWins) return List.copyOf(lines);
        ActiveEncounter encounter = ACTIVE.get(playerId);
        if (encounter != null) {
            if (encounter.spec.waves().isEmpty()) {
                var player=world.getServer().getPlayerList().getPlayer(playerId);
                int bread=encounter.peacefulSuppliesDelivered?PEACEFUL_SUPPLY_BREAD:
                        player==null?0:DailyQuestService.countInventoryItem(player,Items.BREAD);
                lines.add(Component.translatable("screen.village-quest.ui_review.objective_row",
                        Component.translatable(Items.BREAD.getDescriptionId()),Math.min(bread,PEACEFUL_SUPPLY_BREAD),PEACEFUL_SUPPLY_BREAD));
                lines.add(Component.translatable(
                        "quest.village-quest.story.shadows_on_the_trade_road.peaceful.progress.checkpoints",
                        encounter.peacefulCheckpointIndex,
                        encounter.peacefulCheckpoints.size()
                ).withStyle(ChatFormatting.GRAY));
                if (!encounter.peacefulCheckpoints.isEmpty()) {
                    BlockPos next=encounter.peacefulCheckpoints.get(Math.min(encounter.peacefulCheckpointIndex,encounter.peacefulCheckpoints.size()-1));
                    lines.add(Component.translatable("quest.village-quest.story.shadows_on_the_trade_road.peaceful.next_checkpoint",
                            next.getX(),next.getY(),next.getZ()));
                }
                return List.copyOf(lines);
            }
            List<Mob> hostiles = livingHostiles(world, encounter);
            int remainingHostiles = hostiles.size() + encounter.pendingSpawns.size();
            if (!encounter.spec.waves().isEmpty()) {
                lines.add(Component.translatable(
                        "quest.village-quest.story.shadows_on_the_trade_road.rescue.progress.wave",
                        Math.max(1, encounter.waveIndex),
                        encounter.spec.waves().size()
                ).withStyle(ChatFormatting.GRAY));
                lines.add(Component.translatable(
                        "quest.village-quest.story.shadows_on_the_trade_road.rescue.progress.hostiles",
                        remainingHostiles
                ).withStyle(ChatFormatting.GRAY));
            }
            lines.add(Component.translatable(
                    "quest.village-quest.story.shadows_on_the_trade_road.rescue.progress.survivors",
                    livingMerchants(world, encounter).size(),
                    encounter.spec.merchants()
            ).withStyle(ChatFormatting.GRAY));
            return List.copyOf(lines);
        }

        int targetDay = targetDay(world, playerId, finalConvoy);
        if (targetDay <= 0) {
            lines.add(Component.translatable("quest.village-quest.story.shadows_on_the_trade_road.rescue.progress.scouting").withStyle(ChatFormatting.GRAY));
            return List.copyOf(lines);
        }

        int nightsRemaining = Math.max(0, targetDay - currentWorldDay(world));
        if (nightsRemaining > 0) {
            lines.add(Component.translatable(
                    "quest.village-quest.story.shadows_on_the_trade_road.chapter_6.progress.2",
                    nightsRemaining
            ).withStyle(ChatFormatting.GRAY));
        } else if (!isNight(world)) {
            lines.add(Component.translatable("quest.village-quest.story.shadows_on_the_trade_road.rescue.progress.wait_night").withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(Component.translatable("quest.village-quest.story.shadows_on_the_trade_road.rescue.progress.compass").withStyle(ChatFormatting.GRAY));
        }
        return List.copyOf(lines);
    }

    public static List<Component> letterProgressLines(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return List.of();
        }
        ServerPlayer player = world.getServer().getPlayerList().getPlayer(playerId);
        if (StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.SHADOWS_LETTER_RECEIVED) <= 0) {
            return List.of(Component.translatable("quest.village-quest.story.shadows_on_the_trade_road.chapter_5.progress.1").withStyle(ChatFormatting.GRAY));
        }
        return List.of(
                Component.translatable("quest.village-quest.story.shadows_on_the_trade_road.chapter_5.progress.2").withStyle(ChatFormatting.GRAY),
                Component.translatable(
                        "quest.village-quest.story.shadows_on_the_trade_road.chapter_5.progress.3",
                        player != null && hasGuildWarningLetter(player) ? 1 : 0,
                        1
                ).withStyle(ChatFormatting.GRAY)
        );
    }

    public static boolean handleCourierInteraction(ServerLevel world, ServerPlayer player, Entity entity) {
        if (!(entity instanceof CaravanMerchantEntity merchant) || world == null || player == null) {
            return false;
        }
        UUID expected = LETTER_COURIERS.get(player.getUUID());
        if (expected == null || !expected.equals(merchant.getUUID())) {
            return false;
        }
        if (StoryQuestService.getQuestInt(world, player.getUUID(), StoryQuestKeys.SHADOWS_LETTER_RECEIVED) <= 0) {
            if (!hasGuildWarningLetter(player)) giveOrDrop(player, createGuildWarningLetter());
            StoryQuestService.setQuestInt(world, player.getUUID(), StoryQuestKeys.SHADOWS_LETTER_RECEIVED, 1);
            player.sendSystemMessage(Component.translatable("message.village-quest.story.shadows_on_the_trade_road.courier.1").withStyle(ChatFormatting.GOLD), false);
            player.sendSystemMessage(Component.translatable("message.village-quest.story.shadows_on_the_trade_road.courier.2").withStyle(ChatFormatting.GRAY), false);
            merchant.setDespawnTicks(20 * 10);
            merchant.setCourier(false);
            refreshQuestUi(world, player);
        } else {
            VillagerDialogueService.sendDialogue(player, merchant, Component.translatable("message.village-quest.story.shadows_on_the_trade_road.courier.3"));
        }
        return true;
    }

    public static boolean hasGuildWarningLetter(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            if (isGuildWarningLetter(player.getInventory().getItem(slot))) {
                return true;
            }
        }
        return isGuildWarningLetter(player.getOffhandItem());
    }

    public static boolean consumeGuildWarningLetter(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            if (isGuildWarningLetter(player.getInventory().getItem(slot))) {
                player.getInventory().getItem(slot).shrink(1);
                player.containerMenu.broadcastChanges();
                return true;
            }
        }
        if (isGuildWarningLetter(player.getOffhandItem())) {
            player.getOffhandItem().shrink(1);
            player.containerMenu.broadcastChanges();
            return true;
        }
        return false;
    }

    /** Guild Archive recovery hook for the one-off courier document. */
    public static boolean restoreGuildWarningLetter(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null || hasGuildWarningLetter(player)) return false;
        giveOrDrop(player, createGuildWarningLetter());
        return true;
    }

    public static boolean adminUnlockForTesting(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return false;
        }
        boolean changed = false;
        PlayerQuestData data = QuestState.get(world.getServer()).getPlayerData(player.getUUID());
        if (!VillageProjectService.isUnlocked(world, player.getUUID(), VillageProjectType.WATCH_BELL)) {
            VillageProjectService.unlock(world, player.getUUID(), VillageProjectType.WATCH_BELL);
            changed = true;
        }
        if (ModItems.SURVEYORS_COMPASS != null && !hasCompass(player)) {
            giveOrDrop(player, new ItemStack(ModItems.SURVEYORS_COMPASS));
            changed = true;
        }
        if (SurveyorCompassQuestService.unlockStructureModes(world, player)) {
            changed = true;
        }
        changed |= setCombatRumorTestFlags(world, player.getUUID());
        if (!data.getStoryDiscovered().contains(StoryArcType.SHADOWS_ON_THE_TRADE_ROAD.id())) {
            data.setStoryDiscovered(StoryArcType.SHADOWS_ON_THE_TRADE_ROAD.id(), true);
            changed = true;
        }
        QuestState.get(world.getServer()).setDirty();
        refreshQuestUi(world, player);
        return changed;
    }

    public static boolean adminPrepareEncounterTest(ServerLevel world, ServerPlayer player, boolean finalConvoy) {
        if (world == null || player == null) {
            return false;
        }
        adminUnlockForTesting(world, player);
        adminResetPlayer(world, player.getUUID());
        StoryQuestService.adminResetStoryState(world, player.getUUID());
        QuestState.get(world.getServer()).getPlayerData(player.getUUID()).setStoryChapterProgress(
                StoryArcType.SHADOWS_ON_THE_TRADE_ROAD.id(),
                finalConvoy ? 5 : 2
        );
        boolean accepted = StoryQuestService.acceptQuest(world, player, StoryArcType.SHADOWS_ON_THE_TRADE_ROAD);
        if (accepted && finalConvoy) {
            if (!scheduleEncounter(world, player, RESCUE_KIND_FINAL, 0)) {
                return false;
            }
            refreshQuestUi(world, player);
        }
        if (!accepted || currentDistressTarget(world, player.getUUID()) == null) {
            return false;
        }
        long currentDayStart = Math.floorDiv(world.getOverworldClockTime(), 24000L) * 24000L;
        var overworldClock = world.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK)
                .getOrThrow(WorldClocks.OVERWORLD);
        world.clockManager().setTotalTicks(overworldClock, currentDayStart + 13000L);
        return true;
    }

    public static void adminResetPlayer(ServerLevel world, UUID playerId) {
        cleanupPlayerRuntime(world, playerId, false);
        clearCourier(world, playerId);
    }

    public static void abandonChapter(ServerLevel world, ServerPlayer player, int chapter) {
        if (chapter == 2 || chapter == 3 || chapter == 5) cleanupPlayerRuntime(world, player.getUUID(), true);
        if (chapter == 4) clearCourier(world, player.getUUID());
    }

    private static boolean setCombatRumorTestFlags(ServerLevel world, UUID playerId) {
        PlayerQuestData data = QuestState.get(world.getServer()).getPlayerData(playerId);
        boolean changed = false;
        String[] ids = new String[] {
                "quench_for_the_hall",
                "wool_before_rain",
                "tracks_in_the_dark"
        };
        for (String id : ids) {
            String flag = "pilgrim_contract_completed." + id;
            if (!data.hasMilestoneFlag(flag)) {
                data.setMilestoneFlag(flag, true);
                changed = true;
            }
        }
        if (changed) {
            QuestState.get(world.getServer()).setDirty();
        }
        return changed;
    }

    private static void tickRescueChapter(ServerLevel world,
                                          ServerPlayer player,
                                          String winsKey,
                                          int targetWins,
                                          int kind,
                                          int nightsUntilFirstRun) {
        if (player.level() != world) return;
        UUID playerId = player.getUUID();
        DifficultyObjectiveState.Transition modeTransition = DifficultyObjectiveState.transition(
                StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.SHADOWS_OBJECTIVE_MODE),
                world.getDifficulty());
        if (modeTransition.initialized()) {
            StoryQuestService.setQuestIntQuietly(world, playerId, StoryQuestKeys.SHADOWS_OBJECTIVE_MODE,
                    modeTransition.persistedValue());
        } else if (modeTransition.switched()) {
            cleanupPlayerRuntime(world, playerId, true);
            clearScheduledEncounter(world, playerId);
            StoryQuestService.setQuestIntQuietly(world, playerId, winsKey, 0);
            StoryQuestService.setQuestIntQuietly(world, playerId, StoryQuestKeys.SHADOWS_OBJECTIVE_MODE,
                    modeTransition.persistedValue());
            scheduleEncounter(world, player, kind, nightsUntilFirstRun);
            player.sendSystemMessage(Component.translatable(
                    "message.village-quest.difficulty_objective.switched",
                    Component.translatable(modeTransition.mode() == DifficultyObjectiveMode.PEACEFUL
                            ? "message.village-quest.difficulty_objective.mode.peaceful"
                            : "message.village-quest.difficulty_objective.mode.combat")
            ).withStyle(ChatFormatting.GOLD), false);
            return;
        }
        if (StoryQuestService.getQuestInt(world, playerId, winsKey) >= targetWins) {
            cleanupPlayerRuntime(world, playerId, true);
            if (kind != RESCUE_KIND_FINAL) {
                clearScheduledEncounter(world, playerId);
            }
            return;
        }

        ActiveEncounter encounter = ACTIVE.get(playerId);
        if (encounter != null) {
            tickActiveEncounter(world, player, encounter, winsKey, targetWins);
            return;
        }

        DistressTarget distressTarget = currentDistressTarget(world, playerId);
        if (distressTarget == null) {
            scheduleEncounter(world, player, kind, nightsUntilFirstRun);
            return;
        }

        int targetDay = targetDay(world, playerId, kind == RESCUE_KIND_FINAL);
        if (!isNight(world) || currentWorldDay(world) < targetDay || player.level() != world) {
            return;
        }
        if (player.blockPosition().distSqr(distressTarget.pos()) > (double) (TRIGGER_RADIUS * TRIGGER_RADIUS)) {
            return;
        }

        ActiveEncounter created = spawnEncounter(world, player, kind, distressTarget.pos());
        if (created != null) {
            ACTIVE.put(playerId, created);
            player.sendSystemMessage(Component.translatable(
                    kind == RESCUE_KIND_FINAL
                            ? "message.village-quest.story.shadows_on_the_trade_road.final_found"
                            : "message.village-quest.story.shadows_on_the_trade_road.rescue_found"
            ).withStyle(ChatFormatting.GOLD), false);
            world.playSound(null, player.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 0.9f, 0.9f);
        } else {
            relocateFailedEncounter(world, player, kind, distressTarget.pos());
        }
    }

    private static ActiveEncounter spawnEncounter(ServerLevel world, ServerPlayer player, int kind, BlockPos anchorPos) {
        EncounterSpec baseSpec = encounterSpec(kind);
        if (baseSpec == null || world == null || player == null || anchorPos == null) {
            return null;
        }
        EncounterSpec spec = scaledEncounterSpec(
                baseSpec,
                world.getDifficulty(),
                presentStoryParticipants(world, player, anchorPos));

        ActiveEncounter encounter = new ActiveEncounter(player.getUUID(), spec, anchorPos);
        int guardCount = spec.merchants() / 3;
        List<BlockPos> merchantPositions = findMerchantSpawnPlan(world, anchorPos, spec.merchants());
        if (merchantPositions.size() < spec.merchants()) {
            return null;
        }
        for (int i = 0; i < spec.merchants(); i++) {
            BlockPos merchantPos = merchantPositions.get(i);
            CaravanMerchantEntity merchant = new CaravanMerchantEntity(ModEntities.CARAVAN_MERCHANT, world);
            moveEntityTo(merchant, merchantPos.getX() + 0.5, merchantPos.getY(), merchantPos.getZ() + 0.5, world.getRandom().nextFloat() * 360.0f, 0.0f);
            merchant.setHealth(merchant.getMaxHealth());
            merchant.setDespawnTicks(SURVIVOR_DESPAWN_TICKS);
            boolean guard = i < guardCount;
            merchant.refreshEncounterControl(guard);
            merchant.addTag(TAG_CARAVAN);
            merchant.addTag(playerTag(player.getUUID()));
            if (!EncounterEntityLifecycle.spawn(world, merchant)) {
                continue;
            }
            encounter.merchantIds.add(merchant.getUUID());
            if (guard) {
                encounter.guardMerchantIds.add(merchant.getUUID());
            }
        }
        if (encounter.merchantIds.size() < spec.merchants()) {
            cleanupEncounterEntities(world, encounter, true);
            return null;
        }
        if (spec.waves().isEmpty()) {
            int required = spec.finalConvoy() ? PEACEFUL_FINAL_CHECKPOINTS : PEACEFUL_ESCORT_CHECKPOINTS;
            encounter.peacefulCheckpoints.addAll(findPeacefulCheckpointPlan(world, anchorPos, required));
            if (encounter.peacefulCheckpoints.size() < required) {
                cleanupEncounterEntities(world, encounter, true);
                return null;
            }
        }
        if (!spec.waves().isEmpty()) {
            startNextWave(world, encounter);
        }
        return encounter;
    }

    private static EncounterSpec scaledEncounterSpec(EncounterSpec base,
                                                      Difficulty difficulty,
                                                      int participants) {
        if (!usesCombatWaves(difficulty)) {
            return new EncounterSpec(
                    base.kind(), base.merchants(), base.bossBarTitle(), base.finalConvoy(), List.of());
        }
        List<WaveSpec> waves = base.waves().stream()
                .map(wave -> new WaveSpec(
                        scaledHostileCount(wave.zombies(), difficulty, participants,
                                VillageQuestServerConfig.get().adventureProfile()),
                        scaledHostileCount(wave.skeletons(), difficulty, participants,
                                VillageQuestServerConfig.get().adventureProfile()),
                        scaledHostileCount(wave.spiders(), difficulty, participants,
                                VillageQuestServerConfig.get().adventureProfile()),
                        scaledHostileCount(wave.traitors(), difficulty, participants,
                                VillageQuestServerConfig.get().adventureProfile())))
                .toList();
        return new EncounterSpec(base.kind(), base.merchants(), base.bossBarTitle(), base.finalConvoy(), waves);
    }

    static boolean usesCombatWaves(Difficulty difficulty) {
        return difficulty != Difficulty.PEACEFUL;
    }

    static int minimumRescueDistance() {
        return MIN_RESCUE_DISTANCE;
    }

    static int maximumRescueDistance() {
        return MAX_RESCUE_DISTANCE;
    }

    static int merchantCountForKind(int kind) {
        EncounterSpec spec = encounterSpec(kind);
        return spec == null ? 0 : spec.merchants();
    }

    static int scaledHostileCount(int baseCount, Difficulty difficulty, int participants) {
        return scaledHostileCount(baseCount, difficulty, participants,
                VillageQuestServerConfig.AdventureProfile.STANDARD);
    }

    static int scaledHostileCount(int baseCount, Difficulty difficulty, int participants,
                                  VillageQuestServerConfig.AdventureProfile profile) {
        if (baseCount <= 0 || difficulty == Difficulty.PEACEFUL) {
            return 0;
        }
        double difficultyMultiplier = switch (difficulty == null ? Difficulty.NORMAL : difficulty) {
            case PEACEFUL -> 0.0D;
            case EASY -> 0.70D;
            case NORMAL -> 1.0D;
            case HARD -> 1.20D;
        };
        int partySize = Math.max(1, Math.min(4, participants));
        double partyMultiplier = 1.0D + (partySize - 1) * 0.25D;
        int scaled = Math.max(1, (int) Math.round(baseCount * difficultyMultiplier * partyMultiplier));
        VillageQuestServerConfig.AdventureProfile safeProfile = profile == null
                ? VillageQuestServerConfig.AdventureProfile.STANDARD : profile;
        return safeProfile.scaleHostileCount(scaled);
    }

    private static int presentStoryParticipants(ServerLevel world,
                                                ServerPlayer owner,
                                                BlockPos anchorPos) {
        int chapter = StoryQuestService.chapterIndex(
                world, owner.getUUID(), StoryArcType.SHADOWS_ON_THE_TRADE_ROAD);
        int present = 0;
        for (UUID memberId : QuestPartyService.activeStoryMembers(
                world, owner.getUUID(), StoryArcType.SHADOWS_ON_THE_TRADE_ROAD, chapter)) {
            ServerPlayer member = world.getServer().getPlayerList().getPlayer(memberId);
            if (member != null && member.level() == world
                    && member.blockPosition().distSqr(anchorPos) <= 64.0D * 64.0D) {
                present++;
            }
        }
        return Math.max(1, present);
    }

    private static void initializeObjectiveMode(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return;
        }
        StoryQuestService.setQuestIntQuietly(
                world,
                player.getUUID(),
                StoryQuestKeys.SHADOWS_OBJECTIVE_MODE,
                DifficultyObjectiveMode.forDifficulty(world.getDifficulty()).serializedId()
        );
    }

    private static List<BlockPos> findPeacefulCheckpointPlan(ServerLevel world,
                                                              BlockPos anchor,
                                                              int required) {
        if (world == null || anchor == null || required <= 0) {
            return List.of();
        }
        int[][] offsets = {
                {16, 0}, {16, 16}, {0, 16}, {-16, 16},
                {-16, 0}, {-16, -16}, {0, -16}, {16, -16}
        };
        List<BlockPos> plan = new ArrayList<>();
        for (int[] offset : offsets) {
            BlockPos checkpoint = safeSurface(world, anchor.getX() + offset[0], anchor.getZ() + offset[1]);
            if (checkpoint != null && plan.stream().noneMatch(existing -> existing.distSqr(checkpoint) < 64.0D)) {
                plan.add(checkpoint);
                if (plan.size() >= required) {
                    break;
                }
            }
        }
        return plan;
    }

    private static void tickPeacefulEscort(ServerLevel world,
                                           ServerPlayer player,
                                           ActiveEncounter encounter,
                                           List<CaravanMerchantEntity> merchants,
                                           String winsKey,
                                           int targetWins) {
        int required = encounter.peacefulCheckpoints.size();
        if (required <= 0) {
            failEncounter(world, player, encounter, winsKey, targetWins);
            return;
        }
        if (!encounter.peacefulSuppliesDelivered
                && player.blockPosition().distSqr(encounter.anchorPos) <= 10.0D * 10.0D
                && DailyQuestService.countInventoryItem(player, Items.BREAD) >= PEACEFUL_SUPPLY_BREAD
                && DailyQuestService.consumeInventoryItem(player, Items.BREAD, PEACEFUL_SUPPLY_BREAD)) {
            encounter.peacefulSuppliesDelivered = true;
            player.sendSystemMessage(Component.translatable(
                    "message.village-quest.story.shadows_on_the_trade_road.peaceful.supplies",
                    PEACEFUL_SUPPLY_BREAD
            ).withStyle(ChatFormatting.GREEN), false);
        }

        if (PeacefulEscortProgress.complete(
                encounter.peacefulCheckpointIndex, required, encounter.peacefulSuppliesDelivered)) {
            succeedEncounter(world, player, encounter, winsKey, targetWins);
            return;
        }

        BlockPos target = encounter.peacefulCheckpoints.get(
                Math.min(encounter.peacefulCheckpointIndex, required - 1));
        int arrived = 0;
        for (CaravanMerchantEntity merchant : merchants) {
            moveMerchantTo(merchant, target, MERCHANT_RETURN_SPEED);
            if (merchant.blockPosition().distSqr(target) <= 8.0D * 8.0D) {
                arrived++;
            }
        }
        encounter.bossBar.setProgress((float) encounter.peacefulCheckpointIndex / (float) required);
        if (player.blockPosition().distSqr(target) <= 10.0D * 10.0D
                && arrived >= Math.max(1, (merchants.size() + 1) / 2)) {
            encounter.peacefulCheckpointIndex++;
            player.sendSystemMessage(Component.translatable(
                    "message.village-quest.story.shadows_on_the_trade_road.peaceful.checkpoint",
                    encounter.peacefulCheckpointIndex,
                    required
            ).withStyle(ChatFormatting.GOLD), true);
        }
    }

    private static void tickActiveEncounter(ServerLevel world,
                                            ServerPlayer player,
                                            ActiveEncounter encounter,
                                            String winsKey,
                                            int targetWins) {
        if (player.level() != world) return;
        encounter.hostileIds.removeIf(id -> {
            boolean dead = EncounterEntityLifecycle.defeated(id, findEntity(world, id));
            if (dead) EncounterEntityLifecycle.forget(id);
            return dead;
        });
        if (encounter.hostileIds.stream().anyMatch(EncounterEntityLifecycle::terminated)) {
            failEncounter(world, player, encounter, winsKey, targetWins);
            return;
        }
        if (encounter.hostileIds.stream().anyMatch(id -> findEntity(world, id) == null)
                || encounter.merchantIds.stream().anyMatch(id -> findEntity(world, id) == null
                    && !EncounterEntityLifecycle.terminated(id) && !EncounterEntityLifecycle.defeated(id, null))) return;
        List<CaravanMerchantEntity> merchants = livingMerchants(world, encounter);
        if (merchants.isEmpty()) {
            failEncounter(world, player, encounter, winsKey, targetWins);
            return;
        }

        refreshEncounterMerchants(merchants);
        updateBossBar(world, player, encounter, merchants);
        if (encounter.spec.waves().isEmpty()) {
            tickPeacefulEscort(world, player, encounter, merchants, winsKey, targetWins);
            return;
        }
        List<Mob> hostiles = livingHostiles(world, encounter);
        if (!encounter.pendingSpawns.isEmpty()) {
            if (encounter.wavePulseDelayTicks > 0) {
                encounter.wavePulseDelayTicks--;
            } else {
                spawnWavePulse(world, encounter);
                hostiles = livingHostiles(world, encounter);
            }
        }
        hostiles = maintainHostileSafety(world, player, encounter, hostiles);
        tickCaravanBehavior(world, encounter, merchants, hostiles);
        if (!hostiles.isEmpty()) {
            retargetHostiles(world, player, encounter, merchants, hostiles);
        }
        if (!hostiles.isEmpty() || !encounter.pendingSpawns.isEmpty()) {
            return;
        }

        if (encounter.waveIndex < encounter.spec.waves().size()) {
            if (encounter.nextWaveDelayTicks > 0) {
                encounter.nextWaveDelayTicks--;
                return;
            }
            startNextWave(world, encounter);
            player.sendSystemMessage(Component.translatable(
                    "message.village-quest.story.shadows_on_the_trade_road.wave",
                    encounter.waveIndex,
                    encounter.spec.waves().size()
            ).withStyle(ChatFormatting.GOLD), true);
            return;
        }

        succeedEncounter(world, player, encounter, winsKey, targetWins);
    }

    private static List<Mob> maintainHostileSafety(ServerLevel world,
                                                        ServerPlayer player,
                                                        ActiveEncounter encounter,
                                                        List<Mob> hostiles) {
        boolean relocated = false;
        for (Mob hostile : hostiles) {
            if (shouldLeashHostile(encounter, hostile)) {
                relocateHostileToEncounter(world, encounter, hostile);
                relocated = true;
            }
        }
        if (relocated) {
            hostiles = livingHostiles(world, encounter);
        }

        if (!encounter.pendingSpawns.isEmpty() || hostiles.size() > LAST_HOSTILE_MARK_THRESHOLD) {
            encounter.lastHostileMarkDelayTicks = LAST_HOSTILE_MARK_DELAY_TICKS;
            return hostiles;
        }
        if (hostiles.isEmpty()) {
            encounter.lastHostileMarkDelayTicks = LAST_HOSTILE_MARK_DELAY_TICKS;
            return hostiles;
        }
        if (encounter.lastHostileMarkDelayTicks > 0) {
            encounter.lastHostileMarkDelayTicks--;
            return hostiles;
        }

        for (Mob hostile : hostiles) {
            hostile.addEffect(new MobEffectInstance(MobEffects.GLOWING, LAST_HOSTILE_MARK_DURATION_TICKS, 0), player);
        }
        encounter.lastHostileMarkDelayTicks = LAST_HOSTILE_MARK_REPEAT_TICKS;
        return hostiles;
    }

    private static boolean shouldLeashHostile(ActiveEncounter encounter, Mob hostile) {
        if (encounter == null || hostile == null) {
            return false;
        }
        BlockPos hostilePos = hostile.blockPosition();
        return hostilePos.distSqr(encounter.anchorPos) > (double) (HOSTILE_LEASH_RADIUS * HOSTILE_LEASH_RADIUS)
                || Math.abs(hostilePos.getY() - encounter.anchorPos.getY()) > HOSTILE_MAX_Y_DELTA;
    }

    private static void relocateHostileToEncounter(ServerLevel world, ActiveEncounter encounter, Mob hostile) {
        if (world == null || encounter == null || hostile == null) {
            return;
        }
        BlockPos spawnPos = findRingSpawn(world, encounter.anchorPos, HOSTILE_SPAWN_MIN_RADIUS, HOSTILE_SPAWN_MAX_RADIUS);
        moveEntityTo(hostile, spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5, world.getRandom().nextFloat() * 360.0f, 0.0f);
        hostile.setDeltaMovement(0.0, 0.0, 0.0);
        hostile.getNavigation().stop();
        encounter.aggroTicks.remove(hostile.getUUID());
    }

    private static void tickCaravanBehavior(ServerLevel world,
                                            ActiveEncounter encounter,
                                            List<CaravanMerchantEntity> merchants,
                                            List<Mob> hostiles) {
        if (world == null || encounter == null || merchants == null) {
            return;
        }
        for (CaravanMerchantEntity merchant : merchants) {
            boolean guard = encounter.guardMerchantIds.contains(merchant.getUUID());
            merchant.refreshEncounterControl(guard);

            BlockPos merchantPos = merchant.blockPosition();
            if (Math.abs(merchantPos.getY() - encounter.anchorPos.getY()) > ENCOUNTER_MAX_VERTICAL_DELTA * 2) {
                if (!recoverEncounterMerchant(world, encounter, merchant, merchants)) {
                    moveMerchantTo(merchant, encounter.anchorPos, MERCHANT_RETURN_SPEED);
                }
                continue;
            }
            if (merchantPos.distSqr(encounter.anchorPos) > (double) (MERCHANT_MAX_RADIUS * MERCHANT_MAX_RADIUS)) {
                if (!recoverEncounterMerchant(world, encounter, merchant, merchants)) {
                    moveMerchantTo(merchant, encounter.anchorPos, MERCHANT_RETURN_SPEED);
                }
                continue;
            }

            Mob threat = nearestHostile(merchant, hostiles);
            if (threat != null) {
                double threatDistance = merchant.distanceToSqr(threat);
                if (guard) {
                    merchant.tryDefendAgainst(world, threat);
                }
                if (threatDistance <= (double) (MERCHANT_RETREAT_TRIGGER_RADIUS * MERCHANT_RETREAT_TRIGGER_RADIUS)) {
                    moveMerchantTo(merchant, findMerchantRetreatPos(world, encounter, threat), MERCHANT_RETREAT_SPEED);
                    continue;
                }
            }

            if (merchant.blockPosition().distSqr(encounter.anchorPos) > (double) (MERCHANT_RETURN_RADIUS * MERCHANT_RETURN_RADIUS)) {
                moveMerchantTo(merchant, encounter.anchorPos, MERCHANT_RETURN_SPEED);
            } else {
                merchant.getNavigation().stop();
            }
        }
    }

    private static void moveMerchantTo(CaravanMerchantEntity merchant, BlockPos pos, double speed) {
        if (merchant == null || pos == null) {
            return;
        }
        merchant.getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, speed);
    }

    private static boolean recoverEncounterMerchant(ServerLevel world,
                                                      ActiveEncounter encounter,
                                                      CaravanMerchantEntity merchant,
                                                      List<CaravanMerchantEntity> merchants) {
        List<BlockPos> occupied = new ArrayList<>();
        for (CaravanMerchantEntity other : merchants) {
            if (other != null && other != merchant && other.isAlive() && !other.isRemoved()
                    && Math.abs(other.getY() - encounter.anchorPos.getY()) <= ENCOUNTER_MAX_VERTICAL_DELTA) {
                occupied.add(other.blockPosition());
            }
        }
        BlockPos recovery = findMerchantSpawn(world, encounter.anchorPos, occupied);
        if (recovery == null) {
            return false;
        }
        merchant.getNavigation().stop();
        merchant.setDeltaMovement(0.0, 0.0, 0.0);
        moveEntityTo(merchant, recovery.getX() + 0.5, recovery.getY(), recovery.getZ() + 0.5,
                merchant.getYRot(), merchant.getXRot());
        return true;
    }

    private static BlockPos findMerchantRetreatPos(ServerLevel world, ActiveEncounter encounter, Mob threat) {
        if (world == null || encounter == null || threat == null) {
            return encounter == null ? BlockPos.ZERO : encounter.anchorPos;
        }
        double dx = encounter.anchorPos.getX() + 0.5 - threat.getX();
        double dz = encounter.anchorPos.getZ() + 0.5 - threat.getZ();
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 0.1D) {
            double angle = world.getRandom().nextDouble() * Math.PI * 2.0D;
            dx = Math.cos(angle);
            dz = Math.sin(angle);
            length = 1.0D;
        }
        int x = encounter.anchorPos.getX() + Mth.floor((dx / length) * MERCHANT_RETREAT_DISTANCE);
        int z = encounter.anchorPos.getZ() + Mth.floor((dz / length) * MERCHANT_RETREAT_DISTANCE);
        BlockPos retreatPos = safeSurface(world, x, z);
        if (retreatPos != null && retreatPos.distSqr(encounter.anchorPos) <= (double) (MERCHANT_MAX_RADIUS * MERCHANT_MAX_RADIUS)) {
            return retreatPos;
        }
        return encounter.anchorPos;
    }

    private static void updateBossBar(ServerLevel world,
                                      ServerPlayer player,
                                      ActiveEncounter encounter,
                                      List<CaravanMerchantEntity> merchants) {
        float current = 0.0f;
        float max = 0.0f;
        for (CaravanMerchantEntity merchant : merchants) {
            current += merchant.getHealth();
            max += merchant.getMaxHealth();
        }
        encounter.bossBar.setProgress(max <= 0.0f ? 0.0f : Math.clamp(current / max, 0.0f, 1.0f));
        if (player != null && player.level() == world) {
            encounter.bossBar.addPlayer(player);
        }
    }

    private static void refreshEncounterMerchants(List<CaravanMerchantEntity> merchants) {
        if (merchants == null || merchants.isEmpty()) {
            return;
        }
        for (CaravanMerchantEntity merchant : merchants) {
            if (merchant != null && merchant.isAlive() && !merchant.isRemoved()) {
                merchant.setDespawnTicks(SURVIVOR_DESPAWN_TICKS);
            }
        }
    }

    private static void retargetHostiles(ServerLevel world,
                                         ServerPlayer player,
                                         ActiveEncounter encounter,
                                         List<CaravanMerchantEntity> merchants,
                                         List<Mob> hostiles) {
        for (Mob hostile : hostiles) {
            UUID hostileId = hostile.getUUID();
            if (hostile.getLastHurtByMob() instanceof ServerPlayer attacker && attacker.getUUID().equals(encounter.playerId)) {
                encounter.aggroTicks.put(hostileId, AGGRO_TICKS);
            }

            int ticks = Math.max(0, encounter.aggroTicks.getOrDefault(hostileId, 0) - 1);
            if (ticks > 0) {
                encounter.aggroTicks.put(hostileId, ticks);
            } else {
                encounter.aggroTicks.remove(hostileId);
            }

            if (ticks > 0 && player != null && player.isAlive() && player.level() == world) {
                hostile.setTarget(player);
                continue;
            }

            CaravanMerchantEntity merchant = nearestMerchant(hostile, merchants);
            if (merchant != null) {
                hostile.setTarget(merchant);
            }
        }
    }

    private static void startNextWave(ServerLevel world, ActiveEncounter encounter) {
        WaveSpec wave = encounter.spec.waves().get(encounter.waveIndex);
        encounter.waveIndex++;
        encounter.nextWaveDelayTicks = NEXT_WAVE_DELAY_TICKS;
        encounter.pendingSpawns.clear();
        queuePendingSpawns(encounter.pendingSpawns, HostileSpawnType.ZOMBIE, wave.zombies());
        queuePendingSpawns(encounter.pendingSpawns, HostileSpawnType.SKELETON, wave.skeletons());
        queuePendingSpawns(encounter.pendingSpawns, HostileSpawnType.SPIDER, wave.spiders());
        queuePendingSpawns(encounter.pendingSpawns, HostileSpawnType.TRAITOR, wave.traitors());
        shufflePendingSpawns(world, encounter.pendingSpawns);
        encounter.wavePulseDelayTicks = 0;
        spawnWavePulse(world, encounter);
    }

    private static void queuePendingSpawns(List<HostileSpawnType> pendingSpawns, HostileSpawnType type, int count) {
        for (int i = 0; i < count; i++) {
            pendingSpawns.add(type);
        }
    }

    private static void shufflePendingSpawns(ServerLevel world, List<HostileSpawnType> pendingSpawns) {
        if (world == null || pendingSpawns.size() < 2) {
            return;
        }
        for (int i = pendingSpawns.size() - 1; i > 0; i--) {
            int swapIndex = world.getRandom().nextInt(i + 1);
            HostileSpawnType current = pendingSpawns.get(i);
            pendingSpawns.set(i, pendingSpawns.get(swapIndex));
            pendingSpawns.set(swapIndex, current);
        }
    }

    private static void spawnWavePulse(ServerLevel world, ActiveEncounter encounter) {
        if (world == null || encounter == null || encounter.pendingSpawns.isEmpty()) {
            return;
        }
        int pulseCount = Math.min(WAVE_PULSE_SIZE, encounter.pendingSpawns.size());
        for (int i = 0; i < pulseCount; i++) {
            HostileSpawnType type = encounter.pendingSpawns.remove(encounter.pendingSpawns.size() - 1);
            spawnHostile(world, encounter, type);
        }
        encounter.wavePulseDelayTicks = encounter.pendingSpawns.isEmpty() ? 0 : WAVE_PULSE_DELAY_TICKS;
    }

    private static void spawnHostile(ServerLevel world, ActiveEncounter encounter, HostileSpawnType type) {
        switch (type) {
            case ZOMBIE -> spawnZombies(world, encounter, 1);
            case SKELETON -> spawnSkeletons(world, encounter, 1);
            case SPIDER -> spawnSpiders(world, encounter, 1);
            case TRAITOR -> spawnTraitors(world, encounter, 1);
        }
    }

    private static void spawnZombies(ServerLevel world, ActiveEncounter encounter, int count) {
        for (int i = 0; i < count; i++) {
            Zombie zombie = new Zombie(EntityTypes.ZOMBIE, world);
            prepareHostile(world, encounter, zombie, false);
        }
    }

    private static void spawnSkeletons(ServerLevel world, ActiveEncounter encounter, int count) {
        for (int i = 0; i < count; i++) {
            Skeleton skeleton = new Skeleton(EntityTypes.SKELETON, world);
            skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
            prepareHostile(world, encounter, skeleton, false);
        }
    }

    private static void spawnSpiders(ServerLevel world, ActiveEncounter encounter, int count) {
        for (int i = 0; i < count; i++) {
            Spider spider = new Spider(EntityTypes.SPIDER, world);
            prepareHostile(world, encounter, spider, false);
        }
    }

    private static void spawnTraitors(ServerLevel world, ActiveEncounter encounter, int count) {
        for (int i = 0; i < count; i++) {
            TraitorEntity traitor = new TraitorEntity(ModEntities.TRAITOR, world);
            traitor.addTag(TAG_TRAITOR);
            prepareHostile(world, encounter, traitor, true);
        }
    }

    private static void prepareHostile(ServerLevel world, ActiveEncounter encounter, Mob hostile, boolean elite) {
        if (world == null || encounter == null || hostile == null) {
            return;
        }
        BlockPos spawnPos = findRingSpawn(world, encounter.anchorPos, HOSTILE_SPAWN_MIN_RADIUS, HOSTILE_SPAWN_MAX_RADIUS);
        moveEntityTo(hostile, spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5, world.getRandom().nextFloat() * 360.0f, 0.0f);
        hostile.setPersistenceRequired();
        hostile.addTag(TAG_HOSTILE);
        hostile.addTag(playerTag(encounter.playerId));
        if (elite) {
            hostile.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        }
        hostile.addEffect(new MobEffectInstance(MobEffects.GLOWING, HOSTILE_SPAWN_GLOW_TICKS, 0));
        if (!EncounterEntityLifecycle.spawn(world, hostile)) {
            return;
        }
        encounter.hostileIds.add(hostile.getUUID());
    }

    private static void failEncounter(ServerLevel world,
                                      ServerPlayer player,
                                      ActiveEncounter encounter,
                                      String winsKey,
                                      int targetWins) {
        cleanupEncounterEntities(world, encounter, true);
        ACTIVE.remove(encounter.playerId);
        encounter.bossBar.removeAllPlayers();
        scheduleEncounter(world, player, encounter.spec.kind(), encounter.spec.finalConvoy() ? 1 : 1);
        if (player != null) {
            player.sendSystemMessage(Component.translatable(
                    encounter.spec.finalConvoy()
                            ? "message.village-quest.story.shadows_on_the_trade_road.final_failed"
                            : "message.village-quest.story.shadows_on_the_trade_road.rescue_failed"
            ).withStyle(ChatFormatting.RED), false);
            refreshQuestUi(world, player);
        }
    }

    private static void succeedEncounter(ServerLevel world,
                                         ServerPlayer player,
                                         ActiveEncounter encounter,
                                         String winsKey,
                                         int targetWins) {
        cleanupEncounterEntities(world, encounter, false);
        ACTIVE.remove(encounter.playerId);
        encounter.bossBar.removeAllPlayers();
        UUID playerId = encounter.playerId;
        int nextWins = Math.min(targetWins, StoryQuestService.getQuestInt(world, playerId, winsKey) + 1);
        StoryQuestService.setQuestInt(world, playerId, winsKey, nextWins);
        clearScheduledEncounter(world, playerId);
        if (nextWins < targetWins) {
            scheduleEncounter(world, player, encounter.spec.kind(), 1);
        }
        if (player != null) {
            player.sendSystemMessage(Component.translatable(
                    encounter.spec.finalConvoy()
                            ? "message.village-quest.story.shadows_on_the_trade_road.final_saved"
                            : "message.village-quest.story.shadows_on_the_trade_road.rescue_saved"
            ).withStyle(ChatFormatting.GOLD), false);
            if (!encounter.spec.finalConvoy() && encounter.spec.kind() == RESCUE_KIND_HOLDING && nextWins >= targetWins) {
                player.sendSystemMessage(Component.translatable("message.village-quest.story.shadows_on_the_trade_road.survivor_waiting").withStyle(ChatFormatting.GRAY), false);
            }
            StoryQuestService.completeIfEligible(world, player);
            refreshQuestUi(world, player);
        }
    }

    private static void cleanupEncounterEntities(ServerLevel world, ActiveEncounter encounter, boolean discardMerchants) {
        if (world == null || encounter == null) {
            return;
        }
        for (UUID hostileId : encounter.hostileIds) {
            EncounterEntityLifecycle.forget(hostileId);
            Entity entity = findEntity(world, hostileId);
            if (entity != null) {
                entity.discard();
            }
        }
        if (discardMerchants) {
            for (UUID merchantId : encounter.merchantIds) {
                EncounterEntityLifecycle.forget(merchantId);
                Entity entity = findEntity(world, merchantId);
                if (entity != null) {
                    entity.discard();
                }
            }
            return;
        }
        for (UUID merchantId : encounter.merchantIds) {
            Entity entity = findEntity(world, merchantId);
            if (entity instanceof CaravanMerchantEntity merchant) {
                EncounterEntityLifecycle.release(merchant);
                merchant.clearEncounterControl();
                merchant.setDespawnTicks(SURVIVOR_DESPAWN_TICKS);
            }
        }
    }

    private static List<CaravanMerchantEntity> livingMerchants(ServerLevel world, ActiveEncounter encounter) {
        List<CaravanMerchantEntity> living = new ArrayList<>();
        for (UUID merchantId : encounter.merchantIds) {
            Entity entity = findEntity(world, merchantId);
            if (entity instanceof CaravanMerchantEntity merchant && merchant.isAlive() && !merchant.isRemoved()) {
                living.add(merchant);
            }
        }
        return living;
    }

    private static List<Mob> livingHostiles(ServerLevel world, ActiveEncounter encounter) {
        List<Mob> living = new ArrayList<>();
        for (UUID hostileId : encounter.hostileIds) {
            Entity entity = findEntity(world, hostileId);
            if (entity instanceof Mob hostile && hostile.isAlive() && !hostile.isRemoved()) {
                living.add(hostile);
            }
        }
        return living;
    }

    private static CaravanMerchantEntity nearestMerchant(Entity hostile, List<CaravanMerchantEntity> merchants) {
        CaravanMerchantEntity nearest = null;
        double bestDistance = Double.MAX_VALUE;
        for (CaravanMerchantEntity merchant : merchants) {
            double distance = hostile.distanceToSqr(merchant);
            if (distance < bestDistance) {
                bestDistance = distance;
                nearest = merchant;
            }
        }
        return nearest;
    }

    private static Mob nearestHostile(Entity source, List<Mob> hostiles) {
        if (source == null || hostiles == null || hostiles.isEmpty()) {
            return null;
        }
        Mob nearest = null;
        double bestDistance = Double.MAX_VALUE;
        for (Mob hostile : hostiles) {
            if (hostile == null || !hostile.isAlive() || hostile.isRemoved()) {
                continue;
            }
            double distance = source.distanceToSqr(hostile);
            if (distance < bestDistance) {
                bestDistance = distance;
                nearest = hostile;
            }
        }
        return nearest;
    }

    private static boolean scheduleEncounter(ServerLevel world, ServerPlayer player, int kind, int nightsUntilStart) {
        if (world == null || player == null || player.level() != world || world != world.getServer().overworld()) {
            return false;
        }
        EncounterSpec spec = encounterSpec(kind);
        if (spec == null) {
            return false;
        }
        BlockPos anchor = findEncounterAnchor(world, player.blockPosition(), spec.merchants());
        if (anchor == null) {
            return false;
        }
        int targetDay = currentWorldDay(world) + Math.max(0, nightsUntilStart);
        storeScheduledEncounter(world, player.getUUID(), kind, anchor, targetDay);
        return true;
    }

    private static void storeScheduledEncounter(ServerLevel world, UUID playerId, int kind,
                                                BlockPos anchor, int targetDay) {
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.SHADOWS_RESCUE_TARGET_X, anchor.getX());
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.SHADOWS_RESCUE_TARGET_Z, anchor.getZ());
        StoryQuestService.setQuestInt(
                world,
                playerId,
                kind == RESCUE_KIND_FINAL ? StoryQuestKeys.SHADOWS_FINAL_TARGET_DAY : StoryQuestKeys.SHADOWS_RESCUE_TARGET_DAY,
                targetDay
        );
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.SHADOWS_RESCUE_KIND, kind);
        if (kind == RESCUE_KIND_FINAL) {
            StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.SHADOWS_RESCUE_TARGET_DAY, 0);
        } else {
            StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.SHADOWS_FINAL_TARGET_DAY, 0);
        }
    }

    private static void relocateFailedEncounter(ServerLevel world, ServerPlayer player, int kind,
                                                BlockPos failedAnchor) {
        EncounterSpec spec = encounterSpec(kind);
        if (world == null || player == null || failedAnchor == null || spec == null) {
            return;
        }
        BlockPos replacement = findNearbyEncounterAnchor(world, failedAnchor, spec.merchants());
        if (replacement == null) {
            clearScheduledEncounter(world, player.getUUID());
            if (!scheduleEncounter(world, player, kind, 0)) {
                player.sendSystemMessage(Component.translatable(
                        "message.village-quest.story.shadows_on_the_trade_road.rescue_site_failed"
                ).withStyle(ChatFormatting.RED), false);
                return;
            }
        } else {
            storeScheduledEncounter(world, player.getUUID(), kind, replacement, currentWorldDay(world));
        }
        player.sendSystemMessage(Component.translatable(
                "message.village-quest.story.shadows_on_the_trade_road.rescue_relocated"
        ).withStyle(ChatFormatting.YELLOW), false);
        refreshQuestUi(world, player);
    }

    private static void clearScheduledEncounter(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return;
        }
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.SHADOWS_RESCUE_TARGET_X, 0);
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.SHADOWS_RESCUE_TARGET_Z, 0);
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.SHADOWS_RESCUE_TARGET_DAY, 0);
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.SHADOWS_FINAL_TARGET_DAY, 0);
        StoryQuestService.setQuestInt(world, playerId, StoryQuestKeys.SHADOWS_RESCUE_KIND, 0);
    }

    private static void ensureCourier(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null || player.level() != world || world != world.getServer().overworld()
                || StoryQuestService.getQuestInt(world, player.getUUID(), StoryQuestKeys.SHADOWS_LETTER_RECEIVED) > 0) {
            return;
        }
        UUID existing = LETTER_COURIERS.get(player.getUUID());
        if (existing != null) {
            Entity entity = findEntity(world, existing);
            if (entity instanceof CaravanMerchantEntity merchant && merchant.isAlive() && !merchant.isRemoved()) {
                COURIER_MISSING_SINCE.remove(player.getUUID());
                return;
            }
            if (entity == null && !EncounterEntityLifecycle.terminated(existing)) {
                long now = world.getGameTime();
                long missingSince = COURIER_MISSING_SINCE.computeIfAbsent(player.getUUID(), id -> now);
                if (now - missingSince < COURIER_DESPAWN_TICKS) return;
            }
            // Retire before replacement: a late chunk load must discard the old body.
            EncounterEntityLifecycle.forget(existing);
            LETTER_COURIERS.remove(player.getUUID());
        }
        COURIER_MISSING_SINCE.remove(player.getUUID());

        BlockPos spawnPos = safeSurface(world, Mth.floor(player.getX() + 2.0), Mth.floor(player.getZ() + 2.0));
        if (spawnPos == null) {
            return;
        }
        CaravanMerchantEntity courier = new CaravanMerchantEntity(ModEntities.CARAVAN_MERCHANT, world);
        moveEntityTo(courier, spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5,
                world.getRandom().nextFloat() * 360.0f, 0.0f);
        courier.setCourier(true);
        courier.setDespawnTicks(COURIER_DESPAWN_TICKS);
        courier.addTag(TAG_CARAVAN);
        courier.addTag(playerTag(player.getUUID()));
        courier.setCustomName(Component.translatable("entity.village-quest.caravan_courier"));
        if (EncounterEntityLifecycle.spawn(world, courier)) {
            LETTER_COURIERS.put(player.getUUID(), courier.getUUID());
        }
    }

    private static void clearCourier(ServerLevel world, UUID playerId) {
        if (playerId == null) {
            return;
        }
        COURIER_MISSING_SINCE.remove(playerId);
        UUID courierId = LETTER_COURIERS.remove(playerId);
        if (world == null || courierId == null) {
            return;
        }
        EncounterEntityLifecycle.forget(courierId);
        Entity entity = findEntity(world, courierId);
        if (entity != null) {
            entity.discard();
        }
    }

    private static void cleanupPlayerRuntime(ServerLevel world, UUID playerId, boolean preserveScheduledTarget) {
        ActiveEncounter encounter = ACTIVE.remove(playerId);
        if (encounter != null) {
            cleanupEncounterEntities(world, encounter, true);
            encounter.bossBar.removeAllPlayers();
        }
        if (!preserveScheduledTarget) {
            clearScheduledEncounter(world, playerId);
        }
    }

    private static ItemStack createGuildWarningLetter() {
        ItemStack stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.ITEM_NAME, Component.translatable("item.village-quest.guild_warning_letter").withStyle(ChatFormatting.GOLD));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                Component.translatable("item.village-quest.guild_warning_letter.lore").withStyle(ChatFormatting.DARK_GRAY)
        )));
        return stack;
    }

    private static boolean isGuildWarningLetter(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.is(Items.PAPER)) {
            return false;
        }
        String expected = Component.translatable("item.village-quest.guild_warning_letter").getString();
        return stack.getHoverName().getString().equals(expected);
    }

    private static void giveOrDrop(ServerPlayer player, ItemStack stack) {
        ItemStack remainder = stack.copy();
        boolean inserted = player.getInventory().add(remainder);
        if (!inserted || !remainder.isEmpty()) {
            if (!remainder.isEmpty()) {
                player.drop(remainder, false, Prediction.SERVER_ONLY);
            }
            player.sendSystemMessage(Component.translatable("message.village-quest.daily.inventory_full.prefix").withStyle(ChatFormatting.GRAY)
                    .append(stack.getHoverName())
                    .append(Component.translatable("message.village-quest.daily.inventory_full.suffix").withStyle(ChatFormatting.GRAY)), false);
        } else {
            player.containerMenu.broadcastChanges();
        }
    }

    private static int targetDay(ServerLevel world, UUID playerId, boolean finalConvoy) {
        return StoryQuestService.getQuestInt(
                world,
                playerId,
                finalConvoy ? StoryQuestKeys.SHADOWS_FINAL_TARGET_DAY : StoryQuestKeys.SHADOWS_RESCUE_TARGET_DAY
        );
    }

    private static int scheduledEncounterKind(ServerLevel world, UUID playerId) {
        return StoryQuestService.getQuestInt(world, playerId, StoryQuestKeys.SHADOWS_RESCUE_KIND);
    }

    private static int currentWorldDay(ServerLevel world) {
        return world == null ? 0 : (int) (world.getOverworldClockTime() / 24000L);
    }

    private static boolean isNight(ServerLevel world) {
        if (world == null) {
            return false;
        }
        long dayTime = Math.floorMod(world.getOverworldClockTime(), 24000L);
        return dayTime >= 13000L && dayTime <= 23000L;
    }

    private static void moveEntityTo(Entity entity, double x, double y, double z, float yaw, float pitch) {
        if (entity == null) {
            return;
        }
        entity.setPos(x, y, z);
        entity.setYRot(yaw);
        entity.setXRot(pitch);
        entity.setYHeadRot(yaw);
        entity.setYBodyRot(yaw);
    }

    private static Component distressLabel(int kind) {
        return Component.translatable(
                kind == RESCUE_KIND_FINAL
                        ? "text.village-quest.special.surveyor_compass.mode.guild_convoy"
                        : "text.village-quest.special.surveyor_compass.mode.caravan_distress"
        );
    }

    private static BlockPos findEncounterAnchor(ServerLevel world, BlockPos origin, int merchantCount) {
        for (int attempt = 0; attempt < MAX_SPAWN_ATTEMPTS; attempt++) {
            double angle = world.getRandom().nextDouble() * Math.PI * 2.0;
            int distance = Mth.nextInt(world.getRandom(), MIN_RESCUE_DISTANCE, MAX_RESCUE_DISTANCE);
            int x = origin.getX() + Mth.floor(Math.cos(angle) * distance);
            int z = origin.getZ() + Mth.floor(Math.sin(angle) * distance);
            BlockPos base = safeSurface(world, x, z);
            if (isViableEncounterAnchor(world, base, merchantCount)) {
                return base;
            }
        }
        for (int direction = 0; direction < 8; direction++) {
            double angle = direction * (Math.PI / 4.0D);
            int x = origin.getX() + Mth.floor(Math.cos(angle) * MAX_RESCUE_DISTANCE);
            int z = origin.getZ() + Mth.floor(Math.sin(angle) * MAX_RESCUE_DISTANCE);
            BlockPos fallback = safeSurface(world, x, z);
            if (isViableEncounterAnchor(world, fallback, merchantCount)) {
                return fallback;
            }
        }
        return null;
    }

    private static BlockPos findNearbyEncounterAnchor(ServerLevel world, BlockPos origin, int merchantCount) {
        for (int attempt = 0; attempt < MAX_SPAWN_ATTEMPTS; attempt++) {
            double angle = world.getRandom().nextDouble() * Math.PI * 2.0D;
            int distance = Mth.nextInt(world.getRandom(), FAILED_SITE_RELOCATION_MIN_RADIUS,
                    FAILED_SITE_RELOCATION_MAX_RADIUS);
            BlockPos candidate = safeSurface(world,
                    origin.getX() + Mth.floor(Math.cos(angle) * distance),
                    origin.getZ() + Mth.floor(Math.sin(angle) * distance));
            if (isViableEncounterAnchor(world, candidate, merchantCount)) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean isViableEncounterAnchor(ServerLevel world, BlockPos anchor, int merchantCount) {
        return anchor != null
                && world.getWorldBorder().isWithinBounds(anchor)
                && hasDryEncounterFootprint(world, anchor)
                && findMerchantSpawnPlan(world, anchor, merchantCount).size() >= merchantCount;
    }

    private static List<BlockPos> findMerchantSpawnPlan(ServerLevel world, BlockPos anchor, int merchantCount) {
        if (world == null || anchor == null || merchantCount <= 0) {
            return List.of();
        }
        List<BlockPos> safeCandidates = new ArrayList<>();
        int phase = Math.floorMod(hashAnchor(anchor), MERCHANT_SPAWN_ANGLE_STEPS);
        for (int radius : MERCHANT_SPAWN_RADII) {
            for (int step = 0; step < MERCHANT_SPAWN_ANGLE_STEPS; step++) {
                double angle = (step + phase / (double) MERCHANT_SPAWN_ANGLE_STEPS)
                        * (Math.PI * 2.0D / MERCHANT_SPAWN_ANGLE_STEPS);
                int x = anchor.getX() + Mth.floor(Math.cos(angle) * radius);
                int z = anchor.getZ() + Mth.floor(Math.sin(angle) * radius);
                BlockPos candidate = safeSurface(world, x, z);
                if (candidate != null && world.getWorldBorder().isWithinBounds(candidate)
                        && !safeCandidates.contains(candidate)) {
                    safeCandidates.add(candidate);
                }
            }
        }
        return selectSpacedMerchantPositions(anchor, safeCandidates, merchantCount);
    }

    static List<BlockPos> selectSpacedMerchantPositions(BlockPos anchor,
                                                        List<BlockPos> candidates,
                                                        int merchantCount) {
        if (anchor == null || candidates == null || merchantCount <= 0) {
            return List.of();
        }
        List<BlockPos> selected = new ArrayList<>();
        for (BlockPos candidate : candidates) {
            if (candidate == null
                    || Math.abs(candidate.getY() - anchor.getY()) > ENCOUNTER_MAX_VERTICAL_DELTA
                    || !isMerchantSpawnFarEnough(candidate, selected)) {
                continue;
            }
            selected.add(candidate);
            if (selected.size() >= merchantCount) {
                return List.copyOf(selected);
            }
        }
        return List.of();
    }

    private static int hashAnchor(BlockPos anchor) {
        int value = anchor.getX() * 734_287_67 ^ anchor.getZ() * 912_931;
        return value ^ value >>> 16;
    }

    private static BlockPos findMerchantSpawn(ServerLevel world, BlockPos anchor, List<BlockPos> existingSpawns) {
        BlockPos closeSpawn = findSpacedRingSpawn(
                world,
                anchor,
                MERCHANT_SPAWN_MIN_RADIUS,
                MERCHANT_SPAWN_MAX_RADIUS,
                existingSpawns
        );
        if (closeSpawn != null) {
            return closeSpawn;
        }
        BlockPos widerSpawn = findSpacedRingSpawn(
                world,
                anchor,
                MERCHANT_SPAWN_MAX_RADIUS,
                MERCHANT_MAX_RADIUS,
                existingSpawns
        );
        // A partial encounter is retried by the caller. Never use the old unspaced
        // ring fallback: it could select a block already occupied by another merchant.
        return widerSpawn;
    }

    private static BlockPos findSpacedRingSpawn(ServerLevel world,
                                                BlockPos anchor,
                                                int minRadius,
                                                int maxRadius,
                                                List<BlockPos> existingSpawns) {
        for (int attempt = 0; attempt < MAX_SPAWN_ATTEMPTS * 3; attempt++) {
            double angle = world.getRandom().nextDouble() * Math.PI * 2.0;
            int distance = Mth.nextInt(world.getRandom(), minRadius, maxRadius);
            int x = anchor.getX() + Mth.floor(Math.cos(angle) * distance);
            int z = anchor.getZ() + Mth.floor(Math.sin(angle) * distance);
            BlockPos pos = safeSurface(world, x, z);
            if (pos != null
                    && Math.abs(pos.getY() - anchor.getY()) <= ENCOUNTER_MAX_VERTICAL_DELTA
                    && isMerchantSpawnFarEnough(pos, existingSpawns)) {
                return pos;
            }
        }
        return null;
    }

    private static boolean isMerchantSpawnFarEnough(BlockPos candidate, List<BlockPos> existingSpawns) {
        if (candidate == null || existingSpawns == null || existingSpawns.isEmpty()) {
            return true;
        }
        double minDistanceSquared = MERCHANT_SPAWN_MIN_DISTANCE * MERCHANT_SPAWN_MIN_DISTANCE;
        for (BlockPos existing : existingSpawns) {
            if (existing != null && candidate.distSqr(existing) < minDistanceSquared) {
                return false;
            }
        }
        return true;
    }

    private static BlockPos findRingSpawn(ServerLevel world, BlockPos anchor, int minRadius, int maxRadius) {
        for (int attempt = 0; attempt < MAX_SPAWN_ATTEMPTS; attempt++) {
            double angle = world.getRandom().nextDouble() * Math.PI * 2.0;
            int distance = Mth.nextInt(world.getRandom(), minRadius, maxRadius);
            int x = anchor.getX() + Mth.floor(Math.cos(angle) * distance);
            int z = anchor.getZ() + Mth.floor(Math.sin(angle) * distance);
            BlockPos pos = safeSurface(world, x, z);
            if (pos != null && Math.abs(pos.getY() - anchor.getY()) <= ENCOUNTER_MAX_VERTICAL_DELTA) {
                return pos;
            }
        }
        return anchor;
    }

    private static BlockPos safeSurface(ServerLevel world, int x, int z) {
        int topY = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos pos = new BlockPos(x, topY, z);
        if (!world.getBlockState(pos).isAir()) {
            pos = pos.above();
        }
        BlockPos belowPos = pos.below();
        BlockState feetState = world.getBlockState(pos);
        BlockState headState = world.getBlockState(pos.above());
        BlockState belowState = world.getBlockState(belowPos);
        if (!feetState.isAir() || !headState.isAir()) {
            return null;
        }
        if (belowState.isAir() || !belowState.getFluidState().isEmpty() || !belowState.isFaceSturdy(world, belowPos, net.minecraft.core.Direction.UP)) {
            return null;
        }
        return pos;
    }

    private static boolean hasDryEncounterFootprint(ServerLevel world, BlockPos center) {
        if (world == null || center == null) {
            return false;
        }
        int drySpots = 0;
        int levelSpots = 0;
        for (int dx = -ENCOUNTER_FOOTPRINT_RADIUS; dx <= ENCOUNTER_FOOTPRINT_RADIUS; dx += 2) {
            for (int dz = -ENCOUNTER_FOOTPRINT_RADIUS; dz <= ENCOUNTER_FOOTPRINT_RADIUS; dz += 2) {
                BlockPos sample = safeSurface(world, center.getX() + dx, center.getZ() + dz);
                if (sample != null) {
                    drySpots++;
                    if (Math.abs(sample.getY() - center.getY()) <= ENCOUNTER_MAX_VERTICAL_DELTA) {
                        levelSpots++;
                    }
                }
            }
        }
        return drySpots >= ENCOUNTER_MIN_LEVEL_SAMPLES && levelSpots >= ENCOUNTER_MIN_LEVEL_SAMPLES;
    }

    private static Entity findEntity(ServerLevel world, UUID entityId) {
        return world == null || entityId == null ? null : world.getEntity(entityId);
    }

    private static String playerTag(UUID playerId) {
        return "vq_trade_player_" + playerId.toString();
    }

    private static void refreshQuestUi(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return;
        }
        QuestBookHelper.refreshQuestBook(world, player);
        QuestTrackerService.refresh(world, player);
        QuestMasterUiService.refreshIfOpen(world, player);
    }
}
