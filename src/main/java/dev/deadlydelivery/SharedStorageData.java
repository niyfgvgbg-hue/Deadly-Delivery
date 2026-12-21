package dev.deadlydelivery;

import com.mojang.serialization.Codec;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.List;

public final class SharedStorageData extends SavedData {
    public static final int PAGE_SIZE = 54;
    private static final String DATA_NAME = "deadlydelivery_shared_storage";
    private static final Codec<SharedStorageData> CODEC = ItemStack.CODEC.listOf().xmap(
        SharedStorageData::new,
        data -> List.copyOf(data.items)
    );
    private static final SavedDataType<SharedStorageData> TYPE =
        new SavedDataType<>(DATA_NAME, SharedStorageData::new, CODEC, null);

    private final NonNullList<ItemStack> items;

    private SharedStorageData() {
        this(List.of());
    }

    private SharedStorageData(List<ItemStack> savedItems) {
        this.items = NonNullList.withSize(Math.max(PAGE_SIZE, savedItems.size()), ItemStack.EMPTY);
        for (int slot = 0; slot < savedItems.size(); slot++) {
            this.items.set(slot, savedItems.get(slot));
        }
    }

    public static SharedStorageData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public int getStoredSlotCount() {
        return items.size();
    }

    public int getPageCount() {
        return Math.max(1, (items.size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    public ItemStack getItem(int slot) {
        if (slot < 0 || slot >= items.size()) return ItemStack.EMPTY;
        return items.get(slot);
    }

    public ItemStack removeItem(int slot, int amount) {
        if (slot < 0 || slot >= items.size()) return ItemStack.EMPTY;
        ItemStack stack = items.get(slot);
        if (stack.isEmpty() || amount <= 0) return ItemStack.EMPTY;
        ItemStack result;
        if (stack.getCount() <= amount) {
            result = stack;
            items.set(slot, ItemStack.EMPTY);
        } else {
            result = stack.split(amount);
        }
        setDirty();
        return result;
    }

    public ItemStack removeItemNoUpdate(int slot) {
        if (slot < 0 || slot >= items.size()) return ItemStack.EMPTY;
        ItemStack result = items.set(slot, ItemStack.EMPTY);
        if (!result.isEmpty()) setDirty();
        return result;
    }

    public void setItem(int slot, ItemStack stack) {
        if (slot < 0) return;
        while (items.size() <= slot) items.add(ItemStack.EMPTY);
        items.set(slot, stack);
        setDirty();
    }

    public Container createPage(int page) {
        int safePage = Math.max(0, page);
        return new SimpleContainer(PAGE_SIZE) {
            private int globalSlot(int localSlot) {
                return safePage * PAGE_SIZE + localSlot;
            }

            @Override
            public boolean isEmpty() {
                for (int slot = 0; slot < PAGE_SIZE; slot++) {
                    if (!getItem(slot).isEmpty()) return false;
                }
                return true;
            }

            @Override
            public ItemStack getItem(int slot) {
                return slot < 0 || slot >= PAGE_SIZE ? ItemStack.EMPTY : SharedStorageData.this.getItem(globalSlot(slot));
            }

            @Override
            public ItemStack removeItem(int slot, int amount) {
                return slot < 0 || slot >= PAGE_SIZE ? ItemStack.EMPTY : SharedStorageData.this.removeItem(globalSlot(slot), amount);
            }

            @Override
            public ItemStack removeItemNoUpdate(int slot) {
                return slot < 0 || slot >= PAGE_SIZE ? ItemStack.EMPTY : SharedStorageData.this.removeItemNoUpdate(globalSlot(slot));
            }

            @Override
            public boolean canPlaceItem(int slot, ItemStack stack) {
                return stack.isEmpty() || FoodItems.ITEMS.containsValue(stack.getItem());
            }

            @Override
            public void setItem(int slot, ItemStack stack) {
                if (slot >= 0 && slot < PAGE_SIZE) SharedStorageData.this.setItem(globalSlot(slot), stack);
            }

            @Override
            public void setChanged() {
                SharedStorageData.this.setDirty();
            }

            @Override
            public void clearContent() {
                for (int slot = 0; slot < PAGE_SIZE; slot++) {
                    SharedStorageData.this.setItem(globalSlot(slot), ItemStack.EMPTY);
                }
            }

            @Override
            public boolean stillValid(net.minecraft.world.entity.player.Player player) {
                return true;
            }
        };
    }
}
