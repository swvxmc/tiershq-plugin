package za.tiernation.pvp;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * The learned half of Insight. Every sample is one player's graded fight (accuracy, crits, combos, trades... each 0..1) with the
 * tier that player really is. Two kinds of samples:
 *  - live: games on this server by players with a tested website tier (the most trusted, weight 1);
 *  - video: fights measured from YouTube videos by the trainer (insight-trainer/), shipped inside the jar (lower weight,
 *    because a video can't see everything: missing skills are filled with the gamemode's average).
 * Per gamemode it fits a ridge regression (skills -> tier index, LT5 = 0 .. HT1 = 14). Gamemodes with few samples borrow
 * from all gamemodes. No Bukkit here, so it can be tested on its own.
 */
final class InsightModel {
    /** Every skill Insight can grade, in a fixed order. opp: how strong the opponent was (their known tier / 14), so beating a HT3 counts for more than beating a LT5. */
    static final List<String> KEYS = List.of("acc", "crit", "sprint", "combo", "reset", "trade", "reach", "smash", "smashDmg", "spear", "disable", "pot", "totem", "rod", "bow", "blast", "rounds", "cps", "taken", "opp", "aim");
    static final double LIVE_WEIGHT = 1.0, MIN_SAMPLES = 8;
    /** Ridge strengths tried; the one with the lowest cross-validated error wins. */
    static final double[] LAMBDAS = {0.25, 1, 4, 16, 64, 256};

    /** One labelled fight. tier: rank index 0..14. who: the player (live) so cross-validation never tests a player on their own games. */
    static final class Sample { String kit; double tier; double weight = 1; String source = "live"; String who; Map<String, Double> f = new HashMap<>();
        Sample() {} Sample(String kit, double tier, double weight, String source, Map<String, Double> f) { this.kit = kit; this.tier = tier; this.weight = weight; this.source = source; this.f = new HashMap<>(f); }
        /** Samples that share a group are held out together: one player, or one video. */
        String group() { if (who != null) return who; if (source == null || source.equals("live")) return "?" + System.identityHashCode(this); int h = source.indexOf('#'); return h > 0 ? source.substring(0, h) : source; } }
    /**
     * A fitted model for one gamemode. Raw ridge output is shrunk toward the middle (that is what ridge does), so a and b
     * stretch it back, fitted on out-of-fold predictions. cv: cross-validated error in sub-tiers (players the model never saw),
     * within1: share of those predictions within one sub-tier, exact: share on the exact sub-tier. rmse: error on its own data.
     */
    record Fit(List<String> keys, double[] w, double bias, double[] fill, double n, double rmse, double cv, double within1, double exact, double a, double b, double lambda) {
        double raw(Map<String, Double> f) { double y = bias; for (int i = 0; i < keys.size(); i++) { Double v = f.get(keys.get(i)); y += w[i] * (v == null || v.isNaN() ? fill[i] : Math.max(0, Math.min(1, v))); } return y; }
        double predict(Map<String, Double> f) { return Math.max(0, Math.min(Elo.RANKS.size() - 1, a + b * raw(f))); }
        /** The error to believe: cross-validated when there was enough data for it, else a pessimistic guess. */
        double error() { return Double.isNaN(cv) ? rmse * 1.6 + 0.5 : cv; }
    }

    private final List<Sample> live = new ArrayList<>(), video = new ArrayList<>();
    private volatile Map<String, Fit> fits = new HashMap<>();
    private final Path file; private final Gson gson = new Gson();
    /** Refitting runs off the server thread on the real server; tests (no file) refit straight away. */
    private final boolean async; private volatile boolean busy, again;

    /** file: where live samples are kept (null in tests). videoJson: the trainer's samples (null for none). */
    InsightModel(Path file, InputStream videoJson) {
        this.file = file; this.async = file != null;
        try { if (file != null && Files.exists(file)) { List<Sample> l = gson.fromJson(Files.readString(file), new TypeToken<List<Sample>>() {}.getType()); if (l != null) live.addAll(clean(l)); } } catch (Exception ignored) {}
        if (videoJson != null) try (var r = new InputStreamReader(videoJson, StandardCharsets.UTF_8)) { List<Sample> l = gson.fromJson(r, new TypeToken<List<Sample>>() {}.getType()); if (l != null) for (Sample s : clean(l)) { if (s.source == null || s.source.equals("live")) s.source = "video"; video.add(s); } } catch (Exception ignored) {}
        fits = compute(List.copyOf(live), List.copyOf(video));
    }
    private static List<Sample> clean(List<Sample> l) { List<Sample> out = new ArrayList<>(); for (Sample s : l) if (s != null && s.kit != null && s.f != null && s.tier >= 0 && s.tier <= 14 && s.weight > 0) out.add(s); return out; }

