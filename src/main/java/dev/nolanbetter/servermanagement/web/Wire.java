package dev.nolanbetter.servermanagement.web;

import io.netty.channel.Channel;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import java.lang.reflect.Field;
import org.bukkit.entity.Player;

/** Finds the network connection behind things. Paper has no official way to do that. */
final class Wire {
    private Wire() {}

    /** From the server's own connection object. */
    static Channel of(Object connection) throws ReflectiveOperationException {
        return (Channel) read(connection, "channel");
    }

    static Channel of(PlayerConfigurationConnection connection) throws ReflectiveOperationException {
        return of(read(read(connection, "packetListener"), "connection"));
    }

    static Channel of(Player player) throws ReflectiveOperationException {
        Object handle = player.getClass().getMethod("getHandle").invoke(player);
        return of(read(read(handle, "connection"), "connection"));
    }

    private static Object read(Object owner, String name) throws ReflectiveOperationException {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(owner);
            } catch (NoSuchFieldException e) {
                // Maybe its parent has it.
            }
        }
        throw new NoSuchFieldException(name + " in " + owner.getClass());
    }
}
