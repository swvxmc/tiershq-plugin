package za.tiernation.pvp;

import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;

/** A bot opponent for one player. It strafes, crits, uses a shield with the axe kit, and smashes from the air with the mace kits. */
final class Bot {
    static final String[] LEVELS = {"Easy", "Medium", "Hard", "Expert"};
    private final ThreadLocalRandom random = ThreadLocalRandom.current();
    private final Player player; private final String kit; private final int level; private final boolean mace, axe, spear; private final Kits kits;
    LivingEntity body; private int cooldown = 30, strafe = 1, strafeFor, stun, special = 80, guard; private double peak; private boolean diving;

    Bot(Kits kits, Player player, Location at, String kit, int level) {
        this.kits = kits; this.player = player; this.kit = kit; this.level = level; mace = kit.endsWith("Mace"); axe = kit.equals("Axe"); spear = kit.equals("Spear Mace");
        body = at.getWorld().spawn(at, Mannequin.class, m -> {
            m.setPersistent(false); m.setDescription(null); m.setImmovable(false); m.customName(Component.text(LEVELS[level] + " bot", NamedTextColor.RED)); m.setCustomNameVisible(true);
            EntityEquipment eq = m.getEquipment(); ItemStack[] armor = kits.armor(kit); for (int i = 0; i < 4; i++) armor[i] = armor[i] == null ? null : armor[i].clone(); eq.setArmorContents(armor);
            if (axe) eq.setItemInOffHand(new ItemStack(Material.SHIELD));
        });
        hold(weapon());
    }
    private Material weapon() { return axe ? Material.DIAMOND_AXE : mace ? Material.NETHERITE_SWORD : Material.DIAMOND_SWORD; }
    private void hold(Material m) { if (body.getEquipment().getItemInMainHand().getType() != m) body.getEquipment().setItemInMainHand(new ItemStack(m)); }
    boolean alive() { return body != null && body.isValid() && !body.isDead(); }
    void remove() { if (body != null) body.remove(); body = null; }
    void hurt() { stun = new int[]{12, 9, 7, 5}[level]; }

