package de.quest.kingdom;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Two independent, persistent uses of space at a village's existing buildings. */
final class LivingWorldPlaces {
    enum Kind { RECEPTION, WORKPLACE }
    enum Layout {
        STOREHOUSE_RECEPTION(Kind.RECEPTION, BuildingScanner.Role.STOREHOUSE),
        INN_RECEPTION(Kind.RECEPTION, BuildingScanner.Role.INN),
        SIDE_BAY(Kind.WORKPLACE, BuildingScanner.Role.STOREHOUSE),
        THROUGH(Kind.WORKPLACE, BuildingScanner.Role.STOREHOUSE);

        final Kind kind;
        final BuildingScanner.Role role;
        Layout(Kind kind, BuildingScanner.Role role) { this.kind = kind; this.role = role; }
    }

    enum Result { APPLIED, STALE, DENIED, INVALID }
    record Binding(UUID anchor, Layout layout, BlockPos point, long revision) {}
    enum Problem {
        PENDING, SURFACE, WORK_SIDE, APPROACH, WAITING, SECOND_EXIT;

        String message() { return "place_" + name().toLowerCase(java.util.Locale.ROOT); }
    }
    record Inspection(Geometry geometry, Problem problem) {}
    record Geometry(BlockPos work, BlockPos assist, BlockPos approach, BlockPos exit, BlockPos waiting) {}
    record Active(Binding binding, Geometry geometry) {}
    record Selection(UUID village, Binding binding, Geometry geometry) {}

    private final LivingKingdomsState state;
    private final Map<UUID, EnumMap<Kind, Binding>> villages = new HashMap<>();
    private Tag retained;
    private boolean opaque;

    LivingWorldPlaces(LivingKingdomsState state) { this.state = state; }

    Optional<Binding> binding(UUID village, Kind kind) {
        var places = villages.get(village);
        return opaque || state.readOnly() || places == null ? Optional.empty() : Optional.ofNullable(places.get(kind));
    }

    Optional<Active> active(UUID village, Kind kind, long now) {
        return binding(village, kind).flatMap(binding ->
                geometry(state, village, binding.anchor, binding.layout, binding.point, now)
                        .map(geometry -> new Active(binding, geometry)));
    }

    Result bind(UUID actor, UUID village, long villageRevision, long expectedRevision,
                Binding proposed, long now) {
        if (opaque || state.readOnly() || !state.canManageVillage(actor, village)) return Result.DENIED;
        if (proposed == null || proposed.layout == null || proposed.point == null) return Result.INVALID;
        if (state.village(village).filter(view -> view.revision() == villageRevision).isEmpty()
                || binding(village, proposed.layout.kind).map(Binding::revision).orElse(0L) != expectedRevision
                || expectedRevision == Long.MAX_VALUE) return Result.STALE;
        if (geometry(state, village, proposed.anchor, proposed.layout, proposed.point, now).isEmpty()) return Result.INVALID;
        var places = villages.computeIfAbsent(village, ignored -> new EnumMap<>(Kind.class));
        places.put(proposed.layout.kind, new Binding(proposed.anchor, proposed.layout, proposed.point.immutable(), expectedRevision + 1));
        state.setDirty();
        return Result.APPLIED;
    }

    static Optional<Geometry> geometry(LivingKingdomsState state, UUID village, UUID anchorId,
                                               Layout layout, BlockPos point, long now) {
        return Optional.ofNullable(inspect(state, village, anchorId, layout, point, now).geometry());
    }

    static Inspection inspect(LivingKingdomsState state, UUID village, UUID anchorId,
                              Layout layout, BlockPos point, long now) {
        var anchor = state.anchors().official(village, layout.role)
                .filter(a -> a.id().equals(anchorId) && state.anchors().mayContinue(a.id(), now)).orElse(null);
        if (anchor == null) return new Inspection(null, Problem.PENDING);
        if (Math.abs((long) point.getX() - anchor.position().getX()) > anchor.range().horizontal
                || Math.abs((long) point.getY() - anchor.position().getY()) > anchor.range().vertical
                || Math.abs((long) point.getZ() - anchor.position().getZ()) > anchor.range().horizontal)
            return new Inspection(null, Problem.PENDING);
        return state.anchors().report(anchor.id()).map(report -> inspect(layout, point, anchor.facing(), report.walkable()))
                .orElseGet(() -> new Inspection(null, Problem.PENDING));
    }

    static Optional<Geometry> geometry(Layout layout, BlockPos point, Direction front, java.util.Set<BlockPos> walkable) {
        return Optional.ofNullable(inspect(layout, point, front, walkable).geometry());
    }

