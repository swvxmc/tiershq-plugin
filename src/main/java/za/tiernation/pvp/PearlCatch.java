package za.tiernation.pvp;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * Pearl catching made forgiving. Throw a pearl, then a wind charge along the same line quickly enough, and the
 * wind charge finds the pearl even if you never moved your crosshair. When it reaches it you teleport to the pearl, mid-air. Each pearl can be caught once, and pearls
 * keep their normal one second cooldown, so it can't be spammed.
 */
final class PearlCatch {
    static final int MIN_GAP = 0, WINDOW = 16; // ticks between the pearl and the wind charge
    static final double MIN_DISTANCE = 5, MAX_UP = 0.65; // like LA Practice: you keep rising a little after the catch, then hang and fall // the pearl must be this far from you when it is caught
    static final double SAME_LINE = Math.toRadians(28);
    private record Thrown(EnderPearl pearl, Vector aim, long tick) {}
    private final TierNationPvP plugin; private final Map<UUID, Thrown> pearls = new HashMap<>(); private long now;
    PearlCatch(TierNationPvP plugin) { this.plugin = plugin; Bukkit.getScheduler().runTaskTimer(plugin, () -> now++, 1, 1); }

    void launched(Player p, Projectile thrown) {
        if (thrown instanceof EnderPearl pearl) { pearls.put(p.getUniqueId(), new Thrown(pearl, p.getEyeLocation().getDirection(), now)); return; }
        if (!(thrown instanceof WindCharge charge)) return;
        Thrown t = pearls.get(p.getUniqueId()); if (t == null || !t.pearl.isValid() || now - t.tick < MIN_GAP || now - t.tick > WINDOW) return;
        if (p.getEyeLocation().getDirection().angle(t.aim) > SAME_LINE) return;
        pearls.remove(p.getUniqueId()); // one catch per pearl
        EnderPearl pearl = t.pearl;
        new BukkitRunnable() {
            int life = 0;
            @Override public void run() {
                if (!charge.isValid() || !pearl.isValid() || ++life > 50) { cancel(); return; }
                Vector gap = pearl.getLocation().toVector().subtract(charge.getLocation().toVector()); double d = gap.length();
                if (d < 2.0 && pearl.getLocation().distance(p.getLocation()) >= MIN_DISTANCE) {
                    // Caught: you go to the pearl right where it is, mid-air, as if it had landed there, and the wind charge bursts on the spot.
                    Vector carry = pearl.getVelocity().clone(); Vector flat = carry.clone().setY(0); if (flat.length() > 1.2) flat.normalize().multiply(1.2); carry = flat.setY(carry.getY());
                    // Where the pearl is on your screen: one tick on from where the server last moved it, unless that is inside a block.
                    Location at = pearl.getLocation(); Location ahead = at.clone().add(pearl.getVelocity());
                    if (ahead.getBlock().isPassable() && ahead.clone().add(0, 1, 0).getBlock().isPassable()) at = ahead;
                    at.setYaw(p.getLocation().getYaw()); at.setPitch(p.getLocation().getPitch()); // you keep looking where you were looking
                    pearl.remove();
                    charge.remove();
                    if (p.isOnline() && p.teleport(at, org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.ENDER_PEARL, io.papermc.paper.entity.TeleportFlag.Relative.VELOCITY_X, io.papermc.paper.entity.TeleportFlag.Relative.VELOCITY_Y, io.papermc.paper.entity.TeleportFlag.Relative.VELOCITY_Z)) {
                        // You keep the pearl's speed and get the wind burst's lift on top. Sent now and again next tick, so the teleport can't wipe it.
                        Vector go = carry.clone().setY(Math.max(-0.6, Math.min(carry.getY(), MAX_UP))); // only the pearl's own speed: no extra boost upward
                        p.setVelocity(go); p.setFallDistance(0); // cooldowns stay as the throws left them: a catch never resets them to full
                        Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) p.setVelocity(go.clone().setY(go.getY() - 0.08)); });
                        p.getWorld().playSound(at, Sound.ENTITY_PLAYER_TELEPORT, 1, 1); p.getWorld().playSound(at, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1, 1);
                        p.getWorld().spawnParticle(Particle.GUST_EMITTER_SMALL, at.clone().add(0, -0.4, 0), 1); p.getWorld().spawnParticle(Particle.PORTAL, at, 30, 0.3, 0.6, 0.3, 0.2);
                    }
                    cancel(); return;
                }
                // Always faster than the pearl, so it catches up on steep and diagonal throws too.
                double speed = Math.max(pearl.getVelocity().length() + 0.9, 2.2); charge.setVelocity(gap.multiply(Math.min(speed, d) / d));
            }
        }.runTaskTimer(plugin, 1, 1);
    }
}
