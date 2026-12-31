package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.jspecify.annotations.Nullable;

/**
 * The menu while it is open. The player sits on an invisible horse, so moving the mouse turns
 * their head on the server, while their screen looks through a camera that stays still.
 * That head movement is what drives the cursor.
 */
public final class MenuSession {
    /** Pixels the cursor moves per degree of mouse movement at sensitivity 50. */
    private static final float SPEED = 6;
    /** How high a player sits on a horse, and how far they sink into a display, so they stay at the same height. */
    private static final double HORSE_HEIGHT = 0.85, DISPLAY_HEIGHT = 0.6;

    final ServerManagement plugin;
    final Player player;
    private final Location start;
    private final boolean wasFlying;
    private final Entity seat;
    private final Entity camera;
    private final Interaction clickCatcher;
    private final Canvas canvas;
    private final Cursor cursor;

    private Page page;
    private List<Ui.Region> regions = List.of();
    private float cursorX = Canvas.WIDTH / 2, cursorY = Canvas.HEIGHT / 2;
    private float lastYaw, lastPitch;
    private int age;
    private int hot = -1;
    private boolean dirty = true;
    private int lastClick = -10;
    private @Nullable Outcome toast;
    private int toastUntil;
    private boolean closed;

    MenuSession(ServerManagement plugin, Player player) {
        this.plugin = plugin;
        this.player = player;
        this.page = new RulesPage();
        start = player.getLocation();
        wasFlying = player.isFlying();

        Location eye = player.getEyeLocation();
        eye.setPitch(0);
        seat = spawnSeat();
        camera = spawnCamera(eye);
        clickCatcher = eye.getWorld().spawn(eye.clone().subtract(0, 1, 0), Interaction.class, box -> {
            hide(box);
            box.setInteractionWidth(2);
            box.setInteractionHeight(2);
        });
        for (Entity entity : List.of(seat, camera, clickCatcher)) player.showEntity(plugin, entity);

        canvas = new Canvas(plugin, player, eye, settings().getInt("menu.size", 100));
        cursor = new Cursor(canvas);
        render();
        moveCursorTo(cursorX, cursorY);
        seat.addPassenger(player);
        play(Sound.UI_BUTTON_CLICK, 1.2f);
    }

    private Entity spawnSeat() {
        Location under = start.clone().subtract(0, HORSE_HEIGHT, 0);
        under.setPitch(0);
        Horse horse = under.getWorld().spawn(under, Horse.class, animal -> {
            hide(animal);
            animal.setInvisible(true);
            animal.setCollidable(false);
            animal.setAI(false);
            animal.setAdult();
            animal.setTamed(true); // so pressing E asks to open its inventory, which is how we notice E
        });
        if (horse.isValid()) return horse;
        // Some protection plugins don't let any animal spawn. This seat always works, only without E to close.
        return under.getWorld().spawn(start.clone().add(0, DISPLAY_HEIGHT, 0), TextDisplay.class, MenuSession::hide);
    }

    private Entity spawnCamera(Location eye) {
        Location feet = start.clone();
        feet.setPitch(0);
        // Player-shaped, so the view stays at eye height and doesn't dip when the menu opens and closes.
        Mannequin body = feet.getWorld().spawn(feet, Mannequin.class, person -> {
            hide(person);
            person.setInvisible(true);
            person.setCollidable(false);
            person.setImmovable(true);
        });
        return body.isValid() ? body : eye.getWorld().spawn(eye, TextDisplay.class, MenuSession::hide);
    }

    /** Only the player with the menu gets to know about these entities, and they are never saved. */
    private static void hide(Entity entity) {
        entity.setPersistent(false);
        entity.setVisibleByDefault(false);
        entity.setInvulnerable(true);
        entity.setSilent(true);
        entity.setGravity(false);
    }

    boolean isSeated() {
        return player.getVehicle() == seat;
    }

    FileConfiguration settings() {
        return plugin.getConfig();
    }

    // ---- every tick ----

    void tick() {
        age++;
        // Give the client a moment to load the camera entity before looking through it.
        if (age == 2 || age == 4 || age == 10) {
            try {
                ClientView.look(player, camera);
            } catch (ReflectiveOperationException e) {
                plugin.getLogger().warning("The menu doesn't work on this Minecraft version yet: " + e);
                plugin.menu().close(player);
                player.sendMessage(Component.text("The menu doesn't work on this Minecraft version yet. Use /sm help instead.", NamedTextColor.RED));
                return;
            }
        }
        if (age == 2) hideHand();
        moveCursor();
        if (toast != null && age > toastUntil) {
            toast = null;
            dirty = true;
        }
        int nowHot = clickableAtCursor();
        if (dirty || nowHot != hot || age % 20 == 0) {
            render();
            hot = clickableAtCursor();
        }
    }

    private void moveCursor() {
        float yaw = player.getYaw(), pitch = player.getPitch();
        float turn = Location.normalizeYaw(yaw - lastYaw), tilt = pitch - lastPitch;
        lastYaw = yaw;
        lastPitch = pitch;
        if (age <= 3 || turn == 0 && tilt == 0) return; // sitting down can turn the head by itself
        float speed = SPEED * settings().getInt("menu.sensitivity", 50) / 50f;
        moveCursorTo(Math.clamp(cursorX + turn * speed, 0, Canvas.WIDTH - 5), Math.clamp(cursorY + tilt * speed, 0, Canvas.HEIGHT - 8));
    }

    private void moveCursorTo(float x, float y) {
        cursorX = x;
        cursorY = y;
        cursor.show(x, y, settings().getString("menu.cursor-color", "white"));
    }