    static Inspection inspect(Layout layout, BlockPos point, Direction front, java.util.Set<BlockPos> walkable) {
        var directions = List.of(front, front.getClockWise(), front.getCounterClockWise(), front.getOpposite());
        if (layout.kind == Kind.RECEPTION) {
            if (!walkable.contains(point)) return new Inspection(null, Problem.WORK_SIDE);
            for (var direction : directions) {
                var access = step(walkable, point, direction);
                if (access != null) return new Inspection(new Geometry(point, null, access, access, null), null);
            }
            return new Inspection(null, Problem.APPROACH);
        }
        // The work surface is clicked at hand height. The adjacent cells are standing positions.
        if (walkable.contains(point)) return new Inspection(null, Problem.SURFACE);
        Problem problem = Problem.WORK_SIDE;
        for (var direction : directions) {
            var work = step(walkable, point, direction);
            if (work == null) continue;
            if (problem == Problem.WORK_SIDE) problem = Problem.APPROACH;
            var approach = step(walkable, work, direction);
            if (approach == null) continue;
            if (layout == Layout.SIDE_BAY) {
                problem = Problem.WAITING;
                var waiting = step(walkable, approach, direction.getClockWise());
                if (waiting == null) waiting = step(walkable, approach, direction.getCounterClockWise());
                if (waiting != null) {
                    var clear = step(walkable, approach, direction);
                    if (clear == null) {
                        var otherSide = step(walkable, approach, direction.getClockWise());
                        if (waiting.equals(otherSide)) otherSide = step(walkable, approach, direction.getCounterClockWise());
                        clear = otherSide;
                    }
                    if (clear != null) return new Inspection(new Geometry(work, null, approach, clear, waiting), null);
                    problem = Problem.APPROACH;
                }
                continue;
            }
            problem = Problem.SECOND_EXIT;
            var assist = step(walkable, point, direction.getOpposite());
            if (assist == null) continue;
            var exit = step(walkable, assist, direction.getOpposite());
            if (exit != null) return new Inspection(new Geometry(work, assist, approach, exit, exit), null);
        }
        return new Inspection(null, problem);
    }

    static boolean surface(net.minecraft.server.level.ServerLevel world, BlockPos point) {
        if (!world.hasChunkAt(point)) return false;
        var block = world.getBlockState(point);
        var shape = block.getCollisionShape(world, point);
        return block.getFluidState().isEmpty() && !shape.isEmpty()
                && shape.max(Direction.Axis.Y) >= 0.5 && shape.max(Direction.Axis.Y) <= 1.0;
    }

    static boolean standing(net.minecraft.server.level.ServerLevel world, BlockPos point) {
        return point != null && world.isPositionEntityTicking(point) && world.hasChunkAt(point)
                && NativeNpcFooting.safe(world.getBlockState(point), world.getBlockState(point.above()),
                        world.getBlockState(point.below()), point);
    }

    static Problem obstruction(net.minecraft.server.level.ServerLevel world, Geometry geometry) {
        if (!standing(world, geometry.work)) return Problem.WORK_SIDE;
        if (!standing(world, geometry.approach)) return Problem.APPROACH;
        if (geometry.assist != null && (!standing(world, geometry.assist) || !standing(world, geometry.exit)))
            return Problem.SECOND_EXIT;
        if (!standing(world, geometry.exit)) return Problem.APPROACH;
        return geometry.waiting != null && !standing(world, geometry.waiting) ? Problem.WAITING : null;
    }

    private static BlockPos step(java.util.Set<BlockPos> walkable, BlockPos from, Direction direction) {
        var next = from.relative(direction);
        if (walkable.contains(next)) return next;
        if (walkable.contains(next.above())) return next.above();
        return walkable.contains(next.below()) ? next.below() : null;
    }

    void load(Tag value) {
        if (value == null) return;
        retained = value.copy();
        if (!(value instanceof CompoundTag root) || root.getIntOr("schema", 0) != 1
                || !(root.get("villages") instanceof CompoundTag rows) || rows.size() > 16384) { opaque = true; return; }
        try {
            for (String key : rows.keySet()) {
                UUID village = UUID.fromString(key);
                if (state.village(village).isEmpty() || !(rows.get(key) instanceof CompoundTag entries) || entries.size() > 2)
                    throw new IllegalArgumentException("Invalid facility village");
                var places = new EnumMap<Kind, Binding>(Kind.class);
                for (String name : entries.keySet()) {
                    Kind kind = Kind.valueOf(name);
                    if (!(entries.get(name) instanceof CompoundTag row)) throw new IllegalArgumentException("Invalid facility");
                    UUID anchor = UUID.fromString(row.getStringOr("anchor", ""));
                    Layout layout = Layout.valueOf(row.getStringOr("layout", ""));
                    long revision = row.getLongOr("revision", 0);
                    int x = row.getIntOr("x", Integer.MAX_VALUE), y = row.getIntOr("y", Integer.MAX_VALUE);
                    int z = row.getIntOr("z", Integer.MAX_VALUE);
                    if (Math.abs((long) x) > 30_000_000L || Math.abs((long) y) > 4096 || Math.abs((long) z) > 30_000_000L)
                        throw new IllegalArgumentException("Invalid facility position");
                    var point = new BlockPos(x, y, z);
                    if (kind != layout.kind || revision <= 0 || anchor.equals(BuildingSessionPolicy.NONE))
                        throw new IllegalArgumentException("Invalid facility data");
                    places.put(kind, new Binding(anchor, layout, point, revision));
                }
                villages.put(village, places);
            }
        } catch (RuntimeException invalid) {
            villages.clear();
            opaque = true;
        }
    }

    Tag toNbt() {
        if (opaque) return retained.copy();
        var root = retained instanceof CompoundTag tag ? tag.copy() : new CompoundTag();
        root.putInt("schema", 1);
        var rows = new CompoundTag();
        villages.forEach((village, places) -> {
            var group = new CompoundTag();
            places.forEach((kind, binding) -> {
                var row = new CompoundTag();
                row.putString("anchor", binding.anchor.toString());
                row.putString("layout", binding.layout.name());
                row.putLong("revision", binding.revision);
                row.putInt("x", binding.point.getX());
                row.putInt("y", binding.point.getY());
                row.putInt("z", binding.point.getZ());
                group.put(kind.name(), row);
            });
            rows.put(village.toString(), group);
        });
        root.put("villages", rows);
        return root;
    }
}
