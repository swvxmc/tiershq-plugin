package za.tiernation.pvp;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scoreboard.Team;

/** TierNation PvP: website tiers in game, ranked 1v1s with a drop start, and training. */
public final class TierNationPvP extends JavaPlugin {
    record Request(UUID from, String kit, long until, ArenaShape.Theme map, int rounds, boolean resets, Match.Test test) {}
    private final Map<UUID, String> requeue = new HashMap<>(), lastQueue = new HashMap<>(); private final Map<UUID, Long> queueShout = new HashMap<>();
    /** Quick Queue: your last queue, or else the one with the most people waiting. */
    void quickQueue(Player p) {
        String last = lastQueue.get(p.getUniqueId());
        if (last == null) { int best = -1; for (Kits.Mode m : Kits.MODES.values()) for (boolean rk : new boolean[]{false, true}) { int n = queue.size(Matchmaker.key(m.name(), rk)); if (n > best && (!rk || rankedOpen())) { best = n; last = Matchmaker.key(m.name(), rk); } } if (best <= 0) last = Matchmaker.key("Sword", false); }
        p.closeInventory(); join(p, last.substring(2), last.startsWith("R:"));
    }
    final Matchmaker queue = new Matchmaker();
    Kits kits; Profiles profiles; TierFeed feed; ArenaWorld arenas; Lobby lobby; Boards boards; KitEditor editor; PearlCatch catcher; Auth auth; Nicks nicks; Skins skins; AntiCheat ac; Social social; CustomKits customKits; WebSite web; private final Map<String, Ffa> ffas = new HashMap<>();
    private final Map<UUID, Session> sessions = new java.util.concurrent.ConcurrentHashMap<>(); private final Set<Session> running = new LinkedHashSet<>(); // sessions: read from the chat thread too
    /** Live 1v1 matches, oldest first, for the spectate menu. */
    List<Match> liveMatches() { List<Match> l = new ArrayList<>(); for (Session s : running) if (s instanceof Match m && m.players()[0].isOnline() && m.players()[1].isOnline()) l.add(m); return l; }
    private final Map<UUID, Request> requests = new HashMap<>(); private final Map<String, List<Long>> ratedPairs = new HashMap<>();
    private boolean waitingForArena;

    @Override public void onEnable() {
        saveDefaultConfig(); Avatars.start(this);
        try { profiles = new Profiles(getDataFolder().toPath().resolve("players.json")); }
        catch (Exception e) { getLogger().log(java.util.logging.Level.SEVERE, "players.json could not be read, so the plugin is stopping to protect it. players.json.bak is the copy before the last save.", e); getServer().getPluginManager().disablePlugin(this); return; }
        kits = new Kits(new java.io.File(getDataFolder(), "kits.yml"));
        feed = new TierFeed(getConfig().isString("website") ? getConfig().getString("website") : "https://mctiernation.duckdns.org", getDataFolder().toPath().resolve("tiers-cache.json")); feed.loadCache();
        arenas = new ArenaWorld(getConfig().getString("world", "tiernation_pvp")); arenas.prebuild(this);
        kits.instantLunge = getConfig().getBoolean("combat.no-spear-cooldown", false); if (getConfig().getBoolean("combat.attribute-swapping", true)) allowSwapping();
        HidePasswords.install(this); // before anyone can log in
        lobby = new Lobby(this); boards = new Boards(this); editor = new KitEditor(this); kits.plugin = this; catcher = new PearlCatch(this); auth = new Auth(this); nicks = new Nicks(this); skins = new Skins(this); ac = new AntiCheat(this); social = new Social(this); customKits = new CustomKits(this); web = new WebSite(this); web.start(); pack = new ResourcePack(this); pack.start(); Kits.HASTE = p -> session(p) instanceof Match m && m.haste(); getServer().getPluginManager().registerEvents(customKits, this); getServer().getScheduler().runTaskTimer(this, ac::track, 1, 1); getServer().getScheduler().runTaskTimer(this, ac::decay, 400, 400); getServer().getScheduler().runTaskLater(this, ac::prepareJail, 200);

        getServer().getPluginManager().registerEvents(new Events(this), this); getServer().getPluginManager().registerEvents(new WindChargeReset(this), this); bounds = new Bounds(this); getServer().getPluginManager().registerEvents(bounds, this); getServer().getScheduler().runTaskTimer(this, bounds::tick, 2, 1); new LagWatch(this); NetSync net = new NetSync(this); getServer().getPluginManager().registerEvents(net, this); getServer().getScheduler().runTaskTimer(this, net::tick, 1, 1); getServer().getPluginManager().registerEvents(auth, this); getServer().getPluginManager().registerEvents(ac, this); chat = new ChatGuard(this); getServer().getPluginManager().registerEvents(chat, this); insight = new Insight(this); getServer().getPluginManager().registerEvents(insight, this); matchLog = new MatchLog(getDataFolder().toPath().resolve("matches.json"));
        var timer = getServer().getScheduler();
        timer.runTaskTimer(this, () -> { for (Session s : List.copyOf(running)) try { s.tick(); } catch (RuntimeException e) { getLogger().log(java.util.logging.Level.SEVERE, "A match or drill hit an error and was closed", e); crash(s); } }, 1, 1);
        timer.runTaskTimer(this, this::matchmake, 20, 10); timer.runTaskTimer(this, lobby::tick, 20, 4); timer.runTaskTimer(this, boards::healthTick, 20, 2); timer.runTaskTimer(this, this::aboveTick, 20, 10); timer.runTaskTimer(this, boards::panels, 20, 20); timer.runTaskTimer(this, () -> { for (World w : Bukkit.getWorlds()) if (w.hasStorm() || w.isThundering()) { w.setStorm(false); w.setThundering(false); w.setClearWeatherDuration(Integer.MAX_VALUE); } }, 20, 100);
        timer.runTaskTimer(this, () -> save(false), 1200, 1200); timer.runTaskTimer(this, this::updateWaiting, 1200, 1200); timer.runTaskTimer(this, editor::rainbowTick, KitEditor.RAINBOW_TICKS, KitEditor.RAINBOW_TICKS); timer.runTaskTimer(this, auth::tick, 20, 20); topBar(); timer.runTaskTimer(this, ac::tick, 20, 20); timer.runTaskTimer(this, ac::decay, 400, 400); timer.runTaskTimer(this, () -> Bukkit.getOnlinePlayers().forEach(editor::strip), 20, 10);
        long every = 20L * Math.max(15, getConfig().getInt("tier-refresh-seconds", 60));
        timer.runTaskTimerAsynchronously(this, () -> { if (feed.refresh()) timer.runTask(this, () -> Bukkit.getOnlinePlayers().forEach(this::tag)); }, 20, every);
        getLogger().info(Kits.MODES.size() + " kits ready: " + String.join(", ", Kits.MODES.keySet().stream().map(k -> k + " " + kits.count(k)).toList()));
        doctor = new NetDoctor(this); timer.runTaskTimer(this, () -> getLogger().info("Usage: " + usage() + "; " + doctor.report()), 600, 6000);
        if (!rankedOpen()) getLogger().warning("This server is in offline mode, so ranked is off: anyone could join under another player's name.");
        Bukkit.getOnlinePlayers().forEach(p -> { boards.join(p); toLobby(p); });
    }
    @Override public void onDisable() { Avatars.stop(); if (pack != null) pack.stop(); if (web != null) web.stop(); for (Session s : List.copyOf(running)) s.abort(); running.clear(); if (lobby != null) lobby.remove(); if (profiles != null) save(true); }
    private void save(boolean now) { Runnable r = profiles.save(); if (r == null) return; if (now) r.run(); else getServer().getScheduler().runTaskAsynchronously(this, r); }
    private void crash(Session s) { running.remove(s); s.abort(); for (Player p : Bukkit.getOnlinePlayers()) if (session(p) == s) { p.sendMessage(Ui.bad("Something went wrong and this was stopped. No rating changed.")); toLobby(p); } s.arena().release(); }

    /** A new version waiting in plugins/update is put in by restarting, as soon as nobody is online. */
    private void updateWaiting() {
        java.io.File plugins = getDataFolder().getParentFile(); java.io.File[] waiting = new java.io.File(plugins, "update").listFiles((d, n) -> n.endsWith(".jar") && new java.io.File(plugins, n).isFile()); // Paper only swaps in jars that replace an installed one if (waiting == null || waiting.length == 0) return;
        if (!Bukkit.getOnlinePlayers().isEmpty()) return; getLogger().info("A new version is waiting and nobody is online, so the server restarts now to put it in."); restart();
    }
    /** START.bat starts the server again when it finds restart.flag. */
    void restart() { try { java.nio.file.Files.writeString(java.nio.file.Path.of("restart.flag"), "update"); } catch (java.io.IOException e) { getLogger().warning("Could not write restart.flag: " + e); } for (Player p : Bukkit.getOnlinePlayers()) p.kick(Component.text("Restarting for an update. Join again in a minute.", NamedTextColor.YELLOW)); Bukkit.shutdown(); }
    /** Paper blocks lunge swaps, breach swaps and spear dashes by default. This is its own setting for allowing them, as in the normal game. */
    private void allowSwapping() {
        try {
            Object config = Class.forName("io.papermc.paper.configuration.GlobalConfiguration").getMethod("get").invoke(null), section = config.getClass().getField("unsupportedSettings").get(config);
            section.getClass().getField("updateEquipmentOnPlayerActions").setBoolean(section, false); getLogger().info("Attribute swapping is on: lunge swaps, breach swaps and spear dashes work.");
        } catch (ReflectiveOperationException e) { getLogger().warning("Could not turn on attribute swapping here. Set unsupported-settings.update-equipment-on-player-actions to false in config/paper-global.yml."); }
    }
    boolean rankedOpen() { return Bukkit.getOnlineMode() || (auth != null && auth.enabled()) || getConfig().getBoolean("ranked.behind-online-mode-proxy", false); }
    Session session(Player p) { return sessions.get(p.getUniqueId()); }
    void ended(Session s) { running.remove(s); getServer().getScheduler().runTaskLater(this, this::matchmake, 2); } // an arena just opened up

    /** Clean slate: health, food, effects, inventory and momentum. */
    static void fresh(Player p, GameMode mode) { p.setPlayerWeather(WeatherType.CLEAR); p.setInvisible(false); p.setInvulnerable(false); p.setSilent(false);
        p.closeInventory(); p.setGameMode(mode); p.getInventory().clear(); p.setItemOnCursor(null);
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        p.setHealth(p.getAttribute(Attribute.MAX_HEALTH).getValue()); p.setAbsorptionAmount(0); p.setFoodLevel(20); p.setSaturation(0); p.setExhaustion(0); // no saturation: full food with saturation heals a heart every half second, so early hits did nothing
        p.setCollidable(true); p.setFireTicks(0); p.setFreezeTicks(0); p.setFallDistance(0); p.setVelocity(new org.bukkit.util.Vector()); p.setLevel(0); p.setExp(0); p.setArrowsInBody(0); p.setNoDamageTicks(0); p.setGliding(false);
        for (Material m : List.of(Material.ENDER_PEARL, Material.WIND_CHARGE, Material.SHIELD)) p.setCooldown(m, 0);
    }
    /** Out of a session without moving them (used by Requeue after a match). */
    void detach(Player p) { sessions.remove(p.getUniqueId()); }
    static Component spectateHelp(Player t) {
        return Component.text("Watching " + t.getName() + "'s screen: your hotbar, hand and hearts are theirs. Press E for their whole inventory. Sneak to fly free, click a player to see their screen again. /leave to go back.", NamedTextColor.GRAY);
    }
    /** The match this player is watching with /spectate, if any. */
    Match watching(Player p) { for (Session s : running) if (s instanceof Match m && m.watchers.contains(p.getUniqueId())) return m; return null; }
    void toLobby(Player p) {
        for (Session s : running) if (s instanceof Match m) { m.removeWatcher(p); UUID t = m.pov.remove(p.getUniqueId()); if (t != null) Match.unwatch(this, p, t, false); }
        sessions.remove(p.getUniqueId()); 
        if (!p.isOnline()) return;
        fresh(p, GameMode.ADVENTURE); p.teleport(arenas.lobby()); p.setPlayerWeather(WeatherType.DOWNFALL); // snow falls in spawn
        showWaiting(p);
        lobbyItems(p);
        p.getInventory().setHeldItemSlot(0); tag(p); applySettings(p);
        String again = requeue.remove(p.getUniqueId()); if (again != null && settings(p).requeue) join(p, again, true);
    }

