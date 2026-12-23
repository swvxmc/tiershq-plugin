package za.tiernation.pvp;

import java.time.Duration;
import java.util.*;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.*;

/** Messages, tier colours and the chest menus. */
final class Ui {
    private Ui() {}
    static Component line(String text, TextColor color) { return Component.text("TN ", TextColor.color(0x3FA7FF), TextDecoration.BOLD).append(Component.text(text, color).decoration(TextDecoration.BOLD, false)); }
    static Component bad(String text) { return line(text, NamedTextColor.RED); }
    static void title(Player p, Component big, Component small, int in, int stay, int out) { p.showTitle(Title.title(big, small, Title.Times.times(Duration.ofMillis(in * 50L), Duration.ofMillis(stay * 50L), Duration.ofMillis(out * 50L)))); }
    /** The same colours as the TierNation Tagger mod. */
    static TextColor tierColor(String tier) { return TextColor.color(switch (tier) { case "HT1" -> 0xFFD700; case "LT1" -> 0xFFA928; case "HT2" -> 0xFF5C5C; case "LT2" -> 0xE0707A; case "HT3" -> 0xB07CFF; case "LT3" -> 0x8F9DFF; case "HT4" -> 0x55C7FF; case "LT4" -> 0x5ED6C2; case "HT5" -> 0xB5BCC4; default -> 0x8A9099; }); }
    static ItemStack icon(Material m, Component name, String... lore) {
        ItemStack i = new ItemStack(m);
        i.editMeta(meta -> { meta.displayName(name.decoration(TextDecoration.ITALIC, false)); meta.lore(Arrays.stream(lore).map(l -> (Component) Component.text(l, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)).toList()); meta.addItemFlags(ItemFlag.values()); });
        return i;
    }

    static final class Menu implements InventoryHolder {
        final Inventory inv; final Map<Integer, Consumer<ClickType>> clicks = new HashMap<>();
        Menu(String title, int rows) { inv = Bukkit.createInventory(this, rows * 9, Component.text(title)); }
        void put(int slot, ItemStack item, Consumer<ClickType> click) { inv.setItem(slot, item); if (click != null) clicks.put(slot, click); }
        @Override public Inventory getInventory() { return inv; }
    }

    static void play(TierNationPvP plugin, Player p) {
        Menu m = new Menu("Play", 5); int main = 0, sub = 0;
        for (Kits.Mode mode : Kits.MODES.values()) {
            String k = mode.name(); var r = plugin.rating(p, k);
            // 16 main gamemodes in two rows of eight, the sub tiers underneath.
            int slot = mode.sub() ? 38 + sub++ + (sub > 2 ? 1 : 0) : 9 + main % 8 + main++ / 8 * 9;
            List<String> lore = new ArrayList<>();
            if (mode.sub()) lore.add("Sub tier"); if (mode.draft()) lore.add("Draft kit: no official kit yet");
            lore.add(r.played() < Elo.PLACEMENTS ? "Placements " + r.played() + "/" + Elo.PLACEMENTS : Elo.rank(r.elo) + "  " + r.elo + " Elo"); lore.add(r.wins + " wins, " + r.losses + " losses");
            lore.add("In queue: " + plugin.queue.size(Matchmaker.key(k, true)) + " ranked, " + plugin.queue.size(Matchmaker.key(k, false)) + " casual"); lore.add(""); lore.add("Left click: ranked"); lore.add("Right click: casual");
            m.put(slot, icon(mode.icon(), Component.text(k, NamedTextColor.GOLD), lore.toArray(String[]::new)), c -> { p.closeInventory(); plugin.join(p, k, !c.isRightClick()); });
        }
        p.openInventory(m.inv);
    }
    static void train(TierNationPvP plugin, Player p) {
        Training.Mode[] modes = Training.Mode.values(); Menu m = new Menu("Training", modes.length);
        Material[] dye = {Material.LIME_DYE, Material.YELLOW_DYE, Material.RED_DYE}; NamedTextColor[] color = {NamedTextColor.GREEN, NamedTextColor.YELLOW, NamedTextColor.RED};
        for (int row = 0; row < modes.length; row++) {
            Training.Mode mode = modes[row]; m.put(row * 9 + 1, icon(mode.icon, Component.text(mode.title, NamedTextColor.GOLD), mode.about), null);
            for (int level = 0; level < 3; level++) {
                int lv = level; var best = plugin.profiles.of(p.getUniqueId(), p.getName()).drills.get(mode.name() + ":" + level);
                boolean today = best != null && java.time.LocalDate.now(java.time.ZoneId.of("Africa/Johannesburg")).toString().equals(best.on);
                String[] lore = mode == Training.Mode.BOT ? new String[]{"Click to fight"} : new String[]{"Today: " + (today ? (int) best.day : "-"), "All-time: " + (best == null ? "-" : (int) best.all), "Click to start"};
                m.put(row * 9 + 3 + level * 2, icon(dye[level], Component.text(Training.LEVELS[level], color[level]), lore), c -> { p.closeInventory(); plugin.train(p, mode, lv); });
            }
        }
        p.openInventory(m.inv);
    }
}
