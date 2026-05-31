package de.elytrarace;

import java.util.HashMap;
import java.util.Map;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

final class SelectorMenuHolder implements InventoryHolder {
    private final Map<Integer, Arena> arenasBySlot = new HashMap<>();

    void arena(int slot, Arena arena) {
        arenasBySlot.put(slot, arena);
    }

    Arena arena(int slot) {
        return arenasBySlot.get(slot);
    }

    @Override
    public Inventory getInventory() {
        return null;
    }
}
