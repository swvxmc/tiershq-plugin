package za.tiernation.pvp;

import net.kyori.adventure.text.*;
import net.kyori.adventure.text.format.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

/**
 * After a ranked match: PROMOTED, DEMOTED or PLACED. The word fades in and a band of light runs across it,
 * underneath the old tier is crossed out and the new one rolls up or down to its place. Frames are plain text, so tests can read them.
 */
record RankShow(Kind kind, String from, String to, int oldElo, int elo) {
    enum Kind { PLACED("PLACED"), RANK_UP("PROMOTED"), DEMOTED("DEMOTED"); final String word; Kind(String word) { this.word = word; } }
    static final int LENGTH = 110, STEPS = 8, ROLL_FROM = 14;
    private static final TextColor WHITE = TextColor.color(0xFFFFFF), CREAM = TextColor.color(0xE8DCC0), STONE = TextColor.color(0x9A9282), RED = TextColor.color(0xFF5A5A), DEEP = TextColor.color(0x8A1E24), GREY = TextColor.color(0xAAAAAA);

    static RankShow of(int oldElo, int elo, int played) {
        String from = Elo.rank(oldElo), to = Elo.rank(elo);
        if (played == Elo.PLACEMENTS) return new RankShow(Kind.PLACED, from, to, Elo.START, elo);
        if (played < Elo.PLACEMENTS || from.equals(to)) return null;
        return new RankShow(elo > oldElo ? Kind.RANK_UP : Kind.DEMOTED, from, to, oldElo, elo);
    }
    static TextColor colour(String rank) { String n = rank.substring(2); return rank.startsWith("MT") ? TextColor.lerp(0.5f, Ui.tierColor("LT" + n), Ui.tierColor("HT" + n)) : Ui.tierColor(rank); }

    /** The big word: fades up from dark, then a soft white shine sweeps across it every second and a half. A demotion cools to dark red instead. */
    Component big(int t) {
        String w = kind.word; TextComponent.Builder out = Component.text(); float in = (float) Math.clamp(t / 8.0, 0, 1); double sweep = (t - 10) % 30 * 0.55 - 3;
        for (int i = 0; i < w.length(); i++) {
            TextColor base = kind == Kind.DEMOTED ? TextColor.lerp((float) Math.clamp((t - 10) / 25.0, 0, 1), RED, DEEP) : TextColor.lerp((float) ((i % 2) * 0.25), CREAM, STONE);
            double glow = kind == Kind.DEMOTED || t < 10 ? 0 : Math.max(0, 1 - Math.abs(i - sweep) / 1.6);
            out.append(Component.text(w.charAt(i), Style.style(TextColor.lerp(in, TextColor.color(0x202020), TextColor.lerp((float) glow, base, WHITE)), TextDecoration.BOLD)));
        }
        return out.build();
    }
    /** Where the rolling tier is: 0 is LT5, 8 is MT5 and so on. Eases in and out. */
    int at(int t) {
        int a = Elo.RANKS.indexOf(from), b = Elo.RANKS.indexOf(to), length = Math.clamp(8 + 4 * Math.abs(b - a), 12, 40);
        double k = Math.clamp((t - ROLL_FROM) / (double) length, 0, 1); k = k < 0.5 ? 4 * k * k * k : 1 - Math.pow(-2 * k + 2, 3) / 2;
        return (int) Math.round((a + (b - a) * k) * STEPS);
    }
    boolean landed(int t) { return at(t) == Elo.RANKS.indexOf(to) * STEPS && t > ROLL_FROM; }
    /** Old tier crossed out, an arrow, and the new tier rolling into place, then flashing once it lands. */
    Component small(int t) {
        if (t < 6) return Component.empty();
        String now = Elo.RANKS.get(Math.round(at(t) / (float) STEPS)); boolean lit = landed(t); int since = lit ? t - firstLanded() : 0;
        TextColor c = colour(now); if (lit && since < 9 && since / 3 % 2 == 0) c = WHITE;
        Component tier = Component.text(now, Style.style(c, TextDecoration.BOLD));
        if (kind == Kind.PLACED) return Component.text("Placed in ", GREY).append(tier);
        return Component.text().append(Component.text(from, Style.style(colour(from), TextDecoration.STRIKETHROUGH))).append(Component.text("  \u2192  ", GREY)).append(tier).build();
    }
    private int firstLanded() { for (int t = 0; t <= LENGTH; t++) if (landed(t)) return t; return LENGTH; }
    Component bar() { return Component.text((elo >= oldElo ? "+" : "") + (elo - oldElo) + " Elo  ", elo >= oldElo ? NamedTextColor.GREEN : NamedTextColor.RED).append(Component.text("|  You are now ", GREY)).append(Component.text(to, colour(to), TextDecoration.BOLD)); }

    /** Plays where the player is. Stops early only if they start another match. */
    void play(TierNationPvP plugin, Player p, Session during) {
        new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                Session now = plugin.session(p); if (!p.isOnline() || now instanceof Match && now != during) { cancel(); return; }
                Ui.title(p, big(t), small(t), 0, 12, 14); if (t > 20 && t % 10 == 0) p.sendActionBar(bar());
                effects(p, t); if (++t > LENGTH) cancel();
            }
        }.runTaskTimer(plugin, 0, 1);
    }
    private void effects(Player p, int t) {
        Location at = p.getLocation(); int land = firstLanded();
        if (t == 0) p.playSound(p, kind == Kind.DEMOTED ? Sound.BLOCK_BEACON_DEACTIVATE : Sound.BLOCK_BEACON_ACTIVATE, 0.8f, kind == Kind.DEMOTED ? 0.8f : 1.3f);
        if (t > ROLL_FROM && t < land && at(t) / 4 != at(t - 1) / 4) p.playSound(p, Sound.UI_BUTTON_CLICK, 0.3f, kind == Kind.DEMOTED ? 0.7f : 1.6f);
        if (t == land) p.playSound(p, kind == Kind.DEMOTED ? Sound.BLOCK_ANVIL_LAND : kind == Kind.PLACED ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP, kind == Kind.DEMOTED ? 0.4f : 1, kind == Kind.DEMOTED ? 0.6f : 1);
        if (kind == Kind.DEMOTED) { if (t >= land && t < land + 24 && t % 3 == 0) p.spawnParticle(Particle.SMOKE, at.clone().add(0, 1, 0), 10, 0.5, 0.8, 0.5, 0.01); return; }
        // White sparkles drifting up around the player, as in the video.
        if (t >= 6 && t < 70 && t % 2 == 0) { double a = t * 0.5; for (int i = 0; i < 3; i++) { double b = a + i * 2.1; p.spawnParticle(Particle.END_ROD, at.clone().add(Math.cos(b) * 1.4, 0.1 + (t % 40) * 0.05, Math.sin(b) * 1.4), 1, 0, 0, 0, 0.01); } }
        if (t == land) { p.spawnParticle(Particle.FIREWORK, at.clone().add(0, 1.2, 0), 50, 0.4, 0.6, 0.4, 0.15); p.spawnParticle(Particle.WHITE_ASH, at.clone().add(0, 1.5, 0), 80, 1.5, 1, 1.5, 0); }
    }
}
