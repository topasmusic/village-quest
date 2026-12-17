package de.quest.hall;

import de.quest.hall.HallPlan.Kind;
import de.quest.hall.HallProjects.Project;
import de.quest.network.HallPayload;
import de.quest.network.HallPayload.ExpansionState;
import de.quest.network.HallPayload.SiteShape;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;

public final class HallPlannerDrawFixture {
    private HallPlannerDrawFixture() {}

    public static HallPayload.Planner planner() {
        var id = new UUID(0, 47);
        var hall = new Project(id, id, Kind.GREAT_HALL, HallPlan.get(Kind.GREAT_HALL).version(),
                new BlockPos(100, 70, 100), Rotation.CLOCKWISE_90);
        var ports = HallExpansionPlanner.sockets(hall);
        var states = List.of(ExpansionState.FREE, ExpansionState.BUILT, ExpansionState.RESERVED,
                ExpansionState.BLOCKED, ExpansionState.UNLOADED);
        var existing = HallExpansionPlanner.proposal(hall, Kind.STORIES, ports.get(1));
        var building = HallExpansionPlanner.proposal(hall, Kind.GUILD, ports.get(2));
        var sockets = java.util.stream.IntStream.range(0, ports.size()).mapToObj(i -> {
            var state = states.get(i);
            var site = switch (state) {
                case BUILT -> existing;
                case RESERVED -> building;
                default -> HallExpansionPlanner.proposal(hall, Kind.RELICS, ports.get(i));
            };
            var reason = state == ExpansionState.BLOCKED
                    ? HallService.text("site_error", HallService.text("site_error.occupied"), site.origin.toShortString())
                    : HallService.text("planner." + state.name().toLowerCase(Locale.ROOT));
            return new HallPayload.Socket(ports.get(i), shape(site, state), reason);
        }).toList();
        return new HallPayload.Planner(id, Kind.RELICS, List.of(Kind.RELICS, Kind.MASTERS, Kind.KINGS),
                List.of(shape(hall, ExpansionState.BUILT), shape(existing, ExpansionState.BUILT),
                        shape(building, ExpansionState.RESERVED)), sockets);
    }

    private static SiteShape shape(Project project, ExpansionState state) {
        var bounds = project.bounds();
        return new SiteShape(project.kind, bounds.min(), bounds.max(), project.origin, project.rotation, state);
    }
}
