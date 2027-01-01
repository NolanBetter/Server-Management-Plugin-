package dev.nolanbetter.servermanagement.lag;

import java.util.Locale;

/** How strict the limits are. The owner picks one of these instead of a number for every kind of entity. */
public enum Limits {
    OFF(0), STRICT(0.5), NORMAL(1), HIGH(3);

    private final double factor;

    Limits(double factor) {
        this.factor = factor;
    }

    public String title() {
        return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
    }

    public Limits next() {
        return values()[(ordinal() + 1) % values().length];
    }

    static Limits byName(String name) {
        for (Limits limits : values()) {
            if (limits.name().equalsIgnoreCase(name)) return limits;
        }
        return NORMAL;
    }

    public int perChunk(Crowd kind) {
        return this == OFF ? Integer.MAX_VALUE : (int) (kind.perChunk * factor);
    }

    public int perWorld(Crowd kind) {
        return this == OFF ? Integer.MAX_VALUE : (int) (kind.perWorld * factor);
    }

    /**
     * From here on the extra ones are taken away. That is a good bit more than can be placed, so a build from before
     * this rule stays, and a few animals walking together don't disappear.
     */
    int tooMany(Crowd kind, int limit) {
        return this == OFF || kind.makesRoom() ? limit : limit * 2;
    }
}
