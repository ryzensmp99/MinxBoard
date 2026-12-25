package com.minxsmp.minxboard;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public class TabManager {

    private static final String SORT_TEAM_PREFIX = "mb_";

    private final MinxBoardPlugin plugin;
    private final Set<UUID> disabledPlayers = new HashSet<>();
    private BukkitTask updateTask;

    public TabManager(MinxBoardPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stop();
        if (!plugin.getConfig().getBoolean("tab.enabled", true)) {
            return;
        }
        long interval = Math.max(1L, plugin.getConfig().getLong("tab.update-interval-ticks", 20L));
        this.updateTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateAll, 1L, interval);
    }

    public void stop() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
    }

    public void reload() {
        stop();
        boolean enabled = plugin.getConfig().getBoolean("tab.enabled", true);
        if (!enabled) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                clearTab(player);
            }
            return;
        }
        start();
        updateAll();
    }

    public boolean toggleTab(Player player) {
        UUID uuid = player.getUniqueId();
        if (disabledPlayers.contains(uuid)) {
            disabledPlayers.remove(uuid);
            updatePlayer(player);
            return true;
        } else {
            disabledPlayers.add(uuid);
            clearTab(player);
            return false;
        }
    }

    public void clearTab(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        player.sendPlayerListHeaderAndFooter(Component.empty(), Component.empty());
        player.playerListName(Component.text(player.getName()));
    }

    public void removePlayer(Player player) {
        if (player == null) {
            return;
        }
        String playerName = player.getName();
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.equals(player)) {
                continue;
            }
            Scoreboard board = viewer.getScoreboard();
            removeEntryFromSortingTeams(board, playerName);
        }
    }

    public void updateAll() {
        if (!plugin.getConfig().getBoolean("tab.enabled", true)) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            updatePlayer(player);
        }
        updateAllSorting();
    }

    public void updatePlayer(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (!plugin.getConfig().getBoolean("tab.enabled", true)) {
            return;
        }
        if (disabledPlayers.contains(player.getUniqueId())) {
            return;
        }

        DataManager dm = plugin.getDataManager();

        List<String> headerLines = plugin.getConfig().getStringList("tab.header");
        List<String> footerLines = plugin.getConfig().getStringList("tab.footer");

        Component header = buildMultiLineComponent(player, headerLines);
        Component footer = buildMultiLineComponent(player, footerLines);
        player.sendPlayerListHeaderAndFooter(header, footer);

        String format = plugin.getConfig().getString("tab.player-format", "%rank_prefix% &#FFFFFF%player% %ping_color%%ping%ms");
        String replaced = dm.replacePlaceholders(player, format);
        player.playerListName(dm.colorize(replaced));
    }

    public void updateAllSorting() {
        if (!plugin.getConfig().getBoolean("tab.enabled", true)) {
            return;
        }

        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        for (Player viewer : online) {
            Scoreboard board = viewer.getScoreboard();
            for (Player target : online) {
                applySortingTeam(board, target);
            }
        }
    }

    private void applySortingTeam(Scoreboard board, Player target) {
        if (board == null || target == null) {
            return;
        }

        String teamName = buildSortingTeamName(target);
        String entry = target.getName();

        Team currentTeam = board.getEntryTeam(entry);
        if (currentTeam != null && currentTeam.getName().equals(teamName)) {
            return;
        }

        if (currentTeam != null && currentTeam.getName().startsWith(SORT_TEAM_PREFIX)) {
            currentTeam.removeEntry(entry);
            if (currentTeam.getEntries().isEmpty()) {
                currentTeam.unregister();
            }
        }

        Team team = board.getTeam(teamName);
        if (team == null) {
            team = board.registerNewTeam(teamName);
        }
        if (!team.hasEntry(entry)) {
            team.addEntry(entry);
        }
    }

    private void removeEntryFromSortingTeams(Scoreboard board, String entry) {
        if (board == null || entry == null) {
            return;
        }
        Team team = board.getEntryTeam(entry);
        if (team != null && team.getName().startsWith(SORT_TEAM_PREFIX)) {
            team.removeEntry(entry);
            if (team.getEntries().isEmpty()) {
                team.unregister();
            }
        }
    }

    private String buildSortingTeamName(Player player) {
        int weight = plugin.getDataManager().getRankWeight(player);
        int clampedWeight = Math.max(0, Math.min(9999, weight));
        int invertedWeight = 9999 - clampedWeight;
        String raw = String.format(Locale.ROOT, "mb_%04d_%s", invertedWeight, player.getName());
        return raw.length() > 16 ? raw.substring(0, 16) : raw;
    }

    private Component buildMultiLineComponent(Player player, List<String> lines) {
        Component result = Component.empty();
        DataManager dm = plugin.getDataManager();
        for (int i = 0; i < lines.size(); i++) {
            String replaced = dm.replacePlaceholders(player, lines.get(i));
            result = result.append(dm.colorize(replaced));
            if (i < lines.size() - 1) {
                result = result.append(Component.newline());
            }
        }
        return result;
    }
}
