package me.giopi.malinacollector.repository;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import me.giopi.malinacollector.model.CollectorZone;
import me.giopi.malinacollector.model.ZoneMode;
import me.giopi.malinacollector.model.ZonePlayerState;
import me.giopi.malinacollector.model.ZoneProgressData;
import me.giopi.malinacollector.model.ZoneState;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public final class ZoneProgressRepository {
    private static final byte[] UTF8_BOM = new byte[]{-17, -69, -65};

    private final JavaPlugin plugin;
    private final File progressDirectory;
    private final File migrationMarkerFile;
    private final File legacyDatabaseFile;

    public ZoneProgressRepository(JavaPlugin plugin, String legacyDatabaseName) {
        this.plugin = plugin;
        this.progressDirectory = new File(plugin.getDataFolder(), "progress");
        this.migrationMarkerFile = new File(this.progressDirectory, ".legacy-migration.done");
        this.legacyDatabaseFile = new File(plugin.getDataFolder(), legacyDatabaseName == null ? "collector.db" : legacyDatabaseName);
    }

    public Map<String, ZoneProgressData> loadAll(Map<String, CollectorZone> zones) throws IOException {
        this.ensureDirectory();
        this.tryLegacyMigration(zones);
        Map<String, ZoneProgressData> result = new LinkedHashMap<String, ZoneProgressData>();
        for (CollectorZone zone : zones.values()) {
            result.put(zone.id(), this.loadZone(zone));
        }
        return result;
    }

    public void saveZoneProgress(String zoneId, ZoneProgressData progressData) throws IOException {
        this.ensureDirectory();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().header("Файл прогресса зоны MalinaCollector\nФормат: progress/" + zoneId + ".progress.yml");
        yaml.set("mode", progressData.mode().name());
        this.writeState(yaml, "global", progressData.globalState());
        ConfigurationSection playersSection = yaml.createSection("players");
        for (Map.Entry<UUID, ZonePlayerState> entry : progressData.playerStates().entrySet()) {
            String base = entry.getKey().toString();
            ZonePlayerState playerState = entry.getValue();
            this.writeState(playersSection, base, playerState.state());
            playersSection.set(base + ".contributed-total", playerState.contributedTotal());
        }
        File file = this.fileForZone(zoneId);
        yaml.save(file);
        this.ensureUtf8Bom(file);
    }

    public void deleteZoneProgress(String zoneId) {
        File file = this.fileForZone(zoneId);
        if (file.exists() && !file.delete()) {
            this.plugin.getLogger().warning("Не удалось удалить progress-файл зоны: " + file.getName());
        }
    }

    private ZoneProgressData loadZone(CollectorZone zone) {
        File file = this.fileForZone(zone.id());
        if (!file.exists()) {
            return defaultProgress(zone.mode(), zone.progressSettings().initialGoal());
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException ex) {
            this.plugin.getLogger().warning("Не удалось прочитать progress файл " + file.getName() + ": " + ex.getMessage());
            return defaultProgress(zone.mode(), zone.progressSettings().initialGoal());
        } catch (InvalidConfigurationException ex) {
            this.plugin.getLogger().warning("Некорректный YAML progress файла " + file.getName() + ": " + ex.getMessage());
            return defaultProgress(zone.mode(), zone.progressSettings().initialGoal());
        }
        try {
            ZoneMode mode = parseMode(yaml.getString("mode"), zone.mode());
            ZoneState global = this.readState(yaml, "global", zone.progressSettings().initialGoal());
            Map<UUID, ZonePlayerState> players = new LinkedHashMap<UUID, ZonePlayerState>();
            ConfigurationSection playersSection = yaml.getConfigurationSection("players");
            if (playersSection != null) {
                for (String rawUuid : playersSection.getKeys(false)) {
                    UUID playerId;
                    try {
                        playerId = UUID.fromString(rawUuid);
                    } catch (IllegalArgumentException ignored) {
                        this.plugin.getLogger().warning("Пропуск неверного UUID в " + file.getName() + ": " + rawUuid);
                        continue;
                    }
                    ZoneState state = this.readState(playersSection, rawUuid, zone.progressSettings().initialGoal());
                    long contributedTotal = playersSection.getLong(rawUuid + ".contributed-total", 0L);
                    players.put(playerId, new ZonePlayerState(state, contributedTotal));
                }
            }
            return new ZoneProgressData(mode, global, players);
        } catch (RuntimeException ex) {
            this.plugin.getLogger().warning("Некорректные данные progress файла " + file.getName() + ": " + ex.getMessage());
            return defaultProgress(zone.mode(), zone.progressSettings().initialGoal());
        }
    }

    private void tryLegacyMigration(Map<String, CollectorZone> zones) {
        if (this.migrationMarkerFile.exists()) {
            return;
        }
        this.ensureDirectory();
        if (!this.legacyDatabaseFile.exists()) {
            this.touchMarker();
            return;
        }
        Map<String, ZoneState> legacyStates = this.loadLegacyStates();
        for (CollectorZone zone : zones.values()) {
            File progressFile = this.fileForZone(zone.id());
            if (progressFile.exists()) {
                continue;
            }
            ZoneProgressData progress = defaultProgress(zone.mode(), zone.progressSettings().initialGoal());
            ZoneState legacy = legacyStates.get(zone.id());
            if (legacy != null) {
                progress.setGlobalState(legacy);
            }
            try {
                this.saveZoneProgress(zone.id(), progress);
            } catch (IOException ex) {
                this.plugin.getLogger().warning("Не удалось сохранить мигрированный progress для зоны " + zone.id() + ": " + ex.getMessage());
            }
        }
        this.touchMarker();
    }

    private Map<String, ZoneState> loadLegacyStates() {
        Map<String, ZoneState> result = new HashMap<String, ZoneState>();
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException ex) {
            this.plugin.getLogger().warning("legacy collector.db найден, но sqlite driver недоступен; будет создан новый progress формат.");
            return result;
        }
        String jdbcUrl = "jdbc:sqlite:" + this.legacyDatabaseFile.getAbsolutePath();
        Connection connection = null;
        try {
            connection = DriverManager.getConnection(jdbcUrl);
            Statement tableStatement = connection.createStatement();
            try {
                tableStatement.executeQuery("SELECT 1 FROM zone_state LIMIT 1").close();
            } finally {
                tableStatement.close();
            }
        } catch (SQLException ex) {
            this.plugin.getLogger().warning("legacy collector.db не содержит таблицу zone_state: " + ex.getMessage());
            closeQuietly(connection);
            return result;
        }
        closeQuietly(connection);

        try {
            connection = DriverManager.getConnection(jdbcUrl);
            PreparedStatement statement = connection.prepareStatement("SELECT zone_id, stage, progress, goal, last_milestone, total_collected, updated_at FROM zone_state");
            try {
                ResultSet resultSet = statement.executeQuery();
                try {
                    while (resultSet.next()) {
                        String zoneId = resultSet.getString("zone_id");
                        ZoneState state = new ZoneState(
                                resultSet.getLong("stage"),
                                resultSet.getLong("progress"),
                                resultSet.getLong("goal"),
                                resultSet.getLong("last_milestone"),
                                resultSet.getLong("total_collected"),
                                resultSet.getLong("updated_at"));
                        result.put(zoneId, state);
                    }
                } finally {
                    resultSet.close();
                }
            } finally {
                statement.close();
            }
        } catch (SQLException ex) {
            this.plugin.getLogger().warning("Ошибка чтения legacy collector.db: " + ex.getMessage());
        } finally {
            closeQuietly(connection);
        }
        return result;
    }

    private void touchMarker() {
        try {
            if (!this.migrationMarkerFile.exists() && !this.migrationMarkerFile.createNewFile()) {
                this.plugin.getLogger().warning("Не удалось создать migration marker: " + this.migrationMarkerFile.getName());
            }
        } catch (IOException ex) {
            this.plugin.getLogger().warning("Не удалось создать migration marker: " + ex.getMessage());
        }
    }

    private ZoneState readState(ConfigurationSection section, String path, long initialGoal) {
        long stage = Math.max(1L, section.getLong(path + ".stage", 1L));
        long goal = Math.max(1L, section.getLong(path + ".goal", Math.max(1L, initialGoal)));
        long progress = Math.max(0L, section.getLong(path + ".progress", 0L));
        long lastMilestone = Math.max(0L, section.getLong(path + ".last-milestone", 0L));
        long totalCollected = Math.max(0L, section.getLong(path + ".total-collected", 0L));
        long updatedAt = Math.max(0L, section.getLong(path + ".updated-at", System.currentTimeMillis()));
        return new ZoneState(stage, progress, goal, lastMilestone, totalCollected, updatedAt);
    }

    private void writeState(ConfigurationSection section, String path, ZoneState state) {
        section.set(path + ".stage", state.stage());
        section.set(path + ".progress", state.progress());
        section.set(path + ".goal", state.goal());
        section.set(path + ".last-milestone", state.lastMilestone());
        section.set(path + ".total-collected", state.totalCollected());
        section.set(path + ".updated-at", state.updatedAt());
    }

    private void ensureDirectory() {
        if (!this.progressDirectory.exists() && !this.progressDirectory.mkdirs()) {
            this.plugin.getLogger().warning("Не удалось создать директорию progress: " + this.progressDirectory.getAbsolutePath());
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

    private File fileForZone(String zoneId) {
        return new File(this.progressDirectory, zoneId + ".progress.yml");
    }

    private static ZoneProgressData defaultProgress(ZoneMode mode, long initialGoal) {
        return new ZoneProgressData(mode, ZoneState.createDefault(initialGoal), new HashMap<UUID, ZonePlayerState>());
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

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static void closeQuietly(Connection connection) {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ignored) {
            }
        }
    }
}
