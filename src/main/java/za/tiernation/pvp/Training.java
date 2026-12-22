package za.tiernation.pvp;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;

/** Solo practice: a sparring bot, or a 30 second drill with a score. */
public final class Training implements Session {
    public enum Mode {
        BOT("Sword bot", Material.PLAYER_HEAD, "Fight a bot that strafes, crits and combos"),
        AIM("Aim", Material.TARGET, "Hit the slime, it jumps somewhere new"),
        CRITS("Crits", Material.DIAMOND_SWORD, "Only charged critical hits count"),
        TRACK("Tracking", Material.SPYGLASS, "Land charged hits on a strafing target"),
        MACE("Mace smash", Material.MACE, "Launch with wind charges. Score = blocks fallen"),
        TOTEM("Totem refill", Material.TOTEM_OF_UNDYING, "Get the totem into your off hand fast");
        final String title, about; final Material icon;
        Mode(String title, Material icon, String about) { this.title = title; this.icon = icon; this.about = about; }
    }
    static final String[] LEVELS = {"Easy", "Medium", "Hard"};
    private static final int DRILL_TICKS = 30 * 20;
    private final TierNationPvP plugin; private final ArenaWorld.Arena arena; private final Player player; final Mode mode; final int level;
    private final ThreadLocalRandom random = ThreadLocalRandom.current();
    private final BossBar bar = BossBar.bossBar(Component.empty(), 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
    private LivingEntity target; private boolean ready, over; private int clock = -60, score, misses, kills, deaths, respawn;
    private int cooldown, strafe = 1, strafeFor, stun; private int totemWait; private long popped; private double totemTotal;

    Training(TierNationPvP plugin, ArenaWorld.Arena arena, Player player, Mode mode, int level) {
        this.plugin = plugin; this.arena = arena; this.player = player; this.mode = mode; this.level = level;
        arena.load().whenComplete((ok, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (over) return;
            if (error != null) { player.sendMessage(Ui.bad("The training room did not load. Try again.")); close(); return; }
            arena.reset(); setup(); player.showBossBar(bar); ready = true;
        }));
    }
    @Override public ArenaWorld.Arena arena() { return arena; }
    @Override public String kit() { return mode == Mode.MACE ? "Mace" : "Sword"; }
    @Override public boolean active(Player p) { return ready && !over && clock >= 0; }
    @Override public boolean building() { return false; }

    private void setup() {
        TierNationPvP.fresh(player, GameMode.SURVIVAL);
        player.teleport(arena.at(0.5, 1, -7.5, 0));
        var inv = player.getInventory();
        switch (mode) {
            case BOT -> plugin.kits.give(player, "Sword");
            case MACE -> { inv.setItem(0, Kits.item(Material.MACE, 1)); inv.setItem(1, Kits.item(Material.WIND_CHARGE, 64)); }
            case TOTEM -> {}
            default -> inv.setItem(0, Kits.item(Material.DIAMOND_SWORD, 1));
        }
        inv.setHeldItemSlot(0); spawn();
    }
    private void spawn() {
        if (target != null) target.remove();
        target = null;
        if (mode == Mode.TOTEM) return;
        if (mode == Mode.AIM) {
            target = arena.world().spawn(arena.at(0.5, 2, 0, 0), Slime.class, s -> { s.setSize(3 - level); s.setAI(false); s.setGravity(false); s.setGlowing(true); s.setPersistent(false); });
            jump(); return;
        }
        target = arena.world().spawn(arena.at(0.5, 1, 4.5, 180), Mannequin.class, m -> {
            m.setImmovable(mode == Mode.CRITS || mode == Mode.MACE); m.setPersistent(false); m.setDescription(null);
            m.customName(Component.text(mode == Mode.BOT ? LEVELS[level] + " bot" : "Target", NamedTextColor.RED)); m.setCustomNameVisible(true);
            if (mode == Mode.BOT) { EntityEquipment eq = m.getEquipment(); eq.setArmorContents(clone(plugin.kits.armor("Sword"))); eq.setItemInMainHand(new ItemStack(Material.DIAMOND_SWORD)); }
        });
    }
    private static ItemStack[] clone(ItemStack[] in) { return Arrays.stream(in).map(i -> i == null ? null : i.clone()).toArray(ItemStack[]::new); }
    /** Puts the aim target at a new spot within reach. */
    private void jump() {
        double yaw = Math.toRadians(random.nextDouble(-55, 56) * (0.6 + level * 0.3)), dist = 2.3;
        target.teleport(player.getLocation().clone().add(-Math.sin(yaw + Math.toRadians(player.getYaw())) * dist, random.nextDouble(0.2, 1.7), Math.cos(yaw + Math.toRadians(player.getYaw())) * dist));
    }

