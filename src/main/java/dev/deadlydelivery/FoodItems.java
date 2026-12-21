package dev.deadlydelivery;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Registered food catalogue. Values are intentionally kept in one place so
 * loot generation, storage and the shop can use the same item identities.
 */
public final class FoodItems {
    private FoodItems() {}

    public record FoodDefinition(String id, String displayName, int basePrice, boolean heavy, String description) {}

    public static final Map<String, Item> ITEMS = new LinkedHashMap<>();
    public static final Map<String, FoodDefinition> CATALOGUE = new LinkedHashMap<>();

    private static final FoodDefinition[] DEFINITIONS = {
        new FoodDefinition("corn", "Corn", 11, false, "Plump kernels, almost like they're grinning at you."),
        new FoodDefinition("potato", "Potato", 6, false, "A common staple in the apocalypse, plain but filling."),
        new FoodDefinition("jelly_beans", "Jelly Beans", 5, false, "A handful of colorful beans. Eating them causes a random temporary positive or negative effect."),
        new FoodDefinition("pizza_crust_end", "Pizza Crust End", 8, false, "I told them not to order the deep-dish."),
        new FoodDefinition("plain_lucky_o_milk", "Plain Lucky O' Milk", 11, false, "Tastes like Vietnamese soy milk, is much better warm."),
        new FoodDefinition("tomato_soup", "Tomato Soup", 8, false, "A can of tomato soup, a red deeper than blood."),
        new FoodDefinition("milk", "Milk", 10, false, "Staying fresh for 10 years? Cows are curious about it."),
        new FoodDefinition("strange_meat", "Strange Meat", 15, false, "Don't ask me about the origin of this meat."),
        new FoodDefinition("carrot", "Carrot", 5, false, "Staff's favorite snack."),
        new FoodDefinition("fish_bone", "Fish Bone", 7, false, "Could be from dinner... or someone's pet."),
        new FoodDefinition("strawberry", "Strawberry", 14, false, "Red & Juicy."),
        new FoodDefinition("burnt_turkey", "Burnt Turkey", 15, true, "A heavily burnt turkey served on a plate.")
    };

    public static void register() {
        for (FoodDefinition definition : DEFINITIONS) {
            Identifier id = Identifier.fromNamespaceAndPath(DeadlyDelivery.MOD_ID, definition.id());
            ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id);
            Item item = Registry.register(
                BuiltInRegistries.ITEM,
                id,
                new Item(new Item.Properties()
                    .setId(itemKey)
                    .stacksTo(definition.heavy() ? 1 : 16))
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
