package de.elytrarace;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

final class GeneratedCourseRegistry {
    private final JavaPlugin plugin;
    private final File file;
    private FileConfiguration config;

    GeneratedCourseRegistry(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "generated.yml");
    }

    void load() {
        config = YamlConfiguration.loadConfiguration(file);
    }

    void save() {
        try {
            config.save(file);
        } catch (IOException exception) {
            plugin.getLogger().warning("Could not save generated.yml: " + exception.getMessage());
        }
    }

    void store(String arenaName, List<Location> blocks) {
        List<String> serialized = new ArrayList<>();
        for (Location location : blocks) {
            serialized.add(location.getWorld().getName() + "," + location.getBlockX() + "," + location.getBlockY() + "," + location.getBlockZ());
        }
        config.set("arenas." + key(arenaName) + ".blocks", serialized);
        save();
    }

    int clear(String arenaName) {
        List<String> serialized = config.getStringList("arenas." + key(arenaName) + ".blocks");
        int removed = 0;
        for (String value : serialized) {
            String[] parts = value.split(",");
            if (parts.length != 4) {
                continue;
            }
            World world = Bukkit.getWorld(parts[0]);
            if (world == null) {
                continue;
            }

            try {
                int x = Integer.parseInt(parts[1]);
                int y = Integer.parseInt(parts[2]);
                int z = Integer.parseInt(parts[3]);
                Block block = world.getBlockAt(x, y, z);
                if (block.getType() != Material.AIR) {
                    block.setType(Material.AIR, false);
                    removed++;
                }
            } catch (NumberFormatException ignored) {
            }
        }

        config.set("arenas." + key(arenaName), null);
        save();
        return removed;
    }

    private static String key(String arenaName) {
        return arenaName.toLowerCase();
    }
}
