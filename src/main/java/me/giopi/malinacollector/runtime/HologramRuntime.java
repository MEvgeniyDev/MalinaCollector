package me.giopi.malinacollector.runtime;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import me.giopi.malinacollector.config.ConfigService;
import me.giopi.malinacollector.model.CollectorZone;
import me.giopi.malinacollector.model.ZoneMode;
import me.giopi.malinacollector.service.CollectorService;
import me.giopi.malinacollector.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Version-neutral hologram runtime.
 *
 * <p>This backend uses invisible marker ArmorStands only, while still removing
 * older tagged hologram entities left by previous versions.</p>
 */
public final class HologramRuntime {
    private static final String TAG_HOLOGRAM = "malina_collector_hologram";
    private static final String TAG_PERSONAL = "malina_collector_personal";
    private static final String TAG_ZONE_PREFIX = "malina_collector_zone:";
    private static final String TAG_LINE_PREFIX = "malina_collector_line:";
    private static final double LINE_SPACING = 0.28D;

    private final JavaPlugin plugin;
    private final CollectorService collectorService;
    private final ConfigService configService;
    private final NamespacedKey keyMarker;
    private final NamespacedKey keyZone;
    private final NamespacedKey keyLine;
    private final Map<String, List<ArmorStand>> standsByZone = new ConcurrentHashMap<String, List<ArmorStand>>();
    private final Map<String, List<ArmorStand>> personalStands = new ConcurrentHashMap<String, List<ArmorStand>>();
    private final Map<String, Long> lastUpdateTick = new ConcurrentHashMap<String, Long>();
    private final Map<String, Long> personalLastUpdateTick = new ConcurrentHashMap<String, Long>();
    private final Map<String, Long> personalFallbackCooldown = new ConcurrentHashMap<String, Long>();
    private final Set<String> dirtyZones = ConcurrentHashMap.newKeySet();
    private FoliaCompat.TaskHandle task;
    private long tickCounter;

    public HologramRuntime(JavaPlugin plugin, CollectorService collectorService, ConfigService configService) {
        this.plugin = plugin;
        this.collectorService = collectorService;
        this.configService = configService;
        this.keyMarker = new NamespacedKey(plugin, "holo-marker");
        this.keyZone = new NamespacedKey(plugin, "holo-zone");
        this.keyLine = new NamespacedKey(plugin, "holo-line");
    }

    public void start() {
        this.stop();
        this.cleanupTaggedHologramsFromWorlds(null);
        this.syncAll();
        long period = Math.max(1L, this.configService.config().hologramCollectUpdateTicks());
        this.task = FoliaCompat.runGlobalTimer(this.plugin, new Runnable() {
            @Override
            public void run() {
                tick();
            }
        }, 20L, period);
    }

    public void stop() {
        if (this.task != null) {
            this.task.cancel();
            this.task = null;
        }
        this.removeAll();
        this.dirtyZones.clear();
    }

    public void reload() {
        this.removeAll();
        this.cleanupTaggedHologramsFromWorlds(null);
        this.syncAll();
    }

    public void syncAll() {
        try {
            Collection<CollectorZone> zones = this.collectorService.zones();
            for (CollectorZone zone : zones) {
                this.syncZone(zone.id());
            }
        } catch (Throwable t) {
            this.plugin.getLogger().warning("Failed to sync holograms: " + t.getMessage());
        }
    }

    public void syncZone(String zoneId) {
        CollectorZone zone = this.collectorService.zoneById(zoneId);
        if (zone == null) {
            this.removeZone(zoneId);
            return;
        }
        CollectorZone.ZoneHologramSettings settings = zone.hologramSettings();
        if (settings == null || !settings.enabled()) {
            this.removeZone(zoneId);
            return;
        }
        if (zone.mode() == ZoneMode.PERSONAL) {
            this.removeGlobal(zoneId);
            return;
        }
        final Location base = this.location(settings, zone);
        if (base == null) {
            return;
        }
        FoliaCompat.executeRegion(this.plugin, base, new Runnable() {
            @Override
            public void run() {
                syncZoneAtLocation(zone, base);
            }
        });
    }

