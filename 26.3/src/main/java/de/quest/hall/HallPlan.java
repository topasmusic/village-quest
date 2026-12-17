package de.quest.hall;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** A versioned building manifest and its associated phase budgets. */
public record HallPlan(Kind kind, String version, BlockPos size, BlockPos entrance,
                       List<Work> work, List<BlockPos> exhibits, List<Map<Identifier, Integer>> costs,
                       BlockPos memoryStone) {
    private static final Identifier MEMORY_STONE = Identifier.parse("village-quest:memory_stone");
    public enum Kind {
        GREAT_HALL, RELICS, MASTERS, KINGS, STORIES, GUILD;

        public String id() { return name().toLowerCase(Locale.ROOT); }

        static Kind read(String id) {
            for (var kind : values()) if (kind.id().equals(id)) return kind;
            return null;
        }
    }

    public record Work(BlockPos pos, Identifier block, Map<String, String> properties, int phase, Identifier material) {
        public BlockState state(Rotation rotation) {
            var registered = BuiltInRegistries.BLOCK.getValue(block);
            if (registered == Blocks.AIR) throw new IllegalArgumentException("Unknown construction block " + block);
            var state = registered.defaultBlockState();
            for (var entry : properties.entrySet()) {
                var property = registered.getStateDefinition().getProperty(entry.getKey());
                if (property == null) throw new IllegalArgumentException("Unknown property " + entry.getKey() + " of " + block);
                state = with(state, property, entry.getValue());
            }
            return state.rotate(rotation);
        }

        private static <T extends Comparable<T>> BlockState with(BlockState state,Property<T> property,String value) {
            return state.setValue(property,property.getValue(value).orElseThrow());
        }
    }

    public record Bounds(BlockPos min, BlockPos max) {
        public boolean contains(BlockPos p) {
            return p.getX() >= min.getX() && p.getX() <= max.getX()
                    && p.getY() >= min.getY() && p.getY() <= max.getY()
                    && p.getZ() >= min.getZ() && p.getZ() <= max.getZ();
        }

        boolean overlaps(Bounds other) {
            return min.getX() <= other.max.getX() && other.min.getX() <= max.getX()
                    && min.getY() <= other.max.getY() && other.min.getY() <= max.getY()
                    && min.getZ() <= other.max.getZ() && other.min.getZ() <= max.getZ();
        }
    }

    private static final class Plans {
        static final Map<Kind, HallPlan> FINISHED_PARTS = load("");
        static final Map<Kind, HallPlan> RAW = rawPlans(FINISHED_PARTS, true);
    }

    private static Map<Kind, HallPlan> rawPlans(Map<Kind, HallPlan> manifests, boolean qa7) {
        var plans = new EnumMap<Kind, HallPlan>(Kind.class);
        manifests.forEach((kind, plan) -> {
            var identity = (plan.version() + ":" + HallMaterialBudget.REVISION).getBytes(StandardCharsets.UTF_8);
            plans.put(kind, new HallPlan(kind, hash(identity), plan.size(), plan.entrance(), plan.work(),
                    plan.exhibits(), HallMaterialBudget.costs(kind, qa7), plan.memoryStone()));
        });
        return Map.copyOf(plans);
    }

    private static final class Qa6Plans {
        static final Map<Kind, HallPlan> MANIFEST = load("unreleased_64/");
        static final Map<Kind, HallPlan> RAW = rawPlans(MANIFEST, false);
    }

    public static HallPlan get(Kind kind) { return Plans.RAW.get(kind); }
    static HallPlan finishedParts(Kind kind) { return Plans.FINISHED_PARTS.get(kind); }

    boolean rawBudget() { return version.equals(get(kind).version()) || version.equals(Qa6Plans.RAW.get(kind).version()); }

    boolean hasChoirConnections() {
        return kind==Kind.GREAT_HALL && size.getX()==29 && size.getY()==27 && size.getZ()>=31;
    }

    Identifier materialGroup(Identifier item) {
        return rawBudget() ? HallMaterialBudget.group(item) : item;
    }

    Identifier repairMaterial(Work step) {
        return !rawBudget() || step.material() == null ? step.material() : HallMaterialBudget.repairMaterial(step.material());
    }

    int repairAmount(Work step) {
        if (step.material() == null) return 0;
        // A mature cluster yields up to sixteen shards with Fortune III.
        return rawBudget() && step.material().equals(Identifier.withDefaultNamespace("amethyst_cluster")) ? 16 : 1;
    }

    private static final class Previous {
        static final Map<Kind, HallPlan> PLANS = load("previous/");
        static final Map<Kind, HallPlan> DETAIL_BASE = load("unreleased_32/");
        static final Map<Kind, HallPlan> REVIEW = load("unreleased_31/");
    }

    private static final class FormerGreatHall {
        static final List<HallPlan> PLANS = List.of(
                load(Kind.GREAT_HALL, "unreleased_41/"),
                load(Kind.GREAT_HALL, "unreleased_40/"),
                load(Kind.GREAT_HALL, "unreleased_38/"), load(Kind.GREAT_HALL, "unreleased_33/"));
    }

    private static final class FormerWings {
        static final Map<Kind, HallPlan> PLANS = Map.of(
                Kind.RELICS, load(Kind.RELICS, "unreleased_52/"),
                Kind.MASTERS, load(Kind.MASTERS, "unreleased_53/"),
                Kind.KINGS, load(Kind.KINGS, "unreleased_54/"),
                Kind.STORIES, load(Kind.STORIES, "unreleased_55/"),
                Kind.GUILD, load(Kind.GUILD, "unreleased_56/"));
    }

    public static HallPlan forVersion(Kind kind, String version) {
        var current = get(kind);
        if (current.version().equals(version)) return current;
        var formerBudget = finishedParts(kind);
        if (formerBudget.version().equals(version)) return formerBudget;
        var qa6Raw = Qa6Plans.RAW.get(kind);
        if (qa6Raw.version().equals(version)) return qa6Raw;
        var qa6Manifest = Qa6Plans.MANIFEST.get(kind);
        if (qa6Manifest.version().equals(version)) return qa6Manifest;
        if (kind == Kind.GREAT_HALL)
            for (var former : FormerGreatHall.PLANS) if (former.version().equals(version)) return former;
        var formerWing = FormerWings.PLANS.get(kind);
        if (formerWing != null && formerWing.version().equals(version)) return formerWing;
        var detailBase = Previous.DETAIL_BASE.get(kind);
        if (detailBase.version().equals(version)) return detailBase;
        var previous = Previous.PLANS.get(kind);
        if (previous.version().equals(version)) return previous;
        var review = Previous.REVIEW.get(kind);
        return review.version().equals(version) ? review : null;
    }

    public BlockPos at(BlockPos origin, Rotation rotation, BlockPos local) {
        return origin.offset(local.subtract(entrance).rotate(rotation));
    }

    public Bounds bounds(BlockPos origin, Rotation rotation) {
        var first = at(origin, rotation, BlockPos.ZERO);
        var last = at(origin, rotation, size.offset(-1, -1, -1));
        return new Bounds(new BlockPos(Math.min(first.getX(), last.getX()), first.getY(), Math.min(first.getZ(), last.getZ())),
                new BlockPos(Math.max(first.getX(), last.getX()), last.getY(), Math.max(first.getZ(), last.getZ())));
    }

    public BlockPos crate(BlockPos origin, Rotation rotation) {
        return origin.offset(new BlockPos(size.getX() / 2 + 1, -1, 0).rotate(rotation));
    }

    public List<BlockPos> chest(BlockPos origin, Rotation rotation, boolean attached) {
        return chest(origin, rotation, attached, false);
    }

    public List<BlockPos> chest(BlockPos origin, Rotation rotation, boolean attached, boolean mirror) {
        // Put the order chest on the outside of a paired wing, away from its neighbour.
        if (attached && mirror) {
            var left = origin.offset(new BlockPos(-size.getX()/2-2, -1, 0).rotate(rotation));
            return List.of(left, left.relative(rotation.rotate(Direction.EAST)));
        }
        var first = attached ? crate(origin, rotation) : origin.offset(new BlockPos(3, -1, -1-entrance.getZ()).rotate(rotation));
        return List.of(first, first.relative(rotation.rotate(Direction.EAST)));
    }

    public static BlockPos approach(BlockPos origin, Rotation rotation) {
        return origin.relative(rotation.rotate(Direction.NORTH));
    }

    public Map<Identifier, Integer> cost(int phase) { return costs.get(phase); }

    int end(int phase) {
        int index = 0;
        while (index < work.size() && work.get(index).phase() <= phase) index++;
        return index;
    }

    private static Map<Kind, HallPlan> load(String folder) {
        var plans = new EnumMap<Kind, HallPlan>(Kind.class);
        for (var kind : Kind.values()) plans.put(kind, load(kind, folder));
        return Map.copyOf(plans);
    }

    private static HallPlan load(Kind kind, String folder) {
        String path = "/data/village-quest/construction/" + folder + kind.id() + ".json";
        try (InputStream input = HallPlan.class.getResourceAsStream(path)) {
            if (input == null) throw new IOException("Missing construction manifest " + path);
            return parse(kind, input.readAllBytes());
        } catch (IOException | NoSuchAlgorithmException | RuntimeException invalid) {
            throw new IllegalStateException("Invalid construction plan " + path, invalid);
        }
    }

    private static HallPlan parse(Kind kind, byte[] bytes) throws NoSuchAlgorithmException {
        var json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        var size = position(json.getAsJsonArray("size"));
        var entrance = position(json.getAsJsonArray("entrance"));
        var footprint = new Bounds(BlockPos.ZERO, size.offset(-1, -1, -1));
        if (!footprint.contains(entrance) || size.getX() > 32 || size.getY() > 32 || size.getZ() > 32)
            throw new IllegalArgumentException("Invalid hall dimensions");
        var work = new ArrayList<Work>();
        var exhibits = new ArrayList<BlockPos>();
        var occupied = new HashSet<BlockPos>();
        BlockPos memoryStone = null;
        var costs = new ArrayList<Map<Identifier, Integer>>();
        for (int phase = 0; phase < 4; phase++) costs.add(new TreeMap<>());
        int section = 0;
        for (var raw : json.getAsJsonArray("work")) {
            var entry = raw.getAsJsonObject();
            var pos = position(entry.getAsJsonArray("pos"));
            var block = Identifier.parse(entry.get("block").getAsString());
            int phase = entry.get("phase").getAsInt();
            if (phase < section || phase >= costs.size() || !footprint.contains(pos) || !occupied.add(pos))
                throw new IllegalArgumentException("Invalid phase or repeated block at " + pos);
            section = phase;
            var properties = new TreeMap<String, String>();
            if (entry.has("properties")) entry.getAsJsonObject("properties").entrySet()
                    .forEach(e -> properties.put(e.getKey(), e.getValue().getAsString()));
            Identifier material = null;
            if (block.getNamespace().equals("minecraft")) {
                var source = BuiltInRegistries.BLOCK.getValue(block);
                if (source == Blocks.AIR || (source instanceof net.minecraft.world.level.block.EntityBlock
                        && source != Blocks.LECTERN && !(source instanceof net.minecraft.world.level.block.WallBannerBlock))
                        || source.asItem() == Items.AIR)
                    throw new IllegalArgumentException("Unsupported construction material " + block);
                material = BuiltInRegistries.ITEM.getKey(source.asItem());
                costs.get(phase).merge(material, 1, Integer::sum);
            } else if (block.equals(MEMORY_STONE)) {
                if (kind != Kind.GREAT_HALL || memoryStone != null)
                    throw new IllegalArgumentException("Unexpected Memory Stone at " + pos);
                memoryStone = pos;
            } else if (!block.equals(Identifier.parse("village-quest:exhibit_plinth"))) {
                throw new IllegalArgumentException("Unsupported furnishing " + block);
            }
            work.add(new Work(pos, block, Map.copyOf(properties), phase, material));
        }
        for (var raw : json.getAsJsonArray("exhibits")) {
            var pos = position(raw.getAsJsonObject().getAsJsonArray("pos"));
            if (!footprint.contains(pos) || !occupied.contains(pos) || exhibits.contains(pos))
                throw new IllegalArgumentException("Invalid exhibit position " + pos);
            exhibits.add(pos);
        }
        if (work.isEmpty() || work.size() > 8192 || costs.stream().anyMatch(Map::isEmpty))
            throw new IllegalArgumentException("Incomplete construction work");
        return new HallPlan(kind, hash(bytes), size, entrance, List.copyOf(work), List.copyOf(exhibits),
                costs.stream().map(Map::copyOf).toList(), memoryStone);
    }

    private static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static BlockPos position(JsonArray row) {
        if (row.size() != 3) throw new IllegalArgumentException("Expected three block coordinates");
        return new BlockPos(row.get(0).getAsInt(), row.get(1).getAsInt(), row.get(2).getAsInt());
    }
}
