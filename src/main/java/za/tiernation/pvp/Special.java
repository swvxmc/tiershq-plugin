package za.tiernation.pvp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;

/**
 * The gamemodes that need their own little map and rules, built in the sky above a normal arena each round (and undone with it):
 *  Sumo: a small platform, no damage, knock them off.
 *  Spleef: two snow floors over the void, a shovel each, no hitting: dig the snow out from under them.
 *  The Bridge: two islands joined by a bridge with a gap; jump into their goal to score (each goal is a round), falling or dying sends you home.
 *  Bed Fight: two islands with a bed each and a middle island; while your bed stands you come back after dying; break theirs, then finish them.
 */
final class Special {
    enum Kind { SUMO, SPLEEF, BRIDGE, BEDFIGHT }
    static final int SKY = 85;
    final Kind kind; private final ArenaWorld.Arena arena; private final boolean[] bed = {true, true};
    private Special(Kind kind, ArenaWorld.Arena arena) { this.kind = kind; this.arena = arena; }

    static Special of(String kit, ArenaWorld.Arena arena) {
        Kind k = switch (kit) { case "Sumo" -> Kind.SUMO; case "Spleef" -> Kind.SPLEEF; case "The Bridge" -> Kind.BRIDGE; case "Bed Fight" -> Kind.BEDFIGHT; default -> null; };
        return k == null ? null : new Special(k, arena);
    }
    static boolean is(String kit) { return kit.equals("Sumo") || kit.equals("Spleef") || kit.equals("The Bridge") || kit.equals("Bed Fight"); }
    /** The Bridge is played to 5 goals. */
    int minRounds() { return kind == Kind.BRIDGE ? 5 : 1; }

    private void set(int x, int y, int z, BlockData d) {
        Block b = arena.world().getBlockAt(arena.x + x, ArenaWorld.FLOOR + SKY + y, arena.z + z);
        if (!b.getBlockData().equals(d)) { arena.remember(b, b.getBlockData(), false); b.setBlockData(d, false); }
    }
    private static BlockData d(Material m) { return m.createBlockData(); }

