package dev.deadlydelivery;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class CourierTerminalItem extends Item {
    public CourierTerminalItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            showTerminal(serverPlayer);
        }
        return InteractionResult.SUCCESS;
    }

    private static void showTerminal(ServerPlayer player) {
        CourierPlayerData.PlayerStats stats =
            CourierPlayerData.get((net.minecraft.server.level.ServerLevel) player.level()).getStats(player.getUUID());

        player.sendSystemMessage(Component.literal("§6§l══ COURIER TERMINAL ══"));
        player.sendSystemMessage(Component.literal("§eМаксимум этажей: §f" + stats.maxFloor() + "/51"));
        player.sendSystemMessage(Component.literal("§eДеньги: §6$" + stats.money()));
        player.sendSystemMessage(Component.literal("§eЛучшая находка: §7пока не определена"));
        player.sendSystemMessage(Component.literal("§7Оценка по стоимости и весу появится в будущей системе находок."));
        player.sendSystemMessage(Component.literal("§6§l══ ИНДЕКС ЕДЫ (" +
            stats.discoveredFood().size() + "/" + FoodItems.CATALOGUE.size() + ") ══"));

        for (FoodItems.FoodDefinition food : FoodItems.CATALOGUE.values()) {
            boolean found = stats.discoveredFood().contains(food.id());
            String status = found ? "§aНАЙДЕНО" : "§cНЕ НАЙДЕНО";
            player.sendSystemMessage(Component.literal(
                status + " §f" + food.displayName() + " §8| §7" + food.description()
            ));
        }

        player.sendSystemMessage(Component.literal("§8Индекс монстров появится после добавления монстров."));
    }
}
