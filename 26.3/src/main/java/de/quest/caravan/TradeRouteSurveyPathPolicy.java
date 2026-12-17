package de.quest.caravan;

import de.quest.caravan.TradeRouteGeometry.RoutePoint;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** Proves one connected path through the surveyed land corridor. */
final class TradeRouteSurveyPathPolicy {
    private static final int ROAD_CORRIDOR_RADIUS = 3;
    private static final int ENDPOINT_RADIUS = 1;
    private static final int ELEVATION_RADIUS = 3;
    private static final int APPROACH_RADIUS = 7;

    private TradeRouteSurveyPathPolicy() {}

    @FunctionalInterface
    interface SafeFooting {
        boolean exists(int x, int y, int z);
    }

    @FunctionalInterface
    interface Passage {
        boolean clear(int x, int y, int z);
    }

    record Inspection(boolean walkable, RoutePoint lastFooting, Set<RoutePoint> arrivals) {}

    static boolean hasSafeLandSegment(RoutePoint from, RoutePoint to, SafeFooting safeFooting) {
        return inspect(from, to, safeFooting).walkable();
    }

    static Inspection inspect(RoutePoint from, RoutePoint to, SafeFooting safeFooting) {
        return inspect(from, to, safeFooting, (x, y, z) -> true, null, false);
    }

    static Inspection inspect(RoutePoint from, RoutePoint to, SafeFooting safeFooting,
                              Passage passage, Set<RoutePoint> previousArrivals, boolean collectArrivals) {
        if (from == null || to == null || !from.hasElevation() || !to.hasElevation() || safeFooting == null) {
            return new Inspection(false, from, Set.of());
        }
        return new Search(from, to, safeFooting, passage, previousArrivals,
                collectArrivals, false, false).advance(Integer.MAX_VALUE);
    }

    static final class Search {
        private final RoutePoint from;
        private final RoutePoint to;
        private final SafeFooting footing;
        private final Passage passage;
        private final boolean exactHome;
        private final boolean exactDestination;
        private final boolean collectArrivals;
        private final ArrayDeque<Cell> pending = new ArrayDeque<>();
        private final Set<Cell> visited = new HashSet<>();
        private final Set<RoutePoint> arrivals = new HashSet<>();
        private final int maxVisited;
        private RoutePoint last;
        private double remaining = Double.POSITIVE_INFINITY;

        Search(RoutePoint from, RoutePoint to, SafeFooting footing, Passage passage,
               Set<RoutePoint> previousArrivals, boolean collectArrivals, boolean exactHome, boolean exactDestination) {
            this.from = from;
            this.to = to;
            this.footing = footing;
            this.passage = passage;
            this.collectArrivals = collectArrivals;
            this.exactHome = exactHome;
            this.exactDestination = exactDestination;
            this.last = from;
            this.maxVisited = (int) Math.max(512, Math.min(196_608,
                    Math.ceil(Math.sqrt(from.spatialDistanceSquared(to))) * 320));
            int radius = exactHome ? 0 : ENDPOINT_RADIUS;
            int vertical = exactHome ? 0 : 2;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    for (int dy = -vertical; dy <= vertical; dy++) {
                        Cell start = new Cell(from.x() + dx, from.y() + dy, from.z() + dz);
                        if ((previousArrivals == null || previousArrivals.contains(start.point()))
                                && allowed(start) && footing.exists(start.x, start.y, start.z) && visited.add(start)) {
                            pending.add(start);
                        }
                    }
                }
            }
        }

        /** Null means more work, never successful installation. */
        Inspection advance(int budget) {
            while (budget-- > 0 && !pending.isEmpty() && visited.size() <= maxVisited) {
                Cell current = pending.removeFirst();
                RoutePoint position = current.point();
                double distance = position.spatialDistanceSquared(to);
                if (distance < remaining) {
                    remaining = distance;
                    last = position;
                }
                boolean arrived = exactDestination ? position.equals(to)
                        : Math.abs(current.x - to.x()) <= ENDPOINT_RADIUS
                        && Math.abs(current.z - to.z()) <= ENDPOINT_RADIUS && Math.abs(current.y - to.y()) <= 2;
                if (arrived) {
                    if (!collectArrivals) return new Inspection(true, position, Set.of(position));
                    arrivals.add(position);
                }
                enqueueNeighbors(current);
            }
            if (!pending.isEmpty()) {
                return visited.size() > maxVisited ? new Inspection(false, last, Set.of()) : null;
            }
            return new Inspection(!arrivals.isEmpty(), last, Set.copyOf(arrivals));
        }

        private void enqueueNeighbors(Cell current) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    for (int dy = -1; dy <= 1; dy++) {
                        Cell next = new Cell(current.x + dx, current.y + dy, current.z + dz);
                        if (!allowed(next) || visited.contains(next)) continue;
                        if (!footing.exists(next.x, next.y, next.z)) {
                            visited.add(next);
                            continue;
                        }
                        int higherY = Math.max(current.y, next.y);
                        Cell lower = dy > 0 ? current : next;
                        if (dy != 0 && !passage.clear(lower.x, higherY, lower.z)) continue;
                        if (dx != 0 && dz != 0
                                && (!passage.clear(next.x, higherY, current.z)
                                || !passage.clear(current.x, higherY, next.z))) continue;
                        if (visited.add(next)) pending.addLast(next);
                    }
                }
            }
        }

        private boolean allowed(Cell cell) {
            return insideCorridor(from, to, cell)
                    || exactHome && withinApproach(from, cell.point())
                    || exactDestination && withinApproach(to, cell.point());
        }
    }

    static boolean withinApproach(RoutePoint anchor, RoutePoint point) {
        return point.distanceSquared(anchor) <= APPROACH_RADIUS * APPROACH_RADIUS
                && Math.abs(point.y() - anchor.y()) <= ELEVATION_RADIUS;
    }

    private static boolean insideCorridor(RoutePoint from, RoutePoint to, Cell cell) {
        double dx = (double) to.x() - from.x();
        double dy = (double) to.y() - from.y();
        double dz = (double) to.z() - from.z();
        double horizontalSquared = dx * dx + dz * dz;
        double t = horizontalSquared <= 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0,
                ((cell.x - from.x()) * dx + (cell.z - from.z()) * dz) / horizontalSquared));
        return Math.hypot(cell.x - (from.x() + t * dx),
                cell.z - (from.z() + t * dz)) <= ROAD_CORRIDOR_RADIUS + 0.5
                && Math.abs(cell.y - (from.y() + t * dy)) <= ELEVATION_RADIUS;
    }

    private record Cell(int x, int y, int z) {
        RoutePoint point() { return new RoutePoint(x, y, z); }
    }
}
