package de.quest.ferry;

import static de.quest.ferry.RuneRecovery.Surface.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

final class RuneRecoveryTest {
    @Test void anObstructedOrDistantPrimaryDoesNotHideAReachableReserveRune() {
        assertEquals(1, RuneRecovery.visibleSurface(BLOCKED, true, USABLE, true));
        assertEquals(1, RuneRecovery.visibleSurface(USABLE, false, USABLE, true));
        assertEquals(0, RuneRecovery.visibleSurface(USABLE, true, USABLE, true));
        assertEquals(-1, RuneRecovery.visibleSurface(UNKNOWN, true, LOST, true));
    }

    @Test void copiesRequireAVisitAndTwoConfirmedMissingOrBlockedSurfaces() {
        assertTrue(RuneRecovery.certifiable(LOST, BLOCKED, true));
        assertTrue(RuneRecovery.certifiable(LOST, LOST, true));
        assertFalse(RuneRecovery.certifiable(LOST, LOST, false));
        assertFalse(RuneRecovery.certifiable(UNKNOWN, BLOCKED, true));
        assertFalse(RuneRecovery.certifiable(BLOCKED, USABLE, true));
    }

    @Test void aWitnessCannotBeTransferredBetweenLayersRoutesOrRelocatedStructures() {
        String saved = RuneRecovery.witness(1, 2, 3, "WAVE");
        assertTrue(RuneRecovery.verifies(saved, 1, 2, 3, "WAVE"));
        assertFalse(RuneRecovery.verifies(saved, 1, 2, 3, "KEY"));
        assertFalse(RuneRecovery.verifies(saved, 1, 5, 3, "WAVE"));
        assertFalse(RuneRecovery.verifies(saved, 7, 2, 3, "WAVE"));
    }
}
