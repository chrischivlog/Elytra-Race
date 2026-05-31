package de.elytrarace;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

final class ArenaManager {
    private final JavaPlugin plugin;
    private final File file;
    private final Map<String, Arena> arenas = new HashMap<>();
    private FileConfiguration config;

    ArenaManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "arenas.yml");
    }

    void load() {
        if (!file.exists()) {
            plugin.saveResource("arenas.yml", false);
        }

        config = YamlConfiguration.loadConfiguration(file);
        arenas.clear();

        ConfigurationSection root = config.getConfigurationSection("arenas");
        if (root == null) {
            return;
        }

        for (String name : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(name);
            if (section == null) {
                continue;
            }

            Location lobby = LocationCodec.read(section.getConfigurationSection("lobby"));
            Location start = LocationCodec.read(section.getConfigurationSection("start"));
            List<RaceRing> rings = new ArrayList<>();

            ConfigurationSection ringsSection = section.getConfigurationSection("rings");
            if (ringsSection != null) {
                ringsSection.getKeys(false).stream()
                        .sorted(Comparator.comparingInt(Integer::parseInt))
                        .forEach(key -> {
                            ConfigurationSection ringSection = ringsSection.getConfigurationSection(key);
                            if (ringSection == null) {
                                return;
                            }

                            Location location = LocationCodec.read(ringSection.getConfigurationSection("location"));
                            if (location == null) {
                                return;
                            }

                            RingType type = RingType.fromInput(ringSection.getString("type", "checkpoint"));
                            double radius = ringSection.getDouble("radius", plugin.getConfig().getDouble("default-ring-radius", 3.0));
                            rings.add(new RaceRing(type, location, radius));
                        });
            }

            arenas.put(normalize(name), new Arena(name, lobby, start, rings));
        }
    }

    void save() throws IOException {
        config.set("arenas", null);
        ConfigurationSection root = config.createSection("arenas");

        for (Arena arena : arenas.values()) {
            ConfigurationSection section = root.createSection(arena.name());
            if (arena.lobby() != null) {
                LocationCodec.write(section.createSection("lobby"), arena.lobby());
            }
            if (arena.start() != null) {
                LocationCodec.write(section.createSection("start"), arena.start());
            }

            ConfigurationSection ringsSection = section.createSection("rings");
            for (int index = 0; index < arena.rings().size(); index++) {
                RaceRing ring = arena.rings().get(index);
                ConfigurationSection ringSection = ringsSection.createSection(String.valueOf(index));
                ringSection.set("type", ring.type().name().toLowerCase(Locale.ROOT));
                ringSection.set("radius", ring.radius());
                LocationCodec.write(ringSection.createSection("location"), ring.location());
            }
        }

        config.save(file);
    }

    Arena create(String name) {
        Arena arena = new Arena(name, null, null, List.of());
        arenas.put(normalize(name), arena);
        return arena;
    }

    Arena get(String name) {
        return arenas.get(normalize(name));
    }

    Collection<Arena> arenas() {
        return arenas.values();
    }

    private static String normalize(String input) {
        return input.toLowerCase(Locale.ROOT);
    }
}
