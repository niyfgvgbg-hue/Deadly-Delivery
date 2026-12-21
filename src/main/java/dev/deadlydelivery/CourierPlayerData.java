package dev.deadlydelivery;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Persistent personal courier statistics. The data is stored per UUID in the
 * overworld SavedData, so it survives death, relogging and dimension changes.
 */
public final class CourierPlayerData extends SavedData {
    private static final String DATA_NAME = "deadlydelivery_courier_players";
    private static final Codec<Set<String>> STRING_SET_CODEC =
        Codec.STRING.listOf().xmap(LinkedHashSet::new, values -> values.stream().toList());

    public record PlayerStats(int maxFloor, int money, Set<String> discoveredFood) {
        public static final Codec<PlayerStats> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("max_floor", 0).forGetter(PlayerStats::maxFloor),
            Codec.INT.optionalFieldOf("money", 0).forGetter(PlayerStats::money),
            STRING_SET_CODEC.optionalFieldOf("discovered_food", Set.of()).forGetter(PlayerStats::discoveredFood)
        ).apply(instance, PlayerStats::new));

        public PlayerStats {
            maxFloor = Math.max(0, Math.min(51, maxFloor));
            money = Math.max(0, money);
            discoveredFood = Set.copyOf(discoveredFood);
        }
    }

    private static final Codec<CourierPlayerData> CODEC =
        Codec.unboundedMap(Codec.STRING, PlayerStats.CODEC).xmap(CourierPlayerData::new, data -> data.players);

    private static final SavedDataType<CourierPlayerData> TYPE =
        new SavedDataType<>(DATA_NAME, CourierPlayerData::new, CODEC, null);

    private final Map<String, PlayerStats> players;

    private CourierPlayerData() {
        this(Map.of());
    }

    private CourierPlayerData(Map<String, PlayerStats> savedPlayers) {
        this.players = new LinkedHashMap<>(savedPlayers);
    }

    public static CourierPlayerData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public PlayerStats getStats(UUID playerId) {
        return players.getOrDefault(playerId.toString(), new PlayerStats(0, 0, Set.of()));
    }

    public void markFoodFound(UUID playerId, String foodId) {
        if (!FoodItems.CATALOGUE.containsKey(foodId)) return;
        PlayerStats old = getStats(playerId);
        if (old.discoveredFood().contains(foodId)) return;
        Set<String> found = new LinkedHashSet<>(old.discoveredFood());
        found.add(foodId);
        players.put(playerId.toString(), new PlayerStats(old.maxFloor(), old.money(), found));
        setDirty();
    }

    public void recordFloor(UUID playerId, int floor) {
        PlayerStats old = getStats(playerId);
        int safeFloor = Math.max(0, Math.min(51, floor));
        if (safeFloor <= old.maxFloor()) return;
        players.put(playerId.toString(), new PlayerStats(safeFloor, old.money(), old.discoveredFood()));
        setDirty();
    }

    /** Reserved for the future economy/shop implementation. */
    public void setMoney(UUID playerId, int amount) {
        PlayerStats old = getStats(playerId);
        int safeAmount = Math.max(0, amount);
        if (safeAmount == old.money()) return;
        players.put(playerId.toString(), new PlayerStats(old.maxFloor(), safeAmount, old.discoveredFood()));
        setDirty();
    }
}
