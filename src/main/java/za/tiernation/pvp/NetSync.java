package za.tiernation.pvp;

import io.papermc.paper.event.entity.EntityKnockbackEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Makes fights feel closer to 0 ping, the way the big practice servers do it.
 * 1. Smooth players: vanilla sends where other players are only every 2nd tick (10 times a second). We send it every tick (20 a second),
 *    so the player you're fighting moves smoothly and is where you see them when you swing.
 * 2. Knockback sync: the server only knows whether you're on the ground from your last movement packet, which is half your ping old,
 *    and the knockback reaches you half your ping later. Falling players about to land got "air" knockback (barely any lift) even though
 *    they were on the ground by the time it arrived. We look ahead by their ping and give them ground knockback, so combos are consistent.
 */
final class NetSync implements Listener {
    private final TierNationPvP plugin;
    private final Map<UUID, double[]> heights = new HashMap<>(); // last two Y positions, for falling speed
    private boolean smoothBroken;
    private Method worldHandle, chunkSource; private Field chunkMap, entityMap, serverEntity, updateInterval; private Method mapGet;

    NetSync(TierNationPvP plugin) { this.plugin = plugin; }

    boolean smooth() { return plugin.getConfig().getBoolean("network.smooth-players", true); }
    boolean kbSync() { return plugin.getConfig().getBoolean("network.knockback-sync", true); }

    /** Every tick: remember heights. Every second: make sure every player is sent every tick (trackers are remade on world changes). */
    void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) { double[] h = heights.computeIfAbsent(p.getUniqueId(), k -> new double[]{p.getLocation().getY(), p.getLocation().getY()}); h[0] = h[1]; h[1] = p.getLocation().getY(); }
        if (Bukkit.getCurrentTick() % 20 == 0 && smooth() && !smoothBroken) for (Player p : Bukkit.getOnlinePlayers()) everyTick(p);
    }

    private void everyTick(Player p) {
        try {
            Object level = (worldHandle != null ? worldHandle : (worldHandle = p.getWorld().getClass().getMethod("getHandle"))).invoke(p.getWorld());
            Object cache = (chunkSource != null ? chunkSource : (chunkSource = level.getClass().getMethod("getChunkSource"))).invoke(level);
            if (chunkMap == null) chunkMap = field(cache.getClass(), "chunkMap");
            Object map = chunkMap.get(cache);
            if (entityMap == null) entityMap = field(map.getClass(), "entityMap");
            Object entities = entityMap.get(map);
            if (mapGet == null) mapGet = entities.getClass().getMethod("get", int.class);
            Object tracked = mapGet.invoke(entities, p.getEntityId()); if (tracked == null) return;
            if (serverEntity == null) serverEntity = field(tracked.getClass(), "serverEntity");
            Object se = serverEntity.get(tracked);
            if (updateInterval == null) updateInterval = field(se.getClass(), "updateInterval");
            if (updateInterval.getInt(se) != 1) updateInterval.setInt(se, 1);
        } catch (Throwable e) {
            smoothBroken = true; plugin.getLogger().warning("Smooth players is off: this server version doesn't allow it (" + e + ")");
        }
    }
    private static Field field(Class<?> c, String name) throws NoSuchFieldException {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) try { Field f = k.getDeclaredField(name); f.setAccessible(true); return f; } catch (NoSuchFieldException ignored) {}
        throw new NoSuchFieldException(name);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void knockback(EntityKnockbackEvent e) {
        if (!kbSync() || !(e.getEntity() instanceof Player v) || (e.getCause() != EntityKnockbackEvent.Cause.DAMAGE && e.getCause() != EntityKnockbackEvent.Cause.ENTITY_ATTACK)) return;
        if (v.isOnGround() || v.isFlying() || v.isGliding() || v.isInsideVehicle() || v.isInWater()) return;
        int ping = v.getPing(); if (ping < 20 || ping > 400) return;
        double[] h = heights.get(v.getUniqueId()); if (h == null) return;
        if (landsWithin(v, h[1] - h[0], Math.min(8, (int) Math.round(ping / 50.0)))) {
            double vy = v.getVelocity().getY(); // the knockback is added to this
            double want = e.getCause() == EntityKnockbackEvent.Cause.DAMAGE ? 0.36 : 0.4; // what vanilla gives someone standing on the ground
            var kb = e.getKnockback(); kb.setY(want - vy); e.setKnockback(kb);
        }
    }
    /** Whether a falling player will have touched the ground within this many ticks. */
    static boolean landsWithin(Player v, double vy, int ticks) {
        if (ticks <= 0 || vy > 0.05) return false; // still going up: really in the air
        var loc = v.getLocation(); double y = loc.getY(), ground = Double.NEGATIVE_INFINITY;
        for (int d = 0; d <= 4; d++) { Block b = loc.clone().subtract(0, d, 0).getBlock(); if (!b.isPassable()) { ground = b.getBoundingBox().getMaxY(); break; } }
        if (ground == Double.NEGATIVE_INFINITY) return false;
        return fallsTo(y, vy, ground, ticks);
    }
    /** Vanilla fall physics, tick by tick: gravity 0.08, drag 0.98. */
    static boolean fallsTo(double y, double vy, double ground, int ticks) {
        for (int t = 0; t < ticks; t++) { vy = (vy - 0.08) * 0.98; y += vy; if (y <= ground + 1e-3) return true; }
        return false;
    }

    @EventHandler public void quit(PlayerQuitEvent e) { heights.remove(e.getPlayer().getUniqueId()); }
}
