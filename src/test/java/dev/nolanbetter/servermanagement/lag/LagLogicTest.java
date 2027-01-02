package dev.nolanbetter.servermanagement.lag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class LagLogicTest {
    @Test
    void goesDownQuicklyAndUpSlowly() {
        Pace pace = new Pace();
        assertEquals(32, pace.distance(32, 6));
        assertFalse(pace.check(80));
        assertTrue(pace.check(80));
        assertEquals(24, pace.distance(32, 6));
        pace.check(80);
        pace.check(80);
        pace.check(80);
        pace.check(80);
        pace.check(80);
        assertEquals(8, pace.distance(32, 6), "not lower than a quarter");
        assertEquals(6, pace.distance(12, 6), "never under the minimum");
        assertEquals(4, pace.distance(4, 6), "unless it was lower already");
        for (int i = 0; i < 11; i++) assertFalse(pace.check(10));
        assertFalse(pace.check(40), "not calm enough, so it starts counting again");
        for (int i = 0; i < 11; i++) assertFalse(pace.check(10));
        assertTrue(pace.check(10));
        assertEquals(16, pace.distance(32, 6));
    }

    @Test
    void oneSlowMomentChangesNothing() {
        Pace pace = new Pace();
        for (int i = 0; i < 20; i++) assertFalse(pace.check(i % 2 == 0 ? 200 : 20));
        assertFalse(pace.isLowered());
    }

    @Test
    void limits() {
        assertEquals(30, Limits.NORMAL.perChunk(Crowd.ARMOR_STANDS));
        assertEquals(15, Limits.STRICT.perChunk(Crowd.ARMOR_STANDS));
        assertEquals(900, Limits.HIGH.perWorld(Crowd.ARMOR_STANDS));
        assertEquals(Integer.MAX_VALUE, Limits.OFF.perChunk(Crowd.ITEMS));
        assertEquals(Integer.MAX_VALUE, Limits.OFF.tooMany(Crowd.MOBS, Limits.OFF.perChunk(Crowd.MOBS)));
        assertEquals(60, Limits.NORMAL.tooMany(Crowd.ARMOR_STANDS, 30));
        assertEquals(300, Limits.NORMAL.tooMany(Crowd.ITEMS, 300));
        assertEquals(Limits.NORMAL, Limits.byName("something else"));
        assertEquals(Limits.OFF, Limits.HIGH.next());
    }

    @Test
    void findsTheRightLineOfFightBot() {
        List<String> config = List.of("restart:", "  keep-bots: true # false: starts with no bots", "  max-bots: 100 # come back", "performance:", "  # max-bots: 5",
            "  max-visible-bots: 0", "", "# a comment", "  max-bots: 0", "cannon:", "  max-bots: 20", "  keep-bots: true");
        assertEquals(8, FightBots.Setting.MOST.find(config));
        assertEquals(1, FightBots.Setting.COME_BACK.find(config));
        assertEquals(-1, FightBots.Setting.MOST.find(List.of("performance:", "  max-visible-bots: 0", "cannon:", "  max-bots: 20")));
        assertEquals(-1, FightBots.Setting.COME_BACK.find(List.of("cannon:", "  keep-bots: true")));
    }
}
