package de.quest.hall;

import de.quest.entity.KingdomNpcEntity;
import de.quest.hall.HallProjects.Mode;
import de.quest.hall.HallProjects.Project;
import de.quest.kingdom.KingdomNpcNavigation;
import de.quest.kingdom.NpcSkinCatalog;
import de.quest.network.HallPayload.Scaffold;
import de.quest.network.HallPayload.ScaffoldKind;
import de.quest.registry.ModEntities;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;

/** Observers see the same temporary scene; the simulation never reads the scene to decide construction work. */
final class HallConstructionScene {
    private static final int RANGE = 40, MAX_SITES = 12;
    private record Crew(List<KingdomNpcEntity> actors, List<BlockPos> stations) {}
    private static final Map<MinecraftServer, Map<UUID, Crew>> CREWS = new WeakHashMap<>();

    private HallConstructionScene() {}

    static boolean onSite(Project site) {
        return site.current() && (site.mode == Mode.ACTIVE || site.mode == Mode.PAUSED);
    }

    private static int phase(Project site) {
        var plan = site.plan();
        return site.done >= plan.work().size() ? 3 : plan.work().get(site.done).phase();
    }

    static List<Scaffold> props(ServerLevel world, Project site) {
        if (!onSite(site) || !world.hasChunkAt(site.origin)) return List.of();
        var size = site.plan().size();
        int phase = phase(site);
        var plan=site.plan();
        int start=phase==0?0:plan.end(phase-1);
        int progress=Math.clamp(3*(site.done-start)/Math.max(1,plan.end(phase)-start),0,2);
        var facing=site.rotation.rotate(Direction.SOUTH);
        var result=new ArrayList<Scaffold>();
        for (var layout : HallScaffoldModel.layout(site.kind,size.getX(),size.getY(),size.getZ(),phase,progress)) {
            var target=site.at(new BlockPos(layout.x(),1,layout.z()));
            var prop=stage(world,site,target,layout,facing);
            if (prop!=null) result.add(prop);
        }
        if (phase==3) {
            var local=new BlockPos(size.getX()/2-2,1,Math.min(size.getZ()-2,5));
            var at=site.at(local);
            if (safe(world,at) && plan.work().stream().noneMatch(step -> step.pos().equals(local) || step.pos().equals(local.above())))
                result.add(new Scaffold(at,2,1,ScaffoldKind.BENCH,facing));
        }
        return List.copyOf(result);
    }

    private static Scaffold stage(ServerLevel world,Project site,BlockPos target,HallScaffoldModel.Placement layout,Direction facing) {
        Scaffold best=null;
        int width=layout.height();
        for (var position : List.of(target,target.relative(facing,2),target.relative(facing.getOpposite(),2))) {
            for (var at : List.of(position,position.below(),position.above())) {
                int span=0;
                for (;span<layout.span();span++) {
                    var column=at.relative(facing,span);
                    if (!clearColumn(world,site,column,width)) break;
                }
                if (span==layout.span()) return new Scaffold(at,width,span,layout.kind(),facing);
                if (span>0 && (best==null || best.span()<span))
                    best=new Scaffold(at,width,span,layout.kind(),facing);
            }
        }
        return best;
    }

    private static boolean clearColumn(ServerLevel world,Project site,BlockPos column,int height) {
        if (!safe(world,column) || site.cratePositions().stream().anyMatch(pos -> pos.closerThan(column,2))) return false;
        for (int y=2;y<=height;y++) if (!empty(world,column.above(y))) return false;
        return true;
    }

    private static List<BlockPos> stations(ServerLevel world,Project site,List<Scaffold> props) {
        var east=site.rotation.rotate(Direction.EAST);
        var stations=new ArrayList<BlockPos>(2);
        for (int side : new int[]{-1,1}) {
            var out=side<0?east.getOpposite():east;
            for (var prop : props) {
                if ((prop.base().getX()-site.origin.getX())*out.getStepX()
                        +(prop.base().getZ()-site.origin.getZ())*out.getStepZ()<=0) continue;
                var start=prop.base().relative(out).relative(prop.facing(),Math.min(2,prop.span()-1));
                if (!safe(world,start) || site.cratePositions().stream().anyMatch(pos -> pos.closerThan(start,2))) continue;
                stations.add(start);
                break;
            }
        }
        return List.copyOf(stations);
    }

    private static boolean empty(ServerLevel world,BlockPos at) {
        return world.hasChunkAt(at) && world.getFluidState(at).isEmpty()
                && world.getBlockState(at).getCollisionShape(world,at).isEmpty();
    }

    private static boolean safe(ServerLevel world, BlockPos at) {
        return world.hasChunkAt(at) && world.isPositionEntityTicking(at)
                && empty(world,at) && empty(world,at.above())
                && world.getBlockState(at.below()).isFaceSturdy(world,at.below(),Direction.UP);
    }

