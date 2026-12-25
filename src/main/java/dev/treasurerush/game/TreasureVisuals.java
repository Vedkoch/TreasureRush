package dev.treasurerush.game;

import dev.treasurerush.Msg;
import dev.treasurerush.TreasureRushPlugin;
import dev.treasurerush.util.Util;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Nameable;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Chest placement/removal, custom appearance (name, hologram, particles) and sounds. */
public final class TreasureVisuals {
    private final TreasureRushPlugin plugin;
    private final NamespacedKey idKey;
    private final Random rnd = new Random();

    public TreasureVisuals(TreasureRushPlugin plugin) {
        this.plugin = plugin;
        this.idKey = new NamespacedKey(plugin, "treasure_id");
    }

    public void place(Treasure t) {
        Block b = t.location.getBlock();
        b.setType(t.tier.block, false);

        BlockData data = b.getBlockData();
        if (data instanceof Directional d) {
            List<BlockFace> options = new ArrayList<>();
            for (BlockFace f : new BlockFace[]{BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST}) {
                if (d.getFaces().contains(f)) options.add(f);
            }
            if (!options.isEmpty()) {
                d.setFacing(options.get(rnd.nextInt(options.size())));
                b.setBlockData(d, false);
            }
        }

        BlockState st = b.getState();
        boolean dirty = false;
        if (st instanceof Nameable n) {
            n.customName(Msg.parse(t.tier.chestName, Msg.c("tier", t.tier.display())));
            dirty = true;
        }
        if (st instanceof TileState ts) {
            ts.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, t.id);
            dirty = true;
        }
        if (dirty) st.update(true, false);

        spawnHologram(t);
        sound(t.center(), t.tier.spawnSound);
    }

    /** Restores the original block. force = run immediately (used while the server shuts down). */
    public void remove(Treasure t, boolean force) {
        if (t.hologram != null) {
            t.hologram.remove();
            t.hologram = null;
        }
        World w = t.location.getWorld();
        if (w == null) return;
        Runnable restore = () -> {
            Block b = t.location.getBlock();
            if (b.getType() == t.tier.block) b.setBlockData(t.original, false);
        };
        if (force || w.isChunkLoaded(t.location.getBlockX() >> 4, t.location.getBlockZ() >> 4)) {
            restore.run();
        } else {
            w.getChunkAtAsync(t.location.getBlockX() >> 4, t.location.getBlockZ() >> 4, false)
                    .thenRun(() -> Util.runSync(plugin, restore));
        }
    }

    /** Periodic ambient effects. Does nothing if the chunk is unloaded or nobody is near. */
    public void tick(Treasure t) {
        World w = t.location.getWorld();
        if (w == null || t.removed) return;
        if (!w.isChunkLoaded(t.location.getBlockX() >> 4, t.location.getBlockZ() >> 4)) return;
        Location c = t.center();
        if (w.getNearbyPlayers(c, 48).isEmpty()) return;
        if (t.tier.particle != null) {
            try {
                w.spawnParticle(t.tier.particle, c.getX(), c.getY() + 0.6, c.getZ(), t.tier.particleCount, 0.35, 0.35, 0.35, 0.02);
            } catch (IllegalArgumentException ignored) {
                // particle requires extra data (e.g. DUST) - unsupported, skip silently
            }
        }
        if (t.hologram == null || !t.hologram.isValid()) spawnHologram(t);
    }

    public void celebrate(Treasure t) {
        Location c = t.center();
        World w = c.getWorld();
        if (w == null) return;
        if (plugin.getConfig().getBoolean("effects.celebration", true)) {
            w.spawnParticle(Particle.FIREWORK, c.getX(), c.getY() + 0.8, c.getZ(), 60, 0.5, 0.6, 0.5, 0.15);
            w.spawnParticle(Particle.TOTEM_OF_UNDYING, c.getX(), c.getY() + 0.8, c.getZ(), 30, 0.5, 0.6, 0.5, 0.3);
        }
        sound(c, t.tier.claimSound);
    }

    private void spawnHologram(Treasure t) {
        if (!plugin.getConfig().getBoolean("effects.hologram", true)) return;
        World w = t.location.getWorld();
        if (w == null) return;
        Location l = t.center().add(0, 1.0, 0);
        var text = Msg.parse(t.tier.hologram, Msg.c("tier", t.tier.display()));
        t.hologram = w.spawn(l, TextDisplay.class, d -> {
            d.text(text);
            d.setBillboard(Display.Billboard.CENTER);
            d.setPersistent(false); // never saved with the chunk, so no orphans after a crash
        });
    }

    private void sound(Location c, String key) {
        if (key == null || key.isBlank() || c.getWorld() == null) return;
        c.getWorld().playSound(c, key, SoundCategory.BLOCKS, 1.0f, 1.0f);
    }
}
