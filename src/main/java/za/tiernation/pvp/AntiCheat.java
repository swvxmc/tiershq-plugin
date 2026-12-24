package za.tiernation.pvp;

import java.time.Duration;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * TiersHQ anticheat and staff tools.
 * - Cheat clients: the brand and mod channels a client reports are checked against a list; a match is banned (or kicked or
 *   just reported, see config). A client can hide these, so this catches the ones that don't.
 * - Combat: reach, hitting things you aren't looking at (killaura) and clicking faster than a person can (autoclicker).
 *   These add violation points that fade over time; staff get alerts, and an automatic ban is optional.
 * - /scan shows what we know about a player, /freeze stops them for a screenshare (logging out while frozen is a ban),
 *   /jail locks them in a cell for a time or for good.
 */
final class AntiCheat implements Listener {
    private static final class Data { double vl, reachBuffer, auraBuffer, aimBuffer, multiBuffer, snapBuffer, critBuffer, velBuffer, totemBuffer; UUID lastTarget; long lastHit; int popTick = -1, spearTick = -100; float lastYaw, yawDelta; final Deque<Long> clicks = new ArrayDeque<>(), gaps = new ArrayDeque<>(); final Deque<String> flags = new ArrayDeque<>(); double maxReach; long lastAlert, lastSecond; int maxCps, fastSeconds, evenSeconds; }
    private final TierNationPvP plugin; private final Map<UUID, Data> data = new HashMap<>(); private final Set<UUID> frozen = new HashSet<>(), alertsOff = new HashSet<>();
    private Location jail;

    AntiCheat(TierNationPvP plugin) { this.plugin = plugin; }
    private Data data(Player p) { return data.computeIfAbsent(p.getUniqueId(), k -> new Data()); }
    private boolean enabled() { return plugin.getConfig().getBoolean("anticheat.enabled", true); }
    static boolean staff(TierNationPvP plugin, CommandSender s) { return !(s instanceof Player p) || plugin.staffUp(p); }

