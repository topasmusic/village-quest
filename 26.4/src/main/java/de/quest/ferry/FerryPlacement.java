package de.quest.ferry;

import de.quest.VillageQuest;
import de.quest.data.QuestState;
import de.quest.ferry.FerryExpeditions.Layout;
import de.quest.ferry.FerryExpeditions.Phase;
import de.quest.ferry.FerryExpeditions.Stop;
import de.quest.data.PlayerQuestData;
import de.quest.ferry.FerryAdventureProgress.Finding;
import de.quest.ferry.FerrySearches.Contact;
import de.quest.ferry.FerrySearches.Key;
import de.quest.kingdom.QuestMessageStyle;
import de.quest.quest.QuestBookHelper;
import de.quest.quest.QuestTrackerService;
import net.minecraft.network.chat.Component;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** One bounded job in the Overworld. Only newly generated, untouched chunks may receive an expedition. */
public final class FerryPlacement {
    private static final int CANDIDATES_PER_TURN = 32;
    static final int MAX_CANDIDATES = 144;
    static final int RECOVERY_LIMIT = 8 * MAX_CANDIDATES;
    static final int SEARCH_LIMIT = 4 * RECOVERY_LIMIT;
    private static final int MAX_CHUNKS = 42;
    private static final int TIMEOUT = 1_200;
    private static final int MAX_SNAPSHOT_VOLUME=180_000;
    private static final int FOUNDATION_DEPTH=4;
    private static final int MAX_FOUNDATION_BLOCKS=900;
    private static final List<Block> FOUNDATION_FLOORS=List.of(Blocks.COBBLESTONE,Blocks.GRAVEL,Blocks.STONE_BRICKS,
            Blocks.MOSS_BLOCK,Blocks.GRASS_BLOCK,Blocks.COARSE_DIRT,Blocks.POLISHED_ANDESITE,Blocks.POLISHED_TUFF,
            Blocks.ANDESITE,Blocks.POLISHED_DEEPSLATE,Blocks.TUFF_BRICKS,Blocks.SPRUCE_PLANKS,Blocks.CRACKED_STONE_BRICKS);
    private static final int WRITE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final TicketType TICKET = new TicketType(TIMEOUT + 200, TicketType.FLAG_LOADING);
    private static final WeakHashMap<ServerLevel, Queue> QUEUES = new WeakHashMap<>();

    private record Piece(StructureTemplate template, BlockPos origin, StructurePlaceSettings settings, BoundingBox bounds) {}
    private enum WriteResult { PLACED, RESTORED, UNCERTAIN }

    private static final class Job {
        final Key request;
        final long turnStarted;
        long planningNanos;
        int tickets;
        int attempts;
        long started;
        long saveRetryAt;
        List<Piece> pieces = List.of();
        List<BlockPos> floor=List.of();
        List<BlockPos> sky=List.of();
        BlockPos approach;
        int approachHeight;
        final Set<BlockPos> foundations=new LinkedHashSet<>();
        Set<ChunkPos> chunks = Set.of();
        final Set<ChunkPos> requested = new LinkedHashSet<>();
        final Set<ChunkPos> fresh = new HashSet<>();
        CompletableFuture<FerryTerrain.Plan> planning;
        BlockPos planningCentre;
        CompletableFuture<Boolean> emptyOnDisk;
        CompletableFuture<?> savingReservation;

        Job(Key request,long now) { this.request=request; this.turnStarted=now; }
    }

    private static final class Queue {
        Job current;
        int nextDelivery;
        final java.util.Map<Key,Long> started = new java.util.HashMap<>();
    }

    private FerryPlacement() {}

