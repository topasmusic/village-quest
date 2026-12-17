package de.quest.quest;

import de.quest.archive.GuildArchiveService;
import de.quest.config.ClientPreferenceService;
import de.quest.caravan.TradeRouteService;
import de.quest.compat.TimberTalesFelling;
import de.quest.content.story.ShadowsTradeRoadEncounterService;
import de.quest.content.story.EmptyCaravanStoryService;
import de.quest.content.story.ShrinesBetweenRoadsStoryArc;
import de.quest.data.QuestState;
import de.quest.party.QuestPartyService;
import de.quest.painting.PaintingNameService;
import de.quest.pilgrim.PilgrimContractService;
import de.quest.pilgrim.PilgrimService;
import de.quest.quest.daily.DailyQuestService;
import de.quest.quest.daily.FirstDailyChoiceService;
import de.quest.quest.special.MerchantSealQuestService;
import de.quest.quest.special.SpecialQuestService;
import de.quest.quest.special.SurveyorCompassQuestService;
import de.quest.quest.story.StoryQuestService;
import de.quest.quest.weekly.WeeklyQuestService;
import de.quest.questmaster.QuestMasterUiService;
import de.quest.reputation.ReputationService;
import de.quest.recipe.VillageQuestRecipeBookService;
import de.quest.village.GuildCornerPlacementService;
import de.quest.guildtown.GuildTownService;
import de.quest.guild.VillageGuildState;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;

public final class QuestService {
    private QuestService() {}

