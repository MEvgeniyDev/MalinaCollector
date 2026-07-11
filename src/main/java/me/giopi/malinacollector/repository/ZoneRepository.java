package me.giopi.malinacollector.repository;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import me.giopi.malinacollector.config.PluginConfig;
import me.giopi.malinacollector.model.CollectorZone;
import me.giopi.malinacollector.model.RegionBox;
import me.giopi.malinacollector.model.ZoneFilterMode;
import me.giopi.malinacollector.model.ZoneMode;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public final class ZoneRepository {
    private static final byte[] UTF8_BOM = new byte[]{-17, -69, -65};

    private final JavaPlugin plugin;
    private final File zonesDirectory;

    public ZoneRepository(JavaPlugin plugin) {
        this.plugin = plugin;
        this.zonesDirectory = new File(plugin.getDataFolder(), "zones");
    }

    public Map<String, CollectorZone> loadZones(PluginConfig config) throws IOException {
        this.ensureDirectory();
        Map<String, CollectorZone> zones = new LinkedHashMap<String, CollectorZone>();
        File[] files = this.zonesDirectory.listFiles(new java.io.FilenameFilter() {
            @Override
            public boolean accept(File dir, String name) {
                return name.toLowerCase(Locale.ROOT).endsWith(".yml");
            }
        });
        if (files == null) {
            return zones;
        }
        for (File file : files) {
            try {
                CollectorZone zone = this.loadZone(file, config);
                if (zone != null) {
                    zones.put(zone.id(), zone);
                }
            } catch (Exception ex) {
                this.plugin.getLogger().warning("Skipping invalid zone file " + file.getName() + ": " + ex.getMessage());
            }
        }
        return zones;
    }

    private CollectorZone loadZone(File file, PluginConfig config) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file);
        ConfigurationSection zoneSection = yaml.getConfigurationSection("zone");
        if (zoneSection == null) {
            this.plugin.getLogger().warning("Пропуск файла зоны без секции 'zone': " + file.getName());
            return null;
        }

        String id = zoneSection.getString("id", file.getName().replace(".yml", ""));
        String displayName = zoneSection.getString("display-name", id);
        ZoneMode mode = parseMode(zoneSection.getString("mode"), ZoneMode.GLOBAL);
        PluginConfig.ZoneDefaults defaults = config.zoneDefaultsFor(mode);
        boolean enabled = zoneSection.getBoolean("enabled", defaults.zoneEnabled());

        ConfigurationSection regionSection = zoneSection.getConfigurationSection("region");
        if (regionSection == null) {
            this.plugin.getLogger().warning("Пропуск зоны '" + id + "': отсутствует region");
            return null;
        }
        String world = regionSection.getString("world", "");
        ConfigurationSection pos1 = regionSection.getConfigurationSection("pos1");
        ConfigurationSection pos2 = regionSection.getConfigurationSection("pos2");
        if (isBlank(world) || pos1 == null || pos2 == null) {
            this.plugin.getLogger().warning("Пропуск зоны '" + id + "': отсутствуют world/pos1/pos2");
            return null;
        }
        RegionBox region = this.createRegion(world,
                pos1.getInt("x"), pos1.getInt("y"), pos1.getInt("z"),
                pos2.getInt("x"), pos2.getInt("y"), pos2.getInt("z"));

        ConfigurationSection filterSection = zoneSection.getConfigurationSection("filter");
        ZoneFilterMode filterMode = parseFilterMode(filterSection == null ? null : filterSection.getString("mode"), defaults.filterMode());
        Set<Material> filterMaterials = this.parseMaterials(
                filterSection == null ? Collections.<String>emptyList() : filterSection.getStringList("materials"),
                "zones/" + file.getName() + ":zone.filter.materials");

        ConfigurationSection progress = zoneSection.getConfigurationSection("progress");
        boolean useStages = progress == null
                ? defaults.progressSettings().useStages()
                : progress.getBoolean("use-stages", defaults.progressSettings().useStages());
        CollectorZone.ProgressSettings progressSettings = new CollectorZone.ProgressSettings(
                Math.max(1L, getLong(progress, "initial-goal", defaults.progressSettings().initialGoal())),
                Math.max(0L, getLong(progress, "goal-increment", defaults.progressSettings().goalIncrement())),
                Math.max(0L, getLong(progress, "milestone-interval", defaults.progressSettings().milestoneInterval())),
                Math.max(0L, getLong(progress, "expansion", defaults.progressSettings().expansion())),
                useStages);

        ConfigurationSection events = zoneSection.getConfigurationSection("events");
        ConfigurationSection legacyActions = zoneSection.getConfigurationSection("actions");
        CollectorZone.EventSettings eventSettings = new CollectorZone.EventSettings(
                this.parseEvent(events == null ? null : events.getConfigurationSection("collect"), defaults.eventSettings().collect()),
                this.parseEvent(events == null ? null : events.getConfigurationSection("milestone"),
                        this.withLegacyConsoleCommands(defaults.eventSettings().milestone(), legacyActions == null ? Collections.<String>emptyList() : legacyActions.getStringList("on-milestone"))),
                this.parseEvent(events == null ? null : events.getConfigurationSection("stage-complete"),
                        this.withLegacyConsoleCommands(defaults.eventSettings().stageComplete(), legacyActions == null ? Collections.<String>emptyList() : legacyActions.getStringList("on-stage-complete"))),
                this.parseEvent(events == null ? null : events.getConfigurationSection("player-stage-complete"), defaults.eventSettings().playerStageComplete()));

        ConfigurationSection hologram = zoneSection.getConfigurationSection("hologram");
        boolean hologramEnabled = hologram == null ? defaults.hologramEnabled() : hologram.getBoolean("enabled", defaults.hologramEnabled());
        int hologramTicks = hologram == null ? defaults.hologramUpdateTicks() : Math.max(1, hologram.getInt("update-ticks", defaults.hologramUpdateTicks()));
        int lineWidth = hologram == null ? defaults.hologramLineWidth() : Math.max(64, hologram.getInt("line-width", defaults.hologramLineWidth()));
        List<String> lines = hologram == null ? defaults.hologramLines() : withFallback(hologram.getStringList("lines"), defaults.hologramLines());
        ConfigurationSection location = hologram == null ? null : hologram.getConfigurationSection("location");
        String hologramWorld = location == null ? region.world() : location.getString("world", region.world());
        double hologramX = location == null ? region.centerX() : location.getDouble("x", region.centerX());
        double hologramY = location == null ? region.centerY() + defaults.hologramYOffset() : location.getDouble("y", region.centerY() + defaults.hologramYOffset());
        double hologramZ = location == null ? region.centerZ() : location.getDouble("z", region.centerZ());
        CollectorZone.ZoneHologramSettings hologramSettings = new CollectorZone.ZoneHologramSettings(
                hologramEnabled, hologramTicks, lineWidth, hologramWorld, hologramX, hologramY, hologramZ, lines);

        return new CollectorZone(id, displayName, enabled, mode, region, filterMode, filterMaterials,
                progressSettings, eventSettings, hologramSettings);
    }

    public void saveZone(CollectorZone zone) throws IOException {
        this.ensureDirectory();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().header("Конфиг зоны MalinaCollector\nФайл: zones/" + zone.id() + ".yml");

        yaml.set("zone.id", zone.id());
        yaml.set("zone.display-name", zone.displayName());
        yaml.set("zone.enabled", zone.enabled());
        yaml.set("zone.mode", zone.mode().name());

        int pos1X = (int) Math.floor(zone.region().minX());
        int pos1Y = (int) Math.floor(zone.region().minY());
        int pos1Z = (int) Math.floor(zone.region().minZ());
        int pos2X = (int) Math.floor(zone.region().maxX() - 1.0D);
        int pos2Y = (int) Math.floor(zone.region().maxY() - 1.0D);
        int pos2Z = (int) Math.floor(zone.region().maxZ() - 1.0D);

        yaml.set("zone.region.world", zone.region().world());
        yaml.set("zone.region.pos1.x", pos1X);
        yaml.set("zone.region.pos1.y", pos1Y);
        yaml.set("zone.region.pos1.z", pos1Z);
        yaml.set("zone.region.pos2.x", pos2X);
        yaml.set("zone.region.pos2.y", pos2Y);
        yaml.set("zone.region.pos2.z", pos2Z);

        yaml.set("zone.filter.mode", zone.filterMode().name());
        List<String> materialNames = new ArrayList<String>();
        for (Material material : zone.filterMaterials()) {
            materialNames.add(material.name());
        }
        Collections.sort(materialNames);
        yaml.set("zone.filter.materials", materialNames);

        yaml.set("zone.progress.use-stages", zone.progressSettings().useStages());
        yaml.set("zone.progress.initial-goal", zone.progressSettings().initialGoal());
        yaml.set("zone.progress.goal-increment", zone.progressSettings().goalIncrement());
        yaml.set("zone.progress.milestone-interval", zone.progressSettings().milestoneInterval());
        yaml.set("zone.progress.expansion", zone.progressSettings().expansion());

        this.writeEvent(yaml, "zone.events.collect", zone.events().collect());
        this.writeEvent(yaml, "zone.events.milestone", zone.events().milestone());
        this.writeEvent(yaml, "zone.events.stage-complete", zone.events().stageComplete());
        this.writeEvent(yaml, "zone.events.player-stage-complete", zone.events().playerStageComplete());

        yaml.set("zone.hologram.enabled", zone.hologramSettings().enabled());
        yaml.set("zone.hologram.update-ticks", zone.hologramSettings().updateTicks());
        yaml.set("zone.hologram.line-width", zone.hologramSettings().lineWidth());
        yaml.set("zone.hologram.location.world", zone.hologramSettings().world());
        yaml.set("zone.hologram.location.x", zone.hologramSettings().x());
        yaml.set("zone.hologram.location.y", zone.hologramSettings().y());
        yaml.set("zone.hologram.location.z", zone.hologramSettings().z());
        yaml.set("zone.hologram.lines", zone.hologramSettings().lines());

        File file = this.fileForZone(zone.id());
        yaml.save(file);
        this.ensureUtf8Bom(file);
    }

    public boolean deleteZone(String zoneId) {
        File file = this.fileForZone(zoneId);
        return !file.exists() || file.delete();
    }

    public File fileForZone(String zoneId) {
        return new File(this.zonesDirectory, zoneId + ".yml");
    }

    public File zonesDirectory() {
        return this.zonesDirectory;
    }

    private void ensureDirectory() {
        if (!this.zonesDirectory.exists() && !this.zonesDirectory.mkdirs()) {
            this.plugin.getLogger().warning("Не удалось создать директорию зон: " + this.zonesDirectory.getAbsolutePath());
        }
    }

    private void ensureUtf8Bom(File file) {
        try {
            byte[] bytes = Files.readAllBytes(file.toPath());
            if (bytes.length >= 3 && bytes[0] == UTF8_BOM[0] && bytes[1] == UTF8_BOM[1] && bytes[2] == UTF8_BOM[2]) {
                return;
            }
            byte[] withBom = new byte[UTF8_BOM.length + bytes.length];
            System.arraycopy(UTF8_BOM, 0, withBom, 0, UTF8_BOM.length);
            System.arraycopy(bytes, 0, withBom, UTF8_BOM.length, bytes.length);
            Files.write(file.toPath(), withBom, new OpenOption[0]);
        } catch (IOException ex) {
            this.plugin.getLogger().warning("Не удалось добавить UTF-8 BOM в " + file.getName() + ": " + ex.getMessage());
        }
    }

    private Set<Material> parseMaterials(List<String> rawValues, String source) {
        Set<Material> materials = new LinkedHashSet<Material>();
        if (rawValues == null) {
            return Collections.emptySet();
        }
        for (String raw : rawValues) {
            if (isBlank(raw)) {
                continue;
            }
            try {
                materials.add(Material.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
                this.plugin.getLogger().warning("Unknown material in " + source + ": " + raw);
            }
        }
        return Collections.unmodifiableSet(materials);
    }

    private CollectorZone.ZoneEventSettings withLegacyConsoleCommands(CollectorZone.ZoneEventSettings defaults, List<String> legacyCommands) {
        if (legacyCommands == null || legacyCommands.isEmpty()) {
            return defaults;
        }
        return new CollectorZone.ZoneEventSettings(true, defaults.broadcast(), legacyCommands,
                defaults.playerCommands(), defaults.playerMessage());
    }

    private CollectorZone.ZoneEventSettings parseEvent(ConfigurationSection section, CollectorZone.ZoneEventSettings defaults) {
        if (section == null) {
            return defaults;
        }
        ConfigurationSection broadcast = section.getConfigurationSection("broadcast");
        CollectorZone.BroadcastSettings broadcastSettings = new CollectorZone.BroadcastSettings(
                broadcast == null ? defaults.broadcast().enabled() : broadcast.getBoolean("enabled", defaults.broadcast().enabled()),
                broadcast == null ? defaults.broadcast().message() : broadcast.getString("message", defaults.broadcast().message()));
        return new CollectorZone.ZoneEventSettings(
                section.getBoolean("enabled", defaults.enabled()),
                broadcastSettings,
                withFallback(section.getStringList("console-commands"), defaults.consoleCommands()),
                withFallback(section.getStringList("player-commands"), defaults.playerCommands()),
                section.getString("player-message", defaults.playerMessage()));
    }

    private void writeEvent(YamlConfiguration yaml, String path, CollectorZone.ZoneEventSettings event) {
        yaml.set(path + ".enabled", event.enabled());
        yaml.set(path + ".broadcast.enabled", event.broadcast().enabled());
        yaml.set(path + ".broadcast.message", event.broadcast().message());
        yaml.set(path + ".console-commands", event.consoleCommands());
        yaml.set(path + ".player-commands", event.playerCommands());
        yaml.set(path + ".player-message", event.playerMessage());
    }

    private RegionBox createRegion(String world, int x1, int y1, int z1, int x2, int y2, int z2) {
        int minX = Math.min(x1, x2);
        int maxX = Math.max(x1, x2);
        int minY = Math.min(y1, y2);
        int maxY = Math.max(y1, y2);
        int minZ = Math.min(z1, z2);
        int maxZ = Math.max(z1, z2);
        double dMinX = minX;
        double dMaxX = maxX + 1.0D;
        double dMinY = minY;
        double dMaxY = maxY + 1.0D;
        double dMinZ = minZ;
        double dMaxZ = maxZ + 1.0D;
        return new RegionBox(world, dMinX, dMaxX, dMinY, dMaxY, dMinZ, dMaxZ,
                (dMinX + dMaxX) / 2.0D,
                (dMinY + dMaxY) / 2.0D,
                (dMinZ + dMaxZ) / 2.0D);
    }

    private static long getLong(ConfigurationSection section, String path, long fallback) {
        return section == null ? fallback : section.getLong(path, fallback);
    }

    private static ZoneFilterMode parseFilterMode(String raw, ZoneFilterMode fallback) {
        if (isBlank(raw)) {
            return fallback;
        }
        try {
            return ZoneFilterMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    private static ZoneMode parseMode(String raw, ZoneMode fallback) {
        if (isBlank(raw)) {
            return fallback;
        }
        try {
            return ZoneMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    private static List<String> withFallback(List<String> value, List<String> fallback) {
        if (value == null || value.isEmpty()) {
            return fallback;
        }
        return Collections.unmodifiableList(new ArrayList<String>(value));
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
