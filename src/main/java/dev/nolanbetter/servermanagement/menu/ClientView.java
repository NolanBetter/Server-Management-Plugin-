package dev.nolanbetter.servermanagement.menu;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * Changes what one player's game shows, without changing anything on the server.
 * Paper has no methods for this, so it sends Minecraft's own packets.
 */
final class ClientView {
    private static final String GAME = "net.minecraft.network.protocol.game.";
    private static final String CLICK_LISTENER = "servermanagement_clicks";
    /** What the game sends for a left click while it thinks it is in spectator mode. */
    private static final String SPECTATOR_CLICK = "ServerboundSpectatorActionPacket";
    private static final int SPECTATOR = 3;

    private ClientView() {}

    /** Looks through another entity. The server still sees the player's own mouse movement. */
    static void look(Player player, Entity through) throws ReflectiveOperationException {
        send(player, Class.forName(GAME + "ClientboundSetCameraPacket")
            .getConstructor(Class.forName("net.minecraft.world.entity.Entity")).newInstance(handle(through)));
    }

    /**
     * Hides the crosshair and the held item by letting the game think it is in spectator mode.
     * Clicks arrive differently then, so they are passed on to the listener.
     */
    static void hideHand(Player player, Runnable onClick) throws ReflectiveOperationException {
        Class.forName(GAME + SPECTATOR_CLICK); // without this packet clicking would stop working, so don't hide anything
        channel(player).pipeline().addBefore("packet_handler", CLICK_LISTENER, new ChannelInboundHandlerAdapter() {
            @Override
            public void channelRead(ChannelHandlerContext context, Object packet) throws Exception {
                if (packet.getClass().getSimpleName().equals(SPECTATOR_CLICK)) onClick.run();
                super.channelRead(context, packet);
            }
        });
        sendGameMode(player, SPECTATOR);
    }

    @SuppressWarnings("deprecation") // the packet needs the number
    static void showHand(Player player) throws ReflectiveOperationException {
        Channel channel = channel(player);
        if (channel.pipeline().get(CLICK_LISTENER) == null) return;
        channel.pipeline().remove(CLICK_LISTENER);
        sendGameMode(player, player.getGameMode().getValue());
        player.setAllowFlight(player.getAllowFlight()); // sends the real flying state again
    }

    private static void sendGameMode(Player player, int mode) throws ReflectiveOperationException {
        Class<?> packet = Class.forName(GAME + "ClientboundGameEventPacket");
        Field change = packet.getField("CHANGE_GAME_MODE");
        send(player, packet.getConstructor(change.getType(), float.class).newInstance(change.get(null), (float) mode));
    }

    private static void send(Player player, Object packet) throws ReflectiveOperationException {
        Object listener = listener(player);
        Method send = listener.getClass().getMethod("send", Class.forName("net.minecraft.network.protocol.Packet"));
        send.invoke(listener, packet);
    }

    private static Channel channel(Player player) throws ReflectiveOperationException {
        Object connection = field(listener(player), "connection");
        return (Channel) field(connection, "channel");
    }

    private static Object listener(Player player) throws ReflectiveOperationException {
        return field(handle(player), "connection");
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!field.getName().equals(name)) continue;
                field.setAccessible(true);
                return field.get(owner);
            }
        }
        throw new NoSuchFieldException(owner.getClass().getName() + "." + name);
    }

    private static Object handle(Entity entity) throws ReflectiveOperationException {
        return entity.getClass().getMethod("getHandle").invoke(entity);
    }
}
