package de.quest.caravan;

import de.quest.caravan.TradeRouteGeometry.RoutePoint;
import de.quest.caravan.TradeRouteGeometry.RouteSurveyPoint;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;

/** Tick-budgeted installation check. A successful result covers the complete ordered draft. */
final class TradeRouteSurveyValidation {
    interface Terrain {
        byte cell(int x, int y, int z);
        byte water(int x, int z);
    }

    enum Outcome { OK, NEEDS_OBSERVATION, UNSAFE, UNSAFE_DOCK, INLAND_WATER, CHANGED }

    record Result(Outcome outcome, int segment, RoutePoint position, RoutePoint target, String problem) {}

    private final List<RouteSurveyPoint> path;
    private final boolean exactHome;
    private final boolean exactDestination;
    private final Terrain terrain;
    private final LongOpenHashSet checkedColumns = new LongOpenHashSet();
    private int segment = 1;
    private int sample;
    private int dock;
    private RoutePoint changed;
    private int dockCandidate;
    private RoutePoint missing;
    private Result firstMissing;
    private Set<RoutePoint> arrivalsBeforeMissing;
    private boolean testingPossibleLandPath;
    private Set<RoutePoint> arrivals;
    private TradeRouteSurveyPathPolicy.Search search;

    TradeRouteSurveyValidation(List<RouteSurveyPoint> path, boolean exactHome, boolean exactDestination,
                               Terrain terrain) {
        this.path = List.copyOf(path);
        this.exactHome = exactHome;
        this.exactDestination = exactDestination;
        this.terrain = terrain;
    }

    void terrainChanged(BlockPos pos) {
        for (int x = pos.getX() - 1; x <= pos.getX() + 1; x++) {
            for (int z = pos.getZ() - 1; z <= pos.getZ() + 1; z++) {
                if (checkedColumns.contains(TradeRouteSurveyTerrain.columnKey(x, z))) {
                    changed = new RoutePoint(pos.getX(), pos.getY(), pos.getZ());
                    return;
                }
            }
        }
    }

    Result advance(int budget) {
        if (changed != null) return result(Outcome.CHANGED, changed, null);
        // Verify each dock before starting the land and ferry segments.
        if (dock < path.size()) {
            RouteSurveyPoint node = path.get(dock);
            if (!node.ocean() && (dock > 0 && ferry(dock) || dock + 1 < path.size() && ferry(dock + 1))) {
                int radius = TradeRouteService.FERRY_DOCK_SEARCH_RADIUS;
                int width = 2 * radius + 1;
                while (budget-- > 0 && dockCandidate < width * width) {
                    int candidate = dockCandidate++;
                    int x = node.point().x() + candidate % width - radius;
                    int z = node.point().z() + candidate / width - radius;
                    if (safeDockColumn(node.point().y(), x, z)) {
                        dockCandidate = width * width + 1;
                        break;
                    }
                }
                if (dockCandidate < width * width) return null;
                if (dockCandidate == width * width) {
                    int adjacentSegment = dock > 0 && ferry(dock) ? dock : dock + 1;
                    return new Result(missing == null ? Outcome.UNSAFE_DOCK : Outcome.NEEDS_OBSERVATION,
                            adjacentSegment, missing == null ? node.point() : missing, node.point(), null);
                }
            }
            dock++;
            dockCandidate = 0;
            missing = null;
            return null;
        }
        RoutePoint from = path.get(segment - 1).point();
        RoutePoint to = path.get(segment).point();
        if (ferry(segment)) return checkFerry(from, to, budget);

        boolean continuesOnLand = segment + 1 < path.size() && !ferry(segment + 1);
        if (search == null) {
            search = new TradeRouteSurveyPathPolicy.Search(from, to,
                    (x, y, z) -> passable(x, y, z, TradeRouteSurveyTerrain.SAFE),
                    (x, y, z) -> passable(x, y, z, TradeRouteSurveyTerrain.CLEAR),
                    arrivals, continuesOnLand, segment == 1 && exactHome,
                    segment == path.size() - 1 && exactDestination);
        }
        var inspection = search.advance(budget);
        if (inspection == null) return null;
        if (!testingPossibleLandPath && firstMissing == null && missing != null) {
            firstMissing = result(Outcome.NEEDS_OBSERVATION, missing, null);
            arrivalsBeforeMissing = arrivals;
        }
        if (!inspection.walkable()) {
            if (!testingPossibleLandPath && firstMissing != null) {
                // Check if unknown cells could connect the remaining land leg. This pass only
                // diagnoses an incomplete survey. It cannot authorize installing a route.
                testingPossibleLandPath = true;
                segment = firstMissing.segment();
                arrivals = arrivalsBeforeMissing;
                search = null;
                missing = null;
                return null;
            }
            RoutePoint last = inspection.lastFooting();
            var probe = new RoutePoint(last.x() + Integer.compare(to.x(), last.x()),
                    last.y() + Integer.compare(to.y(), last.y()), last.z() + Integer.compare(to.z(), last.z()));
            return result(Outcome.UNSAFE, last,
                    TradeRouteSurveyTerrain.problem(terrain.cell(probe.x(), probe.y(), probe.z())));
        }
        if (!continuesOnLand) {
            if (testingPossibleLandPath) return firstMissing;
            firstMissing = null;
            arrivalsBeforeMissing = null;
        }
        arrivals = continuesOnLand ? inspection.arrivals() : null;
        return nextSegment();
    }

