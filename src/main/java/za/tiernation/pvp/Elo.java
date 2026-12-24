package za.tiernation.pvp;

import java.util.List;

/** Rating maths. No Bukkit here, so it can be tested on its own. */
public final class Elo {
    public static final int START = 1000, FLOOR = 100, PLACEMENTS = 10; // PvPHQ: 10 placement matches before your rank shows
    /** The tested tiers on the website. It has no mid tiers. */
    public static final List<String> TIERS = List.of("HT1", "LT1", "HT2", "LT2", "HT3", "LT3", "HT4", "LT4", "HT5", "LT5");
    private static final int[] SEED = {1850, 1730, 1670, 1550, 1490, 1370, 1310, 1190, 1130, 1010};
    /** In-game ranks from worst to best. Each is STEP Elo wide; LT5 is everything below MT5. */
    public static final List<String> RANKS = List.of("LT5", "MT5", "HT5", "LT4", "MT4", "HT4", "LT3", "MT3", "HT3", "LT2", "MT2", "HT2", "LT1", "MT1", "HT1");
    private static final int MT5 = 1040, STEP = 60;
    private Elo() {}

    /** Starting rating for a player with this website tier (null = unranked). */
    public static int seed(String tier) { int i = tier == null ? -1 : TIERS.indexOf(tier); return i < 0 ? START : SEED[i]; }

    public static double expected(int mine, int theirs) { return 1 / (1 + Math.pow(10, (theirs - mine) / 400.0)); }

    /** Rating after a match. A win always gains and a loss always costs at least 1. */
    public static int after(int mine, int theirs, boolean won, int played) {
        int k = played < PLACEMENTS ? 48 : 24;
        long change = Math.round(k * ((won ? 1 : 0) - expected(mine, theirs)));
        if (won) change = Math.max(1, change); else change = Math.min(-1, change);
        return (int) Math.max(FLOOR, mine + change);
    }

    /** Lowest Elo of a rank. */
    public static int floor(String rank) { int i = RANKS.indexOf(rank); return i <= 0 ? 0 : MT5 + (i - 1) * STEP; }
    /** The next rank up, or null at HT1. */
    public static String next(String rank) { int i = RANKS.indexOf(rank); return i < 0 || i >= RANKS.size() - 1 ? null : RANKS.get(i + 1); }
    /** PvPHQ's "TR": how far into its rank a rating is (0 at the bottom of the rank). */
    public static int tr(int elo) { return Math.max(0, elo - floor(rank(elo))); }
    /** In-game rank for a rating. It is earned in ranked matches and never changes the tested tier on the website. */
    public static String rank(int elo) { return RANKS.get(elo < MT5 ? 0 : Math.min(RANKS.size() - 1, 1 + (elo - MT5) / STEP)); }
}
