package za.tiernation.pvp;

import io.papermc.paper.registry.*;
import java.util.*;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.trim.*;
import org.bukkit.persistence.PersistentDataType;

/** Players move their kit around and it is remembered per gamemode. Some roles can also add armor trims. Items can only move, never appear or disappear. */
final class KitEditor {
    private static final NamespacedKey FROM = new NamespacedKey("tiernation", "slot");
    static final String[] PIECES = {"helmet", "chestplate", "leggings", "boots"};
    static final List<String> PATTERNS = List.of("bolt", "coast", "dune", "eye", "flow", "host", "raiser", "rib", "sentry", "shaper", "silence", "snout", "spire", "tide", "vex", "ward", "wayfinder", "wild");
    static final Map<String, Material> MATERIALS = new LinkedHashMap<>();
    static { MATERIALS.put("amethyst", Material.AMETHYST_SHARD); MATERIALS.put("copper", Material.COPPER_INGOT); MATERIALS.put("diamond", Material.DIAMOND); MATERIALS.put("emerald", Material.EMERALD); MATERIALS.put("gold", Material.GOLD_INGOT); MATERIALS.put("iron", Material.IRON_INGOT); MATERIALS.put("lapis", Material.LAPIS_LAZULI); MATERIALS.put("netherite", Material.NETHERITE_INGOT); MATERIALS.put("quartz", Material.QUARTZ); MATERIALS.put("redstone", Material.REDSTONE); MATERIALS.put("resin", Material.RESIN_BRICK); MATERIALS.put("rainbow", Material.NETHER_STAR); }
    /** Rainbow trims cycle through these trim materials in game (red, orange, yellow, green, cyan, blue, purple). */
    static final List<String> RAINBOW = List.of("redstone", "copper", "gold", "emerald", "diamond", "lapis", "amethyst");
    private static final NamespacedKey RAINBOW_TAG = new NamespacedKey("tiernation", "rainbow");
    /** How often (ticks) rainbow armor moves to the next colour. */
    static final int RAINBOW_TICKS = 6;
    private int rainbowStep;
    /** Moves every worn rainbow-trimmed piece to the next colour, each piece one step on from the one above it, so a colour wave runs down the armor. */
    void rainbowTick() {
        rainbowStep++; Registry<TrimMaterial> reg = RegistryAccess.registryAccess().getRegistry(RegistryKey.TRIM_MATERIAL);
        for (Player p : Bukkit.getOnlinePlayers()) {
            ItemStack[] armor = p.getInventory().getArmorContents(); boolean changed = false; // boots, leggings, chestplate, helmet
            for (int i = 0; i < armor.length; i++) { ItemStack a = armor[i]; if (a == null || !(a.getItemMeta() instanceof ArmorMeta m) || !m.hasTrim() || !m.getPersistentDataContainer().has(RAINBOW_TAG)) continue;
                TrimMaterial next = reg.get(Key.key(RAINBOW.get(Math.floorMod(rainbowStep + (3 - i), RAINBOW.size())))); if (next == null) continue;
                m.setTrim(new ArmorTrim(next, m.getTrim().getPattern())); a.setItemMeta(m); armor[i] = a; changed = true; }
            if (changed) p.getInventory().setArmorContents(armor);
        }
    }
    private static final Set<InventoryAction> MOVES = EnumSet.of(InventoryAction.PICKUP_ALL, InventoryAction.PLACE_ALL, InventoryAction.SWAP_WITH_CURSOR, InventoryAction.HOTBAR_SWAP);
    private final TierNationPvP plugin;
    KitEditor(TierNationPvP plugin) { this.plugin = plugin; }

    /** The kit in this player's own order. A layout that no longer fits the kit exactly is ignored. */
    static ItemStack[] arrange(ItemStack[] kit, int[] layout) { if (!fits(kit, layout)) return kit; ItemStack[] out = kit.clone(); for (int i = 0; i < 41; i++) if (movable(i)) out[i] = layout[i] < 0 ? null : kit[layout[i]]; return out; }
    private static boolean movable(int slot) { return slot < 36 || slot == 40; }
    static boolean fits(Object[] kit, int[] layout) {
        if (layout == null || layout.length != 41 || kit.length != 41) return false; boolean[] seen = new boolean[41];
        for (int i = 0; i < 41; i++) { if (!movable(i)) continue; int from = layout[i]; if (from == -1) continue; if (from < 0 || from > 40 || !movable(from) || kit[from] == null || seen[from]) return false; seen[from] = true; }
        for (int i = 0; i < 41; i++) if (movable(i) && kit[i] != null && !seen[i]) return false;
        return true;
    }

