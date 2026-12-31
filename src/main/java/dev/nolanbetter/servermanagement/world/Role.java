package dev.nolanbetter.servermanagement.world;

/** What somebody can do in a friend's world. Each one includes the ones before it. */
public enum Role {
    BANNED("Banned"),
    LOOK("Look"),
    BUILD("Build"),
    /** Also TNT, spawn eggs and spawning mobs. */
    EVERYTHING("Everything");

    public final String title;

    Role(String title) {
        this.title = title;
    }

    public boolean includes(Role other) {
        return ordinal() >= other.ordinal();
    }
}