    static void tick(MinecraftServer server,HallProjects ledger) {
        if (server.getTickCount()%10 != 0) return;
        var world=server.overworld();
        var crews=CREWS.computeIfAbsent(server,ignored -> new HashMap<>());
        var active=new HashSet<UUID>();
        for (var site : ledger.projects()) {
            if (active.size()>=MAX_SITES) break;
            if (!working(site, world.getGameTime()) || !HallConstruction.ready(world,site)
                    || world.players().stream().noneMatch(viewer ->
                    viewer.isAlive() && !viewer.isSpectator() && site.origin.closerThan(viewer.blockPosition(),RANGE))) continue;
            var props=props(world,site);
            if (props.isEmpty()) continue;
            active.add(site.id);
            var stations = stations(world,site,props);
            var crew = crews.get(site.id);
            if (crew == null || !crew.stations().equals(stations)
                    || crew.actors().stream().anyMatch(actor -> actor.isRemoved() || !safe(world,actor.blockPosition()))) {
                if (crew != null) discard(crew);
                crew = spawn(world,site,stations);
                if (crew.actors().isEmpty()) {
                    crews.remove(site.id);
                    continue;
                }
                crews.put(site.id,crew);
            }
            animate(world,site,crew);
        }
        crews.entrySet().removeIf(entry -> {
            if (active.contains(entry.getKey())) return false;
            discard(entry.getValue());
            return true;
        });
    }

    static boolean working(Project site, long now) {
        return site.current() && site.mode == Mode.ACTIVE && !site.pendingCrate
                && site.recovered && site.obstruction == null && site.fundedRun() > 0
                && site.lastWork != Long.MIN_VALUE && now >= site.lastWork && now - site.lastWork <= 30;
    }

    static void remove(MinecraftServer server,UUID site) {
        var crews=CREWS.get(server);
        if (crews==null) return;
        var crew=crews.remove(site);
        if (crew!=null) discard(crew);
    }

    private static Crew spawn(ServerLevel world,Project site,List<BlockPos> stations) {
        var actors = new ArrayList<KingdomNpcEntity>();
        for (int index=0; index<stations.size(); index++) {
            var base=stations.get(index);
            var actor=ModEntities.CONSTRUCTION_WORKER.create(world,EntitySpawnReason.EVENT);
            if (actor==null) break;
            var facing=site.rotation.rotate(index==0?Direction.EAST:Direction.WEST);
            actor.snapTo(base.getX()+.5,base.getY(),base.getZ()+.5,facing.toYRot(),0);
            actor.workAt(NpcSkinCatalog.worker(index==1,site.id.getMostSignificantBits()),world.getGameTime()+35);
            actor.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(index==0?Items.WOODEN_AXE:Items.IRON_PICKAXE));
            if (!world.addFreshEntity(actor)) break;
            actors.add(actor);
        }
        return new Crew(List.copyOf(actors),stations);
    }

    private static void animate(ServerLevel world,Project site,Crew crew) {
        long now=world.getGameTime();
        var forward=site.rotation.rotate(Direction.SOUTH);
        for (int index=0;index<crew.actors().size();index++) {
            var actor=crew.actors().get(index);
            actor.workAt(actor.skinIndex(),now+35);
            var navigation=(KingdomNpcNavigation)actor.getNavigation();
            long step=Math.floorDiv(now,10)+Math.floorMod(site.id.hashCode(),37)+index*7;
            int cue=Math.floorMod(step,18);
            boolean carrying=cue>=11 && cue<=15;
            var tool=carrying ? (phase(site)==0?Items.OAK_LOG:Items.SPRUCE_PLANKS)
                    : phase(site)==0 ? Items.IRON_SHOVEL : index==0?Items.IRON_AXE:Items.IRON_PICKAXE;
            if (!actor.getMainHandItem().is(tool)) actor.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(tool));
            var station=crew.stations().get(index);
            var floor=new HashSet<BlockPos>();
            floor.add(station);
            for (var direction : List.of(forward,forward.getOpposite())) {
                for (int distance=1;distance<=3;distance++) {
                    var pos=station.relative(direction,distance);
                    if (!safe(world,pos) || site.cratePositions().contains(pos)) break;
                    floor.add(pos);
                }
            }
            navigation.certifyFloors(floor,now);
            if (cue==2 || cue==12 || cue==16) {
                var target=cue==16?station:station.relative(forward,cue==2 ? 2 : -3);
                var stop=floor.stream().min(java.util.Comparator.comparingDouble(pos -> pos.distSqr(target))).orElse(station);
                if (!stop.equals(actor.blockPosition()))
                    navigation.moveTo(stop.getX()+.5,stop.getY(),stop.getZ()+.5,carrying?.49:.64);
            } else if ((cue==6 || cue==9) && navigation.isDone()) {
                actor.getLookControl().setLookAt(site.origin.getX()+.5,actor.getY()+.7,site.origin.getZ()+.5);
                actor.swing(InteractionHand.MAIN_HAND,SwingAnimation.DEFAULT);
                if (cue==9 || index==1) {
                    world.sendParticles(ParticleTypes.POOF,actor.getX(),actor.getY()+.6,actor.getZ(),3,.22,.2,.22,.012);
                    float pitch = index == 0 ? .86f : .73f;
                    (index == 0 ? SoundEvents.WOOD : SoundEvents.STONE).placeSound().ifPresent(sound ->
                            world.playSound(null, actor.blockPosition(), sound, SoundSource.BLOCKS, .22f, pitch));
                }
            }
        }
    }

    private static void discard(Crew crew) {
        crew.actors().forEach(KingdomNpcEntity::discard);
    }
}
