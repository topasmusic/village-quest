package de.quest.hall;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Raw budgets are independent of the block manifests. Changing a published budget needs a new revision. */
public final class HallMaterialBudget {
    static final String REVISION = "raw-materials-1";
    public static final Identifier LOGS = Identifier.parse("village-quest:hall_logs");
    public static final Identifier WOOL = Identifier.parse("village-quest:hall_wool");

    private static final Set<String> LOG_TYPES = Set.of("oak_log", "spruce_log", "birch_log", "jungle_log",
            "acacia_log", "dark_oak_log", "mangrove_log", "cherry_log", "pale_oak_log");
    private static final Set<String> WOOL_TYPES = Set.of("white_wool", "orange_wool", "magenta_wool",
            "light_blue_wool", "yellow_wool", "lime_wool", "pink_wool", "gray_wool", "light_gray_wool",
            "cyan_wool", "purple_wool", "blue_wool", "brown_wool", "green_wool", "red_wool", "black_wool");

    private HallMaterialBudget() {}

    static List<Map<Identifier, Integer>> costs(HallPlan.Kind kind) {
        return costs(kind, true);
    }

    static List<Map<Identifier, Integer>> costs(HallPlan.Kind kind, boolean qa7) {
        return switch (kind) {
            case GREAT_HALL -> List.of(
                    phase(qa7?"cobblestone=272 andesite=32 logs=32":"cobblestone=256 andesite=32 logs=32"),
                    phase(qa7?"cobblestone=544 logs=256 andesite=176 sand=128 wool=32 clay_ball=32"
                            :"cobblestone=512 logs=256 andesite=160 sand=128 wool=32 clay_ball=32"),
                    phase("cobblestone=192 logs=192 andesite=64 sand=64 deepslate=64"),
                    phase("cobblestone=64 logs=32 wool=32 clay_ball=32 iron_ingot=32 coal=32 leather=16 paper=32"));
            case RELICS -> List.of(
                    phase("deepslate=64 tuff=32 andesite=16 clay_ball=16"),
                    phase("tuff=96 deepslate=64 logs=16 sand=32 amethyst_shard=16"),
                    phase("deepslate=64 blackstone=32 sand=16"),
                    phase("iron_ingot=8 coal=8"));
            case MASTERS -> List.of(
                    phase("cobblestone=64 logs=48 andesite=16"),
                    phase("cobblestone=64 logs=80 clay_ball=48 sand=32"),
                    phase("logs=112 sand=8"),
                    phase("iron_ingot=16 coal=8 wool=8"));
            case KINGS -> List.of(
                    phase("andesite=48 diorite=32 cobblestone=32 logs=32 clay_ball=16"),
                    phase("cobblestone=160 andesite=32 diorite=16 logs=48 sand=32 wool=16 clay_ball=16"),
                    phase("logs=128"),
                    phase("iron_ingot=8 coal=8 wool=8"));
            case STORIES -> List.of(
                    phase("cobblestone=64 logs=64"),
                    phase("tuff=96 cobblestone=16 logs=88 sand=32"),
                    phase("logs=112"),
                    phase("logs=16 book=32 iron_ingot=8 coal=8 wool=8"));
            case GUILD -> List.of(
                    phase("tuff=80 logs=48 clay_ball=16 andesite=16"),
                    phase("tuff=80 logs=88 sand=48 andesite=32 cobblestone=32 wool=16"),
                    phase("logs=112"),
                    phase("iron_ingot=8 coal=8 paper=16 wool=8"));
        };
    }

    private static Map<Identifier, Integer> phase(String budget) {
        var result = new TreeMap<Identifier, Integer>();
        for (String line : budget.split(" ")) {
            var pair = line.split("=");
            var group = switch (pair[0]) {
                case "logs" -> LOGS;
                case "wool" -> WOOL;
                default -> Identifier.withDefaultNamespace(pair[0]);
            };
            result.put(group, Integer.parseInt(pair[1]));
        }
        return Map.copyOf(result);
    }

    static Identifier group(Identifier item) {
        if (item.equals(LOGS) || item.equals(WOOL)) return null;
        if (item.getNamespace().equals("minecraft")) {
            if (LOG_TYPES.contains(item.getPath())) return LOGS;
            if (WOOL_TYPES.contains(item.getPath())) return WOOL;
        }
        return item;
    }

    public static Identifier example(Identifier group) {
        if (group.equals(LOGS)) return Identifier.withDefaultNamespace("oak_log");
        if (group.equals(WOOL)) return Identifier.withDefaultNamespace("white_wool");
        return group;
    }

    public static Component name(Identifier group) {
        if (group.equals(LOGS)) return HallService.text("material_group.logs");
        if (group.equals(WOOL)) return HallService.text("material_group.wool");
        return new ItemStack(BuiltInRegistries.ITEM.getValue(group)).getHoverName();
    }

    static Identifier repairMaterial(Identifier original) {
        String path = original.getPath();
        if (path.endsWith("_banner") || path.endsWith("_wool") || path.endsWith("_carpet")) return WOOL;
        if (path.endsWith("_log") || path.endsWith("_planks") || path.endsWith("_fence") || path.endsWith("_trapdoor")
                || LOG_TYPES.stream().anyMatch(log -> path.startsWith(log.substring(0, log.length() - 3)))
                || Set.of("lectern", "crafting_table", "fletching_table", "smithing_table", "note_block").contains(path))
            return LOGS;
        String material;
        if (path.contains("glass")) material = "sand";
        else if (path.contains("terracotta") || path.contains("candle")) material = "clay_ball";
        else if (path.contains("concrete")) material = "sand";
        else if (path.equals("sea_lantern")) material = "sand";
        else if (path.contains("lantern") || path.contains("chain") || path.equals("iron_bars")) material = "iron_ingot";
        else if (path.contains("amethyst")) material = "amethyst_shard";
        else if (path.contains("tuff")) material = "tuff";
        else if (path.contains("deepslate")) material = "deepslate";
        else if (path.contains("blackstone")) material = "blackstone";
        else if (path.contains("andesite")) material = "andesite";
        else if (path.contains("diorite")) material = "diorite";
        else if (path.contains("bookshelf")) material = "book";
        else material = "cobblestone";
        return Identifier.withDefaultNamespace(material);
    }
}
