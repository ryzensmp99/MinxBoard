package com.minxsmp.minxboard;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class MinxBoardPlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {

    private DataManager dataManager;
    private ScoreboardManager scoreboardManager;
    private TabManager tabManager;
    private HologramManager hologramManager;
    private LeaderboardGUI leaderboardGUI;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.dataManager = new DataManager(this);
        this.scoreboardManager = new ScoreboardManager(this);
        this.tabManager = new TabManager(this);
        this.hologramManager = new HologramManager(this);
        this.leaderboardGUI = new LeaderboardGUI(this);

        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(leaderboardGUI, this);

        registerCommand("minxboard");
        registerCommand("sb");
        registerCommand("leaderboard");

        scoreboardManager.start();
        tabManager.start();
        hologramManager.loadAndStart();

        // Apply boards and tab for already-online players (e.g. during reload)
        for (Player player : Bukkit.getOnlinePlayers()) {
            scoreboardManager.setupBoard(player);
            tabManager.updatePlayer(player);
        }

        getLogger().info("MinxBoard v" + getDescription().getVersion() + " enabled successfully.");
    }

    @Override
    public void onDisable() {
        if (scoreboardManager != null) {
            scoreboardManager.stop();
        }
        if (tabManager != null) {
            tabManager.stop();
        }
        if (hologramManager != null) {
            hologramManager.stop();
        }
        Bukkit.getScheduler().cancelTasks(this);
        getLogger().info("MinxBoard disabled cleanly.");
    }

    private void registerCommand(String name) {
        var command = getCommand(name);
        if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
        }
    }

    public void reloadAll() {
        reloadConfig();
        dataManager.hookIntegrations();
        scoreboardManager.reload();
        tabManager.reload();
        hologramManager.reload();
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!player.isOnline()) {
                return;
            }
            scoreboardManager.setupBoard(player);
            tabManager.updatePlayer(player);
            tabManager.updateAllSorting();
        }, 5L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        scoreboardManager.removeBoard(player);
        tabManager.removePlayer(player);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        return switch (cmd) {
            case "leaderboard" -> handleLeaderboard(sender, args);
            case "sb" -> handleScoreboard(sender, args);
            case "minxboard" -> handleMinxBoard(sender, args);
            default -> false;
        };
    }

    private boolean handleLeaderboard(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sendMessage(sender, "player-only");
            return true;
        }
        if (!player.hasPermission("minxboard.leaderboard")) {
            sendMessage(player, "no-permission");
            return true;
        }
        String category = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "kills";
        if (!List.of("kills", "balance", "deaths", "playtime").contains(category)) {
            category = "kills";
        }
        leaderboardGUI.open(player, category, 1);
        return true;
    }

    private boolean handleScoreboard(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("toggle")) {
            if (!(sender instanceof Player player)) {
                sendMessage(sender, "player-only");
                return true;
            }
            if (!player.hasPermission("minxboard.sb")) {
                sendMessage(player, "no-permission");
                return true;
            }
            boolean enabled = scoreboardManager.toggleBoard(player);
            sendMessage(player, enabled ? "sb-enabled" : "sb-disabled");
            return true;
        }

        if (args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("minxboard.admin")) {
                sendMessage(sender, "no-permission");
                return true;
            }
            reloadConfig();
            dataManager.hookIntegrations();
            scoreboardManager.reload();
            sendMessage(sender, "sb-reloaded");
            return true;
        }

        sendMessage(sender, "sb-usage");
        return true;
    }

    private boolean handleMinxBoard(CommandSender sender, String[] args) {
        if (args.length == 0) {
            sendMessage(sender, "mb-usage");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> {
                if (!sender.hasPermission("minxboard.admin")) {
                    sendMessage(sender, "no-permission");
                    return true;
                }
                reloadAll();
                sendMessage(sender, "reloaded");
                return true;
            }
            case "tab" -> {
                return handleTabCommand(sender, args);
            }
            case "holo" -> {
                return handleHoloCommand(sender, args);
            }
            default -> {
                sendMessage(sender, "mb-usage");
                return true;
            }
        }
    }

    private boolean handleTabCommand(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sendMessage(sender, "tab-usage");
            return true;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "toggle" -> {
                if (!(sender instanceof Player player)) {
                    sendMessage(sender, "player-only");
                    return true;
                }
                if (!player.hasPermission("minxboard.tab.toggle")) {
                    sendMessage(player, "no-permission");
                    return true;
                }
                boolean enabled = tabManager.toggleTab(player);
                sendMessage(player, enabled ? "tab-enabled" : "tab-disabled");
                return true;
            }
            case "reload" -> {
                if (!sender.hasPermission("minxboard.admin")) {
                    sendMessage(sender, "no-permission");
                    return true;
                }
                reloadConfig();
                dataManager.hookIntegrations();
                tabManager.reload();
                sendMessage(sender, "tab-reloaded");
                return true;
            }
            default -> {
                sendMessage(sender, "tab-usage");
                return true;
            }
        }
    }

    private boolean handleHoloCommand(CommandSender sender, String[] args) {
        if (!sender.hasPermission("minxboard.admin")) {
            sendMessage(sender, "no-permission");
            return true;
        }
        if (args.length < 2) {
            sendMessage(sender, "holo-usage");
            return true;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "create" -> {
                if (!(sender instanceof Player player)) {
                    sendMessage(sender, "player-only");
                    return true;
                }
                if (args.length < 3) {
                    sendMessage(player, "holo-invalid-type");
                    return true;
                }
                String type = args[2].toLowerCase(Locale.ROOT);
                if (!HologramManager.VALID_TYPES.contains(type)) {
                    sendMessage(player, "holo-invalid-type");
                    return true;
                }
                String id = hologramManager.createHologram(type, player.getLocation());
                String msg = getMessage("holo-created")
                        .replace("%id%", id)
                        .replace("%type%", type);
                sendRawPrefixed(player, msg);
                return true;
            }
            case "remove" -> {
                if (!(sender instanceof Player player)) {
                    sendMessage(sender, "player-only");
                    return true;
                }
                String removedId = hologramManager.removeNearest(player.getLocation(), 10.0);
                if (removedId == null) {
                    sendMessage(player, "holo-none-nearby");
                } else {
                    sendRawPrefixed(player, getMessage("holo-removed").replace("%id%", removedId));
                }
                return true;
            }
            case "move" -> {
                if (!(sender instanceof Player player)) {
                    sendMessage(sender, "player-only");
                    return true;
                }
                String movedId = hologramManager.moveNearest(player.getLocation(), 10.0);
                if (movedId == null) {
                    sendMessage(player, "holo-none-nearby");
                } else {
                    sendRawPrefixed(player, getMessage("holo-moved").replace("%id%", movedId));
                }
                return true;
            }
            case "list" -> {
                List<HologramManager.HologramData> list = hologramManager.getHolograms();
                if (list.isEmpty()) {
                    sendMessage(sender, "holo-list-empty");
                    return true;
                }
                sendRawPrefixed(sender, getMessage("holo-list-header").replace("%count%", String.valueOf(list.size())));
                for (HologramManager.HologramData data : list) {
                    Location loc = data.getLocation();
                    String world = loc != null && loc.getWorld() != null ? loc.getWorld().getName() : data.worldName;
                    String entry = getMessage("holo-list-entry")
                            .replace("%id%", data.id)
                            .replace("%type%", data.type)
                            .replace("%world%", world)
                            .replace("%x%", String.format(Locale.US, "%.1f", data.x))
                            .replace("%y%", String.format(Locale.US, "%.1f", data.y))
                            .replace("%z%", String.format(Locale.US, "%.1f", data.z));
                    sender.sendMessage(dataManager.colorize(entry));
                }
                return true;
            }
            default -> {
                sendMessage(sender, "holo-usage");
                return true;
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        if (cmd.equals("leaderboard") && args.length == 1) {
            return filterPrefix(Arrays.asList("kills", "balance", "deaths", "playtime"), args[0]);
        }

        if (cmd.equals("sb") && args.length == 1) {
            List<String> opts = new ArrayList<>();
            opts.add("toggle");
            if (sender.hasPermission("minxboard.admin")) {
                opts.add("reload");
            }
            return filterPrefix(opts, args[0]);
        }

        if (cmd.equals("minxboard")) {
            if (args.length == 1) {
                List<String> opts = new ArrayList<>();
                opts.add("tab");
                if (sender.hasPermission("minxboard.admin")) {
                    opts.add("reload");
                    opts.add("holo");
                }
                return filterPrefix(opts, args[0]);
            }
            if (args.length == 2) {
                if (args[0].equalsIgnoreCase("tab")) {
                    List<String> opts = new ArrayList<>();
                    opts.add("toggle");
                    if (sender.hasPermission("minxboard.admin")) {
                        opts.add("reload");
                    }
                    return filterPrefix(opts, args[1]);
                }
                if (args[0].equalsIgnoreCase("holo") && sender.hasPermission("minxboard.admin")) {
                    return filterPrefix(Arrays.asList("create", "remove", "move", "list"), args[1]);
                }
            }
            if (args.length == 3 && args[0].equalsIgnoreCase("holo") && args[1].equalsIgnoreCase("create")
                    && sender.hasPermission("minxboard.admin")) {
                return filterPrefix(new ArrayList<>(HologramManager.VALID_TYPES), args[2]);
            }
        }

        return Collections.emptyList();
    }

    private List<String> filterPrefix(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(lower)) {
                result.add(option);
            }
        }
        return result;
    }

    public String getMessage(String key) {
        return getConfig().getString("messages." + key, key);
    }

    public void sendMessage(CommandSender sender, String key) {
        sendRawPrefixed(sender, getMessage(key));
    }

    public void sendRawPrefixed(CommandSender sender, String message) {
        String prefix = getConfig().getString("messages.prefix", "&#FFAA00&lMinxBoard &#555555» &#FFFFFF");
        sender.sendMessage(dataManager.colorize(prefix + message));
    }

    public DataManager getDataManager() {
        return dataManager;
    }

    public ScoreboardManager getScoreboardManager() {
        return scoreboardManager;
    }

    public TabManager getTabManager() {
        return tabManager;
    }

    public HologramManager getHologramManager() {
        return hologramManager;
    }

    public LeaderboardGUI getLeaderboardGUI() {
        return leaderboardGUI;
    }
}
