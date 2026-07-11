package me.giopi.malinacollector.util;

public final class ChunkKey {
    private final String world;
    private final int chunkX;
    private final int chunkZ;

    public ChunkKey(String world, int chunkX, int chunkZ) {
        this.world = world;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
    }

    public String world() { return this.world; }
    public int chunkX() { return this.chunkX; }
    public int chunkZ() { return this.chunkZ; }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ChunkKey)) {
            return false;
        }
        ChunkKey that = (ChunkKey) other;
        return this.chunkX == that.chunkX
                && this.chunkZ == that.chunkZ
                && (this.world == null ? that.world == null : this.world.equals(that.world));
    }

    @Override
    public int hashCode() {
        int result = this.world == null ? 0 : this.world.hashCode();
        result = 31 * result + this.chunkX;
        result = 31 * result + this.chunkZ;
        return result;
    }
}
