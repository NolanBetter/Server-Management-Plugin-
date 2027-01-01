package dev.nolanbetter.servermanagement.lag;

/** Decides when everybody should see a bit less far, and when the server can handle the full distance again. */
final class Pace {
    /** The game does 20 ticks a second, so a tick that takes longer than 50 ms slows everything down. */
    static final double BUSY = 45, CALM = 30;
    private static final int LOWEST = 3, CHECKS_BEFORE_LOWER = 2, CHECKS_BEFORE_HIGHER = 12;

    private int level, busy, calm;

    /**
     * Gets how long a tick takes, once every few seconds. It waits much longer before going up again than before
     * going down, so the distance doesn't jump back and forth.
     *
     * @return whether the distance changed
     */
    boolean check(double milliseconds) {
        busy = milliseconds > BUSY ? busy + 1 : 0;
        calm = milliseconds < CALM ? calm + 1 : 0;
        if (busy >= CHECKS_BEFORE_LOWER && level < LOWEST) {
            level++;
            busy = 0;
            return true;
        }
        if (calm >= CHECKS_BEFORE_HIGHER && level > 0) {
            level--;
            calm = 0;
            return true;
        }
        return false;
    }

    boolean isLowered() {
        return level > 0;
    }

    void reset() {
        level = busy = calm = 0;
    }

    /** Three quarters, half or a quarter of the normal distance, but never less than the minimum. */
    int distance(int normal, int minimum) {
        return Math.max(Math.min(normal, minimum), normal * (4 - level) / 4);
    }
}
