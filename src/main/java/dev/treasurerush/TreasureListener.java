package dev.treasurerush;

import dev.treasurerush.game.EventManager;
import dev.treasurerush.game.Treasure;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.List;

public final class TreasureListener implements Listener {
    private final TreasureRushPlugin plugin;
    private final EventManager events;

    public TreasureListener(TreasureRushPlugin plugin) {
        this.plugin = plugin;
        this.events = plugin.events();
    }

    /** Opening the chest pays the reward directly; the chest has no real inventory, so nothing can be duped. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null) return;
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_BLOCK && a != Action.LEFT_CLICK_BLOCK) return;
        Treasure t = events.treasureAt(b);
        if (t == null) return;
        e.setCancelled(true);
        if (a == Action.RIGHT_CLICK_BLOCK && e.getHand() == EquipmentSlot.HAND) {
            events.claim(e.getPlayer(), t);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) {
        if (events.treasureAt(e.getBlock()) != null) {
            e.setCancelled(true);
            plugin.msg().send(e.getPlayer(), "treasure-protected");
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> events.treasureAt(b) != null);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> events.treasureAt(b) != null);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        if (touchesTreasure(e.getBlocks())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        if (touchesTreasure(e.getBlocks())) e.setCancelled(true);
    }

    private boolean touchesTreasure(List<Block> blocks) {
        for (Block b : blocks) if (events.treasureAt(b) != null) return true;
        return false;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        // Event scores are keyed by UUID and stay intact; only transient tracking state is dropped.
        plugin.compass().untrack(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            List<String> pending = plugin.stats().takePending(p.getUniqueId());
            if (!pending.isEmpty()) {
                events.runCommands(pending);
                plugin.msg().send(p, "pending-delivered");
            }
            if (events.current() != null) plugin.msg().send(p, "join-hint");
        }, 40L);
    }
}