    void lobbyItems(Player p) {
        var i = p.getInventory(); i.clear();
        // PvPHQ-style hotbar
        i.setItem(0, Ui.hotbar(Material.IRON_SWORD, "Queue Duels", "Ranked and unranked 1v1s"));
        boolean party = social != null && social.partyOf(p) != null;
        i.setItem(1, Ui.hotbar(Material.GOAT_HORN, party ? "Party" : "Create Party", party ? "Fights, invites and members" : "Play with your friends"));
        i.setItem(2, Ui.hotbar(Material.CHEST, "Custom Kits", "Build your own kits for duels"));
        i.setItem(7, Ui.hotbar(Material.PLAYER_HEAD, "Friends", "Requests, duels and invites"));
        i.setItem(6, Ui.hotbar(Material.BOOK, "Kit Editor", "Your own layouts and armor trims"));
        i.setItem(8, Ui.hotbar(Material.COMPASS, "Settings", "Duels, tags, sky, speed and more"));
        if (toysOn(p)) { i.setItem(3, SPAWN_WIND.clone()); i.setItem(4, SPAWN_ELYTRA.clone()); } // no rockets any more
    }
    /** Spawn toys for the ranks in spawn-flight-ranks: infinite wind charges (slot 4), an elytra to put on (slot 5), infinite rockets (slot 6). */
    static final ItemStack SPAWN_WIND = toy(Material.WIND_CHARGE, "Wind Charge", "Infinite, spawn only"), SPAWN_ELYTRA = toy(Material.ELYTRA, "Elytra", "Right-click to put it on"), SPAWN_ROCKETS = toy(Material.FIREWORK_ROCKET, "Rockets", "Infinite, spawn only");
    private static ItemStack toy(Material m, String name, String line) { ItemStack i = new ItemStack(m, m == Material.ELYTRA || m == Material.FEATHER ? 1 : 64); i.editMeta(x -> { x.itemName(Component.text(name, NamedTextColor.AQUA, net.kyori.adventure.text.format.TextDecoration.BOLD)); x.lore(List.of(Ui.plain(line, NamedTextColor.GRAY))); if (m == Material.ELYTRA) x.setUnbreakable(true); }); return i; }
    boolean flightItems(Player p) { if (staffUp(p)) return true; List<String> ok = getConfig().getStringList("spawn-flight-ranks"); if (ok.isEmpty()) ok = List.of("helper", "builder", "media", "tester", "booster", "mvp", "vip"); final List<String> allowed = ok; return roles(p).stream().anyMatch(r -> allowed.contains(r.id())); }
    /** Has the spawn toys and hasn't turned them off with /spawnitems. */
    boolean toysOn(Player p) { return flightItems(p) && settings(p).toys; }
    /** /spawnitems: turn your spawn wind charges and elytra off (they leave your inventory) or back on. */
    void toggleToys(Player p) {
        if (!flightItems(p)) { p.sendMessage(Ui.bad("Spawn items are for Media, VIP, VIP+, Helper, Staff, Admin and Owner.")); return; }
        var s = settings(p); s.toys = !s.toys; profiles.touch();
        if (!s.toys) { var i = p.getInventory(); for (int slot = 3; slot <= 5; slot++) { ItemStack it = i.getItem(slot); if (it != null && (it.getType() == Material.WIND_CHARGE || it.getType() == Material.ELYTRA || it.getType() == Material.FIREWORK_ROCKET || it.getType() == Material.FEATHER) && session(p) == null) i.setItem(slot, null); }
            ItemStack chest = i.getChestplate(); if (session(p) == null && chest != null && chest.getType() == Material.ELYTRA) { i.setChestplate(null); p.setGliding(false); } }
        else if (session(p) == null) refillToys(p);
        p.sendMessage(Ui.line(s.toys ? "Spawn items on: wind charges and elytra." : "Spawn items off. /spawnitems to get them back.", s.toys ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
    }
    /** Who may /fly in spawn: Staff and up, plus the ranks in fly-ranks (VIP, VIP+ and Media). */
    boolean canFly(Player p) { if (staffUp(p)) return true; List<String> ok = getConfig().getStringList("fly-ranks"); if (ok.isEmpty()) ok = List.of("vip", "media", "mvp", "tester", "booster"); final List<String> allowed = ok; return roles(p).stream().anyMatch(r -> allowed.contains(r.id())); }
    /** Keeps the spawn toys topped up (every few ticks, only while you have the spawn hotbar). */
    void refillToys(Player p) {
        var i = p.getInventory(); ItemStack first = i.getItem(0); if (first == null || first.getType() != Material.IRON_SWORD || !toysOn(p)) return;
        ItemStack w = i.getItem(3); if (w == null || w.getType() != Material.WIND_CHARGE || w.getAmount() < 64) i.setItem(3, SPAWN_WIND.clone());
        ItemStack r = i.getItem(5); if (r != null && r.getType() == Material.FIREWORK_ROCKET) i.setItem(5, null); // rockets were taken out of spawn
        ItemStack chest = i.getChestplate(), e = i.getItem(4); boolean wearing = chest != null && chest.getType() == Material.ELYTRA;
        if (wearing && (e == null || e.getType() != Material.FEATHER)) i.setItem(4, SPAWN_OFF.clone()); // slot 5 becomes "take it off"
        else if (!wearing && (e == null || e.getType() != Material.ELYTRA)) i.setItem(4, SPAWN_ELYTRA.clone());
    }
    static final ItemStack SPAWN_OFF = toy(Material.FEATHER, "Take off Elytra", "Right-click to take it off");
    void takeOffElytra(Player p) { var i = p.getInventory(); ItemStack chest = i.getChestplate(); if (chest == null || chest.getType() != Material.ELYTRA) return; i.setChestplate(null); p.setGliding(false); i.setItem(4, SPAWN_ELYTRA.clone()); p.playSound(p, Sound.ITEM_ARMOR_EQUIP_ELYTRA, 1, 0.8f); }
    /** A role given with /role. Accounts under owners in config.yml are owner until they get another one. */
    /** Every rank this player has, best first. */
    List<Role> roles(Player p) { List<Role> l = Profiles.roles(profiles.of(p.getUniqueId(), p.getName())); if (l.isEmpty()) { Role r = role(p); if (r != null) l = List.of(r); } return l; }
    boolean hasRole(Player p, Role... any) { List<Role> mine = roles(p); for (Role r : any) if (mine.contains(r)) return true; return false; }
    Role role(Player p) { List<Role> l = Profiles.roles(profiles.of(p.getUniqueId(), p.getName())); Role r = l.isEmpty() ? null : l.get(0); return r != null ? r : rankedOpen() && getConfig().getStringList("owners").stream().anyMatch(auth.realName(p)::equalsIgnoreCase) ? Role.OWNER : null; }
    /** Owner, Admin and Staff (and anyone with the admin permission). */
    ResourcePack pack; Bounds bounds;
    ChatGuard chat; Insight insight; MatchLog matchLog; NetDoctor doctor;
    /** The training drill that owns this bot, if any. */
    Training trainingOf(org.bukkit.entity.Entity e) { for (Session s : running) if (s instanceof Training t && t.owns(e)) return t; return null; }
    boolean staffUp(Player p) { Role r = role(p); return p.hasPermission("tiernation.admin") || r != null && r.staff(); }
    /** Players fighting this gamemode right now (ranked or casual). */
    int playing(String kit, boolean ranked) { int n = 0; for (Session s : running) if (s instanceof Match m && kit.equals(m.kit()) && m.ranked() == ranked) n += 2; return n; }
    private net.kyori.adventure.bossbar.BossBar topBar;
    /** The bar across the top of the screen (config: topbar). Empty means none. */
    void topBar() {
        String text = getConfig().getString("topbar", "");
        if (topBar != null) for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(topBar);
        if (text == null || text.isBlank()) { topBar = null; return; }
        topBar = net.kyori.adventure.bossbar.BossBar.bossBar(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(text), 1f, net.kyori.adventure.bossbar.BossBar.Color.BLUE, net.kyori.adventure.bossbar.BossBar.Overlay.PROGRESS);
        for (Player p : Bukkit.getOnlinePlayers()) p.showBossBar(topBar);
    }
    void showTopBar(Player p) { if (topBar != null) p.showBossBar(topBar); }
    Component roleBadge(Player p) { return roleBadge(p, null); }
    /** The rank badge as this viewer sees it: the picture if their game loaded the TiersHQ pack, else the text. Rankless players get PLAYER (pictures only). */
    Component roleBadge(Player p, Player viewer) {
        Role r = role(p); boolean pic = pack != null && pack.has(viewer);
        if (r == null) return pic ? Component.empty().append(Role.glyph(Role.PLAYER_GLYPH)).append(Component.text(" ")) : Component.empty();
        return Component.empty().append(r.badge(pic)).append(Component.text(" "));
    }
    Component badge(Player p, Player viewer) { return roleBadge(p, viewer).append(tierBadge(p)); }
    /** Chat names, made on the main thread for the chat thread: [0] text badges, [1] picture badges. */
    final Map<UUID, Component[]> chatNames = new java.util.concurrent.ConcurrentHashMap<>();
    Profiles.Settings settings(Player p) { return profiles.of(p.getUniqueId(), p.getName()).settings(); }
    void requeue(Player p, String kit) { requeue.put(p.getUniqueId(), kit); }
    void noRequeue(Player p) { requeue.remove(p.getUniqueId()); }
    void applySettings(Player p) {
        var s = settings(p); if (session(p) == null && p.getGameMode() == GameMode.ADVENTURE) { boolean fly = s.fly && canFly(p); p.setAllowFlight(fly); if (!fly) p.setFlying(false); } p.setPlayerTime(Ui.TIMES[Math.clamp(s.time, 0, 2)], false); p.setWalkSpeed(session(p) == null ? new float[]{0.2f, 0.35f, 0.5f}[Math.clamp(s.speed, 0, 2)] : 0.2f);
        for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(p)) { see(p, o); see(o, p); }
        tag(p);
    }
    /** Hiding only ever applies while both are in spawn, never in a match. */
    private void see(Player viewer, Player other) { if (session(viewer) == null && session(other) == null && !settings(viewer).lobbyPlayers) viewer.hidePlayer(this, other); else viewer.showPlayer(this, other); }
    /** CPU and memory of this server and the whole PC. */
    static String usage() {
        var os = (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean(); Runtime rt = Runtime.getRuntime(); double gb = 1024 * 1024 * 1024.0;
        return String.format(Locale.ROOT, "server CPU %.0f%%, whole PC CPU %.0f%%, server memory %.1f of %.1f GB, PC memory %.1f of %.1f GB, TPS %.1f, %.1f ms per tick, %d online", Math.max(0, os.getProcessCpuLoad()) * 100, Math.max(0, os.getCpuLoad()) * 100, (rt.totalMemory() - rt.freeMemory()) / gb, rt.maxMemory() / gb, (os.getTotalMemorySize() - os.getFreeMemorySize()) / gb, os.getTotalMemorySize() / gb, Math.min(20, Bukkit.getTPS()[0]), Bukkit.getAverageTickTime(), Bukkit.getOnlinePlayers().size());
    }

    /* ---------- website tiers ---------- */
    boolean everyone() { return !getConfig().getString("tiers.show", "everyone").equalsIgnoreCase("list"); }
    /** This player's website entry. Matched by account id, never by name, so nobody can wear someone else's tier. */
    TierFeed.Entry tiers(Player p) { return everyone() || profiles.allowed().containsKey(p.getUniqueId()) ? tierEntry(p) : null; }
    private TierFeed.Entry tierEntry(Player p) { var e = feed.get(p.getUniqueId()); return e == null && !Bukkit.getOnlineMode() && auth.in(p) ? feed.named(auth.realName(p)) : e; }
    Component badge(Player p) { return roleBadge(p).append(tierBadge(p)); }
    /** Each gamemode's tier to show: the tested website tier, or the rank earned in ranked here if that is higher (after placements). */
    Map<String, String> shownTiers(Player p) {
        Map<String, String> out = new LinkedHashMap<>(); var e = tiers(p); if (e != null) out.putAll(e.tiers());
        for (var r : profiles.of(p.getUniqueId(), null).ratings.entrySet()) {
            if (r.getValue().counted() < Elo.PLACEMENTS) continue; String mine = Elo.rank(r.getValue().elo), web = out.get(r.getKey());
            if (web == null || Elo.RANKS.indexOf(mine) > Elo.RANKS.indexOf(web)) out.put(r.getKey(), mine);
        }
        return out;
    }
    /** The best shown tier, or the one for this gamemode. */
    Map.Entry<String, String> shownTier(Player p, String kit) {
        var m = shownTiers(p); if (kit != null && m.containsKey(kit) && Kits.MODES.containsKey(kit)) return Map.entry(kit, m.get(kit));
        String pick = settings(p).tagKit; if (kit == null && pick != null && m.containsKey(pick)) return Map.entry(pick, m.get(pick));
        return m.entrySet().stream().filter(x -> Kits.MODES.containsKey(x.getKey())).max(Comparator.comparingInt(x -> Elo.RANKS.indexOf(x.getValue()))).orElse(null);
    }
    /** The tier floating above a name, as the TierTagger mod shows it: gamemode icon, tier, region. */
    private Component aboveTier(Player p) {
        if (!settings(p).tag) return Component.empty();
        Session s = session(p); String kit, tier;
        if (s instanceof Match m && m.ranked()) { String rk = m.rankText(p).split(" ")[0]; if (rk.startsWith("Placement")) return tierBadge(p); kit = m.kit(); tier = rk; }
        else { var t = shownTier(p, s == null ? null : s.kit()); if (t == null) return Component.empty(); kit = t.getKey(); tier = t.getValue(); }
        return Component.empty().append(Kits.sprite(kit)).append(Component.text(" " + tier, Ui.tierColor(tier))).append(Component.text(" " + getConfig().getString("region-tag", "ZA"), net.kyori.adventure.text.format.TextColor.color(0xFFAA33)));
    }
    private Component tierBadge(Player p) {
        if (!settings(p).tag) return Component.empty();
        Session s = session(p);
        if (s instanceof Match m && m.ranked()) { String rt = m.rankText(p); String rk = rt.split(" ")[0]; return Component.empty().append(Kits.sprite(m.kit())).append(Component.text(" " + rt, rt.startsWith("Placements") ? NamedTextColor.GRAY : Ui.tierColor(rk), net.kyori.adventure.text.format.TextDecoration.BOLD)); } // PvPHQ: "LT4 | 52 TR" over players in ranked
        var t = shownTier(p, s == null ? null : s.kit()); if (t == null) return Component.empty();
        var e = tiers(p); var prof = profiles.of(p.getUniqueId(), null);
        var lines = Component.text(auth.realName(p) + "'s tiers", NamedTextColor.GOLD);
        for (var x : shownTiers(p).entrySet()) { String web = e == null ? null : e.tiers().get(x.getKey()); boolean ranked = !x.getValue().equals(web);
            lines = lines.append(Component.text("\n" + x.getKey() + ": ", NamedTextColor.GRAY)).append(Component.text(x.getValue(), Ui.tierColor(x.getValue()))).append(Component.text(ranked ? " (ranked here" + (web != null ? ", tested " + web : "") + ")" : " (tested)", NamedTextColor.DARK_GRAY)); }
        boolean retired = e != null && e.retired().contains(t.getKey()) && t.getValue().equals(e.tiers().get(t.getKey()));
        return Component.empty().append(Kits.sprite(t.getKey())).append(Component.text(retired ? " R" : " ", NamedTextColor.GRAY)).append(Component.text(t.getValue(), Ui.tierColor(t.getValue()), net.kyori.adventure.text.format.TextDecoration.BOLD)).hoverEvent(HoverEvent.showText(lines)).append(Component.text(" "));
    }
    /** Tab list and the name above the head. */
    /** Inventories as they were at the end of the last round, for the [Click] in round reports. Kept 10 minutes. */
    private final Map<String, Object[]> snaps = new HashMap<>();
    void snapshot(Player p) { var inv = p.getInventory(); ItemStack[] c = inv.getContents().clone(); for (int i = 0; i < c.length; i++) if (c[i] != null) c[i] = c[i].clone(); snaps.put(p.getName().toLowerCase(Locale.ROOT), new Object[]{c, p.getHealth(), p.getFoodLevel(), System.currentTimeMillis(), p.getName(), p.getActivePotionEffects().stream().map(x -> x.getType().getKey().getKey() + " " + (x.getAmplifier() + 1) + " (" + x.getDuration() / 20 + "s)").toList()}); }
    void matchInv(Player v, String name) {
        Object[] s = snaps.get(name.toLowerCase(Locale.ROOT)); if (s == null || System.currentTimeMillis() - (long) s[3] > 600_000) { v.sendMessage(Ui.bad("No recent inventory for " + name + ".")); return; }
        ItemStack[] c = (ItemStack[]) s[0]; Ui.Menu m = new Ui.Menu(s[4] + "'s inventory", 6);
        for (int i = 9; i < 36; i++) m.put(i - 9, c[i], null); for (int i = 0; i < 9; i++) m.put(27 + i, c[i], null); // inventory, then hotbar
        for (int i = 0; i < 4; i++) m.put(36 + i, c[39 - i], null); m.put(40, c[40], null); // armour and off hand
        m.put(43, Ui.icon(Material.GLISTERING_MELON_SLICE, Component.text(Math.round((double) s[1] * 10) / 10.0 + " \u2764", NamedTextColor.RED), "Health when the round ended"), null);
        m.put(44, Ui.icon(Material.COOKED_BEEF, Component.text(s[2] + " food", NamedTextColor.GOLD)), null);
        @SuppressWarnings("unchecked") List<String> fx = (List<String>) s[5]; m.put(42, Ui.icon(Material.POTION, Component.text("Effects", NamedTextColor.LIGHT_PURPLE), fx.isEmpty() ? new String[]{"None"} : fx.toArray(String[]::new)), null);
        v.openInventory(m.inv);
    }
    void tag(Player p) {
        Component badge = badge(p); p.playerListName(null); // the tab list shows each viewer's own team prefix, so picture badges only go to players with the pack
        Component name = Component.text(p.getName(), NamedTextColor.WHITE), pic = (pack != null && pack.enabled() ? (role(p) == null ? Component.empty().append(Role.glyph(Role.PLAYER_GLYPH)).append(Component.text(" ")) : Component.empty().append(role(p).badge(true)).append(Component.text(" "))) : roleBadge(p)).append(tierBadge(p));
        chatNames.put(p.getUniqueId(), new Component[]{badge.append(name), pic.append(name)});
        // Each viewer picks how they see tiers: in front of names, or floating above them (then only the rank badge stays in front).
        for (Player v : Bukkit.getOnlinePlayers()) boards.tagFor(v, p, settings(v).tagAbove ? roleBadge(p, v) : badge(p, v));
        Component tier = aboveTier(p); if (settings(p).tag && !net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(tier).isBlank()) aboveTags.put(p.getUniqueId(), tier); else aboveTags.remove(p.getUniqueId());
    }
    /** A viewer switched style: redo every name for them. */
    void retagFor(Player v) { for (Player p : Bukkit.getOnlinePlayers()) boards.tagFor(v, p, settings(v).tagAbove ? roleBadge(p, v) : badge(p, v)); aboveTick(); }
    /** Tier tags above names: a text display riding each player, shown only to viewers who chose "above names" (never to the player themselves). */
    private final Map<UUID, Component> aboveTags = new HashMap<>(); private final Map<UUID, org.bukkit.entity.TextDisplay> aboveDisplays = new HashMap<>();
    private void aboveTick() {
        aboveDisplays.entrySet().removeIf(e -> { Player p = Bukkit.getPlayer(e.getKey()); if (p == null || !aboveTags.containsKey(e.getKey()) || !e.getValue().isValid()) { e.getValue().remove(); return true; } return false; });
        for (var e : aboveTags.entrySet()) { Player p = Bukkit.getPlayer(e.getKey()); if (p == null) continue; var d = aboveDisplays.get(p.getUniqueId());
            if (d == null) { d = p.getWorld().spawn(p.getLocation(), org.bukkit.entity.TextDisplay.class, t -> { t.setPersistent(false); t.setVisibleByDefault(false); t.setBillboard(org.bukkit.entity.Display.Billboard.CENTER); t.setBackgroundColor(org.bukkit.Color.fromARGB(0, 0, 0, 0)); t.setShadowed(true);
                t.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(0, 0.62f, 0), new org.joml.AxisAngle4f(), new org.joml.Vector3f(0.9f, 0.9f, 0.9f), new org.joml.AxisAngle4f())); }); aboveDisplays.put(p.getUniqueId(), d); }
            boolean hidden = p.getGameMode() == GameMode.SPECTATOR || p.isInvisible() || p.isSneaking();
            Component want = hidden ? Component.empty() : e.getValue(); if (!d.text().equals(want)) d.text(want);
            if (d.getVehicle() != p) { if (d.getVehicle() != null) d.leaveVehicle(); d.teleport(p.getLocation()); p.addPassenger(d); }
            for (Player v : Bukkit.getOnlinePlayers()) { boolean see = v != p && settings(v).tagAbove; if (see != v.canSee(d)) { if (see) v.showEntity(this, d); else v.hideEntity(this, d); } }
        }
    }