    private void hideHand() {
        try {
            ClientView.hideHand(player, () -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (!closed) click();
            }));
        } catch (ReflectiveOperationException | RuntimeException e) {
            plugin.getLogger().warning("Could not hide the crosshair in the menu: " + e);
        }
        player.sendActionBar(Component.empty()); // instead of "Press Left Shift to dismount"
    }

    private int clickableAtCursor() {
        for (int i = regions.size() - 1; i >= 0; i--) {
            Ui.Region region = regions.get(i);
            if (region.click() != null && region.contains(cursorX, cursorY)) return i;
        }
        return -1;
    }

    // ---- drawing ----

    private void render() {
        dirty = false;
        Ui ui = new Ui(canvas, cursorX, cursorY, settings().getBoolean("menu.see-through", true));
        drawTopBar(ui);
        page.draw(ui, this);
        if (toast != null) {
            float width = FontWidth.of(toast.message()) + 20;
            ui.rectangle(20, 320 - width / 2, 338, width, 17, toast.ok() ? 0xFF2F6B2F : 0xFF7A2B2B);
            ui.rectangle(21, 320 - width / 2 + 1, 339, width - 2, 15, 0xFF1D1D1D);
            ui.text(22, 320, 343, 1, Align.CENTER, toast.message(), toast.ok() ? Ui.GOOD : Ui.BAD);
        }
        canvas.show();
        regions = ui.regions();
    }

    private void drawTopBar(Ui ui) {
        ui.rectangle(0, 23, 13, 594, 28, 0xFF2D2D2D);
        ui.rectangle(1, 23, 13, 594, 1, 0xFF565656);
        ui.rectangle(1, 23, 42, 594, 1, 0xFF1A1A1A);

        boolean overClose = ui.hovering(28, 17, 34, 20);
        if (overClose) ui.rectangle(1, 28, 17, 34, 20, 0xFF6A6A6A);
        ui.text(3, 34, 24, "X (E)", Ui.WHITE);
        ui.clickable(28, 17, 34, 20, () -> plugin.menu().close(player));

        tab(ui, 184, "Rules", page instanceof RulesPage || page instanceof FeaturePage, RulesPage::new);
        tab(ui, 252, "Players", page instanceof PlayersPage || page instanceof PersonPage, PlayersPage::new);
        tab(ui, 320, "Activity", page instanceof ActivityPage, ActivityPage::new);
        tab(ui, 388, "Settings", page instanceof SettingsPage, SettingsPage::new);

        float nameWidth = FontWidth.of(player.getName());
        ui.text(3, 607 - nameWidth, 20, player.getName(), Ui.WHITE);
        ui.text(3, 607 - nameWidth, 30, "Owner", Ui.GOOD);
        ui.head(3, 607 - nameWidth - 24, 19, 18, player.getUniqueId(), player.getName());
    }

    private void tab(Ui ui, float x, String title, boolean active, java.util.function.Supplier<Page> target) {
        if (ui.hovering(x, 18, 64, 19)) ui.rectangle(1, x, 18, 64, 19, 0xFF6A6A6A);
        if (active) ui.rectangle(2, x, 36, 64, 1, 0xFFFFFFFF);
        ui.text(3, x + 32, 24, 1, Align.CENTER, title, Ui.WHITE);
        ui.clickable(x, 18, 64, 19, () -> open(target.get()));
    }

    // ---- used by pages ----

    void open(Page next) {
        page = next;
        dirty = true;
    }

    void redraw() {
        dirty = true;
    }

    void toast(Outcome outcome) {
        toast = outcome;
        toastUntil = age + 70;
        dirty = true;
    }

    /** Position of the cursor, for sliders. */
    float cursorX() {
        return cursorX;
    }

    void settingsChanged() {
        plugin.saveConfig();
        canvas.resize(settings().getInt("menu.size", 100));
        moveCursorTo(cursorX, cursorY);
        dirty = true;
    }

    // ---- input ----

    void click() {
        // Holding the button swings the arm over and over, which is still only one click.
        boolean held = age - lastClick <= 3;
        lastClick = age;
        int at = clickableAtCursor();
        if (held || at < 0) return;
        Runnable action = regions.get(at).click();
        if (action == null) return;
        play(Sound.UI_BUTTON_CLICK, 1);
        action.run();
        if (!closed) dirty = true;
    }

    void scroll(int rows) {
        for (int i = regions.size() - 1; i >= 0; i--) {
            Ui.Region region = regions.get(i);
            if (region.scroll() != null && region.contains(cursorX, cursorY)) {
                region.scroll().scroll(rows);
                dirty = true;
                return;
            }
        }
    }

    boolean owns(Entity entity) {
        return entity.equals(seat) || entity.equals(clickCatcher);
    }

    private void play(Sound sound, float pitch) {
        if (settings().getBoolean("menu.sounds", true)) player.playSound(player, sound, SoundCategory.MASTER, 0.35f, pitch);
    }

    // ---- closing ----

    /** @param goBack put the player back where they were, false when they are leaving or already moved */
    void close(boolean goBack) {
        if (closed) return;
        closed = true;
        try {
            if (player.isOnline()) {
                ClientView.look(player, player);
                ClientView.showHand(player);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            plugin.getLogger().warning("Could not reset the camera: " + e);
        }
        seat.removePassenger(player);
        if (goBack) {
            player.teleport(start);
            if (wasFlying && player.getAllowFlight()) player.setFlying(true);
        }
        canvas.remove();
        cursor.remove();
        clickCatcher.remove();
        camera.remove();
        seat.remove();
    }

    boolean isClosed() {
        return closed;
    }
}