    static void install() {
        Registry.register(BuiltInRegistries.TICKET_TYPE, FerrySites.id("ferry_expedition"), TICKET);
        ServerTickEvents.END_SERVER_TICK.register(server -> tick(server.overworld()));
        ServerPlayConnectionEvents.JOIN.register((handler,sender,server) -> {
            var player=handler.player;
            var world=server.overworld();
            var data=FerryWizard.data(world,player);
            FerryWizard.resumePendingMap(world,player,data);
            PhaseBAdventure.resumePendingMaps(world,player,data);
        });
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk, generated) -> {
            var queue = QUEUES.get(world);
            if (generated && queue != null && queue.current != null && !queue.current.requested.isEmpty()
                    && queue.current.chunks.contains(chunk.getPos()))
                queue.current.fresh.add(chunk.getPos());
        });
    }

    static boolean request(ServerLevel world, ServerPlayer player, long route, Stop stop, Contact contact, boolean speak) {
        var state=FerryExpeditions.get(world.getServer());
        var expedition=state.route(route);
        var key=new Key(route,stop);
        if (expedition==null || !interested(state,key,FerryWizard.data(world,player))) return false;
        var stage=expedition.at(stop);
        if (stage.phase()==Phase.READY) {
            if (state.searches.listen(key,player.getUUID(),contact)) refresh(player);
            if (awaitingClaim(FerryWizard.data(world,player),key,stage.layout()))
                return !speak || FerryWizard.tell(player,"expedition.objective_claim",mapTitle(stop));
            return true;
        }
        if (!supported(world.getServer().overworld()) || stage.phase()==Phase.DORMANT || stage.phase()==Phase.BLOCKED)
            return speak && FerryWizard.tell(player,"expedition.search_unavailable",mapTitle(stop));
        if (stage.searchEnded()) return speak && FerryWizard.tell(player,searchEndDialogue(stage),mapTitle(stop));
        if (state.searches.offer(key,player.getUUID(),contact)) {
            var message=state.searches.queued(key)?FerryDiscovery.text("expedition.search_busy",mapTitle(stop)):dialogue(stop,contact,false);
            player.sendSystemMessage(QuestMessageStyle.prefix(message));
            refresh(player);
        }
        return true;
    }

    private static Component dialogue(Stop stop,Contact contact,boolean delivered) {
        return switch(stop) {
            case CROSSING, VAULT, FORGE, CASTLE, CRYPT -> FerryDiscovery.text(
                    "expedition."+(delivered?"delivered.":"searching.")+PhaseBAdventureDesign.id(stop));
            default -> delivered ? FerryDiscovery.text("expedition.delivered.chart",mapTitle(stop))
                    : FerryDiscovery.text("expedition.wait."+contact.id(),mapTitle(stop));
        };
    }

    static void restoreReadyMap(ServerLevel world,ServerPlayer player,PlayerQuestData data,long routeKey,Stop stop,Contact contact) {
        var state=FerryExpeditions.get(world.getServer());
        var route=state.route(routeKey);
        if (route==null || !interested(state,new Key(routeKey,stop),data)) return;
        var stage=route.at(stop);
        if (stage.destination()!=null && !FerryWizard.mapIssued(data,routeKey,stop,stage.layout()))
            state.searches.listen(new Key(routeKey,stop),player.getUUID(),contact);
    }

    static void cancelStale(ServerLevel world,ServerPlayer player) {
        var state=FerryExpeditions.get(world.getServer());
        var data=FerryWizard.data(world,player);
        for (var key:state.searches.waiting(player.getUUID()))
            if (!interested(state,key,data)) state.searches.take(key,player.getUUID());
    }

    public static boolean supported(ServerLevel world) {
        return Level.OVERWORLD.equals(world.dimension()) && world.structureManager().shouldGenerateStructures()
                && world.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator;
    }

    private static boolean interested(FerryExpeditions state, Key key, PlayerQuestData data) {
        if (!data.storyLanesWritable()) return false;
        if (!key.stop().legacy()) return PhaseBAdventure.wantsSite(data,key.route(),key.stop());
        var progress=new FerryAdventureProgress(data);
        if (progress.route()==null || progress.route()!=key.route() || !progress.completedLesson()
                || !progress.ruling().isEmpty()) return false;
        var route=state.route(key.route());
        return key.stop()==Stop.VAULT?progress.has(Finding.FERRY_ROUTE):
                !progress.has(Finding.FERRY_ROUTE) || route!=null && route.at(Stop.CROSSING).searchLimit()>MAX_CANDIDATES;
    }

    static Component mapTitle(Stop stop) {
        return stop.legacy()?FerryDiscovery.text(stop==Stop.VAULT?"expedition.map_vault":"expedition.map_crossing"):
                PhaseBAdventure.tr("map."+PhaseBAdventureDesign.id(stop));
    }

    static Component mapObjective(ServerLevel world, PlayerQuestData data, long routeKey, Stop stop) {
        if (stop==null) return null;
        var state=FerryExpeditions.get(world.getServer());
        var route=state.route(routeKey);
        if (route==null) return null;
        var stage=route.at(stop);
        if (stage.phase()==Phase.READY && awaitingClaim(data,new Key(routeKey,stop),stage.layout()))
            return FerryDiscovery.text("expedition.objective_claim",mapTitle(stop));
        if (stage.phase()==Phase.READY && !FerryWizard.mapIssued(data,routeKey,stop,stage.layout()))
            return FerryDiscovery.text("expedition.objective_ready");
        if (state.searches.active(new Key(routeKey,stop))) return FerryDiscovery.text("expedition.objective_searching");
        if (stage.searchEnded() || stage.phase()==Phase.BLOCKED || !supported(world.getServer().overworld()))
            return FerryDiscovery.text("expedition.objective_unavailable");
        return null;
    }

    // Keep the existing persisted listener until the personal map receipt commits.
    // The marker binds a claim to the exact placement, including a replacement site.
    static String claimKey(Key key,Layout layout) {
        return "ferry.claim."+FerryWizard.mapKey(key.route(),key.stop(),layout);
    }

    static boolean awaitingClaim(PlayerQuestData data,Key key,Layout layout) {
        return data.hasTradeRouteFlag(claimKey(key,layout))
                && !FerryWizard.mapIssued(data,key.route(),key.stop(),layout);
    }

    private static List<Key> claimable(ServerPlayer player) {
        var world=player.level().getServer().overworld();
        var state=FerryExpeditions.get(world.getServer());
        var data=FerryWizard.data(world,player);
        return state.searches.waiting(player.getUUID()).stream().filter(key -> {
            var route=state.route(key.route());
            if (route==null || !interested(state,key,data)) return false;
            var stage=route.at(key.stop());
            return stage.phase()==Phase.READY && awaitingClaim(data,key,stage.layout());
        }).toList();
    }

    public static List<Component> pendingMaps(ServerPlayer player) {
        return claimable(player).stream().map(key -> mapTitle(key.stop())).toList();
    }

    public static int claimMaps(ServerPlayer player) {
        if (!de.quest.reward.StoryRewardService.canAct(player)) return 0;
        var world=player.level().getServer().overworld();
        var state=FerryExpeditions.get(world.getServer());
        int count=0;
        for (var key:claimable(player)) {
            if (player.getInventory().getFreeSlot()<0) {
                FerryWizard.tell(player,"expedition.claim_full");
                break;
            }
            if (!notifyResult(world,state,key,player,true)) break;
            count++;
        }
        return count;
    }

    private static boolean notifyResult(ServerLevel world,FerryExpeditions state,Key key,ServerPlayer player,boolean claim) {
        var route=state.route(key.route());
        var stage=route==null?null:route.at(key.stop());
        var playerId=player.getUUID();
        var data=FerryWizard.data(world,player);
        if (stage==null || !interested(state,key,data)) {
            state.searches.take(key,playerId);
            return false;
        }
        if (!player.isAlive() || player.isSpectator() || !de.quest.network.ProgressionProtocol.require(player)) return false;
        var contact=state.searches.listeners(key).get(playerId);
        if (contact==null) return false;
        if (stage.phase()==Phase.READY) {
            if (claim!=awaitingClaim(data,key,stage.layout())) return false;
            var delivery=FerryWizard.deliverMap(world,player,key.route(),key.stop(),stage.layout(),false);
            if (delivery==FerryWizard.MapDelivery.FULL) {
                if (!claim) {
                    data.setTradeRouteFlag(claimKey(key,stage.layout()),true);
                    FerryWizard.save(world);
                    FerryWizard.tell(player,"expedition.delivery_full",mapTitle(key.stop()));
                    refresh(player);
                }
                return false;
            }
            if (delivery==FerryWizard.MapDelivery.HELD) {
                if (state.searches.markHeld(key,playerId)) {
                    player.sendSystemMessage(QuestMessageStyle.prefix(FerryDiscovery.text("expedition.delivery_held",mapTitle(key.stop()))));
                    refresh(player);
                }
                return false;
            }
            data.setTradeRouteFlag(claimKey(key,stage.layout()),false);
            state.searches.take(key,playerId);
            if (delivery==FerryWizard.MapDelivery.GIVEN)
                player.sendSystemMessage(QuestMessageStyle.prefix(dialogue(key.stop(),contact,true)));
            refresh(player);
            return delivery==FerryWizard.MapDelivery.GIVEN;
        }
        if (stage.phase()==Phase.BLOCKED || stage.searchEnded() || !supported(world)) {
            state.searches.take(key,playerId);
            if (!supported(world) || stage.phase()==Phase.BLOCKED)
                player.sendSystemMessage(QuestMessageStyle.prefix(FerryDiscovery.text("expedition.search_unavailable",mapTitle(key.stop()))));
            else
                player.sendSystemMessage(QuestMessageStyle.prefix(FerryDiscovery.text(searchEndDialogue(stage),mapTitle(key.stop()))));
            refresh(player);
        }
        return false;
    }

    private static String searchEndDialogue(FerryExpeditions.Stage stage) {
        return "expedition.search_ended";
    }

    private static void deliverPending(ServerLevel world,FerryExpeditions state,Queue queue) {
        var players=world.getServer().getPlayerList().getPlayers();
        if (players.isEmpty()) return;
        int first=Math.floorMod(queue.nextDelivery,players.size());
        for (int step=0;step<players.size();step++) {
            int index=(first+step)%players.size();
            var player=players.get(index);
            for (var key:state.searches.waiting(player.getUUID())) {
                if (state.searches.active(key) && supported(world)) continue;
                if (notifyResult(world,state,key,player,false)) {
                    queue.nextDelivery=index+1;
                    return;
                }
            }
        }
        queue.nextDelivery=first+1;
    }

    private static void refresh(ServerPlayer player) {
        QuestBookHelper.refreshQuestBook(player.level(),player);
        QuestTrackerService.refresh(player.level(),player);
    }

    private static void tick(ServerLevel world) {
        // Poll only the active sampler every tick. Keep chunk preparation and writes on their old cadence.
        if (world.getGameTime()%4!=0 && (QUEUES.get(world)==null || QUEUES.get(world).current==null
                || QUEUES.get(world).current.planning==null)) return;
        var state=FerryExpeditions.get(world.getServer());
        var queue=QUEUES.computeIfAbsent(world,ignored -> new Queue());
        if (world.getGameTime()%20==0) deliverPending(world,state,queue);
        var key=state.searches.next(world.getGameTime());
        if (key==null || !supported(world)) return;
        if (queue.current==null) queue.current=new Job(key,world.getGameTime());
        var job=queue.current;
        var route=state.route(job.request.route());
        if (route==null) {
            for (var player:state.searches.listeners(job.request).keySet()) state.searches.take(job.request,player);
            finish(world,queue,state);
            return;
        }
        var stage=route.at(job.request.stop());
        var quests=QuestState.get(world.getServer());
        for (var player:state.searches.listeners(job.request).keySet()) {
            if (!interested(state,job.request,quests.getPlayerData(player))) state.searches.take(job.request,player);
        }
        if (!state.searches.hasListeners(job.request) && stage.phase()!=Phase.WRITING) {
            if (job.planning!=null && !job.planning.isDone()) return;
            if (stage.phase()==Phase.RESERVED) state.reject(job.request.route(),job.request.stop(),stage.layout());
            finish(world,queue,state);
            return;
        }
        long started=queue.started.computeIfAbsent(job.request,k -> world.getGameTime());
        if (started>=0 && world.getGameTime()-started>=300) {
            queue.started.put(job.request,-1L);
            for (var id:state.searches.listeners(job.request).keySet()) {
                var player=world.getServer().getPlayerList().getPlayer(id);
                if (player!=null) FerryWizard.tell(player,"expedition.search_slow",mapTitle(job.request.stop()));
            }
        }
        switch (stage.phase()) {
            case DORMANT, READY, BLOCKED -> finish(world,queue,state);
            case SEARCHING -> search(world,queue,state,route,stage);
            case RESERVED -> prepare(world,queue,state,stage.layout());
            case WRITING -> {
                if (job.savingReservation==null) {
                    resumeVerification(world,queue,state,stage);
                } else if (world.getGameTime()-job.started>TIMEOUT && !job.savingReservation.isDone()) {
                    state.block(job.request.route(),job.request.stop(),stage.layout());
                    finish(world,queue,state);
                } else if (job.savingReservation.isDone()) {
                    var result=state.searches.hasListeners(job.request)
                            && !job.savingReservation.isCompletedExceptionally() && safe(world,job,true)
                            && terrainSafe(world,job) && stage.baseline()!=null && fingerprint(world,job.pieces)==stage.baseline()
                            ? write(world,job):WriteResult.RESTORED;
                    if (result==WriteResult.RESTORED) {
                        state.abandonUnwritten(job.request.route(),job.request.stop(),stage.layout());
                        release(world,job);
                        job.savingReservation=null;
                        job.emptyOnDisk=null;
                    } else {
                        if (result==WriteResult.PLACED && !completePlacement(world,state,job,stage.layout())) return;
                        if (result==WriteResult.UNCERTAIN) state.block(job.request.route(),job.request.stop(),stage.layout());
                        finish(world,queue,state);
                    }
                }
            }
        }
    }

    private static void search(ServerLevel world,Queue queue,FerryExpeditions state,FerryExpeditions.Route route,
                               FerryExpeditions.Stage stage) {
        var job=queue.current;
        long routeKey=job.request.route();
        var stop=job.request.stop();
        var centre=route.centre(stop);
        int cursor=stage.cursor();
        if (job.planning!=null) {
            if (!job.planning.isDone()) return;
            var result=job.planning.exceptionally(error -> {
                VillageQuest.LOGGER.warn("Expedition terrain sampling failed for {}",stop,error);
                return null;
            }).join();
            job.planning=null;
            if (result==null) {
                state.searches.defer(job.request,world.getGameTime()+300);
                endTurn(world,queue);
                return;
            }
            job.planningNanos+=result.nanos();
            job.attempts+=result.attempts();
            if (centre.equals(job.planningCentre)) {
                cursor+=result.attempts();
                if (result.layout()!=null) {
                    var layout=result.layout();
                    if (stop==Stop.VAULT && state.retiredVaultStash(routeKey))
                        layout=new Layout(layout.origin(),layout.companion(),layout.rotation(),0,0,Layout.VAULT_WITHOUT_STASH_REVISION);
                    state.reserve(routeKey,stop,cursor,layout);
                    return;
                }
                state.advanceSearch(routeKey,stop,cursor);
            }
        }
        if (cursor>=stage.searchLimit()) {
            if (state.widenSearch(routeKey,stop)) {
                if (cursor%RECOVERY_LIMIT==0)
                    VillageQuest.LOGGER.info("Expedition {} expanding survey around {} after {} candidates",stop,centre,cursor);
                state.searches.defer(job.request,world.getGameTime()+1);
                endTurn(world,queue);
            } else {
                // One bounded, persistent fallback survey. Preserve all placement safety checks.
                if (stage.surveyOrigin()==null) {
                    for (int direction : new int[]{1,-1,2,-2}) {
                        var alternate=centre.offset(Math.abs(direction)==1?direction*4096:0,0,
                                Math.abs(direction)==2?direction*2048:0);
                        if (world.getWorldBorder().isWithinBounds(alternate)
                                && state.relocateSearch(routeKey,stop,alternate)) {
                            for (var id:state.searches.listeners(job.request).keySet()) {
                                var player=world.getServer().getPlayerList().getPlayer(id);
                                if (player!=null) FerryWizard.tell(player,"expedition.search_terminal",mapTitle(stop));
                            }
                            state.searches.yield(job.request);
                            endTurn(world,queue);
                            return;
                        }
                    }
                }
                VillageQuest.LOGGER.info("Expedition search exhausted for {} from {} after {} candidates",stop,centre,cursor);
                finish(world,queue,state);
            }
        } else if (job.attempts>=CANDIDATES_PER_TURN || job.tickets>0) {
            state.searches.yield(job.request);
            endTurn(world,queue);
        } else {
            job.planningCentre=centre;
            job.planning=FerryTerrain.plan(world,centre,stop,cursor,
                    Math.min(CANDIDATES_PER_TURN-job.attempts,stage.searchLimit()-cursor));
        }
    }


    private static void prepare(ServerLevel world, Queue queue, FerryExpeditions state, Layout layout) {
        var job = queue.current;
        if (job.emptyOnDisk == null) {
            if (!initialize(world, job, layout) || job.chunks.stream().anyMatch(pos -> loaded(world, pos) || modified(world,pos))) {
                reject(world, state, job, layout);
                return;
            }
            var reads = job.chunks.stream().map(world.getChunkSource().chunkMap::read).toList();
            job.emptyOnDisk = CompletableFuture.allOf(reads.toArray(CompletableFuture[]::new))
                    .thenApply(ignored -> reads.stream().allMatch(read -> read.join().isEmpty()));
        }
        if (world.getGameTime() - job.started > TIMEOUT
                || job.emptyOnDisk.isDone() && !Boolean.TRUE.equals(job.emptyOnDisk.exceptionally(error -> false).join())) {
            reject(world, state, job, layout);
            return;
        }
        if (!job.emptyOnDisk.isDone()) return;
        int added = 0;
        for (var pos : job.chunks) {
            if (job.requested.contains(pos)) continue;
            if (loaded(world, pos) && !job.fresh.contains(pos)) {
                reject(world, state, job, layout);
                return;
            }
            job.requested.add(pos);
            world.getChunkSource().addTicketWithRadius(TICKET, pos, 0);
            job.tickets++;
            if (++added == 2) return;
        }
        if (job.chunks.stream().anyMatch(pos -> !loaded(world, pos))) return;
        if (!safe(world, job, true) || !terrainSafe(world,job) || job.request.stop() == Stop.CRYPT && layout.cryptRevision() != 0
                && !FerryTerrain.cryptCover(layout, pos -> world.getHeight(
                        Heightmap.Types.OCEAN_FLOOR, pos.getX(), pos.getZ()) - 1)) {
            reject(world, state, job, layout);
            return;
        }
        if (state.beginPlacement(job.request.route(), job.request.stop(), layout, fingerprint(world, job.pieces)))
            job.savingReservation = world.getDataStorage().scheduleSave();
    }

    private static void resumeVerification(ServerLevel world, Queue queue, FerryExpeditions state, FerryExpeditions.Stage stage) {
        var job = queue.current;
        var layout = stage.layout();
        if (job.pieces.isEmpty() && !initialize(world, job, layout)) {
            state.block(job.request.route(),job.request.stop(),layout);
            finish(world,queue,state);
            return;
        }
        if (world.getGameTime() - job.started > TIMEOUT) {
            state.block(job.request.route(),job.request.stop(),layout);
            finish(world,queue,state);
            return;
        }
        int added = 0;
        for (var pos : job.chunks) {
            if (loaded(world, pos) || !job.requested.add(pos)) continue;
            world.getChunkSource().addTicketWithRadius(TICKET, pos, 0);
            job.tickets++;
            if (++added == 2) return;
        }
        if (world.getGameTime()<job.saveRetryAt || job.chunks.stream().anyMatch(pos -> !loaded(world,pos))) return;
        if (job.pieces.stream().allMatch(piece -> matches(world, piece)) && connectedTerrain(world,job)) {
            if (!completePlacement(world,state,job,layout)) return;
        } else if (stage.baseline() != null && safe(world, job, false) && terrainSafe(world,job) && fingerprint(world, job.pieces) == stage.baseline()) {
            var result=state.searches.hasListeners(job.request)?write(world,job):WriteResult.RESTORED;
            if (result == WriteResult.PLACED && !completePlacement(world,state,job,layout)) return;
            if (result == WriteResult.RESTORED) state.abandonUnwritten(job.request.route(), job.request.stop(), layout);
            if (result == WriteResult.UNCERTAIN) state.block(job.request.route(), job.request.stop(), layout);
        } else {
            state.block(job.request.route(), job.request.stop(), layout);
        }
        if (state.route(job.request.route()).at(job.request.stop()).phase()==Phase.SEARCHING) {
            state.searches.yield(job.request);
            endTurn(world,queue);
        } else finish(world,queue,state);
    }

    private static boolean completePlacement(ServerLevel world,FerryExpeditions state,Job job,Layout layout) {
        // Keep the durable WRITING reservation until the chunks holding the template have been saved.
        try {
            world.getChunkSource().save(true);
            return state.complete(job.request.route(),job.request.stop(),layout);
        } catch (RuntimeException failure) {
            job.savingReservation=null;
            job.saveRetryAt=world.getGameTime()+200;
            VillageQuest.LOGGER.warn("Expedition chunk save needs recovery for {}",job.request.stop(),failure);
            return false;
        }
    }

    private static boolean initialize(ServerLevel world, Job job, Layout layout) {
        job.started = world.getGameTime();
        var settings = new StructurePlaceSettings().setRotation(layout.rotation()).setIgnoreEntities(true)
                .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
        var stop = job.request.stop();
        if (stop.legacy()) {
            var primary = piece(world, ferryTemplateRoot(layout) + (stop == Stop.CROSSING ? "ruin" : vaultTemplate(layout)), layout.origin(), settings);
            var secondary = piece(world, ferryTemplateRoot(layout) + (stop == Stop.CROSSING ? "inn" : "approach"), layout.companion(), settings);
            if (primary == null || secondary == null) return false;
            job.pieces = List.of(primary, secondary);
        } else {
            var primary = piece(world, authoredTemplate(stop,layout), layout.origin(), settings);
            if (primary == null) return false;
            job.pieces = List.of(primary);
        }
        job.floor=List.of();
        job.sky=List.of();
        job.approach=null;
        if (layout.structureRevision()>=Layout.EARTHWORK_STRUCTURE_REVISION) {
            if (stop==Stop.FORGE || stop==Stop.CASTLE || stop==Stop.WATCHTOWER || stop==Stop.MASTERWORK) {
                var structure=job.pieces.getFirst();
                int floorY=layout.origin().getY()+2;
                job.floor=FOUNDATION_FLOORS.stream()
                        .flatMap(block -> structure.template().filterBlocks(structure.origin(),structure.settings(),block).stream())
                        .map(StructureTemplate.StructureBlockInfo::pos).filter(pos -> pos.getY()==floorY).distinct().toList();
                var box=structure.bounds();
                var supported=new BoundingBox(box.minX(),Math.min(box.minY(),floorY-FOUNDATION_DEPTH-1),box.minZ(),
                        box.maxX(),box.maxY(),box.maxZ());
                job.pieces=List.of(new Piece(structure.template(),structure.origin(),structure.settings(),supported));
                var entrance=PhaseBAdventureDesign.puzzle(stop,layout).entry();
                job.approach=layout.origin().offset(new BlockPos(entrance.getX(),2,-1).rotate(layout.rotation()));
                job.approachHeight=floorY;
            } else if (stop==Stop.VAULT) {
                var stairs=job.pieces.getLast();
                int cap=stairs.bounds().maxY();
                job.sky=stairs.template().filterBlocks(stairs.origin(),stairs.settings(),Blocks.AIR).stream()
                        .map(StructureTemplate.StructureBlockInfo::pos).filter(pos -> pos.getY()==cap).toList();
                job.approach=layout.companion().offset(new BlockPos(19,24,-1).rotate(layout.rotation()));
                job.approachHeight=layout.companion().getY()+24;
            }
        }
        int volume=0;
        var chunks = new LinkedHashSet<ChunkPos>();
        for (var piece : job.pieces) {
            var box = piece.bounds();
            volume+=box.getXSpan()*box.getYSpan()*box.getZSpan();
            if (volume>MAX_SNAPSHOT_VOLUME) return false;
            if (world.isOutsideBuildHeight(box.minY()) || world.isOutsideBuildHeight(box.maxY())) return false;
            for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++)
                for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                    var pos = new ChunkPos(x, z);
                    if (!world.getWorldBorder().isWithinBounds(pos)) return false;
                    chunks.add(pos);
                }
        }
        if (job.approach!=null) {
            var entryChunk=new ChunkPos(job.approach.getX()>>4,job.approach.getZ()>>4);
            if (!world.getWorldBorder().isWithinBounds(entryChunk)) return false;
            chunks.add(entryChunk);
        }
        if (chunks.size() > MAX_CHUNKS) return false;
        job.chunks = chunks;
        return true;
    }

    static String ferryTemplateRoot(Layout layout) {
        return layout.structureRevision()>=Layout.EARTHWORK_STRUCTURE_REVISION?"ferry_road/v4/":"ferry_road/v3/";
    }

    private static String vaultTemplate(Layout layout) {
        return layout.structureRevision()==Layout.VAULT_WITHOUT_STASH_REVISION?"vault_without_stash":"vault";
    }

    static String authoredTemplate(Stop stop, Layout layout) {
        String template = stop.template;
        if (stop == Stop.FORGE) template=switch(layout.structureRevision()) {
            case 0 -> "royal_forge_unreleased_50";
            case Layout.COMPACT_FORGE_REVISION -> "royal_forge_compact";
            default -> template;
        };
        if (stop == Stop.CASTLE) template = switch (layout.castleRevision()) {
            case 0 -> "royal_castle_unreleased_41";
            case 1 -> "royal_castle_unreleased_42";
            case 2 -> "royal_castle_unreleased_47";
            case Layout.CURRENT_CASTLE_REVISION -> "royal_castle_terraced";
            default -> template;
        };
        if (stop == Stop.WATCHTOWER) template=switch(layout.structureRevision()) {
            case 0 -> "last_watch_unreleased_51";
            case Layout.EARTHWORK_STRUCTURE_REVISION -> "last_watch_supply";
            default -> template;
        };
        if (stop == Stop.CARGO) template = switch (layout.structureRevision()) {
            case 0 -> "lost_cargo_unreleased_57";
            case 1 -> "lost_cargo_unreleased_58";
            case Layout.EARTHWORK_STRUCTURE_REVISION -> "lost_cargo_supply";
            default -> template;
        };
        if (stop == Stop.MASTERWORK) template = switch (layout.structureRevision()) {
            case 0 -> "old_workshop_unreleased_58";
            case 1 -> "old_workshop_unreleased_59";
            case Layout.EARTHWORK_STRUCTURE_REVISION -> "old_workshop_supply";
            default -> template;
        };
        if (stop == Stop.CRYPT) template = switch (layout.cryptRevision()) {
            case 0 -> "royal_crypt_unreleased_48";
            case 1 -> "royal_crypt_unreleased_49";
            default -> layout.structureRevision()>=Layout.EARTHWORK_STRUCTURE_REVISION?"royal_crypt_supply":template;
        };
        return "forgotten_kingdom/" + template;
    }

    private static Piece piece(ServerLevel world, String name, BlockPos origin, StructurePlaceSettings settings) {
        return world.getStructureTemplateManager().get(FerrySites.id(name))
                .map(template -> new Piece(template, origin, settings, template.getBoundingBox(settings, origin))).orElse(null);
    }

    private static boolean safe(ServerLevel world, Job job, boolean requireFresh) {
        if (requireFresh && !job.fresh.containsAll(job.chunks)) return false;
        for (var pos : job.chunks) {
            var chunk = world.getChunkSource().getChunkNow(pos.x(), pos.z());
            if (chunk == null || modified(world,pos)
                    || chunk.getAllReferences().values().stream().anyMatch(refs -> !refs.isEmpty())
                    || chunk.getAllStarts().values().stream().anyMatch(start -> !start.getPieces().isEmpty())) return false;
            if (chunk.getBlockEntitiesPos().stream().anyMatch(point ->
                    job.pieces.stream().anyMatch(piece -> piece.bounds().isInside(point)))) return false;
        }
        for (var player : world.players()) {
            var point = player.blockPosition();
            for (var piece : job.pieces) if (piece.bounds().inflatedBy(12).isInside(point)) return false;
        }
        return true;
    }

    private static boolean terrainSafe(ServerLevel world,Job job) {
        job.foundations.clear();
        if (job.approach!=null) {
            int ground=world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    job.approach.getX(),job.approach.getZ())-1;
            var surface=job.approach.atY(ground);
            if (Math.abs(ground-job.approachHeight)>1 || !world.getFluidState(surface).isEmpty()
                    || !world.getBlockState(surface).isFaceSturdy(world,surface,Direction.UP)) return false;
        }
        for (var point:job.sky) {
            // Refuse forest canopy in the aperture instead of severing trees or writing beyond the template.
            if (world.getHeight(Heightmap.Types.MOTION_BLOCKING,point.getX(),point.getZ())>point.getY()+1) return false;
            for (int dy=0;dy<=18;dy++) {
                var state=world.getBlockState(point.below(dy));
                if (!state.getFluidState().isEmpty() || state.is(net.minecraft.tags.BlockTags.LOGS)
                        || state.is(net.minecraft.tags.BlockTags.LEAVES)) return false;
            }
        }
        for (var floor:job.floor) {
            boolean supported=false;
            for (int depth=1;depth<=FOUNDATION_DEPTH+1;depth++) {
                var point=floor.below(depth);
                var state=world.getBlockState(point);
                if (state.isFaceSturdy(world,point,Direction.UP)) {
                    supported=true;
                    break;
                }
                if (depth>FOUNDATION_DEPTH || !state.getFluidState().isEmpty() || !state.canBeReplaced()) return false;
                job.foundations.add(point);
                if (job.foundations.size()>MAX_FOUNDATION_BLOCKS) return false;
            }
            if (!supported) return false;
        }
        return true;
    }

    private static boolean connectedTerrain(ServerLevel world,Job job) {
        for (var point:job.sky) for (int down=0;down<12;down++) {
            var p=point.below(down);
            if (!world.getBlockState(p).getCollisionShape(world,p).isEmpty()) return false;
        }
        for (var point:job.floor) {
            var below=point.below();
            if (!world.getBlockState(below).isFaceSturdy(world,below,Direction.UP)) return false;
        }
        return true;
    }

    private static long fingerprint(ServerLevel world, List<Piece> pieces) {
        long hash = 0xcbf29ce484222325L;
        for (var piece : pieces) {
            var box = piece.bounds();
            for (var pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
                hash = (hash ^ Block.getId(world.getBlockState(pos))) * 0x100000001b3L;
        }
        return hash;
    }

    private static WriteResult write(ServerLevel world,Job job) {
        var pieces=job.pieces;
        var before = new LinkedHashMap<BlockPos, BlockState>();
        for (var piece : pieces) {
            var box = piece.bounds();
            for (var pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
                before.putIfAbsent(pos.immutable(), world.getBlockState(pos));
        }
        try {
            for (var point:job.foundations) {
                if (!world.setBlock(point,Blocks.ANDESITE.defaultBlockState(),WRITE_FLAGS))
                    throw new IllegalStateException("Expedition foundation placement failed");
            }
            for (var piece : pieces)
                if (!piece.template().placeInWorld(world, piece.origin(), piece.origin(), piece.settings().copy(),
                        world.getRandom(), WRITE_FLAGS)) throw new IllegalStateException("Expedition template placement failed");
            if (!connectedTerrain(world,job)) throw new IllegalStateException("Expedition terrain is disconnected");
            return WriteResult.PLACED;
        } catch (RuntimeException failure) {
            before.forEach((pos, block) -> world.setBlock(pos, block, WRITE_FLAGS));
            boolean restored = before.entrySet().stream().allMatch(entry -> world.getBlockState(entry.getKey()) == entry.getValue());
            VillageQuest.LOGGER.warn("Ferry expedition placement failed. Original terrain restored: {}", restored, failure);
            return restored ? WriteResult.RESTORED : WriteResult.UNCERTAIN;
        }
    }

    private static boolean matches(ServerLevel world, Piece piece) {
        // Only restart validation uses this anchored comparison. A match needs several template-specific materials.
        var samples = new ArrayList<StructureTemplate.StructureBlockInfo>();
        for (var block : List.of(net.minecraft.world.level.block.Blocks.MOSSY_STONE_BRICKS,
                net.minecraft.world.level.block.Blocks.CHISELED_TUFF, net.minecraft.world.level.block.Blocks.DARK_OAK_PLANKS,
                net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS, net.minecraft.world.level.block.Blocks.STONE_BRICK_STAIRS))
            samples.addAll(piece.template().filterBlocks(piece.origin(), piece.settings(), block));
        return samples.size() >= 12 && samples.stream().allMatch(info -> world.getBlockState(info.pos()).is(info.state().getBlock()));
    }

    /** A READY save records successful placement. Positive, loaded block evidence is needed to retire it. */
    static boolean lostPiece(ServerLevel world, Stop stop, Layout layout, FerryRuneAdventure.Room room) {
        var origin = room == FerryRuneAdventure.Room.INN ? layout.companion() : layout.origin();
        if (!world.hasChunkAt(origin)) return false;
        var name = stop == Stop.VAULT ? vaultTemplate(layout) : room == FerryRuneAdventure.Room.INN ? "inn" : "ruin";
        var settings = new StructurePlaceSettings().setRotation(layout.rotation()).setIgnoreEntities(true);
        var piece = piece(world, ferryTemplateRoot(layout) + name, origin, settings);
        if (piece == null) return false;
        return allWitnessesLost(witnesses(piece.template(), origin, settings), world::hasChunkAt,
                info -> world.getBlockState(info.pos()).is(info.state().getBlock()));
    }

    static boolean lostJourney(ServerLevel world, Stop stop, Layout layout) {
        var origin = layout.origin();
        if (stop.legacy() || !world.hasChunkAt(origin)) return false;
        var settings = new StructurePlaceSettings().setRotation(layout.rotation()).setIgnoreEntities(true);
        var piece = piece(world, authoredTemplate(stop,layout), origin, settings);
        return piece != null && allWitnessesLost(witnesses(piece.template(), origin, settings), world::hasChunkAt,
                info -> world.getBlockState(info.pos()).is(info.state().getBlock()));
    }

    static List<StructureTemplate.StructureBlockInfo> witnesses(StructureTemplate template, BlockPos origin,
                                                               StructurePlaceSettings settings) {
        var witnesses = new ArrayList<StructureTemplate.StructureBlockInfo>();
        for (var block : List.of(net.minecraft.world.level.block.Blocks.MOSSY_STONE_BRICKS,
                net.minecraft.world.level.block.Blocks.CHISELED_TUFF, net.minecraft.world.level.block.Blocks.DARK_OAK_PLANKS,
                net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS, net.minecraft.world.level.block.Blocks.STONE_BRICK_STAIRS,
                net.minecraft.world.level.block.Blocks.TUFF_BRICKS, net.minecraft.world.level.block.Blocks.POLISHED_ANDESITE,
                net.minecraft.world.level.block.Blocks.COBBLESTONE, net.minecraft.world.level.block.Blocks.DEEPSLATE_TILES)) {
            var candidates = template.filterBlocks(origin, settings, block);
            int count = Math.min(8, candidates.size());
            for (int i = 0; i < count; i++) witnesses.add(candidates.get(i * candidates.size() / count));
        }
        return witnesses;
    }

    static boolean allWitnessesLost(List<StructureTemplate.StructureBlockInfo> witnesses,
                                    java.util.function.Predicate<BlockPos> loaded,
                                    java.util.function.Predicate<StructureTemplate.StructureBlockInfo> stillPresent) {
        if (witnesses.size() < 12) return false;
        for (var witness : witnesses) {
            if (!loaded.test(witness.pos()) || stillPresent.test(witness)) return false;
        }
        return true;
    }

    private static boolean loaded(ServerLevel world, ChunkPos pos) {
        return world.getChunkSource().getChunkNow(pos.x(), pos.z()) != null;
    }

    private static void reject(ServerLevel world, FerryExpeditions state, Job job, Layout layout) {
        state.reject(job.request.route(), job.request.stop(), layout);
        release(world, job);
        job.emptyOnDisk = null;
    }

    private static boolean modified(ServerLevel world,ChunkPos pos) {
        return QuestState.get(world.getServer()).isTerrainModified(new BlockPos(pos.getMinBlockX(),0,pos.getMinBlockZ()),0);
    }

    private static void finish(ServerLevel world,Queue queue,FerryExpeditions state) {
        queue.started.remove(queue.current.request);
        state.searches.finish(queue.current.request);
        endTurn(world,queue);
    }

    private static void endTurn(ServerLevel world,Queue queue) {
        var job=queue.current;
        if (job.attempts>0 || job.tickets>0)
            VillageQuest.LOGGER.debug("Expedition {}: {} candidates, {} μs planning, {} chunk tickets, {} elapsed ticks",
                    job.request.stop(),job.attempts,job.planningNanos/1000,job.tickets,world.getGameTime()-job.turnStarted);
        release(world,job);
        queue.current=null;
    }
    private static void release(ServerLevel world, Job job) {
        for (var pos : job.requested) world.getChunkSource().removeTicketWithRadius(TICKET, pos, 0);
        job.requested.clear();
        job.fresh.clear();
    }
}