    /* ---------- trims ---------- */
    boolean mayTrim(Player p) { Role r = plugin.role(p); return plugin.staffUp(p) || r != null && plugin.getConfig().getStringList("trims").contains(r.id()); } // staff and up always
    /** Players without a trim rank never keep trimmed armor: worn, in the inventory or picked up. Runs every half second and when a rank changes. */
    void strip(Player p) {
        if (mayTrim(p)) return; var inv = p.getInventory(); boolean changed = false;
        for (int i = 0; i < inv.getSize(); i++) { ItemStack it = inv.getItem(i); if (it == null || !(it.getItemMeta() instanceof ArmorMeta m) || !m.hasTrim()) continue; m.setTrim(null); it.setItemMeta(m); inv.setItem(i, it); changed = true; }
        ItemStack cur = p.getItemOnCursor(); if (cur.getItemMeta() instanceof ArmorMeta m && m.hasTrim()) { m.setTrim(null); cur.setItemMeta(m); p.setItemOnCursor(cur); changed = true; }
        if (changed) p.updateInventory();
    }
    /** The trims for this kit: the shared set, or the kit's own when the player picked "per gamemode". */
    Map<String, String> trimSet(Player p, String kit, boolean edit) {
        var pr = plugin.profiles.of(p.getUniqueId(), p.getName()); if (!pr.trimsPerKit || kit == null) return pr.trims;
        if (pr.kitTrims == null) pr.kitTrims = new HashMap<>();
        return edit ? pr.kitTrims.computeIfAbsent(kit, k -> new HashMap<>(pr.trims)) : pr.kitTrims.getOrDefault(kit, pr.trims);
    }
    void trim(Player p, String kitName, ItemStack[] kit) { if (!mayTrim(p)) return; var set = trimSet(p, kitName, false); for (int i = 0; i < 4; i++) kit[39 - i] = trimmed(kit[39 - i], set.get(PIECES[i])); }
    static ItemStack trimmed(ItemStack armor, String trim) {
        if (armor == null || trim == null || !trim.contains(":")) return armor; String[] t = trim.split(":");
        boolean rainbow = t[1].equals("rainbow"); // starts red, then rainbowTick keeps it cycling
        TrimPattern pattern = RegistryAccess.registryAccess().getRegistry(RegistryKey.TRIM_PATTERN).get(Key.key(t[0])); TrimMaterial material = RegistryAccess.registryAccess().getRegistry(RegistryKey.TRIM_MATERIAL).get(Key.key(rainbow ? RAINBOW.get(0) : t[1]));
        if (pattern != null && material != null) armor.editMeta(ArmorMeta.class, m -> { m.setTrim(new ArmorTrim(material, pattern)); if (rainbow) m.getPersistentDataContainer().set(RAINBOW_TAG, PersistentDataType.BYTE, (byte) 1); else m.getPersistentDataContainer().remove(RAINBOW_TAG); }); return armor;
    }

