package za.tiernation.pvp;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityDamageEvent;

/** Free for all: one open arena per gamemode. Join and leave whenever you like. A kill heals you and refills your kit. */
public final class Ffa implements Session {
    static final List<String> KITS = List.of("Sword", "Axe", "Mace", "Spear Mace"); // also the bot fight gamemodes
    /** The FFA arenas: the four above plus Crystal (on the Mushroom Arena, with block placing; the map grows back). */
    static final List<String> ARENAS = List.of("Sword", "Axe", "Mace", "Spear Mace", "Crystal");
    private static final int PROTECTED = 60, TAG = 15 * 20;
    static final class Fighter { int safe = PROTECTED, tag, kills, deaths, streak; UUID last; }
    private final TierNationPvP plugin; private final ArenaWorld.Arena arena; private final String kit; final Map<Player, Fighter> in = new LinkedHashMap<>();
    /** Wind charge resets are on in Spear Mace FFA, as in ranked Spear Mace. Other FFAs keep vanilla wind charges. */
    @Override public Boolean windResets() { return "Spear Mace".equals(kit) ? Boolean.TRUE : null; }
    private boolean ready, over; private int clock;

    Ffa(TierNationPvP plugin, ArenaWorld.Arena arena, String kit) {
        this.plugin = plugin; this.arena = arena; this.kit = kit; arena.terrain = crystal();
        arena.load().whenComplete((ok, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (over) return;
            if (error != null) { for (Player p : List.copyOf(in.keySet())) { p.sendMessage(Ui.bad("The arena did not load. Try again.")); left(p); } return; }
            arena.reset(); arena.openForFfa(); ready = true; in.keySet().forEach(this::spawn);
        }));
    }
    void add(Player p) { in.put(p, new Fighter()); tell(p.getName() + " joined", NamedTextColor.GRAY); if (ready) spawn(p); }
    private void tell(String text, NamedTextColor color) { for (Player p : in.keySet()) p.sendMessage(Ui.line(text, color)); }
    /** Where a match starts (inside a gate room on gated maps), on whichever side is further from everyone else. */
    private void spawn(Player p) {
        var r = ThreadLocalRandom.current(); double best = -1; Location at = null;
        for (int i = 0; i < 12; i++) {
            Location l = i < 2 ? arena.ffaSpawn(i == 0 ? -1 : 1, 0, 0) : arena.ffaSpawn(i % 2 == 0 ? -1 : 1, r.nextInt(-2, 3), r.nextInt(-2, 3));
            if (!arena.inside(l) || !l.getBlock().isPassable() || !l.clone().add(0, 1, 0).getBlock().isPassable() || l.clone().add(0, -1, 0).getBlock().isPassable()) continue; // on the map, room to stand, ground under you
            double near = 200; for (Player o : in.keySet()) if (!o.equals(p) && o.getWorld() == l.getWorld()) near = Math.min(near, o.getLocation().distance(l));
            if (near > best) { best = near; at = l; }
        }
        if (at == null) at = arena.at(0.5, ArenaShape.ground(arena.theme, 0, 0) + 1, 0.5, 0);
        TierNationPvP.fresh(p, GameMode.SURVIVAL); plugin.kits.give(p, kit); p.teleport(at); Fighter f = in.get(p); f.safe = PROTECTED; f.tag = 0; f.last = null;
    }
    /** Crystal FFA: /top puts you back up on the floor (the nearest spot that still has ground), not while in combat. */
    void top(Player p) {
        Fighter f = in.get(p); if (f == null || !ready || over) return;
        if (!crystal()) { p.sendMessage(Ui.bad("/top is for Crystal FFA.")); return; }
        if (f.tag > 0) { p.sendMessage(Ui.bad("Not while you're in combat (" + (f.tag + 19) / 20 + "s).")); return; }
        Location l = p.getLocation(); int cx = l.getBlockX() - arena.x, cz = l.getBlockZ() - arena.z;
        for (int r = 0; r <= 16; r++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue; int x = cx + dx, z = cz + dz, y = ArenaShape.ground(arena.theme, x, z);
            Location to = arena.at(x + 0.5, y + 1, z + 0.5, l.getYaw()); to.setPitch(l.getPitch());
            if (!arena.inside(to) || to.clone().add(0, -1, 0).getBlock().isPassable() || !to.getBlock().isPassable() || !to.clone().add(0, 1, 0).getBlock().isPassable()) continue;
            if (to.getY() <= l.getY() + 0.5 && r == 0) { p.sendMessage(Ui.line("You're already on top.", NamedTextColor.GRAY)); return; }
            p.setFallDistance(0); p.setVelocity(new org.bukkit.util.Vector()); p.teleport(to); p.playSound(p, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f); return;
        }
        p.sendMessage(Ui.bad("Couldn't find solid floor near you."));
    }
    @Override public ArenaWorld.Arena arena() { return arena; }
    @Override public String kit() { return kit; }
    @Override public boolean active(Player p) { return ready && !over && in.containsKey(p); }
    @Override public List<String[]> info(Player p) { Fighter f = in.get(p); if (f == null) return List.of(); return List.of(new String[]{"FFA", kit}, new String[]{"players", "" + in.size()}, new String[]{"kills", "" + f.kills}, new String[]{"deaths", "" + f.deaths}, new String[]{"streak", "" + f.streak}, new String[]{"best streak", "" + stats(p).best}); }
    @Override public boolean building() { return crystal(); }
    private boolean crystal() { return "Crystal".equals(kit); }

    @Override public void tick() {
        if (!ready || over) return; clock++;
        if (crystal() && clock % 100 == 0) arena.regen(30_000); // blown-up and placed blocks grow back after 30 s
        for (var e : in.entrySet()) {
            Player p = e.getKey(); Fighter f = e.getValue(); if (f.safe > 0) f.safe--; if (f.tag > 0) f.tag--;
            if (!arena.inside(p.getLocation())) plugin.bounds.rescue(p, arena);
            if (clock % 10 == 0) p.sendActionBar(f.safe > 0 ? Component.text("Protected " + (f.safe + 19) / 20 + "s", NamedTextColor.GREEN) : f.tag > 0 ? Component.text("In combat " + (f.tag + 19) / 20 + "s", NamedTextColor.RED) : Component.text("Streak " + f.streak + "   /leave to stop", NamedTextColor.GRAY));
        }
    }
    @Override public boolean damage(Player victim, EntityDamageEvent e, Entity attacker) {
        Fighter v = in.get(victim); if (!ready || over || v == null) return false;
        if (attacker instanceof Player a && !a.equals(victim)) {
            Fighter f = in.get(a); if (f == null || v.safe > 0) { if (f != null) a.sendActionBar(Component.text(victim.getName() + " is protected", NamedTextColor.YELLOW)); return false; }
            f.safe = 0; f.tag = v.tag = TAG; v.last = a.getUniqueId(); f.last = victim.getUniqueId();
            return true;
        }
        return v.safe == 0;
    }
    @Override public void died(Player p) { Match.burst(p.getLocation()); Match.deathSound(plugin, p.getLocation(), p.getKiller()); lost(p); spawn(p); Ui.title(p, Component.text("You died", NamedTextColor.RED), Component.empty(), 0, 20, 8); }
    private void lost(Player p) {
        Fighter f = in.get(p); Player k = f.tag > 0 && f.last != null ? Bukkit.getPlayer(f.last) : null; arena.world().strikeLightningEffect(p.getLocation());
        f.deaths++; f.streak = 0; stats(p).deaths++; plugin.profiles.touch();
        if (k == null || !in.containsKey(k)) { tell(p.getName() + " died", NamedTextColor.GRAY); return; }
        Fighter w = in.get(k); w.kills++; w.streak++; w.tag = 0; var s = stats(k); s.kills++; s.best = Math.max(s.best, w.streak);
        tell(k.getName() + " killed " + p.getName() + String.format(Locale.ROOT, " with %.1f hearts left", k.getHealth() / 2) + (w.streak % 5 == 0 ? ". " + w.streak + " in a row!" : ""), w.streak % 5 == 0 ? NamedTextColor.GOLD : NamedTextColor.YELLOW);
        k.setHealth(20); k.setFoodLevel(20); k.setSaturation(0); k.setFireTicks(0); int held = k.getInventory().getHeldItemSlot(); plugin.kits.give(k, kit); k.getInventory().setHeldItemSlot(held);
        k.playSound(k, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
    }
    private Profiles.Ffa stats(Player p) { return plugin.profiles.of(p.getUniqueId(), p.getName()).ffa.computeIfAbsent(kit, x -> new Profiles.Ffa()); }
    /** Leaving in the middle of a fight gives the other player the kill. */
    @Override public void left(Player p) {
        if (!in.containsKey(p)) return; if (ready && in.get(p).tag > 0) lost(p); in.remove(p); plugin.toLobby(p); tell(p.getName() + " left", NamedTextColor.GRAY);
        if (in.isEmpty() && !over) { over = true; arena.closeForFfa(); plugin.ended(this); arena.release(); }
    }
    @Override public void abort() { over = true; arena.closeForFfa(); arena.reset(); }
}
