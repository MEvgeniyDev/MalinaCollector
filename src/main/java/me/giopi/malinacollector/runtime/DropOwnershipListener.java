/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.EventPriority
 *  org.bukkit.event.Listener
 *  org.bukkit.event.player.PlayerDropItemEvent
 */
package me.giopi.malinacollector.runtime;

import me.giopi.malinacollector.runtime.CollectorRuntime;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerDropItemEvent;

public final class DropOwnershipListener
implements Listener {
    private final CollectorRuntime collectorRuntime;

    public DropOwnershipListener(CollectorRuntime collectorRuntime) {
        this.collectorRuntime = collectorRuntime;
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onPlayerDrop(PlayerDropItemEvent event) {
        if (event == null || event.getPlayer() == null || event.getItemDrop() == null) {
            return;
        }
        this.collectorRuntime.bindDropOwner(event.getItemDrop(), event.getPlayer().getUniqueId());
    }
}

