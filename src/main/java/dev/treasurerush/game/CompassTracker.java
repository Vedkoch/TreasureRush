package dev.treasurerush.game;

import dev.treasurerush.Msg;
import dev.treasurerush.TreasureRushPlugin;
import dev.treasurerush.config.Settings;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;

/**
 * Optional compass tracking. The compass never points at the exact chest: the target is offset by a fixed
 * (per-treasure) direction whose radius shrinks as more clues are revealed, so repeated sampling can't
 * triangulate the exact spot.
 */
public final class CompassTracker {
    private final TreasureRushPlugin plugin;
    private final Set<UUID> tracking = new HashSet<>();
    private BukkitTask task;

    public CompassTracker(TreasureRushPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stop();
        Settings s = plugin.settings();
        if (!s.compassEnabled) return;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::update, s.compassTicks, s.compassTicks);
    }

    public void stop() {
        if (task != null) { task.cancel(); task = null; }
    }

    /** @return true if tracking is now on. */
    public boolean toggle(Player p) {
        if (tracking.remove(p.getUniqueId())) {
            p.setCompassTarget(p.getWorld().getSpawnLocation());
            return false;
        }
        tracking.add(p.getUniqueId());
        return true;
    }

    public void untrack(UUID id) {
        tracking.remove(id);
    }

    private void update() {
        Settings s = plugin.settings();
        Iterator<UUID> it = tracking.iterator();
        while (it.hasNext()) {
            Player p = Bukkit.getPlayer(it.next());
            if (p == null) { it.remove(); continue; } // disconnected
            if (s.compassRequireItem && !p.getInventory().contains(Material.COMPASS)) continue;
            Treasure t = plugin.events().nearestActive(p.getLocation());
            if (t == null) {
                p.setCompassTarget(p.getWorld().getSpawnLocation());
                continue;
            }
            double progress = (double) t.revealed / Math.max(1, t.clues.size());
            double radius = s.compassStartRadius + (s.compassMinRadius - s.compassStartRadius) * progress;
            Location c = t.center();
            p.setCompassTarget(new Location(c.getWorld(), c.getX() + t.dirX * radius, c.getY(), c.getZ() + t.dirZ * radius));
            if (s.compassActionbar) {
                double d = Math.hypot(c.getX() - p.getLocation().getX(), c.getZ() - p.getLocation().getZ());
                long shown = Math.max(s.compassRounding, Math.round(d / s.compassRounding) * (long) s.compassRounding);
                p.sendActionBar(plugin.msg().get("compass-actionbar", Msg.p("distance", shown)));
            }
        }
    }
}
