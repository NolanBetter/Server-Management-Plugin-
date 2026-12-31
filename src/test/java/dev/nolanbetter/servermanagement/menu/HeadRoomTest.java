package dev.nolanbetter.servermanagement.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HeadRoomTest {
    private final HeadRoom room = new HeadRoom();

    @Test
    void leavesSmallMovementsAlone() {
        assertEquals(0, room.correctionFor(30, 1));
        assertEquals(5, room.withoutCorrection(5));
    }

    @Test
    void hidesTheCorrectionFromTheCursor() {
        assertEquals(-50, room.correctionFor(50, 1));
        assertEquals(3, room.withoutCorrection(3)); // still on its way
        assertEquals(0, room.correctionFor(53, 2)); // asks only once
        assertEquals(2, room.withoutCorrection(-48)); // arrived, while the player moved 2 further
        assertEquals(-4, room.withoutCorrection(-4));
    }

    @Test
    void asksAgainWhenNothingHappens() {
        assertEquals(60, room.correctionFor(-60, 1));
        assertEquals(60, room.correctionFor(-60, 61));
    }

    @Test
    void movingFastTheOtherWayStillCounts() {
        room.correctionFor(-70, 1);
        assertEquals(-15, room.withoutCorrection(55));
    }
}
