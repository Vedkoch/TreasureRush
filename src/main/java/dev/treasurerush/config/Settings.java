package dev.treasurerush.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/** Immutable snapshot of config.yml (reloaded as a whole by /treasure reload). */
public final class Settings {
    public final int durationMinutes, minTreasures, maxTreasures, maxPerCommand, minSeparation;
    public final boolean clueWorldOnly, revealOnTimeout;
    public final double discoveryRadius;

    public final int searchAttempts;
    public final boolean requireGenerated;

    public final boolean scheduleEnabled;
    public final int scheduleFirstDelay, scheduleInterval, scheduleJitter, scheduleMinPlayers, scheduleRetry, scheduleWarn;

    public final boolean compassEnabled, compassRequireItem, compassActionbar;
    public final int compassTicks, compassStartRadius, compassMinRadius, compassRounding;

    public final String defaultDifficulty;
    public final List<String> directionNames;
    public final Map<String, ClueDifficulty> difficulties = new LinkedHashMap<>();

    public final Map<String, WorldSettings> worlds = new LinkedHashMap<>();
    public final Map<String, Tier> tiers = new LinkedHashMap<>();

    public final int topSize;
    public final Map<Integer, Tier.Reward> placeRewards = new LinkedHashMap<>();

    public Settings(FileConfiguration c, Logger log) {
        durationMinutes = Math.max(0, c.getInt("event.duration-minutes", 30));
        minTreasures = Math.max(1, c.getInt("event.treasures-per-event.min", 1));
        maxTreasures = Math.max(minTreasures, c.getInt("event.treasures-per-event.max", 1));
        maxPerCommand = Math.max(1, c.getInt("event.max-treasures-per-command", 10));
        minSeparation = Math.max(0, c.getInt("event.min-separation", 300));
        clueWorldOnly = c.getBoolean("event.clue-broadcast-world-only", false);
        revealOnTimeout = c.getBoolean("event.reveal-on-timeout", true);
        discoveryRadius = Math.max(1.0, c.getDouble("event.discovery-radius", 6.0));

        searchAttempts = Math.max(1, c.getInt("search.max-attempts", 15));
        requireGenerated = c.getBoolean("search.require-generated-chunks", true);

        scheduleEnabled = c.getBoolean("schedule.enabled", false);
        scheduleFirstDelay = Math.max(0, c.getInt("schedule.first-event-delay-minutes", 15));
        scheduleInterval = Math.max(1, c.getInt("schedule.interval-minutes", 120));
        scheduleJitter = Math.max(0, c.getInt("schedule.jitter-minutes", 0));
        scheduleMinPlayers = Math.max(0, c.getInt("schedule.min-players", 1));
        scheduleRetry = Math.max(1, c.getInt("schedule.retry-minutes", 5));
        scheduleWarn = Math.max(0, c.getInt("schedule.warn-seconds", 60));

        compassEnabled = c.getBoolean("compass.enabled", true);
        compassRequireItem = c.getBoolean("compass.require-item", true);
        compassActionbar = c.getBoolean("compass.show-actionbar", true);
        compassTicks = Math.max(5, c.getInt("compass.update-interval-ticks", 20));
        compassStartRadius = Math.max(0, c.getInt("compass.start-radius", 150));
        compassMinRadius = Math.max(0, Math.min(compassStartRadius, c.getInt("compass.min-radius", 20)));
        compassRounding = Math.max(1, c.getInt("compass.distance-rounding", 25));

        List<String> dirs = c.getStringList("clues.direction-names");
        directionNames = dirs.size() == 8 ? dirs : List.of("north", "north-east", "east", "south-east",
                "south", "south-west", "west", "north-west");

        ConfigurationSection ds = c.getConfigurationSection("clues.difficulties");
        if (ds != null) {
            for (String k : ds.getKeys(false)) {
                ConfigurationSection s = ds.getConfigurationSection(k);
                if (s == null) continue;
                String id = k.toUpperCase(Locale.ROOT);
                difficulties.put(id, ClueDifficulty.parse(id, s, log));
            }
        }
        if (difficulties.isEmpty()) difficulties.put("MEDIUM", ClueDifficulty.fallback());
        String def = c.getString("clues.default-difficulty", "MEDIUM").toUpperCase(Locale.ROOT);
        defaultDifficulty = difficulties.containsKey(def) ? def : difficulties.keySet().iterator().next();

        ConfigurationSection ws = c.getConfigurationSection("worlds");
        if (ws != null) {
            for (String k : ws.getKeys(false)) {
                ConfigurationSection s = ws.getConfigurationSection(k);
                if (s != null) worlds.put(k, WorldSettings.parse(k, s, log));
            }
        }

        ConfigurationSection ts = c.getConfigurationSection("tiers");
        if (ts != null) {
            for (String k : ts.getKeys(false)) {
                ConfigurationSection s = ts.getConfigurationSection(k);
                if (s != null) tiers.put(k.toLowerCase(Locale.ROOT), Tier.parse(k.toLowerCase(Locale.ROOT), s, log));
            }
        }

        topSize = Math.max(1, c.getInt("leaderboard.top-size", 5));
        ConfigurationSection rs = c.getConfigurationSection("leaderboard.rewards");
        if (rs != null) {
            for (String k : rs.getKeys(false)) {
                try {
                    placeRewards.put(Integer.parseInt(k), Tier.Reward.parse(rs.getConfigurationSection(k)));
                } catch (NumberFormatException e) {
                    log.warning("leaderboard.rewards: '" + k + "' is not a place number");
                }
            }
        }
    }

    public WorldSettings world(String name) {
        for (WorldSettings w : worlds.values()) if (w.name.equalsIgnoreCase(name)) return w;
        return null;
    }

    public Tier tier(String id) {
        return id == null ? null : tiers.get(id.toLowerCase(Locale.ROOT));
    }

    public List<String> tierIds() {
        return new ArrayList<>(tiers.keySet());
    }
}
