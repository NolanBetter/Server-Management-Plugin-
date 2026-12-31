package dev.nolanbetter.servermanagement;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/** One thing the owner can keep to himself, open to everyone, or hand out per player. */
public enum Feature {
    TNT("tnt", "TNT", "Place, light or spawn TNT", "blocks", "block/tnt_side",
        Set.of(),
        "(?<![a-z_])tnt(_minecart|minecart)?(?![a-z_])"),
    COMMAND_BLOCKS("commandblocks", "Command Blocks", "Place, open or run command blocks", "blocks", "block/command_block_front",
        Set.of(),
        "command_?block|structure_block|jigsaw"),
    ATTRIBUTES("attributes", "Attributes", "/attribute, /data and items with boosted stats", "items", "item/nether_star",
        Set.of("attribute", "data"),
        "attribute"),
    OP_ITEMS("opitems", "OP Items", "Sharpness 255, unbreakable and other hacked items", "items", "item/netherite_sword",
        Set.of(),
        "unbreakable|enchantments|potion_contents|max_damage|max_stack_size|consumable|death_protection|blocks_attacks"
            + "|damage_resistant|use_remainder|use_cooldown|kinetic_weapon|piercing_weapon|attack_range|minimum_attack_charge"
            + "|damage_type|potion_duration_scale|container_loot|(?<![a-z_.])(food|tool|weapon|glider)\"?\\s*[=:]"),
    MOBS("mobs", "Spawn Mobs", "/summon and creative spawners", "items", "item/zombie_spawn_egg",
        Set.of("summon", "spawnmob", "mob", "spawner"),
        "spawner"),
    EGGS("eggs", "Spawn Eggs", "Have or use any spawn egg", "items", "item/creeper_spawn_egg",
        Set.of(),
        "spawn_?egg"),
    BAN_KICK("bankick", "Ban & Kick", "Ban, unban or kick anyone", "items", "item/barrier",
        Set.of("ban", "ban-ip", "banip", "kick", "kickall", "pardon", "pardon-ip", "pardonip", "unban", "unban-ip", "unbanip",
            "tempban", "tempbanip", "tempipban", "ipban", "tempkick", "transfer"),
        null),
    OP("op", "Give OP", "/op, /deop and permission plugins", "items", "item/command_block_minecart",
        Set.of("op", "deop", "lp", "luckperms", "perm", "perms", "permission", "permissions", "pex"),
        null),
    SERVER("server", "Server Control", "/stop, /reload, /whitelist, /sudo, /mv and plugin managers", "items", "item/redstone",
        Set.of("stop", "restart", "reload", "rl", "whitelist", "save-off", "setidletimeout", "datapack", "sudo",
            "plugman", "plugmanx", "plugin-manager", "spigot", "paper", "debug", "perf", "jfr", "mv", "multiverse",
            "mvcreate", "mvc", "mvdelete", "mvconfirm", "mvclone", "mvcl", "mvimport", "mvim", "mvremove", "mvregen", "mvload", "mvunload",
            "mvmodify", "mvm", "mvconfig", "mvconf", "mvrule", "mvgamerule", "mvsetspawn", "mvss", "mvreload", "mvr"),
        null);

    public final String id;
    public final String title;
    public final String description;
    public final String iconAtlas;
    public final String iconSprite;
    /** Commands that belong to this feature, no matter what arguments they get. */
    public final Set<String> commands;
    /** Words that make a give/setblock/fill style command count as this feature. */
    public final @Nullable Pattern argument;
    /** Whether friends decide about this in their own worlds. */
    public final boolean friendsDecide;

    Feature(String id, String title, String description, String iconAtlas, String iconSprite, Set<String> commands, @Nullable String argument) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.iconAtlas = iconAtlas;
        this.iconSprite = iconSprite;
        this.commands = commands;
        this.argument = argument == null ? null : Pattern.compile(argument);
        this.friendsDecide = id.equals("tnt") || id.equals("mobs") || id.equals("eggs");
    }

    public static @Nullable Feature byId(String id) {
        String wanted = id.toLowerCase(Locale.ROOT);
        for (Feature feature : values()) {
            if (feature.id.equals(wanted)) return feature;
        }
        return null;
    }
}
