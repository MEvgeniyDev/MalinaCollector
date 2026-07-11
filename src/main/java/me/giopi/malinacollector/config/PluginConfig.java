package me.giopi.malinacollector.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import me.giopi.malinacollector.model.CollectorZone;
import me.giopi.malinacollector.model.ZoneFilterMode;
import me.giopi.malinacollector.model.ZoneMode;
import org.bukkit.Material;

public final class PluginConfig {
    private final long scanIntervalTicks;
    private final long zoneUpdateIntervalTicks;
    private final long hologramCollectUpdateTicks;
    private final long progressSaveIntervalTicks;
    private final int maxItemsPerTick;
    private final boolean progressFlushOnDisable;
    private final boolean actionbarHints;
    private final boolean parseExternalPlaceholderApi;
    private final String databaseFile;
    private final WandSettings wandSettings;
    private final ZoneDefaults zoneDefaults;
    private final ZoneDefaults personalZoneDefaults;
    private final MessageSettings messages;

    public PluginConfig(long scanIntervalTicks, long zoneUpdateIntervalTicks, long hologramCollectUpdateTicks,
                        long progressSaveIntervalTicks, int maxItemsPerTick, boolean progressFlushOnDisable,
                        boolean actionbarHints, boolean parseExternalPlaceholderApi, String databaseFile,
                        WandSettings wandSettings, ZoneDefaults zoneDefaults, ZoneDefaults personalZoneDefaults,
                        MessageSettings messages) {
        this.scanIntervalTicks = scanIntervalTicks;
        this.zoneUpdateIntervalTicks = zoneUpdateIntervalTicks;
        this.hologramCollectUpdateTicks = hologramCollectUpdateTicks;
        this.progressSaveIntervalTicks = progressSaveIntervalTicks;
        this.maxItemsPerTick = maxItemsPerTick;
        this.progressFlushOnDisable = progressFlushOnDisable;
        this.actionbarHints = actionbarHints;
        this.parseExternalPlaceholderApi = parseExternalPlaceholderApi;
        this.databaseFile = databaseFile;
        this.wandSettings = wandSettings;
        this.zoneDefaults = zoneDefaults;
        this.personalZoneDefaults = personalZoneDefaults;
        this.messages = messages;
    }

    public long scanIntervalTicks() { return this.scanIntervalTicks; }
    public long zoneUpdateIntervalTicks() { return this.zoneUpdateIntervalTicks; }
    public long hologramCollectUpdateTicks() { return this.hologramCollectUpdateTicks; }
    public long progressSaveIntervalTicks() { return this.progressSaveIntervalTicks; }
    public int maxItemsPerTick() { return this.maxItemsPerTick; }
    public boolean progressFlushOnDisable() { return this.progressFlushOnDisable; }
    public boolean actionbarHints() { return this.actionbarHints; }
    public boolean parseExternalPlaceholderApi() { return this.parseExternalPlaceholderApi; }
    public String databaseFile() { return this.databaseFile; }
    public WandSettings wandSettings() { return this.wandSettings; }
    public ZoneDefaults zoneDefaults() { return this.zoneDefaults; }
    public ZoneDefaults personalZoneDefaults() { return this.personalZoneDefaults; }
    public MessageSettings messages() { return this.messages; }

    public ZoneDefaults zoneDefaultsFor(ZoneMode mode) {
        return mode == ZoneMode.PERSONAL ? this.personalZoneDefaults : this.zoneDefaults;
    }

    public static final class WandSettings {
        private final Material material;
        private final String displayName;
        private final List<String> lore;

        public WandSettings(Material material, String displayName, List<String> lore) {
            this.material = material;
            this.displayName = displayName;
            this.lore = immutableList(lore);
        }

        public Material material() { return this.material; }
        public String displayName() { return this.displayName; }
        public List<String> lore() { return this.lore; }
    }

    public static final class ZoneDefaults {
        private final boolean zoneEnabled;
        private final ZoneMode mode;
        private final ZoneFilterMode filterMode;
        private final Set<Material> filterMaterials;
        private final CollectorZone.ProgressSettings progressSettings;
        private final CollectorZone.EventSettings eventSettings;
        private final boolean hologramEnabled;
        private final int hologramUpdateTicks;
        private final int hologramLineWidth;
        private final double hologramLineSpacing;
        private final double hologramYOffset;
        private final List<String> hologramLines;

        public ZoneDefaults(boolean zoneEnabled, ZoneMode mode, ZoneFilterMode filterMode, Set<Material> filterMaterials,
                            CollectorZone.ProgressSettings progressSettings, CollectorZone.EventSettings eventSettings,
                            boolean hologramEnabled, int hologramUpdateTicks, int hologramLineWidth,
                            double hologramLineSpacing, double hologramYOffset, List<String> hologramLines) {
            this.zoneEnabled = zoneEnabled;
            this.mode = mode;
            this.filterMode = filterMode;
            this.filterMaterials = Collections.unmodifiableSet(new LinkedHashSet<Material>(filterMaterials));
            this.progressSettings = progressSettings;
            this.eventSettings = eventSettings;
            this.hologramEnabled = hologramEnabled;
            this.hologramUpdateTicks = Math.max(1, hologramUpdateTicks);
            this.hologramLineWidth = Math.max(64, hologramLineWidth);
            this.hologramLineSpacing = hologramLineSpacing;
            this.hologramYOffset = hologramYOffset;
            this.hologramLines = immutableList(hologramLines);
        }

