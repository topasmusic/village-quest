package de.quest.kingdom;

import de.quest.entity.KingdomNpcEntity;
import de.quest.network.InnQuestChoicesPayload;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Moves Village Quest system-message actions to a bounded, private menu. */
public final class QuestActionDialogs {
    private static final int DURATION = 20*120;
    private record Session(UUID token, ServerLevel world, UUID speaker, long offered,
                           Component heading, Component dialogue, Identifier portrait, List<InnQuestChoicesPayload.Choice> choices,
                           InnQuestChoicesPayload.Destination destination) {}
    private static final WeakHashMap<ServerPlayer,Session> SESSIONS = new WeakHashMap<>();
    private static final class Conversation {
        final ServerPlayer player;
        final Entity speaker;
        final boolean selected;
        InnQuestChoicesPayload menu;
        final List<Component> feedback = new java.util.ArrayList<>();

        Conversation(ServerPlayer player, Entity speaker, boolean selected) {
            this.player = player;
            this.speaker = speaker;
            this.selected = selected;
        }
    }

    private static final ThreadLocal<Conversation> CONVERSATION = new ThreadLocal<>();
    private QuestActionDialogs() {}

    public static Component moveFromChat(ServerPlayer player, Component message, boolean overlay) {
        var world = player.level();
        if (!world.getServer().isSameThread() || player.connection == null) return message;
        var context = conversation(player);
        if (context == null || !ServerPlayNetworking.canSend(player, InnQuestChoicesPayload.ID)) return message;
        if (overlay && !context.selected) return message;
        var actions = new LinkedHashMap<String, InnQuestChoicesPayload.Choice>();
        var clean = overlay || context.speaker == null ? message : strip(message, actions, 0);
        if (!actions.isEmpty()) {
            context.menu = merge(context.menu, new InnQuestChoicesPayload(
                    Component.translatable("screen.village-quest.quest_dialog.title"), clean,
                    InnQuestChoicesPayload.NO_PORTRAIT, List.copyOf(actions.values())));
        } else if (context.selected && !clean.getString().isBlank() && context.feedback.size() < 12) {
            context.feedback.add(clean);
        } else return message;
        return context.selected ? Component.empty() : clean;
    }

    public static void withSpeaker(ServerPlayer player, Entity speaker, Runnable interaction) {
        var enclosing = conversation(player);
        if (enclosing != null && enclosing.speaker == speaker) {
            interaction.run();
            return;
        }
        var context = new Conversation(player, speaker, false);
        within(context, interaction);
        if (context.menu != null) publish(player, context.menu, speaker);
    }

    private static void within(Conversation context, Runnable action) {
        var previous = CONVERSATION.get();
        CONVERSATION.set(context);
        try { action.run(); }
        finally {
            if (previous == null) CONVERSATION.remove();
            else CONVERSATION.set(previous);
        }
    }

    private static Conversation conversation(ServerPlayer player) {
        var context = CONVERSATION.get();
        return context != null && context.player == player ? context : null;
    }

    public static Entity speaker(ServerPlayer player) {
        var context = conversation(player);
        return context == null ? null : context.speaker;
    }

    static boolean selectedReply(ServerPlayer player, Entity speaker) {
        var context = conversation(player);
        return context != null && context.selected && context.speaker == speaker;
    }

    static boolean addToRecent(ServerPlayer player, Entity npc, InnQuestChoicesPayload.Choice choice) {
        var context = conversation(player);
        if (context == null || context.speaker != npc || context.menu == null) return false;
        send(player, new InnQuestChoicesPayload(context.menu.heading(), Component.empty(),
                context.menu.portrait(), List.of(choice)), npc);
        return true;
    }

    static void send(ServerPlayer player, InnQuestChoicesPayload menu, Entity speaker) {
        var context = conversation(player);
        if (context != null && (speaker == null || context.speaker == speaker)) context.menu = merge(context.menu, menu);
        else publish(player, menu, speaker);
    }

