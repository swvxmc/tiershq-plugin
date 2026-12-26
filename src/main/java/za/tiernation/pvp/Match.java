package za.tiernation.pvp;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/** A 1v1. Both players wait in a drop room, the glass floor opens, they fall in without damage, and the round begins. */
public final class Match implements Session {
    enum State { LOADING, COUNTDOWN, FIGHT, BREAK, OVER }
    private static final int COUNT_SECONDS = 5, DROP_LIMIT = 20 * 8;
    private final TierNationPvP plugin; private final ArenaWorld.Arena arena; private final String kit; private final boolean ranked;
    private final Player[] players; private final int[] score = new int[2]; private final double[] dealt = new double[2]; private final boolean[] landed = new boolean[2], thud = new boolean[2]; private final int[] landedAt = new int[2]; private final boolean[] ready = new boolean[2]; private int shatter = -1;
    private State state = State.LOADING; private int clock, round, lastWinner = -1, toWin; private final int roundTicks;

    /** A tier test: who is being tested, whether it turns FT3 when they win a round, and the bracket. */
    record Test(UUID testee, boolean ft3, String label) {}
    private final Test test;
    private final Boolean resets;
    @Override public Boolean windResets() { return resets; }
    Match(TierNationPvP plugin, ArenaWorld.Arena arena, Player red, Player blue, String kit, boolean ranked, int firstTo, Boolean resets, Test test) {
        this.plugin = plugin; this.resets = resets; this.test = test; this.arena = arena; this.kit = kit; this.ranked = ranked; players = new Player[]{red, blue};
        special = Special.of(kit, arena); toWin = special == null ? firstTo : Math.max(firstTo, special.minRounds()); roundTicks = 20 * Math.max(30, plugin.getConfig().getInt("match.round-seconds", 480)); arena.terrain = Kits.mode(kit).terrain();
        for (Player p : players) { Events.clearChat(p); p.sendMessage(Ui.line("Match chat: only you two can see what you type here.", NamedTextColor.GOLD)); matchFound(p); }
        if (test != null) for (Player p : players) p.sendMessage(Ui.line("Tier test: " + test.label(), NamedTextColor.LIGHT_PURPLE));
        // "Match Found, teleporting to arena..." for a moment while the start of the arena loads (the rest loads behind it)
        for (Player p : players) { Ui.title(p, Component.text("\u2694 Match Found \u2694", TextColor.color(0xFFC94D), net.kyori.adventure.text.format.TextDecoration.BOLD), Component.text("Teleporting to arena...", NamedTextColor.GRAY), 0, 60, 6); p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 1.5f); }
        int foundAt = Bukkit.getCurrentTick();
        arena.loadNear().whenComplete((ok, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (state != State.LOADING) return;
            if (error != null) { plugin.getLogger().log(java.util.logging.Level.WARNING, "Arena did not load", error); for (Player p : players) p.sendMessage(Ui.bad("That arena did not load, so the match was cancelled.")); close(); return; }
            arena.load(); // the far parts, in the background
            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (state == State.LOADING) beginRound(); }, Math.max(1, FOUND_TICKS - (Bukkit.getCurrentTick() - foundAt)));
        }));
    }
    /** How long "Match Found" shows before you're teleported (longer only if the arena is still loading). */
    private static final int FOUND_TICKS = 30;
    private int index(Player p) { return p.equals(players[0]) ? 0 : 1; }
    /** A player's face as a text icon (1.21.9+ clients). */
    static Component face(Player p) { return Component.object(net.kyori.adventure.text.object.ObjectContents.playerHead().skin(p.getPlayerProfile()).hat(true).build()).color(NamedTextColor.WHITE).shadowColor(net.kyori.adventure.text.format.ShadowColor.none()); } // white = no tint
    /** [your head] 0 - 1 [their head], from this player's side (or red's side for spectators). */
    Component scoreLine(Player viewer) { int me = viewer != null && (viewer.equals(players[0]) || viewer.equals(players[1])) ? index(viewer) : 0;
        return face(players[me]).append(Component.text(" " + score[me], NamedTextColor.WHITE)).append(Component.text(" - ", NamedTextColor.GRAY)).append(Component.text(score[1 - me] + " ", NamedTextColor.WHITE)).append(face(players[1 - me])); }
    Player opponent(Player p) { return other(p); }
    boolean fighting() { return state == State.FIGHT; }
    int firstTo() { return toWin; }
    int slot() { return arena.slot; }
    Player other(Player p) { return players[1 - index(p)]; }
    Player[] players() { return players; }
    int[] scores() { return score.clone(); }
    /** People watching with /spectate: they see the score, and go back to spawn when it ends. */
    final Set<UUID> watchers = new HashSet<>();
    /** Someone starts watching: everyone in the match chat is told. */
    void addWatcher(Player w) { if (watchers.add(w.getUniqueId()) && state != State.OVER) watchNote(w, true); }
    /** Someone stops watching (left, or went to watch another match). Not after the match is over. */
    void removeWatcher(Player w) { if (watchers.remove(w.getUniqueId()) && state != State.OVER) watchNote(w, false); }
    private void watchNote(Player w, boolean on) {
        Component msg = Component.text("\uD83D\uDC41 ", NamedTextColor.DARK_GRAY).append(Component.text(w.getName(), NamedTextColor.GRAY)).append(Component.text(on ? " is now spectating" : " stopped spectating", NamedTextColor.DARK_GRAY));
        for (Player p : players) if (p.isOnline()) p.sendMessage(msg);
        for (UUID id : watchers) { Player o = Bukkit.getPlayer(id); if (o != null && o != w) o.sendMessage(msg); }
    }
    /** Watchers looking through a player's eyes: watcher to the player whose screen they see. Sneaking flies free again. */
    final Map<UUID, UUID> pov = new HashMap<>();
    Player povOf(Player w) { UUID t = pov.get(w.getUniqueId()); Player p = t == null ? null : Bukkit.getPlayer(t); return p != null && (p.equals(players[0]) || p.equals(players[1])) ? p : null; }
    /** Look through t's eyes: invisible, untouchable, flying in adventure so the real hotbar, hand, hearts and hunger show, copied from t. */
    void watchScreen(Player w, Player t) {
        UUID old = pov.put(w.getUniqueId(), t.getUniqueId()); if (old != null && !old.equals(t.getUniqueId())) { Player o = Bukkit.getPlayer(old); if (o != null) w.showEntity(plugin, o); }
        w.setSpectatorTarget(null); w.setGameMode(GameMode.ADVENTURE); w.setAllowFlight(true); w.setInvulnerable(true); w.setInvisible(true); w.setCollidable(false); w.setSilent(true);
        for (Player o : Bukkit.getOnlinePlayers()) if (o != w) o.hideEntity(plugin, w);
        w.hideEntity(plugin, t); follow(w, t); mirror(w, t, true);
    }
    /** Back to the free camera (sneak), or out of the match altogether. */
    static void unwatch(TierNationPvP plugin, Player w, UUID target, boolean freeCam) {
        var seat = SEATS.remove(w.getUniqueId()); if (seat != null) { seat.eject(); seat.remove(); }
        Player t = target == null ? null : Bukkit.getPlayer(target); if (t != null) w.showEntity(plugin, t);
        for (Player o : Bukkit.getOnlinePlayers()) if (o != w) o.showEntity(plugin, w);
        w.setInvisible(false); w.setInvulnerable(false); w.setCollidable(true); w.setSilent(false); w.getInventory().clear();
        if (freeCam) { w.setGameMode(GameMode.SPECTATOR); w.sendActionBar(Component.text("Free camera. Click a player to see their screen again.", NamedTextColor.GRAY)); }
    }
    /** Invisible seats the watchers ride. The game smooths a seat's movement every frame, and a rider's turning too, so the view glides instead of jumping 20 times a second. */
    static final Map<UUID, ItemDisplay> SEATS = new HashMap<>();
    private static void follow(Player w, Player t) {
        ItemDisplay seat = SEATS.get(w.getUniqueId());
        if (seat == null || !seat.isValid() || seat.getWorld() != t.getWorld()) {
            if (seat != null) seat.remove();
            if (w.getVehicle() != null) w.leaveVehicle();
            if (w.getWorld() != t.getWorld() || w.getLocation().distanceSquared(t.getLocation()) > 4) w.teleport(t.getLocation(), PlayerTeleportEvent.TeleportCause.PLUGIN);
            seat = t.getWorld().spawn(t.getLocation(), ItemDisplay.class, s -> { s.setPersistent(false); s.setTeleportDuration(2); s.setInvulnerable(true); });
            SEATS.put(w.getUniqueId(), seat);
        }
        if (w.getVehicle() != seat) { if (w.getVehicle() != null) w.leaveVehicle(); seat.addPassenger(w); }
        Location eye = t.getEyeLocation();
        double off = w.getVehicle() == seat ? w.getEyeLocation().getY() - seat.getLocation().getY() : 1.0; if (off < 0.3 || off > 3) off = 1.0;
        Location to = eye.clone(); to.setY(eye.getY() - off); to.setYaw(0); to.setPitch(0);
        if (seat.getLocation().distanceSquared(to) > 0.0004) seat.teleport(to, io.papermc.paper.entity.TeleportFlag.EntityState.RETAIN_PASSENGERS);
        var look = eye.getDirection().multiply(16); Location wEye = w.getEyeLocation();
        if (Math.abs(wEye.getYaw() - eye.getYaw()) > 0.3 || Math.abs(wEye.getPitch() - eye.getPitch()) > 0.3) w.lookAt(wEye.getX() + look.getX(), wEye.getY() + look.getY(), wEye.getZ() + look.getZ(), io.papermc.paper.entity.LookAnchor.EYES);
    }
    private static final Material[] COOLDOWNS = {Material.ENDER_PEARL, Material.WIND_CHARGE, Material.SHIELD, Material.CHORUS_FRUIT, Material.GOLDEN_APPLE, Material.ENCHANTED_GOLDEN_APPLE, Material.MACE, Material.TRIDENT};
    private static void mirror(Player w, Player t, boolean all) {
        var wi = w.getInventory(); var ti = t.getInventory();
        for (int i = 0; i < 9; i++) { var it = ti.getItem(i); if (!Objects.equals(wi.getItem(i), it)) wi.setItem(i, it == null ? null : it.clone()); }
        if (!Objects.equals(wi.getItemInOffHand(), ti.getItemInOffHand())) wi.setItemInOffHand(ti.getItemInOffHand().clone());
        if (wi.getHeldItemSlot() != ti.getHeldItemSlot()) wi.setHeldItemSlot(ti.getHeldItemSlot());
        double max = w.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue(); w.setHealth(Math.max(0.5, Math.min(max, t.getHealth()))); w.setAbsorptionAmount(t.getAbsorptionAmount());
        w.setFoodLevel(t.getFoodLevel()); w.setSaturation(t.getSaturation());
        if (!all) return;
        for (int i = 9; i < 36; i++) { var it = ti.getItem(i); if (!Objects.equals(wi.getItem(i), it)) wi.setItem(i, it == null ? null : it.clone()); }
        var armor = ti.getArmorContents(); var copy = new org.bukkit.inventory.ItemStack[armor.length]; for (int i = 0; i < armor.length; i++) copy[i] = armor[i] == null ? null : armor[i].clone(); wi.setArmorContents(copy);
        w.setLevel(t.getLevel()); w.setExp(t.getExp());
        for (Material m : COOLDOWNS) { int c = t.getCooldown(m); if (Math.abs(w.getCooldown(m) - c) > 2) w.setCooldown(m, c); }
    }
    /** Their hotbar (held slot in brackets), offhand and health, drawn above the watcher's hotbar. */
    static Component hud(Player t) {
        var inv = t.getInventory(); Component c = Component.empty();
        for (int i = 0; i < 9; i++) { var it = inv.getItem(i); boolean sel = i == inv.getHeldItemSlot();
            c = c.append(Component.text(sel ? "[" : " ", NamedTextColor.YELLOW)).append(itemIcon(it));
            if (it != null && it.getAmount() > 1) c = c.append(Component.text(it.getAmount(), NamedTextColor.GRAY));
            c = c.append(Component.text(sel ? "]" : " ", NamedTextColor.YELLOW)); }
        c = c.append(Component.text("  ")).append(itemIcon(inv.getItemInOffHand()));
        double hp = t.getHealth() + t.getAbsorptionAmount();
        return c.append(Component.text("  \u2764 " + (Math.round(hp * 10) / 10.0), t.getAbsorptionAmount() > 0 ? NamedTextColor.GOLD : NamedTextColor.RED));
    }
    static Component itemIcon(org.bukkit.inventory.ItemStack it) {
        if (it == null || it.getType().isAir()) return Component.text("\u00b7", NamedTextColor.DARK_GRAY);
        Material m = it.getType(); String k = m.getKey().getKey();
        if (m == Material.SHIELD) return Component.text("\u26e8", NamedTextColor.WHITE);
        if (m == Material.PLAYER_HEAD) return Component.text("\u263b", NamedTextColor.GOLD);
        String atlas = "items", tex = "item/" + k;
        if (m == Material.CROSSBOW) tex = "item/crossbow_standby";
        else if (m == Material.TNT) { atlas = "blocks"; tex = "block/tnt_side"; }
        else if (m == Material.RESPAWN_ANCHOR) { atlas = "blocks"; tex = "block/respawn_anchor_side0"; }
        else if (m.isBlock() && !java.util.Set.of(Material.COBWEB, Material.LANTERN, Material.LADDER, Material.TORCH, Material.SCAFFOLDING).contains(m) && !k.endsWith("_sapling")) { atlas = "blocks"; tex = "block/" + k; }
        return Component.object(net.kyori.adventure.text.object.ObjectContents.sprite(net.kyori.adventure.key.Key.key("minecraft:" + atlas), net.kyori.adventure.key.Key.key("minecraft:" + tex))).color(NamedTextColor.WHITE);
    }
    List<String[]> watchInfo() { return List.of(new String[]{"spectating", kit}, new String[]{players[0].getName(), "" + score[0]}, new String[]{players[1].getName(), "" + score[1]}, new String[]{"first to", "" + toWin}); }
    boolean open(TierNationPvP plugin) { return plugin.settings(players[0]).spectators && plugin.settings(players[1]).spectators; }
    @Override public ArenaWorld.Arena arena() { return arena; }
    @Override public String kit() { return kit; }
    @Override public boolean active(Player p) { return state == State.FIGHT && landed[index(p)]; }
    boolean ranked() { return ranked; }
    @Override public boolean building() { return state == State.FIGHT; }
    @Override public List<String[]> info(Player p) { return List.of(new String[]{test != null ? "tier test" : ranked ? "ranked" : "duel", kit}, new String[]{"against", other(p).getName()}, new String[]{"score", score[index(p)] + " - " + score[1 - index(p)]}, new String[]{"first to", "" + toWin}, new String[]{"their ping", other(p).getPing() + "ms"}); }

    private void beginRound() {
        state = State.COUNTDOWN; clock = COUNT_SECONDS * 20; round++; Arrays.fill(dealt, 0); Arrays.fill(landed, false); Arrays.fill(thud, false); Arrays.fill(ready, false); shatter = -1; lastWinner = -1;
        arena.reset();
        for (int i = 0; i < 2; i++) {
            Player p = players[i]; TierNationPvP.fresh(p, GameMode.SURVIVAL); plugin.kits.give(p, kit); if (i == 0) teamWool(p);
            p.teleport(arena.pod(i == 0), PlayerTeleportEvent.TeleportCause.PLUGIN); p.setCooldown(Material.ENDER_PEARL, 0);
        }
        if (arena.gated() && special == null && !hole()) for (int i = 0; i < 2; i++) landed[i] = thud[i] = true; // behind a gate: you walk out when it opens, no drop
        if (special != null) { special.build(); for (int i = 0; i < 2; i++) { players[i].teleport(special.spawn(i), PlayerTeleportEvent.TeleportCause.PLUGIN); landed[i] = thud[i] = true; } }
        if (hole()) { holeBox(); for (int i = 0; i < 2; i++) { players[i].teleport(arena.at((i == 0 ? -POCKET : POCKET) + 0.5, 1, 0.5, i == 0 ? -90 : 90), PlayerTeleportEvent.TeleportCause.PLUGIN); landed[i] = thud[i] = true; } }
        if (round == 1 && "Spear Mace".equals(kit) && plugin.getConfig().getBoolean("spear-mace-haste-vote", true)) startVote();
    }

    /* ---------- Spear Mace: Haste II or vanilla, picked by both players before the first round ---------- */
    private static final int VOTE_SECONDS = 10;
    private final Boolean[] vote = new Boolean[2]; private boolean voting, haste; private int voteLeft; private final Ui.Menu[] voteMenus = new Ui.Menu[2]; private org.bukkit.scheduler.BukkitTask voteTask;
    /** Both players picked Haste II: they have it the whole match. */
    boolean haste() { return haste; }
    private void startVote() {
        voting = true; voteLeft = VOTE_SECONDS; clock = Math.max(clock, (VOTE_SECONDS + 1) * 20); // the countdown waits for the vote
        for (int i = 0; i < 2; i++) { voteMenus[i] = new Ui.Menu("Haste II or Vanilla?", 3, TextColor.color(0x3F3F3F)); drawVote(i); players[i].openInventory(voteMenus[i].inv); }
        voteTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> { if (!voting || state == State.OVER) { voteTask.cancel(); return; } if (--voteLeft <= 0) endVote(); else for (int i = 0; i < 2; i++) drawVote(i); }, 20, 20);
    }
    private void drawVote(int i) {
        Ui.Menu m = voteMenus[i]; if (m == null) return; Boolean mine = vote[i];
        org.bukkit.inventory.ItemStack h = Ui.icon(Material.GOLDEN_PICKAXE, Component.text("Haste II", TextColor.color(0xFFC94D), net.kyori.adventure.text.format.TextDecoration.BOLD), "Haste II the whole fight,", "only if you both pick it.", "", Boolean.TRUE.equals(mine) ? "\u2714 Your pick" : "Click to pick");
        org.bukkit.inventory.ItemStack v = Ui.icon(Material.GRASS_BLOCK, Component.text("Vanilla", NamedTextColor.GREEN, net.kyori.adventure.text.format.TextDecoration.BOLD), "No Haste: normal Spear Mace.", "", Boolean.FALSE.equals(mine) ? "\u2714 Your pick" : "Click to pick");
        if (Boolean.TRUE.equals(mine)) h.editMeta(x -> x.setEnchantmentGlintOverride(true)); if (Boolean.FALSE.equals(mine)) v.editMeta(x -> x.setEnchantmentGlintOverride(true));
        org.bukkit.inventory.ItemStack c = Ui.icon(Material.CLOCK, Component.text(voteLeft + "s left", NamedTextColor.YELLOW), "Nobody picks: Vanilla.", "One picks Vanilla: Vanilla.", other(players[i]).getName() + (vote[1 - i] == null ? " hasn't picked yet" : " has picked"));
        c.setAmount(Math.max(1, voteLeft));
        m.put(11, h, t -> pick(i, true)); m.put(13, c, null); m.put(15, v, t -> pick(i, false));
    }
    private void pick(int i, boolean wantHaste) {
        if (!voting) return; vote[i] = wantHaste; Player p = players[i]; p.playSound(p, Sound.UI_BUTTON_CLICK, 0.8f, wantHaste ? 1.4f : 1f);
        p.sendMessage(Ui.line("You picked " + (wantHaste ? "Haste II" : "Vanilla") + ".", NamedTextColor.GRAY)); p.closeInventory();
        if (vote[0] != null && vote[1] != null) endVote(); else drawVote(1 - i);
    }
    private void endVote() {
        if (!voting) return; voting = false; if (voteTask != null) voteTask.cancel();
        haste = Boolean.TRUE.equals(vote[0]) && Boolean.TRUE.equals(vote[1]);
        for (int i = 0; i < 2; i++) { Player p = players[i]; if (p.getOpenInventory().getTopInventory().getHolder() == voteMenus[i]) p.closeInventory(); voteMenus[i] = null;
            Kits.kitEffects(p, kit);
            p.sendMessage(Ui.line(haste ? "\u26CF Both picked Haste II: you both have Haste II all match." : "\u2600 Vanilla: no Haste this match" + (vote[0] == null && vote[1] == null ? " (nobody picked)." : "."), haste ? TextColor.color(0xFFC94D) : NamedTextColor.GREEN));
            p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, haste ? 1.8f : 1.2f); }
        if (state == State.COUNTDOWN) clock = Math.min(clock, 3 * 20 + 1); // a short countdown, then the drop
    }
    /** Hole Fights: one huge stone box, each player starting in a 3x3x3 hollow, no cage and no drop. Dig your way to the other one. */
    private static final int HOLE = 16, HOLE_TOP = 20, POCKET = 7;
    private boolean hole() { return kit.equals("Hole Fights"); }
    private void holeBox() {
        World w = arena.world(); var stone = Material.STONE.createBlockData(); var air = Material.AIR.createBlockData();
        var mix = new org.bukkit.block.data.BlockData[]{Material.ANDESITE.createBlockData(), Material.COBBLESTONE.createBlockData(), Material.TUFF.createBlockData()};
        for (int x = -HOLE; x <= HOLE; x++) for (int z = -HOLE; z <= HOLE; z++) for (int y = 0; y <= HOLE_TOP; y++) {
            boolean pocket = Math.abs(Math.abs(x) - POCKET) <= 1 && Math.abs(z) <= 1 && y >= 1 && y <= 3;
            double n = ArenaShape.hash(x * 73 + z * 31 + y * 7, 911);
            var want = pocket ? air : n > 0.88 ? mix[(int) (n * 1000) % 3] : stone;
            var b = w.getBlockAt(arena.x + x, ArenaWorld.FLOOR + y, arena.z + z);
            if (!b.getBlockData().equals(want)) { arena.remember(b, b.getBlockData(), true); b.setBlockData(want, false); }
        }
    }

    @Override public void tick() {
        if (state == State.LOADING || state == State.OVER) { if (state == State.OVER && --clock <= 0) close(); return; }
        clock--;
        if (state == State.COUNTDOWN) {
            if (clock > 0 && clock % 20 == 0) { int s = clock / 20; for (Player p : players) { if (s <= 5) Ui.title(p, Component.text(s, s == 1 ? NamedTextColor.GREEN : NamedTextColor.YELLOW, net.kyori.adventure.text.format.TextDecoration.BOLD), ready[index(p)] ? Component.text("Ready! Waiting for " + other(p).getName(), NamedTextColor.GREEN) : Component.text(arena.gated() ? "Hit the gate to ready up!" : "Punch to start now", arena.gated() ? NamedTextColor.YELLOW : NamedTextColor.GRAY), 0, 22, 0); p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, s <= 3 ? 1.6f : 1.2f); } arena.flashFloor(s <= 2); }
            if (clock > 0 && clock % 20 == 3) arena.dropFloor(false);
            if (clock > 0 && clock % 10 == 0) readyBar();
            if (special == null && !hole()) for (int i = 0; i < 2; i++) { // nobody leaves the cage (or gate room) before the fight: never on its roof or outside it
                Player p = players[i]; Location home = arena.pod(i == 0), l = p.getLocation(); double dy = l.getY() - home.getY();
                if (l.getWorld() != home.getWorld() || Math.abs(l.getX() - home.getX()) > (arena.gated() ? 5 : 1.8) || Math.abs(l.getZ() - home.getZ()) > (arena.gated() ? 5 : 1.8) || dy < -1.5 || dy > 3.5) {
                    home.setYaw(l.getYaw()); home.setPitch(l.getPitch()); p.setVelocity(new org.bukkit.util.Vector()); p.setFallDistance(0); p.teleport(home, PlayerTeleportEvent.TeleportCause.PLUGIN); }
            }
            if (clock <= 0) {
                state = State.FIGHT; clock = roundTicks; shatter = 0; if (special == null && !hole()) arena.openGates();
                boolean dm = toWin > 1 && score[0] == toWin - 1 && score[1] == toWin - 1; deathmatch |= dm;
                for (Player p : players) { p.setFallDistance(0); if (dm) Ui.title(p, Ui.banner("DEATHMATCH", TextColor.color(0xFF6B6B), "\u2716"), Component.text("Next Kill Wins!", TextColor.color(0xFF9B9B)), 0, 40, 10); else Ui.title(p, Component.text("⚔ FIGHT ⚔", NamedTextColor.GREEN, net.kyori.adventure.text.format.TextDecoration.BOLD), Component.text(round == 1 ? "Good luck!" : "Round #" + round, NamedTextColor.WHITE), 0, 30, 10); p.playSound(p, Sound.ENTITY_BREEZE_WIND_BURST, 1, 0.8f); }
            }
            return;
        }
        if (state == State.BREAK) { if (clock <= 0) { if (Math.max(score[0], score[1]) >= toWin) finish(lastWinner, false); else beginRound(); } return; }
        // The glass breaks from the middle outwards, one ring a tick, then both fall in.
        if (shatter >= 0 && shatter <= 2) { arena.shatter(shatter); shatter++; } // the floor opens and you just fall (no push down)
        int gone = roundTicks - clock; if (ranked) watchActivity();
        for (int i = 0; i < 2; i++) {
            Player p = players[i];
            if (!landed[i] && gone > 5 && (gone > DROP_LIMIT || (p.getLocation().getY() < ArenaWorld.FLOOR + ArenaShape.POD_Y - 2 && (p.isOnGround() || p.isInWater())))) landed[i] = true;
            if (!landed[i] && gone % 2 == 0) p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation().add(0, 0.2, 0), 3, 0.2, 0.1, 0.2, 0.01);
            if (landed[i] && !thud[i]) { thud[i] = true; landedAt[i] = Bukkit.getCurrentTick(); p.setFallDistance(0); land(p); }
            if (special != null && landed[i]) {
                if (special.inEnemyGoal(i, p.getLocation())) { for (Player q : players) q.playSound(q, Sound.ENTITY_PLAYER_LEVELUP, 1, 1.4f); win(i, "goal"); return; }
                if (p.getLocation().getY() < special.voidY()) { died(p); if (state != State.FIGHT) return; continue; }
            }
            if (!arena.inside(p.getLocation())) plugin.bounds.rescue(p, arena);
        }
        if (clock % 20 == 0) for (Player p : players) p.sendActionBar(scoreLine(p)); // heads and score above the hotbar
        for (UUID id : watchers) { Player w = Bukkit.getPlayer(id); if (w == null) continue; Player t = povOf(w);
            if (t != null) { if (w.getGameMode() != GameMode.ADVENTURE) watchScreen(w, t); else if (clock % 40 == 0) for (Player o : Bukkit.getOnlinePlayers()) if (o != w) o.hideEntity(plugin, w); follow(w, t); mirror(w, t, clock % 5 == 0); if (clock % 20 == 0) w.sendActionBar(scoreLine(w)); }
            else if (clock % 20 == 0) w.sendActionBar(scoreLine(w)); }
        if (clock <= 0) {
            // Time is up: whoever dealt more damage takes the round, an exact tie is replayed.
            if (dealt[0] == dealt[1]) { for (Player p : players) p.sendMessage(Ui.line("Exact tie. Replaying the round.", NamedTextColor.YELLOW)); round--; beginRound(); } else win(dealt[0] > dealt[1] ? 0 : 1, "on damage");
        }
    }

    /** Dust bursts out of the ground where you land, with a heavy thump, and the fight starts for you. */
    private void land(Player p) {
        var l = p.getLocation(); var under = l.clone().add(0, -0.5, 0).getBlock().getBlockData(); if (under.getMaterial().isAir()) under = Material.DIRT.createBlockData();
        p.getWorld().spawnParticle(Particle.BLOCK, l.clone().add(0, 0.1, 0), 60, 1.2, 0.1, 1.2, 0.2, under); p.getWorld().spawnParticle(Particle.CLOUD, l.clone().add(0, 0.2, 0), 16, 0.8, 0.05, 0.8, 0.06);
        p.getWorld().playSound(l, Sound.BLOCK_HEAVY_CORE_PLACE, 1, 0.7f); p.getWorld().playSound(l, Sound.ENTITY_GENERIC_BIG_FALL, 0.8f, 0.8f);
    }
    @Override public boolean damage(Player victim, EntityDamageEvent e, Entity attacker) {
        int v = index(victim);
        if (state != State.FIGHT) return false;
        if (special != null && !special.damage(victim, e)) return false;
        if (!landed[v]) { if (e.getCause() == EntityDamageEvent.DamageCause.FALL) landed[v] = true; return false; } // the drop never hurts
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && Bukkit.getCurrentTick() - landedAt[v] < 60) return false; // nor does stepping off a roof or tree right after it
        if (attacker instanceof Player a && !a.equals(victim)) { if (!a.equals(other(victim)) || !landed[index(a)]) return false; }
        return true;
    }
    void dealt(Player victim, double amount) { if (state == State.FIGHT) { dealt[1 - index(victim)] += amount; total[1 - index(victim)] += amount; } }
    /* ---------- ranked protection: was each player really playing? ---------- */
    private final double[] total = new double[2], moved = new double[2], turned = new double[2]; private final int[] swings = new int[2], activeSec = new int[2], fightSec = new int[2];
    private final boolean[] act = new boolean[2]; private final Location[] lastLoc = new Location[2];
    /** Called every fight tick: movement and looking around, sampled per second (a second with either counts as active). */
    private void watchActivity() {
        for (int i = 0; i < 2; i++) { Player p = players[i]; Location l = p.getLocation(), was = lastLoc[i]; lastLoc[i] = l;
            if (was != null && was.getWorld() == l.getWorld()) { double d = Math.hypot(l.getX() - was.getX(), l.getZ() - was.getZ()), r = Math.abs(((l.getYaw() - was.getYaw()) % 360 + 540) % 360 - 180) + Math.abs(l.getPitch() - was.getPitch());
                if (d < 4) moved[i] += d; turned[i] += Math.min(r, 90); if (d > 0.03 || r > 1.5) act[i] = true; }
            if (clock % 20 == 0) { fightSec[i]++; if (act[i]) activeSec[i]++; act[i] = false; } }
    }
    /**
     * Should this ranked match count? Returns why not, or null if it's fine.
     * AFK: someone barely moved, looked around or swung for most of the fight. Throwing: the loser hardly fought back
     * (dealt under 15% of the damage they took and swung very little), the usual sign of an alt or a friend handing over Elo.
     */
    String unfair(int w, boolean forfeit) {
        if (forfeit) return null; // leaving is a loss, as always
        for (int i = 0; i < 2; i++) { if (fightSec[i] < 8) continue; double share = activeSec[i] / (double) fightSec[i];
            if (share < 0.3 || swings[i] < 3 && moved[i] < 6) return players[i].getName() + " was AFK (active " + Math.round(share * 100) + "% of the fight, " + swings[i] + " swings)"; }
        int l = 1 - w; double took = total[w];
        if (took < 1) took = 1; double secs = Math.max(1, fightSec[l]);
        if (fightSec[l] >= 6 && total[l] < 0.15 * Math.max(took, 20) && swings[l] / secs < 0.6) return players[l].getName() + " didn't fight back (dealt " + Math.round(total[l]) + " damage, " + swings[l] + " swings)";
        return null;
    }

    @Override public void died(Player p) { if (state != State.FIGHT) return; if (special != null && special.respawns(index(p))) { respawn(index(p)); return; } win(1 - index(p), null); }
    private void win(int w, String how) {
        score[w]++; lastWinner = w; state = State.BREAK; clock = 60;
        Player loser = players[1 - w];
        plugin.snapshot(players[w]); plugin.snapshot(loser); behind[w] = Math.max(behind[w], score[1 - w] - (score[w] - 1)); // how far down the round winner was
        burst(loser.getLocation()); deathSound(plugin, loser.getLocation(), players[w]); ghost(loser); players[w].setFireTicks(0);
        if (test != null && test.ft3() && toWin < 3 && players[w].getUniqueId().equals(test.testee())) { toWin = 3; for (Player p : players) p.sendMessage(Ui.line(players[w].getName() + " won a round, so this test is now FT3.", NamedTextColor.LIGHT_PURPLE)); }
        if (score[w] >= toWin) { finish(w, false); return; } // the last round: straight to the result, then the lobby
        for (Player p : players) { boolean won = p.equals(players[w]); Ui.title(p, Ui.banner(won ? "ROUND WON" : "ROUND LOST", won ? NamedTextColor.GREEN : NamedTextColor.RED, "\u2694"), Ui.score("Score: ", score[index(p)], score[1 - index(p)], how), 2, 35, 8); }
    }

    private boolean deathmatch; private final int[] behind = new int[2];
    /** Sumo, Spleef, The Bridge and Bed Fight: their own map and rules (null for every other gamemode). */
    private final Special special;
    /** Back to your own spawn with a fresh kit (The Bridge always, Bed Fight while your bed stands). */
    private void respawn(int i) {
        Player p = players[i]; TierNationPvP.fresh(p, GameMode.SURVIVAL); plugin.kits.give(p, kit); if (i == 0) teamWool(p);
        p.teleport(special.spawn(i), PlayerTeleportEvent.TeleportCause.PLUGIN); p.setFallDistance(0); p.setNoDamageTicks(40);
        Ui.title(p, Component.empty(), Component.text("Respawned", NamedTextColor.GRAY), 0, 20, 5); p.playSound(p, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f);
    }
    /** Lets a player break this block in this gamemode (snow in Spleef, the other bed in Bed Fight). */
    boolean specialBreak(Player p, org.bukkit.block.Block b) { return special != null && state == State.FIGHT && special.mayBreak(index(p), b); }
    /** A bed went: tell both, and that team stops coming back. */
    void bedBroken(org.bukkit.block.Block b) {
        if (special == null) return; int owner = special.bedBroken(b); if (owner < 0) return;
        players[owner].sendMessage(Special.bedLine(true)); players[1 - owner].sendMessage(Special.bedLine(false));
        for (Player p : players) { p.playSound(p, Sound.ENTITY_WITHER_DEATH, 0.5f, 1.4f); Ui.title(p, Component.empty(), Special.bedLine(p == players[owner]), 0, 30, 8); }
    }
    /** PvPHQ's chat card when a match is found: ranked or unranked, who, your record against them, your streak. */
    private void matchFound(Player p) {
        Player o = other(p); int[] rec = plugin.matchLog.record(plugin.auth.realName(p), plugin.auth.realName(o)); var r = plugin.rating(p, kit);
        TextColor gold = TextColor.color(0xF6C343);
        p.sendMessage(Component.text("\u2716 " + (ranked ? "RANKED" : "UNRANKED") + " MATCH \u2716", ranked ? gold : NamedTextColor.YELLOW, net.kyori.adventure.text.format.TextDecoration.BOLD).append(Component.text("  " + kit + " · " + arena.theme.title + " · first to " + toWin, NamedTextColor.DARK_GRAY).decoration(net.kyori.adventure.text.format.TextDecoration.BOLD, false)));
        p.sendMessage(Component.text(" \u2022 Opponent: ", NamedTextColor.GRAY).append(Component.text(o.getName(), NamedTextColor.WHITE)).append(ranked ? Component.text("  (" + rankText(o) + ")", NamedTextColor.DARK_GRAY) : Component.empty()));
        p.sendMessage(Component.text(" \u2022 Record: ", NamedTextColor.GRAY).append(Component.text(rec[0], NamedTextColor.GREEN)).append(Component.text(" - ", NamedTextColor.GRAY)).append(Component.text(rec[1], NamedTextColor.RED)));
        p.sendMessage(Component.text(" \u2022 Your Streak: ", NamedTextColor.GRAY).append(Component.text(r.streak, r.streak > 0 ? NamedTextColor.GOLD : NamedTextColor.WHITE)));
    }
    /** "LT4 | 52 TR", or how many placement games are left. */
    String rankText(Player p) { var r = plugin.rating(p, kit); return r.counted() < Elo.PLACEMENTS ? "Placements " + r.counted() + "/" + Elo.PLACEMENTS : Elo.rank(r.elo) + " | " + Elo.tr(r.elo) + " TR"; }
    /** One match report when the match ends, laid out like an announcement. [Click] opens that player's inventory as it was at the end. */
    private void report(int w, boolean forfeit) {
        Player win = players[w], lose = players[1 - w]; double hp = Math.round(Math.max(0, win.getHealth()) * 10) / 10.0;
        TextColor gold = TextColor.color(0xF6C343);
        Component bar = Component.text("                                        ", gold, net.kyori.adventure.text.format.TextDecoration.STRIKETHROUGH);
        Component head = Component.text("  \uD83C\uDFC6 MATCH REPORT ", gold, net.kyori.adventure.text.format.TextDecoration.BOLD)
            .append(Component.text((test != null ? "Tier test" : ranked ? "Ranked" : "Unranked") + " " + kit, NamedTextColor.GRAY).decoration(net.kyori.adventure.text.format.TextDecoration.BOLD, false));
        Component winner = Component.text("  Winner: ", NamedTextColor.GRAY).append(Component.text(win.getName(), NamedTextColor.GREEN)).append(Component.text(" (" + hp + " \u2764) ", NamedTextColor.RED)).append(click(win));
        Component loser = Component.text("  Loser: ", NamedTextColor.GRAY).append(Component.text(lose.getName(), NamedTextColor.RED)).append(Component.text(" ")).append(click(lose));
        Component sc = Component.text("  Score: ", NamedTextColor.GRAY).append(forfeit ? Component.text("Forfeit (" + score[w] + "-" + score[1 - w] + ")", NamedTextColor.WHITE) : Component.text(score[w] + "-" + score[1 - w], NamedTextColor.WHITE))
            .append(Component.text("  ·  first to " + toWin + "  ·  " + arena.theme.title, NamedTextColor.DARK_GRAY));
        for (Player p : players) { if (!p.isOnline()) continue; p.sendMessage(bar); p.sendMessage(head); p.sendMessage(winner); p.sendMessage(loser); p.sendMessage(sc); p.sendMessage(bar); }
    }
    private static Component click(Player p) { return Component.text("[Click]", NamedTextColor.AQUA).clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/matchinv " + p.getName())).hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(Component.text("See " + p.getName() + "'s inventory", NamedTextColor.GRAY))); }
    /** "Ranked Victory" plus placement progress, or the Elo change and rank once placed. */
    private void summary(Player p, boolean won, int before) {
        var r = plugin.rating(p, kit); int change = r.elo - before;
        p.sendMessage(Component.text("Ranked " + (won ? "Victory" : "Defeat"), won ? TextColor.color(0xF6C343) : NamedTextColor.RED, net.kyori.adventure.text.format.TextDecoration.BOLD));
        if (r.counted() <= Elo.PLACEMENTS && r.played() <= Elo.PLACEMENTS) {
            int left = Elo.PLACEMENTS - r.counted();
            p.sendMessage(Component.text(" \u2022 Placement Match: " + Math.min(r.counted(), Elo.PLACEMENTS) + "/" + Elo.PLACEMENTS, NamedTextColor.GRAY));
            p.sendMessage(Component.text(left > 0 ? " " + left + " placement match" + (left == 1 ? "" : "es") + " remaining..." : " Placed! You're " + Elo.rank(r.elo) + " in " + kit + ".", left > 0 ? NamedTextColor.GRAY : NamedTextColor.GREEN));
        } else {
            p.sendMessage(Component.text(" \u2022 Rating: ", NamedTextColor.GRAY).append(Component.text(r.elo, NamedTextColor.WHITE)).append(Component.text(" (" + (change >= 0 ? "+" : "") + change + ")", change >= 0 ? NamedTextColor.GREEN : NamedTextColor.RED)));
            p.sendMessage(Component.text(" \u2022 Rank: ", NamedTextColor.GRAY).append(Component.text(Elo.rank(r.elo), Ui.tierColor(Elo.rank(r.elo)))).append(Component.text(" | " + Elo.tr(r.elo) + " TR", NamedTextColor.WHITE)));
        }
        String note = plugin.perfNote.get(p.getUniqueId()); if (note != null) p.sendMessage(Component.text(" \u2022 Insight: ", NamedTextColor.GRAY).append(Component.text(note, NamedTextColor.AQUA)));
    }
    /** A few PvPHQ-style achievements, each unlocked once. */
    private void achievements(Player winner, int w, int[] eloBefore) {
        if (eloBefore[1] - eloBefore[0] >= 150) unlock(winner, "giant_slayer", "Giant Slayer", "Beat someone 150+ Elo above you");
        if (deathmatch) unlock(winner, "sweat_detected", "Sweat Detected", "Win a deathmatch");
        if (behind[w] >= 2) unlock(winner, "comeback", "Comeback King", "Win a match after being two rounds down");
        if (score[1 - w] == 0 && toWin >= 3) unlock(winner, "flawless", "Flawless", "Win a first to 3 without dropping a round");
    }
    private void unlock(Player p, String id, String name, String how) {
        var prof = plugin.profiles.of(p.getUniqueId(), null); if (prof.achievements == null) prof.achievements = new HashSet<>(); if (!prof.achievements.add(id)) return; plugin.profiles.touch();
        p.sendMessage(Component.text("\uD83C\uDFC6 Achievement Unlocked: ", TextColor.color(0xF6C343)).append(Component.text(name, NamedTextColor.GOLD).hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(Component.text(how, NamedTextColor.GRAY)))));
        p.playSound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.2f);
    }

    private void finish(int w, boolean forfeit) {
        if (state == State.OVER) return;
        state = State.OVER; clock = 20 * 3; // three seconds to pick, then everyone goes to spawn
        Player a = players[w], b = players[1 - w];
        report(w, forfeit); // one report for the whole match
        String result = Math.max(score[0], score[1]) + "-" + Math.min(score[0], score[1]);
        if (forfeit) result = "forfeit";
        Component away = toWin > 1 ? Ui.score("Final Score: ", score[w], score[1 - w], null) : Component.text("Teleporting to lobby...", NamedTextColor.WHITE), awayB = toWin > 1 ? Ui.score("Final Score: ", score[1 - w], score[w], null) : away;
        Ui.title(a, Ui.banner("VICTORY", NamedTextColor.GOLD, "\u2605"), forfeit ? Component.text("They left · Teleporting to lobby...", NamedTextColor.GRAY) : away, 2, 50, 8);
        if (b.isOnline()) Ui.title(b, Ui.banner("DEFEAT", NamedTextColor.RED, "\u2620"), forfeit ? Component.text("You left", NamedTextColor.GRAY) : awayB, 2, 50, 8);
        a.playSound(a, Sound.ITEM_GOAT_HORN_SOUND_0, 1, 1); if (b.isOnline()) b.playSound(b, Sound.ITEM_GOAT_HORN_SOUND_3, 1, 1); // winner: ponder, loser: feel
        for (Player p : players) if (p.isOnline() && plugin.session(p) == this) { ghost(p); var i = p.getInventory(); i.setItem(0, Ui.hotbar(Material.PAPER, "Requeue", (ranked ? "Ranked " : "") + kit + " again")); i.setItem(1, Ui.hotbar(Material.BARRIER, "Back to Lobby", "Go to spawn now")); i.setHeldItemSlot(0); }
        String unfair = ranked ? unfair(w, forfeit) : null; // AFK or throwing: nothing about this match may change ranked or Insight
        if (unfair == null) plugin.insight.finish(players, score, kit); // grade both players before Elo is worked out
        int[] before = {plugin.rating(players[0], kit).elo, plugin.rating(players[1], kit).elo};
        int[] eloBefore = {plugin.rating(a, kit).elo, plugin.rating(b, kit).elo};
        if (ranked) { plugin.rate(a, b, kit, unfair); if (test == null) for (Player p : players) if (!(forfeit && p.equals(b))) plugin.requeue(p, kit); } // no auto-requeue after a tier test
        if (ranked) { summary(a, true, eloBefore[0]); if (b.isOnline()) summary(b, false, eloBefore[1]); if (!forfeit) achievements(a, w, eloBefore); }
        if (!(forfeit && Math.max(score[0], score[1]) == 0)) { int[] now = {plugin.rating(players[0], kit).elo, plugin.rating(players[1], kit).elo}; // for the website's Matches page
            plugin.matchLog.add(new MatchLog.Entry(kit, ranked, plugin.auth.realName(players[0]), plugin.auth.realName(players[1]), score[0], score[1], now[0], now[1], ranked ? now[0] - before[0] : 0, ranked ? now[1] - before[1] : 0, System.currentTimeMillis())); }
    }
    /** After dying you stay where you died and can fly around and watch, but can't touch anything. */
    /** Kits carry blue wool; the red side builds with red. */
    static void teamWool(Player p) { var inv = p.getInventory(); for (int k = 0; k < inv.getSize(); k++) { var it = inv.getItem(k); if (it != null && it.getType() == Material.BLUE_WOOL) inv.setItem(k, new org.bukkit.inventory.ItemStack(Material.RED_WOOL, it.getAmount())); else if (it != null && it.getType() == Material.BLUE_TERRACOTTA) inv.setItem(k, new org.bukkit.inventory.ItemStack(Material.RED_TERRACOTTA, it.getAmount())); } }
    static void ghost(Player p) { TierNationPvP.fresh(p, GameMode.ADVENTURE); p.setAllowFlight(true); p.setFlying(true); p.setCollidable(false); }
    /** Both players punching in the cage skips the rest of the countdown. */
    void punch(Player p) {
        if (state == State.FIGHT) swings[index(p)]++;
        if (voting && state == State.COUNTDOWN) { int i = index(p); if (vote[i] == null && voteMenus[i] != null) p.openInventory(voteMenus[i].inv); return; } // the Haste vote first (punch to open it again)
        if (state != State.COUNTDOWN || clock <= 2 || ready[index(p)]) return;
        ready[index(p)] = true; p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.6f);
        if (ready[0] && ready[1]) { readyBar(); clock = Math.min(clock, 21); for (Player o : players) o.playSound(o, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 2f); } // both ticks show for a second, then the fight starts
        else readyBar();
    }
    /** PvPHQ's bar while you wait in the cage: PUNCH TO READY UP | you (✖), them (✔). */
    private void readyBar() {
        Component bar = Component.text(arena.gated() && special == null && !hole() ? "HIT THE GATE TO READY UP" : "PUNCH TO READY UP", TextColor.color(0xFFAA00), net.kyori.adventure.text.format.TextDecoration.BOLD)
            .append(Component.text(" | ", NamedTextColor.DARK_GRAY).decoration(net.kyori.adventure.text.format.TextDecoration.BOLD, false));
        for (int i = 0; i < 2; i++) bar = bar.append(Component.text((i == 0 ? "" : ", ") + players[i].getName() + " (", NamedTextColor.WHITE).decoration(net.kyori.adventure.text.format.TextDecoration.BOLD, false))
            .append(Component.text(ready[i] ? "\u2714" : "\u2716", ready[i] ? NamedTextColor.GREEN : NamedTextColor.RED).decoration(net.kyori.adventure.text.format.TextDecoration.BOLD, false))
            .append(Component.text(")", NamedTextColor.WHITE).decoration(net.kyori.adventure.text.format.TextDecoration.BOLD, false));
        for (Player p : players) p.sendActionBar(bar);
        for (UUID id : watchers) { Player w = Bukkit.getPlayer(id); if (w != null) w.sendActionBar(bar); }
    }
    @Override public boolean over() { return state == State.OVER; }
    /** The Requeue and Back to Lobby buttons after a match. */
    @Override public void button(Player p, Material m) {
        if (state != State.OVER || plugin.session(p) != this) return;
        plugin.noRequeue(p);
        if (m != Material.PAPER) { plugin.toLobby(p); return; }
        // Requeue: wait right here; if no match turns up within three seconds, off to spawn (still queued).
        plugin.detach(p); plugin.join(p, kit, ranked);
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline() && plugin.session(p) == null && p.getWorld().equals(arena.world()) && p.getLocation().distanceSquared(arena.at(0, 0, 0, 0)) < 300 * 300) plugin.toLobby(p); }, 60);
    }
    /** PvPHQ's death: the body bursts into dark red chunks and white bone bits with a crunch. */
    /** Death sounds: the killer picks one in Settings; everyone nearby hears it where the player died. */
    static final String[] DEATH_SOUNDS = {"Soul", "Thunder", "Anvil", "Wither", "Bell", "Firework", "Dragon", "Off"};
    static void deathSound(TierNationPvP plugin, Location l, Player killer) {
        for (Player v : l.getWorld().getPlayers()) if (v.getLocation().distanceSquared(l) < 64 * 64) deathSound(v, l, plugin.settings(v).deathSound);
    }
    /** Plays one death sound to one listener (their own pick from Settings). */
    static void deathSound(Player v, Location l, int choice) {
        switch (Math.floorMod(choice, DEATH_SOUNDS.length)) {
            case 0 -> { v.playSound(l, Sound.PARTICLE_SOUL_ESCAPE, 1.6f, 0.6f); v.playSound(l, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1f, 0.7f); }
            case 1 -> v.playSound(l, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.7f, 1.3f);
            case 2 -> v.playSound(l, Sound.BLOCK_ANVIL_LAND, 0.8f, 0.8f);
            case 3 -> v.playSound(l, Sound.ENTITY_WITHER_DEATH, 0.45f, 1.4f);
            case 4 -> { v.playSound(l, Sound.BLOCK_BELL_USE, 1f, 0.8f); v.playSound(l, Sound.BLOCK_BELL_RESONATE, 0.8f, 1f); }
            case 5 -> { v.playSound(l, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1f, 1f); v.playSound(l, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1f); }
            case 6 -> v.playSound(l, Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.4f);
            default -> {}
        }
    }
    static void burst(Location l) { // only the soul leaving, no sound
        World w = l.getWorld(); Location c = l.clone().add(0, 1, 0);
        w.spawnParticle(Particle.SOUL, c, 40, 0.35, 0.8, 0.35, 0.06); w.spawnParticle(Particle.SOUL_FIRE_FLAME, c, 24, 0.3, 0.7, 0.3, 0.04);
    }
    private void close() {
        state = State.OVER; clock = Integer.MAX_VALUE;
        for (Player p : players) if (plugin.session(p) == this) plugin.toLobby(p);
        for (UUID id : Set.copyOf(watchers)) { Player w = Bukkit.getPlayer(id); if (w != null && plugin.session(w) == null && (w.getGameMode() == GameMode.SPECTATOR || pov.containsKey(id))) { w.sendMessage(Ui.line("The match is over.", NamedTextColor.GRAY)); plugin.toLobby(w); } } watchers.clear();
        plugin.ended(this); arena.release();
    }

    @Override public void left(Player p) {
        if (state == State.LOADING) { other(p).sendMessage(Ui.bad(p.getName() + " left before the match began. No rating changed.")); close(); return; }
        plugin.noRequeue(p); if (state != State.OVER) finish(1 - index(p), true);
        plugin.toLobby(p);
    }
    @Override public void abort() { arena.reset(); state = State.OVER; clock = Integer.MAX_VALUE; }
}
