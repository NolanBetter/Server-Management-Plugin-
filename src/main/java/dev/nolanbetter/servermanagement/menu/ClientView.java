package dev.nolanbetter.servermanagement.menu;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Changes what one player's game shows, without changing anything on the server.
 * Paper has no methods for this, so it uses Minecraft's own packets.
 */
public final class ClientView {
    /** What the game does, heard by listening in on the packets it sends. Runs on the network thread. */
    interface Listener {
        void onClick();

        void onProbeArrived();

        void onProbeAnswered();

        /** The player's game finished one of its own ticks. */
        void onGameTick();
    }

    private static final String GAME = "net.minecraft.network.protocol.game.";
    private static final String COMMON = "net.minecraft.network.protocol.common.";
    private static final String LISTENER = "servermanagement_menu";
    /** What the game sends for a left click while it thinks it is in spectator mode. */
    private static final String SPECTATOR_CLICK = "ServerboundSpectatorActionPacket";
    private static final String ACTION = "ServerboundPlayerActionPacket";
    private static final String PONG = "ServerboundPongPacket";
    private static final String TICK = "ServerboundClientTickEndPacket";
    /** Marks our own pings, so answers to other plugins' pings are left alone. */
    private static final int PING_ID = 0x534D6E75;
    private static final int SPECTATOR = 3;
    private static final int OFF_HAND_SLOT = 40;
    private static final byte USING_OFF_HAND = 0b11;

    private ClientView() {}

    /**
     * The server has let every real player in through one of its own doors: the internet, or Geyser's for Bedrock.
     * Fight Bots and other fake players have a made-up connection that never came through a door.
     */
    public static boolean isRealPlayer(Player player) {
        try {
            return channel(player).parent() != null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return true;
        }
    }

    /** Takes away what /attribute added. Boosts from armor, potions and sprinting are kept apart by the game and stay. */
    public static void removeCommandModifiers(AttributeInstance attribute) throws ReflectiveOperationException {
        Object instance = field(attribute, "handle");
        for (Object modifier : (Iterable<?>) instance.getClass().getMethod("getPermanentModifiers").invoke(instance)) {
            instance.getClass().getMethod("removeModifier", modifier.getClass()).invoke(instance, modifier);
        }
    }

    /** Looks through another entity. The server still sees the player's own mouse movement. */
    static void look(Player player, Entity through) throws ReflectiveOperationException {
        send(player, Class.forName(GAME + "ClientboundSetCameraPacket")
            .getConstructor(Class.forName("net.minecraft.world.entity.Entity")).newInstance(handle(through)));
    }

    /** Turns the player's head up or down from where it is. Only their game knows, until it reports the new direction. */
    static void tilt(Player player, float degrees) throws ReflectiveOperationException {
        send(player, Class.forName(GAME + "ClientboundPlayerRotationPacket")
            .getConstructor(float.class, boolean.class, float.class, boolean.class).newInstance(0f, true, degrees, true));
    }

    /**
     * Hides the crosshair and the held item by letting the game think it is in spectator mode.
     * Clicks arrive differently then, so they are passed on to the listener.
     */
    static void start(Player player, Listener listener) throws ReflectiveOperationException {
        Class.forName(GAME + SPECTATOR_CLICK); // without this packet clicking would stop working, so don't hide anything
        Method action = Class.forName(GAME + ACTION).getMethod("getAction");
        Method pongId = Class.forName(COMMON + PONG).getMethod("getId");
        channel(player).pipeline().addBefore("packet_handler", LISTENER, new ChannelInboundHandlerAdapter() {
            @Override
            public void channelRead(ChannelHandlerContext context, Object packet) throws Exception {
                String name = packet.getClass().getSimpleName();
                switch (name) {
                    case SPECTATOR_CLICK -> listener.onClick();
                    case TICK -> listener.onGameTick();
                    case PONG -> {
                        if ((int) pongId.invoke(packet) == PING_ID) {
                            listener.onProbeArrived();
                            return;
                        }
                    }
                    case ACTION -> {
                        if (action.invoke(packet).toString().equals("RELEASE_USE_ITEM")) {
                            listener.onProbeAnswered();
                            return; // the player never used anything, so the server doesn't need to know
                        }
                    }
                    default -> { }
                }
                super.channelRead(context, packet);
            }
        });
        sendGameMode(player, SPECTATOR);
        // Something for the screen probe to "use". Nobody sees it, and the real item is sent back in stop().
        Class<?> item = Class.forName("net.minecraft.world.item.ItemStack");
        Object stone = Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack").getMethod("asNMSCopy", ItemStack.class)
            .invoke(null, new ItemStack(Material.STONE));
        send(player, Class.forName(GAME + "ClientboundSetPlayerInventoryPacket").getConstructor(int.class, item).newInstance(OFF_HAND_SLOT, stone));
    }

    @SuppressWarnings("deprecation") // the packet needs the number
    static void stop(Player player) throws ReflectiveOperationException {
        Channel channel = channel(player);
        if (channel.pipeline().get(LISTENER) == null) return;
        channel.pipeline().remove(LISTENER);
        sendGameMode(player, player.getGameMode().getValue());
        player.setAllowFlight(player.getAllowFlight()); // sends the real flying state again
        player.updateInventory();
    }

    /**
     * Finds out if a screen such as the Esc menu is open. The game is told it is using an item, and it
     * answers at once that the button isn't held. It only does that while no screen is open.
     */
    static void probeScreen(Player player) throws ReflectiveOperationException {
        Class<?> accessor = Class.forName("net.minecraft.network.syncher.EntityDataAccessor");
        Field flags = Class.forName("net.minecraft.world.entity.LivingEntity").getDeclaredField("DATA_LIVING_ENTITY_FLAGS");
        flags.setAccessible(true);
        Object using = Class.forName("net.minecraft.network.syncher.SynchedEntityData$DataValue")
            .getMethod("create", accessor, Object.class).invoke(null, flags.get(null), USING_OFF_HAND);
        send(player, Class.forName(GAME + "ClientboundSetEntityDataPacket").getConstructor(int.class, List.class)
            .newInstance(player.getEntityId(), List.of(using)));
        // Answered right away even with a screen open, so it tells when the probe got there.
        send(player, Class.forName(COMMON + "ClientboundPingPacket").getConstructor(int.class).newInstance(PING_ID));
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
