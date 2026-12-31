package dev.nolanbetter.servermanagement;

import java.util.Arrays;
import java.util.UUID;
import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.entity.Entity;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jspecify.annotations.Nullable;

/**
 * Remembers which player is behind a block or entity, saved in the world itself.
 * Command blocks and dispensers belong to whoever last placed or opened them,
 * TNT belongs to whoever placed it.
 */
final class Trust {
    private static final NamespacedKey PLAYER = new NamespacedKey("servermanagement", "player");
    private static final String TNT_PREFIX = "tnt.";

    private Trust() {}

    // ---- blocks that can store data themselves ----

    static @Nullable UUID of(Block block) {
        return block.getState(false) instanceof TileState tile ? read(tile.getPersistentDataContainer()) : null;
    }

    /** Returns true if this changed who the block belongs to. */
    static boolean set(Block block, UUID player) {
        if (!(block.getState() instanceof TileState tile) || player.equals(read(tile.getPersistentDataContainer()))) return false;
        tile.getPersistentDataContainer().set(PLAYER, PersistentDataType.STRING, player.toString());
        tile.update(false, false);
        return true;
    }

    // ---- entities ----

    static @Nullable UUID of(Entity entity) {
        return read(entity.getPersistentDataContainer());
    }

    static void set(Entity entity, UUID player) {
        entity.getPersistentDataContainer().set(PLAYER, PersistentDataType.STRING, player.toString());
    }

    private static @Nullable UUID read(PersistentDataContainer data) {
        String text = data.get(PLAYER, PersistentDataType.STRING);
        return text == null ? null : UUID.fromString(text);
    }

    // ---- TNT, stored per chunk because a TNT block can't hold data ----

    static @Nullable UUID ofTnt(Block block) {
        PersistentDataContainer data = block.getChunk().getPersistentDataContainer();
        long key = key(block);
        for (NamespacedKey name : data.getKeys()) {
            if (!isTntKey(name)) continue;
            long[] blocks = data.get(name, PersistentDataType.LONG_ARRAY);
            if (blocks != null && Arrays.stream(blocks).anyMatch(entry -> entry == key)) {
                return UUID.fromString(name.getKey().substring(TNT_PREFIX.length()));
            }
        }
        return null;
    }

    static void setTnt(Block block, UUID player) {
        forgetTnt(block);
        PersistentDataContainer data = block.getChunk().getPersistentDataContainer();
        NamespacedKey name = new NamespacedKey("servermanagement", TNT_PREFIX + player);
        long[] old = data.getOrDefault(name, PersistentDataType.LONG_ARRAY, new long[0]);
        long[] blocks = Arrays.copyOf(old, old.length + 1);
        blocks[old.length] = key(block);
        data.set(name, PersistentDataType.LONG_ARRAY, blocks);
    }

    static void forgetTnt(Block block) {
        Chunk chunk = block.getChunk();
        PersistentDataContainer data = chunk.getPersistentDataContainer();
        long key = key(block);
        for (NamespacedKey name : data.getKeys()) {
            if (!isTntKey(name)) continue;
            long[] old = data.getOrDefault(name, PersistentDataType.LONG_ARRAY, new long[0]);
            long[] left = Arrays.stream(old).filter(entry -> entry != key).toArray();
            if (left.length == old.length) continue;
            if (left.length == 0) data.remove(name);
            else data.set(name, PersistentDataType.LONG_ARRAY, left);
        }
    }

    /** Position inside the chunk. */
    private static long key(Block block) {
        return (long) block.getY() << 8 | (block.getZ() & 15) << 4 | block.getX() & 15;
    }

    private static boolean isTntKey(NamespacedKey key) {
        return key.getNamespace().equals("servermanagement") && key.getKey().startsWith(TNT_PREFIX);
    }
}
