package za.tiernation.pvp;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;

/**
 * Stun slam practice against a Lunge Mace Bot. It keeps its shield up, strafes, lunges at you with the spear and
 * smashes down with the mace. Axe the shield, then land a falling mace hit straight after: that is a stun slam.
 * Every stun slam adds one to your streak; getting killed ends it. F (swap hands) starts over.
 */
public final class StunBot implements Session {
    static final int[] WINDOW = {10, 6, 3}; // ticks allowed between the axe and the mace
    private final ThreadLocalRandom random = ThreadLocalRandom.current();
    private final TierNationPvP plugin; private final ArenaWorld.Arena arena; private final Player player; final int level;
    private Mannequin bot; private boolean ready, over, guard, diving; private int clock, streak, best, broke = -100, raise, cooldown = 40, special = 80, strafe = 1, strafeFor, attack; private double peak;

    StunBot(TierNationPvP plugin, ArenaWorld.Arena arena, Player player, int level) {
        this.plugin = plugin; this.arena = arena; this.player = player; this.level = level;
        arena.load().whenComplete((ok, error) -> Bukkit.getScheduler().runTask(plugin, () -> { if (over) return; if (error != null) { player.sendMessage(Ui.bad("The arena did not load. Try again.")); close(); return; } arena.reset(); ready = true; restart(false); }));
    }
    @Override public ArenaWorld.Arena arena() { return arena; }
    @Override public String kit() { return "Spear Mace"; }
    @Override public boolean active(Player p) { return ready && !over; }
    @Override public boolean building() { return false; }
    @Override public List<String[]> info(Player p) { return List.of(new String[]{"stun slam", Training.LEVELS[level]}, new String[]{"streak", "" + streak}, new String[]{"best", "" + best}, new String[]{"reset", "F"}); }
    private Location spot(int x, float yaw) { return arena.at(x + 0.5, ArenaShape.ground(arena.theme, x, 0) + 1, 0.5, yaw); }

    /** New run: full health, kit back, bot in front of you. */
    void restart(boolean byKey) {
        if (!ready || over) return; streak = 0; broke = -100; diving = false; cooldown = 40; special = 80;
        TierNationPvP.fresh(player, GameMode.SURVIVAL); plugin.kits.give(player, "Spear Mace"); player.teleport(spot(-6, -90));
        if (bot != null) bot.remove();
        bot = arena.world().spawn(spot(6, 90), Mannequin.class, m -> {
            m.setPersistent(false); m.setDescription(null); m.customName(Component.text("Lunge Mace Bot", NamedTextColor.LIGHT_PURPLE)); m.setCustomNameVisible(true);
            ItemStack[] armor = plugin.kits.armor("Spear Mace"); for (int i = 0; i < 4; i++) armor[i] = armor[i] == null ? null : KitEditor.trimmed(armor[i].clone(), "flow:amethyst"); m.getEquipment().setArmorContents(armor);
            m.getEquipment().setItemInMainHand(new ItemStack(Material.NETHERITE_SPEAR)); m.getEquipment().setItemInOffHand(new ItemStack(Material.SHIELD));
        });
        shield(true); if (byKey) { player.playSound(player, Sound.UI_BUTTON_CLICK, 0.8f, 1); Ui.title(player, Component.empty(), Component.text("Reset", NamedTextColor.YELLOW), 0, 15, 5); }
    }
    private void shield(boolean up) { guard = up; if (bot == null) return; if (up) bot.startUsingItem(EquipmentSlot.OFF_HAND); else bot.clearActiveItem(); }
    private void hold(Material m) { if (bot.getEquipment().getItemInMainHand().getType() != m) bot.getEquipment().setItemInMainHand(new ItemStack(m)); }

