/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.Chunk
 *  org.bukkit.Material
 *  org.bukkit.NamespacedKey
 *  org.bukkit.World
 *  org.bukkit.entity.Entity
 *  org.bukkit.entity.Item
 *  org.bukkit.inventory.ItemStack
 *  org.bukkit.persistence.PersistentDataType
 *  org.bukkit.plugin.Plugin
 *  org.bukkit.plugin.java.JavaPlugin
 */
package me.giopi.malinacollector.runtime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import me.giopi.malinacollector.model.CollectorZone;
import me.giopi.malinacollector.model.ZoneMode;
import me.giopi.malinacollector.runtime.FoliaCompat;
import me.giopi.malinacollector.service.CollectorService;
import me.giopi.malinacollector.util.ChunkKey;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public final class CollectorRuntime {
    private static final String PDC_DROPPER_KEY = "mc_dropper";
    private final JavaPlugin plugin;
    private final CollectorService collectorService;
    private final NamespacedKey keyDropper;
    private final Object pendingLock = new Object();
    private final Map<String, Integer> pendingGlobalByZone = new HashMap<String, Integer>();
    private final Map<String, Map<UUID, Integer>> pendingPersonalByZone = new HashMap<String, Map<UUID, Integer>>();
    private FoliaCompat.TaskHandle scanTask;
    private FoliaCompat.TaskHandle applyTask;
    private int chunkCursor;

    public CollectorRuntime(JavaPlugin plugin, CollectorService collectorService) {
        this.plugin = plugin;
        this.collectorService = collectorService;
        this.keyDropper = new NamespacedKey((Plugin)plugin, PDC_DROPPER_KEY);
    }

    public void start(long scanInterval, long applyInterval) {
        this.stop();
        long scan = Math.max(1L, scanInterval);
        long apply = Math.max(1L, applyInterval);
        this.scanTask = FoliaCompat.runGlobalTimer(this.plugin, this::scan, scan, scan);
        this.applyTask = FoliaCompat.runGlobalTimer(this.plugin, this::flushPending, apply, apply);
    }

    public void restart(long scanInterval, long applyInterval) {
        this.start(scanInterval, applyInterval);
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void stop() {
        Object lock;
        this.flushPending();
        if (this.scanTask != null) {
            this.scanTask.cancel();
            this.scanTask = null;
        }
        if (this.applyTask != null) {
            this.applyTask.cancel();
            this.applyTask = null;
        }
        Object object = lock = this.pendingLock;
        synchronized (object) {
            this.pendingGlobalByZone.clear();
            this.pendingPersonalByZone.clear();
        }
        this.chunkCursor = 0;
    }

    public void bindDropOwner(Item item, UUID playerId) {
        if (item == null || playerId == null) {
            return;
        }
        try {
            item.setThrower(playerId);
        }
        catch (Throwable throwable) {
            // empty catch block
        }
        try {
            item.setOwner(playerId);
        }
        catch (Throwable throwable) {
            // empty catch block
        }
        try {
            item.getPersistentDataContainer().set(this.keyDropper, PersistentDataType.STRING, playerId.toString());
        }
        catch (Throwable throwable) {
            // empty catch block
        }
    }

    private UUID resolveDropper(Item item) {
        if (item == null) {
            return null;
        }
        try {
            UUID thrower = item.getThrower();
            if (thrower != null) {
                return thrower;
            }
        }
        catch (Throwable thrower) {
            // empty catch block
        }
        try {
            String raw = (String)item.getPersistentDataContainer().get(this.keyDropper, PersistentDataType.STRING);
            if (raw != null && !raw.trim().isEmpty()) {
                return UUID.fromString(raw.trim());
            }
        }
        catch (Throwable raw) {
            // empty catch block
        }
        try {
            UUID owner = item.getOwner();
            if (owner != null) {
                return owner;
            }
        }
        catch (Throwable throwable) {
            // empty catch block
        }
        return null;
    }

    private void scan() {
        ArrayList<ChunkKey> chunks = new ArrayList<ChunkKey>(this.collectorService.indexedChunks());
        if (chunks.isEmpty()) {
            return;
        }
        int maxItems = Math.max(1, this.collectorService.config().maxItemsPerTick());
        AtomicInteger budget = new AtomicInteger(maxItems);
        int total = chunks.size();
        if (this.chunkCursor >= total) {
            this.chunkCursor = 0;
        }
        int toProcess = Math.min(total, Math.max(1, maxItems));
        for (int i = 0; i < toProcess && budget.get() > 0; ++i) {
            ChunkKey chunkKey = chunks.get(this.chunkCursor);
            this.chunkCursor = (this.chunkCursor + 1) % total;
            World world = Bukkit.getWorld((String)chunkKey.world());
            if (world == null) continue;
            FoliaCompat.executeRegion(this.plugin, world, chunkKey.chunkX(), chunkKey.chunkZ(), () -> this.scanChunk(chunkKey, world, budget));
        }
    }

    private void scanChunk(ChunkKey chunkKey, World world, AtomicInteger budget) {
        if (budget.get() <= 0) {
            return;
        }
        if (world == null || !world.isChunkLoaded(chunkKey.chunkX(), chunkKey.chunkZ())) {
            return;
        }
        Chunk chunk = world.getChunkAt(chunkKey.chunkX(), chunkKey.chunkZ());
        List<CollectorZone> zones = this.collectorService.zonesInChunk(chunkKey.world(), chunkKey.chunkX(), chunkKey.chunkZ());
        if (zones.isEmpty()) {
            return;
        }
        for (Entity entity : chunk.getEntities()) {
            CollectorZone zone;
            Material material;
            Item item;
            if (budget.get() <= 0) {
                return;
            }
            if (!(entity instanceof Item) || !(item = (Item)entity).isValid() || item.isDead()) continue;
            int allowed = budget.getAndDecrement();
            if (allowed <= 0) {
                return;
            }
            ItemStack stack = item.getItemStack();
            if (stack == null || (material = stack.getType()) == null || material.isAir() || (zone = this.collectorService.matchZoneForItem(zones, item.getLocation(), material)) == null) continue;
            int amount = Math.max(1, stack.getAmount());
            if (zone.mode() == ZoneMode.GLOBAL) {
                item.remove();
                this.addGlobal(zone.id(), amount);
                continue;
            }
            UUID playerId = this.resolveDropper(item);
            if (playerId == null) continue;
            item.remove();
            this.addPersonal(zone.id(), playerId, amount);
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void addGlobal(String zoneId, int amount) {
        Object lock;
        Object object = lock = this.pendingLock;
        synchronized (object) {
            this.pendingGlobalByZone.merge(zoneId, amount, Integer::sum);
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void addPersonal(String zoneId, UUID playerId, int amount) {
        Object lock;
        Object object = lock = this.pendingLock;
        synchronized (object) {
            this.pendingPersonalByZone.computeIfAbsent(zoneId, ignored -> new HashMap<UUID, Integer>()).merge(playerId, amount, Integer::sum);
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void flushPending() {
        World world;
        CollectorZone zone;
        HashMap<String, Map<UUID, Integer>> personals;
        HashMap<String, Integer> globals;
        synchronized (this.pendingLock) {
            if (this.pendingGlobalByZone.isEmpty() && this.pendingPersonalByZone.isEmpty()) {
                return;
            }
            globals = new HashMap<String, Integer>(this.pendingGlobalByZone);
            personals = new HashMap<String, Map<UUID, Integer>>();
            for (Map.Entry<String, Map<UUID, Integer>> e : this.pendingPersonalByZone.entrySet()) {
                personals.put(e.getKey(), new HashMap<UUID, Integer>(e.getValue()));
            }
            this.pendingGlobalByZone.clear();
            this.pendingPersonalByZone.clear();
        }
        for (Map.Entry<String, Integer> entry : globals.entrySet()) {
            zone = this.collectorService.zoneById(entry.getKey());
            if (zone == null || (world = Bukkit.getWorld((String)zone.region().world())) == null) continue;
            try {
                this.collectorService.collectGlobal(zone, entry.getValue(), world);
            }
            catch (Exception ex) {
                this.plugin.getLogger().severe("Failed to apply global collection for zone " + zone.id() + ": " + ex.getMessage());
            }
        }
        for (Map.Entry<String, Map<UUID, Integer>> entry : personals.entrySet()) {
            zone = this.collectorService.zoneById(entry.getKey());
            if (zone == null || (world = Bukkit.getWorld((String)zone.region().world())) == null) continue;
            for (Map.Entry<UUID, Integer> playerEntry : entry.getValue().entrySet()) {
                try {
                    this.collectorService.collectPersonal(zone, playerEntry.getKey(), playerEntry.getValue(), world);
                }
                catch (Exception ex) {
                    this.plugin.getLogger().severe("Failed to apply personal collection for zone " + zone.id() + " player " + String.valueOf(playerEntry.getKey()) + ": " + ex.getMessage());
                }
            }
        }
    }
}
