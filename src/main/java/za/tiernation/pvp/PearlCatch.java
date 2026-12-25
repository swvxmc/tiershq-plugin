package za.tiernation.pvp;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * Pearl catching, LA Practice style: harder than our old homing catch, far easier than vanilla. The wind charge flies straight at its
 * normal speed, so you have to aim it at the pearl's path, but it only has to pass within CATCH_R of the pearl (vanilla needs the two tiny
 * hitboxes to touch). When it's already close to on target it bends a little towards the pearl (STEER per tick). A double click in the
 * same tick works: the two fly together and the catch happens once the pearl is MIN_DISTANCE out, so you never catch onto yourself.
 */
final class PearlCatch {
    static final int MIN_GAP = 0, WINDOW = 14; // ticks between the pearl and the wind charge: same-tick double clicks count
    static final double MIN_DISTANCE = 4, MAX_UP = 0.65; // the pearl must be this far from you when it is caught; after it you rise a little, hang, then fall
    static final double SAME_LINE = Math.toRadians(35); // wider than the old 28: aim now matters through the flight instead
    /** Upward speed after a wind charge reset: about the hop of a vanilla burst under your feet. */
    static final double RESET_UP = 0.62;
    static final double CATCH_R = 1.2, STEER = Math.toRadians(3), STEER_CONE = Math.toRadians(20);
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
        // Minemen wind charge reset: pearl and wind charge both thrown (near) straight down. The charge bursts on your pearl right under
        // you instead of catching onto it: the pearl is used up (no teleport), your fall stops dead with no fall damage, and you pop up a little.
        Session session = plugin.session(p); boolean reset = t.aim.getY() < -0.85 && p.getEyeLocation().getDirection().getY() < -0.85 && session != null && !Boolean.FALSE.equals(session.windResets());
        new BukkitRunnable() {
            int life = 0; Vector lastCharge = charge.getLocation().toVector(), lastPearl = pearl.getLocation().toVector();
            @Override public void run() {
                if (!charge.isValid() || !pearl.isValid() || ++life > 60) { cancel(); return; }
                Vector nowCharge = charge.getLocation().toVector(), nowPearl = pearl.getLocation().toVector();
                // Closest the two came this tick (both moved, so check along the way, not just where they ended up).
                double closest = Double.MAX_VALUE;
                for (int k = 0; k <= 4; k++) { double f = k / 4.0; Vector c = lastCharge.clone().multiply(1 - f).add(nowCharge.clone().multiply(f)), q = lastPearl.clone().multiply(1 - f).add(nowPearl.clone().multiply(f)); closest = Math.min(closest, c.distance(q)); }
                lastCharge = nowCharge; lastPearl = nowPearl;
                Vector gap = nowPearl.clone().subtract(nowCharge); double d = gap.length();
                if (reset && closest <= CATCH_R + 0.3) {
                    Location at = pearl.getLocation(); pearl.remove(); charge.teleport(at); charge.explode(); // the burst happens on the pearl, right below you
                    if (p.isOnline()) { Vector v = p.getVelocity(); p.setFallDistance(0); p.setVelocity(v.setY(Math.max(v.getY(), RESET_UP)));
                        Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) { p.setFallDistance(0); Vector w = p.getVelocity(); if (w.getY() < RESET_UP - 0.1) p.setVelocity(w.setY(RESET_UP - 0.08)); } });
                        p.getWorld().playSound(at, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1, 1.1f); }
                    cancel(); return;
                }
                if (!reset && closest <= CATCH_R && pearl.getLocation().distance(p.getLocation()) >= MIN_DISTANCE) {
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
                // A little aim help: only when it's already heading close to the pearl, and only a few degrees a tick. Speed stays the charge's own.
                Vector v = charge.getVelocity(); double speed = v.length();
                if (speed > 0.01 && d > 0.01) { double off = v.angle(gap); if (off > 0.0001 && off < STEER_CONE) { double turn = Math.min(off, STEER) / off; Vector dir = v.clone().normalize(), want = gap.clone().normalize(); charge.setVelocity(dir.multiply(1 - turn).add(want.multiply(turn)).normalize().multiply(speed)); } }
            }
        }.runTaskTimer(plugin, 1, 1);
    }
}