    private Result checkFerry(RoutePoint from, RoutePoint to, int budget) {
        int samples = Math.max(1, (int) Math.ceil(from.distance(to) / 8.0));
        while (budget-- > 0 && sample <= samples) {
            double t = (double) sample++ / samples;
            int x = (int) Math.round(from.x() + (to.x() - from.x()) * t);
            int y = (int) Math.round(from.y() + (to.y() - from.y()) * t);
            int z = (int) Math.round(from.z() + (to.z() - from.z()) * t);
            checkedColumns.add(TradeRouteSurveyTerrain.columnKey(x, z));
            byte water = terrain.water(x, z);
            if (water == TradeRouteSurveyTerrain.UNKNOWN) {
                return result(Outcome.NEEDS_OBSERVATION, new RoutePoint(x, y, z), null);
            }
            if (water == TradeRouteSurveyTerrain.INLAND) {
                return result(Outcome.INLAND_WATER, new RoutePoint(x, y, z), null);
            }
        }
        if (sample <= samples) return null;
        return nextSegment();
    }

    private Result nextSegment() {
        if (segment == path.size() - 1) return result(Outcome.OK, path.get(segment).point(), null);
        segment++;
        sample = 0;
        missing = null;
        search = null;
        return null;
    }

    private boolean ferry(int segment) {
        return TradeRouteGeometry.isFerrySegment(path.get(segment - 1), path.get(segment));
    }

    private byte cell(int x, int y, int z) {
        checkedColumns.add(TradeRouteSurveyTerrain.columnKey(x, z));
        byte value = terrain.cell(x, y, z);
        if (value == TradeRouteSurveyTerrain.UNKNOWN && missing == null) missing = new RoutePoint(x, y, z);
        return value;
    }

    private boolean passable(int x, int y, int z, byte flag) {
        byte value = cell(x, y, z);
        return testingPossibleLandPath && value == TradeRouteSurveyTerrain.UNKNOWN
                || TradeRouteSurveyTerrain.has(value, flag);
    }

    private Result result(Outcome outcome, RoutePoint position, String problem) {
        return new Result(outcome, segment, position, path.get(segment).point(), problem);
    }

    private boolean safeDockColumn(int preferredY, int x, int z) {
        for (int y : TradeRouteSurfaceResolver.verticalCandidates(preferredY, 3)) {
            if (safe(x, y, z) && stable(x, y, z)) return true;
        }
        return false;
    }

    private boolean safe(int x, int y, int z) {
        return TradeRouteSurveyTerrain.has(cell(x, y, z), TradeRouteSurveyTerrain.SAFE);
    }

    private boolean stable(int x, int y, int z) {
        int stable = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                if (safe(x + dx, y, z + dz) || safe(x + dx, y - 1, z + dz) || safe(x + dx, y + 1, z + dz)) {
                    if (++stable >= 5) return true;
                }
            }
        }
        return false;
    }
}
