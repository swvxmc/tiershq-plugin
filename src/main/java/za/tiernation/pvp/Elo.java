package za.tiernation.pvp;

import java.util.List;

/** Rating maths. No Bukkit here, so it can be tested on its own. */
public final class Elo {
    public static final int START = 1000, FLOOR = 100, PLACEMENTS = 5;
    public static final List<String> TIERS = List.of("HT1", "LT1", "HT2", "LT2", "HT3", "LT3", "HT4", "LT4", "HT5", "LT5");
    private static final int[] SEED = {1900, 1800, 1700, 1600, 1475, 1350, 1225, 1125, 1050, 1000};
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

    /** In-game rank name. On purpose not HT/LT, so it is never confused with a tested tier. */
    public static String rank(int elo) {
        if (elo >= 1750) return "Netherite"; if (elo >= 1550) return "Diamond"; if (elo >= 1350) return "Emerald";
        if (elo >= 1175) return "Gold"; if (elo >= 1000) return "Iron"; return "Copper";
    }
}
