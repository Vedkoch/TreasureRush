package dev.treasurerush.config;

import dev.treasurerush.Msg;
import dev.treasurerush.util.Util;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.logging.Logger;

/** Weighted loot table. Entries are items and/or console commands. */
public final class LootTable {
    public record Entry(String id, int weight, Material material, int min, int max, String name,
                        List<String> lore, Map<Enchantment, Integer> enchants, List<String> commands) {}

    public record Result(List<ItemStack> items, List<String> commands) {}

    private final int rollsMin;
    private final int rollsMax;
    private final List<Entry> entries;

    private LootTable(int rollsMin, int rollsMax, List<Entry> entries) {
        this.rollsMin = rollsMin;
        this.rollsMax = rollsMax;
        this.entries = entries;
    }

    public static LootTable parse(ConfigurationSection sec, Logger log, String owner) {
        List<Entry> list = new ArrayList<>();
        if (sec == null) return new LootTable(0, 0, list);
        int rMin = Math.max(0, sec.getInt("rolls.min", 1));
        int rMax = Math.max(rMin, sec.getInt("rolls.max", rMin));
        ConfigurationSection es = sec.getConfigurationSection("entries");
        if (es != null) {
            for (String id : es.getKeys(false)) {
                ConfigurationSection e = es.getConfigurationSection(id);
                if (e == null) continue;
                int weight = Math.max(0, e.getInt("weight", 1));
                String matName = e.getString("material");
                Material mat = null;
                if (matName != null) {
                    mat = Material.matchMaterial(matName);
                    if (mat == null || !mat.isItem() || mat.isAir()) {
                        log.warning("[" + owner + "] loot entry '" + id + "': unknown material " + matName);
                        continue;
                    }
                }
                List<String> cmds = e.getStringList("commands");
                if (mat == null && cmds.isEmpty()) continue;
                int min = Math.max(1, e.getInt("min", 1));
                int max = Math.max(min, e.getInt("max", min));
                Map<Enchantment, Integer> ench = new LinkedHashMap<>();
                ConfigurationSection enc = e.getConfigurationSection("enchantments");
                if (enc != null) {
                    for (String k : enc.getKeys(false)) {
                        Enchantment en = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(k.toLowerCase(Locale.ROOT)));
                        if (en == null) {
                            log.warning("[" + owner + "] loot entry '" + id + "': unknown enchantment " + k);
                            continue;
                        }
                        ench.put(en, enc.getInt(k, 1));
                    }
                }
                list.add(new Entry(id, weight, mat, min, max, e.getString("name"),
                        e.getStringList("lore"), ench, cmds));
            }
        }
        return new LootTable(rMin, rMax, list);
    }

    public Result roll(Random rnd) {
        List<ItemStack> items = new ArrayList<>();
        List<String> commands = new ArrayList<>();
        if (entries.isEmpty()) return new Result(items, commands);
        int rolls = rollsMin + rnd.nextInt(rollsMax - rollsMin + 1);
        for (int i = 0; i < rolls; i++) {
            Entry e = Util.weighted(entries, Entry::weight, rnd);
            if (e == null) continue;
            if (e.material() != null) items.add(build(e, rnd));
            commands.addAll(e.commands());
        }
        return new Result(items, commands);
    }

    private ItemStack build(Entry e, Random rnd) {
        int amount = e.min() + rnd.nextInt(e.max() - e.min() + 1);
        amount = Math.min(amount, e.material().getMaxStackSize());
        ItemStack item = new ItemStack(e.material(), amount);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        if (e.name() != null && !e.name().isBlank()) {
            meta.displayName(Msg.parse(e.name()).decoration(TextDecoration.ITALIC, false));
        }
        if (!e.lore().isEmpty()) {
            List<Component> lore = new ArrayList<>();
            for (String l : e.lore()) lore.add(Msg.parse(l).decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
        }
        for (Map.Entry<Enchantment, Integer> en : e.enchants().entrySet()) {
            if (meta instanceof EnchantmentStorageMeta esm) esm.addStoredEnchant(en.getKey(), en.getValue(), true);
            else meta.addEnchant(en.getKey(), en.getValue(), true);
        }
        item.setItemMeta(meta);
        return item;
    }
}
