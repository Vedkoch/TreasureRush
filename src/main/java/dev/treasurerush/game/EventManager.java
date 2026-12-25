package dev.treasurerush.game;

import dev.treasurerush.Msg;
import dev.treasurerush.TreasureRushPlugin;
import dev.treasurerush.config.ClueDifficulty;
import dev.treasurerush.config.LootTable;
import dev.treasurerush.config.Settings;
import dev.treasurerush.config.Tier;
import dev.treasurerush.config.WorldSettings;
import dev.treasurerush.util.Util;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Owns the event lifecycle: start, clue schedule, discovery, claiming, expiry, leaderboard, persistence. */
public final class EventManager {
    public enum StartResult { STARTED_SEARCHING, ALREADY_RUNNING, SEARCH_IN_PROGRESS, NO_WORLDS, NO_TIERS, UNKNOWN_TIER, UNKNOWN_WORLD }

    public enum EndReason { COMPLETED, STOPPED, REPLACED, SHUTDOWN }

    private record Ctx(Tier tier, WorldSettings world, int total, List<Treasure> placed, CommandSender initiator) {}

    private final TreasureRushPlugin plugin;
    private final Random rnd = new Random();
    private final Map<String, Treasure> byBlock = new HashMap<>();
    private final File stateFile;

    private TreasureEvent current;
    private boolean starting;
    private boolean shuttingDown;
    private BukkitTask task;

    public EventManager(TreasureRushPlugin plugin) {
        this.plugin = plugin;
        this.stateFile = new File(plugin.getDataFolder(), "active.yml");
    }

    // ------------------------------------------------------------------ accessors

    public TreasureEvent current() { return current; }

    public boolean isStarting() { return starting; }

    public boolean isBusy() { return starting || current != null; }

    public Treasure treasureAt(Block b) {
        if (current == null || byBlock.isEmpty()) return null;
        return byBlock.get(keyOf(b.getLocation()));
    }

    public Treasure nearestActive(Location from) {
        if (current == null) return null;
        Treasure best = null;
        double bestD = Double.MAX_VALUE;
        for (Treasure t : current.treasures) {
            if (t.removed || t.location.getWorld() != from.getWorld()) continue;
            double d = t.location.distanceSquared(from);
            if (d < bestD) { bestD = d; best = t; }
        }
        return best;
    }

    private static String keyOf(Location l) {
        return l.getWorld().getName() + ":" + l.getBlockX() + ":" + l.getBlockY() + ":" + l.getBlockZ();
    }

    // ------------------------------------------------------------------ starting

    /** count <= 0 picks a random amount from the configured range. */
    public StartResult start(String tierId, String worldName, int count, boolean replace, CommandSender initiator) {
        Settings s = plugin.settings();
        if (starting) return StartResult.SEARCH_IN_PROGRESS;
        if (current != null && !replace) return StartResult.ALREADY_RUNNING;

        Tier tier = null;
        if (tierId != null) {
            tier = s.tier(tierId);
            if (tier == null) return StartResult.UNKNOWN_TIER;
        }
        WorldSettings ws = null;
        if (worldName != null) {
            ws = s.world(worldName);
            if (ws == null || Bukkit.getWorld(ws.name) == null) return StartResult.UNKNOWN_WORLD;
        } else if (availableWorlds().isEmpty()) {
            return StartResult.NO_WORLDS;
        }
        if (s.tiers.isEmpty()) return StartResult.NO_TIERS;

        if (current != null) end(EndReason.REPLACED);

        int total = count > 0 ? count : s.minTreasures + rnd.nextInt(s.maxTreasures - s.minTreasures + 1);
        total = Math.min(total, s.maxPerCommand);
        starting = true;
        placeNext(new Ctx(tier, ws, total, new ArrayList<>(), initiator), 0);
        return StartResult.STARTED_SEARCHING;
    }

