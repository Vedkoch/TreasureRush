package dev.treasurerush.config;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;

public final class WorldSettings {
    /** An admin-defined fixed treasure location. tier may be null (any). */
    public record Fixed(String name, int x, int y, int z, String tier, List<String> clues) {}

    public final String name;
    public final boolean enabled;
    public final int weight;
    public final int centerX, centerZ, minRadius, maxRadius, minY, maxY;
    public final Set<String> biomeBlacklist = new HashSet<>();
    public final List<Fixed> fixed = new ArrayList<>();
    public final double fixedChance;
    public final List<String> customClues;
    public final String difficulty; // may be empty

    private WorldSettings(String name, ConfigurationSection s) {
        this.name = name;
        this.enabled = s.getBoolean("enabled", true);
        this.weight = Math.max(0, s.getInt("weight", 1));
        this.centerX = s.getInt("center-x", 0);
        this.centerZ = s.getInt("center-z", 0);
        this.minRadius = Math.max(0, s.getInt("min-radius", 200));
        this.maxRadius = Math.max(this.minRadius + 1, s.getInt("max-radius", 2000));
        this.minY = s.getInt("min-y", 40);
        this.maxY = s.getInt("max-y", 320);
        for (String b : s.getStringList("biome-blacklist")) biomeBlacklist.add(b.toLowerCase(Locale.ROOT));
        this.fixedChance = Math.max(0, Math.min(1, s.getDouble("fixed-chance", 0.0)));
        this.customClues = s.getStringList("custom-clues");
        String d = s.getString("difficulty", "");
        this.difficulty = d == null ? "" : d.trim();
        ConfigurationSection fs = s.getConfigurationSection("fixed-locations");
        if (fs != null) {
            for (String key : fs.getKeys(false)) {
                ConfigurationSection f = fs.getConfigurationSection(key);
                if (f == null) continue;
                String tier = f.getString("tier", "");
                fixed.add(new Fixed(key, f.getInt("x"), f.getInt("y"), f.getInt("z"),
                        tier == null || tier.isBlank() ? null : tier.toLowerCase(Locale.ROOT),
                        f.getStringList("clues")));
            }
        }
    }

    public static WorldSettings parse(String name, ConfigurationSection s, Logger log) {
        return new WorldSettings(name, s);
    }
}
