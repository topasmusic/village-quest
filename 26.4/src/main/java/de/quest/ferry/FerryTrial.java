package de.quest.ferry;

import de.quest.data.PlayerQuestData;
import de.quest.ferry.FerrySites.Site;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/** Reads native starts without loading chunks. The admin tour can opt into a bounded loading job. */
public final class FerryTrial {
    public enum Stop { TOLL, INN, VAULT }
    public enum Arrival { WAITING, ARRIVED, BLOCKED }
    public record Probe(boolean exhaustedCandidate, Long found, String road) {}
    private static final Probe WAITING = new Probe(false, null, "");
    private static final Probe NEXT = new Probe(true, null, "");
    private static final int TICKET_RADIUS = 0;
    private static final int LOAD_TIMEOUT = 1_800;
    private static final int CHUNKS_PER_POLL = 4;
    private static final int MAX_CHUNKS = 96;
    private static final TicketType TICKET = new TicketType(2_400, TicketType.FLAG_LOADING);
    private static final Map<ServerLevel, Loading> OUR_TICKETS = new WeakHashMap<>();

    private record Loading(long candidate, long since, Set<ChunkPos> requested) {}
    private record Road(StructureStart start, List<Site> sites) {}

    private FerryTrial() {}

    public static void install() {
        FerryTrialStructure.register();
        Registry.register(BuiltInRegistries.TICKET_TYPE, FerryTrialStructure.ID, TICKET);
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk, generated) -> certifyStart(world, chunk));
        FerryPlacement.install();
        FerryWizard.install();
        FerryRuneAdventure.install();
    }

    private static void certifyStart(ServerLevel world, LevelChunk chunk) {
        if (!Level.OVERWORLD.equals(world.dimension()) || !world.getServer().isSameThread()) return;
        var pos = chunk.getPos();
        if (Math.floorMod(pos.x(), FerryTrialStructure.SPACING) != 0
                || Math.floorMod(pos.z(), FerryTrialStructure.SPACING) != 0) return;
        for (int revision = 2; revision >= 1; revision--) {
            var road = readRoad(chunk, type(world, revision), revision);
            if (road != null && FerrySites.validGeometry(world, road.sites()))
                FerrySites.certify(world, road.sites());
        }
    }

    public static boolean available(ServerLevel world) {
        return Level.OVERWORLD.equals(world.dimension()) && type(world, 2) != null
                && world.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator
                && world.structureManager().shouldGenerateStructures();
    }

    private static Structure type(ServerLevel world, int revision) {
        return world.registryAccess().lookup(Registries.STRUCTURE)
                .map(registry -> registry.getValue(revision == 2 ? FerryTrialStructure.PRODUCTION : FerryTrialStructure.ID))
                .orElse(null);
    }

    static ChunkPos candidate(BlockPos centre, long checked) {
        // Clockwise square rings around the nearest grid point. An unfinished candidate repeats after reload.
        int spacing = FerryTrialStructure.SPACING;
        int baseX = Math.floorDiv((centre.getX() >> 4) + spacing / 2, spacing);
        int baseZ = Math.floorDiv((centre.getZ() >> 4) + spacing / 2, spacing);
        if (checked == 0) return new ChunkPos(baseX * spacing, baseZ * spacing);
        long ring = ((long) Math.sqrt(checked) + 1) / 2;
        long start = (2 * ring - 1) * (2 * ring - 1);
        long along = checked - start;
        long side = ring * 2;
        long dx, dz;
        if (along < side) { dx = -ring + along; dz = -ring; }
        else if (along < side * 2) { dx = ring; dz = -ring + along - side; }
        else if (along < side * 3) { dx = ring - (along - side * 2); dz = ring; }
        else { dx = -ring; dz = ring - (along - side * 3); }
        return new ChunkPos(Math.toIntExact((baseX + dx) * spacing), Math.toIntExact((baseZ + dz) * spacing));
    }

    public static Probe search(ServerLevel world, BlockPos centre, long checked) {
        var start = candidate(centre, checked);
        if (!world.getWorldBorder().isWithinBounds(start)) return NEXT;
        var loading = loading(world, start.pack());
        var current = load(world, loading, start);
        if (current == null) return waitOrContinue(world, loading);
        var road = readRoad(current, type(world, 2), 2);
        if (road == null) road = readRoad(current, type(world, 1), 1);
        if (road == null) return finish(world, NEXT);
        var chunks = new LinkedHashSet<ChunkPos>();
        for (var site : road.sites()) chunks.add(ChunkPos.unpack(ChunkPos.pack(arrival(site))));
        for (var piece : road.start().getPieces()) {
            var box = piece.getBoundingBox();
            for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++)
                for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) chunks.add(new ChunkPos(x, z));
        }
        if (chunks.size() > MAX_CHUNKS || chunks.stream().anyMatch(chunk -> !world.getWorldBorder().isWithinBounds(chunk)))
            return finish(world, NEXT);
        int newRequests = 0;
        boolean all = true;
        for (var chunk : chunks) {
            if (world.getChunkSource().getChunkNow(chunk.x(), chunk.z()) != null) continue;
            all = false;
            if (!loading.requested().contains(chunk) && newRequests < CHUNKS_PER_POLL) {
                load(world, loading, chunk);
                newRequests++;
            }
        }
        if (!all) return waitOrContinue(world, loading);
        for (var site : road.sites()) {
            var target = arrival(site);
            if (safeNear(world, target) == null) return finish(world, NEXT);
        }
        if (!FerrySites.checkedPlacement(world, road.sites()) || !FerrySites.certify(world, road.sites()))
            return finish(world, NEXT);
        return new Probe(false, start.pack(), road.sites().getFirst().road());
    }

    private static Probe waitOrContinue(ServerLevel world, Loading loading) {
        return world.getGameTime() - loading.since() < LOAD_TIMEOUT ? WAITING : finish(world, NEXT);
    }

    private static Probe finish(ServerLevel world, Probe result) {
        cancel(world);
        return result;
    }

    public static void cancel(ServerLevel world) {
        var old = OUR_TICKETS.remove(world);
        if (old != null)
            for (var chunk : old.requested()) world.getChunkSource().removeTicketWithRadius(TICKET, chunk, TICKET_RADIUS);
    }

    private static Loading loading(ServerLevel world, long candidate) {
        var current = OUR_TICKETS.get(world);
        if (current != null && current.candidate() == candidate) return current;
        cancel(world);
        var next = new Loading(candidate, world.getGameTime(), new HashSet<>());
        OUR_TICKETS.put(world, next);
        return next;
    }

    private static LevelChunk load(ServerLevel world, Loading loading, ChunkPos chunk) {
        var cache = world.getChunkSource();
        if (loading.requested().add(chunk)) cache.addTicketWithRadius(TICKET, chunk, TICKET_RADIUS);
        return cache.getChunkNow(chunk.x(), chunk.z());
    }

    private static Road readRoad(LevelChunk chunk, Structure type, int revision) {
        if (type == null) return null;
        var start = chunk.getStartForStructure(type);
        if (start == null || start.getPieces().isEmpty() || !start.getChunkPos().equals(chunk.getPos()) || start.getPieces().size() != 4)
            return null;
        String id = road(start.getChunkPos().pack(), revision);
        var approach = revision == 2 ? FerryTrialStructure.PRODUCTION_APPROACH : FerryTrialStructure.APPROACH;
        var structureRotation = start.getPieces().getFirst().getRotation();
        var gridStart = new BlockPos(chunk.getPos().getMinBlockX(), 0, chunk.getPos().getMinBlockZ());
        var sites = new ArrayList<Site>(3);
        var resources = new HashSet<net.minecraft.resources.Identifier>();
        for (var part : start.getPieces()) {
            if (!(part instanceof FerryTrialStructure.Piece piece) || !resources.add(piece.resource())
                    || piece.getRotation() != structureRotation
                    || Math.abs(piece.templatePosition().getX() - gridStart.getX()) > 106
                    || Math.abs(piece.templatePosition().getZ() - gridStart.getZ()) > 106) return null;
            if (piece.resource().equals(approach)) continue;
            String kind = FerrySites.KINDS.stream().filter(value -> FerrySites.template(value, revision).equals(piece.resource()))
                    .findFirst().orElse(null);
            if (kind == null) return null;
            sites.add(new Site(id, kind, piece.templatePosition().immutable(), piece.placeSettings().getRotation()));
        }
        return sites.size() == 3 && resources.contains(approach) ? new Road(start, sites) : null;
    }

    static Optional<Site> siteAt(ServerLevel world, BlockPos hit) {
        if (!Level.OVERWORLD.equals(world.dimension())) return Optional.empty();
        var chunk = world.getChunkSource().getChunkNow(hit.getX() >> 4, hit.getZ() >> 4);
        if (chunk == null) return Optional.empty();
        Site match = null;
        List<Site> proof = List.of();
        for (int revision = 2; revision >= 1; revision--) {
            var type = type(world, revision);
            if (type == null) continue;
            var references = chunk.getReferencesForStructure(type);
            if (references.size() > FerrySites.MAX_REFERENCES) return Optional.empty();
            for (long reference : references) {
                var start = ChunkPos.unpack(reference);
                var origin = world.getChunkSource().getChunkNow(start.x(), start.z());
                var road = origin == null ? null : readRoad(origin, type, revision);
                String id = road(reference, revision);
                var row = certified(world, id);
                if (origin != null && (road == null
                        || row != null && !FerrySites.matchesCertificate(row, world, road.sites()))) continue;
                if (row == null && (road == null || !FerrySites.validGeometry(world, road.sites()))) continue;
                for (var kind : FerrySites.KINDS) {
                    var site = row == null ? road.sites().stream().filter(value -> value.kind().equals(kind)).findFirst()
                            : FerrySites.recordedSite(row, id, kind);
                    if (site.isEmpty() || !FerrySites.matchesAnchor(site.get(), hit)) continue;
                    if (match != null) return Optional.empty();
                    match = site.get();
                    if (row == null) proof = road.sites();
                }
            }
        }
        if (match != null && !proof.isEmpty() && !FerrySites.certify(world, proof)) return Optional.empty();
        return Optional.ofNullable(match);
    }

    static Optional<Site> nearbyRoad(ServerLevel world, BlockPos centre, String exclude) {
        if (!world.dimension().equals(Level.OVERWORLD)) return Optional.empty();
        var type = type(world, 2);
        Site nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        // Three rings of existing chunks only. Rumours never add tickets or ask the generator for a candidate.
        for (int candidate = 0; candidate < 49; candidate++) {
            var pos = candidate(centre, candidate);
            String id = road(pos.pack(), 2);
            if (id.equals(exclude)) continue;
            var origin = world.getChunkSource().getChunkNow(pos.x(), pos.z());
            var road = origin == null ? null : readRoad(origin, type, 2);
            var certificate = certified(world, id);
            if (road != null && (!FerrySites.validGeometry(world, road.sites())
                    || certificate != null && !FerrySites.matchesCertificate(certificate, world, road.sites()))) continue;
            if (origin != null && type != null && road == null) continue;
            var toll = certificate != null ? FerrySites.recordedSite(certificate, id, "ruin").orElse(null)
                    : road == null ? null : road.sites().stream().filter(site -> site.kind().equals("ruin")).findFirst().orElse(null);
            if (toll == null) continue;
            var fabric = FerrySites.fabricState(world, toll);
            if (fabric == FerrySites.FabricState.DAMAGED
                    || fabric == FerrySites.FabricState.UNLOADED && certificate == null) continue;
            double next = centre.distSqr(toll.origin());
            if (next >= distance) continue;
            nearest = toll;
            distance = next;
        }
        return Optional.ofNullable(nearest);
    }

    private static net.minecraft.nbt.CompoundTag certified(ServerLevel world, String road) {
        var row = FerrySites.certificate(world, road);
        return Level.OVERWORLD.identifier().toString().equals(row.getStringOr("dimension", "")) ? row : null;
    }

    private static String road(long start, int revision) {
        return (revision == 1 ? "trial-" : "") + FerrySites.roadId(ChunkPos.unpack(start), revision);
    }

    public static String legacyRoad(long start) { return road(start, 1); }

    public static boolean found(PlayerQuestData data, String road, Stop stop) {
        return FerryEvidence.required().get(stop.ordinal()).known(data, road);
    }

    public static BlockPos location(ServerLevel world, String road, Stop stop) {
        var row = certified(world, road);
        if (row == null) return null;
        return FerrySites.recordedSite(row, road, FerrySites.KINDS.get(stop.ordinal()))
                .map(FerryTrial::arrival).orElse(null);
    }

    private static BlockPos arrival(Site site) {
        var origin = site.origin();
        var rotation = site.rotation();
        return switch (site.kind()) {
            case "ruin" -> FerryTrialStructure.offset(origin, rotation, 10, 1).above();
            case "inn" -> FerryTrialStructure.offset(origin, rotation, 8, 1).above(5);
            case "vault" -> FerryTrialStructure.offset(origin, rotation, 30, -26).above(25);
            default -> throw new IllegalStateException("Unknown ferry site " + site.kind());
        };
    }

    private static BlockPos safeNear(ServerLevel world, BlockPos target) {
        for (var neighbour : List.of(target, target.north(), target.east(), target.south(), target.west())) {
            if (world.getChunkSource().getChunkNow(neighbour.getX() >> 4, neighbour.getZ() >> 4) == null) continue;
            for (var candidate : List.of(neighbour, neighbour.above(), neighbour.below())) {
                if (world.getWorldBorder().isWithinBounds(candidate) && world.getBlockState(candidate).isAir()
                        && world.getBlockState(candidate.above()).isAir()
                        && world.getBlockState(candidate.below()).isFaceSturdy(world, candidate.below(), Direction.UP))
                    return candidate;
            }
        }
        return null;
    }

    public static Arrival travel(ServerPlayer actor, long start, String road, Stop stop) {
        var world = actor.level();
        var row = certified(world, road);
        if (row == null) return Arrival.BLOCKED;
        var site = FerrySites.recordedSite(row, road, FerrySites.KINDS.get(stop.ordinal())).orElse(null);
        return site == null ? Arrival.BLOCKED : travel(actor, start, arrival(site), site.rotation().rotate(Direction.SOUTH).toYRot());
    }

    public static Arrival returnToCouncil(ServerPlayer actor, BlockPos target) {
        return target == null ? Arrival.BLOCKED : travel(actor, ChunkPos.pack(target), target, 0);
    }

    private static Arrival travel(ServerPlayer actor, long key, BlockPos target, float yaw) {
        if (target == null) return Arrival.BLOCKED;
        var world = actor.level();
        var landing = ChunkPos.unpack(ChunkPos.pack(target));
        var loading = loading(world, key);
        if (load(world, loading, landing) == null) {
            if (world.getGameTime() - loading.since() < LOAD_TIMEOUT) return Arrival.WAITING;
            cancel(world);
            return Arrival.BLOCKED;
        }
        var safe = safeNear(world, target);
        if (safe == null) {
            cancel(world);
            return Arrival.BLOCKED;
        }
        boolean moved = actor.teleportTo(world, safe.getX() + 0.5, safe.getY(), safe.getZ() + 0.5, Set.of(), yaw, 0, false);
        cancel(world);
        return moved ? Arrival.ARRIVED : Arrival.BLOCKED;
    }
}
