package za.tiernation.pvp;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * Pearl catching made forgiving. Throw a pearl, then a wind charge along the same line quickly enough, and the
 * wind charge finds the pearl even if you never moved your crosshair. Each pearl can be caught once, and pearls
 * keep their normal one second cooldown, so it can't be spammed.
 */
final class PearlCatch {
    static final int WINDOW = 10; // ticks between the pearl and the wind charge
    static final double SAME_LINE = Math.toRadians(14);
    private record Thrown(EnderPearl pearl, Vector aim, long tick) {}
    private final TierNationPvP plugin; private final Map<UUID, Thrown> pearls = new HashMap<>(); private long now;
    PearlCatch(TierNationPvP plugin) { this.plugin = plugin; Bukkit.getScheduler().runTaskTimer(plugin, () -> now++, 1, 1); }

    void launched(Player p, Projectile thrown) {
        if (thrown instanceof EnderPearl pearl) { pearls.put(p.getUniqueId(), new Thrown(pearl, p.getEyeLocation().getDirection(), now)); return; }
        if (!(thrown instanceof WindCharge charge)) return;
        Thrown t = pearls.get(p.getUniqueId()); if (t == null || !t.pearl.isValid() || now - t.tick > WINDOW) return;
        if (p.getEyeLocation().getDirection().angle(t.aim) > SAME_LINE) return;
        pearls.remove(p.getUniqueId()); // one catch per pearl
        EnderPearl pearl = t.pearl;
        new BukkitRunnable() {
            int life = 0;
            @Override public void run() {
                if (!charge.isValid() || !pearl.isValid() || ++life > 30) { cancel(); return; }
                Vector gap = pearl.getLocation().toVector().subtract(charge.getLocation().toVector()); double d = gap.length();
                if (d < 1.6) {
                    // Burst just behind the pearl so it is thrown on along its path.
                    Vector before = pearl.getVelocity(), back = before.lengthSquared() < 1e-4 ? new Vector(0, -1, 0) : before.clone().normalize().multiply(-0.5);
                    charge.teleport(pearl.getLocation().add(back)); charge.explode();
                    Bukkit.getScheduler().runTask(plugin, () -> { if (!pearl.isValid()) return; Vector v = pearl.getVelocity(); if (v.clone().subtract(before).length() < 0.4) pearl.setVelocity(v.add(back.clone().multiply(-2.2)).add(new Vector(0, 0.35, 0))); });
                    cancel(); return;
                }
                double speed = Math.max(charge.getVelocity().length(), 1.6) + 0.15; charge.setVelocity(gap.multiply(Math.min(speed, d) / d));
            }
        }.runTaskTimer(plugin, 1, 1);
    }
}