    /** Builds this round's map. */
    void build() {
        bed[0] = bed[1] = true;
        switch (kind) {
            case SUMO -> { for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) { double r = Math.hypot(x, z); if (r <= 5.5) set(x, 0, z, d(r > 4.6 ? Material.SMOOTH_STONE : Material.WHITE_CONCRETE)); } }
            case SPLEEF -> { for (int x = -13; x <= 13; x++) for (int z = -13; z <= 13; z++) { double r = Math.hypot(x, z); if (r <= 12.5) { set(x, 0, z, d(Material.SNOW_BLOCK)); set(x, -6, z, d(Material.SNOW_BLOCK)); } } }
            case BRIDGE -> {
                for (int side = -1; side <= 1; side += 2) { Material base = side < 0 ? Material.RED_TERRACOTTA : Material.BLUE_TERRACOTTA;
                    for (int x = 15; x <= 25; x++) for (int z = -5; z <= 5; z++) set(side * x, 0, z, d(base));
                    for (int x = 21; x <= 23; x++) for (int z = -1; z <= 1; z++) { set(side * x, 0, z, d(Material.AIR)); set(side * x, -1, z, d(Material.AIR)); set(side * x, -2, z, d(Material.END_PORTAL_FRAME)); } // the goal: a hole at the back of each island
                    for (int x = 20; x <= 24; x++) for (int z = -2; z <= 2; z++) if (Math.abs(z) == 2 || x == 20 || x == 24) set(side * x, 0, z, d(Material.BLACK_CONCRETE)); }
                for (int x = -14; x <= 14; x++) if (Math.abs(x) > 4) for (int z = -1; z <= 1; z++) set(x, 0, z, d(Material.DEEPSLATE_TILES)); // the bridge, with a gap to build across
            }
            case BEDFIGHT -> {
                for (int side = -1; side <= 1; side += 2) { Material base = side < 0 ? Material.RED_TERRACOTTA : Material.BLUE_TERRACOTTA;
                    for (int x = 14; x <= 22; x++) for (int z = -4; z <= 4; z++) set(side * x, 0, z, d(base));
                    Bed foot = (Bed) Bukkit.createBlockData(side < 0 ? Material.RED_BED : Material.BLUE_BED); Bed head = (Bed) foot.clone();
                    org.bukkit.block.BlockFace face = side < 0 ? org.bukkit.block.BlockFace.WEST : org.bukkit.block.BlockFace.EAST; foot.setFacing(face); head.setFacing(face); foot.setPart(Bed.Part.FOOT); head.setPart(Bed.Part.HEAD);
                    set(side * 19, 1, 0, foot); set(side * 20, 1, 0, head);
                    for (int x = 18; x <= 21; x++) for (int z = -1; z <= 1; z++) if (!(z == 0 && (x == 19 || x == 20))) set(side * x, 1, z, d(Material.END_STONE)); } // a little defence round each bed
                for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) set(x, 0, z, d(Material.WHITE_TERRACOTTA)); // the middle island
            }
        }
    }
    /** Where a player starts, and comes back to. */
    Location spawn(int i) {
        int side = i == 0 ? -1 : 1; float yaw = i == 0 ? -90 : 90;
        return switch (kind) {
            case SUMO -> arena.at(side * 3 + 0.5, SKY + 1, 0.5, yaw);
            case SPLEEF -> arena.at(side * 6 + 0.5, SKY + 1, 0.5, yaw);
            case BRIDGE -> arena.at(side * 17 + 0.5, SKY + 1, 0.5, yaw);
            case BEDFIGHT -> arena.at(side * 16 + 0.5, SKY + 1, 0.5, yaw);
        };
    }
    /** Below this a player has fallen off. */
    double voidY() { return ArenaWorld.FLOOR + SKY + (kind == Kind.SPLEEF ? -11 : kind == Kind.SUMO ? -3 : -10); }

    /** Hits: Sumo does no damage (only knockback), Spleef has no hitting at all. Returns false to cancel. */
    boolean damage(Player victim, EntityDamageEvent e) {
        if (kind == Kind.SPLEEF && e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK) return false;
        if (kind == Kind.SUMO) { if (e.getCause() == EntityDamageEvent.DamageCause.FALL) return false; e.setDamage(0.01); Bukkit.getScheduler().runTask(org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(Special.class), () -> { if (victim.isOnline()) victim.setHealth(victim.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue()); }); }
        if (kind != Kind.BEDFIGHT && kind != Kind.BRIDGE && e.getCause() == EntityDamageEvent.DamageCause.FALL) return false;
        return true;
    }
    /** Blocks this mode lets you break: snow in Spleef, the other team's bed in Bed Fight. Blocks players placed are always fine. */
    boolean mayBreak(int team, Block b) {
        if (kind == Kind.SPLEEF) return b.getType() == Material.SNOW_BLOCK;
        if (kind == Kind.BEDFIGHT && b.getType().name().endsWith("_BED")) { boolean theirs = (team == 0) == (b.getType() == Material.BLUE_BED); return theirs; }
        return false;
    }
    /** A bed was broken: that team won't come back any more. Returns the team that lost it, or -1. */
    int bedBroken(Block b) { if (kind != Kind.BEDFIGHT) return -1; int owner = b.getType() == Material.RED_BED ? 0 : b.getType() == Material.BLUE_BED ? 1 : -1; if (owner >= 0) bed[owner] = false; return owner; }
    /** Does this player come back instead of losing the round? */
    boolean respawns(int team) { return kind == Kind.BRIDGE || (kind == Kind.BEDFIGHT && bed[team]); }
    /** The Bridge: standing in the other team's goal scores. */
    boolean inEnemyGoal(int team, Location l) {
        if (kind != Kind.BRIDGE) return false; int side = team == 0 ? 1 : -1; double lx = l.getX() - arena.x, lz = l.getZ() - arena.z, ly = l.getY() - ArenaWorld.FLOOR - SKY;
        return lx * side >= 20.5 && lx * side <= 24 && Math.abs(lz) <= 2 && ly < 0.2 && ly > -3;
    }
    static Component bedLine(boolean mine) { return Component.text(mine ? "Your bed was broken! You won't come back next time." : "You broke their bed! Finish them.", mine ? NamedTextColor.RED : NamedTextColor.GREEN); }
}
