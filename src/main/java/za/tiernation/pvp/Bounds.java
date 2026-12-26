package za.tiernation.pvp;

import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Vector;

/**
 * Keeps fighters on the map: a pearl (or chorus fruit) can't land outside the arena or inside a wall, and anyone who still ends up
 * outside, or stuck inside blocks, is put back where they last stood safely.
 */
final class Bounds implements Listener {
    private final TierNationPvP plugin; private final Map<UUID, Location> safe = new HashMap<>(); private final Map<UUID, Integer> stuck = new HashMap<>();
    Bounds(TierNationPvP plugin) { this.plugin = plugin; }

    /** Every tick. */
    void tick() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            Session s = plugin.session(p); ArenaWorld.Arena a = guarded(s) ? s.arena() : null;
            if (a == null || p.getWorld() != plugin.arenas.world || p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE) { safe.remove(p.getUniqueId()); stuck.remove(p.getUniqueId()); continue; }
            Location l = p.getLocation();
            if (!a.inside(l)) { rescue(p, a); continue; }
            if (inWall(p)) { if (stuck.merge(p.getUniqueId(), 1, Integer::sum) > 10) rescue(p, a); continue; } // half a second inside blocks: glitched in
            stuck.remove(p.getUniqueId());
            if (p.isOnGround() && Bukkit.getCurrentTick() % 5 == 0) safe.put(p.getUniqueId(), l.clone());
        }
    }
    /** Only real fights on the normal maps: drills and the stun slam bot (high above its arena) have their own rules. */
    private static boolean guarded(Session s) { return s instanceof Match || s instanceof Ffa || s instanceof TeamFight || s instanceof BotFight; }
    /** Back to the last safe spot on this map, else the nearer start spot. */
    void rescue(Player p, ArenaWorld.Arena a) {
        Location back = safe.get(p.getUniqueId());
        if (back == null || !a.inside(back) || !open(back)) { Location l = p.getLocation(); back = a.start(l.getX() < a.x ? -1 : 1); if (!open(back)) back = a.at(0.5, ArenaShape.ground(a.theme, 0, 0) + 1, 0.5, 0); }
        back = back.clone(); back.setYaw(p.getLocation().getYaw()); back.setPitch(p.getLocation().getPitch());
        p.setVelocity(new Vector()); p.setFallDistance(0); p.teleport(back, PlayerTeleportEvent.TeleportCause.PLUGIN); stuck.remove(p.getUniqueId());
    }
    /** Feet and head both in solid blocks. */
    private static boolean inWall(Player p) { Block feet = p.getLocation().getBlock(), head = feet.getRelative(0, 1, 0); return solid(feet) && solid(head); }
    private static boolean solid(Block b) { return b.getType().isOccluding() || b.getType() == org.bukkit.Material.BARRIER; }
    private static boolean open(Location l) { Block feet = l.getBlock(); return !solid(feet) && !solid(feet.getRelative(0, 1, 0)); }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void teleport(PlayerTeleportEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL && e.getCause() != PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT) return;
        Session s = plugin.session(e.getPlayer()); ArenaWorld.Arena a = guarded(s) ? s.arena() : null; if (a == null || e.getTo() == null || e.getFrom().getWorld() != plugin.arenas.world) return;
        if (!a.inside(e.getTo()) || !open(e.getTo())) e.setCancelled(true); // off the map or into a wall
    }
    @EventHandler public void quit(PlayerQuitEvent e) { safe.remove(e.getPlayer().getUniqueId()); stuck.remove(e.getPlayer().getUniqueId()); }
}