    /** Enough real data to let Insight move Elo much: 20+ tested games from 5+ different players in this gamemode. */
    boolean ready(String kit) { var l = live.stream().filter(s -> kit == null || s.kit.equals(kit)).toList(); return l.size() >= 20 && l.stream().map(s -> s.who).filter(java.util.Objects::nonNull).distinct().count() >= 5; }
    synchronized List<Sample> liveSamples() { return List.copyOf(live); }
    int liveCount(String kit) { return (int) live.stream().filter(s -> kit == null || s.kit.equals(kit)).count(); }
    int videoCount(String kit) { return (int) video.stream().filter(s -> kit == null || s.kit.equals(kit)).count(); }
    Fit fit(String kit) { return fits.get(kit); }

    /** A tested player's fight: learn from it (refits). */
    void addLive(String kit, double tier, Map<String, Double> grade) { addLive(kit, tier, grade, null); }
    void addLive(String kit, double tier, Map<String, Double> grade, String who) {
        Sample s = new Sample(kit, tier, LIVE_WEIGHT, "live", grade); s.who = who; live.add(s); while (live.size() > 4000) live.removeFirst();
        save(); refit();
    }
    private void save() { if (file == null) return; String json = gson.toJson(live); Thread.startVirtualThread(() -> { try { Files.writeString(file, json); } catch (Exception ignored) {} }); }
    void refit() {
        List<Sample> l = List.copyOf(live), v = List.copyOf(video);
        if (!async) { fits = compute(l, v); return; }
        if (busy) { again = true; return; } busy = true;
        Thread.startVirtualThread(() -> { try { fits = compute(l, v); } finally { busy = false; if (again) { again = false; refit(); } } });
    }
    private static Map<String, Fit> compute(List<Sample> live, List<Sample> video) {
        Map<String, Fit> out = new HashMap<>(); Set<String> kits = new HashSet<>(); for (Sample s : live) kits.add(s.kit); for (Sample s : video) kits.add(s.kit);
        for (String k : kits) { Fit f = solve(live, video, k); if (f != null) out.put(k, f); }
        Fit all = solve(live, video, null); if (all != null) out.put("*", all); return out;
    }

    /** Tier index this fight looks like, or NaN when the model knows too little. */
    double predict(String kit, Map<String, Double> grade) { Fit f = fits.get(kit); if (f == null) f = fits.get("*"); return f == null ? Double.NaN : f.predict(grade); }
    /** How much to believe the model over Insight's hand-made scale: 0..0.9, growing with (weighted) samples and shrinking with cross-validated error. */
    double trust(String kit) { Fit f = fits.containsKey(kit) ? fits.get(kit) : fits.get("*"); if (f == null) return 0; double own = fits.containsKey(kit) ? 1 : 0.5; return own * Math.min(0.9, f.n() / 50.0) * Math.max(0.25, Math.min(1, 1.25 - f.error() / 5)); }
    Fit solve(String kit) { return solve(live, video, kit); }
    /**
     * {tier, trust} for a fight by this player, from a model that never saw this player's own games. Otherwise a player whose games
     * taught it (a tested or /setrank tier) would just be told the tier they were labelled with, instead of being judged.
     */
    synchronized double[] judgeWithout(String kit, Map<String, Double> grade, String who) {
        boolean seen = who != null && live.stream().anyMatch(s -> who.equals(s.who));
        if (!seen) { double p = predict(kit, grade); return new double[]{p, Double.isNaN(p) ? 0 : trust(kit)}; }
        List<Sample> rest = live.stream().filter(s -> !who.equals(s.who)).toList();
        Fit own = solve(rest, video, kit), any = own != null ? own : solve(rest, video, null);
        if (any == null) return new double[]{Double.NaN, 0};
        double t = (own != null ? 1 : 0.5) * Math.min(0.9, any.n() / 50.0) * Math.max(0.25, Math.min(1, 1.25 - any.error() / 5));
        return new double[]{any.predict(grade), t};
    }

