package com.minxsmp.minxboard;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class ScoreboardManager {

    private static final String OBJECTIVE_NAME = "minxboard";
    private static final String[] ENTRIES = {
            "§0§r", "§1§r", "§2§r", "§3§r", "§4§r",
            "§5§r", "§6§r", "§7§r", "§8§r", "§9§r",
            "§a§r", "§b§r", "§c§r", "§d§r", "§e§r"
    };

    private final MinxBoardPlugin plugin;
    private final Map<UUID, Scoreboard> playerBoards = new HashMap<>();
    private final Set<UUID> disabledPlayers = new HashSet<>();

    private BukkitTask updateTask;
    private BukkitTask titleTask;
    private int titleIndex = 0;

    public ScoreboardManager(MinxBoardPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stop();
        if (!plugin.getConfig().getBoolean("scoreboard.enabled", true)) {
            return;
        }

        long updateInterval = Math.max(1L, plugin.getConfig().getLong("update-interval-ticks", 20L));
        long titleInterval = Math.max(1L, plugin.getConfig().getLong("scoreboard.title-interval-ticks", 10L));

        this.updateTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateAllBoards, 1L, updateInterval);
        this.titleTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateAllTitles, 1L, titleInterval);
    }

    public void stop() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
        if (titleTask != null) {
            titleTask.cancel();
            titleTask = null;
        }
    }

    public void reload() {
        stop();
        boolean enabled = plugin.getConfig().getBoolean("scoreboard.enabled", true);
        org.bukkit.scoreboard.ScoreboardManager manager = Bukkit.getScoreboardManager();

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!enabled || disabledPlayers.contains(player.getUniqueId())) {
                Objective obj = player.getScoreboard().getObjective(OBJECTIVE_NAME);
                if (obj != null) {
                    obj.unregister();
                }
                if (!enabled && manager != null) {
                    player.setScoreboard(manager.getMainScoreboard());
                    playerBoards.remove(player.getUniqueId());
                }
            } else {
                setupBoard(player);
            }
        }

        if (enabled) {
            start();
        }
    }

    public void setupBoard(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (!plugin.getConfig().getBoolean("scoreboard.enabled", true)) {
            return;
        }
        if (disabledPlayers.contains(player.getUniqueId())) {
            return;
        }

        org.bukkit.scoreboard.ScoreboardManager bukkitManager = Bukkit.getScoreboardManager();
        if (bukkitManager == null) {
            return;
        }

        Scoreboard board = playerBoards.get(player.getUniqueId());
        if (board == null) {
            board = bukkitManager.getNewScoreboard();
            playerBoards.put(player.getUniqueId(), board);
        }

        Objective objective = board.getObjective(OBJECTIVE_NAME);
        if (objective == null) {
            objective = board.registerNewObjective(OBJECTIVE_NAME, Criteria.DUMMY, getCurrentTitleComponent());
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            try {
                objective.numberFormat(NumberFormat.blank());
            } catch (Throwable ignored) {
                // Fallback silently on older implementations without numberFormat
            }
        }

        for (int i = 0; i < ENTRIES.length; i++) {
            String teamName = "sb_line_" + i;
            Team team = board.getTeam(teamName);
            if (team == null) {
                team = board.registerNewTeam(teamName);
            }
            if (!team.hasEntry(ENTRIES[i])) {
                team.addEntry(ENTRIES[i]);
            }
        }

        player.setScoreboard(board);
        updateBoard(player);
    }

    public void removeBoard(Player player) {
        if (player == null) {
            return;
        }
        playerBoards.remove(player.getUniqueId());
    }

    public boolean toggleBoard(Player player) {
        UUID uuid = player.getUniqueId();
        if (disabledPlayers.contains(uuid)) {
            disabledPlayers.remove(uuid);
            setupBoard(player);
            return true;
        } else {
            disabledPlayers.add(uuid);
            Scoreboard board = playerBoards.get(uuid);
            if (board != null) {
                Objective objective = board.getObjective(OBJECTIVE_NAME);
                if (objective != null) {
                    objective.unregister();
                }
            }
            return false;
        }
    }

    public boolean isBoardDisabled(UUID uuid) {
        return disabledPlayers.contains(uuid);
    }

    public void updateAllBoards() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!disabledPlayers.contains(player.getUniqueId())) {
                updateBoard(player);
            }
        }
    }

    public void updateBoard(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (disabledPlayers.contains(player.getUniqueId())) {
            return;
        }

        Scoreboard board = playerBoards.get(player.getUniqueId());
        if (board == null) {
            return;
        }
        Objective objective = board.getObjective(OBJECTIVE_NAME);
        if (objective == null) {
            return;
        }

        List<String> rawLines = plugin.getConfig().getStringList("scoreboard.lines");
        int lineCount = Math.min(rawLines.size(), ENTRIES.length);

        for (int i = 0; i < lineCount; i++) {
            String processed = plugin.getDataManager().replacePlaceholders(player, rawLines.get(i));
            Component component = plugin.getDataManager().colorize(processed);

            Team team = board.getTeam("sb_line_" + i);
            if (team == null) {
                team = board.registerNewTeam("sb_line_" + i);
                team.addEntry(ENTRIES[i]);
            }
            team.prefix(component);
            objective.getScore(ENTRIES[i]).setScore(lineCount - i);
        }

        for (int i = lineCount; i < ENTRIES.length; i++) {
            board.resetScores(ENTRIES[i]);
        }
    }

    private void updateAllTitles() {
        List<String> titles = plugin.getConfig().getStringList("scoreboard.titles");
        if (titles.isEmpty()) {
            return;
        }
        titleIndex = (titleIndex + 1) % titles.size();
        Component title = plugin.getDataManager().colorize(titles.get(titleIndex));

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (disabledPlayers.contains(player.getUniqueId())) {
                continue;
            }
            Scoreboard board = playerBoards.get(player.getUniqueId());
            if (board == null) {
                continue;
            }
            Objective objective = board.getObjective(OBJECTIVE_NAME);
            if (objective != null) {
                objective.displayName(title);
            }
        }
    }

    private Component getCurrentTitleComponent() {
        List<String> titles = plugin.getConfig().getStringList("scoreboard.titles");
        if (titles.isEmpty()) {
            return plugin.getDataManager().colorize("&#FFAA00&lᴍɪɴxsᴍᴘ");
        }
        String title = titles.get(titleIndex % titles.size());
        return plugin.getDataManager().colorize(title);
    }
}
