package za.tiernation.pvp;

import java.util.ArrayDeque;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;

/**
 * A bot opponent for one player, built to fight like a real player of a given tier rather than with fixed numbers:
 * its aim turns at human speed, reacts a few ticks late and wobbles; it only lands a hit when its crosshair is on you and you're
 * in reach; it times hits on the attack cooldown (low tiers spam or wait too long, high tiers hit right on full charge); it W-taps
 * for sprint knockback, jumps into crits, jump-resets your hits, strafes and keeps its spacing, all as often as that tier does.
 * The axe bot shields (an axe hit breaks it), mace bots smash from the air and the spear bot lunges.
 */
final class Bot {
    static final String[] LEVELS = {"Easy", "Medium", "Hard", "Expert", "Hacker"};
    /** Which tier each level fights like (shown in the bot menu). */
    static final String[] PLAYS_LIKE = {"Tier 5", "Tier 4", "Tier 3", "Tier 2", "Better than any human: 3.6 reach, perfect aim"};
    /**
     * How a tier fights. react: ticks its aim lags behind you; turn: degrees its aim can move a tick; wobble: aim noise (degrees);
     * reach: how far it can hit; chargeMin/Max: ticks it waits between swings (12-13 = full charge on a sword); wtap/crit/jumpReset/strafe:
     * how often it does each (0..1); speed: walking speed; spacing: the distance it tries to fight at.
     */
    record Skill(int react, double turn, double wobble, double reach, int chargeMin, int chargeMax, double wtap, double crit, double jumpReset, double strafe, double speed, double spacing) {}
    static final Skill[] SKILLS = {
        new Skill(6, 9, 7.0, 2.6, 7, 20, 0.10, 0.05, 0.05, 0.20, 0.20, 2.1),
        new Skill(4, 14, 5.0, 2.75, 10, 16, 0.35, 0.15, 0.25, 0.45, 0.24, 2.5),
        new Skill(3, 20, 3.5, 2.9, 12, 14, 0.60, 0.30, 0.50, 0.70, 0.27, 2.75),
        new Skill(2, 28, 2.0, 3.0, 12, 13, 0.85, 0.45, 0.75, 0.85, 0.29, 2.9),
        new Skill(0, 180, 0.3, 3.6, 12, 12, 1.00, 0.60, 0.95, 1.00, 0.31, 3.3)};
    private final ThreadLocalRandom random = ThreadLocalRandom.current();
    private final Player player; private final int level; private final Skill s; private final boolean mace, axe, spear;
    LivingEntity body; private int sinceSwing = 20, wait, strafe = 1, strafeFor, stun, special = 80, guard, resetIn = -1, backOff; private double peak; private boolean diving;
    private float yaw, pitch; private final ArrayDeque<Location> seen = new ArrayDeque<>();

    Bot(Kits kits, Player player, Location at, String kit, int level) {
        this.player = player; this.level = Math.clamp(level, 0, LEVELS.length - 1); this.s = SKILLS[this.level]; mace = kit.endsWith("Mace"); axe = kit.equals("Axe"); spear = kit.equals("Spear Mace");
        body = at.getWorld().spawn(at, Mannequin.class, m -> {
            m.setPersistent(false); m.setDescription(null); m.setImmovable(false); m.customName(Component.text(LEVELS[this.level] + " Bot", this.level == 4 ? NamedTextColor.DARK_PURPLE : NamedTextColor.RED)); m.setCustomNameVisible(true);
            EntityEquipment eq = m.getEquipment(); ItemStack[] armor = kits.armor(kit); for (int i = 0; i < 4; i++) armor[i] = armor[i] == null ? null : armor[i].clone(); eq.setArmorContents(armor);
            if (axe) eq.setItemInOffHand(new ItemStack(Material.SHIELD));
            Avatars.mark(m); // shows as a player so its swings animate
        });
        yaw = at.getYaw(); pitch = 0; wait = next(); hold(weapon());
    }
    private int next() { return random.nextInt(s.chargeMin(), s.chargeMax() + 1) + (axe ? 7 : 0); } // an axe charges slower (1 s)
    private Material weapon() { return axe ? Material.DIAMOND_AXE : mace ? Material.NETHERITE_SWORD : Material.DIAMOND_SWORD; }
    private void hold(Material m) { if (body.getEquipment().getItemInMainHand().getType() != m) body.getEquipment().setItemInMainHand(new ItemStack(m)); }
    boolean alive() { return body != null && body.isValid() && !body.isDead(); }
    void remove() { if (body != null) body.remove(); body = null; }
    /** It got hit: knockback plays out (shorter for better players), and it may jump-reset it. */
    void hurt() { stun = new int[]{12, 9, 7, 5, 3}[level]; if (random.nextDouble() < s.jumpReset()) resetIn = 1; }

