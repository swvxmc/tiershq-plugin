package za.tiernation.pvp;

/**
 * Original TierNation arenas, described as a pure function from a local position to a block name.
 * Local (0, 0, 0) is the middle of the arena floor; players stand at y = 1. Nothing here touches Bukkit,
 * so the shapes can be tested and previewed without a server.
 */
public final class ArenaShape {
    public enum Theme {
        COLOSSEUM("Sunfall Colosseum"), FROST("Frosthold"), FORGE("Ember Forge"), GROVE("Verdant Ruins"), SKY("Skybreak Citadel"),
        DOJO("Training Dojo"), LOBBY("Lobby");
        public final String title;
        Theme(String title) { this.title = title; }
        public static final int RANKED_COUNT = 5;
    }

    /** Playable radius of the big arenas (118 blocks across). */
    public static final int RADIUS = 58;
    public static final int SMALL_RADIUS = 24;
    /** The fighting floor inside this radius is completely flat. */
    public static final int FLAT = 36;
    /** Drop rooms hang here: x = +/- POD_X, floor at y = POD_Y. */
    public static final int POD_X = 24, POD_Y = 32, POD_HALF = 3;
    public static final int MIN_Y = -26, MAX_Y = 70;

    private ArenaShape() {}

    /** True for the glass floor of a drop room: the blocks that vanish when the fight starts. */
    public static boolean isDropFloor(int x, int y, int z) {
        return y == POD_Y && Math.abs(Math.abs(x) - POD_X) < POD_HALF && Math.abs(z) < POD_HALF;
    }

    public static int radius(Theme t) { return t == Theme.DOJO || t == Theme.LOBBY ? SMALL_RADIUS : RADIUS; }

    /** Block name at a local position, or null for air. */
    public static String block(Theme t, int x, int y, int z) {
        if (y < MIN_Y || y > MAX_Y) return null;
        int r = radius(t);
        double d = Math.sqrt((double) x * x + (double) z * z);
        if (d > r + 3) return null;
        if (t.ordinal() < Theme.RANKED_COUNT) {
            String pod = pod(t, x, y, z);
            if (pod != null) return pod;
        }
        String s = switch (t) {
            case COLOSSEUM -> colosseum(x, y, z, d);
            case FROST -> frost(x, y, z, d);
            case FORGE -> forge(x, y, z, d);
            case GROVE -> grove(x, y, z, d);
            case SKY -> sky(x, y, z, d);
            case DOJO, LOBBY -> dojo(t, x, y, z, d);
        };
        // An invisible wall keeps pearls, wind charges and elytra inside.
        if (s == null && y > 0 && d > r + 1) return "BARRIER";
        return s;
    }

    /* ---------- drop rooms ---------- */
    private static String pod(Theme t, int x, int y, int z) {
        int px = Math.abs(x) - POD_X, ax = Math.abs(px), az = Math.abs(z), dy = y - POD_Y;
        boolean red = x < 0;
        String[] p = switch (t) {
            case COLOSSEUM -> new String[]{"CUT_SANDSTONE", "SMOOTH_SANDSTONE"};
            case FROST -> new String[]{"PACKED_ICE", "SNOW_BLOCK"};
            case FORGE -> new String[]{"POLISHED_BLACKSTONE_BRICKS", "GILDED_BLACKSTONE"};
            case GROVE -> new String[]{"MOSSY_STONE_BRICKS", "OAK_LOG"};
            default -> new String[]{"QUARTZ_BRICKS", "DARK_PRISMARINE"};
        };
        // Four chains hold the room up from a ring above it.
        if (dy >= 7 && dy <= 14 && ax == POD_HALF && az == POD_HALF) return "IRON_BARS";
        if (dy == 15 && Math.max(ax, az) <= 4 && Math.max(ax, az) >= 3) return p[1];
        if (ax > POD_HALF || az > POD_HALF || dy < 0 || dy > 6) {
            // A point under each corner so the room does not look like a plain box from below.
            if (dy < 0 && dy >= -3 && ax == POD_HALF && az == POD_HALF) return p[1];
            return dy == 6 && ax <= 4 && az <= 4 ? p[0] : null;
        }
        boolean wall = ax == POD_HALF || az == POD_HALF, corner = ax == POD_HALF && az == POD_HALF;
        if (dy == 0) return wall ? p[0] : red ? "RED_STAINED_GLASS" : "BLUE_STAINED_GLASS";
        if (dy == 6) return ax == 0 && az == 0 ? "SEA_LANTERN" : p[0];
        if (corner) return p[1];
        if (wall) return dy == 1 ? p[0] : dy == 5 ? p[0] : "GLASS";
        return null;
    }

