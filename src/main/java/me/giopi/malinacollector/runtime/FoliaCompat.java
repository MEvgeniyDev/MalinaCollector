package me.giopi.malinacollector.runtime;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Scheduler adapter for the Paper/Purpur compatibility build.
 *
 * <p>The plugin deliberately targets Bukkit/Paper APIs available in 1.16.5.
 * Keeping scheduling behind this class prevents newer scheduler APIs from
 * leaking into the main code path.</p>
 */
public final class FoliaCompat {
    private FoliaCompat() {
    }

    public static boolean isFolia() {
        return false;
    }

    public static TaskHandle runGlobalTimer(final JavaPlugin plugin, final Runnable runnable, long delay, long period) {
        if (plugin == null || runnable == null) {
            return new TaskHandle(null);
        }
        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, new Runnable() {
            @Override
            public void run() {
                safeRun(plugin, runnable);
            }
        }, Math.max(1L, delay), Math.max(1L, period));
        return new TaskHandle(task);
    }

    public static TaskHandle runAsyncTimer(final JavaPlugin plugin, final Runnable runnable, long delay, long period) {
        if (plugin == null || runnable == null) {
            return new TaskHandle(null);
        }
        BukkitTask task = plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, new Runnable() {
            @Override
            public void run() {
                safeRun(plugin, runnable);
            }
        }, Math.max(1L, delay), Math.max(1L, period));
        return new TaskHandle(task);
    }

    public static void executeRegion(JavaPlugin plugin, World world, int chunkX, int chunkZ, Runnable runnable) {
        executeMain(plugin, runnable);
    }

    public static void executeRegion(JavaPlugin plugin, Location location, Runnable runnable) {
        executeMain(plugin, runnable);
    }

    public static void executeEntity(JavaPlugin plugin, Object entity, Runnable runnable) {
        executeMain(plugin, runnable);
    }

    private static void executeMain(final JavaPlugin plugin, final Runnable runnable) {
        if (plugin == null || runnable == null || !plugin.isEnabled()) {
            return;
        }
        if (Bukkit.isPrimaryThread()) {
            safeRun(plugin, runnable);
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                safeRun(plugin, runnable);
            }
        });
    }

    private static void safeRun(JavaPlugin plugin, Runnable runnable) {
        try {
            runnable.run();
        } catch (Throwable throwable) {
            try {
                plugin.getLogger().warning("[SchedulerCompat] Scheduled task failed: " + throwable.getMessage());
            } catch (Throwable ignored) {
            }
        }
    }

    public static final class TaskHandle {
        private final BukkitTask task;

        private TaskHandle(BukkitTask task) {
            this.task = task;
        }

        public void cancel() {
            if (this.task != null) {
                this.task.cancel();
            }
        }
    }
}
