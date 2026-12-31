package dev.nolanbetter.servermanagement.menu;

import org.bukkit.entity.Player;

/**
 * Notices that the player pressed Esc. The game never tells the server, but it stops answering
 * screen probes while the Esc menu is open.
 *
 * <p>Waiting is counted in ticks of the player's own game, starting when the probe got there. So a slow
 * connection, a frozen game or a lagging server is never mistaken for Esc.
 */
final class EscapeKey {
    /** Ticks between probes. A click in the same tick as a probe gets lost, so over a button there are fewer. */
    private static final int GAP = 2, GAP_OVER_BUTTON = 12;
    /** How long the mouse has to be still before probing over a button starts. */
    private static final int STILL = 12;
    /** The game answers in its first or second tick after a probe, unless a screen is open. */
    private static final int PATIENCE = 4;

    private final Player player;
    private boolean waiting, arrived, answered;
    private int ticksSinceArrival;
    /** Server tick of the last answer, or -1 before there was one. */
    private int answeredAt = -1;
    private boolean broken;

    EscapeKey(Player player) {
        this.player = player;
    }

    // ---- called from the network thread ----

    synchronized void probeArrived() {
        arrived = waiting;
        ticksSinceArrival = 0;
    }

    synchronized void probeAnswered() {
        if (waiting) answered = true;
    }

    synchronized void gameTicked() {
        if (arrived) ticksSinceArrival++;
    }

    // ---- called from the main thread ----

    /** Forgets everything until the next answer. For when the menu itself opened a screen. */
    synchronized void pause() {
        answeredAt = -1;
    }

    /**
     * Call every tick.
     *
     * @param stillFor how many ticks the mouse hasn't moved
     * @return true once when a screen was opened
     */
    synchronized boolean pressed(int now, boolean overButton, int stillFor) {
        if (broken) return false;
        if (waiting) {
            if (answered) {
                waiting = arrived = answered = false;
                answeredAt = now;
            } else if (arrived && ticksSinceArrival > PATIENCE) {
                waiting = arrived = false;
                boolean opened = answeredAt >= 0;
                answeredAt = -1; // one press counts once
                return opened;
            }
            return false;
        }
        boolean soon = overButton ? stillFor < STILL || now - answeredAt < GAP_OVER_BUTTON : now - answeredAt < GAP;
        if (answeredAt >= 0 && soon) return false;
        try {
            waiting = true;
            ClientView.probeScreen(player);
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
        }
        return false;
    }
}
