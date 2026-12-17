package de.quest.hall;

import de.quest.hall.HallProjects.Mode;
import de.quest.hall.HallProjects.Project;
import de.quest.network.HallPayload;
import de.quest.network.HallPayload.ExpansionState;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Rotation;

/** The client selects a connector id. The server derives every world coordinate again on confirmation. */
final class HallExpansionPlanner {
    private static final WeakHashMap<ServerPlayer,UUID> SESSIONS = new WeakHashMap<>();
    private static final List<String> STANDARD = List.of("east","west","rear");
    private static final List<String> CHOIR = List.of("east","west","rear","east_choir","west_choir");
    private HallExpansionPlanner() {}

    static int open(ServerPlayer actor,HallPlan.Kind wing) {
        if (!ServerPlayNetworking.canSend(actor,HallPayload.Planner.ID)) return 0;
        var token=UUID.randomUUID();
        SESSIONS.put(actor,token);
        show(actor,wing,token,0);
        return 1;
    }

    private static boolean available(ServerPlayer actor,HallProjects ledger,HallPlan.Kind wing) {
        return wing!=HallPlan.Kind.GREAT_HALL && HallService.known(actor,ledger,wing)
                && ledger.owned(actor.getUUID(),wing)==null;
    }

    private static Project main(ServerPlayer actor,HallProjects ledger) {
        var main=ledger.owned(actor.getUUID(),HallPlan.Kind.GREAT_HALL);
        return main!=null && main.current() && main.mode==Mode.COMPLETE && main.blessed ? main : null;
    }

    static List<String> sockets(Project main) {
        return main.plan().hasChoirConnections() ? CHOIR : STANDARD;
    }

    static Project proposal(Project main,HallPlan.Kind kind,String socket) {
        if (!sockets(main).contains(socket)) return null;
        int w=main.plan().size().getX(), d=main.plan().size().getZ();
        var pivot=switch (socket) {
            case "east" -> new BlockPos(w,1,d/2);
            case "west" -> new BlockPos(-1,1,d/2);
            case "rear" -> new BlockPos(w/2,1,d);
            case "east_choir" -> new BlockPos(w,1,d-1);
            case "west_choir" -> new BlockPos(-1,1,d-1);
            default -> throw new IllegalArgumentException("Unknown hall connector");
        };
        var turn=switch (socket) {
            case "east","east_choir" -> Rotation.COUNTERCLOCKWISE_90;
            case "west","west_choir" -> Rotation.CLOCKWISE_90;
            default -> Rotation.NONE;
        };
        var plan=HallPlan.get(kind);
        var job=new Project(UUID.randomUUID(),main.owner,kind,plan.version(),main.at(pivot),main.rotation.getRotated(turn));
        job.parent=main.id;
        job.connection=socket;
        job.doubleCrate=true;
        job.mirrorCrate=socket.equals("west") || socket.equals("east_choir");
        return job;
    }

    private static HallPayload.SiteShape shape(Project job,ExpansionState state) {
        var bounds=job.bounds();
        return new HallPayload.SiteShape(job.kind,bounds.min(),bounds.max(),job.origin,job.rotation,state);
    }

