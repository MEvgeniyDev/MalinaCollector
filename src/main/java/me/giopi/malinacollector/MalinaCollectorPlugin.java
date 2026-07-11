package me.giopi.malinacollector;

import java.io.IOException;
import java.util.Locale;
import java.util.logging.Level;
import me.giopi.malinacollector.command.McCommandExecutor;
import me.giopi.malinacollector.config.ConfigService;
import me.giopi.malinacollector.placeholder.McPlaceholderExpansion;
import me.giopi.malinacollector.repository.ZoneProgressRepository;
import me.giopi.malinacollector.repository.ZoneRepository;
import me.giopi.malinacollector.runtime.CollectorRuntime;
import me.giopi.malinacollector.runtime.DropOwnershipListener;
import me.giopi.malinacollector.runtime.EditSessionManager;
import me.giopi.malinacollector.runtime.FoliaCompat;
import me.giopi.malinacollector.runtime.HologramRuntime;
import me.giopi.malinacollector.service.CollectorService;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public final class MalinaCollectorPlugin extends JavaPlugin {
    private static final String TARGET_VERSION = "26.4.11";

    private ConfigService configService;
    private ZoneRepository zoneRepository;
    private ZoneProgressRepository progressRepository;
    private CollectorService collectorService;
    private CollectorRuntime collectorRuntime;
    private HologramRuntime hologramRuntime;
    private EditSessionManager editSessionManager;
    private McPlaceholderExpansion placeholderExpansion;
    private FoliaCompat.TaskHandle progressSaveTask;

    @Override
    public void onEnable() {
        if (!this.checkStartupEnvironment()) {
            this.getServer().getPluginManager().disablePlugin(this);
            return;
        }
        try {
            this.bootstrap();
        } catch (Exception exception) {
            this.getLogger().log(Level.SEVERE, "Failed to enable MalinaCollector: " + exception.getMessage(), exception);
            this.getServer().getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        if (this.collectorRuntime != null) {
            this.collectorRuntime.stop();
        }
        if (this.hologramRuntime != null) {
            this.hologramRuntime.stop();
        }
        if (this.editSessionManager != null) {
            this.editSessionManager.clearAll();
        }
        this.stopProgressSaveTask();
        this.flushProgressOnDisable();
        if (this.placeholderExpansion != null) {
            try {
                this.placeholderExpansion.unregister();
            } catch (Throwable ignored) {
            }
            this.placeholderExpansion = null;
        }
    }

    public synchronized int reloadCollector() throws Exception {
        this.configService.load();
        this.editSessionManager.clearAll();
        this.collectorService.loadAll();
        this.collectorRuntime.restart(this.configService.config().scanIntervalTicks(), this.configService.config().zoneUpdateIntervalTicks());
        this.restartProgressSaveTask();
        this.hologramRuntime.reload();
        return this.collectorService.zoneCount();
    }

    private void bootstrap() throws Exception {
        this.logStartupInfo();
        this.configService = new ConfigService(this);
        this.configService.load();

        this.zoneRepository = new ZoneRepository(this);
        this.progressRepository = new ZoneProgressRepository(this, this.configService.config().databaseFile());
        this.collectorService = new CollectorService(this, this.configService, this.zoneRepository, this.progressRepository);
        this.collectorService.loadAll();

        this.editSessionManager = new EditSessionManager(this, this.configService);
        this.getServer().getPluginManager().registerEvents((Listener) this.editSessionManager, (Plugin) this);

        this.hologramRuntime = new HologramRuntime(this, this.collectorService, this.configService);
        this.collectorService.setHologramRuntime(this.hologramRuntime);
        this.hologramRuntime.start();

        this.collectorRuntime = new CollectorRuntime(this, this.collectorService);
        this.getServer().getPluginManager().registerEvents((Listener) new DropOwnershipListener(this.collectorRuntime), (Plugin) this);
        this.collectorRuntime.start(this.configService.config().scanIntervalTicks(), this.configService.config().zoneUpdateIntervalTicks());
        this.restartProgressSaveTask();

        McCommandExecutor mcCommandExecutor = new McCommandExecutor(this, this.collectorService, this.editSessionManager);
        PluginCommand pluginCommand = this.getCommand("malinacollector");
        if (pluginCommand == null) {
            throw new IllegalStateException("Command 'malinacollector' is not defined in plugin.yml");
        }
        pluginCommand.setExecutor((CommandExecutor) mcCommandExecutor);
        pluginCommand.setTabCompleter((TabCompleter) mcCommandExecutor);

        this.registerPlaceholders();
        this.getLogger().info("MalinaCollector " + TARGET_VERSION + " успешно включён. Compatibility mode: Paper/Purpur 1.16.5-26.2, Java 16 bytecode, ArmorStand holograms.");
    }

    private boolean checkStartupEnvironment() {
        String serverName = this.getServer().getName();
        String lowerServerName = serverName == null ? "" : serverName.toLowerCase(Locale.ROOT);
        boolean paperOrPurpur = lowerServerName.contains("paper") || lowerServerName.contains("purpur");
        if (!paperOrPurpur) {
            this.getLogger().severe("MalinaCollector requires Paper/Purpur. Detected server: " + serverName + ". Plugin disabled.");
            return false;
        }
        MinecraftVersion minecraftVersion = MinecraftVersion.parse(this.getServer().getBukkitVersion());
        if (minecraftVersion != null && minecraftVersion.compareTo(1, 16, 5) < 0) {
            this.getLogger().severe("MalinaCollector requires Minecraft 1.16.5 or newer. Detected Bukkit version: "
                    + this.getServer().getBukkitVersion() + ". Plugin disabled.");
            return false;
        }
        if (minecraftVersion == null) {
            this.getLogger().warning("Could not parse Bukkit Minecraft version '" + this.getServer().getBukkitVersion()
                    + "'. Continuing because server reports Paper/Purpur.");
        }
        return true;
    }

    private void logStartupInfo() {
        this.getLogger().info("MalinaCollector version: " + TARGET_VERSION);
        this.getLogger().info("Server: " + this.getServer().getName() + " " + this.getServer().getVersion()
                + " (Bukkit: " + this.getServer().getBukkitVersion() + ")");
        this.getLogger().info("Java: " + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")");
        this.getLogger().info("Compatibility mode: Paper/Purpur 1.16.5-26.2; API baseline 1.16; Java 16 bytecode; ArmorStand holograms; legacy text output.");
        this.logOptionalDependency("PlaceholderAPI");
        this.logOptionalDependency("ProtocolLib");
    }

    private void logOptionalDependency(String pluginName) {
        Plugin plugin = this.getServer().getPluginManager().getPlugin(pluginName);
        if (plugin != null && plugin.isEnabled()) {
            this.getLogger().info(pluginName + " found: " + plugin.getDescription().getVersion());
        } else {
            this.getLogger().info(pluginName + " not found; related optional integration is disabled.");
        }
    }

    private void restartProgressSaveTask() {
        this.stopProgressSaveTask();
        long interval = Math.max(1L, this.configService.config().progressSaveIntervalTicks());
        this.progressSaveTask = FoliaCompat.runAsyncTimer(this, new Runnable() {
            @Override
            public void run() {
                try {
                    collectorService.flushDirtyProgress(false);
                } catch (IOException ioException) {
                    getLogger().warning("Failed to save progress: " + ioException.getMessage());
                }
            }
        }, interval, interval);
    }

    private void stopProgressSaveTask() {
        if (this.progressSaveTask != null) {
            this.progressSaveTask.cancel();
            this.progressSaveTask = null;
        }
    }

    private void flushProgressOnDisable() {
        if (this.collectorService == null || this.configService == null) {
            return;
        }
        if (!this.configService.config().progressFlushOnDisable()) {
            return;
        }
        try {
            this.collectorService.flushDirtyProgress(true);
        } catch (IOException ioException) {
            this.getLogger().warning("Failed to save progress on disable: " + ioException.getMessage());
        }
    }

    private void registerPlaceholders() {
        Plugin plugin = this.getServer().getPluginManager().getPlugin("PlaceholderAPI");
        if (plugin == null || !plugin.isEnabled()) {
            this.getLogger().info("PlaceholderAPI not found, placeholders %mc_<zoneId>_*% are disabled.");
            return;
        }
        try {
            this.placeholderExpansion = new McPlaceholderExpansion(this.collectorService);
            this.placeholderExpansion.register();
            this.getLogger().info("PlaceholderAPI expansion registered.");
        } catch (Throwable throwable) {
            this.placeholderExpansion = null;
            this.getLogger().warning("Failed to register PlaceholderAPI expansion: " + throwable.getMessage());
        }
    }

    private static final class MinecraftVersion {
        private final int major;
        private final int minor;
        private final int patch;

        private MinecraftVersion(int major, int minor, int patch) {
            this.major = major;
            this.minor = minor;
            this.patch = patch;
        }

        private int compareTo(int otherMajor, int otherMinor, int otherPatch) {
            if (this.major != otherMajor) {
                return this.major - otherMajor;
            }
            if (this.minor != otherMinor) {
                return this.minor - otherMinor;
            }
            return this.patch - otherPatch;
        }

        private static MinecraftVersion parse(String bukkitVersion) {
            if (bukkitVersion == null) {
                return null;
            }
            String[] split = bukkitVersion.split("-", 2);
            String[] parts = split[0].split("\\.");
            if (parts.length < 2) {
                return null;
            }
            try {
                int major = Integer.parseInt(parts[0]);
                int minor = Integer.parseInt(parts[1]);
                int patch = parts.length >= 3 ? Integer.parseInt(parts[2]) : 0;
                return new MinecraftVersion(major, minor, patch);
            } catch (NumberFormatException ex) {
                return null;
            }
        }
    }
}
