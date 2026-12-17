package de.quest.hall;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Overworld ledger. Physical work has its independent receipt in the chunk that contains it. */
final class HallProjects extends SavedData {
    static final SavedDataType<HallProjects> TYPE = new SavedDataType<>(Identifier.parse("village-quest:hall_projects"),
            HallProjects::new, CompoundTag.CODEC.xmap(HallProjects::read, HallProjects::write), DataFixTypes.LEVEL);

    enum Mode { ACTIVE, PAUSED, COMPLETE, CANCELED, ARCHIVED }

    static final class Project {
        final UUID id;
        final UUID owner;
        final HallPlan.Kind kind;
        final String version;
        final BlockPos origin;
        final Rotation rotation;
        UUID parent;
        String connection = "";
        private final List<Map<Identifier, Integer>> delivered = new ArrayList<>();
        final Map<Identifier, Integer> refund = new TreeMap<>();
        int receipt;
        int done;
        int announcedPhases;
        int notifiedPhases;
        final HallWorkClock workClock = new HallWorkClock();
        Mode mode = Mode.ACTIVE;
        boolean blessed;
        boolean doubleCrate;
        boolean mirrorCrate;
        boolean crateCleanup;
        boolean pendingCrate;
        long dedicationUntil;
        BlockPos repairCrate;
        List<Integer> repairs = List.of();
        final Map<Identifier,Integer> repairPaid = new TreeMap<>();
        transient int repairProbe;
        transient long repairNoticeAt;
        int repairSequence;
        transient int probe;
        transient boolean recovered;
        transient long nextWork;
        transient long lastWork = Long.MIN_VALUE;
        BlockPos obstruction;
        transient int finishProbe;

        Project(UUID id, UUID owner, HallPlan.Kind kind, String version, BlockPos origin, Rotation rotation) {
            this.id = id;
            this.owner = owner;
            this.kind = kind;
            this.version = version;
            this.origin = origin.immutable();
            this.rotation = rotation;
            for (int n = 0; n < 4; n++) delivered.add(new TreeMap<>());
        }

        HallPlan plan() {
            var stored = HallPlan.forVersion(kind, version);
            return stored != null ? stored : HallPlan.get(kind);
        }
        boolean current() { return HallPlan.forVersion(kind, version) != null; }
        BlockPos at(BlockPos pos) { return plan().at(origin, rotation, pos); }
        BlockPos crate() { return cratePositions().getFirst(); }
        List<BlockPos> cratePositions() {
            return doubleCrate ? plan().chest(origin, rotation, parent != null, mirrorCrate) : List.of(plan().crate(origin, rotation));
        }
        HallPlan.Bounds bounds() { return plan().bounds(origin, rotation); }

        int completedPhases() {
            if (mode == Mode.COMPLETE) return 4;
            if (!current() || done == 0) return 0;
            var work = plan().work();
            return done < work.size() ? work.get(done).phase() : 3;
        }

        int remaining(Identifier material) {
            int needed = 0;
            for (int i = 0; i < 4; i++) needed += plan().cost(i).getOrDefault(material, 0) - delivered(i, material);
            return needed;
        }

        int delivered(int phase, Identifier material) {
            if (!material.equals(HallMaterialBudget.LOGS) && !material.equals(HallMaterialBudget.WOOL))
                return delivered.get(phase).getOrDefault(material, 0);
            return delivered.get(phase).entrySet().stream().filter(row -> material.equals(plan().materialGroup(row.getKey())))
                    .mapToInt(Map.Entry::getValue).sum();
        }

        boolean funded(int phase) {
            var plan = plan();
            if (!plan.rawBudget()) return plan.cost(phase).equals(delivered.get(phase));
            return plan.cost(phase).entrySet().stream().allMatch(row -> delivered(phase, row.getKey()) == row.getValue());
        }

        int fundedRun() {
            var plan = plan();
            if (done >= plan.work().size()) return 0;
            int phase = plan.work().get(done).phase();
            int end = done;
            for (; phase < 4 && funded(phase); phase++) end = plan.end(phase);
            return end - done;
        }

        boolean accept(int sequence, Identifier material, int count) {
            return accept(sequence, Map.of(material, count));
        }

