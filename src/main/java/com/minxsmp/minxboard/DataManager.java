package com.minxsmp.minxboard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.cacheddata.CachedMetaData;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DataManager {

    private static final Pattern HEX_PATTERN = Pattern.compile("&#([A-Fa-f0-9]{6})");
    private static final Pattern LEGACY_AMP_PATTERN = Pattern.compile("&([0-9a-fk-orA-FK-OR])");
    private static final LegacyComponentSerializer SECTION_SERIALIZER = LegacyComponentSerializer.legacySection();

    private final MinxBoardPlugin plugin;
    private final DecimalFormat moneyFormat;
    private final DecimalFormat intFormat;

    private Economy economy;
    private LuckPerms luckPerms;
    private boolean placeholderApiPresent;
    private boolean griefPreventionPresent;

    public DataManager(MinxBoardPlugin plugin) {
        this.plugin = plugin;
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.US);
        this.moneyFormat = new DecimalFormat("#,##0.##", symbols);
        this.intFormat = new DecimalFormat("#,##0", symbols);
        hookIntegrations();
    }

    public void hookIntegrations() {
        this.economy = null;
        this.luckPerms = null;

        if (Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            try {
                RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
                if (rsp != null) {
                    this.economy = rsp.getProvider();
                }
            } catch (Throwable ignored) {
                this.economy = null;
            }
        }

        if (Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
            try {
                this.luckPerms = LuckPermsProvider.get();
            } catch (Throwable ignored) {
                this.luckPerms = null;
            }
        }

        this.placeholderApiPresent = Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
        this.griefPreventionPresent = Bukkit.getPluginManager().isPluginEnabled("GriefPrevention");
    }

    public String translateToSection(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }

        Matcher hexMatcher = HEX_PATTERN.matcher(input);
        StringBuffer hexBuffer = new StringBuffer();
        while (hexMatcher.find()) {
            String hex = hexMatcher.group(1);
            StringBuilder replacement = new StringBuilder("§x");
            for (char c : hex.toCharArray()) {
                replacement.append('§').append(c);
            }
            hexMatcher.appendReplacement(hexBuffer, Matcher.quoteReplacement(replacement.toString()));
        }
        hexMatcher.appendTail(hexBuffer);

        Matcher ampMatcher = LEGACY_AMP_PATTERN.matcher(hexBuffer.toString());
        StringBuffer finalBuffer = new StringBuffer();
        while (ampMatcher.find()) {
            ampMatcher.appendReplacement(finalBuffer, "§" + ampMatcher.group(1).toLowerCase(Locale.ROOT));
        }
        ampMatcher.appendTail(finalBuffer);

        return finalBuffer.toString();
    }

    public Component colorize(String input) {
        if (input == null || input.isEmpty()) {
            return Component.empty();
        }
        return SECTION_SERIALIZER.deserialize(translateToSection(input));
    }

    public double getBalance(OfflinePlayer player) {
        if (economy == null || player == null) {
            return 0.0;
        }
        try {
            return Math.max(0.0, economy.getBalance(player));
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    public int getKills(OfflinePlayer player) {
        if (player == null) {
            return 0;
        }
        try {
            return Math.max(0, player.getStatistic(Statistic.PLAYER_KILLS));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public int getDeaths(OfflinePlayer player) {
        if (player == null) {
            return 0;
        }
        try {
            return Math.max(0, player.getStatistic(Statistic.DEATHS));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public long getPlaytimeMinutes(OfflinePlayer player) {
        if (player == null) {
            return 0L;
        }
        try {
            int ticks = player.getStatistic(Statistic.PLAY_ONE_MINUTE);
            return Math.max(0L, ticks / 1200L);
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public String formatBalance(double balance) {
        return moneyFormat.format(balance);
    }

    public String formatPlaytime(long minutes) {
        if (minutes < 0) {
            minutes = 0;
        }
        long days = minutes / 1440L;
        long hours = (minutes % 1440L) / 60L;
        long mins = minutes % 60L;

        if (days > 0) {
            return days + "d " + hours + "h";
        }
        if (hours > 0) {
            return hours + "h " + mins + "m";
        }
        return mins + "m";
    }

    public String formatStatValue(String type, double value) {
        if (type == null) {
            return moneyFormat.format(value);
        }
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "kills", "topkills", "deaths", "topdeaths" -> intFormat.format(Math.round(value));
            case "balance", "topbalance", "money" -> "$" + moneyFormat.format(value);
            case "playtime", "topplaytime" -> formatPlaytime((long) value);
            default -> moneyFormat.format(value);
        };
    }

    public String getRankName(Player player) {
        if (luckPerms == null || player == null) {
            return "Default";
        }
        try {
            User user = luckPerms.getUserManager().getUser(player.getUniqueId());
            if (user == null) {
                return "Default";
            }
            String groupName = user.getPrimaryGroup();
            Group group = luckPerms.getGroupManager().getGroup(groupName);
            if (group != null && group.getDisplayName() != null && !group.getDisplayName().isEmpty()) {
                return group.getDisplayName();
            }
            if (groupName != null && !groupName.isEmpty()) {
                return Character.toUpperCase(groupName.charAt(0)) + groupName.substring(1);
            }
        } catch (Throwable ignored) {
            // Ignore missing LuckPerms state
        }
        return "Default";
    }

    public String getRankPrefix(Player player) {
        if (luckPerms == null || player == null) {
            return "";
        }
        try {
            User user = luckPerms.getUserManager().getUser(player.getUniqueId());
            if (user == null) {
                return "";
            }
            CachedMetaData meta = user.getCachedData().getMetaData();
            String prefix = meta.getPrefix();
            return prefix != null ? prefix : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    public int getRankWeight(Player player) {
        if (luckPerms == null || player == null) {
            return 0;
        }
        try {
            User user = luckPerms.getUserManager().getUser(player.getUniqueId());
            if (user == null) {
                return 0;
            }
            String groupName = user.getPrimaryGroup();
            Group group = luckPerms.getGroupManager().getGroup(groupName);
            if (group != null) {
                OptionalInt weight = group.getWeight();
                if (weight.isPresent()) {
                    return weight.getAsInt();
                }
            }
        } catch (Throwable ignored) {
            // Ignore missing LuckPerms state
        }
        return 0;
    }

    public String getPingColor(int ping) {
        int goodThreshold = plugin.getConfig().getInt("tab.ping-colors.good-threshold", 80);
        int mediumThreshold = plugin.getConfig().getInt("tab.ping-colors.medium-threshold", 150);
        if (ping <= goodThreshold) {
            return plugin.getConfig().getString("tab.ping-colors.good", "&#55FF55");
        }
        if (ping <= mediumThreshold) {
            return plugin.getConfig().getString("tab.ping-colors.medium", "&#FFAA00");
        }
        return plugin.getConfig().getString("tab.ping-colors.high", "&#FF5555");
    }

    public String replacePlaceholders(Player player, String text) {
        if (text == null) {
            return "";
        }

        String serverIp = plugin.getConfig().getString("server-ip", "play.minxsmp.net");
        String result = text
                .replace("%server_ip%", serverIp)
                .replace("%online%", String.valueOf(Bukkit.getOnlinePlayers().size()))
                .replace("%max_players%", String.valueOf(Bukkit.getMaxPlayers()));

        if (player != null) {
            int ping = Math.max(0, player.getPing());
            String rankPrefix = getRankPrefix(player);
            String rankName = getRankName(player);
            String rankDisplay = rankPrefix.isEmpty() ? rankName : rankPrefix;

            ClaimInfo claimInfo = getClaimInfo(player);

            result = result
                    .replace("%player%", player.getName())
                    .replace("%rank%", rankDisplay)
                    .replace("%rank_name%", rankName)
                    .replace("%rank_prefix%", rankPrefix)
                    .replace("%money%", formatBalance(getBalance(player)))
                    .replace("%kills%", intFormat.format(getKills(player)))
                    .replace("%deaths%", intFormat.format(getDeaths(player)))
                    .replace("%playtime%", formatPlaytime(getPlaytimeMinutes(player)))
                    .replace("%ping%", String.valueOf(ping))
                    .replace("%ping_color%", getPingColor(ping))
                    .replace("%claim_name%", claimInfo.claimName)
                    .replace("%claim_owner%", claimInfo.ownerName)
                    .replace("%claim_blocks%", claimInfo.claimBlocks);

            if (placeholderApiPresent) {
                result = applyPlaceholderApi(player, result);
            }
        }

        return result;
    }

    private String applyPlaceholderApi(Player player, String text) {
        try {
            Class<?> papiClass = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
            Method setPlaceholders = papiClass.getMethod("setPlaceholders", Player.class, String.class);
            Object output = setPlaceholders.invoke(null, player, text);
            return output instanceof String str ? str : text;
        } catch (Throwable ignored) {
            return text;
        }
    }

    private ClaimInfo getClaimInfo(Player player) {
        String unclaimedText = plugin.getConfig().getString("scoreboard.unclaimed-text", "Unclaimed");
        String noOwnerText = plugin.getConfig().getString("scoreboard.no-owner-text", "None");

        if (!griefPreventionPresent || player == null) {
            return new ClaimInfo(unclaimedText, noOwnerText, "0");
        }

        try {
            Class<?> gpClass = Class.forName("me.ryanhamshire.GriefPrevention.GriefPrevention");
            Object gpInstance = gpClass.getField("instance").get(null);
            if (gpInstance == null) {
                return new ClaimInfo(unclaimedText, noOwnerText, "0");
            }
            Object dataStore = gpClass.getField("dataStore").get(gpInstance);
            if (dataStore == null) {
                return new ClaimInfo(unclaimedText, noOwnerText, "0");
            }

            String claimBlocks = "0";
            try {
                Method getPlayerData = dataStore.getClass().getMethod("getPlayerData", UUID.class);
                Object playerData = getPlayerData.invoke(dataStore, player.getUniqueId());
                if (playerData != null) {
                    Method getRemaining = playerData.getClass().getMethod("getRemainingClaimBlocks");
                    Object remaining = getRemaining.invoke(playerData);
                    if (remaining instanceof Number n) {
                        claimBlocks = intFormat.format(n.intValue());
                    }
                }
            } catch (Throwable ignored) {
                claimBlocks = "0";
            }

            Class<?> claimClass = Class.forName("me.ryanhamshire.GriefPrevention.Claim");
            Method getClaimAt = dataStore.getClass().getMethod("getClaimAt", Location.class, boolean.class, claimClass);
            Object claim = getClaimAt.invoke(dataStore, player.getLocation(), true, null);

            if (claim == null) {
                return new ClaimInfo(unclaimedText, noOwnerText, claimBlocks);
            }

            Method getOwnerName = claim.getClass().getMethod("getOwnerName");
            Object ownerObj = getOwnerName.invoke(claim);
            String ownerName = ownerObj instanceof String str && !str.isEmpty() ? str : noOwnerText;
            String claimName = ownerName + "'s Claim";

            return new ClaimInfo(claimName, ownerName, claimBlocks);
        } catch (Throwable ignored) {
            return new ClaimInfo(unclaimedText, noOwnerText, "0");
        }
    }

    public List<Map.Entry<String, Double>> getTopStats(String type, int limit) {
        String normalized = type == null ? "kills" : type.toLowerCase(Locale.ROOT);
        Map<UUID, OfflinePlayer> players = new LinkedHashMap<>();

        for (Player online : Bukkit.getOnlinePlayers()) {
            players.put(online.getUniqueId(), online);
        }
        for (OfflinePlayer offline : Bukkit.getOfflinePlayers()) {
            if (offline != null && offline.getUniqueId() != null) {
                players.putIfAbsent(offline.getUniqueId(), offline);
            }
        }

        List<Map.Entry<String, Double>> entries = new ArrayList<>();
        for (OfflinePlayer op : players.values()) {
            String name = op.getName();
            if (name == null || name.isBlank()) {
                continue;
            }
            double value = switch (normalized) {
                case "kills", "topkills" -> getKills(op);
                case "balance", "topbalance", "money" -> getBalance(op);
                case "deaths", "topdeaths" -> getDeaths(op);
                case "playtime", "topplaytime" -> getPlaytimeMinutes(op);
                default -> getKills(op);
            };
            entries.add(new AbstractMap.SimpleEntry<>(name, value));
        }

        entries.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));

        if (limit > 0 && entries.size() > limit) {
            return new ArrayList<>(entries.subList(0, limit));
        }
        return entries;
    }

    public boolean hasEconomy() {
        return economy != null;
    }

    public boolean hasLuckPerms() {
        return luckPerms != null;
    }

    private record ClaimInfo(String claimName, String ownerName, String claimBlocks) {
    }
}
