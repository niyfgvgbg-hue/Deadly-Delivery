package dev.deadlydelivery;

import com.mojang.logging.LogUtils;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.InteractionResult;
import org.slf4j.Logger;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class DeadlyDelivery implements ModInitializer {
    public static final String MOD_ID = "deadlydelivery";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static final Map<BlockPos, Integer> PANELS = new ConcurrentHashMap<>();
    private static final Map<BlockPos, BlockPos> BARREL_TRAPS = new ConcurrentHashMap<>();
    private static final Set<BlockPos> ELEVATORS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Integer> PLAYER_FLOORS = new ConcurrentHashMap<>();
    private static final Map<UUID, BlockPos> PLAYER_ELEVATORS = new ConcurrentHashMap<>();
    private static final Map<UUID, String> PLAYER_DIMENSIONS = new ConcurrentHashMap<>();
    private static BlockPos mainElevator;
    private static String elevatorDimension;
    private static String elevatorRarity = "Common";

    @Override
    public void onInitialize() {
        FoodItems.register();
        registerCommands();
        UseBlockCallback.EVENT.register(this::onUseBlock);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            processBarrelTraps(server.overworld());
            enforceHeavyCarry(server);
        });
        LOGGER.info("Deadly Delivery initialized.");
    }

    private void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(Commands.literal("dd").requires(source -> source.getEntity() instanceof ServerPlayer player && source.getServer().getPlayerList().isOp(player.nameAndId()))
                .then(Commands.literal("spawn_elevator")
                    .then(Commands.argument("rarity", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            for (String rarity : new String[]{"Common","Uncommon","Rare","VeryRare","Epic","Legendary","Mythic","Ancient","Divine","Unique"}) builder.suggest(rarity);
                            return builder.buildFuture();
                        })
                        .executes(context -> {
                            String rarity = StringArgumentType.getString(context, "rarity");
                            if (!isRarity(rarity)) {
                                context.getSource().sendFailure(Component.literal("Unknown rarity. Use Common, Uncommon, Rare, VeryRare, Epic, Legendary, Mythic, Ancient, Divine or Unique."));
                                return 0;
                            }
                            ServerLevel level = context.getSource().getLevel();
                            BlockPos pos = BlockPos.containing(context.getSource().getPosition());
                            buildElevator(level, pos, rarity);
                            context.getSource().sendSuccess(() -> Component.literal("Deadly Delivery elevator spawned: " + rarity), true);
                            return 1;
                        })))
                .then(Commands.literal("remove_elevators").executes(context -> {
                    ServerLevel level = context.getSource().getLevel();
                    int removed = 0;
                    for (BlockPos pos : Set.copyOf(ELEVATORS)) {
                        if (level.dimension().identifier().toString().equals(elevatorDimension)) {
                            clearElevator(level, pos);
                            removed++;
                        }
                    }
                    ELEVATORS.clear();
                    PANELS.clear();
                    mainElevator = null;
                    elevatorDimension = null;
                    final int removedCount = removed;
                    context.getSource().sendSuccess(() -> Component.literal("Removed tracked elevators: " + removedCount), true);
                    return 1;
                }))
                .then(Commands.literal("info").executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(
                        "Deadly Delivery | Elevator: " + (mainElevator == null ? "not spawned" : elevatorRarity) +
                        " | Tracked panels: " + PANELS.size()), false);
                    return 1;
                }))
                .then(Commands.literal("reload").executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal("Deadly Delivery runtime data refreshed."), true);
                    return 1;
                }))
            )
        );

        // Available to every player: storage pages are not operator-only.
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(Commands.literal("ddstorage")
                .executes(context -> {
                    if (!(context.getSource().getEntity() instanceof ServerPlayer player)) return 0;
                    openSharedStorage(player, 1);
                    return 1;
                })
                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                    .executes(context -> {
                        if (!(context.getSource().getEntity() instanceof ServerPlayer player)) return 0;
                        openSharedStorage(player, IntegerArgumentType.getInteger(context, "page"));
                        return 1;
                    }))
            )
        );
    }

    private static void openSharedStorage(ServerPlayer player, int page) {
        SharedStorageData storage = SharedStorageData.get(player.getServer().overworld());
        player.openMenu(new SimpleMenuProvider(
            (syncId, inventory, viewer) -> ChestMenu.sixRows(syncId, inventory, storage.createPage(page - 1)),
            Component.literal("Shared Food Storage - Page " + page)
        ));
        player.sendSystemMessage(Component.literal("Shared storage page " + page + ". Use /ddstorage <page> to switch pages."));
    }

    private InteractionResult onUseBlock(net.minecraft.world.entity.player.Player player, Level world,
                                    InteractionHand hand, BlockHitResult hit) {
        if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;
        if (!(world instanceof ServerLevel level)) return InteractionResult.PASS;

        // The lift's left-side chest is a shared, server-persistent storage page.
        if (mainElevator != null
                && level.dimension().identifier().toString().equals(elevatorDimension)
                && hit.getBlockPos().equals(mainElevator.offset(-1, 1, 1))) {
            openSharedStorage(serverPlayer, 1);
            return InteractionResult.SUCCESS;
        }

        Integer floor = PANELS.get(hit.getBlockPos());
        if (floor == null) return InteractionResult.PASS;

        if (floor == 0) {
            if (mainElevator == null) return InteractionResult.PASS;
            PLAYER_ELEVATORS.put(serverPlayer.getUUID(), mainElevator);
            PLAYER_DIMENSIONS.put(serverPlayer.getUUID(), elevatorDimension);
            PLAYER_FLOORS.put(serverPlayer.getUUID(), 1);
            teleportToFloor(serverPlayer, level, mainElevator, 1);
            serverPlayer.sendSystemMessage(Component.literal("Deadly Delivery — Floor 1"));
        } else if (floor == -1) {
            BlockPos origin = PLAYER_ELEVATORS.get(serverPlayer.getUUID());
            String dimension = PLAYER_DIMENSIONS.get(serverPlayer.getUUID());
            if (origin != null && level.dimension().identifier().toString().equals(dimension)) {
                PLAYER_FLOORS.remove(serverPlayer.getUUID());
                teleport(serverPlayer, level, origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 0.5);
                serverPlayer.sendSystemMessage(Component.literal("Returned to the surface."));
            }
        } else {
            BlockPos origin = PLAYER_ELEVATORS.get(serverPlayer.getUUID());
            String dimension = PLAYER_DIMENSIONS.get(serverPlayer.getUUID());
            if (origin != null && level.dimension().identifier().toString().equals(dimension)) {
                int next = Math.max(1, Math.min(51, floor));
                PLAYER_FLOORS.put(serverPlayer.getUUID(), next);
                teleportToFloor(serverPlayer, level, origin, next);
                serverPlayer.sendSystemMessage(Component.literal("Deadly Delivery — Floor " + next + " / 51"));
            }
        }
        return InteractionResult.SUCCESS;
    }

    private static boolean isRarity(String value) {
        return Set.of("Common","Uncommon","Rare","VeryRare","Epic","Legendary","Mythic","Ancient","Divine","Unique")
            .stream().anyMatch(value::equalsIgnoreCase);
    }

    private static void buildElevator(ServerLevel level, BlockPos origin, String rarity) {
        mainElevator = origin.immutable();
        elevatorDimension = level.dimension().identifier().toString();
        elevatorRarity = rarity;
        ELEVATORS.add(origin.immutable());

        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            level.setBlock(origin.offset(x, 0, z), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 3);
            level.setBlock(origin.offset(x, 1, z), Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(origin.offset(x, 2, z), Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(origin.offset(x, 3, z), Blocks.AIR.defaultBlockState(), 3);
            if (Math.abs(x) == 2 || Math.abs(z) == 2) {
                level.setBlock(origin.offset(x, 1, z), Blocks.DEEPSLATE_BRICKS.defaultBlockState(), 3);
                level.setBlock(origin.offset(x, 2, z), Blocks.DEEPSLATE_BRICKS.defaultBlockState(), 3);
            }
        }
        level.setBlock(origin.offset(0, 1, -2), Blocks.IRON_DOOR.defaultBlockState(), 3);
        level.setBlock(origin.offset(0, 2, -2), Blocks.IRON_DOOR.defaultBlockState(), 3);
        level.setBlock(origin.offset(0, 1, 0), Blocks.IRON_BLOCK.defaultBlockState(), 3);
        level.setBlock(origin.offset(0, 2, 0), Blocks.IRON_BARS.defaultBlockState(), 3);
        level.setBlock(origin.offset(0, 3, 0), Blocks.SEA_LANTERN.defaultBlockState(), 3);
        level.setBlock(origin.offset(1, 1, 1), Blocks.BARREL.defaultBlockState(), 3);
        level.setBlock(origin.offset(-1, 1, 1), Blocks.CHEST.defaultBlockState(), 3);
        level.setBlock(origin.offset(0, 1, 2), Blocks.STONE_BUTTON.defaultBlockState(), 3);
        PANELS.put(origin.offset(0, 1, 2).immutable(), 0);
        level.setBlock(origin.offset(-2, 3, 0), Blocks.LANTERN.defaultBlockState(), 3);
        level.setBlock(origin.offset(2, 3, 0), Blocks.LANTERN.defaultBlockState(), 3);
    }

    private static void teleportToFloor(ServerPlayer player, ServerLevel level, BlockPos origin, int floor) {
        BlockPos room = floorOrigin(origin, floor);
        buildFloor(level, room, floor);
        teleport(player, level, room.getX() + 0.5, room.getY() + 1, room.getZ() + 0.5);
    }

    private static BlockPos floorOrigin(BlockPos elevator, int floor) {
        return elevator.offset(floor * 72, -28, 0);
    }

    private static void buildFloor(ServerLevel level, BlockPos origin, int floor) {
        int width = 25;
        int depth = 25;
        for (int x = -width / 2; x <= width / 2; x++) for (int z = -depth / 2; z <= depth / 2; z++) {
            level.setBlock(origin.offset(x, 0, z), Blocks.DEEPSLATE_BRICKS.defaultBlockState(), 3);
            boolean outer = Math.abs(x) == width / 2 || Math.abs(z) == depth / 2;
            if (outer) {
                level.setBlock(origin.offset(x, 1, z), Blocks.DEEPSLATE_TILES.defaultBlockState(), 3);
                level.setBlock(origin.offset(x, 2, z), Blocks.DEEPSLATE_TILES.defaultBlockState(), 3);
                level.setBlock(origin.offset(x, 3, z), Blocks.DEEPSLATE_TILES.defaultBlockState(), 3);
            } else {
                level.setBlock(origin.offset(x, 1, z), Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(origin.offset(x, 2, z), Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(origin.offset(x, 3, z), Blocks.AIR.defaultBlockState(), 3);
            }
        }

        for (int x = -9; x <= 9; x++) {
            int wallZ = (floor % 3 == 0) ? 4 : ((floor % 3 == 1) ? -5 : 2);
            if (x != 0 && x != 5 && x != -5) {
                level.setBlock(origin.offset(x, 1, wallZ), Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState(), 3);
                level.setBlock(origin.offset(x, 2, wallZ), Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState(), 3);
            }
        }
        for (int z = -9; z <= 9; z++) {
            int wallX = (floor % 2 == 0) ? 5 : -4;
            if (z != 0 && z != 6 && z != -6) {
                level.setBlock(origin.offset(wallX, 1, z), Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState(), 3);
                level.setBlock(origin.offset(wallX, 2, z), Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState(), 3);
            }
        }

        for (BlockPos lamp : new BlockPos[]{origin.offset(-10, 3, -10), origin.offset(10, 3, -10),
                origin.offset(-10, 3, 10), origin.offset(10, 3, 10), origin.offset(0, 3, 0)}) {
            level.setBlock(lamp, Blocks.LANTERN.defaultBlockState(), 3);
        }

        BlockPos firstChest = origin.offset(-8, 1, -8);
        BlockPos secondChest = origin.offset(8, 1, 8);
        level.setBlock(firstChest, Blocks.CHEST.defaultBlockState(), 3);
        level.setBlock(secondChest, Blocks.CHEST.defaultBlockState(), 3);
        fillFoodChest(level, firstChest, floor, 0);
        fillFoodChest(level, secondChest, floor, 1);
        BlockPos firstPlate = origin.offset(-8, 0, 8);
        BlockPos firstBarrel = origin.offset(-8, 1, 9);
        BlockPos secondPlate = origin.offset(8, 0, -8);
        BlockPos secondBarrel = origin.offset(8, 1, -9);
        level.setBlock(firstPlate, Blocks.STONE_PRESSURE_PLATE.defaultBlockState(), 3);
        level.setBlock(firstBarrel, Blocks.BARREL.defaultBlockState(), 3);
        level.setBlock(secondPlate, Blocks.STONE_PRESSURE_PLATE.defaultBlockState(), 3);
        level.setBlock(secondBarrel, Blocks.BARREL.defaultBlockState(), 3);
        BARREL_TRAPS.put(firstPlate.immutable(), firstBarrel.immutable());
        BARREL_TRAPS.put(secondPlate.immutable(), secondBarrel.immutable());

        BlockPos nextPanel = origin.offset(0, 1, 11);
        level.setBlock(nextPanel, Blocks.STONE_BUTTON.defaultBlockState(), 3);
        PANELS.put(nextPanel.immutable(), floor == 51 ? -1 : floor + 1);
        if (floor == 51) {
            level.setBlock(origin.offset(0, 1, -10), Blocks.OBSIDIAN.defaultBlockState(), 3);
            level.setBlock(origin.offset(0, 2, -10), Blocks.CRYING_OBSIDIAN.defaultBlockState(), 3);
        }
    }

    /**
     * HEAVY food may only occupy the player's main hand or offhand.
     * If both hands are occupied, an item found in the regular inventory is dropped.
     */
    private static void enforceHeavyCarry(net.minecraft.server.MinecraftServer server) {
        var heavyItem = FoodItems.get("burnt_turkey");
        if (heavyItem == null) return;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            var inventory = player.getInventory();
            int selectedSlot = inventory.getSelectedSlot();

            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                if (slot == selectedSlot) continue;
                ItemStack stack = inventory.getItem(slot);
                if (stack.isEmpty() || stack.getItem() != heavyItem) continue;

                ItemStack heavyStack = stack.copy();
                inventory.setItem(slot, ItemStack.EMPTY);

                if (player.getMainHandItem().isEmpty()) {
                    inventory.setItem(selectedSlot, heavyStack);
                } else if (player.getOffhandItem().isEmpty()) {
                    player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, heavyStack);
                } else {
                    player.drop(heavyStack, true);
                }
                inventory.setChanged();
            }
        }
    }

    private static void processBarrelTraps(ServerLevel level) {
        for (var entry : Map.copyOf(BARREL_TRAPS).entrySet()) {
            BlockPos plate = entry.getKey();
            BlockPos barrel = entry.getValue();
            if (!level.hasChunkAt(plate) || !level.hasChunkAt(barrel)) continue;
            var state = level.getBlockState(plate);
            if (!state.hasProperty(PressurePlateBlock.POWERED) || !state.getValue(PressurePlateBlock.POWERED)) continue;
            if (level.getBlockState(barrel).is(Blocks.BARREL)) {
                var food = FoodItems.ITEMS.values().stream().toList();
                if (!food.isEmpty()) {
                    ItemStack reward = new ItemStack(food.get(level.random.nextInt(food.size())));
                    ItemEntity dropped = new ItemEntity(level, barrel.getX() + 0.5, barrel.getY() + 0.8, barrel.getZ() + 0.5, reward);
                    dropped.setDefaultPickUpDelay();
                    level.addFreshEntity(dropped);
                }
                level.setBlock(barrel, Blocks.AIR.defaultBlockState(), 3);
            }
            BARREL_TRAPS.remove(plate);
        }
    }

    private static void fillFoodChest(ServerLevel level, BlockPos pos, int floor, int chestIndex) {
        if (!(level.getBlockEntity(pos) instanceof ChestBlockEntity chest)) return;
        var food = FoodItems.ITEMS.values().stream().toList();
        if (food.isEmpty()) return;
        RandomSource random = RandomSource.create(
            level.getSeed() ^ ((long) floor * 341873128712L) ^ ((long) chestIndex * 132897987541L)
        );
        int slots = 5 + random.nextInt(4);
        for (int i = 0; i < slots; i++) {
            int slot = random.nextInt(chest.getContainerSize());
            var item = food.get(random.nextInt(food.size()));
            int count = 1 + random.nextInt(2);
            chest.setItem(slot, new ItemStack(item, count));
        }
        chest.setChanged();
    }

    private static void clearElevator(ServerLevel level, BlockPos origin) {
        for (int x = -3; x <= 3; x++) for (int y = 0; y <= 4; y++) for (int z = -3; z <= 3; z++) {
            level.setBlock(origin.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
        }
    }

    private static void teleport(ServerPlayer player, ServerLevel level, double x, double y, double z) {
        player.teleportTo(x, y, z);
    }
}
