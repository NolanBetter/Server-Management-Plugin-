package dev.nolanbetter.servermanagement;

import io.papermc.paper.datacomponent.DataComponentType;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.BundleContents;
import io.papermc.paper.datacomponent.item.ChargedProjectiles;
import io.papermc.paper.datacomponent.item.Fireworks;
import io.papermc.paper.datacomponent.item.ItemContainerContents;
import io.papermc.paper.datacomponent.item.ItemEnchantments;
import io.papermc.paper.datacomponent.item.PotionContents;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.Tag;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

/** Finds item data that can't exist in normal survival, and takes it off. */
public final class ItemCleaner {
    /** Data no survival item ever has changed. Names, lore, colours, trims and looks are left alone. */
    private static final List<DataComponentType> HACKED = List.of(
        DataComponentTypes.UNBREAKABLE, DataComponentTypes.MAX_DAMAGE, DataComponentTypes.MAX_STACK_SIZE,
        DataComponentTypes.FOOD, DataComponentTypes.CONSUMABLE, DataComponentTypes.USE_REMAINDER, DataComponentTypes.USE_COOLDOWN,
        DataComponentTypes.USE_EFFECTS, DataComponentTypes.TOOL, DataComponentTypes.WEAPON, DataComponentTypes.GLIDER,
        DataComponentTypes.DAMAGE_RESISTANT, DataComponentTypes.DEATH_PROTECTION, DataComponentTypes.BLOCKS_ATTACKS,
        DataComponentTypes.PIERCING_WEAPON, DataComponentTypes.KINETIC_WEAPON, DataComponentTypes.ATTACK_RANGE,
        DataComponentTypes.MINIMUM_ATTACK_CHARGE, DataComponentTypes.DAMAGE_TYPE, DataComponentTypes.POTION_DURATION_SCALE,
        DataComponentTypes.CONTAINER_LOOT);
    /** More of the same, by name: some have no constant in the Paper API, and older versions of the game don't have all of them. */
    private static final List<String> HACKED_BY_NAME = List.of("entity_data", "dispense_behavior", "block_transformer", "mob_visibility",
        "cooking_fuel", "brewing_fuel", "compostable", "villager_food");
    /** Where the text of a sign can be. A line can run a command as whoever clicks it. */
    private static final List<String> SIGN_TEXT = List.of("sign_text_front", "sign_text_back", "block_entity_data");

    /**
     * @param item    the cleaned item, or null if nothing should be left
     * @param feature the first rule it broke, or null if the item was fine
     */
    public record Result(@Nullable ItemStack item, @Nullable Feature feature) {}

    private ItemCleaner() {}

    /**
     * @param delete remove bad items completely instead of making them normal
     */
    public static Result clean(ItemStack original, Predicate<Feature> allowed, boolean delete) {
        if (original.isEmpty()) return new Result(original, null);
        if (BlockGuard.isEgg(original.getType()) && !allowed.test(Feature.EGGS)) return new Result(null, Feature.EGGS);

        ItemStack item = original.clone();
        Feature broken = null;
        if (!allowed.test(Feature.ATTRIBUTES) && item.isDataOverridden(DataComponentTypes.ATTRIBUTE_MODIFIERS)) {
            item.resetData(DataComponentTypes.ATTRIBUTE_MODIFIERS);
            broken = Feature.ATTRIBUTES;
        }
        if (!allowed.test(Feature.OP_ITEMS) && removeHackedData(item)) broken = Feature.OP_ITEMS;
        if (!allowed.test(Feature.COMMAND_BLOCKS) && removeSignCommands(item)) broken = Feature.COMMAND_BLOCKS;
        if (broken != null && delete) return new Result(null, broken);

        Feature inside = cleanContents(item, allowed, delete);
        return new Result(item, broken != null ? broken : inside);
    }

    private static boolean removeHackedData(ItemStack item) {
        boolean changed = false;
        for (DataComponentType type : HACKED) {
            if (!item.isDataOverridden(type)) continue;
            item.resetData(type);
            changed = true;
            if (type == DataComponentTypes.MAX_STACK_SIZE) item.setAmount(Math.min(item.getAmount(), item.getMaxStackSize()));
        }
        for (String key : HACKED_BY_NAME) changed |= reset(item, key);
        // Spawners keep their data: spawner plugins store the mob type there, and placing them is checked separately.
        if (item.getType() != Material.SPAWNER) changed |= reset(item, "block_entity_data");
        changed |= cleanEnchantments(item, DataComponentTypes.ENCHANTMENTS, item.getType() != Material.ENCHANTED_BOOK);
        changed |= cleanEnchantments(item, DataComponentTypes.STORED_ENCHANTMENTS, false);
        changed |= cleanPotion(item);
        changed |= cleanFirework(item);
        return changed;
    }

