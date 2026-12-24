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
    /** Every skill Insight can grade, in a fixed order. */
    static final List<String> KEYS = List.of("acc", "crit", "sprint", "combo", "reset", "trade", "reach", "smash", "smashDmg", "spear", "disable", "pot", "totem", "rod", "bow", "blast", "rounds", "cps", "taken");
    static final double LIVE_WEIGHT = 1.0, MIN_SAMPLES = 8;

    /** One labelled fight. tier: rank index 0..14. */
    static final class Sample { String kit; double tier; double weight = 1; String source = "live"; Map<String, Double> f = new HashMap<>();
        Sample() {} Sample(String kit, double tier, double weight, String source, Map<String, Double> f) { this.kit = kit; this.tier = tier; this.weight = weight; this.source = source; this.f = new HashMap<>(f); } }
    /** A fitted model for one gamemode. */
    record Fit(List<String> keys, double[] w, double bias, double[] fill, double n, double rmse) {
        double predict(Map<String, Double> f) { double y = bias; for (int i = 0; i < keys.size(); i++) { Double v = f.get(keys.get(i)); y += w[i] * (v == null || v.isNaN() ? fill[i] : v); } return Math.max(0, Math.min(Elo.RANKS.size() - 1, y)); }
    }

    private final List<Sample> live = new ArrayList<>(), video = new ArrayList<>();
    private final Map<String, Fit> fits = new HashMap<>();
    private final Path file; private final Gson gson = new Gson();

    /** file: where live samples are kept (null in tests). videoJson: the trainer's samples (null for none). */
    InsightModel(Path file, InputStream videoJson) {
        this.file = file;
        try { if (file != null && Files.exists(file)) { List<Sample> l = gson.fromJson(Files.readString(file), new TypeToken<List<Sample>>() {}.getType()); if (l != null) live.addAll(clean(l)); } } catch (Exception ignored) {}
        if (videoJson != null) try (var r = new InputStreamReader(videoJson, StandardCharsets.UTF_8)) { List<Sample> l = gson.fromJson(r, new TypeToken<List<Sample>>() {}.getType()); if (l != null) for (Sample s : clean(l)) { if (s.source == null || s.source.equals("live")) s.source = "video"; video.add(s); } } catch (Exception ignored) {}
        refit();
    }
    private static List<Sample> clean(List<Sample> l) { List<Sample> out = new ArrayList<>(); for (Sample s : l) if (s != null && s.kit != null && s.f != null && s.tier >= 0 && s.tier <= 14 && s.weight > 0) out.add(s); return out; }

    int liveCount(String kit) { return (int) live.stream().filter(s -> kit == null || s.kit.equals(kit)).count(); }
    int videoCount(String kit) { return (int) video.stream().filter(s -> kit == null || s.kit.equals(kit)).count(); }
    Fit fit(String kit) { return fits.get(kit); }

    /** A tested player's fight: learn from it (refits that gamemode). */
    void addLive(String kit, double tier, Map<String, Double> grade) {
        live.add(new Sample(kit, tier, LIVE_WEIGHT, "live", grade)); while (live.size() > 3000) live.removeFirst();
        fits.put(kit, solve(kit)); fits.put("*", solve(null)); save();
    }
    private void save() { if (file == null) return; String json = gson.toJson(live); Thread.startVirtualThread(() -> { try { Files.writeString(file, json); } catch (Exception ignored) {} }); }
    void refit() { fits.clear(); Set<String> kits = new HashSet<>(); for (Sample s : live) kits.add(s.kit); for (Sample s : video) kits.add(s.kit); for (String k : kits) { Fit f = solve(k); if (f != null) fits.put(k, f); } Fit all = solve(null); if (all != null) fits.put("*", all); }

    /** Tier index this fight looks like, or NaN when the model knows too little. */
    double predict(String kit, Map<String, Double> grade) { Fit f = fits.getOrDefault(kit, null); if (f == null) f = fits.get("*"); return f == null ? Double.NaN : f.predict(grade); }
    /** How much to believe the model over Insight's hand-made scale: 0..0.85, growing with (weighted) samples and shrinking with error. */
    double trust(String kit) { Fit f = fits.containsKey(kit) ? fits.get(kit) : fits.get("*"); if (f == null) return 0; double own = fits.containsKey(kit) ? 1 : 0.5; return own * Math.min(0.85, f.n() / 60.0) * Math.max(0.3, 1 - f.rmse() / 6); }

    /** Ridge regression for one gamemode (null = all), with a little help from all gamemodes when it has few samples. */
    Fit solve(String kit) {
        List<Sample> mine = new ArrayList<>(), others = new ArrayList<>();
        for (List<Sample> src : List.of(live, video)) for (Sample s : src) (kit == null || s.kit.equals(kit) ? mine : others).add(s);
        double n = mine.stream().mapToDouble(s -> s.weight).sum();
        if (n < MIN_SAMPLES || mine.stream().mapToDouble(s -> Math.round(s.tier)).distinct().count() < 3) return null;
        // skills this gamemode is judged on (plus the ones every mode has), as long as some samples measured them
        List<String> keys = new ArrayList<>(); Set<String> want = new LinkedHashSet<>(List.of("acc", "combo", "trade", "rounds", "cps", "taken"));
        if (kit != null) for (Insight.Part p : Insight.partsFor(kit)) want.add(p.key()); else want.addAll(KEYS);
        for (String k : want) if (mine.stream().filter(s -> s.f.containsKey(k)).mapToDouble(s -> s.weight).sum() >= Math.min(4, n / 3)) keys.add(k);
        if (keys.isEmpty()) return null;
        int d = keys.size(); double[] fill = new double[d];
        for (int i = 0; i < d; i++) { String k = keys.get(i); double s = 0, w = 0; for (Sample x : mine) { Double v = x.f.get(k); if (v != null) { s += v * x.weight; w += x.weight; } } fill[i] = w > 0 ? s / w : 0.5; }
        List<Sample> use = new ArrayList<>(mine); double borrow = n < 40 && kit != null ? 0.15 : 0; // a few samples from other modes keep a small mode from overfitting
        if (borrow > 0) for (Sample s : others) use.add(new Sample(s.kit, s.tier, s.weight * borrow, s.source, s.f));
        double[][] X = new double[use.size()][d]; double[] y = new double[use.size()], wt = new double[use.size()];
        for (int r = 0; r < use.size(); r++) { Sample s = use.get(r); for (int i = 0; i < d; i++) { Double v = s.f.get(keys.get(i)); X[r][i] = v == null || v.isNaN() ? fill[i] : Math.max(0, Math.min(1, v)); } y[r] = s.tier; wt[r] = s.weight; }
        double W = 0, my = 0; double[] mx = new double[d];
        for (int r = 0; r < y.length; r++) { W += wt[r]; my += wt[r] * y[r]; for (int i = 0; i < d; i++) mx[i] += wt[r] * X[r][i]; }
        my /= W; for (int i = 0; i < d; i++) mx[i] /= W;
        double[][] A = new double[d][d]; double[] b = new double[d]; double lambda = 0.6 + 6.0 / Math.sqrt(W); // more ridge with less data
        for (int r = 0; r < y.length; r++) for (int i = 0; i < d; i++) { double xi = X[r][i] - mx[i]; b[i] += wt[r] * xi * (y[r] - my); for (int j = 0; j < d; j++) A[i][j] += wt[r] * xi * (X[r][j] - mx[j]); }
        for (int i = 0; i < d; i++) A[i][i] += lambda;
        double[] w = gauss(A, b); if (w == null) return null;
        double bias = my; for (int i = 0; i < d; i++) bias -= w[i] * mx[i];
        double se = 0, sw = 0; for (int r = 0; r < y.length; r++) { double p = bias; for (int i = 0; i < d; i++) p += w[i] * X[r][i]; se += wt[r] * (p - y[r]) * (p - y[r]); sw += wt[r]; }
        return new Fit(List.copyOf(keys), w, bias, fill, n, Math.sqrt(se / Math.max(1e-9, sw)));
    }
    private static double[] gauss(double[][] A0, double[] b0) {
        int n = b0.length; double[][] A = new double[n][]; double[] b = b0.clone(); for (int i = 0; i < n; i++) A[i] = A0[i].clone();
        for (int c = 0; c < n; c++) { int p = c; for (int r = c + 1; r < n; r++) if (Math.abs(A[r][c]) > Math.abs(A[p][c])) p = r;
            if (Math.abs(A[p][c]) < 1e-12) return null; double[] t = A[c]; A[c] = A[p]; A[p] = t; double tb = b[c]; b[c] = b[p]; b[p] = tb;
            for (int r = c + 1; r < n; r++) { double f = A[r][c] / A[c][c]; for (int k = c; k < n; k++) A[r][k] -= f * A[c][k]; b[r] -= f * b[c]; } }
        double[] x = new double[n]; for (int i = n - 1; i >= 0; i--) { double s = b[i]; for (int k = i + 1; k < n; k++) s -= A[i][k] * x[k]; x[i] = s / A[i][i]; } return x;
    }
}
