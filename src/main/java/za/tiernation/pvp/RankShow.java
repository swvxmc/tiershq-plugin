package za.tiernation.pvp;

import java.util.Locale;
import net.kyori.adventure.text.*;
import net.kyori.adventure.text.format.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

/** The big title animations after ranked matches: placed, rank up and demoted. Frames are plain text, so they can be tested without a server. */
record RankShow(Kind kind, String from, String to, int oldElo, int elo) {
    enum Kind { PLACED("PLACED"), RANK_UP("RANK UP"), DEMOTED("DEMOTED"); final String word; Kind(String word) { this.word = word; } }
    static final int LENGTH = 140;
    private static final TextColor WHITE = TextColor.color(0xFFFFFF), DARK = TextColor.color(0x3A3A3A), ASH = TextColor.color(0x7A1620);

    /** What a rated match should show, or null for nothing. played = ranked matches in this kit, this one included. */
    static RankShow of(int oldElo, int elo, int played) {
        String from = Elo.rank(oldElo), to = Elo.rank(elo);
        if (played == Elo.PLACEMENTS) return new RankShow(Kind.PLACED, from, to, Elo.START, elo);
        if (played < Elo.PLACEMENTS || from.equals(to)) return null;
        return new RankShow(elo > oldElo ? Kind.RANK_UP : Kind.DEMOTED, from, to, oldElo, elo);
    }
    /** Website tier colours; a mid tier sits between its low and high tier. */
    static TextColor colour(String rank) { String n = rank.substring(2); return rank.startsWith("MT") ? TextColor.lerp(0.5f, Ui.tierColor("LT" + n), Ui.tierColor("HT" + n)) : Ui.tierColor(rank); }

    /** Letters drop in one by one, then a band of light sweeps across them twice. A demotion drains to dark red instead. */
    Component big(int t) {
        String w = kind.word; TextComponent.Builder out = Component.text(); int shown = t / 2; double light = ((t - 2 * w.length()) % 34) / 2.0 - 2;
        for (int i = 0; i < w.length(); i++) {
            String c = String.valueOf(w.charAt(i));
            if (i > shown) { out.append(Component.text(" ", Style.style(TextDecoration.BOLD))); continue; }
            if (i == shown && !c.equals(" ")) { out.append(Component.text(c, Style.style(WHITE, TextDecoration.BOLD, TextDecoration.OBFUSCATED))); continue; }
            TextColor base = kind == Kind.DEMOTED ? TextColor.lerp((float) Math.clamp((t - 20 - i * 3) / 30.0, 0, 1), TextColor.color(0xFF5555), ASH) : kind == Kind.PLACED ? TextColor.color(0xFFB347) : colour(to);
            double glow = kind == Kind.DEMOTED ? 0 : Math.max(0, 1 - Math.abs(i - light) / 2.2);
            out.append(Component.text(c, Style.style(TextColor.lerp((float) glow, base, WHITE), TextDecoration.BOLD)));
        }
        return out.build();
    }
    private int start() { return 2 * kind.word.length(); }
    /** Longer climbs take longer, so a placement scrolls past every tier on the way. */
    private int scroll() { return Math.clamp(26 + 5L * Math.abs(Elo.RANKS.indexOf(to) - Elo.RANKS.indexOf(from)), 30, 70); }
    /** Where the ladder is: 0 is LT5, 8 is MT5 and so on. Slow start, slow stop. */
    int at(int t) {
        double k = Math.clamp((t - start() - 8) / (double) scroll(), 0, 1); k = k < 0.5 ? 4 * k * k * k : 1 - Math.pow(-2 * k + 2, 3) / 2;
        int a = Elo.RANKS.indexOf(from), b = Elo.RANKS.indexOf(to); return (int) Math.round((a + (b - a) * k) * Glyphs.STEPS);
    }
    boolean landed(int t) { return t >= start() + 8 + scroll(); }
    /** The ladder scrolls up or down to the new tier while the points count along, then the tier lights up. */
    Component small(int t) {
        if (t < start()) return Component.empty();
        int end = start() + 8 + scroll(); double run = Math.clamp((t - start()) / (double) (end - start()), 0, 1); int points = (int) Math.round(oldElo + (elo - oldElo) * run);
        String now = Elo.RANKS.get(Math.round(at(t) / (float) Glyphs.STEPS)), plain = kind == Kind.PLACED ? now : from + (kind == Kind.RANK_UP ? " \u25B2 " : " \u25BC ") + to;
        boolean lit = landed(t) && (t - end > 11 || (t - end) / 3 % 2 == 0);
        return Component.text().append(lit ? Glyphs.landed(Elo.RANKS.indexOf(to), plain) : Glyphs.reel(at(t), plain)).append(Component.text(" ")).append(Glyphs.number(points)).append(Component.text(" ")).append(Glyphs.glyph("elo", "Elo")).build();
    }

    void play(TierNationPvP plugin, Player p) {
        new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                if (!p.isOnline() || plugin.session(p) != null) { cancel(); if (p.isOnline() && t == 0) return; if (p.isOnline()) p.clearTitle(); return; }
                Ui.title(p, big(t), small(t), 0, 20, 14);
                sound(p, t); if (++t > LENGTH) cancel();
            }
        }.runTaskTimer(plugin, 8, 1);
    }
    private void sound(Player p, int t) {
        int first = start(), end = first + 8 + scroll();
        if (t < first && t % 2 == 0) p.playSound(p, Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, kind == Kind.DEMOTED ? 1.2f - t * 0.04f : 0.8f + t * 0.05f);
        if (t > first && at(t) / 4 != at(t - 1) / 4) p.playSound(p, Sound.UI_BUTTON_CLICK, 0.35f, kind == Kind.DEMOTED ? 0.8f : 1.5f);
        if (kind == Kind.DEMOTED) {
            if (t == end) p.playSound(p, Sound.BLOCK_ANVIL_LAND, 0.4f, 0.5f); if (t == end + 8 || t == end + 14 || t == end + 20) p.playSound(p, Sound.BLOCK_NOTE_BLOCK_BASS, 1, 1f - (t - end) * 0.02f);
            if (t >= end && t < end + 30 && t % 3 == 0) p.spawnParticle(Particle.SMOKE, p.getLocation().add(0, 1, 0), 12, 0.5, 0.8, 0.5, 0.01);
            return;
        }
        if (t >= end && t < end + 16 && (t - end) % 4 == 0) p.playSound(p, Sound.BLOCK_NOTE_BLOCK_BELL, 1, new float[]{1f, 1.26f, 1.5f, 2f}[(t - end) / 4]);
        if (t == end) p.playSound(p, kind == Kind.PLACED ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP, 1, 1);
        if (t >= end && t < end + 40 && t % 4 == 0) {
            double a = (t - end) * 0.35; var dust = new Particle.DustOptions(Color.fromRGB(colour(to).value()), 1.6f);
            for (int i = 0; i < 6; i++) { double b = a + i * Math.PI / 3; p.spawnParticle(Particle.DUST, p.getLocation().add(Math.cos(b) * 1.6, 0.2 + (t - end) * 0.055, Math.sin(b) * 1.6), 2, 0.05, 0.05, 0.05, 0, dust); }
        }
        if (t == end + 12) p.spawnParticle(Particle.TOTEM_OF_UNDYING, p.getLocation().add(0, 1.2, 0), kind == Kind.RANK_UP ? 60 : 40, 0.6, 0.8, 0.6, 0.25);
    }
}
