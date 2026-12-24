package za.tiernation.pvp;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * Insight: watches how you actually fight in 1v1s (like the PvP Insights mod, but on the server) and works out
 * which tier you play like: accuracy, crits, sprint hits (W/S-taps), combos, jump resets, damage trades, reach and
 * for mace kits your smashes. That estimate places you after your placement games instead of everyone starting at
 * LT5, and keeps nudging your Elo when your rank and your play don't match.
 */
final class Insight implements Listener {
    /** Live numbers for one player in one match. */
    static final class Fight { int swings, hits, crits, sprintHits, combo, comboSum, combos, bestCombo, kb, resets, smashes, kbTick = -100; double reachSum, dealt, taken; int reachN; }
    /** What each number is called and how good it is (0..1). */
    record Part(String key, String name, double weight) {}
    static final List<Part> SWORD = List.of(new Part("acc", "Accuracy", 0.17), new Part("crit", "Crits", 0.11), new Part("sprint", "Sprint hits", 0.12), new Part("combo", "Combos", 0.15),
        new Part("reset", "Jump resets", 0.10), new Part("trade", "Damage trades", 0.20), new Part("reach", "Spacing", 0.05), new Part("rounds", "Rounds won", 0.10));
    static final List<Part> MACE = List.of(new Part("acc", "Accuracy", 0.15), new Part("smash", "Smashes", 0.20), new Part("combo", "Combos", 0.10), new Part("reset", "Jump resets", 0.08),
        new Part("trade", "Damage trades", 0.27), new Part("sprint", "Sprint hits", 0.05), new Part("rounds", "Rounds won", 0.15));
    private final TierNationPvP plugin; private final Map<UUID, Fight> live = new HashMap<>();
    Insight(TierNationPvP plugin) { this.plugin = plugin; }

    static boolean maceKit(String kit) { return kit.endsWith("Mace"); }
    private Fight of(Player p) { return plugin.session(p) instanceof Match m && m.fighting() ? live.computeIfAbsent(p.getUniqueId(), k -> new Fight()) : null; }