    public void removeZone(String zoneId) {
        this.removeGlobal(zoneId);
        this.removePersonalByZone(zoneId);
        this.cleanupTaggedHologramsFromWorlds(zoneId);
        this.lastUpdateTick.remove(zoneId);
        this.dirtyZones.remove(zoneId);
    }

    public void markDirty(String zoneId) {
        if (zoneId != null) {
            this.dirtyZones.add(zoneId);
        }
    }

    public void pushPersonalFallback(CollectorZone zone, Player player, CollectorService.ZoneSnapshot snapshot) {
        if (zone == null || zone.mode() != ZoneMode.PERSONAL || player == null || snapshot == null) {
            return;
        }
        this.markDirty(zone.id());
        CollectorZone.ZoneHologramSettings settings = zone.hologramSettings();
        Location base = settings == null ? null : this.location(settings, zone);
        if (settings != null && settings.enabled() && base != null) {
            this.showPersonalViewerHologram(zone, player, base);
        }

        String cooldownKey = personalKey(zone.id(), player.getUniqueId());
        long minDelta = Math.max(1L, this.configService.config().hologramCollectUpdateTicks());
        Long last = this.personalFallbackCooldown.get(cooldownKey);
        if (last != null && this.tickCounter - last.longValue() < minDelta) {
            return;
        }
        String line = "{#66CDAA}[" + zone.displayName() + "] {#FFFFFF}"
                + snapshot.progress() + "/" + snapshot.goal()
                + " {#7f8c8d}| {#FFFFFF}" + snapshot.percent() + "%";
        TextUtil.sendActionBar(player, line);
        this.personalFallbackCooldown.put(cooldownKey, this.tickCounter);
    }

    private void tick() {
        ++this.tickCounter;
        if (!this.dirtyZones.isEmpty()) {
            List<String> dirty = new ArrayList<String>(this.dirtyZones);
            for (String zoneId : dirty) {
                this.syncZone(zoneId);
            }
        }
        for (CollectorZone zone : this.collectorService.zones()) {
            CollectorZone.ZoneHologramSettings settings = zone.hologramSettings();
            if (settings == null || !settings.enabled()) {
                this.removeZone(zone.id());
                continue;
            }
            if (zone.mode() == ZoneMode.PERSONAL) {
                this.tickPersonalZone(zone);
                continue;
            }
            long last = getLong(this.lastUpdateTick, zone.id());
            long interval = Math.max(1L, settings.updateTicks());
            if (this.tickCounter - last < interval && !this.dirtyZones.contains(zone.id())) {
                continue;
            }
            this.syncZone(zone.id());
            this.lastUpdateTick.put(zone.id(), this.tickCounter);
            this.dirtyZones.remove(zone.id());
        }
    }

