package com.minxsmp.minxboard;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class LeaderboardGUI implements Listener {

    private static final int INVENTORY_SIZE = 54;
    private static final int ITEMS_PER_PAGE = 21;
    private static final int MAX_PAGES = 5;
    private static final int[] PLAYER_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private static final int SLOT_KILLS = 1;
    private static final int SLOT_BALANCE = 3;
    private static final int SLOT_DEATHS = 5;
    private static final int SLOT_PLAYTIME = 7;
    private static final int SLOT_PREV = 45;
    private static final int SLOT_CLOSE = 49;
    private static final int SLOT_NEXT = 53;

    private final MinxBoardPlugin plugin;

    public LeaderboardGUI(MinxBoardPlugin plugin) {
        this.plugin = plugin;
    }

    public void open(Player player, String category, int page) {
        String cat = normalizeCategory(category);
        int maxPlayers = ITEMS_PER_PAGE * MAX_PAGES;

        List<Map.Entry<String, Double>> topList = plugin.getDataManager().getTopStats(cat, maxPlayers);
        int totalPages = Math.max(1, Math.min(MAX_PAGES, (int) Math.ceil(topList.size() / (double) ITEMS_PER_PAGE)));
        int currentPage = Math.max(1, Math.min(page, totalPages));

        String titleRaw = plugin.getConfig().getString("leaderboard-gui.title", "&#FFAA00&lMinxBoard &#555555» &#FFFFFFLeaderboard");
        LeaderboardHolder holder = new LeaderboardHolder(cat, currentPage, totalPages);
        Inventory inv = Bukkit.createInventory(holder, INVENTORY_SIZE, plugin.getDataManager().colorize(titleRaw));
        holder.setInventory(inv);

        ItemStack filler = createFiller();
        for (int i = 0; i < INVENTORY_SIZE; i++) {
            inv.setItem(i, filler);
        }

        // Category buttons on top row
        inv.setItem(SLOT_KILLS, createCategoryItem(Material.DIAMOND_SWORD, "kills", cat.equals("kills")));
        inv.setItem(SLOT_BALANCE, createCategoryItem(Material.GOLD_INGOT, "balance", cat.equals("balance")));
        inv.setItem(SLOT_DEATHS, createCategoryItem(Material.SKELETON_SKULL, "deaths", cat.equals("deaths")));
        inv.setItem(SLOT_PLAYTIME, createCategoryItem(Material.CLOCK, "playtime", cat.equals("playtime")));

        // Populate player heads for current page
        int startIndex = (currentPage - 1) * ITEMS_PER_PAGE;
        int endIndex = Math.min(topList.size(), startIndex + ITEMS_PER_PAGE);
        DataManager dm = plugin.getDataManager();

        for (int i = startIndex; i < endIndex; i++) {
            Map.Entry<String, Double> entry = topList.get(i);
            int slot = PLAYER_SLOTS[i - startIndex];
            int rank = i + 1;
            String playerName = entry.getKey();
            String formattedValue = dm.formatStatValue(cat, entry.getValue());

            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            if (meta != null) {
                OfflinePlayer offline = Bukkit.getOfflinePlayerIfCached(playerName);
                if (offline != null) {
                    meta.setOwningPlayer(offline);
                }
                String rankColor = switch (rank) {
                    case 1 -> "&#FFD700";
                    case 2 -> "&#C0C0C0";
                    case 3 -> "&#CD7F32";
                    default -> "&#FFAA00";
                };
                meta.displayName(dm.colorize(rankColor + "&l#" + rank + " &#FFFFFF" + playerName));
                List<Component> lore = new ArrayList<>();
                lore.add(dm.colorize("&#555555&m----------------"));
                lore.add(dm.colorize("&#AAAAAAValue: &#FFFFFF" + formattedValue));
                lore.add(dm.colorize("&#AAAAAAStanding: " + rankColor + "Rank #" + rank));
                meta.lore(lore);
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                head.setItemMeta(meta);
            }
            inv.setItem(slot, head);
        }

        // Bottom navigation bar
        if (currentPage > 1) {
            inv.setItem(SLOT_PREV, createNavItem(Material.ARROW, "&#FFAA00« Previous Page",
                    "&#AAAAAAViewing page &#FFFFFF" + currentPage + "&#555555/&#FFFFFF" + totalPages));
        }
        inv.setItem(SLOT_CLOSE, createNavItem(Material.BARRIER, "&#FF5555&lClose", "&#AAAAAAClick to close leaderboard."));
        if (currentPage < totalPages) {
            inv.setItem(SLOT_NEXT, createNavItem(Material.ARROW, "&#FFAA00Next Page »",
                    "&#AAAAAAViewing page &#FFFFFF" + currentPage + "&#555555/&#FFFFFF" + totalPages));
        }

        player.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof LeaderboardHolder holder)) {
            return;
        }
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getInventory())) {
            return;
        }

        int slot = event.getSlot();
        switch (slot) {
            case SLOT_KILLS -> open(player, "kills", 1);
            case SLOT_BALANCE -> open(player, "balance", 1);
            case SLOT_DEATHS -> open(player, "deaths", 1);
            case SLOT_PLAYTIME -> open(player, "playtime", 1);
            case SLOT_PREV -> {
                if (holder.page > 1) {
                    open(player, holder.category, holder.page - 1);
                }
            }
            case SLOT_NEXT -> {
                if (holder.page < holder.totalPages) {
                    open(player, holder.category, holder.page + 1);
                }
            }
            case SLOT_CLOSE -> player.closeInventory();
            default -> {
                // No action
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof LeaderboardHolder) {
            event.setCancelled(true);
        }
    }

    private ItemStack createCategoryItem(Material material, String categoryKey, boolean selected) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            DataManager dm = plugin.getDataManager();
            String displayName = plugin.getConfig().getString(
                    "leaderboard-gui.categories." + categoryKey,
                    "&#FFAA00&lTop " + categoryKey
            );
            meta.displayName(dm.colorize(displayName));
            List<Component> lore = new ArrayList<>();
            lore.add(dm.colorize(selected ? "&#55FF55▶ Currently selected" : "&#AAAAAAClick to view this category."));
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (selected) {
                meta.setEnchantmentGlintOverride(true);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createNavItem(Material material, String name, String loreLine) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            DataManager dm = plugin.getDataManager();
            meta.displayName(dm.colorize(name));
            meta.lore(List.of(dm.colorize(loreLine)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createFiller() {
        ItemStack item = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            item.setItemMeta(meta);
        }
        return item;
    }

    private String normalizeCategory(String category) {
        if (category == null) {
            return "kills";
        }
        return switch (category.toLowerCase(Locale.ROOT)) {
            case "balance", "money" -> "balance";
            case "deaths" -> "deaths";
            case "playtime" -> "playtime";
            default -> "kills";
        };
    }

    private static class LeaderboardHolder implements InventoryHolder {
        private final String category;
        private final int page;
        private final int totalPages;
        private Inventory inventory;

        private LeaderboardHolder(String category, int page, int totalPages) {
            this.category = category;
            this.page = page;
            this.totalPages = totalPages;
        }

        private void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