    void tick() {
        if (!alive()) return;
        Vector to = player.getLocation().toVector().subtract(body.getLocation().toVector()); double flat = Math.hypot(to.getX(), to.getZ());
        float yaw = (float) Math.toDegrees(Math.atan2(-to.getX(), to.getZ())), pitch = (float) -Math.toDegrees(Math.atan2(to.getY(), Math.max(0.1, flat)));
        body.setRotation(yaw, pitch); if (body instanceof Mannequin m) m.setBodyYaw(yaw);
        if (cooldown > 0) cooldown--; if (special > 0) special--;
        if (diving) { dive(to, flat); return; }
        if (stun > 0) { stun--; return; } // let knockback play out
        if (axe) shield(flat);
        Vector ahead = flat < 0.05 ? new Vector() : new Vector(to.getX() / flat, 0, to.getZ() / flat);
        if (mace && special == 0 && body.isOnGround() && flat < 14) { leap(ahead, flat); return; }
        if (spear && cooldown == 0 && flat > 5 && flat < 12 && body.isOnGround() && random.nextInt(12 - level * 3) == 0) { lunge(ahead); return; }
        double reach = new double[]{2.5, 2.8, 3.0, 3.0}[level], speed = new double[]{0.20, 0.25, 0.28, 0.30}[level] * (guard > 0 ? 0.4 : 1);
        if (--strafeFor <= 0) { strafe = random.nextBoolean() ? 1 : -1; strafeFor = random.nextInt(12, 32); }
        if (body.isOnGround()) {
            Vector side = new Vector(-ahead.getZ(), 0, ahead.getX()).multiply(strafe);
            double push = flat > reach - 0.2 ? 1 : flat < 1.7 ? -0.6 : cooldown > 5 ? -0.25 : 0.45;
            Vector v = ahead.multiply(push * speed).add(side.multiply(level == 0 ? 0.05 : flat < 5 ? speed * 0.6 : 0.03));
            // Better bots jump into a falling hit for the critical damage.
            v.setY(level > 0 && cooldown > 6 && cooldown < 10 && flat < 4 && random.nextInt(level >= 2 ? 3 : 8) == 0 ? 0.42 : body.getVelocity().getY()); body.setVelocity(v);
        }
        if (cooldown == 0 && guard == 0 && near() <= reach && body.hasLineOfSight(player)) {
            hold(weapon()); body.swingMainHand(); cooldown = (axe ? 20 : 13) + new int[]{14, 5, 0, 0}[level] + random.nextInt(3);
            if (random.nextDouble() > new double[]{0.55, 0.8, 0.95, 1}[level]) return;
            strike(axe ? 9 : mace ? 8 : 7, !body.isOnGround() && body.getVelocity().getY() < -0.05);
        }
    }
    private void strike(double damage, boolean crit) {
        if (axe && player.isBlocking()) { player.setCooldown(Material.SHIELD, 100); player.clearActiveItem(); player.getWorld().playSound(player.getLocation(), Sound.ITEM_SHIELD_BREAK, 1, 1); return; }
        player.damage(crit ? damage * 1.5 : damage, body); if (crit) player.getWorld().spawnParticle(Particle.CRIT, player.getEyeLocation(), 12, 0.3, 0.4, 0.3, 0.2);
    }
    /** Raises the shield now and then. An axe hit takes it away for five seconds, as with a real player. */
    private void shield(double flat) {
        if (guard > 0 && --guard == 0) { body.clearActiveItem(); special = random.nextInt(30, 90 - level * 15); }
        else if (guard == 0 && special == 0 && cooldown > 4 && flat < 5) { guard = random.nextInt(15, 30 + level * 8); body.startUsingItem(EquipmentSlot.OFF_HAND); }
    }
    /** True when this hit broke or was stopped by the shield. */
    boolean blocks(Material with) {
        if (guard == 0) return false;
        if (with.name().endsWith("_AXE")) { guard = 0; special = 100; body.clearActiveItem(); body.getWorld().playSound(body.getLocation(), Sound.ITEM_SHIELD_BREAK, 1, 1); } else body.getWorld().playSound(body.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1, 1);
        return true;
    }
    private void leap(Vector ahead, double flat) {
        diving = true; hold(Material.MACE); peak = body.getLocation().getY(); body.setVelocity(ahead.multiply(Math.min(0.5, flat * 0.05)).setY(new double[]{0.95, 1.15, 1.35, 1.5}[level]));
        body.getWorld().spawnParticle(Particle.GUST, body.getLocation(), 1); body.getWorld().playSound(body.getLocation(), Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1, 1);
    }
    private void dive(Vector to, double flat) {
        double y = body.getLocation().getY(); peak = Math.max(peak, y); Vector v = body.getVelocity(); double pull = new double[]{0.10, 0.17, 0.24, 0.32}[level];
        if (flat > 0.3) body.setVelocity(new Vector(to.getX() / flat * Math.min(pull, flat * 0.3), v.getY(), to.getZ() / flat * Math.min(pull, flat * 0.3)));
        double fall = peak - y;
        if (fall > 1.5 && near() <= 2.9) {
            body.swingMainHand(); double damage = 6 + Math.min(3, fall) * 4 + Math.clamp(fall - 3, 0, 5) * 2; player.damage(damage, body);
            player.getWorld().playSound(player.getLocation(), fall > 5 ? Sound.ITEM_MACE_SMASH_GROUND_HEAVY : Sound.ITEM_MACE_SMASH_GROUND, 1, 1); body.setVelocity(new Vector(0, 0.3, 0)); land();
        } else if (body.isOnGround() && fall > 0.5) land();
    }
    private void land() { diving = false; cooldown = 14; special = new int[]{150, 110, 80, 55}[level] + random.nextInt(40); hold(weapon()); }
    private void lunge(Vector ahead) {
        hold(Material.NETHERITE_SPEAR); body.swingMainHand(); body.setVelocity(ahead.clone().multiply(1.1).setY(0.12)); cooldown = 18; stun = 6; body.getWorld().playSound(body.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1, 0.7f);
        if (near() < 5.5 + level && random.nextDouble() < 0.4 + level * 0.15) strike(8, false);
    }
    private double near() {
        Location from = body.getEyeLocation(); var b = player.getBoundingBox();
        return from.distance(new Location(from.getWorld(), Math.clamp(from.getX(), b.getMinX(), b.getMaxX()), Math.clamp(from.getY(), b.getMinY(), b.getMaxY()), Math.clamp(from.getZ(), b.getMinZ(), b.getMaxZ())));
    }
}