    /* ---------- menus ---------- */
    void list(Player p) {
        Ui.Menu m = new Ui.Menu("Kit Editor", 4); int slot = 0;
        for (Kits.Mode k : Kits.MODES.values()) m.put(slot++, Ui.icon(k.icon(), Component.text(k.name(), NamedTextColor.AQUA), Glyphs.caps("kit editor"), "", "Click to edit this layout"), c -> open(p, k.name()));
        m.put(31, Ui.icon(Material.EYE_ARMOR_TRIM_SMITHING_TEMPLATE, Component.text("Armor trims", NamedTextColor.LIGHT_PURPLE), mayTrim(p) ? "Click to open" : "For " + String.join(", ", plugin.getConfig().getStringList("trims"))), c -> trims(p, 0, null));
        p.openInventory(m.inv);
    }
    void open(Player p, String kit) {
        if (plugin.session(p) != null) { p.sendMessage(Ui.bad("Edit kits in spawn.")); return; }
        toKits(p);
        ItemStack[] items = plugin.kits.copy(kit); for (int i = 0; i < 41; i++) { if (items[i] == null || !movable(i)) continue; int from = i; items[i].editMeta(x -> x.getPersistentDataContainer().set(FROM, PersistentDataType.INTEGER, from)); }
        items = arrange(items, plugin.profiles.of(p.getUniqueId(), p.getName()).layouts.get(kit)); trim(p, kit, items); ItemStack[] shown = items;
        Ui.Menu m = new Ui.Menu("Layout Editor", 3); m.editor = kit;
        for (int i = 0; i < 4; i++) if (shown[39 - i] != null) { int piece = i; ItemStack a = shown[39 - i].clone(); a.editMeta(x -> { x.lore(List.of(Ui.plain("Always worn", NamedTextColor.GREEN), Ui.plain(mayTrim(p) ? "Click: add an armor trim" : "Trims are for " + String.join(", ", plugin.getConfig().getStringList("trims")), NamedTextColor.GOLD))); }); m.put(1 + i, a, c -> { if (mayTrim(p)) trims(p, piece, kit); }); }
        m.put(6, Ui.icon(Material.SHIELD, Component.text("Off hand", NamedTextColor.GOLD), "Pick up an item, then click here", "to swap it with your off hand", "", "Now: " + name(shown[40])), c -> { ItemStack held = p.getItemOnCursor(); p.setItemOnCursor(p.getInventory().getItemInOffHand()); p.getInventory().setItemInOffHand(held); refreshOff(m, p); });
        m.put(20, Ui.icon(Material.BARRIER, Component.text("Reset", NamedTextColor.RED), "Back to the normal layout"), c -> { plugin.profiles.of(p.getUniqueId(), p.getName()).layouts.remove(kit); plugin.profiles.touch(); m.editor = null; p.setItemOnCursor(null); open(p, kit); });
        m.put(22, Ui.icon(Material.BOOK, Component.text(kit, NamedTextColor.AQUA), "Move your items around below.", "It saves when you close this."), null);
        m.put(24, Ui.icon(Material.LIME_DYE, Component.text("Save", NamedTextColor.GREEN), "Save and close"), c -> p.closeInventory());
        p.getInventory().setContents(shown); p.openInventory(m.inv);
    }
    /** Editing a kit takes you into the kit shop in spawn (unless you're already in there). */
    private void toKits(Player p) {
        if (!SpawnData.present()) return; Location at = new Location(plugin.arenas.lobby().getWorld(), SpawnData.KITS_X, ArenaWorld.FLOOR + SpawnData.KITS_Y, SpawnData.KITS_Z, SpawnData.KITS_YAW, 10);
        if (p.getWorld() == at.getWorld() && p.getLocation().distanceSquared(at) < 7 * 7) return;
        p.setFallDistance(0); p.teleport(at); p.playSound(p, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.4f);
    }
    private void refreshOff(Ui.Menu m, Player p) { ItemStack i = m.inv.getItem(6); if (i == null) return; i.editMeta(x -> { var l = new ArrayList<>(x.lore()); l.set(l.size() - 1, Ui.plain("Now: " + name(p.getInventory().getItemInOffHand()), NamedTextColor.GRAY)); x.lore(l); }); }
    private static String name(ItemStack i) { return i == null || i.isEmpty() ? "empty" : i.getType().name().toLowerCase(Locale.ROOT).replace('_', ' '); }

