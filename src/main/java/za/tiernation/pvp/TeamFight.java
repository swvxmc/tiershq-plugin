package za.tiernation.pvp;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityDamageEvent;

/** A party fight: two teams (Party Split, party vs party) or everyone for themselves (Party FFA). One life each, last team standing wins. */
public final class TeamFight implements Session {
    enum State { LOADING, COUNTDOWN, FIGHT, OVER }
    private static final NamedTextColor[] COLORS = {NamedTextColor.RED, NamedTextColor.BLUE, NamedTextColor.GREEN, NamedTextColor.YELLOW, NamedTextColor.LIGHT_PURPLE, NamedTextColor.AQUA, NamedTextColor.GOLD, NamedTextColor.WHITE};
    private final TierNationPvP plugin; private final ArenaWorld.Arena arena; private final String kit, name;
    private final List<List<Player>> teams; private final Map<Player, Integer> team = new HashMap<>(); private final Set<Player> alive = new HashSet<>();
    private State state = State.LOADING; private int clock;

    TeamFight(TierNationPvP plugin, ArenaWorld.Arena arena, String kit, String name, List<List<Player>> teams) {
        this.plugin = plugin; this.arena = arena; this.kit = kit; this.name = name; this.teams = teams; arena.terrain = Kits.mode(kit).terrain();
        for (int t = 0; t < teams.size(); t++) for (Player p : teams.get(t)) team.put(p, t);
        for (Player p : team.keySet()) { Events.clearChat(p); p.sendMessage(Ui.line(name + ": " + kit + " on " + arena.theme.title + " · match chat: only this fight sees what you type", NamedTextColor.GOLD)); }
        if (teams.size() == 2) for (Player p : team.keySet()) p.sendMessage(Ui.line(names(teams.get(0)), NamedTextColor.RED).append(Component.text(" vs ", NamedTextColor.GRAY)).append(Component.text(names(teams.get(1)), NamedTextColor.BLUE)));
        arena.load().whenComplete((ok, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (state != State.LOADING) return;
            if (error != null) { tell(Ui.bad("That arena did not load, so the fight was cancelled.")); close(); return; }
            begin();
        }));
    }
    private static String names(List<Player> ps) { return String.join(", ", ps.stream().map(Player::getName).toList()); }
    private void tell(Component c) { for (Player p : team.keySet()) if (p.isOnline() && plugin.session(p) == this) p.sendMessage(c); }
    private List<Player> here() { return team.keySet().stream().filter(p -> p.isOnline() && plugin.session(p) == this).toList(); }

    private void begin() {
        arena.reset(); arena.cages(false); state = State.COUNTDOWN; clock = 3 * 20; readyUp.clear();
        double r = Math.min(ArenaShape.radius(arena.theme) * 0.45, 22);
        for (int t = 0; t < teams.size(); t++) {
            List<Player> ps = teams.get(t);
            for (int i = 0; i < ps.size(); i++) {
                Player p = ps.get(i); double a;
                if (teams.size() == 2) a = (t == 0 ? Math.PI : 0) + (i - (ps.size() - 1) / 2.0) * 0.16; else a = Math.PI * 2 * t / teams.size();
                int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r);
                float yaw = (float) Math.toDegrees(Math.atan2(x, -z));
                TierNationPvP.fresh(p, GameMode.SURVIVAL); plugin.kits.give(p, kit); alive.add(p);
                p.teleport(arena.at(x + 0.5, ArenaShape.ground(arena.theme, x, z) + 1, z + 0.5, yaw));
                if (teams.size() == 2) p.sendMessage(Ui.line("You're on the " + (t == 0 ? "red" : "blue") + " team.", COLORS[t]));
            }
        }
    }
    private final java.util.Set<java.util.UUID> readyUp = new java.util.HashSet<>();
    /** Everyone punching during the countdown starts the fight straight away. */
    void punch(Player p) {
        if (state != State.COUNTDOWN || clock <= 2 || !readyUp.add(p.getUniqueId())) return; p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.6f);
        if (readyUp.containsAll(here().stream().map(Player::getUniqueId).toList())) clock = 1;
        else for (Player o : here()) o.sendActionBar(Component.text(readyUp.size() + "/" + here().size() + " ready: punch to start now", NamedTextColor.GREEN));
    }
    @Override public void tick() {
        if (state == State.LOADING) return;
        if (state == State.OVER) { if (--clock <= 0) close(); return; }
        if (state == State.COUNTDOWN) {
            if (clock % 20 == 0 && clock > 0) { int s = clock / 20; for (Player p : here()) { Ui.title(p, Component.text(s, s == 1 ? NamedTextColor.GREEN : NamedTextColor.YELLOW, TextDecoration.BOLD), Component.empty(), 0, 22, 0); p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, 1.6f); } }
            if (--clock <= 0) { state = State.FIGHT; for (Player p : here()) { Ui.title(p, Component.text("⚔ FIGHT ⚔", NamedTextColor.GREEN, TextDecoration.BOLD), Component.text("Good luck!", NamedTextColor.WHITE), 0, 30, 10); p.playSound(p, Sound.ENTITY_BREEZE_WIND_BURST, 1, 0.8f); } }
            return;
        }
        clock++;
        for (Player p : List.copyOf(alive)) if (!arena.inside(p.getLocation())) { p.setFallDistance(0); p.teleport(arena.at(0.5, ArenaShape.ground(arena.theme, 0, 0) + 1, 0.5, 0)); }
        if (clock % 20 == 0) { Component bar = Component.text(alive.size() + " alive", NamedTextColor.WHITE); for (Player p : here()) p.sendActionBar(bar); }
    }
    @Override public boolean damage(Player victim, EntityDamageEvent e, Entity attacker) {
        if (state != State.FIGHT || !alive.contains(victim)) return false;
        if (attacker instanceof Player a && !a.equals(victim)) return alive.contains(a) && !Objects.equals(team.get(a), team.get(victim));
        return true;
    }
    @Override public void died(Player p) { if (state != State.FIGHT || !alive.remove(p)) return; Match.burst(p.getLocation()); Match.deathSound(plugin, p.getLocation(), p.getKiller()); Match.ghost(p); tell(Ui.line(p.getName() + " died. " + alive.size() + " left.", NamedTextColor.GRAY)); Ui.title(p, Component.text("You died", NamedTextColor.RED), Component.text("Spectating", NamedTextColor.GRAY), 0, 30, 8); check(); }
    private void check() {
        Set<Integer> left = new HashSet<>(); for (Player p : alive) left.add(team.get(p));
        if (left.size() > 1) return;
        state = State.OVER; clock = 20 * 3;
        Integer won = left.isEmpty() ? null : left.iterator().next();
        String who = won == null ? "Nobody" : teams.size() == 2 ? (won == 0 ? "Red team" : "Blue team") : teams.get(won).get(0).getName();
        for (Player p : here()) {
            boolean w = won != null && won.equals(team.get(p));
            Ui.title(p, Ui.banner(w ? "VICTORY" : "DEFEAT", w ? NamedTextColor.GOLD : NamedTextColor.RED, w ? "★" : "☠"), Component.text(who + " won", NamedTextColor.WHITE), 2, 60, 8);
            p.playSound(p, w ? Sound.ITEM_GOAT_HORN_SOUND_0 : Sound.ITEM_GOAT_HORN_SOUND_3, 1, 1);
            Match.ghost(p); p.getInventory().setItem(1, Ui.hotbar(Material.BARRIER, "Back to Lobby", "Go to spawn now"));
        }
        tell(Ui.line(who + " won the " + name + ".", NamedTextColor.GOLD));
    }
    @Override public boolean over() { return state == State.OVER; }
    @Override public void button(Player p, Material m) { if (state == State.OVER && plugin.session(p) == this && m == Material.BARRIER) plugin.toLobby(p); }
    @Override public void left(Player p) {
        if (state == State.FIGHT && alive.remove(p)) { tell(Ui.line(p.getName() + " left. " + alive.size() + " left.", NamedTextColor.GRAY)); check(); }
        plugin.toLobby(p);
        if (here().isEmpty() && state != State.OVER) close(); else if (here().isEmpty()) clock = 0;
    }
    private void close() {
        if (clock == Integer.MIN_VALUE) return; clock = Integer.MIN_VALUE; state = State.OVER;
        for (Player p : team.keySet()) if (plugin.session(p) == this) plugin.toLobby(p);
        plugin.ended(this); arena.release();
    }
    @Override public void abort() { arena.reset(); state = State.OVER; clock = Integer.MAX_VALUE; }
    @Override public ArenaWorld.Arena arena() { return arena; }
    @Override public boolean active(Player p) { return state == State.FIGHT && alive.contains(p); }
    @Override public boolean building() { return state == State.FIGHT; }
    @Override public String kit() { return kit; }
    /** Wind charge resets in Spear Mace party fights, as in ranked and unranked. */
    @Override public Boolean windResets() { return "Spear Mace".equals(kit) ? Boolean.TRUE : null; }
    @Override public List<String[]> info(Player p) { return List.of(new String[]{name, kit}, new String[]{"alive", "" + alive.size()}); }
}
