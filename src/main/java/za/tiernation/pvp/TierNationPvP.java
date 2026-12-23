package za.tiernation.pvp;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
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
    record Request(UUID from, String kit, long until, ArenaShape.Theme map, int rounds) {}
    private final Map<UUID, String> requeue = new HashMap<>(); private final Map<UUID, RankShow> shows = new HashMap<>();
    final Matchmaker queue = new Matchmaker();
    Kits kits; Profiles profiles; TierFeed feed; ArenaWorld arenas; Lobby lobby;
    private final Map<UUID, Session> sessions = new HashMap<>(); private final Set<Session> running = new LinkedHashSet<>();
    private final Map<UUID, Request> requests = new HashMap<>(); private final Map<String, List<Long>> ratedPairs = new HashMap<>();
    private boolean waitingForArena;

    @Override public void onEnable() {
        saveDefaultConfig();
        try { profiles = new Profiles(getDataFolder().toPath().resolve("players.json")); }
        catch (Exception e) { getLogger().log(java.util.logging.Level.SEVERE, "players.json could not be read, so the plugin is stopping to protect it. players.json.bak is the copy before the last save.", e); getServer().getPluginManager().disablePlugin(this); return; }
        kits = new Kits(new java.io.File(getDataFolder(), "kits.yml"));
        feed = new TierFeed(getConfig().getString("website", "https://mctiernation.duckdns.org"), getDataFolder().toPath().resolve("tiers-cache.json")); feed.loadCache();
        arenas = new ArenaWorld(getConfig().getString("world", "tiernation_pvp"));
        kits.instantLunge = getConfig().getBoolean("combat.no-spear-cooldown", false); if (getConfig().getBoolean("combat.attribute-swapping", true)) allowSwapping();
        lobby = new Lobby(this); healthUnderNames();
        getServer().getPluginManager().registerEvents(new Events(this), this);
        var timer = getServer().getScheduler();
        timer.runTaskTimer(this, () -> { for (Session s : List.copyOf(running)) try { s.tick(); } catch (RuntimeException e) { getLogger().log(java.util.logging.Level.SEVERE, "A match or drill hit an error and was closed", e); crash(s); } }, 1, 1);
        timer.runTaskTimer(this, this::matchmake, 20, 20); timer.runTaskTimer(this, lobby::tick, 20, 4);
        timer.runTaskTimer(this, () -> save(false), 1200, 1200);
        long every = 20L * Math.max(15, getConfig().getInt("tier-refresh-seconds", 60));
        timer.runTaskTimerAsynchronously(this, () -> { if (feed.refresh()) timer.runTask(this, () -> Bukkit.getOnlinePlayers().forEach(this::tag)); }, 20, every);
        getLogger().info(Kits.MODES.size() + " kits ready: " + String.join(", ", Kits.MODES.keySet().stream().map(k -> k + " " + kits.count(k)).toList()));
        timer.runTaskTimer(this, () -> getLogger().info("Usage: " + usage()), 600, 6000);
        if (!rankedOpen()) getLogger().warning("This server is in offline mode, so ranked is off: anyone could join under another player's name.");
        Bukkit.getOnlinePlayers().forEach(this::toLobby);
    }
    @Override public void onDisable() { for (Session s : List.copyOf(running)) s.abort(); running.clear(); if (lobby != null) lobby.remove(); if (profiles != null) save(true); }
    private void save(boolean now) { Runnable r = profiles.save(); if (r == null) return; if (now) r.run(); else getServer().getScheduler().runTaskAsynchronously(this, r); }
    private void crash(Session s) { running.remove(s); s.abort(); for (Player p : Bukkit.getOnlinePlayers()) if (session(p) == s) { p.sendMessage(Ui.bad("Something went wrong and this was stopped. No rating changed.")); toLobby(p); } s.arena().release(); }

    /** Paper blocks lunge swaps, breach swaps and spear dashes by default. This is its own setting for allowing them, as in the normal game. */
    private void allowSwapping() {
        try {
            Object config = Class.forName("io.papermc.paper.configuration.GlobalConfiguration").getMethod("get").invoke(null), section = config.getClass().getField("unsupportedSettings").get(config);
            section.getClass().getField("updateEquipmentOnPlayerActions").setBoolean(section, false); getLogger().info("Attribute swapping is on: lunge swaps, breach swaps and spear dashes work.");
        } catch (ReflectiveOperationException e) { getLogger().warning("Could not turn on attribute swapping here. Set unsupported-settings.update-equipment-on-player-actions to false in config/paper-global.yml."); }
    }
    boolean rankedOpen() { return Bukkit.getOnlineMode() || getConfig().getBoolean("ranked.behind-online-mode-proxy", false); }
    Session session(Player p) { return sessions.get(p.getUniqueId()); }
    void ended(Session s) { running.remove(s); }

    /** Clean slate: health, food, effects, inventory and momentum. */
    static void fresh(Player p, GameMode mode) {
        p.closeInventory(); p.setGameMode(mode); p.getInventory().clear(); p.setItemOnCursor(null);
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        p.setHealth(p.getAttribute(Attribute.MAX_HEALTH).getValue()); p.setAbsorptionAmount(0); p.setFoodLevel(20); p.setSaturation(5); p.setExhaustion(0);
        p.setFireTicks(0); p.setFreezeTicks(0); p.setFallDistance(0); p.setVelocity(new org.bukkit.util.Vector()); p.setLevel(0); p.setExp(0); p.setArrowsInBody(0); p.setNoDamageTicks(0); p.setGliding(false);
        for (Material m : List.of(Material.ENDER_PEARL, Material.WIND_CHARGE, Material.SHIELD)) p.setCooldown(m, 0);
    }
    void toLobby(Player p) {
        sessions.remove(p.getUniqueId()); RankShow show = shows.remove(p.getUniqueId());
        if (!p.isOnline()) return;
        if (show != null) show.play(this, p);
        fresh(p, GameMode.ADVENTURE); p.teleport(arenas.lobby());
        p.getInventory().setItem(0, Ui.icon(Material.DIAMOND_SWORD, Component.text("Play", NamedTextColor.GOLD), "Ranked and casual 1v1s"));
        p.getInventory().setItem(1, Ui.icon(Material.NETHERITE_AXE, Component.text("Duel a player", NamedTextColor.RED), "Pick the gamemode, map and rounds"));
        p.getInventory().setItem(2, Ui.icon(Material.TARGET, Component.text("Training", NamedTextColor.GREEN), "Bots and drills"));
        p.getInventory().setItem(6, Ui.icon(Material.GOLD_INGOT, Component.text("Leaderboards", NamedTextColor.YELLOW), "Top 10 in every gamemode"));
        p.getInventory().setItem(8, Ui.icon(Material.COMPARATOR, Component.text("Settings", NamedTextColor.AQUA), "Duels, tags, sky, speed and more"));
        p.getInventory().setHeldItemSlot(0); tag(p); applySettings(p);
        String again = requeue.remove(p.getUniqueId()); if (again != null && settings(p).requeue) join(p, again, true);
    }

    Profiles.Settings settings(Player p) { return profiles.of(p.getUniqueId(), p.getName()).settings(); }
    void requeue(Player p, String kit) { requeue.put(p.getUniqueId(), kit); }
    void noRequeue(Player p) { requeue.remove(p.getUniqueId()); }
    void applySettings(Player p) {
        var s = settings(p); p.setPlayerTime(Ui.TIMES[Math.clamp(s.time, 0, 2)], false); p.setWalkSpeed(session(p) == null ? new float[]{0.2f, 0.35f, 0.5f}[Math.clamp(s.speed, 0, 2)] : 0.2f);
        for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(p)) { see(p, o); see(o, p); }
        tag(p);
    }
    /** Hiding only ever applies while both are in spawn, never in a match. */
    private void see(Player viewer, Player other) { if (session(viewer) == null && session(other) == null && !settings(viewer).lobbyPlayers) viewer.hidePlayer(this, other); else viewer.showPlayer(this, other); }
    /** Real health under every name. The game itself keeps the number up to date. */
    private void healthUnderNames() {
        var board = Bukkit.getScoreboardManager().getMainScoreboard(); var old = board.getObjective("tn_health"); if (old != null) old.unregister();
        var o = board.registerNewObjective("tn_health", org.bukkit.scoreboard.Criteria.HEALTH, Component.text("\u2764", NamedTextColor.RED)); o.setDisplaySlot(org.bukkit.scoreboard.DisplaySlot.BELOW_NAME);
    }
    /** CPU and memory of this server and the whole PC. */
    static String usage() {
        var os = (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean(); Runtime rt = Runtime.getRuntime(); double gb = 1024 * 1024 * 1024.0;
        return String.format(Locale.ROOT, "server CPU %.0f%%, whole PC CPU %.0f%%, server memory %.1f of %.1f GB, PC memory %.1f of %.1f GB, TPS %.1f, %.1f ms per tick, %d online", Math.max(0, os.getProcessCpuLoad()) * 100, Math.max(0, os.getCpuLoad()) * 100, (rt.totalMemory() - rt.freeMemory()) / gb, rt.maxMemory() / gb, (os.getTotalMemorySize() - os.getFreeMemorySize()) / gb, os.getTotalMemorySize() / gb, Math.min(20, Bukkit.getTPS()[0]), Bukkit.getAverageTickTime(), Bukkit.getOnlinePlayers().size());
    }

    /* ---------- website tiers ---------- */
    boolean everyone() { return !getConfig().getString("tiers.show", "everyone").equalsIgnoreCase("list"); }
    /** This player's website entry. Matched by account id, never by name, so nobody can wear someone else's tier. */
    TierFeed.Entry tiers(Player p) { return everyone() || profiles.allowed().containsKey(p.getUniqueId()) ? feed.get(p.getUniqueId()) : null; }
    Component badge(Player p) {
        var e = tiers(p); if (e == null || !settings(p).tag) return Component.empty();
        Session s = session(p); var t = TierFeed.best(e, s == null ? null : s.kit()); if (t != null && !Kits.MODES.containsKey(t.getKey())) t = null; if (t == null) t = TierFeed.best(e, null); if (t == null) return Component.empty();
        String text = (e.retired().contains(t.getKey()) ? "R" : "") + t.getValue(); var lines = Component.text(e.name() + " on TierNation", NamedTextColor.GOLD);
        for (var x : e.tiers().entrySet()) lines = lines.append(Component.text("\n" + x.getKey() + ": ", NamedTextColor.GRAY)).append(Component.text(x.getValue(), Ui.tierColor(x.getValue())));
        return Component.empty().append(Kits.sprite(t.getKey())).append(Component.text(" " + text, Ui.tierColor(t.getValue()))).hoverEvent(HoverEvent.showText(lines)).append(Component.text(" | ", NamedTextColor.DARK_GRAY));
    }
    /** Tab list and the name above the head. */
    void tag(Player p) {
        Component badge = badge(p); p.playerListName(badge.append(Component.text(p.getName(), NamedTextColor.WHITE)));
        var board = Bukkit.getScoreboardManager().getMainScoreboard(); String id = "tn" + p.getUniqueId().toString().replace("-", "").substring(0, 12);
        Team team = board.getTeam(id); if (team == null) team = board.registerNewTeam(id);
        team.prefix(badge); team.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.ALWAYS); if (!team.hasEntry(p.getName())) team.addEntry(p.getName());
    }
    void untag(Player p) { Team t = Bukkit.getScoreboardManager().getMainScoreboard().getTeam("tn" + p.getUniqueId().toString().replace("-", "").substring(0, 12)); if (t != null) t.unregister(); }

    /* ---------- queue, matches, ratings ---------- */
    Profiles.Rating rating(Player p, String kit) { var e = tiers(p); return profiles.rating(p.getUniqueId(), p.getName(), kit, e == null ? null : e.tiers().get(kit)); }
    void join(Player p, String kit, boolean ranked) {
        if (session(p) != null) { p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); return; }
        if (ranked && !rankedOpen()) { p.sendMessage(Ui.bad("Ranked is off because this server allows cracked accounts. Casual still works.")); return; }
        if (p.getGameMode() == GameMode.SPECTATOR) toLobby(p);
        queue.join(Matchmaker.key(kit, ranked), p.getUniqueId(), rating(p, kit).elo, System.currentTimeMillis());
        p.sendMessage(Ui.line("Queued for " + (ranked ? "ranked " : "casual ") + kit + ". /leave to stop.", NamedTextColor.GREEN));
    }
    private void matchmake() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) { var e = queue.entry(p.getUniqueId()); if (e != null) p.sendActionBar(Component.text((waitingForArena ? "All arenas are busy  " : "Searching  ") + (now - e.since()) / 1000 + "s", NamedTextColor.YELLOW)); }
        waitingForArena = false;
        for (var pair : queue.pairUp(now)) {
            Player a = Bukkit.getPlayer(pair.a()), b = Bukkit.getPlayer(pair.b()); String kit = pair.queue().substring(2); boolean ranked = pair.queue().startsWith("R:");
            if (a == null || b == null) { for (Player p : new Player[]{a, b}) if (p != null) queue.join(pair.queue(), p.getUniqueId(), rating(p, kit).elo, now); continue; }
            if (!start(a, b, kit, ranked, null, Math.max(1, getConfig().getInt("match.rounds-to-win", 2)))) { waitingForArena = true; for (Player p : List.of(a, b)) queue.join(pair.queue(), p.getUniqueId(), rating(p, kit).elo, now); }
        }
    }
    private boolean start(Player a, Player b, String kit, boolean ranked, ArenaShape.Theme map, int rounds) {
        // Mace gamemodes are played on open, bumpy grass unless a duel picks another map.
        var arena = arenas.take(false, map, kit.endsWith("Mace")); if (arena == null) return false;
        queue.leave(a.getUniqueId()); queue.leave(b.getUniqueId());
        if (new Random().nextBoolean()) { Player t = a; a = b; b = t; }
        Match m = new Match(this, arena, a, b, kit, ranked, rounds); running.add(m);
        for (Player p : List.of(a, b)) { sessions.put(p.getUniqueId(), m); p.closeInventory(); applySettings(p); }
        return true;
    }
    void train(Player p, Training.Mode mode, int level) {
        if (session(p) != null) { p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); return; }
        var arena = arenas.take(true); if (arena == null) { p.sendMessage(Ui.bad("All training rooms are busy.")); return; }
        queue.leave(p.getUniqueId()); Training t = new Training(this, arena, p, mode, level); running.add(t); sessions.put(p.getUniqueId(), t); applySettings(p);
    }
    /** Ranked result. The same two players only count a few times an hour, so Elo can't be farmed between friends. */
    void rate(Player winner, Player loser, String kit) {
        long now = System.currentTimeMillis(); String a = winner.getUniqueId().toString(), b = loser.getUniqueId().toString();
        ratedPairs.values().removeIf(times -> { times.removeIf(t -> now - t > 3_600_000); return times.isEmpty(); });
        List<Long> times = ratedPairs.computeIfAbsent(kit + (a.compareTo(b) < 0 ? a + b : b + a), k -> new ArrayList<>());
        if (times.size() >= getConfig().getInt("ranked.same-opponent-per-hour", 5)) { for (Player p : List.of(winner, loser)) p.sendMessage(Ui.line("You two have played a lot this hour, so this one didn't change Elo.", NamedTextColor.YELLOW)); return; }
        times.add(now);
        var w = rating(winner, kit); var l = rating(loser, kit); int we = w.elo, le = l.elo;
        w.elo = Elo.after(we, le, true, w.played()); l.elo = Elo.after(le, we, false, l.played());
        w.wins++; w.streak = Math.max(1, w.streak + 1); l.losses++; l.streak = 0; profiles.touch(); save(false);
        show(winner, RankShow.of(we, w.elo, w.played())); show(loser, RankShow.of(le, l.elo, l.played()));
        winner.sendMessage(Ui.line(kit + " " + we + " -> " + w.elo + "  (+" + (w.elo - we) + ")  " + standing(w), NamedTextColor.GREEN));
        loser.sendMessage(Ui.line(kit + " " + le + " -> " + l.elo + "  (" + (l.elo - le) + ")  " + standing(l), NamedTextColor.RED));
    }
    /** Kept until the player is back in spawn, so it never covers the end of the match. */
    private void show(Player p, RankShow s) { if (s != null) shows.put(p.getUniqueId(), s); }
    private static String standing(Profiles.Rating r) { return r.played() < Elo.PLACEMENTS ? "Placement " + r.played() + " of " + Elo.PLACEMENTS : Elo.rank(r.elo); }
    void leave(Player p) {
        requests.remove(p.getUniqueId()); boolean queued = queue.leave(p.getUniqueId()); Session s = session(p);
        if (s != null) s.left(p); else if (p.isOnline() && p.getGameMode() == GameMode.SPECTATOR) toLobby(p); else if (queued) p.sendMessage(Ui.line("Left the queue.", NamedTextColor.YELLOW)); 
    }

    /* ---------- commands ---------- */
    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] a) {
        switch (command.getName()) {
            case "tier" -> { tierCommand(sender, a); return true; }
            case "top" -> { String kit = a.length == 0 ? "Sword" : Kits.find(String.join("", a)); if (kit == null) return kitHelp(sender); sender.sendMessage(Ui.line("Top " + kit, NamedTextColor.GOLD)); int n = 0; for (var pr : profiles.top(kit, 10)) { var r = pr.ratings.get(kit); sender.sendMessage(Component.text(++n + ". " + pr.name + "  " + r.elo + "  " + Elo.rank(r.elo) + "  " + r.wins + "W " + r.losses + "L", NamedTextColor.GRAY)); } if (n == 0) sender.sendMessage(Component.text("Nobody has played ranked " + kit + " yet.", NamedTextColor.GRAY)); return true; }
            default -> {}
        }
        if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
        switch (command.getName()) {
            case "play" -> { if (a.length == 0) { if (session(p) == null) Ui.play(this, p); else p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); } else { boolean casual = a[a.length - 1].equalsIgnoreCase("casual"); String kit = Kits.find(String.join("", casual ? Arrays.copyOf(a, a.length - 1) : a)); if (kit == null) return kitHelp(p); join(p, kit, !casual); } }
            case "train" -> { if (session(p) == null) Ui.train(this, p); else p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); }
            case "leave" -> { noRequeue(p); leave(p); }
            case "settings" -> { if (session(p) == null) Ui.settings(this, p); else p.sendMessage(Ui.bad("Change settings in spawn.")); }
            case "animation" -> {
                RankShow s = switch (a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT)) { case "placed" -> new RankShow(RankShow.Kind.PLACED, "Iron", "Gold", 1000, 1248); case "rankup" -> new RankShow(RankShow.Kind.RANK_UP, "Emerald", "Diamond", 1541, 1559); case "demoted" -> new RankShow(RankShow.Kind.DEMOTED, "Gold", "Iron", 1181, 1168); default -> null; };
                if (s == null) p.sendMessage(Ui.bad("/animation <placed|rankup|demoted>")); else if (session(p) != null) p.sendMessage(Ui.bad("Try it in spawn.")); else s.play(this, p);
            }
            case "usage" -> p.sendMessage(Ui.line(usage(), NamedTextColor.AQUA));
            case "duel" -> duel(p, a);
            case "accept" -> accept(p, a);
            case "stats" -> { Player t = a.length == 0 ? p : Bukkit.getPlayerExact(a[0]); if (t == null) { p.sendMessage(Ui.bad("That player isn't online.")); break; } p.sendMessage(Ui.line("", NamedTextColor.WHITE).append(badge(t)).append(Component.text(t.getName(), NamedTextColor.GOLD))); int shown = 0; for (String k : Kits.MODES.keySet()) { var r = rating(t, k); if (r.played() == 0) continue; shown++; p.sendMessage(Component.text(k + ": " + r.elo + " " + Elo.rank(r.elo) + ", " + r.wins + "W " + r.losses + "L", NamedTextColor.GRAY)); } if (shown == 0) p.sendMessage(Component.text("No ranked matches yet.", NamedTextColor.GRAY)); }
            case "spectate" -> { Player t = a.length == 0 ? null : Bukkit.getPlayerExact(a[0]); if (session(p) != null) p.sendMessage(Ui.bad("Finish or /leave what you're doing first.")); else if (t == null || !(session(t) instanceof Match)) p.sendMessage(Ui.bad("That player isn't in a match.")); else if (!p.hasPermission("tiernation.admin") && !((Match) session(t)).open(this)) p.sendMessage(Ui.bad("One of those players turned spectators off.")); else { queue.leave(p.getUniqueId()); fresh(p, GameMode.SPECTATOR); p.teleport(t.getLocation()); p.sendMessage(Ui.line("Spectating. /leave to go back.", NamedTextColor.GREEN)); } }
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
    void sendDuel(Player p, Player t, String kit, ArenaShape.Theme map, int rounds) {
        if (!t.isOnline()) { p.sendMessage(Ui.bad("That player left.")); return; } if (session(p) != null || session(t) != null) { p.sendMessage(Ui.bad("One of you is already busy.")); return; }
        if (!settings(t).duels) { p.sendMessage(Ui.bad(t.getName() + " has duel requests turned off.")); return; }
        requests.put(t.getUniqueId(), new Request(p.getUniqueId(), kit, System.currentTimeMillis() + 60_000, map, rounds)); String what = kit + ", " + (map == null ? "random map" : map.title) + ", first to " + rounds;
        p.sendMessage(Ui.line("Duel sent to " + t.getName() + ": " + what, NamedTextColor.GREEN)); t.playSound(t, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1, 1);
        t.sendMessage(Ui.line(p.getName() + " wants to duel: " + what + ". ", NamedTextColor.GOLD).append(Component.text("[Accept]", NamedTextColor.GREEN).clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/accept"))));
    }
    private void accept(Player p, String[] a) {
        Request r = requests.remove(p.getUniqueId()); Player from = r == null || r.until < System.currentTimeMillis() ? null : Bukkit.getPlayer(r.from);
        if (from == null) { p.sendMessage(Ui.bad("No open duel request.")); return; }
        if (session(p) != null || session(from) != null) { p.sendMessage(Ui.bad("One of you is already busy.")); return; }
        if (!start(from, p, r.kit, false, r.map, r.rounds)) p.sendMessage(Ui.bad("All arenas are busy. Try again in a moment."));
    }
    private void kitCommand(Player p, String[] a) {
        String kit = a.length < 2 ? null : Kits.find(String.join("", Arrays.copyOfRange(a, 1, a.length)));
        if (kit == null) { p.sendMessage(Ui.bad("/tnkit <load|save|reset> <kit>")); return; }
        try { switch (a[0].toLowerCase(Locale.ROOT)) {
            case "load" -> { if (session(p) != null) { p.sendMessage(Ui.bad("Leave your match first.")); return; } p.setGameMode(GameMode.CREATIVE); kits.give(p, kit); p.sendMessage(Ui.line("Change your inventory, then /tnkit save " + Kits.id(kit), NamedTextColor.GREEN)); }
            case "save" -> { if (session(p) != null) { p.sendMessage(Ui.bad("Leave your match first.")); return; } kits.save(kit, p); p.sendMessage(Ui.line(kit + " kit saved.", NamedTextColor.GREEN)); toLobby(p); }
            case "reset" -> { kits.reset(kit); p.sendMessage(Ui.line(kit + " kit is back to default.", NamedTextColor.GREEN)); }
            default -> p.sendMessage(Ui.bad("/tnkit <load|save|reset> <kit>"));
        } } catch (java.io.IOException e) { p.sendMessage(Ui.bad("Could not save the kit. Check the console.")); getLogger().log(java.util.logging.Level.WARNING, "Saving kit failed", e); }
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
    @Override public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        List<String> all = switch (c.getName()) {
            case "play", "top" -> a.length == 1 ? Kits.MODES.keySet().stream().map(Kits::id).toList() : c.getName().equals("play") ? List.of("casual") : List.of();
            case "duel" -> a.length == 1 ? null : Kits.MODES.keySet().stream().map(Kits::id).toList();
            case "tnkit" -> a.length == 1 ? List.of("load", "save", "reset") : Kits.MODES.keySet().stream().map(Kits::id).toList();
            case "tier" -> a.length == 1 ? List.of("show", "allow", "remove", "list", "reload") : a[0].equalsIgnoreCase("show") ? List.of("everyone", "list") : a[0].equalsIgnoreCase("remove") ? List.copyOf(profiles.allowed().values()) : null;
            case "animation" -> List.of("placed", "rankup", "demoted");
            case "stats", "spectate" -> null;
            default -> List.of();
        };
        return all == null ? null : all.stream().filter(x -> x.toLowerCase(Locale.ROOT).startsWith(a[a.length - 1].toLowerCase(Locale.ROOT))).toList();
    }
}
