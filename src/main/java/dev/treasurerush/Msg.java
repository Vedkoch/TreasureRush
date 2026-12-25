package dev.treasurerush;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

/** MiniMessage helper. All player-facing text lives in config.yml under "messages:". */
public final class Msg {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private final TreasureRushPlugin plugin;

    public Msg(TreasureRushPlugin plugin) {
        this.plugin = plugin;
    }

    public static Component parse(String s, TagResolver... r) {
        return MM.deserialize(s == null ? "" : s, r);
    }

    public static TagResolver p(String key, Object value) {
        return Placeholder.unparsed(key, String.valueOf(value));
    }

    public static TagResolver c(String key, Component value) {
        return Placeholder.component(key, value);
    }

    public Component get(String key, TagResolver... r) {
        String raw = plugin.getConfig().getString("messages." + key);
        if (raw == null) raw = "<red>[missing message: " + key + "]";
        return MM.deserialize(raw, r);
    }

    public Component prefixed(String key, TagResolver... r) {
        return get("prefix").append(get(key, r));
    }

    public void send(CommandSender to, String key, TagResolver... r) {
        to.sendMessage(prefixed(key, r));
    }

    public void broadcast(String key, TagResolver... r) {
        Bukkit.broadcast(prefixed(key, r));
    }
}
