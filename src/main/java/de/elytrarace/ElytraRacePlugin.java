package de.elytrarace;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class ElytraRacePlugin extends JavaPlugin implements TabExecutor {
    private ArenaManager arenas;
    private GeneratedCourseRegistry generatedCourses;
    private StatsManager stats;
    private RaceService races;
    private SelectorManager selector;
    private BukkitTask previewTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        arenas = new ArenaManager(this);
        arenas.load();
        generatedCourses = new GeneratedCourseRegistry(this);
        generatedCourses.load();
        stats = new StatsManager(this);
        stats.load();
        races = new RaceService(this, stats);
        selector = new SelectorManager(this, arenas, races);
        races.startTicker();
        selector.startMaintenance();

        getServer().getPluginManager().registerEvents(new RaceListener(this, races, selector), this);
        getCommand("elytrarace").setExecutor(this);
        getCommand("elytrarace").setTabCompleter(this);
        getCommand("stats").setExecutor(this);
        getCommand("stats").setTabCompleter(this);
    }

    @Override
    public void onDisable() {
        if (races != null) {
            races.shutdown();
        }
        if (previewTask != null) {
            previewTask.cancel();
        }
        if (selector != null) {
            selector.stopMaintenance();
        }
        if (stats != null) {
            stats.save();
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("stats")) {
            return statsCommand(sender, args);
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        return switch (sub) {
            case "start" -> start(sender, args);
            case "stop" -> stop(sender, args);
            case "list" -> list(sender);
            case "info" -> info(sender, args);
            case "create" -> create(sender, args);
            case "setlobby" -> setLobby(sender, args);
            case "setstart" -> setStart(sender, args);
            case "setselector" -> setSelector(sender);
            case "generate" -> generate(sender, args);
            case "cleargenerated" -> clearGenerated(sender, args);
            case "save" -> save(sender);
            case "reload" -> reload(sender);
            default -> {
                error(sender, "Unbekannter Befehl. Nutze /" + label + " help.");
                yield true;
            }
        };
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("stats")) {
            if (args.length == 1) {
                return filter(List.of("elytrarace"), args[0]);
            }
            if (args.length == 2 && isElytraRaceStatsAlias(args[0])) {
                List<String> values = new ArrayList<>();
                values.add("top");
                if (sender instanceof Player player) {
                    values.add(player.getName());
                }
                return filter(values, args[1]);
            }
            if (args.length == 3 && isElytraRaceStatsAlias(args[0]) && args[1].equalsIgnoreCase("top")) {
                return filter(arenas.arenas().stream().map(Arena::name).toList(), args[2]);
            }
            return List.of();
        }

        if (args.length == 1) {
            List<String> commands = sender.hasPermission("elytrarace.admin")
                    ? List.of("start", "stop", "list", "info", "create", "setlobby", "setstart", "setselector", "generate", "cleargenerated", "save", "reload")
                    : List.of("start", "list", "info");
            return filter(commands, args[0]);
        }

        if (args.length == 2 && List.of("start", "stop", "info", "setlobby", "setstart", "generate", "cleargenerated").contains(args[0].toLowerCase(Locale.ROOT))) {
            return filter(arenas.arenas().stream().map(Arena::name).toList(), args[1]);
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("generate")) {
            return filter(List.of("easy", "normal", "hard"), args[2]);
        }

        return List.of();
    }

    private boolean statsCommand(CommandSender sender, String[] args) {
        if (args.length < 1 || !isElytraRaceStatsAlias(args[0])) {
            info(sender, "Nutzung: /stats elytrarace <spieler>");
            info(sender, "Nutzung: /stats elytrarace top <arena>");
            return true;
        }

        return stats(sender, java.util.Arrays.copyOfRange(args, 1, args.length));
    }

    boolean stats(CommandSender sender, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("top")) {
            if (args.length < 2) {
                info(sender, "Nutzung: /stats elytrarace top <arena>");
                return true;
            }
            return statsTop(sender, args[1]);
        }

        String query;
        if (args.length >= 1) {
            query = args[0];
        } else if (sender instanceof Player player) {
            query = player.getName();
        } else {
            info(sender, "Nutzung: /stats elytrarace <spieler>");
            return true;
        }

        if (!stats.hasPlayer(query)) {
            error(sender, "Fuer diesen Spieler gibt es keine Stats.");
            return true;
        }

        sender.sendMessage(MetumStyle.info(MetumStyle.game("Stats: " + stats.playerName(query))));
        sender.sendMessage(MetumStyle.gray("Finishes: " + stats.finishes(query)));
        sender.sendMessage(MetumStyle.gray("Siege: " + stats.wins(query)));
        sender.sendMessage(MetumStyle.gray("Podest: " + stats.podiums(query)));

        List<StatsManager.ArenaTime> bestTimes = stats.bestTimes(query);
        if (bestTimes.isEmpty()) {
            sender.sendMessage(MetumStyle.gray("Keine Bestzeiten."));
            return true;
        }

        for (StatsManager.ArenaTime time : bestTimes) {
            sender.sendMessage(MetumStyle.text(time.name() + ": ")
                    .append(MetumStyle.value(StatsManager.formatDuration(time.millis()))));
        }
        return true;
    }

    private boolean isElytraRaceStatsAlias(String input) {
        return input.equalsIgnoreCase("elytrarace")
                || input.equalsIgnoreCase("erace")
                || input.equalsIgnoreCase("elytra");
    }

    private boolean statsTop(CommandSender sender, String arenaName) {
        Arena arena = arenas.get(arenaName);
        String displayName = arena == null ? arenaName : arena.name();
        List<StatsManager.ArenaTime> leaderboard = stats.leaderboard(displayName, 10);
        if (leaderboard.isEmpty()) {
            error(sender, "Fuer diese Arena gibt es keine Zeiten.");
            return true;
        }

        sender.sendMessage(MetumStyle.info(MetumStyle.game("Topzeiten: " + displayName)));
        for (int index = 0; index < leaderboard.size(); index++) {
            StatsManager.ArenaTime time = leaderboard.get(index);
            sender.sendMessage(MetumStyle.gray((index + 1) + ". ")
                    .append(MetumStyle.text(time.name() + " "))
                    .append(MetumStyle.value(StatsManager.formatDuration(time.millis()))));
        }
        return true;
    }

    private boolean start(CommandSender sender, String[] args) {
        if (!requireStartPermission(sender)) {
            return true;
        }

        if (args.length < 2 && sender instanceof Player player && races.isRacing(player)) {
            if (races.start(player)) {
                success(sender, "Runde gestartet.");
            } else {
                error(sender, "Diese Runde laeuft bereits.");
            }
            return true;
        }

        Arena arena = arenaArg(sender, args);
        if (arena == null) {
            return true;
        }
        if (!arena.isPlayable()) {
            error(sender, "Diese Arena ist noch nicht spielbereit.");
            return true;
        }
        if (races.start(arena)) {
            success(sender, "Runde gestartet.");
        } else {
            error(sender, "Die Arena ist leer oder laeuft bereits.");
        }
        return true;
    }

    private boolean stop(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return true;
        }
        Arena arena = arenaArg(sender, args);
        if (arena == null) {
            return true;
        }
        if (races.stop(arena)) {
            success(sender, "Runde gestoppt.");
        } else {
            error(sender, "In dieser Arena laeuft keine Runde.");
        }
        return true;
    }

    private boolean list(CommandSender sender) {
        if (arenas.arenas().isEmpty()) {
            info(sender, "Keine Arenen vorhanden.");
            return true;
        }
        info(sender, "Arenen: " + String.join(", ", arenas.arenas().stream().map(Arena::name).toList()));
        return true;
    }

    private boolean info(CommandSender sender, String[] args) {
        Arena arena = arenaArg(sender, args);
        if (arena == null) {
            return true;
        }
        String playable = arena.isPlayable() ? "spielbereit" : "nicht spielbereit";
        info(sender, arena.name() + ": " + playable + ", Ringe: " + arena.rings().size());
        return true;
    }

    private boolean create(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return true;
        }
        if (args.length < 2) {
            info(sender, "Nutzung: /elytrarace create <arena>");
            return true;
        }
        if (arenas.get(args[1]) != null) {
            error(sender, "Diese Arena gibt es bereits.");
            return true;
        }
        arenas.create(args[1]);
        save(sender);
        success(sender, "Arena erstellt: " + args[1]);
        return true;
    }

    private boolean setLobby(CommandSender sender, String[] args) {
        if (!requireAdminPlayer(sender)) {
            return true;
        }
        Arena arena = arenaArg(sender, args);
        if (arena == null) {
            return true;
        }
        arena.lobby(((Player) sender).getLocation());
        save(sender);
        success(sender, "Lobby gesetzt.");
        return true;
    }

    private boolean setStart(CommandSender sender, String[] args) {
        if (!requireAdminPlayer(sender)) {
            return true;
        }
        Arena arena = arenaArg(sender, args);
        if (arena == null) {
            return true;
        }
        arena.start(((Player) sender).getLocation());
        save(sender);
        success(sender, "Start gesetzt.");
        return true;
    }

    private boolean setSelector(CommandSender sender) {
        if (!requireAdminPlayer(sender)) {
            return true;
        }

        try {
            selector.setSelector((Player) sender);
        } catch (IOException exception) {
            getLogger().warning("Could not save selector villager location: " + exception.getMessage());
            error(sender, "Selector konnte nicht gespeichert werden.");
            return true;
        }

        success(sender, "Elytra-Race-Villager gesetzt.");
        return true;
    }

    private boolean addRing(CommandSender sender, String[] args) {
        if (!requireAdminPlayer(sender)) {
            return true;
        }
        if (args.length < 3) {
            info(sender, "Nutzung: /elytrarace addring <arena> <checkpoint|finish> [radius]");
            return true;
        }
        Arena arena = arenas.get(args[1]);
        if (arena == null) {
            error(sender, "Diese Arena gibt es nicht.");
            return true;
        }

        double radius = getConfig().getDouble("default-ring-radius", 3.0);
        if (args.length >= 4) {
            try {
                radius = Double.parseDouble(args[3]);
            } catch (NumberFormatException ignored) {
                error(sender, "Der Radius muss eine Zahl sein.");
                return true;
            }
        }

        Location location = ((Player) sender).getLocation();
        arena.addRing(new RaceRing(RingType.fromInput(args[2]), location, radius));
        save(sender);
        success(sender, "Ring hinzugefuegt.");
        return true;
    }

    private boolean generate(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return true;
        }
        if (args.length < 2) {
            info(sender, "Nutzung: /elytrarace generate <arena> [easy|normal|hard] [laenge]");
            return true;
        }

        Arena arena = arenas.get(args[1]);
        if (arena == null) {
            arena = arenas.create(args[1]);
            success(sender, "Arena erstellt: " + args[1]);
        }
        if (arena.start() == null) {
            if (!(sender instanceof Player player)) {
                error(sender, "Setze zuerst den Startpunkt.");
                return true;
            }
            arena.start(player.getLocation());
            success(sender, "Start gesetzt.");
        }

        CourseDifficulty difficulty = args.length >= 3 ? CourseDifficulty.fromInput(args[2]) : CourseDifficulty.NORMAL;
        int length = 1000;
        if (args.length >= 4) {
            try {
                length = Math.max(150, Math.min(3000, Integer.parseInt(args[3])));
            } catch (NumberFormatException ignored) {
                error(sender, "Die Laenge muss eine Zahl sein.");
                return true;
            }
        }

        generatedCourses.clear(arena.name());
        int rings = AutoCourseGenerator.generate(arena, difficulty, length, generatedCourses);
        save(sender);
        if (!arena.isPlayable()) {
            error(sender, "Kurs generiert, aber kein Zielring gefunden.");
            return true;
        }
        success(sender, "Kurs generiert: " + rings + " Ringe.");
        success(sender, "Arena ist spielbereit.");
        info(sender, "Richtung: Start-Blickrichtung.");
        return true;
    }

    private boolean clearGenerated(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return true;
        }
        Arena arena = arenaArg(sender, args);
        if (arena == null) {
            return true;
        }

        int removed = generatedCourses.clear(arena.name());
        arena.clearRings();
        save(sender);
        success(sender, "Generierter Kurs entfernt: " + removed + " Bloecke.");
        return true;
    }

    private boolean removeLast(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return true;
        }
        Arena arena = arenaArg(sender, args);
        if (arena == null) {
            return true;
        }
        if (arena.removeLastRing()) {
            success(sender, "Letzten Ring entfernt.");
        } else {
            error(sender, "Diese Arena hat keine Ringe.");
        }
        save(sender);
        return true;
    }

    private boolean save(CommandSender sender) {
        try {
            arenas.save();
        } catch (IOException exception) {
            getLogger().warning("Could not save arenas.yml: " + exception.getMessage());
            error(sender, "Speichern fehlgeschlagen.");
            return true;
        }
        return true;
    }

    private boolean reload(CommandSender sender) {
        if (!requireAdmin(sender)) {
            return true;
        }
        reloadConfig();
        arenas.load();
        selector.startMaintenance();
        success(sender, "Konfiguration neu geladen.");
        return true;
    }

    private void startPreviewParticles() {
        if (previewTask != null) {
            previewTask.cancel();
            previewTask = null;
        }
        if (!getConfig().getBoolean("preview-particles-enabled", true)) {
            return;
        }

        long interval = Math.max(1L, getConfig().getLong("preview-particle-interval-ticks", 2L));
        previewTask = getServer().getScheduler().runTaskTimer(this, () -> {
            for (Arena arena : arenas.arenas()) {
                RingRenderer.drawArena(this, arena);
            }
        }, 1L, interval);
    }

    private Arena arenaArg(CommandSender sender, String[] args) {
        if (args.length < 2) {
            error(sender, "Bitte gib eine Arena an.");
            return null;
        }
        Arena arena = arenas.get(args[1]);
        if (arena == null) {
            error(sender, "Diese Arena gibt es nicht.");
        }
        return arena;
    }

    private boolean requireAdmin(CommandSender sender) {
        if (!sender.hasPermission("elytrarace.admin")) {
            error(sender, "Dafuer hast du keine Berechtigung.");
            return false;
        }
        return true;
    }

    private boolean requireStartPermission(CommandSender sender) {
        if (!sender.hasPermission("elytrarace.start") && !sender.hasPermission("elytrarace.admin")) {
            error(sender, "Dafuer hast du keine Berechtigung.");
            return false;
        }
        return true;
    }

    private boolean requireAdminPlayer(CommandSender sender) {
        if (!requireAdmin(sender)) {
            return false;
        }
        if (!(sender instanceof Player)) {
            error(sender, "Dieser Befehl ist nur im Spiel verfuegbar.");
            return false;
        }
        return true;
    }

    private void sendHelp(CommandSender sender) {
        info(sender, "/start - aktuelle Runde starten");
        info(sender, "/elytrarace list - Arenen anzeigen");
        if (sender.hasPermission("elytrarace.admin")) {
            info(sender, "Admin: create, setlobby, setstart, setselector, generate, cleargenerated, start, stop");
        }
    }

    private void info(CommandSender sender, String body) {
        sender.sendMessage(MetumStyle.info(MetumStyle.text(body)));
    }

    private void success(CommandSender sender, String body) {
        sender.sendMessage(MetumStyle.success(MetumStyle.text(body)));
    }

    private void error(CommandSender sender, String body) {
        sender.sendMessage(MetumStyle.error(MetumStyle.text(body)));
    }

    private static List<String> filter(List<String> values, String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<>();
        for (String value : values) {
            if (value.toLowerCase(Locale.ROOT).startsWith(lower)) {
                matches.add(value);
            }
        }
        return matches;
    }
}