        boolean accept(int sequence, Map<Identifier, Integer> materials) {
            if (sequence < 1 || materials.isEmpty() || materials.values().stream().anyMatch(count -> count <= 0)) return false;
            if (sequence <= receipt) return true;
            if (receipt == Integer.MAX_VALUE || sequence != receipt + 1 || (mode != Mode.ACTIVE && mode != Mode.PAUSED))
                return false;
            var groups = grouped(materials);
            if (groups == null || groups.entrySet().stream().anyMatch(row -> row.getValue() > remaining(row.getKey())))
                return false;
            // The same variant allocation is reconstructed if a saved transfer is replayed.
            new TreeMap<>(materials).forEach(this::credit);
            receipt = sequence;
            return true;
        }

        private void credit(Identifier material, int count) {
            var group = plan().materialGroup(material);
            for (int phase = 0; phase < 4 && count > 0; phase++) {
                int amount = Math.min(count, plan().cost(phase).getOrDefault(group, 0) - delivered(phase, group));
                if (amount > 0) delivered.get(phase).merge(material, amount, Integer::sum);
                count -= amount;
            }
        }

        Map<Identifier, Integer> grouped(Map<Identifier, Integer> actual) {
            var groups = new TreeMap<Identifier, Integer>();
            for (var entry : actual.entrySet()) {
                var group = plan().materialGroup(entry.getKey());
                if (group == null || entry.getValue() < 1 || entry.getValue() > 8192) return null;
                groups.merge(group, entry.getValue(), Integer::sum);
            }
            return groups;
        }

        boolean escrowRepair(int sequence,List<Integer> indices,Map<Identifier,Integer> cost) {
            if (sequence <= receipt) return sequence > 0;
            if (mode != Mode.COMPLETE || receipt == Integer.MAX_VALUE || sequence != receipt + 1 || !repairs.isEmpty()
                    || indices.isEmpty() || indices.size() > HallRestoration.LIMIT
                    || indices.stream().anyMatch(i -> i < 0 || i >= plan().work().size())
                    || indices.stream().distinct().count() != indices.size()
                    || !HallRestoration.cost(this,indices).equals(grouped(cost))) return false;
            repairs = List.copyOf(indices);
            repairSequence = sequence;
            repairPaid.putAll(cost);
            receipt = sequence;
            return true;
        }

        boolean reimburse(int sequence, Identifier item, int count) {
            if (sequence < 1 || count < 1 || receipt == Integer.MAX_VALUE) return false;
            if (sequence <= receipt) return true;
            int available = refund.getOrDefault(item, 0);
            if (sequence != receipt + 1 || (mode != Mode.CANCELED && mode != Mode.COMPLETE) || count > available) return false;
            if (count == available) refund.remove(item);
            else refund.put(item, available - count);
            receipt = sequence;
            return true;
        }

        Map<Identifier, Integer> refundable(int placed) {
            return refundable(index -> index < placed);
        }

        Map<Identifier, Integer> refundable(java.util.function.IntPredicate placed) {
            if (plan().rawBudget()) return rawRefundable(placed);
            var unused = new TreeMap<Identifier, Integer>();
            delivered.forEach(phase -> phase.forEach((material, count) -> unused.merge(material, count, Integer::sum)));
            for (int i = 0; i < plan().work().size(); i++) {
                if (!placed.test(i)) continue;
                var material = plan().work().get(i).material();
                if (material != null) unused.merge(material, -1, Integer::sum);
            }
            unused.values().removeIf(count -> count <= 0);
            return unused;
        }

        private Map<Identifier, Integer> rawRefundable(java.util.function.IntPredicate placed) {
            var plan = plan();
            var unused = new TreeMap<Identifier, Integer>();
            int start = 0;
            for (int phase = 0; phase < 4; phase++) {
                int end = plan.end(phase);
                int billable = 0, built = 0;
                for (int index = start; index < end; index++) {
                    if (plan.work().get(index).material() == null) continue;
                    billable++;
                    if (placed.test(index)) built++;
                }
                var actual = new TreeMap<>(delivered.get(phase));
                if (built > 0) {
                    for (var row : plan.cost(phase).entrySet()) {
                        // Charge the rounded-up share of each phase budget for physical work already performed.
                        int used = Math.ceilDiv(row.getValue() * built, billable);
                        consume(actual, row.getKey(), used);
                    }
                }
                actual.forEach((item, count) -> unused.merge(item, count, Integer::sum));
                start = end;
            }
            return unused;
        }