    private List<WorldSettings> availableWorlds() {
        return plugin.settings().worlds.values().stream()
                .filter(w -> w.enabled && Bukkit.getWorld(w.name) != null).toList();
    }

    private void placeNext(Ctx ctx, int index) {
        if (shuttingDown || !plugin.isEnabled()) {
            ctx.placed.forEach(t -> plugin.visuals().remove(t, true));
            starting = false;
            return;
        }
        if (index >= ctx.total) { finish(ctx); return; }
        Settings s = plugin.settings();
        Tier tier = ctx.tier != null ? ctx.tier : Util.weighted(s.tiers.values(), t -> t.weight, rnd);
        WorldSettings ws = ctx.world != null ? ctx.world : Util.weighted(availableWorlds(), w -> w.weight, rnd);
        World world = ws == null ? null : Bukkit.getWorld(ws.name);
        if (tier == null || ws == null || world == null) { finish(ctx); return; }

        List<Location> avoid = ctx.placed.stream().map(t -> t.location).toList();
        plugin.finder().find(world, ws, tier, avoid, found -> {
            if (found == null) {
                plugin.getLogger().warning("No valid treasure location found in world '" + ws.name + "' (tier " + tier.id + ").");
                placeNext(ctx, index + 1);
                return;
            }
            if (shuttingDown || !plugin.isEnabled()) { placeNext(ctx, index); return; }
            Treasure t = create(ctx.placed.size() + 1, tier, ws, found);
            plugin.visuals().place(t);
            ctx.placed.add(t);
            placeNext(ctx, index + 1);
        });
    }

    private Treasure create(int number, Tier tier, WorldSettings ws, LocationFinder.Found found) {
        Settings s = plugin.settings();
        String diffId = !tier.difficulty.isEmpty() ? tier.difficulty : (!ws.difficulty.isEmpty() ? ws.difficulty : s.defaultDifficulty);
        ClueDifficulty d = s.difficulties.get(diffId.toUpperCase(Locale.ROOT));
        if (d == null) d = s.difficulties.get(s.defaultDifficulty);
        List<String> customPool = found.fixed() != null && !found.fixed().clues().isEmpty()
                ? found.fixed().clues() : ws.customClues;
        List<ClueStage> stages = plugin.clues().generate(d, found.loc(), customPool, rnd);
        double ang = rnd.nextDouble() * Math.PI * 2;
        Treasure t = new Treasure(number, tier, found.loc(), found.loc().getBlock().getBlockData(),
                stages, Math.cos(ang), Math.sin(ang));
        t.clueIntervalMs = d.intervalSeconds() * 1000L;
        t.nextClueAt = System.currentTimeMillis() + d.initialDelaySeconds() * 1000L;
        return t;
    }

    private void finish(Ctx ctx) {
        starting = false;
        Msg msg = plugin.msg();
        if (ctx.placed.isEmpty()) {
            if (ctx.initiator != null) msg.send(ctx.initiator, "start-failed");
            plugin.getLogger().warning("Treasure event could not start: no valid locations.");
            return;
        }
        long now = System.currentTimeMillis();
        Settings s = plugin.settings();
        TreasureEvent ev = new TreasureEvent(now);
        long latest = 0;
        List<Component> tiers = new ArrayList<>();
        for (Treasure t : ctx.placed) {
            int mins = t.tier.durationMinutes > 0 ? t.tier.durationMinutes : s.durationMinutes;
            t.expiresAt = mins > 0 ? now + mins * 60_000L : 0;
            if (t.expiresAt == 0) latest = Long.MAX_VALUE;
            else if (latest != Long.MAX_VALUE) latest = Math.max(latest, t.expiresAt);
            ev.treasures.add(t);
            byBlock.put(keyOf(t.location), t);
            tiers.add(t.tier.display());
        }
        current = ev;
        persistState(false);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 10L);

