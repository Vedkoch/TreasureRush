package dev.treasurerush;

import dev.treasurerush.config.Settings;
import dev.treasurerush.data.StatsStore;
import dev.treasurerush.game.AutoScheduler;
import dev.treasurerush.game.ClueService;
import dev.treasurerush.game.CompassTracker;
import dev.treasurerush.game.EventManager;
import dev.treasurerush.game.LocationFinder;
import dev.treasurerush.game.TreasureVisuals;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class TreasureRushPlugin extends JavaPlugin {
    private volatile Settings settings;
    private Msg msg;
    private StatsStore stats;
    private ClueService clues;
    private TreasureVisuals visuals;
    private LocationFinder finder;
    private EventManager events;
    private CompassTracker compass;
    private AutoScheduler scheduler;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = new Settings(getConfig(), getLogger());
        msg = new Msg(this);
        stats = new StatsStore(this);
        stats.load();
        clues = new ClueService(this);
        visuals = new TreasureVisuals(this);
        finder = new LocationFinder(this);
        events = new EventManager(this);
        compass = new CompassTracker(this);
        scheduler = new AutoScheduler(this);

        events.cleanupOrphans(); // remove chests left behind by a crash

        getServer().getPluginManager().registerEvents(new TreasureListener(this), this);
        PluginCommand cmd = getCommand("treasure");
        if (cmd != null) {
            TreasureCommand handler = new TreasureCommand(this);
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
        }
        compass.start();
        scheduler.start();
        getLogger().info("Loaded " + settings.tiers.size() + " tier(s) and " + settings.worlds.size() + " world config(s).");
    }

    @Override
    public void onDisable() {
        if (scheduler != null) scheduler.stop();
        if (compass != null) compass.stop();
        if (events != null) events.shutdown(); // removes active chests synchronously
        if (stats != null) stats.flush();
    }

    /** Re-reads config.yml. A running event keeps the tiers/clues it was created with. */
    public void reloadAll() {
        reloadConfig();
        settings = new Settings(getConfig(), getLogger());
        compass.start();
        scheduler.start();
    }

    public Settings settings() { return settings; }
    public Msg msg() { return msg; }
    public StatsStore stats() { return stats; }
    public ClueService clues() { return clues; }
    public TreasureVisuals visuals() { return visuals; }
    public LocationFinder finder() { return finder; }
    public EventManager events() { return events; }
    public CompassTracker compass() { return compass; }
    public AutoScheduler scheduler() { return scheduler; }
}