        void consume(TreeMap<Identifier, Integer> actual, Identifier group, int count) {
            for (var it = actual.entrySet().iterator(); it.hasNext() && count > 0;) {
                var row = it.next();
                if (!group.equals(plan().materialGroup(row.getKey()))) continue;
                int used = Math.min(count, row.getValue());
                if (used == row.getValue()) it.remove();
                else row.setValue(row.getValue() - used);
                count -= used;
            }
        }

        private CompoundTag write() {
            var out = new CompoundTag();
            out.putString("owner", owner.toString());
            out.putString("type", kind.id());
            out.putString("plan", version);
            out.putLong("entrance", origin.asLong());
            out.putString("rotation", rotation.name());
            if (parent != null) {
                out.putString("parent", parent.toString());
                out.putString("connection", connection);
            }
            out.putInt("receipt", receipt);
            out.putInt("done", done);
            out.putInt("announcedPhases", announcedPhases);
            out.putInt("notifiedPhases", notifiedPhases);
            if (workClock.observed >= 0) {
                out.putLong("workClock", workClock.observed);
                out.putInt("workCredit", workClock.credit);
            }
            if (obstruction != null) out.putLong("obstruction", obstruction.asLong());
            out.putString("mode", mode.name());
            out.putBoolean("blessed", blessed);
            if (mirrorCrate) out.putBoolean("mirrorCrate", true);
            if (doubleCrate) out.putBoolean("doubleCrate", true);
            if (crateCleanup) out.putBoolean("crateCleanup", true);
            if (pendingCrate) out.putBoolean("pendingCrate",true);
            if (dedicationUntil > 0) out.putLong("dedicationUntil",dedicationUntil);
            if (repairCrate != null) out.putLong("repairCrate",repairCrate.asLong());
            if (!repairs.isEmpty()) {
                out.putIntArray("repairs",repairs.stream().mapToInt(Integer::intValue).toArray());
                out.put("repairPaid",amounts(repairPaid));
                out.putInt("repairSequence",repairSequence);
            }
            for (int phase = 0; phase < 4; phase++) out.put("section" + phase, amounts(delivered.get(phase)));
            out.put("refund", amounts(refund));
            return out;
        }

        private static Project read(UUID id, CompoundTag in) {
            var kind = HallPlan.Kind.read(in.getStringOr("type", ""));
            if (kind == null) throw new IllegalArgumentException("Unknown hall type");
            var project = new Project(id, UUID.fromString(in.getStringOr("owner", "")), kind, in.getStringOr("plan", ""),
                    BlockPos.of(in.getLong("entrance").orElseThrow()), Rotation.valueOf(in.getStringOr("rotation", "")));
            project.receipt = in.getInt("receipt").orElseThrow();
            project.done = in.getInt("done").orElseThrow();
            project.mode = Mode.valueOf(in.getStringOr("mode", ""));
            project.announcedPhases = in.getInt("announcedPhases")
                    .orElseGet(() -> project.done > 0 && project.done <= project.plan().work().size() ? project.completedPhases() : 0);
            project.notifiedPhases = in.getIntOr("notifiedPhases", project.announcedPhases);
            project.workClock.observed = in.getLongOr("workClock", -1);
            project.workClock.credit = Math.clamp(in.getIntOr("workCredit", 0), 0, 2_000_000);
            project.obstruction = in.getLong("obstruction").map(BlockPos::of).orElse(null);
            if (project.announcedPhases < 0 || project.announcedPhases > 4
                    || project.notifiedPhases < 0 || project.notifiedPhases > project.announcedPhases)
                throw new IllegalArgumentException("Invalid hall phase receipt");
            project.blessed = in.getBooleanOr("blessed", false);
            project.mirrorCrate = in.getBooleanOr("mirrorCrate", false);
            project.doubleCrate = in.getBooleanOr("doubleCrate", false);
            project.crateCleanup = in.getBooleanOr("crateCleanup", false);
            project.pendingCrate=in.getBooleanOr("pendingCrate",false);
            project.dedicationUntil = in.getLongOr("dedicationUntil",0);
            project.repairCrate = in.getLong("repairCrate").map(BlockPos::of).orElse(null);
            project.repairs = java.util.Arrays.stream(in.getIntArray("repairs").orElseGet(() -> new int[0])).boxed().toList();
            if (project.repairs.size()>HallRestoration.LIMIT || project.repairs.stream().anyMatch(i -> i<0 || i>8192)
                    || project.repairs.stream().distinct().count()!=project.repairs.size())
                throw new IllegalArgumentException("Invalid hall repair order");
            readAmounts(in.getCompoundOrEmpty("repairPaid"),project.repairPaid);
            project.repairSequence = in.getIntOr("repairSequence",project.receipt);
            if (in.contains("parent")) {
                project.parent = UUID.fromString(in.getStringOr("parent", ""));
                project.connection = in.getStringOr("connection", "");
                if (!List.of("east","west","rear","east_choir","west_choir").contains(project.connection)) throw new IllegalArgumentException("Invalid connection");
            }
            if (project.receipt < 0 || project.done < 0 || project.done > 8192) throw new IllegalArgumentException("Invalid progress");
            for (int phase = 0; phase < 4; phase++) readAmounts(in.getCompoundOrEmpty("section" + phase), project.delivered.get(phase));
            readAmounts(in.getCompoundOrEmpty("refund"), project.refund);
            if (project.current() && project.plan().rawBudget()) {
                for (int phase = 0; phase < 4; phase++) {
                    var credited = project.grouped(project.delivered.get(phase));
                    var required = project.plan().cost(phase);
                    if (credited == null || credited.entrySet().stream()
                            .anyMatch(row -> row.getValue() > required.getOrDefault(row.getKey(), 0)))
                        throw new IllegalArgumentException("Invalid raw hall delivery");
                }
                if (!project.repairs.isEmpty()
                        && !HallRestoration.cost(project, project.repairs).equals(project.grouped(project.repairPaid)))
                    throw new IllegalArgumentException("Invalid raw hall repair receipt");
            }
            return project;
        }