        String time = latest == Long.MAX_VALUE ? "no limit" : Util.duration((latest - now) / 1000);
        msg.broadcast("event-started", Msg.p("count", ctx.placed.size()), Msg.p("time", time),
                Msg.c("tiers", Component.join(JoinConfiguration.commas(true), tiers)));
    }

    // ------------------------------------------------------------------ ticking

    private void tick() {
        TreasureEvent ev = current;
        if (ev == null) return;
        long now = System.currentTimeMillis();
        for (Treasure t : new ArrayList<>(ev.treasures)) {
            if (t.removed) continue;
            if (t.expiresAt > 0 && now >= t.expiresAt) { expire(t); continue; }
            plugin.visuals().tick(t);
            if (t.revealed < t.clues.size() && now >= t.nextClueAt) revealNext(t, now);
        }
        checkDiscovery(ev);
        if (current == ev && ev.activeCount() == 0) end(EndReason.COMPLETED);
    }

    private void revealNext(Treasure t, long now) {
        ClueStage st = t.clues.get(t.revealed);
        t.revealed++;
        t.nextClueAt = now + t.clueIntervalMs;
        boolean worldOnly = plugin.settings().clueWorldOnly;
        Component prefix = plugin.msg().get("clue-prefix", Msg.p("number", t.number), Msg.c("tier", t.tier.display()),
                Msg.p("index", t.revealed), Msg.p("total", t.clues.size()));
        for (Player pl : Bukkit.getOnlinePlayers()) {
            if (!pl.hasPermission("treasurerush.participate")) continue;
            if (worldOnly && pl.getWorld() != t.location.getWorld()) continue;
            pl.sendMessage(prefix.append(plugin.clues().render(st, pl, t)));
            pl.playSound(pl.getLocation(), "block.note_block.pling", 0.7f, 1.4f);
        }
    }

    private void checkDiscovery(TreasureEvent ev) {
        double r = plugin.settings().discoveryRadius;
        double r2 = r * r;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR || !p.hasPermission("treasurerush.participate")) continue;
            for (Treasure t : ev.treasures) {
                if (t.removed || t.discoveredBy != null) continue;
                if (p.getWorld() != t.location.getWorld()) continue;
                if (p.getLocation().distanceSquared(t.center()) <= r2) discover(ev, p, t);
            }
        }
    }

    private void discover(TreasureEvent ev, Player p, Treasure t) {
        t.discoveredBy = p.getUniqueId();
        TreasureEvent.Score sc = ev.score(p);
        sc.points += t.tier.discoveryPoints;
        sc.discoveries++;
        giveReward(p.getUniqueId(), p.getName(), t.tier.discoveryReward, vars(p.getName(), p.getUniqueId(), t, t.tier.discoveryPoints),
                Msg.c("tier_name", t.tier.display()));
        plugin.msg().broadcast("discovered", Msg.p("player", p.getName()), Msg.p("number", t.number),
                Msg.c("tier", t.tier.display()));
    }

    // ------------------------------------------------------------------ claiming

    public void claim(Player p, Treasure t) {
        TreasureEvent ev = current;
        if (ev == null || t.removed) { plugin.msg().send(p, "already-claimed"); return; }
        if (!p.hasPermission("treasurerush.claim")) { plugin.msg().send(p, "no-permission"); return; }
        if (!t.tryClaim(p.getUniqueId())) { plugin.msg().send(p, "already-claimed"); return; }

        // From here on this treasure belongs to p, and nobody else can ever claim it.
        t.removed = true;
        t.claimedByName = p.getName();
        byBlock.remove(keyOf(t.location));
        if (t.discoveredBy == null) discover(ev, p, t);

        LootTable.Result res = t.tier.loot.roll(rnd);
        List<String> names = new ArrayList<>();
        for (ItemStack it : res.items()) {
            names.add(it.getAmount() + "x " + Util.prettyKey(it.getType().name()));
            for (ItemStack left : p.getInventory().addItem(it).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
        }
        Map<String, String> v = vars(p.getName(), p.getUniqueId(), t, t.tier.claimPoints);
        runCommands(res.commands().stream().map(c -> fill(c, v)).toList());

        TreasureEvent.Score sc = ev.score(p);
        sc.points += t.tier.claimPoints;
        sc.claims++;
        giveReward(p.getUniqueId(), p.getName(), t.tier.claimReward, v, Msg.c("tier_name", t.tier.display()));

        plugin.visuals().celebrate(t);
        plugin.visuals().remove(t, false);
        if (!names.isEmpty()) plugin.msg().send(p, "claim-loot", Msg.p("items", String.join(", ", names)));
        plugin.msg().broadcast("claimed", Msg.p("player", p.getName()), Msg.p("number", t.number),
                Msg.c("tier", t.tier.display()));
        persistState(false);
        if (ev.activeCount() == 0) end(EndReason.COMPLETED);
    }

    private void expire(Treasure t) {
        t.removed = true;
        byBlock.remove(keyOf(t.location));
        plugin.visuals().remove(t, false);
        plugin.msg().broadcast("expired", Msg.p("number", t.number), Msg.c("tier", t.tier.display()));
        if (plugin.settings().revealOnTimeout) {
            plugin.msg().broadcast("expired-reveal", Msg.p("world", t.location.getWorld().getName()),
                    Msg.p("x", t.location.getBlockX()), Msg.p("y", t.location.getBlockY()), Msg.p("z", t.location.getBlockZ()));
        }
        persistState(false);
    }

    // ------------------------------------------------------------------ ending

    public boolean stop() {
        if (current == null) return false;
        end(EndReason.STOPPED);
        return true;
    }

    public void shutdown() {
        shuttingDown = true;
        end(EndReason.SHUTDOWN);
    }

    private void end(EndReason reason) {
        TreasureEvent ev = current;
        if (ev == null) return;
        current = null;
        if (task != null) { task.cancel(); task = null; }
        boolean sync = reason == EndReason.SHUTDOWN;
        for (Treasure t : ev.treasures) {
            if (t.removed) continue;
            t.removed = true;
            t.tryClaim(null); // lock it so nothing can claim during cleanup
            plugin.visuals().remove(t, sync);
        }
        byBlock.clear();
        persistState(sync);
        if (reason == EndReason.STOPPED) plugin.msg().broadcast("event-stopped");
        if (reason == EndReason.COMPLETED) finalizeLeaderboard(ev);
    }

    private void finalizeLeaderboard(TreasureEvent ev) {
        Msg msg = plugin.msg();
        Settings s = plugin.settings();
        msg.broadcast("event-complete");
        List<Map.Entry<UUID, TreasureEvent.Score>> rank = ev.ranking();
        if (rank.isEmpty()) { Bukkit.broadcast(msg.prefixed("leaderboard-empty")); return; }
        Bukkit.broadcast(msg.get("leaderboard-header"));
        int shown = Math.min(s.topSize, rank.size());
        for (int i = 0; i < shown; i++) {
            TreasureEvent.Score sc = rank.get(i).getValue();
            Bukkit.broadcast(msg.get("leaderboard-line", Msg.p("place", i + 1), Msg.p("player", sc.name),
                    Msg.p("points", sc.points), Msg.p("claims", sc.claims), Msg.p("discoveries", sc.discoveries)));
        }
        for (int i = 0; i < rank.size(); i++) {
            Tier.Reward r = s.placeRewards.get(i + 1);
            if (r == null) continue;
            UUID id = rank.get(i).getKey();
            TreasureEvent.Score sc = rank.get(i).getValue();
            Map<String, String> v = new LinkedHashMap<>();
            v.put("player", sc.name);
            v.put("uuid", id.toString());
            v.put("place", String.valueOf(i + 1));
            v.put("points", String.valueOf(sc.points));
            v.put("tier", "");
            v.put("world", "");
            giveReward(id, sc.name, r, v);
        }
        plugin.stats().record(ev, rank.get(0).getKey());
    }

    // ------------------------------------------------------------------ rewards

    private Map<String, String> vars(String player, UUID id, Treasure t, int points) {
        Map<String, String> v = new LinkedHashMap<>();
        v.put("player", player);
        v.put("uuid", id.toString());
        v.put("tier", t.tier.id);
        v.put("world", t.location.getWorld().getName());
        v.put("x", String.valueOf(t.location.getBlockX()));
        v.put("y", String.valueOf(t.location.getBlockY()));
        v.put("z", String.valueOf(t.location.getBlockZ()));
        v.put("points", String.valueOf(points));
        v.put("place", "");
        return v;
    }

    private static String fill(String s, Map<String, String> v) {
        for (Map.Entry<String, String> e : v.entrySet()) s = s.replace("{" + e.getKey() + "}", e.getValue());
        return s;
    }

    /** Online players get the reward now; offline players get their commands queued until they join. */
    private void giveReward(UUID id, String name, Tier.Reward r, Map<String, String> v, TagResolver... extra) {
        List<String> cmds = r.commands().stream().map(c -> fill(c, v)).toList();
        Player p = Bukkit.getPlayer(id);
        if (p == null) {
            plugin.stats().addPending(id, cmds);
            return;
        }
        runCommands(cmds);
        if (r.message() != null && !r.message().isBlank()) {
            List<TagResolver> rs = new ArrayList<>(List.of(extra));
            for (Map.Entry<String, String> e : v.entrySet()) rs.add(Placeholder.unparsed(e.getKey(), e.getValue()));
            p.sendMessage(Msg.parse(r.message(), rs.toArray(new TagResolver[0])));
        }
    }

    public void runCommands(List<String> commands) {
        for (String raw : commands) {
            String c = raw.startsWith("/") ? raw.substring(1) : raw;
            if (c.isBlank()) continue;
            try {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c);
            } catch (Exception e) {
                plugin.getLogger().warning("Reward command failed: " + c + " (" + e.getMessage() + ")");
            }
        }
    }

    // ------------------------------------------------------------------ persistence (crash safety)

    /** Remembers placed chests on disk so they can be removed if the server dies mid-event. */
    private void persistState(boolean sync) {
        if (byBlock.isEmpty()) { Util.deleteFile(stateFile); return; }
        YamlConfiguration y = new YamlConfiguration();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Treasure t : byBlock.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("world", t.location.getWorld().getName());
            m.put("x", t.location.getBlockX());
            m.put("y", t.location.getBlockY());
            m.put("z", t.location.getBlockZ());
            m.put("block", t.tier.block.name());
            m.put("original", t.original.getAsString());
            list.add(m);
        }
        y.set("treasures", list);
        Util.writeFile(plugin, stateFile, y.saveToString(), sync);
    }

    /** Called on enable: removes chests left behind by a crash. */
    public void cleanupOrphans() {
        if (!stateFile.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(stateFile);
        for (Map<?, ?> m : y.getMapList("treasures")) {
            try {
                World w = Bukkit.getWorld(String.valueOf(m.get("world")));
                if (w == null) continue;
                final int x = ((Number) m.get("x")).intValue();
                final int yy = ((Number) m.get("y")).intValue();
                final int z = ((Number) m.get("z")).intValue();
                final Material mat = Material.valueOf(String.valueOf(m.get("block")));
                final BlockData orig = Bukkit.createBlockData(String.valueOf(m.get("original")));
                w.getChunkAtAsync(x >> 4, z >> 4, false).thenAccept(chunk -> Util.runSync(plugin, () -> {
                    Block b = w.getBlockAt(x, yy, z);
                    if (b.getType() == mat) b.setBlockData(orig, false);
                }));
            } catch (Exception e) {
                plugin.getLogger().warning("Could not clean up an orphaned treasure: " + e.getMessage());
            }
        }
        Util.deleteFile(stateFile);
    }
}