    /* ---------- cheat clients ---------- */
    @EventHandler public void join(PlayerJoinEvent e) {
        Player p = e.getPlayer(); seen.remove(p.getUniqueId());
        // Clients announce their brand and mod channels during login; give them a moment, then look twice.
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) { checkClient(p); jailOnJoin(p); } }, 40);
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) checkClient(p); }, 200);
    }
    @EventHandler public void channel(PlayerRegisterChannelEvent e) { Bukkit.getScheduler().runTask(plugin, () -> { if (e.getPlayer().isOnline()) checkClient(e.getPlayer()); }); }
    /** Normal launchers and loaders. Anything else is reported to owners and admins. */
    private static final Set<String> KNOWN_BRANDS = Set.of("vanilla", "fabric", "forge", "neoforge", "quilt", "lunarclient", "lunar", "badlion", "feather", "labymod", "optifine", "essential", "pvplounge", "salwyrr", "cosmicclient", "lunarclient-prod");
    /** Mods that aren't hacks but give an edge some servers don't allow: owners and admins are told, nothing else happens. */
    private static final List<String> WATCH = List.of("freecam", "tweakeroo", "clickcrystals", "inventoryprofilesnext", "ipnext", "autototem", "crystalcore", "anchorassist", "autoclicker", "minihud", "itemscroller", "clientcommands", "xaerominimap", "journeymap", "voxelmap", "fullbright", "elytraswap", "autosprint");
    private final Map<UUID, Set<String>> seen = new HashMap<>();
    private static boolean word(String text, String w) { return Arrays.asList(text.split("[^a-z0-9]+")).contains(w); }
    private boolean mentions(String brand, Set<String> channels, String w) {
        return word(brand, w) || channels.stream().anyMatch(c -> !c.startsWith("minecraft:") && !c.startsWith("c:") && (c.split(":")[0].replace("-", "").replace("_", "").equals(w) || word(c, w)));
    }
    /** Owners, admins and ops: they're the ones who hear about clients. */
    private void tellTop(Component msg) { for (Player o : Bukkit.getOnlinePlayers()) { Role r = plugin.role(o); if (o.isOp() || o.hasPermission("tiernation.admin") || r == Role.OWNER || r == Role.ADMIN) o.sendMessage(msg); } }
    private void checkClient(Player p) {
        if (!enabled() || plugin.staffUp(p) && plugin.getConfig().getBoolean("anticheat.trust-staff", false)) return;
        String brand = Objects.toString(p.getClientBrandName(), "").toLowerCase(Locale.ROOT);
        Set<String> channels = new TreeSet<>(); for (String c : p.getListeningPluginChannels()) channels.add(c.toLowerCase(Locale.ROOT));
        Set<String> told = seen.computeIfAbsent(p.getUniqueId(), k -> new HashSet<>()); String who = plugin.auth.realName(p);
        for (String bad : plugin.getConfig().getStringList("anticheat.blocked-clients")) {
            String b = bad.toLowerCase(Locale.ROOT).trim().replace("-", "").replace("_", ""); if (b.isEmpty() || !mentions(brand, channels, b)) continue;
            String action = plugin.getConfig().getString("anticheat.client-action", "ban");
            tellTop(Component.text("[AC] ", NamedTextColor.RED, TextDecoration.BOLD).append(Component.text(who + " joined with a hacked client: " + bad + " (" + (brand.isEmpty() ? "no brand" : brand) + ") · " + action, NamedTextColor.RED)));
            plugin.getLogger().warning("[AC] " + who + " hacked client " + bad + " brand=" + brand + " channels=" + channels);
            punish(p, "Cheat client (" + bad + ")", action); return;
        }
        List<String> odd = new ArrayList<>();
        if (!brand.isEmpty() && KNOWN_BRANDS.stream().noneMatch(k -> word(brand, k) || brand.startsWith(k))) odd.add("unknown client \"" + brand + "\"");
        for (String w : plugin.getConfig().getStringList("anticheat.watch-mods").isEmpty() ? WATCH : plugin.getConfig().getStringList("anticheat.watch-mods")) if (mentions(brand, channels, w.toLowerCase(Locale.ROOT))) odd.add(w);
        odd.removeIf(told::contains); if (odd.isEmpty()) return; told.addAll(odd);
        Component alert = Component.text("[AC] ", NamedTextColor.GOLD, TextDecoration.BOLD).append(Component.text(who + " is using: " + String.join(", ", odd), NamedTextColor.YELLOW))
            .append(Component.text(" [scan]", NamedTextColor.AQUA).clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/scan " + who)));
        tellTop(alert); plugin.getLogger().info("[AC] " + who + " uses " + odd + " brand=" + brand + " channels=" + channels);
    }

    /* ---------- combat checks ---------- */
    /*
     * Built not to flag people who aren't cheating:
     * - Reach is measured against where the target was over the attacker's ping (lag compensation) and from where the attacker
     *   stood this tick or the last, with the attacker's own reach attribute. Spears, tridents and fast movement (mace falls,
     *   wind charges, lunges, knockback) are left out. One long hit is never enough: a buffer has to fill over several hits.
     * - KillAura only counts clear misses of more than 100 degrees at proper range, again over several hits.
     * - AutoClicker needs both a very high rate for 3 seconds in a row and robot-even timing between clicks.
     */
    private static final int HISTORY = 30;
    private final Map<UUID, Deque<Vector>> past = new HashMap<>(); private final Map<UUID, Vector> lastEye = new HashMap<>(); private final Map<UUID, Long> moved = new HashMap<>();
    /** Every tick: remember where everyone was. */
    void track() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            Deque<Vector> q = past.computeIfAbsent(p.getUniqueId(), k -> new ArrayDeque<>()); q.addFirst(p.getLocation().toVector()); while (q.size() > HISTORY) q.removeLast();
            lastEye.put(p.getUniqueId(), p.getEyeLocation().toVector());
            Data d = data(p); if (p.getInventory().getItemInMainHand().getType().name().contains("SPEAR")) d.spearTick = Bukkit.getCurrentTick(); float yaw = p.getLocation().getYaw(); d.yawDelta = Math.abs(((yaw - d.lastYaw) % 360 + 540) % 360 - 180); d.lastYaw = yaw;
            if (d.popTick >= 0) { int since = Bukkit.getCurrentTick() - d.popTick; // AutoTotem: a fresh totem in the off hand within a tick of the pop
                if (p.getInventory().getItemInOffHand().getType() == org.bukkit.Material.TOTEM_OF_UNDYING) { d.popTick = -1; if (since <= 1 && p.getOpenInventory().getType() == org.bukkit.event.inventory.InventoryType.CRAFTING) { if (++d.totemBuffer >= 3) { flag(p, "AutoTotem", "re-totemed " + since * 50 + " ms after a pop, " + (int) d.totemBuffer + " times", 1.5); d.totemBuffer = 1; } } else d.totemBuffer = Math.max(0, d.totemBuffer - 0.5); }
                else if (since > 40) d.popTick = -1; }
        }
        knockback();
    }
    @EventHandler(priority = EventPriority.MONITOR) public void teleported(PlayerTeleportEvent e) { moved.put(e.getPlayer().getUniqueId(), System.currentTimeMillis()); past.remove(e.getPlayer().getUniqueId()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void hit(EntityDamageByEntityEvent e) {
        if (!enabled() || !(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity target)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK || p.getGameMode() == GameMode.CREATIVE || p.isInsideVehicle()) return;
        long now = System.currentTimeMillis(); Data d = data(p);
        if (now - moved.getOrDefault(p.getUniqueId(), 0L) < 3000 || now - moved.getOrDefault(target.getUniqueId(), 0L) < 3000) return;
        String held = p.getInventory().getItemInMainHand().getType().name();
        if (held.contains("SPEAR") || held.equals("TRIDENT") || held.equals("MACE") || Bukkit.getCurrentTick() - d.spearTick < 30) return; // spears (and swapping off one) reach further, maces move strangely
        if (p.getVelocity().lengthSquared() > 0.6 || p.isGliding() || p.isRiptiding()) return; // flying from a wind charge, a lunge or knockback
        int ping = Math.max(0, p.getPing()); if (ping > 350) return; // too laggy to judge
        // Where could the target have been, as the attacker saw it?
        int back = Math.min(HISTORY - 1, ping / 50 + 6); List<BoundingBox> boxes = new ArrayList<>(); BoundingBox now0 = target.getBoundingBox();
        boxes.add(now0); Deque<Vector> q = past.get(target.getUniqueId());
        if (q != null) { int k = 0; Vector cur = target.getLocation().toVector(); for (Vector at : q) { if (k++ > back) break; boxes.add(now0.clone().shift(at.clone().subtract(cur))); } }
        Deque<Vector> q0 = past.get(p.getUniqueId());
        List<Vector> eyes = new ArrayList<>(List.of(p.getEyeLocation().toVector())); Vector before = lastEye.get(p.getUniqueId()); if (before != null) eyes.add(before);
        double reach = Double.MAX_VALUE; Vector bestEye = eyes.get(0); BoundingBox bestBox = now0;
        for (Vector eye : eyes) for (BoundingBox b0 : boxes) { BoundingBox b = b0.clone().expand(0.1); Vector near = new Vector(Math.clamp(eye.getX(), b.getMinX(), b.getMaxX()), Math.clamp(eye.getY(), b.getMinY(), b.getMaxY()), Math.clamp(eye.getZ(), b.getMinZ(), b.getMaxZ())); double r = eye.distance(near); if (r < reach) { reach = r; bestEye = eye; bestBox = b; } }
        var range = p.getAttribute(org.bukkit.attribute.Attribute.ENTITY_INTERACTION_RANGE); double base = range != null ? range.getValue() : 3.0;
        double allowed = Math.max(base, plugin.getConfig().getDouble("anticheat.max-reach", 3.0)) + plugin.getConfig().getDouble("anticheat.reach-leeway", 0.25);
        d.maxReach = Math.max(d.maxReach, reach);
        if (reach > allowed) { d.reachBuffer += 1 + (reach - allowed); if (d.reachBuffer >= 3) { flag(p, "Reach", String.format("%.2f blocks (lag allowed for)", reach), 1 + (reach - allowed)); d.reachBuffer = 2; } }
        else d.reachBuffer = Math.max(0, d.reachBuffer - 0.35);
        // Knockback throws the target (or the attacker) around faster than anyone can track, so aim isn't judged then.
        Deque<Vector> tq = past.get(target.getUniqueId()); double tSpeed = 0; if (tq != null && tq.size() >= 3) { Iterator<Vector> it = tq.iterator(); Vector a0 = it.next(); it.next(); Vector a2 = it.next(); tSpeed = a0.distance(a2) / 2; }
        boolean flung = tSpeed > 0.3 || p.getVelocity().lengthSquared() > 0.09 || target.getNoDamageTicks() > 0 && tSpeed > 0.15;
        Vector to = bestBox.getCenter().subtract(bestEye); double angle = Math.toDegrees(p.getEyeLocation().getDirection().angle(to));
        if (reach > 2 && angle > 100 && !flung) { if (++d.auraBuffer >= 4) { flag(p, "KillAura", String.format("hit something %.0f° behind where they look", angle), 1); d.auraBuffer = 1; } }
        else d.auraBuffer = Math.max(0, d.auraBuffer - 0.5);
        // Aim: the line they're looking along should pass through the target (allowing for lag and a generous margin).
        if (reach > 1.2 && !flung) { boolean seen = false; Vector look = p.getEyeLocation().getDirection();
            for (Vector eye : eyes) for (BoundingBox b0 : boxes) if (b0.clone().expand(0.6).rayTrace(eye, look, 6.5) != null) { seen = true; break; }
            if (!seen) { d.aimBuffer += 1; if (d.aimBuffer >= 5) { flag(p, "KillAura", String.format("hit without aiming at the target (%.0f° off)", angle), 1); d.aimBuffer = 2; } } else d.aimBuffer = Math.max(0, d.aimBuffer - 0.25); }
        // Multi-aura: two different targets inside 150 ms.
        if (d.lastTarget != null && !d.lastTarget.equals(target.getUniqueId()) && now - d.lastHit < 150) { if (++d.multiBuffer >= 3) { flag(p, "KillAura", "switched between targets in under 150 ms", 1.5); d.multiBuffer = 1; } } else d.multiBuffer = Math.max(0, d.multiBuffer - 0.1);
        d.lastTarget = target.getUniqueId(); d.lastHit = now;
        // Aim snap: a huge turn in the tick right before almost every hit.
        if (d.yawDelta > 50 && !flung) { if (++d.snapBuffer >= 6) { flag(p, "AimBot", String.format("snapped %.0f° onto the target right before hitting", d.yawDelta), 1); d.snapBuffer = 3; } } else d.snapBuffer = Math.max(0, d.snapBuffer - 0.4);
        // Criticals: a crit without having really left the ground (packet crits fake a tiny hop).
        if (e.isCritical() && q0 != null) { double top = -1e9; int k2 = 0; for (Vector at : q0) { if (k2++ > 12) break; top = Math.max(top, at.getY()); }
            double rise = top - p.getLocation().getY(); boolean ledge = !p.getLocation().clone().add(0, -0.6, 0).getBlock().isPassable();
            if (rise < 0.12 && ledge && !p.isInWater() && !p.isClimbing()) { if (++d.critBuffer >= 4) { flag(p, "Criticals", String.format("crit with only a %.2f block hop", Math.max(0, rise)), 1); d.critBuffer = 2; } } else d.critBuffer = Math.max(0, d.critBuffer - 0.5); }
    }
    /** Velocity: a melee hit should push a grounded player back; someone who doesn't move at all, over and over, is cancelling knockback. */
    private record Kb(Player victim, Vector from, Vector dir, int tick) {}
    private final List<Kb> kbs = new ArrayList<>();
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void knocked(EntityDamageByEntityEvent e) {
        if (!enabled() || !(e.getEntity() instanceof Player v) || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK || !(e.getDamager() instanceof LivingEntity a)) return;
        if (!v.isOnGround() || v.isBlocking() || v.isInWater() || v.isClimbing() || v.isInsideVehicle() || v.getGameMode() == GameMode.CREATIVE || plugin.session(v) == null || plugin.session(v) instanceof Training) return;
        if (v.getLocation().getBlock().getType() == org.bukkit.Material.COBWEB || v.getPing() > 300) return;
        Vector dir = v.getLocation().toVector().subtract(a.getLocation().toVector()).setY(0); if (dir.lengthSquared() < 1e-4) return;
        kbs.add(new Kb(v, v.getLocation().toVector(), dir.normalize(), Bukkit.getCurrentTick()));
    }
    private void knockback() {
        int now = Bukkit.getCurrentTick(), wait = 4; // ticks after the hit
        kbs.removeIf(k -> { int lag = Math.min(8, k.victim().getPing() / 50); if (now - k.tick() < wait + lag) return false; Player v = k.victim(); if (!v.isOnline()) return true; Data d = data(v);
            Vector at = v.getLocation().toVector(); double back = at.clone().subtract(k.from()).dot(k.dir()), up = at.getY() - k.from().getY();
            boolean wall = !v.getLocation().clone().add(k.dir().clone().multiply(0.7)).getBlock().isPassable() || !v.getLocation().clone().add(k.dir().clone().multiply(0.7)).add(0, 1, 0).getBlock().isPassable();
            if (wall || up > 0.2 || System.currentTimeMillis() - moved.getOrDefault(v.getUniqueId(), 0L) < 1500) return true; // walls, jump resets and teleports are fair
            if (back < 0.05) { d.velBuffer += 1; if (d.velBuffer >= 6) { flag(v, "Velocity", String.format("took no knockback (%.2f blocks)", Math.max(0, back)), 1.5); d.velBuffer = 3; } } else d.velBuffer = Math.max(0, d.velBuffer - 0.5);
            return true; });
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void popped(org.bukkit.event.entity.EntityResurrectEvent e) { if (e.getEntity() instanceof Player p && enabled()) data(p).popTick = Bukkit.getCurrentTick(); }
    @EventHandler public void swing(PlayerAnimationEvent e) {
        if (!enabled() || e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player p = e.getPlayer(); Data d = data(p); long now = System.currentTimeMillis();
        if (!d.clicks.isEmpty()) { d.gaps.addLast(now - d.clicks.peekLast()); while (d.gaps.size() > 30) d.gaps.removeFirst(); }
        d.clicks.addLast(now); while (!d.clicks.isEmpty() && now - d.clicks.peekFirst() > 1000) d.clicks.removeFirst();
        int cps = d.clicks.size(); d.maxCps = Math.max(d.maxCps, cps);
        if (now - d.lastSecond < 1000) return; d.lastSecond = now; // judge once a second
        int limit = plugin.getConfig().getInt("anticheat.max-cps", 22);
        d.fastSeconds = cps > limit ? d.fastSeconds + 1 : 0;
        if (d.fastSeconds >= 3) { flag(p, "AutoClicker", cps + " clicks a second for 3 seconds", 1); d.fastSeconds = 0; }
        if (cps >= 12 && d.gaps.size() >= 30) { // a machine clicks with almost no variation
            double mean = d.gaps.stream().mapToLong(x -> x).average().orElse(0), var = d.gaps.stream().mapToDouble(x -> (x - mean) * (x - mean)).average().orElse(0);
            if ((Math.sqrt(var) < 4 && mean < 90) || (Math.sqrt(var) < 11 && mean < 70)) { if (++d.evenSeconds >= 3) { flag(p, "AutoClicker", String.format("%d cps with robot-even timing (±%.1f ms)", cps, Math.sqrt(var)), 1); d.evenSeconds = 0; } } else d.evenSeconds = 0;
        }
    }
    private void flag(Player p, String check, String detail, double weight) {
        Data d = data(p); d.vl += weight; String line = check + ": " + detail; d.flags.addFirst(line); while (d.flags.size() > 8) d.flags.removeLast();
        plugin.getLogger().info("[AC] " + plugin.auth.realName(p) + " " + line + " (VL " + String.format("%.1f", d.vl) + ")");
        long now = System.currentTimeMillis();
        if (d.vl >= plugin.getConfig().getDouble("anticheat.alert-vl", 2) && now - d.lastAlert > 3000) { d.lastAlert = now;
            Component alert = Component.text("[AC] ", NamedTextColor.RED, TextDecoration.BOLD).append(Component.text(plugin.auth.realName(p) + " ", NamedTextColor.WHITE)).append(Component.text(line, NamedTextColor.GRAY)).append(Component.text(String.format(" VL %.1f", d.vl), NamedTextColor.DARK_GRAY))
                .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/scan " + plugin.auth.realName(p))).hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(Component.text("Click to scan")));
            for (Player o : Bukkit.getOnlinePlayers()) if (plugin.staffUp(o) && !alertsOff.contains(o.getUniqueId())) o.sendMessage(alert);
        }
        int banAt = plugin.getConfig().getInt("anticheat.combat-ban-vl", 0);
        if (banAt > 0 && d.vl >= banAt) punish(p, "Unfair advantage (" + check + ")", "ban");
    }
    /** Every 20 seconds violation points fade. */
    void decay() { for (Data d : data.values()) d.vl *= 0.7; }

    private void punish(Player p, String reason, String action) {
        String name = plugin.auth.realName(p);
        Component note = Component.text("[AC] ", NamedTextColor.RED, TextDecoration.BOLD).append(Component.text(name + " → " + action + ": " + reason, NamedTextColor.WHITE));
        for (Player o : Bukkit.getOnlinePlayers()) if (plugin.staffUp(o)) o.sendMessage(note);
        plugin.getLogger().warning("[AC] " + name + " " + action + ": " + reason + " (brand " + p.getClientBrandName() + ", channels " + p.getListeningPluginChannels() + ")");
        switch (action.toLowerCase(Locale.ROOT)) {
            case "ban" -> p.ban(reason, (Duration) null, "TiersHQ Anticheat", true);
            case "kick" -> p.kick(Component.text(reason, NamedTextColor.RED));
            default -> {}
        }
    }

    /* ---------- staff: scan ---------- */
    void scan(CommandSender s, Player t) {
        Data d = data(t); var prof = plugin.profiles.of(t.getUniqueId(), null);
        s.sendMessage(Component.text("—— Scan: " + plugin.auth.realName(t) + " ——", NamedTextColor.GOLD, TextDecoration.BOLD));
        s.sendMessage(Ui.line("Client: " + Objects.toString(t.getClientBrandName(), "unknown") + " · protocol " + t.getProtocolVersion() + " · ping " + t.getPing() + " ms", NamedTextColor.WHITE));
        var ch = new TreeSet<>(t.getListeningPluginChannels()); s.sendMessage(Ui.line("Mod channels (" + ch.size() + "): " + (ch.isEmpty() ? "none" : String.join(", ", ch.stream().limit(14).toList()) + (ch.size() > 14 ? " …" : "")), NamedTextColor.GRAY));
        s.sendMessage(Ui.line(String.format("Violations: %.1f · top reach %.2f · top CPS %d · CPS now %d", d.vl, d.maxReach, d.maxCps, d.clicks.size()), d.vl >= 5 ? NamedTextColor.RED : NamedTextColor.GREEN));
        if (!d.flags.isEmpty()) s.sendMessage(Ui.line("Recent: " + String.join(" | ", d.flags), NamedTextColor.YELLOW));
        s.sendMessage(Ui.line("Account: " + (Bukkit.getOnlineMode() ? "premium" : plugin.auth.registeredAs(plugin.auth.realName(t)) != null ? "registered (cracked server)" : "not registered") + (frozen.contains(t.getUniqueId()) ? " · FROZEN" : "") + (jailed(prof) ? " · JAILED (" + left(prof) + ")" : ""), NamedTextColor.GRAY));
    }

    /* ---------- staff: freeze ---------- */
    boolean frozen(Player p) { return frozen.contains(p.getUniqueId()); }
    void freeze(CommandSender s, Player t) {
        if (frozen.remove(t.getUniqueId())) { t.clearTitle(); t.sendMessage(Ui.line("You're unfrozen. Thanks for waiting.", NamedTextColor.GREEN)); s.sendMessage(Ui.line(plugin.auth.realName(t) + " is unfrozen.", NamedTextColor.GREEN)); return; }
        if (plugin.session(t) != null) plugin.leave(t); plugin.queue.leave(t.getUniqueId());
        frozen.add(t.getUniqueId()); t.setVelocity(new Vector()); remindFrozen(t);
        s.sendMessage(Ui.line(plugin.auth.realName(t) + " is frozen. /freeze " + plugin.auth.realName(t) + " again to let them go." + (plugin.getConfig().getBoolean("anticheat.freeze-logout-ban", true) ? " Logging out now bans them." : ""), NamedTextColor.AQUA));
    }
    private void remindFrozen(Player t) {
        Ui.title(t, Component.text("FROZEN", NamedTextColor.AQUA, TextDecoration.BOLD), Component.text("Don't log out. A staff member is checking you.", NamedTextColor.WHITE), 0, 50, 10);
        t.sendMessage(Ui.line("You've been frozen by staff. Don't log out" + (plugin.getConfig().getBoolean("anticheat.freeze-logout-ban", true) ? " (that's an automatic ban)" : "") + " and follow their instructions.", NamedTextColor.AQUA));
    }

    /* ---------- staff: jail ---------- */
    static boolean jailed(Profiles.Profile prof) { return prof.jailUntil != 0 && (prof.jailUntil < 0 || prof.jailUntil > System.currentTimeMillis()); }
    static String left(Profiles.Profile prof) { if (prof.jailUntil < 0) return "for good"; long m = Math.max(0, prof.jailUntil - System.currentTimeMillis()) / 60000; return m >= 60 ? m / 60 + "h " + m % 60 + "m left" : (m + 1) + "m left"; }
    /** "30m", "2h", "1d", "45s" or "perm". -1 for perm, 0 if it can't be read. */
    static long duration(String t) {
        t = t.toLowerCase(Locale.ROOT); if (t.equals("perm") || t.equals("permanent") || t.equals("forever")) return -1;
        try { long n = Long.parseLong(t.substring(0, t.length() - 1)); return switch (t.charAt(t.length() - 1)) { case 's' -> n * 1000; case 'm' -> n * 60000; case 'h' -> n * 3600000; case 'd' -> n * 86400000; default -> 0; }; } catch (RuntimeException e) { return 0; }
    }
    /** Build the cell early, so /jail is instant. */
    void prepareJail() { try { jail(); } catch (RuntimeException e) { plugin.getLogger().warning("Jail cell not ready: " + e); } }
    private Location jail() {
        if (jail != null) return jail.clone();
        World w = plugin.arenas.lobby().getWorld(); int cx = -3000, cy = ArenaWorld.FLOOR + 120, cz = -3000;
        w.getChunkAt(cx >> 4, cz >> 4).load(true);
        // A small cell: blackstone walls, barred windows, a lantern. Built once, far away from everything.
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = 0; dy <= 5; dy++) {
            boolean wall = Math.abs(dx) == 3 || Math.abs(dz) == 3, floor = dy == 0, roof = dy == 5; Block b = w.getBlockAt(cx + dx, cy + dy, cz + dz);
            Material m = floor || roof ? Material.POLISHED_BLACKSTONE_BRICKS : wall ? (dy == 2 || dy == 3) && (dx == 0 || dz == 0) ? Material.IRON_BARS : Material.POLISHED_BLACKSTONE_BRICKS : Material.AIR;
            if (b.getType() != m) b.setType(m);
        }
        w.getBlockAt(cx, cy + 4, cz).setType(Material.LANTERN); w.getBlockAt(cx, cy + 4, cz).setBlockData(Bukkit.createBlockData("minecraft:lantern[hanging=true]"));
        return (jail = new Location(w, cx + 0.5, cy + 1, cz + 0.5)).clone();
    }
    void jail(CommandSender s, Player t, long ms, String reason) {
        var prof = plugin.profiles.of(t.getUniqueId(), null);
        prof.jailUntil = ms < 0 ? -1 : System.currentTimeMillis() + ms; prof.jailReason = reason; plugin.profiles.touch();
        frozen.remove(t.getUniqueId()); lock(t);
        Ui.title(t, Component.text("JAILED", NamedTextColor.RED, TextDecoration.BOLD), Component.text(left(prof) + (reason.isEmpty() ? "" : " · " + reason), NamedTextColor.GRAY), 5, 60, 10);
        s.sendMessage(Ui.line(plugin.auth.realName(t) + " is jailed " + left(prof) + ". /unjail " + plugin.auth.realName(t) + " to let them out.", NamedTextColor.GOLD));
        plugin.getLogger().info("[Jail] " + plugin.auth.realName(t) + " jailed " + left(prof) + " by " + s.getName() + (reason.isEmpty() ? "" : ": " + reason));
    }
    private void lock(Player t) {
        if (plugin.session(t) != null) plugin.leave(t); plugin.queue.leave(t.getUniqueId());
        t.getInventory().clear(); t.setPlayerWeather(WeatherType.CLEAR); t.setGameMode(GameMode.ADVENTURE); t.setAllowFlight(false); t.setFlying(false); t.teleport(jail());
    }
    void unjail(CommandSender s, Player t) {
        var prof = plugin.profiles.of(t.getUniqueId(), null); if (!jailed(prof)) { s.sendMessage(Ui.bad(plugin.auth.realName(t) + " isn't jailed.")); return; }
        release(t); s.sendMessage(Ui.line(plugin.auth.realName(t) + " is out of jail.", NamedTextColor.GREEN));
    }
    private void release(Player t) { var prof = plugin.profiles.of(t.getUniqueId(), null); prof.jailUntil = 0; prof.jailReason = null; plugin.profiles.touch(); plugin.toLobby(t); t.sendMessage(Ui.line("You're out of jail. Play fair!", NamedTextColor.GREEN)); }
    private void jailOnJoin(Player p) { if (jailed(plugin.profiles.of(p.getUniqueId(), null))) lock(p); }
    boolean jailed(Player p) { return jailed(plugin.profiles.of(p.getUniqueId(), null)); }
    /** Every second: keep jailed players in the cell, let them out when time's up, remind frozen players. */
    void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            var prof = plugin.profiles.of(p.getUniqueId(), null);
            if (prof.jailUntil > 0 && prof.jailUntil <= System.currentTimeMillis()) { release(p); continue; }
            if (jailed(prof)) {
                Location j = jail(); if (p.getWorld() != j.getWorld() || p.getLocation().distanceSquared(j) > 16) { p.setFallDistance(0); p.teleport(j); }
                if (!p.getInventory().isEmpty()) p.getInventory().clear();
                p.sendActionBar(Component.text("Jailed · " + left(prof) + (prof.jailReason == null || prof.jailReason.isEmpty() ? "" : " · " + prof.jailReason), NamedTextColor.RED));
            }
            if (frozen(p) && Bukkit.getCurrentTick() % 60 < 20) remindFrozen(p);
        }
    }
    boolean toggleAlerts(Player p) { if (!alertsOff.remove(p.getUniqueId())) { alertsOff.add(p.getUniqueId()); return false; } return true; }

    /* ---------- what frozen and jailed players can't do ---------- */
    private boolean held(Player p) { return frozen(p) || jailed(p); }
    @EventHandler(priority = EventPriority.LOWEST) public void move(PlayerMoveEvent e) { if (frozen(e.getPlayer()) && e.hasChangedPosition()) { Location to = e.getFrom().clone(); to.setYaw(e.getTo().getYaw()); to.setPitch(e.getTo().getPitch()); e.setTo(to); } }
    @EventHandler(priority = EventPriority.LOWEST) public void command(PlayerCommandPreprocessEvent e) {
        if (!held(e.getPlayer())) return; String c = e.getMessage().split(" ")[0].toLowerCase(Locale.ROOT);
        if (!List.of("/msg", "/tell", "/w", "/r", "/reply", "/login", "/l", "/register", "/reg", "/changepassword").contains(c)) { e.setCancelled(true); e.getPlayer().sendMessage(Ui.bad(frozen(e.getPlayer()) ? "You're frozen." : "You're in jail.")); }
    }
    @EventHandler(priority = EventPriority.LOWEST) public void interact(PlayerInteractEvent e) { if (held(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void interactEntity(PlayerInteractEntityEvent e) { if (held(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void attack(io.papermc.paper.event.player.PrePlayerAttackEntityEvent e) { if (held(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void click(InventoryClickEvent e) { if (e.getWhoClicked() instanceof Player p && held(p)) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void drop(PlayerDropItemEvent e) { if (held(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void launch(ProjectileLaunchEvent e) { if (e.getEntity().getShooter() instanceof Player p && held(p)) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void hurt(EntityDamageEvent e) { if (e.getEntity() instanceof Player p && held(p)) e.setCancelled(true); }
    @EventHandler public void quit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (frozen.remove(p.getUniqueId()) && plugin.getConfig().getBoolean("anticheat.freeze-logout-ban", true)) {
            String reason = "Logged out while frozen"; plugin.getLogger().warning("[AC] " + plugin.auth.realName(p) + " " + reason + " - banned");
            Bukkit.getScheduler().runTask(plugin, () -> Bukkit.getBanList(io.papermc.paper.ban.BanListType.PROFILE).addBan(p.getPlayerProfile(), reason, (java.util.Date) null, "TiersHQ Anticheat"));
            for (Player o : Bukkit.getOnlinePlayers()) if (plugin.staffUp(o)) o.sendMessage(Component.text("[AC] ", NamedTextColor.RED, TextDecoration.BOLD).append(Component.text(plugin.auth.realName(p) + " logged out while frozen and was banned.", NamedTextColor.WHITE)));
        }
        data.remove(p.getUniqueId());
    }
}