        public boolean zoneEnabled() { return this.zoneEnabled; }
        public ZoneMode mode() { return this.mode; }
        public ZoneFilterMode filterMode() { return this.filterMode; }
        public Set<Material> filterMaterials() { return this.filterMaterials; }
        public CollectorZone.ProgressSettings progressSettings() { return this.progressSettings; }
        public CollectorZone.EventSettings eventSettings() { return this.eventSettings; }
        public boolean hologramEnabled() { return this.hologramEnabled; }
        public int hologramUpdateTicks() { return this.hologramUpdateTicks; }
        public int hologramLineWidth() { return this.hologramLineWidth; }
        public double hologramLineSpacing() { return this.hologramLineSpacing; }
        public double hologramYOffset() { return this.hologramYOffset; }
        public List<String> hologramLines() { return this.hologramLines; }
    }

    public static final class MessageSettings {
        private final String prefix;
        private final String noPermission;
        private final String playerOnly;
        private final List<String> usage;
        private final String zoneExists;
        private final String zoneNotFound;
        private final String createStarted;
        private final String editStarted;
        private final String pos1Set;
        private final String pos2Set;
        private final String editHint;
        private final String editActionbar;
        private final String editSaved;
        private final String editCancelled;
        private final String noEditSession;
        private final String invalidRegion;
        private final String removeSuccess;
        private final String hologramUpdated;
        private final String reloadSuccess;
        private final String dbError;
        private final String unknownSubcommand;
        private final String listEmpty;
        private final String listHeader;
        private final String listEntry;
        private final String infoHeader;
        private final String infoRegion;
        private final String infoProgress;
        private final String infoFilter;
        private final String infoHologram;

        public MessageSettings(String prefix, String noPermission, String playerOnly, List<String> usage,
                               String zoneExists, String zoneNotFound, String createStarted, String editStarted,
                               String pos1Set, String pos2Set, String editHint, String editActionbar,
                               String editSaved, String editCancelled, String noEditSession, String invalidRegion,
                               String removeSuccess, String hologramUpdated, String reloadSuccess, String dbError,
                               String unknownSubcommand, String listEmpty, String listHeader, String listEntry,
                               String infoHeader, String infoRegion, String infoProgress, String infoFilter,
                               String infoHologram) {
            this.prefix = prefix;
            this.noPermission = noPermission;
            this.playerOnly = playerOnly;
            this.usage = immutableList(usage);
            this.zoneExists = zoneExists;
            this.zoneNotFound = zoneNotFound;
            this.createStarted = createStarted;
            this.editStarted = editStarted;
            this.pos1Set = pos1Set;
            this.pos2Set = pos2Set;
            this.editHint = editHint;
            this.editActionbar = editActionbar;
            this.editSaved = editSaved;
            this.editCancelled = editCancelled;
            this.noEditSession = noEditSession;
            this.invalidRegion = invalidRegion;
            this.removeSuccess = removeSuccess;
            this.hologramUpdated = hologramUpdated;
            this.reloadSuccess = reloadSuccess;
            this.dbError = dbError;
            this.unknownSubcommand = unknownSubcommand;
            this.listEmpty = listEmpty;
            this.listHeader = listHeader;
            this.listEntry = listEntry;
            this.infoHeader = infoHeader;
            this.infoRegion = infoRegion;
            this.infoProgress = infoProgress;
            this.infoFilter = infoFilter;
            this.infoHologram = infoHologram;
        }

        public String prefix() { return this.prefix; }
        public String noPermission() { return this.noPermission; }
        public String playerOnly() { return this.playerOnly; }
        public List<String> usage() { return this.usage; }
        public String zoneExists() { return this.zoneExists; }
        public String zoneNotFound() { return this.zoneNotFound; }
        public String createStarted() { return this.createStarted; }
        public String editStarted() { return this.editStarted; }
        public String pos1Set() { return this.pos1Set; }
        public String pos2Set() { return this.pos2Set; }
        public String editHint() { return this.editHint; }
        public String editActionbar() { return this.editActionbar; }
        public String editSaved() { return this.editSaved; }
        public String editCancelled() { return this.editCancelled; }
        public String noEditSession() { return this.noEditSession; }
        public String invalidRegion() { return this.invalidRegion; }
        public String removeSuccess() { return this.removeSuccess; }
        public String hologramUpdated() { return this.hologramUpdated; }
        public String reloadSuccess() { return this.reloadSuccess; }
        public String dbError() { return this.dbError; }
        public String unknownSubcommand() { return this.unknownSubcommand; }
        public String listEmpty() { return this.listEmpty; }
        public String listHeader() { return this.listHeader; }
        public String listEntry() { return this.listEntry; }
        public String infoHeader() { return this.infoHeader; }
        public String infoRegion() { return this.infoRegion; }
        public String infoProgress() { return this.infoProgress; }
        public String infoFilter() { return this.infoFilter; }
        public String infoHologram() { return this.infoHologram; }
    }

    private static List<String> immutableList(List<String> values) {
        return Collections.unmodifiableList(new ArrayList<String>(values == null ? Collections.<String>emptyList() : values));
    }
}