    private void tickPersonalZone(CollectorZone zone) {
        CollectorZone.ZoneHologramSettings settings = zone.hologramSettings();
        Location base = this.location(settings, zone);
        if (base == null || base.getWorld() == null) {
            this.removePersonalByZone(zone.id());
            return;
        }
        World world = base.getWorld();
        boolean dirty = this.dirtyZones.contains(zone.id());
        long dirtyInterval = Math.max(1L, this.configService.config().hologramCollectUpdateTicks());
        long regularInterval = Math.max(1L, settings.updateTicks());
        Set<String> activeKeys = new HashSet<String>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player == null || !player.isOnline() || !world.equals(player.getWorld())) {
                continue;
            }
            String key = personalKey(zone.id(), player.getUniqueId());
            activeKeys.add(key);
            long last = getLong(this.personalLastUpdateTick, key);
            boolean shouldUpdate = dirty || !this.personalStands.containsKey(key) || this.tickCounter - last >= regularInterval;
            if (dirty && this.tickCounter - last < dirtyInterval && this.personalStands.containsKey(key)) {
                shouldUpdate = false;
            }
            if (shouldUpdate) {
                this.showPersonalViewerHologram(zone, player, base);
            }
        }
        String prefix = zone.id() + ":";
        List<String> knownKeys = new ArrayList<String>(this.personalStands.keySet());
        for (String key : knownKeys) {
            if (key.startsWith(prefix) && !activeKeys.contains(key)) {
                this.removePersonalKey(key);
            }
        }
        if (dirty && !activeKeys.isEmpty()) {
            this.dirtyZones.remove(zone.id());
        }
    }

    private void showPersonalViewerHologram(final CollectorZone zone, final Player viewer, final Location baseLocation) {
        FoliaCompat.executeRegion(this.plugin, baseLocation, new Runnable() {
            @Override
            public void run() {
                showPersonalViewerHologramNow(zone, viewer, baseLocation);
            }
        });
    }

    private void showPersonalViewerHologramNow(CollectorZone zone, Player viewer, Location baseLocation) {
        if (viewer == null || !viewer.isOnline()) {
            return;
        }
        CollectorZone.ZoneHologramSettings settings = zone.hologramSettings();
        List<String> lines = settings.lines();
        if (lines == null || lines.isEmpty()) {
            return;
        }
        World world = baseLocation.getWorld();
        if (world == null || !world.equals(viewer.getWorld())) {
            return;
        }
        String key = personalKey(zone.id(), viewer.getUniqueId());
        List<ArmorStand> stands = this.personalStands.get(key);
        if (!this.hasValidStandSet(stands, lines.size())) {
            this.removePersonalKey(key);
            stands = this.spawnPersonalStands(zone, viewer, world, baseLocation, lines, settings);
            this.personalStands.put(key, stands);
        }
        if (stands == null) {
            return;
        }
        for (int i = 0; i < lines.size(); i++) {
            ArmorStand stand = stands.get(i);
            if (stand == null || !stand.isValid()) {
                this.removePersonalKey(key);
                stands = this.spawnPersonalStands(zone, viewer, world, baseLocation, lines, settings);
                this.personalStands.put(key, stands);
                break;
            }
            Location target = baseLocation.clone().add(0.0D, -LINE_SPACING * i, 0.0D);
            String rendered = this.collectorService.renderZoneTemplateForPlayer(zone, viewer, lines.get(i));
            try {
                updateStand(stand, rendered, target);
                this.updateViewerVisibility(stand, viewer);
            } catch (Throwable t) {
                this.plugin.getLogger().warning("Failed to update personal hologram for zone " + zone.id() + ": " + t.getMessage());
                this.removePersonalKey(key);
                return;
            }
        }
        this.personalLastUpdateTick.put(key, this.tickCounter);
    }

    private List<ArmorStand> spawnPersonalStands(CollectorZone zone, Player viewer, World world, Location base,
                                                 List<String> lines, CollectorZone.ZoneHologramSettings settings) {
        List<ArmorStand> spawned = new ArrayList<ArmorStand>();
        for (int i = 0; i < lines.size(); i++) {
            Location target = base.clone().add(0.0D, -LINE_SPACING * i, 0.0D);
            String rendered = this.collectorService.renderZoneTemplateForPlayer(zone, viewer, lines.get(i));
            try {
                ArmorStand stand = spawnStand(world, target);
                configureStand(stand, zone, i, rendered, true);
                this.updateViewerVisibility(stand, viewer);
                spawned.add(stand);
            } catch (Throwable t) {
                this.plugin.getLogger().warning("Failed to spawn personal hologram for zone " + zone.id() + ": " + t.getMessage());
                break;
            }
        }
        return spawned;
    }

    private void syncZoneAtLocation(CollectorZone zone, Location location) {
        CollectorZone.ZoneHologramSettings settings = zone.hologramSettings();
        if (settings == null || !settings.enabled()) {
            return;
        }
        List<String> lines = settings.lines();
        if (lines == null || lines.isEmpty()) {
            this.removeGlobal(zone.id());
            return;
        }
        List<ArmorStand> stands = this.standsByZone.get(zone.id());
        if (this.tryUpdateInPlace(zone, location, lines, stands)) {
            return;
        }
        this.removeGlobal(zone.id());
        List<ArmorStand> spawned = new ArrayList<ArmorStand>();
        World world = location.getWorld();
        if (world == null) {
            return;
        }
        for (int i = 0; i < lines.size(); i++) {
            String rendered = this.collectorService.renderZoneTemplate(zone, lines.get(i));
            Location target = location.clone().add(0.0D, -LINE_SPACING * i, 0.0D);
            try {
                ArmorStand stand = spawnStand(world, target);
                configureStand(stand, zone, i, rendered, false);
                spawned.add(stand);
            } catch (Throwable t) {
                this.plugin.getLogger().warning("Failed to spawn hologram for zone " + zone.id() + ": " + t.getMessage());
                break;
            }
        }
        if (!spawned.isEmpty()) {
            this.standsByZone.put(zone.id(), spawned);
        }
    }

    private boolean tryUpdateInPlace(CollectorZone zone, Location location, List<String> lines, List<ArmorStand> stands) {
        World world = location.getWorld();
        if (world == null || stands == null || stands.size() != lines.size()) {
            return false;
        }
        for (int i = 0; i < lines.size(); i++) {
            String rendered = this.collectorService.renderZoneTemplate(zone, lines.get(i));
            Location target = location.clone().add(0.0D, -LINE_SPACING * i, 0.0D);
            ArmorStand current = stands.get(i);
            try {
                if (current == null || !current.isValid()) {
                    ArmorStand replacement = spawnStand(world, target);
                    configureStand(replacement, zone, i, rendered, false);
                    if (current != null) {
                        current.remove();
                    }
                    stands.set(i, replacement);
                    continue;
                }
                updateStand(current, rendered, target);
            } catch (Throwable t) {
                this.plugin.getLogger().warning("Failed to update hologram for zone " + zone.id() + ": " + t.getMessage());
                return false;
            }
        }
        this.standsByZone.put(zone.id(), stands);
        return true;
    }

    private ArmorStand spawnStand(World world, Location location) {
        return (ArmorStand) world.spawnEntity(location, EntityType.ARMOR_STAND);
    }

    private void configureStand(ArmorStand stand, CollectorZone zone, int lineIndex, String rendered, boolean personal) {
        stand.setVisible(false);
        stand.setGravity(false);
        stand.setSmall(true);
        stand.setBasePlate(false);
        stand.setArms(false);
        stand.setMarker(true);
        applyName(stand, rendered);
        stand.addScoreboardTag(TAG_HOLOGRAM);
        stand.addScoreboardTag(TAG_ZONE_PREFIX + zone.id());
        stand.addScoreboardTag(TAG_LINE_PREFIX + lineIndex);
        if (personal) {
            stand.addScoreboardTag(TAG_PERSONAL);
        }
        try {
            stand.getPersistentDataContainer().set(this.keyMarker, PersistentDataType.BYTE, (byte) 1);
            stand.getPersistentDataContainer().set(this.keyZone, PersistentDataType.STRING, zone.id());
            stand.getPersistentDataContainer().set(this.keyLine, PersistentDataType.INTEGER, lineIndex);
        } catch (Throwable ignored) {
        }
    }

    private void updateStand(ArmorStand stand, String rendered, Location target) {
        applyName(stand, rendered);
        if (this.needsTeleport(stand, target)) {
            stand.teleport(target);
        }
    }

    private static void applyName(ArmorStand stand, String rendered) {
        if (isBlank(TextUtil.stripColorSyntax(rendered))) {
            stand.setCustomName(" ");
            stand.setCustomNameVisible(false);
            return;
        }
        stand.setCustomName(TextUtil.colorize(rendered));
        stand.setCustomNameVisible(true);
    }

    private boolean needsTeleport(Entity entity, Location location) {
        Location current = entity.getLocation();
        if (current == null || current.getWorld() != location.getWorld()) {
            return true;
        }
        return current.distanceSquared(location) > 1.0E-4D;
    }

    private Location location(CollectorZone.ZoneHologramSettings settings, CollectorZone zone) {
        if (settings == null) {
            return null;
        }
        String worldName = settings.world();
        if (isBlank(worldName)) {
            worldName = zone.region().world();
        }
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return null;
        }
        return new Location(world, settings.x(), settings.y(), settings.z());
    }

    private boolean hasValidStandSet(List<ArmorStand> stands, int expectedSize) {
        if (stands == null || stands.size() != expectedSize) {
            return false;
        }
        for (ArmorStand stand : stands) {
            if (stand == null || !stand.isValid()) {
                return false;
            }
        }
        return true;
    }

    private void updateViewerVisibility(ArmorStand stand, Player viewer) {
        if (stand == null || !stand.isValid() || viewer == null) {
            return;
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            try {
                if (online.getUniqueId().equals(viewer.getUniqueId())) {
                    invokeEntityVisibility(online, "showEntity", stand);
                } else {
                    invokeEntityVisibility(online, "hideEntity", stand);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void invokeEntityVisibility(Player player, String methodName, Entity entity) throws Exception {
        Method method = Player.class.getMethod(methodName, Plugin.class, Entity.class);
        method.invoke(player, this.plugin, entity);
    }

    private void removeGlobal(String zoneId) {
        List<ArmorStand> stands = this.standsByZone.remove(zoneId);
        if (stands == null) {
            return;
        }
        for (final ArmorStand stand : stands) {
            if (stand == null) {
                continue;
            }
            try {
                if (!this.plugin.isEnabled()) {
                    stand.remove();
                } else {
                    FoliaCompat.executeEntity(this.plugin, stand, new Runnable() {
                        @Override
                        public void run() {
                            stand.remove();
                        }
                    });
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void removePersonalByZone(String zoneId) {
        String prefix = zoneId + ":";
        List<String> keys = new ArrayList<String>(this.personalStands.keySet());
        for (String key : keys) {
            if (key.startsWith(prefix)) {
                this.removePersonalKey(key);
            }
        }
    }

    private void removePersonalKey(String key) {
        List<ArmorStand> stands = this.personalStands.remove(key);
        this.personalLastUpdateTick.remove(key);
        this.personalFallbackCooldown.remove(key);
        if (stands == null) {
            return;
        }
        for (final ArmorStand stand : stands) {
            if (stand == null) {
                continue;
            }
            try {
                if (!this.plugin.isEnabled()) {
                    stand.remove();
                } else {
                    FoliaCompat.executeEntity(this.plugin, stand, new Runnable() {
                        @Override
                        public void run() {
                            stand.remove();
                        }
                    });
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void removeAll() {
        List<String> zoneIds = new ArrayList<String>(this.standsByZone.keySet());
        for (String zoneId : zoneIds) {
            this.removeGlobal(zoneId);
        }
        this.standsByZone.clear();
        List<String> keys = new ArrayList<String>(this.personalStands.keySet());
        for (String key : keys) {
            this.removePersonalKey(key);
        }
        this.personalStands.clear();
        this.lastUpdateTick.clear();
        this.personalLastUpdateTick.clear();
        this.personalFallbackCooldown.clear();
    }

    private void cleanupTaggedHologramsFromWorlds(String zoneId) {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (isManagedHologram(entity, zoneId)) {
                    try {
                        entity.remove();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }

    private boolean isManagedHologram(Entity entity, String zoneId) {
        if (entity == null) {
            return false;
        }
        try {
            Set<String> tags = entity.getScoreboardTags();
            if (tags.contains(TAG_HOLOGRAM)) {
                if (zoneId == null) {
                    return true;
                }
                return tags.contains(TAG_ZONE_PREFIX + zoneId);
            }
            if (zoneId != null && tags.contains(TAG_ZONE_PREFIX + zoneId)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            Byte marker = entity.getPersistentDataContainer().get(this.keyMarker, PersistentDataType.BYTE);
            if (marker != null && marker.byteValue() == 1) {
                if (zoneId == null) {
                    return true;
                }
                String storedZone = entity.getPersistentDataContainer().get(this.keyZone, PersistentDataType.STRING);
                return zoneId.equals(storedZone);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static long getLong(Map<String, Long> values, String key) {
        Long value = values.get(key);
        return value == null ? 0L : value.longValue();
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String personalKey(String zoneId, UUID playerId) {
        return zoneId + ":" + String.valueOf(playerId);
    }
}
