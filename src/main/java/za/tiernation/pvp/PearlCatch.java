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
 * same tick (or within MIN_GAP ticks) never counts: that was an insta catch onto yourself. The pearl must also be MIN_DISTANCE out.
 */
final class PearlCatch {
    static final int MIN_GAP = 3, AIR_GAP = 1, WINDOW = 14; // ticks between the pearl and the wind charge: a same-tick (or 1-2 tick) double click is an insta catch onto yourself, so it never counts
    static final double MIN_DISTANCE = 3.0, AIR_DISTANCE = 2.0, MAX_UP = 0.65; // the pearl must be this far from your eyes when it is caught (was 4 from your feet: a pearl thrown up while you rise stays right above you, so those catches were refused); after it you rise a little, hang, then fall
    static final double SAME_LINE = Math.toRadians(45); // diagonal catches: you re-aim at the pearl as it rises, so the second throw can point a bit higher
    static final double CATCH_R = 1.5, STEER = Math.toRadians(5), STEER_CONE = Math.toRadians(30); // a diagonal pearl drops under the charge's straight line: bend a little more so they still meet
    /**
     * air: thrown while airborne (rising off a wind charge). Up there the catch is the rising pearl-catch tech: both thrown 1-2 ticks
     * apart and caught 2-3 blocks above you, so it needs only AIR_GAP ticks and AIR_DISTANCE. From the ground a double click like
     * that is an insta catch onto yourself (a free boost), so there it takes MIN_GAP ticks and MIN_DISTANCE.
     */
    private record Thrown(EnderPearl pearl, Vector aim, long tick, boolean air) {}
    private final TierNationPvP plugin; private final Map<UUID, Thrown> pearls = new HashMap<>(); private long now;
    private record Chase(Player player, EnderPearl pearl, double minDistance) {}
    /** wind charge -> the pearl it's chasing: vanilla bursts a charge the moment it touches the pearl, before our per-tick check sees it */
    private final Map<UUID, Chase> chasing = new HashMap<>();
    PearlCatch(TierNationPvP plugin) { this.plugin = plugin; Bukkit.getScheduler().runTaskTimer(plugin, () -> now++, 1, 1); }

    /** Did this player throw a pearl in the last WINDOW ticks (so a wind charge now is a pearl catch, not a reset)? */
    /** Our own catch help, off by default: the RESTPearlCatch plugin does catches now (pearl-catch.builtin: true turns ours back on). Pearls are still tracked so a wind charge right after one is never a reset. */
    boolean builtin() { return plugin.getConfig().getBoolean("pearl-catch.builtin", false); }
    boolean recentPearl(Player p) { Thrown t = pearls.get(p.getUniqueId()); return t != null && t.pearl.isValid() && now - t.tick <= WINDOW; }
    void launched(Player p, Projectile thrown) {
        if (thrown instanceof EnderPearl pearl) { pearls.put(p.getUniqueId(), new Thrown(pearl, p.getEyeLocation().getDirection(), now, !p.isOnGround())); return; }
        if (!(thrown instanceof WindCharge charge) || !builtin()) return;
        Thrown t = pearls.get(p.getUniqueId()); if (t == null || !t.pearl.isValid() || now - t.tick < (t.air ? AIR_GAP : MIN_GAP) || now - t.tick > WINDOW) return;
        if (p.getEyeLocation().getDirection().angle(t.aim) > SAME_LINE) return;
        pearls.remove(p.getUniqueId()); // one catch per pearl
        EnderPearl pearl = t.pearl;
        // Minemen wind charge reset: a wind charge fired down in the air stalls you (see Events.windThrown), so a pearl thrown down
        // just before it is not caught onto: no teleport down.
        Session session = plugin.session(p); boolean reset = t.aim.getY() < -0.85 && p.getEyeLocation().getDirection().getY() < -0.85 && session != null && Boolean.TRUE.equals(session.windResets());
        double minD = t.air ? AIR_DISTANCE : MIN_DISTANCE; chasing.put(charge.getUniqueId(), new Chase(p, pearl, minD));
        new BukkitRunnable() {
            int life = 0; Vector lastCharge = charge.getLocation().toVector(), lastPearl = pearl.getLocation().toVector();
            @Override public void run() {
                if (!charge.isValid() || !pearl.isValid() || ++life > 60) { chasing.remove(charge.getUniqueId()); cancel(); return; }
                Vector nowCharge = charge.getLocation().toVector(), nowPearl = pearl.getLocation().toVector();
                // Closest the two came this tick (both moved, so check along the way, not just where they ended up).
                double closest = Double.MAX_VALUE;
                for (int k = 0; k <= 4; k++) { double f = k / 4.0; Vector c = lastCharge.clone().multiply(1 - f).add(nowCharge.clone().multiply(f)), q = lastPearl.clone().multiply(1 - f).add(nowPearl.clone().multiply(f)); closest = Math.min(closest, c.distance(q)); }
                lastCharge = nowCharge; lastPearl = nowPearl;
                Vector gap = nowPearl.clone().subtract(nowCharge); double d = gap.length();
                if (reset) { cancel(); return; } // pearl + wind charge straight down in a resets match: that's the reset (the wind charge stalls you), never a catch down onto the pearl
                if (!reset && closest <= CATCH_R && pearl.getLocation().distance(p.getEyeLocation()) >= minD) {
                    doCatch(p, pearl, charge);
                    cancel(); return;
                }
                // A little aim help: only when it's already heading close to the pearl, and only a few degrees a tick. Speed stays the charge's own.
                Vector v = charge.getVelocity(); double speed = v.length();
                if (speed > 0.01 && d > 0.01) { double off = v.angle(gap); if (off > 0.0001 && off < STEER_CONE) { double turn = Math.min(off, STEER) / off; Vector dir = v.clone().normalize(), want = gap.clone().normalize(); charge.setVelocity(dir.multiply(1 - turn).add(want.multiply(turn)).normalize().multiply(speed)); } }
            }
        }.runTaskTimer(plugin, 1, 1);
    }

    /** The catch: you go to the pearl right where it is, mid-air, as if it had landed there, and the wind charge bursts on the spot. */
    private void doCatch(Player p, EnderPearl pearl, WindCharge charge) {
        chasing.remove(charge.getUniqueId());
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
    }
    /**
     * The wind charge touched something (Events calls this from ProjectileHitEvent). Vanilla bursts it on the spot, which is what
     * happened in a clip of a missed catch: the charge flew straight into the pearl and burst before the per-tick check could see it.
     * If it hit the pearl, or burst right next to it, that's a catch. Returns true to stop vanilla's burst.
     */
    boolean hit(WindCharge charge, Entity hitEntity, Location where) {
        if (!builtin()) return false;
        Chase c = chasing.get(charge.getUniqueId()); if (c == null) return false;
        EnderPearl pearl = c.pearl(); Player p = c.player();
        if (!pearl.isValid() || !p.isOnline()) { chasing.remove(charge.getUniqueId()); return false; }
        boolean onIt = pearl.equals(hitEntity) || (where != null && where.getWorld() == pearl.getWorld() && where.distance(pearl.getLocation()) <= CATCH_R + 0.6);
        if (!onIt || pearl.getLocation().distance(p.getEyeLocation()) < c.minDistance()) { chasing.remove(charge.getUniqueId()); return false; }
        doCatch(p, pearl, charge); return true;
    }
}