    /**
     * Ridge regression for one gamemode (null = all), tuned and checked by grouped cross-validation: every player (or video)
     * is predicted by a model that never saw them, the ridge strength with the lowest error is kept, and a straight line through
     * those honest predictions undoes the pull toward the middle. A little help from other gamemodes when it has few samples.
     */
    static Fit solve(List<Sample> live, List<Sample> video, String kit) {
        List<Sample> mine = new ArrayList<>(), others = new ArrayList<>();
        for (List<Sample> src : List.of(live, video)) for (Sample s : src) (kit == null || s.kit.equals(kit) ? mine : others).add(s);
        double n = mine.stream().mapToDouble(s -> s.weight).sum();
        if (n < MIN_SAMPLES || mine.stream().mapToDouble(s -> Math.round(s.tier)).distinct().count() < 3) return null;
        // skills this gamemode is judged on (plus the ones every mode has), as long as some samples measured them
        List<String> keys = new ArrayList<>(); Set<String> want = new LinkedHashSet<>(List.of("acc", "combo", "trade", "rounds", "cps", "taken", "opp"));
        if (kit != null) for (Insight.Part p : Insight.partsFor(kit)) want.add(p.key()); else want.addAll(KEYS);
        for (String k : want) if (mine.stream().filter(s -> s.f.get(k) != null && !s.f.get(k).isNaN()).mapToDouble(s -> s.weight).sum() >= Math.min(4, n / 3)) keys.add(k);
        if (keys.isEmpty()) return null;
        int d = keys.size(); double[] fill = new double[d];
        for (int i = 0; i < d; i++) { String k = keys.get(i); double s = 0, w = 0; for (Sample x : mine) { Double v = x.f.get(k); if (v != null && !v.isNaN()) { s += v * x.weight; w += x.weight; } } fill[i] = w > 0 ? s / w : 0.5; }
        double borrow = n < 40 && kit != null ? 0.15 : 0; // a few samples from other modes keep a small mode from overfitting
        int rows = mine.size() + (borrow > 0 ? others.size() : 0);
        double[][] X = new double[rows][d]; double[] y = new double[rows], wt = new double[rows]; int[] fold = new int[rows];
        Map<String, Integer> groups = new LinkedHashMap<>(); for (Sample s : mine) groups.putIfAbsent(s.group(), groups.size());
        int K = Math.min(5, groups.size());
        for (int r = 0; r < rows; r++) { boolean own = r < mine.size(); Sample s = own ? mine.get(r) : others.get(r - mine.size());
            for (int i = 0; i < d; i++) { Double v = s.f.get(keys.get(i)); X[r][i] = v == null || v.isNaN() ? fill[i] : Math.max(0, Math.min(1, v)); }
            y[r] = s.tier; wt[r] = s.weight * (own ? 1 : borrow); fold[r] = own && K >= 3 ? groups.get(s.group()) % K : -1; } // borrowed rows always train, never test
        // pick the ridge strength by out-of-fold error
        double best = Double.NaN, bestErr = Double.MAX_VALUE; double[] bestOof = null;
        if (K >= 3) for (double lam : LAMBDAS) { double[] oof = new double[rows]; boolean ok = true;
            for (int k = 0; k < K && ok; k++) { boolean[] train = new boolean[rows]; for (int r = 0; r < rows; r++) train[r] = fold[r] != k; double[] m = ridge(X, y, wt, train, lam); if (m == null) { ok = false; break; } for (int r = 0; r < rows; r++) if (fold[r] == k) oof[r] = dot(m, X[r]); }
            if (!ok) continue; double se = 0, sw = 0; for (int r = 0; r < rows; r++) if (fold[r] >= 0) { se += wt[r] * sq(oof[r] - y[r]); sw += wt[r]; }
            double err = Math.sqrt(se / Math.max(1e-9, sw)); if (err < bestErr) { bestErr = err; best = lam; bestOof = oof; } }
        double lambda = Double.isNaN(best) ? 0.6 + 6.0 / Math.sqrt(n) : best;
        boolean[] all = new boolean[rows]; Arrays.fill(all, true);
        double[] m = ridge(X, y, wt, all, lambda); if (m == null) return null;
        // undo ridge's pull toward the middle with a line through the honest (out-of-fold) predictions
        double a = 0, b = 1, cv = Double.NaN, within1 = Double.NaN, exact = Double.NaN;
        if (bestOof != null) {
            double sw = 0, mp = 0, my = 0; for (int r = 0; r < rows; r++) if (fold[r] >= 0) { sw += wt[r]; mp += wt[r] * bestOof[r]; my += wt[r] * y[r]; } mp /= sw; my /= sw;
            double sxy = 0, sxx = 0; for (int r = 0; r < rows; r++) if (fold[r] >= 0) { sxy += wt[r] * (bestOof[r] - mp) * (y[r] - my); sxx += wt[r] * sq(bestOof[r] - mp); }
            if (sxx > 1e-9 && sxy > 0) { b = Math.max(0.9, Math.min(2.0, sxy / sxx)); a = my - b * mp; }
            double se = 0, w1 = 0, ex = 0; for (int r = 0; r < rows; r++) if (fold[r] >= 0) { double p = Math.max(0, Math.min(14, a + b * bestOof[r])), e = Math.abs(p - y[r]); se += wt[r] * e * e; if (e <= 1) w1 += wt[r]; if (Math.round(p) == Math.round(y[r])) ex += wt[r]; }
            cv = Math.sqrt(se / sw); within1 = w1 / sw; exact = ex / sw;
        }
        double[] w = Arrays.copyOf(m, d); double bias = m[d];
        double se = 0, sw = 0; for (int r = 0; r < mine.size(); r++) { double p = Math.max(0, Math.min(14, a + b * dot(m, X[r]))); se += wt[r] * sq(p - y[r]); sw += wt[r]; }
        return new Fit(List.copyOf(keys), w, bias, fill, n, Math.sqrt(se / Math.max(1e-9, sw)), cv, within1, exact, a, b, lambda);
    }
    private static double sq(double v) { return v * v; }
    /** m = weights then bias. */
    private static double dot(double[] m, double[] x) { double s = m[x.length]; for (int i = 0; i < x.length; i++) s += m[i] * x[i]; return s; }
    /** Weighted ridge on the rows marked in use (features centred, so the bias isn't shrunk). Returns weights + bias, or null. */
    private static double[] ridge(double[][] X, double[] y, double[] wt, boolean[] use, double lambda) {
        int d = X.length == 0 ? 0 : X[0].length; double W = 0, my = 0; double[] mx = new double[d];
        for (int r = 0; r < y.length; r++) if (use[r]) { W += wt[r]; my += wt[r] * y[r]; for (int i = 0; i < d; i++) mx[i] += wt[r] * X[r][i]; }
        if (W <= 0) return null; my /= W; for (int i = 0; i < d; i++) mx[i] /= W;
        double[][] A = new double[d][d]; double[] b = new double[d];
        for (int r = 0; r < y.length; r++) if (use[r]) for (int i = 0; i < d; i++) { double xi = X[r][i] - mx[i]; b[i] += wt[r] * xi * (y[r] - my); for (int j = i; j < d; j++) A[i][j] += wt[r] * xi * (X[r][j] - mx[j]); }
        for (int i = 0; i < d; i++) { for (int j = 0; j < i; j++) A[i][j] = A[j][i]; A[i][i] += lambda; }
        double[] w = gauss(A, b); if (w == null) return null;
        double[] m = Arrays.copyOf(w, d + 1); double bias = my; for (int i = 0; i < d; i++) bias -= w[i] * mx[i]; m[d] = bias; return m;
    }
    private static double[] gauss(double[][] A0, double[] b0) {
        int n = b0.length; double[][] A = new double[n][]; double[] b = b0.clone(); for (int i = 0; i < n; i++) A[i] = A0[i].clone();
        for (int c = 0; c < n; c++) { int p = c; for (int r = c + 1; r < n; r++) if (Math.abs(A[r][c]) > Math.abs(A[p][c])) p = r;
            if (Math.abs(A[p][c]) < 1e-12) return null; double[] t = A[c]; A[c] = A[p]; A[p] = t; double tb = b[c]; b[c] = b[p]; b[p] = tb;
            for (int r = c + 1; r < n; r++) { double f = A[r][c] / A[c][c]; for (int k = c; k < n; k++) A[r][k] -= f * A[c][k]; b[r] -= f * b[c]; } }
        double[] x = new double[n]; for (int i = n - 1; i >= 0; i--) { double s = b[i]; for (int k = i + 1; k < n; k++) s -= A[i][k] * x[k]; x[i] = s / A[i][i]; } return x;
    }
}
