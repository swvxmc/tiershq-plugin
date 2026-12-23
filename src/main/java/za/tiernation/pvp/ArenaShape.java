package za.tiernation.pvp;

/**
 * Original TierNation arenas, described as a pure function from a local position to a block name.
 * Local (0, 0, 0) is the middle of the arena floor; players stand at y = 1. Nothing here touches Bukkit,
 * so the shapes can be tested and previewed without a server.
 */
public final class ArenaShape {
    public enum Theme {
        COLOSSEUM("Sunfall Colosseum"), FROST("Frosthold"), FORGE("Ember Forge"), GROVE("Verdant Ruins"), SKY("Skybreak Citadel"), MEADOW("Rolling Meadow"), DOWNS("Windy Downs"),
        DOJO("Training Dojo"), LOBBY("Lobby");
        public final String title;
        Theme(String title) { this.title = title; }
        public static final int RANKED_COUNT = 7;
        /** Open, slightly bumpy grass: where the mace gamemodes are played. */
        public boolean grass() { return this == MEADOW || this == DOWNS; }
    }

    /** Playable radius of the big arenas (about 200 blocks across). */
    public static final int RADIUS = 99;
    public static final int LOBBY_RADIUS = 44;
    public static final int SMALL_RADIUS = 24;
    /** The fighting floor inside this radius is completely flat. */
    public static final int FLAT = 48;
    /** Drop rooms hang here: x = +/- POD_X, floor at y = POD_Y. */
    public static final int POD_X = 32, POD_Y = 36, POD_HALF = 3;
    public static final int MIN_Y = -30, MAX_Y = 76;

    private ArenaShape() {}

    /** True for the glass floor of a drop room: the blocks that vanish when the fight starts. */
    public static boolean isDropFloor(int x, int y, int z) {
        return y == POD_Y && Math.abs(Math.abs(x) - POD_X) < POD_HALF && Math.abs(z) < POD_HALF;
    }