    static InnQuestChoicesPayload merge(InnQuestChoicesPayload previous, InnQuestChoicesPayload menu) {
        if (previous == null) return menu;
        var choices = new LinkedHashMap<String, InnQuestChoicesPayload.Choice>();
        for (var option : previous.choices()) choices.put(option.command(), option);
        for (var option : menu.choices()) choices.put(option.command(), option);
        var ordered = choices.values().stream().sorted(java.util.Comparator.comparing(InnQuestChoicesPayload.Choice::kind))
                .limit(InnQuestChoicesPayload.MAX_CHOICES).toList();
        return new InnQuestChoicesPayload(previous.heading(), join(previous.dialogue(), menu.dialogue()),
                previous.portrait(), ordered, previous.conversation() || menu.conversation(),
                previous.idleOnly() && menu.idleOnly(), menu.destination() == InnQuestChoicesPayload.Destination.NONE
                        ? previous.destination() : menu.destination());
    }

    private static Component join(Component first, Component second) {
        if (first.getString().isBlank()) return second;
        if (second.getString().isBlank() || first.equals(second)) return first;
        return first.copy().append(Component.literal("\n")).append(second);
    }

    private static void publish(ServerPlayer player, InnQuestChoicesPayload menu, Entity speaker) {
        var world = player.level();
        var token = UUID.randomUUID();
        UUID body = speaker == null ? null : speaker.getUUID();
        var portrait = speaker == null ? menu.portrait() : NpcPortrait.texture(speaker);
        Component heading = speaker == null ? menu.heading() : speaker.getDisplayName();
        var original = menu.choices();
        SESSIONS.put(player, new Session(token, world, body, world.getGameTime(), heading, menu.dialogue(), portrait, original,
                menu.destination()));
        var choices = new java.util.ArrayList<InnQuestChoicesPayload.Choice>(original.size());
        for (int i = 0; i < original.size(); i++) {
            var choice = original.get(i);
            choices.add(new InnQuestChoicesPayload.Choice(choice.label(), "/vq _dialog " + token + " " + i,
                    choice.mapIcon(), choice.kind(), choice.rewards()));
        }
        ServerPlayNetworking.send(player, new InnQuestChoicesPayload(heading, menu.dialogue(), portrait, choices,
                body != null || menu.conversation(), menu.idleOnly(), menu.destination(), identity(world, speaker)));
    }

    private static Component identity(ServerLevel world, Entity speaker) {
        if (!(speaker instanceof KingdomNpcEntity npc)) return Component.empty();
        var person = KingdomNpcService.available(world, npc).orElse(null);
        if (person == null) return Component.empty();
        if (person.guest() >= 0) return Component.translatable(TEXT + "role.guest");
        var role = Component.translatable(TEXT + "role." + person.role().name().toLowerCase(java.util.Locale.ROOT));
        if (person.visit() != null || person.presence() == KingdomPersonRegistry.Presence.VISITING)
            return Component.translatable(TEXT + "visiting", role);
        return LivingKingdomsState.get(world.getServer()).village(person.village())
                .<Component>map(village -> role.copy().append(" · ").append(village.name())).orElse(role);
    }

    public record Selection(boolean close, Component feedback) {}
    private static final String TEXT = "screen.village-quest.quest_dialog.";

    public static int choose(ServerPlayer player, String token, int index) {
        var result = select(player, token, index);
        if (player != null && !result.feedback().getString().isBlank()) player.sendSystemMessage(result.feedback(), true);
        return result.close() ? 1 : 0;
    }

