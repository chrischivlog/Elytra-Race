package de.elytrarace;

import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;

final class RaceListener implements Listener {
    private final RaceService races;
    private final SelectorManager selector;
    private final ElytraRacePlugin plugin;

    RaceListener(ElytraRacePlugin plugin, RaceService races, SelectorManager selector) {
        this.plugin = plugin;
        this.races = races;
        this.selector = selector;
    }

    @EventHandler
    void onJoin(PlayerJoinEvent event) {
        races.handlePlayerJoin(event.getPlayer());
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        races.leave(event.getPlayer(), true);
    }

    @EventHandler
    void onChat(AsyncChatEvent event) {
        if (!races.isChatIsolationEnabled()) {
            return;
        }

        if (!races.isChatIsolated(event.getPlayer())) {
            event.viewers().removeIf(audience -> audience instanceof org.bukkit.entity.Player player && races.isRacing(player));
            return;
        }

        event.setCancelled(true);
        races.sendIsolatedChat(event.getPlayer(), event.message());
    }

    @EventHandler
    void onCommand(PlayerCommandPreprocessEvent event) {
        String command = event.getMessage().split(" ", 2)[0];
        if (command.equalsIgnoreCase("/hub") && races.isRacing(event.getPlayer())) {
            event.setCancelled(true);
            races.leave(event.getPlayer(), true);
            event.getPlayer().sendMessage(MetumStyle.success(MetumStyle.text("Du hast Elytra Race verlassen.")));
            return;
        }

        if (!command.equalsIgnoreCase("/start") || !races.isRacing(event.getPlayer())) {
            return;
        }

        event.setCancelled(true);
        if (!event.getPlayer().hasPermission("elytrarace.start") && !event.getPlayer().hasPermission("elytrarace.admin")) {
            event.getPlayer().sendMessage(MetumStyle.error(MetumStyle.text("Dafuer hast du keine Berechtigung.")));
            return;
        }

        if (races.start(event.getPlayer())) {
            event.getPlayer().sendMessage(MetumStyle.success(MetumStyle.text("Runde gestartet.")));
        } else {
            event.getPlayer().sendMessage(MetumStyle.error(MetumStyle.text("Diese Runde laeuft bereits.")));
        }
    }

    @EventHandler
    void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof org.bukkit.entity.Player player && races.isRacing(player)) {
            event.setCancelled(true);
            if (event.getCause() == EntityDamageEvent.DamageCause.VOID) {
                races.respawn(player);
            }
        }
    }

    @EventHandler
    void onRespawn(PlayerRespawnEvent event) {
        if (races.isRacing(event.getPlayer())) {
            event.setRespawnLocation(event.getPlayer().getLocation());
        }
    }

    @EventHandler
    void onItemDamage(PlayerItemDamageEvent event) {
        if (races.isRacing(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    void onDrop(PlayerDropItemEvent event) {
        if (races.isRacing(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    void onInteract(PlayerInteractEvent event) {
        if (races.useCheckpointItem(event.getPlayer(), event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    void onInteractEntity(org.bukkit.event.player.PlayerInteractEntityEvent event) {
        selector.handleInteract(event);
    }

    @EventHandler
    void onInventoryClick(InventoryClickEvent event) {
        if (selector.handleInventoryClick(event)) {
            return;
        }
        if (event.getWhoClicked() instanceof org.bukkit.entity.Player player && races.isRacing(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    void onInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof org.bukkit.entity.Player player && races.isRacing(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (races.isRacing(event.getPlayer())) {
            event.setCancelled(true);
        }
    }
}
