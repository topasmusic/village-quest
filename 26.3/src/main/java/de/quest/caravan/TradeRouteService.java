package de.quest.caravan;

import de.quest.quest.EncounterEntityLifecycle;

import net.minecraft.util.Prediction;
import static de.quest.caravan.TradeRouteData.*;
import static de.quest.caravan.TradeRouteSurveyData.*;
import static de.quest.caravan.TradeRouteSurfaceResolver.*;

import de.quest.caravan.TradeRouteGeometry.FerryBoarding;
import de.quest.caravan.TradeRouteGeometry.FerryState;
import de.quest.caravan.TradeRouteGeometry.RoutePoint;
import de.quest.caravan.TradeRouteGeometry.RouteSurveyPoint;
import de.quest.archive.GuildArchiveService;
import de.quest.archive.GuildArchiveService.ArchiveItem;
import de.quest.content.story.ShadowsTradeRoadEncounterService;
import de.quest.config.VillageQuestServerConfig;
import de.quest.config.ClientPreferenceService;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.economy.CurrencyService;
import de.quest.economy.ProsperityService;
import de.quest.entity.CaravanMerchantEntity;
import de.quest.entity.CaravanPackMuleEntity;
import de.quest.entity.TraitorEntity;
import de.quest.network.Payloads;
import de.quest.network.VillageNetworkPayloads;
import de.quest.quest.QuestBookHelper;
import de.quest.quest.QuestTrackerService;
import de.quest.quest.DifficultyObjectiveMode;
import de.quest.quest.DifficultyObjectiveState;
import de.quest.quest.story.StoryArcType;
import de.quest.quest.story.StoryQuestKeys;
import de.quest.quest.story.StoryQuestService;
import de.quest.quest.story.VillageProjectService;
import de.quest.quest.story.VillageProjectType;
import de.quest.quest.special.SurveyorCompassQuestService;
import de.quest.questmaster.QuestMasterUiService;
import de.quest.registry.ModEntities;
import de.quest.registry.ModItems;
import de.quest.reputation.ReputationService;
import de.quest.shrine.VillageBondService;
import de.quest.shrine.VillageContactService;
import de.quest.shrine.VillageBondType;
import de.quest.village.VillageLifeState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.AABB;

/**
 * Persistent trade-route simulation for the Caravan Yard.
 *
 * <p>Routes advance virtually even when their chunks are unloaded. A physical merchant group is only
 * materialized while a player is close to the calculated position. This keeps long routes visible without
 * permanently loading every chunk between two villages.</p>
 */
public final class TradeRouteService {
    public static final int MAX_ROUTES = 5;
    public static final int MAX_WAYPOINTS = 48;
    public static final int PROGRESS_MAX = 10_000;

    private static final String HOME_X = "home_x";
    private static final String HOME_Z = "home_z";
    private static final String HOME_BOUND = "home_bound";
    private static final String HOME_PLAYER_YARD = "home_player_yard";
    private static final String ROUTE_COUNT = "route_count";
    private static final String ROUTE_PREFIX = "route_";
    private static final String STOPPED_SUFFIX = "_stopped";
    private static final String SURVEY_ROUTE = "survey_route";
    private static final String SURVEY_POINT_COUNT = "survey_point_count";
    private static final String SURVEY_POINT_PREFIX = "survey_point_";
    private static final String SURVEY_WAS_STOPPED = "survey_was_stopped";
    private static final String ESCROW = "network_escrow";
    private static final String TUTORIAL_EVENT_SEEN = "network_tutorial_event_seen";
    private static final String WARDEN_CHARGES = "network_warden_charges";
    private static final String WARDEN_USE_DAY = "network_warden_use_day";
    private static final String LEDGER_GRANT_RECORDED = "migration.1_23_0.caravan_ledger_granted";
    private static final String TAG_ROUTE_CARAVAN = "vq_trade_route_caravan";
    private static final String TAG_ROUTE_PACK_MULE = "vq_trade_route_pack_mule";
    private static final String TAG_ROUTE_ATTACKER = "vq_trade_route_attacker";
    private static final String TAG_ROUTE_OWNER_PREFIX = "vq_trade_route_owner_";
    private static final String TAG_ROUTE_INDEX_PREFIX = "vq_trade_route_index_";
    private static final String TAG_LOGICAL_MEMBER_PREFIX = "vq_crew_member_";

    public static de.quest.reputation.ReputationDamageAdapter.ProtectedVictim socialVictim(ServerLevel world, net.minecraft.world.entity.LivingEntity entity) {
        RouteKey key = ENTITY_ROUTES.get(entity.getUUID());
        if (key == null || !entity.entityTags().contains(TAG_ROUTE_CARAVAN)) return null;
        boolean mule = entity instanceof CaravanPackMuleEntity;
        if (!mule && !(entity instanceof CaravanMerchantEntity)) return null;
        CaravanRole role = mule ? null : ((CaravanMerchantEntity) entity).getCrewRole();
        var ownerData = data(world, key.ownerId());
        if (key.routeIndex() < 0 || key.routeIndex() >= Math.min(MAX_ROUTES, ownerData.getTradeRouteInt(ROUTE_COUNT))) return null;
        var member = CaravanCrewLifecycle.resolve(ownerData, key.routeIndex(), role);
        if (member.dead() || !entity.entityTags().contains(TAG_LOGICAL_MEMBER_PREFIX + member.id())) return null;
        // A caravan serves its saved destination even on the road or at its owner's yard.
        var village = de.quest.village.VillageLifeState.VillageKey.overworld(
                routeInt(ownerData, key.routeIndex(), "x"), routeInt(ownerData, key.routeIndex(), "z"));
        return new de.quest.reputation.ReputationDamageAdapter.ProtectedVictim(member.id(), mule
                ? de.quest.reputation.ReputationDamageAdapter.VictimKind.MULE : de.quest.reputation.ReputationDamageAdapter.VictimKind.CREW,
                village, key.ownerId(), TradeRouteData.connectionId(ownerData, key.routeIndex()));
    }

    public static void reactToAggression(ServerLevel world, de.quest.reputation.ReputationDamageAdapter.ProtectedVictim victim,
                                         de.quest.reputation.ReputationIncidentService.IncidentResult incident) {
        if (victim.owner() == null || victim.connection() == null || incident.attacker() == null) return;
        PlayerQuestData ownerData = data(world, victim.owner());
        int count = Math.min(MAX_ROUTES, ownerData.getTradeRouteInt(ROUTE_COUNT));
        for (int route = 0; route < count; route++) if (victim.connection().equals(TradeRouteData.connectionId(ownerData, route))) {
            CaravanRuntime runtime = ACTIVE_CARAVANS.get(new RouteKey(victim.owner(), route));
            if (runtime == null) return;
            BlockPos anchor = resolveRouteSurface(world, ownerData, route, runtime.lastActual == null ? runtime.lastExpected : runtime.lastActual, 2);
            if (anchor != null) {
                long tick = QuestState.get(world.getServer()).socialServerTick();
                if (incident.outcome() == de.quest.reputation.ReputationIncidentService.Outcome.WARN)
                    CaravanProtectionService.warn(victim.connection(), incident.attacker(), anchor, tick);
                else CaravanProtectionService.react(victim.connection(), incident.attacker(), anchor, tick);
            }
            return;
        }
    }

    private static boolean defendCaravan(ServerLevel world, RouteKey key, PlayerQuestData data, CaravanRuntime runtime,
                                        List<CaravanMerchantEntity> merchants) {
        long tick = QuestState.get(world.getServer()).socialServerTick();
        var response = CaravanProtectionService.response(TradeRouteData.connectionId(data, key.routeIndex()), tick);
        if (response == null) return false;
        List<RouteSurveyPoint> path = hasV2Geometry(data, key.routeIndex()) ? routePathWithModes(data, key.routeIndex()) : List.of();
        for (CaravanMerchantEntity merchant : merchants) {
            ServerPlayer attacker = response.attackers().keySet().stream().sorted().map(id -> world.getServer().getPlayerList().getPlayer(id))
                    .filter(player -> player != null && player.isAlive() && !player.isSpectator() && player.level() == world)
                    .filter(player -> CaravanProtectionService.mayChase(response, player.getUUID(), merchant.blockPosition(), player.blockPosition(), tick,
                            path.isEmpty() || TradeRouteNavigationPolicy.withinSurveyCorridor(path,
                                    new RoutePoint(player.getBlockX(), player.getBlockY(), player.getBlockZ()))))
                    .min(java.util.Comparator.comparingDouble(merchant::distanceToSqr)).orElse(null);
            if (merchant.getCrewRole() == CaravanRole.GUARD && attacker != null) {
                merchant.refreshEncounterControl(true);
                merchant.tryDefendAgainst(world, attacker);
                BlockPos target = resolveRouteSurface(world, data, key.routeIndex(), attacker.blockPosition(), 2);
                if (target != null && response.anchor().distSqr(target) <= 24 * 24)
                    responseMove(world, merchant, target, .85, response.anchor(), path);
                else merchant.getNavigation().stop();
            } else {
                merchant.refreshEncounterControl(false);
                ServerPlayer threat = CaravanProtectionService.threats(response, tick).stream().map(id -> world.getServer().getPlayerList().getPlayer(id))
                        .filter(player -> player != null && player.level() == world && player.isAlive())
                        .min(java.util.Comparator.comparingDouble(merchant::distanceToSqr)).orElse(null);
                BlockPos retreat = response.anchor();
                if (threat != null) {
                    double dx = response.anchor().getX() - threat.getX(), dz = response.anchor().getZ() - threat.getZ(), length = Math.hypot(dx, dz);
                    if (length > .1) {
                        BlockPos candidate = response.anchor().offset((int) Math.round(dx / length * 8), 0, (int) Math.round(dz / length * 8));
                        BlockPos safe = resolveRouteSurface(world, data, key.routeIndex(), candidate, 2);
                        if (safe != null && response.anchor().distSqr(safe) <= 24 * 24) retreat = safe;
                    }
                }
                if (world.hasChunkAt(retreat)) responseMove(world, merchant, retreat, .8, response.anchor(), path);
                else merchant.getNavigation().stop();
            }
        }
        if (runtime.packMuleId != null && findEntity(world, runtime.packMuleId) instanceof CaravanPackMuleEntity mule) {
            if (world.hasChunkAt(response.anchor())) responseMove(world, mule, response.anchor(), .75, response.anchor(), path);
            else mule.getNavigation().stop();
        }
        return true;
    }