    public static Selection select(ServerPlayer player, String token, int index) {
        if (player == null || !player.isAlive() || player.isSpectator())
            return rejected("speaker_unavailable");
        var session = SESSIONS.get(player);
        if (session == null || !session.token().toString().equals(token)) return rejected("expired");
        var world = player.level();
        if (world != session.world() || world.getGameTime() - session.offered() > DURATION)
            return rejected("expired");
        if (index < 0 || index >= session.choices().size()) return rejected("action_failed");
        var speaker = session.speaker() == null ? null : world.getEntity(session.speaker());
        if (session.speaker() != null && (speaker == null || !speaker.isAlive() || speaker.isRemoved()
                || speaker instanceof KingdomNpcEntity npc && npc.isSleeping()
                || player.distanceToSqr(speaker) > 36 || !player.hasLineOfSight(speaker)))
            return rejected("speaker_unavailable");
        var choice = session.choices().get(index);
        if (choice.kind() == InnQuestChoicesPayload.Kind.LOCKED) return rejected("action_failed");

        SESSIONS.remove(player);
        var context = new Conversation(player, speaker, true);
        boolean[] succeeded = {false};
        within(context, () -> {
            String command = choice.command();
            if (command.equals(KingdomNpcService.TRADE_DIALOG_ACTION) && speaker instanceof KingdomNpcEntity npc)
                succeeded[0] = KingdomNpcService.tradeFromDialogue(world, player, npc);
            else world.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack()
                    .withCallback((success, value) -> succeeded[0] = success && value > 0), command);
        });
        Component feedback = context.feedback.stream().reduce(Component.empty(), QuestActionDialogs::join);
        if (context.menu != null) {
            var next = context.menu;
            publish(player, new InnQuestChoicesPayload(next.heading(), join(feedback, next.dialogue()), next.portrait(),
                    next.choices(), next.conversation(), false, next.destination()), speaker);
            return new Selection(false, Component.empty());
        }
        if (!succeeded[0] || choice.kind() == InnQuestChoicesPayload.Kind.INFO
                || choice.kind() == InnQuestChoicesPayload.Kind.NEXT_INFO) {
            if (feedback.getString().isBlank()) feedback = Component.translatable(TEXT + "action_failed");
            publish(player, new InnQuestChoicesPayload(session.heading(), feedback, session.portrait(),
                    session.choices(), speaker != null, false, session.destination()), speaker);
            return new Selection(false, Component.empty());
        }
        return new Selection(true, feedback);
    }

    record ActionFeedback(String status, Component detail) {}

    static ActionFeedback withFeedback(ServerPlayer actor, java.util.function.Supplier<String> action) {
        var context = new Conversation(actor, null, true);
        String[] result = {""};
        within(context, () -> result[0] = action.get());
        return new ActionFeedback(result[0], context.feedback.stream().reduce(Component.empty(), QuestActionDialogs::join));
    }

    private static Selection rejected(String suffix) {
        return new Selection(false, Component.translatable(TEXT + suffix));
    }

    static Component strip(Component line, LinkedHashMap<String,InnQuestChoicesPayload.Choice> choices, int depth) {
        if (depth>16) return line;
        var style=line.getStyle();
        String command=style.getClickEvent() instanceof ClickEvent.RunCommand run ? run.command() : "";
        boolean questAction=command.startsWith("/vq ") && command.length()<=256
                && !command.startsWith("/vq _dialog ") && !command.equals("/vq rewards");
        if (questAction && choices.size()<InnQuestChoicesPayload.MAX_CHOICES)
            choices.putIfAbsent(command, InnQuestChoices.choice(line,command));
        var clean = questAction ? Component.empty() : line.plainCopy();
        if (!questAction && line.getContents() instanceof TranslatableContents translated) {
            var args=translated.getArgs().clone();
            for (int i=0;i<args.length;i++) if (args[i] instanceof Component argument) args[i]=strip(argument,choices,depth+1);
            clean=Component.translatableWithFallback(translated.getKey(),translated.getFallback(),args);
        }
        clean.setStyle(questAction ? style.withClickEvent(null) : style);
        for (var child:line.getSiblings()) clean.append(strip(child,choices,depth+1));
        return clean;
    }
}
