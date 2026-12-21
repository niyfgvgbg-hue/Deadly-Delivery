package dev.deadlydelivery;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.util.datafix.DataFixTypes;

public final class SharedStorageData extends SavedData {
    public static final int PAGE_SIZE = 54;
    private static final String DATA_NAME = "deadlydelivery_shared_storage";
    private static final Factory<SharedStorageData> FACTORY =
        new Factory<>(SharedStorageData::new, SharedStorageData::load, DataFixTypes.LEVEL);

    private final NonNullList<ItemStack> items = NonNullList.withSize(PAGE_SIZE, ItemStack.EMPTY);

    private SharedStorageData() {}

    public static SharedStorageData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    private static SharedStorageData load(CompoundTag tag, HolderLookup.Provider registries) {
        SharedStorageData data = new SharedStorageData();
        ListTag savedItems = tag.getList("Items", Tag.TAG_COMPOUND);
        for (int i = 0; i < savedItems.size(); i++) {
            CompoundTag stackTag = savedItems.getCompound(i);
            int slot = stackTag.getInt("Slot");
            if (slot >= 0) {
                while (data.items.size() <= slot) data.items.add(ItemStack.EMPTY);
                ItemStack.parse(registries, stackTag).ifPresent(stack -> data.items.set(slot, stack));
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag savedItems = new ListTag();
        for (int slot = 0; slot < items.size(); slot++) {
            ItemStack stack = items.get(slot);
            if (stack.isEmpty()) continue;
            CompoundTag stackTag = stack.save(registries);
            stackTag.putInt("Slot", slot);
            savedItems.add(stackTag);
        }
        tag.put("Items", savedItems);
        return tag;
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
        ItemStack result = ContainerHelper.removeItem(items, slot, amount);
        if (!result.isEmpty()) setDirty();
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
