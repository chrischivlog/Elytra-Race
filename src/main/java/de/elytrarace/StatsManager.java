package de.elytrarace;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

final class StatsManager {
    record ArenaTime(UUID uuid, String name, long millis) {
    }

    private final JavaPlugin plugin;
    private final File file;
    private FileConfiguration config;

    StatsManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "stats.yml");
    }

    void load() {
        config = YamlConfiguration.loadConfiguration(file);
    }

    void save() {
        try {
            config.save(file);
        } catch (IOException exception) {
            plugin.getLogger().warning("Could not save stats.yml: " + exception.getMessage());
        }
    }

    void recordFinish(Player player, Arena arena, long millis, int place) {
        String uuid = player.getUniqueId().toString();
        String arenaKey = normalize(arena.name());
        String playerPath = "players." + uuid;
        String arenaPath = playerPath + ".arenas." + arenaKey;
        String leaderboardPath = "arenas." + arenaKey + ".times." + uuid;

        config.set(playerPath + ".name", player.getName());
        increment(playerPath + ".finishes");
        if (place == 1) {
            increment(playerPath + ".wins");
        }
        if (place <= 3) {
            increment(playerPath + ".podiums");
        }

        config.set(arenaPath + ".name", arena.name());
        increment(arenaPath + ".finishes");
        if (place == 1) {
            increment(arenaPath + ".wins");
        }
        if (place <= 3) {
            increment(arenaPath + ".podiums");
        }

        long oldBest = config.getLong(arenaPath + ".best-ms", Long.MAX_VALUE);
        if (millis < oldBest) {
            config.set(arenaPath + ".best-ms", millis);
            config.set(arenaPath + ".best-at", Instant.now().toString());
            config.set(leaderboardPath + ".best-ms", millis);
            config.set(leaderboardPath + ".name", player.getName());
        } else if (!config.contains(leaderboardPath + ".best-ms")) {
            config.set(leaderboardPath + ".best-ms", oldBest);
            config.set(leaderboardPath + ".name", player.getName());
        }

        save();
    }

    boolean hasPlayer(String query) {
        return playerUuid(query) != null;
    }

    String playerName(String query) {
        String uuid = playerUuid(query);
        return uuid == null ? query : config.getString("players." + uuid + ".name", query);
    }

    int finishes(String query) {
        String uuid = playerUuid(query);
        return uuid == null ? 0 : config.getInt("players." + uuid + ".finishes");
    }

    int wins(String query) {
        String uuid = playerUuid(query);
        return uuid == null ? 0 : config.getInt("players." + uuid + ".wins");
    }

    int podiums(String query) {
        String uuid = playerUuid(query);
        return uuid == null ? 0 : config.getInt("players." + uuid + ".podiums");
    }

    List<ArenaTime> bestTimes(String query) {
        String uuid = playerUuid(query);
        if (uuid == null) {
            return List.of();
        }

        ConfigurationSection arenas = config.getConfigurationSection("players." + uuid + ".arenas");
        if (arenas == null) {
            return List.of();
        }

        List<ArenaTime> times = new ArrayList<>();
        for (String key : arenas.getKeys(false)) {
            long millis = arenas.getLong(key + ".best-ms", -1L);
            if (millis >= 0) {
                times.add(new ArenaTime(UUID.fromString(uuid), arenas.getString(key + ".name", key), millis));
            }
        }
        times.sort(Comparator.comparing(ArenaTime::name));
        return times;
    }

    List<ArenaTime> leaderboard(String arenaName, int limit) {
        String arenaKey = normalize(arenaName);
        ConfigurationSection timesSection = config.getConfigurationSection("arenas." + arenaKey + ".times");
        if (timesSection == null) {
            return List.of();
        }

        List<ArenaTime> times = new ArrayList<>();
        for (String uuid : timesSection.getKeys(false)) {
            long millis = timesSection.getLong(uuid + ".best-ms", -1L);
            if (millis >= 0) {
                times.add(new ArenaTime(UUID.fromString(uuid), timesSection.getString(uuid + ".name", "Unbekannt"), millis));
            }
        }
        times.sort(Comparator.comparingLong(ArenaTime::millis));
        return times.size() <= limit ? times : times.subList(0, limit);
    }

    private void increment(String path) {
        config.set(path, config.getInt(path) + 1);
    }

    private String playerUuid(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }

        try {
            UUID uuid = UUID.fromString(query);
            if (config.contains("players." + uuid)) {
                return uuid.toString();
            }
        } catch (IllegalArgumentException ignored) {
        }

        OfflinePlayer onlineOrCached = plugin.getServer().getOfflinePlayer(query);
        if (config.contains("players." + onlineOrCached.getUniqueId())) {
            return onlineOrCached.getUniqueId().toString();
        }

        ConfigurationSection players = config.getConfigurationSection("players");
        if (players == null) {
            return null;
        }

        String lower = query.toLowerCase(Locale.ROOT);
        for (String uuid : players.getKeys(false)) {
            String name = players.getString(uuid + ".name", "");
            if (name.toLowerCase(Locale.ROOT).equals(lower)) {
                return uuid;
            }
        }
        return null;
    }

    static String formatDuration(long millis) {
        long minutes = millis / 60_000L;
        long seconds = (millis / 1_000L) % 60L;
        long milliseconds = millis % 1_000L;
        return "%02d:%02d.%03d".formatted(minutes, seconds, milliseconds);
    }

    private static String normalize(String input) {
        return input.toLowerCase(Locale.ROOT);
    }
}
