package dev.nolanbetter.servermanagement.lag;

import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.jspecify.annotations.Nullable;

/** The kinds of entities that can pile up until the server freezes, and how many of them are still fine. */
public enum Crowd {
    ARMOR_STANDS("armor_stands", "armor stands", 30, 300),
    MINECARTS("minecarts", "minecarts", 20, 150),
    BOATS("boats", "boats", 20, 150),
    /** A wall of maps fills a whole chunk with frames, and they cost the server almost nothing. */
    FRAMES("item_frames", "item frames and paintings", 256, 3000),
    MOBS("mobs", "mobs", 100, 800),
    FALLING_BLOCKS("falling_blocks", "falling blocks", 200, 800),
    ITEMS("items", "dropped items", 300, 3000),
    PROJECTILES("projectiles", "arrows and other projectiles", 200, 1000),
    OTHERS("others", "other entities", 200, 1500);

    public final String id;
    public final String title;
    final int perChunk, perWorld;

    Crowd(String id, String title, int perChunk, int perWorld) {
        this.id = id;
        this.title = title;
        this.perChunk = perChunk;
        this.perWorld = perWorld;
    }

    /** These come and go all the time, so the oldest ones make room for new ones instead of blocking them. */
    boolean makesRoom() {
        return this == ITEMS || this == PROJECTILES;
    }

    /** Null for things that don't count: players, TNT (which has its own rule) and the parts of our menu. */
    public static @Nullable Crowd of(Entity entity) {
        if (!entity.isPersistent() && !entity.isVisibleByDefault()) return null;
        return switch (entity) {
            case Player player -> null;
            case TNTPrimed tnt -> null;
            case ArmorStand stand -> ARMOR_STANDS;
            case Mannequin mannequin -> ARMOR_STANDS;
            case Minecart cart -> MINECARTS;
            case Boat boat -> BOATS;
            case Hanging hanging -> FRAMES;
            case Item item -> ITEMS;
            case ExperienceOrb orb -> ITEMS;
            case FallingBlock block -> FALLING_BLOCKS;
            case Projectile projectile -> PROJECTILES;
            case LivingEntity mob -> MOBS;
            default -> OTHERS;
        };
    }
}
