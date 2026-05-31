package de.elytrarace;

import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

final class SelectorManager {
    private static final String CONFIG_PATH = "selector-villager.location";

    private final JavaPlugin plugin;
    private final ArenaManager arenas;
    private final RaceService races;
    private final NamespacedKey selectorKey;
    private BukkitTask maintenanceTask;

    SelectorManager(JavaPlugin plugin, ArenaManager arenas, RaceService races) {
        this.plugin = plugin;
        this.arenas = arenas;
        this.races = races;
        this.selectorKey = new NamespacedKey(plugin, "selector_villager");
    }

    void startMaintenance() {
        stopMaintenance();
        ensureSelectorPresent();
        maintenanceTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::ensureSelectorPresent, 40L, 200L);
    }

    void stopMaintenance() {
        if (maintenanceTask != null) {
            maintenanceTask.cancel();
            maintenanceTask = null;
        }
    }

    void setSelector(Player player) throws IOException {
        removeExistingSelectors();
        Location location = player.getLocation();
        plugin.getConfig().set(CONFIG_PATH, null);
        ConfigurationSection section = plugin.getConfig().createSection(CONFIG_PATH);
        LocationCodec.write(section, location);
        plugin.saveConfig();
        spawnSelector(location);
    }

    void ensureSelectorPresent() {
        Location location = LocationCodec.read(plugin.getConfig().getConfigurationSection(CONFIG_PATH));
        if (location == null) {
            removeExistingSelectors();
            return;
        }

        location.getChunk().load();
        boolean selectorAtLocation = false;
        for (Villager villager : location.getWorld().getEntitiesByClass(Villager.class)) {
            if (!isSelector(villager)) {
                continue;
            }
            if (villager.getLocation().distanceSquared(location) <= 4.0) {
                selectorAtLocation = true;
                normalizeSelector(villager);
            } else {
                villager.remove();
            }
        }

        if (!selectorAtLocation) {
            spawnSelector(location);
        }
    }

    void handleInteract(PlayerInteractEntityEvent event) {
        Entity entity = event.getRightClicked();
        if (!(entity instanceof Villager villager) || !isSelector(villager)) {
            return;
        }

        event.setCancelled(true);
        openMenu(event.getPlayer());
    }

    boolean handleInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof SelectorMenuHolder holder)) {
            return false;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return true;
        }

        Arena arena = holder.arena(event.getRawSlot());
        if (arena == null) {
            return true;
        }

        if (!arena.isPlayable()) {
            player.sendMessage(MetumStyle.error(MetumStyle.text("Diese Arena ist noch nicht spielbereit.")));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 1.0f);
            return true;
        }
        if (races.isStarted(arena)) {
            player.sendMessage(MetumStyle.error(MetumStyle.text("Diese Arena laeuft bereits.")));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 1.0f);
            return true;
        }
        if (!races.join(player, arena)) {
            player.sendMessage(MetumStyle.error(MetumStyle.text("Du bist bereits in einer Runde.")));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 1.0f);
            return true;
        }

        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
        player.closeInventory();
        return true;
    }

    private void openMenu(Player player) {
        List<Arena> arenaList = arenas.arenas().stream()
                .sorted(Comparator.comparing(arena -> arena.name().toLowerCase(Locale.ROOT)))
                .toList();
        int size = Math.max(9, Math.min(54, ((arenaList.size() + 8) / 9) * 9));
        SelectorMenuHolder holder = new SelectorMenuHolder();
        Inventory inventory = Bukkit.createInventory(holder, size, MetumStyle.game("Elytra Race"));

        for (int i = 0; i < Math.min(arenaList.size(), size); i++) {
            Arena arena = arenaList.get(i);
            holder.arena(i, arena);
            inventory.setItem(i, arenaItem(arena));
        }

        player.openInventory(inventory);
    }

    private ItemStack arenaItem(Arena arena) {
        ItemStack item = new ItemStack(Material.ELYTRA);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(MetumStyle.game(arena.name()));
        meta.lore(List.of(
                Component.text("Status: ", NamedTextColor.GRAY).append(Component.text(status(arena), statusColor(arena))),
                Component.text("Spieler: " + races.playerCount(arena), NamedTextColor.GRAY),
                Component.empty(),
                Component.text(arena.isPlayable() && !races.isStarted(arena) ? "▶ Beitreten" : "Nicht beitretbar", NamedTextColor.YELLOW)
        ));
        item.setItemMeta(meta);
        return item;
    }

    private String status(Arena arena) {
        if (!arena.isPlayable()) {
            return "Nicht spielbereit";
        }
        if (races.isStarted(arena)) {
            return "Laeuft";
        }
        if (races.playerCount(arena) > 0) {
            return "Wartet";
        }
        return "Bereit";
    }

    private NamedTextColor statusColor(Arena arena) {
        if (!arena.isPlayable() || races.isStarted(arena)) {
            return NamedTextColor.RED;
        }
        if (races.playerCount(arena) > 0) {
            return NamedTextColor.YELLOW;
        }
        return NamedTextColor.GREEN;
    }

    private void spawnSelector(Location location) {
        Villager villager = location.getWorld().spawn(location, Villager.class);
        normalizeSelector(villager);
        villager.getPersistentDataContainer().set(selectorKey, PersistentDataType.BYTE, (byte) 1);
    }

    private void normalizeSelector(Villager villager) {
        villager.customName(MetumStyle.gameTitle("Elytra Race"));
        villager.setCustomNameVisible(true);
        villager.setAI(false);
        villager.setInvulnerable(true);
        villager.setSilent(true);
        villager.setCollidable(false);
        villager.setPersistent(true);
        villager.setRemoveWhenFarAway(false);
        villager.setProfession(Villager.Profession.CARTOGRAPHER);
    }

    private boolean isSelector(Villager villager) {
        return villager.getPersistentDataContainer().has(selectorKey, PersistentDataType.BYTE);
    }

    private void removeExistingSelectors() {
        for (World world : plugin.getServer().getWorlds()) {
            for (Villager villager : world.getEntitiesByClass(Villager.class)) {
                if (isSelector(villager)) {
                    villager.remove();
                }
            }
        }
    }
}
