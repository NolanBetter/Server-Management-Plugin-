package dev.nolanbetter.servermanagement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class SmallToolsTest {
    @Test
    void versions() {
        assertTrue(Version.isNewer("1.0.10", "1.0.9"));
        assertTrue(Version.isNewer("v1.1", "1.0.9"));
        assertTrue(Version.isNewer("26.4", "26.2"));
        assertFalse(Version.isNewer("1.0.0", "1.0"));
        assertFalse(Version.isNewer("1.0.0", "1.0.1"));
    }

    @Test
    void durations() {
        assertEquals(Duration.ofHours(36), Durations.parse("1d12h"));
        assertEquals(Duration.ofDays(30), Durations.parse("1mo"));
        assertEquals(Duration.ofMinutes(5), Durations.parse("5M"));
        assertNull(Durations.parse("griefing"));
        assertNull(Durations.parse("7 days"));
        assertNull(Durations.parse("0d"));
        assertNull(Durations.parse(""));
        assertEquals("1d 12h", Durations.format(Duration.ofHours(36)));
        assertEquals("45s", Durations.format(Duration.ofSeconds(45)));
    }
}
