package de.quest.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.Test;

final class QuestLoginInventoryRecoveryTest {
    @Test void reconnectResumesDeferredRefundAndMigrationOnlyWhenBothProofsAreSafe() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var player = mock(ServerPlayer.class);
        var ordinaryReady = new AtomicBoolean(false);
        var marketPending = new AtomicBoolean(true);
        var actions = new ArrayList<String>();
        Runnable login = () -> QuestService.recoverJoinInventory(player, ordinaryReady::get, marketPending::get,
                () -> { actions.add("refund"); actions.add("migration"); });

        login.run();
        assertEquals(List.of(), actions);
        ordinaryReady.set(true);
        login.run();
        assertEquals(List.of(), actions);
        marketPending.set(false);
        login.run();
        assertEquals(List.of("refund", "migration"), actions);
    }
}
