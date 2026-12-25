package dev.treasurerush;

import dev.treasurerush.config.Settings;
import dev.treasurerush.data.StatsStore;
import dev.treasurerush.game.ClueStage;
import dev.treasurerush.game.EventManager;
import dev.treasurerush.game.Treasure;
import dev.treasurerush.game.TreasureEvent;
import dev.treasurerush.util.Util;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class TreasureCommand implements CommandExecutor, TabCompleter {
    private static final List<String> SUBS = List.of("start", "stop", "force", "reload", "locate", "status");
    private final TreasureRushPlugin plugin;

    public TreasureCommand(TreasureRushPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        Msg msg = plugin.msg();
        if (a.length == 0) { msg.send(s, "usage"); return true; }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "start" -> start(s, a, false);
            case "force" -> start(s, a, true);
            case "stop" -> {
                if (!admin(s)) return true;
                msg.send(s, plugin.events().stop() ? "stop-success" : "stop-none");
            }
            case "reload" -> {
                if (!admin(s)) return true;
                plugin.reloadAll();
                msg.send(s, "reload-success");
            }
            case "locate" -> locate(s, a);
            case "status" -> status(s);
            default -> msg.send(s, "usage");
        }
        return true;
    }

    private boolean admin(CommandSender s) {
        if (s.hasPermission("treasurerush.admin")) return true;
        plugin.msg().send(s, "no-permission");
        return false;
    }

    private static boolean any(String v) {
        return v == null || v.equalsIgnoreCase("random") || v.equalsIgnoreCase("any") || v.equals("-");
    }

    // /treasure start|force [tier|random] [world|random] [count]
    private void start(CommandSender s, String[] a, boolean force) {
        if (!admin(s)) return;
        Msg msg = plugin.msg();
        String tier = a.length > 1 && !any(a[1]) ? a[1] : null;
        String world = a.length > 2 && !any(a[2]) ? a[2] : null;
        int count = 0;
        if (a.length > 3) {
            try { count = Integer.parseInt(a[3]); } catch (NumberFormatException e) { msg.send(s, "usage"); return; }
        }
        EventManager.StartResult r = plugin.events().start(tier, world, count, force, s);
        switch (r) {
            case STARTED_SEARCHING -> msg.send(s, "start-searching");
            case ALREADY_RUNNING -> msg.send(s, "already-running");
            case SEARCH_IN_PROGRESS -> msg.send(s, "search-in-progress");
            case NO_WORLDS -> msg.send(s, "no-worlds");
            case NO_TIERS -> msg.send(s, "no-tiers");
            case UNKNOWN_TIER -> msg.send(s, "unknown-tier");
            case UNKNOWN_WORLD -> msg.send(s, "unknown-world");
        }
    }

    // /treasure locate          -> admins: exact coordinates; players: toggle compass tracking
    // /treasure locate compass  -> admins: toggle compass tracking for themselves
    private void locate(CommandSender s, String[] a) {
        Msg msg = plugin.msg();
        boolean wantCompass = a.length > 1 && a[1].equalsIgnoreCase("compass");
        if (s.hasPermission("treasurerush.admin") && !wantCompass) {
            TreasureEvent ev = plugin.events().current();
            if (ev == null || ev.activeCount() == 0) { msg.send(s, "locate-none"); return; }
            s.sendMessage(msg.get("locate-header"));
            for (Treasure t : ev.treasures) {
                if (t.removed) continue;
                Component line = msg.get("locate-line", Msg.p("number", t.number), Msg.c("tier", t.tier.display()),
                        Msg.p("world", t.location.getWorld().getName()), Msg.p("x", t.location.getBlockX()),
                        Msg.p("y", t.location.getBlockY()), Msg.p("z", t.location.getBlockZ()))
                        .clickEvent(ClickEvent.suggestCommand("/tp @s " + t.location.getBlockX() + " "
                                + (t.location.getBlockY() + 1) + " " + t.location.getBlockZ()));
                s.sendMessage(line);
            }
            return;
        }
        if (!(s instanceof Player p)) { msg.send(s, "player-only"); return; }
        if (!p.hasPermission("treasurerush.compass")) { msg.send(s, "no-permission"); return; }
        Settings st = plugin.settings();
        if (!st.compassEnabled) { msg.send(s, "compass-disabled"); return; }
        if (st.compassRequireItem && !p.getInventory().contains(Material.COMPASS)) { msg.send(s, "compass-no-item"); return; }
        msg.send(s, plugin.compass().toggle(p) ? "compass-on" : "compass-off");
    }

    private void status(CommandSender s) {
        if (!s.hasPermission("treasurerush.status")) { plugin.msg().send(s, "no-permission"); return; }
        Msg msg = plugin.msg();
        TreasureEvent ev = plugin.events().current();
        Player viewer = s instanceof Player p ? p : null;
        long now = System.currentTimeMillis();

        if (ev == null) {
            msg.send(s, plugin.events().isStarting() ? "search-in-progress" : "status-none");
            long next = plugin.scheduler().nextEventAt();
            if (next > 0) msg.send(s, "status-next", Msg.p("time", Util.duration((next - now) / 1000)));
            else msg.send(s, "status-next-none");
            List<Map.Entry<UUID, StatsStore.PlayerStats>> top = plugin.stats().top(3);
            for (int i = 0; i < top.size(); i++) {
                StatsStore.PlayerStats ps = top.get(i).getValue();
                s.sendMessage(msg.get("alltime-line", Msg.p("place", i + 1), Msg.p("player", ps.name),
                        Msg.p("points", ps.points), Msg.p("wins", ps.wins)));
            }
            return;
        }

        long latest = 0;
        boolean unlimited = false;
        for (Treasure t : ev.treasures) {
            if (t.removed) continue;
            if (t.expiresAt == 0) unlimited = true;
            else latest = Math.max(latest, t.expiresAt);
        }
        String left = unlimited ? "unlimited" : Util.duration((latest - now) / 1000);
        s.sendMessage(msg.get("status-header", Msg.p("active", ev.activeCount()),
                Msg.p("total", ev.treasures.size()), Msg.p("time", left)));

        for (Treasure t : ev.treasures) {
            if (t.removed) {
                if (t.claimedByName != null) {
                    s.sendMessage(msg.get("status-treasure-done", Msg.p("number", t.number),
                            Msg.c("tier", t.tier.display()), Msg.p("player", t.claimedByName)));
                } else {
                    s.sendMessage(msg.get("status-treasure-expired", Msg.p("number", t.number),
                            Msg.c("tier", t.tier.display())));
                }
                continue;
            }
            String time = t.expiresAt == 0 ? "unlimited" : Util.duration((t.expiresAt - now) / 1000);
            s.sendMessage(msg.get("status-treasure-active", Msg.p("number", t.number), Msg.c("tier", t.tier.display()),
                    Msg.p("revealed", t.revealed), Msg.p("totalclues", t.clues.size()), Msg.p("time", time)));
            for (int i = 0; i < t.revealed; i++) {
                ClueStage st = t.clues.get(i);
                s.sendMessage(Component.text("  \u2022 ").append(plugin.clues().render(st, viewer, t)));
            }
        }

        List<Map.Entry<UUID, TreasureEvent.Score>> rank = ev.ranking();
        if (!rank.isEmpty()) {
            s.sendMessage(msg.get("leaderboard-header"));
            int shown = Math.min(plugin.settings().topSize, rank.size());
            for (int i = 0; i < shown; i++) {
                TreasureEvent.Score sc = rank.get(i).getValue();
                s.sendMessage(msg.get("leaderboard-line", Msg.p("place", i + 1), Msg.p("player", sc.name),
                        Msg.p("points", sc.points), Msg.p("claims", sc.claims), Msg.p("discoveries", sc.discoveries)));
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>();
        boolean admin = s.hasPermission("treasurerush.admin");
        if (a.length == 1) {
            for (String sub : SUBS) {
                boolean adminOnly = !sub.equals("status") && !sub.equals("locate");
                if (!adminOnly || admin) out.add(sub);
            }
        } else if (admin && (a[0].equalsIgnoreCase("start") || a[0].equalsIgnoreCase("force"))) {
            if (a.length == 2) { out.add("random"); out.addAll(plugin.settings().tierIds()); }
            else if (a.length == 3) {
                out.add("random");
                plugin.settings().worlds.values().stream().filter(w -> w.enabled).forEach(w -> out.add(w.name));
            } else if (a.length == 4) out.addAll(List.of("1", "2", "3", "5"));
        } else if (a.length == 2 && a[0].equalsIgnoreCase("locate") && admin) {
            out.add("compass");
        }
        String prefix = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(prefix));
        return out;
    }
}
