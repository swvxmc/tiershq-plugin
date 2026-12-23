package za.tiernation.pvp;

import java.io.File;
import java.io.IOException;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;

/**
 * Custom kits: build your own in a private kit room (creative mode only there), save it, then use it in duels and party fights.
 * A kit is called "Owner's Name", so everyone sees whose kit it is.
 */
final class CustomKits implements Listener {
    static final int MAX = 7;
    private static final Set<Material> BANNED = EnumSet.of(Material.COMMAND_BLOCK, Material.CHAIN_COMMAND_BLOCK, Material.REPEATING_COMMAND_BLOCK, Material.COMMAND_BLOCK_MINECART, Material.STRUCTURE_BLOCK, Material.STRUCTURE_VOID, Material.JIGSAW, Material.BARRIER, Material.LIGHT, Material.DEBUG_STICK, Material.KNOWLEDGE_BOOK, Material.BEDROCK, Material.END_PORTAL_FRAME, Material.REINFORCED_DEEPSLATE, Material.SPAWNER, Material.TRIAL_SPAWNER, Material.VAULT, Material.TEST_BLOCK, Material.TEST_INSTANCE_BLOCK);
    private final TierNationPvP plugin; private final File file; private final YamlConfiguration yaml;
    private final Map<UUID, String> building = new HashMap<>(); // player to the kit name they're building
    private Location room;

    CustomKits(TierNationPvP plugin) {
        this.plugin = plugin; file = new File(plugin.getDataFolder(), "custom-kits.yml"); yaml = YamlConfiguration.loadConfiguration(file);
        for (String owner : yaml.getKeys(false)) { var sec = yaml.getConfigurationSection(owner); if (sec == null) continue; for (String name : sec.getKeys(false)) { List<?> list = sec.getList(name + ".items"); String ownerName = sec.getString(name + ".owner", "?"); if (list != null) Kits.CUSTOM.put(id(ownerName, name), list.stream().map(o -> o instanceof ItemStack i ? i : null).toArray(ItemStack[]::new)); } }
    }
    static String id(String owner, String name) { return owner + "'s " + name; }
    boolean building(Player p) { return building.containsKey(p.getUniqueId()); }
    /** The kits this player made, by name. */
    List<String> mine(Player p) { var sec = yaml.getConfigurationSection(p.getUniqueId().toString()); return sec == null ? List.of() : new ArrayList<>(sec.getKeys(false)); }
    List<String> ids(Player p) { return mine(p).stream().map(n -> id(owner(p, n), n)).toList(); }
    private String owner(Player p, String name) { return yaml.getString(p.getUniqueId() + "." + name + ".owner", p.getName()); }