    /* ---------- queue, matches, ratings ---------- */
    Profiles.Rating rating(Player p, String kit) { var e = tiers(p); return profiles.rating(p.getUniqueId(), p.getName(), kit, e == null ? null : e.tiers().get(kit)); }
    void join(Player p, String kit, boolean ranked) {
        if (session(p) != null) { p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); return; }
        if (ranked && !rankedOpen()) { p.sendMessage(Ui.bad("Ranked is off because this server allows cracked accounts. Casual still works.")); return; }
        if (p.getGameMode() == GameMode.SPECTATOR) toLobby(p);
        lastQueue.put(p.getUniqueId(), Matchmaker.key(kit, ranked));
        queue.join(Matchmaker.key(kit, ranked), p.getUniqueId(), rating(p, kit).elo, System.currentTimeMillis()); matchmake(); // instant if someone is already waiting
        p.sendMessage(Component.text("TiersHQ » ", TextColor.color(0xF6C343)).append(Component.text("You are now in the " + (ranked ? "ranked" : "unranked") + " queue for " + kit, NamedTextColor.GREEN)));
        // Let spawn know, with a button to join the same queue.
        long now = System.currentTimeMillis(); if (queue.entry(p.getUniqueId()) != null && now - queueShout.getOrDefault(p.getUniqueId(), 0L) > 15_000) { queueShout.put(p.getUniqueId(), now);
            Component c = Component.text("⚔ ", NamedTextColor.GOLD).append(Component.text(p.getName(), NamedTextColor.WHITE)).append(Component.text(" joined the " + (ranked ? "Ranked " : "Unranked ") + kit + " queue ", NamedTextColor.GRAY)).append(Component.text("[Queue]", NamedTextColor.GREEN, net.kyori.adventure.text.format.TextDecoration.BOLD).clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/play " + kit.replace(" ", "") + (ranked ? "" : " casual"))).hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(Component.text("Join the same queue", NamedTextColor.GRAY))));
            for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(p) && session(o) == null && settings(o).queueAlerts) o.sendMessage(c); }
    }
    private void matchmake() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) { var e = queue.entry(p.getUniqueId()); if (e == null) continue; String q = lastQueue.getOrDefault(p.getUniqueId(), ""); boolean r = q.startsWith("R:"); String k = q.length() > 2 ? q.substring(2) : "";
            p.sendActionBar(Component.text("\u2694 " + (r ? "Ranked" : "Unranked") + " » ", r ? TextColor.color(0xF6C343) : NamedTextColor.YELLOW).append(Component.text(k + " | " + getConfig().getString("region", "ZA") + " | " + (now - e.since()) / 1000 + "s", NamedTextColor.WHITE)).append(Component.text(waitingForArena ? " (all arenas busy)" : " (/leave to leave)", NamedTextColor.GRAY))); }
        waitingForArena = false;
        for (var pair : queue.pairUp(now)) {
            Player a = Bukkit.getPlayer(pair.a()), b = Bukkit.getPlayer(pair.b()); String kit = pair.queue().substring(2); boolean ranked = pair.queue().startsWith("R:");
            if (a == null || b == null) { for (Player p : new Player[]{a, b}) if (p != null) queue.join(pair.queue(), p.getUniqueId(), rating(p, kit).elo, now); continue; }
            if (!start(a, b, kit, ranked, null, ranked && getConfig().getBoolean("ranked.brackets", true) && promoRounds(a, b, kit) > 0 ? promoRounds(a, b, kit) : Math.max(1, getConfig().getInt("match.rounds-to-win", 2)), null, null)) { waitingForArena = true; for (Player p : List.of(a, b)) queue.join(pair.queue(), p.getUniqueId(), rating(p, kit).elo, now); }
        }
    }
    /** resets: wind charge resets in a duel (null for a queue: on in ranked Spear Mace, off in unranked Spear Mace). */
    /** Promotion games: if a win would rank either player up, the game uses the real tier test bracket
     *  (into HT3 or higher: the high FT, below that: the eval FT). Every other ranked game is the normal length. 0 = not a promotion game. */
    int promoRounds(Player a, Player b, String kit) {
        var ra = rating(a, kit); var rb = rating(b, kit); int best = -1;
        for (var x : List.of(List.of(ra, rb), List.of(rb, ra))) { var me = x.get(0); var them = x.get(1);
            if (me.counted() < Elo.PLACEMENTS) continue; // placements aren't promotions
            int now = Elo.RANKS.indexOf(Elo.rank(me.elo)), won = Elo.RANKS.indexOf(Elo.rank(Elo.after(me.elo, them.elo, true, me.counted())));
            if (won > now) best = Math.max(best, won); }
        if (best < 0) return 0; Guide.Bracket br = Guide.bracket(kit); return best >= Elo.RANKS.indexOf("HT3") ? br.high() : br.eval();
    }
    private boolean start(Player a, Player b, String kit, boolean ranked, ArenaShape.Theme map, int rounds, Boolean resets, Match.Test test) {
        // Mace gamemodes are played on open, bumpy grass unless a duel picks another map.
        var arena = arenas.take(false, map, kit); if (arena == null) return false;
        queue.leave(a.getUniqueId()); queue.leave(b.getUniqueId());
        if (new Random().nextBoolean()) { Player t = a; a = b; b = t; }
        Match m = new Match(this, arena, a, b, kit, ranked, rounds, resets != null ? resets : kit.equals("Spear Mace") ? Boolean.TRUE : null, test); running.add(m);
        for (Player p : List.of(a, b)) { sessions.put(p.getUniqueId(), m); p.closeInventory(); applySettings(p); }
        if (ranked && test == null && getConfig().getBoolean("ranked.brackets", true) && promoRounds(a, b, kit) == rounds && rounds > 0) for (Player p : List.of(a, b)) { p.sendMessage(Ui.line("\u2605 Promotion game! A win here ranks someone up, so it's the real bracket: first to " + rounds + ".", NamedTextColor.GOLD)); p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.2f); }
        return true;
    }
    /** A party fight in a free arena. False when every arena is busy. */
    boolean teamFight(String kit, String name, List<List<Player>> teams) {
        var arena = arenas.take(false, null, kit); if (arena == null) return false;
        TeamFight f = new TeamFight(this, arena, kit, name, teams); running.add(f);
        for (List<Player> t : teams) for (Player p : t) { queue.leave(p.getUniqueId()); noRequeue(p); requests.remove(p.getUniqueId()); sessions.put(p.getUniqueId(), f); p.closeInventory(); applySettings(p); }
        return true;
    }
    private boolean busy(Player p) { if (session(p) == null) return false; p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); return true; }
    /** The FFA map a gamemode uses unless you pick: HQ Stadium for Mace and Spear Mace, the Mushroom Arena for Crystal. */
    static ArenaShape.Theme ffaMap(String kit) { return kit.endsWith("Mace") ? ArenaShape.Theme.HQ : kit.equals("Crystal") ? ArenaShape.Theme.MUSHROOM : null; }
    /** Maps you can pick for this gamemode's FFA (more than one: the menu asks). */
    static List<ArenaShape.Theme> ffaMaps(String kit) { // up to 3 maps: the main one first, then the gamemode's other preferred maps
        List<ArenaShape.Theme> l = new ArrayList<>(Arrays.stream(ArenaShape.Theme.values()).filter(t -> t.ordinal() < ArenaShape.Theme.RANKED_COUNT && t.allows(kit)).toList());
        ArenaShape.Theme main = ffaMap(kit); if (main != null && l.remove(main)) l.add(0, main);
        List<ArenaShape.Theme> pref = kit.endsWith("Mace") ? List.of(ArenaShape.Theme.HQ, ArenaShape.Theme.MUSHROOM, ArenaShape.Theme.CASTLE) : kit.equals("Crystal") ? List.of(ArenaShape.Theme.MUSHROOM, ArenaShape.Theme.GRASSLAND, ArenaShape.Theme.HQ) : List.of();
        List<ArenaShape.Theme> out = new ArrayList<>(); for (ArenaShape.Theme t : pref) if (l.contains(t)) out.add(t); for (ArenaShape.Theme t : l) if (out.size() < 3 && !out.contains(t)) out.add(t);
        return out.size() > 3 ? out.subList(0, 3) : out; }
    void ffa(Player p, String kit) { ffa(p, kit, ffaMap(kit)); }
    void ffa(Player p, String kit, ArenaShape.Theme map) {
        if (busy(p)) return; String key = kit + "|" + map; Ffa f = ffas.get(key);
        if (f == null || !running.contains(f)) { var arena = arenas.take(false, map, kit); if (arena == null && map != null) arena = arenas.take(false, null, kit); // one FFA per gamemode and map
            if (arena == null) { p.sendMessage(Ui.bad("All arenas are busy. Try again in a moment.")); return; } f = new Ffa(this, arena, kit); ffas.put(key, f); running.add(f); }
        queue.leave(p.getUniqueId()); p.closeInventory(); sessions.put(p.getUniqueId(), f); applySettings(p); f.add(p);
    }
    void bot(Player p, String kit, int level, int toWin) {
        if (busy(p)) return; var arena = arenas.take(false, null, kit); if (arena == null) { p.sendMessage(Ui.bad("All arenas are busy. Try again in a moment.")); return; }
        queue.leave(p.getUniqueId()); p.closeInventory(); BotFight b = new BotFight(this, arena, p, kit, level, toWin); running.add(b); sessions.put(p.getUniqueId(), b); applySettings(p);
    }
    void stun(Player p, int level) {
        if (busy(p)) return; var arena = arenas.take(true); if (arena == null) { p.sendMessage(Ui.bad("All arenas are busy. Try again in a moment.")); return; }
        queue.leave(p.getUniqueId()); p.closeInventory(); StunBot s = new StunBot(this, arena, p, level); running.add(s); sessions.put(p.getUniqueId(), s); applySettings(p);
    }
    void train(Player p, Training.Mode mode, int level) {
        if (mode == Training.Mode.STUN) { stun(p, level); return; }
        if (session(p) != null) { p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); return; }
        var arena = arenas.take(true); if (arena == null) { p.sendMessage(Ui.bad("All training rooms are busy.")); return; }
        queue.leave(p.getUniqueId()); Training t = new Training(this, arena, p, mode, level); running.add(t); sessions.put(p.getUniqueId(), t); applySettings(p);
    }
    /** Ranked result. The same two players only count a few times an hour, so Elo can't be farmed between friends. */
    void rate(Player winner, Player loser, String kit) { rate(winner, loser, kit, null); }
    /** Who won which ranked games against whom (kit|pair → winner uuid, time), for farming checks. */
    private final Map<String, List<Object[]>> pairWins = new HashMap<>();
    /** A match staff should look at: told to every online staff member and written to the log. */
    void alertStaff(String what) {
        getLogger().warning("[Ranked] " + what);
        for (Player s : Bukkit.getOnlinePlayers()) if (staffUp(s)) s.sendMessage(Component.text("[Ranked] ", NamedTextColor.RED).append(Component.text(what, NamedTextColor.GRAY)));
    }
    /**
     * Ranked result, with farming protection. unfair: why this match must not count (AFK or not fighting back), or null.
     * Same two players in two hours: the first 3 count fully, the 4th half, after that nothing. Same network address (alts) never counts.
     */
    void rate(Player winner, Player loser, String kit, String unfair) {
        long now = System.currentTimeMillis(); String a = winner.getUniqueId().toString(), b = loser.getUniqueId().toString(), pair = kit + (a.compareTo(b) < 0 ? a + b : b + a);
        boolean protect = getConfig().getBoolean("ranked.farm-protection", true);
        if (protect && unfair == null) { java.net.InetSocketAddress ia = winner.getAddress(), ib = loser.getAddress(); // (players coming through the relay all share its address, so only public ones are compared)
            if (ia != null && ib != null && ia.getAddress().equals(ib.getAddress()) && !ia.getAddress().isSiteLocalAddress() && !ia.getAddress().isLoopbackAddress()) unfair = "both players are on the same connection (alt accounts?)"; }
        if (protect && unfair != null) {
            for (Player p : List.of(winner, loser)) if (p.isOnline()) p.sendMessage(Ui.line("This match didn't change ranked: " + unfair + ".", NamedTextColor.YELLOW));
            alertStaff(kit + " " + winner.getName() + " beat " + loser.getName() + ", not counted: " + unfair); return; }
        ratedPairs.values().removeIf(times -> { times.removeIf(t -> now - t > 7_200_000); return times.isEmpty(); });
        List<Long> times = ratedPairs.computeIfAbsent(pair, k -> new ArrayList<>());
        int cap = getConfig().getInt("ranked.same-opponent-per-hour", 0); // a hard cap if staff want one (0 = none)
        if (cap > 0 && times.size() >= cap) { for (Player p : List.of(winner, loser)) p.sendMessage(Ui.line("You two have played a lot recently, so this one didn't change Elo.", NamedTextColor.YELLOW)); return; }
        double weight = !protect ? 1 : times.size() < 3 ? 1 : times.size() == 3 ? 0.5 : 0; // the same opponent again and again counts less and less
        times.add(now);
        // one player keeps beating the same opponent: flag it for staff (it may just be a skill gap)
        List<Object[]> hist = pairWins.computeIfAbsent(pair, k -> new ArrayList<>()); hist.removeIf(x -> now - (long) x[1] > 7_200_000); hist.add(new Object[]{a, now});
        if (protect && hist.size() >= 5 && hist.stream().skip(hist.size() - 5).allMatch(x -> x[0].equals(a))) alertStaff(winner.getName() + " has beaten " + loser.getName() + " 5 times in a row in " + kit + " ranked within 2 hours (possible Elo farming)");
        if (weight == 0) { for (Player p : List.of(winner, loser)) if (p.isOnline()) p.sendMessage(Ui.line("You two have played " + (times.size() - 1) + " ranked games in 2 hours, so this one didn't change Elo.", NamedTextColor.YELLOW)); return; }
        var w = rating(winner, kit); var l = rating(loser, kit); int we = w.elo, le = l.elo;
        w.elo = Elo.after(we, le, true, w.counted()); l.elo = Elo.after(le, we, false, l.counted());
        // Insight: after placements, how well each of you played against your rank scales the Elo change
        perfNote.remove(winner.getUniqueId()); perfNote.remove(loser.getUniqueId());
        if (w.counted() >= Elo.PLACEMENTS) w.elo = we + scaled(winner, kit, we, w.elo - we, true);
        if (l.counted() >= Elo.PLACEMENTS) l.elo = Math.max(Elo.FLOOR, le + scaled(loser, kit, le, l.elo - le, false));
        if (weight < 1) { w.elo = we + (int) Math.round((w.elo - we) * weight); l.elo = Math.max(Elo.FLOOR, le + (int) Math.round((l.elo - le) * weight)); for (Player p : List.of(winner, loser)) if (p.isOnline()) p.sendMessage(Ui.line("Same opponent again: half Elo this time, none after this for a while.", NamedTextColor.YELLOW)); }
        w.wins++; w.streak = Math.max(1, w.streak + 1); l.losses++; l.streak = 0;
        calibrate(winner, w, we, kit); calibrate(loser, l, le, kit);
        profiles.touch(); save(false);
        RankShow ws = RankShow.of(we, w.elo, w.counted()), ls = RankShow.of(le, l.elo, l.counted());
        tag(winner); tag(loser); // a new rank shows on the name tag straight away
        // Once VICTORY/DEFEAT is done: the rank animation (if any), then the Elo count in the middle of the screen.
        // If they're already in another fight by then, it waits and plays once they're back in spawn.
        afterGame(winner, ws, kit, we, w.elo); afterGame(loser, ls, kit, le, l.elo);
        winner.sendMessage(Ui.line(kit + " " + we + " -> " + w.elo + "  (+" + (w.elo - we) + ")  " + standing(w), NamedTextColor.GREEN));
        loser.sendMessage(Ui.line(kit + " " + le + " -> " + l.elo + "  (" + (l.elo - le) + ")  " + standing(l), NamedTextColor.RED));
        for (var x : List.of(Map.entry(winner, w), Map.entry(loser, l))) getServer().getScheduler().runTaskLater(this, () -> { if (x.getKey().isOnline()) { tag(x.getKey()); Guide.progress(this, x.getKey(), kit, x.getValue()); Guide.tierTest(this, x.getKey(), kit, x.getValue()); } }, 160);
    }
    /** Kept until the player is back in spawn, so it never covers the end of the match. */
    /** Right after the VICTORY or DEFEAT title, still in the arena. */
    /** Insight: your last placement game puts you at the tier you actually play like (not everyone at LT5);
     *  after that, if your rank is 2+ tiers off how you play, Elo moves 50% faster toward it. */
    /** Notes for the post-match summary: "played like HT4, +20% Elo". */
    final Map<UUID, String> perfNote = new HashMap<>();
    private int scaled(Player p, String kit, int before, int change, boolean won) {
        double perf = insight.lastPerf(p.getUniqueId(), kit); if (Double.isNaN(perf)) return change;
        double m = Elo.performance(perf, Elo.RANKS.indexOf(Elo.rank(before)), won);
        if (!insight.ready(kit)) m = 1 + (m - 1) / 3; // until Insight has learned from 5+ tested players here, it nudges Elo (about ±10%) instead of steering it
        int out = (int) Math.round(change * m); out = won ? Math.max(1, out) : Math.min(-1, out);
        int pct = (int) Math.round((m - 1) * 100); perfNote.put(p.getUniqueId(), "played like " + Insight.tierFor(perf) + (pct == 0 ? "" : ", " + (won ? (pct > 0 ? "+" : "") + pct + "% Elo" : (pct > 0 ? pct + "% less lost" : -pct + "% more lost"))));
        return out;
    }
    private void calibrate(Player p, Profiles.Rating r, int before, String kit) {
        if (r.insight < 0 || r.insightGames == 0 || r.placed) return;
        boolean ready = insight.ready(kit); double say = ready ? 0.6 : 0.25; // results decide placements; Insight only gets a big say once it has learned from tested players
        if (r.counted() == Elo.PLACEMENTS) { int target = Insight.eloFor(r.insight); r.elo = (int) Math.round(say * target + (1 - say) * r.elo);
            p.sendMessage(Ui.line("Placements done! From your results and how you fight, you're placed at ", NamedTextColor.AQUA).append(Ui.tierTag(Elo.rank(r.elo))).append(Component.text(" in " + kit + ".", NamedTextColor.AQUA))); return; }
        // after placements: if your long-run Insight level is 3+ tiers away from your rank, results that move you towards it count 25% more
        if (ready && r.counted() > Elo.PLACEMENTS && r.insightGames >= 8) { double off = r.insight - Elo.RANKS.indexOf(Elo.rank(r.elo)); int change = r.elo - before;
            if (off >= 3 && change > 0 || off <= -3 && change < 0) r.elo = Math.max(Elo.FLOOR, before + (int) Math.round(change * 1.25)); }
    }
    private final Map<UUID, List<Runnable>> waiting = new HashMap<>();
    private boolean fighting(Player p) { Session s = session(p); return s != null && !s.over(); }
    private void afterGame(Player p, RankShow show, String kit, int from, int to) {
        Runnable r = () -> { if (!p.isOnline()) return; if (show != null) show.play(this, p, null); Ui.eloCount(this, p, kit, from, to, show != null ? RankShow.LENGTH + 8 : 0); };
        getServer().getScheduler().runTaskLater(this, () -> { if (!p.isOnline()) return; if (fighting(p)) waiting.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>()).add(r); else r.run(); }, 62);
    }
    private void showWaiting(Player p) {
        List<Runnable> list = waiting.remove(p.getUniqueId()); if (list == null) return;
        getServer().getScheduler().runTaskLater(this, () -> { if (!p.isOnline()) return; if (fighting(p)) { waiting.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>()).addAll(list); return; } long d = 0; for (Runnable r : list) { getServer().getScheduler().runTaskLater(this, r, d); d += RankShow.LENGTH + 60; } }, 20);
    }
    private static String standing(Profiles.Rating r) { return r.counted() < Elo.PLACEMENTS ? "Placement " + r.played() + " of " + Elo.PLACEMENTS : Elo.rank(r.elo); }
    void leave(Player p) {
        requests.remove(p.getUniqueId()); boolean queued = queue.leave(p.getUniqueId()); Session s = session(p);
        if (s == null) { Match w = watching(p); if (w != null) w.removeWatcher(p); } // a spectator leaving (even by logging off) is announced
        if (s != null) s.left(p); else if (p.isOnline() && p.getGameMode() == GameMode.SPECTATOR) toLobby(p); else if (queued) p.sendMessage(Ui.line("Left the queue.", NamedTextColor.YELLOW)); 
    }

    /** A big message on everyone's screen, in chat too. &-colour codes work. Short messages are the title itself. */
    void announce(String from, String text) {
        Component msg = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(text).colorIfAbsent(NamedTextColor.YELLOW);
        boolean small = text.replaceAll("&[0-9a-fk-or]", "").length() <= 24;
        Component title = small ? msg.decorate(net.kyori.adventure.text.format.TextDecoration.BOLD) : Component.text("ANNOUNCEMENT", NamedTextColor.GOLD, net.kyori.adventure.text.format.TextDecoration.BOLD);
        Component sub = small ? Component.text("Announcement from " + from, NamedTextColor.GRAY) : msg;
        Component bar = Component.text("                                        ", NamedTextColor.GOLD, net.kyori.adventure.text.format.TextDecoration.STRIKETHROUGH);
        for (Player p : Bukkit.getOnlinePlayers()) {
            Ui.title(p, title, sub, 10, 100, 20);
            p.sendMessage(bar); p.sendMessage(Component.text("  ANNOUNCEMENT ", NamedTextColor.GOLD, net.kyori.adventure.text.format.TextDecoration.BOLD).append(Component.text("from " + from, NamedTextColor.GRAY))); p.sendMessage(Component.text("  ").append(msg)); p.sendMessage(bar);
            p.playSound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f); p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.5f);
        }
        getLogger().info("Announcement from " + from + ": " + text);
    }

    /* ---------- commands ---------- */
    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] a) {
        switch (command.getName()) {
            case "tier" -> { tierCommand(sender, a); return true; }
            case "register", "login", "changepassword" -> { if (sender instanceof Player p) auth.command(p, command.getName(), a); return true; }
            case "unregister" -> { if (a.length < 1) return false; sender.sendMessage(auth.unregister(a[0]) ? Ui.line(a[0] + " can register again.", NamedTextColor.GREEN) : Ui.bad("No account called " + a[0] + ".")); return true; }
            case "announcement" -> { if (a.length == 0) return false; announce(sender instanceof Player p ? auth.realName(p) : "Server", String.join(" ", a)); return true; }
            case "staffcode" -> { sender.sendMessage(auth.enabled() ? Ui.line("Staff code: " + auth.staffCode() + "  (staff use /register <password> <password> " + auth.staffCode() + ")", NamedTextColor.GOLD) : Ui.bad("Only used on the cracked server.")); return true; }
            case "ranks", "rankup" -> { if (sender instanceof Player p) Guide.show(this, p, a.length == 0 ? null : Kits.find(String.join("", a))); return true; }
            case "tiertest" -> { if (!(sender instanceof Player p)) return true; if (a.length < 2) { Guide.tests(this, p); if (Guide.tester(this, p)) p.sendMessage(Ui.line("Testers: /tiertest <player> <kit> [eval|high] starts a test in the right bracket.", NamedTextColor.GRAY)); return true; } tierTest(p, a); return true; }
            case "scan", "freeze", "jail", "unjail", "alerts" -> {
                if (!AntiCheat.staff(this, sender)) { sender.sendMessage(Ui.bad("That's for Staff and above.")); return true; }
                if (command.getName().equals("alerts")) { if (sender instanceof Player p) p.sendMessage(Ui.line(ac.toggleAlerts(p) ? "Anticheat alerts on." : "Anticheat alerts off.", NamedTextColor.YELLOW)); return true; }
                if (a.length == 0) return false;
                Player t = null; for (Player o : Bukkit.getOnlinePlayers()) if (o.getName().equalsIgnoreCase(a[0]) || auth.realName(o).equalsIgnoreCase(a[0])) t = o;
                if (t == null) { sender.sendMessage(Ui.bad(a[0] + " isn't online.")); return true; }
                switch (command.getName()) {
                    case "scan" -> ac.scan(sender, t);
                    case "freeze" -> ac.freeze(sender, t);
                    case "unjail" -> ac.unjail(sender, t);
                    default -> { long ms = a.length > 1 ? AntiCheat.duration(a[1]) : -1; if (ms == 0) { sender.sendMessage(Ui.bad("Time like 30m, 2h, 1d or perm.")); return true; }
                        ac.jail(sender, t, ms, a.length > 2 ? String.join(" ", Arrays.copyOfRange(a, 2, a.length)) : ""); }
                }
                return true; }
            case "resetranks" -> { // admins: wipe ranked Elo (all players or one, one gamemode or all), after a backup
                if (!sender.hasPermission("tiernation.admin")) { sender.sendMessage(Ui.bad("Only admins can do that.")); return true; }
                if (a.length < 1) { sender.sendMessage(Ui.bad("/resetranks <player|all> [gamemode] confirm")); return true; }
                boolean all = a[0].equalsIgnoreCase("all"), confirm = a[a.length - 1].equalsIgnoreCase("confirm"); String kit = a.length > (confirm ? 2 : 1) ? Kits.find(String.join("", Arrays.copyOfRange(a, 1, a.length - (confirm ? 1 : 0)))) : null;
                if (a.length > (confirm ? 2 : 1) && kit == null) return kitHelp(sender);
                UUID one = all ? null : Optional.ofNullable(Bukkit.getPlayerExact(a[0])).map(Player::getUniqueId).orElse(profiles.find(a[0]));
                if (!all && one == null) { sender.sendMessage(Ui.bad("No player called " + a[0] + ".")); return true; }
                String what = (all ? "EVERYONE's" : a[0] + "'s") + " ranked Elo, wins and losses in " + (kit == null ? "every gamemode" : kit);
                if (!confirm) { sender.sendMessage(Ui.line("This resets " + what + ". Insight skill data is kept. A backup is made first. Add \"confirm\" to do it.", NamedTextColor.YELLOW)); return true; }
                try { java.nio.file.Path f = getDataFolder().toPath().resolve("players.json"); if (java.nio.file.Files.exists(f)) java.nio.file.Files.copy(f, getDataFolder().toPath().resolve("players-before-reset-" + System.currentTimeMillis() + ".json")); } catch (java.io.IOException e) { sender.sendMessage(Ui.bad("Backup failed, nothing was reset: " + e.getMessage())); return true; }
                int n = profiles.resetRatings(one, kit); save(true);
                for (Player o : Bukkit.getOnlinePlayers()) tag(o);
                sender.sendMessage(Ui.line("Reset " + what + " (" + n + " ratings). Backup saved in the plugin folder.", NamedTextColor.GREEN)); getLogger().info(sender.getName() + " reset " + what);
                return true; }
            case "setrank" -> {
                if (a.length < 3) return false;
                String who = a[0], to = a[a.length - 1].toUpperCase(Locale.ROOT), kit = Kits.find(String.join("", Arrays.copyOfRange(a, 1, a.length - 1)));
                if (kit == null) return kitHelp(sender);
                Player on = Bukkit.getPlayerExact(who); UUID id = on != null ? on.getUniqueId() : profiles.find(who);
                if (id == null) { sender.sendMessage(Ui.bad(who + " hasn't played here yet.")); return true; }
                String name = on != null ? auth.realName(on) : profiles.of(id, null).name;
                if (to.equals("WEBSITE")) { var e = on != null ? tiers(on) : feed.named(name); to = e == null ? null : e.tiers().get(kit); if (to == null) { sender.sendMessage(Ui.bad(name + " has no " + kit + " tier on the website.")); return true; } }
                if (!Elo.RANKS.contains(to)) { sender.sendMessage(Ui.bad("Tier must be one of " + String.join(", ", Elo.RANKS) + " or website.")); return true; }
                var r = profiles.rating(id, name, kit, null); r.elo = to.equals("LT5") ? Elo.BOTTOM : Elo.floor(to) + 20; r.placed = true; r.staffTier = to; profiles.touch(); save(false);
                if (on != null) { tag(on); on.sendMessage(Ui.line("Your ranked " + kit + " rank is now " + to + " (" + r.elo + " Elo).", NamedTextColor.GREEN)); }
                sender.sendMessage(Ui.line(name + "'s ranked " + kit + " rank is now " + to + " (" + r.elo + " Elo, placements done).", NamedTextColor.GREEN)); return true; }
            case "topbar" -> {
                if (!AntiCheat.staff(this, sender)) { sender.sendMessage(Ui.bad("That's for Staff and above.")); return true; }
                String text = a.length == 0 || a[0].equalsIgnoreCase("off") ? "" : String.join(" ", a);
                getConfig().set("topbar", text); saveConfig(); topBar();
                sender.sendMessage(Ui.line(text.isEmpty() ? "Top bar removed." : "Top bar set.", NamedTextColor.GREEN)); return true; }
            case "tiertag" -> { if (!(sender instanceof Player p)) return true; var s = settings(p);
                if (a.length == 0 || a[0].equalsIgnoreCase("auto") || a[0].equalsIgnoreCase("best")) { s.tagKit = null; profiles.touch(); tag(p); p.sendMessage(Ui.line("Your tag shows your best tier.", NamedTextColor.GREEN)); return true; }
                String kit = Kits.find(String.join("", a)); if (kit == null) return kitHelp(sender);
                if (!shownTiers(p).containsKey(kit)) { p.sendMessage(Ui.bad("You don't have a " + kit + " tier yet (website or ranked).")); return true; }
                s.tagKit = kit; profiles.touch(); tag(p); p.sendMessage(Ui.line("Your tag now shows your " + kit + " tier: " + shownTiers(p).get(kit) + ". /tiertag auto to show your best.", NamedTextColor.GREEN)); return true; }
            case "skin" -> { if (sender instanceof Player p) skins.command(p, a); return true; }
            case "nick" -> { if (sender instanceof Player p) nicks.command(p, a); return true; }
            case "role" -> { roleCommand(sender, a); return true; }
            case "leaderboards" -> { if (sender instanceof Player p && session(p) == null) Ui.top(this, p); return true; }
            case "top" -> { if (a.length == 0 && sender instanceof Player pl && session(pl) instanceof Ffa f && f.crystal()) { f.top(pl); return true; } String kit = a.length == 0 ? "Sword" : Kits.find(String.join("", a)); if (kit == null) return kitHelp(sender); sender.sendMessage(Ui.line("Top " + kit, NamedTextColor.GOLD)); int n = 0; for (var pr : profiles.top(kit, 10)) { var r = pr.ratings.get(kit); sender.sendMessage(Component.text(++n + ". " + pr.name + "  " + r.elo + "  " + Elo.rank(r.elo) + "  " + r.wins + "W " + r.losses + "L", NamedTextColor.GRAY)); } if (n == 0) sender.sendMessage(Component.text("Nobody has played ranked " + kit + " yet.", NamedTextColor.GRAY)); return true; }
            default -> {}
        }
        if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
        switch (command.getName()) {
            case "play" -> { if (a.length == 0) { if (session(p) == null) Ui.play(this, p); else p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); } else { boolean casual = a[a.length - 1].equalsIgnoreCase("casual"); String kit = Kits.find(String.join("", casual ? Arrays.copyOf(a, a.length - 1) : a)); if (kit == null) return kitHelp(p); join(p, kit, !casual); } }
            case "train" -> { if (session(p) != null) { p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); break; }
                if (a.length == 0) { Ui.train(this, p); break; } // /train <drill> [easy|medium|hard]
                String want = a[0].toLowerCase(Locale.ROOT).replace("_", ""); Training.Mode mode = Arrays.stream(Training.Mode.values()).filter(x -> x.name().toLowerCase(Locale.ROOT).replace("_", "").equals(want) || x.title.toLowerCase(Locale.ROOT).replace(" ", "").equals(want)).findFirst().orElse(null);
                if (mode == null) { p.sendMessage(Ui.bad("Drills: " + String.join(", ", Arrays.stream(Training.Mode.values()).map(x -> x.name().toLowerCase(Locale.ROOT)).toList()))); break; }
                int lv = a.length > 1 ? Math.max(0, List.of("easy", "medium", "hard").indexOf(a[1].toLowerCase(Locale.ROOT))) : 0; train(p, mode, lv); }
            case "ffa" -> { if (a.length == 0) { if (!busy(p)) Ui.ffa(this, p); } else { String kit = Kits.find(String.join("", a)); if (kit == null || !Ffa.ARENAS.contains(kit)) p.sendMessage(Ui.bad("FFA has " + String.join(", ", Ffa.KITS) + ".")); else ffa(p, kit); } }
            case "bot" -> { if (a.length == 0) { if (!busy(p)) Ui.bot(this, p, 3); break; } int level = Math.max(0, List.of(Bot.LEVELS).stream().map(x -> x.toLowerCase(Locale.ROOT)).toList().indexOf(a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "easy")); String kit = Kits.find(a[0]); if (kit == null || !Ffa.KITS.contains(kit)) p.sendMessage(Ui.bad("/bot <sword|axe|mace|spear_mace> [easy|medium|hard|expert|hacker]")); else bot(p, kit, level, 3); }
            case "kits" -> { if (!busy(p)) editor.list(p); }
            case "trims" -> { if (!busy(p)) editor.trims(p, 0, null); }
            case "leave" -> { noRequeue(p); leave(p); }
            case "friend" -> social.friendCommand(p, a);
            case "party" -> social.partyCommand(p, a);
            case "pc" -> social.chat(p, String.join(" ", a));
            case "mute" -> { if (!staffUp(p)) { p.sendMessage(Ui.bad("Only staff can do that.")); break; } Player t = a.length == 0 ? null : Bukkit.getPlayerExact(a[0]); if (t == null) { p.sendMessage(Ui.bad("/mute <player> [minutes]  (no minutes: the next automute step)")); break; }
                Long ms = null; if (a.length > 1) try { ms = Long.parseLong(a[1]) * 60_000L; } catch (NumberFormatException ignored) {} chat.mute(t, "Muted by " + auth.realName(p), ms); p.sendMessage(Ui.line(t.getName() + " is muted.", NamedTextColor.GREEN)); }
            case "unmute" -> { if (!staffUp(p)) { p.sendMessage(Ui.bad("Only staff can do that.")); break; } Player t = a.length == 0 ? null : Bukkit.getPlayerExact(a[0]); if (t == null) { p.sendMessage(Ui.bad("/unmute <player>")); break; } chat.unmute(t); t.sendMessage(Ui.line("You've been unmuted.", NamedTextColor.GREEN)); p.sendMessage(Ui.line(t.getName() + " is unmuted.", NamedTextColor.GREEN)); }
            case "msg" -> { if (a.length < 2) p.sendMessage(Ui.bad("/msg <player> <message>")); else social.message(p, a[0], String.join(" ", Arrays.copyOfRange(a, 1, a.length))); }
            case "r" -> social.reply(p, String.join(" ", a));
            case "qq", "quickqueue" -> quickQueue(p);
            case "customkit" -> customKits.command(p, a);
            case "spawn" -> { noRequeue(p); if (session(p) != null) { leave(p); if (session(p) != null) toLobby(p); } else if (queue.entry(p.getUniqueId()) != null) p.teleport(arenas.lobby()); else toLobby(p); p.sendMessage(Ui.line("Sent to spawn.", NamedTextColor.GREEN)); }
            case "settings" -> { if (session(p) == null) Ui.settings(this, p); else p.sendMessage(Ui.bad("Change settings in spawn.")); }
            case "animation" -> {
                RankShow s = switch (a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT)) { case "placed" -> new RankShow(RankShow.Kind.PLACED, "LT5", "MT4", 1000, 1248); case "rankup" -> new RankShow(RankShow.Kind.RANK_UP, "HT4", "LT3", 1334, 1351); case "demoted" -> new RankShow(RankShow.Kind.DEMOTED, "HT4", "MT4", 1283, 1271); default -> null; };
                if (s == null) p.sendMessage(Ui.bad("/animation <placed|rankup|demoted>")); else if (session(p) != null) p.sendMessage(Ui.bad("Try it in spawn.")); else s.play(this, p, null);
            }
            case "restart" -> { if (!p.hasPermission("tiernation.admin")) p.sendMessage(Ui.bad("Only admins can do that.")); else restart(); }
            case "fly" -> { if (!canFly(p)) { p.sendMessage(Ui.bad("/fly is for VIP, VIP+, Media and Staff and above.")); break; } if (session(p) != null) { p.sendMessage(Ui.bad("You can only fly in spawn.")); break; } var s = settings(p); s.fly = !s.fly; profiles.touch(); applySettings(p); if (s.fly) p.setFlying(true); p.sendMessage(Ui.line(s.fly ? "Flying on. /fly again to stop." : "Flying off.", s.fly ? NamedTextColor.GREEN : NamedTextColor.YELLOW)); }
            case "usage" -> { p.sendMessage(Ui.line(usage(), NamedTextColor.AQUA)); p.sendMessage(Ui.line(doctor.report(), NamedTextColor.AQUA)); }
            case "spawnitems" -> toggleToys(p);
            case "surface" -> { if (session(p) instanceof Ffa f) f.top(p); else p.sendMessage(Ui.bad("/surface is for Crystal FFA.")); }
            case "pack" -> { if (pack == null || !pack.enabled()) p.sendMessage(Ui.bad("The badge pack is off.")); else { pack.send(p); p.sendMessage(Ui.line("Sent the TiersHQ badge pack: press Yes on the prompt.", NamedTextColor.GREEN)); } }
            case "credits" -> { p.sendMessage(Ui.line(SpawnData.CREDIT, NamedTextColor.GOLD)); p.sendMessage(Ui.line("Castle Court arena by mcpvp.club \u2764", NamedTextColor.GOLD)); p.sendMessage(Ui.line("HQ Stadium arena by PvPHQ \u2764 thanks noot noot", NamedTextColor.GOLD)); p.sendMessage(Ui.line("TiersHQ plugin and bot: made for TiersHQ", NamedTextColor.GRAY)); }
            case "ping" -> { Player who = a.length > 0 ? Bukkit.getPlayerExact(a[0]) : p; if (who == null) p.sendMessage(Ui.bad("Nobody online called " + a[0] + ".")); else doctor.show(p, who); }
            case "duel" -> duel(p, a);
            case "accept" -> accept(p, a);
            case "insight" -> { if (a.length > 0 && a[0].equalsIgnoreCase("accuracy")) { if (!staffUp(p)) { p.sendMessage(Ui.bad("That's for Staff and above.")); break; } insight.accuracy(p, a.length > 1 ? Kits.find(String.join("", Arrays.copyOfRange(a, 1, a.length))) : null); break; } Player t = a.length == 0 ? p : Bukkit.getPlayerExact(a[0]); if (t == null) { p.sendMessage(Ui.bad("That player isn't online.")); break; } String k = a.length > 1 ? Kits.find(String.join("", Arrays.copyOfRange(a, 1, a.length))) : null; insight.show(p, t, k); }
            case "stats" -> { Player t = a.length == 0 ? p : Bukkit.getPlayerExact(a[0]); if (t == null) { p.sendMessage(Ui.bad("That player isn't online.")); break; } p.sendMessage(Ui.line("", NamedTextColor.WHITE).append(badge(t)).append(Component.text(t.getName(), NamedTextColor.GOLD))); int shown = 0; for (String k : Kits.MODES.keySet()) { var r = rating(t, k); if (r.played() == 0) continue; shown++; p.sendMessage(Component.text(k + ": " + r.elo + " " + Elo.rank(r.elo) + ", " + r.wins + "W " + r.losses + "L", NamedTextColor.GRAY)); } if (shown == 0) p.sendMessage(Component.text("No ranked matches yet.", NamedTextColor.GRAY)); }
            case "matchinv" -> { if (sender instanceof Player viewer && a.length > 0) matchInv(viewer, a[0]); return true; }
            case "spectate" -> {
                if (a.length > 0 && a[0].equalsIgnoreCase("inv")) { Match wm = watching(p); Player t = wm == null ? null : wm.povOf(p); if (t == null && wm != null && a.length > 1) { Player o = Bukkit.getPlayerExact(a[1]); if (o != null && session(o) == wm) t = o; }
                    if (t == null) p.sendMessage(Ui.bad("Watch someone's screen first: /spectate <player>")); else if (wm.pov.containsKey(p.getUniqueId())) p.sendMessage(Ui.line("Press E: your inventory is a live copy of theirs.", NamedTextColor.GRAY)); else p.openInventory(t.getInventory()); return true; }
                if (a.length == 0) { if (session(p) != null) p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); else Ui.spectate(this, p); return true; }
                boolean free = a.length > 1 && a[1].equalsIgnoreCase("free");
                Player t = Bukkit.getPlayerExact(a[0]); Match was = watching(p);
                if (was != null && t != null && session(t) == was) { if (free) { UUID ot = was.pov.remove(p.getUniqueId()); if (ot != null) Match.unwatch(this, p, ot, true); } else { was.watchScreen(p, t); p.sendMessage(spectateHelp(t)); } return true; }
                if (session(p) != null) p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); else if (t == null || !(session(t) instanceof Match)) p.sendMessage(Ui.bad("That player isn't in a match.")); else if (!p.hasPermission("tiernation.admin") && !((Match) session(t)).open(this)) p.sendMessage(Ui.bad("One of those players turned spectators off.")); else { if (was != null) { was.removeWatcher(p); UUID ot = was.pov.remove(p.getUniqueId()); if (ot != null) Match.unwatch(this, p, ot, false); } Match m = (Match) session(t); queue.leave(p.getUniqueId()); fresh(p, GameMode.SPECTATOR); p.teleport(t.getLocation()); m.addWatcher(p); p.sendMessage(Ui.line("Spectating " + m.watchInfo().get(1)[0] + " vs " + m.watchInfo().get(2)[0] + " (" + m.kit() + ", first to " + m.watchInfo().get(3)[1] + "). /leave to go back.", NamedTextColor.GREEN)); if (free) p.sendMessage(Ui.line("Free camera. Click a player to see their screen.", NamedTextColor.GRAY)); else { m.watchScreen(p, t); p.sendMessage(spectateHelp(t)); } } }
            case "tnkit" -> kitCommand(p, a);
            default -> { return false; }
        }
        return true;
    }
    private boolean kitHelp(CommandSender s) { s.sendMessage(Ui.bad("Kits: " + String.join(", ", Kits.MODES.keySet()))); return true; }
    /** /duel, /duel name, or /duel name kit [first to] */
    private void duel(Player p, String[] a) {
        if (session(p) != null) { p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); return; }
        if (a.length == 0) { Ui.duelPlayers(this, p); return; }
        Player t = Bukkit.getPlayerExact(a[0]); if (t == null || t.equals(p)) { p.sendMessage(Ui.bad("That player isn't online.")); return; }
        if (a.length == 1) { Ui.duelKit(this, p, t); return; }
        boolean number = a.length > 2 && a[a.length - 1].matches("\\d{1,3}"); int rounds = number ? Math.clamp(Integer.parseInt(a[a.length - 1]), 1, 100) : 3;
        String kit = Kits.find(String.join("", Arrays.copyOfRange(a, 1, a.length - (number ? 1 : 0)))); if (kit == null) { kitHelp(p); return; }
        if (number) sendDuel(p, t, kit, null, rounds); else Ui.duelSetup(this, p, t, kit, null, 3);
    }
    /** A tester starts a tier test: a duel in the gamemode's bracket from the Discord. */
    private void tierTest(Player p, String[] a) {
        if (!Guide.tester(this, p)) { p.sendMessage(Ui.bad("Only testers and staff can start tier tests.")); return; }
        Player t = Bukkit.getPlayerExact(a[0]); boolean high = a.length > 2 && a[a.length - 1].equalsIgnoreCase("high"), eval = a.length > 2 && a[a.length - 1].equalsIgnoreCase("eval");
        String kit = Kits.find(String.join("", Arrays.copyOfRange(a, 1, a.length - (high || eval ? 1 : 0))));
        if (t == null || t.equals(p)) { p.sendMessage(Ui.bad("That player isn't online.")); return; } if (kit == null) { kitHelp(p); return; }
        if (session(p) != null || session(t) != null) { p.sendMessage(Ui.bad("One of you is already busy.")); return; }
        Guide.Bracket b = Guide.bracket(kit); int rounds = high ? b.high() : b.eval(); String label = (high ? "High Tier bracket" : "eval bracket") + ", FT" + rounds;
        requests.put(t.getUniqueId(), new Request(p.getUniqueId(), kit, System.currentTimeMillis() + 120_000, null, rounds, true, new Match.Test(t.getUniqueId(), !high && b.ft3(), label)));
        p.sendMessage(Ui.line("Tier test sent to " + t.getName() + ": " + kit + ", " + label + ".", NamedTextColor.GOLD)); t.playSound(t, Sound.UI_TOAST_IN, 1, 1);
        t.sendMessage(Ui.line(p.getName() + " wants to tier test you in " + kit + " (" + label + (b.ft3() && !high ? ", FT3 once you win a round" : "") + "). ", NamedTextColor.GOLD).append(Component.text("[Accept]", NamedTextColor.GREEN).clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/accept"))));
    }
    void sendDuel(Player p, Player t, String kit, ArenaShape.Theme map, int rounds) {
        if (!t.isOnline()) { p.sendMessage(Ui.bad("That player left.")); return; } if (session(p) != null || session(t) != null) { p.sendMessage(Ui.bad("One of you is already busy.")); return; }
        if (!settings(t).duels) { p.sendMessage(Ui.bad(t.getName() + " has duel requests turned off.")); return; }
        requests.put(t.getUniqueId(), new Request(p.getUniqueId(), kit, System.currentTimeMillis() + 60_000, map, rounds, Ui.duelResets(p), null)); String what = kit + ", " + (map == null ? "random map" : map.title) + ", first to " + rounds + (Ui.duelResets(p) ? "" : ", no wind charge resets");
        p.sendMessage(Ui.line("Duel sent to " + t.getName() + ": " + what, NamedTextColor.GREEN)); t.playSound(t, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1, 1);
        t.sendMessage(Ui.line(p.getName() + " wants to duel: " + what + ". ", NamedTextColor.GOLD).append(Component.text("[Accept]", NamedTextColor.GREEN).clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/accept"))));
    }
    private void accept(Player p, String[] a) {
        Request r = requests.remove(p.getUniqueId()); Player from = r == null || r.until < System.currentTimeMillis() ? null : Bukkit.getPlayer(r.from);
        if (from == null) { p.sendMessage(Ui.bad("No open duel request.")); return; }
        if (session(p) != null || session(from) != null) { p.sendMessage(Ui.bad("One of you is already busy.")); return; }
        if (!start(from, p, r.kit, r.test != null, r.map, r.rounds, r.resets, r.test)) /* tier tests count for Elo */ p.sendMessage(Ui.bad("All arenas are busy. Try again in a moment."));
    }
    private void kitCommand(Player p, String[] a) {
        String kit = a.length < 2 ? null : Kits.find(String.join("", Arrays.copyOfRange(a, 1, a.length)));
        if (kit == null) { p.sendMessage(Ui.bad("/tnkit <load|save|reset> <kit>")); return; }
        try { switch (a[0].toLowerCase(Locale.ROOT)) {
            case "load" -> { if (session(p) != null) { p.sendMessage(Ui.bad("Leave your match first.")); return; } p.setGameMode(GameMode.CREATIVE); kits.giveOriginal(p, kit); p.sendMessage(Ui.line("Change your inventory, then /tnkit save " + Kits.id(kit), NamedTextColor.GREEN)); }
            case "save" -> { if (session(p) != null) { p.sendMessage(Ui.bad("Leave your match first.")); return; } kits.save(kit, p); p.sendMessage(Ui.line(kit + " kit saved.", NamedTextColor.GREEN)); toLobby(p); }
            case "reset" -> { kits.reset(kit); p.sendMessage(Ui.line(kit + " kit is back to default.", NamedTextColor.GREEN)); }
            default -> p.sendMessage(Ui.bad("/tnkit <load|save|reset> <kit>"));
        } } catch (java.io.IOException e) { p.sendMessage(Ui.bad("Could not save the kit. Check the console.")); getLogger().log(java.util.logging.Level.WARNING, "Saving kit failed", e); }
    }
    /** /role <player> <rank> adds a rank (players can have several), /role <player> remove <rank> takes one away, /role <player> none clears them all. */
    void roleCommand(CommandSender s, String[] a) {
        String ranks = String.join("|", Arrays.stream(Role.values()).map(Role::id).toList());
        boolean remove = a.length >= 3 && a[1].equalsIgnoreCase("remove"), add = a.length >= 3 && a[1].equalsIgnoreCase("add");
        Role r = a.length < 2 ? null : Role.of(remove || add ? a[2] : a[1]); boolean none = a.length > 1 && a[1].equalsIgnoreCase("none"); Player t = a.length == 0 ? null : Bukkit.getPlayerExact(a[0]);
        if (a.length < 2 || r == null && !none) { s.sendMessage(Ui.bad("/role <player> <" + ranks + "> to add, /role <player> remove <rank>, /role <player> none")); return; }
        UUID id = t != null ? t.getUniqueId() : profiles.find(a[0]); if (id == null) { s.sendMessage(Ui.bad(a[0] + " has never joined this server.")); return; }
        var pr = profiles.of(id, null); List<Role> now = new ArrayList<>(Profiles.roles(pr));
        if (none) now.clear(); else if (remove) now.remove(r); else if (!now.contains(r)) now.add(r);
        Profiles.setRoles(pr, now); profiles.touch(); save(false);
        if (t != null) { tag(t); editor.strip(t); if (r != null && !remove) t.sendMessage(Ui.line("You now have the rank ", NamedTextColor.GREEN).append(r.badge())); }
        Component list = Component.empty(); for (Role x : Profiles.roles(pr)) list = list.append(Component.text(" ")).append(x.badge());
        s.sendMessage(Ui.line(pr.name + "'s ranks:", NamedTextColor.GREEN).append(Profiles.roles(pr).isEmpty() ? Component.text(" none", NamedTextColor.GRAY) : list));
    }
    private void tierCommand(CommandSender s, String[] a) {
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT); var list = profiles.allowed();
        switch (sub) {
            case "allow" -> {
                if (a.length < 2) { s.sendMessage(Ui.bad("/tier allow <player>")); return; }
                Player on = Bukkit.getPlayerExact(a[1]); var site = feed.named(a[1]);
                UUID id = on != null ? on.getUniqueId() : site == null ? null : site.uuids().stream().filter(u -> u.version() == 4).findFirst().orElse(null);
                if (id == null) { s.sendMessage(Ui.bad(a[1] + " isn't online or linked on the website with a paid account.")); return; }
                list.put(id, on != null ? on.getName() : site.name()); profiles.touch(); save(false); if (on != null) tag(on);
                s.sendMessage(Ui.line(list.get(id) + " now shows their website tier." + (feed.get(id) == null ? " They aren't linked on the website yet, so nothing shows until they are." : ""), NamedTextColor.GREEN));
            }
            case "remove" -> {
                UUID id = a.length < 2 ? null : list.entrySet().stream().filter(e -> e.getValue().equalsIgnoreCase(a[1])).map(Map.Entry::getKey).findFirst().orElse(null);
                if (id == null) { s.sendMessage(Ui.bad("That name isn't on the list.")); return; }
                String name = list.remove(id); profiles.touch(); save(false); Player on = Bukkit.getPlayer(id); if (on != null) tag(on); s.sendMessage(Ui.line(name + " removed.", NamedTextColor.YELLOW));
            }
            case "show" -> { String how = a.length < 2 ? "" : a[1].toLowerCase(Locale.ROOT); if (!how.equals("everyone") && !how.equals("list")) { s.sendMessage(Ui.bad("/tier show <everyone|list>. Now: " + (everyone() ? "everyone" : "list"))); return; } getConfig().set("tiers.show", how); saveConfig(); Bukkit.getOnlinePlayers().forEach(this::tag); s.sendMessage(Ui.line(how.equals("everyone") ? "Everyone linked on the website shows their tier." : "Only players on the /tier list show their tier.", NamedTextColor.GREEN)); }
            case "list" -> s.sendMessage(Ui.line(list.isEmpty() ? "Nobody yet. /tier allow <player>" : String.join(", ", list.values()), NamedTextColor.GOLD));
            case "reload" -> { s.sendMessage(Ui.line("Checking the website...", NamedTextColor.GRAY)); getServer().getScheduler().runTaskAsynchronously(this, () -> { boolean ok = feed.refresh(); getServer().getScheduler().runTask(this, () -> { Bukkit.getOnlinePlayers().forEach(this::tag); s.sendMessage(ok ? Ui.line(feed.size() + " players loaded.", NamedTextColor.GREEN) : Ui.bad("Website problem: " + feed.problem + ". Keeping the last tiers.")); }); }); }
            default -> s.sendMessage(Ui.bad("/tier <show|allow|remove|list|reload>"));
        }
    }
    /** Tab completes every command: press Tab for the next word. */
    @Override public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        List<String> kits = new ArrayList<>(Kits.MODES.keySet().stream().map(Kits::id).toList()), ffa = Ffa.ARENAS.stream().map(Kits::id).toList();
        List<String> mine = new ArrayList<>(); if (s instanceof Player p) { for (String id : customKits.ids(p)) mine.add(id.replace(' ', '_')); }
        List<String> duelKits = new ArrayList<>(kits); duelKits.addAll(mine);
        String first = a.length > 1 ? a[0].toLowerCase(Locale.ROOT) : ""; int n = a.length;
        List<String> roles = java.util.stream.Stream.concat(Arrays.stream(Role.values()).map(Role::id), java.util.stream.Stream.of("none")).toList();
        List<String> all = switch (c.getName()) {
            case "play" -> n == 1 ? kits : List.of("casual");
            case "top", "ranks" -> n == 1 ? kits : List.of();
            case "duel" -> n == 1 ? null : n == 2 ? duelKits : List.of("1", "3", "5", "10", "25", "50", "100");
            case "tnkit" -> n == 1 ? List.of("load", "save", "reset") : kits;
            case "tier" -> n == 1 ? List.of("show", "allow", "remove", "list", "reload") : first.equals("show") ? List.of("everyone", "list") : first.equals("remove") ? List.copyOf(profiles.allowed().values()) : null;
            case "animation" -> List.of("placed", "rankup", "demoted");
            case "role" -> n == 1 ? null : n == 2 ? java.util.stream.Stream.concat(roles.stream(), java.util.stream.Stream.of("remove", "none")).toList() : n == 3 && a[1].equalsIgnoreCase("remove") ? roles : List.of();
            case "ffa" -> ffa;
            case "bot" -> n == 1 ? ffa : List.of("easy", "medium", "hard", "expert", "hacker");
            case "stats", "spectate", "scan", "freeze", "unjail", "skin", "stats2" -> n == 1 ? null : List.of();
            case "jail" -> n == 1 ? null : n == 2 ? List.of("10m", "30m", "1h", "2h", "1d", "7d", "perm") : List.of("cheating", "toxicity", "evading", "testing");
            case "setrank" -> n == 1 ? null : n == 2 ? kits : n == 3 ? java.util.stream.Stream.concat(Elo.RANKS.stream(), java.util.stream.Stream.of("website")).toList() : List.of();
            case "tiertag" -> n == 1 ? java.util.stream.Stream.concat(java.util.stream.Stream.of("auto"), kits.stream()).toList() : List.of();
            case "nick" -> n == 1 ? List.of("off", "reset") : List.of();
            case "msg" -> n == 1 ? null : List.of();
            case "mute", "unmute" -> n == 1 ? null : List.of();
            case "insight" -> n == 1 ? java.util.stream.Stream.concat(java.util.stream.Stream.of("accuracy"), Bukkit.getOnlinePlayers().stream().map(Player::getName)).toList() : n == 2 ? kits : List.of();
            case "resetranks" -> n == 1 ? java.util.stream.Stream.concat(java.util.stream.Stream.of("all"), Bukkit.getOnlinePlayers().stream().map(Player::getName)).toList() : n == 2 ? java.util.stream.Stream.concat(kits.stream(), java.util.stream.Stream.of("confirm")).toList() : List.of("confirm");
            case "friend" -> n == 1 ? List.of("add", "accept", "deny", "remove", "list") : n == 2 ? first.equals("remove") && s instanceof Player p ? profiles.of(p.getUniqueId(), p.getName()).friends.stream().map(id -> profiles.of(id, null).name).toList() : first.equals("list") ? List.of() : null : List.of();
            case "party" -> n == 1 ? List.of("create", "invite", "join", "leave", "kick", "disband", "public", "private", "list", "leader", "split", "ffa", "duel", "chat")
                : n == 2 ? switch (first) { case "invite", "join", "kick", "leader", "duel" -> null; case "split", "ffa" -> duelKits; default -> List.of(); }
                : n == 3 && first.equals("duel") ? duelKits : List.of();
            case "customkit" -> n == 1 ? List.of("create", "edit", "save", "cancel", "delete", "list") : n == 2 && (first.equals("edit") || first.equals("delete")) && s instanceof Player p ? customKits.mine(p) : List.of();
            case "topbar" -> n == 1 ? List.of("off", "reset") : List.of();
            case "train" -> n == 1 ? Arrays.stream(Training.Mode.values()).map(x -> x.name().toLowerCase(Locale.ROOT)).toList() : n == 2 ? List.of("easy", "medium", "hard") : List.of();
            case "tiertest" -> n == 1 ? null : n == 2 ? kits : n == 3 ? List.of("eval", "high") : List.of();
            case "role2" -> List.of();
            default -> List.of();
        };
        return all == null ? null : all.stream().filter(x -> x.toLowerCase(Locale.ROOT).startsWith(a[a.length - 1].toLowerCase(Locale.ROOT))).toList();
    }
}