    /* ---------- themes ---------- */
    private static String colosseum(int x, int y, int z, double d) {
        double a = angle(x, z);
        if (y < -4) return null;
        if (y < 0) return d <= RADIUS + 1 ? "SANDSTONE" : null;
        if (d <= 41) {
            if (y == 0) {
                if (d < 3) return "GOLD_BLOCK";
                if (d < 5 || (d > 17 && d < 18.6) || (d > 34 && d < 35.6)) return "RED_TERRACOTTA";
                if (d < 34 && star(a, 8, d, 17)) return "ORANGE_TERRACOTTA";
                return noise(x, z, 9, 1) > 0.55 ? "SMOOTH_SANDSTONE" : "CUT_SANDSTONE";
            }
            // Free-standing columns close to the stands.
            if (d > 36.5) { double[] c = spoke(x, z, 20, 38.5); if (c[0] < 1.6) return y < 9 ? "QUARTZ_PILLAR" : y == 9 ? "CHISELED_SANDSTONE" : y == 10 ? "GOLD_BLOCK" : null; }
            return null;
        }
        // A plain wall, then stepped stands.
        int step = d < 42.5 ? 4 : 4 + (int) ((d - 42.5) / 1.5);
        if (d <= 55) {
            if (y < step) return y == step - 1 ? ((step & 1) == 0 ? "SMOOTH_SANDSTONE" : "SMOOTH_RED_SANDSTONE") : "SANDSTONE";
            if (y == step && Math.floorMod((int) Math.floor(a * 32 / (2 * Math.PI)), 8) == 0) return "RED_WOOL";
            return null;
        }
        // Outer wall with two rows of arches.
        if (d <= RADIUS + 1 && y <= 27) {
            double seg = Math.abs(frac(a * 28 / (2 * Math.PI)) - 0.5) * 2;
            int band = y >= 14 && y <= 25 ? y - 14 : -1;
            if (band >= 0 && seg < 0.55 && band < 8 - seg * 5) return null;
            if (y == 27) return seg < 0.5 ? "CHISELED_SANDSTONE" : null;
            return y % 13 == 0 ? "RED_SANDSTONE" : seg > 0.85 ? "QUARTZ_PILLAR" : "CUT_SANDSTONE";
        }
        return null;
    }

    private static String frost(int x, int y, int z, double d) {
        int h = hill(x, z, d, 13, 2);
        if (y < -5) return null;
        if (y < h - 2) return d <= RADIUS + 1 ? "STONE" : null;
        if (y < h) return "DIRT";
        if (y == h) {
            if (d < FLAT) {
                if (d < 4) return "LIGHT_BLUE_CONCRETE";
                if (Math.abs(d - 20) < 0.8) return "CYAN_CONCRETE";
                double v = noise(x, z, 11, 3);
                if (Math.abs(v - 0.5) < 0.035) return "LIGHT_BLUE_CONCRETE_POWDER";
                return v > 0.72 ? "WHITE_CONCRETE" : "SNOW_BLOCK";
            }
            return noise(x, z, 6, 4) > 0.7 ? "STONE" : "SNOW_BLOCK";
        }
        // Leaning ice spikes on the slopes.
        for (int i = 0; i < 14; i++) {
            double a = i * Math.PI * 2 / 14 + hash(i, 5) * 0.3, rr = 43 + hash(i, 6) * 11, height = 12 + hash(i, 7) * 20;
            double top = y / height;
            if (top >= 1) continue;
            double cx = Math.cos(a) * (rr - top * 4), cz = Math.sin(a) * (rr - top * 4);
            double w = (1 - top) * (2.2 + hash(i, 8) * 1.8);
            double q = Math.hypot(x - cx, z - cz);
            if (q < w) return q < w * 0.5 ? "BLUE_ICE" : "PACKED_ICE";
        }
        return null;
    }

