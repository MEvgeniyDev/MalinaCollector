package me.giopi.malinacollector.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Material;

public final class CollectorZone {
    private final String id;
    private final String displayName;
    private final boolean enabled;
    private final ZoneMode mode;
    private final RegionBox region;
    private final ZoneFilterMode filterMode;
    private final Set<Material> filterMaterials;
    private final ProgressSettings progressSettings;
    private final EventSettings events;
    private final ZoneHologramSettings hologramSettings;

    public CollectorZone(String id, String displayName, boolean enabled, ZoneMode mode, RegionBox region,
                         ZoneFilterMode filterMode, Set<Material> filterMaterials,
                         ProgressSettings progressSettings, EventSettings events,
                         ZoneHologramSettings hologramSettings) {
        this.id = id;
        this.displayName = displayName;
        this.enabled = enabled;
        this.mode = mode;
        this.region = region;
        this.filterMode = filterMode;
        this.filterMaterials = Collections.unmodifiableSet(new LinkedHashSet<Material>(filterMaterials));
        this.progressSettings = progressSettings;
        this.events = events;
        this.hologramSettings = hologramSettings;
    }

    public String id() { return this.id; }
    public String displayName() { return this.displayName; }
    public boolean enabled() { return this.enabled; }
    public ZoneMode mode() { return this.mode; }
    public RegionBox region() { return this.region; }
    public ZoneFilterMode filterMode() { return this.filterMode; }
    public Set<Material> filterMaterials() { return this.filterMaterials; }
    public ProgressSettings progressSettings() { return this.progressSettings; }
    public EventSettings events() { return this.events; }
    public ZoneHologramSettings hologramSettings() { return this.hologramSettings; }

    public boolean accepts(Material material) {
        if (this.filterMode == ZoneFilterMode.ANY) {
            return true;
        }
        if (this.filterMode == ZoneFilterMode.WHITELIST) {
            return this.filterMaterials.contains(material);
        }
        if (this.filterMode == ZoneFilterMode.BLACKLIST) {
            return !this.filterMaterials.contains(material);
        }
        return true;
    }

    public CollectorZone withRegion(RegionBox updatedRegion) {
        return new CollectorZone(this.id, this.displayName, this.enabled, this.mode, updatedRegion, this.filterMode,
                this.filterMaterials, this.progressSettings, this.events, this.hologramSettings);
    }

    public CollectorZone withHologramSettings(ZoneHologramSettings settings) {
        return new CollectorZone(this.id, this.displayName, this.enabled, this.mode, this.region, this.filterMode,
                this.filterMaterials, this.progressSettings, this.events, settings);
    }

    public CollectorZone withMode(ZoneMode mode) {
        return new CollectorZone(this.id, this.displayName, this.enabled, mode, this.region, this.filterMode,
                this.filterMaterials, this.progressSettings, this.events, this.hologramSettings);
    }

    public CollectorZone withEnabled(boolean enabled) {
        return new CollectorZone(this.id, this.displayName, enabled, this.mode, this.region, this.filterMode,
                this.filterMaterials, this.progressSettings, this.events, this.hologramSettings);
    }

