package de.quest.client.screen;

import de.quest.network.JourneyPayload.Node;
import de.quest.network.JourneyPayload.Path;
import de.quest.network.JourneyPayload.Status;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.network.chat.Component;

/** Presentation of the server's Journey snapshot. Each milestone keeps its original identity and state. */
final class JourneyChapters {
    enum Chapter {
        NEXT, GETTING_STARTED, MAIN_STORY, VILLAGE_ACTIVITIES, ENCOUNTERS,
        RUNE_VISION, EXPEDITIONS,
        FOUNDING, DIPLOMACY, KINGDOM_STORIES, GUILD_ORIGINS, RELICS, TRADE_ROUTES, VILLAGE_STORIES, COMMISSIONS, CONCORD,
        GREAT_HALL, HALL_EXTENSIONS, COLLECTIONS, LIVING_LEGEND, REPEATABLE, COMPLETED;

        String key() { return "chapter." + name().toLowerCase(Locale.ROOT); }
    }

    record Section(Chapter chapter, List<Node> rows, int done, int total) {}

    private static final String RUNES = "screen.village-quest.journal.journey.expedition_runes";
    private static final String ODRAN = "special:ferry_wizard";
    private static final Set<String> UNLOCKS = Set.of("village:intro", "story:failing_harvest", "story:silent_forge",
            "story:market_road_troubles", "story:restless_pens", "story:living_kingdoms", "story:crowns_and_compacts",
            ODRAN, "explorer:milestone:2", "explorer:expedition:0",
            "guild:concord", "hall:great_hall");

    private JourneyChapters() {}

    static List<Section> sections(Path path, List<Node> milestones) {
        var result = new ArrayList<Section>();
        result.add(new Section(Chapter.NEXT, recommendations(path, milestones), 0, 0));
        var groups = new EnumMap<Chapter, List<Node>>(Chapter.class);
        for (var node : milestones) groups.computeIfAbsent(chapter(node), ignored -> new ArrayList<>()).add(node);
        groups.forEach((chapter, all) -> {
            var pending = all.stream().filter(row -> row.status() != Status.COMPLETED).toList();
            if (!pending.isEmpty()) {
                var displayed = chapter==Chapter.ENCOUNTERS ? groupEncounters(pending)
                        : concealExpeditions(path,pending,milestones);
                result.add(new Section(chapter, displayed, all.size() - pending.size(),
                        chapter == Chapter.REPEATABLE ? 0 : all.size()));
            }
        });
        var completed = milestones.stream().filter(row -> !row.repeatable() && row.status() == Status.COMPLETED).toList();
        if (!completed.isEmpty()) result.add(new Section(Chapter.COMPLETED, completed, completed.size(), completed.size()));
        return List.copyOf(result);
    }

    static List<Node> groupEncounters(List<Node> pending) {
        var groups = new java.util.LinkedHashMap<Component,List<Node>>();
        for (var row : pending) {
            if (unknownContact(row)) groups.computeIfAbsent(row.hint(),ignored -> new ArrayList<>()).add(row);
        }
        var visible = new ArrayList<Node>();
        var shown = new java.util.HashSet<Component>();
        for (var row : pending) {
            var group = unknownContact(row) ? groups.get(row.hint()) : null;
            if (group==null || group.size()<2) {
                visible.add(row);
            } else if (shown.add(row.hint())) {
                var contact=(net.minecraft.network.chat.contents.TranslatableContents)row.hint().getContents();
                visible.add(new Node(row.path(),Status.UNKNOWN,
                        Component.translatable("screen.village-quest.journal.journey.unknown_encounters",contact.getArgs()[0],group.size()),
                        row.hint()).identified("ui:encounters:"+group.getFirst().id()));
            }
        }
        return List.copyOf(visible);
    }

    private static boolean unknownContact(Node row) {
        return row.status()==Status.UNKNOWN && row.id().startsWith("special:friend:")
                && row.hint().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                && text.getKey().equals("screen.village-quest.journal.journey.guest_contact") && text.getArgs().length==1;
    }

