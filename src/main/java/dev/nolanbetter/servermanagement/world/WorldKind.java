package dev.nolanbetter.servermanagement.world;

import org.bukkit.World.Environment;
import org.jspecify.annotations.Nullable;

/** The kinds of world a friend can make. */
public enum WorldKind {
    NORMAL("Normal", "blocks", "block/grass_block_side", Environment.NORMAL, org.bukkit.WorldType.NORMAL, ""),
    FLAT("Flat", "blocks", "block/dirt", Environment.NORMAL, org.bukkit.WorldType.FLAT, ""),
    VOID("Empty (Void)", "items", "item/barrier", Environment.NORMAL, org.bukkit.WorldType.FLAT,
        "{\"layers\":[{\"block\":\"minecraft:air\",\"height\":1}],\"biome\":\"minecraft:the_void\"}"),
    AMPLIFIED("Amplified", "blocks", "block/stone", Environment.NORMAL, org.bukkit.WorldType.AMPLIFIED, ""),
    LARGE_BIOMES("Large Biomes", "blocks", "block/oak_leaves", Environment.NORMAL, org.bukkit.WorldType.LARGE_BIOMES, ""),
    NETHER("Nether", "blocks", "block/netherrack", Environment.NETHER, org.bukkit.WorldType.NORMAL, ""),
    END("The End", "blocks", "block/end_stone", Environment.THE_END, org.bukkit.WorldType.NORMAL, "");

    public final String title;
    public final String iconAtlas;
    public final String iconSprite;
    final Environment environment;
    final org.bukkit.WorldType generator;
    final String generatorSettings;

    WorldKind(String title, String iconAtlas, String iconSprite, Environment environment, org.bukkit.WorldType generator, String generatorSettings) {
        this.title = title;
        this.iconAtlas = iconAtlas;
        this.iconSprite = iconSprite;
        this.environment = environment;
        this.generator = generator;
        this.generatorSettings = generatorSettings;
    }

    /** The kind with this title, or null for worlds that weren't made with this plugin. */
    static @Nullable WorldKind byTitle(String title) {
        for (WorldKind kind : values()) {
            if (kind.title.equals(title)) return kind;
        }
        return null;
    }

    static Environment environmentOf(String title) {
        WorldKind kind = byTitle(title);
        return kind == null ? Environment.NORMAL : kind.environment;
    }
}
