/*
 * Decompiled with CFR 0.152.
 */
package me.giopi.malinacollector.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import me.giopi.malinacollector.model.ZoneMode;
import me.giopi.malinacollector.model.ZonePlayerState;
import me.giopi.malinacollector.model.ZoneState;

public final class ZoneProgressData {
    private ZoneMode mode;
    private ZoneState globalState;
    private final Map<UUID, ZonePlayerState> playerStates;

    public ZoneProgressData(ZoneMode mode, ZoneState globalState, Map<UUID, ZonePlayerState> playerStates) {
        this.mode = mode;
        this.globalState = globalState;
        this.playerStates = new LinkedHashMap<UUID, ZonePlayerState>(playerStates);
    }

    public ZoneMode mode() {
        return this.mode;
    }

    public void setMode(ZoneMode mode) {
        this.mode = mode;
    }

    public ZoneState globalState() {
        return this.globalState;
    }

    public void setGlobalState(ZoneState globalState) {
        this.globalState = globalState;
    }

    public Map<UUID, ZonePlayerState> playerStates() {
        return this.playerStates;
    }

    public ZonePlayerState playerState(UUID playerId, long initialGoal) {
        return this.playerStates.computeIfAbsent(playerId, ignored -> new ZonePlayerState(ZoneState.createDefault(initialGoal), 0L));
    }

    public ZoneProgressData copy() {
        LinkedHashMap<UUID, ZonePlayerState> players = new LinkedHashMap<UUID, ZonePlayerState>();
        for (Map.Entry<UUID, ZonePlayerState> entry : this.playerStates.entrySet()) {
            players.put(entry.getKey(), entry.getValue().copy());
        }
        return new ZoneProgressData(this.mode, this.globalState.copy(), players);
    }
}

