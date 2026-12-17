package de.quest.config;

import de.quest.network.Payloads;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;

/** Runtime copy of preferences a connected client explicitly shared with the server. */
public final class ClientPreferenceService {
    private static final Preferences DEFAULTS = new Preferences(true, ChatNotice.ALL, true, 1.0f);
    private static final Map<UUID, Preferences> PREFERENCES = new ConcurrentHashMap<>();

    private ClientPreferenceService() {}

    public static void update(ServerPlayer player, Payloads.ClientPreferencesPayload payload) {
        if (player == null || payload == null) {
            return;
        }
        PREFERENCES.put(player.getUUID(), new Preferences(
                payload.questTrackerEnabledByDefault(),
                payload.chatNoticeMask() & ChatNotice.ALL,
                payload.questProgressSounds(),
                Math.max(0.0f, Math.min(1.0f, payload.questProgressSoundVolume()))
        ));
    }

    public static boolean questTrackerEnabledByDefault(ServerPlayer player) {
        return preferences(player).questTrackerEnabledByDefault();
    }

    public static boolean questAvailableChatNotifications(ServerPlayer player) {
        return allows(player, ChatNotice.AVAILABLE);
    }

    public static boolean caravanEventNotifications(ServerPlayer player) {
        return allows(player, ChatNotice.TRADE);
    }

    public static boolean allows(ServerPlayer player, ChatNotice notice) {
        return notice.enabled(preferences(player).chatNoticeMask());
    }

    public static boolean questProgressSounds(ServerPlayer player) {
        return preferences(player).questProgressSounds();
    }

    public static float questProgressSoundVolume(ServerPlayer player) {
        return preferences(player).questProgressSoundVolume();
    }

    public static void handleDisconnect(UUID playerId) {
        if (playerId != null) PREFERENCES.remove(playerId);
    }

    public static void reset() {
        PREFERENCES.clear();
    }

    private static Preferences preferences(ServerPlayer player) {
        return player == null ? DEFAULTS : PREFERENCES.getOrDefault(player.getUUID(), DEFAULTS);
    }

    private record Preferences(boolean questTrackerEnabledByDefault,
                               int chatNoticeMask,
                               boolean questProgressSounds,
                               float questProgressSoundVolume) {}
}
