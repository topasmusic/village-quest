package de.quest.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class MarketCountdownTest {
    @Test void secondsCountDownBetweenServerSnapshotsAndStopAtZero() {
        var clock=new MarketScreen.DepartureClock(100);
        assertEquals(5,clock.seconds());
        for(int second=4;second>=0;second--) {
            for(int tick=0;tick<20;tick++) clock.tick();
            assertEquals(second,clock.seconds());
        }
        clock.tick();
        assertEquals(0,clock.seconds());
        clock.sync(33);
        assertEquals(2,clock.seconds());
        for(int tick=0;tick<13;tick++) clock.tick();
        assertEquals(1,clock.seconds());
    }
}
