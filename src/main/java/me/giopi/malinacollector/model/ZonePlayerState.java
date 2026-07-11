/*
 * Decompiled with CFR 0.152.
 */
package me.giopi.malinacollector.model;

import me.giopi.malinacollector.model.ZoneState;

public final class ZonePlayerState {
    private final ZoneState state;
    private long contributedTotal;

    public ZonePlayerState(ZoneState state, long contributedTotal) {
        this.state = state;
        this.contributedTotal = Math.max(0L, contributedTotal);
    }

    public ZoneState state() {
        return this.state;
    }

    public long contributedTotal() {
        return this.contributedTotal;
    }

    public void addContribution(long amount) {
        if (amount <= 0L) {
            return;
        }
        this.contributedTotal += amount;
    }

    public ZonePlayerState copy() {
        return new ZonePlayerState(this.state.copy(), this.contributedTotal);
    }
}

