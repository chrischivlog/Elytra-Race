package de.elytrarace;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

final class RaceSession {
    private final JavaPlugin plugin;
    private final Arena arena;
    private final StatsManager stats;
    private final Set<UUID> players = new LinkedHashSet<>();
    private final Map<UUID, PlayerSnapshot> snapshots = new HashMap<>();
    private final Map<UUID, Integer> nextRing = new HashMap<>();
    private final Map<UUID, Location> checkpoints = new HashMap<>();
    private final Map<UUID, Long> checkpointItemCooldowns = new HashMap<>();
    private final Map<UUID, Location> previousLocations = new HashMap<>();
    private final Set<UUID> finishedPlayers = new LinkedHashSet<>();
    private final NamespacedKey checkpointItemKey;
    private final NamespacedKey rocketItemKey;
    private BukkitTask countdownTask;
    private Instant startedAt;
    private boolean started;
    private boolean hadMultiplePlayers;

    RaceSession(JavaPlugin plugin, Arena arena, StatsManager stats) {
        this.plugin = plugin;
        this.arena = arena;
        this.stats = stats;
        this.checkpointItemKey = new NamespacedKey(plugin, "checkpoint_item");
        this.rocketItemKey = new NamespacedKey(plugin, "infinity_rocket");
    }

    Arena arena() {
        return arena;
    }

    boolean shouldForceClearWeather() {
        return started && plugin.getConfig().getBoolean("force-clear-weather", true);
    }

    boolean started() {
        return started;
    }

    Set<UUID> players() {
        return Set.copyOf(players);
    }

    void join(Player player) {
        players.add(player.getUniqueId());
        if (players.size() > 1) {
            hadMultiplePlayers = true;
        }
        snapshots.put(player.getUniqueId(), PlayerSnapshot.capture(player));
        nextRing.put(player.getUniqueId(), 0);
        checkpoints.put(player.getUniqueId(), arena.start());
        previousLocations.put(player.getUniqueId(), player.getLocation());

        prepareLobbyPlayer(player);
        Location joinLocation = arena.lobby() == null ? arena.start() : arena.lobby();
        player.teleport(joinLocation);
        player.sendMessage(MetumStyle.success(
                MetumStyle.text("Du bist ")
                        .append(MetumStyle.game(arena.name()))
                        .append(MetumStyle.text(" beigetreten."))
        ));
    }

    void leave(Player player, boolean restore) {
        players.remove(player.getUniqueId());
        nextRing.remove(player.getUniqueId());
        checkpoints.remove(player.getUniqueId());
        checkpointItemCooldowns.remove(player.getUniqueId());
        previousLocations.remove(player.getUniqueId());
        finishedPlayers.remove(player.getUniqueId());

        PlayerSnapshot snapshot = snapshots.remove(player.getUniqueId());
        if (restore && snapshot != null) {
            snapshot.restore(player);
        }

        player.setGliding(false);
    }

    boolean shouldAbortBecauseOnlyOnePlayerRemains() {
        return started && hadMultiplePlayers && players.size() <= 1 && !allPlayersFinished();
    }

    boolean allPlayersFinished() {
        return started && !players.isEmpty() && activePlayerCount() == 0;
    }

