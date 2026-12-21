package dev.deadlydelivery;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.core.Registry;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Registered food catalogue. Values are intentionally kept in one place so
 * loot generation, storage and the shop can use the same item identities.
 */
public final class FoodItems {
    private FoodItems() {}

    public record FoodDefinition(String id, String displayName, int basePrice, boolean heavy) {}

    public static final Map<String, Item> ITEMS = new LinkedHashMap<>();
    public static final Map<String, FoodDefinition> CATALOGUE = new LinkedHashMap<>();

    private static final FoodDefinition[] DEFINITIONS = {
        new FoodDefinition("corn", "Corn", 11, false),
        new FoodDefinition("potato", "Potato", 6, false),
        new FoodDefinition("jelly_beans", "Jelly Beans", 5, false),
        new FoodDefinition("pizza_crust_end", "Pizza Crust End", 8, false),
        new FoodDefinition("plain_lucky_o_milk", "Plain Lucky O' Milk", 11, false),
        new FoodDefinition("tomato_soup", "Tomato Soup", 8, false),
        new FoodDefinition("milk", "Milk", 10, false),
        new FoodDefinition("strange_meat", "Strange Meat", 15, false),
        new FoodDefinition("carrot", "Carrot", 5, false),
        new FoodDefinition("fish_bone", "Fish Bone", 7, false),
        new FoodDefinition("strawberry", "Strawberry", 14, false),
        new FoodDefinition("burnt_turkey", "Burnt Turkey", 15, true)
    };

    public static void register() {
        for (FoodDefinition definition : DEFINITIONS) {
            Item item = Registry.register(
                BuiltInRegistries.ITEM,
                ResourceLocation.fromNamespaceAndPath(DeadlyDelivery.MOD_ID, definition.id()),
                new Item(new Item.Properties().stacksTo(definition.heavy() ? 1 : 16))
            );
            ITEMS.put(definition.id(), item);
            CATALOGUE.put(definition.id(), definition);
        }
        DeadlyDelivery.LOGGER.info("Registered {} Deadly Delivery food items.", ITEMS.size());
    }

    public static Item get(String id) {
        return ITEMS.get(id);
    }
}
