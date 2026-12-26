package za.tiernation.pvp;

import java.util.ArrayList;
import java.util.List;

/**
 * Original TierNation arenas, described as a pure function from a local position to a block name.
 * Local (0, 0, 0) is the middle of the arena floor; players stand at y = 1. Nothing here touches Bukkit,
 * so the shapes can be tested and previewed without a server.
 */
public final class ArenaShape {
    public enum Theme {
        COLOSSEUM("Sunfall Colosseum"), FROST("Frosthold"), FORGE("Ember Forge"), GROVE("Verdant Ruins"), SKY("Skybreak Citadel"), MEADOW("Rolling Meadow"), DOWNS("Windy Downs"), STADIUM("Contour Stadium"), COURT("Sandstone Court"), GARDEN("Blossom Court"), HALL("Deepslate Hall"), ROYAL("Aurora Square"), CASTLE("Castle Court"), HQ("HQ Stadium"), MUSHROOM("Mushroom Arena"), GRASSLAND("Grass Arena"),
        DOJO("Training Dojo"), LOBBY("Lobby");
        public final String title;
        Theme(String title) { this.title = title; }
        public static final int RANKED_COUNT = 16;
        /** The first two sets of arenas cycle through the first 14 maps only (so they never move); the newer maps have their own block. */
        public static final int FIRST_CYCLE = 14;
        /** Open, slightly bumpy grass: where the mace gamemodes are played. */
        public boolean grass() { return this == MEADOW || this == DOWNS || this == STADIUM || this == ROYAL || this == CASTLE || this == HQ || this == MUSHROOM || this == GRASSLAND; }
        /** Small arenas for the sword gamemodes. */
        public boolean sword() { return this == COURT || this == GARDEN || this == HALL; }
        /** Dedicated maps only ever host their own gamemodes: Royal Arena for the mace modes and Crystal, the grass maps for the mace modes,
         *  the small courts for the sword gamemodes. The other big maps take any gamemode without a map of its own. */
        public boolean allows(String kit) {
            boolean mace = kit.endsWith("Mace"), crystal = kit.equals("Crystal"), swordKit = Kits.sword(kit);
            return switch (this) { case ROYAL, CASTLE, HQ, MUSHROOM, GRASSLAND -> mace || crystal; case MEADOW, DOWNS, STADIUM -> mace; case COURT, GARDEN, HALL -> swordKit; case DOJO, LOBBY -> false; default -> !mace; };
        }
        public boolean dedicated() { return this == ROYAL || grass() || sword(); }
    }

    /** Playable radius of the grass maps for the mace gamemodes (about 200 blocks across). */
    public static final int GRASS_RADIUS = 99;
    /** Playable radius of every other arena (about 130 blocks across). */
    public static final int RADIUS = 66;
    public static final int LOBBY_RADIUS = 150;
    public static final int SMALL_RADIUS = 24;
    /** The fighting floor inside this radius is completely flat. */
    public static final int FLAT = 42;
    /** Drop rooms hang here: x = +/- POD_X, floor at y = POD_Y. */
    public static final int POD_X = 32, POD_Y = 14, POD_HALF = 3;
    public static final int MIN_Y = -30, MAX_Y = 76;

    private ArenaShape() {}

    /** True for the glass floor of a drop room: the blocks that vanish when the fight starts. */
    public static boolean isDropFloor(Theme t, int x, int y, int z) {
        return y == POD_Y && Math.abs(Math.abs(x) - podX(t)) <= 1 && Math.abs(z) <= 1;
    }
    /** How far each drop room hangs from the middle: closer together on the small sword arenas. */
    public static int podX(Theme t) { return t.sword() ? SWORD_POD_X : POD_X; }
    public static final int SWORD_POD_X = 18;
    /** True for a block that belongs to a drop room (it vanishes once both players have dropped). */
    public static boolean isPod(Theme t, int x, int y, int z) { return t.ordinal() < Theme.RANKED_COUNT && !gated(t) && pod(t, x, y, z) != null; }
    /** Maps where you start behind a gate in the wall instead of in a drop room (the real Castle Court: a room behind each side wall). */
    public static boolean gated(Theme t) { return switch (t) { case CASTLE, MUSHROOM, GRASSLAND -> built(t) != null; default -> false; }; }
    /**
     * A start gate: its field-side face (x, west and east), the opening (z0..z1, y0..y1, relative to the floor), how far behind the face
     * you stand (at roomZ, feet at y0), and whether stepping out launches you (the tower doors of the MCTiers maps are high up the wall).
     */
    public record Gate(int west, int east, int z0, int z1, int y0, int y1, int back, int roomZ, boolean launch) {
        public int face(int side) { return side < 0 ? west : east; }
        public int room(int side) { return face(side) + side * back; }
        /** Towards the field from this side's gate. */
        public int out(int side) { return -side; }
    }
    /** Castle Court: the rooms behind the middle of the side walls. The MCTiers maps: rooms inside the west and east towers (their east side is one block nearer: those maps are centred half a block off). */
    static final Gate CASTLE_GATE = new Gate(-63, 63, -2, 2, 2, 6, 5, 0, false), TOWER_GATE = new Gate(-145, 144, -3, 2, 18, 27, 2, -1, true); // the tall arches in the middle of the west and east walls (MCTiers maps): the start rooms
    public static Gate gate(Theme t) { return t == Theme.CASTLE ? CASTLE_GATE : TOWER_GATE; }
    public static int gateX(Theme t, int side) { return gate(t).face(side); }
    public static int roomX(Theme t, int side) { return gate(t).room(side); }

    /** The packed build that replaces this map's generated one, if any. */
    static BuildData built(Theme t) { BuildData b = switch (t) { case ROYAL -> BuildData.ROYAL; case HQ -> BuildData.HQ; case CASTLE -> BuildData.CASTLE; case MUSHROOM -> BuildData.MUSHROOM; case GRASSLAND -> BuildData.GRASS; default -> null; }; return b != null && b.present() ? b : null; }
    /** Highest block of this map (relative to the floor). */
    public static int top(Theme t) { BuildData b = built(t); return b == null ? MAX_Y : Math.max(MAX_Y, b.top()); }
    public static int radius(Theme t) { BuildData bd = built(t); if (bd != null) return bd.reach(); if (t == Theme.LOBBY && SpawnData.present()) return SpawnData.reach(); return t == Theme.DOJO ? SMALL_RADIUS : t == Theme.LOBBY ? LOBBY_RADIUS : t.grass() ? GRASS_RADIUS : t.sword() ? SWORD_RADIUS : RADIUS; }
    /** Playable radius of the small sword arenas (about 68 blocks across). */
    public static final int SWORD_RADIUS = 34;

    /** Block name at a local position, or null for air. */
    public static String block(Theme t, int x, int y, int z) {
        if (t == Theme.LOBBY && SpawnData.present()) return SpawnData.at(x, y, z); // its own bounds (it reaches below MIN_Y) // a hand-built spawn replaces the generated one
        BuildData bd = built(t); boolean built = bd != null;
        if (y < MIN_Y || y > (built ? bd.top() : MAX_Y)) return null;
        int r = radius(t);
        double d = Math.sqrt((double) x * x + (double) z * z);
        if (d > (t == Theme.STADIUM ? STADIUM_OUTER : r + 3)) return null;
        if (t.ordinal() < Theme.RANKED_COUNT && !gated(t)) {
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
            case STADIUM -> stadium(x, y, z, d);
            case COURT, GARDEN, HALL -> court(t, x, y, z, d);
            case ROYAL -> built ? bd.at(x, y, z) : royal(x, y, z, d);
            case HQ -> built ? bd.at(x, y, z) : meadow(x, y, z, d, 281);
            case MUSHROOM -> built ? arch(t, bd, x, y, z) : meadow(x, y, z, d, 381);
            case GRASSLAND -> built ? arch(t, bd, x, y, z) : meadow(x, y, z, d, 481);
            case CASTLE -> built ? bd.at(x, y, z) : castle(x, y, z, d); // the real arena when it's packed in, else our remake
            case DOJO -> dojo(x, y, z, d);
            case LOBBY -> lobby(x, y, z, d);
        };
        if (s == null && y < 0 && y >= DEEP_FLOOR && t.allows("Crystal")) { // the Crystal maps get a real world underneath: layers to blow through
            String above = y < -1 ? block(t, x, -1, z) : null;
            if (y == -1 || above != null) { String top = switch (t) { case COLOSSEUM, COURT -> "SANDSTONE"; case FROST -> "PACKED_ICE"; case FORGE -> "BLACKSTONE"; default -> null; };
                if (y == -1 && block(t, x, 0, z) == null) return null; // no ground here
                return deep(x, y, z, top); }
        }
        // An invisible wall keeps pearls, wind charges and elytra inside.
        if (s == null && (y > 0 || built) && d > (t == Theme.LOBBY ? r : r + 1) && d <= r + 3) return "BARRIER"; // packed maps: all the way down, so nobody drops out under the edge
        return s;
    }

    /** The MCTiers maps with their arches as start rooms: an invisible gate across each arch (the fences go there), the team wool markers taken out. */
    private static String arch(Theme t, BuildData bd, int x, int y, int z) {
        Gate g = TOWER_GATE;
        if ((x == g.west() || x == g.east()) && z >= g.z0() && z <= g.z1() && y >= g.y0() && y <= g.y1()) return "BARRIER";
        String s = bd.at(x, y, z);
        if (s != null && s.contains("_WOOL") && Math.abs(x) >= 144 && Math.abs(x) <= 148 && Math.abs(z) <= 3) return null;
        return s;
    }

    /** How deep the ground goes under the arenas (bedrock at this level), so crystals, anchors and TNT have plenty to blow through. */
    public static final int DEEP_FLOOR = -26;
    /** Layered ground like a Minecraft world: a few blocks of the map's own soil, dirt, then stone with ore and patches of andesite,
     *  diorite, granite, gravel and tuff, then deepslate with deeper ores, then bedrock. */
    static String deep(int x, int y, int z, String soil) {
        if (y <= DEEP_FLOOR) return "BEDROCK";
        if (y == DEEP_FLOOR + 1 && hash(x * 31 + z * 17, 977) > 0.5) return "BEDROCK";
        double h = hash(x * 73856093 ^ y * 19349663 ^ z * 83492791, 971), patch = noise(x + y * 7, z - y * 5, 5, 972);
        if (y >= -3) return soil != null ? soil : y == -1 ? "DIRT" : hash(x * 5 + z * 3 + y, 973) > 0.85 ? "COARSE_DIRT" : "DIRT";
        if (y >= -14) { if (h > 0.985) return "IRON_ORE"; if (h > 0.97) return "COAL_ORE"; if (h > 0.962) return "COPPER_ORE";
            if (patch > 0.78) return "ANDESITE"; if (patch < 0.18) return "DIORITE"; if (patch > 0.7 && patch < 0.74) return "GRANITE"; if (patch > 0.42 && patch < 0.45) return "GRAVEL"; return "STONE"; }
        if (y >= -16) return h > 0.5 ? "DEEPSLATE" : "STONE";
        if (h > 0.992) return "DEEPSLATE_DIAMOND_ORE"; if (h > 0.982) return "DEEPSLATE_REDSTONE_ORE"; if (h > 0.974) return "DEEPSLATE_GOLD_ORE"; if (h > 0.968) return "DEEPSLATE_LAPIS_ORE";
        return patch > 0.8 ? "TUFF" : "DEEPSLATE";
    }

    /* ---------- drop rooms ---------- */
    /**
     * The drop room, after PvPHQ's: four chunky 2x2 deepslate brick pillars with stepped edges, floating on chains, tied
     * together by chains at knee and head height, with a lantern hanging in the middle. The 3x3 floor splits down the middle
     * and both halves swing down when the round starts. Invisible walls between the pillars keep you in until then.
     */
    /**
     * The floating cage, block for block as in the design you sent: a polished basalt floor with notched edges, eight thin
     * deepslate tile posts with chains strung between them, a slab roof, and a chain it hangs from. Barriers fill the gaps.
     */
    private static String pod(Theme t, int x, int y, int z) {
        int px = podX(t), dx = x - (x < 0 ? -px : px), ax = Math.abs(dx), az = Math.abs(z), dy = y - POD_Y;
        if (ax > 2 || az > 2 || dy < 0 || dy > 11) return null;
        boolean post = ax == 1 && az == 2 || ax == 2 && az == 1, mid = ax == 0 && az == 2 || ax == 2 && az == 0, corner = ax == 2 && az == 2;
        if (dy >= 7) return ax == 0 && az == 0 ? "IRON_CHAIN" : null; // the chain it hangs from
        if (dy == 0) return ax <= 1 && az <= 1 ? FLOOR_BLOCK : post ? "POLISHED_BASALT[axis=" + (ax == 2 ? "x" : "z") + "]" : null;
        if (dy == 6) return ax == 0 && az == 0 ? "DEEPSLATE_TILE_SLAB[type=double]" : ax + az == 1 ? "DEEPSLATE_TILE_SLAB[type=bottom]" : null;
        if (dy == 5) return corner ? null : post ? "DEEPSLATE_TILE_SLAB[type=bottom]" : "DEEPSLATE_TILE_SLAB[type=top]";
        if (corner) return "BARRIER";
        if (post) {
            if (dy == 4) return "IRON_CHAIN";
            // as in Juan's cage: the top and bottom pieces reach in toward the chain, the middle piece faces out
            String toward = ax == 1 ? (dx < 0 ? "east" : "west") : (z < 0 ? "south" : "north"), out = ax == 1 ? (dx < 0 ? "west" : "east") : (z < 0 ? "north" : "south");
            return "DEEPSLATE_TILE_WALL[up=true," + (dy == 2 ? out : toward) + "=low]";
        }
        if (mid) return dy % 2 == 1 ? "IRON_CHAIN[axis=" + (ax == 2 ? "z" : "x") + "]" : "BARRIER";
        return null;
    }