    void start() {
        if (started || countdownTask != null) {
            return;
        }

        int seconds = plugin.getConfig().getInt("countdown-seconds", 5);
        countdownTask = new BukkitRunnable() {
            private int remaining = seconds;

            @Override
            public void run() {
                if (players.isEmpty()) {
                    cancel();
                    countdownTask = null;
                    return;
                }

                if (remaining <= 0) {
                    cancel();
                    countdownTask = null;
                    beginFlight();
                    return;
                }

                broadcast(MetumStyle.info(
                        MetumStyle.text("Spielstart in ")
                                .append(MetumStyle.yellow(remaining + " Sekunden"))
                                .append(MetumStyle.text("."))
                ));
                playCountdownSound(remaining);
                remaining--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    void stop(boolean restore) {
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }

        for (UUID uuid : Set.copyOf(players)) {
            Player player = plugin.getServer().getPlayer(uuid);
            if (player != null) {
                leave(player, restore);
            }
        }

        players.clear();
        snapshots.clear();
        nextRing.clear();
        checkpoints.clear();
        checkpointItemCooldowns.clear();
        previousLocations.clear();
        finishedPlayers.clear();
        started = false;
        hadMultiplePlayers = false;
    }

    void tick() {
        keepWeatherClear();
        if (!started) {
            return;
        }

        for (UUID uuid : Set.copyOf(players)) {
            Player player = plugin.getServer().getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                players.remove(uuid);
                continue;
            }

            keepRaceGear(player);
            if (finishedPlayers.contains(uuid)) {
                player.sendActionBar(Component.text("Ziel erreicht", NamedTextColor.GREEN));
                continue;
            }
            detectRing(player);
            previousLocations.put(player.getUniqueId(), player.getLocation());
            player.sendActionBar(progressText(player));
        }
    }

    private void keepWeatherClear() {
        if (!shouldForceClearWeather()) {
            return;
        }

        if (arena.start() == null || arena.start().getWorld() == null) {
            return;
        }

        arena.start().getWorld().setStorm(false);
        arena.start().getWorld().setThundering(false);
        arena.start().getWorld().setWeatherDuration(20 * 60 * 10);
    }

    void respawnAtCheckpoint(Player player) {
        Location checkpoint = checkpoints.getOrDefault(player.getUniqueId(), arena.start());
        player.teleport(checkpoint);
        plugin.getServer().getScheduler().runTask(plugin, () -> launchFrom(player, checkpoint, 1.75, 0.25));
        player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.4f);
    }

    boolean useCheckpointItem(Player player, ItemStack item) {
        if (!isCheckpointItem(item)) {
            return false;
        }

        if (!started) {
            player.sendMessage(MetumStyle.info(MetumStyle.text("Checkpoint erst nach dem Start verfuegbar.")));
            return true;
        }

        long now = System.currentTimeMillis();
        int cooldownSeconds = plugin.getConfig().getInt("checkpoint-item-cooldown-seconds", 3);
        long availableAt = checkpointItemCooldowns.getOrDefault(player.getUniqueId(), 0L);
        if (now < availableAt) {
            long remaining = Math.max(1L, (availableAt - now + 999L) / 1000L);
            player.sendActionBar(Component.text("Checkpoint in " + remaining + "s", NamedTextColor.RED));
            return true;
        }

        checkpointItemCooldowns.put(player.getUniqueId(), now + cooldownSeconds * 1000L);
        respawnAtCheckpoint(player);
        return true;
    }

    private void beginFlight() {
        started = true;
        startedAt = Instant.now();

        for (UUID uuid : players) {
            Player player = plugin.getServer().getPlayer(uuid);
            if (player == null) {
                continue;
            }

            preparePlayer(player);
            giveRocketItem(player);
            giveCheckpointItem(player);
            player.teleport(arena.start());
            previousLocations.put(player.getUniqueId(), arena.start());
            launchFrom(player, arena.start(), 2.1, 0.35);
            player.playSound(player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.75f, 1.0f);
            player.showTitle(Title.title(
                    Component.text("Spielstart", NamedTextColor.YELLOW),
                    Component.text("Viel Erfolg", NamedTextColor.GRAY)
            ));
        }
    }