    static List<Node> recommendations(Path path, List<Node> milestones) {
        var actionable = milestones.stream().filter(node -> priority(node) < 7).toList();
        boolean hasMilestone = actionable.stream().anyMatch(node -> !node.repeatable());
        var ordered = actionable.stream()
                .filter(node -> !hasMilestone || !node.repeatable() || node.status() == Status.READY)
                .sorted(Comparator.comparingInt(JourneyChapters::priority).thenComparing(Node::id))
                .limit(2).toList();
        if (!ordered.isEmpty()) return ordered;
        if (path == Path.EXPLORER) {
            var lesson = milestones.stream().filter(node -> node.id().equals(ODRAN) && node.status() != Status.COMPLETED)
                    .findFirst();
            if (lesson.isPresent()) return List.of(lesson.get());
        }
        return milestones.stream().filter(node -> !node.repeatable() && node.status() == Status.LOCKED
                && !node.hint().equals(Component.empty())).limit(1).toList();
    }

    private static int priority(Node node) {
        if (node.status() == Status.READY) return 0;
        if (node.repeatable()) return node.status() == Status.ACTIVE || node.status() == Status.AVAILABLE ? 6 : 7;
        return switch (node.status()) {
            case ACTIVE -> node.id().startsWith("story:") ? 1 : 2;
            case AVAILABLE -> UNLOCKS.contains(node.id()) ? 3 : 4;
            case PAUSED -> 5;
            default -> 7;
        };
    }

    private static List<Node> concealExpeditions(Path path, List<Node> pending, List<Node> milestones) {
        if (path != Path.EXPLORER) return pending;
        var visible = new ArrayList<Node>();
        boolean hidden = false;
        for (var node : pending) {
            boolean branch = node.id().startsWith("explorer:expedition:") || node.id().startsWith("explorer:milestone:");
            if (branch && node.status() == Status.UNKNOWN && node.hint().equals(Component.translatable(RUNES))) {
                hidden = true;
            } else {
                visible.add(node);
            }
        }
        boolean trained = milestones.stream().anyMatch(node -> node.id().equals(ODRAN) && node.status()==Status.COMPLETED);
        if (hidden) visible.add(new Node(path, Status.UNKNOWN,
                Component.translatable("screen.village-quest.journal.journey.further_expeditions"),
                Component.translatable(trained ? "screen.village-quest.journal.journey.expedition_discover" : RUNES))
                .identified("ui:further_expeditions"));
        return List.copyOf(visible);
    }

    static Chapter chapter(Node node) {
        if (node.repeatable()) return Chapter.REPEATABLE;
        String id = node.id();
        return switch (node.path()) {
            case VILLAGE -> id.equals("village:intro") ? Chapter.GETTING_STARTED
                    : id.startsWith("story:") ? Chapter.MAIN_STORY
                    : id.startsWith("special:friend:") || id.equals("special:raphael") ? Chapter.ENCOUNTERS : Chapter.VILLAGE_ACTIVITIES;
            case EXPLORER -> id.equals(ODRAN) ? Chapter.RUNE_VISION : Chapter.EXPEDITIONS;
            case KINGDOM -> id.equals("story:living_kingdoms") ? Chapter.FOUNDING
                    : id.equals("story:crowns_and_compacts") ? Chapter.DIPLOMACY : Chapter.KINGDOM_STORIES;
            case GUILD -> id.equals("guild:concord") ? Chapter.CONCORD
                    : id.startsWith("special:") || id.startsWith("artifact:") ? Chapter.RELICS
                    : id.startsWith("story:commission:") ? Chapter.COMMISSIONS
                    : id.startsWith("story:local:") ? Chapter.VILLAGE_STORIES
                    : id.startsWith("guild:afterstory:") ? Chapter.TRADE_ROUTES : Chapter.GUILD_ORIGINS;
            case LEGEND -> id.equals("hall:great_hall") ? Chapter.GREAT_HALL
                    : id.equals("hall:collection") ? Chapter.COLLECTIONS
                    : id.startsWith("hall:") ? Chapter.HALL_EXTENSIONS : Chapter.LIVING_LEGEND;
        };
    }
}