    private static String forge(int x, int y, int z, double d) {
        if (y < -5) return null;
        double a = angle(x, z);
        int h = d < 46 ? hill(x, z, Math.min(d, 46), 3, 9) : 0;
        if (d >= 46 && d < 52) { // glowing moat under glass: bright, but nobody can burn in it
            if (y < -2) return "BLACKSTONE";
            if (y < 0) return "LAVA";
            if (y == 0) return "ORANGE_STAINED_GLASS";
            double[] c = spoke(x, z, 12, 49);
            return c[0] < 2.3 && y < 30 - c[0] * 2 ? (y % 6 == 0 ? "GILDED_BLACKSTONE" : "POLISHED_BASALT") : null;
        }
        if (d >= 52) {
            if (d > RADIUS + 1) return null;
            int top = 20 + (int) (noise(x, z, 5, 11) * 10);
            if (y < top) {
                double lav = Math.abs(frac(a * 9 / (2 * Math.PI)) - 0.5);
                if (lav < 0.05 && y > 0 && d < 53.5) return "SHROOMLIGHT";
                return noise(x + y * 3, z - y * 2, 4, 12) > 0.6 ? "BASALT" : "BLACKSTONE";
            }
            return null;
        }
        if (y < h) return "BLACKSTONE";
        if (y == h) {
            if (d < 5) return d < 2.5 ? "SHROOMLIGHT" : "GILDED_BLACKSTONE";
            if (d < FLAT) {
                if (Math.abs(d - 14) < 0.7 || Math.abs(d - 30) < 0.7) return "POLISHED_BLACKSTONE";
                double v = noise(x, z, 9, 13);
                if (Math.abs(v - 0.5) < 0.022) return "CRYING_OBSIDIAN";
                return v > 0.6 ? "CRACKED_POLISHED_BLACKSTONE_BRICKS" : v < 0.3 ? "DEEPSLATE_TILES" : "POLISHED_BLACKSTONE_BRICKS";
            }
            return "BLACKSTONE";
        }
        return null;
    }

    private static String grove(int x, int y, int z, double d) {
        if (y < -5) return null;
        int h = hill(x, z, d, 9, 21);
        if (y < h - 3) return d <= RADIUS + 1 ? "STONE" : null;
        if (y < h) return "DIRT";
        if (y == h) {
            if (d > RADIUS + 1) return null;
            if (d < 6) return d < 3 ? "MOSSY_COBBLESTONE" : "MOSSY_STONE_BRICKS";
            if (d < FLAT) {
                double v = noise(x, z, 10, 22);
                boolean road = Math.abs(z) < 2.5 + noise(x, z, 5, 23) || Math.abs(d - 22) < 1.2;
                if (road) return hash(x * 31 + z, 24) > 0.45 ? "STONE_BRICKS" : "MOSSY_STONE_BRICKS";
                return v > 0.63 ? "MOSS_BLOCK" : "GRASS_BLOCK";
            }
            return "GRASS_BLOCK";
        }
        // Broken columns in a ring.
        double[] c = spoke(x, z, 16, 40);
        if (c[0] < 1.6) {
            int top = 4 + (int) (hash((int) c[1], 25) * 11) + hill(x, z, d, 9, 21);
            if (y < top) return hash(y * 7 + x * 3 + z, 26) > 0.5 ? "STONE_BRICKS" : "MOSSY_STONE_BRICKS";
        }
        // Big rounded trees on the hills.
        for (int i = 0; i < 11; i++) {
            double a = i * Math.PI * 2 / 11 + 0.2 + hash(i, 27) * 0.25, rr = 48 + hash(i, 28) * 5;
            int tx = (int) Math.round(Math.cos(a) * rr), tz = (int) Math.round(Math.sin(a) * rr);
            int base = hill(tx, tz, Math.hypot(tx, tz), 9, 21), th = 9 + (int) (hash(i, 29) * 6);
            double q = Math.hypot(x - tx, z - tz);
            if (q < 1.3 && y <= base + th) return "OAK_LOG";
            double ly = (y - base - th) / 0.8, ball = Math.sqrt(q * q + ly * ly);
            if (ball < 5.2 + hash(x * 13 + y * 7 + z * 5, 30) * 0.9) return hash(i, 31) > 0.7 ? "FLOWERING_AZALEA_LEAVES" : "OAK_LEAVES";
        }
        return null;
    }

