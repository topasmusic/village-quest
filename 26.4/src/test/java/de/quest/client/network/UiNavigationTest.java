package de.quest.client.network;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.network.UiNavigationPayload.Open;
import de.quest.network.UiNavigationPayload.Target;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class UiNavigationTest {
    private static Open request(Target target) {
        return new Open(UUID.randomUUID(), target, -1, BlockPos.ZERO, "");
    }

    @Test void lateReplyCannotConsumeOrReplaceTheNewerDestination() {
        var transition = new UiNavigation.Transition<Object>();
        var journal = new Object();
        var world = new Object();
        var old = request(Target.SETTINGS);
        var latest = request(Target.CARAVAN_MAP);
        transition.start(old, journal, world);
        transition.start(latest, journal, world);
        assertNull(transition.begin(old.requestId(), journal, world));
        assertTrue(transition.inReply());
        transition.end(old.requestId());
        assertFalse(transition.inReply());
        assertSame(latest, transition.begin(latest.requestId(), journal, world));
        transition.end(latest.requestId());
        assertNull(transition.begin(latest.requestId(), journal, world));
    }

    @Test void previousDialogCompletionCannotEndTheCurrentCouncilReply() {
        var transition = new UiNavigation.Transition<Object>();
        var dialog = new Object();
        var world = new Object();
        var previous = request(Target.DIALOG);
        var charter = request(Target.COUNCIL);
        transition.start(charter, dialog, world);
        assertSame(charter, transition.begin(charter.requestId(), dialog, world));
        assertFalse(transition.end(previous.requestId()));
        assertTrue(transition.inReply());
        assertTrue(transition.end(charter.requestId()));
        assertFalse(transition.inReply());
    }

    @Test void returningToTheSameObjectAfterLeavingStillRejectsItsOldReply() {
        var transition = new UiNavigation.Transition<Object>();
        var board = new Object();
        var world = new Object();
        var request = request(Target.BOARD_DISPATCH);
        transition.start(request, board, world);
        transition.invalidate();
        assertNull(transition.begin(request.requestId(), board, world));
    }

    @Test void openingFromGameplayMatchesBothTheWorldAndTheNullScreen() {
        var transition = new UiNavigation.Transition<Object>();
        var world = new Object();
        var request = request(Target.JOURNAL_QUESTS);
        transition.start(request, null, world);
        assertNull(transition.begin(request.requestId(), new Object(), world));
        transition.start(request, null, world);
        assertNull(transition.begin(request.requestId(), null, new Object()));
        transition.start(request, null, world);
        transition.clear();
        assertNull(transition.begin(request.requestId(), null, world));
        transition.start(request, null, world);
        assertSame(request, transition.begin(request.requestId(), null, world));
    }
}