    public static Set<Material> parseMaterials(List<String> rawValues) {
        LinkedHashSet<Material> materials = new LinkedHashSet<Material>();
        if (rawValues == null) {
            return Collections.emptySet();
        }
        for (String rawValue : rawValues) {
            if (rawValue == null || rawValue.trim().isEmpty()) {
                continue;
            }
            try {
                materials.add(Material.valueOf(rawValue.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return Collections.unmodifiableSet(materials);
    }

    public static final class ProgressSettings {
        private final long initialGoal;
        private final long goalIncrement;
        private final long milestoneInterval;
        private final long expansion;
        private final boolean useStages;

        public ProgressSettings(long initialGoal, long goalIncrement, long milestoneInterval, long expansion, boolean useStages) {
            this.initialGoal = initialGoal;
            this.goalIncrement = goalIncrement;
            this.milestoneInterval = milestoneInterval;
            this.expansion = expansion;
            this.useStages = useStages;
        }

        public long initialGoal() { return this.initialGoal; }
        public long goalIncrement() { return this.goalIncrement; }
        public long milestoneInterval() { return this.milestoneInterval; }
        public long expansion() { return this.expansion; }
        public boolean useStages() { return this.useStages; }
    }

    public static final class EventSettings {
        private final ZoneEventSettings collect;
        private final ZoneEventSettings milestone;
        private final ZoneEventSettings stageComplete;
        private final ZoneEventSettings playerStageComplete;

        public EventSettings(ZoneEventSettings collect, ZoneEventSettings milestone,
                             ZoneEventSettings stageComplete, ZoneEventSettings playerStageComplete) {
            this.collect = collect;
            this.milestone = milestone;
            this.stageComplete = stageComplete;
            this.playerStageComplete = playerStageComplete;
        }

        public ZoneEventSettings collect() { return this.collect; }
        public ZoneEventSettings milestone() { return this.milestone; }
        public ZoneEventSettings stageComplete() { return this.stageComplete; }
        public ZoneEventSettings playerStageComplete() { return this.playerStageComplete; }
    }

    public static final class ZoneHologramSettings {
        private final boolean enabled;
        private final int updateTicks;
        private final int lineWidth;
        private final String world;
        private final double x;
        private final double y;
        private final double z;
        private final List<String> lines;

        public ZoneHologramSettings(boolean enabled, int updateTicks, int lineWidth, String world,
                                    double x, double y, double z, List<String> lines) {
            this.enabled = enabled;
            this.updateTicks = Math.max(1, updateTicks);
            this.lineWidth = Math.max(64, lineWidth);
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.lines = Collections.unmodifiableList(new ArrayList<String>(lines == null ? Collections.<String>emptyList() : lines));
        }

        public boolean enabled() { return this.enabled; }
        public int updateTicks() { return this.updateTicks; }
        public int lineWidth() { return this.lineWidth; }
        public String world() { return this.world; }
        public double x() { return this.x; }
        public double y() { return this.y; }
        public double z() { return this.z; }
        public List<String> lines() { return this.lines; }

        public ZoneHologramSettings withEnabled(boolean enabled) {
            return new ZoneHologramSettings(enabled, this.updateTicks, this.lineWidth, this.world, this.x, this.y, this.z, this.lines);
        }
    }

    public static final class ZoneEventSettings {
        private final boolean enabled;
        private final BroadcastSettings broadcast;
        private final List<String> consoleCommands;
        private final List<String> playerCommands;
        private final String playerMessage;

        public ZoneEventSettings(boolean enabled, BroadcastSettings broadcast, List<String> consoleCommands,
                                 List<String> playerCommands, String playerMessage) {
            this.enabled = enabled;
            this.broadcast = broadcast;
            this.consoleCommands = Collections.unmodifiableList(new ArrayList<String>(consoleCommands == null ? Collections.<String>emptyList() : consoleCommands));
            this.playerCommands = Collections.unmodifiableList(new ArrayList<String>(playerCommands == null ? Collections.<String>emptyList() : playerCommands));
            this.playerMessage = playerMessage == null ? "" : playerMessage;
        }

        public boolean enabled() { return this.enabled; }
        public BroadcastSettings broadcast() { return this.broadcast; }
        public List<String> consoleCommands() { return this.consoleCommands; }
        public List<String> playerCommands() { return this.playerCommands; }
        public String playerMessage() { return this.playerMessage; }
    }

    public static final class BroadcastSettings {
        private final boolean enabled;
        private final String message;

        public BroadcastSettings(boolean enabled, String message) {
            this.enabled = enabled;
            this.message = message == null ? "" : message;
        }

        public boolean enabled() { return this.enabled; }
        public String message() { return this.message; }
    }
}
