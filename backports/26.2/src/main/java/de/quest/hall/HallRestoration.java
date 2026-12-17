package de.quest.hall;

import de.quest.hall.HallProjects.Mode;
import de.quest.hall.HallProjects.Project;
import de.quest.network.HallPayload;
import de.quest.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;

/** Restoration is paid and confirmed separately. Each physical repair has a chunk receipt. */
final class HallRestoration {
    static final int LIMIT=8192;
    private static final int SCAN_PER_PROJECT=64;
    private static final Map<java.util.UUID,Integer> STATUS_CHECKS=new java.util.HashMap<>();
    private HallRestoration() {}

    static void install() {
        ServerTickEvents.END_SERVER_TICK.register(HallRestoration::tick);
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register(
                (handler,server) -> server.execute(() -> STATUS_CHECKS.remove(handler.player.getUUID())));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> STATUS_CHECKS.clear());
    }

    static Map<Identifier,Integer> cost(Project job,List<Integer> indices) {
        var result=new TreeMap<Identifier,Integer>();
        var plan=job.plan();
        var work=plan.work();
        for (int i : indices) {
            var step=work.get(i);
            var item=plan.repairMaterial(step);
            if (item!=null) result.merge(item,plan.repairAmount(step),Integer::sum);
        }
        return result;
    }

    static HallPayload.BuildingCondition condition(ServerLevel world, Project job) {
        if (job.mode != Mode.COMPLETE || !HallConstruction.ready(world,job))
            return HallPayload.BuildingCondition.UNCHECKED;
        if (!inspect(world,job).isEmpty()) return HallPayload.BuildingCondition.DAMAGED;
        var work = job.plan().work();
        for (int i=0;i<work.size();i++) if (!HallConstruction.recorded(world,job,i,job.at(work.get(i).pos())))
            return HallPayload.BuildingCondition.UNCHECKED;
        return HallPayload.BuildingCondition.INTACT;
    }

    private static List<HallPayload.RepairLine> inspect(ServerLevel world,Project job) {
        var plan=job.plan();
        var work=plan.work();
        var missing=new ArrayList<HallPayload.RepairLine>();
        for (int i=0;i<work.size() && missing.size()<LIMIT;i++) {
            var step=work.get(i);
            var pos=job.at(step.pos());
            if (!world.hasChunkAt(pos) || !HallConstruction.recorded(world,job,i,pos)) continue;
            var current=world.getBlockState(pos);
            var expected=step.state(job.rotation);
            if (current.is(expected.getBlock())) continue;
            var material = plan.repairMaterial(step);
            boolean safe=current.isAir() && !expected.hasBlockEntity() && world.getBlockEntity(pos)==null
                    && material!=null && plan.repairAmount(step)>0;
            missing.add(new HallPayload.RepairLine(i,pos,expected.getBlock().getName(),
                    java.util.Optional.ofNullable(material),plan.repairAmount(step),safe));
        }
        return List.copyOf(missing);
    }

    private static void tick(MinecraftServer server) {
        var world=server.overworld();
        var ledger=HallProjects.get(server);
        var jobs=ledger.projects().stream().filter(p -> p.current() && p.mode==Mode.COMPLETE).toList();
        for (int i=0;i<Math.min(3,jobs.size());i++) {
            var job=jobs.get(Math.floorMod(ledger.repairRoundRobin++,jobs.size()));
            if (!HallConstruction.ready(world,job)) continue;
            if (job.repairCrate!=null && !HallCrateMarkers.owns(world,job.repairCrate,job.id,true)) {
                if (!world.hasChunkAt(job.repairCrate)) continue;
                job.repairCrate=null;
                ledger.setDirty();
            }
            var work=job.plan().work();
            boolean found=false;
            for (int tested=0;tested<SCAN_PER_PROJECT && job.repairProbe<work.size();tested++,job.repairProbe++) {
                int id=job.repairProbe;
                var pos=job.at(work.get(id).pos());
                if (!world.getBlockState(pos).isAir() || !HallConstruction.recorded(world,job,id,pos)
                        || work.get(id).state(job.rotation).hasBlockEntity()) continue;
                found=true;
                break;
            }
            var owner=server.getPlayerList().getPlayer(job.owner);
            if (found || !job.repairs.isEmpty()) {
                if (job.repairCrate==null && owner!=null && owner.level()==world
                        && job.origin.closerThan(owner.blockPosition(),24)
                        && de.quest.reward.StoryRewardService.canAct(owner)) {
                    createCrate(world,owner,ledger,job);
                }
                continue;
            }
            if (job.repairProbe>=work.size()) {
                job.repairProbe=0;
                if (job.repairCrate!=null && job.refund.isEmpty())
                    removeCrate(world,owner,ledger,job);
            }
        }
    }

    private static void createCrate(ServerLevel world,ServerPlayer owner,HallProjects ledger,Project job) {
        var front=job.rotation.rotate(Direction.NORTH);
        var side=front.getClockWise();
        for (int depth=2;depth<=5;depth++) for (int distance : new int[]{-2,2,-3,3,0}) {
            var at=job.origin.below().relative(front,depth).relative(side,distance);
            if (!world.hasChunkAt(at) || !HallConstruction.allowed(world,owner,at)
                    || !world.isEmptyBlock(at) || !world.isEmptyBlock(at.above())
                    || !world.getBlockState(at.below()).isFaceSturdy(world,at.below(),Direction.UP)
                    || !world.getEntities((net.minecraft.world.entity.Entity)null,new AABB(at),e -> !e.isSpectator()).isEmpty()
                    || ledger.projects().stream().anyMatch(other -> other.current() && other.mode!=Mode.ARCHIVED
                            && (other.bounds().contains(at) || other.mode!=Mode.COMPLETE && other.cratePositions().contains(at)
                            || at.equals(other.repairCrate)))) continue;
            job.repairCrate=at.immutable();
            if (!HallMaterials.persistLedger(world.getServer(),ledger)
                    || !world.setBlock(at,ModBlocks.BUILDER_CRATE.defaultBlockState(),Block.UPDATE_ALL)) {
                job.repairCrate=null;
                ledger.setDirty();
                return;
            }
            HallCrateMarkers.claim(world,at,job.id,true);
            ledger.setDirty();
            owner.sendSystemMessage(HallService.text("restoration.crate",at.toShortString()));
            return;
        }
        long now=world.getGameTime();
        if (now>=job.repairNoticeAt) {
            job.repairNoticeAt=now+1200;
            owner.sendSystemMessage(HallService.text("restoration.no_space"));
        }
    }

    private static void removeCrate(ServerLevel world,ServerPlayer owner,HallProjects ledger,Project job) {
        var pos=job.repairCrate;
        if (!world.hasChunkAt(pos) || !HallConstruction.allowed(world,owner,pos)) return;
        if (HallCrateMarkers.owns(world,pos,job.id,true)
                && world.getBlockState(pos).equals(ModBlocks.BUILDER_CRATE.defaultBlockState()))
            if (!world.removeBlock(pos,false)) return;
        job.repairCrate=null;
        ledger.setDirty();
    }

    static void show(ServerPlayer owner,Project job) {
        show(owner, job, true);
    }

    private static void show(ServerPlayer owner, Project job, boolean opening) {
        send(owner, job, opening, accessible(owner,job));
    }

    private static void send(ServerPlayer owner,Project job,boolean opening,boolean accessible) {
        var world=owner.level();
        if (!ServerPlayNetworking.canSend(owner,HallPayload.Restoration.ID)) return;
        boolean loaded=accessible && HallConstruction.ready(world,job);
        var entries=loaded?inspect(world,job):List.<HallPayload.RepairLine>of();
        var cost=cost(job,entries.stream().filter(HallPayload.RepairLine::available)
                .map(HallPayload.RepairLine::index).toList());
        ServerPlayNetworking.send(owner,new HallPayload.Restoration(job.id,job.kind,loaded,entries,
                List.copyOf(job.repairs),HallMaterials.repairAvailable(owner,job.plan(),cost),
                Map.copyOf(job.grouped(job.repairPaid)),!job.refund.isEmpty(),opening));
    }

    static String restriction(ServerPlayer owner, Project job, HallPayload.BuildingCondition condition) {
        if (job==null || !job.current() || job.mode!=Mode.COMPLETE || !job.owner.equals(owner.getUUID())) return "unavailable";
        if (!de.quest.reward.StoryRewardService.canAct(owner)) return "unavailable";
        if (owner.level()!=owner.level().getServer().overworld()) return "near";
        if (!job.origin.closerThan(owner.blockPosition(),12)
                && !(job.repairCrate!=null && HallCrateMarkers.owns(owner.level(),job.repairCrate,job.id,true)
                        && job.repairCrate.closerThan(owner.blockPosition(),7))) return "near";
        if (!HallConstruction.ready(owner.level(),job)) return "unloaded";
        if (condition==HallPayload.BuildingCondition.INTACT && job.repairs.isEmpty() && job.refund.isEmpty()) return "clear";
        return "";
    }

    static boolean accessible(ServerPlayer owner,Project job) {
        return restriction(owner, job, HallPayload.BuildingCondition.UNCHECKED).isEmpty();
    }

    static void action(ServerPlayer owner,HallPayload.RepairAction action) {
        var world=owner.level();
        var ledger=HallProjects.get(world.getServer());
        var job=ledger.project(action.project());
        if (action.kind()==HallPayload.RepairAction.Kind.STATUS) {
            sendStatus(owner,action.project(),job);
            return;
        }
        String denied=restriction(owner,job,HallPayload.BuildingCondition.UNCHECKED);
        if (!denied.isEmpty()) {
            owner.sendSystemMessage(HallService.text("restoration."+denied));
            if (job!=null && job.owner.equals(owner.getUUID())) send(owner,job,false,false);
            return;
        }
        if (de.quest.shrine.OrdinaryDeliveryInventory.blocksInventoryMutation(owner) || !HallMaterials.reconcile(owner,ledger)) {
            owner.sendSystemMessage(net.minecraft.network.chat.Component.translatable("reward.village-quest.delivery_held"),false);
            show(owner,job,false);
            return;
        }
        if (action.kind()==HallPayload.RepairAction.Kind.CLAIM && job.repairs.isEmpty() && !job.refund.isEmpty())
            HallMaterials.refund(owner,ledger,job,job.refund.keySet().iterator().next());
        if (!HallConstruction.ready(world,job)) { show(owner,job,false); return; }
        switch (action.kind()) {
            case SUPPLY, REPAIR_SELECTED, REPAIR_ALL -> {
                var indices=action.selected().stream().distinct().sorted().toList();
                var allowable=inspect(world,job).stream().filter(HallPayload.RepairLine::available)
                        .map(HallPayload.RepairLine::index).collect(java.util.stream.Collectors.toSet());
                if (!selectionMatches(indices,allowable,action.kind()==HallPayload.RepairAction.Kind.REPAIR_ALL)
                        || !positionsReady(world,owner,job,indices)) {
                    owner.sendSystemMessage(HallService.text("restoration.changed"));
                } else if (!HallMaterials.depositRepair(owner,ledger,job,indices,cost(job,indices))) {
                    owner.sendSystemMessage(HallService.text("restoration.funding"));
                } else if (action.kind()!=HallPayload.RepairAction.Kind.SUPPLY) {
                    settle(owner,ledger,job,true);
                }
            }
            case BEGIN -> settle(owner,ledger,job,true);
            case CANCEL -> settle(owner,ledger,job,false);
            case CLAIM, STATUS -> {}
        }
        show(owner,job,false);
    }

    static boolean selectionMatches(List<Integer> indices,java.util.Set<Integer> allowable,boolean all) {
        return !indices.isEmpty() && allowable.containsAll(indices) && (!all || indices.size()==allowable.size());
    }

    private static void sendStatus(ServerPlayer owner,java.util.UUID id,Project job) {
        if (!ServerPlayNetworking.canSend(owner,HallPayload.RepairStatus.ID)) return;
        int now=owner.level().getServer().getTickCount();
        int last=STATUS_CHECKS.getOrDefault(owner.getUUID(),now-20);
        if (now-last<20) return;
        STATUS_CHECKS.put(owner.getUUID(),now);
        var condition=HallPayload.BuildingCondition.UNCHECKED;
        String reason=restriction(owner,job,condition);
        if (reason.isEmpty()) {
            condition=condition(owner.level(),job);
            reason=restriction(owner,job,condition);
        }
        ServerPlayNetworking.send(owner,new HallPayload.RepairStatus(id,condition,
                reason.isEmpty()?net.minecraft.network.chat.Component.empty():HallService.text("restoration."+reason)));
    }

    private static boolean positionsReady(ServerLevel world, ServerPlayer owner, Project job, List<Integer> indices) {
        var work=job.plan().work();
        for (int index:indices) {
            var step=work.get(index);
            var position=job.at(step.pos());
            if (!HallConstruction.allowed(world,owner,position)
                    || !world.getEntities((net.minecraft.world.entity.Entity)null,new AABB(position),e -> !e.isSpectator()).isEmpty())
                return false;
        }
        return true;
    }

    private static void settle(ServerPlayer owner,HallProjects ledger,Project job,boolean place) {
        if (job.repairs.isEmpty()) return;
        var world=owner.level();
        var plan=job.plan();
        var work=plan.work();
        var leftover=new TreeMap<>(job.repairPaid);
        for (int i : job.repairs) {
            var step=work.get(i);
            var at=job.at(step.pos());
            boolean used=HallConstruction.repairRecorded(world,job,i,at);
            if (!used && place && world.isEmptyBlock(at) && HallConstruction.allowed(world,owner,at)
                    && HallConstruction.recorded(world,job,i,at) && world.getBlockEntity(at)==null
                    && world.getEntities((net.minecraft.world.entity.Entity)null,new AABB(at),e -> !e.isSpectator()).isEmpty()) {
                var expected=step.state(job.rotation);
                if (!expected.hasBlockEntity() && expected.canSurvive(world,at)
                        && HallConstruction.placeBlock(world,owner,job,at,expected)) {
                    HallConstruction.markRepair(world,job,i,at);
                    used=true;
                }
            }
            var group=plan.repairMaterial(step);
            if (used && group!=null) job.consume(leftover,group,plan.repairAmount(step));
        }
        world.getChunkSource().save(true);
        if (place && !leftover.isEmpty()) owner.sendSystemMessage(HallService.text("restoration.leftover"));
        leftover.forEach((item,count) -> { if (count>0) job.refund.merge(item,count,Integer::sum); });
        job.repairs=List.of();
        job.repairPaid.clear();
        job.repairProbe=0;
        HallGallery.updateStone(world,job.owner);
        HallMaterials.persistLedger(world.getServer(),ledger);
    }
}
