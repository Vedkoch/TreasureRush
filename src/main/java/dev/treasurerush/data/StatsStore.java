package dev.treasurerush.data;

import dev.treasurerush.TreasureRushPlugin;
import dev.treasurerush.game.TreasureEvent;
import dev.treasurerush.util.Util;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** All-time leaderboard (stats.yml) and rewards queued for offline players (pending.yml). */
public final class StatsStore {
    public static final class PlayerStats {
        public String name = "?";
        public int points, claims, discoveries, wins, events;
    }

    private final TreasureRushPlugin plugin;
    private final File statsFile;
    private final File pendingFile;
    private final Map<UUID, PlayerStats> stats = new HashMap<>();
    private final Map<UUID, List<String>> pending = new HashMap<>();

    public StatsStore(TreasureRushPlugin plugin) {
        this.plugin = plugin;
        this.statsFile = new File(plugin.getDataFolder(), "stats.yml");
        this.pendingFile = new File(plugin.getDataFolder(), "pending.yml");
    }

    public void load() {
        stats.clear();
        pending.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(statsFile);
        ConfigurationSection ps = y.getConfigurationSection("players");
        if (ps != null) {
            for (String k : ps.getKeys(false)) {
                try {
                    UUID id = UUID.fromString(k);
                    ConfigurationSection s = ps.getConfigurationSection(k);
                    if (s == null) continue;
                    PlayerStats st = new PlayerStats();
                    st.name = s.getString("name", "?");
                    st.points = s.getInt("points");
                    st.claims = s.getInt("claims");
                    st.discoveries = s.getInt("discoveries");
                    st.wins = s.getInt("wins");
                    st.events = s.getInt("events");
                    stats.put(id, st);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        YamlConfiguration p = YamlConfiguration.loadConfiguration(pendingFile);
        ConfigurationSection pp = p.getConfigurationSection("pending");
        if (pp != null) {
            for (String k : pp.getKeys(false)) {
                try {
                    pending.put(UUID.fromString(k), new ArrayList<>(pp.getStringList(k)));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    public void record(TreasureEvent ev, UUID winner) {
        for (Map.Entry<UUID, TreasureEvent.Score> e : ev.ranking()) {
            PlayerStats ps = stats.computeIfAbsent(e.getKey(), k -> new PlayerStats());
            TreasureEvent.Score sc = e.getValue();
            ps.name = sc.name;
            ps.points += sc.points;
            ps.claims += sc.claims;
            ps.discoveries += sc.discoveries;
            ps.events++;
            if (e.getKey().equals(winner)) ps.wins++;
        }
        saveStats(false);
    }

    public List<Map.Entry<UUID, PlayerStats>> top(int n) {
        List<Map.Entry<UUID, PlayerStats>> list = new ArrayList<>(stats.entrySet());
        list.sort((a, b) -> Integer.compare(b.getValue().points, a.getValue().points));
        return list.subList(0, Math.min(n, list.size()));
    }

    public void addPending(UUID id, List<String> commands) {
        if (commands.isEmpty()) return;
        pending.computeIfAbsent(id, k -> new ArrayList<>()).addAll(commands);
        savePending(false);
    }

    public List<String> takePending(UUID id) {
        List<String> list = pending.remove(id);
        if (list == null) return List.of();
        savePending(false);
        return list;
    }

    public void saveStats(boolean sync) {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, PlayerStats> e : stats.entrySet()) {
            String b = "players." + e.getKey() + ".";
            PlayerStats s = e.getValue();
            y.set(b + "name", s.name);
            y.set(b + "points", s.points);
            y.set(b + "claims", s.claims);
            y.set(b + "discoveries", s.discoveries);
            y.set(b + "wins", s.wins);
            y.set(b + "events", s.events);
        }
        Util.writeFile(plugin, statsFile, y.saveToString(), sync);
    }

    public void savePending(boolean sync) {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, List<String>> e : pending.entrySet()) y.set("pending." + e.getKey(), e.getValue());
        Util.writeFile(plugin, pendingFile, y.saveToString(), sync);
    }

    public void flush() {
        saveStats(true);
        savePending(true);
    }
}
