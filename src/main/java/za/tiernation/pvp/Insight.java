package za.tiernation.pvp;

import java.io.File;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * Insight: watches how you actually fight in 1v1s and works out which tier you play like, judging each gamemode on the
 * skills that matter in it (crits and W-taps in Sword, shield breaks in Axe, smashes in Mace, pot timing in Pot, rod and
 * bow hits in UHC, explosives and totem swaps in Crystal...). It also studies real gameplay: every graded game played by
 * someone with a tested tier on the website is a sample, and once there are enough, the score-to-tier scale is fitted to
 * them, so "plays like HT3" means what a tested HT3 actually plays like.
 */
final class Insight implements Listener {
    /** Live numbers for one player in one match. */
    static final class Fight {
        int swings, hits, crits, sprintHits, combo, comboSum, combos, bestCombo, kb, resets, smashes, spearHits, disables, pots, goodPots, rods, rodHits, shots, shotHits, pops, retotems, retotemTicks, kbTick = -100, popTick = -1;
        double reachSum, dealt, taken, smashDmg, blastDealt, blastTaken; int reachN;
        /** ticks spent actually fighting (not countdowns or breaks), for swings per second and health lost per minute */ int start = -1, ticks;
        /** aim: ticks with the opponent within 6 blocks, and how many of those had the crosshair on them (the video reader measures the same) */ int aimTicks, aimOn;
    }
    record Part(String key, String name, double weight) {}
    private static Part p(String key, String name, double w) { return new Part(key, name, w); }
    /** What each gamemode is judged on, and how much each part counts. */
    static List<Part> partsFor(String kit) {
        return switch (kit) {
            case "Sword" -> List.of(p("acc", "Accuracy", .16), p("crit", "Crits", .12), p("sprint", "W/S-taps", .14), p("combo", "Combos", .16), p("reset", "Jump resets", .12), p("trade", "Trades", .18), p("reach", "Spacing", .04), p("rounds", "Rounds", .08));
            case "Axe" -> List.of(p("disable", "Shield breaks", .18), p("acc", "Accuracy", .14), p("crit", "Crits", .12), p("sprint", "W/S-taps", .10), p("combo", "Combos", .10), p("trade", "Trades", .20), p("rounds", "Rounds", .16));
            case "Mace" -> List.of(p("smash", "Smashes", .25), p("smashDmg", "Smash damage", .15), p("acc", "Accuracy", .10), p("combo", "Combos", .05), p("trade", "Trades", .27), p("rounds", "Rounds", .18));
            case "Spear Mace" -> List.of(p("smash", "Smashes", .20), p("spear", "Spear hits", .15), p("smashDmg", "Smash damage", .10), p("acc", "Accuracy", .10), p("trade", "Trades", .27), p("rounds", "Rounds", .18));
            case "Rocket Mace" -> List.of(p("smash", "Smashes", .25), p("smashDmg", "Smash damage", .15), p("acc", "Accuracy", .12), p("trade", "Trades", .28), p("rounds", "Rounds", .20));
            case "NethPot", "Diamond Pot" -> List.of(p("crit", "Crits", .14), p("pot", "Pot timing", .16), p("acc", "Accuracy", .12), p("sprint", "W/S-taps", .12), p("combo", "Combos", .12), p("trade", "Trades", .20), p("rounds", "Rounds", .14));
            case "SMP", "Diamond SMP", "Money SMP" -> List.of(p("crit", "Crits", .12), p("disable", "Shield breaks", .12), p("totem", "Totem swaps", .14), p("acc", "Accuracy", .10), p("sprint", "W/S-taps", .08), p("combo", "Combos", .10), p("trade", "Trades", .22), p("rounds", "Rounds", .12));
            case "UHC" -> List.of(p("rod", "Rod hits", .12), p("bow", "Bow hits", .14), p("acc", "Accuracy", .12), p("sprint", "W/S-taps", .10), p("combo", "Combos", .14), p("trade", "Trades", .24), p("rounds", "Rounds", .14));
            case "Crystal", "OGV", "Diamond Vanilla" -> List.of(p("blast", "Explosives", .26), p("totem", "Totem swaps", .18), p("acc", "Accuracy", .08), p("trade", "Trades", .30), p("rounds", "Rounds", .18));
            case "Cart" -> List.of(p("blast", "Explosives", .25), p("bow", "Bow hits", .15), p("totem", "Totem swaps", .10), p("trade", "Trades", .30), p("rounds", "Rounds", .20));
            case "Xbow" -> List.of(p("bow", "Crossbow hits", .25), p("blast", "Explosives", .10), p("totem", "Totem swaps", .10), p("trade", "Trades", .35), p("rounds", "Rounds", .20));
            case "Creeper", "Bed" -> List.of(p("blast", "Explosives", .20), p("acc", "Accuracy", .15), p("crit", "Crits", .10), p("trade", "Trades", .35), p("rounds", "Rounds", .20));
            default -> List.of(p("acc", "Accuracy", .20), p("combo", "Combos", .15), p("sprint", "W/S-taps", .10), p("trade", "Trades", .35), p("rounds", "Rounds", .20));
        };
    }
    /** Starting scale until real tested games exist: most players grade around 0.4-0.5, tier 1s near 0.8. (score, rank index) */
    private static final List<double[]> PRIOR = List.of(new double[]{0.22, 0}, new double[]{0.30, 2}, new double[]{0.36, 3}, new double[]{0.42, 5}, new double[]{0.48, 6}, new double[]{0.54, 8}, new double[]{0.60, 9}, new double[]{0.67, 11}, new double[]{0.74, 12}, new double[]{0.82, 14});
    private final TierNationPvP plugin; private final Map<UUID, Fight> live = new HashMap<>();
    /** Calibration: per gamemode, (score, tested tier index) samples from players with a website tier. */
    private final Map<String, List<double[]>> samples = new HashMap<>(); private final File file;
    /** The learned model: tested players' games here plus fights measured from YouTube videos (see insight-trainer/). */
    final InsightModel model;
    /** The second teacher: every fair 1v1, tested players or not, teaching which skills win fights. */
    final DuelModel duels;
    /** What each player's last graded game looked like (rank index), per gamemode, and the note shown after ranked. */
    private final Map<String, Double> lastPerf = new HashMap<>();

