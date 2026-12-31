package dev.nolanbetter.servermanagement.menu;

/**
 * Keeps the head of a player in the menu away from straight up and straight down, where it can't turn further
 * and the cursor would stop. The player doesn't see their head being put back, because they look through a camera.
 */
final class HeadRoom {
    /** Put the head back once it is this far from the middle. */
    private static final float LIMIT = 40;
    /** Ticks to wait for the player's game before trying again. */
    private static final int PATIENCE = 60;

    private float pending;
    private int askedAt;
    private boolean broken;

    /** How far to turn the head now, or 0 to leave it. */
    float correctionFor(float pitch, int now) {
        if (broken || Math.abs(pitch) < LIMIT || pending != 0 && now - askedAt < PATIENCE) return 0;
        pending = -pitch;
        askedAt = now;
        return pending;
    }

    /** What the player moved by themselves, when this movement may also have the correction in it. */
    float withoutCorrection(float tilt) {
        if (pending == 0 || Math.abs(tilt - pending) >= Math.abs(tilt)) return tilt;
        float own = tilt - pending;
        pending = 0;
        return own;
    }

    void giveUp() {
        broken = true;
    }
}
