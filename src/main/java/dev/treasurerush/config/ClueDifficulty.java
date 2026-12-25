package dev.treasurerush.config;

import dev.treasurerush.game.ClueType;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

public record ClueDifficulty(String id, int initialDelaySeconds, int intervalSeconds, List<ClueType> sequence,
                             int distanceRounding, List<Integer> coordinateFuzz) {

    public static ClueDifficulty parse(String id, ConfigurationSection s, Logger log) {
        List<ClueType> seq = new ArrayList<>();
        for (String n : s.getStringList("sequence")) {
            try {
                seq.add(ClueType.valueOf(n.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                log.warning("Difficulty " + id + ": unknown clue type " + n);
            }
        }
        if (seq.isEmpty()) seq = List.of(ClueType.BIOME, ClueType.DIRECTION, ClueType.DISTANCE, ClueType.COORDINATE);
        return new ClueDifficulty(id, Math.max(0, s.getInt("initial-delay-seconds", 10)),
                Math.max(5, s.getInt("interval-seconds", 60)), seq,
                Math.max(1, s.getInt("distance-rounding", 50)), s.getIntegerList("coordinate-fuzz"));
    }

    public static ClueDifficulty fallback() {
        return new ClueDifficulty("MEDIUM", 20, 75,
                List.of(ClueType.BIOME, ClueType.DIRECTION, ClueType.DISTANCE, ClueType.COORDINATE),
                50, List.of(300, 100));
    }
}
