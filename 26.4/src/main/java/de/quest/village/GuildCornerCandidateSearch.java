package de.quest.village;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Deterministic, bounded ordering for safe-site checks inside and around a village footprint. */
public final class GuildCornerCandidateSearch {
    static final int DEFAULT_GAP = 1;
    static final int DEFAULT_STEP = 4;
    static final int MAX_CANDIDATES_PER_SIDE = 7;
    static final int MAX_INTERIOR_SAMPLES_PER_AXIS = 5;
    static final int MAX_NEAR_STRUCTURE_CANDIDATES = 256;
    private static final int MAX_REFINED_PIECES = 32;
    private static final long MAX_STRUCTURE_DISTANCE_SQR = 10L * 10L;

    private GuildCornerCandidateSearch() {}

    public static boolean nearBuilding(int x, int z, List<StructureFootprint> buildings) {
        if (buildings == null) return false;
        var point = new Candidate(x, z, GuildCornerLandmarkState.CornerFacing.NORTH);
        return buildings.stream().anyMatch(building -> distanceSqr(point, building) <= MAX_STRUCTURE_DISTANCE_SQR);
    }

    /** Dense bounded local search followed by real house-edge sites, never a distant road/bounding box. */
    public static List<Candidate> compactSites(int x, int z, List<StructureFootprint> buildings) {
        if (buildings == null || buildings.isEmpty()) return List.of();
        Set<Candidate> sites = new LinkedHashSet<>();
        for (int radius = 0; radius <= 16; radius++) for (int dx = -radius; dx <= radius; dx++)
            for (int dz = -radius; dz <= radius; dz++)
                if (Math.max(Math.abs(dx), Math.abs(dz)) == radius && nearBuilding(x + dx, z + dz, buildings))
                    sites.add(new Candidate(x + dx, z + dz, GuildCornerLandmarkState.CornerFacing.NORTH));
        // Remote parts of a large village can be loaded even when the visitor stands at its road end.
        for (var piece : buildings.stream().sorted(Comparator.comparingLong(value -> distanceSqr(
                new Candidate(x, z, GuildCornerLandmarkState.CornerFacing.NORTH), value))).limit(128).toList()) {
            for (var edge : around(piece.minX(), piece.maxX(), piece.minZ(), piece.maxZ(), 3, 2))
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                    if (sites.size() >= 4096) return List.copyOf(sites);
                    if (nearBuilding(edge.centerX() + dx, edge.centerZ() + dz, buildings))
                        sites.add(new Candidate(edge.centerX() + dx, edge.centerZ() + dz, GuildCornerLandmarkState.CornerFacing.NORTH));
                }
        }
        return List.copyOf(sites);
    }

    /** Searches beside real buildings/paths, not empty portions of their combined bounding box. */
    public static List<Candidate> nearStructures(int villageMinX, int villageMaxX,
                                                 int villageMinZ, int villageMaxZ,
                                                 int templateWidth, int templateDepth,
                                                 List<StructureFootprint> pieces) {
        return nearStructures(villageMinX,villageMaxX,villageMinZ,villageMaxZ,templateWidth,templateDepth,pieces,pieces);
    }

    static List<Candidate> nearStructures(int villageMinX, int villageMaxX, int villageMinZ, int villageMaxZ,
                                         int templateWidth, int templateDepth, List<StructureFootprint> pieces,
                                         List<StructureFootprint> buildings) {
        if (!valid(villageMinX, villageMaxX, villageMinZ, villageMaxZ, templateWidth, templateDepth))
            return List.of();
        if (pieces == null || pieces.isEmpty()) return insideThenAround(villageMinX, villageMaxX,
                villageMinZ, villageMaxZ, templateWidth, templateDepth);
        List<StructureFootprint> villagePieces = pieces.stream().filter(piece -> piece != null
                && piece.minX() <= piece.maxX() && piece.minZ() <= piece.maxZ()
                && piece.minX() >= villageMinX && piece.maxX() <= villageMaxX
                && piece.minZ() >= villageMinZ && piece.maxZ() <= villageMaxZ).toList();
        if (villagePieces.isEmpty()) return List.of();
        Set<Candidate> candidates = new LinkedHashSet<>(insideThenAround(villageMinX, villageMaxX,
                villageMinZ, villageMaxZ, templateWidth, templateDepth));
        int centerX = midpoint(villageMinX, villageMaxX);
        int centerZ = midpoint(villageMinZ, villageMaxZ);
        var villageCenter = new Candidate(centerX, centerZ, GuildCornerLandmarkState.CornerFacing.NORTH);
        var refinedPieces = Set.copyOf(villagePieces.stream()
                .sorted(Comparator.comparingLong(piece -> distanceSqr(villageCenter, piece)))
                .limit(MAX_REFINED_PIECES).toList());
        for (StructureFootprint piece : villagePieces) {
            for (Candidate edge : around(piece.minX(), piece.maxX(), piece.minZ(), piece.maxZ(), templateWidth, templateDepth)) {
                boolean northSouth = edge.facing().ordinal() % 2 == 0;
                int alongLimit = refinedPieces.contains(piece) ? 2 : 0;
                int setbackLimit = refinedPieces.contains(piece) ? 3 : 0;
                var opposite = GuildCornerLandmarkState.CornerFacing.byId((edge.facing().id() + 2) % 4);
                for (int along = -alongLimit; along <= alongLimit; along++) for (int back = 0; back <= setbackLimit; back++) {
                    if (Math.abs(along) + back > 4) continue;
                    int dx = northSouth ? along : (edge.facing() == GuildCornerLandmarkState.CornerFacing.EAST ? back : -back);
                    int dz = northSouth ? (edge.facing() == GuildCornerLandmarkState.CornerFacing.SOUTH ? back : -back) : along;
                    candidates.add(new Candidate(edge.centerX() + dx, edge.centerZ() + dz, edge.facing()));
                    candidates.add(new Candidate(edge.centerX() + dx, edge.centerZ() + dz, opposite));
                }
            }
        }
        record Ranked(Candidate candidate, long proximity, long centerDistance) {}
        return candidates.stream()
                .filter(candidate -> !overlapsBuilding(candidate, templateWidth, templateDepth, buildings))
                .filter(candidate -> nearBuilding(candidate.centerX(), candidate.centerZ(), buildings))
                .map(candidate -> {
            long nearest = villagePieces.stream().mapToLong(piece -> distanceSqr(candidate, piece)).min().orElseThrow();
            long dx = (long) candidate.centerX() - centerX;
            long dz = (long) candidate.centerZ() - centerZ;
            return new Ranked(candidate, nearest, dx * dx + dz * dz);
        })
                .sorted(Comparator.comparingLong(Ranked::proximity).thenComparingLong(Ranked::centerDistance)
                        .thenComparingInt(site -> site.candidate().centerX())
                        .thenComparingInt(site -> site.candidate().centerZ())
                        .thenComparingInt(site -> site.candidate().facing().ordinal()))
                .limit(MAX_NEAR_STRUCTURE_CANDIDATES).map(Ranked::candidate).toList();
    }

    /** Sample the gaps directly alongside actual streets and squares with their entrance facing the route. */
    static List<Candidate> besideRoads(int centerX, int centerZ, int width, int depth,
                                      List<StructureFootprint> roads, List<StructureFootprint> buildings) {
        var villageCenter = new Candidate(centerX, centerZ, GuildCornerLandmarkState.CornerFacing.NORTH);
        Set<Candidate> candidates = new LinkedHashSet<>();
        for (var road : roads.stream().sorted(Comparator.comparingLong(road -> distanceSqr(villageCenter, road)))
                .limit(MAX_REFINED_PIECES).toList()) {
            for (var edge : around(road.minX(), road.maxX(), road.minZ(), road.maxZ(), width, depth)) {
                boolean northSouth = edge.facing().id() % 2 == 0;
                int along = northSouth ? edge.centerX() : edge.centerZ();
                int alongMin = northSouth ? road.minX() : road.minZ();
                int alongMax = northSouth ? road.maxX() : road.maxZ();
                for (int shift = -2; shift <= 2; shift++) {
                    if (along + shift < alongMin || along + shift > alongMax) continue;
                    var site = new Candidate(edge.centerX() + (northSouth ? shift : 0),
                            edge.centerZ() + (northSouth ? 0 : shift), edge.facing());
                    if (nearBuilding(site.centerX(), site.centerZ(), buildings)
                            && !overlapsBuilding(site, width, depth, buildings)) candidates.add(site);
                    if (candidates.size() == MAX_NEAR_STRUCTURE_CANDIDATES) return List.copyOf(candidates);
                }
            }
        }
        return List.copyOf(candidates);
    }

    private static boolean overlapsBuilding(Candidate candidate, int width, int depth,
                                             List<StructureFootprint> buildings) {
        HorizontalFootprint footprint = rotatedFootprint(width, depth, candidate.facing());
        int minX = candidate.centerX() - footprint.width() / 2;
        int minZ = candidate.centerZ() - footprint.depth() / 2;
        int maxX = minX + footprint.width() - 1;
        int maxZ = minZ + footprint.depth() - 1;
        return buildings.stream().anyMatch(building -> minX <= building.maxX() && maxX >= building.minX()
                && minZ <= building.maxZ() && maxZ >= building.minZ());
    }

    static boolean contains(StructureFootprint piece,int x,int z) {
        return x>=piece.minX() && x<=piece.maxX() && z>=piece.minZ() && z<=piece.maxZ();
    }

    private static long distanceSqr(Candidate candidate, StructureFootprint piece) {
        long dx = Math.max(0L, Math.max((long) piece.minX() - candidate.centerX(),
                (long) candidate.centerX() - piece.maxX()));
        long dz = Math.max(0L, Math.max((long) piece.minZ() - candidate.centerZ(),
                (long) candidate.centerZ() - piece.maxZ()));
        return dx * dx + dz * dz;
    }

    /** Prefers a bounded center-out interior grid, then falls back to the nearest outer ring. */
    public static List<Candidate> insideThenAround(int villageMinX, int villageMaxX,
                                                   int villageMinZ, int villageMaxZ,
                                                   int templateWidth, int templateDepth) {
        List<Candidate> result = new ArrayList<>(inside(villageMinX, villageMaxX, villageMinZ,
                villageMaxZ, templateWidth, templateDepth));
        result.addAll(around(villageMinX, villageMaxX, villageMinZ, villageMaxZ,
                templateWidth, templateDepth));
        return List.copyOf(result);
    }

    /** Returns only the bounded center-out interior tier. */
    public static List<Candidate> inside(int villageMinX, int villageMaxX,
                                         int villageMinZ, int villageMaxZ,
                                         int templateWidth, int templateDepth) {
        if (!valid(villageMinX, villageMaxX, villageMinZ, villageMaxZ,
                templateWidth, templateDepth)) return List.of();
        int centerX = midpoint(villageMinX, villageMaxX);
        int centerZ = midpoint(villageMinZ, villageMaxZ);
        int span = Math.max(templateWidth, templateDepth);
        int lowerRadius = span / 2;
        int upperRadius = span - 1 - lowerRadius;
        List<Integer> xSamples = centeredSamples(villageMinX + lowerRadius,
                villageMaxX - upperRadius, centerX);
        List<Integer> zSamples = centeredSamples(villageMinZ + lowerRadius,
                villageMaxZ - upperRadius, centerZ);

        List<Candidate> result = new ArrayList<>(xSamples.size() * zSamples.size());
        record Interior(int x, int z, long distanceSqr) {}
        List<Interior> interior = new ArrayList<>(xSamples.size() * zSamples.size());
        for (int x : xSamples) {
            for (int z : zSamples) {
                long dx = (long) x - centerX;
                long dz = (long) z - centerZ;
                interior.add(new Interior(x, z, dx * dx + dz * dz));
            }
        }
        interior.sort(Comparator.comparingLong(Interior::distanceSqr)
                .thenComparingInt(Interior::x).thenComparingInt(Interior::z));
        for (Interior site : interior) {
            result.add(new Candidate(site.x(), site.z(), outwardFacing(
                    site.x() - centerX, site.z() - centerZ)));
        }
        return List.copyOf(result);
    }

    public static List<Candidate> around(int villageMinX, int villageMaxX,
                                         int villageMinZ, int villageMaxZ,
                                         int templateWidth, int templateDepth) {
        if (!valid(villageMinX, villageMaxX, villageMinZ, villageMaxZ,
                templateWidth, templateDepth)) return List.of();
        int centerX = midpoint(villageMinX, villageMaxX);
        int centerZ = midpoint(villageMinZ, villageMaxZ);
        HorizontalFootprint northSouth = rotatedFootprint(templateWidth, templateDepth,
                GuildCornerLandmarkState.CornerFacing.NORTH);
        HorizontalFootprint eastWest = rotatedFootprint(templateWidth, templateDepth,
                GuildCornerLandmarkState.CornerFacing.EAST);
        List<Candidate> result = new ArrayList<>(MAX_CANDIDATES_PER_SIDE * 4);
        for (int offset : centeredOffsets(DEFAULT_STEP, MAX_CANDIDATES_PER_SIDE)) {
            result.add(new Candidate(centerX + offset,
                    centerOutsideNegative(villageMinZ, northSouth.depth()),
                    GuildCornerLandmarkState.CornerFacing.NORTH));
            result.add(new Candidate(centerOutsidePositive(villageMaxX, eastWest.width()),
                    centerZ + offset, GuildCornerLandmarkState.CornerFacing.EAST));
            result.add(new Candidate(centerX - offset,
                    centerOutsidePositive(villageMaxZ, northSouth.depth()),
                    GuildCornerLandmarkState.CornerFacing.SOUTH));
            result.add(new Candidate(centerOutsideNegative(villageMinX, eastWest.width()),
                    centerZ - offset, GuildCornerLandmarkState.CornerFacing.WEST));
        }
        return List.copyOf(result);
    }

    private static HorizontalFootprint rotatedFootprint(int width, int depth,
                                                         GuildCornerLandmarkState.CornerFacing facing) {
        return facing == GuildCornerLandmarkState.CornerFacing.EAST
                || facing == GuildCornerLandmarkState.CornerFacing.WEST
                ? new HorizontalFootprint(depth, width)
                : new HorizontalFootprint(width, depth);
    }

    /** Places the rotated footprint so its maximum lies exactly one gap outside the minimum edge. */
    private static int centerOutsideNegative(int boundaryMin, int rotatedSpan) {
        int lowerExtent = rotatedSpan / 2;
        int upperExtent = rotatedSpan - 1 - lowerExtent;
        return boundaryMin - DEFAULT_GAP - 1 - upperExtent;
    }

    /** Places the rotated footprint so its minimum lies exactly one gap outside the maximum edge. */
    private static int centerOutsidePositive(int boundaryMax, int rotatedSpan) {
        int lowerExtent = rotatedSpan / 2;
        return boundaryMax + DEFAULT_GAP + 1 + lowerExtent;
    }

    private static boolean valid(int villageMinX, int villageMaxX, int villageMinZ, int villageMaxZ,
                                 int templateWidth, int templateDepth) {
        return villageMinX <= villageMaxX && villageMinZ <= villageMaxZ
                && templateWidth >= 1 && templateDepth >= 1
                && templateWidth <= 16 && templateDepth <= 16;
    }

    private static List<Integer> centeredSamples(int min, int max, int center) {
        if (min > max) return List.of();
        int count = Math.min(MAX_INTERIOR_SAMPLES_PER_AXIS, max - min + 1);
        Set<Integer> unique = new LinkedHashSet<>(count);
        if (count == 1) {
            unique.add(Math.clamp(center, min, max));
        } else {
            for (int index = 0; index < count; index++) {
                unique.add(min + (int) Math.round((double) (max - min) * index / (count - 1)));
            }
        }
        List<Integer> samples = new ArrayList<>(unique);
        samples.sort(Comparator.comparingInt((Integer value) -> Math.abs(value - center))
                .thenComparingInt(Integer::intValue));
        return samples;
    }

    /** Stored/authored facing points away because the visible preset front is its opposite side. */
    private static GuildCornerLandmarkState.CornerFacing outwardFacing(int dx, int dz) {
        if (Math.abs(dx) > Math.abs(dz)) {
            return dx >= 0 ? GuildCornerLandmarkState.CornerFacing.EAST
                    : GuildCornerLandmarkState.CornerFacing.WEST;
        }
        if (dz != 0) {
            return dz > 0 ? GuildCornerLandmarkState.CornerFacing.SOUTH
                    : GuildCornerLandmarkState.CornerFacing.NORTH;
        }
        return GuildCornerLandmarkState.CornerFacing.NORTH;
    }

    private static List<Integer> centeredOffsets(int step, int count) {
        List<Integer> result = new ArrayList<>(count);
        result.add(0);
        for (int distance = step; result.size() < count; distance += step) {
            result.add(distance);
            if (result.size() < count) result.add(-distance);
        }
        return result;
    }

    private static int midpoint(int min, int max) {
        return (int) (((long) min + max) / 2L);
    }

    public record Candidate(int centerX, int centerZ,
                            GuildCornerLandmarkState.CornerFacing facing) {}

    public record StructureFootprint(int minX, int maxX, int minZ, int maxZ) {}

    private record HorizontalFootprint(int width, int depth) {}
}