    @EventHandler(priority = EventPriority.MONITOR) public void swing(PlayerAnimationEvent e) { if (e.getAnimationType() == PlayerAnimationType.ARM_SWING) { Fight f = of(e.getPlayer()); if (f != null) f.swings++; } }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void hit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player a) || !(e.getEntity() instanceof Player v) || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(plugin.session(a) instanceof Match m) || plugin.session(v) != m) return;
        Fight fa = of(a), fv = of(v); if (fa == null || fv == null) return;
        fa.hits++; if (e.isCritical()) fa.crits++; if (a.isSprinting()) fa.sprintHits++;
        if (a.getInventory().getItemInMainHand().getType() == Material.MACE && a.getFallDistance() > 1.5) fa.smashes++;
        BoundingBox b = v.getBoundingBox(); Vector eye = a.getEyeLocation().toVector();
        double r = eye.distance(new Vector(Math.clamp(eye.getX(), b.getMinX(), b.getMaxX()), Math.clamp(eye.getY(), b.getMinY(), b.getMaxY()), Math.clamp(eye.getZ(), b.getMinZ(), b.getMaxZ())));
        if (r < 6) { fa.reachSum += r; fa.reachN++; }
        fa.dealt += e.getFinalDamage(); fv.taken += e.getFinalDamage();
        fa.combo++; fa.bestCombo = Math.max(fa.bestCombo, fa.combo);
        if (fv.combo > 0) { fv.comboSum += fv.combo; fv.combos++; fv.combo = 0; }
        fv.kb++; fv.kbTick = Bukkit.getCurrentTick();
    }
    @EventHandler(priority = EventPriority.MONITOR) public void jump(com.destroystokyo.paper.event.player.PlayerJumpEvent e) { Fight f = of(e.getPlayer()); if (f != null && Bukkit.getCurrentTick() - f.kbTick <= 3) { f.resets++; f.kbTick = -100; } }

    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }
    /** 0..1 for each part of how this fight went. */
    static Map<String, Double> parts(Fight f, double roundsShare) {
        Map<String, Double> m = new LinkedHashMap<>(); int hits = Math.max(1, f.hits); double comboAvg = f.combos == 0 ? f.bestCombo : (f.comboSum + f.combo) / (double) (f.combos + (f.combo > 0 ? 1 : 0));
        m.put("acc", clamp((f.hits / (double) Math.max(1, Math.max(f.swings, f.hits)) - 0.25) / 0.5));
        m.put("crit", clamp(f.crits / (double) hits / 0.5));
        m.put("sprint", clamp((f.sprintHits / (double) hits - 0.2) / 0.6));
        m.put("combo", clamp((Math.max(comboAvg, f.bestCombo * 0.6) - 1) / 5));
        m.put("reset", f.kb < 3 ? 0.5 : clamp(f.resets / (double) f.kb / 0.5));
        m.put("trade", clamp((f.dealt / (f.taken + 1) - 0.5) / 1.5));
        m.put("reach", f.reachN == 0 ? 0.5 : 1 - clamp(Math.abs(f.reachSum / f.reachN - 2.85) / 0.8));
        m.put("smash", clamp(f.smashes / (double) hits / 0.4));
        m.put("rounds", clamp(roundsShare));
        return m;
    }
    static double score(Map<String, Double> parts, String kit) { double s = 0; for (Part p : maceKit(kit) ? MACE : SWORD) s += p.weight() * parts.getOrDefault(p.key(), 0.5); return clamp(s); }
    /** A 0..1 score as a rank index, LT5 (0) to HT1 (14). */
    static double index(double score) { return score * (Elo.RANKS.size() - 1); }
    static String tierFor(double index) { return Elo.RANKS.get((int) Math.round(Math.max(0, Math.min(Elo.RANKS.size() - 1, index)))); }
    /** The Elo in the middle of the rank this index points at. */
    static int eloFor(double index) { String r = tierFor(index); int i = Elo.RANKS.indexOf(r); return i == 0 ? Elo.START : Elo.floor(r) + 30; }

    /** A 1v1 just ended: grade both players and update their estimate for this kit. */
    void finish(Player[] players, int[] rounds, String kit) {
        Fight[] f = {live.remove(players[0].getUniqueId()), live.remove(players[1].getUniqueId())};
        if (f[0] == null || f[1] == null || f[0].hits + f[1].hits < 6) return; // too short to judge (an early forfeit)
        int total = Math.max(1, rounds[0] + rounds[1]); double[] perf = new double[2]; List<Map<String, Double>> parts = new ArrayList<>();
        for (int i = 0; i < 2; i++) { var m = parts(f[i], rounds[i] / (double) total); parts.add(m); perf[i] = index(score(m, kit)); }
        for (int i = 0; i < 2; i++) {
            Player p = players[i]; var r = plugin.rating(p, kit); var o = plugin.rating(players[1 - i], kit);
            double mine = perf[i];
            // Against a placed opponent, how you did against them counts too: beating an MT3 cleanly says more than any stat.
            if (o.counted() >= Elo.PLACEMENTS) { double theirs = Elo.RANKS.indexOf(Elo.rank(o.elo)) + (rounds[i] > rounds[1 - i] ? 1.2 : -1.2) + (perf[i] - perf[1 - i]) / 6; mine = 0.6 * mine + 0.4 * Math.max(0, Math.min(14, theirs)); }
            double w = r.insightGames < 5 ? 0.5 : 0.25; r.insight = r.insight < 0 ? mine : r.insight * (1 - w) + mine * w; r.insightGames++;
            if (r.insightStats == null) r.insightStats = new HashMap<>();
            for (var e : parts.get(i).entrySet()) r.insightStats.merge(e.getKey(), e.getValue(), (old, now) -> old * (1 - w) + now * w);
            p.sendMessage(report(kit, parts.get(i), r.insight, r.insightGames, mine));
        }
        plugin.profiles.touch();
    }
    private static TextColor grade(double v) { return v >= 0.75 ? NamedTextColor.GREEN : v >= 0.5 ? NamedTextColor.YELLOW : v >= 0.3 ? NamedTextColor.GOLD : NamedTextColor.RED; }
    private Component report(String kit, Map<String, Double> parts, double estimate, int games, double thisGame) {
        Component c = Component.text("Insight · " + kit + ": ", NamedTextColor.AQUA); boolean first = true;
        for (Part p : maceKit(kit) ? MACE : SWORD) { if (!first) c = c.append(Component.text(" · ", NamedTextColor.DARK_GRAY)); first = false; double v = parts.getOrDefault(p.key(), 0.5); c = c.append(Component.text(p.name() + " " + Math.round(v * 100) + "%", grade(v))); }
        c = c.append(Component.text("  → this game: ", NamedTextColor.GRAY)).append(Ui.tierTag(tierFor(thisGame)));
        return c.append(Component.text("  You play like ", NamedTextColor.GRAY)).append(Ui.tierTag(tierFor(estimate))).append(Component.text(" (" + games + " game" + (games == 1 ? "" : "s") + ")", NamedTextColor.DARK_GRAY));
    }
    /** /insight [player] [kit] */
    void show(Player viewer, Player who, String kit) {
        var prof = plugin.profiles.of(who.getUniqueId(), who.getName()); boolean any = false;
        viewer.sendMessage(Component.text("Insight for " + who.getName(), NamedTextColor.AQUA));
        for (var e : prof.ratings.entrySet()) { if (kit != null && !e.getKey().equals(kit)) continue; var r = e.getValue(); if (r.insightGames == 0) continue; any = true;
            Component line = Component.text(" " + e.getKey() + ": ", NamedTextColor.GOLD).append(Ui.tierTag(tierFor(r.insight))).append(Component.text(" from " + r.insightGames + " games  ", NamedTextColor.DARK_GRAY));
            if (r.insightStats != null) for (Part p : maceKit(e.getKey()) ? MACE : SWORD) { double v = r.insightStats.getOrDefault(p.key(), 0.5); line = line.append(Component.text(p.name() + " " + Math.round(v * 100) + "% ", grade(v))); }
            viewer.sendMessage(line); }
        if (!any) viewer.sendMessage(Component.text(" No graded fights yet: play some 1v1s (ranked or casual).", NamedTextColor.GRAY));
    }
    void quit(Player p) { live.remove(p.getUniqueId()); }
}
