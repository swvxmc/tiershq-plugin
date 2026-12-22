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
}
