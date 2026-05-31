package de.elytrarace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

final class RaceService {
    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final Map<String, RaceSession> sessionsByArena = new HashMap<>();
    private final Map<UUID, RaceSession> sessionsByPlayer = new HashMap<>();
    private BukkitTask tickTask;

    RaceService(JavaPlugin plugin, StatsManager stats) {
        this.plugin = plugin;
        this.stats = stats;
    }

    void startTicker() {
        tickTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (RaceSession session : List.copyOf(sessionsByArena.values())) {
                session.tick();
                boolean changed = sessionsByPlayer.entrySet().removeIf(entry -> entry.getValue() == session && !session.players().contains(entry.getKey()));
                if (session.allPlayersFinished()) {
                    finishSession(session);
                    continue;
                }
                if (session.players().isEmpty()) {
                    sessionsByArena.remove(session.arena().name().toLowerCase());
                    changed = true;
                }
                if (changed) {
                    updateVisibility();
                }
            }
        }, 1L, 1L);
    }

    void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
        }
        for (RaceSession session : sessionsByArena.values()) {
            session.stop(true);
        }
        showEveryoneToEveryone();
        sessionsByArena.clear();
        sessionsByPlayer.clear();
    }

    boolean join(Player player, Arena arena) {
        if (sessionsByPlayer.containsKey(player.getUniqueId())) {
            return false;
        }

        RaceSession session = sessionsByArena.computeIfAbsent(arena.name().toLowerCase(), ignored -> new RaceSession(plugin, arena, stats));
        session.join(player);
        sessionsByPlayer.put(player.getUniqueId(), session);
        updateVisibility();
        return true;
    }

    boolean leave(Player player, boolean restore) {
        RaceSession session = sessionsByPlayer.remove(player.getUniqueId());
        if (session == null) {
            return false;
        }

        session.leave(player, restore);
        if (session.allPlayersFinished()) {
            finishSession(session);
            return true;
        }
        if (session.shouldAbortBecauseOnlyOnePlayerRemains()) {
            abortSession(session);
            return true;
        }
        if (session.players().isEmpty()) {
            sessionsByArena.remove(session.arena().name().toLowerCase());
        }
        updateVisibility();
        return true;
    }

    boolean start(Arena arena) {
        RaceSession session = sessionsByArena.get(arena.name().toLowerCase());
        if (session == null || session.started()) {
            return false;
        }
        session.start();
        return true;
    }

    Arena arena(Player player) {
        RaceSession session = sessionsByPlayer.get(player.getUniqueId());
        return session == null ? null : session.arena();
    }

    boolean start(Player player) {
        RaceSession session = sessionsByPlayer.get(player.getUniqueId());
        if (session == null || session.started()) {
            return false;
        }
        session.start();
        return true;
    }

    int playerCount(Arena arena) {
        RaceSession session = sessionsByArena.get(arena.name().toLowerCase());
        return session == null ? 0 : session.players().size();
    }

    boolean isStarted(Arena arena) {
        RaceSession session = sessionsByArena.get(arena.name().toLowerCase());
        return session != null && session.started();
    }

    boolean stop(Arena arena) {
        RaceSession session = sessionsByArena.remove(arena.name().toLowerCase());
        if (session == null) {
            return false;
        }
        for (UUID uuid : session.players()) {
            sessionsByPlayer.remove(uuid);
        }
        session.stop(true);
        updateVisibility();
        return true;
    }

    private void abortSession(RaceSession session) {
        sessionsByArena.remove(session.arena().name().toLowerCase());
        for (UUID uuid : session.players()) {
            sessionsByPlayer.remove(uuid);
            Player player = plugin.getServer().getPlayer(uuid);
            if (player != null) {
                player.sendMessage(MetumStyle.warning(MetumStyle.text("Die Runde wurde abgebrochen.")));
            }
        }
        session.stop(true);
        updateVisibility();
    }

    private void finishSession(RaceSession session) {
        sessionsByArena.remove(session.arena().name().toLowerCase());
        for (UUID uuid : session.players()) {
            sessionsByPlayer.remove(uuid);
        }
        session.stop(true);
        updateVisibility();
    }

    boolean isRacing(Player player) {
        return sessionsByPlayer.containsKey(player.getUniqueId());
    }

    void respawn(Player player) {
        RaceSession session = sessionsByPlayer.get(player.getUniqueId());
        if (session != null) {
            session.respawnAtCheckpoint(player);
        }
    }

    boolean useCheckpointItem(Player player, ItemStack item) {
        RaceSession session = sessionsByPlayer.get(player.getUniqueId());
        return session != null && session.useCheckpointItem(player, item);
    }

    void handlePlayerJoin(Player player) {
        plugin.getServer().getScheduler().runTask(plugin, this::updateVisibility);
    }

    boolean isChatIsolated(Player player) {
        return plugin.getConfig().getBoolean("isolate-chat", true) && sessionsByPlayer.containsKey(player.getUniqueId());
    }

    boolean isChatIsolationEnabled() {
        return plugin.getConfig().getBoolean("isolate-chat", true);
    }

    List<Player> chatRecipients(Player sender) {
        List<Player> recipients = new ArrayList<>();
        RaceSession senderSession = sessionsByPlayer.get(sender.getUniqueId());
        if (senderSession == null) {
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                if (!sessionsByPlayer.containsKey(player.getUniqueId())) {
                    recipients.add(player);
                }
            }
            return recipients;
        }

        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (sessionsByPlayer.get(player.getUniqueId()) == senderSession) {
                recipients.add(player);
            }
        }
        return recipients;
    }

    void sendIsolatedChat(Player sender, Component message) {
        Component line = MetumStyle.arenaChat(sender.displayName(), message);

        for (Audience audience : chatRecipients(sender)) {
            audience.sendMessage(line);
        }
    }

    private void updateVisibility() {
        if (!plugin.getConfig().getBoolean("isolate-player-visibility", true)) {
            showEveryoneToEveryone();
            return;
        }

        for (Player viewer : plugin.getServer().getOnlinePlayers()) {
            for (Player target : plugin.getServer().getOnlinePlayers()) {
                if (viewer.equals(target)) {
                    continue;
                }

                if (canSee(viewer, target)) {
                    viewer.showPlayer(plugin, target);
                } else {
                    viewer.hidePlayer(plugin, target);
                }
            }
        }
    }

    private boolean canSee(Player viewer, Player target) {
        RaceSession viewerSession = sessionsByPlayer.get(viewer.getUniqueId());
        RaceSession targetSession = sessionsByPlayer.get(target.getUniqueId());
        if (viewerSession == null && targetSession == null) {
            return true;
        }
        return viewerSession != null && viewerSession == targetSession;
    }

    private void showEveryoneToEveryone() {
        for (Player viewer : plugin.getServer().getOnlinePlayers()) {
            for (Player target : plugin.getServer().getOnlinePlayers()) {
                if (!viewer.equals(target)) {
                    viewer.showPlayer(plugin, target);
                }
            }
        }
    }
}
