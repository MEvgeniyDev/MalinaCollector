package me.giopi.malinacollector.command;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import me.giopi.malinacollector.MalinaCollectorPlugin;
import me.giopi.malinacollector.config.PluginConfig;
import me.giopi.malinacollector.model.CollectorZone;
import me.giopi.malinacollector.model.RegionBox;
import me.giopi.malinacollector.model.ZoneMode;
import me.giopi.malinacollector.runtime.EditSessionManager;
import me.giopi.malinacollector.service.CollectorService;
import me.giopi.malinacollector.util.TextUtil;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

public final class McCommandExecutor implements CommandExecutor, TabCompleter {
    private static final List<String> SUBCOMMANDS = Collections.unmodifiableList(Arrays.asList(
            "create", "edit", "save", "cancel", "remove", "list", "info", "hologram", "reload"));

    private final MalinaCollectorPlugin plugin;
    private final CollectorService collectorService;
    private final EditSessionManager editSessionManager;

    public McCommandExecutor(MalinaCollectorPlugin plugin, CollectorService collectorService, EditSessionManager editSessionManager) {
        this.plugin = plugin;
        this.collectorService = collectorService;
        this.editSessionManager = editSessionManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!this.hasPermission(sender, "use")) {
            this.send(sender, this.messages().noPermission(), emptyTokens());
            return true;
        }
        if (args.length == 0) {
            this.sendUsage(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        try {
            if ("create".equals(sub)) {
                return this.handleCreate(sender, args);
            }
            if ("edit".equals(sub)) {
                return this.handleEdit(sender, args);
            }
            if ("save".equals(sub)) {
                return this.handleSave(sender);
            }
            if ("cancel".equals(sub)) {
                return this.handleCancel(sender);
            }
            if ("remove".equals(sub)) {
                return this.handleRemove(sender, args);
            }
            if ("list".equals(sub)) {
                return this.handleList(sender);
            }
            if ("info".equals(sub)) {
                return this.handleInfo(sender, args);
            }
            if ("hologram".equals(sub)) {
                return this.handleHologram(sender, args);
            }
            if ("reload".equals(sub)) {
                return this.handleReload(sender);
            }
            this.send(sender, this.messages().unknownSubcommand(), emptyTokens());
            this.sendUsage(sender);
            return true;
        } catch (Exception ex) {
            this.plugin.getLogger().severe("Command execution error: " + ex.getMessage());
            this.send(sender, this.messages().dbError(), emptyTokens());
            return true;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return filterPrefix(SUBCOMMANDS, args[0]);
        }
        if (args.length >= 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if ("create".equals(sub) && args.length == 2) {
                return filterPrefix(Arrays.asList("global", "personal"), args[1]);
            }
            if ("hologram".equals(sub) && args.length == 3) {
                return filterPrefix(Arrays.asList("on", "off"), args[2]);
            }
            if ("edit".equals(sub) || "remove".equals(sub) || "info".equals(sub) || "hologram".equals(sub)) {
                List<String> zones = new ArrayList<String>();
                for (CollectorZone zone : this.collectorService.zones()) {
                    zones.add(zone.id());
                }
                return filterPrefix(zones, args[args.length - 1]);
            }
        }
        return Collections.emptyList();
    }

    private boolean handleCreate(CommandSender sender, String[] args) {
        if (!this.hasPermission(sender, "create")) {
            this.send(sender, this.messages().noPermission(), emptyTokens());
            return true;
        }
        Player player = this.requirePlayer(sender);
        if (player == null) {
            return true;
        }
        if (args.length < 3) {
            this.sendUsage(sender);
            return true;
        }
        ZoneMode mode = parseMode(args[1]);
        if (mode == null) {
            this.sendUsage(sender);
            return true;
        }
        String name = joinArgs(args, 2, args.length);
        if (isBlank(name)) {
            this.sendUsage(sender);
            return true;
        }
        if (this.collectorService.existsByNameOrId(name)) {
            CollectorZone exists = this.collectorService.resolveZone(name);
            this.send(sender, this.messages().zoneExists(), tokens(
                    "name", exists == null ? name : exists.displayName(),
                    "id", exists == null ? name : exists.id()));
            return true;
        }
        String zoneId = this.collectorService.createUniqueZoneId(name);
        this.editSessionManager.startSession(player, zoneId, name, mode, true, null);
        this.send(sender, this.messages().createStarted(), tokens("name", name, "id", zoneId));
        return true;
    }

    private boolean handleEdit(CommandSender sender, String[] args) {
        if (!this.hasPermission(sender, "edit")) {
            this.send(sender, this.messages().noPermission(), emptyTokens());
            return true;
        }
        Player player = this.requirePlayer(sender);
        if (player == null) {
            return true;
        }
        String zoneInput = joinArgs(args, 1, args.length);
        if (isBlank(zoneInput)) {
            this.sendUsage(sender);
            return true;
        }
        CollectorZone zone = this.collectorService.resolveZone(zoneInput);
        if (zone == null) {
            this.send(sender, this.messages().zoneNotFound(), tokens("name", zoneInput));
            return true;
        }
        this.editSessionManager.startSession(player, zone.id(), zone.displayName(), zone.mode(), false, zone.region());
        this.send(sender, this.messages().editStarted(), tokens("name", zone.displayName(), "id", zone.id()));
        return true;
    }

    private boolean handleSave(CommandSender sender) throws Exception {
        if (!this.hasPermission(sender, "save")) {
            this.send(sender, this.messages().noPermission(), emptyTokens());
            return true;
        }
        Player player = this.requirePlayer(sender);
        if (player == null) {
            return true;
        }
        EditSessionManager.SessionView session = this.editSessionManager.sessionView(player);
        if (session == null) {
            this.send(sender, this.messages().noEditSession(), emptyTokens());
            return true;
        }
        Location pos1 = session.pos1();
        Location pos2 = session.pos2();
        if (pos1 == null || pos2 == null || pos1.getWorld() == null || pos2.getWorld() == null || !pos1.getWorld().equals(pos2.getWorld())) {
            this.send(sender, this.messages().invalidRegion(), emptyTokens());
            return true;
        }
        RegionBox region = RegionBox.fromLocations(pos1, pos2);
        CollectorZone existing = this.collectorService.zoneById(session.zoneId());
        CollectorZone zone = existing == null
                ? this.collectorService.defaultZone(session.zoneId(), session.displayName(), region, session.mode())
                : existing.withRegion(region);
        this.collectorService.saveZone(zone);
        this.editSessionManager.finishSession(player);
        this.send(sender, this.messages().editSaved(), tokens("id", zone.id(), "name", zone.displayName()));
        return true;
    }

    private boolean handleCancel(CommandSender sender) {
        if (!this.hasPermission(sender, "cancel")) {
            this.send(sender, this.messages().noPermission(), emptyTokens());
            return true;
        }
        Player player = this.requirePlayer(sender);
        if (player == null) {
            return true;
        }
        if (!this.editSessionManager.cancelSession(player)) {
            this.send(sender, this.messages().noEditSession(), emptyTokens());
            return true;
        }
        this.send(sender, this.messages().editCancelled(), emptyTokens());
        return true;
    }

    private boolean handleRemove(CommandSender sender, String[] args) throws Exception {
        if (!this.hasPermission(sender, "remove")) {
            this.send(sender, this.messages().noPermission(), emptyTokens());
            return true;
        }
        String zoneInput = joinArgs(args, 1, args.length);
        if (isBlank(zoneInput)) {
            this.sendUsage(sender);
            return true;
        }
        CollectorZone zone = this.collectorService.removeZone(zoneInput);
        if (zone == null) {
            this.send(sender, this.messages().zoneNotFound(), tokens("name", zoneInput));
            return true;
        }
        this.send(sender, this.messages().removeSuccess(), tokens("name", zone.displayName(), "id", zone.id()));
        return true;
    }

    private boolean handleList(CommandSender sender) {
        if (!this.hasPermission(sender, "list")) {
            this.send(sender, this.messages().noPermission(), emptyTokens());
            return true;
        }
        ArrayList<CollectorZone> zones = new ArrayList<CollectorZone>(this.collectorService.zones());
        if (zones.isEmpty()) {
            this.send(sender, this.messages().listEmpty(), emptyTokens());
            return true;
        }
        this.send(sender, this.messages().listHeader(), tokens("count", Integer.toString(zones.size())));
        for (CollectorZone zone : zones) {
            CollectorService.ZoneSnapshot snapshot = this.collectorService.snapshot(zone);
            this.send(sender, this.messages().listEntry(), tokens(
                    "id", zone.id(),
                    "name", zone.displayName(),
                    "mode", zone.mode().name(),
                    "stage", Long.toString(snapshot.stage()),
                    "progress", Long.toString(snapshot.progress()),
                    "goal", Long.toString(snapshot.goal()),
                    "hologram", zone.hologramSettings().enabled() ? "on" : "off"));
        }
        return true;
    }

    private boolean handleInfo(CommandSender sender, String[] args) {
        if (!this.hasPermission(sender, "info")) {
            this.send(sender, this.messages().noPermission(), emptyTokens());
            return true;
        }
        String zoneInput = joinArgs(args, 1, args.length);
        if (isBlank(zoneInput)) {
            this.sendUsage(sender);
            return true;
        }
        CollectorZone zone = this.collectorService.resolveZone(zoneInput);
        if (zone == null) {
            this.send(sender, this.messages().zoneNotFound(), tokens("name", zoneInput));
            return true;
        }
        CollectorService.ZoneSnapshot snapshot = this.collectorService.snapshot(zone);
        int x1 = (int) Math.floor(zone.region().minX());
        int y1 = (int) Math.floor(zone.region().minY());
        int z1 = (int) Math.floor(zone.region().minZ());
        int x2 = (int) Math.floor(zone.region().maxX() - 1.0D);
        int y2 = (int) Math.floor(zone.region().maxY() - 1.0D);
        int z2 = (int) Math.floor(zone.region().maxZ() - 1.0D);
        this.send(sender, this.messages().infoHeader(), tokens("name", zone.displayName(), "id", zone.id()));
        this.send(sender, this.messages().infoRegion(), tokens(
                "world", zone.region().world(), "x1", Integer.toString(x1), "y1", Integer.toString(y1), "z1", Integer.toString(z1),
                "x2", Integer.toString(x2), "y2", Integer.toString(y2), "z2", Integer.toString(z2)));
        this.send(sender, this.messages().infoProgress(), tokens(
                "stage", Long.toString(snapshot.stage()), "progress", Long.toString(snapshot.progress()),
                "goal", Long.toString(snapshot.goal()), "remaining", Long.toString(snapshot.remaining())));
        this.send(sender, this.messages().infoFilter(), tokens("mode", zone.filterMode().name(), "materials", Integer.toString(zone.filterMaterials().size())));
        this.send(sender, this.messages().infoHologram(), tokens("hologram", zone.hologramSettings().enabled() ? "on" : "off", "ticks", Integer.toString(zone.hologramSettings().updateTicks())));
        return true;
    }

    private boolean handleHologram(CommandSender sender, String[] args) throws Exception {
        if (!this.hasPermission(sender, "hologram")) {
            this.send(sender, this.messages().noPermission(), emptyTokens());
            return true;
        }
        if (args.length < 3) {
            this.sendUsage(sender);
            return true;
        }
        String rawState = args[args.length - 1].toLowerCase(Locale.ROOT);
        boolean enabled;
        if ("on".equals(rawState)) {
            enabled = true;
        } else if ("off".equals(rawState)) {
            enabled = false;
        } else {
            this.sendUsage(sender);
            return true;
        }
        String zoneInput = joinArgs(args, 1, args.length - 1);
        CollectorZone zone = this.collectorService.setHologramEnabled(zoneInput, enabled);
        if (zone == null) {
            this.send(sender, this.messages().zoneNotFound(), tokens("name", zoneInput));
            return true;
        }
        this.send(sender, this.messages().hologramUpdated(), tokens("name", zone.displayName(), "id", zone.id(), "state", enabled ? "on" : "off"));
        return true;
    }

    private boolean handleReload(CommandSender sender) throws Exception {
        if (!this.hasPermission(sender, "reload")) {
            this.send(sender, this.messages().noPermission(), emptyTokens());
            return true;
        }
        int zones = this.plugin.reloadCollector();
        this.send(sender, this.messages().reloadSuccess(), tokens("count", Integer.toString(zones)));
        return true;
    }

    private Player requirePlayer(CommandSender sender) {
        if (sender instanceof Player) {
            return (Player) sender;
        }
        this.send(sender, this.messages().playerOnly(), emptyTokens());
        return null;
    }

    private PluginConfig.MessageSettings messages() {
        return this.collectorService.config().messages();
    }

    private void sendUsage(CommandSender sender) {
        for (String line : this.messages().usage()) {
            this.send(sender, line, emptyTokens());
        }
    }

    private void send(CommandSender sender, String template, Map<String, String> tokens) {
        String rendered = TextUtil.applyTokens(template, new HashMap<String, String>(tokens));
        TextUtil.send(sender, this.messages().prefix() + rendered);
    }

    private boolean hasPermission(CommandSender sender, String permissionSuffix) {
        return sender.hasPermission("malinacollector.command." + permissionSuffix);
    }

    private static List<String> filterPrefix(List<String> values, String input) {
        String normalized = input == null ? "" : input.toLowerCase(Locale.ROOT);
        ArrayList<String> matches = new ArrayList<String>();
        for (String value : values) {
            if (value.toLowerCase(Locale.ROOT).startsWith(normalized)) {
                matches.add(value);
            }
        }
        return matches;
    }

    private static String joinArgs(String[] args, int fromInclusive, int toExclusive) {
        if (fromInclusive >= args.length || fromInclusive >= toExclusive) {
            return "";
        }
        return String.join(" ", Arrays.copyOfRange(args, fromInclusive, toExclusive)).trim();
    }

    private static ZoneMode parseMode(String raw) {
        if (isBlank(raw)) {
            return null;
        }
        try {
            return ZoneMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static Map<String, String> emptyTokens() {
        return Collections.emptyMap();
    }

    private static Map<String, String> tokens(String... values) {
        Map<String, String> map = new HashMap<String, String>();
        for (int i = 0; i + 1 < values.length; i += 2) {
            map.put(values[i], values[i + 1]);
        }
        return map;
    }
}
