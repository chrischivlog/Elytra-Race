package de.elytrarace;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

final class PlayerSnapshot {
    private final Location location;
    private final ItemStack[] contents;
    private final ItemStack[] armor;
    private final GameMode gameMode;
    private final boolean allowFlight;
    private final boolean flying;
    private final int foodLevel;
    private final float saturation;
    private final double health;
    private final int fireTicks;

    private PlayerSnapshot(Player player) {
        this.location = player.getLocation().clone();
        this.contents = cloneItems(player.getInventory().getContents());
        this.armor = cloneItems(player.getInventory().getArmorContents());
        this.gameMode = player.getGameMode();
        this.allowFlight = player.getAllowFlight();
        this.flying = player.isFlying();
        this.foodLevel = player.getFoodLevel();
        this.saturation = player.getSaturation();
        this.health = player.getHealth();
        this.fireTicks = player.getFireTicks();
    }

    static PlayerSnapshot capture(Player player) {
        return new PlayerSnapshot(player);
    }

    void restore(Player player) {
        player.getInventory().setContents(cloneItems(contents));
        player.getInventory().setArmorContents(cloneItems(armor));
        player.setGameMode(gameMode);
        player.setAllowFlight(allowFlight);
        player.setFlying(flying);
        player.setFoodLevel(foodLevel);
        player.setSaturation(saturation);
        player.setFireTicks(fireTicks);

        double maxHealth = player.getAttribute(Attribute.MAX_HEALTH) == null
                ? 20.0
                : player.getAttribute(Attribute.MAX_HEALTH).getValue();
        player.setHealth(Math.min(health, maxHealth));
        player.teleport(location);
    }

    private static ItemStack[] cloneItems(ItemStack[] items) {
        ItemStack[] clone = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            clone[i] = items[i] == null ? null : items[i].clone();
        }
        return clone;
    }
}
