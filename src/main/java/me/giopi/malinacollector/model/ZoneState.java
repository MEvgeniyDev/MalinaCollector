/*
 * Decompiled with CFR 0.152.
 */
package me.giopi.malinacollector.model;

public final class ZoneState {
    private long stage;
    private long progress;
    private long goal;
    private long lastMilestone;
    private long totalCollected;
    private long updatedAt;

    public ZoneState(long stage, long progress, long goal, long lastMilestone, long totalCollected, long updatedAt) {
        this.stage = stage;
        this.progress = progress;
        this.goal = goal;
        this.lastMilestone = lastMilestone;
        this.totalCollected = totalCollected;
        this.updatedAt = updatedAt;
    }

    public static ZoneState createDefault(long initialGoal) {
        long now = System.currentTimeMillis();
        return new ZoneState(1L, 0L, Math.max(1L, initialGoal), 0L, 0L, now);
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

    public long lastMilestone() {
        return this.lastMilestone;
    }

    public long totalCollected() {
        return this.totalCollected;
    }

    public long updatedAt() {
        return this.updatedAt;
    }

    public void setStage(long stage) {
        this.stage = stage;
    }

    public void setProgress(long progress) {
        this.progress = progress;
    }

    public void setGoal(long goal) {
        this.goal = goal;
    }

    public void setLastMilestone(long lastMilestone) {
        this.lastMilestone = lastMilestone;
    }

    public void setTotalCollected(long totalCollected) {
        this.totalCollected = totalCollected;
    }

    public void touch() {
        this.updatedAt = System.currentTimeMillis();
    }

    public ZoneState copy() {
        return new ZoneState(this.stage, this.progress, this.goal, this.lastMilestone, this.totalCollected, this.updatedAt);
    }
}