    Insight(TierNationPvP plugin) {
        this.plugin = plugin; file = new File(plugin.getDataFolder(), "insight-calibration.yml");
        var y = YamlConfiguration.loadConfiguration(file);
        for (String kit : y.getKeys(false)) { List<double[]> l = new ArrayList<>(); for (String s : y.getStringList(kit)) { String[] a = s.split(":"); try { l.add(new double[]{Double.parseDouble(a[0]), Double.parseDouble(a[1])}); } catch (RuntimeException ignored) {} } samples.put(kit, l); }
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20, 1);
        model = new InsightModel(new File(plugin.getDataFolder(), "insight-samples.json").toPath(), plugin.getResource("insight/video-samples.json"));
        duels = new DuelModel(new File(plugin.getDataFolder(), "insight-duels.json").toPath());
        plugin.getLogger().info("Insight model: " + model.liveCount(null) + " tested games, " + model.videoCount(null) + " video fights, " + duels.count(null) + " matches");
    }
    /** This game's level (rank index) for the player, or NaN if the game wasn't graded. */
    double lastPerf(UUID id, String kit) { return lastPerf.getOrDefault(id + "|" + kit, Double.NaN); }
    /** Insight's judgement of one fight: the hand-made scale, blended with the learned model as it earns trust. */
    double judge(String kit, Map<String, Double> grade, double handScore) { return judge(kit, grade, handScore, null); }
    /** As above, but the learned model never judges a player with what it learned from that same player's games. */
    double judge(String kit, Map<String, Double> grade, double handScore, String who) {
        double hand = index(kit, handScore); double[] lt = model.judgeWithout(kit, grade, who);
        if (Double.isNaN(lt[0])) return hand; return hand * (1 - lt[1]) + lt[0] * lt[1];
    }
    private void save() { var y = new YamlConfiguration(); for (var e : samples.entrySet()) y.set(e.getKey(), e.getValue().stream().map(d -> String.format(Locale.ROOT, "%.4f:%.0f", d[0], d[1])).toList()); try { y.save(file); } catch (java.io.IOException e) { plugin.getLogger().warning("Could not save insight calibration: " + e); } }

    private Fight of(Player p) { return plugin.session(p) instanceof Match m && m.fighting() ? live.computeIfAbsent(p.getUniqueId(), k -> { Fight f = new Fight(); f.start = Bukkit.getCurrentTick(); return f; }) : null; }
    private Match same(Player a, Player b) { return plugin.session(a) instanceof Match m && plugin.session(b) == m && m.fighting() ? m : null; }

    /* ---------- watching ---------- */
    @EventHandler(priority = EventPriority.MONITOR) public void swing(PlayerAnimationEvent e) { if (e.getAnimationType() == PlayerAnimationType.ARM_SWING) { Fight f = of(e.getPlayer()); if (f != null) f.swings++; } }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void damaged(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player v) || !(e.getDamageSource().getCausingEntity() instanceof Player a) || a.equals(v) || same(a, v) == null) return;
        Fight fa = of(a), fv = of(v); if (fa == null || fv == null) return; double dmg = e.getFinalDamage();
        fa.dealt += dmg; fv.taken += dmg;
        var cause = e.getCause();
        if (cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) { fa.blastDealt += dmg; fv.blastTaken += dmg; return; }
        if (cause != EntityDamageEvent.DamageCause.ENTITY_ATTACK || !(e instanceof EntityDamageByEntityEvent by) || !by.getDamager().equals(a)) return;
        fa.hits++; if (by.isCritical()) fa.crits++; if (a.isSprinting()) fa.sprintHits++;
        Material held = a.getInventory().getItemInMainHand().getType();
        if (held == Material.MACE && a.getFallDistance() > 1.5) { fa.smashes++; fa.smashDmg += dmg; }
        if (held.name().contains("SPEAR")) fa.spearHits++;
        BoundingBox b = v.getBoundingBox(); Vector eye = a.getEyeLocation().toVector();
        double r = eye.distance(new Vector(Math.clamp(eye.getX(), b.getMinX(), b.getMaxX()), Math.clamp(eye.getY(), b.getMinY(), b.getMaxY()), Math.clamp(eye.getZ(), b.getMinZ(), b.getMaxZ())));
        if (r < 6) { fa.reachSum += r; fa.reachN++; }
        fa.combo++; fa.bestCombo = Math.max(fa.bestCombo, fa.combo);
        if (fv.combo > 0) { fv.comboSum += fv.combo; fv.combos++; fv.combo = 0; }
        fv.kb++; fv.kbTick = Bukkit.getCurrentTick();
    }
    @EventHandler(priority = EventPriority.MONITOR) public void jump(com.destroystokyo.paper.event.player.PlayerJumpEvent e) { Fight f = of(e.getPlayer()); if (f != null && Bukkit.getCurrentTick() - f.kbTick <= 3) { f.resets++; f.kbTick = -100; } }
    /** Our instant axe disable (Events.axeOnShield) cancels the vanilla hit, so it reports the disable here. */
    void shieldDisabled(Player a, Player v) { if (same(a, v) != null) { Fight f = of(a); if (f != null) f.disables++; } }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void shieldBroke(io.papermc.paper.event.player.PlayerShieldDisableEvent e) { if (e.getDamager() instanceof Player a && same(a, e.getPlayer()) != null) { Fight f = of(a); if (f != null) f.disables++; } }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void thrown(ProjectileLaunchEvent e) {
        if (!(e.getEntity().getShooter() instanceof Player p)) return; Fight f = of(p); if (f == null) return;
        if (e.getEntity() instanceof ThrownPotion t) { boolean heal = t.getEffects().stream().anyMatch(x -> x.getType().equals(PotionEffectType.INSTANT_HEALTH)); if (heal) { f.pots++; if (p.getHealth() <= 13) f.goodPots++; } } // healing when you actually need it
        else if (e.getEntity() instanceof FishHook) f.rods++;
        else if (e.getEntity() instanceof AbstractArrow) f.shots++;
    }
    @EventHandler(priority = EventPriority.MONITOR) public void landed(ProjectileHitEvent e) {
        if (!(e.getEntity().getShooter() instanceof Player a) || !(e.getHitEntity() instanceof Player v) || same(a, v) == null) return; Fight f = of(a); if (f == null) return;
        if (e.getEntity() instanceof FishHook) f.rodHits++; else if (e.getEntity() instanceof AbstractArrow) f.shotHits++;
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void popped(EntityResurrectEvent e) { if (e.getEntity() instanceof Player p) { Fight f = of(p); if (f != null) { f.pops++; f.popTick = Bukkit.getCurrentTick(); } } }
    /** Totem swaps: how fast a new totem is in the off hand after a pop. */
    private void tick() {
        for (var en : live.entrySet()) { Player fp = Bukkit.getPlayer(en.getKey()); if (fp != null && plugin.session(fp) instanceof Match mm && mm.fighting()) { Fight f = en.getValue(); f.ticks++; aim(fp, mm.other(fp), f); } } // only time actually fighting counts
        for (var en : live.entrySet()) { Fight f = en.getValue(); if (f.popTick < 0) continue; Player p = Bukkit.getPlayer(en.getKey()); int since = Bukkit.getCurrentTick() - f.popTick;
            if (p != null && p.getInventory().getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING) { f.retotems++; f.retotemTicks += since; f.popTick = -1; } else if (since > 80) { f.retotemTicks += 80; f.retotems++; f.popTick = -1; } }
    }

    /** Is the crosshair on the opponent? Their hitbox, a little wider (as the video reader allows), while they're within 6 blocks. */
    private static void aim(Player p, Player o, Fight f) {
        if (o == null || !o.isOnline() || o.getWorld() != p.getWorld()) return;
        var eye = p.getEyeLocation(); double d = eye.distance(o.getLocation().add(0, 0.9, 0)); if (d > 6) return;
        f.aimTicks++;
        var box = o.getBoundingBox().expand(0.18, 0.05, 0.18);
        if (box.rayTrace(eye.toVector(), eye.getDirection(), 8) != null) f.aimOn++;
    }
    /* ---------- grading ---------- */
    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }
    /** 0..1 for each skill in this fight. */
    static Map<String, Double> grade(Fight f, double roundsShare) {
        Map<String, Double> m = new LinkedHashMap<>(); int hits = Math.max(1, f.hits);
        double comboAvg = f.combos == 0 ? f.bestCombo : (f.comboSum + f.combo) / (double) (f.combos + (f.combo > 0 ? 1 : 0));
        m.put("acc", clamp((f.hits / (double) Math.max(1, Math.max(f.swings, f.hits)) - 0.25) / 0.5));
        m.put("crit", clamp(f.crits / (double) hits / 0.5));
        m.put("sprint", clamp((f.sprintHits / (double) hits - 0.2) / 0.6));
        m.put("combo", clamp((Math.max(comboAvg, f.bestCombo * 0.6) - 1) / 5));
        m.put("reset", f.kb < 3 ? 0.5 : clamp(f.resets / (double) f.kb / 0.5));
        m.put("trade", clamp((f.dealt / (f.taken + 1) - 0.5) / 1.5));
        m.put("reach", f.reachN == 0 ? 0.5 : 1 - clamp(Math.abs(f.reachSum / f.reachN - 2.85) / 0.8));
        m.put("smash", clamp(f.smashes / (double) hits / 0.4));
        m.put("smashDmg", f.smashes == 0 ? 0 : clamp(f.smashDmg / f.smashes / 12));
        m.put("spear", clamp(f.spearHits / (double) hits / 0.4));
        m.put("disable", clamp(f.disables / (double) hits / 0.15));
        m.put("pot", f.pots == 0 ? 0.5 : clamp(f.goodPots / (double) f.pots));
        m.put("totem", f.retotems == 0 ? 0.5 : 1 - clamp((f.retotemTicks / (double) f.retotems - 4) / 40));
        m.put("rod", f.rods == 0 ? 0.3 : clamp(f.rodHits / (double) f.rods / 0.6));
        m.put("bow", f.shots == 0 ? 0.3 : clamp(f.shotHits / (double) f.shots / 0.5));
        m.put("blast", f.blastDealt + f.blastTaken < 1 ? 0.4 : clamp(f.blastDealt / (f.blastTaken + 1) / 2));
        m.put("rounds", clamp(roundsShare));
        if (f.aimTicks >= 100) m.put("aim", f.aimOn / (double) f.aimTicks);
        // the two things a YouTube video can also measure (insight-trainer/extract.py does the same maths), so video fights and server fights line up
        if (f.ticks >= 200) { double sec = f.ticks / 20.0; m.put("cps", clamp((f.swings / sec - 0.5) / 3)); m.put("taken", 1 - clamp(f.taken / (sec / 60) / 40)); }
        return m;
    }
    static double score(Map<String, Double> g, String kit) { double s = 0, w = 0; for (Part p : partsFor(kit)) { s += p.weight() * g.getOrDefault(p.key(), 0.5); w += p.weight(); } return clamp(s / w); }
    /** Score (0..1) to rank index (LT5 = 0 .. HT1 = 14): a straight line at first, then fitted to tested players' games. */
    double index(String kit, double score) {
        double plain = score * (Elo.RANKS.size() - 1); List<double[]> real = samples.getOrDefault(kit, List.of()), l = new ArrayList<>(real);
        int priors = Math.max(0, 3 - real.size() / 10); for (int k = 0; k < priors; k++) l.addAll(PRIOR); // fades out as tested games come in
        if (l.size() < 8 || l.stream().mapToDouble(d -> d[1]).distinct().count() < 3) return plain;
        double mx = l.stream().mapToDouble(d -> d[0]).average().orElse(0), my = l.stream().mapToDouble(d -> d[1]).average().orElse(0), sxy = 0, sxx = 0;
        for (double[] d : l) { sxy += (d[0] - mx) * (d[1] - my); sxx += (d[0] - mx) * (d[0] - mx); }
        if (sxx < 1e-6 || sxy <= 0) return plain;
        double fit = my + sxy / sxx * (score - mx), trust = priors > 0 && real.size() < 8 ? 0.7 : Math.min(1, (l.size() - 7) / 20.0);
        return Math.max(0, Math.min(Elo.RANKS.size() - 1, plain * (1 - trust) + fit * trust));
    }
    /** Your tested website tier, or a tier staff set with /setrank (rank index), else -1. Never your ranked Elo, which can be off. */
    private int testedIndex(Player p, String kit, Profiles.Rating r) {
        var t = plugin.tiers(p); String w = t == null ? null : t.tiers().get(kit); if (w != null && Elo.RANKS.contains(w)) return Elo.RANKS.indexOf(w);
        return r.staffTier != null && Elo.RANKS.contains(r.staffTier) ? Elo.RANKS.indexOf(r.staffTier) : -1;
    }
    /** [level, cap] for an opponent: tested tier or placed rank (sure), else Insight's estimate after a game (less sure), else a server-average guess. */
    private double[] anchor(Player p, String kit, Profiles.Rating r) {
        int known = knownIndex(p, kit, r, false); if (known >= 0) return new double[]{known, 4};
        if (r.insightGames >= 1 && r.insight >= 0) return new double[]{Math.min(r.insight, 9), r.insightGames >= 3 ? 3 : 2.5};
        return new double[]{UNKNOWN_OPP, 2};
    }
    /** The opponent's tier as a rank index: their tested website tier first, else their placed ranked rank, else -1. */
    private int knownIndex(Player p, String kit, Profiles.Rating r) { return knownIndex(p, kit, r, true); }
    /** insight: also fall back on Insight's own estimate once it has 3+ games (used for the opponent, not for yourself). */
    private int knownIndex(Player p, String kit, Profiles.Rating r, boolean insight) {
        var t = plugin.tiers(p); String w = t == null ? null : t.tiers().get(kit); if (w != null && Elo.RANKS.contains(w)) return Elo.RANKS.indexOf(w);
        if (r.counted() >= Elo.PLACEMENTS) return Elo.RANKS.indexOf(Elo.rank(r.elo));
        return insight && r.insightGames >= 3 && r.insight >= 0 ? (int) Math.round(r.insight) : -1;
    }
    /**
     * What one game says about a player's level (rank index), comparing both players' tiers like a tier test does.
     * Against an opponent of known tier, the result can only prove so much: crushing someone shows you're above them, not how far,
     * so it reads as at most 4 sub-tiers above them (an LT3 who beats an HT5 3-0 plays like an LT3/MT3, not an LT1), and a heavy loss
     * at most 4 below. perf: the skill-based reading; myScore/theirScore: both players' skill scores (0..1); share: rounds won (0..1);
     * opp/self: the opponent's and your own known tier (-1 = unknown); trust: how much the learned model (which knows opponent strength) is trusted.
     */
    static double gameLevel(double perf, double myScore, double theirScore, double share, int opp, int self, double trust) {
        return opp >= 0 ? gameLevel(perf, myScore, theirScore, share, opp, 4, self, trust) : gameLevel(perf, myScore, theirScore, share, UNKNOWN_OPP, 2, self, trust);
    }
    /** A player nobody knows anything about yet: about what a random player on the server is. */
    static final double UNKNOWN_OPP = 3; // LT4
    /**
     * cap: how far above or below the opponent one game can read. Their tested tier or placed rank proves a lot (4 sub-tiers);
     * Insight's own guess at them less (3); knowing nothing about them, very little (2). Stomping a random player used to read
     * straight off your stats (tier 2 for nearly anyone who wins), because stats only show you beat this player, not how good they were.
     */
    static double gameLevel(double perf, double myScore, double theirScore, double share, double opp, double cap, int self, double trust) {
        double edge = Math.max(-cap, Math.min(cap, (share - 0.5) * 4 + (myScore - theirScore) * 5)), vs = Math.max(0, Math.min(14, opp + edge));
        // Judged against the opponent: how much better or worse you did than them, from where they stand. Raw stats only get a say
        // once the learned model has earned trust from tested players' games (and never more than 40%), because on their own they
        // mostly show how weak the opponent was.
        double t = Math.max(0, Math.min(1, trust)), wOpp = cap >= 4 ? 1 - 0.4 * t : 1 - 0.25 * t;
        double room = cap >= 4 ? cap + 1 : cap, level = Math.max(opp - room, Math.min(opp + room, wOpp * vs + (1 - wOpp) * perf));
        if (self >= 0) level = 0.85 * level + 0.15 * self; // a tier you were tested at on the website steadies one game a little (a /setrank tier never does: you get judged)
        return Math.max(0, Math.min(Elo.RANKS.size() - 1, level));
    }
    static String tierFor(double index) { return Elo.RANKS.get((int) Math.round(Math.max(0, Math.min(Elo.RANKS.size() - 1, index)))); }
    static int eloFor(double index) { String r = tierFor(index); int i = Elo.RANKS.indexOf(r); return i == 0 ? Elo.BOTTOM : Elo.floor(r) + 30; }

    /**
     * Turns the match model's "how well did this game go" (z) into a tier, using tested players' games as the ruler:
     * a straight line tier = a + b·z through every tested game, all gamemodes pooled. Null until there are 6+ tested games
     * across 2+ different tiers and the line makes sense (better play = higher tier). [a, b, players]
     */
    double[] scale() {
        List<double[]> pts = new ArrayList<>(); Set<String> who = new HashSet<>();
        for (var s : model.liveSamples()) { var df = duels.fit(s.kit); if (df == null) continue; pts.add(new double[]{df.z(s.f), s.tier}); if (s.who != null) who.add(s.who); }
        if (pts.size() < 6 || pts.stream().mapToLong(p -> Math.round(p[1])).distinct().count() < 2) return null;
        double mx = pts.stream().mapToDouble(p -> p[0]).average().orElse(0), my = pts.stream().mapToDouble(p -> p[1]).average().orElse(0), sxy = 0, sxx = 0;
        for (double[] p : pts) { sxy += (p[0] - mx) * (p[1] - my); sxx += (p[0] - mx) * (p[0] - mx); }
        if (sxx < 1e-6) return null; double b = sxy / sxx; if (b < 0.3) return null;
        return new double[]{my - b * mx, Math.min(b, 4), who.size()};
    }
    /** Enough real data for Insight to steer Elo: the tested-player model is ready, or the match model is reliable and 3+ tested players set its scale. */
    boolean ready(String kit) { if (model.ready(kit)) return true; double[] s = scale(); return duels.trust(kit) >= 0.5 && s != null && s[2] >= 3; }

    /** A 1v1 just ended: grade both players, learn from tested ones, update everyone's estimate for this kit. */
    void finish(Player[] players, int[] rounds, String kit) {
        Fight[] f = {live.remove(players[0].getUniqueId()), live.remove(players[1].getUniqueId())};
        if (f[0] == null || f[1] == null || f[0].hits + f[1].hits + f[0].pops + f[1].pops < 6 && f[0].blastDealt + f[1].blastDealt < 10) return; // too short to judge
        int total = Math.max(1, rounds[0] + rounds[1]); double[] sc = new double[2], perf = new double[2]; List<Map<String, Double>> grades = new ArrayList<>();
        int[] opp = new int[2]; for (int i = 0; i < 2; i++) opp[i] = knownIndex(players[1 - i], kit, plugin.rating(players[1 - i], kit)); // how strong each player's opponent is known to be
        double[][] anchor = new double[2][]; for (int i = 0; i < 2; i++) anchor[i] = anchor(players[1 - i], kit, plugin.rating(players[1 - i], kit)); // and how sure we are of it
        for (int i = 0; i < 2; i++) { var g = grade(f[i], rounds[i] / (double) total); if (opp[i] >= 0) g.put("opp", opp[i] / 14.0); grades.add(g); sc[i] = score(g, kit); perf[i] = judge(kit, g, sc[i], players[i].getUniqueId().toString()); }
        // learn from every fair match (who played better, and with which skills), tested players or not
        duels.add(new DuelModel.Duel(kit, players[0].getUniqueId().toString(), players[1].getUniqueId().toString(), grades.get(0), grades.get(1), rounds[0] / (double) total, total, System.currentTimeMillis()));
        DuelModel.Fit df = duels.fit(kit); double dt = duels.trust(kit); double[] ruler = df == null ? null : scale(); boolean scaled = ruler != null && dt > 0;
        if (scaled) for (int i = 0; i < 2; i++) { double lvl = Math.max(0, Math.min(14, ruler[0] + ruler[1] * df.z(grades.get(i)))); perf[i] = perf[i] * (1 - dt) + lvl * dt; }
        double gap = sc[0] - sc[1]; // who outplayed whom: the hand-made score, then more and more the match model's learned judgement
        if (df != null && dt > 0) gap = gap * (1 - dt) + (df.winChance(grades.get(0), grades.get(1)) - 0.5) * 0.6 * dt;
        double[] outplay = {sc[1] + gap, sc[0] - gap}; double trustAll = Math.max(model.trust(kit), scaled ? dt : 0);
        boolean learned = false;
        for (int i = 0; i < 2; i++) { // study real gameplay: a tested player's game is a calibration sample
            int known = testedIndex(players[i], kit, plugin.rating(players[i], kit)); // tested website tier, or a tier staff gave with /setrank (tier tests)
            if (known >= 0) { samples.computeIfAbsent(kit, k -> new ArrayList<>()).add(new double[]{sc[i], known}); model.addLive(kit, known, grades.get(i), players[i].getUniqueId().toString()); learned = true; }
        }
        if (learned) { samples.values().forEach(l -> { while (l.size() > 300) l.removeFirst(); }); save(); }
        for (int i = 0; i < 2; i++) {
            Player p = players[i]; var r = plugin.rating(p, kit); var o = plugin.rating(players[1 - i], kit); double mine = perf[i];
            // Like a tier test: the score against someone of a known tier says the most. Winning 4-2 against a tier is worth a step up (as bridge tests work), a close loss keeps you near it.
            var site = plugin.tiers(p); String st = site == null ? null : site.tiers().get(kit); int self = st != null && Elo.RANKS.contains(st) ? Elo.RANKS.indexOf(st) : -1; // website tier only
            mine = gameLevel(perf[i], outplay[i], sc[1 - i], rounds[i] / (double) total, anchor[i][0], anchor[i][1], self, trustAll);
            lastPerf.put(p.getUniqueId() + "|" + kit, mine); // what ranked uses: the reading against this opponent
            double w = r.insightGames < 5 ? 0.5 : 0.25; if (r.insight < 0) r.insight = self >= 0 ? self : mine; r.insight = r.insight * (1 - w) + mine * w; r.insightGames++;
            if (r.insightStats == null) r.insightStats = new HashMap<>();
            for (var e : grades.get(i).entrySet()) if (!e.getKey().equals("opp")) r.insightStats.merge(e.getKey(), e.getValue(), (old, now) -> old * (1 - w) + now * w);
            p.sendMessage(report(kit, grades.get(i), r.insight, r.insightGames, mine));
        }
        plugin.profiles.touch();
    }
    private static TextColor colour(double v) { return v >= 0.75 ? NamedTextColor.GREEN : v >= 0.5 ? NamedTextColor.YELLOW : v >= 0.3 ? NamedTextColor.GOLD : NamedTextColor.RED; }
    private Component parts(String kit, Map<String, Double> g) {
        Component c = Component.empty(); boolean first = true;
        for (Part p : partsFor(kit)) { if (!first) c = c.append(Component.text(" · ", NamedTextColor.DARK_GRAY)); first = false; double v = g.getOrDefault(p.key(), 0.5); c = c.append(Component.text(p.name() + " " + Math.round(v * 100) + "%", colour(v))); }
        return c;
    }
    private Component report(String kit, Map<String, Double> g, double estimate, int games, double thisGame) {
        return Component.text("Insight · " + kit + ": ", NamedTextColor.AQUA).append(parts(kit, g)).append(Component.text("  → this game ", NamedTextColor.GRAY)).append(Ui.tierTag(tierFor(thisGame)))
            .append(Component.text(", you play like ", NamedTextColor.GRAY)).append(Ui.tierTag(tierFor(estimate))).append(Component.text(" (" + games + " game" + (games == 1 ? "" : "s") + ")", NamedTextColor.DARK_GRAY));
    }
    /** /insight [player] [kit] */
    void show(Player viewer, Player who, String kit) {
        var prof = plugin.profiles.of(who.getUniqueId(), who.getName()); boolean any = false;
        viewer.sendMessage(Component.text("Insight for " + who.getName(), NamedTextColor.AQUA));
        for (var e : prof.ratings.entrySet()) { if (kit != null && !e.getKey().equals(kit)) continue; var r = e.getValue(); if (r.insightGames == 0) continue; any = true;
            int n = samples.getOrDefault(e.getKey(), List.of()).size();
            viewer.sendMessage(Component.text(" " + e.getKey() + ": ", NamedTextColor.GOLD).append(Ui.tierTag(tierFor(r.insight))).append(Component.text(" from " + r.insightGames + " games" + (n >= 8 ? ", scale learned from " + n + " tested games" : ""), NamedTextColor.DARK_GRAY)));
            if (r.insightStats != null) viewer.sendMessage(Component.text("   ").append(parts(e.getKey(), r.insightStats))); }
        if (!any) viewer.sendMessage(Component.text(" No graded fights yet: play some 1v1s (ranked or casual).", NamedTextColor.GRAY));
        var fit = model.fit(kit != null ? kit : "*"); if (fit != null) viewer.sendMessage(Component.text(" Model" + (kit != null ? " for " + kit : "") + ": " + model.liveCount(kit) + " tested games + " + model.videoCount(kit) + " video fights, typical error ±" + String.format(Locale.ROOT, "%.1f", fit.error()) + " sub-tiers" + (Double.isNaN(fit.within1()) ? "" : ", " + Math.round(fit.within1() * 100) + "% within one sub-tier on players it never saw") + ", trust " + Math.round(model.trust(kit != null ? kit : "*") * 100) + "%", NamedTextColor.DARK_AQUA));
    }
    /** One row of the accuracy check: a tested player, their real tier and Insight's estimate (rank indexes). */
    record Check(String name, String kit, int real, double guess, int games) { double err() { return Math.abs(guess - real); } }
    /** Every player with a tested website tier and enough graded games in a gamemode: what Insight thinks vs the real tier. */
    List<Check> checks(String kit, int minGames) {
        List<Check> out = new ArrayList<>();
        for (var prof : plugin.profiles.all().values()) { var t = plugin.feed.named(prof.name); if (t == null) continue;
            for (var e : prof.ratings.entrySet()) { if (kit != null && !e.getKey().equals(kit)) continue; var r = e.getValue(); String real = t.tiers().get(e.getKey());
                if (real == null || !Elo.RANKS.contains(real) || r.insightGames < minGames || r.insight < 0) continue; out.add(new Check(prof.name, e.getKey(), Elo.RANKS.indexOf(real), r.insight, r.insightGames)); } }
        return out;
    }
    /** Summary numbers for a set of checks: [count, mean error in sub-tiers, exact %, within one sub-tier %, right tier number %]. */
    static double[] score(List<Check> l) {
        if (l.isEmpty()) return new double[]{0, Double.NaN, Double.NaN, Double.NaN, Double.NaN};
        double e = 0, ex = 0, w1 = 0, num = 0; for (Check c : l) { long g = Math.round(c.guess()); e += c.err(); if (g == c.real()) ex++; if (c.err() <= 1) w1++; if (g / 3 == c.real() / 3) num++; }
        int n = l.size(); return new double[]{n, e / n, ex / n * 100, w1 / n * 100, num / n * 100};
    }
    /** /insight accuracy [kit]: how close Insight's estimates are to tested players' real tiers. */
    void accuracy(org.bukkit.command.CommandSender viewer, String kit) {
        for (String k : kit == null ? Kits.MODES.keySet() : Set.of(kit)) { var df = duels.fit(k); int n = duels.count(k); if (n == 0) continue;
            viewer.sendMessage(Component.text(" Matches " + k + ": learned from " + n + (df == null ? " (needs " + DuelModel.MIN_DUELS + " to start)" : String.format(Locale.ROOT, ", picks the better player %.0f%% of the time on unseen matches, trust %d%%", df.acc() * 100, Math.round(duels.trust(k) * 100))), NamedTextColor.DARK_AQUA)); }
        double[] ruler = scale(); viewer.sendMessage(Component.text(ruler == null ? " Tier scale: needs 6+ tested games across 2+ tiers" : String.format(Locale.ROOT, " Tier scale set by %d tested players", (int) ruler[2]), NamedTextColor.DARK_AQUA));
        List<Check> all = checks(kit, 3);
        viewer.sendMessage(Component.text("Insight accuracy" + (kit == null ? "" : " · " + kit) + " (tested players with 3+ graded games)", NamedTextColor.AQUA));
        if (all.isEmpty()) { viewer.sendMessage(Component.text(" No tested players have 3+ graded games yet. Get some tested players to play ranked or casual 1v1s.", NamedTextColor.GRAY)); return; }
        Map<String, List<Check>> byKit = new TreeMap<>(); for (Check c : all) byKit.computeIfAbsent(c.kit(), k -> new ArrayList<>()).add(c);
        if (kit == null) byKit.put("All gamemodes", all);
        for (var e : byKit.entrySet()) { double[] s = score(e.getValue());
            viewer.sendMessage(Component.text(" " + e.getKey() + ": ", NamedTextColor.GOLD).append(Component.text(String.format(Locale.ROOT, "%d players · off by %.1f sub-tiers on average · exact %.0f%% · within one %.0f%% · right tier %.0f%%", (int) s[0], s[1], s[2], s[3], s[4]), s[3] >= 80 ? NamedTextColor.GREEN : s[3] >= 60 ? NamedTextColor.YELLOW : NamedTextColor.RED))); }
        all.sort(Comparator.comparingDouble(Check::err).reversed());
        viewer.sendMessage(Component.text(" Biggest misses:", NamedTextColor.GRAY));
        for (Check c : all.subList(0, Math.min(5, all.size()))) viewer.sendMessage(Component.text("  " + c.name() + " " + c.kit() + ": tested " + Elo.RANKS.get(c.real()) + ", Insight says " + tierFor(c.guess()) + " (" + c.games() + " games)", NamedTextColor.DARK_GRAY));
        for (String k : kit == null ? byKit.keySet().stream().filter(x -> !x.equals("All gamemodes")).toList() : List.of(kit)) { var fit = model.fit(k);
            if (fit != null && !Double.isNaN(fit.within1())) viewer.sendMessage(Component.text(" Model " + k + ": " + String.format(Locale.ROOT, "±%.1f sub-tiers, %.0f%% within one on unseen players", fit.cv(), fit.within1() * 100), NamedTextColor.DARK_AQUA)); }
    }
    void quit(Player p) { live.remove(p.getUniqueId()); }
}
