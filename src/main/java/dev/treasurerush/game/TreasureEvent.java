package dev.treasurerush.game;

import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class TreasureEvent {
    public static final class Score {
        public String name = "?";
        public int points, claims, discoveries;
    }

    public final long startedAt;
    public final List<Treasure> treasures = new ArrayList<>();
    private final Map<UUID, Score> scores = new HashMap<>();

    public TreasureEvent(long startedAt) {
        this.startedAt = startedAt;
    }

    /** Scores are keyed by UUID so they survive a player disconnecting. */
    public Score score(Player p) {
        Score s = scores.computeIfAbsent(p.getUniqueId(), k -> new Score());
        s.name = p.getName();
        return s;
    }

    public List<Map.Entry<UUID, Score>> ranking() {
        List<Map.Entry<UUID, Score>> list = new ArrayList<>(scores.entrySet());
        list.sort((a, b) -> {
            int c = Integer.compare(b.getValue().points, a.getValue().points);
            if (c != 0) return c;
            c = Integer.compare(b.getValue().claims, a.getValue().claims);
            return c != 0 ? c : Integer.compare(b.getValue().discoveries, a.getValue().discoveries);
        });
        return list;
    }

    public int activeCount() {
        int n = 0;
        for (Treasure t : treasures) if (!t.removed) n++;
        return n;
    }
}
