package dev.nolanbetter.servermanagement.errors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

class ErrorReportTest {
    private static final Instant START = Instant.parse("2027-01-02T02:37:11Z");
    private final ErrorReport report = new ErrorReport(START, ZoneId.of("UTC"));

    private void add(int second, String message, String... trace) {
        report.add(new ErrorReport.Problem(START.plusSeconds(second), "WARN", "Test.jar", message, List.of(trace), ""));
    }

    @Test
    void countsTheSameErrorOnce() {
        add(0, "Couldn't look up a254d00e-7d46-3a47-a2c2-9e6a19b7be5d", "java.io.IOException: 429", "    at a.B.c(B.java:1)");
        add(1, "Couldn't look up ff1eaa88-6f40-3ff6-8e49-e1b04f2172af", "java.io.IOException: 429", "    at a.B.c(B.java:1)");
        add(2, "Couldn't look up ff1eaa88-6f40-3ff6-8e49-e1b04f2172af", "java.io.IOException: 429", "    at a.Other.c(Other.java:1)");
        assertEquals(3, report.total());
        assertEquals(2, report.kinds());
        assertTrue(report.text().contains("==== 2 times, from 02:37:11 to 02:37:12 ===="));
        assertEquals(START.plusSeconds(2), report.newest(5).getFirst().last());
    }

    @Test
    void hidesWherePlayersLive() {
        add(0, "Lost connection to /81.2.69.142:57529 on Paper 26.4.1");
        assertTrue(report.text().contains("Lost connection to /<ip>:57529 on Paper 26.4.1"));
    }

    @Test
    void doesNotGrowForever() {
        for (int i = 0; i < 500; i++) add(i, "Problem " + (char) ('a' + i % 26) + (char) ('a' + i / 26));
        assertEquals(200, report.kinds());
        assertTrue(report.text().contains("There were 300 more"));
    }

    @Test
    void leavesPasswordsOut() {
        assertEquals("/login ...", Typed.shorten("/login hunter2"));
        assertEquals("/authme:login ...", Typed.shorten("/authme:login hunter2"));
        assertEquals("/msg ...", Typed.shorten("/msg Bob a secret"));
        assertEquals("/ss team", Typed.shorten("/ss team"));
        assertEquals("/fb spawn 500 ...", Typed.shorten("fb spawn 500 --difficulty easy"));
        assertFalse(Typed.shorten("/register a a").contains(" a"));
    }

    @Test
    void saysHowLongBefore() {
        assertEquals("Jack typed /ss team, 7 seconds earlier", ErrorReport.typed("Jack", "/ss team", Duration.ofMillis(7400)));
        assertEquals("Jack typed /ss team, just then", ErrorReport.typed("Jack", "/ss team", Duration.ofMillis(300)));
    }
}
