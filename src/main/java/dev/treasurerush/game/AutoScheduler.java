package dev.treasurerush.game;

import dev.treasurerush.Msg;
import dev.treasurerush.TreasureRushPlugin;
import dev.treasurerush.config.Settings;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

import java.util.Random;

/** Starts random events automatically on a configurable interval. */
public final class AutoScheduler {
    private final TreasureRushPlugin plugin;
    private final Random rnd = new Random();
    private BukkitTask task;
    private long nextAt;
    private boolean warned;

    public AutoScheduler(TreasureRushPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stop();
        Settings s = plugin.settings();
        if (!s.scheduleEnabled) return;
        long delay = s.scheduleFirstDelay > 0 ? s.scheduleFirstDelay : s.scheduleInterval;
        nextAt = System.currentTimeMillis() + delay * 60_000L;
        warned = false;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    public void stop() {
        if (task != null) { task.cancel(); task = null; }
        nextAt = 0;
    }

    /** Epoch millis of the next automatic event, or 0 if automatic events are off. */
    public long nextEventAt() {
        return task == null ? 0 : nextAt;
    }

    private void tick() {
        Settings s = plugin.settings();
        long now = System.currentTimeMillis();
        int online = Bukkit.getOnlinePlayers().size();

        if (!warned && s.scheduleWarn > 0 && now >= nextAt - s.scheduleWarn * 1000L && now < nextAt
                && !plugin.events().isBusy() && online >= s.scheduleMinPlayers) {
            warned = true;
            plugin.msg().broadcast("schedule-warning", Msg.p("seconds", s.scheduleWarn));
        }
        if (now < nextAt) return;

        if (plugin.events().isBusy() || online < s.scheduleMinPlayers) {
            nextAt = now + s.scheduleRetry * 60_000L;
            warned = false;
            return;
        }
        plugin.events().start(null, null, 0, false, null);
        long jitter = s.scheduleJitter > 0 ? (rnd.nextInt(s.scheduleJitter * 2 + 1) - s.scheduleJitter) : 0;
        nextAt = now + Math.max(1, s.scheduleInterval + jitter) * 60_000L;
        warned = false;
    }
}
