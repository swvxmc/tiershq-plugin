package za.tiernation.pvp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.entity.*;

/** A real match against a bot: full arena, rounds and a score, but never any Elo. */
public final class BotFight implements Session {
    private final TierNationPvP plugin; private final ArenaWorld.Arena arena; private final Player player; private final String kit; final int level, toWin; private Bot bot;
    int you, them; private int clock; private boolean ready, over, fighting;

    BotFight(TierNationPvP plugin, ArenaWorld.Arena arena, Player player, String kit, int level, int toWin) {
        this.plugin = plugin; this.arena = arena; this.player = player; this.kit = kit; this.level = level; this.toWin = toWin;
        arena.load().whenComplete((ok, error) -> Bukkit.getScheduler().runTask(plugin, () -> { if (over) return; if (error != null) { player.sendMessage(Ui.bad("The arena did not load. Try again.")); close(); return; } ready = true; round(); }));
    }
    @Override public ArenaWorld.Arena arena() { return arena; }
    @Override public String kit() { return kit; }
    @Override public boolean active(Player p) { return ready && fighting && !over; }
    @Override public java.util.List<String[]> info(Player p) { return java.util.List.of(new String[]{"bot fight", kit}, new String[]{"against", Bot.LEVELS[level] + " bot"}, new String[]{"score", you + " - " + them}, new String[]{"first to", "" + toWin}); }
    @Override public boolean building() { return false; }
    private Location spot(int x, float yaw) { return arena.at(x + 0.5, ArenaShape.ground(arena.theme, x, 0) + 1, 0.5, yaw); }
    private void round() {
        if (bot != null) bot.remove(); arena.reset(); fighting = false; clock = 60;
        TierNationPvP.fresh(player, GameMode.SURVIVAL); plugin.kits.give(player, kit); player.teleport(spot(-7, -90)); bot = new Bot(plugin.kits, player, spot(7, 90), kit, level);
    }
    @Override public void tick() {
        if (!ready || over) return;
        if (!arena.inside(player.getLocation())) { player.setFallDistance(0); player.teleport(spot(-7, -90)); }
        if (clock > 0) {
            if (clock % 20 == 0 && !fighting && Math.max(you, them) < toWin) { Ui.title(player, Component.text(clock / 20, NamedTextColor.YELLOW), Component.text(Bot.LEVELS[level] + " bot  |  " + you + " - " + them + "  |  first to " + toWin, NamedTextColor.GRAY), 0, 22, 4); player.playSound(player, Sound.BLOCK_NOTE_BLOCK_HAT, 1, 1); }
            if (--clock > 0) return;
            if (Math.max(you, them) >= toWin) { close(); return; }
            if (bot == null || !bot.alive()) { round(); return; }
            fighting = true; Ui.title(player, Component.text("FIGHT", NamedTextColor.GREEN), Component.empty(), 0, 12, 6); return;
        }
        if (fighting) bot.tick();
    }
    private void won(boolean me) {
        if (!fighting) return; fighting = false; if (me) you++; else them++; if (bot != null) bot.remove(); bot = null; boolean done = Math.max(you, them) >= toWin; clock = done ? 70 : 40;
        TierNationPvP.fresh(player, me ? GameMode.SURVIVAL : GameMode.SPECTATOR); String score = you + " - " + them;
        Ui.title(player, done ? me ? Component.text("VICTORY", NamedTextColor.GOLD) : Component.text("DEFEAT", NamedTextColor.RED) : me ? Component.text("Round won", NamedTextColor.GREEN) : Component.text("Round lost", NamedTextColor.RED), Component.text(score, NamedTextColor.GRAY), 2, 35, 8);
        if (done) { player.sendMessage(Ui.line(kit + " vs " + Bot.LEVELS[level] + " bot: " + (me ? "you won " : "you lost ") + score, me ? NamedTextColor.GREEN : NamedTextColor.RED)); if (me) player.playSound(player, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1, 1); }
    }
    @Override public boolean damage(Player victim, EntityDamageEvent e, Entity attacker) { return active(victim) && (attacker == null || owns(attacker) || attacker.equals(victim)); }
    @Override public boolean owns(Entity e) { return bot != null && e.equals(bot.body); }
    @Override public void hit(Player p, EntityDamageByEntityEvent e) { if (!active(p)) { e.setCancelled(true); return; } if (e.getDamager() instanceof Player && bot.blocks(p.getInventory().getItemInMainHand().getType())) { e.setCancelled(true); return; } bot.hurt(); }
    @Override public void botDied() { won(true); }
    /** Punch during the countdown to start straight away (also between rounds). */
    void punch() { if (ready && !over && !fighting && clock > 2 && Math.max(you, them) < toWin && bot != null && bot.alive()) { clock = 1; player.playSound(player, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 2f); } }
    void botPopped() { if (bot != null) bot.popped(); }
    @Override public void died(Player p) { won(false); }
    @Override public void left(Player p) { close(); }
    @Override public void abort() { over = true; if (bot != null) bot.remove(); arena.reset(); }
    private void close() { if (over) return; over = true; if (bot != null) bot.remove(); plugin.toLobby(player); plugin.ended(this); arena.release(); }
}