    void command(Player p, String[] a) {
        String sub = a.length == 0 ? "menu" : a[0].toLowerCase(Locale.ROOT); String name = a.length > 1 ? String.join(" ", Arrays.copyOfRange(a, 1, a.length)) : null;
        switch (sub) {
            case "menu", "list" -> menu(p);
            case "create", "new", "edit" -> { if (name == null) p.sendMessage(Ui.bad("/customkit create <name>")); else build(p, name); }
            case "save" -> save(p);
            case "cancel" -> stop(p, true);
            case "delete", "remove" -> { if (name == null) p.sendMessage(Ui.bad("/customkit delete <name>")); else delete(p, name); }
            default -> build(p, String.join(" ", a));
        }
    }
    void menu(Player p) {
        Ui.Menu m = new Ui.Menu("Custom Kits", 4); int slot = 10;
        for (String n : mine(p)) {
            String id = id(owner(p, n), n); ItemStack[] items = Kits.CUSTOM.get(id); Material icon = Material.CHEST;
            if (items != null) for (ItemStack i : items) if (i != null && !i.isEmpty()) { icon = i.getType(); break; }
            m.put(slot++, Ui.icon(icon, Component.text(n, NamedTextColor.GOLD, TextDecoration.BOLD), "Your custom kit", "", "Left click: edit", "Right click: use it in a duel or party fight", "Shift click: delete"), c -> {
                if (c.isShiftClick()) { delete(p, n); menu(p); } else if (c.isRightClick()) { p.closeInventory(); p.sendMessage(Ui.line("Right-click a player in spawn to duel them, then pick " + n + " at the bottom of the kit list. Party leaders find it in the party kit list too.", NamedTextColor.YELLOW)); } else build(p, n);
            });
            if (slot == 17) slot = 19;
        }
        if (mine(p).size() < MAX) m.put(31, Ui.icon(Material.LIME_CONCRETE, Component.text("Create a kit", NamedTextColor.GREEN, TextDecoration.BOLD), "Type /customkit create <name>", "You build it in a private kit room"), c -> { p.closeInventory(); p.sendMessage(Ui.line("Type ", NamedTextColor.GRAY).append(Component.text("/customkit create <name>", NamedTextColor.WHITE).clickEvent(ClickEvent.suggestCommand("/customkit create ")))); });
        p.openInventory(m.inv);
    }
    void build(Player p, String name) {
        name = name.trim(); if (!name.matches("[A-Za-z0-9 _-]{1,16}")) { p.sendMessage(Ui.bad("Kit names: 1 to 16 letters, numbers, spaces, - or _.")); return; }
        if (plugin.session(p) != null) { p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); return; }
        String n = name; String existing = mine(p).stream().filter(x -> x.equalsIgnoreCase(n)).findFirst().orElse(null);
        if (existing == null && mine(p).size() >= MAX) { p.sendMessage(Ui.bad("You have " + MAX + " custom kits. Delete one first.")); return; }
        plugin.queue.leave(p.getUniqueId()); plugin.noRequeue(p);
        building.put(p.getUniqueId(), existing != null ? existing : name);
        TierNationPvP.fresh(p, GameMode.CREATIVE); p.teleport(room());
        ItemStack[] start = existing != null ? Kits.CUSTOM.get(id(owner(p, existing), existing)) : null;
        if (start != null) { ItemStack[] copy = new ItemStack[41]; for (int i = 0; i < 41 && i < start.length; i++) copy[i] = start[i] == null ? null : start[i].clone(); p.getInventory().setContents(copy); }
        Ui.title(p, Component.text("KIT ROOM", NamedTextColor.GOLD, TextDecoration.BOLD), Component.text("Build " + building.get(p.getUniqueId()) + " from the creative menu", NamedTextColor.WHITE), 5, 50, 10);
        p.sendMessage(Ui.line("Fill your inventory and armour from the creative menu (E). Then ", NamedTextColor.GREEN).append(Component.text("[Save]", NamedTextColor.GREEN, TextDecoration.BOLD).clickEvent(ClickEvent.runCommand("/customkit save"))).append(Component.text(" or ", NamedTextColor.GRAY)).append(Component.text("[Cancel]", NamedTextColor.RED, TextDecoration.BOLD).clickEvent(ClickEvent.runCommand("/customkit cancel"))));
    }
    void save(Player p) {
        String name = building.get(p.getUniqueId()); if (name == null) { p.sendMessage(Ui.bad("You're not building a kit. /customkit create <name>")); return; }
        ItemStack[] c = new ItemStack[41], from = p.getInventory().getContents(); int kept = 0, dropped = 0;
        for (int i = 0; i < 41 && i < from.length; i++) { ItemStack it = from[i]; if (it == null || it.isEmpty()) continue; if (BANNED.contains(it.getType()) || it.getType().name().endsWith("_SPAWN_EGG")) { dropped++; continue; } c[i] = it.clone(); kept++; }
        if (kept == 0) { p.sendMessage(Ui.bad("Your inventory is empty. Add some items first.")); return; }
        String key = p.getUniqueId() + "." + name; yaml.set(key + ".owner", p.getName()); yaml.set(key + ".items", Arrays.asList(c));
        try { yaml.save(file); } catch (IOException e) { p.sendMessage(Ui.bad("Could not save the kit: " + e.getMessage())); return; }
        Kits.CUSTOM.put(id(p.getName(), name), c);
        p.sendMessage(Ui.line("Saved " + name + " (" + kept + " items" + (dropped > 0 ? ", " + dropped + " banned items left out" : "") + "). Duel someone and pick it from your kits.", NamedTextColor.GREEN));
        stop(p, false);
    }
    void stop(Player p, boolean cancelled) {
        if (building.remove(p.getUniqueId()) == null) { if (cancelled) p.sendMessage(Ui.bad("You're not building a kit.")); return; }
        if (cancelled) p.sendMessage(Ui.line("Kit not saved.", NamedTextColor.YELLOW));
        plugin.toLobby(p);
    }
    void delete(Player p, String name) {
        String n = mine(p).stream().filter(x -> x.equalsIgnoreCase(name)).findFirst().orElse(null); if (n == null) { p.sendMessage(Ui.bad("You don't have a kit called " + name + ".")); return; }
        Kits.CUSTOM.remove(id(owner(p, n), n)); yaml.set(p.getUniqueId() + "." + n, null);
        try { yaml.save(file); } catch (IOException e) { plugin.getLogger().warning("custom-kits.yml: " + e); }
        p.sendMessage(Ui.line("Deleted " + n + ".", NamedTextColor.YELLOW));
    }
    /** A small glass room far from everything. */
    private Location room() {
        if (room != null) return room.clone();
        World w = plugin.arenas.lobby().getWorld(); int cx = -3000, cy = ArenaWorld.FLOOR + 150, cz = -2900;
        w.getChunkAt(cx >> 4, cz >> 4).load(true);
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) for (int y = -1; y <= 4; y++) {
            boolean wall = Math.abs(x) == 4 || Math.abs(z) == 4 || y == -1 || y == 4;
            w.getBlockAt(cx + x, cy + y, cz + z).setType(wall ? (y == -1 ? ((x + z) % 2 == 0 ? Material.SNOW_BLOCK : Material.LIGHT_BLUE_CONCRETE) : y == 4 ? Material.SEA_LANTERN : Material.LIGHT_BLUE_STAINED_GLASS) : Material.AIR, false);
        }
        room = new Location(w, cx + 0.5, cy, cz + 0.5); return room.clone();
    }

    /* ---------- while building ---------- */
    @EventHandler(priority = EventPriority.LOWEST) public void command(PlayerCommandPreprocessEvent e) {
        if (!building(e.getPlayer())) return; String c = e.getMessage().split(" ")[0].toLowerCase(Locale.ROOT).replace("tiernationpvp:", "");
        if (List.of("/customkit", "/ck", "/msg", "/r", "/tell", "/w", "/pc").contains(c)) return;
        if (List.of("/spawn", "/hub", "/lobby", "/leave").contains(c)) { e.setCancelled(true); stop(e.getPlayer(), true); return; }
        e.setCancelled(true); e.getPlayer().sendMessage(Ui.bad("Save (/customkit save) or cancel (/customkit cancel) your kit first."));
    }
    @EventHandler public void quit(PlayerQuitEvent e) { building.remove(e.getPlayer().getUniqueId()); }
    @EventHandler(priority = EventPriority.LOWEST) public void place(org.bukkit.event.block.BlockPlaceEvent e) { if (building(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void brk(org.bukkit.event.block.BlockBreakEvent e) { if (building(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void use(PlayerInteractEvent e) { if (building(e.getPlayer()) && e.getAction() != org.bukkit.event.block.Action.LEFT_CLICK_AIR) e.setCancelled(true); }
    @EventHandler public void gm(PlayerGameModeChangeEvent e) { if (building(e.getPlayer()) && e.getNewGameMode() != GameMode.CREATIVE) building.remove(e.getPlayer().getUniqueId()); }
}