    private static String sky(int x, int y, int z, double d) {
        double a = angle(x, z);
        if (y < 0) { // the underside of a floating island
            double depth = (1 - d / (RADIUS + 2)) * 22 + noise(x, z, 6, 41) * 5;
            return d <= RADIUS + 1 && -y < depth ? (-y < 3 ? "CALCITE" : noise(x, z + y, 5, 42) > 0.6 ? "ANDESITE" : "STONE") : null;
        }
        if (y == 0) {
            if (d > RADIUS + 1) return null;
            if (d < 3.5) return "SEA_LANTERN";
            if (Math.abs(d - 12) < 0.8 || Math.abs(d - 33) < 0.8) return "GOLD_BLOCK";
            if (d < 33 && star(a, 6, d, 22)) return "DARK_PRISMARINE";
            if (d < 40) return ((x >> 1) + (z >> 1) & 1) == 0 ? "SMOOTH_QUARTZ" : "QUARTZ_BRICKS";
            return "PRISMARINE_BRICKS";
        }
        // Two rings of pillars joined by a floating ring, and a low parapet at the edge.
        double[] c = spoke(x, z, 12, 45);
        if (c[0] < 2.2 && y <= 18) return y == 18 || y == 1 ? "GOLD_BLOCK" : "QUARTZ_PILLAR";
        if (Math.abs(d - 45) < 2 && (y == 19 || y == 20)) return y == 20 ? "PRISMARINE_BRICKS" : "SMOOTH_QUARTZ";
        double[] tall = spoke(x, z, 6, 54);
        if (tall[0] < 3) { double top = 34 - tall[0] * 4; if (y < top) return y % 8 == 0 ? "DARK_PRISMARINE" : "QUARTZ_BRICKS"; }
        if (d > RADIUS - 1 && d <= RADIUS + 1 && y <= 3) return y == 3 && Math.floorMod((int) Math.floor(a * 60 / Math.PI), 2) == 0 ? null : "QUARTZ_BRICKS";
        return null;
    }

    private static String dojo(Theme t, int x, int y, int z, double d) {
        int m = Math.max(Math.abs(x), Math.abs(z));
        boolean lobby = t == Theme.LOBBY;
        if (d > SMALL_RADIUS + 1 || y < -2) return null;
        if (y < 0) return "STONE_BRICKS";
        if (y == 0) {
            if (d < 2) return lobby ? "GOLD_BLOCK" : "RED_CONCRETE";
            if (Math.abs(d - 9) < 0.7) return lobby ? "GOLD_BLOCK" : "RED_CONCRETE";
            if (d > 21) return "DARK_OAK_PLANKS";
            return lobby ? ((x + z & 1) == 0 ? "POLISHED_DEEPSLATE" : "DEEPSLATE_TILES") : ((x >> 1) + (z >> 1) & 1) == 0 ? "BIRCH_PLANKS" : "STRIPPED_BIRCH_WOOD";
        }
        if (d >= 22.5 && y <= 8) {
            double seg = Math.abs(frac(angle(x, z) * 16 / (2 * Math.PI)) - 0.5) * 2;
            if (y == 1 || y == 8 || seg > 0.75) return "DARK_OAK_LOG";
            return y == 5 && seg < 0.12 ? "SEA_LANTERN" : "WHITE_CONCRETE";
        }
        return null;
    }

    /* ---------- maths ---------- */
    /** Flat in the middle, then slopes that climb towards the edge. */
    static int hill(int x, int z, double d, int height, int seed) {
        if (d <= FLAT) return 0;
        double k = (d - FLAT) / (RADIUS - FLAT);
        return (int) (k * k * height + k * noise(x, z, 9, seed) * 4);
    }
    private static double angle(int x, int z) { double a = Math.atan2(z, x); return a < 0 ? a + Math.PI * 2 : a; }
    private static double frac(double v) { return v - Math.floor(v); }
    private static boolean star(double a, int points, double d, double inner) {
        double t = Math.abs(frac(a * points / (2 * Math.PI)) - 0.5) * 2; // 0 at the tip line, 1 between tips
        return d < inner * (1 - t) + 6 * t;
    }
    /** Distance to, and index of, the nearest of n points spread on a circle. */
    private static double[] spoke(int x, int z, int n, double radius) {
        long i = Math.round(angle(x, z) * n / (2 * Math.PI));
        double a = i * 2 * Math.PI / n;
        return new double[]{Math.hypot(x - Math.cos(a) * radius, z - Math.sin(a) * radius), Math.floorMod(i, n)};
    }
    static double hash(int n, int seed) {
        int h = n * 374761393 + seed * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0x7fffffff) / (double) 0x7fffffff;
    }
    private static double lattice(int x, int z, int seed) { return hash(x * 92837111 ^ z * 689287499, seed); }
    static double noise(int x, int z, int scale, int seed) {
        double fx = (double) x / scale, fz = (double) z / scale;
        int ix = (int) Math.floor(fx), iz = (int) Math.floor(fz);
        double u = fx - ix, v = fz - iz;
        u = u * u * (3 - 2 * u); v = v * v * (3 - 2 * v);
        double top = lattice(ix, iz, seed) * (1 - u) + lattice(ix + 1, iz, seed) * u;
        double bottom = lattice(ix, iz + 1, seed) * (1 - u) + lattice(ix + 1, iz + 1, seed) * u;
        return top * (1 - v) + bottom * v;
    }
}
