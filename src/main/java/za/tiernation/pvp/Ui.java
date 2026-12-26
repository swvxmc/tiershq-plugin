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
    static Component line(String text, TextColor color) { return Component.text("HQ ", TextColor.color(0xFF3B3B), TextDecoration.BOLD).append(Component.text(text, color).decoration(TextDecoration.BOLD, false)); }
    static Component bad(String text) { return line(text, NamedTextColor.RED); }
    static void title(Player p, Component big, Component small, int in, int stay, int out) { p.showTitle(Title.title(big, small, Title.Times.times(Duration.ofMillis(in * 50L), Duration.ofMillis(stay * 50L), Duration.ofMillis(out * 50L)))); }
    /** The same colours as the TierNation Tagger mod. */
    static Component tierTag(String tier) { return Component.text(tier, tierColor(tier), net.kyori.adventure.text.format.TextDecoration.BOLD); }
    static TextColor tierColor(String tier) { if (tier.startsWith("MT")) return RankShow.colour(tier);
        return tierColorOf(tier); }
    private static TextColor tierColorOf(String tier) { return TextColor.color(switch (tier) { case "HT1" -> 0xFFD700; case "LT1" -> 0xFFA928; case "HT2" -> 0xFF5C5C; case "LT2" -> 0xE0707A; case "HT3" -> 0xB07CFF; case "LT3" -> 0x8F9DFF; case "HT4" -> 0x55C7FF; case "LT4" -> 0x5ED6C2; case "HT5" -> 0xB5BCC4; default -> 0x8A9099; }); }
    static Component plain(String text, TextColor color) { return Component.text(text, color).decoration(TextDecoration.ITALIC, false); }
    /** A heading with a symbol either side, like the round and match titles in the video. */
    static Component banner(String word, TextColor color, String symbol) { return Component.text(symbol + " ", TextColor.lerp(0.35f, color, NamedTextColor.WHITE)).append(Component.text(word, color, TextDecoration.BOLD)).append(Component.text(" " + symbol, TextColor.lerp(0.35f, color, NamedTextColor.WHITE))); }
    static Component score(String label, int mine, int theirs, String how) { return Component.text(label, NamedTextColor.WHITE).append(Component.text(mine, NamedTextColor.GREEN)).append(Component.text(" - ", NamedTextColor.GRAY)).append(Component.text(theirs, NamedTextColor.RED)).append(Component.text(how == null ? "" : "  (" + how + ")", NamedTextColor.GRAY)); }
    static ItemStack icon(Material m, Component name, String... lore) {
        ItemStack i = new ItemStack(m);
        i.editMeta(meta -> { meta.displayName(name.decoration(TextDecoration.ITALIC, false)); meta.lore(Arrays.stream(lore).map(l -> (Component) Component.text(l, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)).toList()); meta.addItemFlags(ItemFlag.values()); });
        return i;
    }

    static final class Menu implements InventoryHolder {
        /** Set while the player is moving a kit around: closing saves it. quiet: another editor page opens next. */
        String editor; boolean quiet; String tag; final Inventory inv; final Map<Integer, Consumer<ClickType>> clicks = new HashMap<>();
        Menu(String title, int rows) { inv = Bukkit.createInventory(this, rows * 9, Component.text(Glyphs.caps(title))); }
        Menu(String title, int rows, TextColor color) { inv = Bukkit.createInventory(this, rows * 9, Component.text(title, color)); }
        void put(int slot, ItemStack item, Consumer<ClickType> click) { inv.setItem(slot, item); if (click != null) clicks.put(slot, click); }
        @Override public Inventory getInventory() { return inv; }
    }

    /** /spectate: every live match as a head. Left-click sees the first player's screen, right-click the other's, shift-click a free camera. Refreshes itself. */
    static void spectate(TierNationPvP plugin, Player p) { Menu m = spectateMenu(plugin, p); p.openInventory(m.inv); refreshSpectate(plugin, p, m); }
    private static void refreshSpectate(TierNationPvP plugin, Player p, Menu m) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || !(p.getOpenInventory().getTopInventory().getHolder() instanceof Menu open) || open != m) return;
            Menu n = spectateMenu(plugin, p);
            if (n.inv.getSize() != m.inv.getSize()) { spectate(plugin, p); return; }
            m.inv.setContents(n.inv.getContents()); m.clicks.clear(); m.clicks.putAll(n.clicks); refreshSpectate(plugin, p, m);
        }, 40);
    }
    /** Redraw whatever spectate menu this player has open, in place. */
    private static void redrawSpectate(TierNationPvP plugin, Player p) {
        if (!(p.getOpenInventory().getTopInventory().getHolder() instanceof Menu cur) || !"spectate".equals(cur.tag)) return;
        Menu n = spectateMenu(plugin, p); if (n.inv.getSize() != cur.inv.getSize()) { spectate(plugin, p); return; }
        cur.inv.setContents(n.inv.getContents()); cur.clicks.clear(); cur.clicks.putAll(n.clicks);
    }
    private static Menu spectateMenu(TierNationPvP plugin, Player p) {
        List<Match> live = plugin.liveMatches(); int rows = Math.clamp(2 + (live.size() + 6) / 7, 3, 6);
        Menu m = new Menu("Spectate \u00b7 live matches", rows); m.tag = "spectate";
        for (int s = 0; s < rows * 9; s++) if (s < 9 || s >= (rows - 1) * 9 || s % 9 == 0 || s % 9 == 8) m.put(s, pane(Material.GRAY_STAINED_GLASS_PANE), null);
        boolean staff = p.hasPermission("tiernation.admin"); int slot = 10;
        for (Match x : live) {
            if (slot >= (rows - 1) * 9) break;
            Player a = x.players()[0], b = x.players()[1]; int[] sc = x.scores(); boolean open = staff || x.open(plugin);
            List<Component> lore = new ArrayList<>();
            lore.add(plain(x.kit() + " \u00b7 " + (x.ranked() ? "Ranked" : "Casual") + " \u00b7 first to " + x.firstTo(), NamedTextColor.GRAY));
            lore.add(Component.text("Score  ", NamedTextColor.WHITE).append(Component.text(sc[0], NamedTextColor.GREEN)).append(Component.text(" - ", NamedTextColor.GRAY)).append(Component.text(sc[1], NamedTextColor.RED)).decoration(TextDecoration.ITALIC, false));
            lore.add(plain("Watching: " + x.watchers.size(), NamedTextColor.GRAY)); lore.add(Component.empty());
            if (open) { lore.add(plain("Left-click: see " + a.getName() + "'s screen", NamedTextColor.YELLOW)); lore.add(plain("Right-click: see " + b.getName() + "'s screen", NamedTextColor.YELLOW)); lore.add(plain("Shift-click: free camera over the match", NamedTextColor.AQUA)); }
            else lore.add(plain("One of them turned spectators off", NamedTextColor.RED));
            ItemStack h = new ItemStack(Material.PLAYER_HEAD); h.editMeta(org.bukkit.inventory.meta.SkullMeta.class, meta -> { meta.setPlayerProfile(a.getPlayerProfile()); meta.displayName(Component.text(a.getName(), NamedTextColor.GREEN, TextDecoration.BOLD).append(Component.text("  vs  ", NamedTextColor.GRAY)).append(Component.text(b.getName(), NamedTextColor.RED, TextDecoration.BOLD)).decoration(TextDecoration.ITALIC, false)); meta.lore(lore); });
            h.setAmount(Math.max(1, Math.min(64, x.watchers.size())));
            m.put(slot, h, !open ? null : c -> { p.closeInventory(); p.performCommand("spectate " + (c == ClickType.RIGHT ? b.getName() : a.getName()) + (c.isShiftClick() ? " free" : "")); });
            slot++; if (slot % 9 == 8) slot += 2;
        }
        if (live.isEmpty()) m.put(13, icon(Material.CLOCK, Component.text("No matches right now", NamedTextColor.GRAY), "Check back in a moment"), null);
        int bottom = (rows - 1) * 9; var mine = plugin.settings(p);
        m.put(bottom + 3, icon(Material.SUNFLOWER, Component.text("Refresh", NamedTextColor.YELLOW, TextDecoration.BOLD), "Updates by itself every 2 seconds"), c -> { redrawSpectate(plugin, p); });
        m.put(bottom + 4, icon(Material.BARRIER, Component.text("Close", NamedTextColor.RED, TextDecoration.BOLD)), c -> p.closeInventory());
        m.put(bottom + 5, icon(mine.spectators ? Material.ENDER_EYE : Material.ENDER_PEARL, Component.text("Spectators: " + (mine.spectators ? "ON" : "OFF"), mine.spectators ? NamedTextColor.GREEN : NamedTextColor.RED, TextDecoration.BOLD), "Let other players watch your matches", "Click to switch"), c -> { mine.spectators = !mine.spectators; plugin.profiles.touch(); p.playSound(p, Sound.UI_BUTTON_CLICK, 0.5f, 1.3f); redrawSpectate(plugin, p); });
        return m;
    }
    /** A lobby hotbar item: bold gold name like PvPHQ, one grey line under it. */
    static ItemStack hotbar(Material m, String name, String line) {
        ItemStack i = new ItemStack(m); i.editMeta(x -> { x.itemName(Component.text(name, NamedTextColor.GOLD, TextDecoration.BOLD)); x.lore(List.of(plain(line, NamedTextColor.GRAY), plain("Right-click to open", NamedTextColor.DARK_GRAY))); x.setUnbreakable(true); x.addItemFlags(org.bukkit.inventory.ItemFlag.values()); });
        return i;
    }
    /**
     * PvPClub-style queue menu: a coloured border, the kits in two rows, and a disc at the bottom that flips between
     * Main Kits (blue) and Subtiers (green). Each icon is stacked to how many people are in that gamemode right now.
     */
    private static final Map<UUID, Boolean> LAST_RANKED = new HashMap<>(), DUEL_RESETS = new HashMap<>();
    static boolean duelResets(Player p) { return DUEL_RESETS.getOrDefault(p.getUniqueId(), true); }
    /** After a ranked match: the Elo counts from the old number to the new one, ticking as it goes. */
    /** The Elo change counting up or down in the middle of the screen, with ticking beeps. */
    static void eloCount(TierNationPvP plugin, Player p, String kit, int from, int to, long delay) {
        int steps = 24, diff = to - from; boolean up = diff >= 0; NamedTextColor c = up ? NamedTextColor.GREEN : NamedTextColor.RED;
        Component sub = Component.text("\u2726 " + kit + " Elo  ", NamedTextColor.GRAY).append(Component.text((up ? "+" : "") + diff, c, TextDecoration.BOLD)).append(Component.text(" \u2726", NamedTextColor.GRAY));
        for (int i = 0; i <= steps; i++) { int k = i; Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return; double t = 1 - Math.pow(1 - k / (double) steps, 3); int now = from + (int) Math.round(diff * t);
            boolean last = k == steps;
            title(p, Component.text(now, last ? c : NamedTextColor.WHITE, TextDecoration.BOLD), sub, k == 0 ? 6 : 0, last ? 40 : 6, last ? 14 : 0);
            if (k % 2 == 0 && !last) p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, up ? 1.2f + k * 0.03f : 1.4f - k * 0.03f);
            if (last) p.playSound(p, up ? Sound.ENTITY_PLAYER_LEVELUP : Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, up ? 1.5f : 0.7f);
        }, delay + i * 2L); }
    }
    static boolean lastRanked(Player p) { return LAST_RANKED.getOrDefault(p.getUniqueId(), false); }
    static void queue(TierNationPvP plugin, Player p, boolean ranked) { queue(plugin, p, ranked, false); }
    static boolean subPage(Kits.Mode m) { return m.sub() || m.draft(); }
    static void queue(TierNationPvP plugin, Player p, boolean ranked, boolean subs) {
        if (plugin.session(p) != null) { p.sendMessage(bad("Finish or /leave what you're doing first.")); return; }
        LAST_RANKED.put(p.getUniqueId(), ranked);
        TextColor tone = subs ? NamedTextColor.GREEN : TextColor.color(0x5B7BFF);
        Menu m = new Menu("⚔ " + (ranked ? "Ranked" : "Unranked") + " Duels", 5, tone);
        Material edge = subs ? Material.LIME_STAINED_GLASS_PANE : Material.BLUE_STAINED_GLASS_PANE, middle = subs ? Material.GREEN_STAINED_GLASS_PANE : Material.LIGHT_BLUE_STAINED_GLASS_PANE;
        for (int i = 0; i < 45; i++) { int r = i / 9, c = i % 9; if (r == 0 || r == 4 || c == 0 || c == 8) m.put(i, pane(edge), null); else if (r == 2) m.put(i, pane(middle), null); }
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 28, 29, 30, 31, 32, 33, 34}; int n = 0;
        String mine = Optional.ofNullable(plugin.queue.queueOf(p.getUniqueId())).orElse("");
        for (Kits.Mode mode : Kits.MODES.values()) {
            if (subPage(mode) != subs || n >= slots.length) continue; String k = mode.name();
            int queued = plugin.queue.size(Matchmaker.key(k, ranked)), playing = plugin.playing(k, ranked);
            List<Component> lore = new ArrayList<>();
            lore.add(plain(mode.sub() ? "Subtier gamemode" : mode.draft() ? "Draft gamemode" : "Tier list gamemode", NamedTextColor.DARK_GRAY)); lore.add(Component.empty());
            lore.add(arrow("Queued: ", queued + "")); lore.add(arrow("Playing: ", playing + ""));
            if (ranked) { var r = plugin.rating(p, k); lore.add(arrow("Your rank: ", r.counted() < Elo.PLACEMENTS ? "Placements " + r.played() + "/" + Elo.PLACEMENTS : Elo.rank(r.elo) + " (" + r.elo + " Elo)")); }
            lore.add(Component.empty());
            boolean in = mine.equals(Matchmaker.key(k, ranked));
            lore.add(plain(in ? "You're in this queue. Click to leave." : "Click to queue!", in ? NamedTextColor.RED : NamedTextColor.YELLOW));
            ItemStack icon = new ItemStack(mode.icon(), Math.clamp(queued + playing, 1, 99));
            icon.editMeta(x -> { x.itemName(Component.text(k, in ? NamedTextColor.GREEN : tone, TextDecoration.BOLD)); x.lore(lore); x.addItemFlags(org.bukkit.inventory.ItemFlag.values()); if (in) x.setEnchantmentGlintOverride(true); x.setMaxStackSize(99); });
            m.put(slots[n++], icon, c -> { p.closeInventory(); if (in) { plugin.noRequeue(p); plugin.leave(p); p.sendMessage(line("Left the queue.", NamedTextColor.YELLOW)); } else plugin.join(p, k, ranked); });
        }
        int all = 0; for (Kits.Mode mode : Kits.MODES.values()) all += plugin.queue.size(Matchmaker.key(mode.name(), ranked)) + plugin.playing(mode.name(), ranked);
        // Unranked and Ranked side by side in the middle; the one you're on glows.
        for (int r = 0; r < 2; r++) {
            boolean rk = r == 1, on = rk == ranked; int count = 0; for (Kits.Mode mode : Kits.MODES.values()) count += plugin.queue.size(Matchmaker.key(mode.name(), rk)) + plugin.playing(mode.name(), rk);
            ItemStack it = new ItemStack(rk ? Material.GOLDEN_SWORD : Material.IRON_SWORD); int players = count;
            it.editMeta(x -> { x.itemName(Component.text(rk ? "Ranked" : "Unranked", on ? (rk ? NamedTextColor.GOLD : NamedTextColor.WHITE) : NamedTextColor.GRAY, TextDecoration.BOLD)); x.lore(List.of(plain(rk ? "Win to gain Elo and climb the tiers." : "Casual 1v1s: no Elo on the line.", NamedTextColor.GRAY), Component.empty(), arrow("Players: ", players + ""), Component.empty(), plain(on ? "▶ Showing these queues" : "Click to show these queues", on ? NamedTextColor.GREEN : NamedTextColor.YELLOW))); x.addItemFlags(org.bukkit.inventory.ItemFlag.values()); if (on) x.setEnchantmentGlintOverride(true); });
            m.put(rk ? 23 : 21, it, c -> { if (!on) { p.playSound(p, Sound.UI_BUTTON_CLICK, 0.5f, 1.4f); queue(plugin, p, rk, subs); } });
        }
        ItemStack pages = new ItemStack(subs ? Material.MUSIC_DISC_CAT : Material.MUSIC_DISC_WAIT);
        pages.editMeta(x -> { x.itemName(Component.text("⟳ Kit Pages", NamedTextColor.GOLD, TextDecoration.BOLD)); x.lore(List.of(plain((subs ? "  " : "▶ ") + "Main Kits", subs ? NamedTextColor.GRAY : TextColor.color(0x5B7BFF)), plain((subs ? "▶ " : "  ") + "Subtiers", subs ? NamedTextColor.GREEN : NamedTextColor.GRAY))); x.addItemFlags(org.bukkit.inventory.ItemFlag.values()); });
        m.put(4, icon(Material.CLOCK, Component.text("Quick Queue", NamedTextColor.GREEN, TextDecoration.BOLD), "Straight back into your last queue,", "or the busiest one"), c -> plugin.quickQueue(p));
        m.put(40, pages, c -> { p.playSound(p, Sound.UI_BUTTON_CLICK, 0.5f, 1.4f); queue(plugin, p, ranked, !subs); });
        if (!mine.isEmpty()) m.put(36, icon(Material.BARRIER, Component.text("Leave Queue", NamedTextColor.RED, TextDecoration.BOLD), "You're queued for " + mine.substring(2)), c -> { p.closeInventory(); plugin.noRequeue(p); plugin.leave(p); p.sendMessage(line("Left the queue.", NamedTextColor.YELLOW)); });
        p.openInventory(m.inv);
    }
    private static ItemStack pane(Material m) { ItemStack i = new ItemStack(m); i.editMeta(x -> { x.setHideTooltip(true); }); return i; }
    private static Component arrow(String label, String value) { return Component.text("▶ ", NamedTextColor.GOLD).append(Component.text(label, NamedTextColor.GRAY)).append(Component.text(value, NamedTextColor.WHITE)).decoration(TextDecoration.ITALIC, false); }
    static void play(TierNationPvP plugin, Player p) {
        Menu m = new Menu("Play", 6); int main = 0, sub = 0;
        for (Kits.Mode mode : Kits.MODES.values()) {
            String k = mode.name(); var r = plugin.rating(p, k);
            // 16 main gamemodes in two rows of eight, the sub tiers underneath.
            int slot = mode.sub() ? 36 + sub % 9 + sub++ / 9 * 9 : 9 + main % 9 + main++ / 9 * 9;
            if (slot > 53) continue;
            List<String> lore = new ArrayList<>();
            if (mode.sub()) lore.add("Sub tier"); if (mode.draft()) lore.add("Draft kit: no official kit yet");
            lore.add(r.counted() < Elo.PLACEMENTS ? "Placements " + r.played() + "/" + Elo.PLACEMENTS : Elo.rank(r.elo) + "  " + r.elo + " Elo"); lore.add(r.wins + " wins, " + r.losses + " losses");
            lore.add("In queue: " + plugin.queue.size(Matchmaker.key(k, true)) + " ranked, " + plugin.queue.size(Matchmaker.key(k, false)) + " casual"); lore.add(""); lore.add("Left click: ranked"); lore.add("Right click: casual");
            m.put(slot, icon(mode.icon(), Component.text(k, NamedTextColor.GOLD), lore.toArray(String[]::new)), c -> { p.closeInventory(); plugin.join(p, k, !c.isRightClick()); });
        }
        p.openInventory(m.inv);
    }
    /** Training, sorted by the gamemode each drill is for. */
    static void train(TierNationPvP plugin, Player p) {
        Menu m = new Menu("Training", 4); int n = 0; Material[] icons = {Material.DIAMOND_SWORD, Material.DIAMOND_AXE, Material.MACE, Material.NETHERITE_SPEAR, Material.END_CRYSTAL, Material.GOLDEN_APPLE, Material.NETHERITE_SWORD, Material.TARGET};
        int ci = -1; for (String cat : Training.Mode.CATEGORIES) { ci++; int k = ci; List<String> names = new ArrayList<>(); for (Training.Mode mode : Training.Mode.values()) if (mode.category().equals(cat)) names.add("• " + mode.title); if (names.isEmpty()) continue;
            List<String> lore = new ArrayList<>(names); lore.add(""); lore.add("Click to open");
            m.put(10 + n++, icon(icons[k], Component.text(cat, NamedTextColor.GOLD, TextDecoration.BOLD), lore.toArray(String[]::new)), c -> trainCategory(plugin, p, cat)); }
        m.put(31, icon(Material.ZOMBIE_HEAD, Component.text("Bot fights", NamedTextColor.GREEN), "A full match against a bot"), c -> bot(plugin, p, 3)); p.openInventory(m.inv);
    }
    static void trainCategory(TierNationPvP plugin, Player p, String cat) {
        Menu m = new Menu(cat + " Training", 5); int n = 0;
        for (Training.Mode mode : Training.Mode.values()) if (mode.category().equals(cat)) m.put(10 + n % 7 + n++ / 7 * 9, icon(mode.icon, Component.text(mode.title, NamedTextColor.GOLD), mode.about, "", mode.streak() ? "Endless: go for your best streak" : mode == Training.Mode.RACE ? "Run it as often as you like" : mode.tries() > 0 ? "Scored over " + mode.tries() + " tries" : "30 second runs", "Click to pick a level"), c -> drill(plugin, p, mode));
        m.put(40, icon(Material.ARROW, Component.text("Back", NamedTextColor.GRAY)), c -> train(plugin, p)); p.openInventory(m.inv);
    }
    private static final Material[] DYE = {Material.LIME_DYE, Material.YELLOW_DYE, Material.RED_DYE, Material.PURPLE_DYE, Material.BLACK_DYE}; private static final NamedTextColor[] LEVEL = {NamedTextColor.GREEN, NamedTextColor.YELLOW, NamedTextColor.RED, NamedTextColor.LIGHT_PURPLE, NamedTextColor.DARK_PURPLE};
    static void drill(TierNationPvP plugin, Player p, Training.Mode mode) {
        Menu m = new Menu(mode.title, 3); m.put(4, icon(mode.icon, Component.text(mode.title, NamedTextColor.GOLD), mode.about), null);
        for (int level = 0; level < 3; level++) {
            int lv = level; var best = plugin.profiles.of(p.getUniqueId(), p.getName()).drills.get(mode.name() + ":" + level); boolean today = best != null && java.time.LocalDate.now(java.time.ZoneId.of("Africa/Johannesburg")).toString().equals(best.on);
            m.put(11 + level * 2, icon(DYE[level], Component.text(Training.LEVELS[level], LEVEL[level]), mode == Training.Mode.STUN ? "Best streak today: " + (today ? (int) best.day : "-") : "Today: " + (today ? (int) best.day : "-"), mode == Training.Mode.STUN ? "Best streak ever: " : "All-time: " + (best == null ? "-" : (int) best.all), "", "Click to start"), c -> { p.closeInventory(); if (mode == Training.Mode.STUN) plugin.stun(p, lv); else plugin.train(p, mode, lv); });
        }
        m.put(22, icon(Material.ARROW, Component.text("Back", NamedTextColor.GRAY)), c -> trainCategory(plugin, p, mode.category())); p.openInventory(m.inv);
    }
    static void bot(TierNationPvP plugin, Player p, int rounds) {
        Menu m = new Menu("Bot fights", 6);
        for (int row = 0; row < Ffa.KITS.size(); row++) {
            String kit = Ffa.KITS.get(row); m.put(row * 9 + 1, icon(Kits.MODES.get(kit).icon(), Component.text(kit, NamedTextColor.GOLD)), null);
            for (int level = 0; level < Bot.LEVELS.length; level++) { int lv = level; m.put(row * 9 + 3 + level, icon(DYE[level], Component.text(Bot.LEVELS[level] + " Bot", LEVEL[level]), "Plays like: " + Bot.PLAYS_LIKE[level], kit + ", first to " + rounds, "Click to fight"), c -> plugin.bot(p, kit, lv, rounds)); }
        }
        int[] quick = {1, 3, 5, 10, 25}; for (int i = 0; i < quick.length; i++) { int q = quick[i]; m.put(47 + i, icon(Material.CLOCK, Component.text("First to " + q, q == rounds ? NamedTextColor.GREEN : NamedTextColor.GOLD)), c -> bot(plugin, p, q)); }
        p.openInventory(m.inv);
    }
    static void ffa(TierNationPvP plugin, Player p) {
        Menu m = new Menu("Free for All", 3); int slot = 10;
        for (String kit : Ffa.ARENAS) { var s = plugin.profiles.of(p.getUniqueId(), p.getName()).ffa.get(kit); int in = 0; for (Player o : Bukkit.getOnlinePlayers()) if (plugin.session(o) instanceof Ffa f && f.kit().equals(kit)) in++;
            m.put(slot, icon(Kits.MODES.get(kit).icon(), Component.text(kit, NamedTextColor.GOLD), "Playing now: " + in, "", "Kills " + (s == null ? 0 : s.kills) + ", deaths " + (s == null ? 0 : s.deaths), "Best streak " + (s == null ? 0 : s.best), "", TierNationPvP.ffaMaps(kit).isEmpty() ? "Click to join" : "Click to pick a map"), c -> { if (TierNationPvP.ffaMaps(kit).isEmpty()) plugin.ffa(p, kit); else ffaMaps(plugin, p, kit); }); slot += 2; }
        m.put(22, icon(Material.BOOK, Component.text("Kit editor", NamedTextColor.AQUA), "Click to edit your kits"), c -> plugin.editor.list(p)); p.openInventory(m.inv);
    }

    /** Pick which map to play this gamemode's FFA on. */
    static void ffaMaps(TierNationPvP plugin, Player p, String kit) {
        var maps = TierNationPvP.ffaMaps(kit); int rows = maps.size() > 7 ? 4 : 3; Menu m = new Menu(kit + " FFA", rows); int i = 0;
        for (var map : maps) { int slot = 10 + i % 7 + i / 7 * 9; i++; int in = 0; for (Player o : Bukkit.getOnlinePlayers()) if (plugin.session(o) instanceof Ffa f && f.kit().equals(kit) && f.arena().theme == map) in++;
            m.put(slot, icon(MAPS.getOrDefault(map, Material.GRASS_BLOCK), Component.text(map.title, NamedTextColor.GOLD), "Playing now: " + in, "", map == TierNationPvP.ffaMap(kit) ? "The main " + kit + " FFA" : "", "Click to join"), c -> plugin.ffa(p, kit, map)); }
        m.put(rows * 9 - 5, icon(Material.ARROW, Component.text("Back", NamedTextColor.GRAY)), c -> ffa(plugin, p)); p.openInventory(m.inv);
    }

    /* ---------- settings ---------- */
    static final long[] TIMES = {6000, 12500, 18000}; private static final String[] TIME = {"Day", "Sunset", "Night"}, SPEED = {"Normal", "Fast", "Very fast"};
    private static ItemStack toggle(Material m, String name, String about, boolean on) { return choice(m, name, about, on ? "ON" : "OFF", on ? NamedTextColor.GREEN : NamedTextColor.RED); }
    /** PvPClub style: the name carries the current value, "Friend Requests: ON". */
    private static ItemStack choice(Material m, String name, String about, String value, TextColor color) { return icon(m, Component.text(name + ": ", NamedTextColor.GOLD).append(Component.text(value, color)), about, "", "Click to change"); }
    private static final String[] WHO = {"Anyone", "Friends", "Nobody"}; private static final NamedTextColor[] WHO_COLOR = {NamedTextColor.GREEN, NamedTextColor.YELLOW, NamedTextColor.RED};
    static void settings(TierNationPvP plugin, Player p) {
        var s = plugin.profiles.of(p.getUniqueId(), p.getName()).settings(); Menu m = new Menu("⚒ Settings", 5, NamedTextColor.DARK_RED);
        Consumer<Runnable> set = r -> { r.run(); plugin.profiles.touch(); plugin.applySettings(p); p.playSound(p, Sound.UI_BUTTON_CLICK, 0.5f, 1.3f); settings(plugin, p); };
        m.put(4, icon(Material.LIME_CARPET, Component.text("Settings", NamedTextColor.GREEN, TextDecoration.BOLD), "Hover an item to see it,", "click to change it"), null);
        // Gameplay
        m.put(18, toggle(Material.IRON_SWORD, "Duel Requests", "Let players send you duels", s.duels), c -> set.accept(() -> s.duels = !s.duels));
        m.put(19, toggle(Material.ENDER_EYE, "Spectators", "Let players watch your matches", s.spectators), c -> set.accept(() -> s.spectators = !s.spectators));
        m.put(20, toggle(Material.HOPPER, "Auto Queue", "Search again after a ranked match", s.requeue), c -> set.accept(() -> s.requeue = !s.requeue));
        m.put(21, toggle(Material.END_CRYSTAL, "Crystal Optimiser", "Crystals you hit vanish for you at once", s.crystalFast), c -> set.accept(() -> s.crystalFast = !s.crystalFast));
        m.put(22, toggle(Material.WIND_CHARGE, "Wind Charge Optimiser", "Your own wind charges always give the full boost", s.windBoost), c -> set.accept(() -> s.windBoost = !s.windBoost));
        m.put(23, toggle(Material.NAME_TAG, "Tier Tag", "Show your tier to others", s.tag), c -> set.accept(() -> { s.tag = !s.tag; plugin.tag(p); }));
        m.put(35, choice(Material.OAK_SIGN, "Tier Tags", "How you see other players' tiers", s.tagAbove ? "Above names" : "Next to names", NamedTextColor.AQUA), c -> set.accept(() -> { s.tagAbove = !s.tagAbove; plugin.retagFor(p); }));
        m.put(24, toggle(Material.PAINTING, "Side Panel", "Show the panel on the right", s.sidebar), c -> set.accept(() -> s.sidebar = !s.sidebar));
        m.put(28, choice(Material.NOTE_BLOCK, "Death Sound", "What you hear when a player dies", Match.DEATH_SOUNDS[Math.floorMod(s.deathSound, Match.DEATH_SOUNDS.length)], NamedTextColor.LIGHT_PURPLE), c -> set.accept(() -> { s.deathSound = Math.floorMod(s.deathSound + (c.isRightClick() ? -1 : 1), Match.DEATH_SOUNDS.length); Match.deathSound(p, p.getLocation(), s.deathSound); }));
        m.put(25, choice(Material.CLOCK, "Sky", "What time it looks like to you", TIME[s.time], NamedTextColor.AQUA), c -> set.accept(() -> s.time = (s.time + 1) % 3));
        m.put(26, choice(Material.SUGAR, "Spawn Speed", "How fast you walk in spawn", SPEED[s.speed], NamedTextColor.AQUA), c -> set.accept(() -> s.speed = (s.speed + 1) % 3));
        // Social
        m.put(29, toggle(Material.PLAYER_HEAD, "Players in Spawn", "See others while you're in spawn", s.lobbyPlayers), c -> set.accept(() -> s.lobbyPlayers = !s.lobbyPlayers));
        m.put(30, toggle(Material.POPPY, "Friend Requests", "Let players send you friend requests", s.friendRequests), c -> set.accept(() -> s.friendRequests = !s.friendRequests));
        m.put(32, choice(Material.CAKE, "Party Invites", "Who can invite you to a party", WHO[Math.clamp(s.partyInvites, 0, 2)], WHO_COLOR[Math.clamp(s.partyInvites, 0, 2)]), c -> set.accept(() -> s.partyInvites = (s.partyInvites + 1) % 3));
        m.put(31, toggle(Material.BELL, "Queue Alerts", "See in chat when someone queues", s.queueAlerts), c -> set.accept(() -> s.queueAlerts = !s.queueAlerts));
        m.put(34, toggle(Material.GOAT_HORN, "Chat Pings", "A ding when someone types your name", s.pings), c -> set.accept(() -> s.pings = !s.pings));
        m.put(33, choice(Material.WRITABLE_BOOK, "Direct Messages", "Who can /msg you", WHO[Math.clamp(s.messages, 0, 2)], WHO_COLOR[Math.clamp(s.messages, 0, 2)]), c -> set.accept(() -> s.messages = (s.messages + 1) % 3));
        p.openInventory(m.inv);
    }

    /* ---------- duels ---------- */
    static void duelPlayers(TierNationPvP plugin, Player p) {
        Menu m = new Menu("Duel who?", 4); int slot = 0;
        for (Player t : Bukkit.getOnlinePlayers()) {
            if (t.equals(p) || plugin.session(t) != null || slot >= 36) continue;
            ItemStack head = icon(Material.PLAYER_HEAD, Component.text(t.getName(), NamedTextColor.GOLD), "Click to choose a gamemode"); head.editMeta(org.bukkit.inventory.meta.SkullMeta.class, x -> x.setPlayerProfile(t.getPlayerProfile()));
            m.put(slot++, head, c -> duelKit(plugin, p, t));
        }
        if (slot == 0) m.put(13, icon(Material.BARRIER, Component.text("Nobody is free right now", NamedTextColor.RED)), null);
        p.openInventory(m.inv);
    }
    static void duelKit(TierNationPvP plugin, Player p, Player t) {
        Menu m = new Menu("Duel " + t.getName(), 6); int slot = 0;
        for (Kits.Mode k : Kits.MODES.values()) if (slot < 54) m.put(slot++, icon(k.icon(), Component.text(k.name(), NamedTextColor.GOLD), "Click to choose"), c -> duelSetup(plugin, p, t, k.name(), null, 3));
        for (String id : plugin.customKits.ids(p)) { if (slot >= 54) break; m.put(slot++, icon(Material.CHEST, Component.text(id, NamedTextColor.AQUA), "Your custom kit", "Click to choose"), c -> duelSetup(plugin, p, t, id, null, 3)); }
        p.openInventory(m.inv);
    }
    static final Map<ArenaShape.Theme, Material> MAPS = new LinkedHashMap<>();
    static { MAPS.put(ArenaShape.Theme.ROYAL, Material.SNOW_BLOCK); MAPS.put(ArenaShape.Theme.CASTLE, Material.STONE_BRICKS); MAPS.put(ArenaShape.Theme.HQ, Material.DEEPSLATE_TILES); MAPS.put(ArenaShape.Theme.MUSHROOM, Material.RED_MUSHROOM_BLOCK); MAPS.put(ArenaShape.Theme.GRASSLAND, Material.GRASS_BLOCK); MAPS.put(ArenaShape.Theme.STADIUM, Material.GRASS_BLOCK); MAPS.put(ArenaShape.Theme.COURT, Material.CHISELED_SANDSTONE); MAPS.put(ArenaShape.Theme.GARDEN, Material.FLOWERING_AZALEA); MAPS.put(ArenaShape.Theme.HALL, Material.CHISELED_DEEPSLATE); MAPS.put(ArenaShape.Theme.COLOSSEUM, Material.CHISELED_SANDSTONE); MAPS.put(ArenaShape.Theme.FROST, Material.BLUE_ICE); MAPS.put(ArenaShape.Theme.FORGE, Material.GILDED_BLACKSTONE); MAPS.put(ArenaShape.Theme.GROVE, Material.MOSSY_STONE_BRICKS); MAPS.put(ArenaShape.Theme.SKY, Material.QUARTZ_BRICKS); MAPS.put(ArenaShape.Theme.MEADOW, Material.GRASS_BLOCK); MAPS.put(ArenaShape.Theme.DOWNS, Material.MOSS_BLOCK); }
    static void duelSetup(TierNationPvP plugin, Player p, Player t, String kit, ArenaShape.Theme map, int rounds) {
        Menu m = new Menu(kit + " vs " + t.getName(), 5); int slot = 0;
        java.util.function.BiConsumer<ArenaShape.Theme, Integer> go = (x, r) -> { p.playSound(p, Sound.UI_BUTTON_CLICK, 0.5f, 1.3f); duelSetup(plugin, p, t, kit, x, Math.clamp(r, 1, 100)); };
        m.put(slot++, icon(Material.COMPASS, Component.text("Random map", map == null ? NamedTextColor.GREEN : NamedTextColor.GOLD), map == null ? "SELECTED" : "Click to choose"), c -> go.accept(null, rounds));
        for (var e : MAPS.entrySet()) { if (!e.getKey().allows(kit)) continue; ItemStack i = icon(e.getValue(), Component.text(e.getKey().title, map == e.getKey() ? NamedTextColor.GREEN : NamedTextColor.GOLD), map == e.getKey() ? "SELECTED" : "Click to choose"); if (map == e.getKey()) i.editMeta(x -> x.setEnchantmentGlintOverride(true)); m.put(slot++, i, c -> go.accept(e.getKey(), rounds)); }
        int[] step = {-10, -5, -1}; for (int i = 0; i < 3; i++) { int s = step[i]; m.put(19 + i, icon(Material.RED_DYE, Component.text(s, NamedTextColor.RED)), c -> go.accept(map, rounds + s)); m.put(25 - i, icon(Material.LIME_DYE, Component.text("+" + -s, NamedTextColor.GREEN)), c -> go.accept(map, rounds - s)); }
        ItemStack count = icon(Material.PAPER, Component.text("First to " + rounds, NamedTextColor.AQUA), "Rounds needed to win, 1 to 100"); count.setAmount(Math.min(64, rounds)); m.put(22, count, null);
        int[] quick = {1, 3, 5, 10, 25, 50, 100}; for (int i = 0; i < quick.length; i++) { int q = quick[i]; m.put(28 + i, icon(Material.CLOCK, Component.text("First to " + q, q == rounds ? NamedTextColor.GREEN : NamedTextColor.GOLD)), c -> go.accept(map, q)); }
        boolean resets = duelResets(p);
        m.put(44, icon(Material.WIND_CHARGE, Component.text("Wind Charge Resets: ", NamedTextColor.GOLD).append(Component.text(resets ? "ON" : "OFF", resets ? NamedTextColor.GREEN : NamedTextColor.RED)), "Your own wind charge under your feet", "stops your fall (minemen tech)", "", "Click to change"), c -> { DUEL_RESETS.put(p.getUniqueId(), !resets); go.accept(map, rounds); });
        m.put(40, icon(Material.LIME_CONCRETE, Component.text("Send duel", NamedTextColor.GREEN), kit, map == null ? "Random map" : map.title, "First to " + rounds, "Wind charge resets " + (resets ? "on" : "off")), c -> { p.closeInventory(); plugin.sendDuel(p, t, kit, map, rounds); });
        m.put(36, icon(Material.ARROW, Component.text("Back", NamedTextColor.GRAY)), c -> duelKit(plugin, p, t));
        p.openInventory(m.inv);
    }
    private static ItemStack head(java.util.UUID id, Component name, List<Component> lore) {
        ItemStack i = new ItemStack(Material.PLAYER_HEAD); i.editMeta(org.bukkit.inventory.meta.SkullMeta.class, x -> { x.setOwningPlayer(Bukkit.getOfflinePlayer(id)); x.displayName(name.decoration(TextDecoration.ITALIC, false)); x.lore(lore); }); return i;
    }
    private static Component medal(int n) { return Component.text(n == 1 ? "\u2605 #1 " : "#" + n + " ", n == 1 ? NamedTextColor.GOLD : n == 2 ? NamedTextColor.GRAY : n == 3 ? TextColor.color(0xCD7F32) : NamedTextColor.DARK_GRAY, TextDecoration.BOLD); }
    /** Leaderboards: every gamemode with its top three, FFA kills underneath. Click one for the full top 10. */
    static void top(TierNationPvP plugin, Player p) {
        Menu m = new Menu("Leaderboards", 6); int slot = 0;
        for (int i = 0; i < 9; i++) m.put(i, icon(Material.GRAY_STAINED_GLASS_PANE, Component.empty()), null);
        m.put(4, icon(Material.GOLDEN_HELMET, Component.text("Leaderboards", NamedTextColor.GOLD, TextDecoration.BOLD), "Ranked Elo in every gamemode", "and FFA kills", "", "Click a gamemode for its top 10"), null);
        for (Kits.Mode k : Kits.MODES.values()) {
            List<Component> l = new ArrayList<>(); int n = 0;
            for (var x : plugin.profiles.ranked(k.name(), 3)) { n++; var r = x.getValue().ratings.get(k.name()); l.add(Component.empty().decoration(TextDecoration.ITALIC, false).append(medal(n)).append(Component.text(x.getValue().name + "  ", NamedTextColor.WHITE)).append(Component.text(r.elo + " " + Elo.rank(r.elo), Ui.tierColor(Elo.rank(r.elo))))); }
            if (n == 0) l.add(plain("Nobody yet: win a ranked match!", NamedTextColor.GRAY)); l.add(Component.empty()); l.add(plain("Click for the top 10", NamedTextColor.YELLOW));
            ItemStack i = new ItemStack(k.icon()); i.editMeta(x -> { x.displayName(Component.text(k.name(), NamedTextColor.AQUA, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false)); x.lore(l); x.addItemFlags(ItemFlag.values()); });
            m.put(10 + slot % 7 + slot / 7 * 9, i, c -> board(plugin, p, k.name(), false)); slot++;
        }
        for (int i = 0; i < Ffa.ARENAS.size(); i++) { String k = Ffa.ARENAS.get(i); List<Component> l = new ArrayList<>(); int n = 0;
            for (var x : plugin.profiles.killers(k, 3)) { n++; l.add(Component.empty().decoration(TextDecoration.ITALIC, false).append(medal(n)).append(Component.text(x.getValue().name + "  ", NamedTextColor.WHITE)).append(Component.text(x.getValue().ffa.get(k).kills + " kills", NamedTextColor.RED))); }
            if (n == 0) l.add(plain("No kills yet", NamedTextColor.GRAY)); l.add(Component.empty()); l.add(plain("Click for the top 10", NamedTextColor.YELLOW));
            ItemStack it = new ItemStack(Material.NETHER_STAR); it.editMeta(x -> { x.displayName(Component.text("FFA " + k, NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false)); x.lore(l); });
            m.put(new int[]{45, 47, 49, 51, 53}[i], it, c -> board(plugin, p, k, true)); }
        p.openInventory(m.inv);
    }
    /** One gamemode: a podium for the top three, places 4 to 10 below, and where you stand. */
    static void board(TierNationPvP plugin, Player p, String kit, boolean ffa) {
        Menu m = new Menu((ffa ? "FFA " : "") + kit, 6); var list = ffa ? plugin.profiles.killers(kit, 10) : plugin.profiles.ranked(kit, 10);
        for (int i : new int[]{0, 1, 2, 3, 5, 6, 7, 8}) m.put(i, icon(Material.BLACK_STAINED_GLASS_PANE, Component.empty()), null);
        m.put(4, icon(ffa ? Material.NETHER_STAR : Kits.MODES.get(kit).icon(), Component.text((ffa ? "FFA " : "") + kit, NamedTextColor.AQUA, TextDecoration.BOLD), ffa ? "Most kills" : "Highest Elo"), null);
        int[] spot = {13, 21, 23, 37, 38, 39, 40, 41, 42, 43}; Material[] stand = {Material.GOLD_BLOCK, Material.IRON_BLOCK, Material.COPPER_BLOCK};
        for (int i = 0; i < 10; i++) {
            if (i < 3) m.put(spot[i] + 9, icon(stand[i], medal(i + 1)), null);
            if (i >= list.size()) { m.put(spot[i], icon(Material.GRAY_DYE, medal(i + 1).append(Component.text("Nobody yet", NamedTextColor.GRAY))), null); continue; }
            var e = list.get(i); var pr = e.getValue(); List<Component> lore = new ArrayList<>();
            if (ffa) { var f = pr.ffa.get(kit); lore.add(plain("Kills: " + f.kills + "   Deaths: " + f.deaths, NamedTextColor.GRAY)); lore.add(plain("Best streak: " + f.best, NamedTextColor.GRAY)); }
            else { var r = pr.ratings.get(kit); lore.add(Component.text("Elo: ", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false).append(Component.text(r.elo + "  ", NamedTextColor.WHITE)).append(Component.text(Elo.rank(r.elo), Ui.tierColor(Elo.rank(r.elo)), TextDecoration.BOLD))); lore.add(plain(r.wins + " wins, " + r.losses + " losses" + (r.played() > 0 ? String.format(Locale.ROOT, "  (%d%%)", Math.round(100.0 * r.wins / r.played())) : ""), NamedTextColor.GRAY)); }
            m.put(spot[i], head(e.getKey(), medal(i + 1).append(Component.text(pr.name, NamedTextColor.WHITE)), lore), null);
        }
        int mine = -1; var all = ffa ? plugin.profiles.killers(kit, 100000) : plugin.profiles.ranked(kit, 100000); for (int i = 0; i < all.size(); i++) if (all.get(i).getKey().equals(p.getUniqueId())) { mine = i + 1; break; }
        m.put(49, head(p.getUniqueId(), Component.text("You", NamedTextColor.GREEN, TextDecoration.BOLD), List.of(plain(mine < 0 ? (ffa ? "No kills here yet" : "Not ranked here yet") : "#" + mine + " of " + all.size(), NamedTextColor.GRAY))), null);
        m.put(45, icon(Material.ARROW, Component.text("Back", NamedTextColor.GRAY)), c -> top(plugin, p));
        p.openInventory(m.inv);
    }
}