    void trims(Player p, int piece, String kit) {
        if (!mayTrim(p)) { p.sendMessage(Ui.line("Armor trims are for these ranks: " + String.join(", ", plugin.getConfig().getStringList("trims")) + ".", NamedTextColor.YELLOW)); return; }
        if (plugin.session(p) != null) { p.sendMessage(Ui.bad("Change trims in spawn.")); return; }
        var pr = plugin.profiles.of(p.getUniqueId(), p.getName()); var set = trimSet(p, kit, true); String now = set.get(PIECES[piece]); String[] t = now == null ? new String[]{null, null} : now.split(":");
        Ui.Menu m = new Ui.Menu("Armor Trimmer", 4); m.editor = kit;
        for (int i = 0; i < 4; i++) { int to = i; ItemStack a = trimmed(new ItemStack(Material.valueOf("NETHERITE_" + PIECES[i].toUpperCase(Locale.ROOT))), set.get(PIECES[i])); a.editMeta(x -> { x.displayName(Ui.plain(PIECES[to].substring(0, 1).toUpperCase(Locale.ROOT) + PIECES[to].substring(1), to == piece ? NamedTextColor.GREEN : NamedTextColor.GOLD)); if (to == piece) x.setEnchantmentGlintOverride(true); }); m.put(1 + i * 2, a, c -> again(p, m, to, kit)); }
        List<String> kinds = List.copyOf(MATERIALS.keySet());
        m.put(20, wheel(t[0] == null ? Material.PAPER : Material.valueOf(t[0].toUpperCase(Locale.ROOT) + "_ARMOR_TRIM_SMITHING_TEMPLATE"), "Pattern", PATTERNS, t[0]), c -> { set.put(PIECES[piece], next(PATTERNS, t[0], c) + ":" + (t[1] == null ? "amethyst" : t[1])); changed(p, m, piece, kit); });
        m.put(22, wheel(t[1] == null ? Material.PAPER : MATERIALS.getOrDefault(t[1], Material.PAPER), "Material", kinds, t[1]), c -> { set.put(PIECES[piece], (t[0] == null ? "bolt" : t[0]) + ":" + next(kinds, t[1], c)); changed(p, m, piece, kit); });
        m.put(24, Ui.icon(Material.ARMOR_STAND, Component.text("Use on every piece", NamedTextColor.AQUA), "Copy this trim to your whole armor"), c -> { for (String x : PIECES) if (now == null) set.remove(x); else set.put(x, now); changed(p, m, piece, kit); });
        m.put(31, Ui.icon(pr.trimsPerKit ? Material.ITEM_FRAME : Material.GLOW_ITEM_FRAME, Component.text(pr.trimsPerKit ? "Trims: per gamemode" : "Trims: synced to all gamemodes", NamedTextColor.GOLD),
                pr.trimsPerKit ? (kit == null ? "Editing the default (kits without their own)" : "Editing " + kit + " only") : "The same trims on every kit", "", "Click to switch"), c -> {
            pr.trimsPerKit = !pr.trimsPerKit; plugin.profiles.touch();
            p.sendMessage(Ui.line(pr.trimsPerKit ? "Trims are now per gamemode. Open a kit in the Kit Editor to give it its own trims." : "Trims are now synced: every kit uses the same set.", NamedTextColor.LIGHT_PURPLE)); again(p, m, piece, kit); });
        m.put(27, Ui.icon(Material.BARRIER, Component.text("Clear trim", NamedTextColor.RED), "Remove it from this piece"), c -> { set.remove(PIECES[piece]); changed(p, m, piece, kit); });
        m.put(35, Ui.icon(Material.ARROW, Component.text("Back", NamedTextColor.GRAY)), c -> { m.quiet = true; if (kit != null) open(p, kit); else list(p); });
        p.openInventory(m.inv);
    }
    private void again(Player p, Ui.Menu m, int piece, String kit) { m.quiet = true; p.playSound(p, Sound.UI_BUTTON_CLICK, 0.5f, 1.3f); trims(p, piece, kit); }
    private void changed(Player p, Ui.Menu m, int piece, String kit) { plugin.profiles.touch(); again(p, m, piece, kit); }
    private static String next(List<String> all, String now, ClickType c) { int i = now == null ? -1 : all.indexOf(now); return all.get(Math.floorMod(i < 0 ? 0 : i + (c.isRightClick() ? -1 : 1), all.size())); }
    private static ItemStack wheel(Material icon, String title, List<String> all, String now) {
        ItemStack i = Ui.icon(icon, Component.text(title, NamedTextColor.LIGHT_PURPLE)); List<Component> l = new ArrayList<>();
        for (String s : all) l.add(Ui.plain((s.equals(now) ? "✔ " : "• ") + s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1), s.equals(now) ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        l.add(Component.empty()); l.add(Ui.plain("Left or right click to change", NamedTextColor.YELLOW)); i.editMeta(x -> x.lore(l)); return i;
    }

    /* ---------- moving and saving ---------- */
    /** Only whole stacks may move around inside the player's own inventory. */
    boolean allowed(InventoryClickEvent e) { return e.getClickedInventory() == e.getView().getBottomInventory() && MOVES.contains(e.getAction()); }
    void closed(Player p, Ui.Menu m) {
        int[] layout = new int[41]; Arrays.fill(layout, -1); ItemStack[] c = p.getInventory().getContents(); boolean tagged = false;
        for (int i = 0; i < 41; i++) if (movable(i)) { layout[i] = tag(c[i]); tagged |= layout[i] >= 0; }
        int cursor = tag(p.getItemOnCursor()); if (cursor >= 0) { p.setItemOnCursor(null); for (int i = 0; i < 36; i++) if (layout[i] < 0) { layout[i] = cursor; break; } }
        if (tagged && fits(plugin.kits.copy(m.editor), layout)) { plugin.profiles.of(p.getUniqueId(), p.getName()).layouts.put(m.editor, layout); plugin.profiles.touch(); if (!m.quiet) p.sendMessage(Ui.line(m.editor + " layout saved.", NamedTextColor.GREEN)); }
        else if (tagged) p.sendMessage(Ui.bad("That layout could not be saved, so the old one stays."));
        if (!m.quiet) { p.getInventory().clear(); Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline() && plugin.session(p) == null) plugin.lobbyItems(p); }); }
    }
    private static int tag(ItemStack i) { if (i == null || i.isEmpty() || !i.hasItemMeta()) return -1; Integer n = i.getItemMeta().getPersistentDataContainer().get(FROM, PersistentDataType.INTEGER); return n == null ? -1 : n; }
}
