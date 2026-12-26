package za.tiernation.pvp;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;

/** All game rules that come from events. Only acts inside the PvP world. */
final class Events implements Listener {
    private static final int BUILD_LIMIT = ArenaWorld.FLOOR + 24;
    private final TierNationPvP plugin;
    Events(TierNationPvP plugin) { this.plugin = plugin; }
    private boolean ours(World w) { return w.equals(plugin.arenas.world); }
    private boolean staff(Player p) { return p.getGameMode() == GameMode.CREATIVE && p.hasPermission("tiernation.admin"); }

    @EventHandler public void join(PlayerJoinEvent e) {
        Player p = e.getPlayer(); Avatars.inject(p); plugin.profiles.of(p.getUniqueId(), p.getName()); plugin.boards.join(p); plugin.showTopBar(p); plugin.social.joined(p); plugin.toLobby(p); if (!plugin.auth.enabled()) Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) plugin.nicks.apply(p); }); Component name = plugin.roleBadge(p).append(Component.text(p.getName(), NamedTextColor.WHITE));
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) { plugin.tag(p); plugin.retagFor(p); } }, 20); // names as this player likes to see them
        e.joinMessage(Component.text("[+] ", NamedTextColor.GREEN).append(name)); p.sendMessage(Ui.line("Tip: right-click a player in spawn to duel them.", NamedTextColor.GRAY));
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline() && plugin.session(p) == null) Ui.title(p, Component.text("TIERSHQ", net.kyori.adventure.text.format.TextColor.color(0xFF3B3B), net.kyori.adventure.text.format.TextDecoration.BOLD), name, 6, 40, 12); }, 30);
    }
    @EventHandler public void quit(PlayerQuitEvent e) { jumpedAt.remove(e.getPlayer().getUniqueId()); plugin.leave(e.getPlayer()); plugin.insight.quit(e.getPlayer()); plugin.social.quit(e.getPlayer()); plugin.boards.quit(e.getPlayer()); e.quitMessage(Component.text("[-] ", NamedTextColor.RED).append(Component.text(e.getPlayer().getName(), NamedTextColor.GRAY))); }
    @EventHandler public void respawn(PlayerRespawnEvent e) { e.setRespawnLocation(plugin.arenas.lobby()); Bukkit.getScheduler().runTask(plugin, () -> { if (plugin.session(e.getPlayer()) == null) plugin.toLobby(e.getPlayer()); }); }
    @EventHandler(ignoreCancelled = true) public void chat(AsyncChatEvent e) {
        // Chat runs off the main thread, so use the tab name that was prepared on it.
        Component[] names = plugin.chatNames.getOrDefault(e.getPlayer().getUniqueId(), new Component[]{e.getPlayer().name(), e.getPlayer().name()});
        // Every match has its own private chat: only the players in it see it, and they don't get the lobby's chat while fighting.
        Session mine = plugin.session(e.getPlayer()); boolean inMatch = privateChat(mine);
        e.viewers().removeIf(v -> v instanceof Player o && (inMatch ? plugin.session(o) != mine : privateChat(plugin.session(o))));
        Component tag = inMatch ? Component.text("[Match] ", NamedTextColor.GOLD) : Component.empty();
        e.renderer((source, display, message, viewer) -> tag.append(viewer instanceof Player v && plugin.pack != null && plugin.pack.has(v) ? names[1] : names[0]).append(Component.text(": ", NamedTextColor.DARK_GRAY)).append(message.colorIfAbsent(NamedTextColor.WHITE)));
    }
    static boolean privateChat(Session s) { return s instanceof Match || s instanceof TeamFight; }
    /** Pushes old chat off the screen, so a match chat starts empty. */
    static void clearChat(Player p) { for (int i = 0; i < 100; i++) p.sendMessage(Component.empty());
    }

    /* ---------- fighting ---------- */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true) public void damage(EntityDamageEvent e) {
        if (!ours(e.getEntity().getWorld())) return;
        Entity attacker = e instanceof EntityDamageByEntityEvent by ? (by.getDamager() instanceof EnderCrystal && by.getDamageSource().getCausingEntity() != null ? by.getDamageSource().getCausingEntity() : source(by.getDamager())) : null; // a crystal counts as whoever blew it
        if (e.getEntity() instanceof Player victim) { Session s = plugin.session(victim); if (s == null || !s.damage(victim, e, attacker)) e.setCancelled(true); return; }
        if (!(e.getEntity() instanceof Mannequin) && !(e.getEntity() instanceof Slime)) return;
        if (e instanceof EntityDamageByEntityEvent by && attacker instanceof Player p && plugin.session(p) != null && plugin.session(p).owns(e.getEntity())) plugin.session(p).hit(p, by); else e.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void dealt(EntityDamageEvent e) { if (e.getEntity() instanceof Player p && plugin.session(p) instanceof Match m) m.dealt(p, e.getFinalDamage()); }
    private static Entity source(Entity e) {
        if (e instanceof Projectile p && p.getShooter() instanceof Entity s) return s;
        if (e instanceof TNTPrimed t && t.getSource() != null) return t.getSource();
        if (e instanceof AreaEffectCloud c && c.getSource() instanceof Entity s) return s;
        return e;
    }
    /** Crystal optimiser: the crystal you hit disappears on your screen straight away instead of after the server's next update. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void crystal(PrePlayerAttackEntityEvent e) {
        if (e.getAttacked() instanceof org.bukkit.entity.EnderCrystal c && plugin.settings(e.getPlayer()).crystalFast && plugin.session(e.getPlayer()) != null) e.getPlayer().hideEntity(plugin, c);
    }
    /**
     * Wind charge resets (minemen tech): your own wind charge bursting under your feet while you fall.
     * On: it stops the fall and clears fall damage. Off: it does nothing to your fall.
     */
    /** The burst was below you (up to 4 blocks down, as you fall fast) and close enough sideways. */
    static boolean underFeet(Player p, Location hit) { Location l = p.getLocation(); return Math.hypot(hit.getX() - l.getX(), hit.getZ() - l.getZ()) < 3.5 && hit.getY() <= l.getY() + 0.8 && hit.getY() > l.getY() - 9; }
    /** Players who threw a wind charge downwards while in the air, until when (ms). If they land before it bursts, the landing counts as the reset. */
    private final java.util.Map<java.util.UUID, Long> resetPending = new java.util.HashMap<>();
    /** A wind charge reset: the fall stops dead (no launch back up), fall damage is gone, sideways speed is kept. */
    static void stopFall(Player p) { org.bukkit.util.Vector v = p.getVelocity(); p.setFallDistance(0); p.setVelocity(v.setY(0)); }
    private static void bounce(Player p) { stopFall(p); }
    /**
     * The Minemen wind charge reset: in the air, fire a wind charge down (under your feet) and your fall is cancelled. You hang for a
     * short beat (wind-reset.hold-ticks, height held only) and keep part of your sideways speed (wind-reset.keep-sideways), so you
     * stall without freezing. Fall damage is gone. The charge is used up on the spot (no launch). A hit or landing ends the hold.
     */
    static final float STALL_PITCH = 80; // look (nearly) straight down: 90 is straight down
    /** Wind charges thrown in the air without looking down: never a reset, even if they burst under you. */
    private final java.util.Set<java.util.UUID> shallow = new java.util.HashSet<>();
    /** Jump + wind charge is the normal boost, never a reset: a jump in the last JUMP_GRACE ticks means vanilla wind charges. */
    static final int JUMP_GRACE = 10;
    private final java.util.Map<java.util.UUID, Integer> jumpedAt = new java.util.HashMap<>();
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void jumpSeen(com.destroystokyo.paper.event.player.PlayerJumpEvent e) { jumpedAt.put(e.getPlayer().getUniqueId(), Bukkit.getCurrentTick()); }
    private boolean justJumped(Player p) { Integer t = jumpedAt.get(p.getUniqueId()); return t != null && Bukkit.getCurrentTick() - t <= JUMP_GRACE; }
    private final java.util.Set<java.util.UUID> stalling = new java.util.HashSet<>();
    /** Our own reset (kept, off by default): wind-reset.builtin: true turns it back on in place of the WindCharge Reset rules. */
    private boolean builtin() { return plugin.getConfig().getBoolean("wind-reset.builtin", false); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void windThrown(ProjectileLaunchEvent e) {
        if (!builtin()) return;
        if (!(e.getEntity() instanceof org.bukkit.entity.WindCharge charge) || !(e.getEntity().getShooter() instanceof Player p) || p.isOnGround() || p.isGliding() || p.isInWater() || p.isInsideVehicle()) return;
        Session s = plugin.session(p); if (s == null || !Boolean.TRUE.equals(s.windResets())) return;
        if (p.getLocation().getPitch() < STALL_PITCH) { shallow.add(charge.getUniqueId()); return; }
        if (plugin.catcher.recentPearl(p)) return; // a wind charge right after your own pearl is a pearl catch, not a reset
        if (justJumped(p)) return; // jump + wind charge: the normal boost
        Location feet = p.getLocation(); charge.remove(); // used up right under you: no burst, no launch
        // Removing it makes the game treat the throw as failed (no item used, no cooldown), so use it up here like a real throw
        boolean main = p.getInventory().getItemInMainHand().getType() == Material.WIND_CHARGE;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            p.setCooldown(Material.WIND_CHARGE, 10);
            if (p.getGameMode() == org.bukkit.GameMode.CREATIVE) return;
            var inv = p.getInventory(); var it = main ? inv.getItemInMainHand() : inv.getItemInOffHand();
            if (it.getType() != Material.WIND_CHARGE) { it = main ? inv.getItemInOffHand() : inv.getItemInMainHand(); if (it.getType() != Material.WIND_CHARGE) return; }
            it.setAmount(it.getAmount() - 1);
        });
        p.getWorld().spawnParticle(Particle.GUST_EMITTER_SMALL, feet.clone().add(0, -0.3, 0), 1); p.getWorld().playSound(feet, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 0.9f, 1.15f);
        stall(p);
    }
    private void stall(Player p) {
        java.util.UUID id = p.getUniqueId(); if (!stalling.add(id)) return;
        int hold = Math.max(0, plugin.getConfig().getInt("wind-reset.hold-ticks", 6)); double keep = Math.clamp(plugin.getConfig().getDouble("wind-reset.keep-sideways", 0.6), 0, 1);
        org.bukkit.util.Vector v0 = p.getVelocity(); p.setFallDistance(0); p.setVelocity(new org.bukkit.util.Vector(v0.getX() * keep, Math.max(0, Math.min(v0.getY(), 0.1)), v0.getZ() * keep));
        int hurtAt = p.getNoDamageTicks();
        new org.bukkit.scheduler.BukkitRunnable() { int t = 0, lastHurt = hurtAt;
            @Override public void run() {
                org.bukkit.util.Vector v = p.getVelocity(); int nd = p.getNoDamageTicks(); boolean hit = nd > lastHurt && nd >= 9; lastHurt = nd; // a hit sets the hurt timer: real knockback ends the hold
                if (++t > hold || !p.isOnline() || p.isOnGround() || plugin.session(p) == null || hit) { stalling.remove(id); p.setFallDistance(0); cancel(); return; }
                p.setVelocity(new org.bukkit.util.Vector(v.getX(), 0, v.getZ())); p.setFallDistance(0); // hold your height only: you still drift sideways
            }
        }.runTaskTimer(plugin, 1, 1);
    }
    /** Safety net: landed before your downward wind charge burst? No fall damage, and the bounce, exactly as if it had. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true) public void windLanding(EntityDamageEvent e) {
        if (!builtin() || e.getCause() != EntityDamageEvent.DamageCause.FALL || !(e.getEntity() instanceof Player p)) return;
        Long until = resetPending.remove(p.getUniqueId()); if (until == null || until < System.currentTimeMillis()) return;
        Session s = plugin.session(p); if (s == null || !Boolean.TRUE.equals(s.windResets())) return;
        e.setCancelled(true); Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) bounce(p); });
    }
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void windReset(org.bukkit.event.entity.ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof org.bukkit.entity.WindCharge w) || !(w.getShooter() instanceof Player p)) return;
        if (shallow.remove(w.getUniqueId())) return; // not looking down when thrown: a normal wind charge
        Session s = plugin.session(p); if (s == null || !underFeet(p, w.getLocation())) return;
        if (p.isOnGround() && !resetPending.containsKey(p.getUniqueId())) return;
        resetPending.remove(p.getUniqueId());
        Boolean on = s.windResets(); if (on == null) return; // not a resets match: wind charges are vanilla
        if (Boolean.TRUE.equals(on) && !builtin()) return; // the WindCharge Reset rules handle resets now (WindChargeReset)
        if (justJumped(p)) return; // jump + wind charge under your feet: the normal boost, untouched
        if (Boolean.TRUE.equals(on) && !p.isOnGround()) { // thrown looking down but it burst under you a moment later: same reset, no launch
            resetPending.remove(p.getUniqueId()); Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) stall(p); }); return; }
        org.bukkit.util.Vector before = p.getVelocity(); float fall = p.getFallDistance();
        if (Boolean.FALSE.equals(on)) { Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) { p.setVelocity(before); p.setFallDistance(fall + 0.5f); } }); return; }
        // Minemen tech, every time: the fall stops dead, fall damage is gone, and you get the bounce even if the burst was a bit far.
        p.setFallDistance(0);
        Runnable reset = () -> { if (p.isOnline()) bounce(p); };
        Bukkit.getScheduler().runTask(plugin, reset); Bukkit.getScheduler().runTaskLater(plugin, reset, 1); Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) p.setFallDistance(0); }, 2);
    }
    /** Wind charge optimiser: when your own wind charge bursts next to you, you get the full boost however far off-centre it was or how laggy it is. */
    @EventHandler(ignoreCancelled = true) public void windBoost(org.bukkit.event.entity.ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof org.bukkit.entity.WindCharge w) || !(w.getShooter() instanceof Player p) || !plugin.settings(p).windBoost || plugin.session(p) == null) return;
        if (plugin.session(p).windResets() != null && !p.isOnGround() && !justJumped(p) && underFeet(p, w.getLocation())) return; // a resets match, under your feet in the air: a reset (or resets off), never a boost
        Location hit = w.getLocation(); org.bukkit.util.Vector dir = p.getLocation().add(0, 0.9, 0).toVector().subtract(hit.toVector()); double d = dir.length();
        if (d > 2.6 || d < 1e-3) return;
        org.bukkit.util.Vector push = dir.normalize().multiply(1.15);
        Bukkit.getScheduler().runTask(plugin, () -> { if (!p.isOnline()) return; org.bukkit.util.Vector v = p.getVelocity();
            p.setVelocity(new org.bukkit.util.Vector(Math.abs(v.getX()) > Math.abs(push.getX()) ? v.getX() : push.getX(), Math.max(v.getY(), push.getY()), Math.abs(v.getZ()) > Math.abs(push.getZ()) ? v.getZ() : push.getZ())); });
    }
    /**
     * Axe stun: the hit that breaks a shield leaves the defender open, so the next hit (the second click) lands as a fresh hit
     * with full damage and full upward knockback, as in vanilla. Paper otherwise counts the blocked hit as damage taken and the
     * follow-up lands inside the hurt cooldown with no knockback.
     */
    /**
     * Axes break a raised shield instantly, the same way the stun slam bot's shield goes down. Vanilla only counts a shield as
     * blocking a quarter second after it's raised (and Paper only breaks it when the hit gets past the hurt cooldown), so axe hits
     * on a freshly raised shield went straight through or did nothing. Here: shield up and facing you = the axe hit is blocked and
     * the shield is disabled on that same hit, no delay, ready for the mace (stun slam).
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void axeOnShield(PrePlayerAttackEntityEvent e) {
        Player p = e.getPlayer(); if (!(e.getAttacked() instanceof Player v) || !ours(p.getWorld()) || plugin.session(v) == null) return;
        org.bukkit.inventory.ItemStack held = v.getActiveItem(); boolean raised = v.isHandRaised() && held != null && held.getType() != Material.AIR && (held.getType() == Material.SHIELD || held.hasData(io.papermc.paper.datacomponent.DataComponentTypes.BLOCKS_ATTACKS));
        if (!raised && !v.isBlocking()) return;
        var weapon = p.getInventory().getItemInMainHand().getData(io.papermc.paper.datacomponent.DataComponentTypes.WEAPON);
        float seconds = weapon != null ? weapon.disableBlockingForSeconds() : p.getInventory().getItemInMainHand().getType().name().endsWith("_AXE") ? 5 : 0;
        if (seconds <= 0) return;
        org.bukkit.util.Vector look = v.getLocation().getDirection().setY(0), from = p.getLocation().toVector().subtract(v.getLocation().toVector()).setY(0); // only hits from in front are blocked
        if (look.lengthSquared() < 1e-6 || from.lengthSquared() < 1e-6 || look.normalize().dot(from.normalize()) < 0) return;
        Material shield = held != null && held.getType() != Material.AIR ? held.getType() : Material.SHIELD;
        e.setCancelled(true); // the shield takes this hit, like the bot's
        v.setCooldown(shield, Math.round(seconds * 20)); v.clearActiveItem();
        try { v.playEffect(org.bukkit.EntityEffect.SHIELD_BREAK); } catch (Throwable ignored) {} // tells every client right away, like vanilla's own disable
        plugin.insight.shieldDisabled(p, v); // this hit is ours, so vanilla's disable event never fires: count it for Insight here
        v.getWorld().playSound(v.getLocation(), Sound.ITEM_SHIELD_BREAK, 1, 0.8f + (float) Math.random() * 0.4f);
        v.setNoDamageTicks(0); v.setLastDamage(0); // the follow-up (mace) lands as a full hit
        p.resetCooldown(); // the axe swing still used its charge
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void stun(io.papermc.paper.event.player.PlayerShieldDisableEvent e) {
        Player v = e.getPlayer(); if (!ours(v.getWorld()) || plugin.session(v) == null) return;
        Bukkit.getScheduler().runTask(plugin, () -> { if (v.isOnline()) { v.setNoDamageTicks(0); v.setLastDamage(0); } });
    }
    @EventHandler public void attack(PrePlayerAttackEntityEvent e) {
        if (!ours(e.getPlayer().getWorld())) return;
        Session s = plugin.session(e.getPlayer());
        if (s == null) { if (plugin.lobby.use(e.getPlayer(), e.getAttacked()) || !staff(e.getPlayer())) e.setCancelled(true); }
        else if (s.attacked(e.getPlayer(), e.getAttacked())) e.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGH) public void death(PlayerDeathEvent e) {
        Session s = plugin.session(e.getPlayer()); if (!ours(e.getPlayer().getWorld())) return;
        // Cancelling keeps the player in the arena: no death screen, no dropped items.
        e.setCancelled(true); e.setReviveHealth(20);
        if (s != null) s.died(e.getPlayer()); else plugin.toLobby(e.getPlayer());
    }
    @EventHandler public void botDeath(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof Mannequin) || !ours(e.getEntity().getWorld())) return;
        e.getDrops().clear(); e.setDroppedExp(0);
        for (Player p : Bukkit.getOnlinePlayers()) { Session s = plugin.session(p); if (s != null && s.owns(e.getEntity())) { s.botDied(); break; } }
    }
    @EventHandler(ignoreCancelled = true) public void launch(ProjectileLaunchEvent e) {
        if (!(e.getEntity().getShooter() instanceof Player p) || !ours(p.getWorld())) return;
        Session s = plugin.session(p);
        if (s == null && e.getEntity() instanceof org.bukkit.entity.WindCharge && plugin.flightItems(p)) return; // spawn toys fly
        if (s == null || !s.active(p)) { e.setCancelled(true); return; }
        s.launched(e.getEntity()); plugin.catcher.launched(p, e.getEntity());
    }
    @EventHandler(ignoreCancelled = true) public void teleport(PlayerTeleportEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL && e.getCause() != PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT) return;
        if (!ours(e.getFrom().getWorld())) return;
        Session s = plugin.session(e.getPlayer()); if (s == null || !s.active(e.getPlayer()) || !(s instanceof StunBot sb ? sb.inside(e.getTo()) : s.arena().inside(e.getTo()))) e.setCancelled(true);
    }

    /** Punching in the drop cage: both players ready skips the countdown. */
    /** Rod combos: a fishing hook hit a training bot. */
    @EventHandler(ignoreCancelled = true) public void hooked(org.bukkit.event.entity.ProjectileHitEvent e) { if (e.getEntity() instanceof FishHook h && h.getShooter() instanceof Player p && e.getHitEntity() != null && plugin.session(p) instanceof Training t && t.owns(e.getHitEntity())) t.rodded(); }
    /** Crystal popping: a training bot's totem went off. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void pop(org.bukkit.event.entity.EntityResurrectEvent e) { Training t = plugin.trainingOf(e.getEntity()); if (t != null) t.totemPopped(); for (Player p : e.getEntity().getWorld().getPlayers()) if (plugin.session(p) instanceof BotFight b && b.owns(e.getEntity())) b.botPopped();  if (e.getEntity() instanceof Player p && plugin.session(p) != null) { String kit = plugin.session(p).kit(); Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline() && plugin.session(p) != null) Kits.kitEffects(p, kit); }); } }
    /** Training: W/S/A/D straight from the client, and real jumps. */
    @EventHandler public void input(org.bukkit.event.player.PlayerInputEvent e) { if (plugin.session(e.getPlayer()) instanceof Training t) t.input(e.getInput());
        if (e.getInput().isSneak()) { Match w = plugin.watching(e.getPlayer()); if (w != null) { java.util.UUID t = w.pov.remove(e.getPlayer().getUniqueId()); if (t != null) Match.unwatch(plugin, e.getPlayer(), t, true); } } } // sneak: stop watching their screen, fly free
    private boolean eyes(Player p) { Match m = plugin.watching(p); return m != null && m.pov.containsKey(p.getUniqueId()); }
    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST) public void eyesUse(PlayerInteractEvent e) { if (eyes(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST) public void eyesUseOn(org.bukkit.event.player.PlayerInteractEntityEvent e) { if (eyes(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST) public void eyesDrop(PlayerDropItemEvent e) { if (eyes(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST) public void eyesSwap(org.bukkit.event.player.PlayerSwapHandItemsEvent e) { if (eyes(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST) public void eyesScroll(org.bukkit.event.player.PlayerItemHeldEvent e) { if (eyes(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST) public void eyesClick(org.bukkit.event.inventory.InventoryClickEvent e) { if (e.getWhoClicked() instanceof Player p && eyes(p)) e.setCancelled(true); }
    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST) public void eyesDrag(org.bukkit.event.inventory.InventoryDragEvent e) { if (e.getWhoClicked() instanceof Player p && eyes(p)) e.setCancelled(true); }
    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST) public void eyesEat(org.bukkit.event.player.PlayerItemConsumeEvent e) { if (eyes(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST) public void eyesHit(org.bukkit.event.entity.EntityDamageByEntityEvent e) { if (e.getDamager() instanceof Player p && eyes(p) || e.getEntity() instanceof Player v && eyes(v)) e.setCancelled(true); }
    /** A wind charge that flies straight into the pearl it's chasing (or bursts right beside it) is a pearl catch, not a burst. */
    @EventHandler(priority = org.bukkit.event.EventPriority.LOW, ignoreCancelled = true) public void pearlCaught(org.bukkit.event.entity.ProjectileHitEvent e) {
        if (e.getEntity() instanceof EnderPearl pearl && e.getHitEntity() instanceof WindCharge wc) { if (plugin.catcher.hit(wc, pearl, pearl.getLocation())) e.setCancelled(true); return; } // the pearl ran into the charge: same thing
        if (!(e.getEntity() instanceof WindCharge c)) return;
        Location where = e.getHitBlock() != null ? c.getLocation() : e.getHitEntity() != null ? e.getHitEntity().getLocation() : c.getLocation();
        if (plugin.catcher.hit(c, e.getHitEntity(), where)) e.setCancelled(true);
    }
    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST) public void eyesPassThrough(org.bukkit.event.entity.ProjectileHitEvent e) { if (e.getHitEntity() instanceof Player v && eyes(v)) e.setCancelled(true); }
    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true) public void eyesSwing(org.bukkit.event.player.PlayerAnimationEvent e) {
        Match m = plugin.watching(e.getPlayer()) == null && plugin.session(e.getPlayer()) instanceof Match x ? x : null; if (m == null || m.pov.isEmpty()) return;
        for (var en : m.pov.entrySet()) if (en.getValue().equals(e.getPlayer().getUniqueId())) { Player w = Bukkit.getPlayer(en.getKey()); if (w != null) w.swingMainHand(); } }
    @EventHandler public void startWatch(com.destroystokyo.paper.event.player.PlayerStartSpectatingEntityEvent e) {
        Match w = plugin.watching(e.getPlayer()); if (w != null && e.getNewSpectatorTarget() instanceof Player t && plugin.session(t) == w) { e.setCancelled(true); Bukkit.getScheduler().runTask(plugin, () -> { if (e.getPlayer().isOnline() && plugin.watching(e.getPlayer()) == w) { w.watchScreen(e.getPlayer(), t); e.getPlayer().sendMessage(TierNationPvP.spectateHelp(t)); } }); } }
    @EventHandler public void jumped(com.destroystokyo.paper.event.player.PlayerJumpEvent e) { if (plugin.session(e.getPlayer()) instanceof Training t) t.jumped(); }
    @EventHandler public void punch(PlayerAnimationEvent e) { if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return; Session s = plugin.session(e.getPlayer()); if (s instanceof Match m) m.punch(e.getPlayer()); else if (s instanceof BotFight b) b.punch(); else if (s instanceof TeamFight f) f.punch(e.getPlayer()); else if (s instanceof Training t) t.swing(); }
    @EventHandler public void slotChange(PlayerItemHeldEvent e) { if (plugin.session(e.getPlayer()) instanceof Training t) t.slot(); }
    /** F in a drill: reset. Right-click a floating drill button. */
    @EventHandler public void resetKey(PlayerSwapHandItemsEvent e) { if (plugin.session(e.getPlayer()) instanceof Training t && !t.usesF()) { e.setCancelled(true); t.resetKey(); } }
    @EventHandler(priority = EventPriority.LOW) public void drillButton(PlayerInteractEntityEvent e) { if (e.getRightClicked() instanceof Interaction && plugin.session(e.getPlayer()) instanceof Training t && t.button(e.getPlayer(), e.getRightClicked())) e.setCancelled(true); }

    /* ---------- hands and menus ---------- */
    @EventHandler public void interact(PlayerInteractEvent e) {
        Player p = e.getPlayer(); if (!ours(p.getWorld()) || staff(p)) return;
        if (plugin.customKits.building(p)) { if (!CustomKits.opens(e)) e.setCancelled(true); return; }
        Session s = plugin.session(p);
        if (s != null && s.over() && e.getAction().isRightClick() && e.getItem() != null && (e.getItem().getType() == Material.PAPER || e.getItem().getType() == Material.BARRIER)) { e.setCancelled(true); Material type = e.getItem().getType(); Bukkit.getScheduler().runTask(plugin, () -> s.button(p, type)); return; }
        if (s != null && e.getClickedBlock() != null && e.getClickedBlock().getType() == Material.SPRUCE_FENCE && s.arena() != null && s.arena().gated()) e.setUseInteractedBlock(Event.Result.DENY); // the start gates open and shut on their own
        if (s != null) { if (!s.active(p)) { e.setUseItemInHand(Event.Result.DENY); e.setUseInteractedBlock(Event.Result.DENY); } return; }
        if (e.getItem() != null && e.getAction().isRightClick() && e.getItem().getType() == Material.FEATHER && plugin.flightItems(p)) { e.setCancelled(true); plugin.takeOffElytra(p); return; }
        if (e.getItem() != null && e.getAction().isRightClick() && (e.getItem().getType() == Material.WIND_CHARGE || e.getItem().getType() == Material.ELYTRA) && plugin.flightItems(p)) { e.setUseInteractedBlock(Event.Result.DENY); return; } // spawn toys
        e.setCancelled(true);
        if (e.getAction().isRightClick() && e.getItem() != null) { switch (e.getItem().getType()) { case IRON_SWORD -> Ui.queue(plugin, p, Ui.lastRanked(p)); case GOLDEN_SWORD -> Ui.queue(plugin, p, true); case COMPASS -> Ui.settings(plugin, p); case DIAMOND_SWORD -> Ui.play(plugin, p); case NETHERITE_AXE -> Ui.duelPlayers(plugin, p); case NETHER_STAR -> Ui.ffa(plugin, p); case GOAT_HORN -> plugin.social.partyMenu(p); case PLAYER_HEAD -> plugin.social.friendsMenu(p); case CHEST -> plugin.customKits.menu(p); case ZOMBIE_HEAD -> Ui.bot(plugin, p, 3); case BOOK -> plugin.editor.list(p); case TARGET -> Ui.train(plugin, p); case GOLD_INGOT -> Ui.top(plugin, p); case COMPARATOR -> Ui.settings(plugin, p); default -> {} } }
    }
    @EventHandler(ignoreCancelled = true) public void npc(PlayerInteractEntityEvent e) { if (e.getHand() == org.bukkit.inventory.EquipmentSlot.HAND && ours(e.getPlayer().getWorld()) && plugin.session(e.getPlayer()) == null && plugin.lobby.use(e.getPlayer(), e.getRightClicked())) e.setCancelled(true); else if (e.getHand() == org.bukkit.inventory.EquipmentSlot.HAND && ours(e.getPlayer().getWorld()) && e.getRightClicked() instanceof Player t && plugin.session(e.getPlayer()) == null && plugin.session(t) == null && !t.hasMetadata("NPC")) { e.setCancelled(true); Ui.duelKit(plugin, e.getPlayer(), t); } } // right-click a player in spawn to duel them
    @EventHandler public void click(InventoryClickEvent e) {
        if (e.getInventory().getHolder() instanceof Ui.Menu m) { if (m.editor != null && plugin.editor.allowed(e)) return; e.setCancelled(true); var run = e.getClickedInventory() == m.inv ? m.clicks.get(e.getSlot()) : null; if (run != null) Bukkit.getScheduler().runTask(plugin, () -> run.accept(e.getClick())); return; }
        if (e.getWhoClicked() instanceof Player p && ours(p.getWorld()) && plugin.session(p) == null && !staff(p) && !plugin.customKits.building(p)) e.setCancelled(true);
    }
    /** The server's own /restart only stops it on Windows, so ours runs instead. */
    @EventHandler(priority = EventPriority.LOWEST) public void restart(PlayerCommandPreprocessEvent e) { String m = e.getMessage().trim().toLowerCase(java.util.Locale.ROOT); if ((m.equals("/restart") || m.equals("/minecraft:restart") || m.equals("/bukkit:restart") || m.equals("/spigot:restart")) && e.getPlayer().hasPermission("tiernation.admin")) { e.setCancelled(true); plugin.restart(); } }
    @EventHandler public void consoleRestart(org.bukkit.event.server.ServerCommandEvent e) { if (e.getCommand().trim().equalsIgnoreCase("restart")) { e.setCancelled(true); plugin.restart(); } }
    @EventHandler public void close(InventoryCloseEvent e) { if (e.getInventory().getHolder() instanceof Ui.Menu m && m.editor != null && e.getPlayer() instanceof Player p) plugin.editor.closed(p, m); }
    /** Shows what the item in your hand does. */
    @EventHandler public void hold(PlayerItemHeldEvent e) { Player p = e.getPlayer(); if (!ours(p.getWorld()) || plugin.session(p) != null || plugin.queue.entry(p.getUniqueId()) != null) return; var i = p.getInventory().getItem(e.getNewSlot()); if (i != null && i.hasItemMeta() && i.getItemMeta().hasDisplayName()) p.sendActionBar(i.getItemMeta().displayName().append(Component.text(" - " + Glyphs.caps("[right click]"), NamedTextColor.GRAY))); }
    @EventHandler public void drag(InventoryDragEvent e) { if (e.getInventory().getHolder() instanceof Ui.Menu) e.setCancelled(true); }
    @EventHandler public void swap(PlayerSwapHandItemsEvent e) { if (plugin.session(e.getPlayer()) instanceof StunBot s) { e.setCancelled(true); s.restart(true); return; } swapLobby(e); }
    private void swapLobby(PlayerSwapHandItemsEvent e) { if (ours(e.getPlayer().getWorld()) && plugin.session(e.getPlayer()) == null && !staff(e.getPlayer())) e.setCancelled(true); }
    /** Items dropped in the kit room vanish straight away. */
    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true) public void kitRoomDrop(PlayerDropItemEvent e) { if (CustomKits.inRoom(e.getItemDrop().getLocation())) e.getItemDrop().remove(); }
    @EventHandler(ignoreCancelled = true) public void kitRoomItem(org.bukkit.event.entity.ItemSpawnEvent e) { if (CustomKits.inRoom(e.getLocation())) e.setCancelled(true); }
    @EventHandler public void drop(PlayerDropItemEvent e) { Session s = plugin.session(e.getPlayer()); if (ours(e.getPlayer().getWorld()) && !staff(e.getPlayer()) && !(s instanceof Match m && m.active(e.getPlayer())) && !CustomKits.inRoom(e.getPlayer().getLocation())) e.setCancelled(true); }
    @EventHandler public void food(FoodLevelChangeEvent e) { if (e.getEntity() instanceof Player p && ours(p.getWorld()) && !(plugin.session(p) instanceof Match || plugin.session(p) instanceof Ffa || plugin.session(p) instanceof TeamFight t && !t.over())) e.setCancelled(true); } // hunger is real in fights and FFA

    /** Anchor speed drill: right-clicking a charged anchor with anything but glowstone blows it (overworld). */
    @EventHandler(priority = EventPriority.MONITOR) public void anchorUse(PlayerInteractEvent e) {
        if (e.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK || e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND || e.getClickedBlock() == null || e.getClickedBlock().getType() != Material.RESPAWN_ANCHOR) return;
        if (!(plugin.session(e.getPlayer()) instanceof Training t) || !(e.getClickedBlock().getBlockData() instanceof org.bukkit.block.data.type.RespawnAnchor a) || a.getCharges() == 0) return;
        if (e.getItem() != null && e.getItem().getType() == Material.GLOWSTONE) return; // that charges it
        t.anchorBlown(e.getClickedBlock());
    }
    /* ---------- the map: only blocks placed this round can be broken, and everything is put back ---------- */
    private ArenaWorld.Arena arenaAt(Block b) { for (Player p : b.getWorld().getPlayers()) { Session s = plugin.session(p); if (s != null && s.arena().slot == ArenaWorld.slotAt(b.getX(), b.getZ())) return s.arena(); } return null; }
    private boolean mayBuild(Player p, Block b) { Session s = plugin.session(p); return s != null && s.building() && s.active(p) && b.getY() <= BUILD_LIMIT && s.arena().inside(b.getLocation()); }
    @EventHandler(ignoreCancelled = true) public void place(BlockPlaceEvent e) {
        if (!ours(e.getBlock().getWorld()) || staff(e.getPlayer())) return;
        if (!mayBuild(e.getPlayer(), e.getBlock())) { e.setCancelled(true); return; }
        if (e instanceof BlockMultiPlaceEvent multi) for (BlockState st : multi.getReplacedBlockStates()) plugin.session(e.getPlayer()).arena().remember(st.getBlock(), st.getBlockData(), true);
        else plugin.session(e.getPlayer()).arena().remember(e.getBlock(), e.getBlockReplacedState().getBlockData(), true);
        if (plugin.session(e.getPlayer()) instanceof Training t) t.placed(e.getBlock());
        if (e.getBlock().getType() == Material.TNT && "Creeper".equals(plugin.session(e.getPlayer()).kit())) { // Creeper: TNT lights itself
            Block b = e.getBlock(); Player p = e.getPlayer();
            Bukkit.getScheduler().runTask(plugin, () -> { if (b.getType() != Material.TNT) return; b.setType(Material.AIR, false); b.getWorld().spawn(b.getLocation().add(0.5, 0, 0.5), TNTPrimed.class, t -> { t.setSource(p); t.setFuseTicks(plugin.getConfig().getInt("creeper.tnt-fuse-ticks", 40)); }); });
        }
    }
    /** Crystal, cart, creeper and bed modes may dig into the floor, but never through it, into the edge or into the drop rooms. */
    private boolean diggable(ArenaWorld.Arena a, Block b) {
        if (a == null) return false; if (a.wasPlaced(b)) return true;
        int y = b.getY() - ArenaWorld.FLOOR;
        return a.terrain && y >= ArenaShape.DEEP_FLOOR + 1 && y <= 20 && Math.hypot(b.getX() - a.x, b.getZ() - a.z) < 84 && b.getType() != Material.BARRIER;
    }
    @EventHandler(ignoreCancelled = true) public void breaks(BlockBreakEvent e) {
        if (!ours(e.getBlock().getWorld()) || staff(e.getPlayer())) return;
        var a = mayBuild(e.getPlayer(), e.getBlock()) ? plugin.session(e.getPlayer()).arena() : null;
        boolean special = a != null && plugin.session(e.getPlayer()) instanceof Match sm && sm.specialBreak(e.getPlayer(), e.getBlock());
        if (special) { e.setDropItems(false); a.remember(e.getBlock(), e.getBlock().getBlockData(), false); if (e.getBlock().getType().name().endsWith("_BED")) ((Match) plugin.session(e.getPlayer())).bedBroken(e.getBlock()); return; }
        if (!diggable(a, e.getBlock())) { e.setCancelled(true); return; }
        if (!a.wasPlaced(e.getBlock())) e.setDropItems(false); // nobody mines gold out of the floor
        a.remember(e.getBlock(), e.getBlock().getBlockData(), false);
    }
    @EventHandler(ignoreCancelled = true) public void empty(PlayerBucketEmptyEvent e) { if (!ours(e.getBlock().getWorld()) || staff(e.getPlayer())) return; if (mayBuild(e.getPlayer(), e.getBlock())) { plugin.session(e.getPlayer()).arena().remember(e.getBlock(), e.getBlock().getBlockData(), true); if (plugin.session(e.getPlayer()) instanceof Training t) { org.bukkit.block.Block at = e.getBlock(); Bukkit.getScheduler().runTask(plugin, () -> t.poured(at)); } } else e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void fill(PlayerBucketFillEvent e) { if (ours(e.getBlock().getWorld()) && !staff(e.getPlayer()) && !(mayBuild(e.getPlayer(), e.getBlock()) && plugin.session(e.getPlayer()).arena().wasPlaced(e.getBlock()))) e.setCancelled(true); }
    private void changing(Block b, Cancellable e) { if (!ours(b.getWorld())) return; var a = arenaAt(b); if (a == null) e.setCancelled(true); else a.remember(b, b.getBlockData(), false); }
    @EventHandler(ignoreCancelled = true) public void flow(BlockFromToEvent e) { changing(e.getToBlock(), e); }
    @EventHandler(ignoreCancelled = true) public void form(BlockFormEvent e) { changing(e.getBlock(), e); }
    @EventHandler(ignoreCancelled = true) public void fade(BlockFadeEvent e) { changing(e.getBlock(), e); }
    @EventHandler(ignoreCancelled = true) public void ignite(BlockIgniteEvent e) { changing(e.getBlock(), e); }
    @EventHandler(ignoreCancelled = true) public void burn(BlockBurnEvent e) { if (ours(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void decay(LeavesDecayEvent e) { if (ours(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void change(EntityChangeBlockEvent e) { if (ours(e.getBlock().getWorld())) changing(e.getBlock(), e); }
    private void boom(java.util.List<Block> blocks) { blocks.removeIf(b -> { var a = arenaAt(b); if (!diggable(a, b)) return true; a.remember(b, b.getBlockData(), false); return false; }); }
    @EventHandler(ignoreCancelled = true) public void boom(EntityExplodeEvent e) { if (ours(e.getLocation().getWorld())) { boom(e.blockList()); e.setYield(0);
        if (e.getEntity() instanceof org.bukkit.entity.minecart.ExplosiveMinecart) for (Player p : e.getLocation().getWorld().getPlayers()) if (plugin.session(p) instanceof Training t && t.arena().inside(e.getLocation())) t.cartBoom(e.getLocation()); } }
    @EventHandler(ignoreCancelled = true) public void boom(BlockExplodeEvent e) { if (ours(e.getBlock().getWorld())) { boom(e.blockList()); e.setYield(0); } }

    /* ---------- kit rules ---------- */
    /** Beds only explode outside the overworld, so the Bed mode does it here with the same strength. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void bed(PlayerInteractEvent e) {
        Block b = e.getClickedBlock(); Player p = e.getPlayer();
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || b == null || !(b.getBlockData() instanceof org.bukkit.block.data.type.Bed bed) || !ours(b.getWorld())) return;
        e.setCancelled(true);
        Session s = plugin.session(p); if (s == null || !"Bed".equals(s.kit()) || s.arena() == null || s instanceof Match m && !m.active(p)) return;
        boolean head = bed.getPart() == org.bukkit.block.data.type.Bed.Part.HEAD; Block other = b.getRelative(head ? bed.getFacing().getOppositeFace() : bed.getFacing());
        if (!s.arena().wasPlaced(b) && !s.arena().wasPlaced(other)) return; // only beds a player put down (the game places the head half itself)
        Block top = head ? b : other; other.setType(Material.AIR, false); b.setType(Material.AIR, false);
        b.getWorld().createExplosion(p, top.getLocation().add(0.5, 0.5, 0.5), 5f, false, true, false);
    }
    @EventHandler(ignoreCancelled = true) public void regen(EntityRegainHealthEvent e) {
        if (e.getEntity() instanceof Player p && e.getRegainReason() == EntityRegainHealthEvent.RegainReason.SATIATED && plugin.session(p) instanceof Match m && !Kits.mode(m.kit()).natural()) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true) public void head(PlayerItemConsumeEvent e) {
        var meta = e.getItem().getItemMeta(); if (meta == null || !meta.getPersistentDataContainer().has(Kits.HEAD)) return;
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> { if (!p.isOnline()) return; p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.REGENERATION, 200, 1)); p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.ABSORPTION, 2400, 0)); });
    }
    /** Totems and creepers work as normal; mobs only exist when a kit brings them. */
    @EventHandler(ignoreCancelled = true) public void spawn(CreatureSpawnEvent e) {
        if (!ours(e.getLocation().getWorld()) || e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.CUSTOM) return;
        if (!(e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.SPAWNER_EGG && e.getEntity() instanceof Creeper) || arenaAt(e.getLocation().getBlock()) == null) { e.setCancelled(true); return; }
        // Like LA Practice: a placed creeper doesn't walk, it's lit at once and goes off about a second later.
        Creeper c = (Creeper) e.getEntity(); c.setMaxFuseTicks(plugin.getConfig().getInt("creeper.fuse-ticks", 20)); Bukkit.getMobGoals().removeAllGoals(c); // stands still but still takes knockback
        Bukkit.getScheduler().runTask(plugin, () -> { if (c.isValid()) c.ignite(); });
    }
    /** No rain or thunder, ever. */
    @EventHandler(ignoreCancelled = true) public void weather(org.bukkit.event.weather.WeatherChangeEvent e) { if (e.toWeatherState()) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void thunder(org.bukkit.event.weather.ThunderChangeEvent e) { if (e.toThunderState()) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void sleep(PlayerBedEnterEvent e) { if (ours(e.getPlayer().getWorld())) e.setCancelled(true); }
}
