package me.giopi.malinacollector.model;

import org.bukkit.Location;
import org.bukkit.World;

public final class RegionBox {
    private final String world;
    private final double minX;
    private final double maxX;
    private final double minY;
    private final double maxY;
    private final double minZ;
    private final double maxZ;
    private final double centerX;
    private final double centerY;
    private final double centerZ;

    public RegionBox(String world, double minX, double maxX, double minY, double maxY,
                     double minZ, double maxZ, double centerX, double centerY, double centerZ) {
        this.world = world;
        this.minX = minX;
        this.maxX = maxX;
        this.minY = minY;
        this.maxY = maxY;
        this.minZ = minZ;
        this.maxZ = maxZ;
        this.centerX = centerX;
        this.centerY = centerY;
        this.centerZ = centerZ;
    }

    public static RegionBox fromLocations(Location first, Location second) {
        String worldName = first.getWorld() == null ? "" : first.getWorld().getName();
        int minBlockX = Math.min(first.getBlockX(), second.getBlockX());
        int maxBlockX = Math.max(first.getBlockX(), second.getBlockX());
        int minBlockY = Math.min(first.getBlockY(), second.getBlockY());
        int maxBlockY = Math.max(first.getBlockY(), second.getBlockY());
        int minBlockZ = Math.min(first.getBlockZ(), second.getBlockZ());
        int maxBlockZ = Math.max(first.getBlockZ(), second.getBlockZ());
        double minX = minBlockX;
        double maxX = maxBlockX + 1.0D;
        double minY = minBlockY;
        double maxY = maxBlockY + 1.0D;
        double minZ = minBlockZ;
        double maxZ = maxBlockZ + 1.0D;
        return new RegionBox(worldName, minX, maxX, minY, maxY, minZ, maxZ,
                (minX + maxX) / 2.0D, (minY + maxY) / 2.0D, (minZ + maxZ) / 2.0D);
    }

    public String world() { return this.world; }
    public double minX() { return this.minX; }
    public double maxX() { return this.maxX; }
    public double minY() { return this.minY; }
    public double maxY() { return this.maxY; }
    public double minZ() { return this.minZ; }
    public double maxZ() { return this.maxZ; }
    public double centerX() { return this.centerX; }
    public double centerY() { return this.centerY; }
    public double centerZ() { return this.centerZ; }

    public boolean contains(Location location) {
        World locationWorld = location.getWorld();
        if (locationWorld == null || !locationWorld.getName().equals(this.world)) {
            return false;
        }
        double x = location.getX();
        double y = location.getY();
        double z = location.getZ();
        return x >= this.minX && x < this.maxX && y >= this.minY && y < this.maxY && z >= this.minZ && z < this.maxZ;
    }

    public int minChunkX() {
        return ((int) Math.floor(this.minX)) >> 4;
    }

    public int maxChunkX() {
        return ((int) Math.floor(this.maxX - 1.0D)) >> 4;
    }

    public int minChunkZ() {
        return ((int) Math.floor(this.minZ)) >> 4;
    }

    public int maxChunkZ() {
        return ((int) Math.floor(this.maxZ - 1.0D)) >> 4;
    }
}
