package za.tiernation.pvp;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.entity.WindCharge;
import org.bukkit.event.*;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.util.Vector;

/**
 * The wind charge reset from the WindCharge Reset mod (Duuchniuk, Fabric 1.21.11), rebuilt for Paper because Paper can't load
 * Fabric mods. Fire a wind charge while falling, looking down, with no ground close below you: the charge is used up, your fall
 * stops with a small lift, you keep most of your sideways speed, and fall damage resets. Same rules and numbers as the mod
 * (all in config.yml under wind-reset). Used in the gamemodes that have wind charge resets; our old reset is off while this is on.
 */
final class WindChargeReset implements Listener {
    private final TierNationPvP plugin; private final Map<UUID, Long> cooldown = new HashMap<>();
    WindChargeReset(TierNationPvP plugin) { this.plugin = plugin; }
    /** On unless wind-reset.builtin is true (then our old reset runs instead). */
    boolean on() { return !plugin.getConfig().getBoolean("wind-reset.builtin", false) && plugin.getConfig().getBoolean("wind-reset.enabled", true); }
    private double num(String k, double d) { return plugin.getConfig().getDouble("wind-reset." + k, d); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void thrown(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof WindCharge charge) || !(charge.getShooter() instanceof Player p) || !on()) return;
        Session s = plugin.session(p); if (s == null || !Boolean.TRUE.equals(s.windResets())) return;
        Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline() && charge.isValid() && tryReset(p)) charge.remove(); }); // the mod checks on the charge's first tick, then discards it
    }
    private boolean tryReset(Player p) {
        if (p.isOnGround() || p.isGliding() || p.isInWater()) return false; // requireAirborne
        Vector v = p.getVelocity(); double vy = v.getY();
        if (vy >= 0 || vy > num("min-fall-velocity", -0.25)) return false; // requireFalling
        if (p.getLocation().getPitch() < num("min-pitch-down", 55)) return false;
        double ground = num("min-ground-distance", 10);
        if (ground > 0 && p.getWorld().rayTraceBlocks(p.getLocation().add(0, 0.01, 0), new Vector(0, -1, 0), ground, FluidCollisionMode.NEVER, true) != null) return false; // too close to the ground
        long now = System.currentTimeMillis(); Long until = cooldown.get(p.getUniqueId()); if (until != null && until > now) return false;
        cooldown.put(p.getUniqueId(), now + (long) num("cooldown-ms", 400));
        double up = Math.min(Math.max(vy * num("vertical-brake", 0.25), num("min-upward-velocity", 0.12)), num("max-upward-velocity", 0.45)), side = num("horizontal-multiplier", 0.85);
        p.setVelocity(new Vector(v.getX() * side, up, v.getZ() * side)); p.setFallDistance(0);
        if (plugin.getConfig().getBoolean("wind-reset.sound", true)) p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WIND_CHARGE_WIND_BURST, SoundCategory.PLAYERS, (float) num("sound-volume", 1), (float) num("sound-pitch", 0.67));
        return true;
    }
}