    @Override public void tick() {
        if (!ready || over) return;
        clock++;
        if (!arena.inside(player.getLocation())) player.teleport(arena.at(0.5, 1, -7.5, 0));
        if (clock < 0) { if (clock % 20 == 0) Ui.title(player, Component.text(-clock / 20, NamedTextColor.YELLOW), Component.text(mode.about, NamedTextColor.GRAY), 0, 22, 4); return; }
        if (clock == 0) { Ui.title(player, Component.text("GO!", NamedTextColor.GREEN), Component.empty(), 0, 12, 6); if (mode == Mode.TOTEM) totemWait = 20; }
        if (mode == Mode.BOT) {
            if (respawn > 0 && --respawn == 0) spawn(); else if (respawn == 0 && target != null && target.isValid()) bot();
            if (clock % 10 == 0) bar.name(Component.text(LEVELS[level] + " bot   You " + kills + " - " + deaths + "   /leave to stop"));
            return;
        }
        if (mode == Mode.TRACK) strafeTarget();
        if (mode == Mode.TOTEM) totem();
        bar.progress(Math.max(0, 1 - clock / (float) DRILL_TICKS));
        if (clock % 4 == 0) bar.name(Component.text(mode.title + " (" + LEVELS[level] + ")   Score " + score));
        if (clock >= DRILL_TICKS) finishDrill();
    }

    /* ---------- sparring bot ---------- */
    private void bot() {
        Location me = target.getLocation(), you = player.getLocation();
        Vector to = you.toVector().subtract(me.toVector()); double flat = Math.hypot(to.getX(), to.getZ());
        float yaw = (float) Math.toDegrees(Math.atan2(-to.getX(), to.getZ())), pitch = (float) -Math.toDegrees(Math.atan2(to.getY(), Math.max(0.1, flat)));
        target.setRotation(yaw, pitch); target.setBodyYaw(yaw);
        if (cooldown > 0) cooldown--;
        if (stun > 0) { stun--; return; } // let knockback play out
        double reach = new double[]{2.5, 2.8, 3.0}[level], speed = new double[]{0.20, 0.25, 0.28}[level];
        if (--strafeFor <= 0) { strafe = random.nextBoolean() ? 1 : -1; strafeFor = random.nextInt(12, 32); }
        if (target.isOnGround()) {
            Vector ahead = flat < 0.05 ? new Vector() : new Vector(to.getX() / flat, 0, to.getZ() / flat), side = new Vector(-ahead.getZ(), 0, ahead.getX()).multiply(strafe);
            double push = flat > reach - 0.2 ? 1 : flat < 1.7 ? -0.6 : cooldown > 5 ? -0.25 : 0.45;
            Vector v = ahead.multiply(push * speed).add(side.multiply(level == 0 ? 0.05 : flat < 5 ? speed * 0.6 : 0.03));
            // Better bots jump into a falling hit for the critical damage.
            v.setY(level > 0 && cooldown > 6 && cooldown < 10 && flat < 4 && random.nextInt(level == 2 ? 3 : 8) == 0 ? 0.42 : target.getVelocity().getY());
            target.setVelocity(v);
        }
        double eye = target.getEyeLocation().distance(closest(player, target.getEyeLocation()));
        if (cooldown == 0 && eye <= reach && target.hasLineOfSight(player)) {
            target.swingMainHand(); cooldown = 13 + new int[]{14, 5, 0}[level] + random.nextInt(3);
            if (random.nextDouble() > new double[]{0.55, 0.8, 0.95}[level]) return;
            boolean crit = !target.isOnGround() && target.getVelocity().getY() < -0.05;
            player.damage(crit ? 10.5 : 7, target);
            if (crit) arena.world().spawnParticle(Particle.CRIT, player.getEyeLocation(), 12, 0.3, 0.4, 0.3, 0.2);
        }
    }
    private static Location closest(Player p, Location from) {
        var b = p.getBoundingBox();
        return new Location(p.getWorld(), Math.clamp(from.getX(), b.getMinX(), b.getMaxX()), Math.clamp(from.getY(), b.getMinY(), b.getMaxY()), Math.clamp(from.getZ(), b.getMinZ(), b.getMaxZ()));
    }

