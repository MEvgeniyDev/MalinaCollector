package me.giopi.malinacollector.runtime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import me.giopi.malinacollector.config.ConfigService;
import me.giopi.malinacollector.config.PluginConfig;
import me.giopi.malinacollector.model.RegionBox;
import me.giopi.malinacollector.model.ZoneMode;
import me.giopi.malinacollector.util.TextUtil;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class EditSessionManager implements Listener {
    private final JavaPlugin plugin;
    private final ConfigService configService;
    private final NamespacedKey wandKey;
    private final Map<UUID, EditSession> sessions = new HashMap<UUID, EditSession>();

    public EditSessionManager(JavaPlugin plugin, ConfigService configService) {
        this.plugin = plugin;
        this.configService = configService;
        this.wandKey = new NamespacedKey(plugin, "collector-edit-wand");
    }

    public void startSession(Player player, String zoneId, String displayName, ZoneMode mode, boolean creating, RegionBox existingRegion) {
        EditSession session = new EditSession(zoneId, displayName, mode, creating);
        if (existingRegion != null) {
            int minX = (int) Math.floor(existingRegion.minX());
            int minY = (int) Math.floor(existingRegion.minY());
            int minZ = (int) Math.floor(existingRegion.minZ());
            int maxX = (int) Math.floor(existingRegion.maxX() - 1.0D);
            int maxY = (int) Math.floor(existingRegion.maxY() - 1.0D);
            int maxZ = (int) Math.floor(existingRegion.maxZ() - 1.0D);
            World world = this.plugin.getServer().getWorld(existingRegion.world());
            if (world != null) {
                session.pos1 = new Location(world, minX, minY, minZ);
                session.pos2 = new Location(world, maxX, maxY, maxZ);
            }
        }
        this.sessions.put(player.getUniqueId(), session);
        this.removeWands(player);
        this.giveWand(player);
        this.send(player, this.configService.config().messages().editHint(), Collections.<String, String>emptyMap());
        this.sendActionbar(player, session);
    }

    public SessionView sessionView(Player player) {
        EditSession session = this.sessions.get(player.getUniqueId());
        if (session == null) {
            return null;
        }
        return new SessionView(session.zoneId, session.displayName, session.mode, session.creating,
                cloneOrNull(session.pos1), cloneOrNull(session.pos2));
    }

    public boolean hasSession(Player player) {
        return this.sessions.containsKey(player.getUniqueId());
    }

    public void finishSession(Player player) {
        this.sessions.remove(player.getUniqueId());
        this.removeWands(player);
    }

    public boolean cancelSession(Player player) {
        boolean removed = this.sessions.remove(player.getUniqueId()) != null;
        this.removeWands(player);
        return removed;
    }

    public void clearAll() {
        for (Player player : this.plugin.getServer().getOnlinePlayers()) {
            if (this.sessions.containsKey(player.getUniqueId())) {
                this.removeWands(player);
            }
        }
        this.sessions.clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != null && event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        EditSession session = this.sessions.get(player.getUniqueId());
        if (session == null || !this.isWand(event.getItem())) {
            return;
        }
        Action action = event.getAction();
        boolean leftClick = action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK;
        boolean rightClick = action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK;
        if (!leftClick && !rightClick) {
            return;
        }
        event.setCancelled(true);
        Location selected = null;
        if (event.getClickedBlock() != null) {
            selected = event.getClickedBlock().getLocation();
        }
        if (selected == null && player.getTargetBlockExact(64) != null) {
            selected = player.getTargetBlockExact(64).getLocation();
        }
        if (selected == null || selected.getWorld() == null) {
            return;
        }
        Location blockLocation = new Location(selected.getWorld(), selected.getBlockX(), selected.getBlockY(), selected.getBlockZ());
        if (leftClick) {
            session.pos1 = blockLocation;
            this.send(player, this.configService.config().messages().pos1Set(), this.locationTokens(blockLocation));
        } else {
            session.pos2 = blockLocation;
            this.send(player, this.configService.config().messages().pos2Set(), this.locationTokens(blockLocation));
        }
        this.sendActionbar(player, session);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        this.sessions.remove(event.getPlayer().getUniqueId());
    }

    private Map<String, String> locationTokens(Location location) {
        Map<String, String> tokens = new HashMap<String, String>();
        tokens.put("x", Integer.toString(location.getBlockX()));
        tokens.put("y", Integer.toString(location.getBlockY()));
        tokens.put("z", Integer.toString(location.getBlockZ()));
        tokens.put("world", location.getWorld() == null ? "unknown" : location.getWorld().getName());
        return tokens;
    }

    private void sendActionbar(Player player, EditSession session) {
        if (!this.configService.config().actionbarHints()) {
            return;
        }
        Map<String, String> tokens = new HashMap<String, String>();
        tokens.put("pos1", formatLocation(session.pos1));
        tokens.put("pos2", formatLocation(session.pos2));
        String raw = TextUtil.applyTokens(this.configService.config().messages().editActionbar(), tokens);
        TextUtil.sendActionBar(player, raw);
    }

    private void send(Player player, String raw, Map<String, String> tokens) {
        PluginConfig.MessageSettings messages = this.configService.config().messages();
        String rendered = TextUtil.applyTokens(raw, tokens);
        TextUtil.send(player, messages.prefix() + rendered);
    }

    private boolean isWand(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        PersistentDataContainer container = meta.getPersistentDataContainer();
        Byte marker = container.get(this.wandKey, PersistentDataType.BYTE);
        return marker != null && marker.byteValue() == 1;
    }

    private void giveWand(Player player) {
        PluginConfig.WandSettings wand = this.configService.config().wandSettings();
        ItemStack item = new ItemStack(wand.material());
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(TextUtil.colorize(wand.displayName()));
            List<String> lore = new ArrayList<String>();
            for (String line : wand.lore()) {
                lore.add(TextUtil.colorize(line));
            }
            meta.setLore(lore);
            meta.getPersistentDataContainer().set(this.wandKey, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        PlayerInventory inventory = player.getInventory();
        Map<Integer, ItemStack> leftovers = inventory.addItem(item);
        for (ItemStack leftover : leftovers.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
    }

    private void removeWands(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (this.isWand(stack)) {
                inventory.setItem(slot, null);
            }
        }
    }

    private static String formatLocation(Location location) {
        if (location == null || location.getWorld() == null) {
            return "не выбрано";
        }
        return location.getBlockX() + " " + location.getBlockY() + " " + location.getBlockZ() + " (" + location.getWorld().getName() + ")";
    }

    private static Location cloneOrNull(Location location) {
        return location == null ? null : location.clone();
    }

    private static final class EditSession {
        private final String zoneId;
        private final String displayName;
        private final ZoneMode mode;
        private final boolean creating;
        private Location pos1;
        private Location pos2;

        private EditSession(String zoneId, String displayName, ZoneMode mode, boolean creating) {
            this.zoneId = zoneId;
            this.displayName = displayName;
            this.mode = mode;
            this.creating = creating;
        }
    }

    public static final class SessionView {
        private final String zoneId;
        private final String displayName;
        private final ZoneMode mode;
        private final boolean creating;
        private final Location pos1;
        private final Location pos2;

        private SessionView(String zoneId, String displayName, ZoneMode mode, boolean creating, Location pos1, Location pos2) {
            this.zoneId = zoneId;
            this.displayName = displayName;
            this.mode = mode;
            this.creating = creating;
            this.pos1 = pos1;
            this.pos2 = pos2;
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

        public boolean creating() {
            return this.creating;
        }

        public Location pos1() {
            return this.pos1;
        }

        public Location pos2() {
            return this.pos2;
        }
    }
}
