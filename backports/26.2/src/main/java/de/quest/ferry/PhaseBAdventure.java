package de.quest.ferry;

import de.quest.data.PlayerQuestData;
import de.quest.data.PersonalResetReceipts;
import de.quest.data.QuestState;
import de.quest.ferry.FerryExpeditions.Stop;
import de.quest.ferry.PhaseBAdventureDesign.Anchor;
import de.quest.ferry.PhaseBAdventureDesign.Journey;
import de.quest.kingdom.CrownCompactsProgress;
import de.quest.kingdom.KingdomPersonRegistry.Role;
import de.quest.kingdom.LivingKingdomsState;
import de.quest.network.PhaseBNotebookPayload;
import de.quest.network.PhaseBNotebookPayload.Artwork;
import de.quest.network.RuneSightPayload;
import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import de.quest.quest.story.StoryArcType;
import de.quest.reward.StoryReward;
import de.quest.reward.StoryRewardService;
import de.quest.shrine.VillageBondLevel;
import de.quest.shrine.VillageBondService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public final class PhaseBAdventure {
    private static final String RESTORE = "phase_b.forge.contract";
    private static final String CONTRACT = PersonalResetReceipts.PREFIX + "phase_b.forge.site";
    private static final Map<Long, Long> FORGE_VISITS = new HashMap<>();

    private PhaseBAdventure() {}

    public static void install() {
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 200 != 0) return;
            var world = server.overworld();
            long now = world.getGameTime();
            FORGE_VISITS.values().removeIf(expiry -> expiry <= now);
            for (var player : world.players()) {
                var data = FerryWizard.data(world, player);
                var route = rebuildRoute(data);
                if (route == null || FORGE_VISITS.containsKey(route) || FORGE_VISITS.size() >= 32
                        || !data.hasTradeRouteFlag(PhaseBProgress.rebuildKey()) || !eligible(player)) continue;
                var layout = rebuiltSite(player);
                if (layout == null || !at(layout,forgeLocal(layout,new BlockPos(17,3,4),new BlockPos(12,3,4))).closerThan(player.blockPosition(), 42)
                        || world.getRandom().nextInt(16) != 0) continue;
                var feet = FerryWizard.safeSpot(world, at(layout,forgeLocal(layout,new BlockPos(17,3,4),new BlockPos(12,3,4))), 5, 12);
                if (feet == null) continue;
                var visitor = de.quest.registry.ModEntities.AMBIENT_ADVENTURER.create(world, net.minecraft.world.entity.EntitySpawnReason.EVENT);
                if (visitor == null) continue;
                visitor.initialize(false, Math.floorMod(route.hashCode(), 3));
                visitor.setCustomName(tr("forge_visitor"));
                visitor.setPos(feet.getX()+.5, feet.getY(), feet.getZ()+.5);
                if (world.noCollision(visitor, visitor.getBoundingBox()) && world.addFreshEntity(visitor))
                    FORGE_VISITS.put(route, now + 48_000);
            }
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> FORGE_VISITS.clear());
    }

    public static Component tr(String key, Object... args) {
        return Component.translatable("quest.village-quest.phase_b." + key, args);
    }

    public static boolean eligible(ServerPlayer player) {
        return StoryRewardService.canAct(player) && FerryWizard.eligible(player.level(), player);
    }

    private static boolean trained(PlayerQuestData data) { return new FerryAdventureProgress(data).completedLesson(); }

    public static boolean reportAvailable(ServerPlayer actor, PlayerQuestData data, Role role, UUID village) {
        return role==Role.LEADER && eligible(actor) && trained(data) && trusted(data,village)
                && topics(actor,data,role,village).stream().anyMatch(topic -> topic.id().equals("phase_report"));
    }

    public static boolean trusted(PlayerQuestData data, UUID village) {
        return VillageBondService.knownBondLevel(data, village).ordinal() >= VillageBondLevel.TRUSTED.ordinal();
    }

    private static boolean ferryFinished(PlayerQuestData data) {
        return !FerryRuneAdventure.ruling(data).isEmpty() || data.hasStoryCompleted(StoryArcType.FERRY_ROAD.id());
    }

    public record Topic(String id, Component title) {}

    public static List<Topic> topics(ServerPlayer player, PlayerQuestData data, Role role, UUID village) {
        if (!eligible(player) || !trained(data)) return List.of();
        var result = new ArrayList<Topic>();
        for (var journey : Journey.values()) {
            var progress = new PhaseBProgress(data, journey);
            if (progress.completed()) continue;
            if (journey == Journey.KINGDOM && progress.foundTreasure()) {
                if (role == Role.LEADER) {
                    if (trusted(data,village)) result.add(new Topic("phase_report",tr("report.open")));
                    else result.add(new Topic("phase_report_locked",tr("report.open").copy().withStyle(style ->
                            style.withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(tr("return_locked"))))));
                }
            } else if (role == contact(journey) || progress.route() != null && role == Role.INNKEEPER) {
                if (progress.route() == null && (!trusted(data,village) || journey == Journey.KINGDOM && !ferryFinished(data))) continue;
                var stop=progress.stop();
                if (stop!=null) {
                    var searches=FerryExpeditions.get(player.level().getServer()).searches;
                    var key=new FerrySearches.Key(progress.route(),stop);
                    if (searches.active(key) && searches.listeners(key).containsKey(player.getUUID())) continue;
                }
                Component label=tr("journey."+journey.id());
                if (stop!=null) {
                    var route=FerryExpeditions.get(player.level().getServer()).route(progress.route());
                    boolean received=route!=null && route.at(stop).destination()!=null
                            && FerryWizard.mapIssued(data,progress.route(),stop,route.at(stop).layout());
                    label=FerryDiscovery.text(received?"expedition.replace_map":"expedition.ask_map",FerryPlacement.mapTitle(stop));
                }
                result.add(new Topic("phase_trip_"+journey.id(),label));
            }
        }
        var main = new PhaseBProgress(data, Journey.KINGDOM);
        if (role == Role.BERA && main.completed() && !data.hasTradeRouteFlag(PhaseBProgress.rebuildKey()))
            result.add(new Topic("phase_rebuild", tr("rebuild_title")));
        if (role == Role.INNKEEPER && main.completed() && CrownCompactsProgress.kingdom(data) != null)
            result.add(new Topic("phase_share", tr("share")));
        return result;
    }

    private static Role contact(Journey journey) {
        return switch (journey) {
            case KINGDOM, CARGO -> Role.TARIN;
            case WATCH -> Role.INNKEEPER;
            case MASTER -> Role.BERA;
        };
    }

    private static FerrySearches.Contact mapContact(Role role) {
        return switch(role) {
            case INNKEEPER -> FerrySearches.Contact.INNKEEPER;
            case BERA -> FerrySearches.Contact.BERA;
            default -> FerrySearches.Contact.TARIN;
        };
    }

    static boolean wantsSite(PlayerQuestData data,long route,Stop stop) {
        if (stop==Stop.FORGE && data.hasTradeRouteFlag(RESTORE) && !data.hasTradeRouteFlag(PhaseBProgress.rebuildKey())
                && java.util.Objects.equals(rebuildRoute(data),route)) return true;
        for (var journey:Journey.values()) {
            var progress=new PhaseBProgress(data,journey);
            if (!progress.completed() && progress.stop()==stop && java.util.Objects.equals(progress.route(),route)) return true;
        }
        return false;
    }

    static void resumePendingMaps(ServerLevel world,ServerPlayer player,PlayerQuestData data) {
        for (var journey:Journey.values()) {
            var progress=new PhaseBProgress(data,journey);
            if (progress.route()!=null && progress.stop()!=null && !progress.completed())
                FerryPlacement.restoreReadyMap(world,player,data,progress.route(),progress.stop(),mapContact(contact(journey)));
        }
        Long rebuild=rebuildRoute(data);
        if (rebuild!=null && data.hasTradeRouteFlag(RESTORE) && !data.hasTradeRouteFlag(PhaseBProgress.rebuildKey()))
            FerryPlacement.restoreReadyMap(world,player,data,rebuild,Stop.FORGE,FerrySearches.Contact.BERA);
    }

    private static PhaseBProgress expedition(ServerLevel world, ServerPlayer actor, String id) {
        if (!id.startsWith("special:expedition_")) return null;
        for (var journey : Journey.values()) {
            if (id.equals("special:expedition_" + journey.id())) return new PhaseBProgress(FerryWizard.data(world,actor),journey);
        }
        return null;
    }

    public static boolean canAbandon(ServerLevel world, ServerPlayer actor, String id) {
        var expedition = expedition(world, actor, id);
        return expedition != null && expedition.canAbandon();
    }

    public static boolean abandon(ServerLevel world, ServerPlayer actor, String id) {
        var expedition = expedition(world, actor, id);
        if (expedition == null || !expedition.abandon()) return false;
        ExpeditionAnswerSessions.PHASE_B.disconnect(world,actor.getUUID());
        FerryPlacement.cancelStale(world,actor);
        FerryWizard.save(world);
        return true;
    }

    public static boolean discuss(ServerPlayer actor, Role role, UUID village, BlockPos arrival, String topic) {
        if (!eligible(actor)) return false;
        var world=actor.level();
        var data=FerryWizard.data(world,actor);
        if (topic.startsWith("phase_decide_")) {
            if (!reportAvailable(actor,data,role,village)) return false;
        } else if (topics(actor,data,role,village).stream().noneMatch(row -> row.id().equals(topic))) return false;
        if (topic.equals("phase_rebuild")) {
            data.setTradeRouteFlag(RESTORE,true);
            FerryWizard.save(world);
            actor.sendSystemMessage(tr("rebuild_offer"));
            return map(actor,Journey.KINGDOM,true,mapContact(role),true);
        }
        if (topic.equals("phase_share")) return share(actor,data);
        if (topic.startsWith("phase_decide_")) {
            String choice=topic.substring("phase_decide_".length());
            if (!new PhaseBProgress(data,Journey.KINGDOM).decide(choice)) return false;
            FerryWizard.save(world);
            StoryRewardService.awardAtTurnIn(actor,StoryReward.LAST_KINGS_CREST,StoryReward.ROYAL_RECORD);
            actor.sendSystemMessage(tr("ending." + choice));
            return true;
        }
        for (var journey : Journey.values()) {
            if (!topic.equals("phase_trip_" + journey.id())) continue;
            var progress = new PhaseBProgress(data,journey);
            if (progress.route()==null) {
                if (!FerryWizard.wearsCirclet(actor,data)) {
                    actor.sendSystemMessage(tr("equip"));
                    return true;
                }
                Long checkpoint = progress.checkpointRoute();
                long route = checkpoint == null ? shared(world,actor,new BlockPos(arrival.getX(),0,arrival.getZ()).asLong(),journey)
                        : checkpoint;
                if (progress.start(route)) {
                    FerryWizard.save(world);
                    actor.sendSystemMessage(tr("intro." + journey.id()));
                    if (journey == Journey.KINGDOM && CrownCompactsProgress.kingdom(data) != null)
                        actor.sendSystemMessage(tr("intro_crowned"));
                }
            }
            if (restoreNote(world,actor,data,progress)) return true;
            if (progress.route()!=null && progress.stop()!=null && trusted(data,village))
                FerryExpeditions.get(world.getServer()).relocateSearch(progress.route(),progress.stop(),arrival.atY(0));
            return map(actor,journey,false,mapContact(role),true);
        }
        return false;
    }

    private static long shared(ServerLevel world, ServerPlayer actor, long origin, Journey journey) {
        var routes = FerryExpeditions.get(world.getServer());
        var quests = QuestState.get(world.getServer());
        var members=new ArrayList<>(de.quest.party.QuestPartyService.snapshot(actor).members());
        members.sort(java.util.Comparator.comparing(de.quest.party.QuestPartyService.PartyMemberView::leader).reversed());
        for (var member : members) {
                var other = new PhaseBProgress(quests.getPlayerData(UUID.fromString(member.playerId())),journey).route();
                if (other != null && routes.route(other) != null) return other;
        }
        return routes.open(BlockPos.of(origin));
    }

    private static BlockPos at(FerryExpeditions.Layout layout, BlockPos local) {
        return layout.origin().offset(local.rotate(layout.rotation()));
    }

    private static boolean map(ServerPlayer actor, Journey journey, boolean rebuild) {
        return map(actor,journey,rebuild,mapContact(contact(journey)),false);
    }

    private static boolean map(ServerPlayer actor,Journey journey,boolean rebuild,FerrySearches.Contact contact,boolean speak) {
        var world=actor.level();
        var data=FerryWizard.data(world,actor);
        var progress=new PhaseBProgress(data,journey);
        Long key=rebuild ? rebuildRoute(data) : progress.route();
        Stop stop=rebuild ? Stop.FORGE : progress.stop();
        if (key==null || stop==null) return false;
        var state=FerryExpeditions.get(world.getServer());
        var route=state.route(key);
        if (route==null) return false;
        state.seek(key,stop);
        var stage=state.route(key).at(stop);
        if (speak && stage.destination()!=null && FerryWizard.mapIssued(data,key,stop,stage.layout()))
            return FerryWizard.replaceMap(world.getServer().overworld(),actor,key,stop,stage.layout());
        return FerryPlacement.request(world,actor,key,stop,contact,speak);
    }

    private record Reading(Journey journey, PhaseBProgress progress, PhaseBAdventureDesign.Puzzle puzzle,
                           FerryExpeditions.Layout layout, BlockPos point, net.minecraft.core.Direction face,
                           Anchor anchor, int index, RuneRecovery.Surface surface) {}

    private static Reading nearby(ServerLevel world, ServerPlayer actor, PlayerQuestData data, double range) {
        return nearby(world,actor,data,range,null,false);
    }

    private static Reading nearby(ServerLevel world,ServerPlayer actor,PlayerQuestData data,double range,
                                  BlockHitResult selected,boolean visibleOnly) {
        var sites=FerryExpeditions.get(world.getServer());
        Reading best=null;
        double nearest=range*range;
        for (var journey : Journey.values()) {
            var progress=new PhaseBProgress(data,journey);
            if (progress.stop()==null || progress.completed()) continue;
            var route=sites.route(progress.route());
            if (route==null) continue;
            var stage=route.at(progress.stop());
            if (stage.destination()==null) continue;
            var puzzle=PhaseBAdventureDesign.puzzle(progress.stop(),stage.layout());
            var anchors=progress.solved() ? List.of(puzzle.treasure()) : puzzle.anchors();
            for (int index=0; index<anchors.size(); index++) {
                if (!progress.solved() && !progress.needsClue(index)) continue;
                var anchor=anchors.get(index);
                var layout=stage.layout();
                var point=at(layout,anchor.position());
                double distance=point.distToCenterSqr(actor.getX(),actor.getY(),actor.getZ());
                if (distance>nearest || !world.hasChunkAt(point)) continue;
                var side=layout.rotation().rotate(anchor.face());
                if (selected!=null && (!point.equals(selected.getBlockPos()) || side!=selected.getDirection())) continue;
                var condition=condition(world,point,side,anchor);
                if (condition==RuneRecovery.Surface.UNKNOWN || visibleOnly && (condition!=RuneRecovery.Surface.USABLE
                        || !FerryRuneAdventure.visibleFace(world,actor,point,side))) continue;
                nearest=distance;
                best=new Reading(journey,progress,puzzle,layout,point,side,anchor,index,condition);
            }
        }
        return best;
    }

    static List<RuneSightPayload.Mark> marks(ServerLevel world, ServerPlayer actor, PlayerQuestData data) {
        if (!trained(data)) return List.of();
        var near=nearby(world,actor,data,14,null,true);
        if (near==null) near=nearby(world,actor,data,14);
        if (near==null) {
            if (world.getGameTime()%40==0) recheckKnownSites(world,actor,data);
            return List.of();
        }
        boolean trace=near.surface()==RuneRecovery.Surface.LOST && trace(world,actor,near);
        if (near.surface()!=RuneRecovery.Surface.USABLE && world.getGameTime()%40==0) {
            if (recheckKnownSites(world,actor,data)) return List.of();
            String key=proofKey(near.progress(),near.index());
            String proof=proof(near.progress(),near.layout(),near.index());
            if (!proof.equals(data.getTradeRouteString(key))) {
                data.setTradeRouteString(key,proof);
                FerryWizard.save(world);
                actor.sendSystemMessage(tr("damaged"));
            }
        }
        return near.surface()!=RuneRecovery.Surface.USABLE && !trace ? List.of() :
                List.of(new RuneSightPayload.Mark(near.point(),near.face(),near.anchor().symbol(),trace,true));
    }

    private static RuneRecovery.Surface condition(ServerLevel world, BlockPos point, net.minecraft.core.Direction side, Anchor anchor) {
        var front=point.relative(side);
        if (!world.hasChunkAt(point) || !world.hasChunkAt(front)) return RuneRecovery.Surface.UNKNOWN;
        if (!BuiltInRegistries.BLOCK.getKey(world.getBlockState(point).getBlock()).equals(Identifier.withDefaultNamespace(anchor.block())))
            return RuneRecovery.Surface.LOST;
        return world.getBlockState(front).isCollisionShapeFullBlock(world,front)
                ? RuneRecovery.Surface.BLOCKED : RuneRecovery.Surface.USABLE;
    }

    private static boolean recheckKnownSites(ServerLevel world,ServerPlayer actor,PlayerQuestData data) {
        var sites=FerryExpeditions.get(world.getServer());
        for (var journey:Journey.values()) {
            var progress=new PhaseBProgress(data,journey);
            var stop=progress.stop();
            if (stop==null || progress.completed()) continue;
            var route=sites.route(progress.route());
            if (route==null) continue;
            var stage=route.at(stop);
            var dest=stage.destination();
            if (dest==null || !dest.closerThan(actor.blockPosition(),92) || !FerryPlacement.lostJourney(world,stop,stage.layout())) continue;
            if (!sites.replaceLostSite(progress.route(),stop,stage.layout())) continue;
            FerryPlacement.request(world,actor,progress.route(),stop,mapContact(contact(journey)),false);
            FerryWizard.tell(actor,"expedition.replacement");
            return true;
        }
        return false;
    }

    private static String proofKey(PhaseBProgress progress,int index) {
        return progress.base()+"witness."+progress.step()+"."+progress.solved()+"."+index;
    }

    private static String proof(PhaseBProgress progress,FerryExpeditions.Layout layout,int index) {
        return RuneRecovery.witness(progress.route(),layout.origin().asLong(),layout.companion().asLong(),Integer.toString(index));
    }

    private static boolean restoreNote(ServerLevel world,ServerPlayer player,PlayerQuestData data,PhaseBProgress progress) {
        if (progress.stop()==null || !FerryWizard.wearsCirclet(player,data)) return false;
        var route=FerryExpeditions.get(world.getServer()).route(progress.route());
        if (route==null) return false;
        var stage=route.at(progress.stop());
        if (stage.destination()==null) return false;
        var puzzle=PhaseBAdventureDesign.puzzle(progress.stop(),stage.layout());
        for (int i=0;i<(progress.solved()?1:puzzle.anchors().size());i++) {
            if (!progress.solved() && !progress.needsClue(i)) continue;
            if (!proof(progress,stage.layout(),i).equals(data.getTradeRouteString(proofKey(progress,i)))) continue;
            var anchor=progress.solved()?puzzle.treasure():puzzle.anchors().get(i);
            var point=at(stage.layout(),anchor.position());
            if (condition(world,point,stage.layout().rotation().rotate(anchor.face()),anchor)==RuneRecovery.Surface.USABLE) continue;
            actorNote(world,player,data,progress,i);
            return true;
        }
        return false;
    }

    private static boolean trace(ServerLevel world,ServerPlayer player,Reading near) {
        var eye=player.getEyePosition();
        var centre=FerryRuneAdventure.traceCentre(near.point(),near.face());
        return FerryRuneAdventure.canReadTrace(eye,centre,near.face(),player.getLookAngle(), Math.min(5,player.blockInteractionRange()))
                && world.clip(new ClipContext(eye,centre,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player)).getType()==HitResult.Type.MISS;
    }

    public static boolean inspect(ServerLevel world,ServerPlayer actor,BlockHitResult clicked) {
        if (!eligible(actor)) return false;
        var data=FerryWizard.data(world,actor);
        if (!FerryWizard.wearsCirclet(actor,data)) return rebuild(world,actor,data,clicked);
        var near=nearby(world,actor,data,7,clicked,false);
        if (near==null || near.surface()!=RuneRecovery.Surface.USABLE || !near.point().equals(clicked.getBlockPos()) || near.face()!=clicked.getDirection())
            return rebuild(world,actor,data,clicked);
        var ray=FerryDiscovery.trace(world,actor,Math.min(5,actor.blockInteractionRange()));
        if (ray.getType()!=HitResult.Type.BLOCK || !ray.getBlockPos().equals(near.point()) || ray.getDirection()!=near.face()) return false;
        actorNote(world,actor,data,near.progress(),near.index());
        var p=near.point();
        world.sendParticles(actor,ParticleTypes.SOUL_FIRE_FLAME,false,false,p.getX()+.5,p.getY()+.5,p.getZ()+.5,5,.18,.16,.18,.015);
        return true;
    }

    private static void actorNote(ServerLevel world,ServerPlayer actor,PlayerQuestData data,PhaseBProgress progress,int index) {
        String note = progress.stop()==null ? "" : PhaseBAdventureDesign.id(progress.stop());
        boolean treasure=progress.solved();
        if (!(treasure ? progress.treasure() : progress.observe(index))) return;
        if (treasure && note.equals("crypt")) {
            data.setTradeRouteString(CONTRACT,Long.toString(progress.route()));
        }
        boolean finished = treasure && progress.completed();
        if (finished && note.equals(PhaseBAdventureDesign.id(Stop.MASTERWORK)))
            StoryRewardService.recordCompletionBonus(data,StoryReward.MASTER_WORK_PAY);
        FerryWizard.save(world);
        if (finished) deliverJourney(actor, progress);
        if (treasure && finished && note.equals("cargo")) {
            boolean mark=StoryRewardService.received(actor,StoryReward.CARGO_MARK);
            boolean paid=StoryRewardService.received(actor,StoryReward.CARGO_PAY);
            actor.sendSystemMessage(tr(mark ? (paid ? "treasure.cargo" : "treasure.cargo_pay")
                    : (paid ? "treasure.cargo_mark" : "treasure.cargo_pending")));
        } else actor.sendSystemMessage(tr(treasure?"treasure."+note:"clue."+note+"."+index));
    }

    public static int open(ServerPlayer actor) {
        if (!eligible(actor) || !ServerPlayNetworking.canSend(actor, PhaseBNotebookPayload.ID)) return 0;
        for(var journey:Journey.values()) {
            var progress=new PhaseBProgress(FerryWizard.data(actor.level(),actor),journey);
            if (progress.route()!=null && !progress.completed()) {
                show(actor,journey,0);
                return 1;
            }
        }
        actor.sendSystemMessage(tr("no_active"));
        return 0;
    }

    public static int open(ServerPlayer actor,int index) {
        if (!eligible(actor) || index<0 || index>=Journey.values().length) return 0;
        var journey=Journey.values()[index];
        var progress=new PhaseBProgress(FerryWizard.data(actor.level(),actor),journey);
        if (progress.route()==null || progress.completed()) return 0;
        show(actor,journey,0);
        return 1;
    }

    public static void action(ServerPlayer actor, PhaseBNotebookPayload.Action choice) {
        if (!eligible(actor) || choice.journey()<0 || choice.journey()>=Journey.values().length) return;
        var journey=Journey.values()[choice.journey()];
        var world=actor.level();
        var data=FerryWizard.data(world,actor);
        var progress=new PhaseBProgress(data,journey);
        if (progress.route()==null || progress.completed()) return;
        int feedback=0;
        if (choice.operation()==PhaseBNotebookPayload.Action.MAP) {
            map(actor,journey,false,mapContact(contact(journey)),true);
        } else if (choice.operation()==PhaseBNotebookPayload.Action.TRACE) {
            var near=nearby(world,actor,data,7);
            if (!FerryWizard.wearsCirclet(actor,data)) feedback=3;
            else if (near!=null && near.journey()==journey
                    && near.surface()==RuneRecovery.Surface.LOST && trace(world,actor,near)) {
                actorNote(world,actor,data,near.progress(),near.index());
                feedback=1;
            } else feedback=5;
        } else if (choice.operation()==PhaseBNotebookPayload.Action.SOLVE) {
            if (!ExpeditionAnswerSessions.PHASE_B.consume(actor, choice.session(), progress.route(),
                    journey.ordinal()*32+progress.step())) return;
            var route=FerryExpeditions.get(world.getServer()).route(progress.route());
            var stop=progress.stop();
            var stage=stop==null || route==null ? null : route.at(stop);
            if (!FerryWizard.wearsCirclet(actor,data)) feedback=3;
            else if (stage==null || stage.destination()==null) feedback=9;
            else if (!stage.destination().closerThan(actor.blockPosition(),90)) feedback=4;
            else if (progress.needsRecheck()) feedback=8;
            else if ((progress.notes() & PhaseBAdventureDesign.puzzle(stop).allNotes())
                    !=PhaseBAdventureDesign.puzzle(stop).allNotes()) feedback=7;
            else if (progress.answer(choice.order())) {
                FerryWizard.save(world);
                var next=progress.stop();
                var nextStage=next==null ? null : route.at(next);
                if (progress.completed()) deliverJourney(actor, progress);
                if (next!=null && next!=stop) {
                    if (nextStage.destination()!=null) actor.sendSystemMessage(tr("solved.ready"));
                    map(actor,journey,false);
                } else actor.sendSystemMessage(tr("solved."+PhaseBAdventureDesign.id(stop)));
                show(actor,journey,10,choice.session());
                return;
            } else {
                if (progress.needsRecheck()) FerryWizard.save(world);
                feedback=stop==Stop.CARGO ? 6 : 2;
            }
        }
        show(actor,journey,feedback);
    }

    private static void show(ServerPlayer actor,Journey journey,int feedback) {
        show(actor,journey,feedback,null);
    }

    private static void show(ServerPlayer actor,Journey journey,int feedback,UUID response) {
        if (!ServerPlayNetworking.canSend(actor,PhaseBNotebookPayload.ID)) return;
        var data=FerryWizard.data(actor.level(),actor);
        var progress=new PhaseBProgress(data,journey);
        var stop=progress.stop();
        var lines=new ArrayList<Component>();
        var pieces=List.<Component>of();
        var slots=0;
        boolean chart=stop!=null;
        var art = switch (journey) {
            case KINGDOM -> Artwork.KINGDOM_INTRO;
            case WATCH -> Artwork.WATCHTOWER;
            case CARGO -> Artwork.CARGO;
            case MASTER -> Artwork.MASTERWORK;
        };
        if (stop!=null) {
            String id=PhaseBAdventureDesign.id(stop);
            art = Artwork.valueOf(stop.name());
            lines.add(tr("chapter."+id).copy().withStyle(net.minecraft.ChatFormatting.GOLD));
            lines.add(tr("prompt."+id));
            var puzzle=PhaseBAdventureDesign.puzzle(stop);
            for(int i=0;i<puzzle.anchors().size();i++)
                if (progress.found(i)) lines.add(tr("clue."+id+"."+i));
            if (progress.solved()) lines.add(tr("cache."+journey.id()));
            else if (progress.needsRecheck()) lines.add(tr("recheck"));
            else if ((progress.notes() & puzzle.allNotes()) == puzzle.allNotes()) {
                pieces=puzzle.pieces().stream().map(key -> tr("piece."+key)).map(Component.class::cast).toList();
                slots=puzzle.solution().size();
            }
        } else if(progress.completed() || progress.foundTreasure()) {
            if (journey==Journey.KINGDOM)
                art = data.hasTradeRouteFlag(PhaseBProgress.rebuildKey()) ? Artwork.REBUILD : Artwork.KINGDOM_LEGACY;
            if (journey==Journey.KINGDOM) lines.add(tr("chapter.legacy"));
            lines.add(tr(progress.completed()?"chronicle."+journey.id():"return"));
            if(!progress.ruling().isEmpty()) lines.add(tr("ending."+progress.ruling()));
            if(journey==Journey.KINGDOM && data.hasTradeRouteFlag(PhaseBProgress.rebuildKey())) lines.add(tr("rebuilt"));
        } else {
            if (journey==Journey.KINGDOM) lines.add(tr("chapter.intro"));
            lines.add(tr("start."+journey.id()));
        }
        if(journey==Journey.KINGDOM && FerryRuneAdventure.earnedTreasure(data)) {
            lines.add(tr("ferry_memory"));
            if(FerryRuneAdventure.earnedCountermap(data)) lines.add(tr("ferry_map_memory"));
        }
        ServerPlayNetworking.send(actor,new PhaseBNotebookPayload(journey.ordinal(),tr("journey."+journey.id()),
                lines,pieces,slots,chart,feedback,art,
                response!=null ? response : ExpeditionAnswerSessions.PHASE_B.issue(actor,progress.route(),journey.ordinal()*32+progress.step())));
    }

    public static List<JournalActiveQuest> journal(ServerPlayer actor,PlayerQuestData data) {
        if (!trained(data) && !ferryFinished(data)) return List.of();
        var entries=new ArrayList<JournalActiveQuest>();
        for(var journey:Journey.values()) {
            var progress=new PhaseBProgress(data,journey);
            if (progress.route()==null || progress.completed()) continue;
            var details=new ArrayList<Component>();
            var stop=progress.stop();
            Component objective=tr("return");
            if (stop==null && journey==Journey.KINGDOM && VillageBondService.knownVillages(
                    actor.level().getServer().overworld(),actor.getUUID()).stream().noneMatch(v ->
                    v.level().ordinal()>=VillageBondLevel.TRUSTED.ordinal())) {
                objective=tr("return_no_trust");
                details.add(tr("trust_detail"));
            } else if (stop==null && journey==Journey.KINGDOM) details.add(tr("chapter.legacy"));
            if (stop!=null) {
                String id=PhaseBAdventureDesign.id(stop);
                var puzzle=PhaseBAdventureDesign.puzzle(stop);
                details.add(tr("chapter."+id));
                if (progress.solved()) objective=tr("cache."+journey.id());
                else if (progress.needsRecheck()) objective=tr("recheck");
                else if ((progress.notes() & puzzle.allNotes()) == puzzle.allNotes()) objective=tr("tracker.answer");
                else objective=tr("tracker.read",Integer.bitCount(progress.notes()),puzzle.anchors().size());
                var mapGoal=FerryPlacement.mapObjective(actor.level(),data,progress.route(),stop);
                if (mapGoal!=null) objective=mapGoal;
                details.add(tr("prompt."+id));
                for(int i=0;i<puzzle.anchors().size();i++) if (progress.found(i)) details.add(tr("clue."+id+"."+i));
            }
            entries.add(new JournalActiveQuest(new TrackerEntry("special:expedition_"+journey.id(),"special",
                    tr("journey."+journey.id()),objective),details,
                    de.quest.network.Payloads.JournalActionPayload.ACTION_EXPEDITION_FIRST+journey.ordinal()));
        }
        return List.copyOf(entries);
    }

    public static List<de.quest.network.JournalArchivePayload.Entry> archive(PlayerQuestData data) {
        var entries=new ArrayList<de.quest.network.JournalArchivePayload.Entry>();
        for (var journey:Journey.values()) if (new PhaseBProgress(data,journey).completed())
            entries.add(new de.quest.network.JournalArchivePayload.Entry("special:expedition_"+journey.id(),tr("journey."+journey.id())));
        if (data.hasTradeRouteFlag(PhaseBProgress.rebuildKey()))
            entries.add(new de.quest.network.JournalArchivePayload.Entry("special:royal_forge_rebuild", tr("rebuild_title")));
        return List.copyOf(entries);
    }

    public static List<de.quest.network.JourneyPayload.Node> journey(ServerPlayer player, PlayerQuestData data,
            java.util.Map<String, JournalActiveQuest> quests) {
        var path = de.quest.network.JourneyPayload.Path.EXPLORER;
        var entries = new ArrayList<de.quest.network.JourneyPayload.Node>();
        boolean knowsRunes = trained(data);
        var contacts = knowsRunes && eligible(player) ? nearbyContacts(player, data, true) : java.util.Set.<Role>of();
        for (var route : Journey.values()) {
            var progress = new PhaseBProgress(data, route);
            var title = tr("journey." + route.id());
            String id = "special:expedition_" + route.id();
            String milestone = "explorer:expedition:" + route.ordinal();
            var running = quests.get(id);
            if (progress.completed()) {
                entries.add(new de.quest.network.JourneyPayload.Node(path, de.quest.network.JourneyPayload.Status.COMPLETED,
                        title, Component.empty()).identified(milestone).archived(id));
            } else if (running != null) {
                var status = progress.foundTreasure() ? de.quest.network.JourneyPayload.Status.READY
                        : de.quest.network.JourneyPayload.Status.ACTIVE;
                entries.add(new de.quest.network.JourneyPayload.Node(path, status,
                        title, running.entry().shortObjective(), id, -1).identified(milestone));
            } else if (!knowsRunes) {
                entries.add(new de.quest.network.JourneyPayload.Node(path, de.quest.network.JourneyPayload.Status.UNKNOWN,
                        de.quest.quest.JourneyView.text("unknown"), de.quest.quest.JourneyView.text("expedition_runes")).identified(milestone));
            } else if (route == Journey.KINGDOM && !ferryFinished(data)) {
                entries.add(new de.quest.network.JourneyPayload.Node(path, de.quest.network.JourneyPayload.Status.LOCKED,
                        title, de.quest.quest.JourneyView.text("complete_story", FerryDiscovery.text("title"))).identified(milestone));
            } else {
                var hint = de.quest.quest.JourneyView.text("expedition_contact", de.quest.quest.JourneyView.text(
                        "contact." + contact(route).name().toLowerCase(java.util.Locale.ROOT)));
                entries.add(new de.quest.network.JourneyPayload.Node(path,
                        contacts.contains(contact(route)) ? de.quest.network.JourneyPayload.Status.AVAILABLE
                                : de.quest.network.JourneyPayload.Status.LOCKED, title, hint).identified(milestone));
            }
        }
        var main = new PhaseBProgress(data, Journey.KINGDOM);
        boolean rebuilt = data.hasTradeRouteFlag(PhaseBProgress.rebuildKey());
        boolean canDiscussRebuild = main.completed() && knowsRunes && eligible(player)
                && (contacts.contains(Role.BERA) || nearbyContacts(player, data, false).contains(Role.BERA));
        var rebuildStatus = rebuilt ? de.quest.network.JourneyPayload.Status.COMPLETED
                : data.hasTradeRouteFlag(RESTORE) ? de.quest.network.JourneyPayload.Status.ACTIVE
                : canDiscussRebuild ? de.quest.network.JourneyPayload.Status.AVAILABLE
                : main.completed() ? de.quest.network.JourneyPayload.Status.LOCKED : de.quest.network.JourneyPayload.Status.UNKNOWN;
        var rebuildTitle = main.completed() || rebuilt ? tr("rebuild_title") : de.quest.quest.JourneyView.text("unknown");
        Component rebuildHint = switch (rebuildStatus) {
            case COMPLETED -> tr("rebuilt");
            case ACTIVE -> tr("rebuild_offer");
            case AVAILABLE, LOCKED -> de.quest.quest.JourneyView.text("guest_contact",
                    de.quest.quest.JourneyView.text("contact.bera"));
            default -> de.quest.quest.JourneyView.text("expedition_runes");
        };
        var rebuild = new de.quest.network.JourneyPayload.Node(path, rebuildStatus, rebuildTitle, rebuildHint)
                .identified("explorer:expedition:forge");
        if (rebuildStatus == de.quest.network.JourneyPayload.Status.COMPLETED)
            rebuild = rebuild.archived("special:royal_forge_rebuild");
        entries.add(rebuild);
        return List.copyOf(entries);
    }

    public static void journeyOffers(ServerPlayer player, PlayerQuestData data,
                                      List<de.quest.quest.JourneyOpportunityNotifier.Offer> offers) {
        if (!trained(data)) return;
        var world = player.level().getServer().overworld();
        boolean trusted = VillageBondService.knownVillages(world, player.getUUID()).stream()
                .anyMatch(village -> village.level().ordinal() >= VillageBondLevel.TRUSTED.ordinal());
        boolean canAct = eligible(player);
        var contacts = canAct ? nearbyContacts(player, data, true) : java.util.Set.<Role>of();
        for (var route : Journey.values()) {
            var progress = new PhaseBProgress(data, route);
            boolean started = progress.route() != null || progress.completed();
            boolean unlocked = (trusted || contacts.contains(contact(route))) && (route != Journey.KINGDOM || ferryFinished(data));
            if (started || unlocked) {
                var role = contact(route).name().toLowerCase(java.util.Locale.ROOT);
                offers.add(new de.quest.quest.JourneyOpportunityNotifier.Offer("expedition." + route.id(),
                        tr("journey." + route.id()), de.quest.quest.JourneyView.text("expedition_contact",
                        de.quest.quest.JourneyView.text("contact." + role)), true, !started && unlocked && contacts.contains(contact(route))));
            }
        }
        var kingdom = new PhaseBProgress(data, Journey.KINGDOM);
        boolean canDiscussRebuild = kingdom.completed() && canAct
                && (contacts.contains(Role.BERA) || nearbyContacts(player, data, false).contains(Role.BERA));
        if (kingdom.completed()) offers.add(new de.quest.quest.JourneyOpportunityNotifier.Offer("expedition.rebuild",
                tr("rebuild_title"), de.quest.quest.JourneyView.text("guest_contact", de.quest.quest.JourneyView.text("contact.bera")),
                true, canDiscussRebuild && !data.hasTradeRouteFlag(RESTORE) && !data.hasTradeRouteFlag(PhaseBProgress.rebuildKey())));
    }

    private static java.util.Set<Role> nearbyContacts(ServerPlayer player, PlayerQuestData data, boolean needTrust) {
        var world = player.level();
        var roles = java.util.EnumSet.noneOf(Role.class);
        for (var npc : world.getEntitiesOfClass(de.quest.entity.KingdomNpcEntity.class, player.getBoundingBox().inflate(6))) {
            var person = de.quest.kingdom.KingdomNpcService.available(world, npc).orElse(null);
            if (de.quest.kingdom.LocalStoryConversations.local(world, player, npc, person)
                    && (!needTrust || trusted(data, person.village()))) roles.add(person.role());
        }
        return roles;
    }

    private static void deliverJourney(ServerPlayer actor, PhaseBProgress progress) {
        switch (progress.journey()) {
            case WATCH -> StoryRewardService.awardAtTurnIn(actor, StoryReward.LAST_WATCH_LANTERN, StoryReward.WATCH_BANNER);
            case CARGO -> StoryRewardService.awardAtTurnIn(actor, StoryReward.CARGO_MARK, StoryReward.CARGO_PAY);
            case MASTER -> StoryRewardService.awardAtTurnIn(actor, StoryReward.MASTERPIECE, StoryReward.MASTER_WORK_PAY);
            case KINGDOM -> { } // The royal relic and record follow the existing NPC hand-in.
        }
    }

    public static boolean royalReportFiled(PlayerQuestData data) {
        return new PhaseBProgress(data,Journey.KINGDOM).completed();
    }

    public static String reward(PlayerQuestData data, StoryReward reward) {
        var main=new PhaseBProgress(data,Journey.KINGDOM);
        return switch (reward) {
            case LAST_KINGS_CREST, ROYAL_RECORD -> main.foundTreasure()?"last_oath":"";
            case LAST_WATCH_LANTERN, WATCH_BANNER -> new PhaseBProgress(data,Journey.WATCH).completed()?"last_watch":"";
            case CARGO_MARK, CARGO_PAY -> new PhaseBProgress(data,Journey.CARGO).completed()?"lost_cargo":"";
            case MASTERPIECE -> new PhaseBProgress(data,Journey.MASTER).completed()?"master_work":"";
            case FORGE_MASTER_PLAQUE -> data.hasTradeRouteFlag(PhaseBProgress.rebuildKey())?"forge":"";
            default -> "";
        };
    }

    private static Long rebuildRoute(PlayerQuestData data) {
        try {return Long.valueOf(data.getTradeRouteString(CONTRACT));}
        catch(NumberFormatException invalid) { return null; }
    }

    private static boolean rebuild(ServerLevel world,ServerPlayer actor,PlayerQuestData data,BlockHitResult clicked) {
        if (!data.hasTradeRouteFlag(RESTORE) || data.hasTradeRouteFlag(PhaseBProgress.rebuildKey())
                || !actor.getMainHandItem().is(de.quest.registry.ModItems.storyReward(StoryReward.MASTER_BUILDER_HAMMER))
                || StoryRewardService.displayCopy(actor,StoryReward.MASTER_BUILDER_HAMMER,actor.getMainHandItem()).isEmpty()) return false;
        var key=rebuildRoute(data);
        var route=key==null?null:FerryExpeditions.get(world.getServer()).route(key);
        if (route==null || route.at(Stop.FORGE).destination()==null) return false;
        var layout=route.at(Stop.FORGE).layout();
        var bench=at(layout,PhaseBAdventureDesign.puzzle(Stop.FORGE,layout).anchors().get(2).position());
        if (!bench.closerThan(clicked.getBlockPos(),5)) return false;
        if (!verifiedForge(world,layout)) {
            actor.sendSystemMessage(tr("rebuild_missing"));
            return true;
        }
        data.setTradeRouteFlag(PhaseBProgress.rebuildKey(),true);
        FerryWizard.save(world);
        StoryRewardService.awardAtTurnIn(actor, StoryReward.FORGE_MASTER_PLAQUE);
        actor.sendSystemMessage(tr("rebuilt"));
        forgeShop(actor, "");
        return true;
    }

    private static BlockPos forgeLocal(FerryExpeditions.Layout layout,BlockPos legacy,BlockPos compact) {
        return layout.structureRevision()==FerryExpeditions.Layout.COMPACT_FORGE_REVISION?compact:legacy;
    }

    private static boolean verifiedForge(ServerLevel world,FerryExpeditions.Layout layout) {
        var bench=at(layout,PhaseBAdventureDesign.puzzle(Stop.FORGE,layout).anchors().get(2).position());
        var anvil=at(layout,PhaseBAdventureDesign.puzzle(Stop.FORGE,layout).anchors().getFirst().position());
        var hearth=at(layout,forgeLocal(layout,new BlockPos(16,4,18),new BlockPos(8,3,16)));
        if (!world.hasChunkAt(bench) || !world.hasChunkAt(anvil) || !world.hasChunkAt(hearth)
                || !world.getBlockState(bench).is(Blocks.CRAFTING_TABLE)
                || !world.getBlockState(anvil).is(net.minecraft.tags.BlockTags.ANVIL)
                || !(world.getBlockState(hearth).getBlock() instanceof net.minecraft.world.level.block.AbstractFurnaceBlock)) return false;
        boolean compact=layout.structureRevision()==FerryExpeditions.Layout.COMPACT_FORGE_REVISION;
        for(int z=compact?8:17;z<=(compact?10:19);z++) for(int x=compact?5:22;x<=(compact?8:25);x++) {
            var top=at(layout,new BlockPos(x,compact?13:17,z));
            if (!world.hasChunkAt(top)) return false;
            boolean sheltered = false;
            for (int drop = 0; drop <= 6; drop++) {
                var pos = top.below(drop);
                var roof=world.getBlockState(pos);
                if (compact ? !roof.getCollisionShape(world,pos).isEmpty()
                        : roof.isFaceSturdy(world,pos,net.minecraft.core.Direction.UP)) sheltered=true;
            }
            if (!sheltered) return false;
        }
        for(int z=2;z<=6;z++) {
            var path=at(layout,new BlockPos(compact?13:17,3,z));
            if (!world.hasChunkAt(path) || !world.getBlockState(path).getCollisionShape(world,path).isEmpty()
                    || !world.getBlockState(path.above()).getCollisionShape(world,path.above()).isEmpty()
                    || !world.getBlockState(path.below()).isFaceSturdy(world,path.below(),net.minecraft.core.Direction.UP)) return false;
        }
        return true;
    }

    private static FerryExpeditions.Layout rebuiltSite(ServerPlayer actor) {
        var world = actor.level();
        var key = rebuildRoute(FerryWizard.data(world,actor));
        var route = key == null ? null : FerryExpeditions.get(world.getServer()).route(key);
        if (route == null || route.at(Stop.FORGE).destination() == null) return null;
        var layout = route.at(Stop.FORGE).layout();
        var bench = at(layout,PhaseBAdventureDesign.puzzle(Stop.FORGE,layout).anchors().get(2).position());
        return bench.closerThan(actor.blockPosition(),44) && verifiedForge(world,layout) ? layout : null;
    }

    public static int forgeShop(ServerPlayer actor,String requested) {
        if (!eligible(actor)) return 0;
        var world = actor.level();
        var data = FerryWizard.data(world, actor);
        var layout = data.hasTradeRouteFlag(PhaseBProgress.rebuildKey()) ? rebuiltSite(actor) : null;
        if (layout == null || !at(layout,PhaseBAdventureDesign.puzzle(Stop.FORGE,layout).anchors().get(2).position()).closerThan(actor.blockPosition(),8)) {
            actor.sendSystemMessage(tr("forge_shop_access"));
            return 0;
        }
        var lanterns = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LANTERN,4);
        var rails = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.RAIL,16);
        if (requested.isEmpty()) {
            for (var row : List.of("lanterns","rails")) {
                var pack = row.equals("lanterns") ? lanterns : rails;
                int price = row.equals("lanterns") ? 6 : 8;
                actor.sendSystemMessage(tr("forge_offer",pack.getCount(),pack.getHoverName(),
                        de.quest.economy.CurrencyService.formatBalance(price)).copy().withStyle(style -> style
                        .withColor(net.minecraft.ChatFormatting.GOLD).withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/vq royal_forge " + row))));
            }
            return 1;
        }
        if (!requested.equals("lanterns") && !requested.equals("rails")) return 0;
        boolean lights = requested.equals("lanterns");
        if (!de.quest.reward.VanillaRewardService.enqueuePurchase(world,actor,List.of(lights ? lanterns : rails),lights ? 6 : 8)) {
            actor.sendSystemMessage(tr("forge_shop_denied"));
            return 0;
        }
        actor.sendSystemMessage(tr("forge_shop_sold"));
        return 1;
    }

    private static boolean share(ServerPlayer actor, PlayerQuestData data) {
        var state=LivingKingdomsState.get(actor.level().getServer());
        var realm=CrownCompactsProgress.kingdom(data);
        String choice=new PhaseBProgress(data,Journey.KINGDOM).ruling();
        if (realm == null || choice.isEmpty() || !state.compacts().kingdom(realm)
                .filter(k -> k.members().stream().anyMatch(v -> state.canManageVillage(actor.getUUID(),v))).isPresent()) return false;
        FerryExpeditions.get(actor.level().getServer()).share(realm,choice);
        actor.sendSystemMessage(tr("shared"));
        return true;
    }

    public static Component sharedEntry(ServerLevel world, UUID realm) {
        var choice=FerryExpeditions.get(world.getServer()).shared(realm);
        return choice.isEmpty()?Component.empty():tr("ending."+choice);
    }
}
