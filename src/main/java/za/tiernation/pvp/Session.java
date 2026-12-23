package za.tiernation.pvp;

import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityDamageEvent;

/** Something a player is busy with inside an arena: a match or a training session. */
public interface Session {
    ArenaWorld.Arena arena();
    /** Called every tick. */
    void tick();
    /** The player would have died. The death itself is already cancelled. */
    void died(Player p);
    /** The player used /leave or disconnected. */
    void left(Player p);
    /** Server is stopping: tidy up without recording a result. */
    void abort();
    /** May this damage go through? May also change it. */
    boolean damage(Player victim, EntityDamageEvent event, Entity attacker);
    boolean active(Player p);
    boolean building();
    String kit();
    /** Is this entity a target or bot of this session? */
    default boolean owns(Entity e) { return false; }
    /** The player is about to hit something. Runs before vanilla damage; return true to stop it. */
    default boolean attacked(Player p, Entity e) { return !active(p); }
    /** Vanilla worked out a hit on one of our targets or bots. */
    default void hit(Player p, org.bukkit.event.entity.EntityDamageByEntityEvent e) { e.setCancelled(true); }
    /** Label and value pairs for the side panel. */
    default java.util.List<String[]> info(Player p) { return java.util.List.of(); }
    default void botDied() {}
    default void launched(Projectile p) {}
    /** Finished, with the players still standing where they ended. */
    default boolean over() { return false; }
    /** Wind charge resets: true always, false never, null as in the normal game. */
    default Boolean windResets() { return null; }
    /** The Requeue (lime dye) or Back to Lobby (red dye) button after it ended. */
    default void button(Player p, org.bukkit.Material m) {}
}