    @Override public void tick() {
        if (!ready || over || bot == null) return; clock++;
        if (!arena.inside(player.getLocation())) { player.setFallDistance(0); player.teleport(spot(-6, -90)); }
        if (!bot.isValid() || !arena.inside(bot.getLocation())) { bot.teleport(spot(6, 90)); bot.setVelocity(new Vector()); }
        if (clock % 10 == 0) player.sendActionBar(Component.text("Streak: ", NamedTextColor.GRAY).append(Component.text(streak, NamedTextColor.GREEN)).append(Component.text("  |  Difficulty: ", NamedTextColor.GRAY)).append(Component.text(Training.LEVELS[level], new NamedTextColor[]{NamedTextColor.GREEN, NamedTextColor.YELLOW, NamedTextColor.RED}[level]))
            .append(Component.text("  |  Reset (", NamedTextColor.GRAY)).append(Component.keybind("key.swapOffhand", NamedTextColor.WHITE)).append(Component.text(")", NamedTextColor.GRAY)));
        Vector to = player.getLocation().toVector().subtract(bot.getLocation().toVector()); double flat = Math.hypot(to.getX(), to.getZ());
        float yaw = (float) Math.toDegrees(Math.atan2(-to.getX(), to.getZ())); bot.setRotation(yaw, (float) -Math.toDegrees(Math.atan2(to.getY(), Math.max(0.1, flat)))); bot.setBodyYaw(yaw);
        if (cooldown > 0) cooldown--; if (special > 0) special--; if (attack > 0 && --attack == 0 && !diving) { hold(Material.NETHERITE_SPEAR); shield(true); }
        // After a broken shield it comes back up, like the real five second cooldown but shorter on harder levels.
        if (!guard && attack == 0 && !diving && raise > 0 && --raise == 0) shield(true);
        if (guard && !bot.isHandRaised()) bot.startUsingItem(EquipmentSlot.OFF_HAND);
        if (diving) { dive(to, flat); return; }
        Vector ahead = flat < 0.05 ? new Vector() : new Vector(to.getX() / flat, 0, to.getZ() / flat);
        double speed = new double[]{0.14, 0.19, 0.24}[level];
        if (--strafeFor <= 0) { strafe = random.nextBoolean() ? 1 : -1; strafeFor = random.nextInt(14, 34); }
        if (bot.isOnGround()) {
            if (special == 0 && raise == 0 && flat < 16) { leap(ahead, flat); return; }
            if (cooldown == 0 && raise == 0 && flat > 3 && flat < 9 && random.nextInt(8 - level * 2) == 0) { lunge(ahead); return; }
            Vector side = new Vector(-ahead.getZ(), 0, ahead.getX()).multiply(strafe * speed * 0.8); double push = flat > 6 ? 1 : flat < 3 ? -0.7 : 0.1;
            // On harder levels it hops away when you come down on top of it.
            boolean dodge = level > 0 && player.getLocation().getY() - bot.getLocation().getY() > 3 && flat < 4 && random.nextInt(level == 2 ? 6 : 14) == 0;
            bot.setVelocity(ahead.multiply(push * speed).add(side).setY(dodge ? 0.42 : bot.getVelocity().getY()));
        }
    }
    /** Shield down, spear out, a dash at you. Being hit in that moment is your chance for a normal hit. */
    private void lunge(Vector ahead) {
        shield(false); hold(Material.NETHERITE_SPEAR); bot.swingMainHand(); bot.setVelocity(ahead.clone().multiply(0.95 + level * 0.15).setY(0.1)); cooldown = new int[]{70, 50, 34}[level]; attack = 10;
        bot.getWorld().playSound(bot.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1, 0.7f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (!over && bot != null && bot.isValid() && bot.getLocation().distance(player.getLocation()) < 3.5) player.damage(new double[]{3, 4, 5}[level], bot); }, 4);
    }
    /** A wind charge under its feet, then a mace smash on top of you. */
    private void leap(Vector ahead, double flat) {
        diving = true; peak = bot.getLocation().getY(); shield(false); hold(Material.MACE); bot.setVelocity(ahead.multiply(Math.min(0.55, flat * 0.06)).setY(new double[]{1.0, 1.15, 1.3}[level]));
        bot.getWorld().spawnParticle(Particle.GUST, bot.getLocation(), 1); bot.getWorld().playSound(bot.getLocation(), Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1, 1);
    }
    private void dive(Vector to, double flat) {
        double y = bot.getLocation().getY(); peak = Math.max(peak, y); Vector v = bot.getVelocity(); double pull = new double[]{0.12, 0.18, 0.25}[level];
        if (flat > 0.3) bot.setVelocity(new Vector(to.getX() / flat * Math.min(pull, flat * 0.3), v.getY(), to.getZ() / flat * Math.min(pull, flat * 0.3)));
        double fall = peak - y; double near = bot.getLocation().distance(player.getLocation());
        if (fall > 1.5 && near <= 2.6) { bot.swingMainHand(); player.damage(Math.min(new double[]{8, 11, 14}[level], 4 + fall * 2), bot); player.getWorld().playSound(player.getLocation(), Sound.ITEM_MACE_SMASH_GROUND, 1, 1); landed(); }
        else if (bot.isOnGround() && fall > 0.5) landed();
    }
    private void landed() { diving = false; hold(Material.NETHERITE_SPEAR); special = new int[]{220, 160, 110}[level] + random.nextInt(60); cooldown = Math.max(cooldown, 20); shield(true); }

    @Override public boolean owns(Entity e) { return bot != null && e.equals(bot); }
    @Override public boolean attacked(Player p, Entity e) { return !active(p) || !owns(e); }
    @Override public void hit(Player p, EntityDamageByEntityEvent e) {
        Material with = p.getInventory().getItemInMainHand().getType(); boolean axe = with.name().endsWith("_AXE"); double fall = p.getFallDistance();
        e.setDamage(0); bot.setHealth(bot.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue());
        if (guard) {
            e.setCancelled(true);
            if (axe) { shield(false); broke = clock; raise = new int[]{40, 30, 22}[level]; bot.getWorld().playSound(bot.getLocation(), Sound.ITEM_SHIELD_BREAK, 1, 1); }
            else { bot.getWorld().playSound(bot.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1, 1); p.sendActionBar(Component.text("Blocked: axe the shield first", NamedTextColor.RED)); }
            return;
        }
        if (with != Material.MACE) return;
        int gap = clock - broke;
        if (gap > WINDOW[level]) { p.sendActionBar(Component.text(gap < 60 ? "Too slow: " + gap * 50 + " ms after the axe" : "Hit, but not a stun slam", NamedTextColor.YELLOW)); return; }
        if (fall <= 1.5) { p.sendActionBar(Component.text("Fall onto it with the mace", NamedTextColor.YELLOW)); return; }
        streak++; best = Math.max(best, streak); broke = -100; raise = 25;
        bot.setVelocity(bot.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0).normalize().multiply(0.6).setY(0.7));
        bot.getWorld().spawnParticle(Particle.CRIT, bot.getEyeLocation(), 30, 0.4, 0.4, 0.4, 0.3); bot.getWorld().playSound(bot.getLocation(), Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1, 1);
        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.2f + Math.min(streak, 10) * 0.08f);
        Ui.title(p, Component.empty(), Component.text("STUN SLAM", NamedTextColor.GREEN, TextDecoration.BOLD).append(Component.text("  " + gap * 50 + " ms", NamedTextColor.GRAY)), 0, 18, 6);
        p.setHealth(Math.min(p.getHealth() + 6, 20));
    }
    /** Wind charges come back so you can keep going. */
    @Override public void launched(Projectile pr) { if (pr instanceof WindCharge) Bukkit.getScheduler().runTask(plugin, () -> { if (over) return; var inv = player.getInventory(); boolean found = false; for (int i = 0; i < 36; i++) { ItemStack s = inv.getItem(i); if (s != null && s.getType() == Material.WIND_CHARGE) { s.setAmount(64); found = true; } } if (!found && inv.getItemInMainHand().isEmpty()) inv.setItemInMainHand(new ItemStack(Material.WIND_CHARGE, 64)); }); }
    @Override public boolean damage(Player victim, EntityDamageEvent e, Entity attacker) { return active(victim) && (attacker == null || owns(attacker)); }
    @Override public void died(Player p) {
        int lost = streak; save(); restart(false); Ui.title(p, Component.text("Streak over", NamedTextColor.RED, TextDecoration.BOLD), Component.text(lost + " stun slam" + (lost == 1 ? "" : "s") + ", best " + best, NamedTextColor.GRAY), 0, 30, 8);
    }
    private void save() { if (streak > 0) plugin.profiles.drill(player.getUniqueId(), player.getName(), Training.Mode.STUN.name() + ":" + level, streak); }
    @Override public void left(Player p) { save(); if (best > 0) p.sendMessage(Ui.line("Stun slam (" + Training.LEVELS[level] + "): best streak " + best, NamedTextColor.GOLD)); close(); }
    @Override public void abort() { over = true; if (bot != null) bot.remove(); arena.reset(); }
    private void close() { if (over) return; over = true; if (bot != null) bot.remove(); plugin.toLobby(player); plugin.ended(this); arena.release(); }
}
