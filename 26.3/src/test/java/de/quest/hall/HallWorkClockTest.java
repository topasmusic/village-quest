package de.quest.hall;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

final class HallWorkClockTest {
    @Test void serverTicksAccrueOnceAndStopWhileIneligible() {
        var clock=new HallWorkClock();
        clock.observe(100,900);
        assertEquals(0,clock.credit);
        clock.observe(600,900);
        assertEquals(500,clock.credit);
        assertFalse(clock.observe(600,900));
        clock.observe(9900,900);
        assertEquals(900,clock.credit);
        clock.observe(10000,0);
        clock.observe(20000,400);
        assertEquals(0,clock.credit);
        clock.observe(20025,400);
        assertEquals(25,clock.credit);
        clock.observe(20010,400);
        assertEquals(0,clock.credit);
    }
}
