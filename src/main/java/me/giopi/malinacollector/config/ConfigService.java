package me.giopi.malinacollector.config;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import me.giopi.malinacollector.model.CollectorZone;
import me.giopi.malinacollector.model.ZoneFilterMode;
import me.giopi.malinacollector.model.ZoneMode;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public final class ConfigService {
    private static final byte[] UTF8_BOM = new byte[]{-17, -69, -65};
    private static final String ZONE_DEFAULTS_FILE = "config_default_zones.yml";
    private static final String MESSAGES_FILE = "messages.yml";

    private final JavaPlugin plugin;
    private volatile PluginConfig current;

    public ConfigService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public PluginConfig load() {
        this.plugin.saveDefaultConfig();
        File mainConfigFile = new File(this.plugin.getDataFolder(), "config.yml");
        File zoneDefaultsFile = this.ensureResource(ZONE_DEFAULTS_FILE);
        File messagesFile = this.ensureResource(MESSAGES_FILE);
        this.ensureUtf8Bom(mainConfigFile);
        this.ensureUtf8Bom(zoneDefaultsFile);
        this.ensureUtf8Bom(messagesFile);

        this.plugin.reloadConfig();
        FileConfiguration mainConfig = this.plugin.getConfig();
        YamlConfiguration zoneDefaultsConfig = YamlConfiguration.loadConfiguration(zoneDefaultsFile);
        YamlConfiguration messagesConfig = YamlConfiguration.loadConfiguration(messagesFile);

        long scanIntervalTicks = Math.max(1L, mainConfig.getLong("runtime.scan-interval-ticks", 10L));
        long zoneUpdateIntervalTicks = Math.max(1L, mainConfig.getLong("runtime.zone-update-interval-ticks", 10L));
        long hologramCollectUpdateTicks = Math.max(1L, mainConfig.getLong("runtime.hologram-collect-update-ticks", 20L));
        long progressSaveIntervalTicks = Math.max(20L, mainConfig.getLong("runtime.progress-save-interval-ticks", 100L));
        int maxItemsPerTick = Math.max(50, mainConfig.getInt("runtime.max-items-per-tick", 600));
        boolean progressFlushOnDisable = mainConfig.getBoolean("runtime.progress-flush-on-disable", true);
        boolean actionbarHints = mainConfig.getBoolean("runtime.actionbar-hints", true);
        boolean parseExternalPlaceholderApi = mainConfig.getBoolean("placeholders.parse-external-placeholderapi", true);
        String databaseFile = mainConfig.getString("database.file", "collector.db");

        Material wandMaterial = parseMaterial(mainConfig.getString("wand.material"), Material.GOLDEN_AXE, "wand.material");
        String wandName = mainConfig.getString("wand.name", "{#00BFFF}&lCollector Wand");
        List<String> wandLore = copyList(mainConfig.getStringList("wand.lore"));

        PluginConfig.ZoneDefaults globalFallback = this.defaultGlobalZoneDefaults();
        PluginConfig.ZoneDefaults personalFallback = this.defaultPersonalZoneDefaults();
        PluginConfig.ZoneDefaults globalDefaults = this.parseZoneDefaults(
                zoneDefaultsConfig.getConfigurationSection("global"), ZoneMode.GLOBAL, globalFallback);
        PluginConfig.ZoneDefaults personalDefaults = this.parseZoneDefaults(
                zoneDefaultsConfig.getConfigurationSection("personal"), ZoneMode.PERSONAL, personalFallback);

        ConfigurationSection messagesSection = messagesConfig.getConfigurationSection("messages");
        PluginConfig.MessageSettings messageSettings = this.parseMessages(messagesSection == null ? messagesConfig : messagesSection);

        this.current = new PluginConfig(
                scanIntervalTicks,
                zoneUpdateIntervalTicks,
                hologramCollectUpdateTicks,
                progressSaveIntervalTicks,
                maxItemsPerTick,
                progressFlushOnDisable,
                actionbarHints,
                parseExternalPlaceholderApi,
                databaseFile,
                new PluginConfig.WandSettings(wandMaterial, wandName, wandLore),
                globalDefaults,
                personalDefaults,
                messageSettings);
        return this.current;
    }

    public PluginConfig config() {
        if (this.current == null) {
            return this.load();
        }
        return this.current;
    }

    private PluginConfig.ZoneDefaults parseZoneDefaults(ConfigurationSection section, ZoneMode mode, PluginConfig.ZoneDefaults fallback) {
        boolean zoneEnabled = section == null ? fallback.zoneEnabled() : section.getBoolean("zone-enabled", fallback.zoneEnabled());
        ConfigurationSection filterSection = section == null ? null : section.getConfigurationSection("filter");
        ZoneFilterMode filterMode = parseFilterMode(filterSection == null ? null : filterSection.getString("mode"), fallback.filterMode());
        List<String> rawMaterials = filterSection == null ? Collections.<String>emptyList() : filterSection.getStringList("materials");
        Set<Material> filterMaterials = rawMaterials.isEmpty()
                ? fallback.filterMaterials()
                : this.parseMaterials(rawMaterials, "config_default_zones." + mode.name().toLowerCase(Locale.ROOT) + ".filter.materials");

        ConfigurationSection progressSection = section == null ? null : section.getConfigurationSection("progress");
        boolean useStages = progressSection == null
                ? fallback.progressSettings().useStages()
                : progressSection.getBoolean("use-stages", fallback.progressSettings().useStages());
        CollectorZone.ProgressSettings progressSettings = new CollectorZone.ProgressSettings(
                Math.max(1L, getLong(progressSection, "initial-goal", fallback.progressSettings().initialGoal())),
                Math.max(0L, getLong(progressSection, "goal-increment", fallback.progressSettings().goalIncrement())),
                Math.max(0L, getLong(progressSection, "milestone-interval", fallback.progressSettings().milestoneInterval())),
                Math.max(0L, getLong(progressSection, "expansion", fallback.progressSettings().expansion())),
                useStages);

        ConfigurationSection eventsSection = section == null ? null : section.getConfigurationSection("events");
        CollectorZone.EventSettings eventSettings = new CollectorZone.EventSettings(
                this.parseEvent(eventsSection == null ? null : eventsSection.getConfigurationSection("collect"), fallback.eventSettings().collect()),
                this.parseEvent(eventsSection == null ? null : eventsSection.getConfigurationSection("milestone"), fallback.eventSettings().milestone()),
                this.parseEvent(eventsSection == null ? null : eventsSection.getConfigurationSection("stage-complete"), fallback.eventSettings().stageComplete()),
                this.parseEvent(eventsSection == null ? null : eventsSection.getConfigurationSection("player-stage-complete"), fallback.eventSettings().playerStageComplete()));

        ConfigurationSection hologramSection = section == null ? null : section.getConfigurationSection("hologram");
        boolean hologramEnabled = hologramSection == null ? fallback.hologramEnabled() : hologramSection.getBoolean("enabled", fallback.hologramEnabled());
        int hologramUpdateTicks = hologramSection == null ? fallback.hologramUpdateTicks() : Math.max(1, hologramSection.getInt("update-ticks", fallback.hologramUpdateTicks()));
        int hologramLineWidth = hologramSection == null ? fallback.hologramLineWidth() : Math.max(64, hologramSection.getInt("line-width", fallback.hologramLineWidth()));
        double hologramLineSpacing = hologramSection == null ? fallback.hologramLineSpacing() : hologramSection.getDouble("line-spacing", fallback.hologramLineSpacing());
        double hologramYOffset = hologramSection == null ? fallback.hologramYOffset() : hologramSection.getDouble("y-offset", fallback.hologramYOffset());
        List<String> hologramLines = hologramSection == null ? fallback.hologramLines() : withFallback(hologramSection.getStringList("lines"), fallback.hologramLines());

        return new PluginConfig.ZoneDefaults(zoneEnabled, mode, filterMode, filterMaterials, progressSettings,
                eventSettings, hologramEnabled, hologramUpdateTicks, hologramLineWidth,
                hologramLineSpacing, hologramYOffset, hologramLines);
    }

    private CollectorZone.ZoneEventSettings parseEvent(ConfigurationSection section, CollectorZone.ZoneEventSettings fallback) {
        if (section == null) {
            return fallback;
        }
        ConfigurationSection broadcastSection = section.getConfigurationSection("broadcast");
        CollectorZone.BroadcastSettings broadcastSettings = new CollectorZone.BroadcastSettings(
                broadcastSection == null ? fallback.broadcast().enabled() : broadcastSection.getBoolean("enabled", fallback.broadcast().enabled()),
                broadcastSection == null ? fallback.broadcast().message() : broadcastSection.getString("message", fallback.broadcast().message()));
        return new CollectorZone.ZoneEventSettings(
                section.getBoolean("enabled", fallback.enabled()),
                broadcastSettings,
                withFallback(section.getStringList("console-commands"), fallback.consoleCommands()),
                withFallback(section.getStringList("player-commands"), fallback.playerCommands()),
                section.getString("player-message", fallback.playerMessage()));
    }

    private PluginConfig.MessageSettings parseMessages(ConfigurationSection section) {
        List<String> fallbackUsage = list(
                "<aqua>Команды MalinaCollector:</aqua>",
                "<white>/mc create <global|personal> <name></white> <gray>- создать зону</gray>",
                "<white>/mc edit <zoneId|name></white> <gray>- редактировать зону</gray>",
                "<white>/mc save</white> <gray>- сохранить pos1/pos2</gray>",
                "<white>/mc cancel</white> <gray>- отменить edit-mode</gray>",
                "<white>/mc remove <zoneId|name></white> <gray>- удалить зону</gray>",
                "<white>/mc list</white> <gray>- список зон</gray>",
                "<white>/mc info <zoneId|name></white> <gray>- информация о зоне</gray>",
                "<white>/mc hologram <zoneId|name> <on|off></white> <gray>- включить/выключить голограмму</gray>",
                "<white>/mc reload</white> <gray>- перезагрузить конфиги и runtime</gray>");
        return new PluginConfig.MessageSettings(
                getString(section, "prefix", "<gray>[<gold>MC</gold>]</gray> "),
                getString(section, "no-permission", "<red>У вас нет прав на эту команду.</red>"),
                getString(section, "player-only", "<red>Эта команда доступна только игроку.</red>"),
                withFallback(section == null ? Collections.<String>emptyList() : section.getStringList("usage"), fallbackUsage),
                getString(section, "zone-exists", "<red>Зона <white>{name}</white> уже существует.</red>"),
                getString(section, "zone-not-found", "<red>Зона <white>{name}</white> не найдена.</red>"),
                getString(section, "create-started", "<green>Создана новая зона <white>{name}</white> <gray>(id: {id})</gray>.</green>"),
                getString(section, "edit-started", "<green>Режим редактирования зоны <white>{name}</white> <gray>(id: {id})</gray> включён.</green>"),
                getString(section, "pos1-set", "<green>Точка pos1: <white>{x} {y} {z}</white> <gray>({world})</gray></green>"),
                getString(section, "pos2-set", "<green>Точка pos2: <white>{x} {y} {z}</white> <gray>({world})</gray></green>"),
                getString(section, "edit-hint", "<yellow>Выделите регион wand-ом и выполните <white>/mc save</white>.</yellow>"),
                getString(section, "edit-actionbar", "{#66CDAA}MC {#7f8c8d}| {#ffffff}Pos1: {pos1} {#7f8c8d}| {#ffffff}Pos2: {pos2} {#7f8c8d}| {#ffffff}/mc save"),
                getString(section, "edit-saved", "<green>Зона <white>{name}</white> сохранена в <white>zones/{id}.yml</white>.</green>"),
                getString(section, "edit-cancelled", "<yellow>Режим редактирования отменён.</yellow>"),
                getString(section, "no-edit-session", "<red>У вас нет активного режима редактирования.</red>"),
                getString(section, "invalid-region", "<red>Нужно поставить pos1 и pos2 в одном мире.</red>"),
                getString(section, "remove-success", "<green>Зона <white>{name}</white> удалена.</green>"),
                getString(section, "hologram-updated", "<green>Для зоны <white>{name}</white> встроенная голограмма: <white>{state}</white>.</green>"),
                getString(section, "reload-success", "<green>MalinaCollector перезагружен. Зон: <white>{count}</white>.</green>"),
                getString(section, "db-error", "<red>Ошибка сохранения/загрузки прогресса. Подробности в консоли.</red>"),
                getString(section, "unknown-subcommand", "<red>Неизвестная подкоманда. Используйте <white>/mc</white>.</red>"),
                getString(section, "list-empty", "<yellow>Список зон пуст.</yellow>"),
                getString(section, "list-header", "<aqua>Список зон (<white>{count}</white>):</aqua>"),
                getString(section, "list-entry", "<white>- {id}</white> <gray>({name}) | mode: <white>{mode}</white> | stage: <white>{stage}</white> | progress: <white>{progress}/{goal}</white> | holo: <white>{hologram}</white></gray>"),
                getString(section, "info-header", "<aqua>Информация по зоне <white>{name}</white> <gray>(id: {id})</gray></aqua>"),
                getString(section, "info-region", "<gray>Регион: <white>{world}</white> | pos1=<white>{x1} {y1} {z1}</white> | pos2=<white>{x2} {y2} {z2}</white></gray>"),
                getString(section, "info-progress", "<gray>Этап: <white>{stage}</white> | Прогресс: <white>{progress}/{goal}</white> | Осталось: <white>{remaining}</white></gray>"),
                getString(section, "info-filter", "<gray>Фильтр: <white>{mode}</white> | Материалов: <white>{materials}</white></gray>"),
                getString(section, "info-hologram", "<gray>Голограмма: <white>{hologram}</white> | Обновление: <white>{ticks}t</white></gray>"));
    }

    private PluginConfig.ZoneDefaults defaultGlobalZoneDefaults() {
        CollectorZone.ProgressSettings progress = new CollectorZone.ProgressSettings(256L, 128L, 256L, 16L, true);
        CollectorZone.EventSettings events = new CollectorZone.EventSettings(
                emptyEvent(),
                emptyEvent(),
                new CollectorZone.ZoneEventSettings(true,
                        new CollectorZone.BroadcastSettings(true, "{#98FB98}Зона {#FFFFFF}%zone_name% {#98FB98}завершила этап {#FFFFFF}%collector_completed_stage%{#98FB98}. Текущий этап: {#FFFFFF}%collector_stage%"),
                        list("execute in minecraft:overworld run worldborder add %collector_expansion% 0"),
                        Collections.<String>emptyList(),
                        ""),
                new CollectorZone.ZoneEventSettings(true,
                        new CollectorZone.BroadcastSettings(false, ""),
                        Collections.<String>emptyList(),
                        Collections.<String>emptyList(),
                        "{#98FB98}Вы завершили персональный этап в зоне {#FFFFFF}%zone_name%{#98FB98}. Новый этап: {#FFFFFF}%collector_stage%"));
        return new PluginConfig.ZoneDefaults(true, ZoneMode.GLOBAL, ZoneFilterMode.ANY, Collections.<Material>emptySet(),
                progress, events, true, 20, 2200, 0.28D, 5.0D,
                list("{#00BFFF}&lСбор для увеличения мира",
                        "",
                        "{#B0E0E6}&lЭтап {#DDA0DD}&l%collector_stage%",
                        "{#B0C4DE}&lСобрано {#FFFFFF}&l%collector_progress%{#6699CC}&l/{#FFFFFF}&l%collector_goal%",
                        "{#87CEEB}&lПрогресс {#FFFACD}&l%collector_percent%%"));
    }

    private PluginConfig.ZoneDefaults defaultPersonalZoneDefaults() {
        CollectorZone.ProgressSettings progress = new CollectorZone.ProgressSettings(100L, 100L, 100L, 0L, false);
        CollectorZone.EventSettings events = new CollectorZone.EventSettings(
                emptyEvent(),
                new CollectorZone.ZoneEventSettings(true,
                        new CollectorZone.BroadcastSettings(false, ""),
                        list("minecraft:give %player_name% minecraft:diamond 1"),
                        Collections.<String>emptyList(),
                        "{#98FB98}Награда: {#FFFFFF}+1 алмаз {#98FB98}за каждые 100 предметов."),
                emptyEvent(),
                emptyEvent());
        return new PluginConfig.ZoneDefaults(true, ZoneMode.PERSONAL, ZoneFilterMode.ANY, Collections.<Material>emptySet(),
                progress, events, true, 20, 2200, 0.28D, 5.0D,
                list("{#00BFFF}&lПерсональный сбор",
                        "",
                        "{#B0E0E6}&lЦикл {#DDA0DD}&l%collector_stage%",
                        "{#B0C4DE}&lСобрано {#FFFFFF}&l%collector_progress%{#6699CC}&l/{#FFFFFF}&l%collector_goal%",
                        "{#87CEEB}&lПрогресс {#FFFACD}&l%collector_percent%%"));
    }

    private static CollectorZone.ZoneEventSettings emptyEvent() {
        return new CollectorZone.ZoneEventSettings(false, new CollectorZone.BroadcastSettings(false, ""),
                Collections.<String>emptyList(), Collections.<String>emptyList(), "");
    }

    private File ensureResource(String fileName) {
        File file = new File(this.plugin.getDataFolder(), fileName);
        if (!file.exists()) {
            this.plugin.saveResource(fileName, false);
        }
        return file;
    }

    private static long getLong(ConfigurationSection section, String path, long fallback) {
        return section == null ? fallback : section.getLong(path, fallback);
    }

    private static String getString(ConfigurationSection section, String path, String fallback) {
        return section == null ? fallback : section.getString(path, fallback);
    }

    private Material parseMaterial(String raw, Material fallback, String path) {
        if (isBlank(raw)) {
            return fallback;
        }
        try {
            return Material.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            this.plugin.getLogger().warning("Unknown material in " + path + ": " + raw + "; fallback: " + fallback.name());
            return fallback;
        }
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

    private Set<Material> parseMaterials(List<String> values, String path) {
        Set<Material> result = new LinkedHashSet<Material>();
        if (values == null) {
            return result;
        }
        for (String raw : values) {
            if (isBlank(raw)) {
                continue;
            }
            try {
                result.add(Material.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
                this.plugin.getLogger().warning("Unknown material in " + path + ": " + raw);
            }
        }
        return Collections.unmodifiableSet(result);
    }

    private static List<String> copyList(List<String> values) {
        return Collections.unmodifiableList(new ArrayList<String>(values == null ? Collections.<String>emptyList() : values));
    }

    private static List<String> withFallback(List<String> value, List<String> fallback) {
        if (value == null || value.isEmpty()) {
            return fallback;
        }
        return copyList(value);
    }

    private static List<String> list(String... values) {
        List<String> result = new ArrayList<String>();
        if (values != null) {
            Collections.addAll(result, values);
        }
        return Collections.unmodifiableList(result);
    }

    private void ensureUtf8Bom(File file) {
        try {
            if (!file.exists()) {
                return;
            }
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

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