        private static CompoundTag amounts(Map<Identifier, Integer> source) {
            var out = new CompoundTag();
            source.forEach((id, count) -> out.putInt(id.toString(), count));
            return out;
        }

        private static void readAmounts(CompoundTag data, Map<Identifier, Integer> target) {
            for (var name : data.keySet()) {
                int count = data.getIntOr(name, -1);
                if (count < 1 || count > 8192) throw new IllegalArgumentException("Invalid material amount");
                target.put(Identifier.parse(name), count);
            }
        }
    }

    private final LinkedHashMap<UUID, Project> projects = new LinkedHashMap<>();
    private CompoundTag unreadable;
    transient int roundRobin;
    transient int repairRoundRobin;

    static HallProjects get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    boolean readable() { return unreadable == null; }
    List<Project> projects() { return List.copyOf(projects.values()); }
    Project project(UUID id) { return projects.get(id); }

    Project owned(UUID owner, HallPlan.Kind kind) {
        return projects.values().stream().filter(p -> p.owner.equals(owner) && p.kind == kind
                && p.mode != Mode.CANCELED && p.mode != Mode.ARCHIVED).findFirst().orElse(null);
    }

    void add(Project project) {
        if (!readable() || projects.putIfAbsent(project.id, project) != null) throw new IllegalStateException("Project identity");
        setDirty();
    }

    void dropReservation(Project project) {
        if (project.pendingCrate && projects.remove(project.id,project)) setDirty();
    }

    CompoundTag write() {
        if (!readable()) return unreadable.copy();
        var data = new CompoundTag();
        data.putInt("schema", 1);
        var rows = new CompoundTag();
        projects.forEach((id, project) -> rows.put(id.toString(), project.write()));
        data.put("projects", rows);
        return data;
    }

    static HallProjects read(CompoundTag data) {
        var ledger = new HallProjects();
        try {
            if (data.getIntOr("schema", 0) != 1) throw new IllegalArgumentException("Unknown hall format");
            var rows = data.getCompound("projects").orElseThrow();
            for (var name : rows.keySet()) {
                var id = UUID.fromString(name);
                ledger.projects.put(id, Project.read(id, rows.getCompound(name).orElseThrow()));
            }
        } catch (RuntimeException invalid) {
            ledger.projects.clear();
            ledger.unreadable = data.copy();
        }
        return ledger;
    }
}
