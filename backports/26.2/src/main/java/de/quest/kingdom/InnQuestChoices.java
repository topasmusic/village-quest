package de.quest.kingdom;

import de.quest.ferry.FerryDiscovery;
import de.quest.network.InnQuestChoicesPayload;
import de.quest.network.InnQuestChoicesPayload.Choice;
import de.quest.network.InnQuestChoicesPayload.Kind;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import de.quest.reward.StoryReward;
import de.quest.reward.StoryRewardService;

/** The menu presents the same checked actions as the innkeeper's conversation. */
final class InnQuestChoices {
    private InnQuestChoices() {}

    static List<Choice> collect(Component conversation) {
        var choices = new LinkedHashMap<String, Choice>();
        collect(conversation, choices);
        return List.copyOf(choices.values());
    }

    private static void collect(Component line, Map<String, Choice> choices) {
        String command = command(line);
        if (command != null) {
            choices.putIfAbsent(command, choice(line, command));
        }
        for (var child : line.getSiblings()) collect(child, choices);
    }

    static MutableComponent withoutChoices(Component line) {
        var clean = command(line) == null ? line.plainCopy().setStyle(line.getStyle()) : Component.empty();
        for (var child : line.getSiblings()) clean.append(withoutChoices(child));
        return clean;
    }

    private static String command(Component line) {
        if (line.getStyle().getClickEvent() instanceof ClickEvent.RunCommand click
                && click.command().startsWith("/vq ") && click.command().length() <= 256) return click.command();
        return null;
    }

    static Choice choice(Component line, String command) {
        var title = title(command);
        var action = line.plainCopy().setStyle(line.getStyle().withClickEvent(null));
        var label = title == null ? action : title.copy().append(" · ").append(action);
        var hover = line.getStyle().getHoverEvent();
        if (hover != null) label.withStyle(style -> style.withHoverEvent(hover));
        var kind = switch (topic(command)) {
            case "phase_report" -> Kind.TURN_IN;
            case "phase_report_locked" -> Kind.LOCKED;
            case "hall_bless", "board_return", "road_return", "supply_return", "masons_return" -> Kind.TURN_IN;
            case "hall_plan", "lw2_bay", "lw2_through", "lw2_local", "lw2_storehouse", "lw2_inn" -> Kind.ACTIVE;
            case "hall_tradition", "lw2_resume" -> Kind.NEW;
            default -> {
                var actionName = topic(command);
                if (specialistTopic(actionName, "offer") || specialistTopic(actionName, "accept")) yield Kind.NEW;
                if (specialistTopic(actionName, "return")) yield Kind.TURN_IN;
                if (specialistTopic(actionName, "continue") || specialistTopic(actionName, "active")) yield Kind.ACTIVE;
                if (actionName.startsWith("ferry.")) {
                    yield switch (actionName.substring(actionName.lastIndexOf('.') + 1)) {
                        case "adventure_charter", "adventure_map", "charter", "map" -> Kind.TURN_IN;
                        case "vault_map", "rune_recovery", "resume_wizard", "recover", "switch" -> Kind.ACTIVE;
                        case "wizard", "accept" -> Kind.NEW;
                        default -> Kind.INFO;
                    };
                }
                yield command.startsWith("/vq market_day ") ? Kind.INFO : Kind.TALK;
            }
        };
        boolean drawing=command.startsWith("/vq drawing ");
        if (drawing && topic(command).equals("return")) kind=Kind.TURN_IN;
        if (drawing && topic(command).equals("accept")) kind=Kind.NEW;
        var reward = switch (topic(command)) {
            case "lw2_return_nela" -> StoryReward.RECEPTION_BELL;
            case "lw2_return_bera" -> StoryReward.MASTER_BUILDER_HAMMER;
            case "lw2_return_tarin" -> StoryReward.TRADER_BOOK;
            case "board_return" -> StoryReward.HISTORIC_GUILD_SIGN;
            case "supply_return" -> StoryReward.RAIN_PROVISIONS;
            case "masons_return" -> StoryReward.MASONS_PLAQUE;
            case "return" -> drawing ? StoryReward.FRAMED_RUIN_DRAWING : null;
            default -> null;
        };
        boolean map = command.endsWith(".vault_map") || command.endsWith(".rune_recovery");
        return new Choice(label, command, map, kind,
                reward==null?List.of():StoryRewardService.previewItems(reward));
    }

    private static String topic(String command) {
        return command.substring(command.lastIndexOf(' ') + 1);
    }

    private static Component title(String command) {
        if (topic(command).equals("phase_report") || topic(command).equals("phase_report_locked"))
            return Component.translatable("quest.village-quest.phase_b.journey.kingdom");
        if (topic(command).startsWith("hall_")) return Component.translatable("quest.village-quest.hall.title");
        var regional=switch (topic(command)) {
            case "board_return" -> "notice_post_story";
            case "road_return" -> "regional_road";
            case "supply_return" -> "regional_supply";
            case "masons_return" -> "regional_masons";
            default -> "";
        };
        if (!regional.isEmpty()) return Component.translatable("message.village-quest."+regional+".title");
        var specialist = switch (topic(command)) {
            case "lw2_bay", "lw2_through" -> "bera";
            case "lw2_local" -> "tarin";
            case "lw2_storehouse", "lw2_inn" -> "nela";
            default -> "";
        };
        if (specialist.isEmpty()) {
            String topic = topic(command);
            for (String action : List.of("offer", "accept", "return", "continue", "active")) {
                if (specialistTopic(topic, action)) specialist = topic.substring(topic.lastIndexOf('_') + 1);
            }
        }
        if (!specialist.isEmpty()) return Component.translatable("message.village-quest.living_world_ii." + specialist + ".title");
        if (command.startsWith("/vq drawing ")) return Component.translatable("quest.village-quest.inn_drawing.title");
        if (command.startsWith("/vq local_story ") && command.contains(" ferry."))
            return FerryDiscovery.text(command.endsWith(".wizard") || command.endsWith(".resume_wizard") ? "wizard.title" : "title");
        return null;
    }

    private static boolean specialistTopic(String topic, String action) {
        String prefix = "lw2_" + action + "_";
        return topic.startsWith(prefix) && switch (topic.substring(prefix.length())) {
            case "bera", "nela", "tarin" -> true;
            default -> false;
        };
    }

    static InnQuestChoicesPayload menu(Component conversation) {
        return menu(conversation, false);
    }

    static InnQuestChoicesPayload menu(Component conversation, boolean includeSingleChoice) {
        var choices = collect(conversation);
        if (choices.isEmpty() || choices.size() > InnQuestChoicesPayload.MAX_CHOICES) return null;
        if (!includeSingleChoice && choices.size() == 1 && choices.getFirst().requirement().getString().isEmpty()) return null;
        return new InnQuestChoicesPayload(choices.stream()
                .sorted(java.util.Comparator.comparing(choice -> !choice.command().endsWith(".vault_map"))).toList());
    }
}