    /* ---------- drills ---------- */
    private void strafeTarget() {
        if (target == null || !target.isValid()) return;
        if (--strafeFor <= 0) { strafe = -strafe; strafeFor = random.nextInt(18 - level * 4, 40 - level * 8); }
        Vector to = player.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0); double d = to.length();
        if (d < 0.05) return;
        to.multiply(1 / d); double s = 0.13 + level * 0.06;
        Vector v = new Vector(-to.getZ(), 0, to.getX()).multiply(strafe * s).add(to.multiply(d > 3 ? 0.15 : d < 2.2 ? -0.12 : 0));
        target.setVelocity(v.setY(target.getVelocity().getY()));
    }
    private void totem() {
        var inv = player.getInventory();
        if (popped == 0) {
            if (--totemWait > 0) return;
            inv.clear(); int slot = level == 0 ? random.nextInt(9) : random.nextInt(36);
            Material[] junk = {Material.GOLDEN_APPLE, Material.ENDER_PEARL, Material.OBSIDIAN, Material.END_CRYSTAL, Material.GOLD_INGOT, Material.EXPERIENCE_BOTTLE};
            for (int i = 0; i < level * 12; i++) inv.setItem(random.nextInt(36), new ItemStack(junk[random.nextInt(junk.length)]));
            inv.setItem(slot, new ItemStack(Material.TOTEM_OF_UNDYING)); inv.setItemInOffHand(null);
            popped = System.nanoTime(); player.playSound(player, Sound.ITEM_TOTEM_USE, 0.4f, 1.2f); return;
        }
        if (inv.getItemInOffHand().getType() != Material.TOTEM_OF_UNDYING) return;
        double seconds = (System.nanoTime() - popped) / 1e9; popped = 0; totemTotal += seconds; score++; totemWait = random.nextInt(8, 30);
        player.sendActionBar(Component.text(String.format(Locale.ROOT, "%.2fs", seconds), seconds < 0.6 ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        player.playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.6f);
    }
    /** The player swung at one of our targets. Runs before vanilla damage; returns true to cancel it. */
    boolean attacked(Entity e) {
        if (!e.equals(target) || !active(player)) return true;
        if (mode != Mode.AIM) return false;
        point(1); jump(); return true;
    }
    /** Vanilla worked out a hit on our target. */
    void hit(EntityDamageByEntityEvent e) {
        if (!e.getEntity().equals(target) || !e.getDamager().equals(player) || !active(player)) { if (mode != Mode.BOT) e.setCancelled(true); return; }
        if (mode == Mode.BOT) { stun = new int[]{12, 9, 7}[level]; return; }
        float charge = player.getAttackCooldown(); double fall = player.getFallDistance();
        e.setDamage(0); target.setHealth(20); target.setNoDamageTicks(0);
        switch (mode) {
            case CRITS -> { if (e.isCritical() && charge > 0.84) point(1); else miss(e.isCritical() ? "Too early, let the sword charge" : "Not a crit: hit while falling, without sprinting"); }
            case TRACK -> { if (charge > 0.84) point(1); else miss("Too early"); }
            case MACE -> { if (fall > 1.5 && player.getInventory().getItemInMainHand().getType() == Material.MACE) { point((int) Math.round(fall)); player.sendActionBar(Component.text(String.format(Locale.ROOT, "%.1f blocks", fall), NamedTextColor.GREEN)); } else miss("Fall further before you hit"); }
            default -> {}
        }
    }
    private void point(int n) { score += n; player.playSound(player, Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.6f); }
    private void miss(String why) { misses++; player.sendActionBar(Component.text(why, NamedTextColor.RED)); }
    void botDied() { kills++; target = null; respawn = 40; player.setHealth(20); player.setFoodLevel(20); player.setSaturation(5); plugin.kits.give(player, "Sword"); player.playSound(player, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f); }
    boolean owns(Entity e) { return e.equals(target); }
    /** Wind charges are free to use here. */
    void launched(Projectile p) { if (mode == Mode.MACE) Bukkit.getScheduler().runTask(plugin, () -> { if (!over) player.getInventory().setItem(1, Kits.item(Material.WIND_CHARGE, 64)); }); }

    private void finishDrill() {
        int best = plugin.profiles.drill(player.getUniqueId(), player.getName(), mode.name() + ":" + level, score);
        var b = plugin.profiles.of(player.getUniqueId(), player.getName()).drills.get(mode.name() + ":" + level);
        player.sendMessage(Ui.line(mode.title + " (" + LEVELS[level] + ")", NamedTextColor.GOLD).append(Component.text("  Score " + score + (mode == Mode.TOTEM && score > 0 ? String.format(Locale.ROOT, ", average %.2fs", totemTotal / score) : misses > 0 ? ", " + misses + " missed" : ""), NamedTextColor.WHITE))
            .append(Component.text("  Today " + (int) b.day + ", all-time " + (int) b.all, NamedTextColor.GRAY)));
        if (best > 0) Ui.title(player, Component.text(best == 2 ? "NEW BEST" : "BEST TODAY", NamedTextColor.GOLD), Component.text(score, NamedTextColor.WHITE), 2, 35, 8);
        close();
    }
    @Override public boolean damage(Player victim, EntityDamageEvent e, Entity attacker) { return mode == Mode.BOT && active(victim) && e.getCause() != EntityDamageEvent.DamageCause.FALL && attacker != null && attacker.equals(target); }
    @Override public void died(Player p) { deaths++; TierNationPvP.fresh(p, GameMode.SURVIVAL); plugin.kits.give(p, "Sword"); p.teleport(arena.at(0.5, 1, -7.5, 0)); spawn(); cooldown = 40; Ui.title(p, Component.text("Bot wins", NamedTextColor.RED), Component.text(kills + " - " + deaths, NamedTextColor.GRAY), 0, 25, 6); }
    @Override public void left(Player p) { close(); }
    @Override public void abort() { over = true; if (target != null) target.remove(); player.hideBossBar(bar); }
    private void close() { if (over) return; over = true; if (target != null) target.remove(); player.hideBossBar(bar); plugin.toLobby(player); plugin.ended(this); arena.release(); }
}
