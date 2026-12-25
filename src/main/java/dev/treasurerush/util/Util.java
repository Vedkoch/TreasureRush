package dev.treasurerush.util;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.Locale;
import java.util.Random;
import java.util.function.ToIntFunction;
import java.util.logging.Level;

public final class Util {
    private static final Object IO_LOCK = new Object();

    private Util() {}

    /** Weighted random pick. Returns null if the collection is empty or all weights are 0. */
    public static <T> T weighted(Collection<T> items, ToIntFunction<T> weight, Random rnd) {
        int total = 0;
        for (T t : items) total += Math.max(0, weight.applyAsInt(t));
        if (total <= 0) return null;
        int r = rnd.nextInt(total);
        for (T t : items) {
            r -= Math.max(0, weight.applyAsInt(t));
            if (r < 0) return t;
        }
        return null;
    }

    /** "dark_forest" -> "Dark Forest" */
    public static String prettyKey(String key) {
        StringBuilder sb = new StringBuilder();
        for (String part : key.toLowerCase(Locale.ROOT).split("[_ ]")) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    public static String duration(long seconds) {
        if (seconds < 0) seconds = 0;
        long h = seconds / 3600, m = (seconds % 3600) / 60, s = seconds % 60;
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m " + s + "s";
        return s + "s";
    }

    /** Runs on the main thread (immediately if already there). */
    public static void runSync(Plugin plugin, Runnable r) {
        if (Bukkit.isPrimaryThread()) r.run();
        else if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, r);
    }

    /** Atomic file write (temp file + move). Async unless sync is requested or the plugin is disabling. */
    public static void writeFile(Plugin plugin, File file, String data, boolean sync) {
        Runnable r = () -> {
            synchronized (IO_LOCK) {
                try {
                    Path target = file.toPath();
                    if (target.getParent() != null) Files.createDirectories(target.getParent());
                    Path tmp = target.resolveSibling(file.getName() + ".tmp");
                    Files.writeString(tmp, data, StandardCharsets.UTF_8);
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException e) {
                    plugin.getLogger().log(Level.WARNING, "Could not save " + file.getName(), e);
                }
            }
        };
        if (sync || !plugin.isEnabled()) r.run();
        else Bukkit.getScheduler().runTaskAsynchronously(plugin, r);
    }

    public static void deleteFile(File file) {
        synchronized (IO_LOCK) {
            try { Files.deleteIfExists(file.toPath()); } catch (IOException ignored) {}
        }
    }
}