    private static HallPayload.Socket check(ServerPlayer actor,HallProjects ledger,Project proposal) {
        var world=actor.level();
        for (var site:ledger.projects()) {
            if (!proposal.parent.equals(site.parent) || !proposal.connection.equals(site.connection)
                    || site.mode==Mode.CANCELED || site.mode==Mode.ARCHIVED || !site.current()) continue;
            var state=site.mode==Mode.COMPLETE?ExpansionState.BUILT:ExpansionState.RESERVED;
            return new HallPayload.Socket(proposal.connection,shape(site,state),label(state));
        }
        HallConstruction.Obstacle obstacle=null;
        if (!HallConstruction.ready(world,proposal)
                || proposal.cratePositions().stream().anyMatch(p->!world.hasChunkAt(p))
                || !world.hasChunkAt(HallPlan.approach(proposal.origin,proposal.rotation))) {
            return new HallPayload.Socket(proposal.connection,shape(proposal,ExpansionState.UNLOADED),label(ExpansionState.UNLOADED));
        }
        obstacle=HallConstruction.survey(world,actor,ledger,proposal);
        var state=obstacle==null?ExpansionState.FREE:obstacle.reason().equals("unloaded")
                ?ExpansionState.UNLOADED:ExpansionState.BLOCKED;
        var reason=obstacle==null?label(state):HallService.text("site_error",
                HallService.text("site_error."+obstacle.reason()),obstacle.pos().toShortString());
        return new HallPayload.Socket(proposal.connection,shape(proposal,state),reason);
    }

    private static net.minecraft.network.chat.Component label(ExpansionState state) {
        return HallService.text("planner."+state.name().toLowerCase(java.util.Locale.ROOT));
    }

    private static void show(ServerPlayer actor,HallPlan.Kind wing,UUID token,int request) {
        var ledger=HallProjects.get(actor.level().getServer());
        var parent=main(actor,ledger);
        if (parent==null) return;
        var choices=java.util.Arrays.stream(HallPlan.Kind.values()).filter(k->available(actor,ledger,k)).toList();
        var sites=new ArrayList<HallPayload.SiteShape>();
        for (var kind : HallPlan.Kind.values()) {
            var site=ledger.owned(actor.getUUID(),kind);
            if (site!=null && site.current() && (site==parent || parent.id.equals(site.parent)
                    || parent.origin.closerThan(site.origin,60))) sites.add(shape(site,site.mode==Mode.COMPLETE?ExpansionState.BUILT:ExpansionState.RESERVED));
        }
        var ports=available(actor,ledger,wing)
                ? sockets(parent).stream().map(id->check(actor,ledger,proposal(parent,wing,id))).toList()
                : List.<HallPayload.Socket>of();
        ServerPlayNetworking.send(actor,new HallPayload.Planner(token,wing,choices,sites,ports,request));
    }

    static void action(ServerPlayer actor,HallPayload.ExpansionAction action) {
        if (!HallService.eligible(actor) || !HallService.hasBlueprint(actor,actor.getMainHandItem())
                || !action.token().equals(SESSIONS.get(actor))) return;
        var world=actor.level();
        var ledger=HallProjects.get(world.getServer());
        var parent=main(actor,ledger);
        if (parent==null) return;
        if (!available(actor,ledger,action.wing())) {
            show(actor,action.wing(),action.token(),action.request());
            return;
        }
        if (!action.confirm()) {
            show(actor,action.wing(),action.token(),action.request());
            return;
        }
        var job=proposal(parent,action.wing(),action.socket());
        if (job==null || check(actor,ledger,job).shape().state()!=ExpansionState.FREE
                || !HallMaterials.reconcile(actor,ledger)) {
            show(actor,action.wing(),action.token(),action.request());
            return;
        }
        job.pendingCrate=true;
        ledger.add(job);
        if (!HallMaterials.persistLedger(world.getServer(),ledger) || HallConstruction.crate(world,actor,job)!=null) {
            HallConstruction.rollbackExpansion(world,actor,ledger,job);
            actor.sendSystemMessage(HallService.text("saved_blocked"));
            show(actor,action.wing(),action.token(),action.request());
            return;
        }
        world.getChunkSource().save(true);
        job.pendingCrate=false;
        if (!HallMaterials.persistLedger(world.getServer(),ledger)) {
            job.pendingCrate=true;
            HallConstruction.rollbackExpansion(world,actor,ledger,job);
            actor.sendSystemMessage(HallService.text("saved_blocked"));
            show(actor,action.wing(),action.token(),action.request());
            return;
        }
        SESSIONS.remove(actor);
        HallService.showConfirmed(actor,job);
    }
}
