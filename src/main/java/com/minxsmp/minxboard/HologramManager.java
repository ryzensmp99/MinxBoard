package com.minxsmp.minxboard;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class HologramManager {

    public static final Set<String> VALID_TYPES = Set.of(
            "spawn", "topkills", "topbalance", "topdeaths", "topplaytime"
    );

    private final MinxBoardPlugin plugin;
    private final File file;
    private final Map<String, HologramData> holograms = new LinkedHashMap<>();
    private BukkitTask updateTask;

    public HologramManager(MinxBoardPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "holograms.yml");
    }

    public void loadAndStart() {
        load();
        startTask();
        updateAll();
    }

    public void startTask() {
        stop();
        long interval = Math.max(20L, plugin.getConfig().getLong("holograms.update-interval-ticks", 100L));
        this.updateTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateAll, 20L, interval);
    }

    public void stop() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
    }

    public void reload() {
        stop();
        load();
        startTask();
        updateAll();
    }

    public void load() {
        holograms.clear();
        if (!file.exists()) {
            return;
        }
        FileConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = cfg.getConfigurationSection("holograms");
        if (section == null) {
            return;
        }

        for (String id : section.getKeys(false)) {
            ConfigurationSection h = section.getConfigurationSection(id);
            if (h == null) {
                continue;
            }
            String type = h.getString("type", "spawn").toLowerCase(Locale.ROOT);
            String uuidStr = h.getString("entity-uuid");
            UUID uuid = null;
            if (uuidStr != null && !uuidStr.isBlank()) {
                try {
                    uuid = UUID.fromString(uuidStr);
                } catch (IllegalArgumentException ignored) {
                    uuid = null;
                }
            }
            String worldName = h.getString("world", "world");
            double x = h.getDouble("x");
            double y = h.getDouble("y");
            double z = h.getDouble("z");
            float yaw = (float) h.getDouble("yaw", 0.0);
            float pitch = (float) h.getDouble("pitch", 0.0);

            holograms.put(id, new HologramData(id, type, uuid, worldName, x, y, z, yaw, pitch));
        }
    }

    public void save() {
        FileConfiguration cfg = new YamlConfiguration();
        for (HologramData data : holograms.values()) {
            String path = "holograms." + data.id + ".";
            cfg.set(path + "type", data.type);
            cfg.set(path + "entity-uuid", data.entityUuid != null ? data.entityUuid.toString() : "");
            cfg.set(path + "world", data.worldName);
            cfg.set(path + "x", data.x);
            cfg.set(path + "y", data.y);
            cfg.set(path + "z", data.z);
            cfg.set(path + "yaw", data.yaw);
            cfg.set(path + "pitch", data.pitch);
        }

        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            cfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save holograms.yml: " + e.getMessage());
        }
    }

    public String createHologram(String type, Location playerLocation) {
        String normalized = type.toLowerCase(Locale.ROOT);
        String id = generateId(normalized);
        Location spawnLoc = playerLocation.clone().add(0.0, 1.5, 0.0);

        TextDisplay display = spawnDisplay(spawnLoc, buildHologramText(normalized));
        HologramData data = new HologramData(
                id,
                normalized,
                display != null ? display.getUniqueId() : null,
                spawnLoc.getWorld() != null ? spawnLoc.getWorld().getName() : "world",
                spawnLoc.getX(),
                spawnLoc.getY(),
                spawnLoc.getZ(),
                spawnLoc.getYaw(),
                spawnLoc.getPitch()
        );
        holograms.put(id, data);
        save();
        return id;
    }

    public String removeNearest(Location location, double maxDistance) {
        HologramData nearest = findNearest(location, maxDistance);
        if (nearest == null) {
            return null;
        }

        if (nearest.entityUuid != null) {
            Entity entity = Bukkit.getEntity(nearest.entityUuid);
            if (entity != null) {
                entity.remove();
            }
        }
        holograms.remove(nearest.id);
        save();
        return nearest.id;
    }

    public String moveNearest(Location newPlayerLocation, double maxDistance) {
        HologramData nearest = findNearest(newPlayerLocation, maxDistance);
        if (nearest == null) {
            return null;
        }

        Location targetLoc = newPlayerLocation.clone().add(0.0, 1.5, 0.0);
        nearest.worldName = targetLoc.getWorld() != null ? targetLoc.getWorld().getName() : nearest.worldName;
        nearest.x = targetLoc.getX();
        nearest.y = targetLoc.getY();
        nearest.z = targetLoc.getZ();
        nearest.yaw = targetLoc.getYaw();
        nearest.pitch = targetLoc.getPitch();

        Entity entity = nearest.entityUuid != null ? Bukkit.getEntity(nearest.entityUuid) : null;
        if (entity instanceof TextDisplay display && !display.isDead()) {
            display.teleport(targetLoc);
            display.text(buildHologramText(nearest.type));
        } else {
            TextDisplay respawned = spawnDisplay(targetLoc, buildHologramText(nearest.type));
            nearest.entityUuid = respawned != null ? respawned.getUniqueId() : null;
        }

        save();
        return nearest.id;
    }

    public void updateAll() {
        boolean dirty = false;
        for (HologramData data : holograms.values()) {
            Location loc = data.getLocation();
            if (loc == null || loc.getWorld() == null) {
                continue;
            }

            int chunkX = loc.getBlockX() >> 4;
            int chunkZ = loc.getBlockZ() >> 4;
            if (!loc.getWorld().isChunkLoaded(chunkX, chunkZ)) {
                continue;
            }

            Component content = buildHologramText(data.type);
            Entity entity = data.entityUuid != null ? Bukkit.getEntity(data.entityUuid) : null;

            if (entity instanceof TextDisplay display && !display.isDead()) {
                display.text(content);
            } else {
                TextDisplay respawned = spawnDisplay(loc, content);
                if (respawned != null) {
                    data.entityUuid = respawned.getUniqueId();
                    dirty = true;
                }
            }
        }
        if (dirty) {
            save();
        }
    }

    private TextDisplay spawnDisplay(Location location, Component text) {
        World world = location.getWorld();
        if (world == null) {
            return null;
        }
        return world.spawn(location, TextDisplay.class, display -> {
            display.setBillboard(Display.Billboard.CENTER);
            display.setAlignment(TextDisplay.TextAlignment.CENTER);
            display.setShadowed(true);
            display.setBackgroundColor(Color.fromARGB(120, 0, 0, 0));
            display.setPersistent(true);
            display.text(text);
        });
    }

    private Component buildHologramText(String type) {
        DataManager dm = plugin.getDataManager();
        String normalized = type.toLowerCase(Locale.ROOT);

        if (normalized.equals("spawn")) {
            List<String> lines = plugin.getConfig().getStringList("holograms.templates.spawn.lines");
            Component component = Component.empty();
            for (int i = 0; i < lines.size(); i++) {
                String replaced = dm.replacePlaceholders(null, lines.get(i));
                component = component.append(dm.colorize(replaced));
                if (i < lines.size() - 1) {
                    component = component.append(Component.newline());
                }
            }
            return component;
        }

        int limit = Math.max(1, plugin.getConfig().getInt("holograms.top-limit", 10));
        String basePath = "holograms.templates." + normalized + ".";
        String title = plugin.getConfig().getString(basePath + "title", "&#FFAA00&lTOP " + normalized.toUpperCase(Locale.ROOT));
        String lineFormat = plugin.getConfig().getString(basePath + "line-format", "&#FFAA00#%rank% &#FFFFFF%player% &#555555- &#FFFFFF%value%");
        String emptyLine = plugin.getConfig().getString(basePath + "empty-line", "&#777777No data yet");
        String footer = plugin.getConfig().getString(basePath + "footer", "");

        List<Map.Entry<String, Double>> top = plugin.getDataManager().getTopStats(type, limit);

        List<String> lines = new ArrayList<>();
        lines.add(title);
        lines.add("&#555555&m--------------------");

        if (top.isEmpty()) {
            lines.add(emptyLine);
        } else {
            for (int i = 0; i < top.size(); i++) {
                Map.Entry<String, Double> entry = top.get(i);
                String formattedValue = dm.formatStatValue(type, entry.getValue());
                lines.add(lineFormat
                        .replace("%rank%", String.valueOf(i + 1))
                        .replace("%player%", entry.getKey())
                        .replace("%value%", formattedValue));
            }
        }

        if (!footer.isEmpty()) {
            lines.add("&#555555&m--------------------");
            lines.add(footer);
        }

        Component result = Component.empty();
        for (int i = 0; i < lines.size(); i++) {
            result = result.append(dm.colorize(dm.replacePlaceholders(null, lines.get(i))));
            if (i < lines.size() - 1) {
                result = result.append(Component.newline());
            }
        }
        return result;
    }

    private HologramData findNearest(Location location, double maxDistance) {
        if (location == null || location.getWorld() == null) {
            return null;
        }
        double maxDistSq = maxDistance * maxDistance;
        return holograms.values().stream()
                .filter(d -> d.worldName.equals(location.getWorld().getName()))
                .filter(d -> {
                    Location loc = d.getLocation();
                    return loc != null && loc.distanceSquared(location) <= maxDistSq;
                })
                .min(Comparator.comparingDouble(d -> d.getLocation().distanceSquared(location)))
                .orElse(null);
    }

    private String generateId(String type) {
        int index = 1;
        while (holograms.containsKey(type + "_" + index)) {
            index++;
        }
        return type + "_" + index;
    }

    public List<HologramData> getHolograms() {
        return new ArrayList<>(holograms.values());
    }

    public static class HologramData {
        public final String id;
        public final String type;
        public UUID entityUuid;
        public String worldName;
        public double x;
        public double y;
        public double z;
        public float yaw;
        public float pitch;

        public HologramData(String id, String type, UUID entityUuid, String worldName, double x, double y, double z, float yaw, float pitch) {
            this.id = id;
            this.type = type;
            this.entityUuid = entityUuid;
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
        }

        public Location getLocation() {
            World world = Bukkit.getWorld(worldName);
            if (world == null) {
                return null;
            }
            return new Location(world, x, y, z, yaw, pitch);
        }
    }
}
