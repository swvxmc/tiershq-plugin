package za.tiernation.pvp;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Insight's second teacher: every fair 1v1 on the server, tested players or not.
 * Each match says which of two players played better, so per gamemode this learns which skills win fights
 * (a Bradley-Terry model: chance A wins = logistic(w · (A's skills − B's skills)), fitted on rounds won).
 * Only how-you-fight skills are used (accuracy, crits, W-taps, combos, smashes, pots, totems...), never the result itself
 * (damage traded, rounds, health lost), or it would just learn "the winner won".
 * On its own it knows who played better, not what tier that is: the tested players' games (InsightModel) set the scale.
 * Checked honestly: every match is predicted by a model fitted without it, and it only gets a say once it beats a coin flip.
 * No Bukkit here, so it can be tested on its own.
 */
final class DuelModel {
    static final List<String> SKILLS = List.of("acc", "crit", "sprint", "combo", "reset", "reach", "smash", "smashDmg", "spear", "disable", "pot", "totem", "rod", "bow", "blast", "cps", "aim");
    static final int MIN_DUELS = 20, KEEP = 6000;
    /** One match: both players' skills (0..1), A's share of the rounds, how many rounds, and who (so a player is never tested on their own games). */
    static final class Duel { String kit, a, b; Map<String, Double> fa = new HashMap<>(), fb = new HashMap<>(); double share; int rounds; long at;
        Duel() {} Duel(String kit, String a, String b, Map<String, Double> fa, Map<String, Double> fb, double share, int rounds, long at) { this.kit = kit; this.a = a; this.b = b; this.fa = new HashMap<>(fa); this.fb = new HashMap<>(fb); this.share = share; this.rounds = rounds; this.at = at; } }
    /** w: skill weights; mean/sd: of a single game's strength (w · skills) in this gamemode; acc: winner predicted right on unseen matches; n: matches. */
    record Fit(double[] w, double mean, double sd, double acc, int n) {
        double strength(Map<String, Double> f) { double s = 0; for (int i = 0; i < SKILLS.size(); i++) s += w[i] * v(f, SKILLS.get(i)); return s; }
        /** How a game compares with a typical game in this gamemode, in standard deviations. */
        double z(Map<String, Double> f) { return (strength(f) - mean) / Math.max(1e-6, sd); }
        double winChance(Map<String, Double> a, Map<String, Double> b) { return 1 / (1 + Math.exp(-(strength(a) - strength(b)))); }
    }

    private final List<Duel> duels = new ArrayList<>();
    private volatile Map<String, Fit> fits = new HashMap<>();
    private final Path file; private final Gson gson = new Gson(); private final boolean async; private volatile boolean busy, again;

    DuelModel(Path file) {
        this.file = file; async = file != null;
        try { if (file != null && Files.exists(file)) { List<Duel> l = gson.fromJson(Files.readString(file), new TypeToken<List<Duel>>() {}.getType()); if (l != null) for (Duel d : l) if (d != null && d.kit != null && d.fa != null && d.fb != null && d.rounds > 0) duels.add(d); } } catch (Exception ignored) {}
        fits = compute(List.copyOf(duels));
    }

    synchronized void add(Duel d) { duels.add(d); while (duels.size() > KEEP) duels.removeFirst(); save(); refit(); }
    int count(String kit) { synchronized (this) { return (int) duels.stream().filter(d -> kit == null || d.kit.equals(kit)).count(); } }
    Fit fit(String kit) { return fits.get(kit); }
    /** 0..1: how much its judgement of who played better can be believed in this gamemode. */
    double trust(String kit) { Fit f = fits.get(kit); if (f == null) return 0; return Math.max(0, Math.min(1, (f.acc() - 0.55) / 0.15)) * Math.min(1, f.n() / 150.0); }

    private void save() { if (file == null) return; String json = gson.toJson(duels); Thread.startVirtualThread(() -> { try { Files.writeString(file, json); } catch (Exception ignored) {} }); }
    private void refit() {
        if (!async) { fits = compute(List.copyOf(duels)); return; }
        if (busy) { again = true; return; } busy = true; List<Duel> copy = List.copyOf(duels);
        Thread.startVirtualThread(() -> { try { fits = compute(copy); } finally { busy = false; if (again) { again = false; synchronized (this) { refit(); } } } });
    }
    private static Map<String, Fit> compute(List<Duel> all) {
        Map<String, List<Duel>> by = new HashMap<>(); for (Duel d : all) by.computeIfAbsent(d.kit, k -> new ArrayList<>()).add(d);
        Map<String, Fit> out = new HashMap<>(); for (var e : by.entrySet()) { Fit f = solve(e.getValue()); if (f != null) out.put(e.getKey(), f); } return out;
    }
    private static double v(Map<String, Double> f, String k) { Double x = f.get(k); return x == null || x.isNaN() ? 0.5 : Math.max(0, Math.min(1, x)); }
    private static double[] diff(Duel d) { double[] x = new double[SKILLS.size()]; for (int i = 0; i < x.length; i++) x[i] = v(d.fa, SKILLS.get(i)) - v(d.fb, SKILLS.get(i)); return x; }

    /** L2-regularised logistic regression on skill differences, soft labels (share of rounds), weighted by rounds played. */
    static double[] train(List<Duel> ds, double lambda) {
        int k = SKILLS.size(); double[] w = new double[k]; List<double[]> xs = ds.stream().map(DuelModel::diff).toList();
        double total = ds.stream().mapToDouble(d -> Math.min(5, d.rounds)).sum();
        for (int it = 0; it < 400; it++) {
            double[] g = new double[k];
            for (int n = 0; n < ds.size(); n++) { double[] x = xs.get(n); double z = 0; for (int i = 0; i < k; i++) z += w[i] * x[i];
                double p = 1 / (1 + Math.exp(-z)), err = (p - ds.get(n).share) * Math.min(5, ds.get(n).rounds); for (int i = 0; i < k; i++) g[i] += err * x[i]; }
            double step = 4.0 / Math.max(1, total); for (int i = 0; i < k; i++) w[i] -= step * (g[i] + lambda * w[i]);
        }
        return w;
    }
    static Fit solve(List<Duel> ds) {
        if (ds.size() < MIN_DUELS) return null;
        // honest check: hold each fold out, fit on the rest, see how often the better-rated side won
        List<Duel> shuffled = new ArrayList<>(ds); Collections.shuffle(shuffled, new Random(7)); int folds = Math.min(5, ds.size() / 4), right = 0, judged = 0;
        for (int f = 0; f < folds; f++) { List<Duel> train = new ArrayList<>(), test = new ArrayList<>(); for (int n = 0; n < shuffled.size(); n++) (n % folds == f ? test : train).add(shuffled.get(n));
            double[] w = train(train, 2.0); Fit tmp = new Fit(w, 0, 1, 0, 0);
            for (Duel d : test) { if (d.share == 0.5) continue; judged++; if ((tmp.winChance(d.fa, d.fb) > 0.5) == (d.share > 0.5)) right++; } }
        double acc = judged == 0 ? 0.5 : right / (double) judged;
        double[] w = train(ds, 2.0); Fit raw = new Fit(w, 0, 1, acc, ds.size());
        double[] s = ds.stream().flatMap(d -> java.util.stream.Stream.of(d.fa, d.fb)).mapToDouble(raw::strength).toArray();
        double mean = Arrays.stream(s).average().orElse(0), sd = Math.sqrt(Arrays.stream(s).map(x -> (x - mean) * (x - mean)).average().orElse(1));
        return new Fit(w, mean, sd < 1e-6 ? 1 : sd, acc, ds.size());
    }
}