    /** The drop room floor. When the round starts it swings down from both sides like a pair of trapdoors. */
    public static final String FLOOR_BLOCK = "POLISHED_BASALT";
    /** A floor trapdoor. Left of the middle swings down to the left, right of it to the right, the middle row to the front and back. */
    public static String trapdoor(int dx, int dz, boolean open) {
        String facing = dx < 0 ? "east" : dx > 0 ? "west" : dz < 0 ? "south" : dz > 0 ? "north" : "east";
        return "DARK_OAK_TRAPDOOR[half=top,open=" + open + ",facing=" + facing + "]";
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
    private static final double[][] SPIKES = scatter(24, 48, 63, 8, 105), ICE_ROCKS = scatter(9, 49, 56, 11, 205), VENTS = scatter(9, 47, 50, 12, 305), GROVE_TREES = scatter(24, 50, 62, 9, 405), RUINS = scatter(7, 50, 56, 14, 505),
        TREES = scatter(44, 60, 94, 10, 405);

    private static String colosseum(int x, int y, int z, double d) {
        double a = angle(x, z);
        if (y < -5) return null;
        if (y < 0) return d <= RADIUS + 1 ? "SANDSTONE" : null;
        if (d <= 47) {
            if (y == 0) {
                if (d < 4) return "GOLD_BLOCK";
                if (d < 6 || band(d, 21) || band(d, 40)) return "RED_TERRACOTTA";
                if (d < 40 && star(a, 8, d, 20)) return "ORANGE_TERRACOTTA";
                if (d > 41 && d < 47 && Math.abs(frac(a * 24 / (2 * Math.PI)) - 0.5) < 0.05) return "RED_SANDSTONE";
                return noise(x, z, 9, 1) > 0.55 ? "SMOOTH_SANDSTONE" : "CUT_SANDSTONE";
            }
            // A ring of columns in front of the seats.
            double[] c = spoke(x, z, 24, 45);
            if (c[0] < 1.7) return y < 12 ? "QUARTZ_PILLAR" : y == 12 ? "CHISELED_SANDSTONE" : y == 13 ? "GOLD_BLOCK" : null;
            return null;
        }
        int step = d < 49 ? 5 : 5 + (int) ((d - 49) / 1.5);
        if (d <= 62) {
            if (y < step) return y == step - 1 ? ((step & 1) == 0 ? "SMOOTH_SANDSTONE" : "SMOOTH_RED_SANDSTONE") : "SANDSTONE";
            if (y == step && Math.floorMod((int) Math.floor(a * 48 / (2 * Math.PI)), 8) == 0) return "RED_WOOL";
            return null;
        }
        if (d <= RADIUS + 1 && y <= 36) {
            double seg = Math.abs(frac(a * 32 / (2 * Math.PI)) - 0.5) * 2;
            int arch = y >= 21 && y <= 33 ? y - 21 : -1;
            if (arch >= 0 && seg < 0.55 && arch < 9 - seg * 5) return null;
            if (y == 36) return seg < 0.5 ? "CHISELED_SANDSTONE" : null;
            return y == 20 || y == 35 ? "RED_SANDSTONE" : seg > 0.85 ? "QUARTZ_PILLAR" : "CUT_SANDSTONE";
        }
        return null;
    }

    private static String frost(int x, int y, int z, double d) {
        int h = hill(x, z, d, 13, 2);
        if (y < -5) return null;
        if (y < h - 2) return d <= RADIUS + 1 ? "STONE" : null;
        if (y < h) return d <= RADIUS + 1 ? "SNOW_BLOCK" : null;
        if (y == h) {
            if (d > RADIUS + 1) return null;
            if (d < 5) return "LIGHT_BLUE_CONCRETE";
            if (band(d, 22) || band(d, 40)) return "CYAN_CONCRETE";
            double v = noise(x, z, 13, 3);
            if (d < 53 && Math.abs(v - 0.5) < 0.03) return "LIGHT_BLUE_CONCRETE";
            return d > 46 && noise(x, z, 7, 4) > 0.68 ? "STONE" : v > 0.72 ? "WHITE_CONCRETE" : "SNOW_BLOCK";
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
        if (d >= 53 && d < 60) { // glowing moat under glass: bright, but nobody can burn in it
            if (y < -2) return "BLACKSTONE";
            if (y < 0) return "LAVA";
            if (y == 0) return "ORANGE_STAINED_GLASS";
            double[] c = spoke(x, z, 16, 56.5);
            return c[0] < 2.6 && y < 38 - c[0] * 2 ? (y % 6 == 0 ? "GILDED_BLACKSTONE" : "POLISHED_BASALT") : null;
        }
        if (d >= 60) {
            int top = 24 + (int) (noise(x, z, 6, 11) * 14);
            if (y >= top) return null;
            if (Math.abs(frac(a * 15 / (2 * Math.PI)) - 0.5) < 0.045 && y > 0 && d < 61.5) return "SHROOMLIGHT";
            return noise(x + y * 3, z - y * 2, 4, 12) > 0.6 ? "BASALT" : "BLACKSTONE";
        }
        int h = d < 48 ? roll(x, z, d, 9) : (int) (roll(x, z, 48, 9) * (53 - d) / 5);
        if (y < h) return "BLACKSTONE";
        if (y == h) {
            if (d < 6) return d < 3 ? "SHROOMLIGHT" : "GILDED_BLACKSTONE";
            if (band(d, 18) || band(d, 34)) return "POLISHED_BLACKSTONE";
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
            boolean road = d < 53 && (Math.abs(z) < 2.5 + noise(x, z, 5, 23) || Math.abs(x) < 2 + noise(x, z, 5, 24)) || Math.abs(d - 22) < 1.3 || Math.abs(d - 40) < 1.3;
            if (road) return hash(x * 31 + z, 24) > 0.45 ? "STONE_BRICKS" : "MOSSY_STONE_BRICKS";
            return noise(x, z, 12, 22) > 0.63 ? "MOSS_BLOCK" : "GRASS_BLOCK";
        }
        if (d < FLAT) return null;
        double[] c = spoke(x, z, 18, 45);
        if (c[0] < 1.7) { int top = h + 3 + (int) (hash((int) c[1], 25) * 12); if (y < top) return hash(y * 7 + x * 3 + z, 26) > 0.5 ? "STONE_BRICKS" : "MOSSY_STONE_BRICKS"; }
        for (double[] p : RUINS) { // corners of old houses
            double dx = x - p[0], dz = z - p[1]; if (Math.abs(dx) > 5 || Math.abs(dz) > 5) continue;
            boolean wall = p[2] > 0.5 ? dx == -4 && Math.abs(dz) <= 4 || dz == 4 && Math.abs(dx) <= 4 : dx == 4 && Math.abs(dz) <= 4 || dz == -4 && Math.abs(dx) <= 4;
            if (wall && y - h <= 1 + (int) (noise((int) (x + p[0]), z, 3, 68) * 5) && !(y - h <= 2 && (dx == 0 || dz == 0))) return hash(x * 3 + y * 11 + z * 5, 69) > 0.55 ? "MOSSY_COBBLESTONE" : "STONE_BRICKS";
        }
        for (double[] p : GROVE_TREES) {
            double q = Math.hypot(x - p[0], z - p[1]); if (q > 7) continue;
            int tx = (int) p[0], tz = (int) p[1], base = hill(tx, tz, Math.hypot(tx, tz), 13, 21), th = 9 + (int) (p[2] * 7);
            if (q < 1.3 && y <= base + th) return "OAK_LOG";
            double ly = (y - base - th) / 0.8, ball = Math.sqrt(q * q + ly * ly);
            if (ball < 5.2 + hash(x * 13 + y * 7 + z * 5, 30) * 0.9) return p[3] > 0.75 ? "FLOWERING_AZALEA_LEAVES" : "OAK_LEAVES";
        }
        return null;
    }

    /** Small bumps everywhere, one block at a time, with hills only at the very edge. */
    /* ---------- small sword arenas, after PvPHQ's ---------- */
    /**
     * A flat round floor with a pattern of rings and spokes, a low wall with taller lantern pillars around it. Three looks:
     * sandstone, a blossom garden with azalea hedges, and a deepslate hall.
     */
    private static String court(Theme t, int x, int y, int z, double d) {
        int R = SWORD_RADIUS; if (y < -3) return null; double a = angle(x, z);
        String[] m = switch (t) { // floor, accent, ring, wall, wall top, pillar, light, under
            case COURT -> new String[]{"SMOOTH_SANDSTONE", "CUT_SANDSTONE", "RED_TERRACOTTA", "SANDSTONE", "CUT_SANDSTONE_SLAB", "CHISELED_SANDSTONE", "LANTERN", "SANDSTONE"};
            case GARDEN -> new String[]{"GRASS_BLOCK", "MOSS_BLOCK", "STONE_BRICKS", "MOSSY_STONE_BRICKS", "FLOWERING_AZALEA_LEAVES[persistent=true]", "STONE_BRICKS", "LANTERN", "DIRT"};
            default -> new String[]{"POLISHED_DEEPSLATE", "DEEPSLATE_TILES", "POLISHED_BLACKSTONE_BRICKS", "DEEPSLATE_BRICKS", "POLISHED_DEEPSLATE_SLAB", "CHISELED_DEEPSLATE", "SOUL_LANTERN", "COBBLED_DEEPSLATE"};
        };
        if (d > R + 2.5) return null;
        if (y < 0) return m[7];
        int pillars = 16; double seg = frac(a * pillars / (2 * Math.PI)); boolean pillar = d > R - 0.5 && (seg < 0.06 || seg > 0.94);
        if (y == 0) {
            if (d > R - 0.5) return m[3];
            if (d < 2.5) return m[5];
            if (Math.abs(d - 9) < 0.7 || Math.abs(d - 20) < 0.7 || Math.abs(d - R + 2) < 0.7) return m[2];
            if ((Math.abs(x) <= 1 || Math.abs(z) <= 1) && d < R - 3) return m[1];
            if (t == Theme.GARDEN) return noise(x, z, 6, 707) > 0.62 ? "MOSS_BLOCK" : "GRASS_BLOCK";
            if (t == Theme.HALL) return ((x >> 1) + (z >> 1) & 1) == 0 ? m[0] : m[1];
            return frac(a * 24 / (2 * Math.PI)) < 0.5 ? m[0] : "SANDSTONE";
        }
        if (d <= R - 0.5) {
            if (t == Theme.GARDEN && y == 1 && d > R - 1.8 && hash(x * 31 + z * 17, 708) > 0.7) return hash(x * 73856093 ^ z * 19349663, 709) > 0.5 ? "PINK_PETALS[flower_amount=3,facing=north]" : null;
            return null;
        }
        if (pillar) { if (y <= 6) return y == 6 ? m[5] : m[3]; if (y == 7) return m[6]; return null; }
        if (t == Theme.GARDEN) { if (y <= 2) return m[3]; if (y <= 4) return "AZALEA_LEAVES[persistent=true]"; if (y == 5) return seg > 0.45 && seg < 0.55 ? m[4] : null; return null; }
        if (y <= 3) return m[3]; if (y == 4) return m[4];
        return null;
    }

    /* ---------- Royal Arena: a square castle-wall arena on open grass, with hills all round ---------- */
    private static final int ROYAL_IN = 38, ROYAL_WALL = 3, ROYAL_H = 7;
    private static String royal(int x, int y, int z, double d) {
        if (y < -6) return null;
        int ax = Math.abs(x), az = Math.abs(z), m = Math.max(ax, az), out = ROYAL_IN + ROYAL_WALL - 1, along = ax >= az ? z : x;
        if (m < ROYAL_IN) { // the floor: flat grass with a thin, wobbly dark dirt line looping round the middle
            if (m == ROYAL_IN - 1 && y >= 1 && y <= ROYAL_H - 1 && Math.floorMod(along, 7) == 0 && Math.min(ax, az) < ROYAL_IN - 2) return "DARK_OAK_LOG"; // buttresses stand out from the wall
            if (y == ROYAL_H - 1 && m == ROYAL_IN - 1 && Math.min(ax, az) < ROYAL_IN - 4 && Math.floorMod(along - 3, 7) == 0 && !(x > 0 && ax >= az && az <= 4)) // a banner over every window: red on the west, blue on the east, alternating on the long sides
                return (ax >= az ? (x < 0 ? "RED" : "BLUE") : (Math.floorMod(Math.floorDiv(along - 3, 7), 2) == 0 ? "RED" : "BLUE")) + "_WALL_BANNER[facing=" + (az > ax ? (z < 0 ? "south" : "north") : (x < 0 ? "east" : "west")) + "]";
            if (y > 0) return null;
            if (y == 0) { double ring = 22 + noise(x, z, 12, 611) * 7 - 3.5; if (Math.abs(d - ring) < 0.5) return hash(x * 31 + z * 7, 612) > 0.4 ? "PACKED_MUD" : "COARSE_DIRT"; return "GRASS_BLOCK"; }
            return y > -4 ? "DIRT" : "STONE";
        }
        if (m <= out) { // the walls: stone brick with arched sandstone windows, a flat grey walk on top, a barred gate on the east
            if (y < 0) return "STONE_BRICKS"; if (y == 0) return "POLISHED_ANDESITE";
            boolean corner = ax >= ROYAL_IN && az >= ROYAL_IN; int inner = m == ROYAL_IN ? 1 : 0, k = Math.floorMod(along, 7);
            if (y > ROYAL_H) return y == ROYAL_H + 1 && m == out ? "STONE_BRICK_SLAB" : null; // a low lip on the outer edge
            if (y == ROYAL_H) return m == out ? "STONE_BRICKS" : "POLISHED_ANDESITE";
            if (corner) return y % 3 == 0 ? "CHISELED_STONE_BRICKS" : "STONE_BRICKS";
            boolean gate = ax >= az && x > 0 && az <= 2 && y <= 4;
            if (gate) return inner == 1 ? (y == 4 || az == 2 ? "CHISELED_STONE_BRICKS" : "IRON_BARS[north=true,south=true]") : (y == 4 || az == 2 ? "STONE_BRICKS" : "POLISHED_DIORITE");
            if (inner == 1) {
                if (k == 0) return y == ROYAL_H - 1 ? "CHISELED_STONE_BRICKS" : "STONE_BRICKS";
                if (y >= 2 && y <= 5 && k >= 2 && k <= 5) { boolean edge = k == 2 || k == 5; if (y == 5) return edge ? "CUT_SANDSTONE" : "SANDSTONE"; return edge ? "CUT_SANDSTONE" : "SMOOTH_SANDSTONE"; } // arched windows
                if (y == 1) return "STONE_BRICKS";
                return hash(x * 17 + y * 5 + z * 3, 613) > 0.86 ? "CRACKED_STONE_BRICKS" : hash(x * 23 + y * 3 + z * 11, 617) > 0.8 ? "ANDESITE" : "STONE_BRICKS";
            }
            return hash(x * 11 + y * 13 + z * 7, 614) > 0.82 ? "MOSSY_STONE_BRICKS" : "STONE_BRICKS";
        }
        // outside: grassy hills that climb up behind the walls, with spruces
        if (d > GRASS_RADIUS + 1) return null;
        int h = (int) Math.round(Math.min(20, 2 + (m - out) * 0.28 + noise(x, z, 16, 615) * 7)); h = Math.max(0, h);
        if (y < h - 3) return noise(x + y, z, 6, 618) > 0.7 ? "ANDESITE" : "STONE"; if (y < h) return "DIRT"; if (y == h) return h > 12 && noise(x, z, 5, 619) > 0.72 ? "STONE" : "GRASS_BLOCK";
        if (m - out > 5) { int tx = Math.floorDiv(x, 8) * 8 + 4, tz = Math.floorDiv(z, 8) * 8 + 4; if (hash(tx * 7 + tz * 13, 616) > 0.62) { int tm = Math.max(Math.abs(tx), Math.abs(tz)); int th = Math.max(0, (int) Math.round(Math.min(20, 2 + (tm - out) * 0.28 + noise(tx, tz, 16, 615) * 7))) + 1;
            double q = Math.hypot(x - tx, z - tz), ly = y - th; if (q < 0.6 && ly >= 0 && ly < 9) return "SPRUCE_LOG"; if (ly >= 2 && ly < 11 && q < (11 - ly) * 0.42) return "SPRUCE_LEAVES[persistent=true]"; } }
        return null;
    }

    /* ---------- Contour Stadium: after PvPHQ's mace map ---------- */
    /** How far the stands and the trees behind them reach. */
    public static final int STADIUM_OUTER = 142;
    static final int WALL_TOP = 10, STANDS_FROM = 101, STANDS_TO = 126, CROWN = 129;
    static final double[] SUMMIT = {-20, 50};
    private static final double[][] STADIUM_TREES = scatter(46, 132, 140, 9, 505);
    /**
     * Rolling hills in one-block steps (the step sides show dirt, which draws the brown contour lines), one big hill to the
     * north with three huts on top, and a bowl rising to the wall. Low under the drop rooms.
     */
    /** Heights are worked out once: the map generator asks for every block, and this is the slow part. */
    private static final int[] HEIGHTS = new int[(2 * 100 + 1) * (2 * 100 + 1)];
    static { for (int x = -100; x <= 100; x++) for (int z = -100; z <= 100; z++) HEIGHTS[(x + 100) * 201 + z + 100] = computeHeight(x, z); }
    static int stadiumHeight(int x, int z) { return Math.abs(x) <= 100 && Math.abs(z) <= 100 ? HEIGHTS[(x + 100) * 201 + z + 100] : computeHeight(x, z); }
    private static int computeHeight(int x, int z) {
        double d = Math.hypot(x, z);
        double h = 14 * Math.exp(-(sq(x - SUMMIT[0]) + sq(z - SUMMIT[1])) / (2 * 19 * 19))
            + 11 * Math.exp(-(sq(x - 46) + sq(z + 44)) / (2 * 15 * 15))
            + 8 * Math.exp(-(sq(x + 54) + sq(z + 28)) / (2 * 13 * 13))
            + 5 * Math.exp(-(sq(x - 62) + sq(z - 30)) / (2 * 10 * 10))
            + noise(x, z, 13, 611) * 2.2 + noise(x, z, 7, 612) * 0.8;
        double k = Math.max(0, (d - 78) / 21.0); h += k * k * 6;
        int out = (int) Math.floor(h);
        if (Math.abs(Math.abs(x) - POD_X) < 8 && Math.abs(z) < 8) out = Math.min(out, 4); // open air under the drop rooms
        return Math.max(0, out);
    }
    private static String stadium(int x, int y, int z, double d) {
        if (y < -5) return null;
        double a = angle(x, z);
        if (d <= 99.5) {
            int h = stadiumHeight(x, z);
            if (y < h - 3) return "STONE"; if (y < h) return "DIRT"; if (y == h) return "GRASS_BLOCK";
            // three little huts on the summit
            for (int i = 0; i < 3; i++) {
                int hx = (int) SUMMIT[0] + new int[]{-5, 1, 6}[i], hz = (int) SUMMIT[1] + new int[]{1, -4, 2}[i], base = stadiumHeight(hx, hz);
                int ax = Math.abs(x - hx), az = Math.abs(z - hz), dy = y - base;
                if (ax <= 1 && az <= 1 && dy >= 1 && dy <= 2) return ax == 1 || az == 1 ? (dy == 1 && x == hx && z - hz == -1 ? null : "SPRUCE_PLANKS") : null;
                if (ax <= 2 && az <= 2 && dy == 3) return ax == 2 || az == 2 ? "SPRUCE_SLAB" : "SPRUCE_PLANKS";
                if (ax <= 1 && az <= 1 && dy == 4) return "SPRUCE_SLAB";
            }
            return null;
        }
        // the field wall: dark with a yellow rim
        if (d <= STANDS_FROM) return y <= WALL_TOP ? (y == WALL_TOP ? "YELLOW_CONCRETE" : y == WALL_TOP - 1 ? "BLACK_CONCRETE" : "POLISHED_BLACKSTONE_BRICKS") : null;
        String facing = Math.abs(x) > Math.abs(z) ? (x > 0 ? "east" : "west") : (z > 0 ? "south" : "north");
        if (d <= STANDS_TO) {
            int row = (int) (d - STANDS_FROM), top = WALL_TOP + 1 + row;
            if (y > top) return null; if (y < -5) return null;
            boolean aisle = frac(a * 28 / (2 * Math.PI)) < 0.045;
            if (y == top) return aisle ? "QUARTZ_STAIRS[facing=" + facing + ",half=bottom]" : "SPRUCE_STAIRS[facing=" + facing + ",half=bottom]";
            if (y >= top - 1) return aisle ? "QUARTZ_BLOCK" : "SPRUCE_PLANKS";
            return y > WALL_TOP ? "STRIPPED_SPRUCE_WOOD" : "POLISHED_BLACKSTONE_BRICKS";
        }
        // the crown: a dark wall with arches along the top of the stands, battlements on top
        int standsTop = WALL_TOP + 1 + (STANDS_TO - STANDS_FROM);
        if (d <= CROWN) {
            int over = y - standsTop;
            if (y < -5 || over > 11) return null;
            if (over <= 0) return "POLISHED_BLACKSTONE_BRICKS";
            double seg = frac(a * 64 / (2 * Math.PI)); boolean arch = over >= 1 && over <= 6 && Math.abs(seg - 0.5) < 0.28 - Math.max(0, over - 4) * 0.09;
            if (over == 11) return seg < 0.5 ? "POLISHED_DEEPSLATE" : null;
            if (arch && d > CROWN - 1.6) return null;
            if (arch) return d < STANDS_TO + 1.2 && over == 1 ? "LANTERN" : null;
            return over == 7 || over == 10 ? "DEEPSLATE_TILES" : "DEEPSLATE_BRICKS";
        }
        // spruce trees outside
        for (double[] p : STADIUM_TREES) {
            double q = Math.hypot(x - p[0], z - p[1]); if (q > 5) continue;
            int base = 0, top = base + 22 + (int) (p[2] * 12);
            if (q < 0.8 && y <= top - 2 && y >= base) return "SPRUCE_LOG";
            double rad = (top - y) * 0.28; if (y > base + 6 && y <= top && q < Math.max(0.6, Math.min(4.5, rad)) && ((y + (int) (p[3] * 3)) % 3 != 0 || q < 1.5)) return "SPRUCE_LEAVES[persistent=true]";
        }
        return d < CROWN + 3 && y <= 0 && y >= -5 ? "GRASS_BLOCK" : null;
    }

    private static int bumps(int x, int z, double d, int seed) {
        double k = Math.max(0, (d - 82) / (GRASS_RADIUS - 82));
        return (int) (noise(x, z, 11, seed) * 2.6 + noise(x, z, 5, seed + 1) * 1.5) + (int) (k * k * 12 + k * noise(x, z, 6, seed + 2) * 4);
    }
    /* ---------- Castle Court (the mcpvp.club duel arena, rebuilt from a screenshot, used with permission) ---------- */
    /**
     * A square grass courtyard (73 x 73) inside 12-high castle walls with a flat mossy top. Wooden pillars with granite capitals
     * split each wall into bays: two pointed sandstone windows; banner, window, banner; four thin lancets; and on the north wall
     * four windows round a banner either side of a tall sandstone gatehouse. Outside, rocky hills with pines, a red-roofed castle
     * and houses.
     */
    static final int CW_IN = 37, CW_OUT = 40, CW_TOP = 12, GATE_TOP = 15;
    /** Bays along a wall, start to end: 0 two windows, 1 banner-window-banner, 2 four lancets, 3 four windows and a banner, 4 the gate. */
    private static final int[] SIDE_BAYS = {0, 1, 2, 0, 2, 1, 0}, NORTH_BAYS = {0, 3, 4, 3, 0};
    private static final int[] BAY_WIDTH = {9, 11, 9, 20, 11};
    private static final double[][] CPINES = castlePines();
    private static double[][] castlePines() {
        java.util.List<double[]> out = new java.util.ArrayList<>();
        for (double[] p : scatter(80, 48, 97, 6, 909)) { double m = Math.max(Math.abs(p[0]), Math.abs(p[1]));
            if (m < 46 || Math.hypot(p[0] - CK_X, p[1] - CK_Z) < 24 || Math.hypot(p[0] - CH_X, p[1] - CH_Z) < 12 || Math.hypot(p[0] - CW_X, p[1] - CW_Z) < 12) continue; out.add(p); }
        return out.toArray(double[][]::new);
    }
    static final int CK_X = -50, CK_Z = -64, CH_X = -80, CH_Z = -30, CW_X = 66, CW_Z = -34;
    static int courtGround(int x, int z) {
        int e = Math.max(Math.abs(x), Math.abs(z)) - CW_OUT; if (e <= 0) return 0;
        return 2 + (int) (e * 0.45 + e * e * 0.003 + noise(x, z, 12, 901) * 9 * Math.min(1, e / 8.0));
    }
    /** What's at position u along a wall: {bay type, place inside the bay}, {-1, pillar index} for a pillar. */
    private static int[] bayAt(int u, boolean north) {
        int[] bays = north ? NORTH_BAYS : SIDE_BAYS; int at = -36;
        for (int b = 0; b < bays.length; b++) { int w = BAY_WIDTH[bays[b]]; if (u < at + w) return new int[]{bays[b], u - at, b}; at += w; if (b < bays.length - 1) { if (u == at) return new int[]{-1, b, b}; at++; } }
        return new int[]{-2, 0, 0};
    }
    /** 1 inside a window: 3-wide pointed windows (y 3 to 7, tip at 8) and 1-wide lancets (y 3 to 8). */
    private static int window(int u, int y, boolean north) {
        if (y < 3 || y > 8) return 0; int[] b = bayAt(u, north); int t = b[0], i = b[1];
        int[] starts = switch (t) { case 0 -> new int[]{1, 5}; case 1 -> new int[]{4}; case 3 -> new int[]{1, 5, 12, 16}; default -> new int[0]; };
        for (int s : starts) if (i >= s && i <= s + 2) return y <= 7 || i == s + 1 ? 1 : 0;
        if (t == 2 && (i == 1 || i == 3 || i == 5 || i == 7)) return 1;
        return 0;
    }
    /** The raised blob in the middle of the courtyard (a wobbly loop, after the original's dirt-edged step). */
    static boolean plateau(int x, int z) { double a = Math.atan2(z, x), r = 21 + 4 * Math.sin(2 * a + 1) + 2.5 * Math.sin(3 * a + 0.4) + 1.5 * Math.sin(5 * a + 2); return Math.hypot(x, z) < r; }
    private static boolean banner(int u, boolean north) { int[] b = bayAt(u, north); return b[0] == 1 && (b[1] == 1 || b[1] == 2 || b[1] == 8 || b[1] == 9) || b[0] == 3 && (b[1] == 9 || b[1] == 10); }
    private static String castle(int x, int y, int z, double d) {
        if (y < -5 || d > GRASS_RADIUS + 1) return null;
        int ax = Math.abs(x), az = Math.abs(z), m = Math.max(ax, az);
        if (m < CW_IN && y <= 1) { // the courtyard floor, with a raised blob in the middle (one block up, its dirt side showing)
            boolean raised = plateau(x, z);
            if (y == 1) return raised ? "GRASS_BLOCK" : null;
            if (y == 0) return raised ? "DIRT" : "GRASS_BLOCK";
            return y >= -3 ? "DIRT" : "STONE"; }
        if (m < CW_IN - 1) return null; // the courtyard: open sky
        if (m <= CW_OUT) { // the walls (and the row in front of them)
            if (y <= 0) return y >= -3 ? "DIRT" : "STONE";
            if (ax >= CW_IN && az >= CW_IN) return y > CW_TOP + 1 ? null : y == CW_TOP + 1 ? (hash(x * 31 + z * 17, 906) > 0.72 ? "MOSS_CARPET" : null) : wallStone(x, y, z, CW_TOP); // corners
            boolean xs = ax > az; int u = xs ? z : x, depth = m; boolean north = !xs && z < 0, red = xs ? x < 0 : z > 0;
            String face = xs ? (x < 0 ? "east" : "west") : (z < 0 ? "south" : "north");
            int[] b = bayAt(u, north); boolean gate = b[0] == 4, pillar = b[0] == -1;
            boolean gatePillar = pillar && north && (b[1] == 1 || b[1] == 2); int ptop = gatePillar ? GATE_TOP : CW_TOP;
            if (depth == CW_IN - 1) { // in front of the wall: pillars, capitals, banners and their rails
                if (pillar) return y < ptop ? "STRIPPED_SPRUCE_LOG" : y == ptop ? "POLISHED_GRANITE" : null;
                int[] l = bayAt(u - 1, north), r = bayAt(u + 1, north); if (y == ptop && (l[0] == -1 && (!north || !(l[1] == 1 || l[1] == 2)) || r[0] == -1 && (!north || !(r[1] == 1 || r[1] == 2)))) return "GRANITE_SLAB[type=top]";
                if (gatePillar) return null;
                if (banner(u, north)) { if (y == 9) return (red ? "RED" : "BLUE") + "_WALL_BANNER[facing=" + face + "]"; if (y == 10) return "DARK_OAK_SLAB[type=bottom]"; }
                if (y == 10 && (banner(u - 1, north) && !banner(u + 1, north) || banner(u + 1, north) && !banner(u - 1, north))) return "STONE_BRICK_WALL";
                if (y == 2 && window(u, 3, north) > 0) return "SMOOTH_STONE_SLAB[type=top]"; // window sills
                return null;
            }
            if (gate) { int g = Math.abs(u); // tall sandstone gatehouse with a stone archway and a light blue door
                if (y > GATE_TOP + 1) return null;
                if (y == GATE_TOP + 1) return (depth == CW_IN || depth == CW_OUT) && (u & 1) == 0 ? "SANDSTONE" : null;
                boolean door = g <= 1 && y <= 4, arch = g <= 2 && y <= 5 || g <= 1 && y == 6;
                if (depth == CW_IN) return door ? null : arch ? "STONE_BRICKS" : g <= 4 ? (y >= GATE_TOP - 1 ? "CUT_SANDSTONE" : "SMOOTH_SANDSTONE") : wallStone(x, y, z, GATE_TOP);
                if (depth == CW_IN + 1 && door) return "LIGHT_BLUE_STAINED_GLASS";
                return y <= GATE_TOP ? "SMOOTH_SANDSTONE" : null;
            }
            if (y > CW_TOP + 1) return null;
            if (y == CW_TOP + 1) return depth > CW_IN && hash(x * 31 + z * 17, 906) > 0.72 ? "MOSS_CARPET" : null;
            int open = window(u, y, north);
            if (depth == CW_IN) return open > 0 ? null : y == 9 && window(u, 8, north) > 0 ? "CHISELED_STONE_BRICKS" : wallStone(x, y, z, CW_TOP);
            if (depth == CW_IN + 1 && open > 0) return y == 8 || y == 7 && window(u, 8, north) == 0 && window(u - 1, 8, north) + window(u + 1, 8, north) > 0 ? "SANDSTONE" : "SMOOTH_SANDSTONE";
            return wallStone(x, y, z, CW_TOP);
        }
        // outside: rocky hills, pines, the castle and the houses
        int g = courtGround(x, z);
        String bl = building(x, y, z); if (bl != null) return bl.isEmpty() ? null : bl;
        if (y <= g) { if (y == g) return noise(x, z, 8, 902) > 0.5 && m > CW_OUT + 4 ? (hash(x * 31 + z, 903) > 0.4 ? "STONE" : "ANDESITE") : "GRASS_BLOCK"; return y > g - 3 ? "DIRT" : "STONE"; }
        if (y == g + 1 && hash(x * 7919 ^ z * 104729, 904) > 0.9 && noise(x, z, 8, 902) <= 0.5) return "SHORT_GRASS";
        for (double[] p : CPINES) {
            int px = (int) p[0], pz = (int) p[1]; if (Math.abs(x - px) > 4 || Math.abs(z - pz) > 4) continue;
            int base = courtGround(px, pz), h = 13 + (int) (p[2] * 7), ty = y - base;
            if (x == px && z == pz && ty >= 1 && ty <= h) return "SPRUCE_LOG";
            if (ty >= 4 && ty <= h + 1) { double r = (h + 2 - ty) * 3.0 / h + ((ty & 1) == 0 ? 0.7 : 0); if (Math.hypot(x - px, z - pz) <= r) return "SPRUCE_LEAVES[persistent=true]"; }
        }
        return null;
    }
    /** Wall face: speckled tuff and andesite at the bottom, light stone and stone bricks, a dark band, a smooth cap. */
    private static String wallStone(int x, int y, int z, int top) {
        if (y == top) return "SMOOTH_STONE"; if (y == top - 1) return "POLISHED_DEEPSLATE";
        double h = hash(x * 73856093 ^ y * 19349663 ^ z * 83492791, 905);
        if (y <= 2) return h > 0.6 ? "TUFF" : h > 0.3 ? "ANDESITE" : "COBBLESTONE";
        return h > 0.92 ? "CRACKED_STONE_BRICKS" : h > 0.55 ? "STONE_BRICKS" : "STONE";
    }
    private static String stone(int x, int y, int z) { double h = hash(x * 73856093 ^ y * 19349663 ^ z * 83492791, 905); return h > 0.9 ? "CRACKED_STONE_BRICKS" : h > 0.8 ? "ANDESITE" : h > 0.72 ? "MOSSY_STONE_BRICKS" : "STONE_BRICKS"; }

    /** The keep and the houses on the hills: a block, "" for air inside them, or null when this isn't part of one. */
    private static String building(int x, int y, int z) {
        // The keep: cream walls with dark timber, a steep red roof, and a slim tower with a pointed red roof.
        int kg = courtGround(CK_X, CK_Z) - 1, kx = x - CK_X, kz = z - CK_Z, ky = y - kg;
        if (Math.abs(kx) <= 9 && Math.abs(kz) <= 6 && ky >= -4) {
            if (ky <= 0) return "STONE_BRICKS";
            if (ky <= 12) { boolean edge = Math.abs(kx) == 9 || Math.abs(kz) == 6; if (!edge) return "";
                if (ky <= 3) return stone(x, y, z); if (Math.abs(kx) == 9 && Math.abs(kz) == 6 || ky == 8 || ky == 12 || (kx + 30) % 4 == 0 && Math.abs(kz) == 6 || (kz + 30) % 4 == 0 && Math.abs(kx) == 9) return "DARK_OAK_PLANKS";
                return (ky == 5 || ky == 6 || ky == 10) && ((Math.abs(kz) == 6 ? kx : kz) & 1) == 0 ? "YELLOW_STAINED_GLASS" : "WHITE_TERRACOTTA"; }
            int rk = ky - 12; if (rk <= 7 && Math.abs(kz) <= 7 - rk) return Math.abs(kz) == 7 - rk || Math.abs(kx) == 9 ? "RED_TERRACOTTA" : "";
        }
        int tx = x - (CK_X + 11), tz = z - (CK_Z - 5), tr = tx * tx + tz * tz;
        if (tr <= 12 && ky >= -4) { if (ky <= 22) return tr >= 6 || ky <= 0 ? (ky == 15 || ky == 16) && tr >= 6 && ((tx + tz) & 1) == 0 ? "YELLOW_STAINED_GLASS" : stone(x, y, z) : ""; }
        if (ky > 22 && ky <= 33) { double rr = 3.8 * (33 - ky) / 11.0; if (tr <= rr * rr) return "RED_TERRACOTTA"; }
        if (ky == 34 && tx == 0 && tz == 0) return "LIGHTNING_ROD";
        // The timber house west of the keep.
        int hg = courtGround(CH_X, CH_Z) - 1, hx = x - CH_X, hz = z - CH_Z, hy = y - hg;
        if (Math.abs(hx) <= 4 && Math.abs(hz) <= 6 && hy >= -4) {
            if (hy <= 0) return "COBBLESTONE";
            if (hy <= 6) { boolean edge = Math.abs(hx) == 4 || Math.abs(hz) == 6; if (!edge) return ""; if (hy == 6 || Math.abs(hx) == 4 && Math.abs(hz) == 6) return "DARK_OAK_LOG"; return hy == 3 && (hz & 1) == 0 ? "YELLOW_STAINED_GLASS" : "WHITE_TERRACOTTA"; }
            int rk = hy - 6; if (rk <= 5 && Math.abs(hx) <= 5 - rk) return Math.abs(hx) == 5 - rk || Math.abs(hz) == 6 ? "RED_TERRACOTTA" : "";
        }
        // The plank house on the east hill.
        int wg = courtGround(CW_X, CW_Z) - 1, wx = x - CW_X, wz = z - CW_Z, wy = y - wg;
        if (Math.abs(wx) <= 6 && Math.abs(wz) <= 5 && wy >= -4) {
            if (wy <= 0) return "COBBLESTONE";
            if (wy <= 5) { boolean edge = Math.abs(wx) == 6 || Math.abs(wz) == 5; if (!edge) return ""; if (Math.abs(wx) == 6 && Math.abs(wz) == 5) return "SPRUCE_LOG"; return wy == 3 && (wx & 1) == 0 && Math.abs(wz) == 5 ? "GLASS" : "OAK_PLANKS"; }
            int rk = wy - 5; if (rk <= 6 && Math.abs(wz) <= 6 - rk) return Math.abs(wz) == 6 - rk || Math.abs(wx) == 6 ? "SPRUCE_PLANKS" : "";
        }
        return null;
    }

    private static String meadow(int x, int y, int z, double d, int seed) {
        if (y < -5 || d > GRASS_RADIUS + 1) return null;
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
    public static int ground(Theme t, int x, int z) { for (int y = 45; y > 0; y--) { String b = block(t, x, y, z); if (b != null && !b.endsWith("LEAVES") && !SOFT.contains(b)) return y; } return 0; }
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
            if (band(d, 14) || band(d, 40) || band(d, 50)) return "GOLD_BLOCK";
            if (d < 40 && star(a, 6, d, 26)) return "DARK_PRISMARINE";
            if (d > 41 && d < 50 && Math.abs(frac(a * 12 / (2 * Math.PI)) - 0.5) < 0.06) return "DARK_PRISMARINE";
            return d < 50 ? ((x >> 1) + (z >> 1) & 1) == 0 ? "SMOOTH_QUARTZ" : "QUARTZ_BRICKS" : "PRISMARINE_BRICKS";
        }
        if (d > 45.5 && d < 47.5) { double seg = frac(a * 12 / (2 * Math.PI)); if (seg > 0.18 && seg < 0.82 && Math.abs(seg - 0.5) > 0.08 && y <= 3) return y == 3 ? "DARK_PRISMARINE" : "QUARTZ_BRICKS"; }
        double[] c = spoke(x, z, 14, 54);
        if (c[0] < 2.4 && y <= 22) return y == 22 || y == 1 ? "GOLD_BLOCK" : "QUARTZ_PILLAR";
        if (Math.abs(d - 54) < 2 && (y == 23 || y == 24)) return y == 24 ? "PRISMARINE_BRICKS" : "SMOOTH_QUARTZ";
        double[] tall = spoke(x, z, 7, 61);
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

    /* ---------- the lobby: a harbour town on an island, with ships at the piers ---------- */
    /** Where the two menu portals stand (their middle), left and right of the great sword as you walk in. */
    public static final int PORTAL_X = 17, PORTAL_Z = 9;
    /** Land ends here; the sea runs from here to the sea wall. */
    static final int ISLAND = 70, PIER_END = 92;
    static final int SHIP_X = 84;
    private static final String[][] STALLS = {{"RED_WOOL", "WHITE_WOOL"}, {"LIGHT_BLUE_WOOL", "WHITE_WOOL"}, {"LIME_WOOL", "WHITE_WOOL"}, {"YELLOW_WOOL", "WHITE_WOOL"}, {"CYAN_WOOL", "WHITE_WOOL"}, {"ORANGE_WOOL", "WHITE_WOOL"}};
    private static final String[] ROOFS = {"ORANGE_TERRACOTTA", "CYAN_TERRACOTTA", "RED_TERRACOTTA", "LIGHT_BLUE_TERRACOTTA"};
    /* ---------- spawn plaza details ---------- */
    /* ---------- snowy mountains round the frozen harbour ---------- */
    static final int MOUNTAINS = 103;
    private static final int MR = LOBBY_RADIUS + 4; private static final int[] PEAKS = new int[(2 * MR + 1) * (2 * MR + 1)];
    static { for (int x = -MR; x <= MR; x++) for (int z = -MR; z <= MR; z++) PEAKS[(x + MR) * (2 * MR + 1) + z + MR] = peakOf(x, z); }
    private static int peakOf(int x, int z) {
        double d = Math.hypot(x, z), k = Math.clamp((d - MOUNTAINS) / 40.0, 0, 1); if (k <= 0) return 0;
        double h = 58 * Math.pow(k, 1.5) * (0.5 + 0.65 * noise(x, z, 23, 301)) + k * noise(x, z, 8, 302) * 9 + k * noise(x, z, 4, 303) * 2;
        return Math.min(70, (int) Math.round(h));
    }
    static int peak(int x, int z) { return Math.abs(x) <= MR && Math.abs(z) <= MR ? PEAKS[(x + MR) * (2 * MR + 1) + z + MR] : 0; }
    /** Mountain block, "" for air, or null when there's no mountain here (frozen sea instead). */
    private static String mountain(int x, int y, int z, double d) {
        int h = peak(x, z); if (h <= 0) return null;
        if (y <= 0) return y > -20 ? "STONE" : null;
        if (y < h) { double r = noise(x + y * 3, z - y * 2, 6, 311); return y > h - 2 ? (h > 9 ? "SNOW_BLOCK" : "DIRT") : r > 0.72 ? "PACKED_ICE" : r > 0.55 ? "ANDESITE" : r > 0.42 ? "TUFF" : "STONE"; }
        if (y == h) { int steep = 0; for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) steep = Math.max(steep, h - peak(x + o[0], z + o[1])); return steep >= 4 && h > 9 ? (noise(x, z, 3, 312) > 0.5 ? "STONE" : "ANDESITE") : h > 9 ? "SNOW_BLOCK" : "GRASS_BLOCK[snowy=true]"; }
        // Snow-dusted spruce trees on the lower slopes.
        int cx = Math.floorDiv(x, 7), cz = Math.floorDiv(z, 7);
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            int gx = cx + i, gz = cz + j; if (hash(gx * 7919 + gz, 320) < 0.45) continue;
            int tx = gx * 7 + 1 + (int) (hash(gx * 31 + gz * 17, 321) * 5), tz = gz * 7 + 1 + (int) (hash(gx * 13 + gz * 71, 322) * 5), th = peak(tx, tz);
            if (th < 2 || th > 34 || Math.hypot(tx, tz) < MOUNTAINS + 3) continue;
            int tall = 7 + (int) (hash(gx + gz * 5, 323) * 5), dy = y - th;
            if (x == tx && z == tz && dy >= 1 && dy <= tall - 1) return "SPRUCE_LOG";
            double rr = (tall + 1 - dy) * 0.42; double q = Math.hypot(x - tx, z - tz);
            if (dy >= 3 && dy <= tall + 1 && q <= rr && q > 0.5) return (dy % 2 == 0 && q > rr - 1) || dy == tall + 1 ? "SNOW_BLOCK" : "SPRUCE_LEAVES[persistent=true]";
            if (x == tx && z == tz && dy == tall) return "SPRUCE_LEAVES[persistent=true]";
        }
        if (y == h + 1 && h <= 9) return "SNOW[layers=" + (1 + (int) (hash(x * 3 + z, 313) * 3)) + "]";
        return y <= h + 40 ? "" : null;
    }
    static final double SHRINE = 11;
    /** The FFA pit in front of spawn: four coloured quarters, one per FFA kit. Jump in to join. */
    static final int PIT_Z = 20, PIT_DEPTH = 16; static final double PIT_R = 4.6;
    private static final String[] PIT_COLOR = {"LIGHT_BLUE", "RED", "ORANGE", "PURPLE"};
    /** Which FFA kit a spot in the pit is (index into Ffa.KITS), from its offset to the pit's middle. */
    static int pitKit(double dx, double dz) { return dx >= 0 ? dz >= 0 ? 0 : 1 : dz < 0 ? 2 : 3; }
    private static String pit(int x, int y, int z) {
        int dz = z - PIT_Z; double pd = Math.hypot(x, dz); if (pd > PIT_R + 1.7 || y > 1 || y < -PIT_DEPTH - 1) return null;
        boolean line = x == 0 || dz == 0; String color = PIT_COLOR[pitKit(x, dz)];
        if (y == 1) return pd > PIT_R && line ? "LANTERN" : pd > PIT_R && hash(x * 7 + z, 831) > 0.6 ? color + "_CARPET" : "";
        if (pd <= PIT_R) { if (y == -PIT_DEPTH) return "BLACK_CONCRETE"; return y < 0 && line && y < -2 ? color + "_STAINED_GLASS" : ""; }
        if (y == 0) return line ? "POLISHED_BLACKSTONE" : pd > PIT_R + 1 ? "POLISHED_BLACKSTONE_BRICKS" : color + "_CONCRETE";
        if (y < 0) return (-y) % 4 == 2 && line ? "SEA_LANTERN" : color + (y % 2 == 0 ? "_CONCRETE" : "_GLAZED_TERRACOTTA");
        return null;
    }
    /** Eight lamp posts in the hedge, halfway between the ways in. */
    private static boolean post(int x, int z) { for (int k = 0; k < 8; k++) { double t = Math.PI / 8 + k * Math.PI / 4; if (x == (int) Math.round(Math.cos(t) * (SHRINE - 0.1)) && z == (int) Math.round(Math.sin(t) * (SHRINE - 0.1))) return true; } return false; }
    /** The centrepiece: a round garden with a low hedge wall and lamp posts, four ways in, and a raised dais with a sword in the stone. */
    private static String shrine(int x, int y, int z, double d, double a, int ax, int az) {
        boolean way = ax <= 1 || az <= 1; String in = ax <= 1 ? (z > 0 ? "north" : "south") : (x > 0 ? "west" : "east");
        double seg = frac(a * 8 / (2 * Math.PI) + 0.5); // 0.5 on the diagonals
        if (d > SHRINE - 0.4) { // hedge wall
            if (way) return null;
            if (post(x, z)) return y <= 2 ? "STRIPPED_SPRUCE_LOG" : y == 3 ? "LANTERN" : null;
            if (y == 1) return hash(x * 71 + z * 13, 821) > 0.45 ? "SPRUCE_LEAVES[persistent=true]" : "MUD_BRICK_SLAB[type=bottom]";
            if (y == 2 && hash(x * 71 + z * 13, 821) > 0.72) return "SPRUCE_LEAVES[persistent=true]";
            return null;
        }
        if (d > 6.2) { // garden
            if (way) return y == 1 && d < 7.2 ? "MUD_BRICK_STAIRS[facing=" + in + ",half=bottom]" : null;
            if (y != 1) { if (y == 2 && Math.abs(seg - 0.5) < 0.06 && Math.abs(d - 8.6) < 0.8) return "FLOWERING_AZALEA_LEAVES[persistent=true]"; return null; }
            if (Math.abs(seg - 0.5) < 0.06 && Math.abs(d - 8.6) < 0.8) return "FLOWERING_AZALEA_LEAVES[persistent=true]";
            double r = hash(x * 911 + z * 37, 822);
            return r < 0.12 ? "AZURE_BLUET" : r < 0.22 ? "CORNFLOWER" : r < 0.3 ? "LILY_OF_THE_VALLEY" : r < 0.36 ? "ALLIUM" : r < 0.44 ? "PINK_PETALS[flower_amount=3,facing=north]" : r < 0.8 ? "MOSS_CARPET" : null;
        }
        // the dais, one block up
        if (y == 1) {
            if (d > 5.3) return "POLISHED_DEEPSLATE";
            if (d > 4.2) return ax == az || ax == 0 || az == 0 ? "DARK_OAK_PLANKS" : "SPRUCE_PLANKS";
            if (d > 2.8) return ((int) Math.floor(a * 16 / (2 * Math.PI)) & 1) == 0 ? "RED_TERRACOTTA" : "GREEN_TERRACOTTA";
            if (d > 1.8) return "GOLD_BLOCK";
            return "CHISELED_QUARTZ_BLOCK";
        }
        if (d > 5.3) { // rail with lamps on the diagonals
            if (way) return null;
            if (ax == az) return y <= 4 ? "SPRUCE_FENCE" : y == 5 ? "LANTERN" : null;
            return y == 2 ? "SPRUCE_FENCE" : null;
        }
        if (y == 2 && d > 3.6 && d <= 4.2) return ((int) Math.floor(a * 24 / (2 * Math.PI)) & 1) == 0 ? "WHITE_CARPET" : "RED_CARPET";
        // the great Christmas tree, standing on the dais, with presents underneath
        if (y >= 2) { String t = xmasTree(x, y - 1, z, 24, 4.6, 7); if (t != null) return t; }
        for (int k = 0; k < 6; k++) { double pa = k * Math.PI / 3 + 0.3; int px = (int) Math.round(Math.cos(pa) * 2.9), pz = (int) Math.round(Math.sin(pa) * 2.9);
            if (x == px && z == pz) { String[] box = {"RED_WOOL", "LIME_WOOL", "LIGHT_BLUE_WOOL", "YELLOW_WOOL", "PURPLE_WOOL", "WHITE_WOOL"}, bow = {"YELLOW_CARPET", "RED_CARPET", "WHITE_CARPET", "RED_CARPET", "YELLOW_CARPET", "RED_CARPET"}; return y == 2 ? box[k] : y == 3 ? bow[k] : null; } }
        return null;
    }
    /** Irregular flagstones with dark joins: stones on a jittered grid, the join where two stones are about equally near. */
    static String flagstone(int x, int z) {
        double best = 1e9, second = 1e9; int pick = 0;
        int gx = Math.floorDiv(x, 4), gz = Math.floorDiv(z, 4);
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            int cx = gx + i, cz = gz + j; double px = cx * 4 + hash(cx * 92821 + cz, 801) * 4, pz = cz * 4 + hash(cx * 68903 + cz * 7, 802) * 4;
            double dd = Math.hypot(x + 0.5 - px, z + 0.5 - pz); if (dd < best) { second = best; best = dd; pick = cx * 31 + cz; } else if (dd < second) second = dd;
        }
        if (second - best < 0.7) return "MUD";
        double r = hash(pick, 803);
        return r < 0.34 ? "PACKED_MUD" : r < 0.58 ? "MUD_BRICKS" : r < 0.78 ? "BROWN_TERRACOTTA" : r < 0.92 ? "COARSE_DIRT" : "GRANITE";
    }
    /** A winding moss path round the plaza, between the fountain and the stalls. */
    static String garden(int x, int z, double d) {
        if (Math.abs(x) <= 2 || Math.abs(z) <= 2) return null; // the four main paths cross it
        double a = angle(x, z), wave = 17.5 + Math.sin(a * 3) * 2.2;
        double off = Math.abs(d - wave); if (off > 1.6) return null;
        return off < 0.8 ? "MOSS_BLOCK" : "ROOTED_DIRT";
    }
    /** Lamp posts, benches facing the fountain, flower beds and two big blossom trees. */
    private static String plazaProp(int x, int y, int z, double d, double a) {
        int ax = Math.abs(x), az = Math.abs(z);
        if (ax <= 3 || az <= 3) return null; // keep the main paths clear
        if (Math.abs(ax - PORTAL_X) <= 5 && z >= 2 && z <= 12) return null; // and the portals
        if (z <= -12 && z >= -20 && ax <= 10) return null; // and the hosts by spawn
        // flowers along the winding path
        double wave = 17.5 + Math.sin(a * 3) * 2.2;
        if (y == 1 && Math.abs(d - wave) < 0.8) { double r = hash(x * 911 + z * 37, 811); return r < 0.2 ? "SWEET_BERRY_BUSH[age=3]" : r < 0.3 ? "AZALEA" : r < 0.36 ? "LANTERN" : "SNOW[layers=1]"; }
        // lamp posts every 30 degrees on a ring, benches between them
        double seg = frac(a * 12 / (2 * Math.PI));
        if (Math.abs(d - 25.5) < 0.6 && Math.abs(seg - 0.5) < 0.03) { if (y <= 3) return "SPRUCE_FENCE"; if (y == 4) return "LANTERN"; return null; }
        if (Math.abs(d - 24.5) < 0.55 && (Math.abs(seg - 0.18) < 0.035 || Math.abs(seg - 0.82) < 0.035) && y == 1) {
            String out = ax > az ? (x > 0 ? "east" : "west") : (z > 0 ? "south" : "north");
            return "SPRUCE_STAIRS[facing=" + out + ",half=bottom]";
        }
        // two blossom trees on the town side of the plaza
        for (int side = -1; side <= 1; side += 2) { String t = xmasTree(x - side * 11, y, z - 21, 11, 3.4, side + 40); if (t != null) return t; }
        // candy canes on the four corners of the square
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) { String c = candyCane((x - sx * 19) * -sx, y, z - sz * 19, 1); if (c != null) return c; }
        return null;
    }

    /* ---------- big block letters in spawn, PvPHQ style ---------- */
    private static final java.util.Map<String, String[]> FONT = java.util.Map.of(
        "T", new String[]{"#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."},
        "I", new String[]{"#####", "..#..", "..#..", "..#..", "..#..", "..#..", "#####"},
        "E", new String[]{"#####", "#....", "#....", "####.", "#....", "#....", "#####"},
        "R", new String[]{"####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"},
        "N", new String[]{"#...#", "##..#", "##..#", "#.#.#", "#..##", "#..##", "#...#"},
        "A", new String[]{".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"},
        "O", new String[]{".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."},
        "P", new String[]{"####.", "#...#", "#...#", "####.", "#....", "#....", "#...."},
        "L", new String[]{"#....", "#....", "#....", "#....", "#....", "#....", "#####"},
        "Y", new String[]{"#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."});
    private static final java.util.Map<String, String[]> FONT2 = java.util.Map.of(
        "H", new String[]{"#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"},
        "S", new String[]{".####", "#....", "#....", ".###.", "....#", "....#", "####."},
        "Q", new String[]{".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#"});
    static final java.util.Map<Long, String> LETTERS = new java.util.HashMap<>();
    static long key(int x, int y, int z) { return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512); }
    /** A word in 5x7 letters, two blocks deep, read from spawn (looking +z): it runs from +x to -x. */
    private static void word(String text, int centreX, int baseY, int z, String front, String back) {
        int width = text.length() * 6 - 1, x0 = centreX + width / 2;
        for (int i = 0; i < text.length(); i++) {
            String[] g = FONT.getOrDefault(String.valueOf(text.charAt(i)), FONT2.get(String.valueOf(text.charAt(i))));
            for (int row = 0; row < 7; row++) for (int col = 0; col < 5; col++) if (g[row].charAt(col) == '#') {
                int x = x0 - i * 6 - col, y = baseY + 6 - row; LETTERS.put(key(x, y, z), front); LETTERS.put(key(x, y, z + 1), back);
            }
        }
    }
    static {
        word("PLAY", -PORTAL_X - 4, 11, PORTAL_Z, "RED_CONCRETE", "RED_NETHER_BRICKS");
        word("TRAIN", PORTAL_X + 4, 11, PORTAL_Z, "LIME_CONCRETE", "GREEN_CONCRETE");
        word("TIERS", 6, 30, 46, "WHITE_CONCRETE", "LIGHT_GRAY_CONCRETE"); word("HQ", -15, 30, 46, "RED_CONCRETE", "RED_NETHER_BRICKS");
    }

    private static String lobby(int x, int y, int z, double d) {
        int ax = Math.abs(x), az = Math.abs(z); double a = angle(x, z);
        String pit = pit(x, y, z); if (pit != null) return pit.isEmpty() ? null : pit;
        if (y >= 1) { String letter = LETTERS.get(key(x, y, z)); if (letter != null) return letter; }
        if (y >= 12) { String sl = sleigh(x, y, z); if (sl != null) return sl; }
        if (d >= 28.8 || (y >= 1 && d >= 28)) return rings(x, y, z, d, a, Math.min(ax, az));
        if (y < 0) return rock(x, y, z, d);
        boolean path = ax <= 2 && d > 9 || az <= 2 && d > 9;
        if (y == 0) {
            if (d < SHRINE + 0.6) return ax <= 1 || az <= 1 ? d > 6.2 ? "POLISHED_ANDESITE" : "PACKED_MUD" : d > SHRINE - 0.4 ? "MUD_BRICKS" : d > 6.2 ? "MOSS_BLOCK" : "PACKED_MUD";
            if (path && d < 28) return ax == 2 || az == 2 && ax > 2 ? "POLISHED_BLACKSTONE" : "SMOOTH_QUARTZ";
            if (band(d, 14) || band(d, 28)) return "GOLD_BLOCK";
            String g = garden(x, z, d); return g != null ? g : flagstone(x, z);
        }
        if (d < SHRINE + 0.6) return shrine(x, y, z, d, a, ax, az);
        String ped = pedestal(x, y, z); if (ped != null) return ped;
        // Two portals: ranked on one side, training on the other.
        if (az >= PORTAL_Z - 1 && z >= PORTAL_Z - 1 && z <= PORTAL_Z + 1) {
            int px = ax - PORTAL_X, w = Math.abs(px);
            if (w <= 4 && y <= 9) {
                boolean frame = w >= 3 && y <= 8 || y >= 7 && w + (y - 7) * 1.5 <= 5; boolean inside = w < 3 && y < 7;
                if (z == PORTAL_Z && inside) return x < 0 ? "RED_STAINED_GLASS" : "LIME_STAINED_GLASS";
                if (frame && !inside) return y == 9 ? "GOLD_BLOCK" : w == 3 && y % 3 == 0 ? "SEA_LANTERN" : x < 0 ? "POLISHED_BLACKSTONE_BRICKS" : "STONE_BRICKS";
            }
        }
        return plazaProp(x, y, z, d, a);
    }

    /* ---------- round the plaza: the colonnade, the canal, two terraces with towers, then snowy hills up into the mountains ---------- */
    static final double CL = 34.5, CANAL_IN = 39.5, CANAL_OUT = 42.5, T1 = 44.5, T2 = 66.5, HILLS = 78;
    static final int T1_Y = 3, T2_Y = 7;
    static final int[][] TOWERS = {{37, 37}, {-37, 37}, {37, -37}, {-37, -37}};
    private static final int[][] COLS, SNOWMEN;
    static {
        List<int[]> c = new ArrayList<>(); for (int k = 0; k < 24; k++) { double t = Math.toRadians(7.5 + 15 * k); int cx = (int) Math.round(Math.cos(t) * CL), cz = (int) Math.round(Math.sin(t) * CL); if (Math.min(Math.abs(cx), Math.abs(cz)) >= 8) c.add(new int[]{cx, cz}); }
        COLS = c.toArray(new int[0][]);
        SNOWMEN = new int[8][]; for (int k = 0; k < 8; k++) { double t = Math.toRadians(22.5 + 45 * k); SNOWMEN[k] = new int[]{(int) Math.round(Math.cos(t) * 51), (int) Math.round(Math.sin(t) * 51)}; }
    }
    /** How high the ground is here: flat to the first terrace wall, then up in steps, then rolling hills that climb into the mountains. */
    static int ground(int x, int z, double d, int across) {
        if (d < T1) return 0;
        boolean path = across <= 2 && d < HILLS;
        if (d < T2) return path ? Math.min(T1_Y, (int) (d - T1) + 1) : T1_Y;
        if (d < HILLS) return path ? Math.min(T2_Y, T1_Y + (int) (d - T2) + 1) : T2_Y;
        if (castleGround(x, z)) return T2_Y;
        double k = Math.min(1, (d - HILLS) / 10);
        int h = Math.min(72, T2_Y + (int) ((d - HILLS) * 0.45 + k * noise(x, z, 9, 501) * 7) + peak(x, z));
        int away = Math.max(0, Math.max(Math.abs(x) - 35, Math.max(74 - z, z - 125))); // slope gently down to the castle instead of a sheer cut
        return Math.min(h, T2_Y + (int) (away * 0.7 + Math.pow(Math.max(0, away - 12), 2) * 0.2 + noise(x, z, 6, 502) * Math.min(6, away * 0.4)));
    }
    private static String rings(int x, int y, int z, double d, double a, int across) {
        boolean path = across <= 2 && d < HILLS || Math.abs(x) <= 2 && z > 0 && z <= 93;
        if (d >= CANAL_IN && d < CANAL_OUT && across > 3) { // the canal, lit from below, with ice floes and lily pads
            boolean ice = hash(x * 37 + z * 11, 520) > 0.93;
            if (y == 0) return ice ? "ICE" : "WATER";
            if (y == -1) return "WATER";
            if (y == -2) return hash(x * 13 + z * 71, 521) > 0.9 ? "SEA_LANTERN" : "DARK_PRISMARINE";
            if (y < -2) return rock(x, y, z, d);
            return y == 1 && !ice && hash(x * 91 + z * 7, 522) > 0.93 ? "LILY_PAD" : null;
        }
        if (y < 0) return rock(x, y, z, d);
        String t = tower(x, y, z); if (t == null) t = castle(x, y, z); if (t == null) t = stall(x, y, z); if (t != null) return t.isEmpty() ? null : t;
        if (d < T1) {
            if (y == 0) {
                if (path) return across == 2 ? "POLISHED_BLACKSTONE" : "SMOOTH_QUARTZ";
                if (across == 3) return "POLISHED_ANDESITE";
                if (d >= 31.5 && d < 37.5) return band(d, 31.5) || band(d, 37.3) ? "CHISELED_STONE_BRICKS" : (((int) Math.floor(a * CL / 2) + (int) Math.floor(d)) & 1) == 0 ? "CALCITE" : "POLISHED_ANDESITE";
                double r = hash(x * 53 + z * 29, 523); return r < 0.18 ? "MOSSY_STONE_BRICKS" : r < 0.26 ? "CRACKED_STONE_BRICKS" : "STONE_BRICKS";
            }
            String c = cloister(y, x, z, d, a, across); if (c != null) return c.isEmpty() ? null : c;
            if (path && y == 1 && d > T1 - 1.5) { boolean alongX = Math.abs(x) >= Math.abs(z); int nx = alongX ? x + Integer.signum(x) : x, nz = alongX ? z : z + Integer.signum(z); if (ground(nx, nz, Math.hypot(nx, nz), Math.min(Math.abs(nx), Math.abs(nz))) > 0) return "POLISHED_ANDESITE_STAIRS[facing=" + (alongX ? x > 0 ? "east" : "west" : z > 0 ? "south" : "north") + ",half=bottom]"; }
            if (d >= T1 - 1 && across > 3 && Math.floorMod((int) Math.floor(a * T1), 7) == 0) return y <= T1_Y ? "POLISHED_ANDESITE" : y == T1_Y + 1 ? "LANTERN" : null; // pillars on the lower terrace wall
            if (across > 3 && d >= CANAL_OUT && d < CANAL_OUT + 1 && Math.floorMod((int) Math.floor(a * CANAL_OUT), 10) == 0) return y <= 2 ? "STONE_BRICK_WALL" : y == 3 ? "LANTERN" : null; // lamps along the canal
            if (y == 1 && across > 3 && (d >= CANAL_IN - 1 && d < CANAL_IN || d >= CANAL_OUT && d < CANAL_OUT + 1)) return "POLISHED_ANDESITE_SLAB[type=bottom]";
            if (across == 3 && d >= CANAL_IN - 1 && d < CANAL_OUT + 1) return y == 1 ? "QUARTZ_BRICKS" : y == 2 && (d < CANAL_IN - 0.4 || d >= CANAL_OUT + 0.4) ? "LANTERN" : null; // bridge rails
            if (y == 1 && !path && d > 38 && hash(x * 7 + z * 3, 524) > 0.85) return "SNOW[layers=1]";
            return null;
        }
        int h = ground(x, z, d, across);
        boolean wall = !path && (d >= T1 && d < T1 + 1.2 || d >= T2 && d < T2 + 1.2);
        if (y < h) {
            if (wall) { double r = hash(x * 31 + y * 17 + z * 7, 530); return r < 0.2 ? "MOSSY_STONE_BRICKS" : r < 0.3 ? "CRACKED_STONE_BRICKS" : (y & 3) == 0 ? "POLISHED_ANDESITE" : "STONE_BRICKS"; }
            if (d >= HILLS && y < h - 3) { double r = noise(x + y * 3, z - y * 2, 6, 311); return r > 0.72 ? "PACKED_ICE" : r > 0.55 ? "ANDESITE" : r > 0.42 ? "TUFF" : "STONE"; }
            return "DIRT";
        }
        double rk = rink(x, z);
        if (rk <= 1.3 && d > T1 + 3) { // the ice rink
            if (y == h) return rk <= 0.82 ? "ICE" : rk <= 1 ? "PACKED_ICE" : "POLISHED_ANDESITE";
            if (rk > 1 && Math.abs(x) > 2) { boolean lamp = hash(x * 7 + z * 13, 554) > 0.82; return y == h + 1 ? "SPRUCE_FENCE" : y == h + 2 && lamp ? "LANTERN" : null; }
            return null;
        }
        if (y == h) {
            if (path) return across == 2 ? "STONE_BRICKS" : "POLISHED_ANDESITE";
            if (wall) return "POLISHED_ANDESITE";
            if (d >= HILLS) {
                int steep = 0; for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { int nx = x + o[0], nz = z + o[1]; steep = Math.max(steep, h - ground(nx, nz, Math.hypot(nx, nz), Math.min(Math.abs(nx), Math.abs(nz)))); }
                if (steep >= 3) return noise(x, z, 3, 312) > 0.5 ? "STONE" : "ANDESITE";
                if (h > 34) return "SNOW_BLOCK";
            }
            return surface(x, z);
        }
        int dy = y - h;
        if (!path && d >= T2 - 1 && d < T2 && Math.floorMod((int) Math.floor(a * T2), 7) == 0) return y <= T2_Y ? "POLISHED_ANDESITE" : y == T2_Y + 1 ? "LANTERN" : null; // pillars on the upper terrace wall
        if (path) { // stairs up each terrace, and lamp posts at the top
            boolean alongX = Math.abs(x) >= Math.abs(z); int nx = alongX ? x + Integer.signum(x) : x, nz = alongX ? z : z + Integer.signum(z);
            if (dy == 1 && ground(nx, nz, Math.hypot(nx, nz), Math.min(Math.abs(nx), Math.abs(nz))) > h) return "POLISHED_ANDESITE_STAIRS[facing=" + (alongX ? x > 0 ? "east" : "west" : z > 0 ? "south" : "north") + ",half=bottom]";
            return null;
        }
        if (across == 3 && d < HILLS && Math.floorMod((int) d, 8) == 0 && !wall && rink(x, z) > 1.4) return dy <= 3 ? "SPRUCE_FENCE" : dy == 4 ? "LANTERN" : null;
        if (wall) { if (dy != 1) return null; return Math.floorMod((int) Math.floor(a * d), 9) == 0 ? "LANTERN" : hash(x * 71 + z * 13, 531) > 0.3 ? "SPRUCE_LEAVES[persistent=true]" : null; } // hedge along the top of each wall
        if (across == 4 && dy == 1 && d > T1 + 4 && d < HILLS && !nearStall(x, z) && rink(x, z) > 1.6 && Math.floorMod((int) d, 8) >= 3 && Math.floorMod((int) d, 8) <= 4)
            return "SPRUCE_STAIRS[facing=" + (Math.abs(x) >= Math.abs(z) ? z > 0 ? "south" : "north" : x > 0 ? "east" : "west") + ",half=bottom]"; // benches facing the path
        String s = snowman(x, y, z); if (s != null) return s;
        s = tree(x, y, z); if (s != null) return s;
        s = boulder(x, y, z); if (s != null) return s;
        s = bush(x, y, z, dy); if (s != null) return s;
        if (dy == 1 && h <= 40) { double p = hash(x * 131 + z * 71, 576); if (p > 0.975 && h < 30) return p > 0.99 ? "SWEET_BERRY_BUSH[age=3]" : "FERN"; return "SNOW[layers=" + (1 + (int) (noise(x, z, 5, 77) * 2.2)) + "]"; }
        return null;
    }
    /** The colonnade round the plaza: candy-cane pillars, arches, garlands and lanterns, with a tall gate on each path. "" for kept-open air. */
    private static String cloister(int y, int x, int z, double d, double a, int across) {
        if (d < 32.4 || d > 36.6 || y < 1 || y > 15) return null;
        if (across <= 6) {
            if (d < 33 || d >= 36) return null;
            if (across >= 4) return y <= 13 ? y == 7 || y == 13 ? "GOLD_BLOCK" : y == 1 ? "POLISHED_DEEPSLATE" : y % 4 == 0 ? "CHISELED_DEEPSLATE" : "DEEPSLATE_BRICKS" : y == 14 && across == 5 ? "LANTERN" : null;
            int top = across == 3 ? 10 : 11;
            if (y > top && y <= 13) return across == 0 && y == 12 ? "GOLD_BLOCK" : "DEEPSLATE_BRICKS";
            if (y == top && across == 2 && d >= 34 && d < 35) return "LANTERN[hanging=true]";
            if (across == 0 && d >= 34 && d < 35) return y == 14 ? "GOLD_BLOCK" : y == 15 ? "LANTERN" : null;
            return null;
        }
        for (int[] c : COLS) {
            int dx = x - c[0], dz = z - c[1]; double q = Math.hypot(dx, dz); if (q > 1.6) continue;
            if (y == 1 || y == 8) return "POLISHED_DEEPSLATE";
            if (y == 10 && q < 0.5) return "LANTERN";
            if (y == 9) return "POLISHED_BLACKSTONE_BRICKS";
            if (q > 1.3 || y > 8) return null;
            if (q < 0.5) return "QUARTZ_PILLAR";
            int arm = dx == 1 ? 0 : dz == 1 ? 1 : dx == -1 ? 2 : 3; return (y + arm) % 4 < 2 ? "RED_CONCRETE" : "SMOOTH_QUARTZ";
        }
        if (d < 33.4 || d >= 35.6) return null;
        if (y == 9) return "POLISHED_BLACKSTONE_BRICKS";
        if (y == 10) return (d < 34 || d >= 35) && (Math.floorMod((int) Math.floor(a * CL), 2) == 0) ? "POLISHED_BLACKSTONE" : null;
        double seg = frac((a - Math.toRadians(7.5)) / Math.toRadians(15)); int open = 5 + (int) Math.round(3 * Math.sin(Math.PI * seg));
        if (y == 8 && d < 34 && open < 8) return hash(x * 17 + z * 29, 532) > 0.78 ? LIGHTS[(int) (hash(x + z * 3, 533) * LIGHTS.length)] : "SPRUCE_LEAVES[persistent=true]"; // garland
        if (y > open && y <= 8) return y == open + 1 ? "SMOOTH_QUARTZ" : "QUARTZ_BRICKS";
        if (y == 8 && Math.abs(seg - 0.5) < 0.06 && d >= 34 && d < 35) return "LANTERN[hanging=true]";
        return null;
    }
    /** Four watchtowers on the first terrace: stone with dark bands, warm windows, battlements and a snowy red spire. "" inside. */
    private static String tower(int x, int y, int z) { for (int[] t : TOWERS) { String s = towerAt(x, y, z, t[0], t[1], T1_Y, 4.5, 20); if (s != null) return s; } return null; }
    private static String towerAt(int x, int y, int z, int tx, int tz, int base, double R, int wallH) {
        {
            int[] t = {tx, tz}; int dx = x - t[0], dz = z - t[1]; double q = Math.hypot(dx, dz); if (q > R + 1.6) return null;
            int ly = y - base; if (ly < 1 || ly > wallH + 13) return null;
            double ang = Math.atan2(dz, dx), toMiddle = Math.atan2(-t[1], -t[0]), off = Math.abs(Math.atan2(Math.sin(ang - toMiddle), Math.cos(ang - toMiddle)));
            if (ly <= wallH) {
                int mid = wallH / 2;
                if (q > R && ly == mid && q <= R + 1.2) return "SPRUCE_SLAB[type=top]"; // balcony
                if (q > R + 0.4 && ly == mid + 1 && q <= R + 1.2) return "SPRUCE_FENCE";
                if (q > R) return ly <= 2 && q <= R + 0.9 ? off < 0.32 ? "" : "POLISHED_ANDESITE" : null; // plinth
                if (q <= R - 1) return "";
                if (ly <= 3 && off < 0.3) return ""; // doorway facing spawn
                if (ly % 6 == 0) return "POLISHED_DEEPSLATE";
                if ((ly % 6 == 3 || ly % 6 == 4) && Math.abs(frac((ang + Math.PI) / (Math.PI / 2)) - 0.5) < 0.09) return "YELLOW_STAINED_GLASS";
                double r = hash(x * 31 + y * 17 + z * 7, 534); return r < 0.18 ? "MOSSY_STONE_BRICKS" : r < 0.27 ? "CRACKED_STONE_BRICKS" : "STONE_BRICKS";
            }
            if (ly == wallH + 1) return q <= R + 1.3 ? "POLISHED_DEEPSLATE" : null;
            if (ly == wallH + 2 && q > R + 0.2 && q <= R + 1.3) return Math.floorMod((int) Math.floor(ang * 6), 2) == 0 ? "DEEPSLATE_BRICKS" : Math.floorMod((int) Math.floor(ang * 6), 4) == 1 ? "LANTERN" : "";
            double rr = (R - 0.2) * (1 - (ly - wallH - 2) / 10.0);
            if (ly >= wallH + 2 && ly <= wallH + 11 && q <= rr) return q > rr - 1.3 ? (ly - wallH - 2) % 3 == 2 ? "SNOW_BLOCK" : "RED_NETHER_BRICKS" : "";
            if (q < 0.5 && ly == wallH + 12) return "GOLD_BLOCK";
            if (q < 0.5 && ly == wallH + 13) return "LANTERN";
            return "";
        }
    }
    /* ---------- the castle on the hill ahead of spawn, the Christmas market and the ice rink ---------- */
    static final int CX = 28, CZ0 = 80, CZ1 = 118;
    static boolean castleGround(int x, int z) { return Math.abs(x) <= 35 && z >= 74 && z <= 125; }
    private static String wallStone(int x, int y, int z) { double r = hash(x * 31 + y * 17 + z * 7, 550); return r < 0.18 ? "MOSSY_STONE_BRICKS" : r < 0.27 ? "CRACKED_STONE_BRICKS" : "STONE_BRICKS"; }
    /** "" for air inside, null when this isn't part of the castle. */
    private static String castle(int x, int y, int z) {
        int ax = Math.abs(x); if (ax > CX + 7 || z < CZ0 - 7 || z > CZ1 + 7) return null;
        int ly = y - T2_Y; if (ly < 1) return null;
        for (int sx = -1; sx <= 1; sx += 2) for (int zc : new int[]{CZ0, CZ1}) { String t = towerAt(x, y, z, sx * CX, zc, T2_Y, 4.5, 22); if (t != null) return t; }
        String g = towerAt(x, y, z, 0, 107, T2_Y, 5.5, 36); if (g != null) return g; // the great tower, through the hall roof
        // gatehouse: two square towers either side of the gate
        if (ax >= 4 && ax <= 8 && z >= CZ0 - 3 && z <= CZ0 + 2) {
            boolean shell = ax == 4 || ax == 8 || z == CZ0 - 3 || z == CZ0 + 2;
            if (ly <= 15) return !shell ? "" : ly == 8 || ly == 15 ? "POLISHED_DEEPSLATE" : ly <= 2 ? "DEEPSLATE_BRICKS" : (ly == 11 || ly == 12) && (ax == 6 || z == CZ0 - 1) && (ax == 6 ? z == CZ0 - 3 : ax == 8) ? "YELLOW_STAINED_GLASS" : wallStone(x, y, z);
            if (ly == 16) return shell && ((x + z) & 1) == 0 ? "DEEPSLATE_BRICKS" : shell && (ax == 4 || ax == 8) && (z == CZ0 - 3 || z == CZ0 + 2) ? "LANTERN" : null;
            return null;
        }
        // the gate arch between them, with lanterns and a gold keystone
        if (ax <= 3 && z >= CZ0 - 3 && z <= CZ0 + 2) {
            int top = ax == 3 ? 6 : 7;
            if (ly <= top) return ly == top && ax == 2 && z == CZ0 - 1 ? "LANTERN[hanging=true]" : "";
            if (ly <= 13) return ly == 8 && ax == 0 ? "GOLD_BLOCK" : ly == 13 ? "POLISHED_DEEPSLATE" : wallStone(x, y, z);
            if (ly == 14) return ((x + z) & 1) == 0 ? "DEEPSLATE_BRICKS" : null;
            return null;
        }
        // curtain wall, two thick, with a walkway and battlements
        boolean side = ax >= CX - 1 && ax <= CX && z >= CZ0 && z <= CZ1, end = (z >= CZ0 && z <= CZ0 + 1 || z >= CZ1 - 1 && z <= CZ1) && ax <= CX;
        if (side || end) {
            if (ly <= 10) return ly <= 2 ? "DEEPSLATE_BRICKS" : ly == 10 ? "POLISHED_ANDESITE" : wallStone(x, y, z);
            boolean outer = side ? ax == CX : z == CZ0 || z == CZ1;
            if (ly == 11 && outer) return ((side ? z : x) & 1) == 0 ? "STONE_BRICKS" : Math.floorMod(side ? z : x, 8) == 1 ? "LANTERN" : null;
            return null;
        }
        // the great hall
        if (ax <= 14 && z >= 92 && z <= 112) {
            boolean edge = ax >= 13 || z <= 93 || z >= 111; int wallTop = 16; double roof = wallTop + (14.5 - ax) * 0.8;
            if (ly <= wallTop) {
                if (!edge) return ly == wallTop && (ax & 3) == 0 ? "DARK_OAK_LOG[axis=z]" : ly % 8 == 0 && (z & 7) == 0 ? "LANTERN[hanging=true]" : "";
                if (z <= 93 && ax <= 2 && ly <= 5) return ly == 5 ? ax == 0 ? "GOLD_BLOCK" : "CHISELED_STONE_BRICKS" : ""; // door
                if (ly <= 1) return "DEEPSLATE_BRICKS";
                if (ly % 6 == 0) return "POLISHED_DEEPSLATE";
                boolean win = ly % 6 >= 2 && ly % 6 <= 4 && (ax >= 13 ? Math.floorMod(z, 4) == 0 && z > 94 && z < 110 : (ax & 3) == 0 && ax > 2 && ax < 12);
                if (win) return "YELLOW_STAINED_GLASS";
                if ((ax == 14 && Math.floorMod(z, 4) == 2) || ((z == 92 || z == 112) && (ax & 3) == 2)) return "POLISHED_ANDESITE"; // buttress lines
                return wallStone(x, y, z);
            }
            if (ly <= roof + 0.5) {
                if (ly > roof - 0.6) return hash(x * 13 + z * 7, 551) > 0.45 ? "SNOW_BLOCK" : "RED_NETHER_BRICKS";
                if (ly > roof - 1.6) return "RED_NETHER_BRICKS";
                if (z <= 93 || z >= 111) { // gable ends, with a rose window at the front
                    double rd = Math.hypot(x, ly - (wallTop + 5));
                    if (z <= 93 && rd < 3.6) return rd < 1.2 ? "GOLD_BLOCK" : rd < 2.5 ? (Math.floorMod((int) Math.floor(Math.atan2(ly - wallTop - 5, x) * 4 / Math.PI), 2) == 0 ? "RED_STAINED_GLASS" : "YELLOW_STAINED_GLASS") : "CHISELED_STONE_BRICKS";
                    return wallStone(x, y, z);
                }
                return "";
            }
            return null;
        }
        // courtyard: two Christmas trees by the path, lamp posts along it
        for (int sx = -1; sx <= 1; sx += 2) { String t = xmasTree(x - sx * 16, ly, z - 86, 11, 3.6, sx + 70); if (t != null) return t; }
        if (ax == 4 && z > CZ0 + 3 && z < 92 && Math.floorMod(z, 4) == 0) return ly <= 3 ? "SPRUCE_FENCE" : ly == 4 ? "LANTERN" : null;
        return null;
    }
    /** Market stalls on both sides of the east and west paths on the first terrace. */
    private static final String[] STALL_TOPS = {"RED_WOOL", "LIME_WOOL", "RED_WOOL", "LIGHT_BLUE_WOOL", "RED_WOOL", "YELLOW_WOOL"};
    private static final String[] GOODS = {"CAKE", "LANTERN", "RED_CANDLE[candles=3,lit=true]", "PUMPKIN", "GREEN_CANDLE[candles=2,lit=true]", "DECORATED_POT", "BEEHIVE"};
    private static String stall(int x, int y, int z) {
        int ax = Math.abs(x), across = Math.abs(z); if (ax <= across || across < 4 || across > 8) return null;
        int at = -1, i = 0; for (int c : new int[]{50, 56, 62}) { if (Math.abs(ax - c) <= 2) at = c; if (at < 0) i++; } if (at < 0) return null;
        int la = ax - at, dy = y - T1_Y; if (dy < 1 || dy > 5) return null;
        String top = STALL_TOPS[(i * 2 + (z > 0 ? 1 : 0) + (x > 0 ? 3 : 0)) % STALL_TOPS.length], stripe = Math.floorMod(la, 2) == 0 ? top : "WHITE_WOOL";
        if (dy == 4) return across >= 4 ? stripe : null;
        if (dy == 5) return across >= 6 && across <= 7 ? stripe : null;
        if (across == 4) return null;
        if (Math.abs(la) == 2 && (across == 5 || across == 8)) return "SPRUCE_LOG";
        if (across == 8) return "SPRUCE_PLANKS";
        if (across == 5 && dy == 1) return "STRIPPED_SPRUCE_LOG[axis=x]";
        if (across == 5 && dy == 2) { double h = hash(x * 41 + z * 17, 552); return h > 0.35 ? GOODS[(int) (hash(x * 7 + z, 553) * GOODS.length)] : null; }
        if (across == 7 && dy == 1 && (la & 1) == 0) return "BARREL[facing=up]";
        return "";
    }
    static boolean nearStall(int x, int z) { int ax = Math.abs(x), az = Math.abs(z); if (ax <= az || az > 11) return false; for (int c : new int[]{50, 56, 62}) if (Math.abs(ax - c) <= 4) return true; return false; }
    /** An ice rink behind spawn, on the first terrace, fenced and lit. */
    static double rink(int x, int z) { double u = x / 13.0, v = (z + 56) / 7.0; return u * u + v * v; }
    /* ---------- Santa's sleigh and reindeer flying over spawn, and pedestals under the hosts ---------- */
    static final int SX = 10, SY = 18, SZ = 26;
    private static final String[] GIFTS = {"LIME_WOOL", "LIGHT_BLUE_WOOL", "YELLOW_WOOL", "PURPLE_WOOL", "ORANGE_WOOL", "PINK_WOOL", "CYAN_WOOL"};
    /** One reindeer mid-gallop, head towards -x, from the middle of its body. */
    private static String reindeer(int dx, int dy, int dz) {
        if (dx < -8 || dx > 4 || dy < -4 || dy > 8 || Math.abs(dz) > 3) return null;
        double e = (dx / 2.4) * (dx / 2.4) + (dy / 1.2) * (dy / 1.2) + (dz / 1.1) * (dz / 1.1);
        if (e <= 1) return dx == -1 ? dy >= 1 ? "GOLD_BLOCK" : "RED_WOOL" : dy <= -1 ? "WHITE_TERRACOTTA" : "BROWN_TERRACOTTA";
        if (dx == 3 && dy == 1 && dz == 0) return "WHITE_WOOL"; // tail
        if (Math.abs(dz) == 1 && (dx == -2 && dy == -2 || dx == 2 && dy == -2)) return "BROWN_TERRACOTTA"; // legs stretched out
        if (Math.abs(dz) == 1 && (dx == -3 && dy == -3 || dx == 3 && dy == -3)) return "BLACK_TERRACOTTA"; // hooves
        if (dz == 0 && (dx == -3 && (dy == 1 || dy == 2) || dx == -4 && dy == 2 || dx == -5 && dy == 2 || dx == -4 && dy == 3 || dx == -5 && dy == 3)) return "BROWN_TERRACOTTA"; // neck and head
        if (dx == -3 && dy == 0 && dz == 0) return "GOLD_BLOCK"; // collar bell
        if (dx == -5 && dy == 3 && Math.abs(dz) == 1) return "BLACK_CONCRETE"; // eyes
        if (dx == -4 && dy == 3 && Math.abs(dz) == 1) return "BROWN_TERRACOTTA"; // ears
        if (dx == -6 && dy == 2 && dz == 0) return "WHITE_TERRACOTTA";
        if (dx == -7 && dy == 2 && dz == 0) return "BLACK_TERRACOTTA";
        int s = Integer.signum(dz), a = Math.abs(dz);
        if (s != 0 && (dx == -4 && dy == 4 && a == 1 || dx == -4 && dy == 5 && a == 1 || dx == -4 && dy == 6 && a == 2 || dx == -5 && dy == 6 && a == 1 || dx == -4 && dy == 7 && a == 3 || dx == -3 && dy == 7 && a == 2)) return "STRIPPED_SPRUCE_LOG"; // antlers
        return null;
    }
    private static String sleigh(int x, int y, int z) {
        int dx = x - SX, dy = y - SY, dz = z - SZ;
        if (dx < -24 || dx > 9 || dy < -4 || dy > 8 || Math.abs(dz) > 5) return null;
        for (int c : new int[]{-6, -15}) for (int s = -1; s <= 1; s += 2) { String r = reindeer(dx - c, dy, dz - 2 * s); if (r != null) return r; }
        if (dz == 0 && dy == -1 && dx >= -16 && dx <= 0) return "STRIPPED_DARK_OAK_LOG[axis=x]"; // shaft between the pairs
        if (dz == 0 && dy == 0 && (dx == -7 || dx == -16)) return "RED_WOOL"; // harness bar
        if (dx < -1 || dx > 8 || Math.abs(dz) > 2) return null;
        int az = Math.abs(dz);
        if (dy == -2 && az == 2 && dx >= 0) return "GOLD_BLOCK"; // runners
        if (dx == -1 && az == 2 && (dy == -1 || dy == 0)) return "GOLD_BLOCK"; // curled up at the front
        if (dy == -1 && az == 2 && (dx == 2 || dx == 6)) return "DARK_OAK_FENCE";
        if (dx == 0 && dy == 3 && az == 2) return "LANTERN";
        if (dx == -1) return null;
        if (dy == 0) return "RED_CONCRETE";
        if (dx == 8) return dy <= 2 ? "RED_CONCRETE" : dy == 3 ? "GOLD_BLOCK" : null;
        if (dx == 0) return dy == 1 ? "RED_CONCRETE" : dy == 2 ? "GOLD_BLOCK" : null;
        if (az == 2) return dy == 1 ? "RED_CONCRETE" : dy == 2 ? "GOLD_BLOCK" : null;
        if (dx >= 6 && dy == 1) return "RED_WOOL"; // seat
        if (dx == 5 && dy <= 2 || dx == 4 && dz == 0 && dy == 3) return "BROWN_WOOL"; // sack
        if (dx <= 3 && (dy == 1 || dy == 2 && hash(x * 13 + z * 7, 560) > 0.45)) return GIFTS[(int) (hash(x * 31 + y * 7 + z, 561) * GIFTS.length)]; // presents
        return null;
    }
    static final int[][] HOSTS = {{-12, 5}, {12, 5}, {-6, -17}, {7, -17}};
    private static final String[] HOST_TRIM = {"RED", "LIME", "GREEN", "YELLOW"};
    /** A two-step round pedestal under each host, with lantern posts and a coloured trim. The host stands on top (floor + 3). */
    private static String pedestal(int x, int y, int z) {
        if (y > 3) return null;
        for (int i = 0; i < HOSTS.length; i++) {
            int dx = x - HOSTS[i][0], dz = z - HOSTS[i][1]; double q = Math.hypot(dx, dz); if (q > 3.1) continue;
            if (Math.abs(dx) == 2 && Math.abs(dz) == 2) return y <= 2 ? "SPRUCE_FENCE" : "LANTERN";
            if (y == 1) return q > 2.6 ? null : q > 2.0 ? (dx == 0 || dz == 0 ? "GOLD_BLOCK" : "POLISHED_BLACKSTONE_BRICKS") : "POLISHED_DEEPSLATE";
            if (y == 2) return q <= 1.6 ? dx == 0 && dz == 0 ? "CHISELED_QUARTZ_BLOCK" : Math.abs(dx) == 1 && Math.abs(dz) == 1 ? "QUARTZ_PILLAR" : "SMOOTH_QUARTZ" : q <= 2.6 ? HOST_TRIM[i] + "_CARPET" : null;
            return null;
        }
        return null;
    }
    /* ---------- the small stuff: ground, rocks, bushes ---------- */
    private static String surface(int x, int z) {
        double n = noise(x, z, 6, 570), m = noise(x + 400, z, 3, 571);
        if (m > 0.86) return "COARSE_DIRT"; if (m < 0.1) return "PODZOL[snowy=true]"; if (n > 0.68 && m > 0.62) return "MOSS_BLOCK";
        return n > 0.5 ? "SNOW_BLOCK" : "GRASS_BLOCK[snowy=true]";
    }
    private static final String[] STONES = {"COBBLESTONE", "MOSSY_COBBLESTONE", "ANDESITE", "STONE", "TUFF"};
    /** Rocks half sunk in the snow. */
    private static String boulder(int x, int y, int z) {
        int cx = Math.floorDiv(x, 13), cz = Math.floorDiv(z, 13);
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            int gx = cx + i, gz = cz + j; if (hash(gx * 6151 + gz, 580) < 0.5) continue;
            int bx = gx * 13 + 2 + (int) (hash(gx * 29 + gz * 3, 581) * 9), bz = gz * 13 + 2 + (int) (hash(gx * 7 + gz * 37, 582) * 9);
            if (Math.abs(x - bx) > 3 || Math.abs(z - bz) > 3) continue;
            double bd = Math.hypot(bx, bz); if (!treeSpot(bx, bz, bd)) continue;
            int gh = ground(bx, bz, bd, Math.min(Math.abs(bx), Math.abs(bz))), dy = y - gh; if (dy < 1 || dy > 3) continue;
            double r = 1.2 + hash(gx + gz * 13, 583) * 1.3, q = Math.hypot(x - bx, z - bz), v = (dy - 0.2) / (r * 0.7);
            if ((q / r) * (q / r) + v * v <= 1) return STONES[(int) (hash(x * 11 + y * 5 + z * 3, 584) * STONES.length)];
        }
        return null;
    }
    /** Little snowy bushes. */
    private static String bush(int x, int y, int z, int dy) {
        if (dy < 1 || dy > 2) return null;
        int cx = Math.floorDiv(x, 5), cz = Math.floorDiv(z, 5);
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            int gx = cx + i, gz = cz + j; if (hash(gx * 3571 + gz, 585) < 0.72) continue;
            int bx = gx * 5 + 1 + (int) (hash(gx * 17 + gz * 5, 586) * 3), bz = gz * 5 + 1 + (int) (hash(gx * 3 + gz * 23, 587) * 3);
            double q = Math.hypot(x - bx, z - bz); if (q > 1.5) continue;
            double bd = Math.hypot(bx, bz); if (bd < T1 + 2 || Math.min(Math.abs(bx), Math.abs(bz)) <= 5 || Math.abs(bd - T2) < 2 || nearStall(bx, bz) || rink(bx, bz) < 1.6 || Math.abs(bx) <= 40 && bz >= 68 && bz <= 130) continue;
            boolean big = hash(gx + gz * 7, 588) > 0.55;
            if (dy == 1 && (q < 0.5 || big && q <= 1)) { double t = hash(gx * 5 + gz, 589); return t < 0.55 ? "SPRUCE_LEAVES[persistent=true]" : t < 0.85 ? "AZALEA_LEAVES[persistent=true]" : "FLOWERING_AZALEA_LEAVES[persistent=true]"; }
            if (dy == 2 && q < 0.5) return "SNOW[layers=2]";
        }
        return null;
    }
    /** Snowmen on carved pedestals round the first terrace, looking at spawn. */
    private static String snowman(int x, int y, int z) {
        for (int[] s : SNOWMEN) {
            int dx = x - s[0], dz = z - s[1]; if (Math.abs(dx) > 1 || Math.abs(dz) > 1) continue;
            int dy = y - T1_Y; boolean mid = dx == 0 && dz == 0, corner = dx != 0 && dz != 0;
            if (dy == 1) return mid ? "GOLD_BLOCK" : corner ? "POLISHED_DEEPSLATE" : "CHISELED_QUARTZ_BLOCK";
            if (dy == 2) return mid ? "SNOW_BLOCK" : corner ? "LANTERN" : null;
            if (dy == 3 && mid) return "SNOW_BLOCK";
            if (dy == 4 && mid) return "CARVED_PUMPKIN[facing=" + (Math.abs(s[0]) > Math.abs(s[1]) ? s[0] > 0 ? "west" : "east" : s[1] > 0 ? "north" : "south") + "]";
            return null;
        }
        return null;
    }
    private static boolean treeSpot(int tx, int tz, double td) {
        if (td < T1 + 3.5 || Math.abs(td - T2) < 3.5 || td > LOBBY_RADIUS - 3 || Math.min(Math.abs(tx), Math.abs(tz)) <= 6) return false;
        if (Math.abs(tx) <= 40 && tz >= 68 && tz <= 130 || nearStall(tx, tz) || rink(tx, tz) < 1.8) return false;
        for (int[] t : TOWERS) if (Math.hypot(tx - t[0], tz - t[1]) < 9.5) return false;
        for (int[] s : SNOWMEN) if (Math.hypot(tx - s[0], tz - s[1]) < 5) return false;
        return true;
    }
    /** Decorated Christmas trees on the first terrace, snowy spruces further out. */
    private static String tree(int x, int y, int z) {
        int cx = Math.floorDiv(x, 8), cz = Math.floorDiv(z, 8);
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            int gx = cx + i, gz = cz + j; if (hash(gx * 7919 + gz, 540) < 0.42) continue;
            int tx = gx * 8 + 1 + (int) (hash(gx * 31 + gz * 17, 541) * 6), tz = gz * 8 + 1 + (int) (hash(gx * 13 + gz * 71, 542) * 6);
            if (Math.abs(x - tx) > 5 || Math.abs(z - tz) > 5) continue;
            double td = Math.hypot(tx, tz); if (!treeSpot(tx, tz, td)) continue;
            int th = ground(tx, tz, td, Math.min(Math.abs(tx), Math.abs(tz))), dy = y - th; if (dy < 1 || dy > 16 || th > 40) continue;
            int tall = 8 + (int) (hash(gx + gz * 5, 543) * 4);
            if (td < T2 && dy == 1) { double qq = Math.hypot(x - tx, z - tz); if (qq >= 1.4 && qq <= 3.2 && hash(x * 17 + z * 5, 575) > 0.7) return GIFTS[(int) (hash(x * 3 + z * 11, 577) * GIFTS.length)]; }
            String s = td < T2 ? xmasTree(x - tx, dy, z - tz, tall, 2.8 + hash(gx * 3 + gz, 544) * 0.8, gx * 13 + gz) : spruce(x - tx, dy, z - tz, tall - 1);
            if (s != null) return s;
        }
        return null;
    }
    private static String spruce(int dx, int dy, int dz, int tall) {
        if (dx == 0 && dz == 0 && dy >= 1 && dy <= tall - 1) return "SPRUCE_LOG";
        double rr = (tall + 1 - dy) * 0.42, q = Math.hypot(dx, dz);
        if (dy >= 3 && dy <= tall + 1 && q <= rr && q > 0.5) return (dy % 2 == 0 && q > rr - 1) || dy == tall + 1 ? "SNOW_BLOCK" : "SPRUCE_LEAVES[persistent=true]";
        if (dx == 0 && dz == 0 && dy == tall) return "SPRUCE_LEAVES[persistent=true]";
        return null;
    }
    /** How many blocks the ground rises at this spot: 0, 1 or now and then 2. Streets, the square and buildings stay flat. */
    static int bump(int x, int z, double d, int side) {
        if (d < 30 || d > ISLAND - 1.5 || side <= 4 || built(x, z)) return 0;
        double edge = Math.min(1, Math.min(d - 30, ISLAND - 1.5 - d) / 4); return Math.clamp((int) Math.floor((noise(x, z, 7, 97) * 3.2 - 0.9) * edge), 0, 2);
    }
    /** Inside or right next to a house or a market stall. */
    private static boolean built(int x, int z) {
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) if (near(x, z, 25 * sx, 25 * sz, 7, 6) || near(x, z, 34 * sx, 14 * sz, 6, 5) || near(x, z, 14 * sx, 34 * sz, 5, 6)) return true;
        for (int k = 0; k < 12; k++) { double ha = Math.toRadians(15 + 30 * k); if (near(x, z, (int) Math.round(Math.cos(ha) * 53), (int) Math.round(Math.sin(ha) * 53), 6, 6)) return true; }
        int along = Math.max(Math.abs(x), Math.abs(z)), across = Math.min(Math.abs(x), Math.abs(z));
        for (int at : new int[]{31, 38, 45, 52, 59}) if (Math.abs(along - at) <= 3 && across >= 3 && across <= 9) return true;
        return false;
    }
    private static boolean near(int x, int z, int cx, int cz, int hx, int hz) { return Math.abs(x - cx) <= hx && Math.abs(z - cz) <= hz; }
    private static String rock(int x, int y, int z, double d) { double depth = 4 + Math.max(0, 1 - d / (LOBBY_RADIUS + 1)) * 30 + noise(x, z, 5, 71) * 5; return -y < depth ? noise(x + y, z, 4, 72) > 0.62 ? "MOSSY_COBBLESTONE" : "STONE" : null; }
    /** Wooden piers out along the four streets, with posts, rope rails, lanterns and a flag at the end. */
    private static String pier(int x, int y, int z, double d, int ax, int az) {
        boolean ew = az <= 2, ns = ax <= 2; if (!(ew || ns) || d <= ISLAND - 1 || d > PIER_END) return null;
        int along = ew ? ax : az, across = ew ? az : ax;
        if (y == 0) return across == 2 ? "STRIPPED_SPRUCE_LOG" : "SPRUCE_PLANKS";
        if (across == 2 && along % 4 == 0 && y < 0 && y >= -3) return "SPRUCE_LOG";
        if (across == 2 && y == 1 && !(ew && x > 0 && z > 0 && Math.abs(along - SHIP_X) <= 1) && !(ew && x < 0 && z < 0 && Math.abs(along - SHIP_X) <= 1)) return along % 8 == 0 ? "SPRUCE_LOG" : "SPRUCE_FENCE";
        if (across == 2 && y == 2 && along % 8 == 0) return "LANTERN";
        if (across == 1 && y == 1 && along >= ISLAND + 1 && along <= ISLAND + 3 && (along + across + (x > 0 ? 1 : 0)) % 2 == 0) return "BARREL";
        if (along == PIER_END - 1 && across == 0 && y >= 1 && y <= 8) return "DARK_OAK_FENCE";
        if (along >= PIER_END - 3 && along <= PIER_END - 1 && across == 0 && y >= 6 && y <= 8) return y == 7 && along == PIER_END - 2 ? "WHITE_WOOL" : "BLACK_WOOL"; // flag
        return null;
    }
    /** A sailing ship, bow towards the island. Solid below the deck, rails, two masts with sails and a black flag. */
    private static String ship(int x, int y, int z, int cx, int cz, int dir, String sail) {
        int u = (x - cx) * dir, v = z - cz; if (Math.abs(u) > 17 || Math.abs(v) > 7 || y < -3 || y > 23) return null;
        double k = u / 12.5, w = u >= 0 ? 4.4 * (1 - k * k) : 4.4 * Math.sqrt(Math.max(0, 1 - Math.pow(u / 13.0, 4))), deck = u < -7 ? 5 : 2;
        // Gangway from the pier up to the deck.
        if (Math.abs(u) <= 1 && y == 1 && Math.abs(v) >= 5 && Math.abs(v) <= 6 && Integer.signum(v) == -Integer.signum(cz)) return "SPRUCE_PLANKS";
        if (u >= -12 && u <= 12 && y <= deck) {
            double hw = y <= 2 ? w * (0.45 + 0.55 * (y + 3) / 5.0) : w - 0.5;
            if (Math.abs(v) <= hw) { boolean edge = Math.abs(v) > hw - 1; if (y == deck) return edge ? "DARK_OAK_PLANKS" : "SPRUCE_PLANKS"; if (y == 1) return "STRIPPED_DARK_OAK_LOG"; return "DARK_OAK_PLANKS"; }
        }
        if (u >= -12 && u <= 12 && y == deck + 1) { double hw = w - (deck == 2 ? 0 : 0.5); if (Math.abs(v) <= hw && Math.abs(v) > hw - 1 && !(Math.abs(u) <= 1 && Integer.signum(v) == -Integer.signum(cz))) return "DARK_OAK_FENCE"; }
        if (u > 12 && u <= 16 && v == 0 && y == 3 + (u - 12) / 2) return "DARK_OAK_FENCE"; // bowsprit
        for (int m = 0; m < 2; m++) {
            int mu = m == 0 ? -3 : 5, top = m == 0 ? 21 : 17;
            if (u == mu && v == 0 && y > 2 && y <= top) return y == top - 4 ? "SPRUCE_PLANKS" : "DARK_OAK_LOG";
            if (u == mu && Math.abs(v) <= 1 && y == top - 4) return "SPRUCE_SLAB"; // look-out
            if (u == mu + 1) {
                int lo = m == 0 ? 7 : 6, hi = top - 6, half = m == 0 ? 5 : 4;
                if (y >= lo && y <= hi && Math.abs(v) <= half - (y - lo) / 4) return (y - lo) % 3 == 1 && !sail.equals("RED_WOOL") ? "RED_WOOL" : sail;
                if (m == 0 && y >= top - 1 && y <= top && v >= 0 && v <= 2) return v == 1 && y == top ? "WHITE_WOOL" : "BLACK_WOOL";
            }
        }
        return null;
    }
    /** Market stalls along the streets: posts, a counter of barrels, goods and a striped awning. */
    private static String stalls(int x, int y, int z) {
        for (int axis = 0; axis < 2; axis++) for (int sgn = -1; sgn <= 1; sgn += 2) for (int side = -1; side <= 1; side += 2) for (int at : new int[]{31, 38, 45, 52, 59}) {
            int along = (axis == 0 ? x : z) * sgn, across = (axis == 0 ? z : x) * side, du = along - at, dv = across - 6; if (Math.abs(du) > 2 || Math.abs(dv) > 2) continue;
            int n = Math.floorMod(axis * 7 + sgn * 3 + side * 5 + at, STALLS.length); boolean corner = Math.abs(du) == 2 && Math.abs(dv) == 2;
            if (y == 4) return STALLS[n][Math.floorMod(du, 2)];
            if (y == 5 && Math.abs(dv) <= 1) return STALLS[n][Math.floorMod(du, 2)];
            if (corner && y <= 3) return "OAK_FENCE";
            if (dv == -2 && Math.abs(du) <= 1 && y == 1) return "BARREL";
            if (dv == -2 && Math.abs(du) <= 1 && y == 2) return new String[]{"MELON", "PUMPKIN", "HAY_BLOCK", "CAKE", "BOOKSHELF", "DRIED_KELP_BLOCK"}[Math.floorMod(n + du, 6)];
            return null;
        }
        return null;
    }
    /** A timber house with windows, an open door towards the street, a striped gable roof and a chimney. */
    private static String house(int x, int y, int z, int cx, int cz, int hx, int hz, int n, int doorX, int doorZ) {
        int dx = x - cx, dz = z - cz; if (Math.abs(dx) > hx + 1 || Math.abs(dz) > hz + 1 || y < 1) return null;
        boolean alongX = hx >= hz; int ridge = alongX ? hz : hx, across = alongX ? Math.abs(dz) : Math.abs(dx), length = alongX ? Math.abs(dx) : Math.abs(dz), roofLen = alongX ? hx : hz;
        String roof = ROOFS[Math.floorMod(n, ROOFS.length)];
        if (dx == hx - 2 && dz == -(hz - 2) && y >= 6 && y <= 6 + ridge + 2) return "BRICKS"; // chimney
        if (y >= 6) { int k = y - 6; if (across == ridge + 1 - k && length <= roofLen + 1) return (alongX ? dx : dz) % 2 == 0 ? roof : "WHITE_TERRACOTTA"; if (across < ridge + 1 - k && length == roofLen) return "OAK_PLANKS"; if (k == ridge + 1 && across == 0 && length <= roofLen + 1) return "DARK_OAK_PLANKS"; return null; }
        if (Math.abs(dx) > hx || Math.abs(dz) > hz) return null;
        boolean wall = Math.abs(dx) == hx || Math.abs(dz) == hz; if (!wall) return y == 1 && dx == 0 && dz == 0 ? "LANTERN" : null;
        boolean door = (doorX != 0 && dx == -doorX * hx && Math.abs(dz) <= 0 || doorZ != 0 && dz == -doorZ * hz && Math.abs(dx) <= 0) && y <= 2;
        if (door) return null;
        if (Math.abs(dx) == hx && Math.abs(dz) == hz) return "STRIPPED_OAK_LOG";
        if (y == 1) return "COBBLESTONE";
        if (y == 5) return "STRIPPED_SPRUCE_LOG";
        int run = Math.abs(dx) == hx ? dz : dx; if (y == 3 && Math.abs(run) % 2 == 1) return "LIGHT_BLUE_STAINED_GLASS";
        return n % 2 == 0 ? "OAK_PLANKS" : "BIRCH_PLANKS";
    }
    /** Leaning palms on the beach and in the town, with drooping fronds. */
    /** Small decorated Christmas trees where the palms used to be. */
    private static String palms(int x, int y, int z) {
        for (int i = 0; i < 28; i++) {
            if (i == 0 || i == 8) continue; // the ships berth here
            double ta = i < 16 ? (i + 0.5) * Math.PI / 8 : i < 20 ? (i - 16 + 0.5) * Math.PI / 2 + Math.PI / 16 : Math.toRadians(new int[]{30, 60, 120, 150, 210, 240, 300, 330}[i - 20]), r = i < 16 ? ISLAND - 2.8 : i < 20 ? 30.5 : 60, bx = Math.rint(Math.cos(ta) * r), bz = Math.rint(Math.sin(ta) * r);
            if (Math.abs(x - bx) > 4 || Math.abs(z - bz) > 4) continue;
            String t = xmasTree(x - (int) bx, y, z - (int) bz, 9 + (int) (hash(i, 96) * 4), 3.2, i); if (t != null) return t;
        }
        return null;
    }
    private static final String[] LIGHTS = {"OCHRE_FROGLIGHT", "PEARLESCENT_FROGLIGHT", "VERDANT_FROGLIGHT", "SHROOMLIGHT", "SEA_LANTERN", "RED_WOOL", "GLOWSTONE"};
    /** A Christmas tree standing on y 0, its trunk at dx = dz = 0: tiers of spruce, snow on the tips, lights and baubles, a star on top. */
    static String xmasTree(int dx, int y, int dz, int tall, double base, int seed) {
        double q = Math.hypot(dx, dz); if (y < 1 || y > tall + 2 || q > base + 0.6) return null;
        if (q < 0.5 && y <= tall - 1 && y <= 2) return "SPRUCE_LOG";
        if (y == tall + 1 && q < 0.5) return "GLOWSTONE"; // the star
        if (y == tall + 1 && q < 1.1 && dx * dz == 0) return "GOLD_BLOCK";
        if (y == tall + 2 && q < 0.5) return "GOLD_BLOCK";
        if (y < 3 || y > tall) return null;
        double t = (y - 3.0) / Math.max(1, tall - 3), tier = 1 - ((y - 3) % 3) * 0.18, rr = Math.max(0.6, base * (1 - t) * tier + 0.4);
        if (q > rr) return null;
        if (q > rr - 1.1) { double h = hash(dx * 73 + dz * 19 + y * 7 + seed * 131, 330);
            if (h > 0.86) return LIGHTS[(int) (hash(dx * 7 + dz * 3 + y + seed, 331) * LIGHTS.length)];
            if ((y - 3) % 3 == 0 && h > 0.45) return "SNOW_BLOCK"; }
        return q < 0.5 ? "SPRUCE_LOG" : "SPRUCE_LEAVES[persistent=true]";
    }
    /** A red and white candy cane, hooked at the top. */
    static String candyCane(int dx, int y, int dz, int facing) {
        if (dz != 0) return null;
        if (dx == 0 && y >= 1 && y <= 6) return ((y + 1) / 2) % 2 == 0 ? "RED_CONCRETE" : "WHITE_CONCRETE";
        if (y == 7 && (dx == 0 || dx == facing)) return dx == 0 ? "RED_CONCRETE" : "WHITE_CONCRETE";
        if (y == 6 && dx == 2 * facing) return "RED_CONCRETE";
        if (y == 7 && dx == 2 * facing) return "WHITE_CONCRETE";
        return null;
    }
    /** A sword stuck point-down in the pedestal, facing the entrance. */
    /* ---------- maths ---------- */
    /** Gentle dunes outside the flat middle: never steeper than a jump. */
    static int roll(int x, int z, double d, int seed) { if (d <= FLAT) return 0; double k = Math.min(1, (d - FLAT) / 14); return (int) (k * noise(x, z, 14, seed) * 6); }
    /** The same dunes, plus slopes that climb towards the edge. */
    static int hill(int x, int z, double d, int height, int seed) { double k = Math.max(0, (d - 50) / (RADIUS - 50)); return roll(x, z, d, seed) + (int) (k * k * height + k * noise(x, z, 6, seed + 50) * 4); }
    private static boolean band(double d, double at) { return Math.abs(d - at) < 0.8; }
    private static double angle(int x, int z) { double a = Math.atan2(z, x); return a < 0 ? a + Math.PI * 2 : a; }
    private static double sq(double v) { return v * v; }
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