    private void detectRing(Player player) {
        int index = nextRing.getOrDefault(player.getUniqueId(), 0);
        if (index >= arena.rings().size()) {
            return;
        }

        RaceRing ring = arena.rings().get(index);
        if (!hasReachedRing(player, ring)) {
            return;
        }

        if (ring.type() == RingType.FINISH) {
            finish(player);
            return;
        }

        nextRing.put(player.getUniqueId(), index + 1);
        checkpoints.put(player.getUniqueId(), ring.location());
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.35f);
        player.sendActionBar(Component.text("Checkpoint " + (index + 1), NamedTextColor.YELLOW));
    }

    private boolean hasReachedRing(Player player, RaceRing ring) {
        Location previous = previousLocations.get(player.getUniqueId());
        Location current = player.getLocation();
        double radius = ring.radius() + plugin.getConfig().getDouble("ring-detection-margin", 0.8);

        if (isNearRingCenter(current, ring, radius)
                || isNearRingCenter(current.clone().add(0, 0.9, 0), ring, radius)
                || isNearRingCenter(player.getEyeLocation(), ring, radius)) {
            return true;
        }

        if (previous == null || !previous.getWorld().equals(current.getWorld())) {
            return false;
        }

        return segmentPassesNearRing(previous, current, ring, radius)
                || segmentPassesNearRing(previous.clone().add(0, 0.9, 0), current.clone().add(0, 0.9, 0), ring, radius);
    }

    private boolean isNearRingCenter(Location location, RaceRing ring, double radius) {
        if (!location.getWorld().equals(ring.location().getWorld())) {
            return false;
        }

        return location.distanceSquared(ring.location()) <= radius * radius;
    }

    private boolean segmentPassesNearRing(Location previous, Location current, RaceRing ring, double radius) {
        if (previous == null || current == null || !current.getWorld().equals(ring.location().getWorld()) || !previous.getWorld().equals(current.getWorld())) {
            return false;
        }

        Vector center = ring.location().toVector();
        Vector start = previous.toVector();
        Vector end = current.toVector();
        Vector movement = end.clone().subtract(start);
        double lengthSquared = movement.lengthSquared();
        if (lengthSquared < 0.0001) {
            return start.distanceSquared(center) <= radius * radius;
        }

        double t = center.clone().subtract(start).dot(movement) / lengthSquared;
        t = Math.max(0.0, Math.min(1.0, t));
        Vector closest = start.add(movement.multiply(t));
        return closest.distanceSquared(center) <= radius * radius;
    }

    private void finish(Player player) {
        if (!finishedPlayers.add(player.getUniqueId())) {
            return;
        }

        Duration duration = Duration.between(startedAt, Instant.now());
        int place = finishedPlayers.size();
        stats.recordFinish(player, arena, duration.toMillis(), place);
        broadcast(MetumStyle.success(
                Component.text(player.getName(), NamedTextColor.WHITE)
                        .append(MetumStyle.text(" ist "))
                        .append(MetumStyle.value(place + "."))
                        .append(MetumStyle.text(" in "))
                        .append(MetumStyle.value(formatDuration(duration)))
                        .append(MetumStyle.text(" im Ziel."))
        ));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
        removeCheckpointItem(player);
        removeRocketItem(player);
        player.setGliding(false);
        player.setGameMode(GameMode.SPECTATOR);
        player.sendActionBar(Component.text("Ziel erreicht", NamedTextColor.GREEN));
    }

    private Component progressText(Player player) {
        if (finishedPlayers.contains(player.getUniqueId())) {
            return Component.text("Ziel erreicht", NamedTextColor.GREEN);
        }
        int index = nextRing.getOrDefault(player.getUniqueId(), 0);
        int total = arena.rings().size();
        return Component.text("Ring " + Math.min(index + 1, total) + "/" + total, NamedTextColor.YELLOW);
    }

    private void preparePlayer(Player player) {
        player.setGameMode(GameMode.ADVENTURE);
        player.setAllowFlight(false);
        player.setFlying(false);
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        player.getInventory().clear();
        player.getInventory().setChestplate(elytra());
    }

    private void prepareLobbyPlayer(Player player) {
        player.setGameMode(GameMode.ADVENTURE);
        player.setAllowFlight(false);
        player.setFlying(false);
        player.setGliding(false);
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        player.getInventory().clear();
    }

    private void keepRaceGear(Player player) {
        ItemStack chestplate = player.getInventory().getChestplate();
        if (chestplate == null || chestplate.getType() != Material.ELYTRA) {
            player.getInventory().setChestplate(elytra());
        }

        if (!started || finishedPlayers.contains(player.getUniqueId())) {
            removeCheckpointItem(player);
            removeRocketItem(player);
            return;
        }

        ItemStack rocketItem = player.getInventory().getItem(rocketItemSlot());
        if (!isRocketItem(rocketItem) || rocketItem.getAmount() < 64) {
            giveRocketItem(player);
        }

        ItemStack checkpointItem = player.getInventory().getItem(checkpointItemSlot());
        if (!isCheckpointItem(checkpointItem)) {
            giveCheckpointItem(player);
        }
    }

    private void giveCheckpointItem(Player player) {
        removeCheckpointItem(player);
        player.getInventory().setItem(checkpointItemSlot(), checkpointItem());
    }

    private void removeCheckpointItem(Player player) {
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack item = player.getInventory().getItem(slot);
            if (isCheckpointItem(item)) {
                player.getInventory().clear(slot);
            }
        }
    }

    private void giveRocketItem(Player player) {
        removeRocketItem(player);
        player.getInventory().setItem(rocketItemSlot(), rocketItem());
    }

    private void removeRocketItem(Player player) {
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack item = player.getInventory().getItem(slot);
            if (isRocketItem(item)) {
                player.getInventory().clear(slot);
            }
        }
    }

    private ItemStack elytra() {
        ItemStack item = new ItemStack(Material.ELYTRA);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(MetumStyle.game("Elytra"));
        meta.setUnbreakable(true);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack checkpointItem() {
        ItemStack item = new ItemStack(Material.GRAY_DYE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(MetumStyle.game("Checkpoint"));
        meta.getPersistentDataContainer().set(checkpointItemKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isCheckpointItem(ItemStack item) {
        if (item == null || item.getType() != Material.GRAY_DYE || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(checkpointItemKey, PersistentDataType.BYTE);
    }

    private ItemStack rocketItem() {
        ItemStack item = new ItemStack(Material.FIREWORK_ROCKET, 64);
        FireworkMeta meta = (FireworkMeta) item.getItemMeta();
        meta.displayName(MetumStyle.game("Rakete"));
        meta.setPower(1);
        meta.getPersistentDataContainer().set(rocketItemKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isRocketItem(ItemStack item) {
        if (item == null || item.getType() != Material.FIREWORK_ROCKET || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(rocketItemKey, PersistentDataType.BYTE);
    }

    private int checkpointItemSlot() {
        return Math.max(0, Math.min(8, plugin.getConfig().getInt("checkpoint-item-slot", 8)));
    }

    private int rocketItemSlot() {
        return Math.max(0, Math.min(8, plugin.getConfig().getInt("infinity-rocket-slot", 0)));
    }

    private void launchFrom(Player player, Location location, double strength, double lift) {
        Vector velocity = location.getDirection().normalize().multiply(strength);
        velocity.setY(velocity.getY() + lift);
        player.setVelocity(velocity);
        player.setGliding(true);
    }

    private void broadcast(Component message) {
        for (UUID uuid : players) {
            Player player = plugin.getServer().getPlayer(uuid);
            if (player != null) {
                player.sendMessage(message);
            }
        }
    }

    private void playSound(Sound sound, float volume, float pitch) {
        for (UUID uuid : players) {
            Player player = plugin.getServer().getPlayer(uuid);
            if (player != null) {
                player.playSound(player.getLocation(), sound, volume, pitch);
            }
        }
    }

    private void playCountdownSound(int remaining) {
        if (remaining <= 1) {
            playSound(Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.0f);
            return;
        }
        float pitch = remaining <= 3 ? 1.45f : 1.0f;
        playSound(Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, pitch);
    }

    private static String formatDuration(Duration duration) {
        long minutes = duration.toMinutes();
        long seconds = duration.toSecondsPart();
        int millis = duration.toMillisPart();
        return "%02d:%02d.%03d".formatted(minutes, seconds, millis);
    }

    private int activePlayerCount() {
        return Math.max(0, players.size() - finishedPlayers.size());
    }
}
