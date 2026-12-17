package de.quest.client.network;

import de.quest.client.screen.UiTestTour;
import de.quest.client.screen.InnQuestChoicesScreen;
import de.quest.network.UiNavigationPayload.Open;
import de.quest.network.UiNavigationPayload.Reply;
import de.quest.network.UiNavigationPayload.Target;
import java.util.UUID;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;

/** One pending transition per connection. The source must still be the same screen visit. */
public final class UiNavigation {
    private static final Transition<Screen> transition = new Transition<>();
    private static Open accepted;
    private static Object world;
    private static Screen watchedSource;
    private static Screen replySource;
    private static boolean presented;
    private UiNavigation() {}

    static void register() {
        ScreenEvents.BEFORE_INIT.register((client, screen, width, height) -> {
            if (screen != transition.source()) transition.invalidate();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
        ClientPlayNetworking.registerGlobalReceiver(Reply.ID, (reply, context) ->
                context.client().execute(() -> receive(context.client(), reply)));
    }

    public static boolean open(Target target) { return open(target, -1, BlockPos.ZERO, ""); }
    public static boolean open(Target target, int selection) { return open(target, selection, BlockPos.ZERO, ""); }
    public static boolean open(Target target, BlockPos position) { return open(target, -1, position, ""); }
    public static boolean open(Target target, String context) { return open(target, -1, BlockPos.ZERO, context); }
    public static boolean open(Target target, int selection, String context) {
        return open(target, selection, BlockPos.ZERO, context);
    }

    private static boolean open(Target target, int selection, BlockPos position, String context) {
        if (UiTestTour.active() || !ClientPlayNetworking.canSend(Open.ID)) return false;
        var client = Minecraft.getInstance();
        if (client == null || client.player == null) return false;
        var source = client.gui.screen();
        if (source != null && !(source instanceof de.quest.client.screen.CompatScreen) && source != watchedSource) {
            watchedSource = source;
            ScreenEvents.remove(source).register(removed -> {
                left(removed);
                if (watchedSource == removed) watchedSource = null;
            });
        }
        if (source instanceof InnQuestChoicesScreen && transition.source() == source) return false;
        var request = new Open(UUID.randomUUID(), target, selection, position, context);
        transition.start(request, source, client.level);
        ClientPlayNetworking.send(request);
        return true;
    }

    private static void receive(Minecraft client, Reply reply) {
        if (reply.begin()) {
            replySource = client.gui.screen();
            accepted = transition.begin(reply.requestId(), replySource, client.level);
            world = client.level;
            presented = false;
        } else if (transition.end(reply.requestId())) {
            if (accepted != null && world == client.level) {
                if (client.gui.screen() == replySource && replySource instanceof InnQuestChoicesScreen dialog) {
                    if (reply.close()) {
                        dialog.onClose();
                        if (client.player!=null && !reply.feedback().getString().isBlank()) client.player.sendSystemMessage(reply.feedback());
                    } else dialog.actionFeedback(reply.feedback());
                } else if (client.player!=null && !reply.feedback().getString().isBlank() && (!presented || reply.close())) {
                    client.player.sendSystemMessage(reply.feedback());
                }
            }
            accepted = null;
            world = null;
            replySource = null;
        }
    }

    public static void left(Screen screen) { if (screen == transition.source()) transition.invalidate(); }

    public static void cancel(Screen screen) { left(screen); }

    static boolean discarded(Minecraft client) {
        return transition.inReply() && (accepted == null || world != client.level);
    }

    static boolean allowWindow(Minecraft client, Screen screen) {
        if (discarded(client)) return false;
        var request = accepted(client);
        if (request == null || (request.target() != Target.DIALOG && request.target() != Target.COUNCIL)) return true;
        if (presented || client.gui.screen() != replySource) return false;
        if (request.target() == Target.COUNCIL && !(screen instanceof de.quest.client.screen.BuildingScreen)) return false;
        presented = true;
        return true;
    }

    static Open accepted(Minecraft client) { return discarded(client) ? null : accepted; }

    private static void reset() {
        transition.clear();
        accepted = null;
        world = null;
        replySource = null;
        watchedSource = null;
    }

    static final class Transition<S> {
        private Open pending;
        private S source;
        private Object world;
        private UUID reply;

        void start(Open request, S source, Object world) {
            pending = request;
            this.source = source;
            this.world = world;
        }

        Open begin(UUID response, S current, Object currentWorld) {
            reply = response;
            if (pending == null || !pending.requestId().equals(response)) return null;
            var valid = source == current && world == currentWorld ? pending : null;
            invalidate();
            return valid;
        }

        boolean end(UUID response) {
            if (!response.equals(reply)) return false;
            reply = null;
            return true;
        }
        boolean inReply() { return reply != null; }
        S source() { return source; }
        void invalidate() { pending = null; source = null; world = null; }
        void clear() { invalidate(); reply = null; }
    }
}
