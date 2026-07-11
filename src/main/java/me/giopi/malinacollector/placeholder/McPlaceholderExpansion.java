package me.giopi.malinacollector.placeholder;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import me.giopi.malinacollector.model.CollectorZone;
import me.giopi.malinacollector.model.ZoneMode;
import me.giopi.malinacollector.service.CollectorService;
import org.bukkit.entity.Player;

public final class McPlaceholderExpansion extends PlaceholderExpansion {
    private static final List<String> METRICS = Collections.unmodifiableList(Arrays.asList(
            "worldborder_size",
            "progress",
            "goal",
            "stage",
            "percent",
            "remaining",
            "expansion",
            "mode",
            "player_contributed",
            "player_stage",
            "player_percent"));

    private final CollectorService collectorService;

    public McPlaceholderExpansion(CollectorService collectorService) {
        this.collectorService = collectorService;
    }

    @Override
    public String getIdentifier() {
        return "mc";
    }

    @Override
    public String getAuthor() {
        return "MEvgeniy";
    }

    @Override
    public String getVersion() {
        return "26.4.11";
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public boolean canRegister() {
        return true;
    }

    @Override
    public String onPlaceholderRequest(Player player, String params) {
        if (isBlank(params)) {
            return null;
        }
        Parsed parsed = this.parse(params);
        if (parsed == null) {
            return null;
        }
        CollectorZone zone = this.collectorService.zoneById(parsed.zoneId());
        if (zone == null) {
            zone = this.collectorService.resolveZone(parsed.zoneId());
        }
        if (zone == null) {
            return null;
        }
        ZoneMode mode = zone.mode();
        CollectorService.ZoneSnapshot snapshot = player == null
                ? this.collectorService.snapshotForPlayer(zone, null)
                : this.collectorService.snapshotForPlayer(zone, player.getUniqueId());
        CollectorService.ZoneSnapshot fallback = this.collectorService.snapshot(zone);

        String metric = parsed.metric();
        if ("mode".equals(metric)) {
            return mode.name();
        }
        if ("expansion".equals(metric)) {
            return Long.toString(fallback.expansion());
        }
        if ("worldborder_size".equals(metric)) {
            return Long.toString(fallback.worldborderSize());
        }
        if ("player_contributed".equals(metric)) {
            return mode == ZoneMode.PERSONAL ? Long.toString(snapshot.playerContributed()) : "0";
        }
        if ("player_stage".equals(metric)) {
            return mode == ZoneMode.PERSONAL ? Long.toString(snapshot.stage()) : "0";
        }
        if ("player_percent".equals(metric)) {
            return mode == ZoneMode.PERSONAL ? Long.toString(snapshot.percent()) : "0";
        }
        if ("progress".equals(metric)) {
            return this.resolveMain(mode, player, snapshot.progress(), fallback.progress());
        }
        if ("goal".equals(metric)) {
            return this.resolveMain(mode, player, snapshot.goal(), fallback.goal());
        }
        if ("stage".equals(metric)) {
            return this.resolveMain(mode, player, snapshot.stage(), fallback.stage());
        }
        if ("percent".equals(metric)) {
            return this.resolveMain(mode, player, snapshot.percent(), fallback.percent());
        }
        if ("remaining".equals(metric)) {
            return this.resolveMain(mode, player, snapshot.remaining(), fallback.remaining());
        }
        return null;
    }

    private String resolveMain(ZoneMode mode, Player player, long personalValue, long globalValue) {
        if (mode == ZoneMode.GLOBAL) {
            return Long.toString(globalValue);
        }
        if (player == null) {
            return "0";
        }
        return Long.toString(personalValue);
    }

    private Parsed parse(String params) {
        for (String metric : METRICS) {
            String suffix = "_" + metric;
            if (!params.endsWith(suffix)) {
                continue;
            }
            String zoneId = params.substring(0, params.length() - suffix.length());
            if (isBlank(zoneId)) {
                return null;
            }
            return new Parsed(zoneId, metric);
        }
        return null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static final class Parsed {
        private final String zoneId;
        private final String metric;

        private Parsed(String zoneId, String metric) {
            this.zoneId = zoneId;
            this.metric = metric;
        }

        private String zoneId() {
            return this.zoneId;
        }

        private String metric() {
            return this.metric;
        }
    }
}
