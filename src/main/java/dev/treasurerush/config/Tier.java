package dev.treasurerush.config;

import dev.treasurerush.Msg;
import dev.treasurerush.util.Util;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;

import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

/** A treasure rarity tier (appearance, points, rewards, loot). */
public final class Tier {
    public record Reward(List<String> commands, String message) {
        public static Reward parse(ConfigurationSection s) {
            if (s == null) return new Reward(List.of(), "");
            return new Reward(s.getStringList("commands"), s.getString("message", ""));
        }
    }

    public final String id;
    public final String displayName;
    public final int weight;
    public final Material block;
    public final String chestName;
    public final String hologram;
    public final Particle particle;
    public final int particleCount;
    public final String spawnSound;
    public final String claimSound;
    public final String difficulty;   // may be empty
    public final int durationMinutes; // 0 = global
    public final int discoveryPoints;
    public final int claimPoints;
    public final Reward discoveryReward;
    public final Reward claimReward;
    public final LootTable loot;

    private Tier(String id, ConfigurationSection s, Logger log) {
        this.id = id;
        this.displayName = s.getString("display-name", "<white>" + Util.prettyKey(id));
        this.weight = Math.max(0, s.getInt("weight", 1));

        Material m = Material.matchMaterial(s.getString("block", "CHEST"));
        if (m == null || !m.isBlock()) {
            log.warning("Tier '" + id + "': invalid chest block, using CHEST");
            m = Material.CHEST;
        }
        this.block = m;

        this.chestName = s.getString("chest-name", "<tier> <gray>Treasure");
        this.hologram = s.getString("hologram", "<tier> <yellow>Treasure");

        Particle pt = null;
        String pn = s.getString("particle.type", "");
        if (pn != null && !pn.isBlank()) {
            try {
                pt = Particle.valueOf(pn.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                log.warning("Tier '" + id + "': unknown particle " + pn);
            }
        }
        this.particle = pt;
        this.particleCount = Math.max(1, s.getInt("particle.count", 4));
        this.spawnSound = s.getString("spawn-sound", "");
        this.claimSound = s.getString("claim-sound", "");
        String diff = s.getString("difficulty", "");
        this.difficulty = diff == null ? "" : diff.trim();
        this.durationMinutes = Math.max(0, s.getInt("duration-minutes", 0));
        this.discoveryPoints = s.getInt("points.discovery", 1);
        this.claimPoints = s.getInt("points.claim", 3);
        this.discoveryReward = Reward.parse(s.getConfigurationSection("rewards.discovery"));
        this.claimReward = Reward.parse(s.getConfigurationSection("rewards.claim"));
        this.loot = LootTable.parse(s.getConfigurationSection("loot"), log, "tier " + id);
    }

    public static Tier parse(String id, ConfigurationSection s, Logger log) {
        return new Tier(id, s, log);
    }

    public Component display() {
        return Msg.parse(displayName);
    }
}