    public static int radius(Theme t) { return t == Theme.DOJO ? SMALL_RADIUS : t == Theme.LOBBY ? LOBBY_RADIUS : RADIUS; }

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
            case MEADOW -> meadow(x, y, z, d, 81);
            case DOWNS -> meadow(x, y, z, d, 181);
            case DOJO -> dojo(x, y, z, d);
            case LOBBY -> lobby(x, y, z, d);
        };
        // An invisible wall keeps pearls, wind charges and elytra inside.
        if (s == null && y > 0 && d > (t == Theme.LOBBY ? r : r + 1)) return "BARRIER";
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
            case GROVE, MEADOW, DOWNS -> new String[]{"MOSSY_STONE_BRICKS", "OAK_LOG"};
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
    /** Things standing in the field between the flat middle and the edge: x, z, size, random. Fixed for each theme. */
    private static double[][] scatter(int count, double from, double to, double gap, int seed) {
        java.util.List<double[]> out = new java.util.ArrayList<>();
        for (int i = 0; i < count * 30 && out.size() < count; i++) {
            double a = hash(i, seed) * Math.PI * 2, r = from + hash(i, seed + 1) * (to - from), x = Math.cos(a) * r, z = Math.sin(a) * r;
            boolean free = true; for (double[] o : out) if (Math.hypot(o[0] - x, o[1] - z) < gap) { free = false; break; }
            if (free) out.add(new double[]{Math.rint(x), Math.rint(z), hash(i, seed + 2), hash(i, seed + 3)});
        }
        return out.toArray(double[][]::new);
    }
    private static final double[][] SPIKES = scatter(46, 56, 95, 9, 105), ICE_ROCKS = scatter(20, 51, 82, 12, 205), VENTS = scatter(26, 53, 84, 11, 305), TREES = scatter(44, 60, 94, 10, 405), RUINS = scatter(16, 53, 84, 15, 505);

    private static String colosseum(int x, int y, int z, double d) {
        double a = angle(x, z);
        if (y < -5) return null;
        if (y < 0) return d <= RADIUS + 1 ? "SANDSTONE" : null;
        if (d <= 76) {
            if (y == 0) {
                if (d < 4) return "GOLD_BLOCK";
                if (d < 6 || band(d, 24) || band(d, 47) || band(d, 70)) return "RED_TERRACOTTA";
                if (d < 47 && star(a, 8, d, 23)) return "ORANGE_TERRACOTTA";
                if (d > 48 && d < 69 && Math.abs(frac(a * 24 / (2 * Math.PI)) - 0.5) < 0.05) return "RED_SANDSTONE";
                return noise(x, z, 9, 1) > 0.55 ? "SMOOTH_SANDSTONE" : "CUT_SANDSTONE";
            }
            // Ruined arcs for cover, and an outer ring of columns.
            if (d > 56 && d < 58.4) { double seg = frac(a * 10 / (2 * Math.PI)); int top = 2 + (int) (hash((int) (a * 10 / (2 * Math.PI)), 61) * 4 + noise(x, z, 4, 62) * 3); if (seg > 0.3 && seg < 0.72 && y <= top) return hash(x * 7 + y * 3 + z, 63) > 0.75 ? "CHISELED_SANDSTONE" : "CUT_SANDSTONE"; }
            double[] c = spoke(x, z, 32, 72);
            if (c[0] < 1.7) return y < 12 ? "QUARTZ_PILLAR" : y == 12 ? "CHISELED_SANDSTONE" : y == 13 ? "GOLD_BLOCK" : null;
            return null;
        }
        int step = d < 78 ? 5 : 5 + (int) ((d - 78) / 1.5);
        if (d <= 95) {
            if (y < step) return y == step - 1 ? ((step & 1) == 0 ? "SMOOTH_SANDSTONE" : "SMOOTH_RED_SANDSTONE") : "SANDSTONE";
            if (y == step && Math.floorMod((int) Math.floor(a * 64 / (2 * Math.PI)), 8) == 0) return "RED_WOOL";
            return null;
        }
        if (d <= RADIUS + 1 && y <= 36) {
            double seg = Math.abs(frac(a * 48 / (2 * Math.PI)) - 0.5) * 2;
            int arch = y >= 21 && y <= 33 ? y - 21 : -1;
            if (arch >= 0 && seg < 0.55 && arch < 9 - seg * 5) return null;
            if (y == 36) return seg < 0.5 ? "CHISELED_SANDSTONE" : null;
            return y == 20 || y == 35 ? "RED_SANDSTONE" : seg > 0.85 ? "QUARTZ_PILLAR" : "CUT_SANDSTONE";
        }
        return null;
    }

    private static String frost(int x, int y, int z, double d) {
        int h = hill(x, z, d, 17, 2);
        if (y < -5) return null;
        if (y < h - 2) return d <= RADIUS + 1 ? "STONE" : null;
        if (y < h) return d <= RADIUS + 1 ? "DIRT" : null;
        if (y == h) {
            if (d > RADIUS + 1) return null;
            if (d < 5) return "LIGHT_BLUE_CONCRETE";
            if (band(d, 26) || band(d, 46)) return "CYAN_CONCRETE";
            double v = noise(x, z, 13, 3);
            if (d < 80 && Math.abs(v - 0.5) < 0.03) return "LIGHT_BLUE_CONCRETE";
            return d > 70 && noise(x, z, 7, 4) > 0.68 ? "STONE" : v > 0.72 ? "WHITE_CONCRETE" : "SNOW_BLOCK";
        }
        if (d < FLAT) return null;
        for (double[] p : SPIKES) {
            if (Math.abs(x - p[0]) > 8 || Math.abs(z - p[1]) > 8) continue;
            double height = 10 + p[2] * 26, top = y / height; if (top >= 1) continue;
            double lean = 4 * top, r = Math.hypot(p[0], p[1]), q = Math.hypot(x - p[0] * (1 - lean / r), z - p[1] * (1 - lean / r)), w = (1 - top) * (2.2 + p[3] * 2.2);
            if (q < w) return q < w * 0.5 ? "BLUE_ICE" : "PACKED_ICE";
        }
        for (double[] p : ICE_ROCKS) { double r = 2 + p[2] * 2.6, q = Math.sqrt(sq(x - p[0]) + sq((y - h) * 1.5) + sq(z - p[1])); if (q < r + noise(x + y, z, 2, 66) - 0.4) return p[3] > 0.5 ? "SNOW_BLOCK" : "STONE"; }
        return null;
    }

    private static String forge(int x, int y, int z, double d) {
        if (y < -5 || d > RADIUS + 1) return null;
        double a = angle(x, z);
        if (d >= 86 && d < 93) { // glowing moat under glass: bright, but nobody can burn in it
            if (y < -2) return "BLACKSTONE";
            if (y < 0) return "LAVA";
            if (y == 0) return "ORANGE_STAINED_GLASS";
            double[] c = spoke(x, z, 22, 89.5);
            return c[0] < 2.6 && y < 38 - c[0] * 2 ? (y % 6 == 0 ? "GILDED_BLACKSTONE" : "POLISHED_BASALT") : null;
        }
        if (d >= 93) {
            int top = 24 + (int) (noise(x, z, 6, 11) * 14);
            if (y >= top) return null;
            if (Math.abs(frac(a * 15 / (2 * Math.PI)) - 0.5) < 0.045 && y > 0 && d < 94.5) return "SHROOMLIGHT";
            return noise(x + y * 3, z - y * 2, 4, 12) > 0.6 ? "BASALT" : "BLACKSTONE";
        }
        int h = d < 80 ? roll(x, z, d, 9) : (int) (roll(x, z, 80, 9) * (86 - d) / 6);
        if (y < h) return "BLACKSTONE";
        if (y == h) {
            if (d < 6) return d < 3 ? "SHROOMLIGHT" : "GILDED_BLACKSTONE";
            if (band(d, 18) || band(d, 38)) return "POLISHED_BLACKSTONE";
            double v = noise(x, z, 11, 13);
            if (Math.abs(v - 0.5) < 0.02) return "CRYING_OBSIDIAN";
            if (d > FLAT) return v > 0.6 ? "BASALT" : v < 0.3 ? "DEEPSLATE_TILES" : "BLACKSTONE";
            return v > 0.6 ? "CRACKED_POLISHED_BLACKSTONE_BRICKS" : v < 0.3 ? "DEEPSLATE_TILES" : "POLISHED_BLACKSTONE_BRICKS";
        }
        if (d < FLAT) return null;
        for (double[] p : VENTS) { // basalt crags with a glowing core
            double q = Math.hypot(x - p[0], z - p[1]); if (q > 5) continue;
            double w = 1.8 + p[2] * 2.4, top = h + 3 + p[3] * 9 - q * 1.6;
            if (q < w && y < top) return q < 0.8 ? "SHROOMLIGHT" : hash(x * 5 + z * 9 + y / 3, 67) > 0.5 ? "BASALT" : "POLISHED_BASALT";
        }
        return null;
    }

    private static String grove(int x, int y, int z, double d) {
        if (y < -5) return null;
        int h = hill(x, z, d, 13, 21);
        if (y < h - 3) return d <= RADIUS + 1 ? "STONE" : null;
        if (y < h) return d <= RADIUS + 1 ? "DIRT" : null;
        if (y == h) {
            if (d > RADIUS + 1) return null;
            if (d < 7) return d < 3 ? "MOSSY_COBBLESTONE" : "MOSSY_STONE_BRICKS";
            boolean road = d < 80 && (Math.abs(z) < 2.5 + noise(x, z, 5, 23) || Math.abs(x) < 2 + noise(x, z, 5, 24)) || Math.abs(d - 26) < 1.3 || Math.abs(d - 50) < 1.3;
            if (road) return hash(x * 31 + z, 24) > 0.45 ? "STONE_BRICKS" : "MOSSY_STONE_BRICKS";
            return noise(x, z, 12, 22) > 0.63 ? "MOSS_BLOCK" : "GRASS_BLOCK";
        }
        if (d < FLAT) return null;
        double[] c = spoke(x, z, 24, 54);
        if (c[0] < 1.7) { int top = h + 3 + (int) (hash((int) c[1], 25) * 12); if (y < top) return hash(y * 7 + x * 3 + z, 26) > 0.5 ? "STONE_BRICKS" : "MOSSY_STONE_BRICKS"; }
        for (double[] p : RUINS) { // corners of old houses
            double dx = x - p[0], dz = z - p[1]; if (Math.abs(dx) > 5 || Math.abs(dz) > 5) continue;
            boolean wall = p[2] > 0.5 ? dx == -4 && Math.abs(dz) <= 4 || dz == 4 && Math.abs(dx) <= 4 : dx == 4 && Math.abs(dz) <= 4 || dz == -4 && Math.abs(dx) <= 4;
            if (wall && y - h <= 1 + (int) (noise((int) (x + p[0]), z, 3, 68) * 5) && !(y - h <= 2 && (dx == 0 || dz == 0))) return hash(x * 3 + y * 11 + z * 5, 69) > 0.55 ? "MOSSY_COBBLESTONE" : "STONE_BRICKS";
        }
        for (double[] p : TREES) {
            double q = Math.hypot(x - p[0], z - p[1]); if (q > 7) continue;
            int tx = (int) p[0], tz = (int) p[1], base = hill(tx, tz, Math.hypot(tx, tz), 13, 21), th = 9 + (int) (p[2] * 7);
            if (q < 1.3 && y <= base + th) return "OAK_LOG";
            double ly = (y - base - th) / 0.8, ball = Math.sqrt(q * q + ly * ly);
            if (ball < 5.2 + hash(x * 13 + y * 7 + z * 5, 30) * 0.9) return p[3] > 0.75 ? "FLOWERING_AZALEA_LEAVES" : "OAK_LEAVES";
        }
        return null;
    }

    /** Small bumps everywhere, one block at a time, with hills only at the very edge. */
    private static int bumps(int x, int z, double d, int seed) {
        double k = Math.max(0, (d - 82) / (RADIUS - 82));
        return (int) (noise(x, z, 11, seed) * 2.6 + noise(x, z, 5, seed + 1) * 1.5) + (int) (k * k * 12 + k * noise(x, z, 6, seed + 2) * 4);
    }
    private static String meadow(int x, int y, int z, double d, int seed) {
        if (y < -5 || d > RADIUS + 1) return null;
        int h = bumps(x, z, d, seed);
        if (y < h - 3) return "STONE"; if (y < h) return "DIRT";
        if (y == h) return seed > 100 && noise(x, z, 15, seed + 3) > 0.66 ? "MOSS_BLOCK" : "GRASS_BLOCK";
        if (y == h + 1) { double r = hash(x * 7919 ^ z * 104729, seed + 4); return r > 0.90 ? "SHORT_GRASS" : r < 0.012 ? "POPPY" : r < 0.024 ? "DANDELION" : r < 0.034 ? "OXEYE_DAISY" : null; }
        if (d < 84) return null; // nothing to get stuck on where people fight
        for (double[] p : TREES) {
            if (Math.hypot(p[0], p[1]) < 86) continue;
            double q = Math.hypot(x - p[0], z - p[1]); if (q > 6) continue;
            int tx = (int) p[0], tz = (int) p[1], top = bumps(tx, tz, Math.hypot(tx, tz), seed) + 7 + (int) (p[2] * 5);
            if (q < 0.8 && y <= top) return "OAK_LOG"; double ly = (y - top) / 0.8;
            if (Math.sqrt(q * q + ly * ly) < 4.2) return "OAK_LEAVES";
        }
        return null;
    }
    /** Height of the ground at a spot, so nobody is ever put inside a bump. */
    public static int ground(Theme t, int x, int z) { for (int y = 25; y > 0; y--) { String b = block(t, x, y, z); if (b != null && !b.endsWith("LEAVES") && !SOFT.contains(b)) return y; } return 0; }
    static final java.util.Set<String> SOFT = java.util.Set.of("SHORT_GRASS", "POPPY", "DANDELION", "OXEYE_DAISY");

    private static String sky(int x, int y, int z, double d) {
        double a = angle(x, z);
        if (y < 0) { // the underside of a floating island, never thinner than five blocks where people fight
            double depth = 5 + (1 - d / (RADIUS + 2)) * 22 + noise(x, z, 6, 41) * 4;
            return d <= RADIUS + 1 && -y < depth ? (-y < 3 ? "CALCITE" : noise(x, z + y, 5, 42) > 0.6 ? "ANDESITE" : "STONE") : null;
        }
        if (y == 0) {
            if (d > RADIUS + 1) return null;
            if (d < 4.5) return "SEA_LANTERN";
            if (band(d, 16) || band(d, 46) || band(d, 74)) return "GOLD_BLOCK";
            if (d < 46 && star(a, 6, d, 30)) return "DARK_PRISMARINE";
            if (d > 47 && d < 74 && Math.abs(frac(a * 12 / (2 * Math.PI)) - 0.5) < 0.06) return "DARK_PRISMARINE";
            return d < 74 ? ((x >> 1) + (z >> 1) & 1) == 0 ? "SMOOTH_QUARTZ" : "QUARTZ_BRICKS" : "PRISMARINE_BRICKS";
        }
        if (d > 58 && d < 60.5) { double seg = frac(a * 12 / (2 * Math.PI)); if (seg > 0.18 && seg < 0.82 && Math.abs(seg - 0.5) > 0.08 && y <= 3) return y == 3 ? "DARK_PRISMARINE" : "QUARTZ_BRICKS"; }
        double[] c = spoke(x, z, 20, 80);
        if (c[0] < 2.4 && y <= 22) return y == 22 || y == 1 ? "GOLD_BLOCK" : "QUARTZ_PILLAR";
        if (Math.abs(d - 80) < 2 && (y == 23 || y == 24)) return y == 24 ? "PRISMARINE_BRICKS" : "SMOOTH_QUARTZ";
        double[] tall = spoke(x, z, 10, 93);
        if (tall[0] < 4) { double top = 46 - tall[0] * 5; if (y < top) return y % 8 == 0 ? "DARK_PRISMARINE" : "QUARTZ_BRICKS"; }
        if (d > RADIUS - 1 && d <= RADIUS + 1 && y <= 3) return y == 3 && Math.floorMod((int) Math.floor(a * 100 / Math.PI), 2) == 0 ? null : "QUARTZ_BRICKS";
        return null;
    }

    private static String dojo(int x, int y, int z, double d) {
        if (d > SMALL_RADIUS + 1 || y < -2) return null;
        if (y < 0) return "STONE_BRICKS";
        if (y == 0) {
            if (d < 2 || Math.abs(d - 9) < 0.7) return "RED_CONCRETE";
            return d > 21 ? "DARK_OAK_PLANKS" : ((x >> 1) + (z >> 1) & 1) == 0 ? "BIRCH_PLANKS" : "STRIPPED_BIRCH_WOOD";
        }
        if (d >= 22.5 && y <= 8) {
            double seg = Math.abs(frac(angle(x, z) * 16 / (2 * Math.PI)) - 0.5) * 2;
            if (y == 1 || y == 8 || seg > 0.75) return "DARK_OAK_LOG";
            return y == 5 && seg < 0.12 ? "SEA_LANTERN" : "WHITE_CONCRETE";
        }
        return null;
    }

    /* ---------- the lobby: a citadel court on a floating island ---------- */
    /** Where the two menu portals stand (their middle), left and right of the great sword as you walk in. */
    public static final int PORTAL_X = 17, PORTAL_Z = 9;
    private static String lobby(int x, int y, int z, double d) {
        int ax = Math.abs(x), az = Math.abs(z); double a = angle(x, z);
        if (y < 0) { double depth = 4 + (1 - d / (LOBBY_RADIUS + 1)) * 24 + noise(x, z, 5, 71) * 5; return d <= LOBBY_RADIUS && -y < depth ? -y < 3 ? "DIRT" : noise(x + y, z, 4, 72) > 0.62 ? "MOSSY_COBBLESTONE" : "STONE" : null; }
        if (d > LOBBY_RADIUS) return null;
        boolean path = ax <= 2 && d > 9 && d < 40 || az <= 2 && d > 9 && d < 40;
        if (y == 0) {
            if (d < 9.4) return d > 8.4 ? "CHISELED_POLISHED_BLACKSTONE" : d > 5 ? "PRISMARINE_BRICKS" : "POLISHED_BLACKSTONE_BRICKS";
            if (path) return ax == 2 || az == 2 && ax > 2 ? "POLISHED_BLACKSTONE" : "SMOOTH_QUARTZ";
            if (band(d, 14) || band(d, 28)) return "GOLD_BLOCK";
            if (d < 28) return star(a, 8, d, 22) && d > 14 ? "LIGHT_BLUE_CONCRETE" : ((x + z) & 1) == 0 ? "POLISHED_DEEPSLATE" : "DEEPSLATE_TILES";
            if (d < 36) return noise(x, z, 4, 73) > 0.6 ? "MOSS_BLOCK" : "GRASS_BLOCK"; // gardens between the paths
            return d < 41 ? "STONE_BRICKS" : "POLISHED_DEEPSLATE";
        }
        // Fountain: a raised basin around the pedestal of the great sword.
        if (d > 8.4 && d < 9.4 && y == 1) return "POLISHED_BLACKSTONE_BRICKS";
        if (d <= 8.4 && d > 4.6 && y == 1) return "WATER";
        if (d <= 4.6 && y <= 2) return y == 2 && d > 3.6 ? "GILDED_BLACKSTONE" : "POLISHED_BLACKSTONE_BRICKS";
        if (d <= 3 && y == 3) return "OBSIDIAN";
        String sword = greatSword(x, y, z); if (sword != null) return sword;
        // Two portals: ranked on one side, training on the other.
        if (az >= PORTAL_Z - 1 && z >= PORTAL_Z - 1 && z <= PORTAL_Z + 1) {
            int px = ax - PORTAL_X, w = Math.abs(px);
            if (w <= 4 && y <= 9) {
                boolean frame = w >= 3 && y <= 8 || y >= 7 && w + (y - 7) * 1.5 <= 5; boolean inside = w < 3 && y < 7;
                if (z == PORTAL_Z && inside) return x < 0 ? "RED_STAINED_GLASS" : "LIME_STAINED_GLASS";
                if (frame && !inside) return y == 9 ? "GOLD_BLOCK" : w == 3 && y % 3 == 0 ? "SEA_LANTERN" : x < 0 ? "POLISHED_BLACKSTONE_BRICKS" : "STONE_BRICKS";
            }
        }
        // Garden: lamp posts, flowers and blossom trees.
        if (d > 28.8 && d < 36 && !path && ax > 3 && az > 3) {
            double[] lamp = spoke(x, z, 16, 30);
            if (lamp[0] < 0.6) return y <= 4 ? "DARK_OAK_FENCE" : y == 5 ? "SEA_LANTERN" : null;
            if (y == 1 && hash(x * 91 + z * 37, 74) > 0.72) return hash(x * 17 + z, 75) > 0.5 ? "PINK_TULIP" : hash(x + z * 13, 76) > 0.5 ? "ALLIUM" : "AZURE_BLUET";
        }
        for (int i = 0; i < 4; i++) {
            double ta = Math.PI / 4 + i * Math.PI / 2, tx = Math.rint(Math.cos(ta) * 33), tz = Math.rint(Math.sin(ta) * 33), q = Math.hypot(x - tx, z - tz);
            if (q < 1.1 && y <= 10) return "CHERRY_LOG";
            double ball = Math.sqrt(q * q + sq((y - 11) / 0.62));
            if (ball < 6 + hash(x * 13 + y * 7 + z * 5, 77) * 0.8) return "CHERRY_LEAVES";
        }
        // Colonnade with arches, a walkway on top and a tower at each gate.
        if (d >= 37.5 && d <= 41) {
            double seg = Math.abs(frac(a * 24 / (2 * Math.PI)) - 0.5) * 2; // 1 at a pillar, 0 mid arch
            boolean gate = ax <= 3 || az <= 3;
            if (!gate && y <= 8) { if (seg > 0.72) return y == 1 || y == 8 ? "POLISHED_BLACKSTONE" : "QUARTZ_PILLAR"; if (y >= 6 && y - 6 >= (1 - seg) * 3) return "SMOOTH_QUARTZ"; return null; }
            if (y == 9) return "POLISHED_BLACKSTONE_BRICKS";
            if (y == 10 && (d < 38.3 || d > 40.2)) return seg > 0.4 ? "QUARTZ_BRICKS" : null;
        }
        for (int i = 0; i < 8; i++) {
            double ta = Math.PI / 8 + i * Math.PI / 4, q = Math.hypot(x - Math.cos(ta) * 40, z - Math.sin(ta) * 40);
            if (q < 3.2 && y > 9 && y <= 22) return y % 5 == 0 ? "GOLD_BLOCK" : q > 2 && y % 5 == 2 ? "LIGHT_BLUE_STAINED_GLASS" : "QUARTZ_BRICKS";
            if (y > 22 && q < 4 - (y - 22) * 0.45) return "DARK_PRISMARINE";
        }
        if (d > LOBBY_RADIUS - 1.2 && y <= 2) return y == 1 ? "STONE_BRICKS" : Math.floorMod((int) Math.floor(a * 40 / Math.PI), 2) == 0 ? "STONE_BRICKS" : null;
        return null;
    }
    /** A sword stuck point-down in the pedestal, facing the entrance. */
    private static String greatSword(int x, int y, int z) {
        int ax = Math.abs(x), az = Math.abs(z), h = y - 3;
        if (h < 1 || az > 1) return null;
        if (h <= 16) { int w = h < 3 ? 0 : h < 5 ? 1 : 2; return az == 0 ? ax <= w ? ax == 0 && h > 4 ? "SEA_LANTERN" : ax == w ? "DIAMOND_BLOCK" : "LIGHT_BLUE_CONCRETE" : null : ax == 0 && h > 4 ? "DIAMOND_BLOCK" : null; }
        if (h <= 18) return ax <= 6 - (h - 17) ? ax == 6 || ax == 0 ? "GOLD_BLOCK" : "GILDED_BLACKSTONE" : null;
        if (h <= 24) return ax <= 1 && az + ax <= 1 ? h % 2 == 0 ? "DARK_OAK_LOG" : "RED_WOOL" : null;
        if (h <= 26) return ax <= 1 ? "GOLD_BLOCK" : null;
        return null;
    }

    /* ---------- maths ---------- */
    /** Gentle dunes outside the flat middle: never steeper than a jump. */
    static int roll(int x, int z, double d, int seed) { if (d <= FLAT) return 0; double k = Math.min(1, (d - FLAT) / 14); return (int) (k * noise(x, z, 14, seed) * 6); }
    /** The same dunes, plus slopes that climb towards the edge. */
    static int hill(int x, int z, double d, int height, int seed) { double k = Math.max(0, (d - 74) / (RADIUS - 74)); return roll(x, z, d, seed) + (int) (k * k * height + k * noise(x, z, 6, seed + 50) * 4); }
    private static boolean band(double d, double at) { return Math.abs(d - at) < 0.8; }
    private static double sq(double v) { return v * v; }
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