    private static void responseMove(ServerLevel world, net.minecraft.world.entity.PathfinderMob mob, BlockPos target,
                                     double speed, BlockPos anchor, List<RouteSurveyPoint> survey) {
        if (anchor.distSqr(mob.blockPosition()) > 24 * 24 || anchor.distSqr(target) > 24 * 24) { mob.getNavigation().stop(); return; }
        // Keep Vanilla's navigation region entirely within already loaded chunks as well.
        int minX = (Math.min(mob.getBlockX(), target.getX()) - 32) >> 4, maxX = (Math.max(mob.getBlockX(), target.getX()) + 32) >> 4;
        int minZ = (Math.min(mob.getBlockZ(), target.getZ()) - 32) >> 4, maxZ = (Math.max(mob.getBlockZ(), target.getZ()) + 32) >> 4;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) if (!world.hasChunk(x, z)) { mob.getNavigation().stop(); return; }
        boolean requested = mob.getNavigation().moveTo(target.getX() + .5, target.getY(), target.getZ() + .5, speed);
        Path path = mob.getNavigation().getPath();
        if (!requested || path == null || !survey.isEmpty() && !navigationPathFollowsSurvey(world, path, survey)) { mob.getNavigation().stop(); return; }
        for (int i = 0; i < path.getNodeCount(); i++) {
            var node = path.getNode(i);
            if (anchor.distSqr(new BlockPos(node.x, node.y, node.z)) > 24 * 24) { mob.getNavigation().stop(); return; }
        }
    }

    public static void onCaravanDeath(ServerLevel world, net.minecraft.world.entity.LivingEntity entity) {
        if (!CaravanCrewLifecycle.mortalityEnabled()) return;
        RouteKey key = ENTITY_ROUTES.get(entity.getUUID());
        var victim = socialVictim(world, entity); if (key == null || victim == null) return;
        PlayerQuestData ownerData = data(world, key.ownerId());
        CaravanRole role = entity instanceof CaravanMerchantEntity merchant ? merchant.getCrewRole() : null;
        if (!CaravanCrewLifecycle.recordDeath(ownerData, key.routeIndex(), role, victim.logicalId())) return;
        if (event(ownerData, key.routeIndex()) != null) clearEventForMapOnlyMode(world, key, ownerData);
        UUID connection = TradeRouteData.connectionId(ownerData, key.routeIndex());
        TradeGuildService.onCrewJourneyLost(world, key.ownerId(), key.routeIndex());
        var dispatch = RegionalDispatchLedger.read(ownerData);
        if (dispatch != null) {
            boolean currentSource = connection.equals(dispatch.sourceConnection()) && (dispatch.stage() == RegionalDispatchLedger.Stage.WAITING_AT_SOURCE
                    || dispatch.stage() == RegionalDispatchLedger.Stage.LEG_ONE);
            boolean currentTarget = connection.equals(dispatch.targetConnection()) && (dispatch.stage() == RegionalDispatchLedger.Stage.WAITING_AT_HUB
                    || dispatch.stage() == RegionalDispatchLedger.Stage.LEG_TWO);
            if ((currentSource || currentTarget) && RegionalDispatchLedger.cancelForRemovedRoute(ownerData, connection))
                RegionalDispatchService.onCancelled(world, key.ownerId(), ownerData, RegionalDispatchLedger.read(ownerData));
        }
        if (GuildConvoyService.currentLeg(world, key.ownerId(), connection)) GuildConvoyService.onRouteRemoved(world, key.ownerId(), connection);
        ServerPlayer owner = world.getServer().getPlayerList().getPlayer(key.ownerId());
        if (owner != null && ClientPreferenceService.caravanEventNotifications(owner))
            owner.sendSystemMessage(Component.translatable("message.village-quest.caravan_crew.life_lost", entity.getDisplayName()), false);
        ENTITY_ROUTES.remove(entity.getUUID()); QuestState.get(world.getServer()).setDirty();
    }

    private static List<CaravanRole> desiredRoles(ServerLevel world, RouteKey key, PlayerQuestData data) {
        int count = desiredMerchantCount(world, key.ownerId()); List<CaravanRole> roles = new ArrayList<>();
        if (count > 0) roles.add(CaravanRole.MASTER);
        if (count > 1) roles.add(CaravanRole.TRADER);
        if (count > 2) roles.add(CaravanRole.GUARD);
        if (!roles.isEmpty() && event(data, key.routeIndex()) == TradeRouteEventType.MISSING_COURIER) roles.set(roles.size() - 1, CaravanRole.COURIER);
        roles.removeIf(role -> CaravanCrewLifecycle.resolve(data, key.routeIndex(), role).dead()); return roles;
    }

    private static void safeCrewDeparture(ServerLevel world, UUID owner, PlayerQuestData data, int routeIndex) {
        if (CaravanCrewLifecycle.onSafeDeparture(data, routeIndex,
                settlementAvailable(world, data, routeIndex) && !isStopped(data, routeIndex) && activeSurveyIndex(data) != routeIndex)) {
            removeRuntime(world, new RouteKey(owner, routeIndex)); QuestState.get(world.getServer()).setDirty();
        }
    }
    private static final int MATERIALIZE_RADIUS = 104;
    private static final int DESPAWN_RADIUS = 136;
    private static final int EVENT_INTERACTION_RADIUS = 24;
    private static final int CARAVAN_SPAWN_SEARCH_RADIUS = 18;
    private static final int CARAVAN_CROWD_RADIUS = 18;
    private static final int CARAVAN_MAX_ROUTE_DRIFT = 96;
    private static final int CARAVAN_SOFT_REGROUP_DISTANCE = 18;
    private static final int CARAVAN_HARD_REGROUP_DISTANCE = 48;
    private static final int CARAVAN_VISIBLE_RECOVERY_RADIUS = 36;
    private static final int CARAVAN_STUCK_SECONDS = 9;
    private static final int CARAVAN_RECOVERY_GRACE_SECONDS = 5;
    private static final int CARAVAN_MAX_RECOVERIES = 2;
    static final int FERRY_DOCK_SEARCH_RADIUS = 8;
    private static final double FERRY_BOARDING_DISTANCE_SQR = 3.5 * 3.5;
    private static final double FERRY_GROUP_READY_DISTANCE_SQR = 12.0 * 12.0;
    private static final int MATERIALIZATION_RETRY_TICKS = 20 * 15;
    private static final double CARAVAN_MIN_MOVEMENT_SQR = 0.35 * 0.35;
    private static final double CARAVAN_TARGET_DISTANCE_SQR = 6.0 * 6.0;
    private static final int NPC_DESPAWN_TICKS = 20 * 60 * 60;
    private static final int MAP_UPDATE_TICKS = 20;
    private static final int ORPHAN_SWEEP_INTERVAL_TICKS = 20 * 30;
    private static final int OFFLINE_OWNER_BUDGET = 8;
    private static final int MAX_OFFLINE_CATCH_UP_SECONDS = 300;
    private static final String LAST_SIMULATION_SECOND = "network_last_simulation_second";
    private static final int STORM_CAMP_SECONDS = 30;
    private static final int YARD_CONFIRM_TICKS = 20 * 30;
    private static final int YARD_CONFIRM_DISTANCE_SQR = 4 * 4;

    private static final Map<RouteKey, CaravanRuntime> ACTIVE_CARAVANS = new HashMap<>();
    private static final Map<RouteKey, Long> MATERIALIZATION_RETRY_AT = new HashMap<>();
    private static final Map<UUID, RouteKey> ENTITY_ROUTES = new HashMap<>();
    private static final Map<UUID, RouteKey> ATTACKER_ROUTES = new HashMap<>();
    private static final Set<UUID> MAP_VIEWERS = new HashSet<>();
    private static final RouteMapActionGate MAP_ACTION_GATE = new RouteMapActionGate();
    private static final Set<UUID> MINIMAP_VIEWERS = new HashSet<>();
    private static final Map<UUID, YardConfirmation> YARD_CONFIRMATIONS = new HashMap<>();
    private static final Map<UUID, TraderSession> TRADER_SESSIONS = new HashMap<>();
    private static final int MAX_TRACKED_SURVEYS = 32;
    private static final int SURVEY_OBSERVERS_PER_TICK = 4;
    private static final Map<UUID, SurveySession> SURVEYS = new java.util.LinkedHashMap<>();
    private static final Map<UUID, SurveyFeedback> SURVEY_FEEDBACK = new HashMap<>();

    private record SurveyFeedback(ServerLevel world, int route, Component message) {}
    private static int surveyCursor;

    private record SurveyAnchors(RoutePoint home, RoutePoint destination) {}

    private record SurveyInstall(SurveyAnchors anchors, List<RouteSurveyPoint> raw,
                                 List<RouteSurveyPoint> waypoints, TradeRouteSurveyValidation validation) {}

    private static final class SurveySession {
        final ServerLevel world;
        final int route;
        final TradeRouteSurveyTerrain terrain;
        SurveyInstall install;

        SurveySession(ServerLevel world, int route) {
            this.world = world;
            this.route = route;
            terrain = new TradeRouteSurveyTerrain(world);
        }
    }

    private static int offlineOwnerCursor;

    private TradeRouteService() {}

    public static void onServerTick(MinecraftServer server) {
        if (server == null) {
            return;
        }
        ServerLevel world = server.overworld();
        long gameTime = world.getGameTime();
        tickSurveys(world, gameTime);
        if (gameTime % 20L != 0L) {
            return;
        }

        QuestState state = QuestState.get(server);
        int currentSecond = (int) Math.min(Integer.MAX_VALUE, gameTime / 20L);
        List<Map.Entry<UUID, PlayerQuestData>> offlineOwners = new ArrayList<>();
        for (Map.Entry<UUID, PlayerQuestData> entry : state.getPlayersView().entrySet()) {
            UUID ownerId = entry.getKey();
            PlayerQuestData data = entry.getValue();
            if (ownerId == null || data == null || !hasHome(data) || !hasRouteAccess(world, ownerId)) {
                continue;
            }
            if (server.getPlayerList().getPlayer(ownerId) != null) {
                tickOwnerRoutes(world, ownerId, data, currentSecond, true);
            } else {
                offlineOwners.add(entry);
            }
        }
        offlineOwners.sort(Map.Entry.comparingByKey());
        int offlineCount = offlineOwners.size();
        int budget = Math.min(OFFLINE_OWNER_BUDGET, offlineCount);
        for (int offset = 0; offset < budget; offset++) {
            int selected = Math.floorMod(offlineOwnerCursor + offset, offlineCount);
            Map.Entry<UUID, PlayerQuestData> entry = offlineOwners.get(selected);
            tickOwnerRoutes(world, entry.getKey(), entry.getValue(), currentSecond, false);
        }
        if (offlineCount > 0) {
            offlineOwnerCursor = Math.floorMod(offlineOwnerCursor + budget, offlineCount);
        } else {
            offlineOwnerCursor = 0;
        }

        cleanupInactiveCaravans(world);
        tickMapViewers(world, gameTime);
    }

    public static void resetRuntimeState() {
        ACTIVE_CARAVANS.clear();
        MATERIALIZATION_RETRY_AT.clear();
        ENTITY_ROUTES.clear();
        ATTACKER_ROUTES.clear();
        MAP_VIEWERS.clear();
        MAP_ACTION_GATE.clear();
        MINIMAP_VIEWERS.clear();
        YARD_CONFIRMATIONS.clear();
        TRADER_SESSIONS.clear();
        offlineOwnerCursor = 0;
        SURVEYS.clear();
        SURVEY_FEEDBACK.clear();
        surveyCursor = 0;
    }

    private static SurveySession surveySession(ServerLevel world, UUID owner, int route) {
        SurveySession current = SURVEYS.get(owner);
        if (current != null && current.world == world && current.route == route) return current;
        if (current == null && SURVEYS.size() >= MAX_TRACKED_SURVEYS) return null;
        SurveySession session = new SurveySession(world, route);
        SURVEYS.put(owner, session);
        return session;
    }

    private static void tickSurveys(ServerLevel world, long tick) {
        var players = world.getServer().getPlayerList();
        if (tick % 20 == 0) {
            SURVEYS.entrySet().removeIf(entry -> {
                ServerPlayer player = players.getPlayer(entry.getKey());
                return player == null || player.level() != world
                        || activeSurveyIndex(data(world, entry.getKey())) != entry.getValue().route;
            });
            var saved = QuestState.get(world.getServer()).getPlayersView();
            for (ServerPlayer player : players.getPlayers()) {
                PlayerQuestData routeData = saved.get(player.getUUID());
                int route = routeData == null ? -1 : activeSurveyIndex(routeData);
                if (route >= 0 && player.level() == world) surveySession(world, player.getUUID(), route);
            }
        }
        if (SURVEYS.isEmpty()) return;
        var owners = List.copyOf(SURVEYS.keySet());
        int count = Math.min(SURVEY_OBSERVERS_PER_TICK, owners.size());
        for (int i = 0; i < count; i++) {
            UUID owner = owners.get(Math.floorMod(surveyCursor + i, owners.size()));
            ServerPlayer player = players.getPlayer(owner);
            SurveySession session = SURVEYS.get(owner);
            if (player == null || player.level() != world || session == null) continue;
            session.terrain.observeAround(player.blockPosition(), 28);
            if (session.install != null) advanceSurveyInstall(world, player, session);
        }
        surveyCursor = Math.floorMod(surveyCursor + count, owners.size());
    }

    public static void onSurveyBlockChanged(ServerLevel world, BlockPos pos) {
        if (!world.getServer().isSameThread()) {
            BlockPos changed = pos.immutable();
            world.getServer().execute(() -> onSurveyBlockChanged(world, changed));
            return;
        }
        if (SURVEYS.isEmpty()) return;
        for (SurveySession session : SURVEYS.values()) {
            if (session.world != world) continue;
            session.terrain.invalidate(pos);
            if (session.install != null) session.install.validation().terrainChanged(pos);
        }
    }

    private static void tickOwnerRoutes(ServerLevel world,
                                        UUID ownerId,
                                        PlayerQuestData data,
                                        int currentSecond,
                                        boolean ownerOnline) {
        if (de.quest.shrine.VillageIntroRequestService.blocksActions(world,ownerId)) return;
        int lastSecond = data.getTradeRouteInt(LAST_SIMULATION_SECOND);
        int catchUp = TradeRouteSchedulingPolicy.catchUpSeconds(
                lastSecond, currentSecond, MAX_OFFLINE_CATCH_UP_SECONDS);
        int routeCount = Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT));
        if (ownerOnline && routeCount > 0) {
            de.quest.economy.CaravanIncomeLedger.onlineSecond(data);
            QuestState.get(world.getServer()).setDirty();
        }
        for (int routeIndex = 0; routeIndex < routeCount; routeIndex++) {
            if (!CaravanCrewData.isComplete(data, routeIndex)
                    || data.getTradeRouteString(routeKey(routeIndex, "connection_id")).isBlank()) {
                CaravanCrewData.ensure(data, routeIndex);
                QuestState.get(world.getServer()).setDirty();
            }
            if (routeInt(data, routeIndex, "village_index") == 0) {
                int villageIndex = VillageBondService.historicalVillageIndex(data,
                        "minecraft:overworld", routeInt(data, routeIndex, "x"),
                        routeInt(data, routeIndex, "z"));
                if (villageIndex >= 0) {
                    setRouteInt(data, routeIndex, "village_index", villageIndex + 1);
                    QuestState.get(world.getServer()).setDirty();
                }
            }
        }
        if (catchUp > 0) {
            for (int routeIndex = 0; routeIndex < routeCount; routeIndex++) {
                advanceOfflineRoute(world, ownerId, data, routeIndex, catchUp);
            }
        }
        if (ownerOnline) {
            for (int routeIndex = 0; routeIndex < routeCount; routeIndex++) {
                tickRoute(world, ownerId, data, routeIndex);
            }
        }
        RegionalDispatchService.onOwnerTick(world, ownerId, data);
        GuildConvoyService.onOwnerTick(world, ownerId, data);
        int nextSecond = ownerOnline || lastSecond <= 0 || catchUp == 0
                ? currentSecond
                : Math.min(currentSecond, lastSecond + catchUp);
        if (lastSecond != nextSecond) {
            data.setTradeRouteInt(LAST_SIMULATION_SECOND, nextSecond);
            QuestState.get(world.getServer()).setDirty();
        }
    }

    public static void despawnAll(ServerLevel world) {
        if (world != null) {
            for (CaravanRuntime runtime : ACTIVE_CARAVANS.values()) {
                discardRuntimeEntities(world, runtime);
            }
            for (Entity entity : allEntities(world)) {
                if (entity.entityTags().contains(TAG_ROUTE_CARAVAN)
                        || entity.entityTags().contains(TAG_ROUTE_ATTACKER)) {
                    entity.discard();
                }
            }
        }
        resetRuntimeState();
    }

    public static void handleDisconnect(UUID playerId) {
        SURVEYS.remove(playerId);
        SURVEY_FEEDBACK.remove(playerId);
        if (playerId != null) {
            MAP_VIEWERS.remove(playerId);
            MAP_ACTION_GATE.disconnect(playerId);
            MINIMAP_VIEWERS.remove(playerId);
            YARD_CONFIRMATIONS.remove(playerId);
            TRADER_SESSIONS.remove(playerId);
        }
    }

    public static boolean hasCaravanYard(ServerLevel world, UUID playerId) {
        return world != null
                && playerId != null
                && VillageProjectService.isUnlocked(world, playerId, VillageProjectType.CARAVAN_YARD);
    }

    public static boolean hasRouteAccess(ServerLevel world, UUID playerId) {
        return world != null && playerId != null
                && (hasCaravanYard(world, playerId)
                || VillageProjectService.isUnlocked(world, playerId, VillageProjectType.MARKET_CHARTER)
                || de.quest.kingdom.KingdomStoryProgress.hasLocalRoutePermit(data(world,playerId)));
    }

    public static int routeCapacity(ServerLevel world, UUID playerId) {
        return hasCaravanYard(world, playerId) ? MAX_ROUTES : hasRouteAccess(world, playerId) ? 1 : 0;
    }

    public enum FreightOrigin { UNREGISTERED, MATCHING, OTHER }

    public static FreightOrigin freightOrigin(ServerLevel world,UUID owner,VillageLifeState.VillageKey village) {
        var data=data(world,owner);
        if (!hasHome(data)) return FreightOrigin.UNREGISTERED;
        return !isPlayerYard(data) && village.anchorX()==data.getTradeRouteInt(HOME_X)
                && village.anchorZ()==data.getTradeRouteInt(HOME_Z) ? FreightOrigin.MATCHING : FreightOrigin.OTHER;
    }

    public static boolean surveyingRoute(ServerLevel world,UUID owner,int route) {
        return route>=0 && activeSurveyIndex(data(world,owner))==route;
    }

    static boolean dispatchReady(ServerLevel world, PlayerQuestData data, int routeIndex) {
        return world != null && data != null && routeIndex >= 0
                && routeIndex < Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT))
                && routeAvailability(world, data, routeIndex) == TradeRouteAvailability.Reason.ACTIVE;
    }

    /** Read-only support report for players and maintainers. */
    public static List<Component> diagnostics(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return List.of(Component.translatable("command.village-quest.diagnose.unavailable")
                    .withStyle(ChatFormatting.RED));
        }
        UUID ownerId = player.getUUID();
        PlayerQuestData data = data(world, ownerId);
        VillageQuestServerConfig config = VillageQuestServerConfig.get();
        List<Component> report = new ArrayList<>();
        report.add(Component.translatable("command.village-quest.diagnose.header", player.getDisplayName())
                .withStyle(ChatFormatting.GOLD));
        report.add(Component.translatable("command.village-quest.diagnose.reset",
                        config.resetZone().getId(),
                        String.format(java.util.Locale.ROOT, "%02d:00", config.dailyResetHour()),
                        config.weeklyResetDay().name(),
                        String.format(java.util.Locale.ROOT, "%02d:00", config.weeklyResetHour()))
                .withStyle(ChatFormatting.GRAY));
        report.add(Component.translatable("command.village-quest.diagnose.config",
                        config.caravanVisualMode().name(), config.allowPlayerCaravanYards())
                .withStyle(ChatFormatting.GRAY));

        if (!hasHome(data)) {
            report.add(Component.translatable("command.village-quest.diagnose.home_missing")
                    .withStyle(ChatFormatting.YELLOW));
        } else {
            report.add(Component.translatable("command.village-quest.diagnose.home",
                            Component.translatable(isPlayerYard(data)
                                    ? "text.village-quest.trade_route.node.homestead"
                                    : "text.village-quest.trade_route.node.caravan_yard"),
                            data.getTradeRouteInt(HOME_X), data.getTradeRouteInt(HOME_Z))
                    .withStyle(ChatFormatting.GREEN));
        }

        int count = Math.min(MAX_ROUTES, Math.max(0, data.getTradeRouteInt(ROUTE_COUNT)));
        report.add(Component.translatable("command.village-quest.diagnose.routes",
                        count, routeCapacity(world, ownerId), incomeToday(world, ownerId), escrow(world, ownerId))
                .withStyle(count > routeCapacity(world, ownerId) ? ChatFormatting.RED : ChatFormatting.GRAY));
        for (int routeIndex = 0; routeIndex < count; routeIndex++) {
            RouteKey key = new RouteKey(ownerId, routeIndex);
            CaravanRuntime runtime = ACTIVE_CARAVANS.get(key);
            int physical = livingMerchantCount(world, runtime);
            TradeRouteEventType routeEvent = event(data, routeIndex);
            report.add(Component.translatable("command.village-quest.diagnose.route",
                            routeName(data, routeIndex),
                            isStopped(data, routeIndex)
                                    ? Component.translatable("text.village-quest.trade_route.paused")
                                    : status(data, routeIndex).label(),
                            clampProgress(routeInt(data, routeIndex, "progress")) / 100,
                            quality(data, routeIndex),
                            routeWaypoints(data, routeIndex).size(),
                            physical,
                            routeEvent == null
                                    ? Component.translatable("text.village-quest.trade_route.event.none")
                                    : routeEvent.label())
                    .withStyle(runtime != null && runtime.stuckSeconds >= CARAVAN_STUCK_SECONDS / 2
                            ? ChatFormatting.YELLOW : ChatFormatting.GRAY));
        }

        int tagged = 0;
        int orphaned = 0;
        int stuck = 0;
        for (Entity entity : allEntities(world)) {
            if (!entity.entityTags().contains(ownerTag(ownerId))
                    || (!entity.entityTags().contains(TAG_ROUTE_CARAVAN)
                    && !entity.entityTags().contains(TAG_ROUTE_ATTACKER))) {
                continue;
            }
            tagged++;
            RouteKey key = ENTITY_ROUTES.get(entity.getUUID());
            if (key == null) key = ATTACKER_ROUTES.get(entity.getUUID());
            CaravanRuntime runtime = key == null ? null : ACTIVE_CARAVANS.get(key);
            if (runtime == null || (!runtime.merchantIds.contains(entity.getUUID())
                    && !runtime.attackerIds.contains(entity.getUUID())
                    && !entity.getUUID().equals(runtime.packMuleId))) {
                orphaned++;
            }
        }
        for (Map.Entry<RouteKey, CaravanRuntime> entry : ACTIVE_CARAVANS.entrySet()) {
            if (entry.getKey().ownerId().equals(ownerId)
                    && entry.getValue().stuckSeconds >= CARAVAN_STUCK_SECONDS / 2) {
                stuck++;
            }
        }
        report.add(Component.translatable("command.village-quest.diagnose.entities", tagged, orphaned, stuck)
                .withStyle(orphaned > 0 ? ChatFormatting.RED : stuck > 0 ? ChatFormatting.YELLOW : ChatFormatting.GREEN));
        report.add(Component.translatable("command.village-quest.diagnose.cache")
                .withStyle(ChatFormatting.DARK_GRAY));
        return List.copyOf(report);
    }

    public static void initializeProvisionalNetwork(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null || !hasRouteAccess(world, player.getUUID())) {
            return;
        }
        PlayerQuestData data = data(world, player.getUUID());
        ShadowsTradeRoadEncounterService.VillageMarker village =
                ShadowsTradeRoadEncounterService.currentVillage(world, player.blockPosition());
        if (!hasHome(data) && village != null
                && villageInhabitantStatus(world, village) == VillageInhabitantPolicy.Status.INHABITED) {
            bindVillageHome(data, village.centerX(), village.centerZ());
        }
        grantLedger(world, player);
        QuestState.get(world.getServer()).setDirty();
        player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.provisional_unlocked")
                .withStyle(ChatFormatting.GOLD), false);
    }

    public static void initializeCaravanYard(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return;
        }
        PlayerQuestData data = data(world, player.getUUID());
        ShadowsTradeRoadEncounterService.VillageMarker village =
                ShadowsTradeRoadEncounterService.currentVillage(world, player.blockPosition());
        if (!hasHome(data) && village != null
                && villageInhabitantStatus(world, village) == VillageInhabitantPolicy.Status.INHABITED) {
            bindVillageHome(data, village.centerX(), village.centerZ());
        }
        grantLedger(world, player);
        QuestState.get(world.getServer()).setDirty();
        player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.yard_unlocked")
                .withStyle(ChatFormatting.GOLD), false);
    }

    public static InteractionResult useLedger(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return InteractionResult.PASS;
        }
        if (!hasRouteAccess(world, player.getUUID())) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.locked")
                    .withStyle(ChatFormatting.GRAY), false);
            return InteractionResult.FAIL;
        }
        collectEscrow(world, player);
        if (player.isShiftKeyDown()) {
            PlayerQuestData data = data(world, player.getUUID());
            if (activeSurveyIndex(data) >= 0) {
                markSurveyWaypoint(world, player);
            } else {
                registerCurrentVillage(world, player);
            }
        } else {
            openMap(world, player);
        }
        return InteractionResult.SUCCESS;
    }

    public static boolean registerCurrentVillage(ServerLevel world, ServerPlayer player) {
        if (!canMutateRoute(world, player)) return false;
        if (!hasRouteAccess(world, player.getUUID())) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.locked")
                    .withStyle(ChatFormatting.GRAY), false);
            return false;
        }
        ShadowsTradeRoadEncounterService.VillageMarker village =
                ShadowsTradeRoadEncounterService.currentVillage(world, player.blockPosition());
        if (village == null) {
            if (de.quest.kingdom.LivingKingdomsState.get(world.getServer()).isAmbiguousAt(
                    world.dimension().identifier().toString(), player.blockPosition())) {
                player.sendSystemMessage(Component.translatable("message.village-quest.kingdom.ambiguous")
                        .withStyle(ChatFormatting.GOLD), false);
                return false;
            }
            return registerPlayerYard(world, player);
        }
        VillageInhabitantPolicy.Status inhabitants = villageInhabitantStatus(world, village);
        if (inhabitants != VillageInhabitantPolicy.Status.INHABITED) {
            String key = inhabitants == VillageInhabitantPolicy.Status.UNKNOWN
                    ? "message.village-quest.trade_route.register.inhabitants_unknown"
                    : "message.village-quest.trade_route.register.abandoned";
            player.sendSystemMessage(Component.translatable(key)
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }

        PlayerQuestData data = data(world, player.getUUID());
        if (!hasHome(data)) {
            if (!VillageContactService.establish(world, player.getUUID(), village).accepted()) return false;
            bindVillageHome(data, village.centerX(), village.centerZ());
            QuestState.get(world.getServer()).setDirty();
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.register.home_bound")
                    .withStyle(ChatFormatting.GOLD), false);
            return true;
        }
        if (data.getTradeRouteInt(HOME_X) == village.centerX() && data.getTradeRouteInt(HOME_Z) == village.centerZ()) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.register.home_same")
                    .withStyle(ChatFormatting.GRAY), false);
            return false;
        }

        int capacity = routeCapacity(world, player.getUUID());
        int count = Math.min(capacity, data.getTradeRouteInt(ROUTE_COUNT));
        for (int i = 0; i < count; i++) {
            if (routeInt(data, i, "x") == village.centerX() && routeInt(data, i, "z") == village.centerZ()) {
                player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.register.duplicate")
                        .withStyle(ChatFormatting.GRAY), false);
                return false;
            }
        }
        if (count >= capacity) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.register.full", capacity)
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }

        VillageContactService.ContactResult contact = VillageContactService.establish(world,
                player.getUUID(), village);
        if (!contact.accepted()) return false;

        setRouteInt(data, count, "x", village.centerX());
        setRouteInt(data, count, "z", village.centerZ());
        setRouteInt(data, count, "progress", 0);
        setRouteInt(data, count, "direction", 1);
        setRouteInt(data, count, "quality", 20);
        setRouteInt(data, count, "status", TradeRouteStatus.DANGEROUS.id());
        setRouteInt(data, count, "village_index", contact.contact().villageIndex() + 1);
        data.setTradeRouteInt(ROUTE_COUNT, count + 1);
        TradeRouteData.ensureConnectionId(data, count);
        CaravanCrewData.ensure(data, count);
        QuestState.get(world.getServer()).setDirty();
        player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.register.success", count + 1)
                .withStyle(ChatFormatting.GREEN), false);
        world.playSound(null, player.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.PLAYERS, 0.7f, 1.1f);
        refreshUi(world, player);
        return true;
    }

    /**
     * Deliberately binds the network home to a player-built base. A second use
     * within thirty seconds confirms the exact position so an accidental
     * sneak-click can never relocate an established network.
     */
    public static boolean registerPlayerYard(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null || !hasRouteAccess(world, player.getUUID())) {
            return false;
        }
        if (!VillageQuestServerConfig.get().allowPlayerCaravanYards()) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.yard.disabled")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (world != world.getServer().overworld() || player.level() != world) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.yard.wrong_dimension")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }

        PlayerQuestData data = data(world, player.getUUID());
        int routeCount = Math.min(MAX_ROUTES, Math.max(0, data.getTradeRouteInt(ROUTE_COUNT)));
        if (routeCount > 0) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.yard.routes_exist")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }

        BlockPos yard = player.blockPosition();
        if (!isSafePlayerYard(world, yard)) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.yard.unsafe")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }

        long now = world.getGameTime();
        YardConfirmation confirmation = YARD_CONFIRMATIONS.get(player.getUUID());
        if (confirmation == null || now > confirmation.expiresAt()
                || confirmation.position().distSqr(yard) > YARD_CONFIRM_DISTANCE_SQR) {
            YARD_CONFIRMATIONS.put(player.getUUID(), new YardConfirmation(yard.immutable(), now + YARD_CONFIRM_TICKS));
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.yard.confirm")
                    .withStyle(ChatFormatting.GOLD), false);
            return false;
        }

        YARD_CONFIRMATIONS.remove(player.getUUID());
        bindPlayerYard(data, yard.getX(), yard.getY(), yard.getZ());
        QuestState.get(world.getServer()).setDirty();
        player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.yard.bound",
                        yard.getX(), yard.getY(), yard.getZ())
                .withStyle(ChatFormatting.GREEN), false);
        world.playSound(null, yard, SoundEvents.VILLAGER_YES, SoundSource.PLAYERS, 0.7f, 1.05f);
        refreshUi(world, player);
        return true;
    }

    private static boolean isSafePlayerYard(ServerLevel world, BlockPos position) {
        if (world == null || position == null || !world.getWorldBorder().isWithinBounds(position)) {
            return false;
        }
        BlockPos ground = position.below();
        BlockState groundState = world.getBlockState(ground);
        BlockState feetState = world.getBlockState(position);
        BlockState headState = world.getBlockState(position.above());
        return groundState.isCollisionShapeFullBlock(world, ground)
                && feetState.getCollisionShape(world, position).isEmpty()
                && headState.getCollisionShape(world, position.above()).isEmpty()
                && world.getFluidState(position).isEmpty()
                && world.getFluidState(position.above()).isEmpty();
    }

    static VillageInhabitantPolicy.Status villageInhabitantStatus(ServerLevel world,
            ShadowsTradeRoadEncounterService.VillageMarker village) {
        if (world == null || village == null) {
            return VillageInhabitantPolicy.Status.UNKNOWN;
        }
        // Use the real structure footprint instead of a fixed center radius. Large CTOV
        // settlements can place their surviving villagers well beyond a vanilla-sized core.
        var zones = de.quest.kingdom.KingdomVillageService.confirmedZones(world, village);
        AABB villageArea = de.quest.kingdom.KingdomVillageService.observationArea(world, village, zones);
        var registry=world.getServer()==null?null:de.quest.kingdom.LivingKingdomsState.get(world.getServer());
        String dimension=world.dimension().identifier().toString();
        var target=registry==null?null:registry.byLegacy(new de.quest.village.VillageLifeState.VillageKey(dimension,village.centerX(),village.centerZ()))
                .map(de.quest.kingdom.LivingKingdomsState.VillageView::id).orElse(null);
        boolean hasLivingVillager=false, uncertain=registry!=null && (registry.readOnly() || registry.founding().readOnly());
        int checked=0;
        for(var villager:world.getEntitiesOfClass(Villager.class,villageArea,value -> value.isAlive() && !value.isRemoved()
                && de.quest.kingdom.KingdomVillageService.withinConfirmedArea(zones,value.blockPosition()))) {
            if (checked++>=128) { uncertain=true; break; }
            if (!villager.isAlive() || villager.isRemoved() || !de.quest.kingdom.KingdomVillageService.withinConfirmedArea(zones,villager.blockPosition())) continue;
            var membership=de.quest.kingdom.VillagePopulationPolicy.classify(registry,target,dimension,villager.getUUID(),villager.blockPosition());
            if (membership==de.quest.kingdom.VillagePopulationPolicy.Membership.INCLUDED) { hasLivingVillager=true; break; }
            if (membership==de.quest.kingdom.VillagePopulationPolicy.Membership.UNKNOWN) uncertain=true;
        }
        if (!hasLivingVillager && uncertain) return VillageInhabitantPolicy.Status.UNKNOWN;
        return VillageInhabitantPolicy.classify(hasLivingVillager,
                ((int) Math.floor(villageArea.minX)) >> 4, ((int) Math.floor(villageArea.maxX - 1)) >> 4,
                ((int) Math.floor(villageArea.minZ)) >> 4, ((int) Math.floor(villageArea.maxZ - 1)) >> 4,
                world::hasChunk);
    }

    public static void openMap(ServerLevel world, ServerPlayer player) {
        openMap(world, player, -1);
    }

    public static void openMap(ServerLevel world, ServerPlayer player, int focusRoute) {
        openMap(world,player,focusRoute,Payloads.TradeRouteMapPayload.ACTION_OPEN);
    }

    public static void openContracts(ServerLevel world, ServerPlayer player) {
        openMap(world,player,-1,Payloads.TradeRouteMapPayload.ACTION_OPEN_CONTRACTS);
    }

    private static void openMap(ServerLevel world, ServerPlayer player, int focusRoute, int action) {
        if (!canMutateRoute(world, player)) {
            return;
        }
        boolean routeAccess=hasRouteAccess(world,player.getUUID());
        if(routeAccess) collectEscrow(world, player);
        MAP_VIEWERS.add(player.getUUID());
        if(routeAccess) MAP_ACTION_GATE.open(player.getUUID(), world.getGameTime());
        else MAP_ACTION_GATE.close(player.getUUID());
        ServerPlayNetworking.send(player, buildMapPayload(world, player.getUUID(),
                action, false, focusRoute));
    }

    public static void openPlanningMap(ServerLevel world, ServerPlayer actor) {
        if (!canMutateRoute(world, actor) || !ServerPlayNetworking.canSend(actor, Payloads.TradeRouteMapPayload.ID)) return;
        MAP_VIEWERS.remove(actor.getUUID());
        MAP_ACTION_GATE.close(actor.getUUID());
        ServerPlayNetworking.send(actor, buildMapPayload(world, actor.getUUID(), Payloads.TradeRouteMapPayload.ACTION_OPEN, true));
    }
    private static boolean canMutateRoute(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return false;
        }
        boolean allowed = TradeRouteWorldPolicy.canMutate(
                world == world.getServer().overworld(), player.level() == world);
        if (!allowed) {
            player.sendSystemMessage(Component.translatable(
                    "message.village-quest.trade_route.survey.wrong_dimension")
                    .withStyle(ChatFormatting.RED), false);
        }
        return allowed;
    }

    public static void handleMapAction(ServerPlayer player, Payloads.TradeRouteActionPayload payload) {
        if (player == null || payload == null || !(player.level() instanceof ServerLevel playerWorld)) {
            return;
        }
        if (payload.action() == Payloads.TradeRouteActionPayload.ACTION_CLOSE) {
            MAP_VIEWERS.remove(player.getUUID());
            MAP_ACTION_GATE.close(player.getUUID());
            return;
        }
        if (payload.action() == Payloads.TradeRouteActionPayload.ACTION_MAP_HEARTBEAT) {
            if (!MAP_ACTION_GATE.heartbeat(player.getUUID(), playerWorld.getGameTime())) {
                MAP_VIEWERS.remove(player.getUUID());
            }
            return;
        }
        ServerLevel world = playerWorld.getServer().overworld();
        if (payload.action() == Payloads.TradeRouteActionPayload.ACTION_MINIMAP_RESTORE) {
            if (MAP_ACTION_GATE.acceptMinimapToggle(player.getUUID(), world.getGameTime())) {
                setMinimapEnabled(world, player, true);
            }
            return;
        }
        if (payload.action() == Payloads.TradeRouteActionPayload.ACTION_MINIMAP_TOGGLE) {
            if (MAP_ACTION_GATE.acceptMinimapToggle(player.getUUID(), world.getGameTime())) {
                toggleMinimap(world, player);
            }
            return;
        }
        if (!canMutateRoute(world, player)) {
            return;
        }
        if (!MAP_VIEWERS.contains(player.getUUID())
                || !MAP_ACTION_GATE.hasActiveSession(player.getUUID(), world.getGameTime())) {
            MAP_VIEWERS.remove(player.getUUID());
            return;
        }
        if (!MAP_ACTION_GATE.accept(player.getUUID(), world.getGameTime())) {
            return;
        }
        if (!hasRouteAccess(world, player.getUUID())) {
            return;
        }
        PlayerQuestData data = data(world, player.getUUID());
        int routeIndex = payload.routeIndex();
        int count = Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT));
        if (payload.action()==Payloads.TradeRouteActionPayload.ACTION_REGISTER_VILLAGE) {
            if (ShadowsTradeRoadEncounterService.currentVillage(world,player.blockPosition())!=null)
                registerCurrentVillage(world,player);
            refreshUi(world,player);
            return;
        }
        if (routeIndex < 0 || routeIndex >= count) {
            return;
        }
        switch (payload.action()) {
            case Payloads.TradeRouteActionPayload.ACTION_TOGGLE -> toggleRoute(world, player, data, routeIndex);
            case Payloads.TradeRouteActionPayload.ACTION_SURVEY_START -> startRouteSurvey(world, player, routeIndex);
            case Payloads.TradeRouteActionPayload.ACTION_SURVEY_FINISH -> finishRouteSurvey(world, player, routeIndex);
            case Payloads.TradeRouteActionPayload.ACTION_SURVEY_CANCEL -> cancelRouteSurvey(world, player, routeIndex);
            case Payloads.TradeRouteActionPayload.ACTION_SURVEY_MARK -> {
                if (data.getTradeRouteInt(SURVEY_ROUTE) == routeIndex + 1) markSurveyWaypoint(world, player);
            }
            case Payloads.TradeRouteActionPayload.ACTION_REMOVE -> removeRoute(world, player, routeIndex);
            case Payloads.TradeRouteActionPayload.ACTION_LOAD_CONTRACT -> {
                var contract=TradeGuildService.freightProgress(world,player.getUUID());
                if (contract!=null && contract.route()==routeIndex) TradeGuildService.supplyContract(world,player);
            }
            default -> {
                int type=payload.action()-Payloads.TradeRouteActionPayload.ACTION_ACCEPT_CONTRACT_BASE;
                if (type<0 || type>=TradeContractType.values().length) return;
                TradeGuildService.acceptMapContract(world,player,type,routeIndex);
            }
        }
        if (MAP_VIEWERS.contains(player.getUUID())) {
            ServerPlayNetworking.send(player, buildMapPayload(world, player.getUUID(), Payloads.TradeRouteMapPayload.ACTION_UPDATE));
        }
    }

    public static boolean isMinimapEnabled(UUID player) { return MINIMAP_VIEWERS.contains(player); }
    /** Applies presentation preference through the existing access checks; never grants route access. */
    public static void setMinimapEnabled(ServerLevel world, ServerPlayer player, boolean enabled) {
        applyMinimap(world, player, enabled, false);
    }
    public static boolean toggleMinimap(ServerLevel world, ServerPlayer player) {
        return applyMinimap(world, player, player != null && !MINIMAP_VIEWERS.contains(player.getUUID()), true);
    }
    private static boolean applyMinimap(ServerLevel world, ServerPlayer player, boolean enabled, boolean feedback) {
        if (world == null || player == null) {
            return false;
        }
        UUID playerId = player.getUUID();
        if (MINIMAP_VIEWERS.contains(playerId) == enabled) return enabled;
        if (!enabled) {
            MINIMAP_VIEWERS.remove(playerId);
            ServerPlayNetworking.send(player, buildMapPayload(world, playerId,
                    Payloads.TradeRouteMapPayload.ACTION_MINIMAP_DISABLE));
            if (feedback) player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.minimap.disabled")
                    .withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        if (!hasRouteAccess(world, playerId)) {
            if (feedback) player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.locked")
                    .withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        if (player.level() != world) {
            if (feedback) player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.wrong_dimension")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        MINIMAP_VIEWERS.add(playerId);
        collectEscrow(world, player);
        ServerPlayNetworking.send(player, buildMapPayload(world, playerId,
                Payloads.TradeRouteMapPayload.ACTION_MINIMAP_ENABLE));
        if (feedback) player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.minimap.enabled")
                .withStyle(ChatFormatting.GOLD), true);
        return true;
    }

    public static boolean startRouteSurvey(ServerLevel world, ServerPlayer player, int routeIndex) {
        if (world == null || player == null) {
            return false;
        }
        if (world != world.getServer().overworld() || player.level() != world) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.wrong_dimension")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (!hasRouteAccess(world, player.getUUID())) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.locked")
                    .withStyle(ChatFormatting.GRAY), false);
            return false;
        }
        PlayerQuestData data = data(world, player.getUUID());
        int count = Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT));
        if (routeIndex < 0 || routeIndex >= count) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.route_invalid", count)
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        int active = activeSurveyIndex(data);
        if (active >= 0) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.active", routeName(active))
                    .withStyle(ChatFormatting.YELLOW), false);
            return active == routeIndex;
        }

        SurveySession session = surveySession(world, player.getUUID(), routeIndex);
        if (session == null) {
            surveyMessage(player, world, routeIndex, "busy");
            return false;
        }
        clearSurveyDraft(data);
        data.setTradeRouteInt(SURVEY_ROUTE, routeIndex + 1);
        SURVEY_FEEDBACK.remove(player.getUUID());
        session.terrain.observeAround(player.blockPosition(), 28);
        data.setTradeRouteFlag(SURVEY_WAS_STOPPED, isStopped(data, routeIndex));
        data.setTradeRouteFlag(routeKey(routeIndex, STOPPED_SUFFIX.substring(1)), true);
        removeRuntime(world, new RouteKey(player.getUUID(), routeIndex));
        QuestState.get(world.getServer()).setDirty();
        player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.started",
                routeName(routeIndex), MAX_WAYPOINTS).withStyle(ChatFormatting.GOLD), false);
        sendSurveyEstimate(player, data, routeIndex);
        return true;
    }

    public static boolean markSurveyWaypoint(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null
                || world != world.getServer().overworld() || player.level() != world) {
            if (player != null) {
                player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.wrong_dimension")
                        .withStyle(ChatFormatting.RED), false);
            }
            return false;
        }
        PlayerQuestData data = data(world, player.getUUID());
        int routeIndex = activeSurveyIndex(data);
        if (routeIndex < 0) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.none")
                    .withStyle(ChatFormatting.YELLOW), false);
            return false;
        }
        int count = Math.min(MAX_WAYPOINTS, data.getTradeRouteInt(SURVEY_POINT_COUNT));
        if (count >= MAX_WAYPOINTS) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.full", MAX_WAYPOINTS)
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        RoutePoint previous = previousSurveyPoint(world,data,routeIndex,count);
        RoutePoint point = new RoutePoint(player.getBlockX(), player.getBlockY(), player.getBlockZ());
        if (previous.spatialDistanceSquared(point) < 16.0) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.too_close")
                    .withStyle(ChatFormatting.YELLOW), false);
            return false;
        }
        boolean waterTravel = player.getVehicle() instanceof AbstractBoat
                || isWaterTravelPoint(world, player.blockPosition());
        boolean ocean = waterTravel && world.getBiome(player.blockPosition()).is(BiomeTags.IS_OCEAN);
        if (waterTravel && !ocean) {
            player.sendSystemMessage(Component.translatable(
                    "message.village-quest.trade_route.survey.inland_water")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        SurveySession session = surveySession(world, player.getUUID(), routeIndex);
        if (session == null) {
            surveyMessage(player, "busy");
            return false;
        }
        // Older saved drafts have X/Z-only marks. Resolve their original columns before upgrading the draft.
        List<RouteSurveyPoint> oldPoints = surveyPointsWithModes(data);
        List<RouteSurveyPoint> elevated = elevatedSurveyPoints(player, session, oldPoints);
        if (elevated == null) return false;
        session.install = null;
        for (int index = 0; index < oldPoints.size(); index++) {
            var old = oldPoints.get(index);
            var upgraded = elevated.get(index);
            if (!old.point().hasElevation()) setSurveyPoint(data, index, upgraded.point(), upgraded.ocean());
        }
        setSurveyPoint(data, count, point, ocean);
        data.setTradeRouteInt(SURVEY_POINT_COUNT, count + 1);
        QuestState.get(world.getServer()).setDirty();
        player.sendSystemMessage(Component.translatable(ocean
                        ? "message.village-quest.trade_route.survey.marked_ferry"
                        : "message.village-quest.trade_route.survey.marked",
                count + 1, point.x(), point.y(), point.z()).withStyle(ocean
                        ? ChatFormatting.AQUA : ChatFormatting.GREEN), false);
        SURVEY_FEEDBACK.remove(player.getUUID());
        sendSurveyEstimate(player, data, routeIndex);
        refreshSurveyMap(world, player);
        return true;
    }

    public static boolean finishRouteSurvey(ServerLevel world, ServerPlayer player, int requestedRouteIndex) {
        if (!canMutateRoute(world, player)) {
            return false;
        }
        PlayerQuestData data = data(world, player.getUUID());
        int routeIndex = activeSurveyIndex(data);
        if (routeIndex < 0) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.none")
                    .withStyle(ChatFormatting.YELLOW), false);
            return false;
        }
        if (requestedRouteIndex >= 0 && requestedRouteIndex != routeIndex) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.active", routeName(routeIndex))
                    .withStyle(ChatFormatting.YELLOW), false);
            return false;
        }
        int routeCount = Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT));
        if (routeIndex >= routeCount) {
            clearSurveyDraft(data);
            SURVEYS.remove(player.getUUID());
            QuestState.get(world.getServer()).setDirty();
            return false;
        }

        SurveySession session = surveySession(world, player.getUUID(), routeIndex);
        if (session == null) {
            surveyMessage(player, "busy");
            return false;
        }
        if (session.install != null) {
            surveyMessage(player, "checking");
            return false;
        }
        SurveyAnchors desired = desiredSurveyAnchors(world, data, routeIndex);
        RoutePoint home = effectiveSurveyAnchor(session.terrain, desired.home());
        RoutePoint destination = effectiveSurveyAnchor(session.terrain, desired.destination());
        if (!home.hasElevation() || !destination.hasElevation()) {
            RoutePoint unknown = !home.hasElevation() ? home : destination;
            surveyMessage(player, "missing_elevation", unknown.x(), unknown.z());
            return false;
        }
        List<RouteSurveyPoint> raw = surveyPointsWithModes(data);
        List<RouteSurveyPoint> elevated = elevatedSurveyPoints(player, session, raw);
        if (elevated == null) return false;
        List<RouteSurveyPoint> draft = TradeRouteSurveyData.normalizedSurveyPoints(elevated, home, destination);
        List<RouteSurveyPoint> path = new ArrayList<>(draft.size() + 2);
        path.add(new RouteSurveyPoint(home, false));
        path.addAll(draft);
        path.add(new RouteSurveyPoint(destination, false));
        var validation = new TradeRouteSurveyValidation(path, desired.home().hasElevation(),
                desired.destination().hasElevation(), session.terrain);
        session.install = new SurveyInstall(new SurveyAnchors(home, destination), raw, draft, validation);
        surveyMessage(player, "checking");
        return true;
    }

    private static Payloads.TradeRouteSurveyEndpoints mapSurveyEndpoints(ServerLevel world, UUID owner,
                                                                          PlayerQuestData data, int route) {
        SurveyAnchors desired = desiredSurveyAnchors(world, data, route);
        SurveySession session = SURVEYS.get(owner);
        if (session == null || session.world != world || session.route != route) {
            return new Payloads.TradeRouteSurveyEndpoints(mapEndpoint(desired.home()),
                    mapEndpoint(desired.destination()), false);
        }
        SurveyAnchors current = session.install == null ? new SurveyAnchors(
                effectiveSurveyAnchor(session.terrain, desired.home()),
                effectiveSurveyAnchor(session.terrain, desired.destination())) : session.install.anchors();
        var player=world.getServer().getPlayerList().getPlayer(owner);
        return new Payloads.TradeRouteSurveyEndpoints(mapEndpoint(current.home()), mapEndpoint(current.destination()),
                session.install != null,surveyNext(world,player,data,session,current));
    }

    private static RoutePoint previousSurveyPoint(ServerLevel world,PlayerQuestData data,int route,int count) {
        return count==0 ? KingdomRouteEndpoints.surveyHome(de.quest.kingdom.LivingKingdomsState.get(world.getServer()),
                data,world.dimension().identifier().toString(),route) : surveyPoint(data,count-1);
    }

    private static Payloads.SurveyNext surveyNext(ServerLevel world,ServerPlayer player,PlayerQuestData data,
                                                   SurveySession session,SurveyAnchors anchors) {
        if (session.install!=null) return Payloads.SurveyNext.CHECKING;
        if (player==null || player.level()!=world || !canMutateRoute(world,player)) return Payloads.SurveyNext.TRAVEL;
        RoutePoint point=new RoutePoint(player.getBlockX(),player.getBlockY(),player.getBlockZ());
        int count=Math.min(MAX_WAYPOINTS,data.getTradeRouteInt(SURVEY_POINT_COUNT));
        var feedback=SURVEY_FEEDBACK.get(player.getUUID());
        boolean needsWork=feedback!=null && feedback.world==world && feedback.route==session.route
                && feedback.message.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                && switch (text.getKey()) {
                    case "message.village-quest.trade_route.survey.incomplete", "message.village-quest.trade_route.survey.unsafe_segment",
                         "message.village-quest.trade_route.survey.unsafe_dock_at", "message.village-quest.trade_route.survey.inland_water_at" -> true;
                    default -> false;
                };
        if (!needsWork && anchors.home().hasElevation() && anchors.destination().hasElevation()
                && anchors.destination().spatialDistanceSquared(point)<=64
                && surveyPointsWithModes(data).stream().allMatch(mark -> effectiveSurveyAnchor(session.terrain,mark.point()).hasElevation())) {
            return Payloads.SurveyNext.INSTALL;
        }
        RoutePoint previous=previousSurveyPoint(world,data,session.route,count);
        if (count>=MAX_WAYPOINTS || previous.spatialDistanceSquared(point)<16) return Payloads.SurveyNext.TRAVEL;
        boolean water=player.getVehicle() instanceof AbstractBoat || isWaterTravelPoint(world,player.blockPosition());
        return water && !world.getBiome(player.blockPosition()).is(BiomeTags.IS_OCEAN)
                ? Payloads.SurveyNext.TRAVEL : Payloads.SurveyNext.MARK;
    }

    private static Payloads.TradeRouteEndpointData mapEndpoint(RoutePoint point) {
        return new Payloads.TradeRouteEndpointData(point.x(), point.hasElevation() ? point.y() : null, point.z());
    }

    private static SurveyAnchors desiredSurveyAnchors(ServerLevel world, PlayerQuestData data, int routeIndex) {
        var kingdoms = de.quest.kingdom.LivingKingdomsState.get(world.getServer());
        String dimension = world.dimension().identifier().toString();
        return new SurveyAnchors(KingdomRouteEndpoints.surveyHome(kingdoms, data, dimension, routeIndex),
                KingdomRouteEndpoints.surveyDestination(kingdoms, data, dimension, routeIndex));
    }

    private static RoutePoint effectiveSurveyAnchor(TradeRouteSurveyTerrain terrain, RoutePoint point) {
        if (point.hasElevation() || terrain == null) return point;
        Integer y = terrain.surfaceY(point.x(), point.z());
        return y == null ? point : new RoutePoint(point.x(), y, point.z());
    }

    private static List<RouteSurveyPoint> elevatedSurveyPoints(ServerPlayer player, SurveySession session,
                                                                List<RouteSurveyPoint> raw) {
        List<RouteSurveyPoint> elevated = new ArrayList<>(raw.size());
        for (RouteSurveyPoint mark : raw) {
            RoutePoint point = effectiveSurveyAnchor(session.terrain, mark.point());
            if (!point.hasElevation()) {
                surveyMessage(player, "missing_elevation", point.x(), point.z());
                return null;
            }
            elevated.add(new RouteSurveyPoint(point, mark.ocean()));
        }
        return elevated;
    }

    private static void advanceSurveyInstall(ServerLevel world, ServerPlayer player, SurveySession session) {
        SurveyInstall install = session.install;
        var result = install.validation().advance(24);
        if (result == null) return;
        session.install = null;
        PlayerQuestData data = data(world, player.getUUID());
        int routeIndex = session.route;
        if (activeSurveyIndex(data) != routeIndex
                || routeIndex >= Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT))
                || !hasRouteAccess(world, player.getUUID())) return;
        SurveyAnchors desired = desiredSurveyAnchors(world, data, routeIndex);
        RoutePoint home = effectiveSurveyAnchor(session.terrain, desired.home());
        RoutePoint destination = effectiveSurveyAnchor(session.terrain, desired.destination());
        if (!install.anchors().equals(new SurveyAnchors(home, destination))
                || !install.raw().equals(surveyPointsWithModes(data))) {
            surveyMessage(player, "changed");
            refreshSurveyMap(world, player);
            return;
        }
        RoutePoint at = result.position();
        RoutePoint target = result.target();
        switch (result.outcome()) {
            case CHANGED -> surveyMessage(player, "changed_at", at.x(), at.y(), at.z());
            case NEEDS_OBSERVATION -> surveyMessage(player, "incomplete", result.segment(), at.x(), at.y(), at.z());
            case UNSAFE_DOCK -> surveyMessage(player, "unsafe_dock_at", at.x(), at.y(), at.z());
            case INLAND_WATER -> surveyMessage(player, "inland_water_at", at.x(), at.y(), at.z());
            case UNSAFE -> {
                int x = at.x() + Integer.compare(target.x(), at.x());
                int y = at.y() + Integer.compare(target.y(), at.y());
                int z = at.z() + Integer.compare(target.z(), at.z());
                Component hint = Component.translatable(
                        "message.village-quest.trade_route.survey.obstruction." + result.problem(), x, y, z);
                surveyMessage(player, "unsafe_segment", result.segment(), at.x(), at.y(), at.z(),
                        target.x(), target.y(), target.z(), hint);
            }
            case OK -> completeSurveyInstall(world, player, data, routeIndex, install.waypoints(), home, destination);
        }
        refreshSurveyMap(world, player);
    }

    private static Component surveyFeedback(ServerLevel world, UUID owner, int route, TradeRouteAvailability.Reason availability) {
        var feedback = SURVEY_FEEDBACK.get(owner);
        if (feedback != null && feedback.world == world && feedback.route == route) return feedback.message;
        return availability == TradeRouteAvailability.Reason.ACTIVE ? Component.empty() : availability.label();
    }

    private static void surveyMessage(ServerPlayer player, String key, Object... args) {
        var world = player.level();
        surveyMessage(player, world, activeSurveyIndex(data(world, player.getUUID())), key, args);
    }

    private static void surveyMessage(ServerPlayer player, ServerLevel world, int route, String key, Object... args) {
        var style = switch (key) {
            case "checking" -> ChatFormatting.AQUA;
            case "finished" -> ChatFormatting.GREEN;
            default -> ChatFormatting.YELLOW;
        };
        var message = Component.translatable("message.village-quest.trade_route.survey." + key, args);
        if (route >= 0) SURVEY_FEEDBACK.put(player.getUUID(), new SurveyFeedback(world, route, message));
        player.sendSystemMessage(message.copy().withStyle(style), false);
    }

    private static void completeSurveyInstall(ServerLevel world, ServerPlayer player, PlayerQuestData data,
                                              int routeIndex, List<RouteSurveyPoint> draft,
                                              RoutePoint home, RoutePoint destination) {
        setRouteWaypointsWithModes(data, routeIndex, draft);
        markRouteGeometryV2(data, routeIndex, home.y(), destination.y());
        KingdomRouteEndpoints.captureValidated(data, routeIndex,
                new BlockPos(home.x(), home.y(), home.z()), new BlockPos(destination.x(), destination.y(), destination.z()));
        setRouteInt(data, routeIndex, "quality", 20);
        restoreSurveyPauseState(data, routeIndex);
        clearSurveyDraft(data);
        removeRuntime(world, new RouteKey(player.getUUID(), routeIndex));
        QuestState.get(world.getServer()).setDirty();
        surveyMessage(player, world, routeIndex, "finished", routeName(routeIndex), draft.size());
        long ferryPoints = draft.stream().filter(RouteSurveyPoint::ocean).count();
        if (ferryPoints > 0) {
            player.sendSystemMessage(Component.translatable(
                    "message.village-quest.trade_route.survey.ferry_installed", ferryPoints)
                    .withStyle(ChatFormatting.AQUA), false);
        }
        SURVEYS.remove(player.getUUID());
    }

    private static void refreshSurveyMap(ServerLevel world, ServerPlayer player) {
        if (MAP_VIEWERS.contains(player.getUUID()) && ServerPlayNetworking.canSend(player, Payloads.TradeRouteMapPayload.ID)) {
            ServerPlayNetworking.send(player, buildMapPayload(world, player.getUUID(), Payloads.TradeRouteMapPayload.ACTION_UPDATE));
        }
    }

    public static boolean cancelRouteSurvey(ServerLevel world, ServerPlayer player, int requestedRouteIndex) {
        if (!canMutateRoute(world, player)) {
            return false;
        }
        PlayerQuestData data = data(world, player.getUUID());
        int routeIndex = activeSurveyIndex(data);
        if (routeIndex < 0) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.none")
                    .withStyle(ChatFormatting.YELLOW), false);
            return false;
        }
        if (requestedRouteIndex >= 0 && requestedRouteIndex != routeIndex) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.active", routeName(routeIndex))
                    .withStyle(ChatFormatting.YELLOW), false);
            return false;
        }
        restoreSurveyPauseState(data, routeIndex);
        clearSurveyDraft(data);
        SURVEYS.remove(player.getUUID());
        QuestState.get(world.getServer()).setDirty();
        surveyMessage(player, world, routeIndex, "cancelled", routeName(routeIndex));
        return true;
    }

    public static boolean removeRoute(ServerLevel world, ServerPlayer player, int routeIndex) {
        if (!canMutateRoute(world, player) || !hasRouteAccess(world, player.getUUID())) {
            return false;
        }
        PlayerQuestData data = data(world, player.getUUID());
        int count = Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT));
        if (routeIndex < 0 || routeIndex >= count) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.route_invalid", count)
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }

        int activeSurvey = activeSurveyIndex(data);
        if (activeSurvey >= 0) {
            restoreSurveyPauseState(data, activeSurvey);
            clearSurveyDraft(data);
            SURVEYS.remove(player.getUUID());
        }
        removeOwnerRuntimes(world, player.getUUID());
        RegionalDispatchLedger.Dispatch priorDispatch = RegionalDispatchLedger.read(data);
        UUID removedConnection = TradeRouteData.connectionId(data, routeIndex);
        if (!removeRoute(data, routeIndex)) return false;
        SURVEY_FEEDBACK.remove(player.getUUID());
        RegionalDispatchLedger.Dispatch afterDispatch = RegionalDispatchLedger.read(data);
        if (priorDispatch != null && afterDispatch != null
                && priorDispatch.stage() != RegionalDispatchLedger.Stage.CANCELLED_SAFE
                && afterDispatch.stage() == RegionalDispatchLedger.Stage.CANCELLED_SAFE) {
            RegionalDispatchService.onCancelled(world, player.getUUID(), data, afterDispatch);
        }
        TradeGuildService.onRouteRemoved(world, player.getUUID(), routeIndex);
        GuildConvoyService.onRouteRemoved(world, player.getUUID(), removedConnection);
        QuestState.get(world.getServer()).setDirty();
        SurveyorCompassQuestService.selectRouteEventMode(world, player.getUUID());
        player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.removed",
                routeName(routeIndex), count - 1, routeCapacity(world, player.getUUID())).withStyle(ChatFormatting.GREEN), false);
        refreshUi(world, player);
        return true;
    }

    /** Data-only route removal core shared by the authoritative server path and regression tests. */
    public static boolean removeRoute(PlayerQuestData data, int routeIndex) {
        if (data == null || routeIndex < 0
                || routeIndex >= Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT))) return false;
        String rawConnection = data.getTradeRouteString(routeKey(routeIndex, "connection_id"));
        if (!rawConnection.isBlank()) {
            try {
                RegionalDispatchLedger.cancelForRemovedRoute(data, UUID.fromString(rawConnection));
            } catch (IllegalArgumentException ignored) {
                // Malformed optional metadata must not prevent route maintenance.
            }
        }
        return TradeRouteData.removeRoute(data, routeIndex, MAX_ROUTES);
    }

    private static void toggleRoute(ServerLevel world, ServerPlayer player, PlayerQuestData data, int routeIndex) {
        if (activeSurveyIndex(data) == routeIndex) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.active", routeName(routeIndex))
                    .withStyle(ChatFormatting.YELLOW), false);
            return;
        }
        String stoppedKey = routeKey(routeIndex, STOPPED_SUFFIX.substring(1));
        boolean stopped = data.hasTradeRouteFlag(stoppedKey);
        data.setTradeRouteFlag(stoppedKey, !stopped);
        QuestState.get(world.getServer()).setDirty();
        if (!stopped) {
            discardRouteEntities(world, new RouteKey(player.getUUID(), routeIndex));
        }
    }

    public static boolean renameRoute(ServerLevel world, ServerPlayer player, int routeIndex, String requestedName) {
        if (!canMutateRoute(world, player) || !validRoute(world, player.getUUID(), routeIndex)) {
            return false;
        }
        String name = sanitizeRouteName(requestedName);
        if (name.isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.rename.invalid")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        PlayerQuestData data = data(world, player.getUUID());
        data.setTradeRouteString(routeKey(routeIndex, "name"), name);
        QuestState.get(world.getServer()).setDirty();
        player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.rename.success", name)
                .withStyle(ChatFormatting.GREEN), false);
        refreshUi(world, player);
        if (MAP_VIEWERS.contains(player.getUUID())) {
            ServerPlayNetworking.send(player, buildMapPayload(world, player.getUUID(),
                    Payloads.TradeRouteMapPayload.ACTION_UPDATE));
        }
        return true;
    }

    public static InteractionResult onEntityUse(ServerLevel world, ServerPlayer helper, Entity entity) {
        if (!(entity instanceof CaravanMerchantEntity merchant)) {
            return InteractionResult.PASS;
        }
        RouteKey key = ENTITY_ROUTES.get(entity.getUUID());
        if (key == null) {
            return InteractionResult.PASS;
        }
        if (!canMutateRoute(world, helper)
                || helper.distanceToSqr(entity) > 64.0) return InteractionResult.PASS;
        if (!de.quest.kingdom.NpcSpeechService.allowInteraction(world,helper,merchant)) return InteractionResult.SUCCESS;
        PlayerQuestData ownerData = data(world, key.ownerId());
        if (key.routeIndex() < 0 || key.routeIndex() >= ownerData.getTradeRouteInt(ROUTE_COUNT)) {
            return InteractionResult.PASS;
        }
        TradeRouteEventType event = event(ownerData, key.routeIndex());
        if (event == null) {
            showCrewInteraction(world, helper, key, ownerData, merchant);
            return InteractionResult.SUCCESS;
        }
        if (merchant.getCrewRole() == CaravanRole.MASTER && !merchant.isCourier()
                && helper.isShiftKeyDown()) {
            sendMasterView(world, helper, key, ownerData, merchant);
            return InteractionResult.SUCCESS;
        }
        if (!key.ownerId().equals(helper.getUUID())) {
            helper.sendSystemMessage(Component.translatable("message.village-quest.trade_route.event.owner_only")
                    .withStyle(ChatFormatting.YELLOW), false);
            return InteractionResult.SUCCESS;
        }

        boolean resolved = switch (event) {
            case BROKEN_WHEEL -> TradeRouteInventory.consumePair(helper, stack -> stack.is(Items.IRON_INGOT), 2,
                    TradeRouteInventory::isPlank, 8);
            case INJURED_PACK_ANIMAL -> TradeRouteInventory.consumePair(helper, stack -> stack.is(Items.HAY_BLOCK), 1,
                    stack -> stack.is(Items.WHEAT), 4);
            case WASHED_OUT_BRIDGE -> TradeRouteInventory.consume(helper, TradeRouteInventory::isPlank, 16);
            case HUNGRY_TRAVELERS -> TradeRouteInventory.consume(helper, stack -> stack.is(Items.BREAD), 8);
            case ROAD_TOLL -> CurrencyService.removeBalance(world, helper.getUUID(), 5L);
            case MISSING_COURIER -> merchant.isCourier();
            case FALSE_DISTRESS -> {
                DifficultyObjectiveMode mode = ensureRouteEventMode(world, key, ownerData);
                if (mode != DifficultyObjectiveMode.PEACEFUL
                        && routeInt(ownerData, key.routeIndex(), "event_progress") == 2) {
                    resolveEvent(world, helper, key, ownerData, event);
                    yield false;
                }
                yield startAmbush(world, helper, key, ownerData);
            }
            case STORM_CAMP -> false;
            case SHATTERED_WAYSTONE -> TradeRouteInventory.consumePair(helper, stack -> stack.is(Items.STONE_BRICKS), 8,
                    stack -> stack.is(Items.AMETHYST_SHARD), 4);
            case SHRINE_PILGRIMS -> TradeRouteInventory.consume(helper, stack -> stack.is(Items.BREAD), 12);
            case RUNES_GONE_DARK -> TradeRouteInventory.consumePair(helper, stack -> stack.is(Items.GLOW_INK_SAC), 2,
                    stack -> stack.is(Items.LAPIS_LAZULI), 8);
        };

        if (event == TradeRouteEventType.FALSE_DISTRESS) {
            return InteractionResult.SUCCESS;
        }
        if (resolved) {
            resolveEvent(world, helper, key, ownerData, event);
        } else {
            helper.sendSystemMessage(event.help().copy().withStyle(ChatFormatting.YELLOW), false);
        }
        return InteractionResult.SUCCESS;
    }

    private static void showCrewInteraction(ServerLevel world, ServerPlayer player, RouteKey key,
                                            PlayerQuestData ownerData, CaravanMerchantEntity merchant) {
        int route = key.routeIndex();
        if (merchant.getCrewRole() == CaravanRole.MASTER && !merchant.isCourier()) {
            if (key.ownerId().equals(player.getUUID()) && player.isShiftKeyDown()) {
                openMap(world, player, route);
            } else {
                sendMasterView(world, player, key, ownerData, merchant);
            }
            return;
        }
        TradeRouteAvailability.Reason availability = routeAvailability(world, ownerData, route);
        if (availability.suspendsForSettlement()) {
            player.sendSystemMessage(availability.label().copy().withStyle(ChatFormatting.YELLOW), false);
            return;
        }
        if (merchant.isCourier()) {
            player.sendSystemMessage(Component.translatable("message.village-quest.caravan_crew.courier",
                    merchant.getDisplayName(), routeName(ownerData, route))
                    .withStyle(ChatFormatting.AQUA), false);
            return;
        }
        switch (merchant.getCrewRole()) {
            case MASTER -> { }
            case TRADER -> interactWithTrader(world, player, key, ownerData, merchant);
            case GUARD -> player.sendSystemMessage(Component.translatable(
                    "message.village-quest.caravan_crew.guard", merchant.getDisplayName(),
                    status(ownerData, route).label(), quality(ownerData, route))
                    .withStyle(ChatFormatting.GRAY), false);
            case COURIER -> { }
        }
    }

    private static void sendMasterView(ServerLevel world, ServerPlayer player, RouteKey key,
                                       PlayerQuestData ownerData, CaravanMerchantEntity merchant) {
        sendMasterView(world, player, key, ownerData, merchant, true);
    }

    private static void sendMasterView(ServerLevel world, ServerPlayer player, RouteKey key,
                                       PlayerQuestData ownerData, CaravanMerchantEntity merchant, boolean opening) {
        int route = key.routeIndex();
        int progress = clampProgress(routeInt(ownerData, route, "progress"));
        int direction = routeInt(ownerData, route, "direction") < 0 ? -1 : 1;
        TradeRouteAvailability.Reason availability = routeAvailability(world, ownerData, route);
        TradeRouteEventType incident = event(ownerData, route);
        Component hub = Component.translatable(isPlayerYard(ownerData)
                ? "text.village-quest.trade_route.node.homestead"
                : "text.village-quest.trade_route.node.caravan_yard");
        Component village = de.quest.kingdom.KingdomVillageService.name(world,
                routeInt(ownerData, route, "x"), routeInt(ownerData, route, "z"), villageName(ownerData, route));
        Component journey = Component.translatable("screen.village-quest.caravan_master.journey",
                direction < 0 ? village : hub, direction < 0 ? hub : village);
        Component cargo = RegionalDispatchService.caravanCargoLine(ownerData, route);
        Component quote = Component.translatable(incident != null
                ? "screen.village-quest.caravan_master.quote_incident"
                : availability != TradeRouteAvailability.Reason.ACTIVE
                ? "screen.village-quest.caravan_master.quote_paused"
                : GuildConvoyService.currentLeg(world, key.ownerId(),
                TradeRouteData.connectionId(ownerData, route))
                ? "screen.village-quest.caravan_master.quote_convoy"
                : cargo != null
                ? "screen.village-quest.caravan_master.quote_cargo"
                : "screen.village-quest.caravan_master.quote_safe");
        var standing = data(world, player.getUUID()).socialReputation();
        if (de.quest.reputation.SocialReputationService.enabled() && standing.activeCase() == null && standing.probationRemaining() == 0
                && incident == null && availability == TradeRouteAvailability.Reason.ACTIVE && cargo == null
                && !GuildConvoyService.currentLeg(world, key.ownerId(), TradeRouteData.connectionId(ownerData, route))) {
            if (standing.guildTrust() >= 60) quote = Component.translatable("screen.village-quest.caravan_master.quote_respected");
            else if (standing.guildTrust() >= 20) quote = Component.translatable("screen.village-quest.caravan_master.quote_reliable");
        }
        ServerPlayNetworking.send(player, new VillageNetworkPayloads.CaravanMasterPayload(
                merchant.getUUID(), merchant.getDisplayName(), routeName(ownerData, route), journey,
                CaravanMasterArrival.legPercent(progress, direction),
                CaravanMasterArrival.secondsToNextStop(progress, direction, movementStep(ownerData, route),
                        availability == TradeRouteAvailability.Reason.ACTIVE),
                quality(ownerData, route), status(ownerData, route).label(),
                availability == TradeRouteAvailability.Reason.ACTIVE
                        ? Component.translatable("screen.village-quest.caravan_master.active")
                        : availability.label(),
                incident == null ? Component.empty() : incident.label(),
                cargo == null ? Component.translatable("screen.village-quest.caravan_master.no_cargo") : cargo,
                quote, key.ownerId().equals(player.getUUID())
                        && hasRouteAccess(world, player.getUUID()), opening));
        de.quest.reputation.ReputationInteractionService.sendJournal(player);
    }

    public static void handleMasterAction(ServerPlayer player,
                                          VillageNetworkPayloads.CaravanMasterActionPayload payload) {
        if (player == null || payload == null || !(player.level() instanceof ServerLevel world)
                || world != world.getServer().overworld()) return;
        Entity entity = world.getEntity(payload.entityId());
        if (!(entity instanceof CaravanMerchantEntity merchant) || !merchant.isAlive()
                || merchant.isRemoved() || merchant.isCourier()
                || merchant.getCrewRole() != CaravanRole.MASTER || player.distanceToSqr(entity) > 64.0) return;
        RouteKey key = ENTITY_ROUTES.get(entity.getUUID());
        if (key == null || merchant.getRouteIndex() != key.routeIndex()) return;
        PlayerQuestData ownerData = data(world, key.ownerId());
        if (key.routeIndex() < 0 || key.routeIndex() >= Math.min(MAX_ROUTES,
                ownerData.getTradeRouteInt(ROUTE_COUNT))) return;
        if (payload.action() == VillageNetworkPayloads.CaravanMasterActionPayload.REFRESH) {
            sendMasterView(world, player, key, ownerData, merchant, false);
        } else if (payload.action() == VillageNetworkPayloads.CaravanMasterActionPayload.VIEW_ROUTE
                && key.ownerId().equals(player.getUUID())
                && hasRouteAccess(world, player.getUUID())) {
            openMap(world, player, key.routeIndex());
        }
    }

    private static void interactWithTrader(ServerLevel world, ServerPlayer player, RouteKey key,
                                           PlayerQuestData ownerData, CaravanMerchantEntity merchant) {
        if (player.hasLineOfSight(merchant) && traderAllowed(world, player, key, ownerData, merchant))
            openTrader(world, player, key, ownerData, merchant, Component.empty());
    }

    private static boolean traderAllowed(ServerLevel world, ServerPlayer player, RouteKey key,
                                         PlayerQuestData ownerData, CaravanMerchantEntity merchant) {
        if (!de.quest.reputation.ReputationAccessService.require(world, player,
                de.quest.reputation.SocialReputationRules.ServiceKind.CARAVAN_TRADE, null)) return false;
        if (de.quest.reputation.SocialReputationService.enabled() && data(world, player.getUUID()).socialReputation().traderWarningActive(
                CaravanCrewLifecycle.resolve(ownerData, key.routeIndex(), merchant.getCrewRole()).id(), QuestState.get(world.getServer()).socialServerTick())) {
            player.sendSystemMessage(Component.translatable("message.village-quest.caravan_crew.trader_warning_pause"), false);
            return false;
        }
        return true;
    }

    private static List<CaravanTraderOffers.Offer> traderOffers(RouteKey key, PlayerQuestData ownerData) {
        int villageIndex = routeInt(ownerData, key.routeIndex(), "village_index") - 1;
        return villageIndex < 0
                ? CaravanTraderOffers.general()
                : CaravanTraderOffers.forVillage(VillageBondType.byId(
                        ownerData.getTradeRouteInt(VillageBondService.villageKey(villageIndex, "type")) - 1));
    }

    private static void openTrader(ServerLevel world, ServerPlayer player, RouteKey key, PlayerQuestData ownerData,
                                   CaravanMerchantEntity merchant, Component feedback) {
        if (!ServerPlayNetworking.canSend(player, de.quest.network.CaravanTradePayload.ID)) return;
        UUID connection = TradeRouteData.ensureConnectionId(ownerData, key.routeIndex());
        var offers = traderOffers(key, ownerData);
        var token = UUID.randomUUID();
        TRADER_SESSIONS.put(player.getUUID(), new TraderSession(token, connection, merchant.getUUID(), world.getGameTime()+1200, offers));
        var allowance = traderAllowance(data(world, player.getUUID()), connection);
        ServerPlayNetworking.send(player, new de.quest.network.CaravanTradePayload(token, merchant.getDisplayName(),
                CurrencyService.getBalance(world, player.getUUID()), Math.max(0, allowance.limit()-allowance.purchases()),
                offers.stream().map(offer -> new de.quest.network.CaravanTradePayload.Offer(
                        new ItemStack(offer.item(), offer.count()), offer.silvermarks())).toList(), feedback,
                de.quest.kingdom.NpcPortrait.texture(merchant)));
    }

    public static void buyFromCaravan(ServerPlayer player, de.quest.network.CaravanTradePayload.Buy action) {
        var world = player.level();
        var session = TRADER_SESSIONS.get(player.getUUID());
        if (session == null || !session.token().equals(action.session())) return;
        TRADER_SESSIONS.remove(player.getUUID());
        if (action.offer() == de.quest.network.CaravanTradePayload.Buy.CLOSE) return;
        if (world.getGameTime() > session.expires() || !canMutateRoute(world, player)
                || !(world.getEntity(session.merchant()) instanceof CaravanMerchantEntity merchant)
                || !merchant.isAlive() || merchant.isRemoved() || merchant.isCourier() || merchant.getCrewRole()!=CaravanRole.TRADER
                || player.distanceToSqr(merchant)>64 || !player.hasLineOfSight(merchant)) {
            closeTrader(player, session);
            return;
        }
        var key = ENTITY_ROUTES.get(merchant.getUUID());
        if (key == null) { closeTrader(player, session); return; }
        var ownerData = data(world, key.ownerId());
        if (key.routeIndex()<0 || key.routeIndex()>=ownerData.getTradeRouteInt(ROUTE_COUNT)
                || !session.connection().equals(TradeRouteData.connectionId(ownerData, key.routeIndex()))
                || event(ownerData, key.routeIndex())!=null || routeAvailability(world, ownerData, key.routeIndex()).suspendsForSettlement()
                || !traderAllowed(world, player, key, ownerData, merchant)
                || action.offer()>=session.offers().size() || !session.offers().equals(traderOffers(key, ownerData))) {
            closeTrader(player, session);
            return;
        }
        var offer = session.offers().get(action.offer());
        PlayerQuestData buyer = data(world, player.getUUID());
        var allowance = traderAllowance(buyer, session.connection());
        var stack = new ItemStack(offer.item(), offer.count());
        var busy = buyer.marketWallet().readOnly() || buyer.marketWallet().marker().filter(marker -> switch(marker.stage()) {
            case BEFORE, AFTER -> true;
            default -> false;
        }).isPresent();
        Component feedback;
        if (allowance.purchases() >= allowance.limit()) {
            feedback = Component.translatable("message.village-quest.caravan_crew.trader_daily_limit", allowance.limit())
                    .withStyle(ChatFormatting.YELLOW);
        } else if (busy) {
            feedback = Component.translatable("message.village-quest.caravan_crew.trader_unavailable").withStyle(ChatFormatting.RED);
        } else if (!TradeRouteInventory.hasSpace(player.getInventory(), stack)) {
            feedback = Component.translatable("message.village-quest.caravan_crew.trader_inventory").withStyle(ChatFormatting.RED);
        } else if (!CurrencyService.canAfford(world, player.getUUID(), offer.silvermarks())) {
            feedback = Component.translatable("message.village-quest.caravan_crew.trader_funds",
                    CurrencyService.formatBalance(offer.silvermarks())).withStyle(ChatFormatting.RED);
        } else if (!de.quest.reward.VanillaRewardService.enqueuePurchase(world,player,List.of(stack),offer.silvermarks())) {
            feedback = Component.translatable("message.village-quest.caravan_crew.trader_unavailable").withStyle(ChatFormatting.RED);
        } else {
            buyer.setTradeRouteInt(allowance.prefix()+"day", allowance.day());
            buyer.setTradeRouteInt(allowance.prefix()+"count", allowance.purchases()+1);
            QuestState.get(world.getServer()).setDirty();
            boolean queued=de.quest.reward.VanillaRewardService.queuedItems(world,player).stream()
                    .anyMatch(item->ItemStack.isSameItemSameComponents(item,stack));
            feedback = Component.translatable(queued?"message.village-quest.caravan_crew.trader_purchase_pending"
                            :"message.village-quest.caravan_crew.trader_bought",
                    offer.count(), new ItemStack(offer.item()).getHoverName()).withStyle(ChatFormatting.GREEN);
        }
        openTrader(world, player, key, ownerData, merchant, feedback);
    }

    private static void closeTrader(ServerPlayer player, TraderSession session) {
        if (ServerPlayNetworking.canSend(player, de.quest.network.CaravanTradePayload.ID))
            ServerPlayNetworking.send(player, new de.quest.network.CaravanTradePayload(session.token(), Component.empty(),
                    0, 0, List.of(), Component.translatable("message.village-quest.caravan_crew.trader_unavailable")));
    }

    private static TraderAllowance traderAllowance(PlayerQuestData buyer, UUID connection) {
        String prefix = "caravan_trade_" + connection + "_";
        int day = (int) Math.min(Integer.MAX_VALUE, de.quest.util.TimeUtil.currentDay());
        day = Math.max(day, buyer.getTradeRouteInt(prefix + "day"));
        int purchases = buyer.getTradeRouteInt(prefix + "day") == day
                ? buyer.getTradeRouteInt(prefix + "count") : 0;
        int limit = de.quest.reputation.SocialReputationRules.decision(
                de.quest.reputation.SocialReputationRules.ServiceKind.CARAVAN_TRADE, buyer.socialReputation(), null).caravanBuyLimit();
        return new TraderAllowance(prefix, day, purchases, limit);
    }

    private record TraderSession(UUID token, UUID connection, UUID merchant, long expires,
                                 List<CaravanTraderOffers.Offer> offers) {}
    private record TraderAllowance(String prefix, int day, int purchases, int limit) {}

    public record AttackOpportunity(UUID incident,UUID village,UUID connection,BlockPos position) {}
    /** Read only the owner's existing loaded ambush. No enemy, path task, chunk ticket or incident is created. */
    public static java.util.Optional<AttackOpportunity> attackOpportunity(ServerPlayer player) {
        if(player==null || !(player.level() instanceof ServerLevel world) || world!=world.getServer().overworld()
                || !world.getServer().isSameThread() || world.getDifficulty()==net.minecraft.world.Difficulty.PEACEFUL
                || VillageQuestServerConfig.get().caravanVisualMode()==VillageQuestServerConfig.CaravanVisualMode.MAP_ONLY
                || !player.isAlive() || player.isSpectator() || player.isCreative() || player.isSleeping() || player.isPassenger()
                || !player.onGround() || !de.quest.kingdom.KingdomAttackPolicy.equipped(player.getHealth(),player.getArmorValue(),
                    player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)) || player.hurtTime>0 || player.isUsingItem()
                || player.getLastHurtByMob()!=null && player.tickCount-player.getLastHurtByMobTimestamp()<400
                || player.getLastHurtMob()!=null && player.tickCount-player.getLastHurtMobTimestamp()<400) return java.util.Optional.empty();
        var ownerData=data(world,player.getUUID());
        var state=de.quest.kingdom.LivingKingdomsState.get(world.getServer());
        for(int index=0;index<Math.min(MAX_ROUTES,ownerData.getTradeRouteInt(ROUTE_COUNT));index++) {
            int elapsed=routeInt(ownerData,index,"event_online_seconds");
            if(event(ownerData,index)!=TradeRouteEventType.FALSE_DISTRESS || routeInt(ownerData,index,"event_progress")!=1
                    || elapsed<0 || elapsed>TradeRouteIncidentPolicy.TIMEOUT_ONLINE_SECONDS-30) continue;
            var runtime=ACTIVE_CARAVANS.get(new RouteKey(player.getUUID(),index)); if(runtime==null || runtime.attackerIds.isEmpty() || runtime.attackerIds.size()>3) continue;
            var route=KingdomRouteConnections.route(state,de.quest.village.VillageLifeState.get(world.getServer()),player.getUUID(),ownerData,index);
            if(route.filter(c -> c.reason().equals("incident")).isEmpty()) continue;
            // Outbound cargo has one unambiguous affected supply village. Return trips stay neutral.
            if(routeInt(ownerData,index,"direction")<0) continue;
            UUID village=route.get().destination();
            if(runtime.merchantIds.isEmpty() || runtime.merchantIds.stream().map(world::getEntity).anyMatch(e ->
                    !(e instanceof CaravanMerchantEntity body) || !body.isAlive() || body.isRemoved() || body.getHealth()<12)) continue;
            var merchant=runtime.merchantIds.stream().map(world::getEntity).filter(e -> e instanceof CaravanMerchantEntity)
                    .map(e -> (CaravanMerchantEntity)e).filter(e -> e.isAlive() && !e.isRemoved() && e.getHealth()>=12 && player.distanceToSqr(e)<=144 && player.hasLineOfSight(e)).findFirst();
            if(merchant.isEmpty()) continue;
            var target=merchant.get();
            boolean loaded=de.quest.kingdom.NativeNpcPathPolicy.loaded(player.blockPosition(),0,24,
                    (x,z) -> world.hasChunkAt(new BlockPos(x*16,player.blockPosition().getY(),z*16)));
            if(!loaded) continue;
            boolean visible=true;
            for(UUID attacker:runtime.attackerIds) {
                var enemy=world.getEntity(attacker);
                if(!(enemy instanceof net.minecraft.world.entity.LivingEntity alive) || !alive.isAlive() || alive.isRemoved()
                        || alive.isInvulnerable() || alive instanceof net.minecraft.world.entity.Mob mob && mob.isNoAi()
                        || player.distanceToSqr(alive)>144 || player.distanceToSqr(alive)<16 || !player.hasLineOfSight(alive)) { visible=false; break; }
            }
            if(!visible || !loadedStraightAccess(world,player.blockPosition(),target.blockPosition())) continue;
            var evidence=new de.quest.kingdom.KingdomAttackPolicy.Evidence(loaded,true,true,true,visible,true,true,
                    (TradeRouteIncidentPolicy.TIMEOUT_ONLINE_SECONDS-routeInt(ownerData,index,"event_online_seconds"))*20);
            if(!de.quest.kingdom.KingdomAttackPolicy.eligible(evidence)) continue;
            try {
                UUID incident=UUID.fromString(ownerData.getTradeRouteString(routeKey(index,"social_incident_id")));
                if(incident.equals(new UUID(0,0))) continue;
                return java.util.Optional.of(new AttackOpportunity(incident,village,route.get().id(),target.blockPosition()));
            } catch(IllegalArgumentException unknownIncident) { /* No reliable ID, no blame. */ }
        }
        return java.util.Optional.empty();
    }
    private static boolean loadedStraightAccess(ServerLevel world,BlockPos from,BlockPos to) {
        int steps=Math.max(Math.abs(from.getX()-to.getX()),Math.abs(from.getZ()-to.getZ()));
        if(steps>12 || Math.abs(from.getY()-to.getY())>2) return false;
        BlockPos previous=from;
        for(int i=0;i<=steps;i++) {
            double fraction=steps==0?0:i/(double)steps;
            int x=(int)Math.round(from.getX()+(to.getX()-from.getX())*fraction),z=(int)Math.round(from.getZ()+(to.getZ()-from.getZ())*fraction);
            if(!world.hasChunkAt(new BlockPos(x,previous.getY(),z))) return false;
            BlockPos safe=TradeRouteSurfaceResolver.safeSurfaceNearY(world,x,previous.getY(),z,1);
            if(safe==null || Math.abs(safe.getY()-previous.getY())>1) return false;
            if(x!=previous.getX() && z!=previous.getZ() && (TradeRouteSurfaceResolver.safeSurfaceNearY(world,x,previous.getY(),previous.getZ(),1)==null
                    || TradeRouteSurfaceResolver.safeSurfaceNearY(world,previous.getX(),previous.getY(),z,1)==null)) return false;
            previous=safe;
        }
        return Math.abs(previous.getY()-to.getY())<=1;
    }

    public static void onMonsterKill(ServerLevel world, ServerPlayer player, Entity killedEntity) {
        if (world == null || world != world.getServer().overworld() || killedEntity == null) {
            return;
        }
        RouteKey key = ATTACKER_ROUTES.remove(killedEntity.getUUID());
        if (key == null) {
            return;
        }
        CaravanRuntime runtime = ACTIVE_CARAVANS.get(key);
        if (runtime != null) {
            runtime.attackerIds.remove(killedEntity.getUUID());
            EncounterEntityLifecycle.forget(killedEntity.getUUID());
        }
        boolean attackersRemain = ATTACKER_ROUTES.containsValue(key);
        if (!attackersRemain) {
            PlayerQuestData ownerData = data(world, key.ownerId());
            if (event(ownerData, key.routeIndex()) != TradeRouteEventType.FALSE_DISTRESS
                    || routeInt(ownerData, key.routeIndex(), "event_progress") != 1) {
                return;
            }
            if (TradeRouteIncidentPolicy.canCompleteAmbush(key.ownerId(),
                    player == null ? null : player.getUUID())) {
                resolveEvent(world, player, key, ownerData, TradeRouteEventType.FALSE_DISTRESS);
            } else {
                setRouteInt(ownerData, key.routeIndex(), "event_progress", 2);
                QuestState.get(world.getServer()).setDirty();
            }
        }
    }

    public static Component activeRouteTargetLabel(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return null;
        }
        PlayerQuestData data = data(world, playerId);
        int count = Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT));
        for (int i = 0; i < count; i++) {
            TradeRouteEventType event = event(data, i);
            if (event != null) {
                return event.label();
            }
        }
        return null;
    }

    public static BlockPos activeRouteTarget(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return null;
        }
        PlayerQuestData data = data(world, playerId);
        int count = Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT));
        for (int i = 0; i < count; i++) {
            if (event(data, i) != null) {
                CaravanRuntime runtime = ACTIVE_CARAVANS.get(new RouteKey(playerId, i));
                if (runtime != null && runtimeHasLivingMerchant(world, runtime) && runtime.lastActual != null) {
                    return runtime.lastActual;
                }
                return routePosition(world, data, i);
            }
        }
        return null;
    }

    public static void resetRoutes(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return;
        }
        PlayerQuestData data = data(world, playerId);
        data.clearTradeRoutes();
        removeOwnerRuntimes(world, playerId);
        QuestState.get(world.getServer()).setDirty();
    }

    /**
     * Removes the persistent route fixture created by the shrine test setup.
     * The separate ledger milestone is retained only when real story/project
     * progression still grants route access after the fixture is removed.
     */
    public static void adminReverseShrineTestNetwork(ServerLevel world,
                                                     UUID playerId,
                                                     boolean keepLedgerMilestone) {
        if (world == null || playerId == null) {
            return;
        }
        PlayerQuestData data = data(world, playerId);
        data.clearTradeRoutes();
        data.setTradeRouteInt("guild_contracts_completed", 0);
        if (!keepLedgerMilestone) {
            data.setMilestoneFlag(LEDGER_GRANT_RECORDED, false);
        }
        removeOwnerRuntimes(world, playerId);
        QuestState.get(world.getServer()).setDirty();
    }

    public static void adminCreateTestNetwork(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return;
        }
        removeOwnerRuntimes(world, player.getUUID());
        PlayerQuestData data = data(world, player.getUUID());
        data.clearTradeRoutes();
        VillageProjectService.unlock(world, player.getUUID(), VillageProjectType.CARAVAN_YARD);

        ShadowsTradeRoadEncounterService.VillageMarker village =
                ShadowsTradeRoadEncounterService.currentVillage(world, player.blockPosition());
        int homeX = village == null ? player.getBlockX() : village.centerX();
        int homeZ = village == null ? player.getBlockZ() : village.centerZ();
        if (village == null) {
            bindPlayerYard(data, homeX, homeZ);
        } else {
            bindVillageHome(data, homeX, homeZ);
        }
        data.setTradeRouteInt(ROUTE_COUNT, MAX_ROUTES);

        int[][] destinations = {
                {homeX + 220, homeZ},
                {homeX - 180, homeZ + 140},
                {homeX + 120, homeZ - 200},
                {homeX - 230, homeZ - 110},
                {homeX + 190, homeZ + 180}
        };
        int[] progress = {3500, 4600, 4000, 2200, 6800};
        int[] qualities = {28, 82, 54, 67, 38};
        TradeRouteStatus[] statuses = {
                TradeRouteStatus.DANGEROUS,
                TradeRouteStatus.FLOURISHING,
                TradeRouteStatus.DANGEROUS,
                TradeRouteStatus.SECURED,
                TradeRouteStatus.DANGEROUS
        };
        for (int i = 0; i < MAX_ROUTES; i++) {
            setRouteInt(data, i, "x", destinations[i][0]);
            setRouteInt(data, i, "z", destinations[i][1]);
            setRouteInt(data, i, "progress", progress[i]);
            setRouteInt(data, i, "direction", 1);
            setRouteInt(data, i, "quality", qualities[i]);
            setRouteInt(data, i, "status", statuses[i].id());
            setRouteInt(data, i, "runs", i + 1);
            setRouteInt(data, i, "successes", i + 2);
            setRouteInt(data, i, "specialization", TradeRouteSpecialization.values()[i + 1].id());
        }
        setRouteInt(data, 0, "upgrades", TradeRouteUpgrade.REINFORCED_WHEELS.bit()
                | TradeRouteUpgrade.LANTERN_CREW.bit()
                | TradeRouteUpgrade.WEATHER_COVERS.bit()
                | TradeRouteUpgrade.ESCORTS.bit()
                | TradeRouteUpgrade.INSURANCE.bit()
                | TradeRouteUpgrade.TRADE_OFFICE.bit());
        setRouteInt(data, 1, "upgrades", TradeRouteUpgrade.REINFORCED_WHEELS.bit()
                | TradeRouteUpgrade.LANTERN_CREW.bit());
        data.setTradeRouteInt("guild_contracts_completed", 12);
        CurrencyService.addBalance(world, player.getUUID(), 300);
        setRouteWaypoints(data, 0, List.of(
                new RoutePoint(homeX + 70, homeZ + 34),
                new RoutePoint(homeX + 148, homeZ + 30)
        ));
        setRouteWaypoints(data, 1, List.of(
                new RoutePoint(homeX - 54, homeZ - 24),
                new RoutePoint(homeX - 118, homeZ + 52)
        ));
        setRouteWaypoints(data, 2, List.of(
                new RoutePoint(homeX + 24, homeZ - 76),
                new RoutePoint(homeX + 92, homeZ - 132)
        ));
        setRouteWaypoints(data, 3, List.of(
                new RoutePoint(homeX - 88, homeZ - 18),
                new RoutePoint(homeX - 150, homeZ - 96)
        ));
        setRouteWaypoints(data, 4, List.of(
                new RoutePoint(homeX + 52, homeZ + 88),
                new RoutePoint(homeX + 136, homeZ + 104)
        ));
        setRouteInt(data, 0, "event", TradeRouteEventType.BROKEN_WHEEL.id());
        setRouteInt(data, 0, "event_day", currentWorldDay(world));
        setRouteInt(data, 0, "event_online_seconds", 0);
        setRouteInt(data, 2, "event", TradeRouteEventType.FALSE_DISTRESS.id());
        setRouteInt(data, 2, "event_day", currentWorldDay(world));
        setRouteInt(data, 2, "event_online_seconds", 0);
        QuestState.get(world.getServer()).setDirty();
        grantLedger(world, player);
        giveTestWayfinder(player);
        openMap(world, player);
    }

    public static boolean adminSetTestEvent(ServerLevel world,
                                            ServerPlayer player,
                                            int routeIndex,
                                            String eventKey) {
        if (world == null || player == null) {
            return false;
        }
        PlayerQuestData data = data(world, player.getUUID());
        int count = Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT));
        if (routeIndex < 0 || routeIndex >= count) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.route_invalid", count)
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        TradeRouteEventType selected = "clear".equalsIgnoreCase(eventKey)
                ? null
                : TradeRouteEventType.byKey(eventKey);
        if (selected == null && !"clear".equalsIgnoreCase(eventKey)) {
            player.sendSystemMessage(Component.translatable("command.village-quest.questadmin.routes.testevent.invalid", eventKey)
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        setRouteInt(data, routeIndex, "event", selected == null ? 0 : selected.id());
        data.setTradeRouteString(routeKey(routeIndex, "social_incident_id"), "");
        setRouteInt(data, routeIndex, "event_day", selected == null ? 0 : currentWorldDay(world));
        setRouteInt(data, routeIndex, "event_online_seconds", 0);
        setRouteInt(data, routeIndex, "event_progress", 0);
        removeRuntime(world, new RouteKey(player.getUUID(), routeIndex));
        QuestState.get(world.getServer()).setDirty();
        SurveyorCompassQuestService.selectRouteEventMode(world, player.getUUID());
        player.sendSystemMessage(Component.translatable("command.village-quest.questadmin.routes.testevent",
                routeName(routeIndex), selected == null
                        ? Component.translatable("text.village-quest.trade_route.event.none")
                        : selected.label()).withStyle(ChatFormatting.GREEN), false);
        if (selected != null) {
            player.sendSystemMessage(selected.help().copy().withStyle(ChatFormatting.YELLOW), false);
        }
        return true;
    }

    /** Positions Route 1 just before the midpoint used by the Last Relay guarantee. */
    public static boolean adminPrepareLastRelayTest(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) return false;
        PlayerQuestData data = data(world, player.getUUID());
        if (Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT)) <= 0) return false;
        setRouteInt(data, 0, "event", 0);
        setRouteInt(data, 0, "event_day", 0);
        setRouteInt(data, 0, "event_online_seconds", 0);
        setRouteInt(data, 0, "event_progress", 0);
        setRouteInt(data, 0, "progress", PROGRESS_MAX / 2 - 100);
        setRouteInt(data, 0, "direction", 1);
        data.setTradeRouteFlag(routeKey(0, "stopped"), false);
        removeRuntime(world, new RouteKey(player.getUUID(), 0));
        QuestState.get(world.getServer()).setDirty();
        SurveyorCompassQuestService.selectRouteEventMode(world, player.getUUID());
        return true;
    }

    /** Rebinds one synthetic QA route to a real inhabited village for authoritative board testing. */
    public static boolean adminSetTestDestination(ServerLevel world, ServerPlayer player,
                                                  int routeIndex, int x, int z) {
        if (world == null || player == null || routeIndex < 0 || routeIndex >= MAX_ROUTES) return false;
        PlayerQuestData data = data(world, player.getUUID());
        if (routeIndex >= Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT))) return false;
        setRouteInt(data, routeIndex, "x", x);
        setRouteInt(data, routeIndex, "z", z);
        setRouteWaypoints(data, routeIndex, List.of());
        removeRuntime(world, new RouteKey(player.getUUID(), routeIndex));
        QuestState.get(world.getServer()).setDirty();
        return true;
    }

    /** Clears every seeded incident for shrine-only test setups without changing normal route tests. */
    public static void adminClearAllTestEvents(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) return;
        PlayerQuestData data = data(world, playerId);
        int count = Math.min(MAX_ROUTES, Math.max(0, data.getTradeRouteInt(ROUTE_COUNT)));
        for (int routeIndex = 0; routeIndex < count; routeIndex++) {
            setRouteInt(data, routeIndex, "event", 0);
            setRouteInt(data, routeIndex, "event_day", 0);
            setRouteInt(data, routeIndex, "event_online_seconds", 0);
            setRouteInt(data, routeIndex, "event_progress", 0);
            removeRuntime(world, new RouteKey(playerId, routeIndex));
        }
        QuestState.get(world.getServer()).setDirty();
    }

    private static void tickRoute(ServerLevel world, UUID ownerId, PlayerQuestData data, int routeIndex) {
        RouteKey key = new RouteKey(ownerId, routeIndex);
        if (routeAvailability(world, data, routeIndex).suspendsForSettlement()) {
            removeRuntime(world, key);
            return;
        }
        if (isStopped(data, routeIndex)) {
            return;
        }

        boolean mapOnly = VillageQuestServerConfig.get().caravanVisualMode()
                == VillageQuestServerConfig.CaravanVisualMode.MAP_ONLY;
        TradeRouteEventType currentEvent = event(data, routeIndex);
        ServerPlayer owner = world.getServer().getPlayerList().getPlayer(ownerId);
        if (currentEvent != null && (owner == null || owner.level() != world)) {
            removeRuntime(world, key);
            return;
        }
        if (mapOnly && currentEvent != null) {
            clearEventForMapOnlyMode(world, key, data);
            currentEvent = null;
        }
        if (currentEvent != null) {
            int onlineSeconds = TradeRouteIncidentPolicy.advanceOnlineSeconds(
                    routeInt(data, routeIndex, "event_online_seconds"), true);
            setRouteInt(data, routeIndex, "event_online_seconds", onlineSeconds);
            QuestState.get(world.getServer()).setDirty();
            if (TradeRouteIncidentPolicy.timedOut(onlineSeconds)) {
                failEvent(world, key, data, currentEvent);
                currentEvent = null;
            } else if (currentEvent == TradeRouteEventType.STORM_CAMP) {
                tickStormCamp(world, key, data);
            } else if (currentEvent == TradeRouteEventType.FALSE_DISTRESS) {
                DifficultyObjectiveMode eventMode = ensureRouteEventMode(world, key, data);
                if (routeInt(data, key.routeIndex(), "event_progress") > 0) {
                    if (eventMode == DifficultyObjectiveMode.PEACEFUL) {
                        tickPeacefulRouteEmergency(world, key, data);
                    } else {
                        tickAmbush(world, key, data);
                    }
                }
            }
        }

        if (currentEvent == null && !shouldHoldObservedProgress(world, key, data)) {
            advanceRoute(world, ownerId, data, routeIndex);
        }
        if (mapOnly) {
            if (ACTIVE_CARAVANS.containsKey(key)) {
                removeRuntime(world, key);
            }
        } else {
            materializeNearPlayers(world, key, data);
        }
    }

    private static void clearEventForMapOnlyMode(ServerLevel world, RouteKey key, PlayerQuestData data) {
        setRouteInt(data, key.routeIndex(), "event", 0);
        setRouteInt(data, key.routeIndex(), "event_day", 0);
        setRouteInt(data, key.routeIndex(), "event_online_seconds", 0);
        setRouteInt(data, key.routeIndex(), "event_progress", 0);
        setRouteInt(data, key.routeIndex(), "event_mode", 0);
        CaravanRuntime runtime = ACTIVE_CARAVANS.get(key);
        if (runtime != null) {
            discardAttackers(world, runtime);
        }
        QuestState.get(world.getServer()).setDirty();
    }

    private static boolean shouldHoldObservedProgress(ServerLevel world,
                                                      RouteKey key,
                                                      PlayerQuestData data) {
        CaravanRuntime runtime = ACTIVE_CARAVANS.get(key);
        if (runtime == null || runtime.lastActual == null || !runtimeHasLivingMerchant(world, runtime)) {
            return false;
        }
        if (CaravanProtectionService.response(TradeRouteData.connectionId(data, key.routeIndex()),
                QuestState.get(world.getServer()).socialServerTick()) != null) return true;
        BlockPos expected = routePosition(world, data, key.routeIndex());
        boolean observed = nearestPlayer(world, runtime.lastActual, MATERIALIZE_RADIUS) != null
                || nearestPlayer(world, expected, MATERIALIZE_RADIUS) != null;
        double drift = Math.sqrt(runtime.lastActual.distSqr(expected));
        return TradeRouteNavigationPolicy.holdVirtualProgress(observed, drift, runtime.stuckSeconds);
    }

    private static void advanceRoute(ServerLevel world, UUID ownerId, PlayerQuestData data, int routeIndex) {
        RouteKey key = new RouteKey(ownerId, routeIndex);
        int progress = clampProgress(routeInt(data, routeIndex, "progress"));
        int direction = routeInt(data, routeIndex, "direction") < 0 ? -1 : 1;
        int oldProgress = progress;
        boolean wasFerry = ferryState(data, routeIndex, progress, direction).active();
        int proposedProgress = progress + direction * movementStep(data, routeIndex);
        FerryBoarding boarding = crossedFerryBoarding(
                data, routeIndex, progress, proposedProgress, direction);
        boolean boardingHeld = boarding != null && shouldWaitForPhysicalBoarding(world, key, boarding);
        if (boardingHeld) {
            progress = boarding.progress();
        } else {
            progress = proposedProgress;
        }
        boolean arrived = !boardingHeld && (progress >= PROGRESS_MAX || progress <= 0);
        if (arrived) {
            progress = progress >= PROGRESS_MAX ? PROGRESS_MAX : 0;
            direction *= -1;
            setRouteInt(data, routeIndex, "runs", routeInt(data, routeIndex, "runs") + 1);
            setRouteInt(data, routeIndex, "direction", direction);
            int patrolCycles = routeInt(data, routeIndex, "patrol_cycles");
            if (patrolCycles > 0) {
                setRouteInt(data, routeIndex, "patrol_cycles", patrolCycles - 1);
            }
            if (!data.hasTradeRouteFlag(routeKey(routeIndex, "crew_journey_interrupted"))) {
                payArrival(world, ownerId, data, routeIndex);
                onDispatchArrival(world, ownerId, data, routeIndex, progress);
            }
            safeCrewDeparture(world, ownerId, data, routeIndex);
        }
        setRouteInt(data, routeIndex, "progress", progress);
        boolean isFerry = ferryState(data, routeIndex, progress, direction).active();
        if (wasFerry != isFerry) {
            BlockPos soundPosition = routePosition(world, data, routeIndex, progress);
            world.playSound(null, soundPosition, SoundEvents.BOAT_PADDLE_WATER,
                    SoundSource.PLAYERS, 0.55f, isFerry ? 0.9f : 1.15f);
        }

        if (!arrived && crossedMidpoint(oldProgress, progress)) {
            maybeStartEvent(world, ownerId, data, routeIndex);
        }
        QuestState.get(world.getServer()).setDirty();
    }

    private static void advanceOfflineRoute(ServerLevel world,
                                            UUID ownerId,
                                            PlayerQuestData data,
                                            int routeIndex,
                                            int elapsedSeconds) {
        if (elapsedSeconds <= 0 || isStopped(data, routeIndex)
                || routeAvailability(world, data, routeIndex).suspendsForSettlement()
                || event(data, routeIndex) != null) {
            return;
        }
        int progress = clampProgress(routeInt(data, routeIndex, "progress"));
        int direction = routeInt(data, routeIndex, "direction") < 0 ? -1 : 1;
        long remaining = (long) movementStep(data, routeIndex) * elapsedSeconds;
        while (remaining > 0L) {
            int toBoundary = direction > 0 ? PROGRESS_MAX - progress : progress;
            if (remaining < toBoundary) {
                progress += direction * (int) remaining;
                remaining = 0L;
                continue;
            }
            progress = direction > 0 ? PROGRESS_MAX : 0;
            remaining -= toBoundary;
            direction *= -1;
            setRouteInt(data, routeIndex, "runs", routeInt(data, routeIndex, "runs") + 1);
            int patrolCycles = routeInt(data, routeIndex, "patrol_cycles");
            if (patrolCycles > 0) {
                setRouteInt(data, routeIndex, "patrol_cycles", patrolCycles - 1);
            }
            if (!data.hasTradeRouteFlag(routeKey(routeIndex, "crew_journey_interrupted"))) {
                payArrival(world, ownerId, data, routeIndex);
                onDispatchArrival(world, ownerId, data, routeIndex, progress);
            }
            safeCrewDeparture(world, ownerId, data, routeIndex);
            if (toBoundary == 0 && remaining > 0L) {
                continue;
            }
        }
        setRouteInt(data, routeIndex, "progress", progress);
        setRouteInt(data, routeIndex, "direction", direction);
        QuestState.get(world.getServer()).setDirty();
    }

    private static TradeRouteAvailability.Reason routeAvailability(ServerLevel world,
                                                                  PlayerQuestData data,
                                                                  int routeIndex) {
        VillageLifeState life = VillageLifeState.get(world.getServer());
        String dimension = world.dimension().identifier().toString();
        VillageLifeState.Status hub = isPlayerYard(data) || !hasHome(data)
                ? VillageLifeState.Status.ACTIVE
                : life.status(new VillageLifeState.VillageKey(dimension,
                        data.getTradeRouteInt(HOME_X), data.getTradeRouteInt(HOME_Z)));
        VillageLifeState.Status destination = life.status(new VillageLifeState.VillageKey(
                dimension, routeInt(data, routeIndex, "x"), routeInt(data, routeIndex, "z")));
        TradeRouteAvailability.Reason reason = TradeRouteAvailability.reason(isStopped(data, routeIndex),
                activeSurveyIndex(data) == routeIndex, event(data, routeIndex) != null,
                isPlayerYard(data), hub, destination);
        if (reason.suspendsForSettlement() || reason == TradeRouteAvailability.Reason.SURVEY_IN_PROGRESS) return reason;
        return KingdomRouteEndpoints.requiresResurvey(de.quest.kingdom.LivingKingdomsState.get(world.getServer()),
                data, dimension, routeIndex) ? TradeRouteAvailability.Reason.ANCHOR_MOVED : reason;
    }

    static boolean settlementAvailable(ServerLevel world, PlayerQuestData data, int routeIndex) {
        return world != null && data != null && routeIndex >= 0
                && routeIndex < Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT))
                && !routeAvailability(world, data, routeIndex).suspendsForSettlement();
    }

    private static int movementStep(PlayerQuestData data, int routeIndex) {
        double distance = Math.max(96.0, routeTraversalDistance(data, routeIndex));
        double blocksPerSecond = routeBlocksPerSecond(data, routeIndex);
        return Math.max(1, (int) Math.round(blocksPerSecond * PROGRESS_MAX / distance));
    }

    private static double routeBlocksPerSecond(PlayerQuestData data, int routeIndex) {
        int quality = quality(data, routeIndex);
        double blocksPerSecond = 0.55 + quality * 0.0065;
        if (hasUpgrade(data, routeIndex, TradeRouteUpgrade.REINFORCED_WHEELS)) {
            blocksPerSecond *= 1.08;
        }
        return blocksPerSecond;
    }

    private static void maybeStartEvent(ServerLevel world, UUID ownerId, PlayerQuestData data, int routeIndex) {
        ServerPlayer owner = world.getServer().getPlayerList().getPlayer(ownerId);
        if (VillageQuestServerConfig.get().caravanVisualMode()
                == VillageQuestServerConfig.CaravanVisualMode.MAP_ONLY
                || !TradeRouteIncidentPolicy.canStart(owner != null)
                || !hasCaravanYard(world, ownerId) || hasActiveEvent(data)
                || ferryState(data, routeIndex,
                clampProgress(routeInt(data, routeIndex, "progress")),
                routeInt(data, routeIndex, "direction") < 0 ? -1 : 1).active()) {
            return;
        }
        int runs = routeInt(data, routeIndex, "runs");
        int eventStamp = routeInt(data, routeIndex, "event_stamp");
        if (eventStamp == runs + 1) {
            return;
        }
        setRouteInt(data, routeIndex, "event_stamp", runs + 1);
        boolean lastRelayIncident = needsLastRelayIncident(world, ownerId);
        if(!lastRelayIncident && data.hasTradeRouteFlag(TUTORIAL_EVENT_SEEN)
                && !TradeRouteIncidentPolicy.ready(data,world.getServer().overworld().getGameTime()))return;
        if (!lastRelayIncident && routeInt(data, routeIndex, "patrol_cycles") > 0) {
            return;
        }
        int protection = routeInt(data, routeIndex, "incident_protection");
        if (!lastRelayIncident && protection > 0) {
            setRouteInt(data, routeIndex, "incident_protection", protection - 1);
            QuestState.get(world.getServer()).setDirty();
            return;
        }
        int quality = quality(data, routeIndex);
        TradeRouteIncidentApproach approach = incidentApproach(data, routeIndex);
        int eventChance = Math.max(8, Math.min(40, 38 - quality / 4
                + (status(data, routeIndex) == TradeRouteStatus.DANGEROUS ? 8 : 0)
                - (status(data, routeIndex) == TradeRouteStatus.FLOURISHING ? 5 : 0)
                - (hasUpgrade(data, routeIndex, TradeRouteUpgrade.LANTERN_CREW) ? 4 : 0)
                - (hasUpgrade(data, routeIndex, TradeRouteUpgrade.WEATHER_COVERS) ? 3 : 0)
                - (hasUpgrade(data, routeIndex, TradeRouteUpgrade.ESCORTS) ? 6 : 0)
                - ProsperityService.roadWatchEventReduction(world, ownerId)
                + approach.eventChanceDelta()));
        boolean tutorialEvent = !data.hasTradeRouteFlag(TUTORIAL_EVENT_SEEN);
        int roll = Math.floorMod(ownerId.hashCode() + routeIndex * 37 + runs * 17, 100);
        if (!tutorialEvent && !lastRelayIncident && roll >= eventChance) {
            return;
        }
        if (!tutorialEvent && !lastRelayIncident && data.getTradeRouteInt(WARDEN_CHARGES) > 0) {
            data.setTradeRouteInt(WARDEN_CHARGES, data.getTradeRouteInt(WARDEN_CHARGES) - 1);
            if (ClientPreferenceService.caravanEventNotifications(owner)) {
                owner.sendSystemMessage(Component.translatable("message.village-quest.roadwarden_horn.prevented",
                        routeName(routeIndex)).withStyle(ChatFormatting.GOLD), false);
            }
            return;
        }
        TradeRouteEventType[] events = VillageBondService.hasSigil(world, ownerId)
                ? TradeRouteEventType.values()
                : java.util.Arrays.copyOf(TradeRouteEventType.values(), 8);
        TradeRouteEventType selected = events[Math.floorMod(ownerId.hashCode() + routeIndex * 11 + runs * 5, events.length)];
        data.setTradeRouteString(routeKey(routeIndex, "social_incident_id"), UUID.randomUUID().toString());
        setRouteInt(data, routeIndex, "event", selected.id());
        setRouteInt(data, routeIndex, "event_day", currentWorldDay(world));
        setRouteInt(data, routeIndex, "event_online_seconds", 0);
        setRouteInt(data, routeIndex, "event_progress", 0);
        setRouteInt(data, routeIndex, "event_mode",
                DifficultyObjectiveMode.forDifficulty(world.getDifficulty()).serializedId());
        data.setTradeRouteFlag(TUTORIAL_EVENT_SEEN, true);
        TradeRouteIncidentPolicy.started(data,world.getServer().overworld().getGameTime());
        SurveyorCompassQuestService.selectRouteEventMode(world, ownerId);
        if (ClientPreferenceService.caravanEventNotifications(owner)) {
            owner.sendSystemMessage(Component.translatable("message.village-quest.trade_route.event.started",
                    routeName(routeIndex), selected.label()).withStyle(ChatFormatting.RED), false);
            owner.sendSystemMessage(selected.help().copy().withStyle(ChatFormatting.YELLOW), false);
            world.playSound(null, owner.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 0.45f, 1.35f);
        }
    }

    private static boolean needsLastRelayIncident(ServerLevel world, UUID ownerId) {
        if (world == null || ownerId == null
                || !StoryQuestService.isActive(world, ownerId, StoryArcType.SHRINES_BETWEEN_ROADS)
                || StoryQuestService.chapterIndex(world, ownerId, StoryArcType.SHRINES_BETWEEN_ROADS) != 5) {
            return false;
        }
        int contractBaseline = StoryQuestService.getQuestInt(
                world, ownerId, StoryQuestKeys.SHRINES_RELAY_CONTRACT_BASELINE);
        int successBaseline = StoryQuestService.getQuestInt(
                world, ownerId, StoryQuestKeys.SHRINES_RELAY_SUCCESS_BASELINE);
        return shouldGuaranteeLastRelayIncident(
                true,
                StoryQuestService.chapterIndex(world, ownerId, StoryArcType.SHRINES_BETWEEN_ROADS),
                completedGuildContracts(world, ownerId),
                contractBaseline,
                totalRouteSuccesses(world, ownerId),
                successBaseline);
    }

    static boolean shouldGuaranteeLastRelayIncident(boolean activeShrineStory,
                                                    int chapterIndex,
                                                    int completedContracts,
                                                    int contractBaseline,
                                                    int routeSuccesses,
                                                    int successBaseline) {
        return activeShrineStory
                && chapterIndex == 5
                && completedContracts > contractBaseline
                && routeSuccesses <= successBaseline;
    }

    private static void tickStormCamp(ServerLevel world, RouteKey key, PlayerQuestData data) {
        BlockPos target = runtimeInteractionTarget(world, key, data);
        ServerPlayer owner = world.getServer().getPlayerList().getPlayer(key.ownerId());
        if (owner == null || owner.level() != world
                || owner.blockPosition().distSqr(target)
                > EVENT_INTERACTION_RADIUS * (double) EVENT_INTERACTION_RADIUS) {
            return;
        }
        int seconds = routeInt(data, key.routeIndex(), "event_progress") + 1;
        setRouteInt(data, key.routeIndex(), "event_progress", seconds);
        QuestState.get(world.getServer()).setDirty();
        if (seconds >= STORM_CAMP_SECONDS) {
            resolveEvent(world, owner, key, data, TradeRouteEventType.STORM_CAMP);
        }
    }

    private static DifficultyObjectiveMode ensureRouteEventMode(ServerLevel world,
                                                                RouteKey key,
                                                                PlayerQuestData data) {
        DifficultyObjectiveState.Transition transition = DifficultyObjectiveState.transition(
                routeInt(data, key.routeIndex(), "event_mode"), world.getDifficulty());
        if (transition.switched()) {
            CaravanRuntime runtime = ACTIVE_CARAVANS.get(key);
            if (runtime != null) {
                discardAttackers(world, runtime);
            }
            setRouteInt(data, key.routeIndex(), "event_progress", 0);
        }
        if (transition.initialized() || transition.switched()) {
            setRouteInt(data, key.routeIndex(), "event_mode", transition.persistedValue());
            QuestState.get(world.getServer()).setDirty();
        }
        if (transition.switched()) {
            ServerPlayer owner = world.getServer().getPlayerList().getPlayer(key.ownerId());
            if (owner != null) {
                owner.sendSystemMessage(Component.translatable(
                        "message.village-quest.difficulty_objective.switched",
                        Component.translatable(transition.mode() == DifficultyObjectiveMode.PEACEFUL
                                ? "message.village-quest.difficulty_objective.mode.peaceful"
                                : "message.village-quest.difficulty_objective.mode.combat")
                ).withStyle(ChatFormatting.GOLD), false);
            }
        }
        return transition.mode();
    }

    private static void tickPeacefulRouteEmergency(ServerLevel world,
                                                    RouteKey key,
                                                    PlayerQuestData data) {
        BlockPos target = runtimeInteractionTarget(world, key, data);
        ServerPlayer helper = world.getServer().getPlayerList().getPlayer(key.ownerId());
        if (helper != null && (helper.level() != world
                || helper.blockPosition().distSqr(target)
                > EVENT_INTERACTION_RADIUS * (double) EVENT_INTERACTION_RADIUS * 4.0)) {
            helper = null;
        }
        int before = routeInt(data, key.routeIndex(), "event_progress");
        int after = RouteEmergencyProgress.advance(before, helper != null);
        if (after != before) {
            setRouteInt(data, key.routeIndex(), "event_progress", after);
            QuestState.get(world.getServer()).setDirty();
            int beforeCheckpoints = RouteEmergencyProgress.checkpoints(before);
            int afterCheckpoints = RouteEmergencyProgress.checkpoints(after);
            if (helper != null && afterCheckpoints > beforeCheckpoints) {
                helper.sendSystemMessage(Component.translatable(
                        "message.village-quest.trade_route.event.false_distress.peaceful.checkpoint",
                        afterCheckpoints,
                        3
                ).withStyle(ChatFormatting.GOLD), true);
            }
        }
        if (RouteEmergencyProgress.complete(after)) {
            resolveEvent(world, helper, key, data, TradeRouteEventType.FALSE_DISTRESS);
        }
    }

    private static void tickAmbush(ServerLevel world, RouteKey key, PlayerQuestData data) {
        if (routeInt(data, key.routeIndex(), "event_progress") == 2) {
            return;
        }
        CaravanRuntime runtime = ACTIVE_CARAVANS.get(key);
        if (runtime == null) {
            setRouteInt(data, key.routeIndex(), "event_progress", 0);
            QuestState.get(world.getServer()).setDirty();
            return;
        }
        for (UUID attackerId : List.copyOf(runtime.attackerIds)) {
            Entity attacker = findEntity(world, attackerId);
            if (EncounterEntityLifecycle.defeated(attackerId, attacker)) {
                EncounterEntityLifecycle.forget(attackerId);
                runtime.attackerIds.remove(attackerId);
                ATTACKER_ROUTES.remove(attackerId);
            }
        }
        if (runtime.attackerIds.stream().anyMatch(EncounterEntityLifecycle::terminated)) {
            discardAttackers(world, runtime);
            setRouteInt(data, key.routeIndex(), "event_progress", 0);
            QuestState.get(world.getServer()).setDirty();
            return;
        }
        if (runtime.attackerIds.isEmpty()) {
            setRouteInt(data, key.routeIndex(), "event_progress", 2);
            QuestState.get(world.getServer()).setDirty();
        }
    }

    private static void resolveEvent(ServerLevel world,
                                     ServerPlayer helper,
                                     RouteKey key,
                                     PlayerQuestData ownerData,
                                     TradeRouteEventType event) {
        if (de.quest.shrine.VillageIntroRequestService.blocksActions(world,key.ownerId())) return;
        if (event(ownerData, key.routeIndex()) != event) {
            return;
        }
        if (event == TradeRouteEventType.FALSE_DISTRESS
                && !TradeRouteIncidentPolicy.canProgress(key.ownerId(),
                        helper == null ? null : helper.getUUID())) {
            return;
        }
        String socialIncident = ownerData.getTradeRouteString(routeKey(key.routeIndex(), "social_incident_id"));
        if (helper != null && !socialIncident.isBlank()) {
            if(event==TradeRouteEventType.FALSE_DISTRESS) de.quest.kingdom.KingdomAttackService.helped(world,helper,socialIncident);
            de.quest.reputation.SocialReputationService.recordNamedBenefit(world.getServer(), helper.getUUID(),
                    de.quest.reputation.SocialReputationRules.BenefitKind.INCIDENT,
                    socialIncident, List.of());
        }
        ownerData.setTradeRouteString(routeKey(key.routeIndex(), "social_incident_id"), "");
        setRouteInt(ownerData, key.routeIndex(), "event", 0);
        setRouteInt(ownerData, key.routeIndex(), "event_day", 0);
        setRouteInt(ownerData, key.routeIndex(), "event_online_seconds", 0);
        setRouteInt(ownerData, key.routeIndex(), "event_progress", 0);
        setRouteInt(ownerData, key.routeIndex(), "event_mode", 0);
        int successes = routeInt(ownerData, key.routeIndex(), "successes") + 1;
        setRouteInt(ownerData, key.routeIndex(), "successes", successes);
        setRouteInt(ownerData, key.routeIndex(), "status",
                successes >= 4 ? TradeRouteStatus.FLOURISHING.id() : TradeRouteStatus.SECURED.id());
        setRouteInt(ownerData, key.routeIndex(), "incident_protection",
                VillageQuestServerConfig.get().adventureProfile().incidentProtection()
                        + (incidentApproach(ownerData, key.routeIndex()) == TradeRouteIncidentApproach.CAREFUL ? 1 : 0));
        QuestState.get(world.getServer()).setDirty();

        ServerPlayer owner = world.getServer().getPlayerList().getPlayer(key.ownerId());
        if (owner != null) {
            int reward = eventReward(ownerData, key.routeIndex(), event);
            int reputation = Math.max(4, Math.min(10, reward / 2 + 2));
            CurrencyService.addBalance(world, key.ownerId(), reward);
            ReputationService.add(world, key.ownerId(), ReputationService.ReputationTrack.TRADE, reputation);
            owner.sendSystemMessage(Component.translatable("message.village-quest.trade_route.event.resolved",
                    event.label(), routeName(key.routeIndex())).withStyle(ChatFormatting.GREEN), false);
            world.playSound(null, owner.blockPosition(), SoundEvents.PLAYER_LEVELUP,
                    SoundSource.PLAYERS, 0.55f, 1.35f);
            refreshUi(world, owner);
        }
        CaravanRuntime runtime = ACTIVE_CARAVANS.get(key);
        if (runtime != null) {
            discardAttackers(world, runtime);
            updateMerchantRoles(world, key, runtime, null);
        }
    }

    private static void failEvent(ServerLevel world, RouteKey key, PlayerQuestData data, TradeRouteEventType event) {
        setRouteInt(data, key.routeIndex(), "event", 0);
        setRouteInt(data, key.routeIndex(), "event_day", 0);
        setRouteInt(data, key.routeIndex(), "event_online_seconds", 0);
        setRouteInt(data, key.routeIndex(), "event_progress", 0);
        setRouteInt(data, key.routeIndex(), "event_mode", 0);
        setRouteInt(data, key.routeIndex(), "failures", routeInt(data, key.routeIndex(), "failures") + 1);
        if (!hasUpgrade(data, key.routeIndex(), TradeRouteUpgrade.INSURANCE)) {
            setRouteInt(data, key.routeIndex(), "successes", Math.max(0, routeInt(data, key.routeIndex(), "successes") - 1));
        }
        setRouteInt(data, key.routeIndex(), "status", TradeRouteStatus.DANGEROUS.id());
        setRouteInt(data, key.routeIndex(), "incident_protection",
                VillageQuestServerConfig.get().adventureProfile().incidentProtection()
                        + (incidentApproach(data, key.routeIndex()) == TradeRouteIncidentApproach.CAREFUL ? 1 : 0));
        int strain = Math.max(1, (int) Math.round(
                VillageQuestServerConfig.get().adventureProfile().routeFailureStrain()
                        * incidentApproach(data, key.routeIndex()).failureMultiplier()));
        VillageBondService.recordRouteFailure(world, key.ownerId(),
                routeInt(data, key.routeIndex(), "x"), routeInt(data, key.routeIndex(), "z"), strain);
        QuestState.get(world.getServer()).setDirty();
        ServerPlayer owner = world.getServer().getPlayerList().getPlayer(key.ownerId());
        if (owner != null && ClientPreferenceService.caravanEventNotifications(owner)) {
            owner.sendSystemMessage(Component.translatable("message.village-quest.trade_route.event.failed",
                    routeName(key.routeIndex()), event.label()).withStyle(ChatFormatting.RED), false);
        }
        CaravanRuntime runtime = ACTIVE_CARAVANS.get(key);
        if (runtime != null) {
            discardAttackers(world, runtime);
        }
    }

    private static boolean startAmbush(ServerLevel world, ServerPlayer helper, RouteKey key, PlayerQuestData data) {
        if (routeInt(data, key.routeIndex(), "event_progress") > 0) {
            helper.sendSystemMessage(Component.translatable("message.village-quest.trade_route.event.false_distress.fight")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        CaravanRuntime runtime = ACTIVE_CARAVANS.get(key);
        if (runtime == null) {
            return false;
        }
        if (ensureRouteEventMode(world, key, data) == DifficultyObjectiveMode.PEACEFUL) {
            boolean supplied = TradeRouteInventory.consumePair(
                    helper,
                    TradeRouteInventory::isPlank,
                    8,
                    stack -> stack.is(Items.IRON_INGOT),
                    4
            );
            if (!supplied) {
                helper.sendSystemMessage(Component.translatable(
                        "message.village-quest.trade_route.event.false_distress.peaceful.requirements"
                ).withStyle(ChatFormatting.YELLOW), false);
                return false;
            }
            setRouteInt(data, key.routeIndex(), "event_progress", 1);
            QuestState.get(world.getServer()).setDirty();
            helper.sendSystemMessage(Component.translatable(
                    "message.village-quest.trade_route.event.false_distress.peaceful.started"
            ).withStyle(ChatFormatting.GOLD), false);
            return false;
        }
        for (int i = 0; i < 3; i++) {
            TraitorEntity traitor = new TraitorEntity(ModEntities.TRAITOR, world);
            double angle = (Math.PI * 2.0 * i) / 3.0;
            double x = helper.getX() + Math.cos(angle) * 7.0;
            double z = helper.getZ() + Math.sin(angle) * 7.0;
            BlockPos surface = findNearbySafeSurface(world, (int) Math.floor(x), (int) Math.floor(z), 5);
            if (surface == null) {
                continue;
            }
            traitor.setPos(surface.getX() + 0.5, surface.getY(), surface.getZ() + 0.5);
            traitor.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
            traitor.addTag(TAG_ROUTE_ATTACKER);
            traitor.addTag(ownerTag(key.ownerId()));
            traitor.addTag(routeTag(key.routeIndex()));
            if (EncounterEntityLifecycle.spawn(world, traitor)) {
                traitor.setTarget(helper);
                runtime.attackerIds.add(traitor.getUUID());
                ATTACKER_ROUTES.put(traitor.getUUID(), key);
            }
        }
        if (runtime.attackerIds.isEmpty()) {
            helper.sendSystemMessage(TradeRouteEventType.FALSE_DISTRESS.help().copy()
                    .withStyle(ChatFormatting.YELLOW), false);
            return false;
        }
        setRouteInt(data, key.routeIndex(), "event_progress", 1);
        QuestState.get(world.getServer()).setDirty();
        helper.sendSystemMessage(Component.translatable("message.village-quest.trade_route.event.false_distress.ambush")
                .withStyle(ChatFormatting.RED), false);
        return false;
    }

    private static void materializeNearPlayers(ServerLevel world, RouteKey key, PlayerQuestData data) {
        if (desiredRoles(world, key, data).isEmpty()) { removeRuntime(world, key); return; }
        int progress = clampProgress(routeInt(data, key.routeIndex(), "progress"));
        int direction = routeInt(data, key.routeIndex(), "direction") < 0 ? -1 : 1;
        if (ferryState(data, key.routeIndex(), progress, direction).active()) {
            if (ACTIVE_CARAVANS.containsKey(key)) {
                removeRuntime(world, key);
            }
            return;
        }
        BlockPos expected = routePosition(world, data, key.routeIndex());
        ServerPlayer observer = nearestPlayer(world, expected, MATERIALIZE_RADIUS);
        CaravanRuntime runtime = ACTIVE_CARAVANS.get(key);
        if (observer == null) {
            BlockPos actual = runtime == null || runtime.lastActual == null ? expected : runtime.lastActual;
            if (runtime != null
                    && nearestPlayer(world, expected, DESPAWN_RADIUS) == null
                    && nearestPlayer(world, actual, DESPAWN_RADIUS) == null) {
                removeRuntime(world, key);
            }
            return;
        }
        if (!world.hasChunkAt(expected)) {
            return;
        }
        long retryAt = MATERIALIZATION_RETRY_AT.getOrDefault(key, 0L);
        if (world.getGameTime() < retryAt) {
            return;
        }
        if (runtime == null || !runtimeHasLivingMerchant(world, runtime)) {
            if (isMaterializationCrowded(world, key, data, expected)) {
                MATERIALIZATION_RETRY_AT.put(key, world.getGameTime() + 20L * 5L);
                return;
            }
            runtime = spawnCaravan(world, key, data, expected, observer);
            if (runtime == null) {
                MATERIALIZATION_RETRY_AT.put(key, world.getGameTime() + MATERIALIZATION_RETRY_TICKS);
                return;
            }
            ACTIVE_CARAVANS.put(key, runtime);
            MATERIALIZATION_RETRY_AT.remove(key);
        }
        runtime.lastExpected = expected;
        if (!ensureCompleteCaravan(world, key, runtime, data)) {
            removeRuntime(world, key);
            MATERIALIZATION_RETRY_AT.put(key, world.getGameTime() + MATERIALIZATION_RETRY_TICKS);
            return;
        }
        updateMerchantRoles(world, key, runtime, event(data, key.routeIndex()));
        if (!navigateCaravan(world, key, runtime, data, observer)) {
            return;
        }
        sampleRoadQuality(world, data, key.routeIndex(), expected);
    }

    private static CaravanRuntime spawnCaravan(ServerLevel world,
                                                RouteKey key,
                                                PlayerQuestData data,
                                                BlockPos expected,
                                                ServerPlayer observer) {
        CaravanRuntime runtime = new CaravanRuntime();
        TradeRouteEventType event = event(data, key.routeIndex());
        boolean ferryDock = hasV2Geometry(data, key.routeIndex())
                && ferryBoardingAtProgress(data, key.routeIndex(),
                        clampProgress(routeInt(data, key.routeIndex(), "progress")),
                        routeInt(data, key.routeIndex(), "direction") < 0 ? -1 : 1) != null;
        BlockPos anchor = ferryDock
                ? findCaravanSurfaceNearY(world, expected, FERRY_DOCK_SEARCH_RADIUS, 3)
                : resolveRouteSurface(world, data, key.routeIndex(), expected, CARAVAN_SPAWN_SEARCH_RADIUS);
        if (anchor == null && event != null && observer != null
                && !hasV2Geometry(data, key.routeIndex())) {
            anchor = findCaravanSurface(world, observer.blockPosition(), 12);
        }
        if (anchor == null) {
            return null;
        }
        runtime.lastExpected = expected;
        runtime.lastActual = anchor;
        runtime.lastLeaderPosition = anchor;
        if (!spawnMissingMerchants(world, key, runtime, desiredRoles(world, key, data).size(), anchor)) {
            discardRuntimeEntities(world, runtime);
            return null;
        }
        updateMerchantRoles(world, key, runtime, event);
        return runtime;
    }

    private static boolean navigateCaravan(ServerLevel world,
                                           RouteKey key,
                                           CaravanRuntime runtime,
                                           PlayerQuestData data,
                                           ServerPlayer observer) {
        int routeIndex = key.routeIndex();
        TradeRouteEventType currentEvent = event(data, routeIndex);
        int progress = clampProgress(routeInt(data, routeIndex, "progress"));
        int direction = routeInt(data, routeIndex, "direction") < 0 ? -1 : 1;
        FerryBoarding boarding = currentEvent == null
                ? ferryBoardingAtProgress(data, routeIndex, progress, direction)
                : null;
        BlockPos target;
        if (currentEvent != null) {
            target = resolveRouteSurface(world, data, routeIndex, runtime.lastExpected, 10);
            if (target == null) {
                target = runtime.lastExpected;
            }
        } else if (boarding != null) {
            target = resolveFerryDock(world, runtime, data, routeIndex, direction, boarding);
            if (target == null) {
                suspendPhysicalCaravan(world, key);
                return false;
            }
        } else {
            clearFerryDock(runtime);
            List<RouteSurveyPoint> recordedPath = routePathWithModes(data, routeIndex);
            int lookAhead = hasV2Geometry(data, routeIndex)
                    ? TradeRouteNavigationPolicy.lookaheadProgressForTraversal(
                            recordedPath, progress, direction)
                    : TradeRouteNavigationPolicy.lookaheadProgress(
                            recordedPath.stream().map(RouteSurveyPoint::point).toList(),
                            progress, direction);
            int targetProgress = clampProgress(progress + direction * lookAhead);
            target = routePosition(world, data, routeIndex, targetProgress);
            BlockPos roadTarget = hasV2Geometry(data, routeIndex)
                    ? findNearbyRoadSurfaceNearY(world, target, 4, 2)
                    : findNearbyRoadSurface(world, target, 8);
            if (roadTarget != null) {
                target = roadTarget;
            } else {
                BlockPos terrainTarget = hasV2Geometry(data, routeIndex)
                        ? safeSurfaceNearY(world, target.getX(), target.getY(), target.getZ(), 1)
                        : null;
                if (terrainTarget == null) terrainTarget = resolveRouteSurface(world, data, routeIndex, target, 3);
                if (terrainTarget != null) {
                    target = terrainTarget;
                } else if (hasV2Geometry(data, routeIndex)) {
                    holdCaravanAtUnsafeTarget(world, runtime);
                    return true;
                }
            }
        }

        List<CaravanMerchantEntity> merchants = new ArrayList<>();
        for (UUID merchantId : List.copyOf(runtime.merchantIds)) {
            Entity entity = findEntity(world, merchantId);
            if (!(entity instanceof CaravanMerchantEntity merchant) || !merchant.isAlive() || merchant.isRemoved()) {
                runtime.merchantIds.remove(merchantId);
                runtime.lastMerchantPositions.remove(merchantId);
                ENTITY_ROUTES.remove(merchantId);
                continue;
            }
            merchant.setDespawnTicks(NPC_DESPAWN_TICKS);
            merchant.refreshEncounterControl(false);
            merchant.setRouteIndex(routeIndex);
            merchant.setLiveryIndex(storedLivery(data, routeIndex));
            merchants.add(merchant);
        }
        if (merchants.isEmpty()) {
            removeRuntime(world, key);
            MATERIALIZATION_RETRY_AT.put(key, world.getGameTime() + MATERIALIZATION_RETRY_TICKS);
            return false;
        }

        if (defendCaravan(world, key, data, runtime, merchants)) return true;

        // Older materialized groups may already be standing on a canopy when a
        // player updates. Recover the full formation together before asking for
        // another path so they do not remain visible above the road network.
        boolean unsafeLeafSupport = merchants.stream().anyMatch(merchant ->
                world.getBlockState(merchant.blockPosition().below()).is(BlockTags.LEAVES));
        if (unsafeLeafSupport) {
            if (!recoverCaravan(world, key, runtime, data, observer, currentEvent != null)) {
                suspendPhysicalCaravan(world, key);
                return false;
            }
            return true;
        }

        CaravanMerchantEntity leader = merchants.getFirst();
        BlockPos leaderPosition = leader.blockPosition();
        runtime.lastActual = leaderPosition;
        List<RouteSurveyPoint> surveyPath = hasV2Geometry(data, routeIndex)
                ? routePathWithModes(data, routeIndex) : List.of();
        if (!surveyPath.isEmpty() && !TradeRouteNavigationPolicy.withinSurveyCorridor(
                surveyPath, new RoutePoint(leaderPosition.getX(), leaderPosition.getY(),
                        leaderPosition.getZ()))) {
            holdCaravanAtUnsafeTarget(world, runtime);
            if (!isRecoveryVisible(observer, leader)
                    && !recoverCaravan(world, key, runtime, data, observer, false)) {
                suspendPhysicalCaravan(world, key);
                return false;
            }
            return true;
        }
        double targetDistance = leaderPosition.distSqr(target);
        boolean groupReadyToBoard = boarding != null && targetDistance <= FERRY_BOARDING_DISTANCE_SQR;
        if (groupReadyToBoard) {
            for (CaravanMerchantEntity merchant : merchants) {
                if (merchant.blockPosition().distSqr(target) > FERRY_GROUP_READY_DISTANCE_SQR) {
                    groupReadyToBoard = false;
                    break;
                }
            }
        }
        if (groupReadyToBoard) {
            // The persistent route remains on the dry land node for this tick. Removing
            // the observed formation here lets the following tick enter the virtual sea
            // leg from the actual dock instead of making a stuck group pop offshore.
            removeRuntime(world, key);
            return false;
        }
        boolean pathRequested = true;
        if (targetDistance > 3.0 * 3.0) {
            pathRequested = leader.getNavigation().moveTo(
                    target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 0.88);
            if (pathRequested && !surveyPath.isEmpty()
                    && !navigationPathFollowsSurvey(world, leader.getNavigation().getPath(), surveyPath)) {
                leader.getNavigation().stop();
                pathRequested = false;
            }
        } else {
            leader.getNavigation().stop();
        }

        double dx = target.getX() - leader.getX();
        double dz = target.getZ() - leader.getZ();
        double length = Math.sqrt(dx * dx + dz * dz);
        double forwardX;
        double forwardZ;
        if (length < 0.25) {
            double yawRadians = Math.toRadians(leader.getYRot());
            forwardX = -Math.sin(yawRadians);
            forwardZ = Math.cos(yawRadians);
        } else {
            forwardX = dx / length;
            forwardZ = dz / length;
        }
        List<BlockPos> formationOccupied = new ArrayList<>();
        formationOccupied.add(leaderPosition);
        for (int ordinal = 1; ordinal < merchants.size(); ordinal++) {
            CaravanMerchantEntity merchant = merchants.get(ordinal);
            double side = ordinal % 2 == 0 ? 1.35 : -1.35;
            double behind = 2.25 + (ordinal - 1) * 1.55;
            double followX = leader.getX() - forwardX * behind - forwardZ * side;
            double followZ = leader.getZ() - forwardZ * behind + forwardX * side;
            BlockPos followSurface = findNearbySafeSurfaceNearY(world,
                    (int) Math.floor(followX), leader.getBlockY(),
                    (int) Math.floor(followZ), 2, 2);
            if (followSurface != null) {
                merchant.getNavigation().moveTo(followSurface.getX() + 0.5,
                        followSurface.getY(), followSurface.getZ() + 0.5, 0.92);
            } else if (surveyPath.isEmpty() && merchant.distanceToSqr(leader) > 2.15 * 2.15) {
                merchant.getNavigation().moveTo(followX, leader.getY(), followZ, 0.82);
            } else {
                merchant.getNavigation().stop();
            }
            if (tooCloseToAny(merchant.blockPosition(), formationOccupied, 1.75)) {
                List<BlockPos> separationSlots = findFormationSlots(
                        world, leader.blockPosition(), 1, formationOccupied);
                if (!separationSlots.isEmpty()) {
                    BlockPos slot = separationSlots.getFirst();
                    merchant.getNavigation().moveTo(slot.getX() + 0.5,
                            slot.getY(), slot.getZ() + 0.5, 0.98);
                }
            }
            formationOccupied.add(merchant.blockPosition());
            if (merchant.distanceToSqr(leader)
                    > CARAVAN_SOFT_REGROUP_DISTANCE * (double) CARAVAN_SOFT_REGROUP_DISTANCE) {
                BlockPos regroup = findCaravanSurfaceNearY(world, leader.blockPosition(), 4, 2);
                if (regroup != null) {
                    merchant.getNavigation().moveTo(regroup.getX() + 0.5,
                            regroup.getY(), regroup.getZ() + 0.5, 1.08);
                    if (merchant.distanceToSqr(leader)
                            > CARAVAN_HARD_REGROUP_DISTANCE * (double) CARAVAN_HARD_REGROUP_DISTANCE
                            && !isRecoveryVisible(observer, merchant)) {
                        teleportMerchant(merchant, regroup);
                    }
                }
            }
            if (!surveyPath.isEmpty() && merchant.getNavigation().getPath() != null
                    && !navigationPathFollowsSurvey(world, merchant.getNavigation().getPath(), surveyPath)) {
                merchant.getNavigation().stop();
            }
        }

        if (leaderPosition.distSqr(runtime.lastExpected)
                > CARAVAN_MAX_ROUTE_DRIFT * (double) CARAVAN_MAX_ROUTE_DRIFT) {
            if (currentEvent != null || !isRecoveryVisible(observer, leader)) {
                if (!recoverCaravan(world, key, runtime, data, observer, currentEvent != null)) {
                    suspendPhysicalCaravan(world, key);
                    return false;
                }
                return true;
            }
        }

        if (runtime.recoveryGraceSeconds > 0) {
            runtime.recoveryGraceSeconds--;
            runtime.stuckSeconds = 0;
        } else if (runtime.lastLeaderPosition != null && targetDistance > CARAVAN_TARGET_DISTANCE_SQR) {
            double moved = leaderPosition.distSqr(runtime.lastLeaderPosition);
            if (!pathRequested || leader.getNavigation().isDone() || moved < CARAVAN_MIN_MOVEMENT_SQR) {
                runtime.stuckSeconds += pathRequested ? 1 : 2;
            } else {
                runtime.stuckSeconds = Math.max(0, runtime.stuckSeconds - 2);
            }
        } else {
            runtime.stuckSeconds = 0;
        }
        runtime.lastLeaderPosition = leaderPosition;
        for (CaravanMerchantEntity merchant : merchants) {
            runtime.lastMerchantPositions.put(merchant.getUUID(), merchant.blockPosition());
        }

        updatePackMule(world, key, runtime, data, merchants, surveyPath, forwardX, forwardZ);

        if (runtime.stuckSeconds >= CARAVAN_STUCK_SECONDS) {
            if (currentEvent == null && isRecoveryVisible(observer, leader)) {
                // Never snap a caravan while the correction would be visible. Keep the
                // physical group in place and continue ordinary path attempts until the
                // player has moved far enough away for an off-screen recovery.
                runtime.stuckSeconds = CARAVAN_STUCK_SECONDS - 2;
                return true;
            }
            boolean allowRecovery = currentEvent != null || runtime.recoveryCount < CARAVAN_MAX_RECOVERIES;
            if (!allowRecovery || !recoverCaravan(world, key, runtime, data, observer, currentEvent != null)) {
                suspendPhysicalCaravan(world, key);
                return false;
            }
        }
        return true;
    }

    private static boolean ensureCompleteCaravan(ServerLevel world,
                                                  RouteKey key,
                                                  CaravanRuntime runtime,
                                                  PlayerQuestData data) {
        int desired = desiredRoles(world, key, data).size();
        int living = livingMerchantCount(world, runtime);
        if (living >= desired) {
            return true;
        }
        BlockPos anchor = runtime.lastActual == null ? runtime.lastExpected : runtime.lastActual;
        if (anchor == null) {
            anchor = routePosition(world, data, key.routeIndex());
        }
        return spawnMissingMerchants(world, key, runtime, desired - living, anchor);
    }

    private static boolean spawnMissingMerchants(ServerLevel world,
                                                 RouteKey key,
                                                 CaravanRuntime runtime,
                                                 int amount,
                                                 BlockPos anchor) {
        if (amount <= 0) {
            return true;
        }
        List<BlockPos> occupied = new ArrayList<>();
        List<CaravanRole> missing = new ArrayList<>(desiredRoles(world, key, data(world, key.ownerId())));
        for (UUID merchantId : runtime.merchantIds) {
            Entity entity = findEntity(world, merchantId);
            if (entity instanceof CaravanMerchantEntity merchant && merchant.isAlive() && !merchant.isRemoved()) {
                occupied.add(merchant.blockPosition());
                missing.remove(merchant.getCrewRole());
            }
        }
        amount = Math.min(amount, missing.size());
        List<BlockPos> slots = findFormationSlots(world, anchor, amount, occupied);
        if (slots.size() < amount) {
            return false;
        }
        int spawned = 0;
        for (BlockPos spawn : slots) {
            CaravanMerchantEntity merchant = new CaravanMerchantEntity(ModEntities.CARAVAN_MERCHANT, world);
            CaravanRole role = missing.get(spawned); merchant.setCrewRole(role);
            merchant.setPermanentlyInvulnerable(CaravanCrewLifecycle.protectedFromDamage());
            var member = CaravanCrewLifecycle.resolve(data(world, key.ownerId()), key.routeIndex(), role);
            merchant.setFemale(member.female());
            QuestState.get(world.getServer()).setDirty();
            merchant.addTag(TAG_LOGICAL_MEMBER_PREFIX + member.id());
            merchant.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
            merchant.setHealth(merchant.getMaxHealth());
            merchant.setDespawnTicks(NPC_DESPAWN_TICKS);
            merchant.addTag(TAG_ROUTE_CARAVAN);
            merchant.addTag(ownerTag(key.ownerId()));
            merchant.addTag(routeTag(key.routeIndex()));
            merchant.setRouteIndex(key.routeIndex());
            merchant.setLiveryIndex(storedLivery(data(world, key.ownerId()), key.routeIndex()));
            merchant.refreshEncounterControl(false);
            if (world.noCollision(merchant) && world.addFreshEntity(merchant)) {
                runtime.merchantIds.add(merchant.getUUID());
                runtime.lastMerchantPositions.put(merchant.getUUID(), spawn);
                ENTITY_ROUTES.put(merchant.getUUID(), key);
                spawned++;
            }
        }
        return spawned == amount;
    }

    private static List<BlockPos> findFormationSlots(ServerLevel world,
                                                     BlockPos anchor,
                                                     int amount,
                                                     List<BlockPos> occupied) {
        if (world == null || anchor == null || amount <= 0) {
            return new ArrayList<>();
        }
        List<BlockPos> best = new ArrayList<>();
        for (double spacing : TradeRouteNavigationPolicy.formationSpacings()) {
            List<BlockPos> result = new ArrayList<>();
            List<BlockPos> unavailable = new ArrayList<>(occupied);
            for (int ring = 0; ring <= 4 && result.size() < amount; ring++) {
                for (int dx = -ring; dx <= ring && result.size() < amount; dx++) {
                    for (int dz = -ring; dz <= ring && result.size() < amount; dz++) {
                        if (ring > 0 && Math.abs(dx) != ring && Math.abs(dz) != ring) {
                            continue;
                        }
                        BlockPos candidate = safeSurfaceNearY(world,
                                anchor.getX() + dx, anchor.getY(), anchor.getZ() + dz, 2);
                        if (candidate == null || Math.abs(candidate.getY() - anchor.getY()) > 1
                                || tooCloseToAny(candidate, unavailable, spacing)) {
                            continue;
                        }
                        result.add(candidate);
                        unavailable.add(candidate);
                    }
                }
            }
            if (result.size() >= amount) {
                return result;
            }
            if (result.size() > best.size()) {
                best = result;
            }
        }
        return best;
    }

    private static void updatePackMule(ServerLevel world, RouteKey key, CaravanRuntime runtime,
                                       PlayerQuestData data, List<CaravanMerchantEntity> merchants,
                                       List<RouteSurveyPoint> surveyPath, double forwardX, double forwardZ) {
        if (VillageQuestServerConfig.get().caravanVisualMode()
                != VillageQuestServerConfig.CaravanVisualMode.FULL || merchants.isEmpty()) {
            removePackMule(world, runtime);
            return;
        }
        CaravanMerchantEntity leader = merchants.getFirst();
        var member = CaravanCrewLifecycle.resolveMule(data, key.routeIndex());
        if (member.dead()) { removePackMule(world, runtime); return; }
        CaravanPackMuleEntity mule = runtime.packMuleId == null ? null
                : findEntity(world, runtime.packMuleId) instanceof CaravanPackMuleEntity found
                        && found.isAlive() && !found.isRemoved() ? found : null;
        if (mule == null) {
            runtime.packMuleId = null;
            if (world.getGameTime() < runtime.packMuleRetryAt) {
                return;
            }
            mule = new CaravanPackMuleEntity(ModEntities.CARAVAN_PACK_MULE, world);
            BlockPos spawn = findPackMuleSurface(world, mule, leader, merchants,
                    surveyPath, forwardX, forwardZ);
            if (spawn == null) {
                runtime.packMuleRetryAt = world.getGameTime() + MATERIALIZATION_RETRY_TICKS;
                return;
            }
            mule.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
            mule.addTag(TAG_ROUTE_CARAVAN);
            mule.addTag(TAG_ROUTE_PACK_MULE);
            mule.addTag(TAG_LOGICAL_MEMBER_PREFIX + member.id());
            mule.addTag(ownerTag(key.ownerId()));
            mule.addTag(routeTag(key.routeIndex()));
            mule.setCustomName(Component.literal(member.name()));
            mule.setCustomNameVisible(true);
            if (!world.addFreshEntity(mule)) {
                runtime.packMuleRetryAt = world.getGameTime() + MATERIALIZATION_RETRY_TICKS;
                return;
            }
            runtime.packMuleId = mule.getUUID();
            ENTITY_ROUTES.put(mule.getUUID(), key);
            return;
        }

        RoutePoint leaderPoint = new RoutePoint(leader.getBlockX(), leader.getBlockY(), leader.getBlockZ());
        RoutePoint mulePoint = new RoutePoint(mule.getBlockX(), mule.getBlockY(), mule.getBlockZ());
        if (!CaravanPackAnimalPolicy.mayFollow(surveyPath, leaderPoint, mulePoint)
                || mule.distanceToSqr(leader) > 14.0 * 14.0) {
            removePackMule(world, runtime);
            runtime.packMuleRetryAt = world.getGameTime() + MATERIALIZATION_RETRY_TICKS;
            return;
        }
        BlockPos target = findPackMuleSurface(world, mule, leader, merchants,
                surveyPath, forwardX, forwardZ);
        if (target == null) {
            mule.getNavigation().stop();
            return;
        }
        if (mule.blockPosition().distSqr(target) > 2.0 * 2.0) {
            boolean requested = mule.getNavigation().moveTo(target.getX() + 0.5,
                    target.getY(), target.getZ() + 0.5, 1.0);
            if (!requested || !surveyPath.isEmpty()
                    && !navigationPathFollowsSurvey(world, mule.getNavigation().getPath(), surveyPath)) {
                mule.getNavigation().stop();
            }
        } else {
            mule.getNavigation().stop();
        }
    }

    private static BlockPos findPackMuleSurface(ServerLevel world, CaravanPackMuleEntity mule,
                                                 CaravanMerchantEntity leader,
                                                 List<CaravanMerchantEntity> merchants,
                                                 List<RouteSurveyPoint> surveyPath,
                                                 double forwardX, double forwardZ) {
        int behindX = (int) Math.floor(leader.getX() - forwardX * 4.0);
        int behindZ = (int) Math.floor(leader.getZ() - forwardZ * 4.0);
        RoutePoint leaderPoint = new RoutePoint(leader.getBlockX(), leader.getBlockY(), leader.getBlockZ());
        List<BlockPos> occupied = merchants.stream().map(Entity::blockPosition).toList();
        for (int ring = 0; ring <= 3; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (ring > 0 && Math.abs(dx) != ring && Math.abs(dz) != ring) {
                        continue;
                    }
                    BlockPos surface = safeSurfaceNearY(world,
                            behindX + dx, leader.getBlockY(), behindZ + dz, 2);
                    if (surface == null || tooCloseToAny(surface, occupied, 2.3)
                            || !CaravanPackAnimalPolicy.mayFollow(surveyPath, leaderPoint,
                                    new RoutePoint(surface.getX(), surface.getY(), surface.getZ()))) {
                        continue;
                    }
                    AABB box = mule.getBoundingBox().move(
                            surface.getX() + 0.5 - mule.getX(),
                            surface.getY() - mule.getY(),
                            surface.getZ() + 0.5 - mule.getZ());
                    if (world.noCollision(mule, box)) {
                        return surface;
                    }
                }
            }
        }
        return null;
    }

    private static void removePackMule(ServerLevel world, CaravanRuntime runtime) {
        if (runtime.packMuleId == null) {
            return;
        }
        ENTITY_ROUTES.remove(runtime.packMuleId);
        Entity entity = findEntity(world, runtime.packMuleId);
        if (entity != null) {
            entity.discard();
        }
        runtime.packMuleId = null;
    }

    private static boolean tooCloseToAny(BlockPos candidate, List<BlockPos> positions, double distance) {
        double maxDistance = distance * distance;
        for (BlockPos position : positions) {
            double dx = candidate.getX() - position.getX();
            double dz = candidate.getZ() - position.getZ();
            if (dx * dx + dz * dz < maxDistance) {
                return true;
            }
        }
        return false;
    }

    private static boolean recoverCaravan(ServerLevel world,
                                           RouteKey key,
                                           CaravanRuntime runtime,
                                           PlayerQuestData data,
                                           ServerPlayer observer,
                                           boolean eventActive) {
        int progress = clampProgress(routeInt(data, key.routeIndex(), "progress"));
        int direction = routeInt(data, key.routeIndex(), "direction") < 0 ? -1 : 1;
        int progressStep = Math.max(80, (int) Math.round(14.0 * PROGRESS_MAX
                / Math.max(96.0, routeTraversalDistance(data, key.routeIndex()))));
        int[] offsets = {0, direction * progressStep, -direction * progressStep,
                direction * progressStep * 2, -direction * progressStep * 2};
        BlockPos anchor = null;
        for (int offset : offsets) {
            BlockPos routePoint = routePosition(world, data, key.routeIndex(), clampProgress(progress + offset));
            anchor = resolveRouteSurface(
                    world, data, key.routeIndex(), routePoint, CARAVAN_SPAWN_SEARCH_RADIUS);
            if (anchor != null) {
                break;
            }
        }
        if (anchor == null && eventActive && observer != null
                && !hasV2Geometry(data, key.routeIndex())) {
            anchor = findCaravanSurface(world, observer.blockPosition(), 12);
        }
        if (anchor == null) {
            return false;
        }
        List<CaravanMerchantEntity> merchants = livingMerchants(world, runtime);
        List<BlockPos> slots = findFormationSlots(world, anchor, merchants.size(), List.of());
        if (slots.size() < merchants.size()) {
            return false;
        }
        removePackMule(world, runtime);
        for (int i = 0; i < merchants.size(); i++) {
            teleportMerchant(merchants.get(i), slots.get(i));
            runtime.lastMerchantPositions.put(merchants.get(i).getUUID(), slots.get(i));
        }
        runtime.lastActual = slots.isEmpty() ? anchor : slots.getFirst();
        runtime.lastLeaderPosition = runtime.lastActual;
        runtime.stuckSeconds = 0;
        runtime.recoveryGraceSeconds = CARAVAN_RECOVERY_GRACE_SECONDS;
        runtime.recoveryCount++;
        return true;
    }

    private static void teleportMerchant(CaravanMerchantEntity merchant, BlockPos target) {
        merchant.getNavigation().stop();
        merchant.teleportTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
    }

    private static void suspendPhysicalCaravan(ServerLevel world, RouteKey key) {
        removeRuntime(world, key);
        MATERIALIZATION_RETRY_AT.put(key, world.getGameTime() + MATERIALIZATION_RETRY_TICKS);
    }

    private static int desiredMerchantCount(ServerLevel world, UUID ownerId) {
        return switch (VillageQuestServerConfig.get().caravanVisualMode()) {
            case MAP_ONLY -> 0;
            case REDUCED -> 1;
            case FULL -> hasCaravanYard(world, ownerId) ? 3 : 2;
        };
    }

    private static int livingMerchantCount(ServerLevel world, CaravanRuntime runtime) {
        return livingMerchants(world, runtime).size();
    }

    private static List<CaravanMerchantEntity> livingMerchants(ServerLevel world, CaravanRuntime runtime) {
        List<CaravanMerchantEntity> living = new ArrayList<>();
        if (runtime == null) {
            return living;
        }
        for (UUID merchantId : runtime.merchantIds) {
            Entity entity = findEntity(world, merchantId);
            if (entity instanceof CaravanMerchantEntity merchant && merchant.isAlive() && !merchant.isRemoved()) {
                living.add(merchant);
            }
        }
        return living;
    }

    private static boolean isMaterializationCrowded(ServerLevel world,
                                                    RouteKey key,
                                                    PlayerQuestData data,
                                                    BlockPos expected) {
        boolean eventActive = event(data, key.routeIndex()) != null;
        for (Map.Entry<RouteKey, CaravanRuntime> entry : List.copyOf(ACTIVE_CARAVANS.entrySet())) {
            if (entry.getKey().equals(key) || !runtimeHasLivingMerchant(world, entry.getValue())) {
                continue;
            }
            BlockPos otherPosition = entry.getValue().lastActual == null
                    ? entry.getValue().lastExpected
                    : entry.getValue().lastActual;
            if (otherPosition == null || otherPosition.distSqr(expected)
                    > CARAVAN_CROWD_RADIUS * (double) CARAVAN_CROWD_RADIUS) {
                continue;
            }
            PlayerQuestData otherData = data(world, entry.getKey().ownerId());
            boolean otherEvent = event(otherData, entry.getKey().routeIndex()) != null;
            if (eventActive && !otherEvent) {
                removeRuntime(world, entry.getKey());
                continue;
            }
            return true;
        }
        return false;
    }

    private static BlockPos runtimeInteractionTarget(ServerLevel world, RouteKey key, PlayerQuestData data) {
        CaravanRuntime runtime = ACTIVE_CARAVANS.get(key);
        if (runtime != null && runtimeHasLivingMerchant(world, runtime) && runtime.lastActual != null) {
            return runtime.lastActual;
        }
        return routePosition(world, data, key.routeIndex());
    }

    private static void updateMerchantRoles(ServerLevel world, RouteKey key,
                                            CaravanRuntime runtime, TradeRouteEventType event) {
        PlayerQuestData ownerData = data(world, key.ownerId());
        if (!CaravanCrewData.isComplete(ownerData, key.routeIndex())) {
            QuestState.get(world.getServer()).setDirty();
        }
        CaravanCrewData.Crew crew = CaravanCrewData.ensure(ownerData, key.routeIndex());
        List<CaravanMerchantEntity> merchants = livingMerchants(world, runtime);
        List<CaravanRole> allowed = desiredRoles(world, key, ownerData);
        java.util.Set<CaravanRole> assigned = java.util.EnumSet.noneOf(CaravanRole.class);
        for (CaravanMerchantEntity merchant : merchants) {
            CaravanRole role = merchant.getCrewRole();
            if (!allowed.contains(role) || assigned.contains(role)) {
                ENTITY_ROUTES.remove(merchant.getUUID()); merchant.discard(); continue;
            }
            assigned.add(role);
        }
        for (int ordinal = 0; ordinal < merchants.size(); ordinal++) {
            CaravanMerchantEntity merchant = merchants.get(ordinal);
            if (merchant.isRemoved()) continue;
            boolean courier = merchant.getCrewRole() == CaravanRole.COURIER;
            merchant.setCourier(courier);
            merchant.setRouteIndex(key.routeIndex());
            CaravanRole identity = courier ? CaravanRole.COURIER : merchant.getCrewRole();
            boolean appearanceKnown=CaravanCrewLifecycle.appearanceKnown(ownerData,key.routeIndex(),identity);
            merchant.setFemale(CaravanCrewLifecycle.resolve(ownerData,key.routeIndex(),identity).female());
            if(!appearanceKnown) QuestState.get(world.getServer()).setDirty();
            Component baseName = NpcNames.component(crew.name(identity));
            merchant.refreshAutomaticName(event != null && identity == CaravanRole.MASTER
                    ? Component.translatable("entity.village-quest.route_merchant.event", baseName, event.label())
                    : baseName);
            merchant.setCustomNameVisible(true);
        }
    }

    private static void sampleRoadQuality(ServerLevel world, PlayerQuestData data, int routeIndex, BlockPos center) {
        int road = 0;
        int lit = 0;
        int samples = 0;
        for (int dx = -4; dx <= 4; dx += 2) {
            for (int dz = -4; dz <= 4; dz += 2) {
                BlockPos surface = hasV2Geometry(data, routeIndex)
                        ? safeSurfaceNearY(world, center.getX() + dx, center.getY(),
                                center.getZ() + dz, 2)
                        : safeSurface(world, center.getX() + dx, center.getZ() + dz);
                if (surface == null) {
                    continue;
                }
                samples++;
                if (isRoadBlock(world.getBlockState(surface.below()))) {
                    road++;
                }
                if (world.getBrightness(LightLayer.BLOCK, surface) >= 8) {
                    lit++;
                }
            }
        }
        if (samples == 0) {
            return;
        }
        int measured = Math.min(100, (road * 80 + lit * 20) / samples);
        int current = quality(data, routeIndex);
        int smoothed = Math.max(5, Math.min(100, (current * 7 + measured) / 8));
        if (smoothed != current) {
            setRouteInt(data, routeIndex, "quality", smoothed);
            QuestState.get(world.getServer()).setDirty();
        }
    }

    private static void payArrival(ServerLevel world, UUID ownerId, PlayerQuestData data, int routeIndex) {
        if (!settlementAvailable(world, data, routeIndex)) {
            return;
        }
        TradeRouteStatus status = status(data, routeIndex);
        ServerPlayer owner = world.getServer().getPlayerList().getPlayer(ownerId);
        double distance = economyRouteDistance(data, routeIndex);
        double statusFactor = switch (status) {
            case FLOURISHING -> 1.25;
            case SECURED -> 1.0;
            case DANGEROUS, UNKNOWN -> 0.8;
        };
        double qualityFactor = 0.8 + quality(data, routeIndex) / 250.0;
        int distanceReward = 1 + Math.min(9, (int) Math.floor(distance / 300.0));
        int reward = Math.min(15, Math.max(1, (int) Math.round(distanceReward * statusFactor * qualityFactor)));
        reward = de.quest.economy.CaravanIncomeLedger.withdraw(data, reward, owner != null);
        // Freight still completes when the passive budget is empty or the owner is offline.
        if (reward <= 0) { TradeGuildService.onRouteArrival(world, ownerId, routeIndex); return; }
        CurrencyService.addBalance(world, ownerId, reward);
        setRouteInt(data, routeIndex, "earnings", routeInt(data, routeIndex, "earnings") + reward);
        TradeGuildService.onRouteArrival(world, ownerId, routeIndex);
        if (owner != null && ClientPreferenceService.caravanEventNotifications(owner)) {
            de.quest.quest.WorldNewsService.offer(owner,"route:"+routeIndex,Component.translatable("message.village-quest.trade_route.arrived",
                    routeName(routeIndex), CurrencyService.formatDelta(reward)).withStyle(ChatFormatting.GRAY),false);
        }
    }

    public static int collectEscrow(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return 0;
        }
        PlayerQuestData data = data(world, player.getUUID());
        int amount = Math.max(0, data.getTradeRouteInt(ESCROW));
        if (amount <= 0) {
            return 0;
        }
        data.setTradeRouteInt(ESCROW, 0);
        CurrencyService.addBalance(world, player.getUUID(), amount);
        QuestState.get(world.getServer()).setDirty();
        player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.escrow_collected",
                CurrencyService.formatDelta(amount)).withStyle(ChatFormatting.GREEN), false);
        return amount;
    }

    public static int escrow(ServerLevel world, UUID playerId) {
        return world == null || playerId == null ? 0 : Math.max(0, data(world, playerId).getTradeRouteInt(ESCROW));
    }

    public static int incomeToday(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return 0;
        }
        PlayerQuestData data = data(world, playerId);
        return de.quest.economy.CaravanIncomeLedger.paidThisOnlineHour(data);
    }

    public static boolean useRoadwardenHorn(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) return false;
        if (!hasRouteAccess(world, player.getUUID())) {
            player.sendSystemMessage(Component.translatable("message.village-quest.roadwarden_horn.no_network")
                    .withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        PlayerQuestData data = data(world, player.getUUID());
        int today = (int) de.quest.util.TimeUtil.currentDay();
        if (data.getTradeRouteInt(WARDEN_USE_DAY) != today) {
            data.setTradeRouteInt(WARDEN_USE_DAY, today);
            data.setTradeRouteInt(WARDEN_CHARGES, 1);
            de.quest.kingdom.ArtifactJourneyService.confirmed(world,player,de.quest.kingdom.ArtifactJourneyProgress.Deed.HORN,player.blockPosition());
            QuestState.get(world.getServer()).setDirty();
            world.playSound(null, player.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 0.55f, 1.65f);
            player.sendSystemMessage(Component.translatable("message.village-quest.roadwarden_horn.armed")
                    .withStyle(ChatFormatting.GOLD), true);
        } else {
            Component target = activeRouteTargetLabel(world, player.getUUID());
            if(target!=null) de.quest.kingdom.ArtifactJourneyService.confirmed(world,player,de.quest.kingdom.ArtifactJourneyProgress.Deed.HORN,player.blockPosition());
            player.sendSystemMessage(target == null
                    ? Component.translatable("message.village-quest.roadwarden_horn.ready")
                    : Component.translatable("message.village-quest.roadwarden_horn.target", target), true);
        }
        SurveyorCompassQuestService.selectRouteEventMode(world, player.getUUID());
        return true;
    }

    public static int routeCount(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) return 0;
        return Math.min(routeCapacity(world, playerId), data(world, playerId).getTradeRouteInt(ROUTE_COUNT));
    }

    public static boolean isRegisteredDestination(ServerLevel world, UUID playerId, int x, int z) {
        if (world == null || playerId == null) return false;
        return isRegisteredDestination(de.quest.kingdom.LivingKingdomsState.get(world.getServer()),
                data(world, playerId), world.dimension().identifier().toString(), x, z);
    }

    public static boolean isRegisteredDestination(de.quest.kingdom.LivingKingdomsState state,
                                                   PlayerQuestData data, String dimension, int x, int z) {
        if (data == null || !"minecraft:overworld".equals(dimension)) return false;
        int count = Math.min(MAX_ROUTES, Math.max(0, data.getTradeRouteInt(ROUTE_COUNT)));
        for (int route = 0; route < count; route++) {
            int rx = routeInt(data, route, "x"), rz = routeInt(data, route, "z");
            if (de.quest.kingdom.KingdomVillageService.sameVillage(state, dimension, rx, rz, x, z)) return true;
            if (!canonicalRoute(data, route) && (state == null
                    || state.byLegacy(new VillageLifeState.VillageKey(dimension, x, z)).isEmpty())
                    && Math.abs((long) rx - x) <= 8L && Math.abs((long) rz - z) <= 8L) return true;
        }
        return false;
    }

    private static void onDispatchArrival(ServerLevel world, UUID ownerId, PlayerQuestData data,
                                          int routeIndex, int endpointProgress) {
        String raw = data.getTradeRouteString(routeKey(routeIndex, "connection_id"));
        if (raw.isBlank()) return;
        try {
            UUID connection = UUID.fromString(raw);
            RegionalDispatchService.onArrival(world, ownerId, data, connection,
                    endpointProgress == PROGRESS_MAX);
            GuildConvoyService.onArrival(world, ownerId, data, connection,
                    endpointProgress == PROGRESS_MAX);
        } catch (IllegalArgumentException ignored) {
            // Bad optional connection metadata must not interrupt the older route economy.
        }
    }

    /** Read-only route identity check used by live revalidation and deterministic state tests. */
    public static boolean isRegisteredDestination(PlayerQuestData data, int x, int z) {
        if (data == null) return false;
        int count = Math.min(MAX_ROUTES, Math.max(0, data.getTradeRouteInt(ROUTE_COUNT)));
        for (int route = 0; route < count; route++) {
            int rx = routeInt(data, route, "x"), rz = routeInt(data, route, "z");
            if (rx == x && rz == z) return true;
            if (!canonicalRoute(data, route) && Math.abs((long) rx - x) <= 8L
                    && Math.abs((long) rz - z) <= 8L) return true;
        }
        return false;
    }

    private static boolean canonicalRoute(PlayerQuestData data, int route) {
        int village = routeInt(data, route, "village_index") - 1;
        return village >= 0 && village < VillageBondService.historicalVillageCount(data)
                && !data.getTradeRouteString(VillageBondService.villageKey(village, "canonical_id")).isEmpty();
    }

    public static boolean hasActiveSurvey(ServerLevel world, UUID playerId) {
        return world != null && playerId != null && activeSurveyIndex(data(world, playerId)) >= 0;
    }

    public static boolean isNearHome(ServerLevel world, UUID playerId, BlockPos pos, int radius) {
        if (world == null || playerId == null || pos == null) return false;
        PlayerQuestData data = data(world, playerId);
        if (!hasHome(data)) return false;
        long dx = (long) pos.getX() - data.getTradeRouteInt(HOME_X);
        long dz = (long) pos.getZ() - data.getTradeRouteInt(HOME_Z);
        return dx * dx + dz * dz <= radius * (long) radius;
    }

    static boolean isNearRouteMaster(ServerLevel world, ServerPlayer player,
                                     UUID ownerId, UUID connection) {
        if (world == null || player == null || ownerId == null || connection == null
                || player.level() != world) return false;
        PlayerQuestData ownerData = data(world, ownerId);
        for (Map.Entry<UUID, RouteKey> linked : ENTITY_ROUTES.entrySet()) {
            RouteKey key = linked.getValue();
            if (!ownerId.equals(key.ownerId()) || !connection.equals(
                    TradeRouteData.connectionId(ownerData, key.routeIndex()))) continue;
            Entity entity = world.getEntity(linked.getKey());
            if (entity instanceof CaravanMerchantEntity merchant && merchant.isAlive()
                    && !merchant.isRemoved() && !merchant.isCourier()
                    && merchant.getCrewRole() == CaravanRole.MASTER
                    && player.distanceToSqr(merchant) <= 64.0) return true;
        }
        return false;
    }

    /** True only for the explicitly registered player-built Homestead Trade Post. */
    public static boolean isNearPlayerYard(ServerLevel world, UUID playerId, BlockPos pos, int radius) {
        return world != null && playerId != null
                && isNearPlayerYard(data(world, playerId), world.dimension(), pos, radius);
    }

    static boolean isNearPlayerYard(PlayerQuestData data, ResourceKey<Level> dimension,
                                    BlockPos pos, int radius) {
        return dimension == Level.OVERWORLD && isPlayerYardNear(data, pos, radius);
    }

    public static boolean isNearAnyNetworkAnchor(ServerLevel world, BlockPos pos, int radius) {
        if (world == null || pos == null) return false;
        int safeRadius = Math.max(0, radius);
        for (var entry : QuestState.get(world.getServer()).getPlayersView().entrySet()) {
            UUID playerId = entry.getKey();
            PlayerQuestData playerData = entry.getValue();
            if (isNearHome(world, playerId, pos, safeRadius)
                    || distanceToNearestRoute(world, playerId, pos) >= 0
                    && distanceToNearestRoute(world, playerId, pos) <= safeRadius) {
                return true;
            }
            int count = Math.min(MAX_ROUTES, Math.max(0, playerData.getTradeRouteInt(ROUTE_COUNT)));
            for (int route = 0; route < count; route++) {
                long dx = (long) routeInt(playerData, route, "x") - pos.getX();
                long dz = (long) routeInt(playerData, route, "z") - pos.getZ();
                if (dx * dx + dz * dz <= safeRadius * (long) safeRadius) return true;
            }
        }
        return false;
    }

    public static int completedGuildContracts(ServerLevel world, UUID playerId) {
        return world == null || playerId == null ? 0
                : Math.max(0, data(world, playerId).getTradeRouteInt("guild_contracts_completed"));
    }

    public static int totalRouteSuccesses(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) return 0;
        PlayerQuestData data = data(world, playerId);
        int total = 0;
        for (int route = 0; route < Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT)); route++) {
            total += Math.max(0, routeInt(data, route, "successes"));
        }
        return total;
    }

    public static boolean hasActiveRouteEvent(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) return false;
        PlayerQuestData data = data(world, playerId);
        for (int route = 0; route < routeCount(world, playerId); route++) {
            if (event(data, route) != null) return true;
        }
        return false;
    }

    /** Existing loaded ambushes only; no quest-state reads, scans or route mutation. */
    public static boolean ambientConflict(ServerLevel world,BlockPos position) {
        return ACTIVE_CARAVANS.values().stream().filter(r -> !r.attackerIds.isEmpty())
                .anyMatch(r -> (r.lastActual==null?r.lastExpected:r.lastActual).distSqr(position)<=64*64
                        || r.attackerIds.stream().map(world::getEntity).anyMatch(e -> e!=null && e.blockPosition().distSqr(position)<=64*64));
    }

    public static int distanceToNearestRoute(ServerLevel world, UUID playerId, BlockPos pos) {
        if (world == null || playerId == null || pos == null) return -1;
        PlayerQuestData data = data(world, playerId);
        int count = Math.min(MAX_ROUTES, Math.max(0, data.getTradeRouteInt(ROUTE_COUNT)));
        if (count == 0) return -1;
        double best = Double.MAX_VALUE;
        for (int route = 0; route < count; route++) {
            List<RoutePoint> path = routePath(data, route);
            for (int point = 1; point < path.size(); point++) {
                best = Math.min(best, distanceToSegment(pos.getX(), pos.getZ(), path.get(point - 1), path.get(point)));
            }
        }
        return best == Double.MAX_VALUE ? -1 : (int) Math.round(best);
    }

    private static double distanceToSegment(double x, double z, RoutePoint from, RoutePoint to) {
        double dx = to.x() - from.x();
        double dz = to.z() - from.z();
        double lengthSquared = dx * dx + dz * dz;
        if (lengthSquared <= 0.0001) return Math.hypot(x - from.x(), z - from.z());
        double t = Math.max(0.0, Math.min(1.0, ((x - from.x()) * dx + (z - from.z()) * dz) / lengthSquared));
        return Math.hypot(x - (from.x() + dx * t), z - (from.z() + dz * t));
    }

    public static int routeQuality(ServerLevel world, UUID playerId, int routeIndex) {
        return validRoute(world, playerId, routeIndex) ? quality(data(world, playerId), routeIndex) : 0;
    }

    public static int routeSuccesses(ServerLevel world, UUID playerId, int routeIndex) {
        return validRoute(world, playerId, routeIndex)
                ? Math.max(0, routeInt(data(world, playerId), routeIndex, "successes")) : 0;
    }

    public static int routeTraversalDistanceBlocks(ServerLevel world, UUID playerId, int routeIndex) {
        return validRoute(world, playerId, routeIndex)
                ? routeTraversalDistanceBlocks(data(world, playerId), routeIndex) : 0;
    }

    public static int routeEconomyDistanceBlocks(ServerLevel world, UUID playerId, int routeIndex) {
        return validRoute(world, playerId, routeIndex)
                ? routeEconomyDistanceBlocks(data(world, playerId), routeIndex) : 0;
    }

    static int routeTraversalDistanceBlocks(PlayerQuestData data, int routeIndex) {
        return Math.max(0, (int) Math.round(routeTraversalDistance(data, routeIndex)));
    }

    static int routeEconomyDistanceBlocks(PlayerQuestData data, int routeIndex) {
        return Math.max(0, (int) Math.round(economyRouteDistance(data, routeIndex)));
    }

    public static int routeDestinationX(ServerLevel world, UUID playerId, int routeIndex) {
        return validRoute(world, playerId, routeIndex)
                ? routeInt(data(world, playerId), routeIndex, "x") : 0;
    }

    public static int routeDestinationZ(ServerLevel world, UUID playerId, int routeIndex) {
        return validRoute(world, playerId, routeIndex)
                ? routeInt(data(world, playerId), routeIndex, "z") : 0;
    }

    public static Component routeDisplayName(ServerLevel world, UUID playerId, int routeIndex) {
        return validRoute(world, playerId, routeIndex)
                ? routeName(data(world, playerId), routeIndex)
                : routeName(routeIndex);
    }

    static Component freightDestination(ServerLevel world, UUID owner, int route) {
        return villageName(data(world,owner),route);
    }

    public static TradeRouteIncidentApproach incidentApproach(ServerLevel world, UUID playerId, int routeIndex) {
        return validRoute(world, playerId, routeIndex)
                ? incidentApproach(data(world, playerId), routeIndex) : TradeRouteIncidentApproach.CAREFUL;
    }

    public static boolean setIncidentApproach(ServerLevel world, ServerPlayer player, int routeIndex,
                                              TradeRouteIncidentApproach approach) {
        if (!canMutateRoute(world, player) || approach == null
                || !validRoute(world, player.getUUID(), routeIndex)) return false;
        setRouteInt(data(world, player.getUUID()), routeIndex, "incident_approach", approach.id());
        QuestState.get(world.getServer()).setDirty();
        refreshUi(world, player);
        return true;
    }

    private static TradeRouteIncidentApproach incidentApproach(PlayerQuestData data, int routeIndex) {
        return TradeRouteIncidentApproach.byId(routeInt(data, routeIndex, "incident_approach"));
    }

    public static boolean hireRoadPatrol(ServerLevel world, ServerPlayer player, int routeIndex, int cycles) {
        if (!canMutateRoute(world, player) || !validRoute(world, player.getUUID(), routeIndex)) return false;
        PlayerQuestData data = data(world, player.getUUID());
        setRouteInt(data, routeIndex, "patrol_cycles",
                Math.max(routeInt(data, routeIndex, "patrol_cycles"), Math.max(1, cycles)));
        QuestState.get(world.getServer()).setDirty();
        refreshUi(world, player);
        return true;
    }

    public static boolean buySurveyReport(ServerLevel world, ServerPlayer player, int routeIndex, int improvement) {
        if (!canMutateRoute(world, player) || !validRoute(world, player.getUUID(), routeIndex)) return false;
        PlayerQuestData data = data(world, player.getUUID());
        setRouteInt(data, routeIndex, "quality", Math.min(100,
                quality(data, routeIndex) + Math.max(1, improvement)));
        QuestState.get(world.getServer()).setDirty();
        refreshUi(world, player);
        return true;
    }

    public static boolean emergencyRecall(ServerLevel world, ServerPlayer player, int routeIndex) {
        if (!canMutateRoute(world, player) || !validRoute(world, player.getUUID(), routeIndex)) return false;
        PlayerQuestData data = data(world, player.getUUID());
        int progress = clampProgress(routeInt(data, routeIndex, "progress"));
        int endpoint = progress < PROGRESS_MAX / 2 ? 0 : PROGRESS_MAX;
        setRouteInt(data, routeIndex, "progress", endpoint);
        setRouteInt(data, routeIndex, "direction", endpoint == 0 ? 1 : -1);
        setRouteInt(data, routeIndex, "event", 0);
        setRouteInt(data, routeIndex, "event_day", 0);
        setRouteInt(data, routeIndex, "event_online_seconds", 0);
        setRouteInt(data, routeIndex, "event_progress", 0);
        setRouteInt(data, routeIndex, "event_mode", 0);
        removeRuntime(world, new RouteKey(player.getUUID(), routeIndex));
        QuestState.get(world.getServer()).setDirty();
        refreshUi(world, player);
        return true;
    }

    public static int routeLivery(ServerLevel world, UUID playerId, int routeIndex) {
        return validRoute(world, playerId, routeIndex)
                ? storedLivery(data(world, playerId), routeIndex)
                : Math.floorMod(routeIndex, MAX_ROUTES);
    }

    public static boolean setRouteLivery(ServerLevel world, ServerPlayer player, int routeIndex, int liveryIndex) {
        if (!canMutateRoute(world, player) || !validRoute(world, player.getUUID(), routeIndex)) return false;
        PlayerQuestData data = data(world, player.getUUID());
        int clamped = Math.max(0, Math.min(MAX_ROUTES - 1, liveryIndex));
        setRouteInt(data, routeIndex, "livery", clamped + 1);
        CaravanRuntime runtime = ACTIVE_CARAVANS.get(new RouteKey(player.getUUID(), routeIndex));
        if (runtime != null) {
            for (CaravanMerchantEntity merchant : livingMerchants(world, runtime)) {
                merchant.setLiveryIndex(clamped);
            }
        }
        QuestState.get(world.getServer()).setDirty();
        refreshUi(world, player);
        player.sendSystemMessage(Component.translatable("message.village-quest.prosperity.livery_applied",
                routeName(data, routeIndex)).withStyle(ChatFormatting.GREEN), false);
        return true;
    }

    public static TradeRouteSpecialization specialization(ServerLevel world, UUID playerId, int routeIndex) {
        return validRoute(world, playerId, routeIndex)
                ? TradeRouteSpecialization.fromId(routeInt(data(world, playerId), routeIndex, "specialization"))
                : TradeRouteSpecialization.GENERAL;
    }

    public static boolean specialize(ServerLevel world, ServerPlayer player, int routeIndex,
                                     TradeRouteSpecialization specialization) {
        if (world == null || player == null || specialization == null
                || !validRoute(world, player.getUUID(), routeIndex)) return false;
        PlayerQuestData data = data(world, player.getUUID());
        if (specialization(world, player.getUUID(), routeIndex) == specialization) return false;
        String chosenFlag = routeKey(routeIndex, "specialization_chosen");
        int cost = data.hasTradeRouteFlag(chosenFlag) ? 15 : 0;
        if (cost > 0 && !CurrencyService.removeBalance(world, player.getUUID(), cost)) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_guild.not_enough",
                    CurrencyService.formatBalance(cost)).withStyle(ChatFormatting.RED), false);
            return false;
        }
        setRouteInt(data, routeIndex, "specialization", specialization.id());
        data.setTradeRouteFlag(chosenFlag, true);
        QuestState.get(world.getServer()).setDirty();
        player.sendSystemMessage(Component.translatable("message.village-quest.trade_guild.specialized",
                routeName(routeIndex), specialization.label(), CurrencyService.formatBalance(cost))
                .withStyle(ChatFormatting.GREEN), false);
        refreshUi(world, player);
        return true;
    }

    public static boolean hasUpgrade(ServerLevel world, UUID playerId, int routeIndex, TradeRouteUpgrade upgrade) {
        return validRoute(world, playerId, routeIndex) && hasUpgrade(data(world, playerId), routeIndex, upgrade);
    }

    public static boolean buyUpgrade(ServerLevel world, ServerPlayer player, int routeIndex, TradeRouteUpgrade upgrade) {
        if (!canMutateRoute(world, player) || upgrade == null || !validRoute(world, player.getUUID(), routeIndex)) return false;
        if (TradeGuildService.guildRank(world, player.getUUID()) < upgrade.requiredGuildRank()) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_guild.rank_locked",
                    upgrade.requiredGuildRank()).withStyle(ChatFormatting.GRAY), false);
            return false;
        }
        PlayerQuestData data = data(world, player.getUUID());
        if (hasUpgrade(data, routeIndex, upgrade)) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_guild.upgrade_owned")
                    .withStyle(ChatFormatting.GRAY), false);
            return false;
        }
        long actualCost = ProsperityService.routeUpgradePrice(world, player.getUUID(), upgrade.cost());
        if (!CurrencyService.removeBalance(world, player.getUUID(), actualCost)) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_guild.not_enough",
                    CurrencyService.formatBalance(actualCost)).withStyle(ChatFormatting.RED), false);
            return false;
        }
        int mask = routeInt(data, routeIndex, "upgrades") | upgrade.bit();
        setRouteInt(data, routeIndex, "upgrades", mask);
        QuestState.get(world.getServer()).setDirty();
        player.sendSystemMessage(Component.translatable("message.village-quest.trade_guild.upgrade_bought",
                upgrade.label(), routeName(routeIndex), CurrencyService.formatBalance(actualCost))
                .withStyle(ChatFormatting.GREEN), false);
        refreshUi(world, player);
        return true;
    }

    private static boolean validRoute(ServerLevel world, UUID playerId, int routeIndex) {
        return routeIndex >= 0 && routeIndex < routeCount(world, playerId);
    }

    private static boolean hasUpgrade(PlayerQuestData data, int routeIndex, TradeRouteUpgrade upgrade) {
        return upgrade != null && (routeInt(data, routeIndex, "upgrades") & upgrade.bit()) != 0;
    }

    private static Component upgradeSummary(PlayerQuestData data, int routeIndex) {
        List<String> names = new ArrayList<>();
        for (TradeRouteUpgrade upgrade : TradeRouteUpgrade.values()) {
            if (hasUpgrade(data, routeIndex, upgrade)) names.add(upgrade.label().getString());
        }
        return names.isEmpty()
                ? Component.translatable("text.village-quest.trade_guild.upgrades_none")
                : Component.literal(String.join(", ", names));
    }

    private static boolean hasActiveEvent(PlayerQuestData data) {
        int count = Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT));
        for (int i = 0; i < count; i++) {
            if (event(data, i) != null) {
                return true;
            }
        }
        return false;
    }

    private static int eventReward(PlayerQuestData data, int routeIndex, TradeRouteEventType event) {
        int difficulty = switch (event) {
            case HUNGRY_TRAVELERS, MISSING_COURIER -> 0;
            case BROKEN_WHEEL, INJURED_PACK_ANIMAL, ROAD_TOLL -> 1;
            case WASHED_OUT_BRIDGE, STORM_CAMP -> 2;
            case FALSE_DISTRESS -> 3;
            case SHATTERED_WAYSTONE, SHRINE_PILGRIMS -> 2;
            case RUNES_GONE_DARK -> 3;
        };
        int base = Math.max(6, Math.min(14, 5 + difficulty * 2
                + (int) Math.floor(economyRouteDistance(data, routeIndex) / 650.0)));
        return Math.max(4, (int) Math.round(base * incidentApproach(data, routeIndex).rewardMultiplier()));
    }

    private static Payloads.TradeRouteMapPayload buildMapPayload(ServerLevel world, UUID ownerId, int action) {
        return buildMapPayload(world, ownerId, action, false);
    }

    private static Payloads.TradeRouteMapPayload buildMapPayload(ServerLevel world, UUID ownerId, int action, boolean planning) {
        return buildMapPayload(world, ownerId, action, planning, -1);
    }

    private static Payloads.TradeRouteMapPayload buildMapPayload(ServerLevel world, UUID ownerId, int action,
                                                                boolean planning, int focusRoute) {
        PlayerQuestData data = data(world, ownerId);
        List<Payloads.TradeRouteNodeData> nodes = new ArrayList<>();
        List<Payloads.TradeRouteLineData> routes = new ArrayList<>();
        List<Payloads.TradeRouteCaravanData> caravans = new ArrayList<>();
        var server = world.getServer();
        VillageLifeState life = VillageLifeState.get(server);
        String dimension = world.dimension().identifier().toString();
        var kingdom = de.quest.kingdom.LivingKingdomsState.get(server);
        var projects = QuestState.get(server).kingdomProjects();
        var recognised = new java.util.HashSet<UUID>();
        if (dimension.equals("minecraft:overworld")) {
            KingdomRouteConnections.read(kingdom, life, ownerId, data).stream()
                    .filter(route -> projects.recognisesRoad(kingdom, route))
                    .map(KingdomRouteConnections.Connection::id).forEach(recognised::add);
        }
        if (hasHome(data)) {
            boolean playerYard = isPlayerYard(data);
            nodes.add(new Payloads.TradeRouteNodeData(0,
                    Component.translatable(playerYard
                            ? "text.village-quest.trade_route.node.homestead"
                            : "text.village-quest.trade_route.node.caravan_yard"),
                    data.getTradeRouteInt(HOME_X), data.getTradeRouteInt(HOME_Z), true, playerYard,
                    playerYard ? VillageLifeState.Status.ACTIVE.ordinal()
                            : life.status(new VillageLifeState.VillageKey(dimension,
                            data.getTradeRouteInt(HOME_X), data.getTradeRouteInt(HOME_Z))).ordinal()));
        }
        int count = Math.min(MAX_ROUTES, data.getTradeRouteInt(ROUTE_COUNT));
        for (int i = 0; i < count; i++) {
            nodes.add(new Payloads.TradeRouteNodeData(i + 1,
                    de.quest.kingdom.KingdomVillageService.name(world,
                            routeInt(data, i, "x"), routeInt(data, i, "z"), villageName(data, i)),
                    routeInt(data, i, "x"), routeInt(data, i, "z"), false, false,
                    life.status(new VillageLifeState.VillageKey(dimension,
                            routeInt(data, i, "x"), routeInt(data, i, "z"))).ordinal()));
            TradeRouteEventType event = event(data, i);
            TradeRouteAvailability.Reason availability = routeAvailability(world, data, i);
            if (!planning && !CaravanCrewData.isComplete(data, i)) {
                QuestState.get(world.getServer()).setDirty();
            }
            CaravanCrewData.Crew crew = planning ? CaravanCrewData.readOnly(data, i) : CaravanCrewData.ensure(data, i);
            boolean surveying = activeSurveyIndex(data) == i;
            List<Payloads.TradeRoutePointData> mapWaypoints = (surveying
                    ? surveyPointsWithModes(data)
                    : routeWaypointsWithModes(data, i)).stream()
                    .map(point -> new Payloads.TradeRoutePointData(
                            point.point().x(), point.point().z(), point.ocean()))
                    .toList();
            TradeRouteSurveyMetrics.Estimate estimate = surveyEstimate(world, data, i, surveying);
            UUID connection = TradeRouteData.connectionId(data, i);
            Component mapName = routeName(data, i);
            if (recognised.contains(connection))
                mapName = Component.translatable("screen.village-quest.trade_route.concord_name", mapName);
            if (GuildConvoyService.currentLeg(world, ownerId, connection))
                mapName = Component.translatable("screen.village-quest.convoy.route_name", mapName);
            routes.add(new Payloads.TradeRouteLineData(
                    i,
                    storedLivery(data, i),
                    mapName,
                    status(data, i).id(),
                    status(data, i).label(),
                    surveyFeedback(world, ownerId, i, availability),
                    quality(data, i),
                    clampProgress(routeInt(data, i, "progress")),
                    routeInt(data, i, "direction") < 0,
                    isStopped(data, i),
                    availability.suspendsForSettlement(),
                    surveying,
                    event == null ? Component.empty() : event.label(),
                    event == null ? Component.empty() : event.help(),
                    Math.max(0, routeInt(data, i, "earnings")),
                    specialization(world, ownerId, i).label(),
                    incidentApproach(data, i).label(),
                    upgradeSummary(data, i),
                    crew.master(), crew.trader(), crew.guard(), crew.courier(),
                    mapWaypoints,
                    estimate.straightBlocks(),
                    surveying ? estimate.surveyedBlocks() : estimate.estimatedBlocks(),
                    estimate.estimatedBlocks(), estimate.estimatedMinutes(),
                    estimate.expectedLegs(), estimate.unusuallyLong(),
                    surveying ? mapSurveyEndpoints(world, ownerId, data, i) : null
            ));
            RouteKey key = new RouteKey(ownerId, i);
            int direction = routeInt(data, i, "direction") < 0 ? -1 : 1;
            FerryState ferry = ferryState(data, i,
                    clampProgress(routeInt(data, i, "progress")), direction);
            CaravanRuntime runtime = ACTIVE_CARAVANS.get(key);
            boolean materialized = runtime != null && runtimeHasLivingMerchant(world, runtime);
            boolean boarding = materialized && ferryBoardingAtProgress(data, i,
                    clampProgress(routeInt(data, i, "progress")), direction) != null;
            caravans.add(new Payloads.TradeRouteCaravanData(
                    i,
                    clampProgress(routeInt(data, i, "progress")),
                    direction < 0,
                    materialized,
                    boarding,
                    ferry.active(),
                    ferry.secondsRemaining()
            ));
        }
        ServerPlayer owner = world.getServer().getPlayerList().getPlayer(ownerId);
        return new Payloads.TradeRouteMapPayload(
                action,
                Component.translatable("screen.village-quest.trade_route.title"),
                Component.translatable("screen.village-quest.trade_route.summary_guild",
                        count, routeCapacity(world, ownerId),
                        TradeGuildService.rankLabel(TradeGuildService.guildRank(world, ownerId)),
                        incomeToday(world, ownerId)),
                List.copyOf(nodes),
                List.copyOf(routes),
                List.copyOf(caravans),
                planning ? List.of() : VillageBondService.bondPayloads(world, ownerId),
                planning ? List.of() : VillageBondService.shrinePayloads(world, ownerId, -1),
                planning ? List.of() : VillageBondService.decorationPayloads(world, ownerId),
                !planning && hasRouteAccess(world,ownerId), focusRoute,
                !planning && (action==Payloads.TradeRouteMapPayload.ACTION_OPEN || action==Payloads.TradeRouteMapPayload.ACTION_UPDATE)
                        && owner != null && hasRouteAccess(world,ownerId)
                        ? TradeGuildService.freightView(world,owner) : Payloads.FreightView.EMPTY
        );
    }

    private static void tickMapViewers(ServerLevel world, long gameTime) {
        if (gameTime % MAP_UPDATE_TICKS != 0L) {
            return;
        }
        for (UUID viewerId : List.copyOf(MAP_VIEWERS)) {
            ServerPlayer viewer = world.getServer().getPlayerList().getPlayer(viewerId);
            if (viewer == null || viewer.level() != world || !hasRouteAccess(world, viewerId)
                    || !MAP_ACTION_GATE.hasActiveSession(viewerId, gameTime)) {
                MAP_VIEWERS.remove(viewerId);
                MAP_ACTION_GATE.close(viewerId);
                continue;
            }
            ServerPlayNetworking.send(viewer, buildMapPayload(world, viewerId, Payloads.TradeRouteMapPayload.ACTION_UPDATE));
        }
        for (UUID viewerId : List.copyOf(MINIMAP_VIEWERS)) {
            ServerPlayer viewer = world.getServer().getPlayerList().getPlayer(viewerId);
            if (viewer == null || viewer.level() != world || !hasRouteAccess(world, viewerId)) {
                MINIMAP_VIEWERS.remove(viewerId);
                if (viewer != null) {
                    ServerPlayNetworking.send(viewer, buildMapPayload(world, viewerId,
                            Payloads.TradeRouteMapPayload.ACTION_MINIMAP_DISABLE));
                }
                continue;
            }
            ServerPlayNetworking.send(viewer, buildMapPayload(world, viewerId,
                    Payloads.TradeRouteMapPayload.ACTION_MINIMAP_UPDATE));
        }
    }

    private static void cleanupInactiveCaravans(ServerLevel world) {
        for (Map.Entry<RouteKey, CaravanRuntime> entry : List.copyOf(ACTIVE_CARAVANS.entrySet())) {
            if (!runtimeHasLivingMerchant(world, entry.getValue())) {
                removeRuntime(world, entry.getKey());
            }
        }
        if (TradeRouteSchedulingPolicy.shouldRunOrphanSweep(
                world.getGameTime(), ORPHAN_SWEEP_INTERVAL_TICKS)) {
            for (Entity entity : allEntities(world)) {
                if (entity.entityTags().contains(TAG_ROUTE_CARAVAN)) {
                    RouteKey key = ENTITY_ROUTES.get(entity.getUUID());
                    CaravanRuntime runtime = key == null ? null : ACTIVE_CARAVANS.get(key);
                    if (runtime != null && (runtime.merchantIds.contains(entity.getUUID())
                            || entity.getUUID().equals(runtime.packMuleId))) {
                        continue;
                    }
                    ENTITY_ROUTES.remove(entity.getUUID());
                    entity.discard();
                } else if (entity.entityTags().contains(TAG_ROUTE_ATTACKER)) {
                    RouteKey key = ATTACKER_ROUTES.get(entity.getUUID());
                    CaravanRuntime runtime = key == null ? null : ACTIVE_CARAVANS.get(key);
                    if (runtime != null && runtime.attackerIds.contains(entity.getUUID())) {
                        continue;
                    }
                    EncounterEntityLifecycle.forget(entity.getUUID());
                    ATTACKER_ROUTES.remove(entity.getUUID());
                    entity.discard();
                }
            }
        }
        MATERIALIZATION_RETRY_AT.entrySet().removeIf(entry -> entry.getValue() <= world.getGameTime()
                && !ACTIVE_CARAVANS.containsKey(entry.getKey()));
    }

    public static void removeOwnerRuntimes(ServerLevel world, UUID ownerId) {
        MATERIALIZATION_RETRY_AT.keySet().removeIf(key -> key.ownerId().equals(ownerId));
        for (RouteKey key : List.copyOf(ACTIVE_CARAVANS.keySet())) {
            if (key.ownerId().equals(ownerId)) {
                removeRuntime(world, key);
            }
        }
        String ownerTag = ownerTag(ownerId);
        for (Entity entity : allEntities(world)) {
            if (entity.entityTags().contains(ownerTag)
                    && (entity.entityTags().contains(TAG_ROUTE_CARAVAN)
                    || entity.entityTags().contains(TAG_ROUTE_ATTACKER))) {
                ENTITY_ROUTES.remove(entity.getUUID());
                ATTACKER_ROUTES.remove(entity.getUUID());
                entity.discard();
            }
        }
    }

    private static void removeRuntime(ServerLevel world, RouteKey key) {
        MATERIALIZATION_RETRY_AT.remove(key);
        CaravanRuntime runtime = ACTIVE_CARAVANS.remove(key);
        if (runtime != null) {
            discardRuntimeEntities(world, runtime);
        }
    }

    private static void discardRouteEntities(ServerLevel world, RouteKey key) {
        removeRuntime(world, key);
        String owner = ownerTag(key.ownerId());
        String route = routeTag(key.routeIndex());
        for (Entity entity : allEntities(world)) {
            RouteKey mapped = ENTITY_ROUTES.get(entity.getUUID());
            if (mapped == null) {
                mapped = ATTACKER_ROUTES.get(entity.getUUID());
            }
            boolean tagged = entity.entityTags().contains(owner) && entity.entityTags().contains(route)
                    && (entity.entityTags().contains(TAG_ROUTE_CARAVAN)
                    || entity.entityTags().contains(TAG_ROUTE_ATTACKER));
            if (key.equals(mapped) || tagged) {
                ENTITY_ROUTES.remove(entity.getUUID());
                ATTACKER_ROUTES.remove(entity.getUUID());
                entity.discard();
            }
        }
    }

    private static boolean isRecoveryVisible(ServerPlayer observer, Entity entity) {
        return observer != null && entity != null && observer.distanceToSqr(entity)
                <= CARAVAN_VISIBLE_RECOVERY_RADIUS * (double) CARAVAN_VISIBLE_RECOVERY_RADIUS;
    }

    private static void discardRuntimeEntities(ServerLevel world, CaravanRuntime runtime) {
        removePackMule(world, runtime);
        for (UUID merchantId : runtime.merchantIds) {
            ENTITY_ROUTES.remove(merchantId);
            Entity entity = findEntity(world, merchantId);
            if (entity != null) {
                entity.discard();
            }
        }
        discardAttackers(world, runtime);
    }

    private static void discardAttackers(ServerLevel world, CaravanRuntime runtime) {
        for (UUID attackerId : List.copyOf(runtime.attackerIds)) {
            EncounterEntityLifecycle.forget(attackerId);
            ATTACKER_ROUTES.remove(attackerId);
            Entity entity = findEntity(world, attackerId);
            if (entity != null) {
                entity.discard();
            }
        }
        runtime.attackerIds.clear();
    }

    private static boolean runtimeHasLivingMerchant(ServerLevel world, CaravanRuntime runtime) {
        if (runtime == null) {
            return false;
        }
        for (UUID merchantId : runtime.merchantIds) {
            Entity entity = findEntity(world, merchantId);
            if (entity instanceof CaravanMerchantEntity merchant && merchant.isAlive() && !merchant.isRemoved()) {
                return true;
            }
        }
        return false;
    }

    private static BlockPos routePosition(ServerLevel world, PlayerQuestData data, int routeIndex) {
        return routePosition(world, data, routeIndex, clampProgress(routeInt(data, routeIndex, "progress")));
    }

    private static BlockPos routePosition(ServerLevel world, PlayerQuestData data, int routeIndex, int progress) {
        RoutePoint point = pointAlongRoute(data, routeIndex, progress);
        int x = point.x();
        int z = point.z();
        if (point.hasElevation()) {
            return new BlockPos(x, point.y(), z);
        }
        BlockPos probe = new BlockPos(x, 64, z);
        int y = world.hasChunkAt(probe)
                ? world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)
                : 64;
        return new BlockPos(x, y, z);
    }

    private static RoutePoint pointAlongRoute(PlayerQuestData data, int routeIndex, int progress) {
        return TradeRouteGeometry.pointAlongTraversal(routePathWithModes(data, routeIndex), progress);
    }

    private static double routeTraversalDistance(PlayerQuestData data, int routeIndex) {
        return TradeRouteGeometry.traversalDistance(routePathWithModes(data, routeIndex));
    }

    private static TradeRouteSurveyMetrics.Estimate surveyEstimate(ServerLevel world, PlayerQuestData data,
                                                                  int routeIndex,
                                                                  boolean draftActive) {
        List<RouteSurveyPoint> points = draftActive
                ? surveyPointsWithModes(data) : routeWaypointsWithModes(data, routeIndex);
        List<TradeRouteSurveyMetrics.Point> horizontal = points.stream()
                .map(point -> new TradeRouteSurveyMetrics.Point(
                        point.point().x(), point.point().z(), point.ocean()))
                .toList();
        var kingdoms = de.quest.kingdom.LivingKingdomsState.get(world.getServer());
        String dimension = world.dimension().identifier().toString();
        RoutePoint home = draftActive ? KingdomRouteEndpoints.surveyHome(kingdoms, data, dimension, routeIndex)
                : KingdomRouteEndpoints.pathHome(data, routeIndex);
        RoutePoint destination = draftActive ? KingdomRouteEndpoints.surveyDestination(kingdoms, data, dimension, routeIndex)
                : KingdomRouteEndpoints.pathDestination(data, routeIndex);
        return TradeRouteSurveyMetrics.calculate(
                new TradeRouteSurveyMetrics.Point(home.x(), home.z(), false),
                new TradeRouteSurveyMetrics.Point(destination.x(), destination.z(), false),
                horizontal, routeBlocksPerSecond(data, routeIndex));
    }

    private static void sendSurveyEstimate(ServerPlayer player, PlayerQuestData data, int routeIndex) {
        TradeRouteSurveyMetrics.Estimate estimate = surveyEstimate((ServerLevel) player.level(), data, routeIndex, true);
        player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.distances",
                estimate.straightBlocks(), estimate.surveyedBlocks(), estimate.estimatedBlocks())
                .withStyle(ChatFormatting.GRAY), false);
        player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.estimate",
                estimate.estimatedMinutes(), estimate.expectedLegs()).withStyle(ChatFormatting.GRAY), false);
        if (estimate.unusuallyLong()) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.survey.long_warning")
                    .withStyle(ChatFormatting.YELLOW), false);
        }
    }

    private static double economyRouteDistance(PlayerQuestData data, int routeIndex) {
        return TradeRouteGeometry.pathDistance(routePath(data, routeIndex));
    }

    private static List<RoutePoint> routePath(PlayerQuestData data, int routeIndex) {
        return routePathWithModes(data, routeIndex).stream().map(RouteSurveyPoint::point).toList();
    }

    private static List<RouteSurveyPoint> routePathWithModes(PlayerQuestData data, int routeIndex) {
        List<RouteSurveyPoint> points = new ArrayList<>();
        points.add(new RouteSurveyPoint(KingdomRouteEndpoints.pathHome(data, routeIndex), false));
        points.addAll(routeWaypointsWithModes(data, routeIndex));
        points.add(new RouteSurveyPoint(KingdomRouteEndpoints.pathDestination(data, routeIndex), false));
        return points;
    }

    private static BlockPos resolveRouteSurface(ServerLevel world,
                                                PlayerQuestData data,
                                                int routeIndex,
                                                BlockPos center,
                                                int radius) {
        return hasV2Geometry(data, routeIndex)
                ? findCaravanSurfaceNearY(world, center, Math.min(radius, 5), 3)
                : findCaravanSurface(world, center, radius);
    }

    private static boolean navigationPathFollowsSurvey(ServerLevel world,
                                                        Path navigationPath,
                                                        List<RouteSurveyPoint> surveyPath) {
        if (navigationPath == null) {
            return false;
        }
        for (int i = 0; i < navigationPath.getNodeCount(); i++) {
            var node = navigationPath.getNode(i);
            if (!TradeRouteNavigationPolicy.withinSurveyCorridor(surveyPath,
                    new RoutePoint(node.x, node.y, node.z))
                    || safeSurfaceNearY(world, node.x, node.y, node.z, 1) == null) {
                return false;
            }
        }
        return true;
    }

    private static void holdCaravanAtUnsafeTarget(ServerLevel world, CaravanRuntime runtime) {
        runtime.stuckSeconds = Math.max(runtime.stuckSeconds, 5);
        if (runtime.packMuleId != null
                && findEntity(world, runtime.packMuleId) instanceof CaravanPackMuleEntity mule) {
            mule.getNavigation().stop();
        }
        for (UUID merchantId : runtime.merchantIds) {
            Entity entity = findEntity(world, merchantId);
            if (entity instanceof CaravanMerchantEntity merchant) {
                merchant.getNavigation().stop();
            }
        }
    }

    private static FerryState ferryState(PlayerQuestData data,
                                          int routeIndex,
                                          int progress,
                                          int direction) {
        return TradeRouteGeometry.ferryState(routePathWithModes(data, routeIndex), progress, direction,
                routeBlocksPerSecond(data, routeIndex));
    }

    private static boolean shouldWaitForPhysicalBoarding(ServerLevel world,
                                                          RouteKey key,
                                                          FerryBoarding boarding) {
        CaravanRuntime runtime = ACTIVE_CARAVANS.get(key);
        if (runtime == null || !runtimeHasLivingMerchant(world, runtime)) {
            return false;
        }
        BlockPos dockProbe = boarding.point().hasElevation()
                ? new BlockPos(boarding.point().x(), boarding.point().y(), boarding.point().z())
                : new BlockPos(boarding.point().x(), 64, boarding.point().z());
        if (!world.hasChunkAt(dockProbe)) {
            return false;
        }
        BlockPos dock = boarding.point().hasElevation()
                ? dockProbe
                : new BlockPos(boarding.point().x(),
                        world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                                boarding.point().x(), boarding.point().z()),
                        boarding.point().z());
        BlockPos actual = runtime.lastActual == null ? dock : runtime.lastActual;
        return nearestPlayer(world, dock, MATERIALIZE_RADIUS) != null
                || nearestPlayer(world, actual, MATERIALIZE_RADIUS) != null;
    }

    private static FerryBoarding crossedFerryBoarding(PlayerQuestData data,
                                                       int routeIndex,
                                                       int progress,
                                                       int proposedProgress,
                                                       int direction) {
        return TradeRouteGeometry.crossedBoarding(
                routePathWithModes(data, routeIndex), progress, proposedProgress, direction);
    }

    private static FerryBoarding ferryBoardingAtProgress(PlayerQuestData data,
                                                          int routeIndex,
                                                          int progress,
                                                          int direction) {
        return TradeRouteGeometry.boardingAt(routePathWithModes(data, routeIndex), progress, direction);
    }

    private static BlockPos resolveFerryDock(ServerLevel world,
                                             CaravanRuntime runtime,
                                             PlayerQuestData data,
                                             int routeIndex,
                                             int direction,
                                             FerryBoarding boarding) {
        if (runtime.boardingAnchor != null
                && runtime.boardingProgress == boarding.progress()
                && runtime.boardingDirection == direction
                && (hasV2Geometry(data, routeIndex)
                        ? safeSurfaceNearY(world, runtime.boardingAnchor.getX(),
                                runtime.boardingAnchor.getY(), runtime.boardingAnchor.getZ(), 1) != null
                                && isStableCaravanSurfaceNearY(world, runtime.boardingAnchor)
                        : safeSurface(world, runtime.boardingAnchor.getX(),
                                runtime.boardingAnchor.getZ()) != null
                                && isStableCaravanSurface(world, runtime.boardingAnchor))) {
            return runtime.boardingAnchor;
        }
        BlockPos routeDock = routePosition(world, data, routeIndex, boarding.progress());
        BlockPos safeDock = hasV2Geometry(data, routeIndex)
                ? findCaravanSurfaceNearY(world, routeDock, FERRY_DOCK_SEARCH_RADIUS, 3)
                : resolveRouteSurface(world, data, routeIndex, routeDock, FERRY_DOCK_SEARCH_RADIUS);
        if (safeDock == null) {
            clearFerryDock(runtime);
            return null;
        }
        runtime.boardingAnchor = safeDock;
        runtime.boardingProgress = boarding.progress();
        runtime.boardingDirection = direction;
        return runtime.boardingAnchor;
    }

    private static void clearFerryDock(CaravanRuntime runtime) {
        runtime.boardingAnchor = null;
        runtime.boardingProgress = -1;
        runtime.boardingDirection = 0;
    }

    public static void backfillUnlockedLedger(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null || !hasRouteAccess(world, player.getUUID())) {
            return;
        }
        PlayerQuestData data = data(world, player.getUUID());
        if (data.hasMilestoneFlag(LEDGER_GRANT_RECORDED)) {
            return;
        }
        boolean granted = grantLedger(world, player);
        if (granted) {
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_route.provisional_unlocked")
                    .withStyle(ChatFormatting.GOLD), false);
        }
    }

    private static boolean grantLedger(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null || ModItems.CARAVAN_LEDGER == null) {
            return false;
        }
        if (de.quest.shrine.OrdinaryDeliveryInventory.blocksInventoryMutation(player)) return false;
        boolean alreadyPresent = hasLedger(player);
        if (!alreadyPresent && !GuildArchiveService.queueInitial(world, player, ArchiveItem.CARAVAN_LEDGER)) return false;
        PlayerQuestData data = data(world, player.getUUID());
        data.setMilestoneFlag(LEDGER_GRANT_RECORDED, true);
        QuestState.get(world.getServer()).setDirty();
        return !alreadyPresent;
    }

    private static boolean hasLedger(ServerPlayer player) {
        if (player == null || ModItems.CARAVAN_LEDGER == null) {
            return false;
        }
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            if (player.getInventory().getItem(slot).is(ModItems.CARAVAN_LEDGER)) {
                return true;
            }
        }
        return false;
    }


    private static void giveTestWayfinder(ServerPlayer player) {
        if (player == null || ModItems.SURVEYORS_COMPASS == null) {
            return;
        }
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            if (player.getInventory().getItem(slot).is(ModItems.SURVEYORS_COMPASS)) {
                return;
            }
        }
        ItemStack compass = new ItemStack(ModItems.SURVEYORS_COMPASS);
        if (!player.getInventory().add(compass)) {
            player.drop(compass, false, Prediction.SERVER_ONLY);
        }
        player.inventoryMenu.broadcastChanges();
    }

    private static boolean isWaterTravelPoint(ServerLevel world, BlockPos position) {
        if (world == null || position == null) {
            return false;
        }
        for (int offset = 0; offset <= 1; offset++) {
            if (world.getFluidState(position.below(offset)).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    private static String routeTag(int routeIndex) {
        return TAG_ROUTE_INDEX_PREFIX + Math.max(0, Math.min(MAX_ROUTES - 1, routeIndex));
    }

    private static int clampProgress(int progress) {
        return Math.max(0, Math.min(PROGRESS_MAX, progress));
    }

    private static boolean crossedMidpoint(int previous, int current) {
        return (previous < PROGRESS_MAX / 2 && current >= PROGRESS_MAX / 2)
                || (previous > PROGRESS_MAX / 2 && current <= PROGRESS_MAX / 2);
    }

    private static ServerPlayer nearestPlayer(ServerLevel world, BlockPos pos, int radius) {
        if (world == null || pos == null) {
            return null;
        }
        ServerPlayer best = null;
        double bestDistance = radius * (double) radius;
        for (ServerPlayer player : world.getServer().getPlayerList().getPlayers()) {
            if (player.level() != world) {
                continue;
            }
            double distance = player.blockPosition().distSqr(pos);
            if (distance <= bestDistance) {
                best = player;
                bestDistance = distance;
            }
        }
        return best;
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

    private static String ownerTag(UUID ownerId) {
        return TAG_ROUTE_OWNER_PREFIX + ownerId;
    }

    private static void refreshUi(ServerLevel world, ServerPlayer player) {
        QuestBookHelper.refreshQuestBook(world, player);
        QuestTrackerService.refresh(world, player);
        QuestMasterUiService.refreshIfOpen(world, player);
    }

    private record RouteKey(UUID ownerId, int routeIndex) {}

    private record YardConfirmation(BlockPos position, long expiresAt) {}

    private static final class CaravanRuntime {
        private final List<UUID> merchantIds = new ArrayList<>();
        private UUID packMuleId;
        private long packMuleRetryAt;
        private final Set<UUID> attackerIds = new HashSet<>();
        private final Map<UUID, BlockPos> lastMerchantPositions = new HashMap<>();
        private BlockPos lastExpected = BlockPos.ZERO;
        private BlockPos lastActual;
        private BlockPos lastLeaderPosition;
        private BlockPos boardingAnchor;
        private int boardingProgress = -1;
        private int boardingDirection;
        private int stuckSeconds;
        private int recoveryGraceSeconds;
        private int recoveryCount;
    }
}
