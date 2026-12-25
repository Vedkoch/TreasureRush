package dev.treasurerush.game;

import dev.treasurerush.Msg;
import dev.treasurerush.TreasureRushPlugin;
import dev.treasurerush.config.ClueDifficulty;
import dev.treasurerush.config.Settings;
import dev.treasurerush.util.Util;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Biome;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Generates the clue chain for a treasure and renders clues (some are personal to the viewer). */
public final class ClueService {
    private final TreasureRushPlugin plugin;

    public ClueService(TreasureRushPlugin plugin) {
        this.plugin = plugin;
    }

    public static String biomeKey(Location loc) {
        Biome b = loc.getBlock().getBiome();
        NamespacedKey key = Registry.BIOME.getKey(b);
        return key == null ? "unknown" : key.getKey();
    }

    public List<ClueStage> generate(ClueDifficulty d, Location loc, List<String> customPool, Random rnd) {
        List<ClueStage> out = new ArrayList<>();
        String biome = biomeKey(loc);
        List<String> pool = new ArrayList<>(customPool);
        Collections.shuffle(pool, rnd);
        int coordOcc = 0;
        int customIdx = 0;
        for (ClueType type : d.sequence()) {
            switch (type) {
                case BIOME -> out.add(new ClueStage(type, ' ', 0, 0, biome));
                case DIRECTION -> out.add(new ClueStage(type, ' ', 0, 0, ""));
                case DISTANCE -> out.add(new ClueStage(type, ' ', d.distanceRounding(), 0, ""));
                case CUSTOM -> {
                    if (customIdx < pool.size()) out.add(new ClueStage(type, ' ', 0, 0, pool.get(customIdx++)));
                }
                case COORDINATE -> {
                    char axis = coordOcc % 2 == 0 ? 'X' : 'Z';
                    List<Integer> fz = d.coordinateFuzz();
                    int fuzz = fz.isEmpty() ? 100 : fz.get(Math.min(coordOcc, fz.size() - 1));
                    int actual = axis == 'X' ? loc.getBlockX() : loc.getBlockZ();
                    if (fuzz <= 0) {
                        out.add(new ClueStage(type, axis, actual, actual, ""));
                    } else {
                        int min = actual - rnd.nextInt(fuzz + 1);
                        out.add(new ClueStage(type, axis, min, min + fuzz, ""));
                    }
                    coordOcc++;
                }
            }
        }
        return out;
    }

    public Component render(ClueStage st, Player viewer, Treasure t) {
        Msg m = plugin.msg();
        switch (st.type()) {
            case BIOME:
                return m.get("clue-biome", Msg.p("biome", Util.prettyKey(st.text())));
            case CUSTOM:
                return m.get("clue-custom", Placeholder.parsed("text", st.text()));
            case COORDINATE:
                if (st.min() == st.max()) {
                    return m.get("clue-coordinate-exact", Msg.p("axis", st.axis()), Msg.p("value", st.min()));
                }
                return m.get("clue-coordinate", Msg.p("axis", st.axis()), Msg.p("min", st.min()), Msg.p("max", st.max()));
            default:
                break;
        }
        // DIRECTION and DISTANCE depend on who is looking
        if (viewer == null) return m.get("clue-unavailable");
        Location target = t.center();
        if (viewer.getWorld() != target.getWorld()) {
            return m.get("clue-other-world", Msg.p("world", target.getWorld().getName()));
        }
        Location from = viewer.getLocation();
        double dx = target.getX() - from.getX();
        double dz = target.getZ() - from.getZ();
        if (st.type() == ClueType.DIRECTION) {
            double deg = Math.toDegrees(Math.atan2(dx, -dz)); // 0 = north, clockwise
            if (deg < 0) deg += 360;
            int idx = (int) Math.round(deg / 45.0) % 8;
            return m.get("clue-direction", Msg.p("direction", plugin.settings().directionNames.get(idx)));
        }
        int step = Math.max(1, st.min());
        double dist = Math.hypot(dx, dz);
        if (dist < step) return m.get("clue-distance-close", Msg.p("distance", step));
        long rounded = Math.max(step, Math.round(dist / step) * (long) step);
        return m.get("clue-distance", Msg.p("distance", rounded));
    }

    public Settings settings() {
        return plugin.settings();
    }
}
