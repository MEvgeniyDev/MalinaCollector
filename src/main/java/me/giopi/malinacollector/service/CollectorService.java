package me.giopi.malinacollector.service;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import me.giopi.malinacollector.config.ConfigService;
import me.giopi.malinacollector.config.PluginConfig;
import me.giopi.malinacollector.model.CollectorZone;
import me.giopi.malinacollector.model.RegionBox;
import me.giopi.malinacollector.model.ZoneMode;
import me.giopi.malinacollector.model.ZonePlayerState;
import me.giopi.malinacollector.model.ZoneProgressData;
import me.giopi.malinacollector.model.ZoneState;
import me.giopi.malinacollector.repository.ZoneProgressRepository;
import me.giopi.malinacollector.repository.ZoneRepository;
import me.giopi.malinacollector.runtime.HologramRuntime;
import me.giopi.malinacollector.util.ChunkKey;
import me.giopi.malinacollector.util.TextUtil;
import me.giopi.malinacollector.util.ZoneIdUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class CollectorService {
    private static final Pattern WORLDBORDER_ALIAS = Pattern.compile("%worldborder_size_([A-Za-z0-9_:\\-.]+)%");

    private final JavaPlugin plugin;
    private final ConfigService configService;
    private final ZoneRepository zoneRepository;
    private final ZoneProgressRepository progressRepository;
    private final Map<String, CollectorZone> zones = new LinkedHashMap<String, CollectorZone>();
    private final Map<String, ZoneProgressData> progressByZone = new ConcurrentHashMap<String, ZoneProgressData>();
    private final Map<ChunkKey, List<CollectorZone>> chunkIndex = new HashMap<ChunkKey, List<CollectorZone>>();
    private final Set<String> dirtyProgressZones = ConcurrentHashMap.newKeySet();
    private HologramRuntime hologramRuntime;

    public CollectorService(JavaPlugin plugin, ConfigService configService, ZoneRepository zoneRepository,
                            ZoneProgressRepository progressRepository) {
        this.plugin = plugin;
        this.configService = configService;
        this.zoneRepository = zoneRepository;
        this.progressRepository = progressRepository;
    }

    public void setHologramRuntime(HologramRuntime hologramRuntime) {
        this.hologramRuntime = hologramRuntime;
    }

    public void loadAll() throws Exception {
        PluginConfig config = this.configService.config();
        Map<String, CollectorZone> loadedZones = this.zoneRepository.loadZones(config);
        Map<String, ZoneProgressData> loadedProgress = this.progressRepository.loadAll(loadedZones);
        this.zones.clear();
        this.zones.putAll(loadedZones);
        this.progressByZone.clear();
        for (CollectorZone zone : loadedZones.values()) {
            ZoneProgressData progressData = loadedProgress.get(zone.id());
            if (progressData == null) {
                this.progressByZone.put(zone.id(), this.defaultProgress(zone));
                this.dirtyProgressZones.add(zone.id());
                continue;
            }
            progressData.setMode(zone.mode());
            this.normalizeProgressDataForZone(zone, progressData);
            this.progressByZone.put(zone.id(), progressData);
        }
        this.rebuildChunkIndex();
        this.flushDirtyProgress(false);
    }

    public PluginConfig config() {
        return this.configService.config();
    }

    public Collection<CollectorZone> zones() {
        return Collections.unmodifiableList(new ArrayList<CollectorZone>(this.zones.values()));
    }

    public int zoneCount() {
        return this.zones.size();
    }

    public String createUniqueZoneId(String rawDisplayName) {
        return ZoneIdUtil.uniqueSlug(rawDisplayName, this.zones.keySet());
    }

    public boolean existsByNameOrId(String rawName) {
        return this.resolveZone(rawName) != null;
    }

    public CollectorZone resolveZone(String rawName) {
        if (isBlank(rawName)) {
            return null;
        }
        String normalized = rawName.trim();
        for (CollectorZone zone : this.zones.values()) {
            if (zone.id().equalsIgnoreCase(normalized)) {
                return zone;
            }
        }
        for (CollectorZone zone : this.zones.values()) {
            if (zone.displayName().equalsIgnoreCase(normalized)) {
                return zone;
            }
        }
        String slug = ZoneIdUtil.toSlug(normalized);
        return this.zones.get(slug);
    }

    public CollectorZone zoneById(String zoneId) {
        return this.zones.get(zoneId);
    }

    public CollectorZone saveZone(CollectorZone zone) throws Exception {
        this.zoneRepository.saveZone(zone);
        this.zones.put(zone.id(), zone);
        ZoneProgressData progressData = this.progressData(zone);
        progressData.setMode(zone.mode());
        this.normalizeProgressDataForZone(zone, progressData);
        this.markZoneProgressDirty(zone.id());
        this.rebuildChunkIndex();
        if (this.hologramRuntime != null) {
            this.hologramRuntime.syncZone(zone.id());
        }
        return zone;
    }

    public CollectorZone defaultZone(String zoneId, String displayName, RegionBox region, ZoneMode mode) {
        PluginConfig.ZoneDefaults defaults = this.configService.config().zoneDefaultsFor(mode);
        RegionBox safeRegion = Objects.requireNonNull(region, "region");
        CollectorZone.ZoneHologramSettings hologramSettings = new CollectorZone.ZoneHologramSettings(
                defaults.hologramEnabled(),
                defaults.hologramUpdateTicks(),
                defaults.hologramLineWidth(),
                safeRegion.world(),
                safeRegion.centerX(),
                safeRegion.centerY() + defaults.hologramYOffset(),
                safeRegion.centerZ(),
                defaults.hologramLines());
        return new CollectorZone(zoneId, displayName, defaults.zoneEnabled(), mode, safeRegion,
                defaults.filterMode(), defaults.filterMaterials(), defaults.progressSettings(),
                defaults.eventSettings(), hologramSettings);
    }

    public CollectorZone removeZone(String rawName) throws Exception {
        CollectorZone zone = this.resolveZone(rawName);
        if (zone == null) {
            return null;
        }
        this.zoneRepository.deleteZone(zone.id());
        this.progressRepository.deleteZoneProgress(zone.id());
        this.zones.remove(zone.id());
        this.progressByZone.remove(zone.id());
        this.dirtyProgressZones.remove(zone.id());
        this.rebuildChunkIndex();
        if (this.hologramRuntime != null) {
            this.hologramRuntime.removeZone(zone.id());
        }
        return zone;
    }

    public CollectorZone setHologramEnabled(String rawName, boolean enabled) throws Exception {
        CollectorZone zone = this.resolveZone(rawName);
        if (zone == null) {
            return null;
        }
        CollectorZone updated = zone.withHologramSettings(zone.hologramSettings().withEnabled(enabled));
        return this.saveZone(updated);
    }

    public List<CollectorZone> zonesInChunk(String world, int chunkX, int chunkZ) {
        ChunkKey key = new ChunkKey(world, chunkX, chunkZ);
        List<CollectorZone> indexed = this.chunkIndex.get(key);
        return indexed == null ? Collections.<CollectorZone>emptyList() : indexed;
    }

    public Set<ChunkKey> indexedChunks() {
        return new HashSet<ChunkKey>(this.chunkIndex.keySet());
    }

    public CollectorZone matchZoneForItem(List<CollectorZone> candidates, Location location, Material material) {
        for (CollectorZone zone : candidates) {
            if (zone.enabled() && zone.region().contains(location) && zone.accepts(material)) {
                return zone;
            }
        }
        return null;
    }

    public void collectGlobal(CollectorZone zone, int collectedAmount, World world) throws Exception {
        if (zone.mode() != ZoneMode.GLOBAL || collectedAmount <= 0) {
            return;
        }
        ZoneProgressData progressData = this.progressData(zone);
        ZoneState state = progressData.globalState();
        this.applyCollected(zone, state, collectedAmount, world, null);
        if (zone.events().collect().enabled()) {
            this.executeEvent(zone.events().collect(), zone, state, collectedAmount, null, null, world);
        }
        this.markZoneProgressDirty(zone.id());
        if (this.hologramRuntime != null) {
            this.hologramRuntime.markDirty(zone.id());
        }
    }

    public void collectPersonal(CollectorZone zone, UUID playerId, int collectedAmount, World world) throws Exception {
        if (zone.mode() != ZoneMode.PERSONAL || playerId == null || collectedAmount <= 0) {
            return;
        }
        ZoneProgressData progressData = this.progressData(zone);
        ZonePlayerState playerState = progressData.playerState(playerId, zone.progressSettings().initialGoal());
        playerState.addContribution(collectedAmount);
        Player player = Bukkit.getPlayer(playerId);
        this.applyCollected(zone, playerState.state(), collectedAmount, world, playerId);
        if (zone.events().collect().enabled()) {
            this.executeEvent(zone.events().collect(), zone, playerState.state(), collectedAmount, null, player, world);
        }
        if (this.hologramRuntime != null) {
            if (player != null) {
                this.hologramRuntime.pushPersonalFallback(zone, player, this.snapshot(zone, player.getUniqueId(), false));
            }
            this.hologramRuntime.markDirty(zone.id());
        }
        this.markZoneProgressDirty(zone.id());
    }

    public void flushDirtyProgress(boolean forceAll) throws IOException {
        if (this.progressByZone.isEmpty()) {
            return;
        }
        List<String> toSave = new ArrayList<String>();
        if (forceAll) {
            toSave.addAll(this.progressByZone.keySet());
        } else {
            toSave.addAll(this.dirtyProgressZones);
        }
        for (String zoneId : toSave) {
            ZoneProgressData progressData = this.progressByZone.get(zoneId);
            if (progressData == null) {
                continue;
            }
            this.progressRepository.saveZoneProgress(zoneId, progressData.copy());
            this.dirtyProgressZones.remove(zoneId);
        }
    }

    public String renderZoneTemplate(CollectorZone zone, String template) {
        ZoneProgressSnapshot snapshot = this.resolveProgressSnapshot(zone, null, true);
        World world = Bukkit.getWorld(zone.region().world());
        return this.renderZoneTemplate(zone, snapshot.state(), template, 0L, null, snapshot.state().lastMilestone(), world);
    }

    public String renderZoneTemplateForPlayer(CollectorZone zone, Player player, String template) {
        if (player == null) {
            return this.renderZoneTemplate(zone, template);
        }
        ZoneProgressSnapshot snapshot = this.resolveProgressSnapshot(zone, player.getUniqueId(), false);
        World world = Bukkit.getWorld(zone.region().world());
        return this.renderZoneTemplate(zone, snapshot.state(), template, 0L, null, snapshot.state().lastMilestone(), world, player);
    }

    public ZoneSnapshot snapshot(CollectorZone zone) {
        return this.snapshot(zone, null, true);
    }

    public ZoneSnapshot snapshotForPlayer(CollectorZone zone, UUID playerId) {
        return this.snapshot(zone, playerId, false);
    }

    public ZoneMode mode(String zoneId) {
        CollectorZone zone = this.zones.get(zoneId);
        return zone == null ? ZoneMode.GLOBAL : zone.mode();
    }

    public long playerContributed(String zoneId, UUID playerId) {
        if (playerId == null) {
            return 0L;
        }
        ZoneProgressData progressData = this.progressByZone.get(zoneId);
        if (progressData == null) {
            return 0L;
        }
        ZonePlayerState playerState = progressData.playerStates().get(playerId);
        return playerState == null ? 0L : playerState.contributedTotal();
    }

    public void markZoneProgressDirty(String zoneId) {
        if (zoneId != null) {
            this.dirtyProgressZones.add(zoneId);
        }
    }

    private ZoneSnapshot snapshot(CollectorZone zone, UUID playerId, boolean allowGlobalFallback) {
        ZoneProgressSnapshot snapshot = this.resolveProgressSnapshot(zone, playerId, allowGlobalFallback);
        ZoneState state = snapshot.state();
        long goal = this.effectiveGoal(zone, state);
        long percent = Math.max(0L, Math.min(100L, state.progress() * 100L / goal));
        long remaining = Math.max(0L, goal - state.progress());
        World world = Bukkit.getWorld(zone.region().world());
        long borderSize = world == null ? 0L : Math.round(world.getWorldBorder().getSize());
        return new ZoneSnapshot(zone.id(), zone.displayName(), zone.mode(), this.visibleStage(zone, state),
                state.progress(), goal, percent, remaining, zone.progressSettings().expansion(),
                borderSize, snapshot.contributed());
    }

    private ZoneProgressSnapshot resolveProgressSnapshot(CollectorZone zone, UUID playerId, boolean allowGlobalFallback) {
        ZoneProgressData progressData = this.progressData(zone);
        if (zone.mode() == ZoneMode.GLOBAL) {
            return new ZoneProgressSnapshot(progressData.globalState(), 0L);
        }
        if (playerId == null) {
            if (allowGlobalFallback) {
                return new ZoneProgressSnapshot(progressData.globalState(), 0L);
            }
            return new ZoneProgressSnapshot(zeroState(), 0L);
        }
        ZonePlayerState playerState = progressData.playerStates().get(playerId);
        if (playerState == null) {
            return new ZoneProgressSnapshot(zeroState(), 0L);
        }
        return new ZoneProgressSnapshot(playerState.state(), playerState.contributedTotal());
    }

    private ZoneProgressData progressData(CollectorZone zone) {
        ZoneProgressData existing = this.progressByZone.get(zone.id());
        if (existing != null) {
            return existing;
        }
        ZoneProgressData created = this.defaultProgress(zone);
        ZoneProgressData raced = this.progressByZone.putIfAbsent(zone.id(), created);
        return raced == null ? created : raced;
    }

    private ZoneProgressData defaultProgress(CollectorZone zone) {
        return new ZoneProgressData(zone.mode(), ZoneState.createDefault(zone.progressSettings().initialGoal()),
                new HashMap<UUID, ZonePlayerState>());
    }

    private static ZoneState zeroState() {
        ZoneState state = ZoneState.createDefault(1L);
        state.setStage(0L);
        state.setGoal(0L);
        state.setProgress(0L);
        state.setLastMilestone(0L);
        state.setTotalCollected(0L);
        return state;
    }

    private void applyCollected(CollectorZone zone, ZoneState state, int collectedAmount, World world, UUID playerId) {
        if (zone.progressSettings().useStages()) {
            this.applyCollectedWithStages(zone, state, collectedAmount, world, playerId);
        } else {
            this.applyCollectedWithoutStages(zone, state, collectedAmount, world, playerId);
        }
    }

    private void applyCollectedWithStages(CollectorZone zone, ZoneState state, int collectedAmount, World world, UUID playerId) {
        long remaining = collectedAmount;
        while (remaining > 0L) {
            long goal = Math.max(1L, state.goal());
            long need = Math.max(1L, goal - state.progress());
            long add = Math.min(need, remaining);
            remaining -= add;
            state.setProgress(state.progress() + add);
            state.setTotalCollected(state.totalCollected() + add);
            this.processMilestones(zone, state, add, world, playerId);
            if (state.progress() < goal) {
                continue;
            }
            long completedStage = state.stage();
            state.setStage(completedStage + 1L);
            long goalIncrement = zone.progressSettings().goalIncrement();
            long nextGoal = goalIncrement <= 0L ? goal : goal + goalIncrement;
            state.setGoal(Math.max(1L, nextGoal));
            state.setProgress(0L);
            Player player = playerId == null ? null : Bukkit.getPlayer(playerId);
            if (zone.mode() == ZoneMode.GLOBAL) {
                this.executeEvent(zone.events().stageComplete(), zone, state, collectedAmount, completedStage, player, world);
            } else {
                this.executeEvent(zone.events().playerStageComplete(), zone, state, collectedAmount, completedStage, player, world);
            }
        }
        state.touch();
    }

    private void applyCollectedWithoutStages(CollectorZone zone, ZoneState state, int collectedAmount, World world, UUID playerId) {
        long remaining = collectedAmount;
        long fixedGoal = Math.max(1L, zone.progressSettings().initialGoal());
        state.setStage(1L);
        state.setGoal(fixedGoal);
        if (state.progress() >= fixedGoal) {
            state.setProgress(state.progress() % fixedGoal);
        }
        while (remaining > 0L) {
            long need = Math.max(1L, fixedGoal - state.progress());
            long add = Math.min(need, remaining);
            remaining -= add;
            state.setProgress(state.progress() + add);
            state.setTotalCollected(state.totalCollected() + add);
            this.processMilestones(zone, state, add, world, playerId);
            if (state.progress() >= fixedGoal) {
                state.setProgress(0L);
            }
        }
        state.touch();
    }

    private void processMilestones(CollectorZone zone, ZoneState state, long addedAmount, World world, UUID playerId) {
        long interval = zone.progressSettings().milestoneInterval();
        if (interval <= 0L) {
            return;
        }
        while (state.totalCollected() - state.lastMilestone() >= interval) {
            long nextMilestone = state.lastMilestone() + interval;
            state.setLastMilestone(nextMilestone);
            Player player = playerId == null ? null : Bukkit.getPlayer(playerId);
            this.executeEvent(zone.events().milestone(), zone, state, addedAmount, null, player, world);
        }
    }

    private void executeEvent(CollectorZone.ZoneEventSettings event, CollectorZone zone, ZoneState state,
                              long collectedAmount, Long completedStage, Player player, World world) {
        if (event == null || !event.enabled()) {
            return;
        }
        if (event.broadcast().enabled() && !isBlank(event.broadcast().message())) {
            String rendered = this.renderZoneTemplate(zone, state, event.broadcast().message(), collectedAmount,
                    completedStage, state.lastMilestone(), world, player);
            Bukkit.broadcastMessage(TextUtil.colorize(this.config().messages().prefix() + rendered));
        }
        ConsoleCommandSender console = Bukkit.getConsoleSender();
        for (String raw : event.consoleCommands()) {
            if (isBlank(raw)) {
                continue;
            }
            String rendered = this.renderZoneTemplate(zone, state, raw, collectedAmount, completedStage,
                    state.lastMilestone(), world, player);
            Bukkit.dispatchCommand(console, normalizeCommand(rendered));
        }
        if (player == null) {
            return;
        }
        for (String raw : event.playerCommands()) {
            if (isBlank(raw)) {
                continue;
            }
            String rendered = this.renderZoneTemplate(zone, state, raw, collectedAmount, completedStage,
                    state.lastMilestone(), world, player);
            Bukkit.dispatchCommand((CommandSender) player, normalizeCommand(rendered));
        }
        if (!isBlank(event.playerMessage())) {
            String rendered = this.renderZoneTemplate(zone, state, event.playerMessage(), collectedAmount,
                    completedStage, state.lastMilestone(), world, player);
            TextUtil.send(player, this.config().messages().prefix() + rendered);
        }
    }

    private String renderZoneTemplate(CollectorZone zone, ZoneState state, String template, long collectedAmount,
                                      Long completedStage, long milestoneValue, World world) {
        return this.renderZoneTemplate(zone, state, template, collectedAmount, completedStage, milestoneValue, world, null);
    }

    private String renderZoneTemplate(CollectorZone zone, ZoneState state, String template, long collectedAmount,
                                      Long completedStage, long milestoneValue, World world, Player player) {
        Map<String, String> tokens = this.tokenMap(zone, state, collectedAmount, completedStage, milestoneValue, world, player);
        String rendered = TextUtil.applyTokens(template, tokens);
        rendered = this.applyWorldborderAliases(rendered, zone, world);
        return this.applyExternalPlaceholders(rendered, player);
    }

    private Map<String, String> tokenMap(CollectorZone zone, ZoneState state, long collectedAmount,
                                         Long completedStage, long milestoneValue, World world, Player player) {
        long goal = this.effectiveGoal(zone, state);
        long percent = Math.max(0L, Math.min(100L, state.progress() * 100L / goal));
        long remaining = Math.max(0L, goal - state.progress());
        long worldBorderSize = world == null ? 0L : Math.round(world.getWorldBorder().getSize());
        UUID playerId = player == null ? null : player.getUniqueId();
        long contributed = playerId == null ? 0L : this.playerContributed(zone.id(), playerId);
        Map<String, String> map = new HashMap<String, String>();
        map.put("collector_stage", Long.toString(this.visibleStage(zone, state)));
        map.put("collector_progress", Long.toString(state.progress()));
        map.put("collector_goal", Long.toString(goal));
        map.put("collector_percent", Long.toString(percent));
        map.put("collector_remaining", Long.toString(remaining));
        map.put("collector_expansion", Long.toString(zone.progressSettings().expansion()));
        map.put("collector_milestone", Long.toString(milestoneValue));
        map.put("collector_completed_stage", completedStage == null ? "" : Long.toString(completedStage));
        map.put("collector_collected_amount", Long.toString(collectedAmount));
        map.put("worldborder_size", Long.toString(worldBorderSize));
        map.put("zone_id", zone.id());
        map.put("zone_name", zone.displayName());
        map.put("zone_world", zone.region().world());
        map.put("zone_mode", zone.mode().name());
        map.put("player_name", player == null ? "" : player.getName());
        map.put("player_uuid", playerId == null ? "" : playerId.toString());
        map.put("player_contributed", Long.toString(contributed));
        return map;
    }

    private long visibleStage(CollectorZone zone, ZoneState state) {
        return zone.progressSettings().useStages() ? state.stage() : 1L;
    }

    private long effectiveGoal(CollectorZone zone, ZoneState state) {
        return zone.progressSettings().useStages()
                ? Math.max(1L, state.goal())
                : Math.max(1L, zone.progressSettings().initialGoal());
    }

    private void normalizeProgressDataForZone(CollectorZone zone, ZoneProgressData progressData) {
        if (zone.progressSettings().useStages()) {
            return;
        }
        this.normalizeCyclicState(zone, progressData.globalState());
        for (ZonePlayerState playerState : progressData.playerStates().values()) {
            this.normalizeCyclicState(zone, playerState.state());
        }
    }

    private void normalizeCyclicState(CollectorZone zone, ZoneState state) {
        long fixedGoal = Math.max(1L, zone.progressSettings().initialGoal());
        state.setGoal(fixedGoal);
        state.setStage(1L);
        if (state.progress() < 0L) {
            state.setProgress(0L);
        } else if (state.progress() >= fixedGoal) {
            state.setProgress(state.progress() % fixedGoal);
        }
    }

    private void rebuildChunkIndex() {
        this.chunkIndex.clear();
        for (CollectorZone zone : this.zones.values()) {
            if (!zone.enabled()) {
                continue;
            }
            for (int chunkX = zone.region().minChunkX(); chunkX <= zone.region().maxChunkX(); chunkX++) {
                for (int chunkZ = zone.region().minChunkZ(); chunkZ <= zone.region().maxChunkZ(); chunkZ++) {
                    ChunkKey key = new ChunkKey(zone.region().world(), chunkX, chunkZ);
                    List<CollectorZone> indexed = this.chunkIndex.get(key);
                    if (indexed == null) {
                        indexed = new ArrayList<CollectorZone>();
                        this.chunkIndex.put(key, indexed);
                    }
                    indexed.add(zone);
                }
            }
        }
    }

    private String applyWorldborderAliases(String input, CollectorZone zone, World zoneWorld) {
        String defaultWorldName = zoneWorld == null ? zone.region().world() : zoneWorld.getName();
        String rendered = input.replace("%worldborder_size%", Long.toString(this.resolveWorldborderSize(defaultWorldName)));
        Matcher matcher = WORLDBORDER_ALIAS.matcher(rendered);
        StringBuffer output = new StringBuffer();
        while (matcher.find()) {
            String worldName = matcher.group(1);
            long size = this.resolveWorldborderSize(worldName);
            matcher.appendReplacement(output, Matcher.quoteReplacement(Long.toString(size)));
        }
        matcher.appendTail(output);
        return output.toString();
    }

    private String applyExternalPlaceholders(String rendered, Player player) {
        if (!this.config().parseExternalPlaceholderApi()) {
            return rendered;
        }
        if (!this.plugin.getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return rendered;
        }
        try {
            Class<?> apiClass = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
            Method method;
            try {
                method = apiClass.getMethod("setPlaceholders", OfflinePlayer.class, String.class);
            } catch (NoSuchMethodException ignored) {
                method = apiClass.getMethod("setPlaceholders", Player.class, String.class);
            }
            Object result = method.invoke(null, player, rendered);
            return result instanceof String ? (String) result : rendered;
        } catch (Throwable ignored) {
            return rendered;
        }
    }

    private long resolveWorldborderSize(String worldName) {
        if (isBlank(worldName)) {
            return 0L;
        }
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return 0L;
        }
        return Math.round(world.getWorldBorder().getSize());
    }

    private static String normalizeCommand(String raw) {
        String trimmed = raw.trim();
        return trimmed.startsWith("/") ? trimmed.substring(1) : trimmed;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    public static final class ZoneSnapshot {
        private final String zoneId;
        private final String displayName;
        private final ZoneMode mode;
        private final long stage;
        private final long progress;
        private final long goal;
        private final long percent;
        private final long remaining;
        private final long expansion;
        private final long worldborderSize;
        private final long playerContributed;

        public ZoneSnapshot(String zoneId, String displayName, ZoneMode mode, long stage, long progress,
                            long goal, long percent, long remaining, long expansion, long worldborderSize,
                            long playerContributed) {
            this.zoneId = zoneId;
            this.displayName = displayName;
            this.mode = mode;
            this.stage = stage;
            this.progress = progress;
            this.goal = goal;
            this.percent = percent;
            this.remaining = remaining;
            this.expansion = expansion;
            this.worldborderSize = worldborderSize;
            this.playerContributed = playerContributed;
        }

        public String zoneId() {
            return this.zoneId;
        }

        public String displayName() {
            return this.displayName;
        }

        public ZoneMode mode() {
            return this.mode;
        }

        public long stage() {
            return this.stage;
        }

        public long progress() {
            return this.progress;
        }

        public long goal() {
            return this.goal;
        }

        public long percent() {
            return this.percent;
        }

        public long remaining() {
            return this.remaining;
        }

        public long expansion() {
            return this.expansion;
        }

        public long worldborderSize() {
            return this.worldborderSize;
        }

        public long playerContributed() {
            return this.playerContributed;
        }
    }

    private static final class ZoneProgressSnapshot {
        private final ZoneState state;
        private final long contributed;

        private ZoneProgressSnapshot(ZoneState state, long contributed) {
            this.state = state;
            this.contributed = contributed;
        }

        private ZoneState state() {
            return this.state;
        }

        private long contributed() {
            return this.contributed;
        }
    }
}
