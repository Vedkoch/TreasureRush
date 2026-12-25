package dev.treasurerush.game;

import dev.treasurerush.config.Tier;
import org.bukkit.Location;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.TextDisplay;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** One hidden chest. All mutation happens on the main thread; the claim flag is atomic as a safety net. */
public final class Treasure {
    public final String id = UUID.randomUUID().toString().substring(0, 8);
    public final int number;
    public final Tier tier;
    public final Location location;      // block location of the chest
    public final BlockData original;     // block that was replaced
    public final List<ClueStage> clues;
    public final double dirX, dirZ;      // fixed unit vector used to offset the compass target

    public int revealed;
    public long nextClueAt;
    public long clueIntervalMs;
    public long expiresAt;               // 0 = never
    public boolean removed;              // claimed, expired or cleaned up
    public UUID discoveredBy;
    public UUID claimedBy;
    public String claimedByName;
    public TextDisplay hologram;

    private final AtomicBoolean claimed = new AtomicBoolean(false);

    public Treasure(int number, Tier tier, Location location, BlockData original,
                    List<ClueStage> clues, double dirX, double dirZ) {
        this.number = number;
        this.tier = tier;
        this.location = location;
        this.original = original;
        this.clues = clues;
        this.dirX = dirX;
        this.dirZ = dirZ;
    }

    public Location center() {
        return location.clone().add(0.5, 0.5, 0.5);
    }

    /** Atomically claims this treasure. Only the first caller ever gets true. */
    public boolean tryClaim(UUID player) {
        if (claimed.compareAndSet(false, true)) {
            claimedBy = player;
            return true;
        }
        return false;
    }

    public boolean isClaimed() {
        return claimed.get();
    }
}
