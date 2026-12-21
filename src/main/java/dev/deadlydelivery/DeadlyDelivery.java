package dev.deadlydelivery;

import com.mojang.logging.LogUtils;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.InteractionResult;
import net.minecraft.util.RandomSource;
import org.slf4j.Logger;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class DeadlyDelivery implements ModInitializer {
    public static final String MOD_ID = "deadlydelivery";
    public static final Logger LOGGER = LogUtils.getLogger();

    private enum PanelAction { SURFACE_TO_HUB, HUB_TO_SURFACE, HUB_DESCEND, FLOOR_TO_HUB }
    private static final Map<BlockPos, PanelAction> PANELS = new ConcurrentHashMap<>();
    private static final Set<BlockPos> TRACKED_ORIGINS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, BlockPos> PLAYER_ORIGINS = new ConcurrentHashMap<>();
    private static BlockPos mainOrigin;
    private static String mainDimension;
    private static String elevatorRarity = "Common";
    private static int currentFloor = 0;
    private static BlockPos activeFloorOrigin;

    public static final Item COURIER_TERMINAL = registerCourierTerminal();

    private static Item registerCourierTerminal() {
        Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, "courier_terminal");
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, id,
            new CourierTerminalItem(new Item.Properties().setId(key).stacksTo(1)));
    }

    private static final int FLOOR_RADIUS = 17;
    private static final int FLOOR_HEIGHT = 7;

    @Override
    public void onInitialize() {
        FoodItems.register();
        registerCommands();
        UseBlockCallback.EVENT.register(this::onUseBlock);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ensureCourierTerminal(handler.player));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> ensureCourierTerminal(newPlayer));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) trackFoodInInventory(player);
        });
        LOGGER.info("Deadly Delivery initialized: instant zone transitions, reusable floor sector, no traps.");
    }

    private static void ensureCourierTerminal(ServerPlayer player) {
        for (ItemStack stack : player.getInventory().items) if (stack.is(COURIER_TERMINAL)) return;
        for (ItemStack stack : player.getInventory().offhand) if (stack.is(COURIER_TERMINAL)) return;
        ItemStack terminal = new ItemStack(COURIER_TERMINAL);
        if (!player.getInventory().add(terminal)) player.drop(terminal, false);
    }

    private static void trackFoodInInventory(ServerPlayer player) {
        CourierPlayerData data = CourierPlayerData.get((ServerLevel) player.level());
        for (ItemStack stack : player.getInventory().items) {
            if (stack.isEmpty()) continue;
            for (Map.Entry<String, Item> food : FoodItems.ITEMS.entrySet()) {
                if (stack.is(food.getValue())) { data.markFoodFound(player.getUUID(), food.getKey()); break; }
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.isEmpty()) continue;
            for (Map.Entry<String, Item> food : FoodItems.ITEMS.entrySet()) {
                if (stack.is(food.getValue())) { data.markFoodFound(player.getUUID(), food.getKey()); break; }
            }
        }
    }
    private void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(Commands.literal("dd")
                .requires(source -> source.getEntity() instanceof ServerPlayer player && source.getServer().getPlayerList().isOp(player.nameAndId()))
                .then(Commands.literal("spawn_elevator")
                    .then(Commands.argument("rarity", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            for (String rarity : new String[]{"Common","Uncommon","Rare","VeryRare","Epic","Legendary","Mythic","Ancient","Divine","Unique"}) builder.suggest(rarity);
                            return builder.buildFuture();
                        })
                        .executes(context -> {
                            String rarity = StringArgumentType.getString(context, "rarity");
                            if (!isRarity(rarity)) {
                                context.getSource().sendFailure(Component.literal("Unknown rarity."));
                                return 0;
                            }
                            ServerLevel level = context.getSource().getLevel();
                            BlockPos origin = BlockPos.containing(context.getSource().getPosition());
                            buildEntryAndHub(level, origin, rarity);
                            context.getSource().sendSuccess(() -> Component.literal("Deadly Delivery entrance and underground lift hub created."), true);
                            return 1;
                        })))
                .then(Commands.literal("remove_elevators").executes(context -> {
                    ServerLevel level = context.getSource().getLevel();
                    if (mainOrigin != null && level.dimension().identifier().toString().equals(mainDimension)) {
                        clearGeneratedZones(level, mainOrigin);
                    }
                    PANELS.clear();
                    TRACKED_ORIGINS.clear();
                    PLAYER_ORIGINS.clear();
                    mainOrigin = null;
                    mainDimension = null;
                    activeFloorOrigin = null;
                    currentFloor = 0;
                    context.getSource().sendSuccess(() -> Component.literal("Deadly Delivery generated zones removed."), true);
                    return 1;
                }))
                .then(Commands.literal("info").executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(
                        "Deadly Delivery | " + (mainOrigin == null ? "not generated" : "Floor " + currentFloor + " | " + elevatorRarity)), false);
                    return 1;
                }))
            )
        );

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
        SharedStorageData storage = SharedStorageData.get((ServerLevel) player.level());
        player.openMenu(new SimpleMenuProvider(
            (syncId, inventory, viewer) -> ChestMenu.sixRows(syncId, inventory, storage.createPage(page - 1)),
            Component.literal("Shared Food Storage - Page " + page)
        ));
    }

    private InteractionResult onUseBlock(Player player, Level world, InteractionHand hand, BlockHitResult hit) {
        if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !(world instanceof ServerLevel level)) {
            return InteractionResult.PASS;
        }

        PanelAction action = PANELS.get(hit.getBlockPos());
        if (action == null) return InteractionResult.PASS;
        if (mainOrigin == null || !level.dimension().identifier().toString().equals(mainDimension)) return InteractionResult.PASS;

        PLAYER_ORIGINS.put(serverPlayer.getUUID(), mainOrigin);
        switch (action) {
            case SURFACE_TO_HUB -> {
                teleportToHub(serverPlayer, level);
                serverPlayer.sendSystemMessage(Component.literal("Descending to the underground lift..."));
            }
            case HUB_TO_SURFACE -> {
                teleport(serverPlayer, level, mainOrigin.getX() + 0.5, mainOrigin.getY() + 1, mainOrigin.getZ() + 0.5);
                serverPlayer.sendSystemMessage(Component.literal("Returned to the surface."));
            }
            case HUB_DESCEND -> {
                if (currentFloor == 0) currentFloor = 1;
                else currentFloor++;
                currentFloor = Math.min(currentFloor, 51);
                CourierPlayerData.get(level).recordFloor(serverPlayer.getUUID(), currentFloor);
                generateOrReplaceFloor(level, currentFloor);
                teleportToFloor(serverPlayer, level);
                serverPlayer.sendSystemMessage(Component.literal("Descending... Floor " + currentFloor + " / 51"));
            }
            case FLOOR_TO_HUB -> {
                teleportToHub(serverPlayer, level);
                serverPlayer.sendSystemMessage(Component.literal("Returned to the lift. Floor " + currentFloor + " cleared."));
            }
        }
        return InteractionResult.SUCCESS;
    }

    private static boolean isRarity(String value) {
        return Set.of("Common","Uncommon","Rare","VeryRare","Epic","Legendary","Mythic","Ancient","Divine","Unique")
            .stream().anyMatch(value::equalsIgnoreCase);
    }

    private static void buildEntryAndHub(ServerLevel level, BlockPos origin, String rarity) {
        if (mainOrigin != null && mainDimension != null && mainDimension.equals(level.dimension().identifier().toString())) {
            clearGeneratedZones(level, mainOrigin);
        }
        PANELS.clear();
        PLAYER_ORIGINS.clear();
        mainOrigin = origin.immutable();
        mainDimension = level.dimension().identifier().toString();
        elevatorRarity = rarity;
        currentFloor = 0;
        activeFloorOrigin = floorAnchor(origin);

        // Separate surface entrance/descent room.
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            boolean edge = Math.abs(x) == 6 || Math.abs(z) == 6;
            level.setBlock(origin.offset(x, 0, z), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 3);
            for (int y = 1; y <= 5; y++) {
                level.setBlock(origin.offset(x, y, z), edge ? Blocks.DEEPSLATE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
            }
        }
        level.setBlock(origin.offset(0, 1, 0), Blocks.LODESTONE.defaultBlockState(), 3);
        level.setBlock(origin.offset(0, 2, 0), Blocks.SEA_LANTERN.defaultBlockState(), 3);
        level.setBlock(origin.offset(0, 1, 4), Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState(), 3);
        PANELS.put(origin.offset(0, 1, 4).immutable(), PanelAction.SURFACE_TO_HUB);

        // The shaft is scenery only: touching its control teleports instantly to the separate hub.
        for (int y = -1; y >= -9; y--) {
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                boolean edge = Math.abs(x) == 2 || Math.abs(z) == 2;
                level.setBlock(origin.offset(x, y, z), edge ? Blocks.DEEPSLATE_TILES.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
            }
            level.setBlock(origin.offset(0, y, 0), Blocks.COBBLED_DEEPSLATE_STAIRS.defaultBlockState(), 3);
        }

        buildHub(level, hubAnchor(origin));
        TRACKED_ORIGINS.add(origin.immutable());
    }

    private static BlockPos hubAnchor(BlockPos origin) {
        return origin.offset(0, -22, 0);
    }

    private static BlockPos floorAnchor(BlockPos origin) {
        return origin.offset(48, -22, 0);
    }

    private static void buildHub(ServerLevel level, BlockPos hub) {
        clearBox(level, hub.offset(-10, -2, -10), hub.offset(10, 6, 10));
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) {
            boolean edge = Math.abs(x) == 9 || Math.abs(z) == 9;
            level.setBlock(hub.offset(x, 0, z), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 3);
            for (int y = 1; y <= 5; y++) {
                level.setBlock(hub.offset(x, y, z), edge ? Blocks.DEEPSLATE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
            }
        }
        // Large central lift silhouette; no openable doors or GUI panels.
        for (int y = 1; y <= 4; y++) {
            for (int x = -3; x <= 3; x++) {
                level.setBlock(hub.offset(x, y, -6), Blocks.IRON_BLOCK.defaultBlockState(), 3);
                level.setBlock(hub.offset(x, y, 6), Blocks.IRON_BLOCK.defaultBlockState(), 3);
            }
            for (int z = -6; z <= 6; z++) {
                level.setBlock(hub.offset(-3, y, z), Blocks.IRON_BLOCK.defaultBlockState(), 3);
                level.setBlock(hub.offset(3, y, z), Blocks.IRON_BLOCK.defaultBlockState(), 3);
            }
        }
        level.setBlock(hub.offset(0, 1, 0), Blocks.LODESTONE.defaultBlockState(), 3);
        level.setBlock(hub.offset(0, 2, 0), Blocks.SEA_LANTERN.defaultBlockState(), 3);
        level.setBlock(hub.offset(-5, 1, 0), Blocks.BARREL.defaultBlockState(), 3);
        level.setBlock(hub.offset(5, 1, 0), Blocks.CHEST.defaultBlockState(), 3);
        level.setBlock(hub.offset(0, 1, 8), Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState(), 3);
        level.setBlock(hub.offset(0, 1, -8), Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState(), 3);
        PANELS.put(hub.offset(0, 1, 8).immutable(), PanelAction.HUB_DESCEND);
        PANELS.put(hub.offset(0, 1, -8).immutable(), PanelAction.HUB_TO_SURFACE);
    }

    private static void generateOrReplaceFloor(ServerLevel level, int floor) {
        BlockPos room = activeFloorOrigin;
        clearBox(level, room.offset(-FLOOR_RADIUS, -1, -FLOOR_RADIUS), room.offset(FLOOR_RADIUS, FLOOR_HEIGHT, FLOOR_RADIUS));
        PANELS.entrySet().removeIf(entry -> entry.getValue() == PanelAction.FLOOR_TO_HUB);

        RandomSource random = RandomSource.create(level.getSeed() ^ (floor * 0x9E3779B97F4A7C15L));
        for (int x = -FLOOR_RADIUS; x <= FLOOR_RADIUS; x++) for (int z = -FLOOR_RADIUS; z <= FLOOR_RADIUS; z++) {
            boolean edge = Math.abs(x) == FLOOR_RADIUS || Math.abs(z) == FLOOR_RADIUS;
            level.setBlock(room.offset(x, 0, z), floor % 3 == 0 ? Blocks.DEEPSLATE_TILES.defaultBlockState() : Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 3);
            for (int y = 1; y <= 4; y++) {
                level.setBlock(room.offset(x, y, z), edge ? Blocks.DEEPSLATE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
            }
        }

        // Reproducible but floor-specific room/corridor arrangement; no doors or traps.
        int partitions = 5 + random.nextInt(5);
        for (int i = 0; i < partitions; i++) {
            boolean alongX = random.nextBoolean();
            int line = random.nextInt(21) - 10;
            int start = random.nextInt(9) - 13;
            int end = random.nextInt(9) + 5;
            for (int p = start; p <= end; p++) {
                if (random.nextInt(100) < 18) continue;
                int x = alongX ? p : line;
                int z = alongX ? line : p;
                if (Math.abs(x) >= FLOOR_RADIUS - 1 || Math.abs(z) >= FLOOR_RADIUS - 1) continue;
                level.setBlock(room.offset(x, 1, z), Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState(), 3);
                level.setBlock(room.offset(x, 2, z), Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState(), 3);
                level.setBlock(room.offset(x, 3, z), Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState(), 3);
            }
        }

        for (int i = 0; i < 6; i++) {
            int x = random.nextInt(23) - 11;
            int z = random.nextInt(23) - 11;
            BlockPos container = room.offset(x, 1, z);
            if (i % 2 == 0) {
                level.setBlock(container, Blocks.CHEST.defaultBlockState(), 3);
                fillFoodContainer(level.getBlockEntity(container), random, 5 + random.nextInt(5));
            } else {
                level.setBlock(container, Blocks.BARREL.defaultBlockState(), 3);
                fillFoodContainer(level.getBlockEntity(container), random, 3 + random.nextInt(4));
            }
        }
        for (BlockPos lamp : new BlockPos[]{room.offset(-14, 4, -14), room.offset(14, 4, -14), room.offset(-14, 4, 14), room.offset(14, 4, 14)}) {
            level.setBlock(lamp, Blocks.SOUL_LANTERN.defaultBlockState(), 3);
        }
        BlockPos returnPanel = room.offset(0, 1, 15);
        level.setBlock(returnPanel, Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState(), 3);
        PANELS.put(returnPanel.immutable(), PanelAction.FLOOR_TO_HUB);
    }

    private static void fillFoodContainer(Object blockEntity, RandomSource random, int slots) {
        if (!(blockEntity instanceof net.minecraft.world.Container container)) return;
        var food = FoodItems.ITEMS.values().stream().toList();
        if (food.isEmpty()) return;
        for (int i = 0; i < slots; i++) {
            int slot = random.nextInt(container.getContainerSize());
            container.setItem(slot, new ItemStack(food.get(random.nextInt(food.size())), 1 + random.nextInt(2)));
        }
        container.setChanged();
    }

    private static void teleportToHub(ServerPlayer player, ServerLevel level) {
        BlockPos hub = hubAnchor(mainOrigin);
        teleport(player, level, hub.getX() + 0.5, hub.getY() + 1, hub.getZ() + 0.5);
    }

    private static void teleportToFloor(ServerPlayer player, ServerLevel level) {
        teleport(player, level, activeFloorOrigin.getX() + 0.5, activeFloorOrigin.getY() + 1, activeFloorOrigin.getZ() + 0.5);
    }

    private static void teleport(ServerPlayer player, ServerLevel level, double x, double y, double z) {
        player.teleportTo(x, y, z);
    }

    private static void clearGeneratedZones(ServerLevel level, BlockPos origin) {
        clearBox(level, origin.offset(-10, -10, -10), origin.offset(10, 5, 10));
        BlockPos hub = hubAnchor(origin);
        clearBox(level, hub.offset(-10, -2, -10), hub.offset(10, 6, 10));
        BlockPos floor = floorAnchor(origin);
        clearBox(level, floor.offset(-FLOOR_RADIUS, -1, -FLOOR_RADIUS), floor.offset(FLOOR_RADIUS, FLOOR_HEIGHT, FLOOR_RADIUS));
    }

    private static void clearBox(ServerLevel level, BlockPos min, BlockPos max) {
        for (int x = min.getX(); x <= max.getX(); x++) {
            for (int y = min.getY(); y <= max.getY(); y++) {
                for (int z = min.getZ(); z <= max.getZ(); z++) {
                    level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
    }
}