    void tick() {
        if (!alive()) return;
        // what it "sees": where you were a few ticks ago (reaction time)
        seen.addLast(player.getLocation()); while (seen.size() > s.react() + 1) seen.removeFirst(); Location you = seen.peekFirst();
        Vector to = you.toVector().add(new Vector(0, 1.0, 0)).subtract(body.getEyeLocation().toVector()); double flat = Math.hypot(to.getX(), to.getZ());
        aim((float) Math.toDegrees(Math.atan2(-to.getX(), to.getZ())), (float) -Math.toDegrees(Math.atan2(to.getY(), Math.max(0.1, flat))));
        sinceSwing++; if (special > 0) special--; if (backOff > 0) backOff--;
        if (resetIn >= 0 && resetIn-- == 0 && body.isOnGround()) { Vector v = body.getVelocity(); body.setVelocity(new Vector(v.getX() * 0.55, 0.42, v.getZ() * 0.55)); } // jump reset: less knockback taken
        Vector real = player.getLocation().toVector().subtract(body.getLocation().toVector()); double dist = Math.hypot(real.getX(), real.getZ());
        if (diving) { dive(real, dist); return; }
        if (stun > 0) { stun--; return; } // let knockback play out
        if (axe) shield(dist);
        Vector ahead = flat < 0.05 ? new Vector() : new Vector(to.getX() / flat, 0, to.getZ() / flat);
        if (mace && special == 0 && body.isOnGround() && dist < 14) { leap(ahead, dist); return; }
        if (spear && sinceSwing > 18 && dist > 5 && dist < 12 && body.isOnGround() && random.nextInt(Math.max(2, 14 - level * 3)) == 0) { lunge(ahead); return; }
        move(ahead, dist);
        // swing: only on its timing, with you in reach and its crosshair on you
        if (sinceSwing >= wait && guard == 0 && near() <= s.reach() && onTarget() && body.hasLineOfSight(player)) swingAt();
        else if (sinceSwing >= wait + 6 && near() <= s.reach() + 0.6 && random.nextDouble() < 0.15 * (4 - Math.min(level, 3))) { body.swingMainHand(); sinceSwing = 0; wait = next(); } // low tiers whiff
    }
    /** Turns its view toward where it saw you, no faster than that tier can, with a little wobble. */
    private void aim(float wantYaw, float wantPitch) {
        float dy = wrap(wantYaw - yaw), dp = wantPitch - pitch, max = (float) s.turn();
        yaw += Math.clamp(dy, -max, max) + (float) (random.nextGaussian() * s.wobble() * 0.35); pitch = Math.clamp(pitch + Math.clamp(dp, -max, max) + (float) (random.nextGaussian() * s.wobble() * 0.2), -80f, 80f);
        body.setRotation(yaw, pitch); if (body instanceof Mannequin m) m.setBodyYaw(yaw);
    }
    private static float wrap(float a) { a %= 360; if (a > 180) a -= 360; if (a < -180) a += 360; return a; }
    /** Is its crosshair actually on your hitbox (from where you really are now)? */
    private boolean onTarget() {
        Location eye = body.getEyeLocation(); Vector look = eye.getDirection(); var box = player.getBoundingBox().expand(0.1);
        var hit = box.rayTrace(eye.toVector(), look, s.reach() + 0.5); return hit != null || level == 4;
    }
    private void move(Vector ahead, double dist) {
        if (!body.isOnGround()) return;
        if (--strafeFor <= 0) { strafe = random.nextBoolean() ? 1 : -1; strafeFor = random.nextInt(8, 30 - level * 3); }
        double speed = s.speed() * (guard > 0 ? 0.4 : 1), want = backOff > 0 ? s.spacing() + 0.9 : s.spacing();
        double push = dist > want + 0.3 ? 1 : dist < want - 0.5 ? -0.7 : sinceSwing < wait - 4 ? -0.15 : 0.5; // close in when the hit is ready, else hold spacing
        Vector side = new Vector(-ahead.getZ(), 0, ahead.getX()).multiply(strafe * (random.nextDouble() < s.strafe() && dist < 6 ? speed * 0.7 : 0.02));
        Vector v = ahead.clone().multiply(push * speed).add(side);
        boolean critJump = sinceSwing >= wait - 7 && sinceSwing <= wait - 5 && dist < 3.8 && random.nextDouble() < s.crit(); // jump so the next hit lands falling
        v.setY(critJump ? 0.42 : body.getVelocity().getY()); body.setVelocity(v);
    }
    private void swingAt() {
        hold(weapon()); body.swingMainHand();
        double charge = Math.min(1, sinceSwing / (axe ? 20.0 : 12.5)), scale = 0.2 + 0.8 * charge * charge; // vanilla: early hits are weak
        boolean crit = charge > 0.9 && !body.isOnGround() && body.getVelocity().getY() < -0.05;
        boolean wtap = charge > 0.9 && random.nextDouble() < s.wtap();
        sinceSwing = 0; wait = next(); backOff = wtap ? 6 : 0; // after a W-tap it steps back out, like a real S-tap/W-tap
        strike((axe ? 9 : mace ? 8 : 7) * scale, crit, wtap);
    }
    private void strike(double damage, boolean crit, boolean sprint) {
        if (axe && player.isBlocking()) { player.setCooldown(Material.SHIELD, 100); player.clearActiveItem(); player.getWorld().playSound(player.getLocation(), Sound.ITEM_SHIELD_BREAK, 1, 1); return; }
        player.damage(crit ? damage * 1.5 : damage, body); if (crit) player.getWorld().spawnParticle(Particle.CRIT, player.getEyeLocation(), 12, 0.3, 0.4, 0.3, 0.2);
        if (sprint) { Vector push = player.getLocation().toVector().subtract(body.getLocation().toVector()).setY(0); if (push.lengthSquared() > 0) player.setVelocity(player.getVelocity().add(push.normalize().multiply(0.45)).setY(Math.max(player.getVelocity().getY(), 0.36))); }
    }
    /** Raises the shield now and then. An axe hit takes it away for five seconds, as with a real player. */
    private void shield(double flat) {
        if (guard > 0 && --guard == 0) { body.clearActiveItem(); special = random.nextInt(30, Math.max(31, 90 - level * 15)); }
        else if (guard == 0 && special == 0 && sinceSwing > 4 && flat < 5) { guard = random.nextInt(15, 30 + level * 8); body.startUsingItem(EquipmentSlot.OFF_HAND); }
    }
    /** True when this hit broke or was stopped by the shield. */
    boolean blocks(Material with) {
        if (guard == 0) return false;
        if (with.name().endsWith("_AXE")) { guard = 0; special = 100; body.clearActiveItem(); body.getWorld().playSound(body.getLocation(), Sound.ITEM_SHIELD_BREAK, 1, 1); } else body.getWorld().playSound(body.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1, 1);
        return true;
    }
    private void leap(Vector ahead, double flat) {
        diving = true; hold(Material.MACE); peak = body.getLocation().getY(); body.setVelocity(ahead.multiply(Math.min(0.5, flat * 0.05)).setY(new double[]{0.95, 1.15, 1.35, 1.5, 1.6}[level]));
        body.getWorld().spawnParticle(Particle.GUST, body.getLocation(), 1); body.getWorld().playSound(body.getLocation(), Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1, 1);
    }
    private void dive(Vector to, double flat) {
        double y = body.getLocation().getY(); peak = Math.max(peak, y); Vector v = body.getVelocity(); double pull = new double[]{0.10, 0.17, 0.24, 0.32, 0.4}[level];
        if (flat > 0.3) body.setVelocity(new Vector(to.getX() / flat * Math.min(pull, flat * 0.3), v.getY(), to.getZ() / flat * Math.min(pull, flat * 0.3)));
        double fall = peak - y;
        if (fall > 1.5 && near() <= Math.min(s.reach(), 3.0) && onTarget()) {
            body.swingMainHand(); double damage = 6 + Math.min(3, fall) * 4 + Math.clamp(fall - 3, 0, 5) * 2; player.damage(damage, body);
            player.getWorld().playSound(player.getLocation(), fall > 5 ? Sound.ITEM_MACE_SMASH_GROUND_HEAVY : Sound.ITEM_MACE_SMASH_GROUND, 1, 1); body.setVelocity(new Vector(0, 0.3, 0)); land();
        } else if (body.isOnGround() && fall > 0.5) land();
    }
    private void land() { diving = false; sinceSwing = 0; wait = next(); special = new int[]{150, 110, 80, 55, 40}[level] + random.nextInt(40); hold(weapon()); }
    private void lunge(Vector ahead) {
        hold(Material.NETHERITE_SPEAR); body.swingMainHand(); body.setVelocity(ahead.clone().multiply(1.1).setY(0.12)); sinceSwing = 0; wait = 18; stun = 6; body.getWorld().playSound(body.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1, 0.7f);
        if (near() < 5.5 + Math.min(level, 3) && random.nextDouble() < 0.4 + level * 0.12) strike(8, false, false);
    }
    private double near() {
        Location from = body.getEyeLocation(); var b = player.getBoundingBox();
        return from.distance(new Location(from.getWorld(), Math.clamp(from.getX(), b.getMinX(), b.getMaxX()), Math.clamp(from.getY(), b.getMinY(), b.getMaxY()), Math.clamp(from.getZ(), b.getMinZ(), b.getMaxZ())));
    }
}