    public static void registerEvents() {
        de.quest.caravan.CaravanCrewLifecycle.activate();
        de.quest.reputation.ReputationDamageAdapter.activate(TradeRouteService::socialVictim);
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity.level() instanceof ServerLevel world) {
                EncounterEntityLifecycle.onDeath(entity);
                TradeRouteService.onCaravanDeath(world, entity);
            }
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            resetTransientRuntimeState();
            ShadowsTradeRoadEncounterService.despawnAll(server.overworld());
            TradeRouteService.despawnAll(server.overworld());
            EmptyCaravanStoryService.despawnAll(server.overworld());
            QuestState.get(server).applyToRuntime();
            de.quest.quest.special.LutteCoastalQuest.prime(server.overworld());
            de.quest.config.QuestSetupService.start(server);
            de.quest.util.QuestCalendarService.start(server);
            de.quest.reputation.ProtectedVillageIndex.primeHistorical(server);
            de.quest.caravan.GuildConvoyService.reconcileTrust(server);
            de.quest.reputation.ResettlementSupportService.reconcile(server);
            QuestPartyService.loadPersistentState(server);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            ShadowsTradeRoadEncounterService.despawnAll(server.overworld());
            TradeRouteService.despawnAll(server.overworld());
            EmptyCaravanStoryService.despawnAll(server.overworld());
            QuestPartyService.persistRuntimeState(server);
            QuestState state = QuestState.get(server);
            state.updateFromRuntime();
            server.overworld().getDataStorage().saveAndJoin();
            resetTransientRuntimeState();
            PaintingNameService.clear();
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> de.quest.util.QuestCalendarService.currentDay());
        ServerTickEvents.END_SERVER_TICK.register(QuestPartyService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(server -> QuestState.get(server).advanceSocialServerTick());
        ServerTickEvents.END_SERVER_TICK.register(QuestDropTracker::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(QuestHarvestTracker::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(DailyQuestService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(WeeklyQuestService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(StoryQuestService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(QuestAvailabilityNotifier::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(QuestMasterUiService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(TradeRouteService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(SpecialQuestService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(PilgrimContractService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(PaintingNameService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(de.quest.reputation.ReputationDamageAdapter::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(de.quest.reputation.ReparationService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(de.quest.reputation.ReputationInteractionService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(QuestBookHelper::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(QuestTrackerService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(PilgrimService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(VillageQuestRecipeBookService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(QuestService::retryJoinInventory);
        ServerTickEvents.END_SERVER_TICK.register(GuildArchiveService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(GuildCornerPlacementService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(GuildTownService::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(VillageGuildState::onServerTick);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> {
                    if (!de.quest.network.ProgressionProtocol.require(handler.player)) return;
                    if (!de.quest.shrine.VillageIntroRequestService.recoverBeforeActions(handler.player)) return;
                    QuestState state = QuestState.get(server);
                    de.quest.kingdom.RegionalSupplyStory.recover(handler.player);
                    if (FirstDailyChoiceService.migratePre24Progress(
                            state.getPlayerData(handler.player.getUUID()))) {
                        state.setDirty();
                    }
                    QuestPartyService.handleJoin(handler.player);
                    de.quest.kingdom.CrownCompactsProgress.syncDefence(handler.player);
                    QuestAvailabilityNotifier.handleJoin(handler.player);
                    recoverJoinInventory(handler.player,
                            () -> de.quest.shrine.OrdinaryDeliveryInventory.recover(handler.player),
                            () -> marketPending(handler.player),
                            () -> runJoinInventory(handler.player));
                    VillageQuestRecipeBookService.unlockEligibleRecipes(handler.player);
                }));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                server.execute(() -> handleDisconnect(handler.player)));

        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world instanceof ServerLevel sw && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                if(hand==net.minecraft.world.InteractionHand.MAIN_HAND) {
                    if (de.quest.ferry.FerryWizard.showShard(sw, sp, hit)) return InteractionResult.SUCCESS;
                    if (de.quest.ferry.FerryRuneAdventure.inspect(sw, sp, hit)) return InteractionResult.SUCCESS;
                    if (de.quest.ferry.PhaseBAdventure.inspect(sw, sp, hit)) return InteractionResult.SUCCESS;
                    de.quest.kingdom.RegionalMasonsStory.inspect(sw,sp,hit);
                    var ferry = de.quest.ferry.FerryDiscovery.examine(sw, sp, hit);
                    if (ferry != InteractionResult.PASS) return ferry;
                    var drawing=de.quest.kingdom.InnDrawingService.examine(sw,sp,hit);
                    if(drawing!=InteractionResult.PASS) return drawing;
                }
                InteractionResult specialResult = SpecialQuestService.onUseBlock(sw, sp, hit.getBlockPos());
                if (specialResult != InteractionResult.PASS) {
                    return specialResult;
                }
                var pos = hit.getBlockPos();
                var state = world.getBlockState(pos);
                var stack = player.getItemInHand(hand);
                QuestHarvestTracker.onUseBlock(sw, sp, pos, state);
                StoryQuestService.onUseBlock(sw, sp, pos, state, stack);
            }
            return InteractionResult.PASS;
        });

        // Timber Tales can perform a cut and return false from the default Fabric phase.
        var protectionPhase = Identifier.fromNamespaceAndPath("village-quest", "block_protection");
        PlayerBlockBreakEvents.BEFORE.addPhaseOrdering(protectionPhase, Event.DEFAULT_PHASE);
        PlayerBlockBreakEvents.BEFORE.register(protectionPhase, (world, player, pos, state, blockEntity) -> {
            if (world instanceof ServerLevel sw && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                TimberTalesFelling.cancelSingleCut(sp);
                return de.quest.shrine.VillageBondService.canBreakWayshrine(sw, sp, pos, state)
                        && ShrinesBetweenRoadsStoryArc.canBreakActiveRuinMilestone(sw, sp, pos, state)
                        && SpecialQuestService.allowBlockBreak(sw, sp, pos);
            }
            return true;
        });

        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (world instanceof ServerLevel sw && player instanceof ServerPlayer sp) {
                QuestHarvestTracker.onBlockBreakStart(sw, sp, pos, state);
                QuestDropTracker.onBlockBreakStart(sw, sp, pos, state, blockEntity);
            }
            return true;
        });

        PlayerBlockBreakEvents.CANCELED.register((world, player, pos, state, blockEntity) -> {
            if (world instanceof ServerLevel sw && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                TimberTalesFelling.cancelSingleCut(sp);
                QuestHarvestTracker.onBlockBreakCanceled(sw, sp, pos);
                QuestDropTracker.onBlockBreakCanceled(sw, sp, pos);
            }
        });

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (world instanceof ServerLevel sw && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                QuestState.get(sw.getServer()).markTerrainModified(sw,pos);
                var questState = TimberTalesFelling.finishSingleCut(sw, sp, pos, state);
                DailyQuestService.onBlockBreak(sw, sp, pos, questState);
                StoryQuestService.onBlockBreak(sw, sp, pos, questState);
                SpecialQuestService.onBlockBreak(sw, sp, pos, questState);
                QuestHarvestTracker.onBlockBreakFinished(sw, sp, pos);
                QuestDropTracker.onBlockBreakFinished(sw, sp, pos);
            }
        });

        ServerEntityEvents.ENTITY_LOAD.register(EncounterEntityLifecycle::onLoad);
        ServerEntityEvents.ENTITY_UNLOAD.register(EncounterEntityLifecycle::onUnload);
        ServerEntityEvents.ENTITY_LOAD.register(QuestDropTracker::onEntityLoad);
        ServerEntityEvents.ENTITY_LOAD.register(PaintingNameService::onEntityLoad);
        ServerEntityEvents.ENTITY_UNLOAD.register(PaintingNameService::onEntityUnload);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.CHUNK_LOAD.register((world, chunk, newlyGenerated) -> {
                de.quest.reputation.ProtectedVillageIndex.onChunkLoad(world, chunk);
                de.quest.quest.special.LutteCoastalQuest.chunkLoaded(world,chunk);
        });

        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            // Preserve Vanilla interactions, but never turn a baby into a quest contact or speaker.
            if (entity instanceof net.minecraft.world.entity.npc.villager.Villager villager && villager.isBaby())
                return InteractionResult.PASS;
            if (world instanceof ServerLevel sw && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                var stack = player.getItemInHand(hand);
                if (hand == net.minecraft.world.InteractionHand.MAIN_HAND && entity instanceof net.minecraft.world.entity.npc.villager.Villager
                        && entity.isAlive() && sp.hasLineOfSight(entity) && sp.distanceToSqr(entity)<=64 && !sp.isSpectator())
                    de.quest.quest.special.FriendsQuestService.villagerContact(sw,sp,entity.blockPosition());

                InteractionResult specialResult = SpecialQuestService.onUseEntity(sw, sp, hand, entity, stack);
                if (specialResult != InteractionResult.PASS) {
                    return specialResult;
                }
                QuestDropTracker.onEntityUse(sw, sp, entity, stack);
                InteractionResult routeResult = TradeRouteService.onEntityUse(sw, sp, entity);
                if (routeResult != InteractionResult.PASS) {
                    return routeResult;
                }
                DailyQuestService.onEntityUse(sw, sp, entity, stack);
                StoryQuestService.onEntityUse(sw, sp, entity, stack);
                PilgrimContractService.onEntityUse(sw, sp, entity, stack);
                de.quest.guildtown.GuildTownService.onUseEntity(sw, sp, entity, stack);
                if (entity instanceof net.minecraft.world.entity.npc.villager.Villager villager) {
                    de.quest.shrine.VillageWelcomeService.onVillagerContact(sw, sp, villager);
                    de.quest.shrine.VillageBondService.onVillagerContact(sw, sp, villager);
                }
            }
            return InteractionResult.PASS;
        });

        ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((world, entity, killedEntity, damageSource) -> {
            if (world instanceof ServerLevel sw && entity instanceof net.minecraft.server.level.ServerPlayer sp) {
                QuestDropTracker.onKilledOtherEntity(sw, sp, killedEntity);
                de.quest.quest.special.MariusQuestService.killed(sw,sp,killedEntity);
                DailyQuestService.onMonsterKill(sw, sp, killedEntity);
                StoryQuestService.onMonsterKill(sw, sp, killedEntity);
                TradeRouteService.onMonsterKill(sw, sp, killedEntity);
                PilgrimContractService.onMonsterKill(sw, sp, killedEntity);
            }
        });
    }

    private static final java.util.Set<java.util.UUID> DEFERRED_JOIN_INVENTORY = new java.util.HashSet<>();

    private static boolean marketPending(ServerPlayer player) {
        de.quest.kingdom.KingdomMarketTransferService.reconcilePlayer(player);
        return de.quest.kingdom.KingdomMarketTransferService.inventoryAwaitingRecovery(player);
    }

    private static void runJoinInventory(ServerPlayer player) {
        var world=player.level().getServer().overworld();
        de.quest.caravan.TradeGuildService.deliverPendingRefund(world,player);
        if (!de.quest.shrine.OrdinaryDeliveryInventory.recover(player)
                || de.quest.shrine.OrdinaryDeliveryInventory.blocksInventoryMutation(player)) {
            DEFERRED_JOIN_INVENTORY.add(player.getUUID());
            return;
        }
        GuildArchiveService.migrateInventoryOnJoin(world,player);
        TradeRouteService.backfillUnlockedLedger(world,player);
        ReputationService.backfillRoadwardenHorn(world,player);
    }

    private static void retryJoinInventory(net.minecraft.server.MinecraftServer server) {
        if (DEFERRED_JOIN_INVENTORY.isEmpty() || server.getTickCount()%200!=0) return;
        for (var id : java.util.List.copyOf(DEFERRED_JOIN_INVENTORY)) {
            var player=server.getPlayerList().getPlayer(id);
            if (player!=null && (!de.quest.shrine.OrdinaryDeliveryInventory.recover(player) || marketPending(player))) continue;
            DEFERRED_JOIN_INVENTORY.remove(id);
            if (player!=null) runJoinInventory(player);
        }
    }

    static void recoverJoinInventory(ServerPlayer player, java.util.function.BooleanSupplier recover,
                                     java.util.function.BooleanSupplier marketPending, Runnable inventoryWork) {
        if (recover.getAsBoolean() && !marketPending.getAsBoolean()) {
            inventoryWork.run();
            return;
        }
        DEFERRED_JOIN_INVENTORY.add(player.getUUID());
        de.quest.VillageQuest.LOGGER.warn("Deferred login inventory migrations and refunds for {} due to a pending delivery or market proof",
                player.getUUID());
        player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("reward.village-quest.delivery_held"), false);
    }

    private static void handleDisconnect(ServerPlayer player) {
        de.quest.kingdom.ArtifactJourneyService.disconnected(player.getUUID());
        if (player == null) {
            return;
        }
        var playerId = player.getUUID();
        DEFERRED_JOIN_INVENTORY.remove(playerId);
        QuestAvailabilityNotifier.handleDisconnect(playerId);
        QuestBookHelper.handleDisconnect(playerId);
        de.quest.config.QuestSetupService.disconnect(playerId);
        QuestTrackerService.handleDisconnect(playerId);
        QuestMasterUiService.handleDisconnect(player);
        MerchantSealQuestService.handleDisconnect(playerId);
        SurveyorCompassQuestService.handleDisconnect(playerId);
        TradeRouteService.handleDisconnect(playerId);
        ClientPreferenceService.handleDisconnect(playerId);
        GuildCornerPlacementService.handleDisconnect(playerId);
        GuildTownService.handleDisconnect((ServerLevel) player.level(), playerId);
        QuestSoundFeedback.handleDisconnect(playerId);
        QuestPartyService.handleDisconnect(player);
    }

    private static void resetTransientRuntimeState() {
        de.quest.util.QuestCalendarService.stop();
        de.quest.config.QuestSetupService.stop();
        de.quest.kingdom.ArtifactJourneyService.reset();
        QuestDropTracker.clear();
        QuestHarvestTracker.clear();
        QuestSoundFeedback.resetRuntimeState();
        QuestAvailabilityNotifier.resetRuntimeState();
        QuestBookHelper.resetAllSessions();
        QuestTrackerService.resetAllRuntimeState();
        QuestMasterUiService.resetAllSessions();
        MerchantSealQuestService.resetRuntimeState();
        EncounterEntityLifecycle.reset();
        SurveyorCompassQuestService.resetRuntimeState();
        ShadowsTradeRoadEncounterService.resetRuntimeState();
        EmptyCaravanStoryService.resetRuntimeState();
        TradeRouteService.resetRuntimeState();
        GuildArchiveService.resetTransientState();
        ClientPreferenceService.reset();
        GuildCornerPlacementService.resetRuntimeState();
        de.quest.caravan.VillageLifeService.resetRuntimeState();
        de.quest.caravan.CaravanProtectionService.resetRuntime();
        de.quest.reputation.ReputationDamageAdapter.resetRuntime();
        de.quest.reputation.ReputationInteractionService.resetRuntime();
    }
}
