package dev.treasurerush.game;

import dev.treasurerush.TreasureRushPlugin;
import dev.treasurerush.config.Settings;
import dev.treasurerush.config.Tier;
import dev.treasurerush.config.WorldSettings;
import dev.treasurerush.util.Util;
import org.bukkit.Chunk;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;

import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

/**
 * Finds treasure spots with minimal chunk impact: at most one chunk per attempt, loaded asynchronously,
 * and (by default) only chunks that already exist on disk, so no terrain is ever generated.
 */
public final class LocationFinder {
    public record Found(Location loc, WorldSettings.Fixed fixed) {}

    private final TreasureRushPlugin plugin;
    private final Random rnd = new Random();

    public LocationFinder(TreasureRushPlugin plugin) {
        this.plugin = plugin;
    }

    /** Calls cb on the main thread with a result, or null if nothing valid was found. */
    public void find(World world, WorldSettings ws, Tier tier, List<Location> avoid, Consumer<Found> cb) {
        Settings s = plugin.settings();
        if (!ws.fixed.isEmpty() && rnd.nextDouble() < ws.fixedChance) {
            List<WorldSettings.Fixed> eligible = ws.fixed.stream()
                    .filter(f -> f.tier() == null || f.tier().equals(tier.id))
                    .filter(f -> farEnough(new Location(world, f.x(), f.y(), f.z()), avoid, 1))
                    .toList();
            if (!eligible.isEmpty()) {
                WorldSettings.Fixed f = eligible.get(rnd.nextInt(eligible.size()));
                withChunk(world, f.x() >> 4, f.z() >> 4, true, chunk -> {
                    Block b = world.getBlockAt(f.x(), f.y(), f.z());
                    if (chunk == null || b.getState() instanceof Container) cb.accept(null);
                    else cb.accept(new Found(b.getLocation(), f));
                });
                return;
            }
        }
        if (world.getEnvironment() == World.Environment.NETHER) {
            cb.accept(null); // random surface search is meaningless in the Nether; use fixed-locations
            return;
        }
        attempt(world, ws, avoid, 0, cb);
    }

    private void attempt(World w, WorldSettings ws, List<Location> avoid, int n, Consumer<Found> cb) {
        Settings s = plugin.settings();
        if (n >= s.searchAttempts) {
            cb.accept(null);
            return;
        }
        double min = ws.minRadius, max = ws.maxRadius;
        double r = Math.sqrt(rnd.nextDouble() * (max * max - min * min) + min * min);
        double ang = rnd.nextDouble() * Math.PI * 2;
        int x = (int) Math.floor(ws.centerX + Math.cos(ang) * r);
        int z = (int) Math.floor(ws.centerZ + Math.sin(ang) * r);
        int cx = x >> 4, cz = z >> 4;

        if (!w.getWorldBorder().isInside(new Location(w, x, 64, z))) {
            attempt(w, ws, avoid, n + 1, cb);
            return;
        }
        if (s.requireGenerated && !w.isChunkGenerated(cx, cz)) {
            attempt(w, ws, avoid, n + 1, cb);
            return;
        }
        withChunk(w, cx, cz, !s.requireGenerated, chunk -> {
            Location l = chunk == null ? null : validate(w, ws, x, z, avoid);
            if (l == null) attempt(w, ws, avoid, n + 1, cb);
            else cb.accept(new Found(l, null));
        });
    }

    private Location validate(World w, WorldSettings ws, int x, int z, List<Location> avoid) {
        int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        if (y < ws.minY || y > ws.maxY) return null;
        Block ground = w.getBlockAt(x, y, z);
        Material gm = ground.getType();
        if (!gm.isSolid() || ground.isLiquid() || Tag.LOGS.isTagged(gm) || Tag.LEAVES.isTagged(gm) || Tag.ICE.isTagged(gm)) {
            return null;
        }
        Block spot = ground.getRelative(BlockFace.UP);
        if (spot.isLiquid() || !(spot.isEmpty() || spot.isReplaceable())) return null;
        if (ws.biomeBlacklist.contains(ClueService.biomeKey(spot.getLocation()))) return null;
        Location l = spot.getLocation();
        if (!farEnough(l, avoid, plugin.settings().minSeparation)) return null;
        return l;
    }

    private static boolean farEnough(Location l, List<Location> avoid, int dist) {
        double d2 = (double) dist * dist;
        for (Location a : avoid) {
            if (a.getWorld() == l.getWorld() && a.distanceSquared(l) < d2) return false;
        }
        return true;
    }

    private void withChunk(World w, int cx, int cz, boolean gen, Consumer<Chunk> c) {
        w.getChunkAtAsync(cx, cz, gen).whenComplete((chunk, ex) ->
                Util.runSync(plugin, () -> c.accept(ex != null ? null : chunk)));
    }
}