    /** Whether this item has other data than normal under this name, such as "dispense_behavior". */
    static boolean isChanged(ItemStack item, String key) {
        DataComponentType type = Registry.DATA_COMPONENT_TYPE.get(Key.key(key));
        return type != null && item.isDataOverridden(type);
    }

    private static boolean reset(ItemStack item, String key) {
        if (!isChanged(item, key)) return false;
        item.resetData(Registry.DATA_COMPONENT_TYPE.get(Key.key(key)));
        return true;
    }

    /** Signs keep their normal text, but not text that runs a command. */
    private static boolean removeSignCommands(ItemStack item) {
        if (SIGN_TEXT.stream().noneMatch(key -> isChanged(item, key))) return false;
        if (!Tag.ALL_SIGNS.isTagged(item.getType()) || !item.getItemMeta().getAsComponentString().contains("run_command")) return false;
        for (String key : SIGN_TEXT) reset(item, key);
        return true;
    }

    private static boolean cleanEnchantments(ItemStack item, DataComponentType.Valued<ItemEnchantments> type, boolean mustFit) {
        ItemEnchantments data = item.getData(type);
        if (data == null || data.enchantments().isEmpty()) return false;
        Map<Enchantment, Integer> kept = new LinkedHashMap<>();
        data.enchantments().forEach((enchantment, level) -> {
            if (mustFit && !enchantment.canEnchantItem(item)) return;
            for (Enchantment other : kept.keySet()) {
                if (enchantment.conflictsWith(other) || other.conflictsWith(enchantment)) return;
            }
            kept.put(enchantment, Math.min(level, enchantment.getMaxLevel()));
        });
        if (kept.equals(data.enchantments())) return false;
        if (kept.isEmpty()) item.resetData(type);
        else item.setData(type, ItemEnchantments.itemEnchantments(kept));
        return true;
    }

    private static boolean cleanPotion(ItemStack item) {
        PotionContents data = item.getData(DataComponentTypes.POTION_CONTENTS);
        if (data == null || data.customEffects().isEmpty()) return false;
        item.setData(DataComponentTypes.POTION_CONTENTS,
            PotionContents.potionContents().potion(data.potion()).customColor(data.customColor()).customName(data.customName()));
        return true;
    }

    private static boolean cleanFirework(ItemStack item) {
        Fireworks data = item.getData(DataComponentTypes.FIREWORKS);
        if (data == null || data.flightDuration() <= 3 && data.effects().size() <= 7) return false;
        item.setData(DataComponentTypes.FIREWORKS,
            Fireworks.fireworks(data.effects().subList(0, Math.min(7, data.effects().size())), Math.min(3, data.flightDuration())));
        return true;
    }

    /** Looks inside shulker boxes, bundles and loaded crossbows. */
    private static @Nullable Feature cleanContents(ItemStack item, Predicate<Feature> allowed, boolean delete) {
        Feature broken = null;
        ItemContainerContents container = item.getData(DataComponentTypes.CONTAINER);
        if (container != null) {
            Contents contents = cleanAll(container.contents(), allowed, delete, true);
            if (contents.broken() != null) {
                broken = contents.broken();
                item.setData(DataComponentTypes.CONTAINER, ItemContainerContents.containerContents(contents.items()));
            }
        }
        BundleContents bundle = item.getData(DataComponentTypes.BUNDLE_CONTENTS);
        if (bundle != null) {
            Contents contents = cleanAll(bundle.contents(), allowed, delete, false);
            if (contents.broken() != null) {
                broken = contents.broken();
                item.setData(DataComponentTypes.BUNDLE_CONTENTS, BundleContents.bundleContents(contents.items()));
            }
        }
        ChargedProjectiles charged = item.getData(DataComponentTypes.CHARGED_PROJECTILES);
        if (charged != null) {
            List<ItemStack> loaded = charged.projectiles();
            boolean tooMany = loaded.size() > 3 && !allowed.test(Feature.OP_ITEMS);
            Contents contents = cleanAll(tooMany ? loaded.subList(0, 3) : loaded, allowed, delete, false);
            if (contents.broken() != null || tooMany) {
                broken = contents.broken() != null ? contents.broken() : Feature.OP_ITEMS;
                item.setData(DataComponentTypes.CHARGED_PROJECTILES, ChargedProjectiles.chargedProjectiles(contents.items()));
            }
        }
        return broken;
    }

    private record Contents(List<ItemStack> items, @Nullable Feature broken) {}

    private static Contents cleanAll(List<ItemStack> items, Predicate<Feature> allowed, boolean delete, boolean keepSlots) {
        List<ItemStack> cleaned = new ArrayList<>();
        Feature broken = null;
        for (ItemStack item : items) {
            Result result = clean(item, allowed, delete);
            if (result.feature() != null) broken = result.feature();
            if (result.item() != null) cleaned.add(result.item());
            else if (keepSlots) cleaned.add(ItemStack.empty());
        }
        return new Contents(cleaned, broken);
    }
}
